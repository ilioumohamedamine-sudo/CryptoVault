package com.cryptovault.utils;

import com.cryptovault.config.AppConfig;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.service.impl.DemoMarketData;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Destructive demo reset — rebuilds the DEVELOPMENT database into a clean,
 * credible demo state. Wipes every table and reseeds:
 *
 *   - 1 admin (admin@cryptovault.local / AdminPass123!)
 *   - 1 demo user (demo@cryptovault.local / DemoPass123!)
 *   - 4 realistic users covering ACTIVE / SUSPENDED / PENDING
 *   - 11 listed cryptocurrencies (featured flags + sort order) + USD cash
 *   - ~250 transactions: initial grant, BUY/SELL, SWAP pairs, SEND/RECEIVE
 *   - 91 daily portfolio snapshots (~3 months) + BTC/ETH/SOL price history
 *   - ~50 varied audit log entries with realistic IPs and JSON details
 *   - 5 notifications for the demo user
 *
 * Run (after {@code mvn compile}):
 *   mvn compile exec:java -Dexec.mainClass=com.cryptovault.utils.DemoResetSeeder "-Dexec.args=--clean-demo"
 *
 * Safety: refuses to run without the explicit {@code --clean-demo} argument
 * and refuses to target the {@code cryptovault_test} schema used by tests.
 */
public final class DemoResetSeeder {

    private static final String DEMO_PASSWORD = "DemoPass123!";
    private static final String ADMIN_PASSWORD = "AdminPass123!";
    private static final int SNAPSHOT_DAYS = 90; // 91 rows: today-90 .. today
    private static final int ACTIVITY_DAYS = 200;

    private DemoResetSeeder() { }

    public static void main(String[] args) {
        boolean confirmed = false;
        for (String a : args) {
            if ("--clean-demo".equals(a)) confirmed = true;
        }
        if (!confirmed) {
            System.err.println("Refusing to run: this command WIPES the database. "
                    + "Pass --clean-demo to confirm, e.g.");
            System.err.println("  mvn compile exec:java "
                    + "-Dexec.mainClass=com.cryptovault.utils.DemoResetSeeder "
                    + "\"-Dexec.args=--clean-demo\"");
            System.exit(1);
        }
        String db = AppConfig.dbName();
        if ("cryptovault_test".equals(db)) {
            System.err.println("Refusing to run: resolved database is the TEST schema '"
                    + db + "'. DemoResetSeeder only targets the dev database.");
            System.exit(1);
        }
        System.out.println("DemoResetSeeder: resetting database '" + db + "' on "
                + AppConfig.dbHost() + ":" + AppConfig.dbPort());
        reset();
    }

    public static void reset() {
        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                wipe(conn);
                Map<String, Long> cryptoIds = seedCryptos(conn);

                // ---- users ----
                String adminHash = PasswordHasher.hash(ADMIN_PASSWORD);
                String demoHash = PasswordHasher.hash(DEMO_PASSWORD);
                String userHash = PasswordHasher.hash(DEMO_PASSWORD);

                long adminId = insertUser(conn, "admin", "admin@cryptovault.local",
                        "CryptoVault Admin", "ADMIN", "ACTIVE", adminHash,
                        LocalDateTime.now().minusHours(3), 0, null);
                long demoId = insertUser(conn, "demo", "demo@cryptovault.local",
                        "Alex Demo", "USER", "ACTIVE", demoHash,
                        LocalDateTime.now().minusHours(5), 0, null);
                long emmaId = insertUser(conn, "emma.carter", "emma.carter@mailbox.io",
                        "Emma Carter", "USER", "ACTIVE", userHash,
                        LocalDateTime.now().minusDays(1).minusHours(4), 0, null);
                long liamId = insertUser(conn, "liam.novak", "liam.novak@mailbox.io",
                        "Liam Novak", "USER", "ACTIVE", userHash,
                        LocalDateTime.now().minusDays(2).minusHours(7), 0, null);
                long sofiaId = insertUser(conn, "sofia.marin", "sofia.marin@mailbox.io",
                        "Sofia Marin", "USER", "SUSPENDED", userHash,
                        LocalDateTime.now().minusDays(12), 2, null);
                long noahId = insertUser(conn, "noah.fischer", "noah.fischer@mailbox.io",
                        "Noah Fischer", "USER", "PENDING", userHash,
                        null, 0, null);

                // ---- wallets ----
                Map<Long, Sim> sims = new LinkedHashMap<>();
                long demoMain = insertWallet(conn, demoId, "Main Wallet", "SPOT", true);
                long demoVault = insertWallet(conn, demoId, "Vault Savings", "SAVINGS", false);
                sims.put(demoMain, new Sim(conn, demoId, demoMain));
                sims.put(demoVault, new Sim(conn, demoId, demoVault));
                long emmaMain = insertWallet(conn, emmaId, "Main Wallet", "SPOT", true);
                sims.put(emmaMain, new Sim(conn, emmaId, emmaMain));
                long liamMain = insertWallet(conn, liamId, "Main Wallet", "SPOT", true);
                sims.put(liamMain, new Sim(conn, liamId, liamMain));
                long sofiaMain = insertWallet(conn, sofiaId, "Main Wallet", "SPOT", true);
                sims.put(sofiaMain, new Sim(conn, sofiaId, sofiaMain));

                // ---- transactions ----
                seedActivity(conn, cryptoIds, sims, demoMain, demoVault,
                        emmaMain, liamMain, sofiaMain,
                        demoId, emmaId, liamId, sofiaId);

                // Persist computed balances as wallet_assets.
                for (Sim s : sims.values()) s.flushAssets();

                // ---- portfolio snapshots (91 daily rows for the demo user,
                //      aggregated across ALL of the user's wallets) ----
                List<Sim> demoWallets = sims.values().stream()
                        .filter(s -> s.userId == demoId).toList();
                seedSnapshots(conn, demoId, demoWallets, cryptoIds);

                // ---- price history: BTC/ETH/SOL daily ----
                seedPriceHistory(conn, cryptoIds);

                // ---- notifications: 5 for the demo user ----
                seedNotifications(conn, demoId);

                // ---- watchlist: a few tracked assets for the demo user ----
                seedWatchlist(conn, demoId, cryptoIds);

                // ---- audit trail: ~50 varied entries ----
                seedAuditLogs(conn, adminId, demoId, emmaId, liamId,
                        sofiaId, noahId, demoMain, demoVault, emmaMain, liamMain,
                        sofiaMain);

                // Marker row: tells the legacy dev auto-seed (DemoDataSeeder) that
        // this database was rebuilt by the reset and must not be topped up.
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO audit_logs (actor_user_id, actor_username, action, "
                        + "entity_type, entity_id, details_json, ip_address, created_at) "
                        + "VALUES (?, 'admin', 'DEMO_RESET', 'USER', ?, "
                        + "'{\"via\":\"DemoResetSeeder\",\"demo_user\":\"demo@cryptovault.local\"}', "
                        + "'127.0.0.1', ?)")) {
            ps.setLong(1, adminId);
            ps.setLong(2, demoId);
            ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
            ps.executeUpdate();
        }

        conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("DemoResetSeeder failed", e);
        }
        System.out.println("DemoResetSeeder: reset complete. "
                + "Login: admin@cryptovault.local / " + ADMIN_PASSWORD
                + "  ·  demo@cryptovault.local / " + DEMO_PASSWORD);
    }

    // ==================================================================
    // wipe + catalogue
    // ==================================================================

    private static void wipe(Connection conn) throws SQLException {
        String[] tables = {
                "notifications", "portfolio_snapshots", "investment_goals",
                "audit_logs", "transactions", "wallet_assets", "watchlist",
                "wallets", "price_history", "cryptocurrencies", "users"
        };
        try (Statement st = conn.createStatement()) {
            st.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String t : tables) {
                st.executeUpdate("DELETE FROM " + t);
            }
            st.execute("SET FOREIGN_KEY_CHECKS = 1");
        }
    }

    /** 11 listed cryptos (featured flags + sort order) + USD cash pseudo-asset. */
    private static Map<String, Long> seedCryptos(Connection conn) throws SQLException {
        String[][] coins = {
                {"BTC", "Bitcoin", "bitcoin", "1", "1"},
                {"ETH", "Ethereum", "ethereum", "1", "2"},
                {"SOL", "Solana", "solana", "1", "3"},
                {"BNB", "BNB", "binancecoin", "1", "4"},
                {"XRP", "XRP", "ripple", "1", "5"},
                {"ADA", "Cardano", "cardano", "1", "6"},
                {"DOGE", "Dogecoin", "dogecoin", "1", "7"},
                {"USDT", "Tether", "tether", "0", "8"},
                {"USDC", "USD Coin", "usd-coin", "0", "9"},
                {"LINK", "Chainlink", "chainlink", "0", "10"},
                {"DOT", "Polkadot", "polkadot", "0", "11"},
                {"USD", "US Dollar (cash)", "", "0", "0"},
        };
        Map<String, Long> ids = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO cryptocurrencies (symbol, name, gecko_id, is_active, "
                        + "is_featured, sort_order) VALUES (?, ?, ?, 1, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            for (String[] c : coins) {
                ps.setString(1, c[0]);
                ps.setString(2, c[1]);
                ps.setString(3, c[2].isEmpty() ? null : c[2]);
                ps.setInt(4, Integer.parseInt(c[3]));
                ps.setInt(5, Integer.parseInt(c[4]));
                ps.addBatch();
            }
            ps.executeBatch();
        }
        // Re-select ids (generated keys per batch are driver-dependent).
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, symbol FROM cryptocurrencies");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) ids.put(rs.getString("symbol"), rs.getLong("id"));
        }
        return ids;
    }

    // ==================================================================
    // users / wallets
    // ==================================================================

    private static long insertUser(Connection conn, String username, String email,
                                   String fullName, String role, String status,
                                   String hash, LocalDateTime lastLogin,
                                   int failedAttempts, LocalDateTime lockedUntil)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO users (username, email, password_hash, full_name, role, "
                        + "status, failed_login_attempts, locked_until, last_login_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, email);
            ps.setString(3, hash);
            ps.setString(4, fullName);
            ps.setString(5, role);
            ps.setString(6, status);
            ps.setInt(7, failedAttempts);
            ps.setTimestamp(8, lockedUntil == null ? null : Timestamp.valueOf(lockedUntil));
            ps.setTimestamp(9, lastLogin == null ? null : Timestamp.valueOf(lastLogin));
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static long insertWallet(Connection conn, long userId, String name,
                                     String type, boolean isDefault) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO wallets (user_id, name, wallet_type, is_default, status) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE')",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setString(2, name);
            ps.setString(3, type);
            ps.setInt(4, isDefault ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    // ==================================================================
    // transaction simulation
    // ==================================================================

    private static final BigDecimal FEE_RATE = new BigDecimal("0.001"); // 0.1% simulated
    private static final String[] TRADEABLE = {
            "BTC", "ETH", "SOL", "BNB", "XRP", "ADA", "DOGE", "LINK", "DOT", "USDT"
    };

    /**
     * Deterministic pseudo-price: DemoMarketData base drifted by a smooth
     * per-day factor so historical trades look like they happened on
     * different market days.
     */
    private static BigDecimal px(String symbol, int dayIndex) {
        BigDecimal base = DemoMarketData.price(symbol);
        if (base == null) return null;
        if ("USD".equals(symbol)) return BigDecimal.ONE;
        double progress = (double) dayIndex / ACTIVITY_DAYS; // 0 oldest → 1 today
        double wave = 0.82 + 0.36 * progress
                + 0.05 * Math.sin(dayIndex * 1.7 + symbol.hashCode() % 5);
        return base.multiply(BigDecimal.valueOf(wave));
    }

    private record Bal(BigDecimal qty, BigDecimal invested) {
        Bal add(BigDecimal q, BigDecimal inv) {
            return new Bal(qty.add(q), invested.add(inv));
        }
        Bal sub(BigDecimal q) {
            BigDecimal avg = qty.signum() == 0 ? BigDecimal.ZERO
                    : invested.divide(qty, 10, RoundingMode.HALF_UP);
            return new Bal(qty.subtract(q), invested.subtract(q.multiply(avg)).max(BigDecimal.ZERO));
        }
        BigDecimal avg() {
            return qty.signum() == 0 ? BigDecimal.ZERO
                    : invested.divide(qty, 8, RoundingMode.HALF_UP);
        }
    }

    /** Per-wallet in-memory ledger; flushed to wallet_assets at the end. */
    private static final class Sim {
        final Connection conn;
        final long userId;
        final long walletId;
        final Map<Long, Bal> assets = new LinkedHashMap<>();
        final List<Long> txIds = new ArrayList<>(); // all tx ids, for audit links

        Sim(Connection conn, long userId, long walletId) {
            this.conn = conn;
            this.userId = userId;
            this.walletId = walletId;
        }

        Bal bal(long cryptoId) {
            return assets.getOrDefault(cryptoId, new Bal(BigDecimal.ZERO, BigDecimal.ZERO));
        }

        void credit(long cryptoId, BigDecimal qty, BigDecimal invested) {
            assets.put(cryptoId, bal(cryptoId).add(qty, invested));
        }

        void debit(long cryptoId, BigDecimal qty) {
            assets.put(cryptoId, bal(cryptoId).sub(qty));
        }

        void flushAssets() throws SQLException {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO wallet_assets (wallet_id, crypto_id, quantity, "
                            + "avg_buy_price, total_invested) VALUES (?, ?, ?, ?, ?)")) {
                for (Map.Entry<Long, Bal> e : assets.entrySet()) {
                    Bal b = e.getValue();
                    if (b.qty().signum() <= 0) continue;
                    ps.setLong(1, walletId);
                    ps.setLong(2, e.getKey());
                    ps.setBigDecimal(3, b.qty());
                    ps.setBigDecimal(4, b.avg());
                    ps.setBigDecimal(5, b.invested().setScale(8, RoundingMode.HALF_UP));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private static long insertTx(Connection conn, long userId, long walletId,
                                 long cryptoId, Long counterCryptoId, String type,
                                 BigDecimal qty, BigDecimal price, BigDecimal total,
                                 BigDecimal fee, String description, String metadata,
                                 LocalDateTime ts) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO transactions (transaction_uuid, user_id, wallet_id, "
                        + "crypto_id, type, counter_crypto_id, quantity, price_per_unit, "
                        + "total_amount, fee_amount, fee_currency, status, is_demo, "
                        + "description, metadata_json, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'USD', 'COMPLETED', 1, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setLong(2, userId);
            ps.setLong(3, walletId);
            ps.setLong(4, cryptoId);
            ps.setString(5, type);
            if (counterCryptoId == null) ps.setNull(6, java.sql.Types.BIGINT);
            else ps.setLong(6, counterCryptoId);
            ps.setBigDecimal(7, qty);
            ps.setBigDecimal(8, price);
            ps.setBigDecimal(9, total);
            ps.setBigDecimal(10, fee);
            ps.setString(11, description);
            ps.setString(12, metadata);
            ps.setTimestamp(13, Timestamp.valueOf(ts));
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private static LocalDateTime tsAt(int daysAgo, Random rnd) {
        return LocalDateTime.now().minusDays(daysAgo)
                .withHour(8 + rnd.nextInt(14))
                .withMinute(rnd.nextInt(60))
                .withSecond(rnd.nextInt(60));
    }

    private static BigDecimal feeOf(BigDecimal gross) {
        return gross.multiply(FEE_RATE).setScale(8, RoundingMode.HALF_UP);
    }

    /**
     * Builds the demo activity: initial grants + ~200 days of deterministic
     * BUY / SELL / SWAP / SEND / RECEIVE activity for the demo user, plus
     * lighter histories for the other active users.
     */
    private static void seedActivity(Connection conn, Map<String, Long> cryptoIds,
                                     Map<Long, Sim> sims,
                                     long demoMain, long demoVault,
                                     long emmaMain, long liamMain, long sofiaMain,
                                     long demoId, long emmaId, long liamId, long sofiaId)
            throws SQLException {
        Random rnd = new Random(20260101L);
        LocalDateTime now = LocalDateTime.now();

        // ---- initial grants (day ACTIVITY_DAYS ago) ----
        grant(conn, cryptoIds, sims.get(demoMain), demoId, new BigDecimal("10000"),
                ACTIVITY_DAYS, rnd);
        grant(conn, cryptoIds, sims.get(demoVault), demoId, new BigDecimal("4000"),
                ACTIVITY_DAYS - 3, rnd);
        grant(conn, cryptoIds, sims.get(emmaMain), emmaId, new BigDecimal("12500"),
                140, rnd);
        grant(conn, cryptoIds, sims.get(liamMain), liamId, new BigDecimal("7500"),
                160, rnd);
        grant(conn, cryptoIds, sims.get(sofiaMain), sofiaId, new BigDecimal("9000"),
                90, rnd);

        // ---- demo user: ~200 days of trading + internal transfers ----
        for (int d = ACTIVITY_DAYS - 1; d >= 0; d--) {
            Sim main = sims.get(demoMain);
            Sim vault = sims.get(demoVault);
            double roll = rnd.nextDouble();
            if (roll < 0.42) {
                buy(conn, cryptoIds, main, demoId, d, rnd);
            } else if (roll < 0.66) {
                sell(conn, cryptoIds, main, demoId, d, rnd);
            } else if (roll < 0.82) {
                swap(conn, cryptoIds, main, demoId, d, rnd);
            } else {
                transfer(conn, cryptoIds, main, vault, demoId, d, rnd);
            }
        }
        // A couple of cross-user receives for realism (Emma → demo).
        for (int i = 0; i < 3; i++) {
            receiveFrom(conn, cryptoIds, sims.get(emmaMain), sims.get(demoMain),
                    demoId, emmaId, 30 + i * 45, rnd);
        }

        // ---- other active users: modest histories ----
        lightHistory(conn, cryptoIds, sims.get(emmaMain), emmaId, 130, 22, rnd);
        lightHistory(conn, cryptoIds, sims.get(liamMain), liamId, 150, 16, rnd);
        lightHistory(conn, cryptoIds, sims.get(sofiaMain), sofiaId, 80, 9, rnd);
    }

    private static void grant(Connection conn, Map<String, Long> cryptoIds, Sim sim,
                              long userId, BigDecimal usd, int daysAgo, Random rnd)
            throws SQLException {
        Long usdId = cryptoIds.get("USD");
        if (usdId == null) return;
        LocalDateTime ts = tsAt(daysAgo, rnd);
        long txId = insertTx(conn, userId, sim.walletId, usdId, null, "DEPOSIT",
                usd, BigDecimal.ONE, usd, BigDecimal.ZERO,
                "Initial Grant — virtual demo funds",
                "{\"kind\":\"initial_grant\",\"source\":\"demo_seed\"}", ts);
        sim.txIds.add(txId);
        sim.credit(usdId, usd, usd);
    }

    private static void buy(Connection conn, Map<String, Long> cryptoIds, Sim sim,
                            long userId, int day, Random rnd)
            throws SQLException {
        Long usdId = cryptoIds.get("USD");
        String sym = TRADEABLE[rnd.nextInt(TRADEABLE.length)];
        // Stablecoins occasionally — "parking" funds is realistic.
        if (rnd.nextInt(10) == 0) sym = rnd.nextBoolean() ? "USDT" : "USDC";
        Long cid = cryptoIds.get(sym);
        BigDecimal usdBal = sim.bal(usdId).qty();
        if (cid == null || usdBal.compareTo(new BigDecimal("300")) < 0) return;

        BigDecimal spend = usdBal.multiply(new BigDecimal("0.08")
                .add(BigDecimal.valueOf(rnd.nextDouble() * 0.25)))
                .min(new BigDecimal("4000")).setScale(2, RoundingMode.HALF_UP);
        if (spend.signum() <= 0) return;
        BigDecimal price = px(sym, ACTIVITY_DAYS - day);
        if (price == null || price.signum() <= 0) return;
        BigDecimal fee = feeOf(spend);
        BigDecimal qty = spend.divide(price, 18, RoundingMode.HALF_UP);
        if (qty.signum() <= 0) return;

        LocalDateTime ts = tsAt(day, rnd);
        String group = UUID.randomUUID().toString().substring(0, 8);
        long txId = insertTx(conn, userId, sim.walletId, cid, null, "BUY",
                qty, price, spend, fee,
                "Buy " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " @ " + price.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"kind\":\"buy\"}", ts);
        sim.txIds.add(txId);
        sim.debit(usdId, spend.add(fee));
        sim.credit(cid, qty, spend);
    }

    private static void sell(Connection conn, Map<String, Long> cryptoIds, Sim sim,
                             long userId, int day, Random rnd) throws SQLException {
        Long usdId = cryptoIds.get("USD");
        // Pick a random non-USD holding with a meaningful balance.
        List<Long> held = new ArrayList<>();
        for (Map.Entry<Long, Bal> e : sim.assets.entrySet()) {
            if (!e.getKey().equals(usdId) && e.getValue().qty().signum() > 0) held.add(e.getKey());
        }
        if (held.isEmpty()) return;
        Long cid = held.get(rnd.nextInt(held.size()));
        Bal b = sim.bal(cid);
        BigDecimal qty = b.qty().multiply(new BigDecimal("0.15")
                .add(BigDecimal.valueOf(rnd.nextDouble() * 0.45)))
                .setScale(18, RoundingMode.DOWN);
        if (qty.signum() <= 0) return;
        String sym = symbolOf(cryptoIds, cid);
        BigDecimal price = px(sym, ACTIVITY_DAYS - day);
        if (price == null) return;
        BigDecimal gross = qty.multiply(price).setScale(8, RoundingMode.HALF_UP);
        BigDecimal fee = feeOf(gross);
        BigDecimal realized = gross.subtract(qty.multiply(b.avg()))
                .setScale(8, RoundingMode.HALF_UP);

        LocalDateTime ts = tsAt(day, rnd);
        String group = UUID.randomUUID().toString().substring(0, 8);
        long txId = insertTx(conn, userId, sim.walletId, cid, null, "SELL",
                qty, price, gross, fee,
                "Sell " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " @ " + price.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"kind\":\"sell\","
                        + "\"realized_pl_usd\":\"" + realized + "\"}", ts);
        sim.txIds.add(txId);
        sim.debit(cid, qty);
        sim.credit(usdId, gross.subtract(fee), gross.subtract(fee));
    }

    private static void swap(Connection conn, Map<String, Long> cryptoIds, Sim sim,
                             long userId, int day, Random rnd) throws SQLException {
        Long usdId = cryptoIds.get("USD");
        List<Long> held = new ArrayList<>();
        for (Map.Entry<Long, Bal> e : sim.assets.entrySet()) {
            if (!e.getKey().equals(usdId) && e.getValue().qty().signum() > 0) held.add(e.getKey());
        }
        if (held.isEmpty()) return;
        Long fromId = held.get(rnd.nextInt(held.size()));
        String fromSym = symbolOf(cryptoIds, fromId);
        String toSym = TRADEABLE[rnd.nextInt(TRADEABLE.length)];
        Long toId = cryptoIds.get(toSym);
        if (toId == null || toId.equals(fromId)) return;

        Bal src = sim.bal(fromId);
        BigDecimal srcQty = src.qty().multiply(new BigDecimal("0.1")
                .add(BigDecimal.valueOf(rnd.nextDouble() * 0.3)))
                .setScale(18, RoundingMode.DOWN);
        if (srcQty.signum() <= 0) return;
        BigDecimal fromPx = px(fromSym, ACTIVITY_DAYS - day);
        BigDecimal toPx = px(toSym, ACTIVITY_DAYS - day);
        if (fromPx == null || toPx == null || fromPx.signum() <= 0 || toPx.signum() <= 0) return;
        BigDecimal gross = srcQty.multiply(fromPx).setScale(8, RoundingMode.HALF_UP);
        BigDecimal fee = feeOf(gross);
        BigDecimal net = gross.subtract(fee);
        BigDecimal dstQty = net.divide(toPx, 18, RoundingMode.HALF_UP);
        if (dstQty.signum() <= 0) return;

        LocalDateTime ts = tsAt(day, rnd);
        String group = UUID.randomUUID().toString().substring(0, 8);
        long sellId = insertTx(conn, userId, sim.walletId, fromId, toId, "SWAP_SELL",
                srcQty, fromPx, gross, BigDecimal.ZERO.setScale(8),
                "Swap " + srcQty.stripTrailingZeros().toPlainString() + " " + fromSym
                        + " → " + toSym,
                "{\"trade_group\":\"" + group + "\",\"kind\":\"swap_sell\","
                        + "\"counter_crypto_id\":" + toId + "}", ts);
        sim.txIds.add(sellId);
        long buyId = insertTx(conn, userId, sim.walletId, toId, fromId, "SWAP_BUY",
                dstQty, toPx, gross, fee,
                "Swap → " + dstQty.stripTrailingZeros().toPlainString() + " " + toSym
                        + " @ " + toPx.setScale(2, RoundingMode.HALF_UP).toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"kind\":\"swap_buy\","
                        + "\"counter_crypto_id\":" + fromId + "}", ts.plusSeconds(2));
        sim.txIds.add(buyId);
        sim.debit(fromId, srcQty);
        sim.credit(toId, dstQty, net);
    }

    /** SEND/RECEIVE pair between the demo user's two wallets. */
    private static void transfer(Connection conn, Map<String, Long> cryptoIds,
                                 Sim from, Sim to, long userId, int day, Random rnd)
            throws SQLException {
        Long usdId = cryptoIds.get("USD");
        boolean moveUsd = rnd.nextInt(3) != 0;
        long cryptoId;
        BigDecimal qty;
        if (moveUsd) {
            BigDecimal bal = from.bal(usdId).qty();
            if (bal.compareTo(new BigDecimal("500")) < 0) return;
            qty = bal.multiply(new BigDecimal("0.05")
                    .add(BigDecimal.valueOf(rnd.nextDouble() * 0.3)))
                    .setScale(2, RoundingMode.HALF_UP);
            if (qty.signum() <= 0) return;
            cryptoId = usdId;
        } else {
            List<Long> held = new ArrayList<>();
            for (Map.Entry<Long, Bal> e : from.assets.entrySet()) {
                if (!e.getKey().equals(usdId) && e.getValue().qty().signum() > 0) {
                    held.add(e.getKey());
                }
            }
            if (held.isEmpty()) return;
            cryptoId = held.get(rnd.nextInt(held.size()));
            Bal b = from.bal(cryptoId);
            qty = b.qty().multiply(new BigDecimal("0.1")
                    .add(BigDecimal.valueOf(rnd.nextDouble() * 0.3)))
                    .setScale(18, RoundingMode.DOWN);
            if (qty.signum() <= 0) return;
        }
        String sym = symbolOf(cryptoIds, cryptoId);
        LocalDateTime ts = tsAt(day, rnd);
        String ref = "TRF-" + (100000 + rnd.nextInt(899999));
        BigDecimal price = "USD".equals(sym) ? BigDecimal.ONE : px(sym, ACTIVITY_DAYS - day);
        BigDecimal total = qty.multiply(price == null ? BigDecimal.ONE : price)
                .setScale(8, RoundingMode.HALF_UP);

        long sendId = insertTx(conn, userId, from.walletId, cryptoId, null, "SEND",
                qty, price == null ? BigDecimal.ONE : price, total, BigDecimal.ZERO,
                "Send " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " to Vault Savings (" + ref + ")",
                "{\"kind\":\"wallet_transfer\",\"ref\":\"" + ref + "\"}", ts);
        from.txIds.add(sendId);
        long recvId = insertTx(conn, userId, to.walletId, cryptoId, null, "RECEIVE",
                qty, price == null ? BigDecimal.ONE : price, total, BigDecimal.ZERO,
                "Receive " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " from Main Wallet (" + ref + ")",
                "{\"kind\":\"wallet_transfer\",\"ref\":\"" + ref + "\"}", ts.plusSeconds(3));
        to.txIds.add(recvId);

        // Move the balance, preserving average cost basis.
        Bal b = from.bal(cryptoId);
        BigDecimal movedInvested = b.qty().signum() == 0 ? BigDecimal.ZERO
                : b.invested().multiply(qty).divide(b.qty(), 8, RoundingMode.HALF_UP);
        from.debit(cryptoId, qty);
        // debit() already recomputes invested proportionally; credit receiver
        // with the same invested amount for a cost-basis-preserving transfer.
        to.credit(cryptoId, qty, movedInvested);
    }

    /** Cross-user RECEIVE: sender wallet loses funds, demo wallet gains. */
    private static void receiveFrom(Connection conn, Map<String, Long> cryptoIds,
                                    Sim from, Sim to, long toUserId, long fromUserId,
                                    int daysAgo, Random rnd) throws SQLException {
        Long usdId = cryptoIds.get("USD");
        List<Long> held = new ArrayList<>();
        for (Map.Entry<Long, Bal> e : from.assets.entrySet()) {
            if (!e.getKey().equals(usdId) && e.getValue().qty().signum() > 0) {
                held.add(e.getKey());
            }
        }
        if (held.isEmpty()) return;
        Long cid = held.get(rnd.nextInt(held.size()));
        Bal b = from.bal(cid);
        BigDecimal qty = b.qty().multiply(new BigDecimal("0.05"))
                .setScale(18, RoundingMode.DOWN);
        if (qty.signum() <= 0) return;
        String sym = symbolOf(cryptoIds, cid);
        BigDecimal price = px(sym, ACTIVITY_DAYS - daysAgo);
        if (price == null) return;
        BigDecimal total = qty.multiply(price).setScale(8, RoundingMode.HALF_UP);
        LocalDateTime ts = tsAt(daysAgo, rnd);
        String ref = "TRF-" + (100000 + rnd.nextInt(899999));

        long sendId = insertTx(conn, fromUserId, from.walletId, cid, null, "SEND",
                qty, price, total, BigDecimal.ZERO,
                "Send " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " to a contact (" + ref + ")",
                "{\"kind\":\"wallet_transfer\",\"ref\":\"" + ref + "\"}", ts);
        from.txIds.add(sendId);
        long recvId = insertTx(conn, toUserId, to.walletId, cid, null, "RECEIVE",
                qty, price, total, BigDecimal.ZERO,
                "Receive " + qty.stripTrailingZeros().toPlainString() + " " + sym
                        + " from Emma Carter (" + ref + ")",
                "{\"kind\":\"wallet_transfer\",\"ref\":\"" + ref + "\"}", ts.plusSeconds(4));
        to.txIds.add(recvId);

        Bal fb = from.bal(cid);
        BigDecimal movedInvested = fb.qty().signum() == 0 ? BigDecimal.ZERO
                : fb.invested().multiply(qty).divide(fb.qty(), 8, RoundingMode.HALF_UP);
        from.debit(cid, qty);
        to.credit(cid, qty, movedInvested);
    }

    /** Simple buy/sell history for secondary users. */
    private static void lightHistory(Connection conn, Map<String, Long> cryptoIds,
                                     Sim sim, long userId, int daysBack, int count,
                                     Random rnd) throws SQLException {
        Long usdId = cryptoIds.get("USD");
        for (int i = 0; i < count; i++) {
            int day = Math.max(1, daysBack - i * (daysBack / Math.max(count, 1))
                    - rnd.nextInt(Math.max(daysBack / Math.max(count, 1), 1)));
            if (rnd.nextBoolean()) {
                buy(conn, cryptoIds, sim, userId, day, rnd);
            } else {
                sell(conn, cryptoIds, sim, userId, day, rnd);
            }
        }
    }

    private static String symbolOf(Map<String, Long> cryptoIds, long id) {
        for (Map.Entry<String, Long> e : cryptoIds.entrySet()) {
            if (e.getValue() == id) return e.getKey();
        }
        return "USD";
    }

    // ==================================================================
    // portfolio snapshots — 91 daily rows ending today
    // ==================================================================

    /** symbol → CoinGecko id for the listed catalogue (USD has none). */
    private static final Map<String, String> GECKO_IDS = Map.ofEntries(
            Map.entry("BTC", "bitcoin"), Map.entry("ETH", "ethereum"),
            Map.entry("SOL", "solana"), Map.entry("BNB", "binancecoin"),
            Map.entry("XRP", "ripple"), Map.entry("ADA", "cardano"),
            Map.entry("DOGE", "dogecoin"), Map.entry("USDT", "tether"),
            Map.entry("USDC", "usd-coin"), Map.entry("LINK", "chainlink"),
            Map.entry("DOT", "polkadot"));

    private static void seedSnapshots(Connection conn, long userId, List<Sim> wallets,
                                      Map<String, Long> cryptoIds) throws SQLException {
        // Aggregate final balances across every wallet the user owns —
        // the app values the whole user portfolio, not one wallet.
        Map<Long, BigDecimal> qtyByCrypto = new LinkedHashMap<>();
        Map<Long, String> symById = new LinkedHashMap<>();
        for (Map.Entry<String, Long> e : cryptoIds.entrySet()) {
            symById.put(e.getValue(), e.getKey());
        }
        BigDecimal invested = BigDecimal.ZERO;
        for (Sim sim : wallets) {
            for (Map.Entry<Long, Bal> e : sim.assets.entrySet()) {
                if (e.getValue().qty().signum() <= 0) continue;
                qtyByCrypto.merge(e.getKey(), e.getValue().qty(), BigDecimal::add);
                invested = invested.add(e.getValue().invested());
            }
        }

        // Price the endpoint with LIVE CoinGecko prices — the same source
        // PortfolioAnalyticsServiceImpl.recordSnapshot() uses — so the last
        // seeded snapshot is consistent with snapshots the app records
        // later (prevents an end-of-series spike). Falls back to the
        // deterministic demo figures when the API is unreachable.
        Map<String, BigDecimal> priceBySymbol = livePrices(
                qtyByCrypto.keySet().stream().map(symById::get).toList());

        BigDecimal current = BigDecimal.ZERO;
        for (Map.Entry<Long, BigDecimal> e : qtyByCrypto.entrySet()) {
            String sym = symById.get(e.getKey());
            BigDecimal price = "USD".equals(sym) ? BigDecimal.ONE
                    : priceBySymbol.get(sym);
            if (price != null) current = current.add(e.getValue().multiply(price));
        }
        if (current.signum() <= 0) current = invested.max(BigDecimal.ONE);
        if (invested.signum() <= 0) invested = new BigDecimal("14000");
        int assetCount = qtyByCrypto.size();

        LocalDateTime now = LocalDateTime.now();
        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO portfolio_snapshots (user_id, total_value_usd, "
                        + "invested_usd, asset_count, recorded_at) VALUES (?, ?, ?, ?, ?)")) {
            for (int d = SNAPSHOT_DAYS; d >= 0; d--) {
                double progress = 1.0 - (double) d / SNAPSHOT_DAYS;
                double noise = 1.0 + 0.04 * Math.sin(d * 1.31) + 0.025 * Math.cos(d * 2.17);
                BigDecimal value = current.multiply(BigDecimal.valueOf(0.78 + 0.22 * progress))
                        .multiply(BigDecimal.valueOf(noise))
                        .setScale(8, RoundingMode.HALF_UP);
                LocalDateTime ts = now.minusDays(d).withHour(9 + (d % 10))
                        .withMinute(d % 60).withSecond(0);
                ins.setLong(1, userId);
                ins.setBigDecimal(2, value);
                ins.setBigDecimal(3, invested.setScale(8, RoundingMode.HALF_UP));
                ins.setInt(4, assetCount);
                ins.setTimestamp(5, Timestamp.valueOf(ts));
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    /**
     * Live USD prices for the given symbols via CoinGecko (keyed by
     * symbol). Any symbol the API doesn't return falls back to the
     * deterministic {@link DemoMarketData} figure so the endpoint is
     * always fully priced.
     */
    private static Map<String, BigDecimal> livePrices(List<String> symbols) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        List<Cryptocurrency> coins = new ArrayList<>();
        for (String s : symbols) {
            String gecko = GECKO_IDS.get(s);
            if (gecko == null) continue;
            Cryptocurrency c = new Cryptocurrency();
            c.setSymbol(s);
            c.setName(s);
            c.setGeckoId(gecko);
            coins.add(c);
        }
        if (!coins.isEmpty()) {
            try {
                Map<String, com.cryptovault.model.CoinPrice> fetched =
                        new com.cryptovault.api.CoinGeckoClientImpl().fetchPrices(coins);
                Map<String, String> geckoToSymbol = new LinkedHashMap<>();
                for (Map.Entry<String, String> e : GECKO_IDS.entrySet()) {
                    geckoToSymbol.put(e.getValue(), e.getKey());
                }
                for (var p : fetched.values()) {
                    String sym = p.symbol() != null ? p.symbol().toUpperCase()
                            : geckoToSymbol.get(p.geckoId());
                    if (sym != null && p.priceUsd() != null) {
                        out.put(sym, p.priceUsd());
                    }
                }
            } catch (Exception ignored) {
                // Offline / rate-limited — demo figures below still apply.
            }
        }
        for (String s : symbols) {
            if (!out.containsKey(s)) {
                BigDecimal demo = DemoMarketData.price(s);
                if (demo != null) out.put(s, demo);
            }
        }
        return out;
    }

    // ==================================================================
    // price history — BTC/ETH/SOL daily for ~6 months
    // ==================================================================

    private static void seedPriceHistory(Connection conn, Map<String, Long> cryptoIds)
            throws SQLException {
        int days = 180;
        LocalDateTime now = LocalDateTime.now();
        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO price_history (crypto_id, price_usd, market_cap_usd, "
                        + "volume_24h_usd, change_24h_pct, recorded_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)")) {
            for (String sym : new String[]{"BTC", "ETH", "SOL"}) {
                Long cid = cryptoIds.get(sym);
                BigDecimal base = DemoMarketData.price(sym);
                BigDecimal supply = DemoMarketData.supply(sym);
                if (cid == null || base == null || supply == null) continue;
                for (int d = days; d >= 0; d--) {
                    double progress = 1.0 - (double) d / days;
                    double wave = 1.0 + 0.07 * Math.sin(d * 1.7 + sym.hashCode() % 7)
                            + 0.035 * Math.cos(d * 0.9);
                    // Long-term uptrend so charts look like a real market.
                    BigDecimal px = base.multiply(BigDecimal.valueOf(0.62 + 0.38 * progress))
                            .multiply(BigDecimal.valueOf(wave));
                    BigDecimal mcap = px.multiply(supply);
                    ins.setLong(1, cid);
                    ins.setBigDecimal(2, px.setScale(8, RoundingMode.HALF_UP));
                    ins.setBigDecimal(3, mcap.setScale(2, RoundingMode.HALF_UP));
                    ins.setBigDecimal(4, mcap.multiply(new BigDecimal("0.035"))
                            .setScale(2, RoundingMode.HALF_UP));
                    ins.setBigDecimal(5, BigDecimal.valueOf(2.0 * Math.sin(d * 0.8))
                            .setScale(4, RoundingMode.HALF_UP));
                    ins.setTimestamp(6, Timestamp.valueOf(now.minusDays(d)
                            .withHour(12).withMinute(d % 60).withSecond(0)));
                    ins.addBatch();
                }
            }
            ins.executeBatch();
        }
    }

    // ==================================================================
    // notifications — 5 for the demo user
    // ==================================================================

    private static void seedNotifications(Connection conn, long userId)
            throws SQLException {
        Object[][] items = {
                {"TRANSACTION", "Buy executed",
                        "0.042 BTC purchased — $4,120.55 (simulated)."},
                {"TRANSACTION", "Swap executed",
                        "3.5 ETH → 412 SOL (simulated)."},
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
                "INSERT INTO notifications (user_id, type, title, message, is_read, "
                        + "created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            for (int i = 0; i < items.length; i++) {
                ins.setLong(1, userId);
                ins.setString(2, (String) items[i][0]);
                ins.setString(3, (String) items[i][1]);
                ins.setString(4, (String) items[i][2]);
                ins.setInt(5, i < 2 ? 0 : 1); // first two unread
                ins.setTimestamp(6, Timestamp.valueOf(now.minusHours(5L * (items.length - i))));
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    // ==================================================================
    // watchlist — BTC/ETH/SOL/DOGE with realistic alert prices
    // ==================================================================

    private static void seedWatchlist(Connection conn, long userId,
                                      Map<String, Long> cryptoIds) throws SQLException {
        Object[][] items = {
                {"BTC", "120000.00", "65000.00"},
                {"ETH", "5000.00", "2400.00"},
                {"SOL", "350.00", "120.00"},
                {"DOGE", "0.60", "0.15"},
        };
        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO watchlist (user_id, crypto_id, alert_price_up, "
                        + "alert_price_down) VALUES (?, ?, ?, ?)")) {
            for (Object[] w : items) {
                Long cid = cryptoIds.get((String) w[0]);
                if (cid == null) continue;
                ins.setLong(1, userId);
                ins.setLong(2, cid);
                ins.setBigDecimal(3, new BigDecimal((String) w[1]));
                ins.setBigDecimal(4, new BigDecimal((String) w[2]));
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }

    // ==================================================================
    // audit trail — ~50 varied entries, realistic IPs + JSON details
    // ==================================================================

    private static final String[] IPS = {
            "127.0.0.1", "127.0.0.1", "127.0.0.1",
            "192.168.1.24", "192.168.1.87", "192.168.0.42",
            "10.0.0.15", "10.0.0.8"
    };

    private static void seedAuditLogs(Connection conn,
                                      long adminId, long demoId, long emmaId,
                                      long liamId, long sofiaId, long noahId,
                                      long demoMain, long demoVault, long emmaMain,
                                      long liamMain, long sofiaMain) throws SQLException {
        // Build a believable chronological event list. entity ids reference
        // real rows where applicable (user ids, wallet ids).
        record Ev(long actorId, String actor, String action, String entityType,
                  Long entityId, String details, int daysAgo, int ipIdx) { }
        List<Ev> events = new ArrayList<>();
        int ip = 0;

        // User lifecycle events.
        events.add(new Ev(adminId, "admin", "USER_REGISTER", "USER", noahId,
                "{\"via\":\"registration\",\"email\":\"noah.fischer@mailbox.io\"}", 45, ip++));
        events.add(new Ev(noahId, "noah.fischer", "LOGIN_SUCCESS", "USER", noahId,
                "{\"method\":\"password\"}", 44, ip++));
        events.add(new Ev(adminId, "admin", "USER_UPDATE", "USER", emmaId,
                "{\"fields\":[\"full_name\"],\"via\":\"admin_console\"}", 40, ip++));
        events.add(new Ev(adminId, "admin", "USER_SUSPEND", "USER", sofiaId,
                "{\"reason\":\"multiple_failed_logins\",\"via\":\"admin_console\"}", 12, ip++));
        events.add(new Ev(sofiaId, "sofia.marin", "LOGIN_FAILED", "USER", sofiaId,
                "{\"reason\":\"account_suspended\"}", 11, ip++));
        events.add(new Ev(adminId, "admin", "USER_UPDATE", "USER", liamId,
                "{\"fields\":[\"status\"],\"status\":\"ACTIVE\",\"via\":\"admin_console\"}", 30, ip++));

        // Wallet lifecycle.
        events.add(new Ev(demoId, "demo", "WALLET_CREATE", "wallet", demoMain,
                "{\"name\":\"Main Wallet\",\"type\":\"SPOT\"}", 200, ip++));
        events.add(new Ev(demoId, "demo", "WALLET_CREATE", "wallet", demoVault,
                "{\"name\":\"Vault Savings\",\"type\":\"SAVINGS\"}", 180, ip++));
        events.add(new Ev(emmaId, "emma.carter", "WALLET_CREATE", "wallet", emmaMain,
                "{\"name\":\"Main Wallet\",\"type\":\"SPOT\"}", 140, ip++));
        events.add(new Ev(liamId, "liam.novak", "WALLET_CREATE", "wallet", liamMain,
                "{\"name\":\"Main Wallet\",\"type\":\"SPOT\"}", 160, ip++));
        events.add(new Ev(sofiaId, "sofia.marin", "WALLET_CREATE", "wallet", sofiaMain,
                "{\"name\":\"Main Wallet\",\"type\":\"SPOT\"}", 95, ip++));
        events.add(new Ev(demoId, "demo", "WALLET_TRANSFER", "wallet", demoMain,
                "{\"from\":" + demoMain + ",\"to\":" + demoVault + ",\"crypto\":\"USD\"}", 60, ip++));
        events.add(new Ev(demoId, "demo", "WALLET_TRANSFER", "wallet", demoVault,
                "{\"from\":" + demoVault + ",\"to\":" + demoMain + ",\"crypto\":\"ETH\"}", 35, ip++));

        // Security events.
        events.add(new Ev(demoId, "demo", "PASSWORD_CHANGE", "USER", demoId,
                "{\"via\":\"profile\"}", 25, ip++));
        events.add(new Ev(emmaId, "emma.carter", "PASSWORD_CHANGE", "USER", emmaId,
                "{\"via\":\"profile\"}", 20, ip++));
        events.add(new Ev(liamId, "liam.novak", "LOGIN_FAILED", "USER", liamId,
                "{\"reason\":\"invalid_credentials\"}", 18, ip++));
        events.add(new Ev(liamId, "liam.novak", "LOGIN_FAILED", "USER", liamId,
                "{\"reason\":\"invalid_credentials\"}", 18, ip++));
        events.add(new Ev(liamId, "liam.novak", "LOGIN_SUCCESS", "USER", liamId,
                "{\"method\":\"password\"}", 17, ip++));

        // Trade + session events spread over recent weeks.
        String[][] tradeActors = {
                {"demo", "demo"}, {"emma.carter", "emma.carter"}, {"liam.novak", "liam.novak"}
        };
        long[] actorIds = {demoId, emmaId, liamId};
        String[] tradeActions = {"TRADE_BUY", "TRADE_SELL", "TRADE_SWAP"};
        String[] tradeDetails = {
                "{\"from\":\"USD\",\"to\":\"BTC\",\"simulated\":true}",
                "{\"from\":\"ETH\",\"to\":\"USD\",\"simulated\":true}",
                "{\"from\":\"SOL\",\"to\":\"ETH\",\"simulated\":true}"
        };
        for (int i = 0; i < 18; i++) {
            int a = i % 3;
            events.add(new Ev(actorIds[a], tradeActors[a][1], tradeActions[i % 3],
                    "wallet", null, tradeDetails[i % 3], 1 + (i * 7) % 55, ip++));
        }
        for (int i = 0; i < 8; i++) {
            int a = i % 3;
            events.add(new Ev(actorIds[a], tradeActors[a][1], "LOGIN_SUCCESS",
                    "USER", actorIds[a], "{\"method\":\"password\"}",
                    1 + (i * 11) % 50, ip++));
        }
        events.add(new Ev(demoId, "demo", "LOGOUT", "USER", demoId,
                "{\"client\":\"desktop\"}", 1, ip++));
        events.add(new Ev(adminId, "admin", "LOGIN_SUCCESS", "USER", adminId,
                "{\"method\":\"password\"}", 0, ip++));
        events.add(new Ev(adminId, "admin", "LOGIN_SUCCESS", "USER", adminId,
                "{\"method\":\"password\"}", 0, ip++));
        // A few more failures for volume (~50 total).
        for (int i = 0; i < 4; i++) {
            events.add(new Ev(actorIds[i % 3], tradeActors[i % 3][1], "LOGIN_FAILED",
                    "USER", actorIds[i % 3], "{\"reason\":\"invalid_credentials\"}",
                    2 + (i * 13) % 40, ip++));
        }

        try (PreparedStatement ins = conn.prepareStatement(
                "INSERT INTO audit_logs (actor_user_id, actor_username, action, "
                        + "entity_type, entity_id, details_json, ip_address, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (Ev e : events) {
                ins.setLong(1, e.actorId());
                ins.setString(2, e.actor());
                ins.setString(3, e.action());
                ins.setString(4, e.entityType());
                if (e.entityId() == null) ins.setNull(5, java.sql.Types.BIGINT);
                else ins.setLong(5, e.entityId());
                ins.setString(6, e.details());
                ins.setString(7, IPS[e.ipIdx() % IPS.length]);
                ins.setTimestamp(8, Timestamp.valueOf(
                        LocalDateTime.now().minusDays(e.daysAgo())
                                .withHour(8 + (e.ipIdx() % 12)).withMinute(e.ipIdx() * 7 % 60)));
                ins.addBatch();
            }
            ins.executeBatch();
        }
    }
}
