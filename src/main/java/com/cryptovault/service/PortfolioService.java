package com.cryptovault.service;

import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.Transaction;

import java.util.List;

/**
 * Read-side portfolio views for the authenticated user: summary (total value,
 * invested, P/L), holdings, recent transactions and price history. Values are
 * computed from wallet balances, holdings and current market prices.
 */
public interface PortfolioService {

    /** Portfolio snapshot for the currently authenticated user. */
    PortfolioSummary getSummary();

    /** Latest transactions for the current user. */
    List<Transaction> recentTransactions(int limit);

    /** True when market prices came from cache/history rather than live API. */
    boolean isMarketDataStale();

    /**
     * Portfolio value series over the last N days, built from recorded
     * portfolio snapshots (same source as Portfolio Analytics).
     * Empty list when fewer than two snapshots exist — never fabricated.
     */
    List<PricePoint> performanceSeries(int days);
}
