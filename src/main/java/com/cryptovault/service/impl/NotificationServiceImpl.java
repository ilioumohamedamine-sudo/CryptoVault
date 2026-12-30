package com.cryptovault.service.impl;

import com.cryptovault.dao.InvestmentGoalDAO;
import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.impl.InvestmentGoalDAOImpl;
import com.cryptovault.dao.impl.NotificationDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.model.Notification;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.NotificationEvents;
import com.cryptovault.service.NotificationService;
import com.cryptovault.validation.ValidationException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Notification business logic. User-facing reads derive the user id from
 * the session; {@link #notify} is the internal creation path and
 * validates the recipient explicitly.
 */
public class NotificationServiceImpl implements NotificationService {

    /** Transaction types produced by the trading engine. */
    private static final Set<String> TRADE_TX_TYPES =
            Set.of("BUY", "SELL", "SWAP_SELL", "SWAP_BUY");

    private final NotificationDAO notificationDAO;
    private final UserDAO userDAO;
    private final TransactionDAO txDAO;
    private final InvestmentGoalDAO goalDAO;

    public NotificationServiceImpl() {
        this(new NotificationDAOImpl(), new UserDAOImpl(), new TransactionDAOImpl(),
                new InvestmentGoalDAOImpl());
    }

    public NotificationServiceImpl(NotificationDAO notificationDAO, UserDAO userDAO,
                                   TransactionDAO txDAO, InvestmentGoalDAO goalDAO) {
        this.notificationDAO = notificationDAO;
        this.userDAO = userDAO;
        this.txDAO = txDAO;
        this.goalDAO = goalDAO;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    @Override
    public List<Notification> list(String category, String readState, String query,
                                   int offset, int limit) {
        long userId = currentUserId();
        List<Notification> rows = notificationDAO.search(
                userId, normalize(category), normalize(readState), query,
                Math.max(0, offset), Math.max(1, limit));
        resolveCategories(rows);
        return rows;
    }

    @Override
    public int count(String category, String readState, String query) {
        return notificationDAO.count(currentUserId(),
                normalize(category), normalize(readState), query);
    }

    @Override
    public int unreadCount() {
        return notificationDAO.unreadCount(currentUserId());
    }

    @Override
    public void markRead(long notificationId) {
        long userId = currentUserId();
        notificationDAO.markRead(notificationId, userId);
        NotificationEvents.changed();
    }

    @Override
    public void markAllRead() {
        notificationDAO.markAllRead(currentUserId());
        NotificationEvents.changed();
    }

    @Override
    public void notify(long recipientId, Notification.Type type, String title,
                       String message, Long referenceId) {
        // Internal creation path: the recipient must be a real user —
        // producers may target other users (e.g. admin actions) but only
        // after explicit validation here.
        if (recipientId <= 0) {
            throw new ValidationException("Notification recipient is required");
        }
        if (userDAO.findById(recipientId).isEmpty()) {
            throw new ValidationException("Notification recipient not found");
        }
        notificationDAO.insert(recipientId, type, title, message, referenceId);
        NotificationEvents.changed();
    }

    @Override
    public NavigationService.Page resolveTarget(Notification n) {
        if (n == null || n.getReferenceId() == null) return null;
        long ref = n.getReferenceId();
        return switch (n.getType() != null ? n.getType() : Notification.Type.SYSTEM) {
            case TRANSACTION -> resolveTransactionTarget(n, ref);
            case SYSTEM -> resolveSystemTarget(n, ref);
            default -> null; // SECURITY / price types: no safe destination
        };
    }

    // ============================ internals ==============================

    private void resolveCategories(List<Notification> rows) {
        // One batch lookup for every TRANSACTION reference on the page.
        Set<Long> refIds = new HashSet<>();
        for (Notification n : rows) {
            if (n.getType() == Notification.Type.TRANSACTION && n.getReferenceId() != null) {
                refIds.add(n.getReferenceId());
            }
        }
        Map<Long, String> txTypes = txDAO.typesByIds(refIds);
        for (Notification n : rows) {
            n.setCategory(categoryOf(n, txTypes));
        }
    }

    private String categoryOf(Notification n, Map<Long, String> txTypes) {
        return switch (n.getType() != null ? n.getType() : Notification.Type.SYSTEM) {
            case TRANSACTION -> {
                String txType = n.getReferenceId() != null
                        ? txTypes.get(n.getReferenceId()) : null;
                yield txType != null && TRADE_TX_TYPES.contains(txType) ? "TRADING" : "WALLET";
            }
            case SYSTEM -> "SYSTEM";
            case SECURITY -> "SECURITY";
            default -> "SYSTEM"; // PRICE_ALERT / PRICE_MOVEMENT → system bucket
        };
    }

    private NavigationService.Page resolveTransactionTarget(Notification n, long ref) {
        String txType = txDAO.typesByIds(java.util.Set.of(ref)).get(ref);
        if (txType == null) return null; // dangling reference — don't guess
        return TRADE_TX_TYPES.contains(txType)
                ? NavigationService.Page.TRANSACTIONS
                : NavigationService.Page.WALLETS;
    }

    private NavigationService.Page resolveSystemTarget(Notification n, long ref) {
        // Goal notifications reference investment_goals.id — only navigate
        // when the goal actually exists for this user.
        long userId = currentUserId();
        if (goalDAO.findByIdForUser(ref, userId).isPresent()) {
            return NavigationService.Page.ANALYTICS;
        }
        return null;
    }

    private static String normalize(String v) {
        return v == null || v.isBlank() ? null : v.trim().toUpperCase();
    }
}
