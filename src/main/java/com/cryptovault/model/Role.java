package com.cryptovault.model;

public enum Role {
    USER,
    ADMIN;

    public static Role fromString(String value) {
        return Role.valueOf(value.trim().toUpperCase());
    }
}
