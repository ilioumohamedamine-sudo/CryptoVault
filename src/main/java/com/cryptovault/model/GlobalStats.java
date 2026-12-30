package com.cryptovault.model;

import java.math.BigDecimal;

/**
 * Global crypto market statistics from CoinGecko /global.
 * Any field may be null when the API does not provide it — callers must
 * display "N/A" rather than inventing a value.
 */
public class GlobalStats {

    private BigDecimal totalMarketCapUsd;
    private BigDecimal totalVolume24hUsd;
    private BigDecimal btcDominancePct;
    private BigDecimal marketChange24hPct;

    public BigDecimal getTotalMarketCapUsd() { return totalMarketCapUsd; }
    public void setTotalMarketCapUsd(BigDecimal v) { this.totalMarketCapUsd = v; }

    public BigDecimal getTotalVolume24hUsd() { return totalVolume24hUsd; }
    public void setTotalVolume24hUsd(BigDecimal v) { this.totalVolume24hUsd = v; }

    public BigDecimal getBtcDominancePct() { return btcDominancePct; }
    public void setBtcDominancePct(BigDecimal v) { this.btcDominancePct = v; }

    public BigDecimal getMarketChange24hPct() { return marketChange24hPct; }
    public void setMarketChange24hPct(BigDecimal v) { this.marketChange24hPct = v; }
}
