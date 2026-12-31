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
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.controllers.messages.SaveMessageRequest;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

public final class AyuMessageSnapshots {
    public static final AyuDeletionRegistry<SaveMessageRequest> deletions =
            new AyuDeletionRegistry<>(() -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), TimeUnit.DAYS.toMillis(7));

    public static void registerDeletion(int accountId, TLRPC.Message message, long dialogId, int messageId, boolean purge) {
        SaveMessageRequest snapshot = null;
        if (!purge) {
            var copy = AyuMessageSnapshot.copyMessage(message);
            if (copy == null) {
                return;
            }
            copy.id = messageId;
            copy.dialog_id = dialogId;
            snapshot = new SaveMessageRequest(accountId, copy);
        }
        deletions.register(new AyuMessageKey(accountId, dialogId, messageId),
                message.peer_id != null && message.peer_id.channel_id != 0,
                purge ? AyuDeletionRegistry.Intent.PURGE : AyuDeletionRegistry.Intent.SAVE, snapshot);
    }

    public static void deleteLocal(int accountId, long dialogId, ArrayList<Integer> ids, ArrayList<Long> randoms, boolean enabled) {
        var messageIds = ids == null ? new ArrayList<Integer>() : new ArrayList<>(ids);
        var randomIds = randoms == null ? new ArrayList<Long>() : new ArrayList<>(randoms);
        if (!enabled) {
            for (int id : messageIds) {
                deletions.remove(new AyuMessageKey(accountId, dialogId, id));
            }
            return;
        }
        var storage = MessagesStorage.getInstance(accountId);
        storage.getStorageQueue().postRunnable(() -> {
            for (int id : messageIds) {
                deleteLocalInternal(accountId, dialogId, id);
            }
            var resolved = AyuLocalDatabaseUtils.getMessageIdsByRandomIdsInternal(accountId, randomIds);
            for (int i = 0; i < resolved.size(); i++) {
                for (int id : resolved.valueAt(i)) {
                    deleteLocalInternal(accountId, resolved.keyAt(i), id);
                }
            }
        });
    }

    public static void deleteLocalInternal(int accountId, long dialogId, int messageId) {
        var key = new AyuMessageKey(accountId, dialogId, messageId);
        var deletion = deletions.takeLocal(key);
        if (deletion == null) {
            var snapshot = MessagesStorage.getInstance(accountId).loadAyuSnapshotInternal(dialogId, messageId, 0);
            if (snapshot == null) {
                return;
            }
            key = new AyuMessageKey(accountId, snapshot.getDialogId(), messageId);
            deletion = deletions.takeLocalOrRegister(key,
                    snapshot.getMessage().peer_id != null && snapshot.getMessage().peer_id.channel_id != 0, snapshot);
        }
        if (!deletion.first()) {
            return;
        }
        if (deletion.intent() == AyuDeletionRegistry.Intent.PURGE) {
            AyuMessagesController.getInstance(accountId).purgeMessage(deletion.key().dialogId(), messageId);
        } else if (deletion.snapshot() != null) {
            saveDeleted(accountId, deletion.snapshot(), 0);
        }
    }

    public static void deleteServer(int accountId, long dialogId, int messageId, SaveMessageRequest sameBatch, int date, boolean notificationFallback) {
        var storage = MessagesStorage.getInstance(accountId);
        storage.loadAyuSnapshot(dialogId, messageId, 0, stored -> {
            if (deletions.suppressServer(accountId, dialogId, messageId)) {
                return;
            }
            var snapshot = sameBatch != null ? sameBatch : stored;
            if (snapshot != null) {
                saveDeleted(accountId, snapshot, date);
            } else if (notificationFallback) {
                NotificationsController.getInstance(accountId).loadAyuSnapshot(dialogId, messageId, fallback -> {
                    if (fallback != null && !deletions.suppressServer(accountId, fallback.getDialogId(), messageId)) {
                        saveDeleted(accountId, fallback, date);
                    }
                });
            }
        });
    }

    private static void saveDeleted(int accountId, SaveMessageRequest snapshot, int date) {
        snapshot.setRequestCatchTime(date);
        AyuMessagesController.getInstance(accountId).onMessageDeleted(snapshot);
        AndroidUtilities.runOnUIThread(() -> {
            var ids = new ArrayList<Integer>();
            ids.add(snapshot.getMessageId());
            NotificationCenter.getInstance(accountId).postNotificationName(AyuConstants.MESSAGES_DELETED_NOTIFICATION, snapshot.getDialogId(), ids);
        });
    }
}
