package com.cryptovault.service;

import com.cryptovault.model.AllocationSlice;
import com.cryptovault.model.AnalyticsHoldingRow;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.StressScenario;
import com.cryptovault.model.StressTestResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure BigDecimal analytics math — no I/O, fully unit-testable.
 *
 * Conventions:
 *  - percentages are on a 0–100 scale, scale 2, HALF_UP
 *  - money scale 8 / display scale handled by callers
 *  - null is returned for metrics that cannot be computed (→ UI shows N/A)
 */
public final class PortfolioAnalyticsCalculator {

    private static final int MONEY = 8;
    private static final int PCT = 2;

    /** Cash pseudo-asset symbol (mirrors MarketServiceImpl.CASH_SYMBOL). */
    public static final String CASH = "USD";

    /** Recognized fiat stablecoins — used for stablecoin/cash analytics only. */
    private static final Set<String> STABLECOINS = Set.of(
            "USDT", "USDC", "DAI", "BUSD", "FDUSD", "TUSD", "USDP", "PYUSD");

    private PortfolioAnalyticsCalculator() { }

    // ============================ P/L =====================================

    /** totalPL = realized + unrealized; returnPct = totalPL ÷ base capital × 100.
     *  Callers pass the denominator appropriate to the metric — e.g.
     *  remaining cost basis or implied starting capital (value − totalPL). */
    public static BigDecimal totalPl(BigDecimal realized, BigDecimal unrealized) {
        return nz(realized).add(nz(unrealized)).setScale(MONEY, RoundingMode.HALF_UP);
    }

    public static BigDecimal returnPct(BigDecimal totalPl, BigDecimal baseCapital) {
        if (baseCapital == null || baseCapital.signum() <= 0) return null;
        return nz(totalPl).multiply(BigDecimal.valueOf(100))
                .divide(baseCapital, PCT, RoundingMode.HALF_UP);
    }

    // ============================ ALLOCATION ===============================

    public enum Dimension { CRYPTO, WALLET, CATEGORY }

    /**
     * Build allocation slices for one dimension.
     *
     * @param rows     raw holding rows (qty > 0)
     * @param prices   symbol → CoinPrice (missing = unpriced)
     * @param dimension grouping key extractor is internal
     * @return slices sorted desc by value + the unpriced USD subtotal is
     *         reported via {@link #unpricedValue(rows, prices)} separately
     */
    public static List<AllocationSlice> allocation(List<AnalyticsHoldingRow> rows,
                                                    Map<String, CoinPrice> prices,
                                                    Dimension dimension) {
        Map<String, AllocationSlice> acc = new LinkedHashMap<>();
        BigDecimal pricedTotal = pricedTotal(rows, prices);

        for (AnalyticsHoldingRow r : rows) {
            CoinPrice p = prices.get(r.getSymbol() != null ? r.getSymbol().toUpperCase() : "");
            if (p == null || p.priceUsd() == null || p.priceUsd().signum() <= 0) continue;

            BigDecimal value = r.getQuantity().multiply(p.priceUsd())
                    .setScale(MONEY, RoundingMode.HALF_UP);
            String key = keyOf(r, dimension);
            String label = labelOf(r, dimension);
            String sub = subOf(r, dimension);

            AllocationSlice s = acc.computeIfAbsent(key, k -> {
                AllocationSlice a = new AllocationSlice();
                a.setLabel(label);
                a.setSubtitle(sub);
                a.setValueUsd(BigDecimal.ZERO);
                a.setQuantity(BigDecimal.ZERO);
                return a;
            });
            s.setValueUsd(s.getValueUsd().add(value));
            s.setQuantity(s.getQuantity().add(r.getQuantity()));
        }

        List<AllocationSlice> out = new ArrayList<>(acc.values());
        if (pricedTotal.signum() > 0) {
            for (AllocationSlice s : out) {
                s.setPct(s.getValueUsd().multiply(BigDecimal.valueOf(100))
                        .divide(pricedTotal, PCT, RoundingMode.HALF_UP));
            }
        }
        out.sort(Comparator.comparing(AllocationSlice::getValueUsd).reversed());
        return out;
    }

    /**
     * USD value excluded from percentage denominators because its market
     * price is unavailable. Reported at acquisition cost (total_invested)
     * as a conservative disclosure figure — documented in the UI.
     */
    public static BigDecimal unpricedValue(List<AnalyticsHoldingRow> rows,
                                           Map<String, CoinPrice> prices) {
        BigDecimal excluded = BigDecimal.ZERO;
        for (AnalyticsHoldingRow r : rows) {
            CoinPrice p = prices.get(r.getSymbol() != null ? r.getSymbol().toUpperCase() : "");
            if (p == null || p.priceUsd() == null || p.priceUsd().signum() <= 0) {
                excluded = excluded.add(r.getTotalInvested() != null
                        ? r.getTotalInvested() : BigDecimal.ZERO);
            }
        }
        return excluded.setScale(MONEY, RoundingMode.HALF_UP);
    }

    /** Count of priced assets used in percentage denominators. */
    public static int pricedAssetCount(List<AnalyticsHoldingRow> rows,
                                       Map<String, CoinPrice> prices) {
        return (int) rows.stream()
                .map(r -> r.getSymbol() != null ? r.getSymbol().toUpperCase() : "")
                .distinct()
                .filter(sym -> {
                    CoinPrice p = prices.get(sym);
                    return p != null && p.priceUsd() != null && p.priceUsd().signum() > 0;
                }).count();
    }

    private static BigDecimal pricedTotal(List<AnalyticsHoldingRow> rows,
                                          Map<String, CoinPrice> prices) {
        BigDecimal total = BigDecimal.ZERO;
        for (AnalyticsHoldingRow r : rows) {
            CoinPrice p = prices.get(r.getSymbol() != null ? r.getSymbol().toUpperCase() : "");
            if (p == null || p.priceUsd() == null || p.priceUsd().signum() <= 0) continue;
            total = total.add(r.getQuantity().multiply(p.priceUsd()));
        }
        return total.setScale(MONEY, RoundingMode.HALF_UP);
    }

    private static String keyOf(AnalyticsHoldingRow r, Dimension d) {
        return switch (d) {
            case CRYPTO -> r.getSymbol() != null ? r.getSymbol().toUpperCase() : "?";
            case WALLET -> String.valueOf(r.getWalletId());
            case CATEGORY -> categoryOf(r.getSymbol());
        };
    }

    private static String labelOf(AnalyticsHoldingRow r, Dimension d) {
        return switch (d) {
            case CRYPTO -> r.getName() != null ? r.getName() : r.getSymbol();
            case WALLET -> r.getWalletName() != null ? r.getWalletName() : ("Wallet " + r.getWalletId());
            case CATEGORY -> categoryOf(r.getSymbol());
        };
    }

    private static String subOf(AnalyticsHoldingRow r, Dimension d) {
        return switch (d) {
            case CRYPTO -> r.getSymbol() != null ? r.getSymbol().toUpperCase() : "";
            case WALLET -> "";
            case CATEGORY -> r.getSymbol() != null ? r.getSymbol().toUpperCase() : "";
        };
    }

    /** Cash / Stablecoin / Crypto — the only "category" signal in the schema. */
    public static String categoryOf(String symbol) {
        if (symbol == null) return "Crypto";
        String s = symbol.toUpperCase();
        if (CASH.equals(s)) return "Cash";
        if (STABLECOINS.contains(s)) return "Stablecoin";
        return "Crypto";
    }

    public static boolean isCash(String symbol) {
        return symbol != null && CASH.equalsIgnoreCase(symbol);
    }

    public static boolean isStablecoin(String symbol) {
        return symbol != null && STABLECOINS.contains(symbol.toUpperCase());
    }

    // ============================ RISK =====================================

    /**
     * Diversification score 0–100.
     * Methodology: normalized Herfindahl–Hirschman inverse.
     *   HHI = Σ wᵢ²  (weights as fractions)
     *   score = (1 − HHI) / (1 − 1/N) × 100   for N ≥ 2 assets
     *   → 100 for perfectly equal weights, → 0 for a single-asset portfolio.
     * Returns null when fewer than 2 priced assets exist (→ N/A).
     */
    public static BigDecimal diversificationScore(List<BigDecimal> weights) {
        if (weights == null || weights.size() < 2) return null;
        BigDecimal hhi = BigDecimal.ZERO;
        for (BigDecimal w : weights) {
            hhi = hhi.add(w.multiply(w));
        }
        int n = weights.size();
        BigDecimal maxDiversification = BigDecimal.ONE
                .subtract(BigDecimal.ONE.divide(BigDecimal.valueOf(n), 10, RoundingMode.HALF_UP));
        if (maxDiversification.signum() <= 0) return null;
        BigDecimal score = BigDecimal.ONE.subtract(hhi)
                .divide(maxDiversification, 10, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(PCT, RoundingMode.HALF_UP);
        return score.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
    }

    /** Share (0–100) of the largest weight. */
    public static BigDecimal concentrationPct(List<BigDecimal> weights) {
        if (weights == null || weights.isEmpty()) return null;
        BigDecimal max = weights.stream().max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO);
        return max.multiply(BigDecimal.valueOf(100)).setScale(PCT, RoundingMode.HALF_UP);
    }

    /**
     * Period return % between first and last snapshot.
     * Returns null when fewer than 2 points or first value <= 0.
     */
    public static BigDecimal periodReturnPct(BigDecimal first, BigDecimal last) {
        if (first == null || last == null || first.signum() <= 0) return null;
        return last.subtract(first).multiply(BigDecimal.valueOf(100))
                .divide(first, PCT, RoundingMode.HALF_UP);
    }

    // ============================ SNAPSHOTS / BENCHMARK ====================

    /**
     * Maximum allowed distance between a portfolio snapshot and its matched
     * BTC price_history point. 24h keeps benchmark honest on sparse history —
     * a snapshot days away from the nearest BTC tick is rejected rather than
     * silently attributed a stale price.
     */
    public static final long MAX_BTC_MATCH_MS = 24L * 60 * 60 * 1000;

    /**
     * Align portfolio snapshots with BTC price_history into two series over
     * the same [from, to] window. For each snapshot timestamp we take the BTC
     * price recorded nearest to it — never interpolating across missing data.
     *
     * Guards against misleading matches:
     *  - matches farther than {@link #MAX_BTC_MATCH_MS} are rejected;
     *  - matched BTC points must come from strictly increasing source
     *    positions (time-ordered snapshots can't zig-zag backwards);
     *  - endpoints used for returns are the first/last VALID aligned pair —
     *    identical timestamps for both series by construction.
     *
     * @return {portfolioSeries, btcSeries} or null when <2 aligned points
     */
    public static PricePoint[][] alignBenchmark(List<PortfolioSnapshot> snapshots,
                                                List<double[]> btcSeries) {
        if (snapshots == null || snapshots.size() < 2 || btcSeries == null || btcSeries.size() < 2) {
            return null;
        }
        List<PricePoint> pf = new ArrayList<>();
        List<PricePoint> btc = new ArrayList<>();

        int lastBtcIdx = -1;
        for (PortfolioSnapshot s : snapshots) {
            if (s.getRecordedAt() == null || s.getTotalValueUsd() == null) continue;
            long t = s.getRecordedAt()
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            int idx = nearestPriceIndex(btcSeries, t);
            if (idx < 0 || idx <= lastBtcIdx) continue; // too far / non-monotonic
            lastBtcIdx = idx;
            pf.add(new PricePoint(java.time.Instant.ofEpochMilli(t), s.getTotalValueUsd()));
            btc.add(new PricePoint(java.time.Instant.ofEpochMilli(t),
                    BigDecimal.valueOf(btcSeries.get(idx)[1])));
        }
        if (pf.size() < 2) return null;
        return new PricePoint[][]{pf.toArray(new PricePoint[0]), btc.toArray(new PricePoint[0])};
    }

    /**
     * Index of the nearest price_history point by timestamp, or -1 when the
     * nearest point is farther than {@link #MAX_BTC_MATCH_MS} or the series
     * is empty.
     */
    private static int nearestPriceIndex(List<double[]> series, long t) {
        int best = -1;
        long bestDiff = Long.MAX_VALUE;
        for (int i = 0; i < series.size(); i++) {
            long diff = Math.abs((long) series.get(i)[0] - t);
            if (diff < bestDiff) { bestDiff = diff; best = i; }
        }
        return (best >= 0 && bestDiff <= MAX_BTC_MATCH_MS) ? best : -1;
    }

    // ============================ VOLATILITY ===============================

    /**
     * Std-dev of simple period returns × 100 → volatility %.
     * Requires at least {@code minPoints} observations; returns null otherwise.
     */
    public static BigDecimal volatilityPct(List<Double> prices, int minPoints) {
        if (prices == null || prices.size() < minPoints || prices.size() < 2) return null;
        List<Double> returns = new ArrayList<>();
        for (int i = 1; i < prices.size(); i++) {
            double prev = prices.get(i - 1);
            if (prev <= 0) continue;
            returns.add((prices.get(i) - prev) / prev);
        }
        if (returns.size() < 2) return null;
        double mean = returns.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double var = returns.stream().mapToDouble(r -> {
            double d = r - mean;
            return d * d;
        }).average().orElse(0);
        return BigDecimal.valueOf(Math.sqrt(var) * 100)
                .setScale(PCT, RoundingMode.HALF_UP);
    }

    // ============================ STRESS TEST =============================

    /** Decline scenarios applied to crypto holdings (USD cash is untouched). */
    private static final List<BigDecimal> STRESS_DROPS =
            List.of(new BigDecimal("10"), new BigDecimal("30"), new BigDecimal("50"));

    /**
     * Hypothetical stress test — pure math, no I/O.
     *
     * <p>Formula per scenario with drop {@code s}:
     * {@code V = cash + crypto × (1 − s/100)} and
     * {@code loss = current − V = crypto × s/100}.
     * USD cash is never shocked; unpriced/empty inputs degrade to zero.
     */
    public static StressTestResult stressTest(BigDecimal cashUsd, BigDecimal cryptoUsd) {
        BigDecimal cash = nz(cashUsd).setScale(MONEY, RoundingMode.HALF_UP);
        BigDecimal crypto = nz(cryptoUsd).setScale(MONEY, RoundingMode.HALF_UP);
        BigDecimal current = cash.add(crypto);

        List<StressScenario> scenarios = new ArrayList<>(STRESS_DROPS.size());
        for (BigDecimal drop : STRESS_DROPS) {
            BigDecimal shockedCrypto = crypto
                    .multiply(BigDecimal.ONE.subtract(drop.movePointLeft(2)))
                    .setScale(MONEY, RoundingMode.HALF_UP);
            BigDecimal scenarioValue = cash.add(shockedCrypto);
            scenarios.add(new StressScenario(drop, scenarioValue,
                    current.subtract(scenarioValue).setScale(MONEY, RoundingMode.HALF_UP)));
        }
        return new StressTestResult(current, cash, crypto, List.copyOf(scenarios));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
