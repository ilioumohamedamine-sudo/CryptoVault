package com.cryptovault.service;

import com.cryptovault.model.AdminStats;
import com.cryptovault.model.AuditLog;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;

import java.util.List;

/**
 * Administrative operations. Every method enforces {@code requireAdmin()}
 * internally — controllers must never call admin DAOs directly.
 */
public interface AdminService {

    List<User> listUsers();

    List<Cryptocurrency> listCryptocurrencies();

    List<AuditLog> recentAuditLogs(int limit);

    AdminStats dashboardStats();

    /**
     * Platform-wide transaction monitor (admin only). {@code type}
     * null/blank = all types; {@code userId} null = all users.
     * Newest first, paginated.
     */
    java.util.List<com.cryptovault.model.Transaction> listTransactions(
            String type, Long userId, int offset, int limit);

    /** Total rows matching {@link #listTransactions} filters. */
    long countTransactions(String type, Long userId);

    /**
     * Suspend or activate a user. Status change and audit entry commit in a
     * single transaction — an audit failure rolls back the status change.
     * Admin accounts and the actor's own account cannot be modified here.
     */
    void setUserStatus(long userId, UserStatus status);

    /**
     * Reset a user's password to a generated temporary password.
     * Returns the temporary password — shown to the admin once, never stored.
     * Same guards as {@link #setUserStatus}: admin accounts and the actor's
     * own account cannot be modified here.
     */
    String resetUserPassword(long userId);

    /**
     * Update a user's display name (admin). Same modification guards as
     * {@link #setUserStatus}.
     */
    void updateUserFullName(long userId, String fullName);
}
