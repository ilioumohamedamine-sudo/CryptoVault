package com.cryptovault.utils;

import com.cryptovault.TestDatabase;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * AdminBootstrap hardening: the password must come from the interactive
 * prompt only — never from command-line arguments — and must never be
 * logged or leaked into exception messages. Runs against cryptovault_test.
 */
class AdminBootstrapTest {

    private final UserDAO userDAO = new UserDAOImpl();
    private final List<Long> createdIds = new ArrayList<>();

    @BeforeAll
    static void setUpClass() {
        try {
            TestDatabase.ensureReady();
        } catch (Throwable t) {
            // Throwable (not Exception): the isolation guard throws
            // AssertionError which must fail fast, not skip silently.
            if (t instanceof AssertionError ae) throw ae;
            assumeTrue(false, "Test database unavailable — skipping: " + t.getMessage());
        }
    }

    @AfterEach
    void tearDown() {
        for (Long id : createdIds) {
            try { userDAO.deleteById(id); } catch (Exception ignored) { }
        }
        createdIds.clear();
    }

    private String unique(String tag) {
        return tag + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void passwordIsReadFromInteractivePrompt() {
        String name = unique("boot");
        String email = name + "@cryptovault.test";
        char[] secret = "Sup3rSecret!".toCharArray();
        AtomicBoolean prompted = new AtomicBoolean(false);

        AdminBootstrap.bootstrap(name, email,
                () -> { prompted.set(true); return secret.clone(); }, userDAO);

        assertTrue(prompted.get(), "password reader was not invoked");
        User u = userDAO.findByUsername(name).orElseThrow();
        createdIds.add(u.getId());
        assertEquals(Role.ADMIN, u.getRole());
        assertEquals(UserStatus.ACTIVE, u.getStatus());
        assertTrue(PasswordHasher.verify(u.getPasswordHash(), "Sup3rSecret!"));
    }

    @Test
    void existingAdminPasswordIsResetThroughPrompt() {
        String name = unique("bootreset");
        String email = name + "@cryptovault.test";

        AdminBootstrap.bootstrap(name, email,
                () -> "FirstPass1!".toCharArray(), userDAO);
        User first = userDAO.findByUsername(name).orElseThrow();
        createdIds.add(first.getId());

        AdminBootstrap.bootstrap(name, email,
                () -> "SecondPass2!".toCharArray(), userDAO);

        User u = userDAO.findByUsername(name).orElseThrow();
        assertEquals(first.getId(), u.getId());
        assertTrue(PasswordHasher.verify(u.getPasswordHash(), "SecondPass2!"));
        assertFalse(PasswordHasher.verify(u.getPasswordHash(), "FirstPass1!"));
    }

    @Test
    void commandLinePasswordArgumentsAreRejected() {
        // 3rd arg used to be the password — now any arity != 2 is invalid.
        assertThrows(IllegalArgumentException.class,
                () -> AdminBootstrap.credentials(new String[]{"admin", "a@b.c", "Secret1!"}));
        assertThrows(IllegalArgumentException.class,
                () -> AdminBootstrap.credentials(new String[]{"admin"}));
        assertThrows(IllegalArgumentException.class,
                () -> AdminBootstrap.credentials(new String[0]));
        assertThrows(IllegalArgumentException.class,
                () -> AdminBootstrap.credentials(null));

        String[] ok = AdminBootstrap.credentials(new String[]{" admin ", " A@B.C "});
        assertArrayEquals(new String[]{"admin", "A@B.C"}, ok);
    }

    @Test
    void missingInteractiveConsoleFailsWithClearMessage() {
        // Only assertable when no console exists (true under surefire);
        // an IDE run attached to a real terminal cannot simulate absence.
        assumeTrue(System.console() == null,
                "running with a console — cannot simulate its absence");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                AdminBootstrap::consolePasswordReader);
        assertTrue(e.getMessage().contains("interactive terminal"));
    }

    @Test
    void nullPasswordReadFailsWithoutLeaking() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> AdminBootstrap.bootstrap("x", "x@x.test", () -> null, userDAO));
        assertTrue(e.getMessage().contains("interactive terminal"));
    }

    @Test
    void passwordNeverAppearsInValidationErrors() {
        String weak = "Zz9!"; // too short → fails policy (min 8 chars)
        ValidationException e = assertThrows(ValidationException.class,
                () -> AdminBootstrap.bootstrap("weakpw", "weak@x.test",
                        () -> weak.toCharArray(), userDAO));
        assertFalse(e.getMessage() != null && e.getMessage().contains(weak),
                "exception message leaked the password: " + e.getMessage());
    }
}
