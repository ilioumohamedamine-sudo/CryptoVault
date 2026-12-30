package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Aggregated holding of one cryptocurrency across all of a user's wallets. */
public class AssetHolding {

    private long cryptoId;
    private String symbol;
    private String name;
    private String geckoId;
    private String logoUrl;
    private BigDecimal quantity;
    private BigDecimal avgBuyPrice;
    private BigDecimal totalInvested;

    // Enriched at service layer (null = price unavailable, NOT zero)
    private BigDecimal currentPrice;
    private BigDecimal currentValue;
    private BigDecimal unrealizedPl;
    private BigDecimal unrealizedPlPct;
    private BigDecimal change24hPct;
    private boolean priceAvailable;

    public long getCryptoId() { return cryptoId; }
    public void setCryptoId(long cryptoId) { this.cryptoId = cryptoId; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String symbol) { this.symbol = symbol; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getGeckoId() { return geckoId; }
    public void setGeckoId(String geckoId) { this.geckoId = geckoId; }

    public String getLogoUrl() { return logoUrl; }
    public void setLogoUrl(String logoUrl) { this.logoUrl = logoUrl; }

    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }

    public BigDecimal getAvgBuyPrice() { return avgBuyPrice; }
    public void setAvgBuyPrice(BigDecimal avgBuyPrice) { this.avgBuyPrice = avgBuyPrice; }

    public BigDecimal getTotalInvested() { return totalInvested; }
    public void setTotalInvested(BigDecimal totalInvested) { this.totalInvested = totalInvested; }

    public BigDecimal getCurrentPrice() { return currentPrice; }
    public void setCurrentPrice(BigDecimal currentPrice) { this.currentPrice = currentPrice; }

    public BigDecimal getCurrentValue() { return currentValue; }
    public void setCurrentValue(BigDecimal currentValue) { this.currentValue = currentValue; }

    public BigDecimal getUnrealizedPl() { return unrealizedPl; }
    public void setUnrealizedPl(BigDecimal unrealizedPl) { this.unrealizedPl = unrealizedPl; }

    public BigDecimal getUnrealizedPlPct() { return unrealizedPlPct; }
    public void setUnrealizedPlPct(BigDecimal unrealizedPlPct) { this.unrealizedPlPct = unrealizedPlPct; }

    public BigDecimal getChange24hPct() { return change24hPct; }
    public void setChange24hPct(BigDecimal change24hPct) { this.change24hPct = change24hPct; }

    public boolean isPriceAvailable() { return priceAvailable; }
    public void setPriceAvailable(boolean priceAvailable) { this.priceAvailable = priceAvailable; }
}
