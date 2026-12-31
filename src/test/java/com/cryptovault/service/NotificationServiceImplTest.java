package com.cryptovault.service;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.InvestmentGoalDAO;
import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.InvestmentGoalDAOImpl;
import com.cryptovault.dao.impl.NotificationDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.Notification;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.Role;
import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.TradeResult;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.model.Wallet;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AdminServiceImpl;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.NotificationServiceImpl;
import com.cryptovault.service.impl.TradingFeeServiceImpl;
import com.cryptovault.service.impl.TradingServiceImpl;
import com.cryptovault.service.impl.WalletServiceImpl;
import com.cryptovault.service.impl.WalletTransferServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * NotificationService + producer integration tests — real MariaDB
 * (cryptovault_test), stubbed market prices where trading is involved.
 */
class NotificationServiceImplTest {

    private static UserDAO userDAO;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static TransactionDAO txDAO;
    private static CryptoDAO cryptoDAO;
    private static NotificationDAO notificationDAO;
    private static AuditDAO auditDAO;
    private static AuthServiceImpl authService;

    private final List<Long> createdUserIds = new java.util.ArrayList<>();

    private NotificationServiceImpl service;

    // ---------- market stub (same shape as TradingServiceImplTest) ----------

    private static class StubMarket implements MarketService {
        final Map<String, BigDecimal> prices = new HashMap<>();
        @Override public Map<String, CoinPrice> getPrices(List<String> symbols) {
            Map<String, CoinPrice> out = new HashMap<>();
            for (String s : symbols) {
                BigDecimal p = prices.get(s.toUpperCase());
                if (p != null) out.put(s.toUpperCase(),
                        new CoinPrice(s.toUpperCase(), null, p, null, null, Instant.now()));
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

    @BeforeAll
    static void setUpClass() {
        try {
            com.cryptovault.TestDatabase.ensureReady();
        } catch (Exception e) {
            assumeTrue(false, "Test database unavailable — skipping: " + e.getMessage());
            return;
        }
        userDAO = new UserDAOImpl();
        walletDAO = new WalletDAOImpl();
        assetDAO = new WalletAssetDAOImpl();
        txDAO = new TransactionDAOImpl();
        cryptoDAO = new CryptoDAOImpl();
        notificationDAO = new NotificationDAOImpl();
        auditDAO = new AuditDAOImpl();
        authService = new AuthServiceImpl(userDAO, walletDAO, auditDAO);
    }

    @BeforeEach
    void setUp() {
        NotificationEvents.clearListeners();
        service = new NotificationServiceImpl(notificationDAO, userDAO, txDAO,
                new InvestmentGoalDAOImpl());
        market = new StubMarket();
        market.prices.put("BTC", new BigDecimal("50000"));
        market.prices.put("ETH", new BigDecimal("3000"));
        market.prices.put("USDT", new BigDecimal("1"));
        market.prices.put("USD", BigDecimal.ONE);
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        NotificationEvents.clearListeners();
        for (long id : createdUserIds) {
            try { userDAO.deleteById(id); } catch (Exception ignored) { }
        }
        createdUserIds.clear();
    }

    // ============================ helpers =================================

    private User registerAndLogin(String tag) {
        String email = "ntf-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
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
        try (Connection c = com.cryptovault.database.DatabaseManager.getConnection();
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

    private TradingServiceImpl tradingService() {
        TradingServiceImpl t = new TradingServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                market, auditDAO, new TradingFeeServiceImpl(new BigDecimal("0.001")),
                Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC")));
        t.setNotificationService(service);
        return t;
    }

    // ====================== service: ownership & auth =====================

    @Test
    void unauthenticatedAccessIsDenied() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class,
                () -> service.list(null, null, null, 0, 20));
        assertThrows(NotAuthenticatedException.class, service::unreadCount);
        assertThrows(NotAuthenticatedException.class, service::markAllRead);
        assertThrows(NotAuthenticatedException.class, () -> service.markRead(1));
        assertThrows(NotAuthenticatedException.class, () -> service.count(null, null, null));
    }

    @Test
    void notifyValidatesRecipient() {
        registerAndLogin("rcpt");
        long uid = SessionManager.currentUser().getId();
        assertThrows(ValidationException.class,
                () -> service.notify(0, Notification.Type.SYSTEM, "t", "m", null));
        assertThrows(ValidationException.class,
                () -> service.notify(-5, Notification.Type.SYSTEM, "t", "m", null));
        assertThrows(ValidationException.class,
                () -> service.notify(999_999_999L, Notification.Type.SYSTEM, "t", "m", null));
        // valid recipient works
        service.notify(uid, Notification.Type.SYSTEM, "ok", "msg", null);
        assertEquals(1, service.unreadCount());
    }

    @Test
    void userIsolationOnReadsAndWrites() {
        User a = registerAndLogin("isoA");
        service.notify(a.getId(), Notification.Type.SYSTEM, "for A", "secret", null);

        User b = registerAndLogin("isoB");
        assertEquals(0, service.unreadCount());
        assertTrue(service.list(null, null, null, 0, 50).isEmpty());
        // B cannot mark A's notification read — id belongs to A's row.
        long aNotifId = notificationDAO.findByUser(a.getId(), 10).get(0).getId();
        service.markRead(aNotifId);
        assertEquals(1, notificationDAO.unreadCount(a.getId()));
    }

    // ======================= service: CRUD & events =======================

    @Test
    void markReadAndMarkAllRead() {
        registerAndLogin("mr");
        long uid = SessionManager.currentUser().getId();
        service.notify(uid, Notification.Type.SYSTEM, "n1", "m", null);
        service.notify(uid, Notification.Type.SECURITY, "n2", "m", null);
        service.notify(uid, Notification.Type.TRANSACTION, "n3", "m", null);
        assertEquals(3, service.unreadCount());

        List<Notification> all = service.list(null, null, null, 0, 50);
        service.markRead(all.get(0).getId());
        assertEquals(2, service.unreadCount());

        service.markAllRead();
        assertEquals(0, service.unreadCount());
    }

    @Test
    void eventsFireOnMutations() {
        registerAndLogin("evt");
        long uid = SessionManager.currentUser().getId();
        AtomicInteger fires = new AtomicInteger();
        Runnable listener = fires::incrementAndGet;
        NotificationEvents.addListener(listener);

        service.notify(uid, Notification.Type.SYSTEM, "t", "m", null);
        assertEquals(1, fires.get());
        service.markAllRead();
        assertEquals(2, fires.get());
        service.markRead(service.list(null, null, null, 0, 1).get(0).getId());
        assertEquals(3, fires.get());
    }

    // ====================== filters, search, paging =======================

    @Test
    void filtersByTypeCategoryAndReadState() {
        registerAndLogin("flt");
        long uid = SessionManager.currentUser().getId();
        service.notify(uid, Notification.Type.SYSTEM, "sys", "m", null);
        service.notify(uid, Notification.Type.SECURITY, "sec", "m", null);
        service.notify(uid, Notification.Type.TRANSACTION, "wal", "m", null); // no ref → WALLET
        assertEquals(3, service.count(null, null, null));

        assertEquals(1, service.count("SYSTEM", null, null));
        assertEquals(1, service.count("SECURITY", null, null));
        assertEquals(1, service.count("WALLET", null, null));
        assertEquals(0, service.count("TRADING", null, null));

        List<Notification> sys = service.list("SYSTEM", null, null, 0, 10);
        assertEquals(1, sys.size());
        assertEquals("SYSTEM", sys.get(0).getCategory());

        List<Notification> sec = service.list("SECURITY", null, null, 0, 10);
        assertEquals("SECURITY", sec.get(0).getCategory());

        List<Notification> wal = service.list("WALLET", null, null, 0, 10);
        assertEquals("WALLET", wal.get(0).getCategory());

        // read-state filter
        service.markAllRead();
        service.notify(uid, Notification.Type.SYSTEM, "new", "m", null);
        assertEquals(1, service.count(null, "UNREAD", null));
        assertEquals(3, service.count(null, "READ", null));
        List<Notification> unread = service.list(null, "UNREAD", null, 0, 10);
        assertEquals("new", unread.get(0).getTitle());
    }

    @Test
    void searchMatchesTitleAndMessage() {
        registerAndLogin("srch");
        long uid = SessionManager.currentUser().getId();
        service.notify(uid, Notification.Type.SYSTEM, "Goal reached: Europe", "target $5000", null);
        service.notify(uid, Notification.Type.SECURITY, "Password changed", "unrelated", null);

        assertEquals(1, service.count(null, null, "europe"));
        assertEquals(1, service.count(null, null, "$5000"));
        assertEquals(1, service.count(null, null, "password")); // SECURITY title match
        assertEquals(0, service.count(null, null, "zzz-no-match"));
    }

    @Test
    void pagingIsStableAndOrdered() throws Exception {
        registerAndLogin("page");
        long uid = SessionManager.currentUser().getId();
        // 25 notifications with tiny sleep-free ordering — rely on id DESC tiebreak.
        for (int i = 0; i < 25; i++) {
            service.notify(uid, Notification.Type.SYSTEM, "n" + i, "m", null);
        }
        assertEquals(25, service.count(null, null, null));

        List<Notification> p1 = service.list(null, null, null, 0, 20);
        List<Notification> p2 = service.list(null, null, null, 20, 20);
        assertEquals(20, p1.size());
        assertEquals(5, p2.size());
        // newest first: last inserted (n24) is first overall
        assertEquals("n24", p1.get(0).getTitle());
        // pages don't overlap
        assertEquals("n4", p2.get(0).getTitle());
    }

    // ========================= navigation targets =========================

    @Test
    void resolveTargetNeverGuesses() {
        registerAndLogin("nav");
        long uid = SessionManager.currentUser().getId();

        // SECURITY → no destination
        service.notify(uid, Notification.Type.SECURITY, "pw", "m", null);
        Notification sec = service.list("SECURITY", null, null, 0, 1).get(0);
        assertNull(service.resolveTarget(sec));

        // dangling reference → null
        service.notify(uid, Notification.Type.TRANSACTION, "x", "m", 999_999_999L);
        Notification dangling = service.list("WALLET", null, null, 0, 50).stream()
                .filter(n -> "x".equals(n.getTitle())).findFirst().orElseThrow();
        assertNull(service.resolveTarget(dangling));

        // SYSTEM with non-goal reference → null
        service.notify(uid, Notification.Type.SYSTEM, "adm", "m", 12345L);
        Notification sys = service.list("SYSTEM", null, null, 0, 50).stream()
                .filter(n -> "adm".equals(n.getTitle())).findFirst().orElseThrow();
        assertNull(service.resolveTarget(sys));
    }

    @Test
    void tradeNotificationNavigatesToTransactions() throws Exception {
        registerAndLogin("tradenav");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        TradingServiceImpl trading = tradingService();
        TradeQuote q = trading.createQuote(newOrder(TradeOrder.Type.BUY, w,
                null, "BTC", "1000", TradeOrder.AmountMode.USD));
        TradeResult r = trading.executeQuote(q.getQuoteId());

        Notification n = service.list("TRADING", null, null, 0, 5).stream()
                .filter(x -> "Buy executed".equals(x.getTitle())).findFirst().orElseThrow();
        assertEquals(r.getPrimaryTransactionId(), n.getReferenceId());
        assertEquals(NavigationService.Page.TRANSACTIONS, service.resolveTarget(n));
    }

    private TradeOrder newOrder(TradeOrder.Type type, long walletId, String from,
                                String to, String amount, TradeOrder.AmountMode mode) {
        TradeOrder o = new TradeOrder();
        o.setType(type);
        o.setWalletId(walletId);
        o.setFromSymbol(from);
        o.setToSymbol(to);
        o.setAmount(new BigDecimal(amount));
        if (mode != null) o.setAmountMode(mode);
        return o;
    }

    // ========================= producers ==================================

    @Test
    void tradeSuccessProducesNotification() throws Exception {
        registerAndLogin("tradesucc");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");
        long before = service.count(null, null, null);

        TradingServiceImpl trading = tradingService();
        TradeQuote q = trading.createQuote(newOrder(TradeOrder.Type.BUY, w,
                null, "BTC", "500", TradeOrder.AmountMode.USD));
        TradeResult r = trading.executeQuote(q.getQuoteId());

        assertEquals(before + 1, service.count(null, null, null));
        Notification n = service.list(null, null, null, 0, 1).get(0);
        assertEquals(Notification.Type.TRANSACTION, n.getType());
        assertEquals(r.getPrimaryTransactionId(), n.getReferenceId());
        assertEquals("TRADING", n.getCategory());
    }

    @Test
    void failedTradeProducesNoNotification() {
        registerAndLogin("tradefail");
        long w = mainWalletId();
        // New users hold only the $10,000 starting USD — an oversized buy
        // must fail before any commit (one service instance: quotes are
        // in-memory per instance).
        long before = service.count(null, null, null);
        TradingServiceImpl trading = tradingService();
        assertThrows(Exception.class, () -> {
            TradeQuote q = trading.createQuote(newOrder(TradeOrder.Type.BUY, w,
                    null, "BTC", "20000", TradeOrder.AmountMode.USD));
            trading.executeQuote(q.getQuoteId());
        });
        assertEquals(before, service.count(null, null, null));
    }

    @Test
    void transferSuccessAndFailureNotifications() throws Exception {
        registerAndLogin("xfer");
        long w = mainWalletId();
        Wallet second = new WalletServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                market, auditDAO).createWallet("Second", Wallet.WalletType.SPOT);
        seedAsset(w, "BTC", "1", "50000");

        WalletTransferServiceImpl transfer = new WalletTransferServiceImpl(
                walletDAO, assetDAO, txDAO, cryptoDAO, auditDAO);
        transfer.setNotificationService(service);

        long before = service.count(null, null, null);
        transfer.transfer(w, second.getId(), "BTC", new BigDecimal("0.25"));
        assertEquals(before + 1, service.count(null, null, null));
        Notification n = service.list("WALLET", null, null, 0, 5).stream()
                .filter(x -> "Transfer completed".equals(x.getTitle()))
                .findFirst().orElseThrow();
        assertEquals("WALLET", n.getCategory());
        // SEND leg is a transaction row → navigates to wallets
        assertEquals(NavigationService.Page.WALLETS, service.resolveTarget(n));

        // insufficient balance → no notification
        long mid = service.count(null, null, null);
        assertThrows(Exception.class,
                () -> transfer.transfer(w, second.getId(), "BTC", new BigDecimal("999")));
        assertEquals(mid, service.count(null, null, null));
    }

    @Test
    void walletCreateDeleteNotify() {
        registerAndLogin("wlt");
        WalletServiceImpl ws = new WalletServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                market, auditDAO);
        ws.setNotificationService(service);
        long before = service.count(null, null, null);

        Wallet w = ws.createWallet("NotifyMe", Wallet.WalletType.SPOT);
        assertEquals(before + 1, service.count(null, null, null));
        assertEquals("WALLET", service.list(null, null, null, 0, 1).get(0).getCategory());

        ws.deleteWallet(w.getId());
        assertEquals(before + 2, service.count(null, null, null));
    }

    @Test
    void passwordChangeProducesSecurityNotification() {
        User u = registerAndLogin("pw");
        AuthServiceImpl auth = new AuthServiceImpl(userDAO, walletDAO, auditDAO);
        auth.setNotificationService(service);
        long before = service.count(null, null, null);

        auth.changePassword("Passw0rd!", "N3wPassw0rd!");

        assertEquals(before + 1, service.count(null, null, null));
        Notification n = service.list("SECURITY", null, null, 0, 1).get(0);
        assertEquals("Password changed", n.getTitle());
        assertNull(service.resolveTarget(n));
        // password material must not leak into notification text
        assertFalse(n.getMessage().contains("N3wPassw0rd"));
        assertFalse(n.getMessage().contains("Passw0rd"));
    }

    @Test
    void adminSuspendAndActivateNotifyAffectedUser() {
        // admin via direct insert (cannot self-register)
        User admin = new User();
        admin.setUsername("adm-" + UUID.randomUUID().toString().substring(0, 8));
        admin.setEmail("adm-" + UUID.randomUUID() + "@cryptovault.test");
        admin.setFullName("Test Admin");
        admin.setPasswordHash(PasswordHasher.hash("Passw0rd!"));
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        long adminId = userDAO.create(admin);
        createdUserIds.add(adminId);
        admin.setId(adminId);

        User target = registerAndLogin("target");
        // switch session to admin
        SessionManager.logout();
        User safe = new User();
        safe.setId(admin.getId());
        safe.setUsername(admin.getUsername());
        safe.setEmail(admin.getEmail());
        safe.setFullName(admin.getFullName());
        safe.setRole(admin.getRole());
        safe.setStatus(admin.getStatus());
        SessionManager.login(safe);

        AdminServiceImpl adminSvc = new AdminServiceImpl(userDAO, cryptoDAO,
                new com.cryptovault.dao.impl.StatsDAOImpl(), auditDAO);
        adminSvc.setNotificationService(service);

        adminSvc.setUserStatus(target.getId(), UserStatus.SUSPENDED);
        assertEquals(1, notificationDAO.unreadCount(target.getId()));
        Notification n = notificationDAO.findByUser(target.getId(), 5).get(0);
        assertEquals(Notification.Type.SYSTEM, n.getType());
        assertEquals("Account suspended", n.getTitle());

        adminSvc.setUserStatus(target.getId(), UserStatus.ACTIVE);
        List<Notification> targetNotifs = notificationDAO.findByUser(target.getId(), 10);
        assertTrue(targetNotifs.stream().anyMatch(x -> "Account reactivated".equals(x.getTitle())));
        assertEquals(2, notificationDAO.unreadCount(target.getId()));
    }

    @Test
    void notificationFailureNeverFailsCommittedTrade() throws Exception {
        registerAndLogin("notfail");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        // notifier that always throws — trade must still succeed
        NotificationService exploding = new NotificationService() {
            @Override public List<Notification> list(String c, String r, String q, int o, int l) { return List.of(); }
            @Override public int count(String c, String r, String q) { return 0; }
            @Override public int unreadCount() { return 0; }
            @Override public void markRead(long id) { }
            @Override public void markAllRead() { }
            @Override public void notify(long r, Notification.Type t, String ti, String m, Long ref) {
                throw new IllegalStateException("boom");
            }
            @Override public NavigationService.Page resolveTarget(Notification n) { return null; }
        };
        TradingServiceImpl t = new TradingServiceImpl(walletDAO, assetDAO, txDAO, cryptoDAO,
                market, auditDAO, new TradingFeeServiceImpl(new BigDecimal("0.001")),
                Clock.fixed(Instant.now(), ZoneId.of("UTC")));
        t.setNotificationService(exploding);

        TradeQuote q = t.createQuote(newOrder(TradeOrder.Type.BUY, w,
                null, "BTC", "100", TradeOrder.AmountMode.USD));
        TradeResult r = t.executeQuote(q.getQuoteId()); // must not throw
        assertNotNull(r.getPrimaryTransactionId());
    }

    @Test
    void concurrentMarkAllReadIsSafe() throws Exception {
        registerAndLogin("conc");
        long uid = SessionManager.currentUser().getId();
        for (int i = 0; i < 10; i++) {
            service.notify(uid, Notification.Type.SYSTEM, "c" + i, "m", null);
        }
        assertEquals(10, service.unreadCount());

        Thread t1 = new Thread(service::markAllRead);
        Thread t2 = new Thread(service::markAllRead);
        t1.start(); t2.start();
        t1.join(); t2.join();
        assertEquals(0, service.unreadCount());
    }
}
