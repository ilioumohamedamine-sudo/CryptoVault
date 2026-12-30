package com.cryptovault.dao.impl;

import com.cryptovault.dao.InvestmentGoalDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.InvestmentGoal;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class InvestmentGoalDAOImpl implements InvestmentGoalDAO {

    @Override
    public long insert(InvestmentGoal g) {
        String sql = "INSERT INTO investment_goals (user_id, name, target_amount_usd, target_date) "
                + "VALUES (?, ?, ?, ?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, g.getUserId());
            ps.setString(2, g.getName());
            ps.setBigDecimal(3, g.getTargetAmountUsd());
            if (g.getTargetDate() != null) ps.setDate(4, Date.valueOf(g.getTargetDate()));
            else ps.setNull(4, java.sql.Types.DATE);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
            throw new IllegalStateException("Goal insert returned no id");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create goal", e);
        }
    }

    @Override
    public Optional<InvestmentGoal> findById(long id) {
        return findOne("SELECT * FROM investment_goals WHERE id = ?", id);
    }

    @Override
    public Optional<InvestmentGoal> findByIdForUser(long id, long userId) {
        return findOne("SELECT * FROM investment_goals WHERE id = ? AND user_id = ?", id, userId);
    }

    private Optional<InvestmentGoal> findOne(String sql, long... ids) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < ids.length; i++) ps.setLong(i + 1, ids[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load goal", e);
        }
    }

    @Override
    public List<InvestmentGoal> findByUser(long userId) {
        List<InvestmentGoal> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM investment_goals WHERE user_id = ? ORDER BY created_at DESC")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load goals", e);
        }
        return out;
    }

    @Override
    public void update(InvestmentGoal g) {
        String sql = "UPDATE investment_goals SET name = ?, target_amount_usd = ?, target_date = ? "
                + "WHERE id = ? AND user_id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, g.getName());
            ps.setBigDecimal(2, g.getTargetAmountUsd());
            if (g.getTargetDate() != null) ps.setDate(3, Date.valueOf(g.getTargetDate()));
            else ps.setNull(3, java.sql.Types.DATE);
            ps.setLong(4, g.getId());
            ps.setLong(5, g.getUserId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update goal", e);
        }
    }

    @Override
    public void delete(long id) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM investment_goals WHERE id = ?")) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete goal", e);
        }
    }

    @Override
    public boolean tryMarkNotified(long id) {
        // Atomic claim: only one concurrent caller can flip 0→1.
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE investment_goals SET achieved_notified = 1 "
                             + "WHERE id = ? AND achieved_notified = 0")) {
            ps.setLong(1, id);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to claim goal notification", e);
        }
    }

    @Override
    public boolean tryMarkNotified(Connection conn, long id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE investment_goals SET achieved_notified = 1 "
                        + "WHERE id = ? AND achieved_notified = 0")) {
            ps.setLong(1, id);
            return ps.executeUpdate() == 1;
        }
    }

    private InvestmentGoal map(ResultSet rs) throws SQLException {
        InvestmentGoal g = new InvestmentGoal();
        g.setId(rs.getLong("id"));
        g.setUserId(rs.getLong("user_id"));
        g.setName(rs.getString("name"));
        g.setTargetAmountUsd(rs.getBigDecimal("target_amount_usd"));
        Date d = rs.getDate("target_date");
        g.setTargetDate(d != null ? d.toLocalDate() : null);
        g.setAchievedNotified(rs.getBoolean("achieved_notified"));
        Timestamp ts = rs.getTimestamp("created_at");
        g.setCreatedAt(ts != null ? ts.toLocalDateTime() : null);
        return g;
    }
}
