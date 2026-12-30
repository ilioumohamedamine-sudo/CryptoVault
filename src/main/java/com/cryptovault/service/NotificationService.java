package com.cryptovault.service;

import com.cryptovault.model.Notification;
import com.cryptovault.navigation.NavigationService;

import java.util.List;

/**
 * Notification reads and user-facing mutations. All user-scoped methods
 * derive the user id from the authenticated session — controllers never
 * pass a user id for their own data.
 *
 * {@link #notify} is the internal creation path used by other services
 * (trading, wallets, admin, security). It validates that the recipient
 * exists; it is never exposed for arbitrary cross-user writes from the
 * UI layer.
 */
public interface NotificationService {

    /** Filtered page of notifications. category/readState/query may be null. */
    List<Notification> list(String category, String readState, String query,
                            int offset, int limit);

    /** Total rows matching the same filters — for pagination. */
    int count(String category, String readState, String query);

    int unreadCount();

    void markRead(long notificationId);

    void markAllRead();

    /**
     * Create a notification for {@code recipientId}. Validates the
     * recipient exists. Fires {@link NotificationEvents#changed()}.
     * Never throws for delivery failure semantics callers rely on —
     * producers wrap calls in their own best-effort guards.
     */
    void notify(long recipientId, Notification.Type type, String title,
                String message, Long referenceId);

    /**
     * Resolve a safe navigation target for a notification, or null when
     * the reference cannot be resolved to a real entity. Never guesses.
     */
    NavigationService.Page resolveTarget(Notification n);
}
