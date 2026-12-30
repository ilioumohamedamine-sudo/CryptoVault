package com.cryptovault.dao;

import com.cryptovault.model.Wallet;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface WalletDAO {

    long create(Connection conn, long userId, String name,
                Wallet.WalletType type, boolean isDefault);

    List<Wallet> findByUser(long userId);

    Optional<Wallet> findById(long walletId);

    Optional<Wallet> findDefaultForUser(long userId);

    int countByUser(long userId);

    /** Rename; returns false when the wallet does not exist. */
    boolean rename(long walletId, String name);

    /** Hard delete; cascades wallet_assets rows. */
    boolean delete(long walletId);

    // ---------- transaction-scoped variants (caller manages commit) ----------

    Optional<Wallet> findByIdForUpdate(Connection conn, long walletId);

    /** All ACTIVE wallets of a user, locked FOR UPDATE (id order = deadlock-safe). */
    List<Wallet> findByUserForUpdate(Connection conn, long userId);

    void renameInTx(Connection conn, long walletId, String name);

    void deleteInTx(Connection conn, long walletId);

    void setDefaultInTx(Connection conn, long walletId);

    void clearDefaultsInTx(Connection conn, long userId);
}
