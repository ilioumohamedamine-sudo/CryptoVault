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
import com.cryptovault.model.Transaction;
import com.cryptovault.model.TransferResult;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.WalletServiceImpl;
import com.cryptovault.service.impl.WalletTransferServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Internal transfer tests — atomicity, balances, ownership, concurrency. */
class WalletTransferServiceImplTest {

    private static AuthServiceImpl authService;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static TransactionDAO txDAO;
    private static CryptoDAO cryptoDAO;

    private final java.util.List<Long> createdUserIds = new java.util.ArrayList<>();

    private WalletTransferServiceImpl transferService() {
        return new WalletTransferServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO, new AuditDAOImpl());
    }

    private WalletServiceImpl walletService() {
        return new WalletServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                new MarketServiceImplStub(), new AuditDAOImpl());
    }

    /** Minimal market stub (prices unused by transfer tests). */
    private static class MarketServiceImplStub implements MarketService {
        @Override public java.util.Map<String, com.cryptovault.model.CoinPrice> getPrices(List<String> s) {
            return java.util.Map.of();
        }
        @Override public boolean isStale() { return true; }
        @Override public List<double[]> getMarketChart(String g, int d) { return List.of(); }
        @Override public com.cryptovault.model.MarketOverview getMarketOverview() {
            return new com.cryptovault.model.MarketOverview(
                    new com.cryptovault.model.GlobalStats(), List.of(), true,
                    java.time.Instant.now());
        }
        @Override public com.cryptovault.model.CoinDetail getCoinDetail(String s) {
            throw new com.cryptovault.api.MarketDataException("stub");
        }
        @Override public List<com.cryptovault.model.PricePoint> coinPriceSeries(String g, int d) {
            return List.of();
        }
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

    private User registerAndLogin(String tag) {
        String email = "tr-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
        User u = authService.register(tag, email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        return authService.login(email, "Passw0rd!");
    }

    private long btcId() {
        return cryptoDAO.findAll().stream()
                .filter(c -> "BTC".equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow().getId();
    }

    /** Creates two wallets for the session user; returns [fromId, toId]. */
    private long[] twoWallets() {
        Wallet a = walletService().createWallet("From_" + UUID.randomUUID().toString().substring(0, 6),
                Wallet.WalletType.SPOT);
        Wallet b = walletService().createWallet("To_" + UUID.randomUUID().toString().substring(0, 6),
                Wallet.WalletType.SPOT);
        return new long[]{a.getId(), b.getId()};
    }

    private void seedAsset(long walletId, String qty, String invested) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO wallet_assets (wallet_id, crypto_id, quantity, avg_buy_price, total_invested) "
                             + "VALUES (?, ?, ?, ?, ?) "
                             + "ON DUPLICATE KEY UPDATE quantity=VALUES(quantity), "
                             + "avg_buy_price=VALUES(avg_buy_price), total_invested=VALUES(total_invested)")) {
            ps.setLong(1, walletId);
            ps.setLong(2, btcId());
            ps.setBigDecimal(3, new BigDecimal(qty));
            ps.setBigDecimal(4, new BigDecimal(invested));
            ps.setBigDecimal(5, new BigDecimal(invested));
            ps.executeUpdate();
        }
    }

    private AssetHolding assetOf(long walletId) {
        return assetDAO.findByWalletId(walletId).stream()
                .filter(h -> h.getCryptoId() == btcId()).findFirst().orElse(null);
    }

    private BigDecimal qtyOf(long walletId) {
        AssetHolding h = assetOf(walletId);
        return h != null ? h.getQuantity() : BigDecimal.ZERO;
    }

    // ---------- success path ----------

    @Test
    void transferMovesBalanceAndCostBasis() throws Exception {
        registerAndLogin("ok");
        long[] w = twoWallets();
        seedAsset(w[0], "1.000000000000000000", "40000.00000000"); // avg 40000

        TransferResult r = transferService().transfer(w[0], w[1], "BTC",
                new BigDecimal("0.4"));

        assertEquals("BTC", r.symbol());
        assertEquals(0, new BigDecimal("0.6").compareTo(qtyOf(w[0])));
        assertEquals(0, new BigDecimal("0.4").compareTo(qtyOf(w[1])));

        // Cost basis moved proportionally: 0.4 × 40000 = 16000.
        AssetHolding dst = assetOf(w[1]);
        assertEquals(0, new BigDecimal("16000.00").compareTo(dst.getTotalInvested()));
        assertEquals(0, new BigDecimal("40000").compareTo(dst.getAvgBuyPrice()));

        // Source keeps avg price.
        AssetHolding src = assetOf(w[0]);
        assertEquals(0, new BigDecimal("40000").compareTo(src.getAvgBuyPrice()));
    }

    @Test
    void transferRecordsSendAndReceive() throws Exception {
        registerAndLogin("txs");
        long[] w = twoWallets();
        seedAsset(w[0], "1", "40000");

        transferService().transfer(w[0], w[1], "BTC", new BigDecimal("0.25"));

        List<Transaction> fromTx = txDAO.findByWallet(w[0], 10);
        List<Transaction> toTx = txDAO.findByWallet(w[1], 10);
        assertEquals(1, fromTx.size());
        assertEquals(1, toTx.size());
        assertEquals("SEND", fromTx.get(0).getType());
        assertEquals("RECEIVE", toTx.get(0).getType());
        assertEquals("COMPLETED", fromTx.get(0).getStatus());
        assertTrue(fromTx.get(0).isDemo());
        // Same transfer group in metadata.
        assertTrue(fromTx.get(0).getDescription().contains("Internal transfer"));
    }

    @Test
    void transferMergesIntoExistingDestinationAsset() throws Exception {
        registerAndLogin("merge");
        long[] w = twoWallets();
        seedAsset(w[0], "1", "40000");   // avg 40000
        seedAsset(w[1], "2", "10000");   // avg 5000

        transferService().transfer(w[0], w[1], "BTC", new BigDecimal("1"));

        AssetHolding dst = assetOf(w[1]);
        assertEquals(0, new BigDecimal("3").compareTo(dst.getQuantity()));
        // invested: 10000 + 1×40000 = 50000 → avg 16666.67
        assertEquals(0, new BigDecimal("50000.00").compareTo(dst.getTotalInvested()));
    }

    @Test
    void fullBalanceTransferZeroesSource() throws Exception {
        registerAndLogin("full");
        long[] w = twoWallets();
        seedAsset(w[0], "0.5", "20000");

        transferService().transfer(w[0], w[1], "BTC", new BigDecimal("0.5"));

        assertEquals(0, qtyOf(w[0]).compareTo(BigDecimal.ZERO));
        assertEquals(0, qtyOf(w[1]).compareTo(new BigDecimal("0.5")));
        // Zeroed source row keeps no invested dust.
        AssetHolding src = assetDAO.findByWalletId(w[0]).stream()
                .filter(h -> h.getCryptoId() == btcId()).findFirst().orElse(null);
        assertTrue(src == null || src.getTotalInvested().signum() == 0);
    }

    // ---------- validation ----------

    @Test
    void rejectsSameWallet() {
        registerAndLogin("same");
        long[] w = twoWallets();
        seedAssetQuietly(w[0]);
        assertThrows(ValidationException.class,
                () -> transferService().transfer(w[0], w[0], "BTC", new BigDecimal("0.1")));
    }

    @Test
    void rejectsNonPositiveAmount() {
        registerAndLogin("amount");
        long[] w = twoWallets();
        seedAssetQuietly(w[0]);
        assertThrows(ValidationException.class,
                () -> transferService().transfer(w[0], w[1], "BTC", BigDecimal.ZERO));
        assertThrows(ValidationException.class,
                () -> transferService().transfer(w[0], w[1], "BTC", new BigDecimal("-1")));
        assertThrows(ValidationException.class,
                () -> transferService().transfer(w[0], w[1], "BTC", null));
    }

    @Test
    void rejectsUnknownCoin() {
        registerAndLogin("coin");
        long[] w = twoWallets();
        seedAssetQuietly(w[0]);
        assertThrows(ValidationException.class,
                () -> transferService().transfer(w[0], w[1], "NOPE", new BigDecimal("0.1")));
    }

    @Test
    void rejectsInsufficientBalance() {
        registerAndLogin("insuf");
        long[] w = twoWallets();
        seedAssetQuietly(w[0]); // 1 BTC

        assertThrows(InsufficientFundsException.class,
                () -> transferService().transfer(w[0], w[1], "BTC", new BigDecimal("1.5")));

        // Balance unchanged after rejection (atomicity).
        assertEquals(0, qtyOf(w[0]).compareTo(new BigDecimal("1")));
        assertEquals(0, qtyOf(w[1]).compareTo(BigDecimal.ZERO));
        assertTrue(txDAO.findByWallet(w[1], 10).isEmpty());
    }

    @Test
    void rejectsTransferWhenSourceHasNoAsset() {
        registerAndLogin("noasset");
        long[] w = twoWallets();
        seedAssetQuietly(w[0]); // ETH? no — seed is BTC in w0 only; w1 empty
        assertThrows(InsufficientFundsException.class,
                () -> transferService().transfer(w[1], w[0], "BTC", new BigDecimal("0.1")));
    }

    // ---------- ownership ----------

    @Test
    void rejectsForeignWallet() throws Exception {
        User a = registerAndLogin("ownA");
        long[] wa = twoWallets();
        seedAsset(wa[0], "1", "40000");

        registerAndLogin("ownB"); // session = B
        long[] wb = twoWallets();

        // B cannot pull from A's wallet.
        assertThrows(AccessDeniedException.class,
                () -> transferService().transfer(wa[0], wb[0], "BTC", new BigDecimal("0.1")));
        // B cannot push into A's wallet either.
        seedAssetQuietlyFor(wb[0]);
        assertThrows(AccessDeniedException.class,
                () -> transferService().transfer(wb[0], wa[1], "BTC", new BigDecimal("0.1")));
    }

    private void seedAssetQuietly(long walletId) {
        try { seedAsset(walletId, "1", "40000"); } catch (Exception ignored) { }
    }

    private void seedAssetQuietlyFor(long walletId) {
        seedAssetQuietly(walletId);
    }

    // ---------- atomicity / concurrency ----------

    @Test
    void sequentialOverspendCannotOverdraw() throws Exception {
        registerAndLogin("race");
        long[] w = twoWallets();
        seedAsset(w[0], "1", "40000");

        transferService().transfer(w[0], w[1], "BTC", new BigDecimal("0.75"));
        try {
            transferService().transfer(w[0], w[1], "BTC", new BigDecimal("0.75"));
            fail("second oversized transfer should fail");
        } catch (InsufficientFundsException expected) { }

        assertEquals(0, qtyOf(w[0]).compareTo(new BigDecimal("0.25")));
        assertEquals(0, qtyOf(w[1]).compareTo(new BigDecimal("0.75")));
    }

    @Test
    void concurrentTransfersCannotOverdraw() throws Exception {
        registerAndLogin("race2");
        long[] w = twoWallets();
        seedAsset(w[0], "1", "40000");

        // Two threads race to move 0.75 BTC each from a 1.0 balance.
        // Row locking must serialize them: exactly one succeeds.
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();

        Runnable attempt = () -> {
            ready.countDown();
            try {
                go.await(5, TimeUnit.SECONDS);
                transferService().transfer(w[0], w[1], "BTC", new BigDecimal("0.75"));
                successes.incrementAndGet();
            } catch (InsufficientFundsException e) {
                failures.incrementAndGet();
            } catch (Exception e) {
                failures.incrementAndGet();
            }
        };

        Thread t1 = new Thread(attempt);
        Thread t2 = new Thread(attempt);
        t1.start(); t2.start();
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        go.countDown();
        t1.join(15000); t2.join(15000);

        assertEquals(1, successes.get(), "exactly one concurrent transfer may succeed");
        assertEquals(1, failures.get());
        // Final balances are consistent regardless of which thread won.
        assertEquals(0, qtyOf(w[0]).compareTo(new BigDecimal("0.25")));
        assertEquals(0, qtyOf(w[1]).compareTo(new BigDecimal("0.75")));
    }
}
