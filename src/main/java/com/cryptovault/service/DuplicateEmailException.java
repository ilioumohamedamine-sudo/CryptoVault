package com.cryptovault.service;

public class DuplicateEmailException extends AuthException {
    public DuplicateEmailException() {
        super("An account with this email already exists");
    }
}
