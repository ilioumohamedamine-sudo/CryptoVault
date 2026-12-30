package com.cryptovault.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Central application configuration. Credentials are NEVER bundled in the
 * packaged artifact. Values are resolved in order:
 *
 *   1. classpath {@code /db.properties} (only present if a developer
 *      intentionally re-adds it — excluded from Maven resources),
 *   2. {@code ./config/db.properties} or {@code ./db.properties}
 *      (working directory — e.g. the project root),
 *   3. {@code ~/.cryptovault/db.properties} (per-user config),
 *   4. built-in defaults for local XAMPP development.
 *
 * Copy {@code src/main/resources/db.properties.example} to one of the
 * filesystem locations above and fill in real values. Never commit real
 * credentials — the file is git-ignored and excluded from packaging.
 */
public final class AppConfig {

    private static final Properties PROPS = new Properties();

    static {
        loadClasspath();
        loadFirstExisting(
                Path.of("config", "db.properties"),
                Path.of("db.properties"),
                Path.of(System.getProperty("user.home"), ".cryptovault", "db.properties"));
    }

    private static void loadClasspath() {
        try (InputStream in = AppConfig.class.getResourceAsStream("/db.properties")) {
            if (in != null) PROPS.load(in);
        } catch (IOException e) {
            throw new ExceptionInInitializerError("Failed to load db.properties: " + e.getMessage());
        }
    }

    /** Load the first existing file; later files do not override earlier ones. */
    private static void loadFirstExisting(Path... candidates) {
        for (Path p : candidates) {
            if (!Files.isRegularFile(p)) continue;
            try (InputStream in = Files.newInputStream(p)) {
                Properties file = new Properties();
                file.load(in);
                // File values fill in anything not already set — first found wins.
                for (String name : file.stringPropertyNames()) {
                    PROPS.putIfAbsent(name, file.getProperty(name));
                }
            } catch (IOException e) {
                throw new ExceptionInInitializerError(
                        "Failed to load " + p + ": " + e.getMessage());
            }
            return;
        }
    }

    private AppConfig() {
    }

    /**
     * System properties {@code -Dcryptovault.db.host|port|name|user|password}
     * override file config — used by the test suite to target cryptovault_test.
     */
    private static String sysProp(String key) {
        return System.getProperty("cryptovault.db." + key);
    }

    private static String setting(String sysKey, String propKey, String def) {
        String sys = sysProp(sysKey);
        if (sys != null && !sys.isBlank()) return sys;
        return PROPS.getProperty(propKey, def);
    }

    public static String dbHost() {
        return setting("host", "db.host", "localhost");
    }

    public static int dbPort() {
        return Integer.parseInt(setting("port", "db.port", "3306"));
    }

    public static String dbName() {
        return setting("name", "db.name", "cryptovault_db");
    }

    public static String dbUser() {
        return setting("user", "db.user", "root");
    }

    public static String dbPassword() {
        String sys = sysProp("password");
        if (sys != null) return sys; // allow intentionally-empty override
        return PROPS.getProperty("db.password", "");
    }

    public static int dbPoolMax() {
        return Integer.parseInt(setting("pool.max", "db.pool.max", "10"));
    }

    public static String jdbcUrl() {
        return "jdbc:mariadb://" + dbHost() + ":" + dbPort() + "/" + dbName()
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
                + "&maxPoolSize=" + dbPoolMax();
    }

    /** CoinGecko public API base URL. */
    public static String coingeckoBaseUrl() {
        return "https://api.coingecko.com/api/v3";
    }

    // ---------- Trading engine (Phase 7) ----------

    /**
     * Simulated trading fee rate (e.g. 0.001 = 0.1%). This is a SIMULATION
     * fee for the demo engine — not a real exchange fee. Override with
     * -Dcryptovault.trade.fee.rate=0.002.
     */
    public static java.math.BigDecimal tradeFeeRate() {
        return new java.math.BigDecimal(
                System.getProperty("cryptovault.trade.fee.rate",
                        PROPS.getProperty("trade.fee.rate", "0.001")));
    }

    /** Quote validity window in seconds before re-quote is required. */
    public static long tradeQuoteTtlSeconds() {
        return Long.parseLong(System.getProperty("cryptovault.trade.quote.ttl",
                PROPS.getProperty("trade.quote.ttl.seconds", "60")));
    }

    /**
     * Maximum relative price drift (e.g. 0.005 = 0.5%) allowed between
     * quote creation and execution before the quote is rejected.
     */
    public static java.math.BigDecimal tradePriceTolerance() {
        return new java.math.BigDecimal(
                System.getProperty("cryptovault.trade.price.tolerance",
                        PROPS.getProperty("trade.price.tolerance", "0.005")));
    }
}
