package com.cryptovault.security;

import at.favre.lib.crypto.bcrypt.BCrypt;

/**
 * BCrypt password hashing and verification. Cost factor 12.
 * Plaintext passwords are never stored or logged.
 */
public final class PasswordHasher {

    private static final int COST = 12;
    private static final BCrypt.Hasher HASHER = BCrypt.withDefaults();

    private PasswordHasher() {
    }

    public static String hash(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            throw new IllegalArgumentException("Cannot hash empty password");
        }
        return HASHER.hashToString(COST, plaintext.toCharArray());
    }

    public static boolean verify(String bcryptHash, String plaintext) {
        if (bcryptHash == null || plaintext == null) {
            return false;
        }
        try {
            return BCrypt.verifyer()
                    .verify(plaintext.toCharArray(), bcryptHash.toCharArray())
                    .verified;
        } catch (IllegalArgumentException e) {
            // Malformed hash (e.g. placeholder) — treat as mismatch.
            return false;
        }
    }
}
