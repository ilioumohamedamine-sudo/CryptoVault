package com.cryptovault.service;

import com.cryptovault.model.Transaction;
import com.cryptovault.model.Wallet;

import java.time.LocalDate;
import java.util.List;

/**
 * Transaction history for the Transactions page. Every read is scoped to
 * the session user inside the service — callers never pass a user id.
 */
public interface TransactionHistoryService {

    /**
     * One page of the current user's transactions, newest first.
     *
     * @param type        raw transaction type (BUY, DEPOSIT, …) or null/blank for all
     * @param from        inclusive start date (created_at &gt;= from 00:00), may be null
     * @param to          inclusive end date (created_at &lt; to+1 00:00), may be null
     * @param walletId    restrict to one wallet, may be null for all
     * @param offset      row offset for pagination
     * @param limit       page size
     */
    List<Transaction> list(String type, LocalDate from, LocalDate to,
                           Long walletId, int offset, int limit);

    /** Total rows matching the same filters (for the pager). */
    int count(String type, LocalDate from, LocalDate to, Long walletId);

    /** The session user's wallets — populates the wallet filter dropdown. */
    List<Wallet> wallets();
}
