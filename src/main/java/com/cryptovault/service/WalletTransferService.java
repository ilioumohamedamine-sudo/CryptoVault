package com.cryptovault.service;

import com.cryptovault.model.TransferResult;

import java.math.BigDecimal;

/**
 * Internal transfers between two wallets of the SAME authenticated user.
 * Atomic, row-locked, fully recorded — never a blockchain operation.
 */
public interface WalletTransferService {

    /**
     * Moves {@code quantity} of one cryptocurrency between two of the
     * current user's wallets.
     *
     * @param fromWalletId source wallet (must be owned by session user)
     * @param toWalletId   destination wallet (same user, different wallet)
     * @param symbol       crypto ticker (e.g. "BTC") or gecko id
     * @param quantity     amount to move — must be positive and ≤ balance
     * @return transfer result with shared group uuid
     * @throws InsufficientFundsException when balance is too low
     * @throws com.cryptovault.validation.ValidationException on bad input
     * @throws com.cryptovault.security.AccessDeniedException on foreign wallets
     */
    TransferResult transfer(long fromWalletId, long toWalletId,
                            String symbol, BigDecimal quantity);
}
