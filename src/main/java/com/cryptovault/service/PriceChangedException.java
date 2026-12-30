package com.cryptovault.service;

/** Market price drifted beyond tolerance between quote and execution. */
public class PriceChangedException extends RuntimeException {
    public PriceChangedException(String message) { super(message); }
}
