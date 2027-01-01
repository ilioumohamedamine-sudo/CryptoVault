package com.cryptovault.model;

import java.time.LocalDateTime;

/**
 * Domain model for a platform user. Never carries the plaintext password —
 * only the BCrypt hash is loaded from persistence when needed internally.
 */
public class User {

    private long id;
    private String username;
    private String email;
    private String fullName;
    private String avatarUrl;
    private Role role;
    private UserStatus status;
    private int failedLoginAttempts;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;

    // Internal only — populated by DAO for credential checks, never exposed to UI.
    private String passwordHash;

    public User() {
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    /** Avatar reference — an emoji glyph or image URL; null = initials. */
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public UserStatus getStatus() { return status; }
    public void setStatus(UserStatus status) { this.status = status; }

    public int getFailedLoginAttempts() { return failedLoginAttempts; }
    public void setFailedLoginAttempts(int failedLoginAttempts) { this.failedLoginAttempts = failedLoginAttempts; }

    public LocalDateTime getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; }

    public LocalDateTime getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(LocalDateTime lastLoginAt) { this.lastLoginAt = lastLoginAt; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    /** Safe view for UI/session — strips credential material. */
    public User withoutCredentials() {
        User copy = new User();
        copy.id = this.id;
        copy.username = this.username;
        copy.email = this.email;
        copy.fullName = this.fullName;
        copy.avatarUrl = this.avatarUrl;
        copy.role = this.role;
        copy.status = this.status;
        copy.failedLoginAttempts = this.failedLoginAttempts;
        copy.lockedUntil = this.lockedUntil;
        copy.lastLoginAt = this.lastLoginAt;
        copy.createdAt = this.createdAt;
        return copy;
    }
}
