package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A point-in-time valuation of a user's whole portfolio. */
public class PortfolioSnapshot {

    private long id;
    private long userId;
    private BigDecimal totalValueUsd;
    private BigDecimal investedUsd;
    private int assetCount;
    private LocalDateTime recordedAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }

    public BigDecimal getTotalValueUsd() { return totalValueUsd; }
    public void setTotalValueUsd(BigDecimal v) { this.totalValueUsd = v; }

    public BigDecimal getInvestedUsd() { return investedUsd; }
    public void setInvestedUsd(BigDecimal v) { this.investedUsd = v; }

    public int getAssetCount() { return assetCount; }
    public void setAssetCount(int assetCount) { this.assetCount = assetCount; }

    public LocalDateTime getRecordedAt() { return recordedAt; }
    public void setRecordedAt(LocalDateTime recordedAt) { this.recordedAt = recordedAt; }
}
