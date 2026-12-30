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

    private static com.cryptovault.model.User testUser;

    @Test
    void allUserPagesLoad() throws Exception {
        try {
            com.cryptovault.database.DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping: " + e.getMessage());
            return;
        }

        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(() -> ready.countDown());
        } catch (Throwable t) {
            assumeTrue(false, "JavaFX toolkit unavailable: " + t.getMessage());
            return;
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS), "FX toolkit did not start");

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
                assertTrue(done.await(20, TimeUnit.SECONDS), "timeout loading " + page);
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
    }
}
