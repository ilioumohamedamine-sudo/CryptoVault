package com.cryptovault.api;

/** Market data fetch failure (network, HTTP error, rate limit, parse). */
public class MarketDataException extends RuntimeException {
    public MarketDataException(String message) {
        super(message);
    }

    public MarketDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
