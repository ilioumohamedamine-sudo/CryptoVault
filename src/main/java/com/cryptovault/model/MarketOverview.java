package com.cryptovault.model;

import java.time.Instant;
import java.util.List;

/**
 * One-shot market snapshot: global stats + per-coin market rows.
 * {@code stale} is true when data came from cache/history rather than
 * a live API response.
 */
public record MarketOverview(GlobalStats global, List<CoinMarketData> coins,
                             boolean stale, Instant fetchedAt) {
}
