package com.cryptovault.model;

/** Aggregate counters for the admin dashboard. */
public record AdminStats(long users, long wallets, long transactions, long cryptocurrencies) {
}
