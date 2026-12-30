package com.cryptovault.dao;

import com.cryptovault.model.Notification;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface NotificationDAO {

    List<Notification> findByUser(long userId, int limit);

    /**
     * Filtered, paginated notifications for one user, newest first
     * ({@code created_at DESC, id DESC}).
     *
     * @param category  "ALL" | "TRADING" | "WALLET" | "SYSTEM" | "SECURITY"
     *                  (validated by caller; unknown values behave as ALL)
     * @param readState "ALL" | "UNREAD" | "READ"
     * @param query     free-text search over title+message (null/blank = none)
     * @param offset    row offset for pagination
     * @param limit     page size
     */
    List<Notification> search(long userId, String category, String readState,
                              String query, int offset, int limit);

    /** Total matching {@link #search} — for pagination controls. */
    int count(long userId, String category, String readState, String query);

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
