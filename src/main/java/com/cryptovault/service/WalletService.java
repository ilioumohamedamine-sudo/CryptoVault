package com.cryptovault.service;

import com.cryptovault.model.Wallet;
import com.cryptovault.model.WalletDetail;
import com.cryptovault.model.WalletSummary;

import java.util.List;

/**
 * Wallet CRUD and inspection. Every operation is scoped to the
 * authenticated session user; ownership is enforced in the service.
 */
public interface WalletService {

    /** All active wallets of the current user with live USD valuations. */
    List<WalletSummary> listWallets();

    /**
     * Creates a wallet. The FIRST wallet of a user automatically becomes
     * the default. Name rules: 1–50 chars, letters/digits/space/-/_,
     * must start with a letter or digit; unique per user.
     */
    Wallet createWallet(String name, Wallet.WalletType type);

    /** Renames a wallet owned by the current user. */
    void renameWallet(long walletId, String newName);

    /**
     * Deletes a wallet owned by the current user.
     * Rules: never the user's last wallet; rejected while the wallet holds
     * any positive asset balance (transfer assets first — balances are
     * never silently destroyed). Deleting the default wallet promotes the
     * oldest remaining wallet atomically.
     */
    void deleteWallet(long walletId);

    /** Marks a wallet as the user's default (exactly one default). */
    void setDefaultWallet(long walletId);

    /** Wallet detail with priced holdings and recent transactions. */
    WalletDetail getWalletDetail(long walletId);
}
