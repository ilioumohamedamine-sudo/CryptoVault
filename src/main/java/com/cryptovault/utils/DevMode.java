package com.cryptovault.utils;

/**
 * Single switch for development-only hooks (auto-login, screenshot,
 * deep-linking, demo amounts). All such hooks require BOTH the specific
 * property AND {@code -Dcryptovault.dev=true} — they are inert otherwise.
 */
public final class DevMode {

    private DevMode() { }

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty("cryptovault.dev", "false"));
    }
}
