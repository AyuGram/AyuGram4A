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

package com.radolyn.ayugram.utils;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.controllers.AyuGhostController;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tlgen.*;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class AyuWorker {
    private static final long LAST_SEEN_FETCH_DELAY_MS = 100L;
    private static final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private static final ConcurrentHashMap<Integer, AtomicBoolean> needOffline = new ConcurrentHashMap<>();
    private static ScheduledFuture<?> scheduledTask;

    static {
        for (int id = 0; id < UserConfig.MAX_ACCOUNT_COUNT; id++) {
            needOffline.put(id, new AtomicBoolean(false));
        }
    }

    public static synchronized void run() {
        if (scheduledTask != null && !scheduledTask.isDone()) {
            scheduledTask.cancel(false);
        }
        scheduledTask = scheduler.schedule(AyuWorker::runOnce, 1500, TimeUnit.MILLISECONDS);
    }

    private static void runOnce() {
        try {
            for (int id = 0; id < UserConfig.MAX_ACCOUNT_COUNT; id++) {
                var instance = UserConfig.getInstance(id);
                if (instance.isClientActivated()) {
                    if (shouldSendOffline(id)) {
                        int finalId = id;
                        sendOffline(id, () -> notifyLastSeenPillFetch(finalId));
                    }
                }
            }
        } catch (Throwable e) {
            AyuLog.e(e);
        }
    }

    private static boolean shouldSendOffline(int accountId) {
        if (!AyuGhostController.getInstance(accountId).isSendOfflinePacketAfterOnline()) {
            return false;
        }
        var res = needOffline.get(accountId);
        return res != null && res.getAndSet(false);
    }

    private static void sendOffline(int accountId, Runnable onComplete) {
        TLMethod_account_updateStatus req = new TLMethod_account_updateStatus();
        req.offline = true;

        ConnectionsManager.getInstance(accountId).sendRequest(req, (response, error) -> {
            if (error == null) {
                AndroidUtilities.runOnUIThread(() -> AyuGhostController.getInstance(accountId).onOfflineSent(), LAST_SEEN_FETCH_DELAY_MS);
            }
            if (onComplete != null) {
                onComplete.run();
            }
        });
    }

    private static void notifyLastSeenPillUpdate(int accountId) {
        NotificationCenter.getGlobalInstance().postNotificationNameOnUIThread(AyuConstants.LAST_SEEN_PILL_UPDATE, accountId, false);
    }

    private static void notifyLastSeenPillFetch(int accountId) {
        AndroidUtilities.runOnUIThread(() ->
                        NotificationCenter.getGlobalInstance().postNotificationName(AyuConstants.LAST_SEEN_PILL_FETCH, accountId),
                LAST_SEEN_FETCH_DELAY_MS
        );
    }

    public static void requestLastSeenUpdate(int accountId) {
        if (!AyuGhostController.getInstance(accountId).isSendOfflinePacketAfterOnline()) {
            notifyLastSeenPillFetch(accountId);
            return;
        }

        if (shouldSendOffline(accountId)) {
            sendOffline(accountId, () -> notifyLastSeenPillFetch(accountId));
            return;
        }

        notifyLastSeenPillFetch(accountId);
    }

    public static synchronized void setOnline(int currentAccount, boolean isOnline) {
        var state = needOffline.get(currentAccount);
        if (state != null) {
            state.set(isOnline);
        }
        if (isOnline && AyuGhostController.getInstance(currentAccount).isSendOfflinePacketAfterOnline()) {
            run();
        }
        notifyLastSeenPillUpdate(currentAccount);
    }

    public static void shutdown() {
        scheduler.shutdown();
    }
}
