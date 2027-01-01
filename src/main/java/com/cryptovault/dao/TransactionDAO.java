package com.cryptovault.dao;

import com.cryptovault.model.Transaction;

import java.sql.Connection;
import java.util.List;

public interface TransactionDAO {

    /** Recent transactions for one user only, newest first. */
    List<Transaction> findByUser(long userId, int limit);

    /** Recent transactions touching one wallet (ownership verified by caller). */
    List<Transaction> findByWallet(long walletId, int limit);

    long countByUser(long userId);

    /**
     * Filtered page of one user's transactions, newest first.
     * {@code type} null/blank = all types; {@code from} inclusive lower bound,
     * {@code toExclusive} exclusive upper bound on created_at (either may be
     * null); {@code walletId} null = all wallets. {@code offset}/{@code limit}
     * drive pagination.
     */
    List<Transaction> search(long userId, String type,
                             java.time.LocalDateTime from, java.time.LocalDateTime toExclusive,
                             Long walletId, int offset, int limit);

    /** Total rows matching {@link #search} filters (for pagination). */
    long countSearch(long userId, String type,
                     java.time.LocalDateTime from, java.time.LocalDateTime toExclusive,
                     Long walletId);

    /**
     * ADMIN ONLY — platform-wide transaction search across all users,
     * newest first. {@code type} null/blank = all types; {@code userId}
     * null = all users. Callers must enforce admin authorization.
     */
    List<Transaction> searchAllAdmin(String type, Long userId, int offset, int limit);

    /** Total rows matching {@link #searchAllAdmin} filters. */
    long countAllAdmin(String type, Long userId);

    /** Insert inside a caller-managed transaction. */
    void insert(Connection conn, Transaction t);

    /** Total USD trading fees paid by a user across all completed trades. */
    java.math.BigDecimal sumFeesUsdByUser(long userId);

    /**
     * Realized P/L recorded on SELL / SWAP_SELL legs via metadata_json
     * {@code realized_pl_usd}. Rows without the field contribute nothing.
     */
    java.math.BigDecimal realizedPlByUser(long userId);

    /**
     * Batch lookup of transaction types by id — used to classify
     * notification references (trade vs internal transfer) without
     * schema changes. Missing ids are simply absent from the map.
     */
    java.util.Map<Long, String> typesByIds(java.util.Collection<Long> ids);
}
