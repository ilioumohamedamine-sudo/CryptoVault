package com.cryptovault.service.impl;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.TransferResult;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.utils.AuditMeta;
import com.cryptovault.service.InsufficientFundsException;
import com.cryptovault.service.WalletTransferService;
import com.cryptovault.validation.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;

/**
 * Internal wallet-to-wallet transfer.
 *
 * Flow (single DB transaction):
 *  1. Lock both wallet rows FOR UPDATE (ascending id order — deadlock-safe).
 *  2. Verify both belong to the session user; source ≠ destination.
 *  3. Lock the source asset row FOR UPDATE; verify sufficient balance.
 *  4. Debit source / credit destination (upsert when coin absent there).
 *     Cost basis (total_invested) moves proportionally at avg buy price.
 *  5. Record SEND + RECEIVE transaction rows sharing a transfer group id.
 *  6. Audit log entry. Commit — any failure rolls back everything.
 */
public class WalletTransferServiceImpl implements WalletTransferService {

    private static final int QTY_SCALE = 18;
    private static final int MONEY_SCALE = 8;

    private final WalletDAO walletDAO;
    private final WalletAssetDAO assetDAO;
    private final TransactionDAO txDAO;
    private final CryptoDAO cryptoDAO;
    private final AuditDAO auditDAO;

    /** Optional post-commit notifier. Null unless wired (tests may inject). */
    private com.cryptovault.service.NotificationService notificationService;

    public WalletTransferServiceImpl() {
        this(new WalletDAOImpl(), new WalletAssetDAOImpl(), new TransactionDAOImpl(),
                new CryptoDAOImpl(), new AuditDAOImpl());
        this.notificationService = new com.cryptovault.service.impl.NotificationServiceImpl();
    }

    /** Wire the notification producer (production wiring / tests). */
    public void setNotificationService(com.cryptovault.service.NotificationService s) {
        this.notificationService = s;
    }

    public WalletTransferServiceImpl(WalletDAO walletDAO, WalletAssetDAO assetDAO,
                                     TransactionDAO txDAO, CryptoDAO cryptoDAO,
                                     AuditDAO auditDAO) {
        this.walletDAO = walletDAO;
        this.assetDAO = assetDAO;
        this.txDAO = txDAO;
        this.cryptoDAO = cryptoDAO;
        this.auditDAO = auditDAO;
    }

    @Override
    public TransferResult transfer(long fromWalletId, long toWalletId,
                                   String symbol, BigDecimal quantity) {
        Authorization.requireAuthenticated();
        long userId = SessionManager.currentUser().getId();

        // ---------- input validation (before touching the DB) ----------
        if (fromWalletId == toWalletId) {
            throw new ValidationException("Source and destination wallets must differ");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new ValidationException("Transfer amount must be positive");
        }
        quantity = quantity.setScale(QTY_SCALE, RoundingMode.HALF_UP);
        if (quantity.signum() <= 0) {
            throw new ValidationException("Transfer amount is too small");
        }

        Cryptocurrency coin = resolveCoin(symbol);
        if (coin == null) {
            throw new ValidationException("Unknown cryptocurrency: " + symbol);
        }

        String transferUuid = UUID.randomUUID().toString();

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Lock wallets in ascending id order to avoid deadlocks.
                long firstId = Math.min(fromWalletId, toWalletId);
                long secondId = Math.max(fromWalletId, toWalletId);
                Wallet w1 = walletDAO.findByIdForUpdate(conn, firstId)
                        .orElseThrow(() -> new ValidationException("Wallet not found"));
                Wallet w2 = walletDAO.findByIdForUpdate(conn, secondId)
                        .orElseThrow(() -> new ValidationException("Wallet not found"));
                Wallet from = firstId == fromWalletId ? w1 : w2;
                Wallet to = firstId == toWalletId ? w1 : w2;

                if (from.getUserId() != userId || to.getUserId() != userId) {
                    throw new AccessDeniedException("Both wallets must belong to you");
                }
                if (from.getStatus() != Wallet.WalletStatus.ACTIVE
                        || to.getStatus() != Wallet.WalletStatus.ACTIVE) {
                    throw new ValidationException("Wallet is not active");
                }

                // Lock source asset row and verify balance.
                AssetHolding src = assetDAO
                        .findAssetForUpdate(conn, fromWalletId, coin.getId())
                        .orElse(null);
                BigDecimal available = src != null ? src.getQuantity() : BigDecimal.ZERO;
                if (available == null || available.compareTo(quantity) < 0) {
                    throw new InsufficientFundsException(
                            "Insufficient " + coin.getSymbol() + " balance: available "
                                    + available.stripTrailingZeros().toPlainString()
                                    + ", requested " + quantity.stripTrailingZeros().toPlainString());
                }

                // Cost basis moves proportionally at average buy price.
                BigDecimal avgBuy = src.getAvgBuyPrice() != null
                        ? src.getAvgBuyPrice() : BigDecimal.ZERO;
                BigDecimal investedMove = quantity.multiply(avgBuy)
                        .setScale(MONEY_SCALE, RoundingMode.HALF_UP);

                // --- debit source ---
                BigDecimal srcNewQty = available.subtract(quantity);
                BigDecimal srcNewInvested;
                if (srcNewQty.signum() == 0) {
                    srcNewInvested = BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
                } else {
                    srcNewInvested = src.getTotalInvested().subtract(investedMove)
                            .max(BigDecimal.ZERO).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
                }
                assetDAO.updateAssetInTx(conn, fromWalletId, coin.getId(),
                        srcNewQty, srcNewInvested);

                // --- credit destination (merge with existing row if present) ---
                AssetHolding dst = assetDAO
                        .findAssetForUpdate(conn, toWalletId, coin.getId())
                        .orElse(null);
                BigDecimal dstNewQty = (dst != null ? dst.getQuantity() : BigDecimal.ZERO)
                        .add(quantity);
                BigDecimal dstNewInvested = (dst != null ? dst.getTotalInvested() : BigDecimal.ZERO)
                        .add(investedMove).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
                assetDAO.upsertAssetInTx(conn, toWalletId, coin.getId(),
                        dstNewQty, dstNewInvested);

                // --- transaction records (both sides, same group uuid) ---
                String groupMeta = "\"transfer_group\":\"" + transferUuid + "\",\"internal\":true";
                BigDecimal unitPrice = investedMove.divide(quantity, 8, RoundingMode.HALF_UP);

                Transaction sendTx = buildTx(userId, fromWalletId, coin.getId(), "SEND",
                        quantity, unitPrice, investedMove, transferUuid,
                        "Internal transfer to '" + to.getName() + "'",
                        "{" + groupMeta + ",\"counter_wallet_id\":" + toWalletId + "}");
                txDAO.insert(conn, sendTx);
                Transaction receiveTx = buildTx(userId, toWalletId, coin.getId(), "RECEIVE",
                        quantity, unitPrice, investedMove, UUID.randomUUID().toString(),
                        "Internal transfer from '" + from.getName() + "'",
                        "{" + groupMeta + ",\"counter_wallet_id\":" + fromWalletId + "}");
                txDAO.insert(conn, receiveTx);

                auditDAO.log(conn, userId, SessionManager.currentUser().getUsername(),
                        "WALLET_TRANSFER", "wallet", fromWalletId,
                        "{\"from\":" + fromWalletId + ",\"to\":" + toWalletId
                                + ",\"crypto\":\"" + coin.getSymbol() + "\",\"qty\":\""
                                + quantity.stripTrailingZeros().toPlainString() + "\"}",
                        AuditMeta.LOCAL_IP);

                conn.commit();
                notifyTransferQuietly(userId, coin.getSymbol(), quantity,
                        from.getName(), to.getName(), sendTx.getId());
                return new TransferResult(fromWalletId, toWalletId, coin.getId(),
                        coin.getSymbol().toUpperCase(), quantity, transferUuid);
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Transfer failed", e);
        }
    }

    private Transaction buildTx(long userId, long walletId, long cryptoId, String type,
                                BigDecimal qty, BigDecimal unitPrice, BigDecimal total,
                                String uuid, String description, String metadataJson) {
        Transaction t = new Transaction();
        t.setTransactionUuid(uuid);
        t.setUserId(userId);
        t.setWalletId(walletId);
        t.setCryptoId(cryptoId);
        t.setType(type);
        t.setQuantity(qty);
        t.setPricePerUnit(unitPrice);
        t.setTotalAmount(total);
        t.setFeeAmount(BigDecimal.ZERO);
        t.setFeeCurrency("USD");
        t.setStatus("COMPLETED");
        t.setDemo(true); // internal platform transfer — DEMO, not a blockchain tx
        t.setDescription(description);
        t.setMetadataJson(metadataJson);
        return t;
    }

    /**
     * Best-effort transfer notification after commit. Never throws — a
     * notification failure must not alter the committed transfer.
     */
    private void notifyTransferQuietly(long userId, String symbol, BigDecimal qty,
                                       String fromName, String toName, Long txId) {
        if (notificationService == null) return;
        try {
            notificationService.notify(userId,
                    com.cryptovault.model.Notification.Type.TRANSACTION,
                    "Transfer completed",
                    qty.stripTrailingZeros().toPlainString() + " " + symbol
                            + " moved from '" + fromName + "' to '" + toName + "'.",
                    txId);
        } catch (Exception e) {
            System.err.println("Transfer notification failed (transfer committed): "
                    + e.getMessage());
        }
    }

    private Cryptocurrency resolveCoin(String symbol) {
        if (symbol == null || symbol.isBlank()) return null;
        String key = symbol.trim();
        String upper = key.toUpperCase();
        List<Cryptocurrency> all = cryptoDAO.findAll();
        for (Cryptocurrency c : all) {
            if (upper.equals(c.getSymbol() != null ? c.getSymbol().toUpperCase() : null)
                    || key.equalsIgnoreCase(c.getGeckoId())) {
                return c;
            }
        }
        return null;
    }
}
