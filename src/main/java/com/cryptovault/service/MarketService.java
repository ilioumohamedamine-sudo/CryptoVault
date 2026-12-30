package com.cryptovault.service;

import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PricePoint;

import java.util.List;
import java.util.Map;

/**
 * Market data access. Prices are cached; on API failure the service falls
 * back to the last recorded price_history snapshot and reports staleness.
 */
public interface MarketService {

    /**
     * Current prices for the given symbols (e.g. "BTC", "ETH").
     * Keys are uppercase symbols. Missing keys = price unavailable.
     */
    Map<String, CoinPrice> getPrices(List<String> symbols);

    /** True when the last fetch used cached/stale data instead of live API. */
    boolean isStale();

    /** Historical price series for portfolio performance charts. */
    List<double[]> getMarketChart(String geckoId, int days);

    /**
     * Full market snapshot for the explorer page: global stats plus one
     * row per catalogue coin. Cached; falls back to cached prices with
     * volume/cap fields absent and {@code stale=true} on API failure.
     */
    MarketOverview getMarketOverview();

    /**
     * Asset detail for the explorer. {@code symbol} may be a ticker
     * ("BTC") or a gecko id. Throws MarketDataException when unavailable.
     */
    CoinDetail getCoinDetail(String symbolOrGeckoId);

    /** Coin price history as PricePoints for detail-page charts. */
    List<PricePoint> coinPriceSeries(String geckoId, int days);
}
