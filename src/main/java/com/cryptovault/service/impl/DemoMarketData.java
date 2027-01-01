package com.cryptovault.service.impl;

import com.cryptovault.model.GlobalStats;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Deterministic synthetic market figures used ONLY when CoinGecko is
 * unreachable (offline demo / rate-limit). Values are plausible static
 * estimates keyed by symbol — they are never presented as live data:
 * callers keep {@code stale=true} so the UI shows its stale/demo badges.
 */
public final class DemoMarketData {

    private DemoMarketData() { }

    /** Plausible USD prices for the bundled catalogue. */
    private static final Map<String, String> PRICE = Map.ofEntries(
            Map.entry("BTC", "97250.00"),
            Map.entry("ETH", "3412.50"),
            Map.entry("SOL", "214.30"),
            Map.entry("BNB", "692.10"),
            Map.entry("XRP", "2.41"),
            Map.entry("ADA", "0.94"),
            Map.entry("DOGE", "0.318"),
            Map.entry("USDT", "1.00"),
            Map.entry("USDC", "1.00"),
            Map.entry("LINK", "22.85"),
            Map.entry("DOT", "8.76")
    );

    /** Circulating supply estimates (units). */
    private static final Map<String, String> SUPPLY = Map.ofEntries(
            Map.entry("BTC", "19800000"),
            Map.entry("ETH", "120400000"),
            Map.entry("SOL", "486000000"),
            Map.entry("BNB", "145900000"),
            Map.entry("XRP", "57400000000"),
            Map.entry("ADA", "35700000000"),
            Map.entry("DOGE", "147900000000"),
            Map.entry("USDT", "120000000000"),
            Map.entry("USDC", "42000000000"),
            Map.entry("LINK", "626000000"),
            Map.entry("DOT", "1560000000")
    );

    /** Approximate market-cap rank for the bundled catalogue. */
    private static final Map<String, Integer> RANK = Map.ofEntries(
            Map.entry("BTC", 1), Map.entry("ETH", 2), Map.entry("USDT", 3),
            Map.entry("BNB", 4), Map.entry("USDC", 5), Map.entry("XRP", 6),
            Map.entry("SOL", 7), Map.entry("DOGE", 8), Map.entry("ADA", 9),
            Map.entry("LINK", 10), Map.entry("DOT", 11)
    );

    public static BigDecimal price(String symbol) {
        String p = symbol == null ? null : PRICE.get(symbol.toUpperCase());
        return p != null ? new BigDecimal(p) : null;
    }

    public static BigDecimal supply(String symbol) {
        String s = symbol == null ? null : SUPPLY.get(symbol.toUpperCase());
        return s != null ? new BigDecimal(s) : null;
    }

    public static BigDecimal marketCap(String symbol) {
        BigDecimal p = price(symbol), s = supply(symbol);
        return (p != null && s != null) ? p.multiply(s) : null;
    }

    /** ~3.5% of market cap — plausible 24h turnover. */
    public static BigDecimal volume24h(String symbol) {
        BigDecimal mc = marketCap(symbol);
        return mc != null ? mc.multiply(new BigDecimal("0.035")) : null;
    }

    public static Integer rank(String symbol) {
        return symbol == null ? null : RANK.get(symbol.toUpperCase());
    }

    /**
     * Deterministic pseudo-change derived from the symbol hash so the
     * demo table shows a realistic mix of gainers/losers that is stable
     * between runs. {@code field} selects the band ("1h"/"24h"/"7d").
     */
    public static BigDecimal changePct(String symbol, String field) {
        if (symbol == null) return null;
        int h = symbol.toUpperCase().hashCode() * 31 + (field == null ? 0 : field.hashCode());
        h = Math.floorMod(h, 2000) - 1000; // -1000..999
        double v = h / 1000.0;             // -1.0..0.999
        double band = switch (field == null ? "" : field) {
            case "1h" -> 0.6;
            case "7d" -> 9.0;
            default -> 4.0;                 // 24h
        };
        double pct = v * band;
        if (Math.abs(pct) < 0.05) pct = 0.05 * Math.signum(pct == 0 ? 1 : pct);
        return BigDecimal.valueOf(pct).setScale(2, RoundingMode.HALF_UP);
    }

    /** Synthetic global totals consistent with the per-coin demo figures. */
    public static GlobalStats globalStats() {
        GlobalStats g = new GlobalStats();
        g.setTotalMarketCapUsd(new BigDecimal("2415000000000"));
        g.setTotalVolume24hUsd(new BigDecimal("89500000000"));
        g.setBtcDominancePct(new BigDecimal("54.2"));
        g.setMarketChange24hPct(new BigDecimal("-0.85"));
        return g;
    }
}
