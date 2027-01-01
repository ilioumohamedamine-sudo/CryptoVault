package com.cryptovault.service;

import com.cryptovault.model.User;

import java.util.Optional;

/**
 * Authentication and account lifecycle: registration, login/logout, password
 * change, profile updates and session management. Login failures are tracked
 * and accounts lock after repeated failures.
 */
public interface AuthService {

    /**
     * Register a new USER account. Always assigns role USER and creates
     * a default wallet. Never allows ADMIN registration.
     */
    User register(String fullName, String email, String password, String confirmPassword);

    /**
     * Authenticate by email + password. On success establishes the session.
     * Throws {@link InvalidCredentialsException} for any credential failure.
     */
    User login(String email, String password);

    void logout();

    /** Change the current user's password after verifying the current one. */
    void changePassword(String currentPassword, String newPassword);

    /**
     * Update the authenticated user's display name. Refreshes the session
     * so the new name shows immediately in the header.
     */
    void updateProfile(String fullName);

    /**
     * Update the authenticated user's avatar (emoji glyph or image URL,
     * max 500 chars). Refreshes the session and logs PROFILE_UPDATE.
     */
    void updateAvatar(String avatarUrl);

    /** Returns the authenticated user if the session is still valid. */
    Optional<User> validateSession();
}
