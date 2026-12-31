package com.cryptovault.service;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Role;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.TransactionHistoryServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Transactions page service tests — real MariaDB (cryptovault_test).
 * Covers session-user isolation plus type / wallet / date / pagination
 * filters. Every registered user also gets the $10,000 DEPOSIT row, so
 * counts include it unless filtered out.
 */
class TransactionHistoryServiceImplTest {

    private static AuthServiceImpl authService;
    private static UserDAO userDAO;
    private static WalletDAO walletDAO;
    private static TransactionHistoryServiceImpl service;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final java.util.Map<String, String> emailsByTag = new java.util.HashMap<>();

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
        authService = new AuthServiceImpl(userDAO, walletDAO, new AuditDAOImpl());
        service = new TransactionHistoryServiceImpl(new TransactionDAOImpl(), walletDAO);
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try { userDAO.deleteById(id); } catch (Exception ignored) { }
        }
        createdUserIds.clear();
    }

    private User registerAndLogin(String tag) {
        String email = "txh-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
        User u = authService.register(tag, email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        emailsByTag.put(tag, email);
        SessionManager.logout();
        return authService.login(email, "Passw0rd!");
    }

    private long mainWalletId() {
        return walletDAO.findByUser(SessionManager.currentUser().getId()).get(0).getId();
    }

    private long btcCryptoId() {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id FROM cryptocurrencies WHERE symbol = 'BTC' LIMIT 1");
             var rs = ps.executeQuery()) {
            assertTrue(rs.next(), "BTC seed missing");
            return rs.getLong(1);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private long createWallet(String name) throws Exception {
        try (Connection c = DatabaseManager.getConnection()) {
            return walletDAO.create(c, SessionManager.currentUser().getId(),
                    name, Wallet.WalletType.SPOT, false);
        }
    }

    /** Insert a transaction with an explicit created_at (for date filters). */
    private void insertTx(long userId, long walletId, String type,
                          LocalDateTime createdAt) throws Exception {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO transactions (transaction_uuid, user_id, wallet_id, crypto_id, "
                             + "type, quantity, price_per_unit, total_amount, status, is_demo, created_at) "
                             + "VALUES (?, ?, ?, ?, ?, 1, 50000, 50000, 'COMPLETED', 1, ?)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setLong(2, userId);
            ps.setLong(3, walletId);
            ps.setLong(4, btcCryptoId());
            ps.setString(5, type);
            ps.setTimestamp(6, Timestamp.valueOf(createdAt));
            ps.executeUpdate();
        }
    }

    // ---------- auth ----------

    @Test
    void requiresAuthentication() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class,
                () -> service.list(null, null, null, null, 0, 20));
        assertThrows(NotAuthenticatedException.class,
                () -> service.count(null, null, null, null));
        assertThrows(NotAuthenticatedException.class, service::wallets);
    }

    // ---------- user isolation ----------

    @Test
    void listsOnlyOwnTransactions() throws Exception {
        User a = registerAndLogin("isoA");
        long wa = mainWalletId();
        insertTx(a.getId(), wa, "BUY", LocalDateTime.now().minusMinutes(5));
        insertTx(a.getId(), wa, "SELL", LocalDateTime.now().minusMinutes(4));

        User b = registerAndLogin("isoB"); // session = B
        long wb = mainWalletId();
        insertTx(b.getId(), wb, "SEND", LocalDateTime.now().minusMinutes(3));

        List<Transaction> bRows = service.list(null, null, null, null, 0, 50);
        assertFalse(bRows.isEmpty());
        assertTrue(bRows.stream().allMatch(t -> t.getUserId() == b.getId()),
                "B must never see A's transactions");
        assertTrue(bRows.stream().noneMatch(t -> t.getType().equals("BUY")
                || t.getType().equals("SELL")), "A's trade types must not leak");
        assertEquals(bRows.size(), service.count(null, null, null, null));

        // Switch back to A — A sees own rows plus the registration DEPOSIT,
        // never B's SEND.
        SessionManager.logout();
        authService.login(emailsByTag.get("isoA"), "Passw0rd!");
        List<Transaction> aRows = service.list(null, null, null, null, 0, 50);
        assertTrue(aRows.stream().allMatch(t -> t.getUserId() == a.getId()));
        assertTrue(aRows.stream().anyMatch(t -> "BUY".equals(t.getType())));
        assertTrue(aRows.stream().anyMatch(t -> "SELL".equals(t.getType())));
        assertTrue(aRows.stream().noneMatch(t -> "SEND".equals(t.getType())));
        assertTrue(aRows.stream().anyMatch(t -> "DEPOSIT".equals(t.getType())));
        assertEquals(aRows.size(), service.count(null, null, null, null));
    }

    // ---------- type filter ----------

    @Test
    void filtersByType() throws Exception {
        User u = registerAndLogin("type");
        long w = mainWalletId();
        LocalDateTime now = LocalDateTime.now();
        insertTx(u.getId(), w, "BUY", now.minusMinutes(3));
        insertTx(u.getId(), w, "SELL", now.minusMinutes(2));
        insertTx(u.getId(), w, "SEND", now.minusMinutes(1));

        List<Transaction> buys = service.list("BUY", null, null, null, 0, 50);
        assertFalse(buys.isEmpty());
        assertTrue(buys.stream().allMatch(t -> "BUY".equals(t.getType())));
        // The registration DEPOSIT is excluded by the type filter.
        assertTrue(buys.stream().noneMatch(t -> "DEPOSIT".equals(t.getType())));
        assertEquals(buys.size(), service.count("BUY", null, null, null));

        // Case-insensitive / trimmed input is normalized by the service.
        assertEquals(service.count("buy", null, null, null), buys.size());
        assertEquals(service.count("  SELL  ", null, null, null),
                service.list("SELL", null, null, null, 0, 50).size());
    }

    // ---------- wallet filter ----------

    @Test
    void filtersByWallet() throws Exception {
        User u = registerAndLogin("wallet");
        long w1 = mainWalletId();
        long w2 = createWallet("Second");
        LocalDateTime now = LocalDateTime.now();
        insertTx(u.getId(), w1, "BUY", now.minusMinutes(2));
        insertTx(u.getId(), w2, "SEND", now.minusMinutes(1));

        List<Transaction> onlyW2 = service.list(null, null, null, w2, 0, 50);
        assertFalse(onlyW2.isEmpty());
        assertTrue(onlyW2.stream().allMatch(t -> t.getWalletId() == w2));
        assertTrue(onlyW2.stream().allMatch(t -> "Second".equals(t.getWalletName())));
        assertEquals(onlyW2.size(), service.count(null, null, null, w2));

        // Wallet filter composes with type filter.
        assertTrue(service.list("BUY", null, null, w2, 0, 50).isEmpty());
        assertEquals(1, service.count("SEND", null, null, w2));
    }

    // ---------- date filter ----------

    @Test
    void filtersByDateRange() throws Exception {
        User u = registerAndLogin("date");
        long w = mainWalletId();
        LocalDate today = LocalDate.now();
        insertTx(u.getId(), w, "BUY", LocalDateTime.now().minusMinutes(30));
        insertTx(u.getId(), w, "SELL",
                today.minusDays(10).atTime(12, 0));

        // Wide open range sees both custom rows (+ DEPOSIT).
        List<Transaction> all = service.list(null, null, null, null, 0, 50);
        assertTrue(all.stream().anyMatch(t -> "BUY".equals(t.getType())));
        assertTrue(all.stream().anyMatch(t -> "SELL".equals(t.getType())));

        // Last 7 days: the 10-day-old SELL is excluded, today's BUY stays.
        List<Transaction> recent = service.list(null, today.minusDays(6), today,
                null, 0, 50);
        assertTrue(recent.stream().anyMatch(t -> "BUY".equals(t.getType())));
        assertTrue(recent.stream().noneMatch(t -> "SELL".equals(t.getType())));
        assertEquals(recent.size(), service.count(null, today.minusDays(6), today, null));

        // A window covering only the old row.
        List<Transaction> old = service.list(null, today.minusDays(11), today.minusDays(9),
                null, 0, 50);
        assertTrue(old.stream().anyMatch(t -> "SELL".equals(t.getType())));
        assertTrue(old.stream().noneMatch(t -> "BUY".equals(t.getType())));
    }

    // ---------- pagination ----------

    @Test
    void paginatesNewestFirst() throws Exception {
        User u = registerAndLogin("page");
        long w = mainWalletId();
        // Custom rows are stamped AFTER registration so they sort ahead of
        // the DEPOSIT (newest-first ordering is what we're verifying).
        LocalDateTime base = LocalDateTime.now().plusMinutes(1);
        // 5 custom rows on top of the registration DEPOSIT → 6 total.
        for (int i = 0; i < 5; i++) {
            insertTx(u.getId(), w, i % 2 == 0 ? "BUY" : "SELL", base.plusMinutes(i));
        }

        int total = service.count(null, null, null, null);
        assertEquals(6, total);

        List<Transaction> page0 = service.list(null, null, null, null, 0, 3);
        List<Transaction> page1 = service.list(null, null, null, null, 3, 3);
        assertEquals(3, page0.size());
        assertEquals(3, page1.size());
        // No overlap between pages.
        assertTrue(page0.stream().noneMatch(t -> page1.stream()
                .anyMatch(o -> o.getId() == t.getId())));
        // Newest first: last inserted row leads page 0.
        assertEquals("BUY", page0.get(0).getType()); // i=4 → BUY, newest
        // Last page holds the remaining rows including the DEPOSIT.
        List<Transaction> tail = service.list(null, null, null, null, 6, 3);
        assertTrue(tail.isEmpty());
        List<Transaction> last = service.list(null, null, null, null, 3, 10);
        assertTrue(last.stream().anyMatch(t -> "DEPOSIT".equals(t.getType())));
    }
}
