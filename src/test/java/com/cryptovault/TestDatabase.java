package com.cryptovault;

import com.cryptovault.config.AppConfig;
import com.cryptovault.database.DatabaseManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

/**
 * Test-database bootstrap. Surefire sets {@code -Dcryptovault.db.name=
 * cryptovault_test}, so every DAO connection already targets the test
 * schema — this helper makes sure that schema EXISTS and is migrated
 * before the first test touches it.
 *
 * Schema is applied from the same SQL files the dev database uses
 * (database/cryptovault_db.sql + migrations), with the database name
 * rewritten — tests always exercise the real schema, never a copy that
 * can drift. All statements are idempotent (IF NOT EXISTS / upserts).
 */
public final class TestDatabase {

    private static final String TEST_DB = "cryptovault_test";
    private static volatile boolean ensured;

    private TestDatabase() {
    }

    /** Ensures the test schema exists, then verifies connectivity. */
    public static synchronized void ensureReady() throws Exception {
        requireTestDatabase();
        if (!ensured) {
            ensureSchema();
            ensured = true;
        }
        DatabaseManager.testConnection();
    }

    /**
     * Fail-fast isolation guard: the resolved application database name
     * (same resolution order as the app — sysprop, then config file,
     * then default) must be exactly {@code cryptovault_test}. Anything
     * else aborts before any schema creation, migration, or test write —
     * tests must never touch {@code cryptovault_db}. Package-private so
     * tests can exercise it directly.
     *
     * Throws {@link AssertionError} (not Exception) deliberately: every
     * DB-backed suite wraps {@link #ensureReady()} in
     * {@code catch (Exception) → assumeTrue(false)}, which would silently
     * SKIP the whole suite on a config error. An Error bypasses that
     * handler and fails fast instead.
     */
    static void requireTestDatabase() {
        String name = AppConfig.dbName();
        if (!TEST_DB.equals(name)) {
            throw new AssertionError(
                    "Refusing to run CryptoVault tests against database '" + name
                            + "'. Tests require -Dcryptovault.db.name=" + TEST_DB
                            + " (set by maven-surefire; IDE runners must set it too).");
        }
    }

    private static void ensureSchema() throws Exception {
        String base = "jdbc:mariadb://" + AppConfig.dbHost() + ":" + AppConfig.dbPort();
        String creds = "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

        // Bootstrap connection to the always-present 'mysql' schema.
        try (Connection c = DriverManager.getConnection(base + "/mysql" + creds,
                AppConfig.dbUser(), AppConfig.dbPassword());
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE IF NOT EXISTS " + TEST_DB
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }

        // Base schema + migrations, with the dev DB name rewritten to the
        // test schema. Files are idempotent so re-runs are safe.
        applySql(base + "/" + TEST_DB + creds, Path.of("database", "cryptovault_db.sql"));
        applySql(base + "/" + TEST_DB + creds,
                Path.of("database", "migrations", "007_usd_cash_asset.sql"));
        applySql(base + "/" + TEST_DB + creds,
                Path.of("database", "migrations", "008_portfolio_analytics.sql"));
    }

    private static void applySql(String jdbcUrl, Path file) throws Exception {
        // Strip '--' comments BEFORE splitting — comment text may itself
        // contain semicolons which would corrupt statement boundaries.
        String sql = stripLineComments(Files.readString(file))
                .replace("cryptovault_db", TEST_DB);
        try (Connection c = DriverManager.getConnection(jdbcUrl,
                AppConfig.dbUser(), AppConfig.dbPassword());
             Statement s = c.createStatement()) {
            for (String raw : sql.split(";")) {
                String stmt = raw.trim();
                if (!stmt.isEmpty()) {
                    s.execute(stmt);
                }
            }
        }
    }

    /** Removes '--' line comments so comment-only fragments are skipped. */
    private static String stripLineComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        for (String line : sql.split("\n", -1)) {
            int idx = line.indexOf("--");
            out.append(idx >= 0 ? line.substring(0, idx) : line).append('\n');
        }
        return out.toString();
    }
}
