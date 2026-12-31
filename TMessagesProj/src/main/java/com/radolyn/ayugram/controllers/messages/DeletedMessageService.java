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

package com.radolyn.ayugram.controllers.messages;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuSaveExclusions;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.DeletedMessage;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.database.entities.DeletedMessageReaction;
import com.radolyn.ayugram.utils.AyuLocalDatabaseUtils;
import com.radolyn.ayugram.utils.AyuMessageKey;
import com.radolyn.ayugram.utils.AyuMessageSnapshots;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;

import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.List;

public class DeletedMessageService {

    private final AyuMessagesController controller;

    public DeletedMessageService(AyuMessagesController controller) {
        this.controller = controller;
    }

    public void onMessageDeleted(SaveMessageRequest prefs) {
        var snapshot = prefs.snapshot();
        if (snapshot == null) {
            return;
        }
        controller.executeForMessage(snapshot.getDialogId(), snapshot.getMessageId(), () -> {
            if (AyuMessageSnapshots.deletions.isPurge(new AyuMessageKey(controller.getCurrentAccount(), snapshot.getDialogId(), snapshot.getMessageId()))
                    || !validateForSave(snapshot) || messageExists(snapshot)) {
                return;
            }
            saveDeletedMessage(snapshot);
        }, "saveDeletedMessage");
    }

    private boolean validateForSave(SaveMessageRequest prefs) {
        try {
            if (prefs.getMessage() == null) {
                AyuLog.e("onMessageDeleted: message is null");
                return false;
            }

            var msgOwner = prefs.getMessage();
            if (msgOwner.id < 0 && (!DialogObject.isEncryptedDialog(prefs.getDialogId())
                    || msgOwner.send_state != MessageObject.MESSAGE_SEND_STATE_SENT)) {
                AyuLog.e("onMessageDeleted: message was not sent");
                return false;
            }

            if (!AyuSaveExclusions.saveDeletedMessageFor(controller.getCurrentAccount(), prefs.getDialogId(), MessageObject.getFromChatId(msgOwner))) {
                AyuLog.e("onMessageDeleted: saveDeletedMessageFor is false");
                return false;
            }

            if (msgOwner instanceof TLRPC.TL_messageService || msgOwner instanceof TLRPC.TL_messageEmpty) {
                AyuLog.e("onMessageDeleted: message is empty");
                return false;
            }

            return true;
        } catch (Throwable e) {
            AyuLog.e("onMessageDeleted", e);
            return false;
        }
    }

    private long resolveTopicId(SaveMessageRequest prefs) {
        long topicId = prefs.getTopicId();
        if (topicId == 0 && controller.getMessagesControllerInternal().isMonoForum(prefs.getDialogId())) {
            topicId = prefs.getMonoForumTopicId();
        }
        return topicId;
    }

    private boolean messageExists(SaveMessageRequest prefs) {
        return AyuData.getDeletedMessageDao().exists(
                controller.getUserId(),
                prefs.getDialogId(),
                resolveTopicId(prefs),
                prefs.getMessageId()
        );
    }

    void saveDeletedMessage(SaveMessageRequest prefs) {
        var deletedMessage = new DeletedMessage();
        deletedMessage.userId = controller.getUserId();
        deletedMessage.dialogId = prefs.getDialogId();
        deletedMessage.messageId = prefs.getMessageId();
        deletedMessage.entityCreateDate = prefs.getRequestCatchTime();

        var msg = prefs.getMessage();

        controller.getAyuMapperInternal().map(prefs, deletedMessage);
        try {
            controller.getAyuMapperInternal().mapMedia(prefs, deletedMessage, true);
        } catch (Throwable e) {
            AyuLog.e("saveDeletedMessage.mapMedia", e);
        }

        var fakeMsgId = AyuData.getDeletedMessageDao().insert(deletedMessage);

        controller.updateLastMessage(prefs.getDialogId(), resolveTopicId(prefs), msg);

        if (msg.reactions != null) {
            processDeletedReactions(fakeMsgId, msg.reactions);
        }
    }

    private void processDeletedReactions(long fakeMessageId, TLGen_MessageReactions reactions) {
        for (var reaction : reactions.results) {
            if (reaction.reaction instanceof TLRPC.TL_reactionEmpty) {
                continue;
            }

            var deletedReaction = new DeletedMessageReaction();
            deletedReaction.deletedMessageId = fakeMessageId;
            deletedReaction.count = reaction.count;
            deletedReaction.selfSelected = reaction.chosen;

            if (reaction.reaction instanceof TLRPC.TL_reactionEmoji emojiReaction) {
                deletedReaction.emoticon = emojiReaction.emoticon;
            } else if (reaction.reaction instanceof TLRPC.TL_reactionCustomEmoji customEmojiReaction) {
                deletedReaction.documentId = customEmojiReaction.document_id;
                deletedReaction.isCustom = true;
            } else if (reaction.reaction instanceof TLRPC.TL_reactionPaid) {
                deletedReaction.isPaid = true;
            } else {
                continue;
            }

            AyuData.getDeletedMessageDao().insertReaction(deletedReaction);
        }
    }

    public void onHistoryFlushed(TLGen_Dialog dialog, int maxId, Runnable callback) {
        if (dialog == null) {
            return;
        }

        var storage = MessagesStorage.getInstance(controller.getCurrentAccount());
        storage.getStorageQueue().postRunnable(() -> saveHistory(dialog, maxId, callback));
    }

    private void saveHistory(TLGen_Dialog dialog, int maxId, Runnable callback) {
        var storage = MessagesStorage.getInstance(controller.getCurrentAccount());
        var requests = new ArrayList<SaveMessageRequest>();
        try (var it = AyuLocalDatabaseUtils.iterateThroughMessages(controller.getCurrentAccount(),
                "SELECT data FROM messages_v2 WHERE uid = " + dialog.id + " AND mid <= " + maxId +
                " UNION ALL SELECT t.data FROM messages_topics t WHERE t.uid = " + dialog.id + " AND t.mid <= " + maxId +
                " AND NOT EXISTS (SELECT 1 FROM messages_v2 m WHERE m.uid = t.uid AND m.mid = t.mid)")) {
            while (it.hasNext()) {
                var message = it.next();
                var prefs = storage.loadAyuSnapshotInternal(dialog.id, message.id, 0);
                if (prefs != null) {
                    requests.add(prefs);
                }
            }
        }
        if (requests.isEmpty()) {
            controller.executeAsync(callback, "saveHistory");
            return;
        }
        var remaining = new AtomicInteger(requests.size());
        for (var prefs : requests) {
            controller.executeForMessage(prefs.getDialogId(), prefs.getMessageId(), () -> {
                try {
                    if (validateForSave(prefs) && !messageExists(prefs)
                            && !AyuMessageSnapshots.deletions.isPurge(new AyuMessageKey(controller.getCurrentAccount(), prefs.getDialogId(), prefs.getMessageId()))) {
                        saveDeletedMessage(prefs);
                    }
                } finally {
                    if (remaining.decrementAndGet() == 0) {
                        callback.run();
                    }
                }
            }, "saveHistory");
        }
    }

    public DeletedMessageFull getMessage(long dialogId, int messageId) {
        return AyuData.getDeletedMessageDao().getMessage(controller.getUserId(), dialogId, messageId);
    }

    public List<DeletedMessageFull> getMessagesByIds(long dialogId, List<Integer> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return AyuData.getDeletedMessageDao().getMessagesByIds(controller.getUserId(), dialogId, messageIds);
    }

    public List<DeletedMessageFull> getMessages(long dialogId, long topicId, int startId, int endId) {
        if (topicId == 0) {
            return AyuData.getDeletedMessageDao().getMessagesTopicless(
                    controller.getUserId(),
                    dialogId,
                    startId,
                    endId
            );
        }

        return AyuData.getDeletedMessageDao().getMessagesForTopic(
                controller.getUserId(),
                dialogId,
                topicId,
                startId,
                endId
        );
    }

    public List<DeletedMessageFull> getMessagesByDate(long dialogId, long topicId, int startDate, int endDate) {
        if (topicId == 0) {
            return AyuData.getDeletedMessageDao().getMessagesTopiclessByDate(
                    controller.getUserId(),
                    dialogId,
                    startDate,
                    endDate
            );
        }

        return AyuData.getDeletedMessageDao().getMessagesForTopicByDate(
                controller.getUserId(),
                dialogId,
                topicId,
                startDate,
                endDate
        );
    }

    public List<DeletedMessageFull> getMessagesForScroll(long dialogId, long topicId, String searchQuery, long fromId, int beforeId, int limit) {
        if (TextUtils.isEmpty(searchQuery)) {
            searchQuery = "";
        }
        if (topicId == 0) {
            return AyuData.getDeletedMessageDao().getMessagesForScrollTopicless(
                    controller.getUserId(),
                    dialogId,
                    searchQuery,
                    fromId,
                    beforeId,
                    limit
            );
        }

        return AyuData.getDeletedMessageDao().getMessagesForScrollForTopic(
                controller.getUserId(),
                dialogId,
                topicId,
                searchQuery,
                fromId,
                beforeId,
                limit
        );
    }

    public List<DeletedMessageFull> searchMessages(long dialogId, long topicId, String query, int beforeDate, int beforeId, int limit) {
        return AyuData.getDeletedMessageDao().searchMessages(controller.getUserId(), dialogId, topicId, escapeLike(query), beforeDate, beforeId, limit);
    }

    public int countSearchMessages(long dialogId, long topicId, String query) {
        return AyuData.getDeletedMessageDao().countSearchMessages(controller.getUserId(), dialogId, topicId, escapeLike(query));
    }

    public List<DeletedMessageFull> getMessagesForFeed(String searchQuery, long fromId, int beforeDate, long beforeDialogId, int beforeId, int limit) {
        return AyuData.getDeletedMessageDao().getMessagesForFeed(
                controller.getUserId(),
                TextUtils.isEmpty(searchQuery) ? "" : escapeLike(searchQuery),
                fromId,
                beforeDate,
                beforeDialogId,
                beforeId,
                limit
        );
    }

    public int getDeletedCountForAllDialogs(String searchQuery, long fromId) {
        return AyuData.getDeletedMessageDao().getDeletedCountForAllDialogs(
                controller.getUserId(),
                TextUtils.isEmpty(searchQuery) ? "" : escapeLike(searchQuery),
                fromId
        );
    }

    public List<Long> getSenders(long dialogId, long topicId) {
        return AyuData.getDeletedMessageDao().getSenders(controller.getUserId(), dialogId, topicId);
    }

    public List<Long> getSendersForAllDialogs() {
        return AyuData.getDeletedMessageDao().getSendersForAllDialogs(controller.getUserId());
    }

    private static String escapeLike(String query) {
        return query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public int getDeletedCount(long dialogId, long topicId, String searchQuery, long fromId) {
        if (TextUtils.isEmpty(searchQuery)) {
            searchQuery = "";
        }
        if (topicId == 0) {
            return AyuData.getDeletedMessageDao().getDeletedCountTopicless(
                    controller.getUserId(),
                    dialogId,
                    searchQuery,
                    fromId
            );
        }

        return AyuData.getDeletedMessageDao().getDeletedCountForTopic(
                controller.getUserId(),
                dialogId,
                topicId,
                searchQuery,
                fromId
        );
    }

    boolean deleteMessage(long dialogId, int messageId) {
        var msg = getMessage(dialogId, messageId);
        if (msg == null) {
            return false;
        }

        AyuData.getDeletedMessageDao().delete(controller.getUserId(), dialogId, messageId);

        AttachmentsCacheManager.deleteUnreferencedMedia(msg.message.mediaPath);

        return true;
    }

    public void clearDeletedFromDialog(long dialogId, long mergeDialogId, Long topicId) {
        controller.getLastMessages().remove(dialogId);
        controller.removeTopicMessages(dialogId);

        boolean hasMerge = mergeDialogId != 0 && mergeDialogId != dialogId;
        if (hasMerge) {
            controller.getLastMessages().remove(mergeDialogId);
            controller.removeTopicMessages(mergeDialogId);
        }

        controller.executeAsync(() -> {
            clearDialogRowsAndMedia(dialogId, topicId);

            if (hasMerge) {
                clearDialogRowsAndMedia(mergeDialogId, topicId);
                clearDialogRowsAndMedia(mergeDialogId, null);
            }
        }, "clearDeletedFromDialog");
    }

    private void clearDialogRowsAndMedia(long dialogId, Long topicId) {
        var mediaPaths = AyuData.getDeletedMessageDao().getMediaPathsForDialog(controller.getUserId(), dialogId, topicId);
        AyuData.getDeletedMessageDao().clearForDialog(controller.getUserId(), dialogId, topicId);

        for (var mediaPath : mediaPaths) {
            AttachmentsCacheManager.deleteUnreferencedMedia(mediaPath);
        }
    }
}
