package com.cryptovault.controller;

import com.cryptovault.service.NotificationEvents;
import javafx.application.Platform;

import java.util.function.Consumer;

/**
 * Lifecycle-managed subscription of the shell's notification badge to
 * {@link NotificationEvents}.
 *
 * Exactly one listener is registered per instance; {@link #unregister()}
 * removes that exact listener and disarms the instance, so:
 * <ul>
 *   <li>events fired after unregister never reach this subscription,</li>
 *   <li>UI callbacks already queued on the JavaFX thread become no-ops
 *       (the queued runnable re-checks {@code active}),</li>
 *   <li>repeated register/unregister calls are safe,</li>
 *   <li>a stale instance can never retain the controller — once
 *       unregistered it is no longer referenced by the static listener
 *       list.</li>
 * </ul>
 *
 * The dispatcher defaults to {@link Platform#runLater} and is injectable
 * for tests.
 */
final class NotificationBadgeSubscription {

    private final Runnable onBadgeRefresh;
    private final Consumer<Runnable> dispatcher;

    private Runnable registeredListener;
    private volatile boolean active;

    NotificationBadgeSubscription(Runnable onBadgeRefresh) {
        this(onBadgeRefresh, Platform::runLater);
    }

    NotificationBadgeSubscription(Runnable onBadgeRefresh, Consumer<Runnable> dispatcher) {
        this.onBadgeRefresh = onBadgeRefresh;
        this.dispatcher = dispatcher;
    }

    /** Register once — repeat calls while registered are no-ops. */
    synchronized void register() {
        if (registeredListener != null) return;
        active = true;
        registeredListener = this::onEvent;
        NotificationEvents.addListener(registeredListener);
    }

    /**
     * Idempotent cleanup: removes exactly this instance's listener from
     * {@link NotificationEvents} and disarms queued callbacks. Safe to
     * call any number of times and never touches another subscription's
     * listener.
     */
    synchronized void unregister() {
        active = false;
        if (registeredListener != null) {
            NotificationEvents.removeListener(registeredListener);
            registeredListener = null;
        }
    }

    boolean isRegistered() {
        return registeredListener != null;
    }

    private void onEvent() {
        // The listener list is a snapshot (CopyOnWriteArrayList): an event
        // already in flight may still reach us after unregister(). The
        // active flag is the authoritative guard; the queued runnable
        // re-checks it so callbacks queued before logout cannot touch a
        // disposed controller.
        if (!active) return;
        dispatcher.accept(() -> {
            if (active) onBadgeRefresh.run();
        });
    }
}
