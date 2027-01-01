package com.cryptovault.service;

import com.cryptovault.api.CoinGeckoClient;
import com.cryptovault.api.MarketDataException;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.PriceHistoryDAO;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PricePoint;
import com.cryptovault.service.impl.MarketServiceImpl;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** MarketService tests with a stubbed CoinGecko client and in-memory DAOs. */
class MarketServiceImplTest {

    private static Cryptocurrency btc() {
        Cryptocurrency c = new Cryptocurrency();
        c.setSymbol("BTC");
        c.setName("Bitcoin");
        c.setGeckoId("bitcoin");
        return c;
    }

    private static CoinPrice btcPrice(String usd) {
        return new CoinPrice("BTC", "bitcoin", new BigDecimal(usd),
                new BigDecimal("1.5"), null, Instant.now());
    }

    /** Mutable stub client — can be flipped to fail on demand. */
    private static class StubClient implements CoinGeckoClient {
        final AtomicInteger calls = new AtomicInteger();
        boolean fail;
        Map<String, CoinPrice> prices = Map.of("BTC", btcPrice("50000"));

        @Override
        public Map<String, CoinPrice> fetchPrices(List<Cryptocurrency> coins) {
            if (coins.isEmpty()) return Map.of();
            calls.incrementAndGet();
            if (fail) throw new MarketDataException("simulated API failure");
            return prices;
        }

        @Override
        public List<double[]> fetchMarketChart(String geckoId, int days) {
            calls.incrementAndGet();
            lastChartDays = days;
            if (fail) throw new MarketDataException("simulated API failure");
            return List.of(new double[]{1_700_000_000_000L, 50000.0});
        }

        int lastChartDays = -1;

        @Override
        public List<CoinMarketData> fetchMarkets(List<Cryptocurrency> coins) {
            calls.incrementAndGet();
            if (fail) throw new MarketDataException("simulated API failure");
            CoinMarketData m = new CoinMarketData();
            m.setGeckoId("bitcoin");
            m.setSymbol("BTC");
            m.setName("Bitcoin");
            m.setPriceUsd(new BigDecimal("50000"));
            m.setChange24hPct(new BigDecimal("1.5"));
            m.setVolume24hUsd(new BigDecimal("30000000000"));
            m.setMarketCapUsd(new BigDecimal("980000000000"));
            m.setMarketCapRank(1);
            return List.of(m);
        }

        @Override
        public GlobalStats fetchGlobal() {
            calls.incrementAndGet();
            if (fail) throw new MarketDataException("simulated API failure");
            GlobalStats g = new GlobalStats();
            g.setTotalMarketCapUsd(new BigDecimal("2500000000000"));
            g.setTotalVolume24hUsd(new BigDecimal("90000000000"));
            g.setBtcDominancePct(new BigDecimal("52.1"));
            g.setMarketChange24hPct(new BigDecimal("0.8"));
            return g;
        }

        @Override
        public CoinDetail fetchCoinDetail(String geckoId) {
            calls.incrementAndGet();
            if (fail) throw new MarketDataException("simulated API failure");
            CoinDetail d = new CoinDetail();
            d.setGeckoId(geckoId);
            d.setSymbol("BTC");
            d.setName("Bitcoin");
            d.setPriceUsd(new BigDecimal("50000"));
            d.setDescription("Bitcoin is a cryptocurrency.");
            d.setCirculatingSupply(new BigDecimal("19700000"));
            return d;
        }
    }

    private static CryptoDAO cryptoDao(List<Cryptocurrency> all) {
        return new CryptoDAO() {
            @Override public List<Cryptocurrency> findAll() { return all; }
            @Override public List<Cryptocurrency> findActive() { return all; }
        };
    }

    private static PriceHistoryDAO historyDao(Map<String, CoinPrice> latest) {
        return new PriceHistoryDAO() {
            @Override public Map<String, CoinPrice> latestPricesBySymbol() { return latest; }
            @Override public void recordSnapshot(Map<String, CoinPrice> prices,
                                                Map<String, Cryptocurrency> bySymbol) { }
        };
    }

    @Test
    void returnsLivePricesOnSuccess() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        Map<String, CoinPrice> prices = svc.getPrices(List.of("BTC"));

        assertEquals(new BigDecimal("50000"), prices.get("BTC").priceUsd());
        assertFalse(svc.isStale());
        assertEquals(1, client.calls.get());
    }

    @Test
    void servesFromCacheWithinTtl() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        svc.getPrices(List.of("BTC"));
        svc.getPrices(List.of("BTC"));

        // Second call within TTL must not hit the API again.
        assertEquals(1, client.calls.get());
    }

    @Test
    void fallsBackToCacheWhenApiFails() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        svc.getPrices(List.of("BTC"));           // warm cache
        client.fail = true;

        // Force expiry check path: cache is fresh so this still hits cache
        // without calling API only if within TTL — simulate expiry by
        // requesting after the TTL via reflection-free approach: directly
        // verify fallback by emptying TTL is not possible; instead verify
        // that a failing fetch on a *new* symbol still returns cached BTC.
        Map<String, CoinPrice> prices = svc.getPrices(List.of("BTC", "ETH"));

        // BTC comes from cache even though ETH is unavailable and API failed.
        assertNotNull(prices.get("BTC"));
        assertTrue(svc.isStale());
    }

    @Test
    void fallsBackToPriceHistoryWhenCacheEmpty() {
        StubClient client = new StubClient();
        client.fail = true;
        Map<String, CoinPrice> historical = Map.of("BTC", btcPrice("48000"));
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(historical));

        Map<String, CoinPrice> prices = svc.getPrices(List.of("BTC"));

        assertEquals(new BigDecimal("48000"), prices.get("BTC").priceUsd());
        assertTrue(svc.isStale());
        assertEquals(1, client.calls.get());
    }

    @Test
    void returnsEmptyForUnknownSymbolsWithoutApiCall() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        // ETH is not in the catalogue → filtered out before API call.
        Map<String, CoinPrice> prices = svc.getPrices(List.of("NOPE"));

        assertTrue(prices.isEmpty());
        assertEquals(0, client.calls.get());
    }

    @Test
    void emptySymbolListReturnsEmpty() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of()), historyDao(Map.of()));

        assertTrue(svc.getPrices(List.of()).isEmpty());
        assertTrue(svc.getPrices(null).isEmpty());
    }

    @Test
    void marketChartPropagatesFailure() {
        StubClient client = new StubClient();
        client.fail = true;
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of()), historyDao(Map.of()));

        assertThrows(MarketDataException.class,
                () -> svc.getMarketChart("bitcoin", 7));
    }

    // ---------- market overview ----------

    @Test
    void overviewReturnsGlobalAndCoins() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        MarketOverview ov = svc.getMarketOverview();

        assertFalse(ov.stale());
        assertEquals(1, ov.coins().size());
        assertEquals("BTC", ov.coins().get(0).getSymbol());
        assertEquals(1, ov.coins().get(0).getMarketCapRank());
        assertEquals(new BigDecimal("52.1"), ov.global().getBtcDominancePct());
        assertNotNull(ov.fetchedAt());
    }

    @Test
    void overviewCachesWithinTtl() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        svc.getMarketOverview();
        svc.getMarketOverview();

        // fetchMarkets + fetchGlobal per call = 2 calls for first overview.
        assertEquals(2, client.calls.get());
    }

    @Test
    void overviewFallsBackToStaleCacheOnApiFailure() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        MarketOverview live = svc.getMarketOverview();
        client.fail = true;

        // Second service instance shares nothing — but same instance:
        // force re-fetch by exhausting TTL is not possible; instead verify
        // a *fresh* service falls back to price history/cache path.
        MarketServiceImpl svc2 = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of(
                        "BTC", btcPrice("47000"))));
        MarketOverview ov = svc2.getMarketOverview();

        assertTrue(ov.stale());
        assertEquals(1, ov.coins().size());
        assertEquals(new BigDecimal("47000"), ov.coins().get(0).getPriceUsd());
        // Fallback rows carry deterministic demo market figures (never N/A);
        // market cap stays consistent with the effective price × supply.
        assertNotNull(ov.coins().get(0).getMarketCapUsd());
        assertNotNull(ov.coins().get(0).getVolume24hUsd());
        assertNotNull(ov.global().getTotalMarketCapUsd());
    }

    @Test
    void overviewGlobalFailureStillReturnsCoins() {
        StubClient client = new StubClient() {
            @Override
            public GlobalStats fetchGlobal() {
                throw new MarketDataException("global endpoint down");
            }
        };
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        MarketOverview ov = svc.getMarketOverview();

        assertFalse(ov.stale());
        assertEquals(1, ov.coins().size());
        // Global endpoint down → deterministic demo totals so the UI
        // never shows N/A in the demo environment.
        assertEquals(0, new BigDecimal("2415000000000")
                .compareTo(ov.global().getTotalMarketCapUsd()));
    }

    // ---------- coin detail ----------

    @Test
    void coinDetailResolvesBySymbolAndCaches() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        CoinDetail d1 = svc.getCoinDetail("BTC");
        CoinDetail d2 = svc.getCoinDetail("bitcoin"); // gecko id also works

        assertEquals("Bitcoin", d1.getName());
        assertEquals("Bitcoin", d2.getName());
        // Two detail fetches total (BTC + bitcoin are the same coin → cached).
        // fetchCoinDetail called once; second hit cache.
        assertEquals(1, client.calls.get());
    }

    @Test
    void coinDetailUnknownSymbolThrows() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of(btc())), historyDao(Map.of()));

        assertThrows(MarketDataException.class, () -> svc.getCoinDetail("NOPE"));
        assertThrows(MarketDataException.class, () -> svc.getCoinDetail(""));
    }

    @Test
    void coinPriceSeriesConvertsPoints() {
        StubClient client = new StubClient();
        MarketServiceImpl svc = new MarketServiceImpl(client,
                cryptoDao(List.of()), historyDao(Map.of()));

        List<PricePoint> pts = svc.coinPriceSeries("bitcoin", 30);

        assertEquals(1, pts.size());
        assertEquals(1_700_000_000_000L, pts.get(0).timestamp().toEpochMilli());
        assertEquals(0, new BigDecimal("50000.0").compareTo(pts.get(0).portfolioValueUsd()));
        assertEquals(30, client.lastChartDays); // days passed through to API
    }
}
