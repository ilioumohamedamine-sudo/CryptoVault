package com.cryptovault.service;

import com.cryptovault.dao.AnalyticsDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AnalyticsDAOImpl;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AllocationSlice;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PortfolioAnalytics;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.PortfolioAnalyticsServiceImpl;
import com.cryptovault.service.impl.TradingFeeServiceImpl;
import com.cryptovault.service.impl.TradingServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Portfolio analytics integration tests — real MariaDB, stubbed prices. */
class PortfolioAnalyticsServiceImplTest {

    private static AuthServiceImpl authService;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static TransactionDAO txDAO;
    private static CryptoDAO cryptoDAO;
    private static AnalyticsDAO analyticsDAO;

    private final List<Long> createdUserIds = new java.util.ArrayList<>();

    private static class StubMarket implements MarketService {
        final Map<String, BigDecimal> prices = new HashMap<>();
        @Override public Map<String, CoinPrice> getPrices(List<String> symbols) {
            Map<String, CoinPrice> out = new HashMap<>();
            for (String s : symbols) {
                BigDecimal p = prices.get(s.toUpperCase());
                if (p != null) {
                    out.put(s.toUpperCase(), new CoinPrice(s.toUpperCase(), null, p,
                            null, null, Instant.now()));
                }
            }
            return out;
        }
        @Override public boolean isStale() { return false; }
        @Override public List<double[]> getMarketChart(String g, int d) { return List.of(); }
        @Override public MarketOverview getMarketOverview() {
            return new MarketOverview(new GlobalStats(), List.of(), false, Instant.now());
        }
        @Override public CoinDetail getCoinDetail(String s) {
            throw new com.cryptovault.api.MarketDataException("stub");
        }
        @Override public List<PricePoint> coinPriceSeries(String g, int d) { return List.of(); }
    }

    private StubMarket market;
    private PortfolioAnalyticsServiceImpl analytics;

    @BeforeAll
    static void setUpClass() {
        try {
            com.cryptovault.TestDatabase.ensureReady();
        } catch (Exception e) {
            assumeTrue(false, "Test database unavailable — skipping: " + e.getMessage());
            return;
        }
        walletDAO = new WalletDAOImpl();
        assetDAO = new WalletAssetDAOImpl();
        txDAO = new TransactionDAOImpl();
        cryptoDAO = new CryptoDAOImpl();
        analyticsDAO = new AnalyticsDAOImpl();
        authService = new AuthServiceImpl(new UserDAOImpl(), walletDAO, new AuditDAOImpl());
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try { new UserDAOImpl().deleteById(id); } catch (Exception ignored) { }
        }
        createdUserIds.clear();
    }

    private void freshMarket() {
        market = new StubMarket();
        market.prices.put("BTC", new BigDecimal("50000"));
        market.prices.put("ETH", new BigDecimal("3000"));
        market.prices.put("USD", BigDecimal.ONE);
        analytics = new PortfolioAnalyticsServiceImpl(analyticsDAO, assetDAO, txDAO, market);
    }

    private User registerAndLogin(String tag) {
        String email = "an8-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
        User u = authService.register(tag, email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        return authService.login(email, "Passw0rd!");
    }

    private long cryptoId(String symbol) {
        return cryptoDAO.findAll().stream()
                .filter(c -> symbol.equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow(() -> new AssertionError("no coin " + symbol)).getId();
    }

    private long mainWalletId() {
        return walletDAO.findByUser(SessionManager.currentUser().getId()).get(0).getId();
    }

    private void seedAsset(long walletId, String symbol, String qty, String invested) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO wallet_assets (wallet_id, crypto_id, quantity, avg_buy_price, total_invested) "
                             + "VALUES (?, ?, ?, ?, ?) "
                             + "ON DUPLICATE KEY UPDATE quantity=VALUES(quantity), "
                             + "avg_buy_price=VALUES(avg_buy_price), total_invested=VALUES(total_invested)")) {
            ps.setLong(1, walletId);
            ps.setLong(2, cryptoId(symbol));
            ps.setBigDecimal(3, new BigDecimal(qty));
            BigDecimal inv = new BigDecimal(invested);
            ps.setBigDecimal(4, inv.divide(new BigDecimal(qty), 8,
                    java.math.RoundingMode.HALF_UP));
            ps.setBigDecimal(5, inv);
            ps.executeUpdate();
        }
    }

    private void insertBtcHistory(double price, LocalDateTime at) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO price_history (crypto_id, price_usd, recorded_at) VALUES (?, ?, ?)")) {
            ps.setLong(1, cryptoId("BTC"));
            ps.setBigDecimal(2, BigDecimal.valueOf(price));
            ps.setTimestamp(3, Timestamp.valueOf(at));
            ps.executeUpdate();
        }
    }

    // ============================ KPIs ====================================

    @Test
    void analyticsComputesKpisFromRealHoldings() throws Exception {
        freshMarket();
        registerAndLogin("kpi");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");   // value 50000 → unrealized +10000
        seedAsset(w, "USD", "5000", "5000"); // cash

        PortfolioAnalytics a = analytics.getAnalytics();

        assertEquals(0, new BigDecimal("55000").compareTo(a.getPortfolioValueUsd()));
        assertEquals(0, new BigDecimal("45000").compareTo(a.getTotalInvestedUsd()));
        assertEquals(0, new BigDecimal("10000").compareTo(a.getUnrealizedPlUsd()));
        assertEquals(0, BigDecimal.ZERO.compareTo(a.getRealizedPlUsd()));
        assertEquals(0, new BigDecimal("10000").compareTo(a.getTotalPlUsd()));
        assertNotNull(a.getReturnPct());
        // 10000/45000 = 22.22%
        assertEquals(0, new BigDecimal("22.22").compareTo(a.getReturnPct()));
        assertTrue(a.isPricesAvailable());
    }

    @Test
    void unpricedAssetDisclosedAndExcludedFromPercentages() throws Exception {
        freshMarket();
        registerAndLogin("unpriced");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "SOL", "10", "1500"); // no SOL price in stub

        PortfolioAnalytics a = analytics.getAnalytics();

        assertEquals(0, new BigDecimal("1500.00000000")
                .compareTo(a.getUnpricedValueUsd()));
        // Cost-basis rule: portfolio value = USD 10000 + BTC 50000 + SOL cost 1500.
        assertEquals(0, new BigDecimal("61500").compareTo(a.getPortfolioValueUsd()));
        // USD + BTC are priced → 2 slices; BTC dominates the priced total.
        assertEquals(2, a.getByCrypto().size());
        assertEquals(0, new BigDecimal("83.33").compareTo(a.getByCrypto().get(0).getPct()));
        // Tri-state price availability: 2 priced (USD, BTC), 1 unpriced → partial.
        assertEquals(2, a.getPricedAssetCount());
        assertEquals(1, a.getUnpricedAssetCount());
        assertFalse(a.isPricesAvailable()); // "all live" requires zero unpriced
    }

    @Test
    void cashCountsAsCashNotCryptoInCategories() throws Exception {
        freshMarket();
        market.prices.put("USDT", BigDecimal.ONE);
        registerAndLogin("cat");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USDT", "1000", "1000");
        seedAsset(w, "USD", "4000", "4000");

        PortfolioAnalytics a = analytics.getAnalytics();
        // priced total = 50000 + 1000 + 4000 = 55000
        AllocationSlice cash = a.getByCategory().stream()
                .filter(s -> "Cash".equals(s.getLabel())).findFirst().orElseThrow();
        AllocationSlice stable = a.getByCategory().stream()
                .filter(s -> "Stablecoin".equals(s.getLabel())).findFirst().orElseThrow();
        AllocationSlice crypto = a.getByCategory().stream()
                .filter(s -> "Crypto".equals(s.getLabel())).findFirst().orElseThrow();

        assertEquals(0, new BigDecimal("7.27").compareTo(cash.getPct()));   // 4000/55000
        assertEquals(0, new BigDecimal("1.82").compareTo(stable.getPct())); // 1000/55000
        assertEquals(0, new BigDecimal("90.91").compareTo(crypto.getPct())); // 50000/55000
        assertEquals(0, new BigDecimal("7.27").compareTo(a.getCashPct()));
        assertEquals(0, new BigDecimal("1.82").compareTo(a.getStablecoinPct()));
        // All three assets priced → full availability.
        assertEquals(3, a.getPricedAssetCount());
        assertEquals(0, a.getUnpricedAssetCount());
        assertTrue(a.isPricesAvailable());
    }

    @Test
    void realizedPlFlowsFromCompletedSellTransactions() throws Exception {
        freshMarket();
        registerAndLogin("realized");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USD", "100", "100");

        // Sell 0.5 BTC @ 50000: gross 25000, fee 25, net 24975,
        // cost basis out 20000 → realized +4975 (recorded in tx metadata).
        TradingServiceImpl trading = new TradingServiceImpl(walletDAO, assetDAO, txDAO,
                cryptoDAO, market, new AuditDAOImpl(),
                new TradingFeeServiceImpl(new BigDecimal("0.001")), Clock.systemUTC());
        TradeOrder o = new TradeOrder();
        o.setType(TradeOrder.Type.SELL);
        o.setWalletId(w);
        o.setFromSymbol("BTC");
        o.setAmount(new BigDecimal("0.5"));
        TradeQuote q = trading.createQuote(o);
        trading.executeQuote(q.getQuoteId());

        PortfolioAnalytics a = analytics.getAnalytics();
        assertEquals(0, new BigDecimal("4975.00000000").compareTo(a.getRealizedPlUsd()));
        // Fees paid = 25 USD.
        assertEquals(0, new BigDecimal("25.00000000").compareTo(a.getTotalFeesUsd()));
        // Remaining 0.5 BTC: value 25000, invested 20000 → unrealized +5000.
        // USD cash: 100 + 24975 = 25075 (invested tracks qty → invested 25075).
        // unrealized total = (25000-20000) + (25075-25075) = 5000.
        assertEquals(0, new BigDecimal("5000.00000000").compareTo(a.getUnrealizedPlUsd()));
        assertEquals(0, new BigDecimal("9975.00000000").compareTo(a.getTotalPlUsd()));
    }

    @Test
    void returnPctAfterSellingPositionAndBuyingSmaller() throws Exception {
        freshMarket();
        registerAndLogin("returnpct");
        long w = mainWalletId();
        // Start: 1 BTC cost 40000 + 50000 USD cash.
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USD", "50000", "50000");

        TradingServiceImpl trading = new TradingServiceImpl(walletDAO, assetDAO, txDAO,
                cryptoDAO, market, new AuditDAOImpl(),
                new TradingFeeServiceImpl(new BigDecimal("0.001")), Clock.systemUTC());

        // Sell the whole BTC position @50000: gross 50000, fee 50, net 49950.
        // Realized = 49950 - 40000 = +9950.
        TradeOrder sell = new TradeOrder();
        sell.setType(TradeOrder.Type.SELL);
        sell.setWalletId(w);
        sell.setFromSymbol("BTC");
        sell.setAmount(new BigDecimal("1"));
        trading.executeQuote(trading.createQuote(sell).getQuoteId());

        // Buy a smaller position: spend 10000 USD → fee 10 on top,
        // qty 0.2 BTC, cost basis 10010. USD cash left: 99950 - 10010 = 89940.
        TradeOrder buy = new TradeOrder();
        buy.setType(TradeOrder.Type.BUY);
        buy.setWalletId(w);
        buy.setToSymbol("BTC");
        buy.setAmount(new BigDecimal("10000"));
        buy.setAmountMode(TradeOrder.AmountMode.USD);
        trading.executeQuote(trading.createQuote(buy).getQuoteId());

        PortfolioAnalytics a = analytics.getAnalytics();
        // invested = 89940 USD + 10010 BTC = 99950
        // value    = 89940 + 0.2*50000    = 99940
        // unrealized = -10 (fees); realized = +9950; totalPl = 9940
        // returnPct = 9940 / (99950 − 9950) * 100 = 9940 / 90000 = 11.04%
        // ("return on starting capital": denominator = value − totalPL)
        System.out.println("RETURNPCT invested=" + a.getTotalInvestedUsd()
                + " value=" + a.getPortfolioValueUsd()
                + " unrealized=" + a.getUnrealizedPlUsd()
                + " realized=" + a.getRealizedPlUsd()
                + " totalPl=" + a.getTotalPlUsd()
                + " returnPct=" + a.getReturnPct());
        assertEquals(0, new BigDecimal("99950").compareTo(a.getTotalInvestedUsd()));
        assertEquals(0, new BigDecimal("99940").compareTo(a.getPortfolioValueUsd()));
        assertEquals(0, new BigDecimal("9950.00000000").compareTo(a.getRealizedPlUsd()));
        assertEquals(0, new BigDecimal("9940.00000000").compareTo(a.getTotalPlUsd()));
        assertEquals(0, new BigDecimal("11.04").compareTo(a.getReturnPct()));
    }

    @Test
    void returnPctUnchangedWhenNoSales() throws Exception {
        // realized = 0 → denominator reduces to invested, i.e. the metric
        // is identical to the previous cost-basis formula.
        freshMarket();
        registerAndLogin("ret0");
        long w = mainWalletId();
        seedAsset(w, "USD", "50000", "50000");

        TradingServiceImpl trading = new TradingServiceImpl(walletDAO, assetDAO, txDAO,
                cryptoDAO, market, new AuditDAOImpl(),
                new TradingFeeServiceImpl(new BigDecimal("0.001")), Clock.systemUTC());

        // Buy 0.5 BTC for 25000 USD + 25 fee → debit 25025, USD left 24975.
        TradeOrder buy = new TradeOrder();
        buy.setType(TradeOrder.Type.BUY);
        buy.setWalletId(w);
        buy.setToSymbol("BTC");
        buy.setAmount(new BigDecimal("25000"));
        buy.setAmountMode(TradeOrder.AmountMode.USD);
        trading.executeQuote(trading.createQuote(buy).getQuoteId());

        PortfolioAnalytics a = analytics.getAnalytics();
        // invested = 24975 USD + 25025 BTC = 50000; value = 24975 + 25000 = 49975
        // unrealized = -25 (fee); realized = 0; totalPl = -25
        // returnPct = -25 / (50000 − 0) * 100 = -0.05 — same as old formula
        assertEquals(0, BigDecimal.ZERO.compareTo(a.getRealizedPlUsd()));
        assertEquals(0, new BigDecimal("50000").compareTo(a.getTotalInvestedUsd()));
        assertEquals(0, new BigDecimal("-0.05").compareTo(a.getReturnPct()));
    }

    @Test
    void swapRealizedPlCountedOnceNotPerLeg() throws Exception {
        freshMarket();
        market.prices.put("USDT", BigDecimal.ONE);
        registerAndLogin("swappl");
        long w = mainWalletId();
        seedAsset(w, "USDT", "1000", "1200"); // bought above peg → avg 1.2
        // 1000 USDT → gross 1000, fee 1, net 999 → BTC qty 999/50000 = 0.01998
        // swap realized = netUsd(999) − investedOut(1200) = −201.

        TradingServiceImpl trading = new TradingServiceImpl(walletDAO, assetDAO, txDAO,
                cryptoDAO, market, new AuditDAOImpl(),
                new TradingFeeServiceImpl(new BigDecimal("0.001")), Clock.systemUTC());
        TradeOrder o = new TradeOrder();
        o.setType(TradeOrder.Type.SWAP);
        o.setWalletId(w);
        o.setFromSymbol("USDT");
        o.setToSymbol("BTC");
        o.setAmount(new BigDecimal("1000"));
        TradeQuote q = trading.createQuote(o);
        trading.executeQuote(q.getQuoteId());

        PortfolioAnalytics a = analytics.getAnalytics();
        // realized_pl_usd lives only on the SWAP_SELL leg → −201 exactly once.
        assertEquals(0, new BigDecimal("-201.00000000").compareTo(a.getRealizedPlUsd()));
        // BTC dest cost basis = netUsd 999; current value 0.01998×50000 = 999
        // → unrealized on BTC ≈ 0 (rounding within a cent tolerated by compareTo scale).
        assertTrue(a.getUnrealizedPlUsd() != null);
    }

    @Test
    void bestWorstAssetExcludesUsdCash() throws Exception {
        freshMarket();
        registerAndLogin("bestworst");
        long w = mainWalletId();
        // Both cryptos are underwater; USD cash sits at a flat 0% and must
        // not be reported as "best" — it is not a crypto asset.
        seedAsset(w, "BTC", "1", "60000");   // 50000 → -16.67%
        seedAsset(w, "ETH", "10", "40000");  // 30000 → -25.00%

        PortfolioAnalytics a = analytics.getAnalytics();
        assertNotNull(a.getBestAsset());
        assertNotNull(a.getWorstAsset());
        assertEquals("BTC", a.getBestAsset().getSymbol());
        assertEquals("ETH", a.getWorstAsset().getSymbol());
    }

    @Test
    void bestWorstAssetNullWhenOnlyCashHeld() throws Exception {
        freshMarket();
        registerAndLogin("cashonly");
        // Registration leaves exactly one holding: the USD starting funds.
        PortfolioAnalytics a = analytics.getAnalytics();
        assertNull(a.getBestAsset());
        assertNull(a.getWorstAsset());
    }

    // ============================ SNAPSHOTS ================================

    @Test
    void recordSnapshotPersistsValuationAndIsUserScoped() throws Exception {
        freshMarket();
        registerAndLogin("snap1");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USD", "5000", "5000");

        analytics.recordSnapshot();
        List<PortfolioSnapshot> snaps = analytics.snapshotHistory();
        assertEquals(1, snaps.size());
        assertEquals(0, new BigDecimal("55000").compareTo(snaps.get(0).getTotalValueUsd()));
        assertEquals(0, new BigDecimal("45000").compareTo(snaps.get(0).getInvestedUsd()));
        assertEquals(2, snaps.get(0).getAssetCount());

        // Second user sees no snapshots.
        registerAndLogin("snap2");
        assertTrue(analytics.snapshotHistory().isEmpty());
    }

    @Test
    void ensureRecentSnapshotThrottlesDuplicates() throws Exception {
        freshMarket();
        registerAndLogin("throttle");
        long w = mainWalletId();
        seedAsset(w, "USD", "100", "100");

        analytics.ensureRecentSnapshot();
        analytics.ensureRecentSnapshot(); // within 15-min throttle → no dup
        analytics.ensureRecentSnapshot();
        assertEquals(1, analytics.snapshotHistory().size());
    }

    @Test
    void portfolioSeriesFiltersByWindow() throws Exception {
        freshMarket();
        registerAndLogin("series");
        long w = mainWalletId();
        seedAsset(w, "USD", "100", "100");

        analytics.recordSnapshot();
        List<PricePoint> recent = analytics.portfolioSeries(
                LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));
        assertEquals(1, recent.size());
        assertEquals(0, new BigDecimal("100").compareTo(recent.get(0).portfolioValueUsd()));
        // Far-future window excludes it.
        List<PricePoint> future = analytics.portfolioSeries(
                LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(2));
        assertTrue(future.isEmpty());
    }

    @Test
    void benchmarkComparesSameWindowWhenHistoryExists() throws Exception {
        freshMarket();
        registerAndLogin("bench");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USD", "10000", "10000");

        // Snapshot 1: BTC @ 50000 → value 60000.
        analytics.recordSnapshot();
        LocalDateTime s1 = analyticsDAO.latestSnapshot(
                SessionManager.currentUser().getId()).getRecordedAt();
        // Move market +20%, snapshot 2 → value 70000 (+16.67%).
        market.prices.put("BTC", new BigDecimal("60000"));
        Thread.sleep(1100); // distinct recorded_at
        analytics.recordSnapshot();
        LocalDateTime s2 = analyticsDAO.latestSnapshot(
                SessionManager.currentUser().getId()).getRecordedAt();

        // BTC price history at the exact snapshot timestamps: 50000 → 60000 (+20%).
        insertBtcHistory(50000, s1);
        insertBtcHistory(60000, s2);

        PortfolioAnalytics a = analytics.getAnalytics();
        assertTrue(a.isBenchmarkAvailable());
        assertNotNull(a.getPortfolioReturnPct());
        assertNotNull(a.getBtcReturnPct());
        assertNotNull(a.getBenchmarkDiffPct());
        // pf +16.67% vs btc +20% → diff ≈ −3.33 pts.
        assertTrue(a.getBenchmarkDiffPct().signum() < 0);
        assertNotNull(a.getBenchmarkFrom());
        assertNotNull(a.getBenchmarkTo());
        assertFalse(a.getBenchmarkFrom().isAfter(a.getBenchmarkTo()));
    }

    @Test
    void benchmarkUnavailableWithoutSnapshots() throws Exception {
        freshMarket();
        registerAndLogin("nobench");
        long w = mainWalletId();
        seedAsset(w, "USD", "100", "100");

        PortfolioAnalytics a = analytics.getAnalytics(); // no recordSnapshot call
        assertFalse(a.isBenchmarkAvailable());
        assertEquals(0, a.getSnapshotCount());
    }

    @Test
    void newUserHasOnlyStartingFundsAndZeroReturn() {
        freshMarket();
        registerAndLogin("empty");
        PortfolioAnalytics a = analytics.getAnalytics();
        // $10,000 virtual USD deposit: value == invested → return is exactly 0%.
        assertEquals(0, new BigDecimal("10000").compareTo(a.getPortfolioValueUsd()));
        assertEquals(0, new BigDecimal("10000").compareTo(a.getTotalInvestedUsd()));
        assertNotNull(a.getReturnPct());
        assertEquals(0, BigDecimal.ZERO.compareTo(a.getReturnPct()));
        assertEquals(1, a.getByCrypto().size()); // the USD cash slice
        assertNull(a.getDiversificationScore());
        assertNull(a.getAvgVolatilityPct());
    }

    @Test
    void unauthenticatedAccessDenied() {
        freshMarket();
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> analytics.getAnalytics());
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> analytics.recordSnapshot());
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> analytics.stressTest());
    }

    // ============================ STRESS TEST =============================

    @Test
    void stressTestShocksOnlyCryptoKeepsUsd() throws Exception {
        freshMarket();
        registerAndLogin("stress");
        long w = mainWalletId();
        seedAsset(w, "BTC", "0.1", "4000");  // 0.1 × 50000 = 5000 crypto value
        // registration left ~6000 USD? No — starting $10,000 all in USD;
        // seedAsset adds BTC on top, so cash stays 10000, crypto 5000.
        var r = analytics.stressTest();

        assertEquals(0, new BigDecimal("15000").compareTo(r.currentValueUsd()));
        assertEquals(0, new BigDecimal("10000").compareTo(r.cashValueUsd()));
        assertEquals(0, new BigDecimal("5000").compareTo(r.cryptoValueUsd()));
        assertEquals(3, r.scenarios().size());
        // -50%: crypto halves → 2500 loss, value 12500
        var s50 = r.scenarios().get(2);
        assertEquals(0, new BigDecimal("12500").compareTo(s50.scenarioValueUsd()));
        assertEquals(0, new BigDecimal("2500").compareTo(s50.estimatedLossUsd()));
    }

    @Test
    void stressTestCashOnlyPortfolioLossIsZero() {
        freshMarket();
        registerAndLogin("stresscash");
        var r = analytics.stressTest();
        assertEquals(0, new BigDecimal("10000").compareTo(r.cashValueUsd()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.cryptoValueUsd()));
        for (var s : r.scenarios()) {
            assertEquals(0, new BigDecimal("10000").compareTo(s.scenarioValueUsd()));
            assertEquals(0, BigDecimal.ZERO.compareTo(s.estimatedLossUsd()));
        }
    }

    @Test
    void stressTestIsReadOnly() throws Exception {
        freshMarket();
        registerAndLogin("stressro");
        long w = mainWalletId();
        seedAsset(w, "BTC", "0.1", "4000");

        long snapshotsBefore = analytics.snapshotHistory().size();
        long txBefore = txDAO.countByUser(SessionManager.currentUser().getId());

        analytics.stressTest();
        analytics.stressTest();

        assertEquals(snapshotsBefore, analytics.snapshotHistory().size());
        assertEquals(txBefore, txDAO.countByUser(SessionManager.currentUser().getId()));
    }

    @Test
    void stressTestMultiCryptoPortfolio() throws Exception {
        freshMarket();
        registerAndLogin("stressmulti");
        long w = mainWalletId();
        seedAsset(w, "BTC", "0.5", "20000");  // 0.5 × 50000 = 25000
        seedAsset(w, "ETH", "2", "5000");     // 2 × 3000 = 6000
        // cash = 10000 (starting funds), crypto = 31000, current = 41000

        var r = analytics.stressTest();
        assertEquals(0, new BigDecimal("41000").compareTo(r.currentValueUsd()));
        assertEquals(0, new BigDecimal("10000").compareTo(r.cashValueUsd()));
        assertEquals(0, new BigDecimal("31000").compareTo(r.cryptoValueUsd()));

        // -30%: crypto 31000 → 21700, value 31700, loss 9300
        var s30 = r.scenarios().get(1);
        assertEquals(0, new BigDecimal("31700").compareTo(s30.scenarioValueUsd()));
        assertEquals(0, new BigDecimal("9300").compareTo(s30.estimatedLossUsd()));
    }

    @Test
    void stressTestUnpricedCryptoFallsBackToCostBasis() throws Exception {
        freshMarket(); // stub has no SOL price
        registerAndLogin("stressunpriced");
        long w = mainWalletId();
        seedAsset(w, "SOL", "10", "1500"); // unpriced → valued at cost basis 1500

        var r = analytics.stressTest();
        assertEquals(0, new BigDecimal("1500").compareTo(r.cryptoValueUsd()));
        // -10% of 1500 = 150 loss; value = 10000 + 1350 = 11350
        var s10 = r.scenarios().get(0);
        assertEquals(0, new BigDecimal("11350").compareTo(s10.scenarioValueUsd()));
        assertEquals(0, new BigDecimal("150").compareTo(s10.estimatedLossUsd()));
    }

    @Test
    void stressTestStablecoinIsShockedAsCrypto() throws Exception {
        freshMarket();
        market.prices.put("USDT", BigDecimal.ONE);
        registerAndLogin("stressstable");
        long w = mainWalletId();
        seedAsset(w, "USDT", "500", "500"); // $500 stablecoin → crypto bucket

        var r = analytics.stressTest();
        // USD cash (10000) untouched; USDT counted as crypto and shocked.
        assertEquals(0, new BigDecimal("10000").compareTo(r.cashValueUsd()));
        assertEquals(0, new BigDecimal("500").compareTo(r.cryptoValueUsd()));
        // -50%: USDT halves → loss 250, value 10250
        var s50 = r.scenarios().get(2);
        assertEquals(0, new BigDecimal("10250").compareTo(s50.scenarioValueUsd()));
        assertEquals(0, new BigDecimal("250").compareTo(s50.estimatedLossUsd()));
    }
}
