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

    /** Returns the authenticated user if the session is still valid. */
    Optional<User> validateSession();
}
