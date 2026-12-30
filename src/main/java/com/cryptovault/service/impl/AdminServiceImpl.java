package com.cryptovault.service.impl;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.StatsDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.StatsDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AdminStats;
import com.cryptovault.model.AuditLog;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AdminService;
import com.cryptovault.validation.ValidationException;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Admin operations — every public method calls requireAdmin() itself.
 * Controllers never touch admin DAOs directly.
 */
public class AdminServiceImpl implements AdminService {

    private final UserDAO userDAO;
    private final CryptoDAO cryptoDAO;
    private final StatsDAO statsDAO;
    private final AuditDAO auditDAO;

    public AdminServiceImpl() {
        this(new UserDAOImpl(), new CryptoDAOImpl(), new StatsDAOImpl(), new AuditDAOImpl());
    }

    public AdminServiceImpl(UserDAO userDAO, CryptoDAO cryptoDAO,
                            StatsDAO statsDAO, AuditDAO auditDAO) {
        this.userDAO = userDAO;
        this.cryptoDAO = cryptoDAO;
        this.statsDAO = statsDAO;
        this.auditDAO = auditDAO;
    }

    @Override
    public List<User> listUsers() {
        Authorization.requireAdmin();
        return userDAO.findAll();
    }

    @Override
    public List<Cryptocurrency> listCryptocurrencies() {
        Authorization.requireAdmin();
        return cryptoDAO.findAll();
    }

    @Override
    public List<AuditLog> recentAuditLogs(int limit) {
        Authorization.requireAdmin();
        return auditDAO.findRecent(limit);
    }

    @Override
    public AdminStats dashboardStats() {
        Authorization.requireAdmin();
        return new AdminStats(statsDAO.countUsers(), statsDAO.countWallets(),
                statsDAO.countTransactions(), statsDAO.countCryptocurrencies());
    }

    @Override
    public void setUserStatus(long userId, UserStatus status) {
        Authorization.requireAdmin();
        if (status == null) {
            throw new ValidationException("Status is required");
        }
        User actor = SessionManager.currentUser();
        User target = userDAO.findById(userId)
                .orElseThrow(() -> new ValidationException("User not found"));

        // Admin accounts are managed via AdminBootstrap, not the console —
        // and an admin can never lock themselves out through this path.
        if (target.getRole() == Role.ADMIN) {
            throw new AccessDeniedException("Admin accounts cannot be modified here");
        }
        if (target.getId() == actor.getId()) {
            throw new AccessDeniedException("You cannot change your own account status");
        }
        if (target.getStatus() == status) {
            return; // no-op — don't write a misleading audit entry
        }

        String action = status == UserStatus.SUSPENDED ? "USER_SUSPEND" : "USER_ACTIVATE";
        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                userDAO.updateStatus(conn, userId, status);
                auditDAO.log(conn, actor.getId(), actor.getUsername(),
                        action, "USER", userId, null, null);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update user status", e);
        }
    }
}
