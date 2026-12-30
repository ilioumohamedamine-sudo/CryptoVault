package com.cryptovault.dao;

import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public interface PriceHistoryDAO {

    /** Latest recorded price per crypto (fallback when API is down). */
    Map<String, CoinPrice> latestPricesBySymbol();

    /** Persist a snapshot of current prices (fire-and-forget safe). */
    void recordSnapshot(Map<String, CoinPrice> prices, Map<String, Cryptocurrency> bySymbol);
}
