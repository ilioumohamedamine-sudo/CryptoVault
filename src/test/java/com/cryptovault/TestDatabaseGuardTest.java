package com.cryptovault;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the test-database isolation check: tests must run against
 * cryptovault_test and fail fast — never silently fall back to
 * cryptovault_db — when the resolved DB name is anything else.
 */
class TestDatabaseGuardTest {

    private static final String PROP = "cryptovault.db.name";

    private static String withDbName(String name, Runnable r) {
        String prev = System.getProperty(PROP);
        try {
            if (name == null) System.clearProperty(PROP);
            else System.setProperty(PROP, name);
            r.run();
        } finally {
            if (prev == null) System.clearProperty(PROP);
            else System.setProperty(PROP, prev);
        }
        return prev;
    }

    @Test
    void acceptsCryptovaultTest() {
        withDbName("cryptovault_test",
                () -> assertDoesNotThrow(TestDatabase::requireTestDatabase));
    }

    @Test
    void rejectsCryptovaultDb() {
        AssertionError e = assertThrows(AssertionError.class, () ->
                withDbName("cryptovault_db", TestDatabase::requireTestDatabase));
        assertTrue(e.getMessage().contains("cryptovault_test"));
    }

    @Test
    void rejectsMissingConfiguration() {
        // No sysprop → resolves file/default config (cryptovault_db).
        AssertionError e = assertThrows(AssertionError.class, () ->
                withDbName(null, TestDatabase::requireTestDatabase));
        assertTrue(e.getMessage().contains("Refusing"));
    }

    @Test
    void unsafeConfigurationFailsBeforeAnyDatabaseAccess() {
        // ensureReady() must throw before schema creation, migrations,
        // or testConnection — an AssertionError, not a connection error.
        AssertionError e = assertThrows(AssertionError.class, () ->
                withDbName("cryptovault_db", () -> {
                    try {
                        TestDatabase.ensureReady();
                    } catch (AssertionError ae) {
                        throw ae;
                    } catch (Exception ex) {
                        throw new AssertionError(
                                "ensureReady reached the database before the guard: " + ex);
                    }
                }));
        assertTrue(e.getMessage().contains("Refusing"));
    }
}
