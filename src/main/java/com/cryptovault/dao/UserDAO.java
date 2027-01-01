package com.cryptovault.dao;

import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;

import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface UserDAO {

    Optional<User> findByEmail(String email);

    Optional<User> findByUsername(String username);

    Optional<User> findById(long id);

    boolean existsByEmail(String email);

    boolean existsByUsername(String username);

    /** Insert inside an existing transaction; returns generated id. */
    long create(Connection conn, User user);

    /** Convenience wrapper — own connection + commit. */
    long create(User user);

    void updatePasswordHash(long userId, String passwordHash);

    /** Password update inside an existing transaction (no commit). */
    void updatePasswordHash(Connection conn, long userId, String passwordHash);

    /** Update the user's display name. */
    void updateFullName(long userId, String fullName);

    /** Update the user's avatar reference (emoji glyph or image URL). */
    void updateAvatar(long userId, String avatarUrl);

    void updateStatus(long userId, UserStatus status);

    /** Status update inside an existing transaction (no commit). */
    void updateStatus(Connection conn, long userId, UserStatus status);

    void updateLastLogin(long userId, LocalDateTime when);

    void incrementFailedAttempts(long userId);

    void resetFailedAttempts(long userId);

    void lockAccount(long userId, LocalDateTime until);

    List<User> findAll();

    /** Hard delete — for tests and account removal. Cascades handle children. */
    void deleteById(long userId);
}
