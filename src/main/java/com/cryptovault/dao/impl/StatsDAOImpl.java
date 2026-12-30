package com.cryptovault.dao.impl;

import com.cryptovault.dao.StatsDAO;
import com.cryptovault.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

public class StatsDAOImpl implements StatsDAO {

    @Override
    public long countUsers() {
        return count("SELECT COUNT(*) FROM users");
    }

    @Override
    public long countWallets() {
        return count("SELECT COUNT(*) FROM wallets WHERE status = 'ACTIVE'");
    }

    @Override
    public long countTransactions() {
        return count("SELECT COUNT(*) FROM transactions");
    }

    @Override
    public long countCryptocurrencies() {
        return count("SELECT COUNT(*) FROM cryptocurrencies WHERE is_active = 1");
    }

    @Override
    public long countNotifications() {
        return count("SELECT COUNT(*) FROM notifications");
    }

    private long count(String sql) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Stats query failed", e);
        }
    }
}
