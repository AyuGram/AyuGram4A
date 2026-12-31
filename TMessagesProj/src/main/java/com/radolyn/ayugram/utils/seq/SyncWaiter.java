/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.utils.seq;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public abstract class SyncWaiter implements NotificationCenter.NotificationCenterDelegate {

    protected final ArrayList<Integer> notifications;
    protected final CountDownLatch latch;
    protected final int currentAccount;
    private final Object subscriptionLock = new Object();
    private boolean subscribed;
    private boolean unsubscribed;

    public SyncWaiter(int currentAccount) {
        this.currentAccount = currentAccount;
        this.notifications = new ArrayList<>();

        latch = new CountDownLatch(1);
    }

    public void subscribe() {
        if (notifications.isEmpty()) {
            throw new IllegalStateException("NO NOTIFICATIONS SPECIFIED");
        }

        synchronized (subscriptionLock) {
            if (subscribed || unsubscribed) {
                return;
            }
            subscribed = true;
        }

        if (Thread.currentThread() != ApplicationLoader.applicationHandler.getLooper().getThread()) {
            var subscribeLatch = new CountDownLatch(1);

            AndroidUtilities.runOnUIThread(() -> {
                synchronized (subscriptionLock) {
                    if (unsubscribed) {
                        subscribeLatch.countDown();
                        return;
                    }
                }

                for (var notification : notifications) {
                    NotificationCenter.getInstance(currentAccount).addObserver(this, notification);
                }

                subscribeLatch.countDown();
            });

            try {
                subscribeLatch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                unsubscribe();
            }
        } else {
            synchronized (subscriptionLock) {
                if (unsubscribed) {
                    return;
                }
            }

            for (var notification : notifications) {
                NotificationCenter.getInstance(currentAccount).addObserver(this, notification);
            }
        }
    }

    protected void unsubscribe() {
        synchronized (subscriptionLock) {
            if (unsubscribed) {
                latch.countDown();
                return;
            }
            unsubscribed = true;
        }

        if (subscribed) {
            if (Thread.currentThread() != ApplicationLoader.applicationHandler.getLooper().getThread()) {
                AndroidUtilities.runOnUIThread(this::removeObservers);
            } else {
                removeObservers();
            }
        }

        latch.countDown();
    }

    private void removeObservers() {
        for (var notification : notifications) {
            NotificationCenter.getInstance(currentAccount).removeObserver(this, notification);
        }
    }

    public boolean await() {
        try {
            var completed = latch.await(300, TimeUnit.SECONDS);
            if (!completed) {
                unsubscribe();
            }
            return completed;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            unsubscribe();
            return false;
        }
    }
}
