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

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;

import java.util.ArrayList;

public class MessageSendWaiter extends SyncWaiter {
    private final ArrayList<Integer> alreadySent;
    private final ArrayList<Integer> initialSendingIds;
    private final ArrayList<Integer> sendingIds;
    public int sendingId;
    private long dialogId;
    private boolean baselineReady;

    public MessageSendWaiter(int currentAccount) {
        super(currentAccount);

        alreadySent = new ArrayList<>();
        initialSendingIds = new ArrayList<>();
        sendingIds = new ArrayList<>();

        notifications.add(NotificationCenter.messageReceivedByServer);
        notifications.add(NotificationCenter.messageSendError);
        notifications.add(NotificationCenter.messagesDeleted);
    }

    public void prepare(long dialogId) {
        if (dialogId == 0) {
            dialogId = UserConfig.getInstance(currentAccount).getClientUserId();
        }
        this.dialogId = dialogId;

        var helper = SendMessagesHelper.getInstance(currentAccount);
        var ids = helper.getSendingMessageIds(dialogId);

        synchronized (this) {
            initialSendingIds.clear();
            initialSendingIds.addAll(ids);
            sendingIds.clear();
            alreadySent.clear();
            sendingId = 0;
            baselineReady = true;
        }
    }

    public void trySetSendingId(long dialogId) {
        trySetSendingIds(dialogId, 1);
    }

    public void trySetSendingIds(long dialogId, int expectedCount) {
        if (dialogId == 0) {
            dialogId = UserConfig.getInstance(currentAccount).getClientUserId();
        }
        this.dialogId = dialogId;

        if (expectedCount <= 0) {
            unsubscribe();
            return;
        }

        synchronized (this) {
            if (!baselineReady) {
                baselineReady = true;
            }
        }

        var helper = SendMessagesHelper.getInstance(currentAccount);
        var time = System.currentTimeMillis();

        ArrayList<Integer> newSendingIds;
        while (true) {
            try {
                newSendingIds = getNewSendingIds(helper.getSendingMessageIds(dialogId));
            } catch (Exception e) {
                newSendingIds = new ArrayList<>();
            }

            if (newSendingIds.size() >= expectedCount) {
                setSendingIds(newSendingIds);
                return;
            }

            if (System.currentTimeMillis() - time > 3500) {
                unsubscribe();
                return;
            }

            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                unsubscribe();
                return;
            }
        }
    }

    private ArrayList<Integer> getNewSendingIds(ArrayList<Integer> currentIds) {
        var result = new ArrayList<Integer>();

        synchronized (this) {
            for (var id : currentIds) {
                if (!initialSendingIds.contains(id) && !result.contains(id)) {
                    result.add(id);
                }
            }

            for (var id : alreadySent) {
                if (!initialSendingIds.contains(id) && !result.contains(id)) {
                    result.add(id);
                }
            }
        }

        return result;
    }

    private void setSendingIds(ArrayList<Integer> ids) {
        boolean complete;

        synchronized (this) {
            sendingIds.clear();
            sendingIds.addAll(ids);
            sendingId = sendingIds.isEmpty() ? 0 : sendingIds.get(0);

            for (var id : alreadySent) {
                sendingIds.remove(Integer.valueOf(id));
            }

            complete = sendingIds.isEmpty();
        }

        if (complete) {
            unsubscribe();
        }
    }

    private void markSent(int msgId) {
        boolean complete;

        synchronized (this) {
            if (sendingIds.isEmpty()) {
                if (!alreadySent.contains(msgId)) {
                    alreadySent.add(msgId);
                }
                return;
            }

            sendingIds.remove(Integer.valueOf(msgId));
            complete = sendingIds.isEmpty();
        }

        if (complete) {
            unsubscribe();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messageReceivedByServer || id == NotificationCenter.messageSendError) {
            if (id == NotificationCenter.messageReceivedByServer && args.length > 3) {
                var eventDialogId = ((Number) args[3]).longValue();
                if (eventDialogId != 0 && dialogId != 0 && Math.abs(eventDialogId) != Math.abs(dialogId)) {
                    return;
                }
            }

            var msgId = (Integer) args[0];

            markSent(msgId);
        } else if (id == NotificationCenter.messagesDeleted) {
            var messageIds = (ArrayList<Integer>) args[0];
            var dialogId = ((Number) args[1]).longValue();
            if (Math.abs(dialogId) == Math.abs(this.dialogId) || dialogId == 0 || this.dialogId == 0) {
                for (var messageId : messageIds) {
                    markSent(messageId);
                }
            }
        }
    }
}
