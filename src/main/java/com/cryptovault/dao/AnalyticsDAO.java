package com.cryptovault.dao;

import com.cryptovault.model.AnalyticsHoldingRow;
import com.cryptovault.model.PortfolioSnapshot;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Portfolio analytics persistence — snapshots, raw holding rows, BTC history. */
public interface AnalyticsDAO {

    // ---------- snapshots ----------

    void insertSnapshot(long userId, BigDecimal totalValueUsd, BigDecimal investedUsd, int assetCount);

    /** Snapshots for a user since a timestamp, oldest first. */
    List<PortfolioSnapshot> findSnapshotsSince(long userId, LocalDateTime since);

    /** All snapshots for a user, oldest first. */
    List<PortfolioSnapshot> findSnapshotsByUser(long userId);

    PortfolioSnapshot latestSnapshot(long userId);

    // ---------- holdings ----------

    /** Every (wallet, crypto) row with qty > 0 across the user's ACTIVE wallets. */
    List<AnalyticsHoldingRow> findHoldingRowsByUser(long userId);

    // ---------- price history ----------

    /** price_history points for one symbol in [from, to], oldest first. */
    List<double[]> priceSeriesBySymbol(String symbol, LocalDateTime from, LocalDateTime to);
}
