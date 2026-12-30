package com.cryptovault.security;

import com.cryptovault.model.Role;

/**
 * Centralized role-based authorization. Service-layer operations must call
 * these checks — hiding UI elements is not authorization.
 */
public final class Authorization {

    private Authorization() {
    }

    public static void requireAuthenticated() {
        if (!SessionManager.isAuthenticated()) {
            throw new NotAuthenticatedException("Authentication required");
        }
    }

    public static void requireRole(Role... allowed) {
        requireAuthenticated();
        Role actual = SessionManager.currentUser().getRole();
        for (Role role : allowed) {
            if (actual == role) {
                return;
            }
        }
        throw new AccessDeniedException(
                "Access denied: role " + actual + " is not permitted for this operation");
    }

    public static void requireAdmin() {
        requireRole(Role.ADMIN);
    }

    public static boolean isAdmin() {
        return SessionManager.isAuthenticated()
                && SessionManager.currentUser().getRole() == Role.ADMIN;
    }
}
