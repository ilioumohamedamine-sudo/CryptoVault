package com.cryptovault.model;

import java.math.BigDecimal;
import java.util.List;

/** Dashboard portfolio snapshot for the authenticated user. */
public class PortfolioSummary {

    private BigDecimal totalValueUsd = BigDecimal.ZERO;
    private BigDecimal totalInvestedUsd = BigDecimal.ZERO;
    private BigDecimal unrealizedPlUsd = BigDecimal.ZERO;
    private BigDecimal unrealizedPlPct = BigDecimal.ZERO;
    private int cryptoCount;
    private int walletCount;
    private boolean marketDataAvailable;
    private List<AssetHolding> holdings = List.of();

    public BigDecimal getTotalValueUsd() { return totalValueUsd; }
    public void setTotalValueUsd(BigDecimal v) { this.totalValueUsd = v; }

    public BigDecimal getTotalInvestedUsd() { return totalInvestedUsd; }
    public void setTotalInvestedUsd(BigDecimal v) { this.totalInvestedUsd = v; }

    public BigDecimal getUnrealizedPlUsd() { return unrealizedPlUsd; }
    public void setUnrealizedPlUsd(BigDecimal v) { this.unrealizedPlUsd = v; }

    public BigDecimal getUnrealizedPlPct() { return unrealizedPlPct; }
    public void setUnrealizedPlPct(BigDecimal v) { this.unrealizedPlPct = v; }

    public int getCryptoCount() { return cryptoCount; }
    public void setCryptoCount(int cryptoCount) { this.cryptoCount = cryptoCount; }

    public int getWalletCount() { return walletCount; }
    public void setWalletCount(int walletCount) { this.walletCount = walletCount; }

    public boolean isMarketDataAvailable() { return marketDataAvailable; }
    public void setMarketDataAvailable(boolean v) { this.marketDataAvailable = v; }

    public List<AssetHolding> getHoldings() { return holdings; }
    public void setHoldings(List<AssetHolding> holdings) { this.holdings = holdings; }
}
