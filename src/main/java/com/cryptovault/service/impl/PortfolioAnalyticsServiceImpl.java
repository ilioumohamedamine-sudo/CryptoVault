package com.cryptovault.service.impl;

import com.cryptovault.dao.AnalyticsDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.impl.AnalyticsDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.model.AllocationSlice;
import com.cryptovault.model.AnalyticsHoldingRow;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.PortfolioAnalytics;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.StressTestResult;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioAnalyticsCalculator;
import com.cryptovault.service.PortfolioAnalyticsService;
import com.cryptovault.service.PortfolioCalculator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Portfolio analytics implementation.
 *
 * Data sources (all user-scoped, single queries — no N+1):
 *  - AnalyticsDAO.findHoldingRowsByUser → per-(wallet,crypto) rows
 *  - WalletAssetDAO.findHoldingsByUser   → aggregated holdings (KPIs)
 *  - MarketService.getPrices             → live prices (USD = $1 synthetic)
 *  - TransactionDAO.realizedPlByUser     → realized P/L from tx metadata
 *  - TransactionDAO.sumFeesUsdByUser     → lifetime fees paid
 *  - AnalyticsDAO portfolio_snapshots    → genuine history going forward
 *
 * Snapshot methodology: a snapshot is a point-in-time total portfolio value
 * + invested capital recorded whenever a trade executes and throttled on
 * analytics page load. History therefore accumulates from Phase 8 onward —
 * pre-Phase-8 history cannot be reconstructed reliably (documented).
 */
public class PortfolioAnalyticsServiceImpl implements PortfolioAnalyticsService {

    private static final long SNAPSHOT_THROTTLE_MINUTES = 15;
    private static final int VOLATILITY_MIN_POINTS = 5;
    private static final int VOLATILITY_WINDOW_DAYS = 30;

    private final AnalyticsDAO analyticsDAO;
    private final WalletAssetDAO assetDAO;
    private final TransactionDAO txDAO;
    private final MarketService marketService;

    public PortfolioAnalyticsServiceImpl() {
        this(new AnalyticsDAOImpl(), new WalletAssetDAOImpl(), new TransactionDAOImpl(),
                new MarketServiceImpl());
    }

    public PortfolioAnalyticsServiceImpl(AnalyticsDAO analyticsDAO, WalletAssetDAO assetDAO,
                                         TransactionDAO txDAO,
                                         MarketService marketService) {
        this.analyticsDAO = analyticsDAO;
        this.assetDAO = assetDAO;
        this.txDAO = txDAO;
        this.marketService = marketService;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    // ============================ ANALYTICS ================================

    @Override
    public PortfolioAnalytics getAnalytics() {
        long userId = currentUserId();
        PortfolioAnalytics a = new PortfolioAnalytics();

        // ---- raw rows + prices ----
        List<AnalyticsHoldingRow> rows = analyticsDAO.findHoldingRowsByUser(userId);
        List<String> symbols = rows.stream().map(AnalyticsHoldingRow::getSymbol)
                .filter(s -> s != null).distinct().toList();
        Map<String, CoinPrice> prices = fetchPrices(symbols);

        // ---- aggregated holdings for KPIs ----
        List<AssetHolding> holdings = assetDAO.findHoldingsByUser(userId);
        PortfolioCalculator.enrichWithPrices(holdings, prices);

        BigDecimal value = PortfolioCalculator.sumValue(holdings);
        BigDecimal invested = PortfolioCalculator.sumInvested(holdings);
        BigDecimal unrealized = value.subtract(invested)
                .setScale(8, RoundingMode.HALF_UP);
        BigDecimal realized = txDAO.realizedPlByUser(userId);
        BigDecimal totalPl = PortfolioAnalyticsCalculator.totalPl(realized, unrealized);

        a.setPortfolioValueUsd(value);
        a.setTotalInvestedUsd(invested);
        a.setUnrealizedPlUsd(unrealized);
        a.setRealizedPlUsd(realized);
        a.setTotalPlUsd(totalPl);
        // "Return on starting capital": denominator is implied beginning
        // capital = portfolio value − total P/L = invested − realized.
        // This stays exact because every money flow is internal to the
        // ledger: the registration DEPOSIT adds equally to invested capital
        // and portfolio value (it IS starting capital), trades move value
        // between assets, and transfers conserve invested. A non-positive
        // denominator yields null → the UI shows N/A.
        a.setReturnPct(PortfolioAnalyticsCalculator.returnPct(totalPl,
                invested.subtract(realized)));
        a.setTotalFeesUsd(txDAO.sumFeesUsdByUser(userId));

        // best / worst by unrealized P/L % among priced, invested assets.
        // USD cash is excluded — it is not a crypto asset and its flat $1
        // price would otherwise win "best" whenever every coin is down.
        java.util.function.Predicate<AssetHolding> cryptoCandidate = h ->
                h.isPriceAvailable() && h.getUnrealizedPlPct() != null
                        && !"USD".equalsIgnoreCase(h.getSymbol());
        holdings.stream()
                .filter(cryptoCandidate)
                .max(java.util.Comparator.comparing(AssetHolding::getUnrealizedPlPct))
                .ifPresent(a::setBestAsset);
        holdings.stream()
                .filter(cryptoCandidate)
                .min(java.util.Comparator.comparing(AssetHolding::getUnrealizedPlPct))
                .ifPresent(a::setWorstAsset);

        // ---- allocation ----
        a.setByCrypto(PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.CRYPTO));
        a.setByWallet(PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.WALLET));
        a.setByCategory(PortfolioAnalyticsCalculator.allocation(
                rows, prices, PortfolioAnalyticsCalculator.Dimension.CATEGORY));
        a.setUnpricedValueUsd(PortfolioAnalyticsCalculator.unpricedValue(rows, prices));

        // Price availability tri-state: count distinct held symbols with and
        // without a usable price — drives "all / some / none" UI messaging.
        int priced = 0, unpriced = 0;
        for (String sym : rows.stream().map(AnalyticsHoldingRow::getSymbol)
                .filter(s -> s != null).distinct().toList()) {
            CoinPrice p = prices.get(sym.toUpperCase());
            if (p != null && p.priceUsd() != null && p.priceUsd().signum() > 0) priced++;
            else unpriced++;
        }
        a.setPricedAssetCount(priced);
        a.setUnpricedAssetCount(unpriced);
        a.setPricesAvailable(priced > 0 && unpriced == 0);

        // ---- risk ----
        computeRisk(a, rows, prices);

        // ---- benchmark ----
        computeBenchmark(a, userId);

        // ---- snapshot meta ----
        List<PortfolioSnapshot> snaps = analyticsDAO.findSnapshotsByUser(userId);
        a.setSnapshotCount(snaps.size());
        if (!snaps.isEmpty()) {
            a.setFirstSnapshotAt(snaps.get(0).getRecordedAt());
            a.setLastSnapshotAt(snaps.get(snaps.size() - 1).getRecordedAt());
        }
        return a;
    }

    private void computeRisk(PortfolioAnalytics a, List<AnalyticsHoldingRow> rows,
                             Map<String, CoinPrice> prices) {
        List<AllocationSlice> byCrypto = a.getByCrypto();
        if (byCrypto.isEmpty()) {
            a.setConcentrationPct(null);
            a.setDiversificationScore(null);
            a.setStablecoinPct(BigDecimal.ZERO);
            a.setCashPct(BigDecimal.ZERO);
            a.setAvgVolatilityPct(null);
            a.setVolatilityAssetCount(0);
            return;
        }

        // weights as fractions for HHI
        BigDecimal pricedTotal = byCrypto.stream()
                .map(AllocationSlice::getValueUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> weights = new ArrayList<>();
        if (pricedTotal.signum() > 0) {
            for (AllocationSlice s : byCrypto) {
                weights.add(s.getValueUsd().divide(pricedTotal, 10, RoundingMode.HALF_UP));
            }
        }
        a.setConcentrationPct(PortfolioAnalyticsCalculator.concentrationPct(weights));
        a.setDiversificationScore(PortfolioAnalyticsCalculator.diversificationScore(weights));

        // stablecoin / cash share from category slices
        BigDecimal stable = BigDecimal.ZERO, cash = BigDecimal.ZERO;
        for (AllocationSlice s : a.getByCategory()) {
            if ("Stablecoin".equals(s.getLabel())) stable = stable.add(s.getValueUsd());
            if ("Cash".equals(s.getLabel())) cash = cash.add(s.getValueUsd());
        }
        if (pricedTotal.signum() > 0) {
            a.setStablecoinPct(stable.multiply(BigDecimal.valueOf(100))
                    .divide(pricedTotal, 2, RoundingMode.HALF_UP));
            a.setCashPct(cash.multiply(BigDecimal.valueOf(100))
                    .divide(pricedTotal, 2, RoundingMode.HALF_UP));
        } else {
            a.setStablecoinPct(BigDecimal.ZERO);
            a.setCashPct(BigDecimal.ZERO);
        }

        // volatility: per-asset stdev of period returns over 30d price_history
        computeVolatility(a, rows, prices);
    }

    private void computeVolatility(PortfolioAnalytics a, List<AnalyticsHoldingRow> rows,
                                   Map<String, CoinPrice> prices) {
        long userId = currentUserId();
        LocalDateTime to = LocalDateTime.now();
        LocalDateTime from = to.minus(VOLATILITY_WINDOW_DAYS, ChronoUnit.DAYS);

        List<String> cryptoSymbols = rows.stream()
                .map(AnalyticsHoldingRow::getSymbol)
                .filter(s -> s != null && !PortfolioAnalyticsCalculator.isCash(s))
                .distinct().toList();

        List<BigDecimal> vols = new ArrayList<>();
        for (String sym : cryptoSymbols) {
            List<double[]> series = analyticsDAO.priceSeriesBySymbol(sym, from, to);
            if (series.size() < VOLATILITY_MIN_POINTS) continue;
            List<Double> px = new ArrayList<>(series.size());
            for (double[] p : series) px.add(p[1]);
            BigDecimal v = PortfolioAnalyticsCalculator.volatilityPct(px, VOLATILITY_MIN_POINTS);
            if (v != null) vols.add(v);
        }
        a.setVolatilityAssetCount(vols.size());
        a.setAvgVolatilityPct(vols.isEmpty() ? null
                : vols.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                        .divide(BigDecimal.valueOf(vols.size()), 2, RoundingMode.HALF_UP));
    }

    private void computeBenchmark(PortfolioAnalytics a, long userId) {
        List<PortfolioSnapshot> snaps = analyticsDAO.findSnapshotsByUser(userId);
        if (snaps.size() < 2) {
            a.setBenchmarkAvailable(false);
            return;
        }
        PortfolioSnapshot first = snaps.get(0);
        PortfolioSnapshot last = snaps.get(snaps.size() - 1);
        LocalDateTime from = first.getRecordedAt();
        LocalDateTime to = last.getRecordedAt();

        List<double[]> btc = analyticsDAO.priceSeriesBySymbol("BTC", from, to);
        PricePoint[][] aligned = PortfolioAnalyticsCalculator.alignBenchmark(snaps, btc);
        if (aligned == null) {
            a.setBenchmarkAvailable(false);
            return;
        }
        a.setPortfolioSeries(List.of(aligned[0]));
        a.setBtcSeries(List.of(aligned[1]));

        BigDecimal pfRet = PortfolioAnalyticsCalculator.periodReturnPct(
                aligned[0][0].portfolioValueUsd(),
                aligned[0][aligned[0].length - 1].portfolioValueUsd());
        BigDecimal btcRet = PortfolioAnalyticsCalculator.periodReturnPct(
                aligned[1][0].portfolioValueUsd(),
                aligned[1][aligned[1].length - 1].portfolioValueUsd());
        a.setPortfolioReturnPct(pfRet);
        a.setBtcReturnPct(btcRet);
        a.setBenchmarkDiffPct(pfRet != null && btcRet != null
                ? pfRet.subtract(btcRet).setScale(2, RoundingMode.HALF_UP) : null);
        a.setBenchmarkAvailable(true);
        a.setBenchmarkFrom(from);
        a.setBenchmarkTo(to);
    }

    // ============================ SNAPSHOTS =================================

    @Override
    public void recordSnapshot() {
        long userId = currentUserId();
        List<AnalyticsHoldingRow> rows = analyticsDAO.findHoldingRowsByUser(userId);
        List<String> symbols = rows.stream().map(AnalyticsHoldingRow::getSymbol)
                .filter(s -> s != null).distinct().toList();
        Map<String, CoinPrice> prices = fetchPrices(symbols);

        BigDecimal value = BigDecimal.ZERO;
        BigDecimal invested = BigDecimal.ZERO;
        for (AnalyticsHoldingRow r : rows) {
            invested = invested.add(r.getTotalInvested() != null ? r.getTotalInvested() : BigDecimal.ZERO);
            CoinPrice p = prices.get(r.getSymbol() != null ? r.getSymbol().toUpperCase() : "");
            if (p != null && p.priceUsd() != null && p.priceUsd().signum() > 0) {
                value = value.add(r.getQuantity().multiply(p.priceUsd()));
            } else {
                // Unified rule: unpriced holdings are carried at cost basis.
                value = value.add(r.getTotalInvested() != null
                        ? r.getTotalInvested() : BigDecimal.ZERO);
            }
        }
        analyticsDAO.insertSnapshot(userId, value.setScale(8, RoundingMode.HALF_UP),
                invested.setScale(8, RoundingMode.HALF_UP), rows.size());
    }

    @Override
    public void ensureRecentSnapshot() {
        long userId = currentUserId();
        PortfolioSnapshot latest = analyticsDAO.latestSnapshot(userId);
        if (latest == null || latest.getRecordedAt() == null
                || latest.getRecordedAt().isBefore(
                        LocalDateTime.now().minusMinutes(SNAPSHOT_THROTTLE_MINUTES))) {
            try {
                recordSnapshot();
            } catch (Exception ignored) { /* snapshot failure must not break the page */ }
        }
    }

    @Override
    public List<PortfolioSnapshot> snapshotHistory() {
        return analyticsDAO.findSnapshotsByUser(currentUserId());
    }

    @Override
    public List<PricePoint> portfolioSeries(LocalDateTime from, LocalDateTime to) {
        List<PortfolioSnapshot> snaps = analyticsDAO.findSnapshotsSince(currentUserId(), from);
        List<PricePoint> out = new ArrayList<>();
        for (PortfolioSnapshot s : snaps) {
            if (s.getRecordedAt() != null && s.getRecordedAt().isBefore(to)
                    && s.getTotalValueUsd() != null) {
                out.add(new PricePoint(
                        s.getRecordedAt().atZone(java.time.ZoneId.systemDefault()).toInstant(),
                        s.getTotalValueUsd()));
            }
        }
        return out;
    }

    @Override
    public List<PricePoint> btcSeries(LocalDateTime from, LocalDateTime to) {
        return benchmarkSeries("BTC", from, to);
    }

    @Override
    public List<PricePoint> benchmarkSeries(String key, LocalDateTime from, LocalDateTime to) {
        if ("SP500".equalsIgnoreCase(key)) {
            return sp500Series(from, to);
        }
        String symbol = key == null || key.isBlank() ? "BTC" : key.toUpperCase(java.util.Locale.ROOT);
        List<double[]> raw = analyticsDAO.priceSeriesBySymbol(symbol, from, to);
        List<PricePoint> out = new ArrayList<>(raw.size());
        for (double[] p : raw) {
            out.add(new PricePoint(java.time.Instant.ofEpochMilli((long) p[0]),
                    BigDecimal.valueOf(p[1])));
        }
        // Downsample to at most ~120 points for chart responsiveness.
        if (out.size() > 120) {
            List<PricePoint> sampled = new ArrayList<>(120);
            double step = (double) out.size() / 120;
            for (int i = 0; i < 120; i++) {
                sampled.add(out.get((int) (i * step)));
            }
            sampled.add(out.get(out.size() - 1));
            return sampled;
        }
        return out;
    }

    /**
     * Deterministic simulated S&P 500 series — gentle upward drift with
     * sinusoidal noise, seeded by the window so the same range always
     * produces the same curve. Clearly a demo stand-in: the app has no
     * equities data feed.
     */
    private List<PricePoint> sp500Series(LocalDateTime from, LocalDateTime to) {
        long spanMillis = Math.max(1, java.time.Duration.between(from, to).toMillis());
        int n = (int) Math.min(120, Math.max(2, spanMillis / java.time.Duration.ofHours(12).toMillis()));
        List<PricePoint> out = new ArrayList<>(n);
        double base = 5800.0;
        for (int i = 0; i < n; i++) {
            double frac = (double) i / (n - 1);
            long ts = from.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    + (long) (frac * spanMillis);
            // drift ~ +8%/yr equivalent over the window + smooth noise
            double drift = frac * 0.08;
            double noise = 0.035 * Math.sin(frac * Math.PI * 6.0 + 1.7)
                    + 0.02 * Math.sin(frac * Math.PI * 17.0);
            double price = base * (1.0 + drift + noise);
            out.add(new PricePoint(java.time.Instant.ofEpochMilli(ts),
                    BigDecimal.valueOf(price).setScale(2, java.math.RoundingMode.HALF_UP)));
        }
        return out;
    }

    @Override
    public StressTestResult stressTest() {
        long userId = currentUserId();
        List<AnalyticsHoldingRow> rows = analyticsDAO.findHoldingRowsByUser(userId);
        List<String> symbols = rows.stream().map(AnalyticsHoldingRow::getSymbol)
                .filter(s -> s != null).distinct().toList();
        Map<String, CoinPrice> prices = fetchPrices(symbols);

        // Same valuation rule as recordSnapshot: live price when available,
        // cost basis for unpriced holdings. USD cash is isolated so the
        // scenarios can leave it unchanged.
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal crypto = BigDecimal.ZERO;
        for (AnalyticsHoldingRow r : rows) {
            CoinPrice p = prices.get(r.getSymbol() != null ? r.getSymbol().toUpperCase() : "");
            BigDecimal value;
            if (p != null && p.priceUsd() != null && p.priceUsd().signum() > 0) {
                value = r.getQuantity().multiply(p.priceUsd());
            } else {
                value = r.getTotalInvested() != null ? r.getTotalInvested() : BigDecimal.ZERO;
            }
            if (PortfolioAnalyticsCalculator.isCash(r.getSymbol())) cash = cash.add(value);
            else crypto = crypto.add(value);
        }
        return PortfolioAnalyticsCalculator.stressTest(cash, crypto);
    }

    // ============================ HELPERS ==================================

    private Map<String, CoinPrice> fetchPrices(List<String> symbols) {
        if (symbols.isEmpty()) return Map.of();
        try {
            return marketService.getPrices(symbols);
        } catch (Exception e) {
            return Map.of();
        }
    }
}
