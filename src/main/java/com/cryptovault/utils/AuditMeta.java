package com.cryptovault.utils;

/**
 * Shared metadata for audit trail entries. CryptoVault is a local desktop
 * application — there is no remote client, so the honest client address is
 * loopback. Details are small JSON snippets describing the event; they must
 * never contain passwords, password hashes, or other secrets.
 */
public final class AuditMeta {

    private AuditMeta() { }

    /** Loopback — the app is a local desktop client, not a remote service. */
    public static final String LOCAL_IP = "127.0.0.1";

    /** Generic desktop-client marker used when no richer detail applies. */
    public static String desktop() {
        return "{\"client\":\"desktop\"}";
    }
}
