package com.cryptovault.service;

/** Thrown when a transfer/operation would overdraw an asset balance. */
public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String message) {
        super(message);
    }
}
