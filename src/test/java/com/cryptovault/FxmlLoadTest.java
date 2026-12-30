package com.cryptovault;

import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real FXMLLoader integration test — every USER page must parse, instantiate
 * its controller and run initialize() on the JavaFX Application Thread.
 * Requires MariaDB (controllers hit services during initialize).
 */
class FxmlLoadTest {

    private static final String[] PAGES = {
            "dashboard", "analytics", "market", "wallets", "trading",
            "watchlist", "notifications", "profile", "settings"
    };

    private static final String[] ADMIN_PAGES = {
            "admin/dashboard", "admin/users", "admin/cryptos", "admin/audit"
    };

    private static com.cryptovault.model.User testUser;
    private static com.cryptovault.model.User testAdmin;
    private static volatile boolean fxReady;

    /** Starts the FX toolkit once — subsequent calls reuse it. */
    private static void ensureFxToolkit() throws Exception {
        if (fxReady) return;
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(() -> ready.countDown());
        } catch (IllegalStateException e) {
            // Toolkit already initialized by an earlier test in this JVM.
            fxReady = true;
            return;
        } catch (Throwable t) {
            assumeTrue(false, "JavaFX toolkit unavailable: " + t.getMessage());
            return;
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS), "FX toolkit did not start");
        fxReady = true;
    }

    /** Loads every admin page under an ADMIN session — controllers and the
     *  AdminService both enforce requireAdmin(), so a USER session must fail. */
    @Test
    void allAdminPagesLoad() throws Exception {
        try {
            com.cryptovault.database.DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping: " + e.getMessage());
            return;
        }
        ensureFxToolkit();

        UserDAOImpl userDAO = new UserDAOImpl();
        com.cryptovault.model.User admin = new com.cryptovault.model.User();
        admin.setUsername("fxml-admin-" + UUID.randomUUID().toString().substring(0, 8));
        admin.setEmail(admin.getUsername() + "@cryptovault.test");
        admin.setFullName("FXML Admin");
        admin.setPasswordHash(com.cryptovault.security.PasswordHasher.hash("Passw0rd!"));
        admin.setRole(com.cryptovault.model.Role.ADMIN);
        admin.setStatus(com.cryptovault.model.UserStatus.ACTIVE);
        testAdmin = new com.cryptovault.model.User();
        testAdmin.setId(userDAO.create(admin));
        testAdmin.setUsername(admin.getUsername());
        testAdmin.setRole(com.cryptovault.model.Role.ADMIN);
        SessionManager.login(testAdmin);

        try {
            for (String page : ADMIN_PAGES) {
                URL url = getClass().getResource("/fxml/pages/" + page + ".fxml");
                assertNotNull(url, "missing fxml for " + page);
                AtomicReference<Throwable> err = new AtomicReference<>();
                CountDownLatch done = new CountDownLatch(1);
                Platform.runLater(() -> {
                    try {
                        FXMLLoader.load(url);
                    } catch (Throwable t) {
                        err.set(t);
                    } finally {
                        done.countDown();
                    }
                });
                assertTrue(done.await(90, TimeUnit.SECONDS), "timeout loading " + page);
                assertNull(err.get(), "FXML failed for " + page + ": " + err.get());
            }
        } finally {
            SessionManager.logout();
        }
    }


    @Test
    void allUserPagesLoad() throws Exception {
        try {
            com.cryptovault.database.DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping: " + e.getMessage());
            return;
        }

        ensureFxToolkit();

        AuthServiceImpl auth = new AuthServiceImpl(new UserDAOImpl(), new WalletDAOImpl(),
                new AuditDAOImpl());
        String email = "fxml-" + UUID.randomUUID() + "@cryptovault.test";
        testUser = auth.register("fxml", email, "Passw0rd!", "Passw0rd!");
        SessionManager.logout();
        auth.login(email, "Passw0rd!");

        try {
            for (String page : PAGES) {
                URL url = getClass().getResource("/fxml/pages/" + page + ".fxml");
                assertNotNull(url, "missing fxml for " + page);
                AtomicReference<Throwable> err = new AtomicReference<>();
                CountDownLatch done = new CountDownLatch(1);
                Platform.runLater(() -> {
                    try {
                        FXMLLoader.load(url);
                    } catch (Throwable t) {
                        err.set(t);
                    } finally {
                        done.countDown();
                    }
                });
                assertTrue(done.await(90, TimeUnit.SECONDS), "timeout loading " + page);
                if (err.get() != null) {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    err.get().printStackTrace(new java.io.PrintWriter(sw));
                    System.out.println("=== FXML FAIL " + page + " ===\n" + sw);
                }
                assertNull(err.get(), "FXML failed for " + page + ": " + err.get());
            }
        } finally {
            SessionManager.logout();
        }
    }

    @AfterAll
    static void cleanup() {
        SessionManager.logout();
        if (testUser != null) {
            try { new UserDAOImpl().deleteById(testUser.getId()); } catch (Exception ignored) { }
        }
        if (testAdmin != null) {
            try { new UserDAOImpl().deleteById(testAdmin.getId()); } catch (Exception ignored) { }
        }
    }
}
