package com.cryptovault.service;

/**
 * Generic credential failure. Deliberately does not reveal whether the
 * email exists or which part failed.
 */
public class InvalidCredentialsException extends AuthException {
    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
