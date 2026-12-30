package com.cryptovault.dao.impl;

import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Notification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class NotificationDAOImpl implements NotificationDAO {

    private static final String COLUMNS =
            "id, user_id, type, title, message, reference_id, is_read, created_at";

    @Override
    public List<Notification> findByUser(long userId, int limit) {
        List<Notification> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT " + COLUMNS + " FROM notifications " +
                     "WHERE user_id = ? ORDER BY created_at DESC LIMIT ?")) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load notifications", e);
        }
        return out;
    }

    @Override
    public int unreadCount(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = 0")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count notifications", e);
        }
    }

    @Override
    public void markRead(long notificationId, long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?")) {
            ps.setLong(1, notificationId);
            ps.setLong(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to mark notification read", e);
        }
    }

    @Override
    public void markAllRead(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to mark notifications read", e);
        }
    }

    @Override
    public void insert(long userId, Notification.Type type, String title,
                       String message, Long referenceId) {
        try (Connection conn = DatabaseManager.getConnection()) {
            insert(conn, userId, type, title, message, referenceId);
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to insert notification", e);
        }
    }

    @Override
    public void insert(Connection conn, long userId, Notification.Type type, String title,
                       String message, Long referenceId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO notifications (user_id, type, title, message, reference_id) "
                        + "VALUES (?, ?, ?, ?, ?)")) {
            ps.setLong(1, userId);
            ps.setString(2, type.name());
            ps.setString(3, title);
            ps.setString(4, message);
            if (referenceId != null) ps.setLong(5, referenceId);
            else ps.setNull(5, java.sql.Types.BIGINT);
            ps.executeUpdate();
        }
    }

    private Notification map(ResultSet rs) throws SQLException {
        Notification n = new Notification();
        n.setId(rs.getLong("id"));
        n.setUserId(rs.getLong("user_id"));
        n.setType(Notification.Type.valueOf(rs.getString("type")));
        n.setTitle(rs.getString("title"));
        n.setMessage(rs.getString("message"));
        long ref = rs.getLong("reference_id");
        n.setReferenceId(rs.wasNull() ? null : ref);
        n.setRead(rs.getBoolean("is_read"));
        Timestamp ts = rs.getTimestamp("created_at");
        n.setCreatedAt(ts != null ? ts.toLocalDateTime() : null);
        return n;
    }
}
