package com.cryptovault.dao;

import com.cryptovault.model.AssetHolding;

import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface WalletAssetDAO {

    /**
     * All positive holdings for a user, aggregated across their active
     * wallets, joined with crypto metadata. Scoped strictly by userId.
     */
    List<AssetHolding> findHoldingsByUser(long userId);

    /** Per-crypto asset rows of ONE wallet (quantity > 0), with crypto metadata. */
    List<AssetHolding> findByWalletId(long walletId);

    /** Total number of distinct cryptos with quantity > 0 in a wallet. */
    int countDistinctCryptoByWallet(long walletId);

    /** Whether the wallet holds any asset with quantity > 0. */
    boolean hasPositiveBalance(long walletId);

    // ---------- transaction-scoped variants ----------

    /** Asset row locked FOR UPDATE; empty when the wallet holds none of the coin. */
    Optional<AssetHolding> findAssetForUpdate(Connection conn, long walletId, long cryptoId);

    /** Update quantity/total_invested of an existing (wallet, crypto) row. */
    void updateAssetInTx(Connection conn, long walletId, long cryptoId,
                         BigDecimal quantity, BigDecimal totalInvested);

    /** Insert or merge an asset row (used when destination wallet lacks the coin). */
    void upsertAssetInTx(Connection conn, long walletId, long cryptoId,
                         BigDecimal quantity, BigDecimal totalInvested);
}
