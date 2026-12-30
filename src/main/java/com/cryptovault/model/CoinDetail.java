package com.cryptovault.model;

import java.math.BigDecimal;

/** Detailed asset profile for the asset explorer page. */
public class CoinDetail extends CoinMarketData {

    private String description;
    private String websiteUrl;
    private BigDecimal circulatingSupply;
    private BigDecimal totalSupply;
    private BigDecimal athUsd;
    private BigDecimal athChangePct;
    private String genesisDate;

    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }

    public String getWebsiteUrl() { return websiteUrl; }
    public void setWebsiteUrl(String v) { this.websiteUrl = v; }

    public BigDecimal getCirculatingSupply() { return circulatingSupply; }
    public void setCirculatingSupply(BigDecimal v) { this.circulatingSupply = v; }

    public BigDecimal getTotalSupply() { return totalSupply; }
    public void setTotalSupply(BigDecimal v) { this.totalSupply = v; }

    public BigDecimal getAthUsd() { return athUsd; }
    public void setAthUsd(BigDecimal v) { this.athUsd = v; }

    public BigDecimal getAthChangePct() { return athChangePct; }
    public void setAthChangePct(BigDecimal v) { this.athChangePct = v; }

    public String getGenesisDate() { return genesisDate; }
    public void setGenesisDate(String v) { this.genesisDate = v; }
}
