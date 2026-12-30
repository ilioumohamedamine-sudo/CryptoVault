package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.Instant;

/** One point on a portfolio performance series. */
public record PricePoint(Instant timestamp, BigDecimal portfolioValueUsd) {
}
