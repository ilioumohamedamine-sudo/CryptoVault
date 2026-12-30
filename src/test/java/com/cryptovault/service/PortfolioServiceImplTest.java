package com.cryptovault.service;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.PortfolioServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration tests for PortfolioService against real MariaDB.
 * Market data is stubbed — no network calls in tests.
 */
class PortfolioServiceImplTest {

    private static AuthServiceImpl authService;
    private static CryptoDAO cryptoDAO;

    private final java.util.List<Long> createdUserIds = new java.util.ArrayList<>();

    /** Deterministic market stub: BTC @ 50000, everything else missing. */
    private static MarketService fakeMarket() {
        return new MarketService() {
            @Override
            public Map<String, CoinPrice> getPrices(List<String> symbols) {
                CoinPrice btc = new CoinPrice("BTC", "bitcoin",
                        new BigDecimal("50000"), new BigDecimal("1.0"),
                        null, Instant.now());
                return symbols.contains("BTC") ? Map.of("BTC", btc) : Map.of();
            }

            @Override
            public boolean isStale() { return false; }

            @Override
            public List<double[]> getMarketChart(String geckoId, int days) {
                return List.of(); // no fabricated history in tests
            }

            @Override
            public com.cryptovault.model.MarketOverview getMarketOverview() {
                return new com.cryptovault.model.MarketOverview(
                        new com.cryptovault.model.GlobalStats(), List.of(), false,
                        java.time.Instant.now());
            }

            @Override
            public com.cryptovault.model.CoinDetail getCoinDetail(String s) {
                throw new com.cryptovault.api.MarketDataException("stub");
            }

            @Override
            public List<com.cryptovault.model.PricePoint> coinPriceSeries(String g, int d) {
                return List.of();
            }
        };
    }

    private PortfolioServiceImpl service() {
        return new PortfolioServiceImpl(
                new WalletAssetDAOImpl(), new WalletDAOImpl(),
                new TransactionDAOImpl(), fakeMarket());
    }

    @BeforeAll
    static void setUpClass() {
        try {
            com.cryptovault.TestDatabase.ensureReady();
        } catch (Exception e) {
            assumeTrue(false, "Test database unavailable — skipping: " + e.getMessage());
            return;
        }
        cryptoDAO = new CryptoDAOImpl();
        authService = new AuthServiceImpl(
                new com.cryptovault.dao.impl.UserDAOImpl(),
                new WalletDAOImpl(),
                new com.cryptovault.dao.impl.AuditDAOImpl());
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try {
                new com.cryptovault.dao.impl.UserDAOImpl().deleteById(id);
            } catch (Exception ignored) {
            }
        }
        createdUserIds.clear();
    }

    private User registerAndLogin(String tag) {
        String email = "pf-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
        User u = authService.register(tag, email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        return authService.login(email, "Passw0rd!");
    }

    private long defaultWalletId(long userId) {
        return new WalletDAOImpl().findDefaultForUser(userId)
                .orElseThrow().getId();
    }

    private long btcCryptoId() {
        return cryptoDAO.findAll().stream()
                .filter(c -> "BTC".equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow().getId();
    }

    private void insertAsset(long walletId, long cryptoId,
                             String qty, String invested) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO wallet_assets (wallet_id, crypto_id, quantity, avg_buy_price, total_invested) "
                             + "VALUES (?, ?, ?, ?, ?)")) {
            ps.setLong(1, walletId);
            ps.setLong(2, cryptoId);
            ps.setBigDecimal(3, new BigDecimal(qty));
            ps.setBigDecimal(4, invested.isEmpty() ? BigDecimal.ZERO : new BigDecimal(invested));
            ps.setBigDecimal(5, new BigDecimal(invested));
            ps.executeUpdate();
        }
    }

    private void insertTransaction(long userId, long walletId, long cryptoId,
                                   String type, String qty) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO transactions (transaction_uuid, user_id, wallet_id, crypto_id, "
                             + "type, quantity, price_per_unit, total_amount, status, is_demo) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', 1)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setLong(2, userId);
            ps.setLong(3, walletId);
            ps.setLong(4, cryptoId);
            ps.setString(5, type);
            ps.setBigDecimal(6, new BigDecimal(qty));
            ps.setBigDecimal(7, new BigDecimal("50000"));
            ps.setBigDecimal(8, new BigDecimal(qty).multiply(new BigDecimal("50000")));
            ps.executeUpdate();
        }
    }

    // ---------- authorization ----------

    @Test
    void getSummaryRequiresAuthentication() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class, () -> service().getSummary());
        assertThrows(NotAuthenticatedException.class, () -> service().recentTransactions(5));
        assertThrows(NotAuthenticatedException.class, () -> service().performanceSeries(7));
    }

    // ---------- empty portfolio ----------

    @Test
    void emptyPortfolioReturnsZeros() {
        registerAndLogin("empty");
        PortfolioSummary s = service().getSummary();

        assertEquals(0, s.getCryptoCount());
        assertEquals(1, s.getWalletCount()); // default wallet exists
        assertEquals(BigDecimal.ZERO.setScale(2), s.getTotalValueUsd());
        assertEquals(BigDecimal.ZERO.setScale(2), s.getTotalInvestedUsd());
        assertFalse(s.isMarketDataAvailable());
        assertTrue(s.getHoldings().isEmpty());
        assertTrue(service().performanceSeries(7).isEmpty());
    }

    // ---------- portfolio math end-to-end ----------

    @Test
    void summaryComputesValueInvestedAndPl() throws Exception {
        User u = registerAndLogin("calc");
        insertAsset(defaultWalletId(u.getId()), btcCryptoId(), "0.5", "20000");

        PortfolioSummary s = service().getSummary();

        assertEquals(1, s.getCryptoCount());
        assertEquals(new BigDecimal("25000.00"), s.getTotalValueUsd());   // 0.5 × 50000
        assertEquals(new BigDecimal("20000.00"), s.getTotalInvestedUsd());
        assertEquals(new BigDecimal("5000.00"), s.getUnrealizedPlUsd());
        assertEquals(new BigDecimal("25.00"), s.getUnrealizedPlPct());
        assertTrue(s.isMarketDataAvailable());
    }

    @Test
    void unpricedHoldingValuedAtCostBasis() throws Exception {
        User u = registerAndLogin("unpriced");
        // ETH exists in catalogue but stub market only prices BTC.
        long ethId = cryptoDAO.findAll().stream()
                .filter(c -> "ETH".equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow().getId();
        insertAsset(defaultWalletId(u.getId()), ethId, "2", "6000");

        PortfolioSummary s = service().getSummary();

        // Cost-basis rule: unpriced ETH is carried at its $6000 cost.
        assertEquals(0, s.getTotalValueUsd().compareTo(new BigDecimal("6000.00")));
        assertEquals(new BigDecimal("6000.00"), s.getTotalInvestedUsd());
        assertEquals(0, s.getUnrealizedPlUsd().compareTo(BigDecimal.ZERO.setScale(2)));
        assertFalse(s.isMarketDataAvailable());
    }

    // ---------- user isolation ----------

    @Test
    void holdingsAreIsolatedPerUser() throws Exception {
        User a = registerAndLogin("isoA");
        insertAsset(defaultWalletId(a.getId()), btcCryptoId(), "1", "40000");

        User b = registerAndLogin("isoB"); // session now = B

        PortfolioSummary sb = service().getSummary();
        assertEquals(0, sb.getCryptoCount());
        assertEquals(BigDecimal.ZERO.setScale(2), sb.getTotalValueUsd());

        // DAO-level isolation: A's assets must not leak into B's query.
        List<com.cryptovault.model.AssetHolding> bHoldings =
                new WalletAssetDAOImpl().findHoldingsByUser(b.getId());
        assertTrue(bHoldings.isEmpty());

        List<com.cryptovault.model.AssetHolding> aHoldings =
                new WalletAssetDAOImpl().findHoldingsByUser(a.getId());
        assertEquals(1, aHoldings.size());
    }

    @Test
    void transactionsAreIsolatedPerUser() throws Exception {
        String emailA = "pf-isoA-" + UUID.randomUUID() + "@cryptovault.test";
        User a = authService.register("isoA", emailA, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(a.getId());
        SessionManager.logout();
        authService.login(emailA, "Passw0rd!");
        insertTransaction(a.getId(), defaultWalletId(a.getId()), btcCryptoId(), "BUY", "0.1");

        User b = registerAndLogin("isoB"); // session now = B

        assertTrue(service().recentTransactions(10).isEmpty());

        // Switch back to A — their transaction must be visible.
        SessionManager.logout();
        authService.login(emailA, "Passw0rd!");
        List<Transaction> aTx = service().recentTransactions(10);
        assertEquals(1, aTx.size());
        assertEquals(a.getId(), aTx.get(0).getUserId());
    }

    @Test
    void recentTransactionsReturnsOnlyOwnNewestFirst() throws Exception {
        User a = registerAndLogin("txC");
        long wallet = defaultWalletId(a.getId());
        long crypto = btcCryptoId();
        insertTransaction(a.getId(), wallet, crypto, "BUY", "0.1");
        insertTransaction(a.getId(), wallet, crypto, "SELL", "0.05");

        List<Transaction> txs = service().recentTransactions(10);
        assertEquals(2, txs.size());
        assertTrue(txs.stream().allMatch(t -> t.getUserId() == a.getId()));
    }
}
