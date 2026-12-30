package com.cryptovault.service;

/** Base type for all authentication/authorization failures. */
public class AuthException extends RuntimeException {
    public AuthException(String message) {
        super(message);
    }
}
