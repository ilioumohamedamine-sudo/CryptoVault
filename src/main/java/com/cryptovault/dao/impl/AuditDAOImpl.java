package com.cryptovault.dao.impl;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AuditLog;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AuditDAOImpl implements AuditDAO {

    private static final String SQL =
            "INSERT INTO audit_logs (actor_user_id, actor_username, action, " +
            "entity_type, entity_id, details_json, ip_address) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?)";

    @Override
    public void log(Connection conn, Long actorUserId, String actorUsername,
                    String action, String entityType, Long entityId,
                    String detailsJson, String ipAddress) {
        try (PreparedStatement ps = conn.prepareStatement(SQL)) {
            ps.setObject(1, actorUserId);
            ps.setString(2, actorUsername);
            ps.setString(3, action);
            ps.setString(4, entityType);
            ps.setObject(5, entityId);
            ps.setString(6, detailsJson);
            ps.setString(7, ipAddress);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to write audit log", e);
        }
    }

    @Override
    public void log(Long actorUserId, String actorUsername,
                    String action, String entityType, Long entityId,
                    String detailsJson, String ipAddress) {
        try (Connection conn = DatabaseManager.getConnection()) {
            log(conn, actorUserId, actorUsername, action, entityType, entityId,
                    detailsJson, ipAddress);
            conn.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to write audit log", e);
        }
    }

    @Override
    public List<AuditLog> findRecent(int limit) {
        List<AuditLog> out = new ArrayList<>();
        String sql = "SELECT id, actor_user_id, actor_username, action, entity_type, " +
                     "entity_id, details_json, ip_address, created_at " +
                     "FROM audit_logs ORDER BY created_at DESC, id DESC LIMIT ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AuditLog l = new AuditLog();
                    l.setId(rs.getLong("id"));
                    long actorId = rs.getLong("actor_user_id");
                    l.setActorUserId(rs.wasNull() ? null : actorId);
                    l.setActorUsername(rs.getString("actor_username"));
                    l.setAction(rs.getString("action"));
                    l.setEntityType(rs.getString("entity_type"));
                    long entityId = rs.getLong("entity_id");
                    l.setEntityId(rs.wasNull() ? null : entityId);
                    l.setDetailsJson(rs.getString("details_json"));
                    l.setIpAddress(rs.getString("ip_address"));
                    Timestamp ts = rs.getTimestamp("created_at");
                    l.setCreatedAt(ts != null ? ts.toLocalDateTime() : null);
                    out.add(l);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load audit logs", e);
        }
        return out;
    }
}
