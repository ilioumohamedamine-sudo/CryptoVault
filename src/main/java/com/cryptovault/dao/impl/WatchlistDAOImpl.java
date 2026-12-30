package com.cryptovault.dao.impl;

import com.cryptovault.dao.WatchlistDAO;
import com.cryptovault.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Set;

public class WatchlistDAOImpl implements WatchlistDAO {

    @Override
    public boolean add(long userId, long cryptoId) {
        String sql = "INSERT INTO watchlist (user_id, crypto_id) VALUES (?, ?)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, cryptoId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            // 1062 = duplicate entry → already watchlisted, not an error.
            if (e.getErrorCode() == 1062 || e.getMessage() != null && e.getMessage().contains("Duplicate")) {
                return false;
            }
            throw new IllegalStateException("Failed to add watchlist entry", e);
        }
    }

    @Override
    public boolean remove(long userId, long cryptoId) {
        String sql = "DELETE FROM watchlist WHERE user_id = ? AND crypto_id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, cryptoId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to remove watchlist entry", e);
        }
    }

    @Override
    public Set<Long> findCryptoIdsByUser(long userId) {
        Set<Long> ids = new HashSet<>();
        String sql = "SELECT crypto_id FROM watchlist WHERE user_id = ?";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getLong("crypto_id"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load watchlist", e);
        }
        return ids;
    }

    @Override
    public boolean exists(long userId, long cryptoId) {
        String sql = "SELECT 1 FROM watchlist WHERE user_id = ? AND crypto_id = ? LIMIT 1";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, cryptoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to check watchlist", e);
        }
    }
}
