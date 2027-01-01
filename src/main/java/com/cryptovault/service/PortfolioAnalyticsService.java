package com.cryptovault.service;

import com.cryptovault.model.PortfolioAnalytics;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.StressTestResult;

import java.time.LocalDateTime;
import java.util.List;

/** Portfolio intelligence: KPIs, allocation, risk, benchmark, snapshots. */
public interface PortfolioAnalyticsService {

    /** Full analytics payload for the authenticated user. */
    PortfolioAnalytics getAnalytics();

    /** Record a valuation snapshot of the current portfolio (user-scoped). */
    void recordSnapshot();

    /**
     * Record a snapshot only when the newest one is older than the throttle
     * window — called on page load so history accumulates without spam.
     */
    void ensureRecentSnapshot();

    /** Snapshot history for charting, oldest first. */
    List<PortfolioSnapshot> snapshotHistory();

    /**
     * Portfolio value series restricted to [from, to] — used for the
     * period filters (24H/7D/30D/90D/1Y/ALL).
     */
    List<PricePoint> portfolioSeries(LocalDateTime from, LocalDateTime to);

    /** BTC price_history series for benchmark charting over the same window. */
    List<PricePoint> btcSeries(LocalDateTime from, LocalDateTime to);

    /**
     * Benchmark series for the selected comparator over [from, to].
     * {@code key} is "BTC" or "ETH" (real price_history) or "SP500"
     * (deterministic simulated series — no external data in demo mode).
     */
    List<PricePoint> benchmarkSeries(String key, LocalDateTime from, LocalDateTime to);

    /**
     * Hypothetical -10%/-30%/-50% crypto crash scenarios. Read-only:
     * performs no trades, writes no snapshots, transactions or
     * notifications. USD cash is unchanged by every scenario.
     */
    StressTestResult stressTest();
}
