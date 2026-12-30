package com.cryptovault.api;

import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * CoinGecko public API client. All methods may throw {@link MarketDataException}
 * on network/API failure — callers must handle gracefully.
 */
public interface CoinGeckoClient {

    /**
     * Current USD prices for the given gecko ids.
     * Returns map keyed by gecko id.
     */
    Map<String, CoinPrice> fetchPrices(List<Cryptocurrency> coins);

    /**
     * Historical USD price series for one coin.
     * Returns list of [unixSeconds, price] pairs.
     */
    List<double[]> fetchMarketChart(String geckoId, int days);

    /**
     * Rich market rows (price, 24h change, volume, market cap, rank, logo)
     * for the given catalogue coins. One batched /coins/markets call.
     */
    List<CoinMarketData> fetchMarkets(List<Cryptocurrency> coins);

    /** Global market statistics (/global). Fields may be absent → null. */
    GlobalStats fetchGlobal();

    /** Full asset profile for the detail page (/coins/{id}). */
    CoinDetail fetchCoinDetail(String geckoId);
}
