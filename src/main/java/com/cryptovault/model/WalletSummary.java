package com.cryptovault.model;

import java.math.BigDecimal;

/** Wallet card data for the overview page. */
public class WalletSummary {

    private Wallet wallet;
    private int assetCount;
    private BigDecimal totalValueUsd;
    private boolean pricesAvailable;
    private int unpricedCount;

    public Wallet getWallet() { return wallet; }
    public void setWallet(Wallet v) { this.wallet = v; }

    public int getAssetCount() { return assetCount; }
    public void setAssetCount(int v) { this.assetCount = v; }

    public BigDecimal getTotalValueUsd() { return totalValueUsd; }
    public void setTotalValueUsd(BigDecimal v) { this.totalValueUsd = v; }

    public boolean isPricesAvailable() { return pricesAvailable; }
    public void setPricesAvailable(boolean v) { this.pricesAvailable = v; }

    public int getUnpricedCount() { return unpricedCount; }
    public void setUnpricedCount(int v) { this.unpricedCount = v; }
}
