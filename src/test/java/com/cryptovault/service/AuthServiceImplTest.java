package com.cryptovault.service;

import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.Role;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.utils.TransactionLabels;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration tests — run against the real cryptovault_db schema.
 * Skipped automatically if the database is unreachable.
 */
class AuthServiceImplTest {

    private static AuthServiceImpl authService;
    private static UserDAO userDAO;
    private static WalletDAO walletDAO;

    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeAll
    static void setUpClass() {
        try {
            com.cryptovault.TestDatabase.ensureReady();
        } catch (Exception e) {
            assumeTrue(false, "Test database unavailable — skipping integration tests: " + e.getMessage());
            return;
        }
        userDAO = new UserDAOImpl();
        walletDAO = new WalletDAOImpl();
        authService = new AuthServiceImpl(userDAO, walletDAO,
                new com.cryptovault.dao.impl.AuditDAOImpl());
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try {
                userDAO.deleteById(id);
            } catch (Exception ignored) {
            }
        }
        createdUserIds.clear();
    }

    private String uniqueEmail() {
        return "test-" + UUID.randomUUID() + "@cryptovault.test";
    }

    // ---------- registration ----------

    @Test
    void registerCreatesActiveUserWithUserRole() {
        User u = authService.register("Test User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());

        assertEquals(Role.USER, u.getRole());
        assertEquals(UserStatus.ACTIVE, u.getStatus());
        assertNotNull(u.getUsername());
        assertFalse(u.getUsername().isBlank());
    }

    @Test
    void registerCreatesDefaultWallet() {
        User u = authService.register("Wallet User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());

        var wallet = walletDAO.findDefaultForUser(u.getId());
        assertTrue(wallet.isPresent(), "Default wallet must be created on registration");
        assertEquals(Wallet.WalletType.SPOT, wallet.get().getType());
        assertTrue(wallet.get().isDefault());
    }

    @Test
    void registerStoresBcryptHashNotPlaintext() {
        String email = uniqueEmail();
        User u = authService.register("Hash User", email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());

        User stored = userDAO.findByEmail(email).orElseThrow();
        assertNotEquals("Passw0rd!", stored.getPasswordHash());
        assertTrue(PasswordHasher.verify(stored.getPasswordHash(), "Passw0rd!"));
    }

    @Test
    void registerRejectsDuplicateEmail() {
        String email = uniqueEmail();
        User u = authService.register("First", email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());

        assertThrows(DuplicateEmailException.class,
                () -> authService.register("Second", email.toUpperCase(), "Passw0rd!", "Passw0rd!"));
    }

    @Test
    void registerRejectsInvalidEmail() {
        assertThrows(ValidationException.class,
                () -> authService.register("Bad", "not-an-email", "Passw0rd!", "Passw0rd!"));
    }

    @Test
    void registerRejectsWeakPassword() {
        assertThrows(ValidationException.class,
                () -> authService.register("Weak", uniqueEmail(), "123", "123"));
    }

    @Test
    void registerRejectsMismatchedPasswords() {
        assertThrows(ValidationException.class,
                () -> authService.register("Mismatch", uniqueEmail(), "Passw0rd!", "Different1"));
    }

    @Test
    void registerNeverAssignsAdminRole() {
        // Even if a caller tried to smuggle role data, register() fixes USER.
        User u = authService.register("Role User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        assertEquals(Role.USER, userDAO.findById(u.getId()).orElseThrow().getRole());
    }

    // ---------- virtual starting funds ----------

    @Test
    void registerCreditsExactlyTenThousandUsdAndOneDeposit() {
        User u = authService.register("Funded", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());

        // Exactly one holding: USD qty = total_invested = $10,000 (avg $1).
        List<AssetHolding> holdings = new WalletAssetDAOImpl().findHoldingsByUser(u.getId());
        assertEquals(1, holdings.size());
        AssetHolding usd = holdings.get(0);
        assertEquals("USD", usd.getSymbol());
        assertEquals(0, new BigDecimal("10000").compareTo(usd.getQuantity()));
        assertEquals(0, new BigDecimal("10000").compareTo(usd.getTotalInvested()));

        // Exactly one ledger row: a COMPLETED demo DEPOSIT labelled
        // "Virtual starting funds" (metadata marker drives the UI label).
        List<Transaction> txs = new TransactionDAOImpl().findByUser(u.getId(), 10);
        assertEquals(1, txs.size());
        Transaction dep = txs.get(0);
        assertEquals("DEPOSIT", dep.getType());
        assertEquals("COMPLETED", dep.getStatus());
        assertTrue(dep.isDemo());
        assertEquals("Virtual starting funds", dep.getDescription());
        assertTrue(TransactionLabels.isStartingFunds(dep));
        assertEquals("Virtual starting funds", TransactionLabels.typeLabel(dep));
        assertEquals(0, new BigDecimal("10000").compareTo(dep.getTotalAmount()));
        long usdCryptoId = new CryptoDAOImpl().findAll().stream()
                .filter(c -> "USD".equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow().getId();
        assertEquals(usdCryptoId, dep.getCryptoId());
        assertEquals(usdCryptoId, usd.getCryptoId());
    }

    @Test
    void failedRegistrationLeavesNoUserWalletOrFunds() {
        String email = uniqueEmail();
        // Fails at the LAST write inside the registration tx — after the
        // user row, wallet row and USD asset row were already written.
        // Everything must roll back atomically.
        TransactionDAO failingTx = new TransactionDAO() {
            @Override public List<Transaction> findByUser(long userId, int limit) { return List.of(); }
            @Override public List<Transaction> findByWallet(long walletId, int limit) { return List.of(); }
            @Override public long countByUser(long userId) { return 0; }
            @Override public void insert(Connection conn, Transaction t) {
                throw new IllegalStateException("simulated ledger failure");
            }
            @Override public BigDecimal sumFeesUsdByUser(long userId) { return BigDecimal.ZERO; }
            @Override public BigDecimal realizedPlByUser(long userId) { return BigDecimal.ZERO; }
            @Override public Map<Long, String> typesByIds(Collection<Long> ids) { return Map.of(); }
            @Override public List<Transaction> search(long userId, String type,
                    java.time.LocalDateTime from, java.time.LocalDateTime toExclusive,
                    Long walletId, int offset, int limit) { return List.of(); }
            @Override public long countSearch(long userId, String type,
                    java.time.LocalDateTime from, java.time.LocalDateTime toExclusive,
                    Long walletId) { return 0; }
            @Override public List<Transaction> searchAllAdmin(String type, Long userId,
                    int offset, int limit) { return List.of(); }
            @Override public long countAllAdmin(String type, Long userId) { return 0; }
        };
        AuthServiceImpl svc = new AuthServiceImpl(new UserDAOImpl(), new WalletDAOImpl(),
                new AuditDAOImpl(), new CryptoDAOImpl(), new WalletAssetDAOImpl(), failingTx);

        long walletsBefore = countRows("wallets");
        assertThrows(IllegalStateException.class,
                () -> svc.register("Atomic", email, "Passw0rd!", "Passw0rd!"));

        assertTrue(userDAO.findByEmail(email).isEmpty(),
                "user row must be rolled back");
        assertEquals(walletsBefore, countRows("wallets"),
                "wallet row must be rolled back");
        // transactions and wallet_assets are FK-protected: with no user and
        // no wallet committed, no DEPOSIT or USD asset can exist either.
    }

    private static long countRows(String table) {
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM " + table);
             var rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (Exception e) {
            throw new IllegalStateException("count failed", e);
        }
    }

    // ---------- login ----------

    @Test
    void loginSucceedsWithValidCredentials() {
        String email = uniqueEmail();
        User registered = authService.register("Login User", email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(registered.getId());
        SessionManager.logout();

        User loggedIn = authService.login(email, "Passw0rd!");
        assertEquals(registered.getId(), loggedIn.getId());
        assertTrue(SessionManager.isAuthenticated());
        assertEquals(email, SessionManager.currentUser().getEmail());
    }

    @Test
    void loginRejectsWrongPassword() {
        String email = uniqueEmail();
        User u = authService.register("WrongPw", email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();

        assertThrows(InvalidCredentialsException.class,
                () -> authService.login(email, "Wr0ngPass9"));
        assertFalse(SessionManager.isAuthenticated());
    }

    @Test
    void loginRejectsUnknownEmail() {
        assertThrows(InvalidCredentialsException.class,
                () -> authService.login("ghost-" + UUID.randomUUID() + "@cryptovault.test", "Passw0rd!"));
    }

    @Test
    void suspendedAccountCannotLogin() {
        // Create user directly, then suspend.
        User u = new User();
        u.setUsername("susp_" + UUID.randomUUID().toString().substring(0, 8));
        u.setEmail(uniqueEmail());
        u.setFullName("Suspended User");
        u.setPasswordHash(PasswordHasher.hash("Passw0rd!"));
        u.setRole(Role.USER);
        u.setStatus(UserStatus.SUSPENDED);
        long id = userDAO.create(u);
        createdUserIds.add(id);

        assertThrows(AccountSuspendedException.class,
                () -> authService.login(u.getEmail(), "Passw0rd!"));
        assertFalse(SessionManager.isAuthenticated());
    }

    // ---------- session ----------

    @Test
    void logoutClearsSession() {
        User u = authService.register("Logout User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        authService.login(u.getEmail(), "Passw0rd!");
        assertTrue(SessionManager.isAuthenticated());

        authService.logout();
        assertFalse(SessionManager.isAuthenticated());
        assertTrue(authService.validateSession().isEmpty());
    }

    @Test
    void validateSessionReturnsUserWhenActive() {
        User u = authService.register("Session User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        authService.login(u.getEmail(), "Passw0rd!");

        var session = authService.validateSession();
        assertTrue(session.isPresent());
        assertEquals(u.getId(), session.get().getId());
    }

    @Test
    void validateSessionEmptyAfterLogout() {
        assertTrue(authService.validateSession().isEmpty());
    }

    @Test
    void validateSessionDropsSuspendedUser() {
        User u = authService.register("Drop User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        authService.login(u.getEmail(), "Passw0rd!");
        assertTrue(SessionManager.isAuthenticated());

        userDAO.updateStatus(u.getId(), UserStatus.SUSPENDED);
        assertTrue(authService.validateSession().isEmpty());
        assertFalse(SessionManager.isAuthenticated());
    }

    // ---------- password change ----------

    @Test
    void changePasswordRequiresAuth() {
        assertThrows(com.cryptovault.security.NotAuthenticatedException.class,
                () -> authService.changePassword("x", "NewPass1!"));
    }

    @Test
    void changePasswordUpdatesHash() {
        User u = authService.register("PwChange", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        authService.login(u.getEmail(), "Passw0rd!");

        authService.changePassword("Passw0rd!", "NewPassw0rd2");
        assertThrows(InvalidCredentialsException.class,
                () -> { SessionManager.logout(); authService.login(u.getEmail(), "Passw0rd!"); });
        SessionManager.logout();
        User relogin = authService.login(u.getEmail(), "NewPassw0rd2");
        assertEquals(u.getId(), relogin.getId());
    }

    // ---------- login lockout ----------

    @Test
    void loginLocksAfterFiveFailedAttempts() {
        User u = authService.register("Lock User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();

        for (int i = 0; i < 5; i++) {
            assertThrows(InvalidCredentialsException.class,
                    () -> authService.login(u.getEmail(), "WrongPass1!"));
        }
        // Sixth attempt — even with the CORRECT password — is rejected while locked.
        assertThrows(AuthException.class,
                () -> authService.login(u.getEmail(), "Passw0rd!"));
    }

    @Test
    void loginWorksAgainAfterLockExpiry() {
        User u = authService.register("LockExp User", uniqueEmail(), "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();

        for (int i = 0; i < 5; i++) {
            assertThrows(InvalidCredentialsException.class,
                    () -> authService.login(u.getEmail(), "WrongPass1!"));
        }
        assertThrows(AuthException.class,
                () -> authService.login(u.getEmail(), "Passw0rd!"));

        // Simulate lock expiry by backdating locked_until into the past.
        userDAO.lockAccount(u.getId(), LocalDateTime.now().minusMinutes(1));
        User relogin = authService.login(u.getEmail(), "Passw0rd!");
        assertEquals(u.getId(), relogin.getId());
    }
}
