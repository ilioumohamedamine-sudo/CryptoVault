package com.cryptovault.service;

import com.cryptovault.model.User;

import java.util.Optional;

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

    /** Returns the authenticated user if the session is still valid. */
    Optional<User> validateSession();
}
