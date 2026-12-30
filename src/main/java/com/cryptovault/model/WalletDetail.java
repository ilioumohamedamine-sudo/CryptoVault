package com.cryptovault.model;

import java.math.BigDecimal;
import java.util.List;

/** Full wallet detail: wallet + priced holdings + recent wallet transactions. */
public class WalletDetail {

    private Wallet wallet;
    private List<AssetHolding> holdings;
    private BigDecimal totalValueUsd;
    private BigDecimal totalInvestedUsd;
    private BigDecimal unrealizedPlUsd;
    private boolean pricesAvailable;
    private List<Transaction> transactions;

    public Wallet getWallet() { return wallet; }
    public void setWallet(Wallet v) { this.wallet = v; }

    public List<AssetHolding> getHoldings() { return holdings; }
    public void setHoldings(List<AssetHolding> v) { this.holdings = v; }

    public BigDecimal getTotalValueUsd() { return totalValueUsd; }
    public void setTotalValueUsd(BigDecimal v) { this.totalValueUsd = v; }

    public BigDecimal getTotalInvestedUsd() { return totalInvestedUsd; }
    public void setTotalInvestedUsd(BigDecimal v) { this.totalInvestedUsd = v; }

    public BigDecimal getUnrealizedPlUsd() { return unrealizedPlUsd; }
    public void setUnrealizedPlUsd(BigDecimal v) { this.unrealizedPlUsd = v; }

    public boolean isPricesAvailable() { return pricesAvailable; }
    public void setPricesAvailable(boolean v) { this.pricesAvailable = v; }

    public List<Transaction> getTransactions() { return transactions; }
    public void setTransactions(List<Transaction> v) { this.transactions = v; }
}
