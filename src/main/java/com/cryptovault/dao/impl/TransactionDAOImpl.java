package com.cryptovault.dao.impl;

import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Transaction;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class TransactionDAOImpl implements TransactionDAO {

    private static final String COLUMNS =
            "t.id, t.transaction_uuid, t.user_id, t.wallet_id, t.crypto_id, t.type, " +
            "t.counter_crypto_id, t.quantity, t.price_per_unit, t.total_amount, " +
            "t.fee_amount, t.fee_currency, t.status, t.is_demo, t.description, " +
            "t.metadata_json, t.created_at, c.symbol AS crypto_symbol, c.name AS crypto_name, " +
            "w.name AS wallet_name, u.username AS username";

    private static final String BASE_FROM =
            "FROM transactions t JOIN cryptocurrencies c ON t.crypto_id = c.id " +
            "LEFT JOIN wallets w ON t.wallet_id = w.id " +
            "LEFT JOIN users u ON t.user_id = u.id ";

    @Override
    public List<Transaction> findByUser(long userId, int limit) {
        List<Transaction> out = new ArrayList<>();
        String sql = "SELECT " + COLUMNS + " " + BASE_FROM +
                     "WHERE t.user_id = ? ORDER BY t.created_at DESC, t.id DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load transactions", e);
        }
        return out;
    }

    @Override
    public List<Transaction> findByWallet(long walletId, int limit) {
        List<Transaction> out = new ArrayList<>();
        String sql = "SELECT " + COLUMNS + " " + BASE_FROM +
                     "WHERE t.wallet_id = ? ORDER BY t.created_at DESC, t.id DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, walletId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load wallet transactions", e);
        }
        return out;
    }

    @Override
    public List<Transaction> search(long userId, String type,
                                    LocalDateTime from, LocalDateTime toExclusive,
                                    Long walletId, int offset, int limit) {
        List<Transaction> out = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(' ').append(BASE_FROM)
                .append(filterClause(type, from, toExclusive, walletId))
                .append(" ORDER BY t.created_at DESC, t.id DESC LIMIT ? OFFSET ?");
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = bindFilters(ps, userId, type, from, toExclusive, walletId);
            ps.setInt(i++, Math.max(limit, 0));
            ps.setInt(i, Math.max(offset, 0));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to search transactions", e);
        }
        return out;
    }

    @Override
    public long countSearch(long userId, String type,
                            LocalDateTime from, LocalDateTime toExclusive, Long walletId) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) ").append(BASE_FROM)
                .append(filterClause(type, from, toExclusive, walletId));
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            bindFilters(ps, userId, type, from, toExclusive, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count transactions", e);
        }
    }

    @Override
    public List<Transaction> searchAllAdmin(String type, Long userId, int offset, int limit) {
        List<Transaction> out = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(' ').append(BASE_FROM)
                .append(adminFilterClause(type, userId))
                .append(" ORDER BY t.created_at DESC, t.id DESC LIMIT ? OFFSET ?");
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = bindAdminFilters(ps, type, userId);
            ps.setInt(i++, Math.max(limit, 0));
            ps.setInt(i, Math.max(offset, 0));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to search all transactions", e);
        }
        return out;
    }

    @Override
    public long countAllAdmin(String type, Long userId) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) ").append(BASE_FROM)
                .append(adminFilterClause(type, userId));
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            bindAdminFilters(ps, type, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count all transactions", e);
        }
    }

    private static String adminFilterClause(String type, Long userId) {
        StringBuilder where = new StringBuilder("WHERE 1=1");
        if (type != null && !type.isBlank()) where.append(" AND t.type = ?");
        if (userId != null) where.append(" AND t.user_id = ?");
        return where.toString();
    }

    private static int bindAdminFilters(PreparedStatement ps, String type, Long userId)
            throws SQLException {
        int i = 1;
        if (type != null && !type.isBlank()) ps.setString(i++, type.trim().toUpperCase());
        if (userId != null) ps.setLong(i++, userId);
        return i;
    }

    private static String filterClause(String type, LocalDateTime from,
                                       LocalDateTime toExclusive, Long walletId) {
        StringBuilder where = new StringBuilder("WHERE t.user_id = ?");
        if (type != null && !type.isBlank()) where.append(" AND t.type = ?");
        if (from != null) where.append(" AND t.created_at >= ?");
        if (toExclusive != null) where.append(" AND t.created_at < ?");
        if (walletId != null) where.append(" AND t.wallet_id = ?");
        return where.toString();
    }

    private static int bindFilters(PreparedStatement ps, long userId, String type,
                                   LocalDateTime from, LocalDateTime toExclusive, Long walletId)
            throws SQLException {
        int i = 1;
        ps.setLong(i++, userId);
        if (type != null && !type.isBlank()) ps.setString(i++, type.trim().toUpperCase());
        if (from != null) ps.setTimestamp(i++, Timestamp.valueOf(from));
        if (toExclusive != null) ps.setTimestamp(i++, Timestamp.valueOf(toExclusive));
        if (walletId != null) ps.setLong(i++, walletId);
        return i;
    }

    @Override
    public void insert(Connection conn, Transaction t) {
        String sql = """
                INSERT INTO transactions (transaction_uuid, user_id, wallet_id, crypto_id,
                    type, counter_crypto_id, quantity, price_per_unit, total_amount,
                    fee_amount, fee_currency, status, is_demo, description, metadata_json)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql,
                java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, t.getTransactionUuid());
            ps.setLong(2, t.getUserId());
            ps.setLong(3, t.getWalletId());
            ps.setLong(4, t.getCryptoId());
            ps.setString(5, t.getType());
            if (t.getCounterCryptoId() != null) ps.setLong(6, t.getCounterCryptoId());
            else ps.setNull(6, java.sql.Types.BIGINT);
            ps.setBigDecimal(7, t.getQuantity());
            ps.setBigDecimal(8, t.getPricePerUnit());
            ps.setBigDecimal(9, t.getTotalAmount());
            ps.setBigDecimal(10, t.getFeeAmount() != null ? t.getFeeAmount() : BigDecimal.ZERO);
            ps.setString(11, t.getFeeCurrency() != null ? t.getFeeCurrency() : "USD");
            ps.setString(12, t.getStatus());
            ps.setBoolean(13, t.isDemo());
            ps.setString(14, t.getDescription());
            ps.setString(15, t.getMetadataJson());
            ps.executeUpdate();
            // Populate the generated id so callers (e.g. notification
            // producers) can reference this row after commit.
            try (java.sql.ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) t.setId(keys.getLong(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record transaction", e);
        }
    }

    @Override
    public long countByUser(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM transactions WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count transactions", e);
        }
    }

    @Override
    public BigDecimal sumFeesUsdByUser(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COALESCE(SUM(fee_amount), 0) FROM transactions " +
                             "WHERE user_id = ? AND status = 'COMPLETED' AND fee_currency = 'USD'")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to sum trading fees", e);
        }
    }

    @Override
    public BigDecimal realizedPlByUser(long userId) {
        // realized_pl_usd is written into metadata_json on SELL / SWAP_SELL legs.
        // JSON_EXTRACT returns NULL for rows lacking the field → ignored by SUM.
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COALESCE(SUM(CAST(JSON_UNQUOTE(JSON_EXTRACT(metadata_json, " +
                             "'$.realized_pl_usd')) AS DECIMAL(30,8))), 0) FROM transactions " +
                             "WHERE user_id = ? AND status = 'COMPLETED' " +
                             "AND type IN ('SELL','SWAP_SELL')")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to compute realized P/L", e);
        }
    }

    @Override
    public java.util.Map<Long, String> typesByIds(java.util.Collection<Long> ids) {
        java.util.Map<Long, String> out = new java.util.HashMap<>();
        if (ids == null || ids.isEmpty()) return out;
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) in.append(i == 0 ? "?" : ",?");
        String sql = "SELECT id, type FROM transactions WHERE id IN (" + in + ")";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            for (Long id : ids) ps.setLong(i++, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.put(rs.getLong(1), rs.getString(2));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load transaction types", e);
        }
        return out;
    }

    private Transaction map(ResultSet rs) throws SQLException {
        Transaction t = new Transaction();
        t.setId(rs.getLong("id"));
        t.setTransactionUuid(rs.getString("transaction_uuid"));
        t.setUserId(rs.getLong("user_id"));
        t.setWalletId(rs.getLong("wallet_id"));
        t.setCryptoId(rs.getLong("crypto_id"));
        t.setType(rs.getString("type"));
        long cc = rs.getLong("counter_crypto_id");
        t.setCounterCryptoId(rs.wasNull() ? null : cc);
        t.setQuantity(rs.getBigDecimal("quantity"));
        t.setPricePerUnit(rs.getBigDecimal("price_per_unit"));
        t.setTotalAmount(rs.getBigDecimal("total_amount"));
        t.setFeeAmount(rs.getBigDecimal("fee_amount"));
        t.setFeeCurrency(rs.getString("fee_currency"));
        t.setStatus(rs.getString("status"));
        t.setDemo(rs.getBoolean("is_demo"));
        t.setDescription(rs.getString("description"));
        t.setMetadataJson(rs.getString("metadata_json"));
        Timestamp ts = rs.getTimestamp("created_at");
        t.setCreatedAt(ts != null ? ts.toLocalDateTime() : null);
        t.setCryptoSymbol(rs.getString("crypto_symbol"));
        t.setCryptoName(rs.getString("crypto_name"));
        t.setWalletName(rs.getString("wallet_name"));
        t.setUsername(rs.getString("username"));
        return t;
    }
}
