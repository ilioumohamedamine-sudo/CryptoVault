package com.cryptovault.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Application-level notification change signal. Producers and the
 * NotificationService fire {@link #changed()} after any mutation or
 * insertion; UI listeners (e.g. the header unread badge) refresh once —
 * no polling, no per-controller DAO queries.
 *
 * Listeners are app-lifetime singletons registered by the shell
 * controller; {@link #removeListener} exists for correctness and tests.
 */
public final class NotificationEvents {

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private NotificationEvents() {
    }

    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Runnable listener) {
        LISTENERS.remove(listener);
    }

    /** Notify all listeners. Listener exceptions are isolated. */
    public static void changed() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
                // A broken listener must never break the producer.
            }
        }
    }

    /** Test hook: drop all listeners. */
    public static void clearListeners() {
        LISTENERS.clear();
    }
}
