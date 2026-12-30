package com.cryptovault.model;

import java.math.BigDecimal;

/**
 * Raw per-wallet asset row for analytics aggregation — one row per
 * (wallet, crypto) pair with quantity > 0, joined to wallet + crypto names.
 */
public class AnalyticsHoldingRow {

    private long walletId;
    private String walletName;
    private long cryptoId;
    private String symbol;
    private String name;
    private BigDecimal quantity;
    private BigDecimal avgBuyPrice;
    private BigDecimal totalInvested;

    public long getWalletId() { return walletId; }
    public void setWalletId(long v) { walletId = v; }

    public String getWalletName() { return walletName; }
    public void setWalletName(String v) { walletName = v; }

    public long getCryptoId() { return cryptoId; }
    public void setCryptoId(long v) { cryptoId = v; }

    public String getSymbol() { return symbol; }
    public void setSymbol(String v) { symbol = v; }

    public String getName() { return name; }
    public void setName(String v) { name = v; }

    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal v) { quantity = v; }

    public BigDecimal getAvgBuyPrice() { return avgBuyPrice; }
    public void setAvgBuyPrice(BigDecimal v) { avgBuyPrice = v; }

    public BigDecimal getTotalInvested() { return totalInvested; }
    public void setTotalInvested(BigDecimal v) { totalInvested = v; }
}
