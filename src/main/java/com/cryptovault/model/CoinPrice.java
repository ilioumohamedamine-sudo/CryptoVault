package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.Instant;

/** A single market quote for one cryptocurrency. */
public record CoinPrice(
        String symbol,
        String geckoId,
        BigDecimal priceUsd,
        BigDecimal change24hPct,
        BigDecimal marketCapUsd,
        Instant fetchedAt) {
}
