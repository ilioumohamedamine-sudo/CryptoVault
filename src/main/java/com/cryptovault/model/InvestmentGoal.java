package com.cryptovault.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A user-private portfolio value goal (USD target, optional date). */
public class InvestmentGoal {

    private long id;
    private long userId;
    private String name;
    private BigDecimal targetAmountUsd;
    private LocalDate targetDate;
    private boolean achievedNotified;
    private LocalDateTime createdAt;

    // Transient progress fields (not persisted)
    private BigDecimal currentValueUsd;
    private BigDecimal progressPct;
    private boolean achieved;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getUserId() { return userId; }
    public void setUserId(long userId) { this.userId = userId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public BigDecimal getTargetAmountUsd() { return targetAmountUsd; }
    public void setTargetAmountUsd(BigDecimal v) { this.targetAmountUsd = v; }

    public LocalDate getTargetDate() { return targetDate; }
    public void setTargetDate(LocalDate targetDate) { this.targetDate = targetDate; }

    public boolean isAchievedNotified() { return achievedNotified; }
    public void setAchievedNotified(boolean v) { this.achievedNotified = v; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public BigDecimal getCurrentValueUsd() { return currentValueUsd; }
    public void setCurrentValueUsd(BigDecimal v) { this.currentValueUsd = v; }

    public BigDecimal getProgressPct() { return progressPct; }
    public void setProgressPct(BigDecimal v) { this.progressPct = v; }

    public boolean isAchieved() { return achieved; }
    public void setAchieved(boolean achieved) { this.achieved = achieved; }
}
