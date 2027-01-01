package com.cryptovault.dao.impl;

import com.cryptovault.dao.UserDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UserDAOImpl implements UserDAO {

    private static final String COLUMNS =
            "id, username, email, password_hash, full_name, role, status, " +
            "failed_login_attempts, locked_until, last_login_at, created_at, avatar_url";

    @Override
    public Optional<User> findByEmail(String email) {
        return findOne("SELECT " + COLUMNS + " FROM users WHERE email = ?",
                email.trim().toLowerCase());
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return findOne("SELECT " + COLUMNS + " FROM users WHERE username = ?",
                username);
    }

    @Override
    public Optional<User> findById(long id) {
        return findOne("SELECT " + COLUMNS + " FROM users WHERE id = ?", id);
    }

    private Optional<User> findOne(String sql, Object param) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param instanceof String s) ps.setString(1, s);
            else ps.setLong(1, (Long) param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("User query failed", e);
        }
    }

    @Override
    public boolean existsByEmail(String email) {
        return findByEmail(email).isPresent();
    }

    @Override
    public boolean existsByUsername(String username) {
        return findByUsername(username).isPresent();
    }

    @Override
    public long create(Connection conn, User user) {
        String sql = "INSERT INTO users (username, email, password_hash, full_name, role, status) " +
                     "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getEmail().toLowerCase());
            ps.setString(3, user.getPasswordHash());
            ps.setString(4, user.getFullName());
            ps.setString(5, user.getRole().name());
            ps.setString(6, user.getStatus().name());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    user.setId(id);
                    return id;
                }
            }
            throw new SQLException("Insert did not return generated key");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create user", e);
        }
    }

    @Override
    public long create(User user) {
        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long id = create(conn, user);
                conn.commit();
                return id;
            } catch (RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to create user", e);
        }
    }

    @Override
    public void updatePasswordHash(long userId, String passwordHash) {
        execute("UPDATE users SET password_hash = ?, failed_login_attempts = 0, " +
                "locked_until = NULL WHERE id = ?", passwordHash, userId);
    }

    @Override
    public void updatePasswordHash(Connection conn, long userId, String passwordHash) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE users SET password_hash = ?, failed_login_attempts = 0, " +
                        "locked_until = NULL WHERE id = ?")) {
            ps.setString(1, passwordHash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update password", e);
        }
    }

    @Override
    public void updateFullName(long userId, String fullName) {
        execute("UPDATE users SET full_name = ? WHERE id = ?", fullName, userId);
    }

    @Override
    public void updateAvatar(long userId, String avatarUrl) {
        execute("UPDATE users SET avatar_url = ? WHERE id = ?", avatarUrl, userId);
    }

    @Override
    public void updateStatus(long userId, UserStatus status) {
        execute("UPDATE users SET status = ? WHERE id = ?", status.name(), userId);
    }

    @Override
    public void updateStatus(Connection conn, long userId, UserStatus status) {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE users SET status = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setLong(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update user status", e);
        }
    }

    @Override
    public void updateLastLogin(long userId, LocalDateTime when) {
        execute("UPDATE users SET last_login_at = ? WHERE id = ?",
                Timestamp.valueOf(when), userId);
    }

    @Override
    public void incrementFailedAttempts(long userId) {
        execute("UPDATE users SET failed_login_attempts = failed_login_attempts + 1 WHERE id = ?",
                userId);
    }

    @Override
    public void resetFailedAttempts(long userId) {
        execute("UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE id = ?",
                userId);
    }

    @Override
    public void lockAccount(long userId, LocalDateTime until) {
        execute("UPDATE users SET locked_until = ? WHERE id = ?",
                Timestamp.valueOf(until), userId);
    }

    @Override
    public List<User> findAll() {
        List<User> users = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT " + COLUMNS + " FROM users ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                users.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list users", e);
        }
        return users;
    }

    @Override
    public void deleteById(long userId) {
        execute("DELETE FROM users WHERE id = ?", userId);
    }

    private void execute(String sql, Object... params) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bind(ps, params);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("User update failed", e);
        }
    }

    private void bind(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p instanceof String s) ps.setString(i + 1, s);
            else if (p instanceof Long l) ps.setLong(i + 1, l);
            else if (p instanceof Integer n) ps.setInt(i + 1, n);
            else if (p instanceof Timestamp t) ps.setTimestamp(i + 1, t);
            else ps.setObject(i + 1, p);
        }
    }

    private User map(ResultSet rs) throws SQLException {
        User u = new User();
        u.setId(rs.getLong("id"));
        u.setUsername(rs.getString("username"));
        u.setEmail(rs.getString("email"));
        u.setPasswordHash(rs.getString("password_hash"));
        u.setFullName(rs.getString("full_name"));
        u.setAvatarUrl(rs.getString("avatar_url"));
        u.setRole(Role.fromString(rs.getString("role")));
        u.setStatus(UserStatus.valueOf(rs.getString("status")));
        u.setFailedLoginAttempts(rs.getInt("failed_login_attempts"));
        Timestamp locked = rs.getTimestamp("locked_until");
        u.setLockedUntil(locked != null ? locked.toLocalDateTime() : null);
        Timestamp lastLogin = rs.getTimestamp("last_login_at");
        u.setLastLoginAt(lastLogin != null ? lastLogin.toLocalDateTime() : null);
        Timestamp created = rs.getTimestamp("created_at");
        u.setCreatedAt(created != null ? created.toLocalDateTime() : null);
        return u;
    }
}
