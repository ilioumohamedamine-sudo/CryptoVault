package com.cryptovault.service;

import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.TradeResult;
import com.cryptovault.model.TradeValidationResult;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.Transaction;

import java.util.List;

/**
 * Simulated trading engine. All operations are scoped to the authenticated
 * user, priced from live market data, and executed atomically in MariaDB.
 * Trades are DEMO — no real assets move.
 */
public interface TradingService {

    /** Tradable crypto catalogue (excludes the USD cash pseudo-asset). */
    List<Cryptocurrency> tradableCoins();

    /** Current USD cash balance of a wallet (0 when none). */
    java.math.BigDecimal cashBalance(long walletId);

    /** Pre-trade validation without touching prices. */
    TradeValidationResult validate(TradeOrder order);

    /**
     * Price an order against live market data and return a time-limited
     * quote. Never executes anything.
     */
    TradeQuote createQuote(TradeOrder order);

    /**
     * Execute a previously issued quote exactly once. Re-validates prices
     * against the quote snapshot and rejects expired/drifted quotes.
     */
    TradeResult executeQuote(String quoteId);

    /** Recent trade transactions (BUY/SELL/SWAP legs) for the session user. */
    List<Transaction> recentTrades(int limit);
}
