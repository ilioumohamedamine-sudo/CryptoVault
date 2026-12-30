package com.cryptovault.service;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.NotificationDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.InvestmentGoal;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.Notification;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.User;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.InvestmentGoalServiceImpl;
import com.cryptovault.service.impl.PortfolioServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Investment goal tests — real MariaDB, stubbed market prices. */
class InvestmentGoalServiceImplTest {

    private static AuthServiceImpl authService;
    private static WalletDAO walletDAO;
    private static WalletAssetDAO assetDAO;
    private static CryptoDAO cryptoDAO;
    private static NotificationDAO notificationDAO;

    private final List<Long> createdUserIds = new java.util.ArrayList<>();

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
    private InvestmentGoalServiceImpl goals;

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
        notificationDAO = new NotificationDAOImpl();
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
        market.prices.put("USD", BigDecimal.ONE);
        // PortfolioServiceImpl builds its own MarketServiceImpl internally —
        // inject our stub via the service constructor instead.
        goals = new InvestmentGoalServiceImpl(
                new com.cryptovault.dao.impl.InvestmentGoalDAOImpl(),
                notificationDAO,
                new PortfolioServiceImpl(assetDAO, walletDAO,
                        new com.cryptovault.dao.impl.TransactionDAOImpl(), market));
    }

    private User registerAndLogin(String tag) {
        String email = "gl8-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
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

    // ============================ CRUD ====================================

    @Test
    void createListUpdateDeleteGoal() throws Exception {
        freshMarket();
        registerAndLogin("crud");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000"); // portfolio = $10,000

        InvestmentGoal g = goals.createGoal("Retirement", new BigDecimal("50000"),
                LocalDate.of(2035, 1, 1));
        assertTrue(g.getId() > 0);
        assertEquals("Retirement", g.getName());

        List<InvestmentGoal> list = goals.listGoals();
        assertEquals(1, list.size());
        InvestmentGoal loaded = list.get(0);
        // progress = 10000/50000 = 20%
        assertEquals(0, new BigDecimal("20.00").compareTo(loaded.getProgressPct()));
        assertFalse(loaded.isAchieved());

        goals.updateGoal(g.getId(), "House fund", new BigDecimal("20000"), null);
        loaded = goals.listGoals().get(0);
        assertEquals("House fund", loaded.getName());
        // progress = 10000/20000 = 50%
        assertEquals(0, new BigDecimal("50.00").compareTo(loaded.getProgressPct()));

        goals.deleteGoal(g.getId());
        assertTrue(goals.listGoals().isEmpty());
    }

    @Test
    void goalValidationRejectsBadInput() {
        freshMarket();
        registerAndLogin("valid");
        assertThrows(ValidationException.class,
                () -> goals.createGoal("", new BigDecimal("100"), null));
        assertThrows(ValidationException.class,
                () -> goals.createGoal("   ", new BigDecimal("100"), null));
        assertThrows(ValidationException.class,
                () -> goals.createGoal("X".repeat(121), new BigDecimal("100"), null));
        assertThrows(ValidationException.class,
                () -> goals.createGoal("Bad", BigDecimal.ZERO, null));
        assertThrows(ValidationException.class,
                () -> goals.createGoal("Bad", new BigDecimal("-5"), null));
        assertThrows(ValidationException.class,
                () -> goals.createGoal("Bad", null, null));
    }

    @Test
    void goalsArePrivatePerUser() throws Exception {
        freshMarket();
        User a = registerAndLogin("ownA");
        goals.createGoal("A's goal", new BigDecimal("1000"), null);

        registerAndLogin("ownB");
        assertTrue(goals.listGoals().isEmpty()); // B sees nothing

        // B cannot update/delete A's goal by id.
        long aGoalId = new com.cryptovault.dao.impl.InvestmentGoalDAOImpl()
                .findByUser(a.getId()).get(0).getId();
        assertThrows(ValidationException.class, () ->
                goals.updateGoal(aGoalId, "hijack", new BigDecimal("1"), null));
        assertThrows(ValidationException.class, () -> goals.deleteGoal(aGoalId));

        // A's goal untouched.
        SessionManager.logout();
        authService.login(a.getEmail(), "Passw0rd!");
        assertEquals(1, goals.listGoals().size());
        assertEquals("A's goal", goals.listGoals().get(0).getName());
    }

    // ============================ PROGRESS / NOTIFY ========================

    @Test
    void reachedGoalCreatesOneTimeNotification() throws Exception {
        freshMarket();
        registerAndLogin("notify");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        InvestmentGoal g = goals.createGoal("Milestone", new BigDecimal("10000"), null);

        List<InvestmentGoal> list = goals.listGoals();
        InvestmentGoal loaded = list.get(0);
        assertTrue(loaded.isAchieved());
        assertTrue(loaded.isAchievedNotified());
        assertEquals(0, new BigDecimal("100.00").compareTo(loaded.getProgressPct()));

        // Exactly one SYSTEM notification, and repeat listGoals doesn't duplicate.
        List<Notification> notes = notificationDAO.findByUser(
                SessionManager.currentUser().getId(), 20);
        long goalNotes = notes.stream()
                .filter(n -> n.getTitle() != null && n.getTitle().contains("Milestone"))
                .count();
        assertEquals(1, goalNotes);

        goals.listGoals();
        notes = notificationDAO.findByUser(SessionManager.currentUser().getId(), 20);
        goalNotes = notes.stream()
                .filter(n -> n.getTitle() != null && n.getTitle().contains("Milestone"))
                .count();
        assertEquals(1, goalNotes);
    }

    @Test
    void concurrentListGoalsProduceSingleNotification() throws Exception {
        freshMarket();
        registerAndLogin("race");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");
        goals.createGoal("Race goal", new BigDecimal("10000"), null);

        // Two threads hit listGoals simultaneously on an achieved, unnotified goal.
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Throwable> err = new java.util.concurrent.atomic.AtomicReference<>();
        Runnable r = () -> {
            ready.countDown();
            try {
                go.await(5, java.util.concurrent.TimeUnit.SECONDS);
                goals.listGoals();
            } catch (Throwable t) { err.compareAndSet(null, t); }
        };
        Thread t1 = new Thread(r), t2 = new Thread(r);
        t1.start(); t2.start();
        assertTrue(ready.await(5, java.util.concurrent.TimeUnit.SECONDS));
        go.countDown();
        t1.join(15000); t2.join(15000);
        assertNull(err.get());

        // Atomic claim → exactly one notification despite the race.
        List<Notification> notes = notificationDAO.findByUser(
                SessionManager.currentUser().getId(), 50);
        long count = notes.stream()
                .filter(n -> n.getTitle() != null && n.getTitle().contains("Race goal"))
                .count();
        assertEquals(1, count, "expected exactly 1 goal notification, got " + count);
    }

    /** NotificationDAO wrapper that fails the transactional insert N times. */
    private static class FlakyNotificationDAO implements NotificationDAO {
        private final java.util.concurrent.atomic.AtomicInteger failures;
        FlakyNotificationDAO(int times) { failures = new java.util.concurrent.atomic.AtomicInteger(times); }
        @Override public void insert(java.sql.Connection conn, long userId, Notification.Type type,
                String title, String message, Long referenceId) throws java.sql.SQLException {
            if (failures.getAndDecrement() > 0) throw new java.sql.SQLException("injected failure");
            new NotificationDAOImpl().insert(conn, userId, type, title, message, referenceId);
        }
        @Override public java.util.List<Notification> findByUser(long userId, int limit) {
            return new NotificationDAOImpl().findByUser(userId, limit);
        }
        @Override public java.util.List<Notification> search(long userId, String category,
                String readState, String query, int offset, int limit) {
            return new NotificationDAOImpl().search(userId, category, readState, query, offset, limit);
        }
        @Override public int count(long userId, String category, String readState, String query) {
            return new NotificationDAOImpl().count(userId, category, readState, query);
        }
        @Override public int unreadCount(long userId) { return new NotificationDAOImpl().unreadCount(userId); }
        @Override public void markRead(long id, long userId) { new NotificationDAOImpl().markRead(id, userId); }
        @Override public void markAllRead(long userId) { new NotificationDAOImpl().markAllRead(userId); }
        @Override public void insert(long userId, Notification.Type type, String title,
                String message, Long referenceId) {
            new NotificationDAOImpl().insert(userId, type, title, message, referenceId);
        }
    }

    @Test
    void failedNotificationInsertRollsBackClaimAndRetries() throws Exception {
        freshMarket();
        registerAndLogin("flaky");
        long w = mainWalletId();
        seedAsset(w, "USD", "10000", "10000");

        FlakyNotificationDAO flaky = new FlakyNotificationDAO(1);
        InvestmentGoalServiceImpl svc = new InvestmentGoalServiceImpl(
                new com.cryptovault.dao.impl.InvestmentGoalDAOImpl(), flaky,
                new PortfolioServiceImpl(assetDAO, walletDAO,
                        new com.cryptovault.dao.impl.TransactionDAOImpl(), market));
        svc.createGoal("Retry goal", new BigDecimal("10000"), null);

        // First listGoals: claim succeeds but insert fails → whole tx rolls
        // back → achieved_notified must remain 0 and NO notification exists.
        svc.listGoals();
        long uid = SessionManager.currentUser().getId();
        InvestmentGoal persisted = new com.cryptovault.dao.impl.InvestmentGoalDAOImpl()
                .findByUser(uid).get(0);
        assertFalse(persisted.isAchievedNotified(),
                "claim must roll back when notification insert fails");
        assertTrue(notificationDAO.findByUser(uid, 20).stream().noneMatch(n ->
                n.getTitle() != null && n.getTitle().contains("Retry goal")));

        // Second listGoals: claim retried, insert succeeds → exactly one note.
        svc.listGoals();
        persisted = new com.cryptovault.dao.impl.InvestmentGoalDAOImpl()
                .findByUser(uid).get(0);
        assertTrue(persisted.isAchievedNotified());
        long count = notificationDAO.findByUser(uid, 50).stream()
                .filter(n -> n.getTitle() != null && n.getTitle().contains("Retry goal"))
                .count();
        assertEquals(1, count);
    }

    @Test
    void unreachedGoalDoesNotNotify() throws Exception {
        freshMarket();
        registerAndLogin("nonotify");
        long w = mainWalletId();
        seedAsset(w, "USD", "100", "100");

        goals.createGoal("Far away", new BigDecimal("999999"), null);
        goals.listGoals();
        List<Notification> notes = notificationDAO.findByUser(
                SessionManager.currentUser().getId(), 20);
        assertTrue(notes.stream().noneMatch(n ->
                n.getTitle() != null && n.getTitle().contains("Far away")));
    }

    @Test
    void unauthenticatedAccessDenied() {
        freshMarket();
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> goals.listGoals());
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> goals.createGoal("x", new BigDecimal("1"), null));
    }
}
