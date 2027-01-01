package com.cryptovault.utils;

import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.User;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.service.impl.DemoMarketData;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Idempotent demo-data seeder for the local demo environment.
 *
 * Run manually:
 *   java -cp "target/classes;<deps>" com.cryptovault.utils.DemoDataSeeder [email]
 *
 * Also invoked automatically at startup when {@code -Dcryptovault.dev=true}.
 * Every step checks before writing — safe to run repeatedly.
 *
 * Seeds: portfolio holdings + 90 days of snapshots, BTC/ETH/SOL daily
 * price history (benchmark + volatility), notifications, varied audit
 * entries, and a few extra users covering ACTIVE/SUSPENDED/PENDING.
 */
public final class DemoDataSeeder {

    private static final String DEFAULT_USER = "demo@cryptovault.local";
    private static final String DEMO_PASSWORD = "DemoPass123!";
    private static final BigDecimal STARTING_USD = new BigDecimal("10000");
    private static final int HISTORY_DAYS = 90;

    private DemoDataSeeder() { }

    public static void main(String[] args) {
        seed(args.length > 0 ? args[0] : DEFAULT_USER);
    }

    /** Dev-mode entry point — never throws, never blocks startup. */
    public static void seedQuietly() {
        try {
            seed(DEFAULT_USER);
        } catch (Throwable t) {
            System.err.println("DemoDataSeeder skipped: " + t.getMessage());
        }
    }

    public static void seed(String email) {
        UserDAO userDAO = new UserDAOImpl();
        WalletDAO walletDAO = new WalletDAOImpl();

        Optional<User> found = userDAO.findByEmail(email);
        if (found.isEmpty()) {
            System.out.println("DemoDataSeeder: user '" + email + "' not found — skipped.");
            return;
        }
        User user = found.get();
        if (demoResetMarkerPresent()) {
            System.out.println("DemoDataSeeder: database was reset by DemoResetSeeder "
                    + "(DEMO_RESET marker found) — skipping legacy seed for " + email);
            return;
        }
        Optional<Wallet> wallet = walletDAO.findDefaultForUser(user.getId());
        if (wallet.isEmpty()) {
            System.out.println("DemoDataSeeder: user '" + email + "' has no wallet — skipped.");
            return;
        }
        long walletId = wallet.get().getId();

        seedHoldings(walletId);
        seedSnapshots(user.getId(), walletId);
        seedPriceHistory();
        seedNotifications(user.getId());
        seedAuditTrail(user);
        seedExtraUsers();
        System.out.println("DemoDataSeeder: done for " + email);
    }

    /**
     * True when {@link DemoResetSeeder} has rebuilt this database — it
     * writes a DEMO_RESET audit marker and produces a superset of this
     * legacy seed, so auto-seeding must not add its extra users on top.
     */
    private static boolean demoResetMarkerPresent() {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM audit_logs WHERE action = 'DEMO_RESET'")) {
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        } catch (SQLException ex) {
            return false; // can't tell → keep legacy behaviour
        }
    }

    // ------------------------------------------------------------------
    // Holdings: ensure BTC/ETH/SOL + USD cash exist on the default wallet.
    // ------------------------------------------------------------------

    private static void seedHoldings(long walletId) {
        try (Connection conn = DatabaseManager.getConnection()) {
            Map<String, Long> cryptoIds = cryptoIds(conn);
            Map<String, BigDecimal[]> wanted = new LinkedHashMap<>();
            wanted.put("BTC", new BigDecimal[]{new BigDecimal("0.35"), new BigDecimal("42000")});
            wanted.put("ETH", new BigDecimal[]{new BigDecimal("1.25"), new BigDecimal("3100")});
            wanted.put("SOL", new BigDecimal[]{new BigDecimal("12"), new BigDecimal("145")});
            wanted.put("USD", new BigDecimal[]{STARTING_USD, BigDecimal.ONE});

            for (Map.Entry<String, BigDecimal[]> e : wanted.entrySet()) {
                Long cid = cryptoIds.get(e.getKey());
                if (cid == null) continue;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT IGNORE INTO wallet_assets " +
                                "(wallet_id, crypto_id, quantity, avg_buy_price, total_invested) " +
                                "VALUES (?, ?, ?, ?, ?)")) {
                    BigDecimal qty = e.getValue()[0];
                    BigDecimal avg = e.getValue()[1];
                    ps.setLong(1, walletId);
                    ps.setLong(2, cid);
                    ps.setBigDecimal(3, qty);
                    ps.setBigDecimal(4, avg);
                    ps.setBigDecimal(5, qty.multiply(avg));
                    ps.executeUpdate();
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("seedHoldings failed", ex);
        }
    }

    // ------------------------------------------------------------------
    // Snapshots: rebuild 91 daily portfolio_snapshots rows (today-90..today)
    // with a realistic uptrend + noise, ending at the current estimate.
    // ------------------------------------------------------------------

    private static void seedSnapshots(long userId, long walletId) {
        try (Connection conn = DatabaseManager.getConnection()) {
            Map<String, Long> cryptoIds = cryptoIds(conn);
            BigDecimal invested = BigDecimal.ZERO;
            BigDecimal current = BigDecimal.ZERO;
            int assetCount = 0;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT c.symbol, wa.quantity, wa.total_invested " +
                            "FROM wallet_assets wa JOIN cryptocurrencies c ON c.id = wa.crypto_id " +
                            "WHERE wa.wallet_id = ?")) {
                ps.setLong(1, walletId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String sym = rs.getString("symbol");
                        BigDecimal qty = rs.getBigDecimal("quantity");
                        invested = invested.add(rs.getBigDecimal("total_invested"));
                        BigDecimal px = "USD".equalsIgnoreCase(sym)
                                ? BigDecimal.ONE : DemoMarketData.price(sym);
                        if (px != null) current = current.add(qty.multiply(px));
                        assetCount++;
                    }
                }
            }
            if (current.signum() <= 0) current = invested.max(BigDecimal.ONE);
            if (invested.signum() <= 0) invested = STARTING_USD;

            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM portfolio_snapshots WHERE user_id = ?")) {
                del.setLong(1, userId);
                del.executeUpdate();
            }

            LocalDateTime now = LocalDateTime.now();
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO portfolio_snapshots " +
                            "(user_id, total_value_usd, invested_usd, asset_count, recorded_at) " +
                            "VALUES (?, ?, ?, ?, ?)")) {
                for (int d = HISTORY_DAYS; d >= 0; d--) {
                    // value(d): start ~78% of current, smooth climb + noise
                    double progress = 1.0 - (double) d / HISTORY_DAYS;
                    double noise = 1.0 + 0.04 * Math.sin(d * 1.31) + 0.025 * Math.cos(d * 2.17);
                    BigDecimal value = current.multiply(BigDecimal.valueOf(0.78 + 0.22 * progress))
                            .multiply(BigDecimal.valueOf(noise))
                            .setScale(8, RoundingMode.HALF_UP);
                    LocalDateTime ts = now.minusDays(d).withHour(9 + (d % 10)).withMinute(d % 60).withSecond(0);
                    ins.setLong(1, userId);
                    ins.setBigDecimal(2, value);
                    ins.setBigDecimal(3, invested.setScale(8, RoundingMode.HALF_UP));
                    ins.setInt(4, assetCount);
                    ins.setTimestamp(5, Timestamp.valueOf(ts));
                    ins.addBatch();
                }
                ins.executeBatch();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("seedSnapshots failed", ex);
        }
    }

    // ------------------------------------------------------------------
    // Price history: daily synthetic series for held coins so the BTC
    // benchmark and volatility metrics have a real 90d window.
    // Recent rows (last 5 days) are left untouched — they are genuine.
    // ------------------------------------------------------------------

    private static void seedPriceHistory() {
        try (Connection conn = DatabaseManager.getConnection()) {
            Map<String, Long> ids = cryptoIds(conn);
            String[] syms = {"BTC", "ETH", "SOL"};
            LocalDateTime now = LocalDateTime.now();
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM price_history WHERE crypto_id = ? " +
                            "AND recorded_at < ?")) {
                for (String s : syms) {
                    Long cid = ids.get(s);
                    if (cid == null) continue;
                    del.setLong(1, cid);
                    del.setTimestamp(2, Timestamp.valueOf(now.minusDays(5)));
                    del.addBatch();
                }
                del.executeBatch();
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO price_history " +
                            "(crypto_id, price_usd, market_cap_usd, volume_24h_usd, " +
                            "change_24h_pct, recorded_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                for (String s : syms) {
                    Long cid = ids.get(s);
                    BigDecimal base = DemoMarketData.price(s);
                    BigDecimal supply = DemoMarketData.supply(s);
                    if (cid == null || base == null || supply == null) continue;
                    for (int d = HISTORY_DAYS; d >= 5; d--) {
                        double progress = 1.0 - (double) d / HISTORY_DAYS; // 0→~0.94
                        double wave = 1.0 + 0.06 * Math.sin(d * 1.7 + s.hashCode() % 7)
                                + 0.03 * Math.cos(d * 0.9);
                        BigDecimal px = base.multiply(BigDecimal.valueOf(0.70 + 0.30 * progress))
                                .multiply(BigDecimal.valueOf(wave));
                        BigDecimal mcap = px.multiply(supply);
                        ins.setLong(1, cid);
                        ins.setBigDecimal(2, px.setScale(8, RoundingMode.HALF_UP));
                        ins.setBigDecimal(3, mcap.setScale(2, RoundingMode.HALF_UP));
                        ins.setBigDecimal(4, mcap.multiply(new BigDecimal("0.035"))
                                .setScale(2, RoundingMode.HALF_UP));
                        ins.setBigDecimal(5, BigDecimal.valueOf(
                                2.0 * Math.sin(d * 0.8)).setScale(4, RoundingMode.HALF_UP));
                        ins.setTimestamp(6, Timestamp.valueOf(
                                now.minusDays(d).withHour(12).withMinute(d % 60).withSecond(0)));
                        ins.addBatch();
                    }
                }
                ins.executeBatch();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("seedPriceHistory failed", ex);
        }
    }

    // ------------------------------------------------------------------
    // Notifications: a starter set so the Activity Center isn't empty.
    // ------------------------------------------------------------------

    private static void seedNotifications(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement check = conn.prepareStatement(
                     "SELECT COUNT(*) FROM notifications WHERE user_id = ?")) {
            check.setLong(1, userId);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next() && rs.getLong(1) > 0) return; // already seeded
            }
            Object[][] items = {
                    {"SYSTEM", "Welcome to CryptoVault",
                            "Your demo account is ready — $10,000 in virtual funds "
                                    + "were credited to your Main Wallet."},
                    {"TRANSACTION", "Virtual funds credited",
                            "DEPOSIT of $10,000.00 to Main Wallet (simulated)."},
                    {"PRICE_MOVEMENT", "BTC momentum",
                            "Bitcoin moved +2.4% over the last 24 hours."},
                    {"SYSTEM", "Portfolio snapshots enabled",
                            "Daily portfolio value snapshots are recorded automatically "
                                    + "to power Analytics charts."},
                    {"SECURITY", "Security tip",
                            "Use a strong, unique password — your account protects "
                                    + "simulated funds only, but good habits carry over."}
            };
            LocalDateTime now = LocalDateTime.now();
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO notifications (user_id, type, title, message, is_read, created_at) " +
                            "VALUES (?, ?, ?, ?, 0, ?)")) {
                for (int i = 0; i < items.length; i++) {
                    ins.setLong(1, userId);
                    ins.setString(2, (String) items[i][0]);
                    ins.setString(3, (String) items[i][1]);
                    ins.setString(4, (String) items[i][2]);
                    ins.setTimestamp(5, Timestamp.valueOf(now.minusHours(6L * (items.length - i))));
                    ins.addBatch();
                }
                ins.executeBatch();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("seedNotifications failed", ex);
        }
    }

    // ------------------------------------------------------------------
    // Audit trail: a believable spread of event types for the demo user.
    // ------------------------------------------------------------------

    private static void seedAuditTrail(User user) {
        Object[][] events = {
                {"USER_REGISTER", "USER", "{\"role\":\"USER\",\"via\":\"demo_seed\"}", 12},
                {"LOGIN_SUCCESS", "USER", "{\"method\":\"password\"}", 11},
                {"LOGIN_FAILED", "USER", "{\"reason\":\"invalid_credentials\"}", 10},
                {"LOGIN_FAILED", "USER", "{\"reason\":\"invalid_credentials\"}", 10},
                {"WALLET_CREATE", "wallet", "{\"name\":\"Main Wallet\",\"type\":\"SPOT\"}", 9},
                {"TRADE_BUY", "wallet", "{\"from\":\"USD\",\"to\":\"BTC\",\"via\":\"demo_seed\"}", 8},
                {"TRADE_BUY", "wallet", "{\"from\":\"USD\",\"to\":\"ETH\",\"via\":\"demo_seed\"}", 7},
                {"TRADE_SWAP", "wallet", "{\"from\":\"SOL\",\"to\":\"ETH\",\"via\":\"demo_seed\"}", 6},
                {"WALLET_TRANSFER", "wallet", "{\"from\":1,\"to\":2,\"crypto\":\"USD\"}", 5},
                {"PASSWORD_CHANGE", "USER", "{\"via\":\"profile\"}", 4},
                {"LOGIN_SUCCESS", "USER", "{\"method\":\"password\"}", 3},
                {"LOGOUT", "USER", "{\"client\":\"desktop\"}", 2},
                {"LOGIN_SUCCESS", "USER", "{\"method\":\"password\"}", 1},
        };
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement check = conn.prepareStatement(
                     "SELECT COUNT(*) FROM audit_logs WHERE actor_user_id = ? " +
                             "AND details_json LIKE '%demo_seed%'")) {
            check.setLong(1, user.getId());
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next() && rs.getLong(1) > 0) return; // already seeded
            }
            LocalDateTime now = LocalDateTime.now();
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO audit_logs (actor_user_id, actor_username, action, " +
                            "entity_type, entity_id, details_json, ip_address, created_at) " +
                            "VALUES (?, ?, ?, ?, NULL, ?, ?, ?)")) {
                for (Object[] e : events) {
                    ins.setLong(1, user.getId());
                    ins.setString(2, user.getUsername());
                    ins.setString(3, (String) e[0]);
                    ins.setString(4, (String) e[1]);
                    ins.setString(5, (String) e[2]);
                    ins.setString(6, AuditMeta.LOCAL_IP);
                    ins.setTimestamp(7, Timestamp.valueOf(
                            now.minusDays((Integer) e[3]).withHour(10 + (Integer) e[3] % 8)));
                    ins.addBatch();
                }
                ins.executeBatch();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("seedAuditTrail failed", ex);
        }
    }

    // ------------------------------------------------------------------
    // Extra users covering ACTIVE / SUSPENDED / PENDING for the admin UI.
    // ------------------------------------------------------------------

    private static void seedExtraUsers() {
        Object[][] specs = {
                {"suspended.demo@cryptovault.local", "Rania Demo", "SUSPENDED"},
                {"pending.demo@cryptovault.local", "Omar Demo", "PENDING"},
                {"avery.demo@cryptovault.local", "Avery Demo", "ACTIVE"},
                {"jordan.demo@cryptovault.local", "Jordan Demo", "ACTIVE"},
        };
        UserDAO userDAO = new UserDAOImpl();
        WalletDAO walletDAO = new WalletDAOImpl();
        String hash = PasswordHasher.hash(DEMO_PASSWORD);
        for (Object[] s : specs) {
            String email = (String) s[0];
            if (userDAO.existsByEmail(email)) continue;
            try (Connection conn = DatabaseManager.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    long uid = insertUser(conn, (String) s[1], email,
                            uniqueUsername(email), hash, (String) s[2]);
                    if ("ACTIVE".equals(s[2])) {
                        long wid = insertWallet(conn, uid, "Main Wallet");
                        insertUsdGrant(conn, uid, wid);
                    }
                    conn.commit();
                } catch (Exception e) {
                    conn.rollback();
                    throw e;
                }
            } catch (SQLException ex) {
                throw new IllegalStateException("seedExtraUsers failed", ex);
            }
        }
    }

    private static long insertUser(Connection conn, String fullName, String email,
                                   String username, String hash, String status)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO users (username, email, password_hash, full_name, role, status) " +
                        "VALUES (?, ?, ?, ?, 'USER', ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, email);
            ps.setString(3, hash);
            ps.setString(4, fullName);
            ps.setString(5, status);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static long insertWallet(Connection conn, long userId, String name)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO wallets (user_id, name, wallet_type, is_default, status) " +
                        "VALUES (?, ?, 'SPOT', 1, 'ACTIVE')",
                java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setString(2, name);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    /** USD cash asset + DEPOSIT ledger row mirroring registration grants. */
    private static void insertUsdGrant(Connection conn, long userId, long walletId)
            throws SQLException {
        Long usdId;
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id FROM cryptocurrencies WHERE symbol = 'USD'")) {
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                usdId = rs.getLong(1);
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT IGNORE INTO wallet_assets " +
                        "(wallet_id, crypto_id, quantity, avg_buy_price, total_invested) " +
                        "VALUES (?, ?, ?, 1, ?)")) {
            ps.setLong(1, walletId);
            ps.setLong(2, usdId);
            ps.setBigDecimal(3, STARTING_USD);
            ps.setBigDecimal(4, STARTING_USD);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO transactions (transaction_uuid, user_id, wallet_id, crypto_id, " +
                        "type, quantity, price_per_unit, total_amount, fee_amount, fee_currency, " +
                        "status, is_demo, description, metadata_json) " +
                        "VALUES (?, ?, ?, ?, 'DEPOSIT', ?, 1, ?, 0, 'USD', 'COMPLETED', 1, " +
                        "'Virtual starting funds', '{\"kind\":\"starting_funds\"}')")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setLong(2, userId);
            ps.setLong(3, walletId);
            ps.setLong(4, usdId);
            ps.setBigDecimal(5, STARTING_USD);
            ps.setBigDecimal(6, STARTING_USD);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private static Map<String, Long> cryptoIds(Connection conn) throws SQLException {
        Map<String, Long> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, symbol FROM cryptocurrencies");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) map.put(rs.getString("symbol").toUpperCase(), rs.getLong("id"));
        }
        return map;
    }

    private static String uniqueUsername(String email) {
        String base = email.substring(0, email.indexOf('@'))
                .replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (base.length() > 40) base = base.substring(0, 40);
        UserDAO dao = new UserDAOImpl();
        String candidate = base;
        int suffix = 1;
        while (dao.existsByUsername(candidate)) {
            candidate = base + "_" + (++suffix);
        }
        return candidate;
    }
}
