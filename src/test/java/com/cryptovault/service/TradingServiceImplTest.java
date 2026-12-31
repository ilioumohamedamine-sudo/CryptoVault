package com.cryptovault.service;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.TradeResult;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.TradingFeeServiceImpl;
import com.cryptovault.service.impl.TradingServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Trading engine integration tests — real MariaDB, stubbed market prices. */
class TradingServiceImplTest {

    private static AuthServiceImpl authService;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static TransactionDAO txDAO;
    private static CryptoDAO cryptoDAO;

    private final List<Long> createdUserIds = new java.util.ArrayList<>();

    /** Mutable market stub — prices map is editable mid-test. */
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

    private static class MutableClock extends Clock {
        private Instant instant;
        MutableClock(Instant i) { instant = i; }
        void advanceSeconds(long s) { instant = instant.plusSeconds(s); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }

    private StubMarket market;
    private MutableClock clock;
    private TradingServiceImpl svcInstance;

    private TradingServiceImpl service() {
        if (svcInstance == null) {
            svcInstance = new TradingServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                    market, new AuditDAOImpl(),
                    new TradingFeeServiceImpl(new BigDecimal("0.001")), clock);
        }
        return svcInstance;
    }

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
        market.prices.put("USDT", new BigDecimal("1"));
        clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        svcInstance = null;
    }

    private User registerAndLogin(String tag) {
        String email = "tr7-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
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

    private long usdId() { return cryptoId("USD"); }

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
            ps.setBigDecimal(4, invested != null ? new BigDecimal(invested)
                    : new BigDecimal(qty).multiply(new BigDecimal("1")));
            ps.setBigDecimal(5, new BigDecimal(invested != null ? invested : qty));
            ps.executeUpdate();
        }
    }

    private AssetHolding holding(long walletId, String symbol) {
        return assetDAO.findByWalletId(walletId).stream()
                .filter(h -> h.getCryptoId() == cryptoId(symbol)).findFirst().orElse(null);
    }

    private BigDecimal qtyOf(long walletId, String symbol) {
        AssetHolding h = holding(walletId, symbol);
        return h != null ? h.getQuantity() : BigDecimal.ZERO;
    }

    private TradeOrder order(TradeOrder.Type type, long walletId, String from, String to,
                             String amount, TradeOrder.AmountMode mode) {
        TradeOrder o = new TradeOrder();
        o.setType(type);
        o.setWalletId(walletId);
        o.setFromSymbol(from);
        o.setToSymbol(to);
        o.setAmount(new BigDecimal(amount));
        if (mode != null) o.setAmountMode(mode);
        return o;
    }

    // ============================ BUY =====================================

    @Test
    void buyUsdModeExecutesAndUpdatesBalances() throws Exception {
        freshMarket();
        registerAndLogin("buy1");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradeQuote q = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "1000", TradeOrder.AmountMode.USD));
        // fee = 1000 × 0.001 = 1.00; spendable 999 → qty = 999/50000 = 0.01998
        assertEquals(0, new BigDecimal("1.00000000").compareTo(q.getFeeUsd()));
        assertEquals(0, new BigDecimal("1000.00000000").compareTo(q.getUsdDebit()));

        TradeResult r = service().executeQuote(q.getQuoteId());
        assertEquals(TradeOrder.Type.BUY, r.getType());

        assertEquals(0, new BigDecimal("9000").compareTo(qtyOf(w, "USD")));
        // 999 / 50000 = 0.01998 BTC
        assertEquals(0, new BigDecimal("0.01998").compareTo(qtyOf(w, "BTC")));

        AssetHolding btc = holding(w, "BTC");
        // cost basis = total USD paid INCLUDING the $1 fee (usdDebit = 1000)
        assertEquals(0, new BigDecimal("1000").compareTo(btc.getTotalInvested()));

        // Transaction recorded.
        List<Transaction> txs = txDAO.findByWallet(w, 10);
        assertTrue(txs.stream().anyMatch(t -> "BUY".equals(t.getType())
                && t.getCryptoId() == cryptoId("BTC")));
    }

    @Test
    void buyCoinModeChargesFeeOnTop() throws Exception {
        freshMarket();
        registerAndLogin("buy2");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        // Buy 0.01 BTC @ 50000 = 500 gross; fee 0.5; total 500.5
        TradeQuote q = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "0.01", TradeOrder.AmountMode.CRYPTO));
        assertEquals(0, new BigDecimal("500.50000000").compareTo(q.getUsdDebit()));
        assertEquals(0, new BigDecimal("0.50000000").compareTo(q.getFeeUsd()));

        service().executeQuote(q.getQuoteId());
        assertEquals(0, new BigDecimal("9499.5").compareTo(qtyOf(w, "USD")));
        assertEquals(0, new BigDecimal("0.01").compareTo(qtyOf(w, "BTC")));
    }

    @Test
    void buyRejectsInsufficientFunds() {
        freshMarket();
        registerAndLogin("buy3");
        long w = mainWalletId();
        seedAssetQuietly(w, "USD", "100", "100");

        assertThrows(InsufficientFundsException.class, () ->
                service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                        "1000", TradeOrder.AmountMode.USD)));
    }

    @Test
    void buyExceedingCashBalanceFails() {
        freshMarket();
        registerAndLogin("buy4");
        long w = mainWalletId();
        // New users start with $10,000 virtual USD — a larger buy must fail.
        assertEquals(0, new BigDecimal("10000").compareTo(qtyOf(w, "USD")));
        assertThrows(InsufficientFundsException.class, () ->
                service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                        "20000", TradeOrder.AmountMode.USD)));
    }

    @Test
    void newUserCanBuyWithStartingFunds() throws Exception {
        freshMarket();
        registerAndLogin("buy5");
        long w = mainWalletId();

        // $100 USD-mode buy: fee = 0.10, spendable 99.90 → 0.001998 BTC.
        TradeQuote q = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));
        TradeResult r = service().executeQuote(q.getQuoteId());
        assertEquals(TradeOrder.Type.BUY, r.getType());

        assertEquals(0, new BigDecimal("9900").compareTo(qtyOf(w, "USD")));
        assertTrue(qtyOf(w, "BTC").signum() > 0);

        // The BUY leg joins the registration DEPOSIT in the ledger.
        List<String> types = txDAO.findByWallet(w, 10).stream()
                .map(Transaction::getType).toList();
        assertTrue(types.contains("DEPOSIT"));
        assertTrue(types.contains("BUY"));
    }

    // ============================ SELL ====================================

    @Test
    void sellExecutesAndCreditsUsdNet() throws Exception {
        freshMarket();
        registerAndLogin("sell1");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000"); // avg buy 40000
        seedAsset(w, "USD", "100", "100");

        // Sell 0.5 BTC @ 50000 → gross 25000, fee 25, net 24975
        TradeQuote q = service().createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                "0.5", null));
        assertEquals(0, new BigDecimal("25000.00000000").compareTo(q.getGrossUsd()));
        assertEquals(0, new BigDecimal("25.00000000").compareTo(q.getFeeUsd()));
        assertEquals(0, new BigDecimal("24975.00000000").compareTo(q.getUsdCredit()));
        // realized PL = 24975 − 0.5×40000 = 4975
        assertEquals(0, new BigDecimal("4975.00000000").compareTo(q.getRealizedPlUsd()));

        TradeResult r = service().executeQuote(q.getQuoteId());
        assertEquals(0, new BigDecimal("4975.00000000").compareTo(r.getRealizedPlUsd()));

        assertEquals(0, new BigDecimal("0.5").compareTo(qtyOf(w, "BTC")));
        assertEquals(0, new BigDecimal("25075").compareTo(qtyOf(w, "USD"))); // 100 + 24975

        // Remaining BTC keeps half the cost basis.
        AssetHolding btc = holding(w, "BTC");
        assertEquals(0, new BigDecimal("20000").compareTo(btc.getTotalInvested()));
    }

    @Test
    void sellRejectsInsufficientQuantity() throws Exception {
        freshMarket();
        registerAndLogin("sell2");
        long w = mainWalletId();
        seedAsset(w, "BTC", "0.1", "4000");

        assertThrows(InsufficientFundsException.class, () ->
                service().createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                        "0.5", null)));
    }

    @Test
    void sellAllZeroesCostBasis() throws Exception {
        freshMarket();
        registerAndLogin("sell3");
        long w = mainWalletId();
        seedAsset(w, "ETH", "2", "6000"); // avg 3000

        TradeQuote q = service().createQuote(order(TradeOrder.Type.SELL, w, "ETH", null,
                "2", null));
        service().executeQuote(q.getQuoteId());

        assertEquals(0, qtyOf(w, "ETH").compareTo(BigDecimal.ZERO));
        AssetHolding eth = holding(w, "ETH");
        assertTrue(eth == null || eth.getTotalInvested().signum() == 0);
    }

    // ============================ SWAP ====================================

    @Test
    void swapConvertsCryptoToCrypto() throws Exception {
        freshMarket();
        registerAndLogin("swap1");
        long w = mainWalletId();
        seedAsset(w, "USDT", "1000", "1000"); // avg 1

        // 1000 USDT @1 = 1000 USD value; fee 1 → 999 / 50000 = 0.01998 BTC
        TradeQuote q = service().createQuote(order(TradeOrder.Type.SWAP, w, "USDT", "BTC",
                "1000", null));
        assertEquals(0, new BigDecimal("1.00000000").compareTo(q.getFeeUsd()));
        assertEquals(0, new BigDecimal("0.01998").compareTo(q.getDestQuantity()));

        service().executeQuote(q.getQuoteId());

        assertEquals(0, qtyOf(w, "USDT").compareTo(BigDecimal.ZERO));
        assertTrue(qtyOf(w, "BTC").signum() > 0);

        // Both transaction legs exist, sharing trade group via metadata.
        List<Transaction> txs = txDAO.findByWallet(w, 10);
        assertTrue(txs.stream().anyMatch(t -> "SWAP_SELL".equals(t.getType())));
        assertTrue(txs.stream().anyMatch(t -> "SWAP_BUY".equals(t.getType())));
        Transaction buy = txs.stream().filter(t -> "SWAP_BUY".equals(t.getType()))
                .findFirst().orElseThrow();
        assertEquals(cryptoId("USDT"), buy.getCounterCryptoId());
        // Fee rides on the buy leg only.
        assertEquals(0, new BigDecimal("1.00000000").compareTo(buy.getFeeAmount()));
        Transaction sell = txs.stream().filter(t -> "SWAP_SELL".equals(t.getType()))
                .findFirst().orElseThrow();
        assertEquals(0, BigDecimal.ZERO.compareTo(sell.getFeeAmount()));
    }

    @Test
    void swapRejectsSameAsset() {
        freshMarket();
        registerAndLogin("swap2");
        long w = mainWalletId();
        seedAssetQuietly(w, "BTC", "1", "40000");
        assertThrows(ValidationException.class, () ->
                service().createQuote(order(TradeOrder.Type.SWAP, w, "BTC", "BTC",
                        "0.1", null)));
    }

    @Test
    void swapRejectsInsufficientSource() {
        freshMarket();
        registerAndLogin("swap3");
        long w = mainWalletId();
        seedAssetQuietly(w, "USDT", "10", "10");
        assertThrows(InsufficientFundsException.class, () ->
                service().createQuote(order(TradeOrder.Type.SWAP, w, "USDT", "BTC",
                        "100", null)));
    }

    // ============================ QUOTES ==================================

    @Test
    void expiredQuoteIsRejected() throws Exception {
        freshMarket();
        registerAndLogin("exp1");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        TradeQuote q = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));

        clock.advanceSeconds(61); // TTL = 60s
        assertThrows(QuoteExpiredException.class, () -> svc.executeQuote(q.getQuoteId()));
        // Balance untouched.
        assertEquals(0, new BigDecimal("10000").compareTo(qtyOf(w, "USD")));
    }

    @Test
    void priceDriftBeyondToleranceRejected() throws Exception {
        freshMarket();
        registerAndLogin("drift");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        TradeQuote q = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));

        market.prices.put("BTC", new BigDecimal("60000")); // +20% > 0.5% tolerance
        assertThrows(PriceChangedException.class, () -> svc.executeQuote(q.getQuoteId()));
        assertEquals(0, new BigDecimal("10000").compareTo(qtyOf(w, "USD")));
    }

    @Test
    void smallDriftWithinToleranceExecutes() throws Exception {
        freshMarket();
        registerAndLogin("drift2");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        TradeQuote q = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));

        market.prices.put("BTC", new BigDecimal("50100")); // +0.2% < 0.5%
        assertDoesNotThrow(() -> svc.executeQuote(q.getQuoteId()));
    }

    @Test
    void missingPriceBlocksQuote() {
        freshMarket();
        market.prices.remove("BTC");
        registerAndLogin("nopx");
        long w = mainWalletId();
        seedAssetQuietly(w, "USD", "1000", "1000");
        assertThrows(ValidationException.class, () ->
                service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                        "100", TradeOrder.AmountMode.USD)));
    }

    @Test
    void quoteCannotExecuteTwice() throws Exception {
        freshMarket();
        registerAndLogin("dup");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        TradeQuote q = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));
        svc.executeQuote(q.getQuoteId());
        assertThrows(IllegalStateException.class, () -> svc.executeQuote(q.getQuoteId()));
        // Only one debit happened.
        assertEquals(0, new BigDecimal("9900").compareTo(qtyOf(w, "USD")));
    }

    @Test
    void unknownQuoteRejected() {
        freshMarket();
        registerAndLogin("uq");
        assertThrows(ValidationException.class,
                () -> service().executeQuote(UUID.randomUUID().toString()));
    }

    // ============================ SECURITY ================================

    @Test
    void crossUserWalletRejected() throws Exception {
        freshMarket();
        User a = registerAndLogin("ownA");
        String emailA = a.getEmail();
        long wa = mainWalletId();
        seedAsset(wa, "USD", "10000", "10000");
        TradingServiceImpl svcA = service();
        TradeQuote qa = svcA.createQuote(order(TradeOrder.Type.BUY, wa, null, "BTC",
                "100", TradeOrder.AmountMode.USD));

        registerAndLogin("ownB"); // session = B now
        TradingServiceImpl svcB = service();
        // B cannot quote against A's wallet.
        assertThrows(AccessDeniedException.class, () ->
                svcB.createQuote(order(TradeOrder.Type.BUY, wa, null, "BTC",
                        "100", TradeOrder.AmountMode.USD)));
        // B cannot execute A's quote either — wallet ownership re-checked in tx.
        assertThrows(AccessDeniedException.class, () -> svcA.executeQuote(qa.getQuoteId()));
        // A's USD balance untouched.
        SessionManager.logout();
        authService.login(emailA, "Passw0rd!");
        assertEquals(0, new BigDecimal("10000").compareTo(qtyOf(wa, "USD")));
    }

    @Test
    void validationRejectsBadOrders() {
        freshMarket();
        registerAndLogin("val");
        long w = mainWalletId();
        seedAssetQuietly(w, "USD", "1000", "1000");

        TradingServiceImpl svc = service();
        assertFalse(svc.validate(order(TradeOrder.Type.BUY, w, null, "BTC",
                "-5", TradeOrder.AmountMode.USD)).valid());
        assertFalse(svc.validate(order(TradeOrder.Type.BUY, w, null, "FAKE",
                "10", TradeOrder.AmountMode.USD)).valid());
        assertFalse(svc.validate(order(TradeOrder.Type.SELL, w, "USD", null,
                "10", null)).valid()); // cannot sell cash as crypto leg? actually USD sell → treated as crypto
        assertFalse(svc.validate(null).valid());
    }

    // ============================ CONCURRENCY =============================

    // ============================ COST BASIS / REALIZED P/L ================

    @Test
    void buyFeeIsIncludedInCostBasis() throws Exception {
        freshMarket();
        registerAndLogin("feeBasis");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        // $1000 buy → fee $1 → qty 0.01998, cost basis must be $1000 (incl fee).
        TradeQuote q = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "1000", TradeOrder.AmountMode.USD));
        service().executeQuote(q.getQuoteId());

        AssetHolding btc = holding(w, "BTC");
        assertEquals(0, new BigDecimal("1000").compareTo(btc.getTotalInvested()));
        // avg buy = 1000 / 0.01998 ≈ 50050.05...
        assertTrue(btc.getAvgBuyPrice().compareTo(new BigDecimal("50000")) > 0);
    }

    @Test
    void repeatedBuysAccumulateCostBasis() throws Exception {
        freshMarket();
        registerAndLogin("repBuy");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        for (int i = 0; i < 2; i++) {
            TradeQuote q = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                    "500", TradeOrder.AmountMode.USD));
            service().executeQuote(q.getQuoteId());
        }
        AssetHolding btc = holding(w, "BTC");
        // 2 × $500 debit = $1000 invested.
        assertEquals(0, new BigDecimal("1000").compareTo(btc.getTotalInvested()));
        assertEquals(0, new BigDecimal("9000").compareTo(qtyOf(w, "USD"))); // 10000 − 2×500
        // avg buy ≈ 50050 (fee-inclusive), qty = 2 × (499/50000) = 0.01996
        assertTrue(btc.getAvgBuyPrice().compareTo(new BigDecimal("50000")) > 0);
    }

    @Test
    void fullSellRealizesLossWhenFeesExceedGain() throws Exception {
        freshMarket();
        registerAndLogin("feeLoss");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        // Buy $1000 of BTC, immediately sell all at same price.
        TradeQuote bq = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "1000", TradeOrder.AmountMode.USD));
        service().executeQuote(bq.getQuoteId());
        BigDecimal btcQty = qtyOf(w, "BTC");

        TradeQuote sq = service().createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                btcQty.toPlainString(), null));
        TradeResult r = service().executeQuote(sq.getQuoteId());

        // Sell: gross = qty×50000 = 999, fee ≈ 0.999, net ≈ 998.001.
        // Cost basis = 1000 → realized ≈ −1.999 (fees make the round-trip a loss).
        assertTrue(r.getRealizedPlUsd().signum() < 0,
                "expected realized loss, got " + r.getRealizedPlUsd());
        assertEquals(0, qtyOf(w, "BTC").compareTo(BigDecimal.ZERO));
    }

    @Test
    void sellRealizedPlUsesExecutionTimeCostBasis() throws Exception {
        freshMarket();
        registerAndLogin("staleBasis");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000"); // avg buy 40000
        seedAsset(w, "USD", "10000", "10000");

        // Quote a 0.5 BTC sell — estimate uses avgBuy 40000.
        TradeQuote sq = service().createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                "0.5", null));
        BigDecimal quoteEstimate = sq.getRealizedPlUsd();
        assertEquals(0, new BigDecimal("4975.00000000").compareTo(quoteEstimate));

        // Before executing, another BUY changes the cost basis.
        // Buy $500 USD-mode → fee 0.5, qty = 499.5/50000 = 0.00999, cost = 500.
        TradeQuote bq = service().createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "500", TradeOrder.AmountMode.USD));
        service().executeQuote(bq.getQuoteId());

        // Post-buy: qty = 1.00999, invested = 40500 → avg ≈ 40101.25...
        AssetHolding after = holding(w, "BTC");
        BigDecimal newAvg = after.getAvgBuyPrice();

        // Execute the stale sell quote — realized must use the LOCKED basis.
        TradeResult r = service().executeQuote(sq.getQuoteId());
        BigDecimal expectedBasis = new BigDecimal("0.5").multiply(newAvg)
                .setScale(8, java.math.RoundingMode.HALF_UP);
        BigDecimal expectedPl = new BigDecimal("24975.00000000").subtract(expectedBasis)
                .setScale(8, java.math.RoundingMode.HALF_UP);
        assertEquals(0, expectedPl.compareTo(r.getRealizedPlUsd()),
                "realized " + r.getRealizedPlUsd() + " != execution-basis " + expectedPl);
        assertNotEquals(0, quoteEstimate.compareTo(r.getRealizedPlUsd()),
                "result must differ from stale quote estimate");
    }

    @Test
    void concurrentBuysSerializeOnWalletLock() throws Exception {
        freshMarket();
        registerAndLogin("race");
        long w = mainWalletId();
        seedAsset(w, "USD", "1500", "1500"); // enough for exactly one $1000 buy+fee? 1000+? fee inside → debit 1000 each

        TradingServiceImpl svc = service();
        // Two quotes, two threads execute simultaneously.
        TradeQuote q1 = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "1000", TradeOrder.AmountMode.USD));
        TradeQuote q2 = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "1000", TradeOrder.AmountMode.USD));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();
        Thread t1 = new Thread(() -> {
            ready.countDown();
            try { go.await(5, TimeUnit.SECONDS); svc.executeQuote(q1.getQuoteId()); ok.incrementAndGet(); }
            catch (Exception e) { fail.incrementAndGet(); }
        });
        Thread t2 = new Thread(() -> {
            ready.countDown();
            try { go.await(5, TimeUnit.SECONDS); svc.executeQuote(q2.getQuoteId()); ok.incrementAndGet(); }
            catch (Exception e) { fail.incrementAndGet(); }
        });
        t1.start(); t2.start();
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();
        t1.join(20000); t2.join(20000);

        // $1500 covers exactly one $1000 debit → one success, one insufficient.
        assertEquals(1, ok.get());
        assertEquals(1, fail.get());
        assertEquals(0, new BigDecimal("500").compareTo(qtyOf(w, "USD")));
    }

    @Test
    void concurrentExecuteSameQuoteHasSingleWinner() throws Exception {
        freshMarket();
        registerAndLogin("sameq");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        TradeQuote q = svc.createQuote(order(TradeOrder.Type.BUY, w, null, "BTC",
                "100", TradeOrder.AmountMode.USD));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();
        Runnable attempt = () -> {
            ready.countDown();
            try {
                go.await(5, TimeUnit.SECONDS);
                svc.executeQuote(q.getQuoteId());
                ok.incrementAndGet();
            } catch (Exception e) { fail.incrementAndGet(); }
        };
        Thread t1 = new Thread(attempt), t2 = new Thread(attempt);
        t1.start(); t2.start();
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();
        t1.join(20000); t2.join(20000);

        assertEquals(1, ok.get(), "exactly one execution must succeed");
        assertEquals(1, fail.get(), "concurrent/duplicate attempt must be rejected");
        // Only one $100 debit.
        assertEquals(0, new BigDecimal("9900").compareTo(qtyOf(w, "USD")));
    }

    @Test
    void failedExecutionMarksQuoteFailedAndCannotRetry() throws Exception {
        freshMarket();
        registerAndLogin("qfail");
        long w = mainWalletId();
        seedAsset(w, "BTC", "1", "40000");
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl svc = service();
        // Quote a 0.5 BTC sell while balance is 1.0.
        TradeQuote stale = svc.createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                "0.5", null));
        // Drain most of the balance with a different sell first.
        TradeQuote drain = svc.createQuote(order(TradeOrder.Type.SELL, w, "BTC", null,
                "0.6", null));
        svc.executeQuote(drain.getQuoteId());
        assertEquals(0, new BigDecimal("0.4").compareTo(qtyOf(w, "BTC")));

        // The stale quote now fails inside the execution tx (insufficient
        // quantity under lock) → rollback → quote must be FAILED, not EXECUTED.
        assertThrows(RuntimeException.class, () -> svc.executeQuote(stale.getQuoteId()));
        // Retrying the same quote is rejected — a fresh quote is required.
        assertThrows(IllegalStateException.class, () -> svc.executeQuote(stale.getQuoteId()));
        // No partial state: BTC still 0.4, only the drain sell was recorded.
        assertEquals(0, new BigDecimal("0.4").compareTo(qtyOf(w, "BTC")));
        assertEquals(1, txDAO.findByWallet(w, 50).stream()
                .filter(t -> "SELL".equals(t.getType())).count());
    }

    private void seedAssetQuietly(long walletId, String symbol, String qty, String invested) {
        try { seedAsset(walletId, symbol, qty, invested); } catch (Exception ignored) { }
    }
}
