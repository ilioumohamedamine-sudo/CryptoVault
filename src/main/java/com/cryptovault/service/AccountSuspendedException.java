package com.cryptovault.service;

public class AccountSuspendedException extends AuthException {
    public AccountSuspendedException() {
        super("This account has been suspended. Contact support.");
    }
}
