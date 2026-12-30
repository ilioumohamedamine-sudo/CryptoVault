package com.cryptovault.service;

import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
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
            DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping integration tests: " + e.getMessage());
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
}
