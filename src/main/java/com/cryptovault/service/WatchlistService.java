package com.cryptovault.service;

import com.cryptovault.model.CoinMarketData;

import java.util.List;
import java.util.Set;

/**
 * Per-user watchlist. All operations are scoped to the authenticated
 * session user — enforced here, not only in the UI.
 */
public interface WatchlistService {

    /**
     * Adds a coin by ticker symbol (e.g. "BTC") or gecko id.
     * @return true when newly added, false when already watchlisted.
     * @throws com.cryptovault.validation.ValidationException unknown coin
     */
    boolean add(String symbolOrGeckoId);

    /** Removes a coin. Returns true when an entry was deleted. */
    boolean remove(String symbolOrGeckoId);

    /** Crypto ids currently watchlisted by the session user. */
    Set<Long> watchlistedCryptoIds();

    /** True when the given crypto id is on the session user's watchlist. */
    boolean isWatchlisted(long cryptoId);

    /**
     * Watchlisted coins with live market quotes (price + 24h change).
     * Coins whose market data is unavailable are still returned with
     * null price fields so the UI can show them.
     */
    List<CoinMarketData> watchlistQuotes();
}
