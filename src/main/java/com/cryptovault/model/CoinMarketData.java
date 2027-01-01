package com.cryptovault.model;

import java.math.BigDecimal;

/**
 * Rich market quote for one coin from CoinGecko /coins/markets.
 * Nullable fields mean "not provided by the API" — never treated as zero.
 */
public class CoinMarketData {

    private String geckoId;
    private String symbol;
    private String name;
    private String imageUrl;
    private BigDecimal priceUsd;
    private BigDecimal change1hPct;
    private BigDecimal change24hPct;
    private BigDecimal change7dPct;
    private BigDecimal volume24hUsd;
    private BigDecimal marketCapUsd;
    private BigDecimal circulatingSupply;
    private Integer marketCapRank;
    private Long cryptoId; // local DB id, resolved by MarketService
    private boolean watchlisted;

    public String getGeckoId() { return geckoId; }
    public void setGeckoId(String v) { this.geckoId = v; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String v) { this.symbol = v; }

    public String getName() { return name; }
    public void setName(String v) { this.name = v; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String v) { this.imageUrl = v; }

    public BigDecimal getPriceUsd() { return priceUsd; }
    public void setPriceUsd(BigDecimal v) { this.priceUsd = v; }

    public BigDecimal getChange1hPct() { return change1hPct; }
    public void setChange1hPct(BigDecimal v) { this.change1hPct = v; }

    public BigDecimal getChange24hPct() { return change24hPct; }
    public void setChange24hPct(BigDecimal v) { this.change24hPct = v; }

    public BigDecimal getChange7dPct() { return change7dPct; }
    public void setChange7dPct(BigDecimal v) { this.change7dPct = v; }

    public BigDecimal getVolume24hUsd() { return volume24hUsd; }
    public void setVolume24hUsd(BigDecimal v) { this.volume24hUsd = v; }

    public BigDecimal getMarketCapUsd() { return marketCapUsd; }
    public void setMarketCapUsd(BigDecimal v) { this.marketCapUsd = v; }

    public BigDecimal getCirculatingSupply() { return circulatingSupply; }
    public void setCirculatingSupply(BigDecimal v) { this.circulatingSupply = v; }

    public Integer getMarketCapRank() { return marketCapRank; }
    public void setMarketCapRank(Integer v) { this.marketCapRank = v; }

    public Long getCryptoId() { return cryptoId; }
    public void setCryptoId(Long v) { this.cryptoId = v; }

    public boolean isWatchlisted() { return watchlisted; }
    public void setWatchlisted(boolean v) { this.watchlisted = v; }
}
