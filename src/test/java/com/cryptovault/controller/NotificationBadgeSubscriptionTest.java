package com.cryptovault.controller;

import com.cryptovault.service.NotificationEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lifecycle tests for {@link NotificationBadgeSubscription} — the seam
 * that binds the shell's unread badge to {@link NotificationEvents}.
 * The dispatcher is injected so queued JavaFX callbacks can be inspected
 * and flushed deterministically without a running toolkit.
 */
class NotificationBadgeSubscriptionTest {

    private final List<Runnable> fxQueue = new ArrayList<>();

    @BeforeEach
    void setUp() {
        NotificationEvents.clearListeners();
    }

    @AfterEach
    void tearDown() {
        NotificationEvents.clearListeners();
    }

    private NotificationBadgeSubscription subscription(AtomicInteger counter) {
        return new NotificationBadgeSubscription(counter::incrementAndGet, fxQueue::add);
    }

    private void flushFxQueue() {
        List<Runnable> pending = new ArrayList<>(fxQueue);
        fxQueue.clear();
        pending.forEach(Runnable::run);
    }

    @Test
    void registeredListenerReceivesEvents() {
        AtomicInteger counter = new AtomicInteger();
        NotificationBadgeSubscription sub = subscription(counter);

        sub.register();
        assertTrue(sub.isRegistered());

        NotificationEvents.changed();
        assertEquals(1, fxQueue.size());
        flushFxQueue();
        assertEquals(1, counter.get());
    }

    @Test
    void unregisterRemovesListenerAndStopsEvents() {
        AtomicInteger counter = new AtomicInteger();
        NotificationBadgeSubscription sub = subscription(counter);
        sub.register();

        sub.unregister();
        assertFalse(sub.isRegistered());

        NotificationEvents.changed();
        assertTrue(fxQueue.isEmpty());
        flushFxQueue();
        assertEquals(0, counter.get());
    }

    @Test
    void repeatedRegisterDoesNotDuplicate() {
        AtomicInteger counter = new AtomicInteger();
        NotificationBadgeSubscription sub = subscription(counter);

        sub.register();
        sub.register();
        sub.register();

        NotificationEvents.changed();
        assertEquals(1, fxQueue.size()); // exactly one queued callback
        flushFxQueue();
        assertEquals(1, counter.get());
    }

    @Test
    void repeatedUnregisterIsSafe() {
        NotificationBadgeSubscription sub = subscription(new AtomicInteger());
        sub.register();

        sub.unregister();
        sub.unregister();
        sub.unregister(); // never registered twice, never throws
        assertFalse(sub.isRegistered());

        // unregister on a never-registered instance is also safe
        new NotificationBadgeSubscription(() -> { }, fxQueue::add).unregister();
    }

    @Test
    void unregisterOnlyRemovesOwnListener() {
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        NotificationBadgeSubscription subA = subscription(a);
        NotificationBadgeSubscription subB = subscription(b);

        subA.register();
        subB.register();
        subA.unregister(); // must not disturb subB

        NotificationEvents.changed();
        flushFxQueue();
        assertEquals(0, a.get());
        assertEquals(1, b.get());
    }

    @Test
    void loginLogoutLoginLifecycle() {
        // Simulates: login (sub1) → logout (unregister) → login (sub2).
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        NotificationBadgeSubscription login1 = subscription(first);
        NotificationBadgeSubscription login2 = subscription(second);

        login1.register();
        NotificationEvents.changed();
        flushFxQueue();
        assertEquals(1, first.get());

        login1.unregister(); // logout
        login2.register();    // second login — fresh subscription

        NotificationEvents.changed();
        flushFxQueue();
        assertEquals(1, first.get(),  "old controller must not receive events");
        assertEquals(1, second.get(), "new controller receives events normally");
        assertTrue(login1.isRegistered() == false);
        assertTrue(login2.isRegistered());
    }

    @Test
    void queuedCallbackCannotUpdateDisposedController() {
        AtomicInteger counter = new AtomicInteger();
        NotificationBadgeSubscription sub = subscription(counter);
        sub.register();

        NotificationEvents.changed();           // callback queued on FX thread
        assertEquals(1, fxQueue.size());

        sub.unregister();                        // logout before FX drains
        flushFxQueue();                          // stale callback runs late

        assertEquals(0, counter.get(),
                "callback queued before logout must not update disposed UI");
    }

    @Test
    void inFlightEventAfterUnregisterIsIgnored() {
        // CopyOnWriteArrayList dispatches over a snapshot: if unregister()
        // runs while changed() is mid-iteration, the removed listener is
        // still invoked once for that event. The active flag must suppress
        // it. Deterministic setup: a saboteur listener registered BEFORE
        // the subscription's listener unregisters it during the same
        // dispatch, so the subscription's listener fires afterwards from
        // the stale snapshot.
        AtomicInteger counter = new AtomicInteger();
        NotificationBadgeSubscription sub = subscription(counter);

        final NotificationBadgeSubscription[] holder = new NotificationBadgeSubscription[1];
        // Saboteur runs first in the dispatch snapshot and unregisters the
        // subscription before its own listener is invoked.
        NotificationEvents.addListener(() -> holder[0].unregister());
        sub.register();
        holder[0] = sub;

        NotificationEvents.changed(); // saboteur unregisters mid-dispatch
        assertFalse(sub.isRegistered());
        flushFxQueue();                 // nothing may have been queued
        assertEquals(0, counter.get());
        assertTrue(fxQueue.isEmpty());
    }

    @Test
    void noAuthenticatedServiceCallAfterLogout() {
        // Mirrors MainController wiring: the badge callback is guarded by
        // currentUser != null and only runs while the subscription is
        // active. After unregister (logout), neither queued nor future
        // callbacks may invoke the refresh — hence no unauthenticated
        // unreadCount() call can occur.
        AtomicInteger refreshes = new AtomicInteger();
        boolean[] authenticated = {true};
        NotificationBadgeSubscription sub = new NotificationBadgeSubscription(
                () -> { if (authenticated[0]) refreshes.incrementAndGet(); },
                fxQueue::add);
        sub.register();

        authenticated[0] = false; // SessionManager.logout() equivalent
        sub.unregister();

        NotificationEvents.changed();
        flushFxQueue();
        assertEquals(0, refreshes.get());
    }

    @Test
    void newSubscriptionReceivesEventsAfterOldOneRemoved() {
        AtomicInteger oldCounter = new AtomicInteger();
        AtomicInteger newCounter = new AtomicInteger();
        NotificationBadgeSubscription oldSub = subscription(oldCounter);
        NotificationBadgeSubscription newSub = subscription(newCounter);

        oldSub.register();
        oldSub.unregister();
        newSub.register();

        // Multiple events — new subscription tracks every one, exactly once.
        NotificationEvents.changed();
        NotificationEvents.changed();
        NotificationEvents.changed();
        flushFxQueue();

        assertEquals(0, oldCounter.get());
        assertEquals(3, newCounter.get());
    }
}
