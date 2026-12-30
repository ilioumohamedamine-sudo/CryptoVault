package com.cryptovault.security;

import com.cryptovault.model.User;

/**
 * Holds the single active application session. Stores the authenticated
 * {@link User} without any credential material. One session per app instance.
 */
public final class SessionManager {

    private static volatile User currentUser;

    private SessionManager() {
    }

    public static synchronized void login(User user) {
        // Defensive copy — never keep the DAO's credential-bearing instance.
        currentUser = user.withoutCredentials();
    }

    public static synchronized void logout() {
        currentUser = null;
    }

    public static synchronized User currentUser() {
        return currentUser;
    }

    public static synchronized boolean isAuthenticated() {
        return currentUser != null;
    }

    public static synchronized void refresh(User updated) {
        if (currentUser != null && currentUser.getId() == updated.getId()) {
            currentUser = updated.withoutCredentials();
        }
    }
}
