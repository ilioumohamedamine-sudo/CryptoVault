package com.cryptovault.service;

import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * Pure portfolio math on {@link BigDecimal}. No I/O — fully unit-testable.
 *
 * Formulas:
 *   currentValue   = quantity × currentPrice          (only when price known)
 *   unrealizedPL   = currentValue − totalInvested
 *   unrealizedPL%  = unrealizedPL / totalInvested × 100 (0 when invested = 0)
 *   totalValue     = Σ currentValue over priced holdings
 *   totalInvested  = Σ totalInvested over ALL holdings (priced or not)
 */
public final class PortfolioCalculator {

    private PortfolioCalculator() {
    }

    public static final int MONEY_SCALE = 2;
    public static final int QTY_SCALE = 8;

    /** quantity × price, rounded to cents for display/storage. */
    public static BigDecimal valueOf(BigDecimal quantity, BigDecimal price) {
        if (quantity == null || price == null) return null;
        return quantity.multiply(price).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal profitOf(BigDecimal currentValue, BigDecimal invested) {
        if (currentValue == null || invested == null) return null;
        return currentValue.subtract(invested).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** Percent change; ZERO when invested is zero (avoid div-by-zero). */
    public static BigDecimal pctOf(BigDecimal pl, BigDecimal invested) {
        if (pl == null || invested == null || invested.signum() == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return pl.multiply(BigDecimal.valueOf(100))
                .divide(invested, 4, RoundingMode.HALF_UP)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Enrich holdings with market prices. Unified valuation rule: a holding
     * whose price is missing is carried at cost basis (totalInvested) so
     * every screen reports the same portfolio total; its unrealized P/L is
     * ZERO by construction (value == invested) and priceAvailable stays
     * false so the UI can label it "at cost".
     */
    public static void enrichWithPrices(List<AssetHolding> holdings,
                                        Map<String, CoinPrice> prices) {
        for (AssetHolding h : holdings) {
            CoinPrice p = prices.get(h.getSymbol().toUpperCase());
            if (p == null || p.priceUsd() == null || p.priceUsd().signum() < 0) {
                h.setPriceAvailable(false);
                h.setCurrentPrice(null);
                BigDecimal cost = h.getTotalInvested() != null
                        ? h.getTotalInvested() : BigDecimal.ZERO;
                h.setCurrentValue(cost.setScale(MONEY_SCALE, RoundingMode.HALF_UP));
                h.setUnrealizedPl(BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP));
                h.setUnrealizedPlPct(null);
                continue;
            }
            h.setPriceAvailable(true);
            h.setCurrentPrice(p.priceUsd());
            h.setCurrentValue(valueOf(h.getQuantity(), p.priceUsd()));
            h.setUnrealizedPl(profitOf(h.getCurrentValue(), h.getTotalInvested()));
            h.setUnrealizedPlPct(pctOf(h.getUnrealizedPl(), h.getTotalInvested()));
            h.setChange24hPct(p.change24hPct());
        }
    }

    public static BigDecimal sumValue(List<AssetHolding> holdings) {
        return holdings.stream()
                .map(AssetHolding::getCurrentValue)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal sumInvested(List<AssetHolding> holdings) {
        return holdings.stream()
                .map(AssetHolding::getTotalInvested)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
