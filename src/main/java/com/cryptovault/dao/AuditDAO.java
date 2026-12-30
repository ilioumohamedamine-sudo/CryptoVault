package com.cryptovault.dao;

import java.sql.Connection;
import java.util.List;
import com.cryptovault.model.AuditLog;

/**
 * Audit trail writer for security-relevant events.
 */
public interface AuditDAO {

    void log(Connection conn, Long actorUserId, String actorUsername,
             String action, String entityType, Long entityId,
             String detailsJson, String ipAddress);

    void log(Long actorUserId, String actorUsername,
             String action, String entityType, Long entityId,
             String detailsJson, String ipAddress);

    /** Most recent audit entries, newest first. */
    List<AuditLog> findRecent(int limit);
}
