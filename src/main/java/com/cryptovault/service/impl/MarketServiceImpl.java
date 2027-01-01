package com.cryptovault.service.impl;

import com.cryptovault.api.CoinGeckoClient;
import com.cryptovault.api.CoinGeckoClientImpl;
import com.cryptovault.api.MarketDataException;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.PriceHistoryDAO;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.PriceHistoryDAOImpl;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PricePoint;
import com.cryptovault.service.MarketService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MarketService implementation:
 *  - in-memory cache with TTL (default 60s)
 *  - live CoinGecko fetch on miss/expiry
 *  - on API failure: serve last cache, else latest price_history rows
 *    (marked stale)
 *  - successful live fetches are persisted to price_history for fallback
 */
public class MarketServiceImpl implements MarketService {

    private static final long CACHE_TTL_MS = 60_000;

    /** Cash pseudo-asset symbol — priced at a fixed $1.00, never fetched. */
    public static final String CASH_SYMBOL = "USD";

    private static CoinPrice cashPrice() {
        return new CoinPrice(CASH_SYMBOL, null, java.math.BigDecimal.ONE,
                null, null, java.time.Instant.now());
    }

    private final CoinGeckoClient client;
    private final CryptoDAO cryptoDAO;
    private final PriceHistoryDAO priceHistoryDAO;

    private final Map<String, CoinPrice> cache = new ConcurrentHashMap<>();
    private volatile long cacheTimestamp;
    private volatile boolean stale;

    // Market explorer caches (separate TTLs from the price cache).
    private static final long OVERVIEW_TTL_MS = 120_000;
    private static final long DETAIL_TTL_MS = 300_000;
    private volatile MarketOverview overviewCache;
    private volatile long overviewTimestamp;
    private final Map<String, CachedDetail> detailCache = new ConcurrentHashMap<>();

    private record CachedDetail(CoinDetail detail, long timestamp) { }

    public MarketServiceImpl() {
        this(new CoinGeckoClientImpl(), new CryptoDAOImpl(), new PriceHistoryDAOImpl());
    }

    public MarketServiceImpl(CoinGeckoClient client, CryptoDAO cryptoDAO, PriceHistoryDAO priceHistoryDAO) {
        this.client = client;
        this.cryptoDAO = cryptoDAO;
        this.priceHistoryDAO = priceHistoryDAO;
    }

    @Override
    public synchronized Map<String, CoinPrice> getPrices(List<String> symbols) {
        if (symbols == null || symbols.isEmpty()) return Map.of();

        List<String> wanted = symbols.stream()
                .map(String::toUpperCase).distinct().toList();
        boolean wantsCash = wanted.contains(CASH_SYMBOL);
        List<String> marketSymbols = wanted.stream()
                .filter(s -> !s.equals(CASH_SYMBOL)).toList();

        Map<String, CoinPrice> out;
        if (marketSymbols.isEmpty()) {
            out = new HashMap<>();
        } else {
            out = new HashMap<>(getMarketPrices(marketSymbols));
        }
        if (wantsCash) out.put(CASH_SYMBOL, cashPrice());
        return out;
    }

    /** Live/cache/fallback prices for non-cash symbols only. */
    private Map<String, CoinPrice> getMarketPrices(List<String> wanted) {
        boolean fresh = System.currentTimeMillis() - cacheTimestamp < CACHE_TTL_MS
                && cache.keySet().containsAll(wanted);
        if (fresh) {
            stale = false;
            return pick(wanted);
        }

        try {
            // Load catalogue once, resolve symbols → Cryptocurrency (gecko_id + logo).
            List<Cryptocurrency> catalogue = cryptoDAO.findAll();
            Map<String, Cryptocurrency> bySymbol = new HashMap<>();
            for (Cryptocurrency c : catalogue) bySymbol.put(c.getSymbol().toUpperCase(), c);

            List<Cryptocurrency> coins = wanted.stream()
                    .map(bySymbol::get)
                    .filter(java.util.Objects::nonNull)
                    .toList();

            Map<String, CoinPrice> fetched = client.fetchPrices(coins);

            // Merge into cache and persist snapshot for offline fallback.
            cache.putAll(fetched);
            cacheTimestamp = System.currentTimeMillis();
            stale = false;

            try {
                priceHistoryDAO.recordSnapshot(fetched, bySymbol);
            } catch (Exception ignored) { /* best effort */ }

            return pick(wanted);
        } catch (MarketDataException e) {
            return fallback(wanted);
        }
    }

    private Map<String, CoinPrice> fallback(List<String> wanted) {
        stale = true;
        // 1) in-memory cache (any age)
        Map<String, CoinPrice> fromCache = pick(wanted);
        boolean complete = fromCache.keySet().containsAll(wanted);
        if (complete) return fromCache;

        // 2) price_history latest rows
        Map<String, CoinPrice> fromDb = priceHistoryDAO.latestPricesBySymbol();
        for (String sym : wanted) {
            if (!fromCache.containsKey(sym) && fromDb.containsKey(sym)) {
                fromCache.put(sym, fromDb.get(sym));
            }
        }
        // 3) deterministic demo figures so the UI never dead-ends on missing
        //    prices in the demo environment (stale flag stays true).
        for (String sym : wanted) {
            if (!fromCache.containsKey(sym) && !sym.equals(CASH_SYMBOL)) {
                java.math.BigDecimal dp = DemoMarketData.price(sym);
                if (dp != null) {
                    fromCache.put(sym, new CoinPrice(sym, null, dp,
                            DemoMarketData.changePct(sym, "24h"),
                            DemoMarketData.marketCap(sym),
                            java.time.Instant.now()));
                }
            }
        }
        return fromCache;
    }

    private Map<String, CoinPrice> pick(List<String> wanted) {
        Map<String, CoinPrice> out = new HashMap<>();
        for (String s : wanted) {
            CoinPrice p = cache.get(s);
            if (p != null) out.put(s, p);
        }
        return out;
    }

    @Override
    public boolean isStale() {
        return stale;
    }

    @Override
    public List<double[]> getMarketChart(String geckoId, int days) {
        // Charts are per-coin historical data — not cached here; caller
        // caches per session. Failures propagate as MarketDataException.
        return client.fetchMarketChart(geckoId, days);
    }

    @Override
    public synchronized MarketOverview getMarketOverview() {
        if (overviewCache != null
                && System.currentTimeMillis() - overviewTimestamp < OVERVIEW_TTL_MS) {
            return overviewCache;
        }

        List<Cryptocurrency> catalogue = activeCatalogue();
        try {
            List<CoinMarketData> coins = client.fetchMarkets(catalogue);
            annotateCryptoIds(coins, catalogue);
            GlobalStats global = safeGlobal();
            MarketOverview ov = new MarketOverview(global, coins, false,
                    java.time.Instant.now());
            overviewCache = ov;
            overviewTimestamp = System.currentTimeMillis();
            stale = false;
            return ov;
        } catch (MarketDataException e) {
            return overviewFallback(catalogue);
        }
    }

    private GlobalStats safeGlobal() {
        try {
            return client.fetchGlobal();
        } catch (MarketDataException e) {
            // Demo fallback: plausible static totals so the UI never shows N/A.
            return DemoMarketData.globalStats();
        }
    }

    /**
     * API down: serve the last good overview if we have one, otherwise
     * synthesize rows from cached/historical prices (volume & cap absent).
     */
    private MarketOverview overviewFallback(List<Cryptocurrency> catalogue) {
        stale = true;
        if (overviewCache != null) {
            return new MarketOverview(overviewCache.global(), overviewCache.coins(),
                    true, overviewCache.fetchedAt());
        }

        List<String> symbols = catalogue.stream().map(Cryptocurrency::getSymbol).toList();
        Map<String, CoinPrice> prices = getPrices(symbols); // has its own fallback

        List<CoinMarketData> rows = new ArrayList<>();
        for (Cryptocurrency c : catalogue) {
            String sym = c.getSymbol() != null ? c.getSymbol().toUpperCase() : "";
            CoinPrice p = prices.get(sym);
            CoinMarketData m = new CoinMarketData();
            m.setGeckoId(c.getGeckoId());
            m.setSymbol(sym);
            m.setName(c.getName());
            m.setImageUrl(c.getLogoUrl());
            // Price: live/history cache first, deterministic demo figure last.
            m.setPriceUsd(p != null && p.priceUsd() != null
                    ? p.priceUsd() : DemoMarketData.price(sym));
            // 1h change isn't tracked by the price fallback — demo estimate only.
            m.setChange1hPct(DemoMarketData.changePct(sym, "1h"));
            m.setChange24hPct(p != null ? p.change24hPct()
                    : DemoMarketData.changePct(sym, "24h"));
            m.setChange7dPct(DemoMarketData.changePct(sym, "7d"));
            // Cap/volume derived from the effective price × demo supply so
            // the row stays internally consistent (price may come from
            // cache/history, not the demo table).
            BigDecimal supply = DemoMarketData.supply(sym);
            BigDecimal mcap = m.getPriceUsd() != null && supply != null
                    ? m.getPriceUsd().multiply(supply)
                    : DemoMarketData.marketCap(sym);
            m.setMarketCapUsd(mcap);
            m.setVolume24hUsd(mcap != null
                    ? mcap.multiply(new java.math.BigDecimal("0.035")) : null);
            m.setCirculatingSupply(supply);
            m.setMarketCapRank(DemoMarketData.rank(sym));
            m.setCryptoId(c.getId());
            rows.add(m);
        }
        MarketOverview ov = new MarketOverview(DemoMarketData.globalStats(), rows, true,
                java.time.Instant.now());
        overviewCache = ov;
        overviewTimestamp = System.currentTimeMillis();
        return ov;
    }

    /** Join API rows back to the local catalogue by gecko id. */
    private void annotateCryptoIds(List<CoinMarketData> coins, List<Cryptocurrency> catalogue) {
        Map<String, Cryptocurrency> byGecko = new HashMap<>();
        for (Cryptocurrency c : catalogue) {
            if (c.getGeckoId() != null) byGecko.put(c.getGeckoId(), c);
        }
        for (CoinMarketData m : coins) {
            Cryptocurrency c = byGecko.get(m.getGeckoId());
            if (c != null) m.setCryptoId(c.getId());
        }
    }

    private List<Cryptocurrency> activeCatalogue() {
        List<Cryptocurrency> active = cryptoDAO.findActive();
        return active.isEmpty() ? cryptoDAO.findAll() : active;
    }

    @Override
    public CoinDetail getCoinDetail(String symbolOrGeckoId) {
        String key = symbolOrGeckoId == null ? "" : symbolOrGeckoId.trim();
        if (key.isEmpty()) throw new MarketDataException("coin identifier required");

        Cryptocurrency coin = resolveCoin(key);
        if (coin == null || coin.getGeckoId() == null || coin.getGeckoId().isBlank()) {
            throw new MarketDataException("No market data for '" + key + "'");
        }
        String geckoId = coin.getGeckoId();

        CachedDetail cached = detailCache.get(geckoId);
        if (cached != null && System.currentTimeMillis() - cached.timestamp() < DETAIL_TTL_MS) {
            return cached.detail();
        }

        CoinDetail detail = client.fetchCoinDetail(geckoId);
        // Merge catalogue logo if API omitted it.
        if (detail.getImageUrl() == null) detail.setImageUrl(coin.getLogoUrl());
        detailCache.put(geckoId, new CachedDetail(detail, System.currentTimeMillis()));
        return detail;
    }

    private Cryptocurrency resolveCoin(String key) {
        String upper = key.toUpperCase();
        for (Cryptocurrency c : cryptoDAO.findAll()) {
            if (upper.equals(c.getSymbol() != null ? c.getSymbol().toUpperCase() : null)
                    || key.equalsIgnoreCase(c.getGeckoId())) {
                return c;
            }
        }
        return null;
    }

    @Override
    public List<PricePoint> coinPriceSeries(String geckoId, int days) {
        List<double[]> raw = getMarketChart(geckoId, days);
        List<PricePoint> points = new ArrayList<>(raw.size());
        for (double[] p : raw) {
            points.add(new PricePoint(java.time.Instant.ofEpochMilli((long) p[0]),
                    java.math.BigDecimal.valueOf(p[1])));
        }
        return points;
    }
}
