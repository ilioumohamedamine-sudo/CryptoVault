package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Full analytics payload for the Portfolio Intelligence page.
 * All values are real user data; unavailable metrics are null (UI → N/A).
 */
public class PortfolioAnalytics {

    // ---- headline KPIs ----
    private BigDecimal portfolioValueUsd;
    private BigDecimal totalInvestedUsd;
    private BigDecimal realizedPlUsd;
    private BigDecimal unrealizedPlUsd;
    private BigDecimal totalPlUsd;
    private BigDecimal returnPct;          // total P/L ÷ cost basis × 100 (NOT original-capital ROI)
    private BigDecimal totalFeesUsd;
    private AssetHolding bestAsset;        // by unrealized P/L %
    private AssetHolding worstAsset;

    // ---- allocation ----
    private List<AllocationSlice> byCrypto;
    private List<AllocationSlice> byWallet;
    private List<AllocationSlice> byCategory;
    private BigDecimal unpricedValueUsd;   // value excluded from % denominators
    private boolean pricesAvailable;
    private int pricedAssetCount;          // distinct symbols with a live price
    private int unpricedAssetCount;        // distinct symbols missing a price

    // ---- risk ----
    private BigDecimal concentrationPct;   // largest single asset share
    private BigDecimal stablecoinPct;      // stablecoin share of priced value
    private BigDecimal cashPct;            // USD share of priced value
    private BigDecimal diversificationScore; // 0-100, null when <2 assets
    private BigDecimal avgVolatilityPct;   // null when insufficient history
    private int volatilityAssetCount;

    // ---- benchmark ----
    private List<PricePoint> portfolioSeries;  // snapshot-based
    private List<PricePoint> btcSeries;        // aligned window
    private BigDecimal portfolioReturnPct;
    private BigDecimal btcReturnPct;
    private BigDecimal benchmarkDiffPct;
    private boolean benchmarkAvailable;
    private LocalDateTime benchmarkFrom;
    private LocalDateTime benchmarkTo;

    // ---- snapshots meta ----
    private int snapshotCount;
    private LocalDateTime firstSnapshotAt;
    private LocalDateTime lastSnapshotAt;

    public BigDecimal getPortfolioValueUsd() { return portfolioValueUsd; }
    public void setPortfolioValueUsd(BigDecimal v) { this.portfolioValueUsd = v; }

    public BigDecimal getTotalInvestedUsd() { return totalInvestedUsd; }
    public void setTotalInvestedUsd(BigDecimal v) { this.totalInvestedUsd = v; }

    public BigDecimal getRealizedPlUsd() { return realizedPlUsd; }
    public void setRealizedPlUsd(BigDecimal v) { this.realizedPlUsd = v; }

    public BigDecimal getUnrealizedPlUsd() { return unrealizedPlUsd; }
    public void setUnrealizedPlUsd(BigDecimal v) { this.unrealizedPlUsd = v; }

    public BigDecimal getTotalPlUsd() { return totalPlUsd; }
    public void setTotalPlUsd(BigDecimal v) { this.totalPlUsd = v; }

    public BigDecimal getReturnPct() { return returnPct; }
    public void setReturnPct(BigDecimal v) { this.returnPct = v; }

    public BigDecimal getTotalFeesUsd() { return totalFeesUsd; }
    public void setTotalFeesUsd(BigDecimal v) { this.totalFeesUsd = v; }

    public AssetHolding getBestAsset() { return bestAsset; }
    public void setBestAsset(AssetHolding v) { bestAsset = v; }

    public AssetHolding getWorstAsset() { return worstAsset; }
    public void setWorstAsset(AssetHolding v) { worstAsset = v; }

    public List<AllocationSlice> getByCrypto() { return byCrypto; }
    public void setByCrypto(List<AllocationSlice> v) { byCrypto = v; }

    public List<AllocationSlice> getByWallet() { return byWallet; }
    public void setByWallet(List<AllocationSlice> v) { byWallet = v; }

    public List<AllocationSlice> getByCategory() { return byCategory; }
    public void setByCategory(List<AllocationSlice> v) { byCategory = v; }

    public BigDecimal getUnpricedValueUsd() { return unpricedValueUsd; }
    public void setUnpricedValueUsd(BigDecimal v) { this.unpricedValueUsd = v; }

    public boolean isPricesAvailable() { return pricesAvailable; }
    public void setPricesAvailable(boolean v) { pricesAvailable = v; }

    public int getPricedAssetCount() { return pricedAssetCount; }
    public void setPricedAssetCount(int v) { pricedAssetCount = v; }

    public int getUnpricedAssetCount() { return unpricedAssetCount; }
    public void setUnpricedAssetCount(int v) { unpricedAssetCount = v; }

    public BigDecimal getConcentrationPct() { return concentrationPct; }
    public void setConcentrationPct(BigDecimal v) { concentrationPct = v; }

    public BigDecimal getStablecoinPct() { return stablecoinPct; }
    public void setStablecoinPct(BigDecimal v) { stablecoinPct = v; }

    public BigDecimal getCashPct() { return cashPct; }
    public void setCashPct(BigDecimal v) { cashPct = v; }

    public BigDecimal getDiversificationScore() { return diversificationScore; }
    public void setDiversificationScore(BigDecimal v) { diversificationScore = v; }

    public BigDecimal getAvgVolatilityPct() { return avgVolatilityPct; }
    public void setAvgVolatilityPct(BigDecimal v) { avgVolatilityPct = v; }

    public int getVolatilityAssetCount() { return volatilityAssetCount; }
    public void setVolatilityAssetCount(int v) { volatilityAssetCount = v; }

    public List<PricePoint> getPortfolioSeries() { return portfolioSeries; }
    public void setPortfolioSeries(List<PricePoint> v) { portfolioSeries = v; }

    public List<PricePoint> getBtcSeries() { return btcSeries; }
    public void setBtcSeries(List<PricePoint> v) { btcSeries = v; }

    public BigDecimal getPortfolioReturnPct() { return portfolioReturnPct; }
    public void setPortfolioReturnPct(BigDecimal v) { portfolioReturnPct = v; }

    public BigDecimal getBtcReturnPct() { return btcReturnPct; }
    public void setBtcReturnPct(BigDecimal v) { btcReturnPct = v; }

    public BigDecimal getBenchmarkDiffPct() { return benchmarkDiffPct; }
    public void setBenchmarkDiffPct(BigDecimal v) { benchmarkDiffPct = v; }

    public boolean isBenchmarkAvailable() { return benchmarkAvailable; }
    public void setBenchmarkAvailable(boolean v) { benchmarkAvailable = v; }

    public LocalDateTime getBenchmarkFrom() { return benchmarkFrom; }
    public void setBenchmarkFrom(LocalDateTime v) { benchmarkFrom = v; }

    public LocalDateTime getBenchmarkTo() { return benchmarkTo; }
    public void setBenchmarkTo(LocalDateTime v) { benchmarkTo = v; }

    public int getSnapshotCount() { return snapshotCount; }
    public void setSnapshotCount(int v) { snapshotCount = v; }

    public LocalDateTime getFirstSnapshotAt() { return firstSnapshotAt; }
    public void setFirstSnapshotAt(LocalDateTime v) { firstSnapshotAt = v; }

    public LocalDateTime getLastSnapshotAt() { return lastSnapshotAt; }
    public void setLastSnapshotAt(LocalDateTime v) { lastSnapshotAt = v; }
}
