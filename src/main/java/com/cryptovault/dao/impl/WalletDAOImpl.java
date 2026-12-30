package com.cryptovault.dao.impl;

import com.cryptovault.dao.WalletDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Wallet;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class WalletDAOImpl implements WalletDAO {

    @Override
    public long create(Connection conn, long userId, String name,
                      Wallet.WalletType type, boolean isDefault) {
        String sql = "INSERT INTO wallets (user_id, name, wallet_type, is_default, status) " +
                     "VALUES (?, ?, ?, ?, 'ACTIVE')";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setString(2, name);
            ps.setString(3, type.name());
            ps.setBoolean(4, isDefault);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
            throw new SQLException("Insert did not return generated key");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create wallet", e);
        }
    }

    @Override
    public List<Wallet> findByUser(long userId) {
        List<Wallet> wallets = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT id, user_id, name, wallet_type, is_default, status, created_at " +
                     "FROM wallets WHERE user_id = ? AND status = 'ACTIVE' ORDER BY is_default DESC, id")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) wallets.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list wallets", e);
        }
        return wallets;
    }

    @Override
    public Optional<Wallet> findById(long walletId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT id, user_id, name, wallet_type, is_default, status, created_at " +
                     "FROM wallets WHERE id = ?")) {
            ps.setLong(1, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Wallet lookup failed", e);
        }
    }

    @Override
    public Optional<Wallet> findDefaultForUser(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT id, user_id, name, wallet_type, is_default, status, created_at " +
                     "FROM wallets WHERE user_id = ? AND is_default = 1 LIMIT 1")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Wallet lookup failed", e);
        }
    }

    @Override
    public int countByUser(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM wallets WHERE user_id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count wallets", e);
        }
    }

    @Override
    public boolean rename(long walletId, String name) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE wallets SET name = ? WHERE id = ? AND status = 'ACTIVE'")) {
            ps.setString(1, name);
            ps.setLong(2, walletId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            if (isDuplicate(e)) {
                throw new IllegalStateException("DUPLICATE_WALLET_NAME", e);
            }
            throw new IllegalStateException("Failed to rename wallet", e);
        }
    }

    @Override
    public boolean delete(long walletId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "DELETE FROM wallets WHERE id = ? AND status = 'ACTIVE'")) {
            ps.setLong(1, walletId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete wallet", e);
        }
    }

    // ---------- transaction-scoped ----------

    @Override
    public Optional<Wallet> findByIdForUpdate(Connection conn, long walletId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, user_id, name, wallet_type, is_default, status, created_at " +
                "FROM wallets WHERE id = ? FOR UPDATE")) {
            ps.setLong(1, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Wallet lock failed", e);
        }
    }

    @Override
    public List<Wallet> findByUserForUpdate(Connection conn, long userId) {
        List<Wallet> wallets = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, user_id, name, wallet_type, is_default, status, created_at " +
                "FROM wallets WHERE user_id = ? AND status = 'ACTIVE' ORDER BY id FOR UPDATE")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) wallets.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Wallet lock failed", e);
        }
        return wallets;
    }

    @Override
    public void renameInTx(Connection conn, long walletId, String name) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE wallets SET name = ? WHERE id = ?")) {
            ps.setString(1, name);
            ps.setLong(2, walletId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to rename wallet", e);
        }
    }

    @Override
    public void deleteInTx(Connection conn, long walletId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM wallets WHERE id = ?")) {
            ps.setLong(1, walletId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete wallet", e);
        }
    }

    @Override
    public void setDefaultInTx(Connection conn, long walletId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE wallets SET is_default = 1 WHERE id = ?")) {
            ps.setLong(1, walletId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to set default wallet", e);
        }
    }

    @Override
    public void clearDefaultsInTx(Connection conn, long userId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE wallets SET is_default = 0 WHERE user_id = ? AND is_default = 1")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clear default wallet", e);
        }
    }

    static boolean isDuplicate(SQLException e) {
        return e.getErrorCode() == 1062 || (e.getMessage() != null && e.getMessage().contains("Duplicate"));
    }

    private Wallet map(ResultSet rs) throws SQLException {
        Wallet w = new Wallet();
        w.setId(rs.getLong("id"));
        w.setUserId(rs.getLong("user_id"));
        w.setName(rs.getString("name"));
        w.setType(Wallet.WalletType.valueOf(rs.getString("wallet_type")));
        w.setDefault(rs.getBoolean("is_default"));
        w.setStatus(Wallet.WalletStatus.valueOf(rs.getString("status")));
        Timestamp created = rs.getTimestamp("created_at");
        w.setCreatedAt(created != null ? created.toLocalDateTime() : null);
        return w;
    }
}
