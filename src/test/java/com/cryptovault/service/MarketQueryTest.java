package com.cryptovault.service;

import com.cryptovault.model.CoinMarketData;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pure unit tests for market filtering, searching and sorting. */
class MarketQueryTest {

    private static CoinMarketData coin(String symbol, String name, String price,
                                       String change, String volume, String mcap, Integer rank) {
        CoinMarketData m = new CoinMarketData();
        m.setSymbol(symbol);
        m.setName(name);
        m.setGeckoId(symbol.toLowerCase());
        m.setPriceUsd(price != null ? new BigDecimal(price) : null);
        m.setChange24hPct(change != null ? new BigDecimal(change) : null);
        m.setVolume24hUsd(volume != null ? new BigDecimal(volume) : null);
        m.setMarketCapUsd(mcap != null ? new BigDecimal(mcap) : null);
        m.setMarketCapRank(rank);
        return m;
    }

    private static final List<CoinMarketData> COINS = List.of(
            coin("BTC", "Bitcoin", "60000", "2.5", "30000000000", "1200000000000", 1),
            coin("ETH", "Ethereum", "3000", "-1.2", "15000000000", "360000000000", 2),
            coin("SOL", "Solana", "150", "5.0", "3000000000", "70000000000", 5),
            coin("USDT", "Tether", "1.00", "0.01", "50000000000", "110000000000", 3),
            coin("DOGE", "Dogecoin", "0.15", null, "2000000000", "22000000000", 8));

    // ---------- filters ----------

    @Test
    void filterAllReturnsEverything() {
        assertEquals(5, MarketQuery.applyFilter(COINS, MarketQuery.Filter.ALL).size());
        assertEquals(5, MarketQuery.applyFilter(COINS, null).size());
    }

    @Test
    void filterGainersKeepsPositiveChangeOnly() {
        List<CoinMarketData> out = MarketQuery.applyFilter(COINS, MarketQuery.Filter.GAINERS);
        assertEquals(3, out.size()); // BTC, SOL and USDT (+0.01%)
        assertTrue(out.stream().allMatch(c -> c.getChange24hPct().signum() > 0));
    }

    @Test
    void filterLosersKeepsNegativeChangeOnly() {
        List<CoinMarketData> out = MarketQuery.applyFilter(COINS, MarketQuery.Filter.LOSERS);
        assertEquals(1, out.size());
        assertEquals("ETH", out.get(0).getSymbol());
    }

    @Test
    void filterStablecoins() {
        List<CoinMarketData> out = MarketQuery.applyFilter(COINS, MarketQuery.Filter.STABLECOINS);
        assertEquals(1, out.size());
        assertEquals("USDT", out.get(0).getSymbol());
        assertTrue(MarketQuery.isStablecoin("usdc"));
        assertFalse(MarketQuery.isStablecoin("BTC"));
        assertFalse(MarketQuery.isStablecoin(null));
    }

    // ---------- search ----------

    @Test
    void searchBySymbolCaseInsensitive() {
        List<CoinMarketData> out = MarketQuery.search(COINS, "btc");
        assertEquals(1, out.size());
        assertEquals("BTC", out.get(0).getSymbol());
    }

    @Test
    void searchByName() {
        List<CoinMarketData> out = MarketQuery.search(COINS, "doge");
        assertEquals(1, out.size());
        assertEquals("Dogecoin", out.get(0).getName());
    }

    @Test
    void searchBlankReturnsAll() {
        assertEquals(5, MarketQuery.search(COINS, "  ").size());
        assertEquals(5, MarketQuery.search(COINS, null).size());
    }

    @Test
    void searchNoMatchReturnsEmpty() {
        assertTrue(MarketQuery.search(COINS, "zzz").isEmpty());
    }

    // ---------- sort ----------

    @Test
    void sortByPriceDescending() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.PRICE, true);
        assertEquals("BTC", out.get(0).getSymbol());
        assertEquals("DOGE", out.get(4).getSymbol());
    }

    @Test
    void sortByMarketCapAscending() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.MARKET_CAP, false);
        assertEquals("DOGE", out.get(0).getSymbol()); // smallest cap first
    }

    @Test
    void sortByChangeDescending() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.CHANGE_24H, true);
        assertEquals("SOL", out.get(0).getSymbol());  // +5.0 first
        // DOGE has null change → must be last, not first.
        assertEquals("DOGE", out.get(out.size() - 1).getSymbol());
    }

    @Test
    void sortByVolume() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.VOLUME_24H, true);
        assertEquals("USDT", out.get(0).getSymbol()); // 50B volume
    }

    @Test
    void sortByNameIsCaseInsensitive() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.NAME, false);
        assertEquals("Bitcoin", out.get(0).getName());
        assertEquals("Dogecoin", out.get(1).getName());
    }

    @Test
    void sortByRank() {
        List<CoinMarketData> out = MarketQuery.sort(COINS, MarketQuery.SortKey.RANK, false);
        assertEquals(1, out.get(0).getMarketCapRank());
    }

    @Test
    void sortNullsLastInBothDirections() {
        CoinMarketData noPrice = coin("XXX", "NoPrice", null, "1", "1", "1", null);
        List<CoinMarketData> with = new java.util.ArrayList<>(COINS);
        with.add(noPrice);

        List<CoinMarketData> desc = MarketQuery.sort(with, MarketQuery.SortKey.PRICE, true);
        assertEquals("XXX", desc.get(desc.size() - 1).getSymbol());

        List<CoinMarketData> asc = MarketQuery.sort(with, MarketQuery.SortKey.PRICE, false);
        assertEquals("XXX", asc.get(asc.size() - 1).getSymbol());
    }

    @Test
    void emptyAndNullInputsAreSafe() {
        assertTrue(MarketQuery.sort(List.of(), MarketQuery.SortKey.PRICE, true).isEmpty());
        assertTrue(MarketQuery.sort(null, MarketQuery.SortKey.PRICE, true).isEmpty());
        assertTrue(MarketQuery.applyFilter(null, MarketQuery.Filter.ALL).isEmpty());
        assertTrue(MarketQuery.search(null, "x").isEmpty());
    }
}
