package com.cryptovault.service;

import com.cryptovault.model.CoinMarketData;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure market table logic — filtering, sorting, searching.
 * No I/O; fully unit-testable.
 */
public final class MarketQuery {

    private MarketQuery() {
    }

    public enum Filter { ALL, GAINERS, LOSERS, STABLECOINS }

    public enum SortKey { MARKET_CAP, PRICE, CHANGE_1H, CHANGE_24H, CHANGE_7D,
            VOLUME_24H, NAME, RANK }

    /** Well-known fiat-pegged symbols (schema has no category column — heuristic). */
    private static final Set<String> STABLECOINS = Set.of(
            "USDT", "USDC", "BUSD", "DAI", "TUSD", "FDUSD", "PYUSD", "USDD", "GUSD");

    public static boolean isStablecoin(String symbol) {
        return symbol != null && STABLECOINS.contains(symbol.toUpperCase(Locale.ROOT));
    }

    public static List<CoinMarketData> applyFilter(List<CoinMarketData> coins, Filter filter) {
        if (coins == null) return List.of();
        return switch (filter == null ? Filter.ALL : filter) {
            case ALL -> coins;
            case GAINERS -> coins.stream()
                    .filter(c -> c.getChange24hPct() != null && c.getChange24hPct().signum() > 0)
                    .toList();
            case LOSERS -> coins.stream()
                    .filter(c -> c.getChange24hPct() != null && c.getChange24hPct().signum() < 0)
                    .toList();
            case STABLECOINS -> coins.stream()
                    .filter(c -> isStablecoin(c.getSymbol()))
                    .toList();
        };
    }

    /** Case-insensitive match on symbol or name. */
    public static List<CoinMarketData> search(List<CoinMarketData> coins, String query) {
        if (coins == null) return List.of();
        if (query == null || query.isBlank()) return coins;
        String q = query.trim().toLowerCase(Locale.ROOT);
        return coins.stream()
                .filter(c -> (c.getSymbol() != null && c.getSymbol().toLowerCase(Locale.ROOT).contains(q))
                        || (c.getName() != null && c.getName().toLowerCase(Locale.ROOT).contains(q)))
                .toList();
    }

    /** Returns a new sorted list; nulls always sort last regardless of direction. */
    public static List<CoinMarketData> sort(List<CoinMarketData> coins, SortKey key, boolean desc) {
        if (coins == null || coins.isEmpty()) return List.of();
        SortKey k = key == null ? SortKey.MARKET_CAP : key;
        Comparator<String> strOrder = String.CASE_INSENSITIVE_ORDER;
        if (desc) strOrder = strOrder.reversed();
        Comparator<?> order = desc ? Comparator.reverseOrder() : Comparator.naturalOrder();
        Comparator<CoinMarketData> cmp = switch (k) {
            case RANK -> Comparator.comparing(CoinMarketData::getMarketCapRank,
                    Comparator.nullsLast((Comparator<Integer>) order));
            case NAME -> Comparator.comparing(CoinMarketData::getName,
                    Comparator.nullsLast(strOrder));
            case PRICE -> Comparator.comparing(CoinMarketData::getPriceUsd,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
            case CHANGE_1H -> Comparator.comparing(CoinMarketData::getChange1hPct,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
            case CHANGE_24H -> Comparator.comparing(CoinMarketData::getChange24hPct,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
            case CHANGE_7D -> Comparator.comparing(CoinMarketData::getChange7dPct,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
            case VOLUME_24H -> Comparator.comparing(CoinMarketData::getVolume24hUsd,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
            case MARKET_CAP -> Comparator.comparing(CoinMarketData::getMarketCapUsd,
                    Comparator.nullsLast((Comparator<BigDecimal>) order));
        };
        return coins.stream().sorted(cmp).toList();
    }
}
