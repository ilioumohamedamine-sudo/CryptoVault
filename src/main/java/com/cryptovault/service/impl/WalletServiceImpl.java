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
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.Wallet;
import com.cryptovault.model.WalletDetail;
import com.cryptovault.model.WalletSummary;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.utils.AuditMeta;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioCalculator;
import com.cryptovault.service.WalletService;
import com.cryptovault.validation.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public class WalletServiceImpl implements WalletService {

    private static final Pattern WALLET_NAME =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 _\\-]{0,49}$");
    private static final int TX_HISTORY_LIMIT = 25;

    private final WalletDAO walletDAO;
    private final WalletAssetDAO assetDAO;
    private final TransactionDAO txDAO;
    private final CryptoDAO cryptoDAO;
    private final com.cryptovault.service.MarketService marketService;
    private final AuditDAO auditDAO;

    /** Optional post-commit notifier. Null unless wired (tests may inject). */
    private com.cryptovault.service.NotificationService notificationService;

    public WalletServiceImpl() {
        this(new WalletDAOImpl(), new WalletAssetDAOImpl(), new TransactionDAOImpl(),
                new CryptoDAOImpl(), new MarketServiceImpl(), new AuditDAOImpl());
        this.notificationService = new com.cryptovault.service.impl.NotificationServiceImpl();
    }

    /** Wire the notification producer (production wiring / tests). */
    public void setNotificationService(com.cryptovault.service.NotificationService s) {
        this.notificationService = s;
    }

    public WalletServiceImpl(WalletDAO walletDAO, WalletAssetDAO assetDAO,
                             TransactionDAO txDAO, CryptoDAO cryptoDAO,
                             com.cryptovault.service.MarketService marketService,
                             AuditDAO auditDAO) {
        this.walletDAO = walletDAO;
        this.assetDAO = assetDAO;
        this.txDAO = txDAO;
        this.cryptoDAO = cryptoDAO;
        this.marketService = marketService;
        this.auditDAO = auditDAO;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    private Wallet ownedWallet(long walletId) {
        Wallet w = walletDAO.findById(walletId)
                .orElseThrow(() -> new ValidationException("Wallet not found"));
        if (w.getUserId() != currentUserId()) {
            throw new AccessDeniedException("You do not own this wallet");
        }
        return w;
    }

    private void validateName(String name) {
        if (name == null || !WALLET_NAME.matcher(name.trim()).matches()) {
            throw new ValidationException(
                    "Wallet name must be 1–50 chars: letters, digits, spaces, '-' or '_', "
                            + "starting with a letter or digit");
        }
    }

    // ============================ READ ====================================

    @Override
    public List<WalletSummary> listWallets() {
        long userId = currentUserId();
        List<Wallet> wallets = walletDAO.findByUser(userId);

        // One batched price fetch for every held symbol.
        List<AssetHolding> allHoldings = new ArrayList<>();
        Map<Long, List<AssetHolding>> byWallet = new java.util.HashMap<>();
        for (Wallet w : wallets) {
            List<AssetHolding> rows = assetDAO.findByWalletId(w.getId());
            byWallet.put(w.getId(), rows);
            allHoldings.addAll(rows);
        }
        Map<String, CoinPrice> prices = fetchPrices(allHoldings);
        PortfolioCalculator.enrichWithPrices(allHoldings, prices);

        List<WalletSummary> out = new ArrayList<>();
        for (Wallet w : wallets) {
            WalletSummary s = new WalletSummary();
            s.setWallet(w);
            List<AssetHolding> rows = byWallet.get(w.getId());
            s.setAssetCount(rows.size());
            s.setTotalValueUsd(PortfolioCalculator.sumValue(rows));
            s.setPricesAvailable(rows.stream().anyMatch(AssetHolding::isPriceAvailable));
            s.setUnpricedCount((int) rows.stream().filter(h -> !h.isPriceAvailable()).count());
            out.add(s);
        }
        return out;
    }

    @Override
    public WalletDetail getWalletDetail(long walletId) {
        Wallet wallet = ownedWallet(walletId);
        long userId = currentUserId();

        List<AssetHolding> holdings = assetDAO.findByWalletId(wallet.getId());
        Map<String, CoinPrice> prices = fetchPrices(holdings);
        PortfolioCalculator.enrichWithPrices(holdings, prices);

        WalletDetail d = new WalletDetail();
        d.setWallet(wallet);
        d.setHoldings(holdings);
        d.setTotalValueUsd(PortfolioCalculator.sumValue(holdings));
        d.setTotalInvestedUsd(PortfolioCalculator.sumInvested(holdings));
        d.setUnrealizedPlUsd(d.getTotalValueUsd().subtract(d.getTotalInvestedUsd())
                .setScale(2, RoundingMode.HALF_UP));
        d.setPricesAvailable(holdings.stream().anyMatch(AssetHolding::isPriceAvailable));
        d.setTransactions(txDAO.findByWallet(wallet.getId(), TX_HISTORY_LIMIT));
        return d;
    }

    private Map<String, CoinPrice> fetchPrices(List<AssetHolding> holdings) {
        List<String> symbols = holdings.stream().map(AssetHolding::getSymbol).distinct().toList();
        try {
            return marketService.getPrices(symbols);
        } catch (Exception e) {
            return Map.of();
        }
    }

    // ============================ WRITE ===================================

    @Override
    public Wallet createWallet(String name, Wallet.WalletType type) {
        long userId = currentUserId();
        validateName(name);
        String clean = name.trim();
        Wallet.WalletType t = type != null ? type : Wallet.WalletType.SPOT;

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                boolean first = walletDAO.countByUser(userId) == 0;
                long id = walletDAO.create(conn, userId, clean, t, first);
                if (first) {
                    walletDAO.setDefaultInTx(conn, id);
                }
                auditDAO.log(conn, userId, SessionManager.currentUser().getUsername(),
                        "WALLET_CREATE", "wallet", id,
                        "{\"name\":\"" + clean + "\",\"type\":\"" + t + "\"}",
                        AuditMeta.LOCAL_IP);
                conn.commit();

                Wallet w = walletDAO.findById(id).orElseThrow();
                notifyWalletQuietly(userId, "Wallet created",
                        "Wallet '" + clean + "' (" + t + ") is ready.", null);
                return w;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Wallet creation failed", e);
        }
    }

    @Override
    public void renameWallet(long walletId, String newName) {
        ownedWallet(walletId);
        validateName(newName);
        String clean = newName.trim();
        try {
            walletDAO.rename(walletId, clean);
        } catch (IllegalStateException e) {
            if ("DUPLICATE_WALLET_NAME".equals(e.getMessage())) {
                throw new ValidationException("A wallet with this name already exists");
            }
            throw e;
        }
        auditDAO.log(currentUserId(), SessionManager.currentUser().getUsername(),
                "WALLET_RENAME", "wallet", walletId,
                "{\"name\":\"" + clean + "\"}", AuditMeta.LOCAL_IP);
    }

    @Override
    public void deleteWallet(long walletId) {
        long userId = currentUserId();
        Wallet wallet = ownedWallet(walletId);

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                List<Wallet> userWallets = walletDAO.findByUserForUpdate(conn, userId);
                if (userWallets.size() <= 1) {
                    throw new ValidationException(
                            "Cannot delete your only wallet — create another wallet first");
                }
                if (assetDAO.hasPositiveBalance(walletId)) {
                    throw new ValidationException(
                            "Wallet still holds assets. Transfer them to another wallet first — "
                                    + "balances are never deleted silently.");
                }
                if (!txDAO.findByWallet(walletId, 1).isEmpty()) {
                    throw new ValidationException(
                            "Wallet has transaction history and cannot be deleted — "
                                    + "the ledger is retained for audit.");
                }

                // If deleting the default, promote the oldest remaining wallet.
                if (wallet.isDefault()) {
                    Wallet next = userWallets.stream()
                            .filter(w -> w.getId() != walletId)
                            .findFirst()
                            .orElseThrow(() -> new ValidationException(
                                    "Cannot delete the default wallet"));
                    walletDAO.clearDefaultsInTx(conn, userId);
                    walletDAO.setDefaultInTx(conn, next.getId());
                }

                walletDAO.deleteInTx(conn, walletId);
                auditDAO.log(conn, userId, SessionManager.currentUser().getUsername(),
                        "WALLET_DELETE", "wallet", walletId,
                        "{\"name\":\"" + wallet.getName() + "\"}", AuditMeta.LOCAL_IP);
                conn.commit();
                notifyWalletQuietly(userId, "Wallet deleted",
                        "Wallet '" + wallet.getName() + "' was deleted.", null);
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Wallet deletion failed", e);
        }
    }

    /**
     * Best-effort wallet-management notification after commit. Never
     * throws — the wallet operation already committed.
     */
    private void notifyWalletQuietly(long userId, String title, String message, Long refId) {
        if (notificationService == null) return;
        try {
            notificationService.notify(userId,
                    com.cryptovault.model.Notification.Type.TRANSACTION,
                    title, message, refId);
        } catch (Exception e) {
            System.err.println("Wallet notification failed (operation committed): "
                    + e.getMessage());
        }
    }

    @Override
    public void setDefaultWallet(long walletId) {
        long userId = currentUserId();
        ownedWallet(walletId);

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                walletDAO.clearDefaultsInTx(conn, userId);
                walletDAO.setDefaultInTx(conn, walletId);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Failed to set default wallet", e);
        }
        auditDAO.log(userId, SessionManager.currentUser().getUsername(),
                "WALLET_SET_DEFAULT", "wallet", walletId,
                "{\"setDefault\":true}", AuditMeta.LOCAL_IP);
    }
}
