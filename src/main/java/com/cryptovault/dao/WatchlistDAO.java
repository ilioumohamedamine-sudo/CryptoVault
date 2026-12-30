package com.cryptovault.dao;

import java.util.Set;

/** Watchlist persistence — every method takes an explicit userId. */
public interface WatchlistDAO {

    /**
     * Adds a coin for a user. Returns false when the pair already exists
     * (unique key uq_watch_user_crypto) — never throws on duplicates.
     */
    boolean add(long userId, long cryptoId);

    /** Removes a coin for a user. Returns true when a row was deleted. */
    boolean remove(long userId, long cryptoId);

    /** Crypto ids watchlisted by this user. */
    Set<Long> findCryptoIdsByUser(long userId);

    boolean exists(long userId, long cryptoId);
}
