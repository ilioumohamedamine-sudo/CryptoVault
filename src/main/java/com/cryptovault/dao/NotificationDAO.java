package com.cryptovault.dao;

import com.cryptovault.model.Notification;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface NotificationDAO {

    List<Notification> findByUser(long userId, int limit);

    int unreadCount(long userId);

    void markRead(long notificationId, long userId);

    void markAllRead(long userId);

    /** Insert a notification for a user. */
    void insert(long userId, Notification.Type type, String title, String message, Long referenceId);

    /**
     * Insert on a caller-managed {@link Connection} so the write can join an
     * enclosing transaction (auto-commit must be disabled by the caller).
     */
    void insert(Connection conn, long userId, Notification.Type type, String title,
                String message, Long referenceId) throws SQLException;
}
