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
