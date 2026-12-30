package com.cryptovault.model;

public enum UserStatus {
    ACTIVE,
    SUSPENDED,
    PENDING;

    public boolean canAuthenticate() {
        return this == ACTIVE;
    }
}
