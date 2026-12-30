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
     * Suspend or activate a user. Status change and audit entry commit in a
     * single transaction — an audit failure rolls back the status change.
     * Admin accounts and the actor's own account cannot be modified here.
     */
    void setUserStatus(long userId, UserStatus status);
}
