package com.cryptovault.service;

/** A quote was not executed before its expiry — a fresh quote is required. */
public class QuoteExpiredException extends RuntimeException {
    public QuoteExpiredException(String message) { super(message); }
}
