package com.cryptovault.service;

import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Pure unit tests for portfolio math — no database required. */
class PortfolioCalculatorTest {

    private static AssetHolding holding(String symbol, String qty, String invested) {
        AssetHolding h = new AssetHolding();
        h.setSymbol(symbol);
        h.setQuantity(new BigDecimal(qty));
        h.setTotalInvested(new BigDecimal(invested));
        return h;
    }

    private static CoinPrice price(String symbol, String usd) {
        return new CoinPrice(symbol, symbol.toLowerCase(), new BigDecimal(usd),
                BigDecimal.ZERO, null, Instant.now());
    }

    // ---------- valueOf / profitOf / pctOf ----------

    @Test
    void valueOfMultipliesQuantityByPrice() {
        assertEquals(new BigDecimal("25000.06"),
                PortfolioCalculator.valueOf(new BigDecimal("0.5"), new BigDecimal("50000.123")));
    }

    @Test
    void valueOfHandlesNulls() {
        assertNull(PortfolioCalculator.valueOf(null, BigDecimal.ONE));
        assertNull(PortfolioCalculator.valueOf(BigDecimal.ONE, null));
    }

    @Test
    void profitOfSubtractsInvested() {
        assertEquals(new BigDecimal("100.00"),
                PortfolioCalculator.profitOf(new BigDecimal("600.00"), new BigDecimal("500.00")));
    }

    @Test
    void pctOfReturnsZeroWhenInvestedIsZero() {
        assertEquals(BigDecimal.ZERO.setScale(2),
                PortfolioCalculator.pctOf(new BigDecimal("100.00"), BigDecimal.ZERO));
        assertEquals(BigDecimal.ZERO.setScale(2),
                PortfolioCalculator.pctOf(null, BigDecimal.TEN));
    }

    @Test
    void pctOfComputesPercentage() {
        // +100 on 500 invested = +20.00%
        assertEquals(new BigDecimal("20.00"),
                PortfolioCalculator.pctOf(new BigDecimal("100.00"), new BigDecimal("500.00")));
    }

    // ---------- enrichWithPrices ----------

    @Test
    void enrichSetsValuesWhenPriceAvailable() {
        AssetHolding h = holding("BTC", "0.5", "20000.00");
        List<AssetHolding> list = new ArrayList<>(List.of(h));

        PortfolioCalculator.enrichWithPrices(list, Map.of("BTC", price("BTC", "50000.00")));

        assertTrue(h.isPriceAvailable());
        assertEquals(new BigDecimal("25000.00"), h.getCurrentValue());
        assertEquals(new BigDecimal("5000.00"), h.getUnrealizedPl());
        assertEquals(new BigDecimal("25.00"), h.getUnrealizedPlPct());
    }

    @Test
    void enrichMarksMissingPriceUnavailableNotZero() {
        AssetHolding h = holding("DOGE", "1000", "500.00");
        List<AssetHolding> list = new ArrayList<>(List.of(h));

        PortfolioCalculator.enrichWithPrices(list, Map.of()); // no price

        assertFalse(h.isPriceAvailable());
        assertNull(h.getCurrentPrice());
        // Unified rule: unpriced holdings are carried at cost basis.
        assertEquals(new BigDecimal("500.00"), h.getCurrentValue());
        assertEquals(BigDecimal.ZERO.setScale(2), h.getUnrealizedPl());
        // Invested capital is still counted even without a market price.
        assertEquals(new BigDecimal("500.00"), h.getTotalInvested());
    }

    @Test
    void enrichTreatsNegativePriceAsUnavailable() {
        AssetHolding h = holding("BTC", "1", "100.00");
        List<AssetHolding> list = new ArrayList<>(List.of(h));
        Map<String, CoinPrice> prices = Map.of("BTC", price("BTC", "-5"));

        PortfolioCalculator.enrichWithPrices(list, prices);

        assertFalse(h.isPriceAvailable());
    }

    // ---------- sums ----------

    @Test
    void sumsOnEmptyListAreZero() {
        List<AssetHolding> empty = List.of();
        assertEquals(BigDecimal.ZERO.setScale(2), PortfolioCalculator.sumValue(empty));
        assertEquals(BigDecimal.ZERO.setScale(2), PortfolioCalculator.sumInvested(empty));
    }

    @Test
    void sumValueCountsOnlyPricedHoldings() {
        AssetHolding priced = holding("BTC", "1", "100.00");
        priced.setCurrentValue(new BigDecimal("200.00"));
        AssetHolding unpriced = holding("DOGE", "10", "50.00");
        unpriced.setCurrentValue(BigDecimal.ZERO.setScale(2));

        assertEquals(new BigDecimal("200.00"),
                PortfolioCalculator.sumValue(List.of(priced, unpriced)));
        assertEquals(new BigDecimal("150.00"),
                PortfolioCalculator.sumInvested(List.of(priced, unpriced)));
    }
}
