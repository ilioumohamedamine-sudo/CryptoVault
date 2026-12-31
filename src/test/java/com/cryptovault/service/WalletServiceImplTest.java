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
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.model.WalletDetail;
import com.cryptovault.model.WalletSummary;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.WalletServiceImpl;
import com.cryptovault.validation.ValidationException;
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

/** Wallet CRUD integration tests against real MariaDB (market stubbed). */
class WalletServiceImplTest {

    private static AuthServiceImpl authService;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static CryptoDAO cryptoDAO;

    private final java.util.List<Long> createdUserIds = new java.util.ArrayList<>();

    private static MarketService stubMarket() {
        return new MarketService() {
            @Override public Map<String, CoinPrice> getPrices(List<String> symbols) {
                CoinPrice btc = new CoinPrice("BTC", "bitcoin", new BigDecimal("50000"),
                        BigDecimal.ONE, null, Instant.now());
                return symbols.contains("BTC") ? Map.of("BTC", btc) : Map.of();
            }
            @Override public boolean isStale() { return false; }
            @Override public List<double[]> getMarketChart(String g, int d) { return List.of(); }
            @Override public com.cryptovault.model.MarketOverview getMarketOverview() {
                return new com.cryptovault.model.MarketOverview(
                        new com.cryptovault.model.GlobalStats(), List.of(), false, Instant.now());
            }
            @Override public com.cryptovault.model.CoinDetail getCoinDetail(String s) {
                throw new com.cryptovault.api.MarketDataException("stub");
            }
            @Override public List<com.cryptovault.model.PricePoint> coinPriceSeries(String g, int d) {
                return List.of();
            }
        };
    }

    private WalletServiceImpl service() {
        return new WalletServiceImpl(walletDAO, assetDAO, new TransactionDAOImpl(),
                cryptoDAO, stubMarket(), new AuditDAOImpl());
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
        String email = "wl-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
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

    private void insertAsset(long walletId, String qty, String invested) throws Exception {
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

    /** Zero every asset row in a wallet (test-only balance reset). */
    private void emptyWalletAssets(long walletId) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE wallet_assets SET quantity = 0, avg_buy_price = 0, "
                             + "total_invested = 0 WHERE wallet_id = ?")) {
            ps.setLong(1, walletId);
            ps.executeUpdate();
        }
    }

    // ---------- auth ----------

    @Test
    void requiresAuthentication() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class, () -> service().listWallets());
        assertThrows(NotAuthenticatedException.class, () -> service().createWallet("X", Wallet.WalletType.SPOT));
    }

    // ---------- create ----------

    @Test
    void registrationWalletIsDefaultAndCreatedIsNot() {
        registerAndLogin("first");
        // AuthService creates "Main Wallet" as default at signup.
        List<Wallet> existing = walletDAO.findByUser(SessionManager.currentUser().getId());
        assertEquals(1, existing.size());
        assertTrue(existing.get(0).isDefault());
        Wallet created = service().createWallet("Extra", Wallet.WalletType.SPOT);
        assertFalse(created.isDefault());
    }

    @Test
    void createRejectsInvalidNames() {
        registerAndLogin("names");
        assertThrows(ValidationException.class, () -> service().createWallet("", Wallet.WalletType.SPOT));
        assertThrows(ValidationException.class, () -> service().createWallet("   ", Wallet.WalletType.SPOT));
        assertThrows(ValidationException.class, () -> service().createWallet("a".repeat(51), Wallet.WalletType.SPOT));
        assertThrows(ValidationException.class, () -> service().createWallet("bad;name", Wallet.WalletType.SPOT));
        assertThrows(ValidationException.class, () -> service().createWallet("-lead", Wallet.WalletType.SPOT));
    }

    @Test
    void createRejectsDuplicateName() {
        registerAndLogin("dup");
        service().createWallet("Vault", Wallet.WalletType.SPOT);
        assertThrows(Exception.class, () -> service().createWallet("Vault", Wallet.WalletType.SPOT));
    }

    // ---------- rename ----------

    @Test
    void renameUpdatesName() {
        registerAndLogin("ren");
        Wallet w = service().createWallet("Old", Wallet.WalletType.SPOT);
        service().renameWallet(w.getId(), "New Name");
        assertEquals("New Name", walletDAO.findById(w.getId()).orElseThrow().getName());
    }

    @Test
    void renameRejectsForeignWallet() {
        User a = registerAndLogin("ownA");
        Wallet wa = service().createWallet("A wallet", Wallet.WalletType.SPOT);
        registerAndLogin("ownB"); // session = B now
        assertThrows(AccessDeniedException.class,
                () -> service().renameWallet(wa.getId(), "hijack"));
    }

    // ---------- delete ----------

    @Test
    void cannotDeleteOnlyWallet() {
        registerAndLogin("only");
        // User has only "Main Wallet" — deleting it must be rejected.
        Wallet main = walletDAO.findByUser(SessionManager.currentUser().getId()).get(0);
        assertThrows(ValidationException.class, () -> service().deleteWallet(main.getId()));
    }

    @Test
    void cannotDeleteWalletWithAssets() throws Exception {
        registerAndLogin("withAssets");
        Wallet w1 = service().createWallet("Funded", Wallet.WalletType.SPOT);
        service().createWallet("Empty", Wallet.WalletType.SPOT);
        insertAsset(w1.getId(), "0.5", "20000");

        assertThrows(ValidationException.class, () -> service().deleteWallet(w1.getId()));
        // Balance must be untouched.
        assertTrue(assetDAO.hasPositiveBalance(w1.getId()));
    }

    @Test
    void deleteDefaultWalletPromotesNewDefault() throws Exception {
        registerAndLogin("promote");
        // "Main Wallet" (default) + a second wallet.
        Wallet main = walletDAO.findByUser(SessionManager.currentUser().getId()).get(0);
        Wallet second = service().createWallet("Second", Wallet.WalletType.SPOT);
        assertTrue(main.isDefault());

        // Registration seeds $10,000 USD — zero it so the balance guard
        // passes and the transaction-history guard is what rejects.
        emptyWalletAssets(main.getId());
        // The DEPOSIT ledger row makes the wallet undeletable.
        assertThrows(ValidationException.class, () -> service().deleteWallet(main.getId()));

        // Deleting a default wallet with no history promotes the oldest
        // remaining wallet: make "Second" default, then delete it.
        service().setDefaultWallet(second.getId());
        service().deleteWallet(second.getId());

        Wallet remaining = walletDAO.findById(main.getId()).orElseThrow();
        assertTrue(remaining.isDefault(), "oldest remaining wallet must become default");
        assertTrue(walletDAO.findById(second.getId()).isEmpty());
    }

    @Test
    void deleteEmptyNonDefaultWallet() {
        registerAndLogin("del");
        service().createWallet("Keep", Wallet.WalletType.SPOT);
        Wallet victim = service().createWallet("Victim", Wallet.WalletType.SPOT);
        service().deleteWallet(victim.getId());
        assertTrue(walletDAO.findById(victim.getId()).isEmpty());
        assertTrue(walletDAO.findDefaultForUser(
                SessionManager.currentUser().getId()).isPresent());
    }

    // ---------- set default ----------

    @Test
    void setDefaultIsExclusive() {
        registerAndLogin("def");
        Wallet a = service().createWallet("A", Wallet.WalletType.SPOT);
        Wallet b = service().createWallet("B", Wallet.WalletType.SPOT);
        service().setDefaultWallet(b.getId());

        var defaults = walletDAO.findByUser(SessionManager.currentUser().getId()).stream()
                .filter(Wallet::isDefault).toList();
        assertEquals(1, defaults.size());
        assertEquals(b.getId(), defaults.get(0).getId());
    }

    // ---------- overview & detail ----------

    @Test
    void listWalletsShowsValues() throws Exception {
        registerAndLogin("overview");
        Wallet w = service().createWallet("Holdings", Wallet.WalletType.SPOT);
        insertAsset(w.getId(), "0.5", "20000"); // 0.5 BTC @ stub 50000 = 25000

        List<WalletSummary> list = service().listWallets();
        assertEquals(2, list.size()); // default 'Main Wallet' + created
        WalletSummary funded = list.stream()
                .filter(s -> s.getWallet().getId() == w.getId()).findFirst().orElseThrow();
        assertEquals(1, funded.getAssetCount());
        assertEquals(0, new BigDecimal("25000.00").compareTo(funded.getTotalValueUsd()));
        assertTrue(funded.isPricesAvailable());
    }

    @Test
    void walletDetailIncludesHoldingsAndTx() throws Exception {
        registerAndLogin("detail");
        Wallet w = service().createWallet("Detail", Wallet.WalletType.SPOT);
        insertAsset(w.getId(), "0.25", "10000");

        WalletDetail d = service().getWalletDetail(w.getId());
        assertEquals(1, d.getHoldings().size());
        assertEquals("BTC", d.getHoldings().get(0).getSymbol());
        assertEquals(0, new BigDecimal("12500.00").compareTo(d.getTotalValueUsd()));
        assertNotNull(d.getTransactions());
    }

    @Test
    void detailRejectsForeignWallet() {
        User a = registerAndLogin("detA");
        Wallet wa = service().createWallet("A", Wallet.WalletType.SPOT);
        registerAndLogin("detB");
        assertThrows(AccessDeniedException.class, () -> service().getWalletDetail(wa.getId()));
    }
}
