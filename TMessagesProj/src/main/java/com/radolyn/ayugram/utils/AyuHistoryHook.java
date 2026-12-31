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

import android.text.TextUtils;
import android.util.SparseArray;

import androidx.collection.LongSparseArray;
import androidx.core.util.Pair;

import com.exteragram.messenger.badges.BadgesController;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuMapper;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.AyuMessageBase;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;

import org.jetbrains.annotations.NotNull;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ChatActivity;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public class AyuHistoryHook {
    private static final SparseArray<WeakReference<ChatActivity>> instances = new SparseArray<>();

    public synchronized static void setInstance(ChatActivity activity) {
        for (int i = instances.size() - 1; i >= 0; i--) {
            var key = instances.keyAt(i);
            var value = instances.valueAt(i).get();
            if (value == null || value == activity && key != activity.getClassGuid()) {
                instances.removeAt(i);
            }
        }
        instances.put(activity.getClassGuid(), new WeakReference<>(activity));
    }

    public synchronized static void removeInstance(ChatActivity activity) {
        instances.remove(activity.getClassGuid());
        for (var pages : activity.ayuHistoryPending) {
            Arrays.fill(pages, null);
        }
    }

    public static boolean canShowDeletedPreview(MessageObject message) {
        return canShowDeletedPreview(message, 0);
    }

    public static boolean canShowDeletedPreview(MessageObject message, long topicId) {
        if (message == null || message.messageOwner == null) {
            return false;
        }
        if (AyuConfig.getDisableHook()) {
            return false;
        }
        if (message.messageOwner instanceof TLRPC.TL_messageService || message.messageOwner instanceof TLRPC.TL_messageEmpty) {
            return false;
        }
        return needHook(message.getDialogId(), topicId);
    }

    public static boolean needHook(long dialogId, long topicId) {
        // AyuGram Chat, offtop
        if (dialogId == -1905581924) {
            return topicId == 1;
        }

        return !BadgesController.INSTANCE.isExtera(Math.abs(dialogId));
    }

    static synchronized ChatActivity getActivity(int classGuid) {
        var activity = instances.get(classGuid);
        return activity == null ? null : activity.get();
    }

    public static AyuHistoryPage doHook(int currentAccount, ArrayList<MessageObject> loadedMessages, TLGen_messages_Messages messagesRes, int resCount, long dialogIdUnused, long mergeDialogId, int count, int max_id, int offset_date, boolean isCache, int classGuid,
                              int first_unread, int last_message_id, int unread_count, int last_date, int load_type, boolean isEnd, int mode, long threadMessageId, int loadIndex, boolean queryFromServer, int mentionsCount, boolean needProcess, boolean isTopic) {
        if (AyuConfig.getDisableHook()) {
            return null;
        }
        if (!needProcess) {
            return null;
        }
        if (!isSupportedMode(mode)) {
            return null;
        }

        var targetFragment = getActivity(classGuid);
        if (targetFragment == null) {
            return null;
        }

        var fragmentDialogId = targetFragment.getDialogId();
        var fragmentMergeDialogId = targetFragment.getMergeDialogId();
        var primaryDialogLoad = fragmentDialogId == dialogIdUnused;
        var mergedDialogLoad = fragmentMergeDialogId != 0 && fragmentMergeDialogId == dialogIdUnused;
        if ((!primaryDialogLoad && !mergedDialogLoad) || targetFragment.getChatMode() != mode || targetFragment.isTopic != isTopic) {
            return null;
        }

        if (targetFragment.isComments || (!isTopic && targetFragment.isThreadChat())) {
            return null;
        }

        var dialogId = dialogIdUnused;
        var topicId = mergedDialogLoad ? 0 : targetFragment.getAyuDeletedMessagesTopicId();
        var effectiveMergeDialogId = mergedDialogLoad ? 0 : mergeDialogId;

        if (!needHook(dialogId, topicId)) {
            return null;
        }

        var existingMessagesDict = targetFragment.willClearMessagesOnLoad(loadIndex) ? null : targetFragment.messagesDict;
        var existingMessages = existingMessagesDict == null ? new ArrayList<MessageObject>() : targetFragment.messages;
        var isSecretChat = targetFragment.isSecretChat();

        int minVal = isSecretChat ? Integer.MAX_VALUE : 0;
        int maxVal = isSecretChat ? Integer.MIN_VALUE : MessageObject.ephemeralMessageIdPack(0) - 1;

        int startId = minVal; // top message (startId < endId)
        // ...deleted messages
        int endId = minVal; // bottom message

        var msgIds = getMinAndMaxIds(loadedMessages, true);
        var loadedDateRange = getDateRange(loadedMessages);

        if (!DialogObject.isEncryptedDialog(dialogId)) {
            if (!loadedMessages.isEmpty()) {
                if (!msgIds.valid) {
                    return null;
                }

                int msg1 = msgIds.min;
                int msg2 = msgIds.max;

                startId = Math.min(msg1, msg2);
                endId = Math.max(msg1, msg2);

                var dialog = targetFragment.getMessagesController().getDialog(dialogId);

                TLRPC.TL_forumTopic topic = null;
                if (isTopic && !mergedDialogLoad) {
                    topic = targetFragment.getMessagesController().getTopicsController().findTopic(Math.abs(dialogId), topicId);
                }

                boolean loadedToEnd = dialog != null && dialog.top_message == endId || topic != null && topic.top_message == endId;
                for (var message : loadedMessages) {
                    if (MessageObject.isEphemeralMessageId(message.getId()) && (dialog != null && dialog.top_message == message.getId() || topic != null && topic.top_message == message.getId())) {
                        loadedToEnd = true;
                    }
                }
                if (!loadedToEnd && dialog != null && dialog.top_message <= endId) {
                    var minMaxRes = AyuLocalDatabaseUtils.getMinAndMaxForDialog(currentAccount, dialogId, topicId);
                    loadedToEnd = minMaxRes.second == endId;
                }

                // allows loading messages that are under bottom messages
                if (loadedToEnd) {
                    // startId is the smallest in the current batch
                    endId = maxVal;
                }
                // the only message is a service one, e.g. about the auto-delete timer
                else if (!isCache && loadedMessages.size() == 1 && loadedMessages.get(0).messageOwner instanceof TLRPC.TL_messageService && existingMessages.isEmpty()) {
                    startId = minVal;
                    endId = maxVal;
                }
                // legacy service-message fallback
                else if (!isCache && loadedMessages.size() == 1 && loadedMessages.get(0).messageOwner instanceof TLRPC.TL_messageService && load_type != MessagesController.LOAD_FORWARD) {
                    startId = minVal;
                    endId = AyuMessageUtils.getMinRealId(existingMessages);
                }
                // allows loading messages that are uppermore than the dialog
                if (loadedMessages.size() < count && !isCache && (load_type == MessagesController.LOAD_BACKWARD || load_type == MessagesController.LOAD_FROM_UNREAD && max_id == 0)) {
                    startId = minVal;
                }
                if (!isCache && ((load_type == MessagesController.LOAD_BACKWARD || load_type == MessagesController.LOAD_FROM_UNREAD) && max_id == 0 && offset_date == 0
                        || load_type == MessagesController.LOAD_FORWARD && loadedMessages.size() < count)) {
                    endId = maxVal;
                }
            } else {
                if (load_type == MessagesController.LOAD_FORWARD && max_id > 0) {
                    startId = max_id;
                    endId = maxVal;
                } else if (load_type == MessagesController.LOAD_BACKWARD && max_id > 0) {
                    startId = minVal;
                    endId = max_id;
                } else if (!existingMessages.isEmpty() && load_type == 0) { // for loading uppermore
                    startId = minVal;
                    endId = AyuMessageUtils.getMinRealId(existingMessages);
                } else if (load_type == 2 || load_type == 3 || (load_type == 0 && existingMessages.isEmpty())) {
                    startId = minVal;
                    endId = maxVal;
                }

                if (isCache) {
                    startId = minVal;
                    endId = minVal;
                }
            }
        } else if (loadedMessages.isEmpty()) {
            startId = load_type == MessagesController.LOAD_FORWARD && max_id < 0 ? max_id : minVal;
            endId = load_type == MessagesController.LOAD_BACKWARD && max_id < 0 ? max_id : maxVal;
        } else {
            // works for secret chats only, because they're all cached
            var secretRes = AyuLocalDatabaseUtils.getMinAndMaxForDialog(currentAccount, dialogId);
            int secretStartId = secretRes.second; // bigger
            int secretEndId = secretRes.first; // smaller

            if (!msgIds.valid) {
                return null;
            }

            int msg1 = msgIds.max; // bigger
            int msg2 = msgIds.min; // smaller

            var msgIds2 = getMinAndMaxIds(loadedMessages, false);

            int msg1Servc = msgIds2.valid ? msgIds2.max : msg1; // bigger
            int msg2Servc = msgIds2.valid ? msgIds2.min : msg2; // smaller

            if (Math.abs(secretStartId - secretEndId) == 1 ||
                    (secretStartId == msg1 && secretEndId == msg2) ||
                    (secretStartId == msg1Servc && secretEndId == msg2Servc) ||
                    (secretStartId == msg1 && secretEndId == msg2Servc) ||
                    (secretStartId == msg1Servc && secretEndId == msg2)
            ) { // empty dialog, so load as much as we can
                startId = minVal;
                endId = maxVal;
            } else if (secretStartId == msg1) { // loaded up to top
                startId = minVal;
                endId = msg2;
            } else if (secretEndId == msg2) { // loaded up to bottom
                startId = msg1;
                endId = maxVal;
            } else { // just between some messages
                startId = msg1;
                endId = msg2;
            }
        }

        if (startId > endId) {
            var t = startId;
            startId = endId;
            endId = t;
        }

        if (!loadedMessages.isEmpty() && (isSecretChat ? max_id < 0 : max_id > 0)) {
            if (load_type == MessagesController.LOAD_BACKWARD) {
                if (isSecretChat) {
                    startId = Math.min(startId, max_id);
                } else {
                    endId = Math.max(endId, max_id);
                }
            } else if (load_type == MessagesController.LOAD_FORWARD) {
                if (isSecretChat) {
                    endId = Math.max(endId, max_id);
                } else {
                    startId = Math.min(startId, max_id);
                }
            }
        }

        if (
                startId != minVal || endId != minVal
        ) {
            return AyuHistoryPage.create(currentAccount, loadedMessages, messagesRes, existingMessagesDict,
                    startId, endId, loadedDateRange.valid ? loadedDateRange.min : 0, loadedDateRange.valid ? loadedDateRange.max : 0,
                    dialogId, topicId, isSecretChat, effectiveMergeDialogId != 0 && effectiveMergeDialogId != dialogId && !isSecretChat && needHook(effectiveMergeDialogId, 0) ? effectiveMergeDialogId : 0,
                    load_type, max_id);
        }
        return null;
    }

    private static boolean isSupportedMode(int mode) {
        return mode == ChatActivity.MODE_DEFAULT;
    }

    static void appendDeletedMessages(int currentAccount, ArrayList<MessageObject> loadedMessages, TLGen_messages_Messages messagesRes,
                                      SparseArray<MessageObject>[] existingMessagesDict, List<DeletedMessageFull> ayuMessages, boolean isSecretChat) {
        var mode = ChatActivity.MODE_DEFAULT;
        var loadingUp = true;
        var ayuMessagesController = AyuMessagesController.getInstance(currentAccount);

        if (ayuMessages.isEmpty()) {
            return;
        }

        var fakeMessages = new ArrayList<TLRPC.Message>();
        var ayuUsersToLoad = new ArrayList<Long>();
        var ayuChatsToLoad = new ArrayList<Long>();
        var ayuEmojiToLoad = new ArrayList<Long>();
        var loadedKeys = buildMessageKeySet(loadedMessages);
        var fakeKeys = new HashSet<MessageKey>();

        for (var ayuMessage : ayuMessages) {
            var ayuMessageBase = ayuMessage.message;
            if (ayuMessageBase == null) {
                continue;
            }

            var key = new MessageKey(ayuMessageBase.dialogId, ayuMessageBase.messageId);
            if (loadedKeys.contains(key)) {
                continue;
            }
            if (containsMessage(existingMessagesDict, key)) {
                continue;
            }
            if (fakeKeys.contains(key)) {
                continue;
            }

            // without text and media there is nothing to show, the cell would be a black square
            if (isEmpty(ayuMessageBase)) {
                continue;
            }

            TLRPC.Message msg;
            try {
                msg = map(ayuMessage, currentAccount);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.mapDeletedMessage", t);
                continue;
            }

            if (!fakeKeys.add(key)) {
                continue;
            }
            fakeMessages.add(msg);
            MessagesStorage.addUsersAndChatsFromMessage(msg, ayuUsersToLoad, ayuChatsToLoad, ayuEmojiToLoad);
        }

        if (fakeMessages.isEmpty()) {
            return;
        }

        var messagesStorage = MessagesStorage.getInstance(currentAccount);

        var entities = getEntities(messagesStorage, ayuUsersToLoad, ayuChatsToLoad, ayuEmojiToLoad);
        var dicts = entities.getDicts();
        appendEntitiesToMessagesRes(messagesRes, entities);

        var resultMessages = new ArrayList<MessageObject>();

        for (var msg : fakeMessages) {
            if (msg.from_id instanceof TLGen_Peer_peerChat && ChatObject.isChannel(dicts.second.get(msg.from_id.chat_id))) {
                var channelId = msg.from_id.chat_id;
                msg.from_id = new TLGen_Peer_peerChannel();
                msg.from_id.channel_id = channelId;
            }
            try {
                var obj = new MessageObject(currentAccount, msg, dicts.first, dicts.second, true, true, mode == ChatActivity.MODE_SAVED);
                obj.createStrippedThumb();
                resultMessages.add(obj);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.createFakeMessageObject", t);
            }
        }

        if (resultMessages.isEmpty()) {
            return;
        }

        // if loadingUp, then messArr.get(0) > messArr.get(messArr.size() - 1)
        merge(resultMessages, loadedMessages, isSecretChat, loadingUp);

        fixReplies(currentAccount, loadedMessages, existingMessagesDict, ayuMessagesController, dicts, messagesStorage);
    }

    public static void fixReplies(int currentAccount, List<MessageObject> messArr, SparseArray<MessageObject>[] messagesDict, AyuMessagesController ayuMessagesController, Pair<LongSparseArray<TLGen_User>, LongSparseArray<TLGen_Chat>> dicts, MessagesStorage messagesStorage) {
        var localReplies = collectLocalReplyObjects(messArr);
        var waiters = new HashMap<MessageKey, ArrayList<MessageObject>>();
        var resolved = new HashMap<MessageKey, MessageObject>();

        for (var msg : messArr) {
            if (msg == null || msg.messageOwner == null) {
                continue;
            }

            var reply = msg.messageOwner.reply_to;
            if (reply == null || reply.reply_to_msg_id <= 0 || reply.story_id != 0) {
                continue;
            }

            if ((msg.messageOwner.replyMessage == null || msg.replyMessageObject == null) && !msg.isReplyToStory()) {
                long replyDialogId = MessageObject.getReplyToDialogId(msg.messageOwner);
                if (replyDialogId == 0) {
                    replyDialogId = MessageObject.getDialogId(msg.messageOwner);
                }
                var replyKey = new MessageKey(replyDialogId, reply.reply_to_msg_id);

                var replyMessage = findAvailableReplyObject(localReplies, messagesDict, replyKey);
                if (replyMessage != null) {
                    attachReply(msg, replyMessage);
                    continue;
                }

                var messages = waiters.computeIfAbsent(replyKey, k -> new ArrayList<>());
                messages.add(msg);
            }
        }

        if (!waiters.isEmpty()) {
            resolved.putAll(buildReplyObjects(currentAccount, loadDeletedReplyMessages(currentAccount, ayuMessagesController, waiters.keySet()), dicts, messagesStorage));
        }
        if (resolved.size() < waiters.size()) {
            var missingCached = new HashSet<MessageKey>();
            for (var key : waiters.keySet()) {
                if (!resolved.containsKey(key)) {
                    missingCached.add(key);
                }
            }
            resolved.putAll(buildReplyObjects(currentAccount, loadCachedReplyMessages(messagesStorage, missingCached), dicts, messagesStorage));
        }

        for (var entry : waiters.entrySet()) {
            var replyMessage = normalizeReplyCandidate(resolved.get(entry.getKey()), entry.getKey());
            if (replyMessage == null) {
                continue;
            }

            for (var msg : entry.getValue()) {
                attachReply(msg, replyMessage);
            }
        }
    }

    private static void merge(ArrayList<MessageObject> resultMessages, ArrayList<MessageObject> messArr, boolean isSecretChat, boolean loadingUp) {
        messArr.addAll(resultMessages);
        messArr.sort((lhs, rhs) -> compareMessages(lhs, rhs, isSecretChat));
    }

    private static boolean containsMessage(SparseArray<MessageObject>[] dicts, MessageKey key) {
        return findMessage(dicts, key) != null;
    }

    private static MessageObject normalizeReplyCandidate(MessageObject candidate, MessageKey key) {
        if (key == null || !key.matches(candidate)) {
            return null;
        }
        return candidate;
    }

    private static Set<MessageKey> buildMessageKeySet(List<MessageObject> messages) {
        var result = new HashSet<MessageKey>();
        if (messages == null) {
            return result;
        }

        for (var message : messages) {
            if (message == null || message.messageOwner == null || message.messageOwner.action instanceof TLGen_MessageAction_messageActionHistoryClear) {
                continue;
            }
            result.add(new MessageKey(message.getDialogId(), message.getId()));
        }
        return result;
    }

    private static MessageObject findAvailableReplyObject(Map<MessageKey, MessageObject> localReplies, SparseArray<MessageObject>[] messagesDict, MessageKey key) {
        var dictMessage = findMessage(messagesDict, key);
        if (dictMessage != null) {
            return dictMessage;
        }
        return normalizeReplyCandidate(localReplies.get(key), key);
    }

    private static MessageObject findMessage(SparseArray<MessageObject>[] dicts, MessageKey key) {
        if (dicts == null || key == null) {
            return null;
        }

        for (var dict : dicts) {
            if (dict == null) {
                continue;
            }
            var obj = dict.get(key.messageId);
            if (key.matches(obj)) {
                return obj;
            }
        }
        return null;
    }

    private static Map<MessageKey, MessageObject> collectLocalReplyObjects(List<MessageObject> messArr) {
        var result = new HashMap<MessageKey, MessageObject>();
        if (messArr != null) {
            for (var message : messArr) {
                putReplyCandidate(result, message);
            }
        }
        return result;
    }

    private static void putReplyCandidate(Map<MessageKey, MessageObject> target, MessageObject object) {
        if (object == null || object.messageOwner == null || object.getId() <= 0) {
            return;
        }
        target.putIfAbsent(new MessageKey(object.getDialogId(), object.getId()), object);
    }

    private static Map<MessageKey, TLRPC.Message> loadDeletedReplyMessages(int currentAccount, AyuMessagesController ayuMessagesController, Set<MessageKey> keys) {
        var result = new HashMap<MessageKey, TLRPC.Message>();
        if (keys == null || keys.isEmpty()) {
            return result;
        }

        var idsByDialog = new HashMap<Long, ArrayList<Integer>>();
        for (var key : keys) {
            var ids = idsByDialog.computeIfAbsent(key.dialogId, k -> new ArrayList<>());
            ids.add(key.messageId);
        }

        for (var entry : idsByDialog.entrySet()) {
            var deletedMessages = ayuMessagesController.getMessagesByIds(entry.getKey(), entry.getValue());
            for (var deletedMessage : deletedMessages) {
                if (isEmpty(deletedMessage.message)) {
                    continue;
                }
                try {
                    var message = map(deletedMessage, currentAccount);
                    result.put(new MessageKey(MessageObject.getDialogId(message), message.id), message);
                } catch (Throwable t) {
                    AyuLog.e("AyuHistoryHook.loadDeletedReplies", t);
                }
            }
        }

        return result;
    }

    private static Map<MessageKey, TLRPC.Message> loadCachedReplyMessages(MessagesStorage messagesStorage, Set<MessageKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return new HashMap<>();
        }
        if (Thread.currentThread() == messagesStorage.getStorageQueue()) {
            return loadCachedReplyMessagesInternal(messagesStorage, keys);
        }

        var result = new AtomicReference<Map<MessageKey, TLRPC.Message>>(new HashMap<>());
        var latch = new CountDownLatch(1);
        messagesStorage.getStorageQueue().postRunnable(() -> {
            try {
                result.set(loadCachedReplyMessagesInternal(messagesStorage, keys));
            } finally {
                latch.countDown();
            }
        });

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AyuLog.e("AyuHistoryHook.loadCachedReplies.await", e);
        }

        return result.get();
    }

    private static Map<MessageKey, TLRPC.Message> loadCachedReplyMessagesInternal(MessagesStorage messagesStorage, Set<MessageKey> keys) {
        var result = new HashMap<MessageKey, TLRPC.Message>();
        for (var key : keys) {
            try {
                var snapshot = messagesStorage.loadAyuSnapshotInternal(key.dialogId, key.messageId, 0);
                var cachedMessage = snapshot != null ? snapshot.getMessage() : null;
                if (cachedMessage == null) {
                    continue;
                }
                if (cachedMessage.dialog_id == 0) {
                    cachedMessage.dialog_id = key.dialogId;
                }
                result.put(key, cachedMessage);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.loadCachedReplies", t);
            }
        }
        return result;
    }

    private static Map<MessageKey, MessageObject> buildReplyObjects(int currentAccount, Map<MessageKey, TLRPC.Message> messages, Pair<LongSparseArray<TLGen_User>, LongSparseArray<TLGen_Chat>> baseDicts, MessagesStorage messagesStorage) {
        var result = new HashMap<MessageKey, MessageObject>();
        if (messages == null || messages.isEmpty()) {
            return result;
        }

        var usersToLoad = new ArrayList<Long>();
        var chatsToLoad = new ArrayList<Long>();
        var emojiToLoad = new ArrayList<Long>();
        for (var message : messages.values()) {
            MessagesStorage.addUsersAndChatsFromMessage(message, usersToLoad, chatsToLoad, emojiToLoad);
        }

        var entities = getEntities(messagesStorage, usersToLoad, chatsToLoad, emojiToLoad);
        var users = copyUsers(baseDicts == null ? null : baseDicts.first);
        var chats = copyChats(baseDicts == null ? null : baseDicts.second);

        for (var user : entities.getUsers()) {
            users.put(user.id, user);
        }
        for (var chat : entities.getChats()) {
            chats.put(chat.id, chat);
        }
        // the cell takes the name of the reply's author from MessagesController
        AndroidUtilities.runOnUIThread(() -> {
            var messagesController = MessagesController.getInstance(currentAccount);
            messagesController.putUsers(entities.getUsers(), true);
            messagesController.putChats(entities.getChats(), true);
        });

        for (var entry : messages.entrySet()) {
            try {
                var obj = new MessageObject(currentAccount, entry.getValue(), users, chats, true, true);
                obj.createStrippedThumb();
                result.put(entry.getKey(), obj);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.buildReplyObject", t);
            }
        }

        return result;
    }

    private static void attachReply(MessageObject msg, MessageObject replyMessage) {
        if (msg == null || msg.messageOwner == null || msg.messageOwner.reply_to == null || replyMessage == null) {
            return;
        }

        msg.messageOwner.replyMessage = replyMessage.messageOwner;
        if (msg.messageOwner.reply_to.reply_to_peer_id == null) {
            msg.messageOwner.reply_to.reply_to_peer_id = replyMessage.messageOwner.peer_id;
        }
        msg.replyMessageObject = replyMessage;
        msg.applyTimestampsHighlightForReplyMsg();
        regenerateReplyDependentActionText(msg);
    }

    private static LongSparseArray<TLGen_User> copyUsers(LongSparseArray<TLGen_User> source) {
        var result = new LongSparseArray<TLGen_User>();
        if (source == null) {
            return result;
        }
        for (int i = 0; i < source.size(); i++) {
            result.put(source.keyAt(i), source.valueAt(i));
        }
        return result;
    }

    private static LongSparseArray<TLGen_Chat> copyChats(LongSparseArray<TLGen_Chat> source) {
        var result = new LongSparseArray<TLGen_Chat>();
        if (source == null) {
            return result;
        }
        for (int i = 0; i < source.size(); i++) {
            result.put(source.keyAt(i), source.valueAt(i));
        }
        return result;
    }

    private static void regenerateReplyDependentActionText(MessageObject msg) {
        if (msg == null || msg.messageOwner == null || msg.messageOwner.action == null) {
            return;
        }

        if (msg.messageOwner.action instanceof TLGen_MessageAction_messageActionPinMessage) {
            msg.generatePinMessageText(null, null);
        } else if (msg.messageOwner.action instanceof TLGen_MessageAction_messageActionGameScore) {
            msg.generateGameMessageText(null);
        } else if (msg.messageOwner.action instanceof TLGen_MessageAction_messageActionPaymentSent) {
            msg.generatePaymentSentMessageText(null, false);
        } else if (msg.messageOwner.action instanceof TLGen_MessageAction_messageActionPaymentSentMe) {
            msg.generatePaymentSentMessageText(null, true);
        } else if (msg.messageOwner.action instanceof TLGen_MessageAction_messageActionSuggestedPostApproval) {
            msg.generateSuggestionApprovalMessageText();
        }
    }

    static int compareMessages(MessageObject lhs, MessageObject rhs, boolean isSecretChat) {
        if (lhs == rhs) {
            return 0;
        }
        if (lhs == null) {
            return 1;
        }
        if (rhs == null) {
            return -1;
        }

        int lhsId = lhs.getId();
        int rhsId = rhs.getId();
        if (isSecretChat) {
            return Integer.compare(lhsId, rhsId);
        }

        long lhsDialogId = lhs.getDialogId();
        long rhsDialogId = rhs.getDialogId();
        if (lhsId > 0 && rhsId > 0 && lhsDialogId == rhsDialogId && !MessageObject.isEphemeralMessageId(lhsId) && !MessageObject.isEphemeralMessageId(rhsId)) {
            return Integer.compare(rhsId, lhsId);
        }

        int lhsDate = lhs.messageOwner == null ? 0 : lhs.messageOwner.date;
        int rhsDate = rhs.messageOwner == null ? 0 : rhs.messageOwner.date;
        int dateCompare = Integer.compare(rhsDate, lhsDate);
        if (dateCompare != 0) {
            return dateCompare;
        }
        return Integer.compare(rhsId, lhsId);
    }

    private static void appendEntitiesToMessagesRes(TLGen_messages_Messages messagesRes, QuadroResult entities) {
        if (messagesRes == null || entities == null) {
            return;
        }

        if (messagesRes.users == null) {
            messagesRes.users = new ArrayList<>();
        }
        if (messagesRes.chats == null) {
            messagesRes.chats = new ArrayList<>();
        }
        if (messagesRes.animatedEmoji == null && !entities.getEmoji().isEmpty()) {
            messagesRes.animatedEmoji = new ArrayList<>();
        }

        appendUsers(messagesRes.users, entities.getUsers());
        appendChats(messagesRes.chats, entities.getChats());
        if (messagesRes.animatedEmoji != null) {
            appendDocuments(messagesRes.animatedEmoji, entities.getEmoji());
        }
    }

    private static void appendUsers(ArrayList<TLGen_User> target, ArrayList<TLGen_User> source) {
        var existingIds = new HashSet<Long>();
        for (var user : target) {
            if (user != null) {
                existingIds.add(user.id);
            }
        }

        for (var user : source) {
            if (user == null || !existingIds.add(user.id)) {
                continue;
            }
            target.add(user);
        }
    }

    private static void appendChats(ArrayList<TLGen_Chat> target, ArrayList<TLGen_Chat> source) {
        var existingIds = new HashSet<Long>();
        for (var chat : target) {
            if (chat != null) {
                existingIds.add(chat.id);
            }
        }

        for (var chat : source) {
            if (chat == null || !existingIds.add(chat.id)) {
                continue;
            }
            target.add(chat);
        }
    }

    private static void appendDocuments(ArrayList<TLRPC.Document> target, ArrayList<TLRPC.Document> source) {
        var existingIds = new HashSet<Long>();
        for (var document : target) {
            if (document != null) {
                existingIds.add(document.id);
            }
        }

        for (var document : source) {
            if (document == null || !existingIds.add(document.id)) {
                continue;
            }
            target.add(document);
        }
    }

    @NotNull
    public static QuadroResult getEntities(MessagesStorage messagesStorage, ArrayList<Long> ayuUsersToLoad, ArrayList<Long> ayuChatsToLoad) {
        return getEntities(messagesStorage, ayuUsersToLoad, ayuChatsToLoad, null);
    }

    @NotNull
    public static QuadroResult getEntities(MessagesStorage messagesStorage, ArrayList<Long> ayuUsersToLoad, ArrayList<Long> ayuChatsToLoad, ArrayList<Long> ayuEmojiToLoad) {
        if (Thread.currentThread() == messagesStorage.getStorageQueue()) {
            return getEntitiesInternal(messagesStorage, ayuUsersToLoad, ayuChatsToLoad, ayuEmojiToLoad);
        }

        var result = new AtomicReference<QuadroResult>();
        var latch = new CountDownLatch(1);
        messagesStorage.getStorageQueue().postRunnable(() -> {
            try {
                result.set(getEntitiesInternal(messagesStorage, ayuUsersToLoad, ayuChatsToLoad, ayuEmojiToLoad));
            } finally {
                latch.countDown();
            }
        });

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AyuLog.e("AyuHistoryHook.getEntities.await", e);
        }

        var entities = result.get();
        return entities == null ? new QuadroResult(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()) : entities;
    }

    @NotNull
    private static QuadroResult getEntitiesInternal(MessagesStorage messagesStorage, ArrayList<Long> ayuUsersToLoad, ArrayList<Long> ayuChatsToLoad, ArrayList<Long> ayuEmojiToLoad) {
        var resUsers = new ArrayList<TLGen_User>();
        var resChats = new ArrayList<TLGen_Chat>();
        var resEmoji = new ArrayList<TLRPC.Document>();

        // it looks like we have to load users, otherwise they're marked as DELETED
        try {
            if (ayuUsersToLoad != null && !ayuUsersToLoad.isEmpty()) {
                messagesStorage.getUsersInternal(ayuUsersToLoad, resUsers);
            }
        } catch (Throwable t) {
            AyuLog.e("AyuHistoryHook.getUsersInternal", t);
        }

        try {
            if (ayuChatsToLoad != null && !ayuChatsToLoad.isEmpty()) {
                messagesStorage.getChatsInternal(TextUtils.join(",", ayuChatsToLoad), resChats);
            }
        } catch (Throwable t) {
            AyuLog.e("AyuHistoryHook.getChatsInternal", t);
        }

        try {
            if (ayuEmojiToLoad != null && !ayuEmojiToLoad.isEmpty()) {
                messagesStorage.getAnimatedEmoji(TextUtils.join(",", ayuEmojiToLoad), resEmoji);
            }
        } catch (Throwable t) {
            AyuLog.e("AyuHistoryHook.getAnimatedEmoji", t);
        }

        return new QuadroResult(resUsers, resChats, resEmoji);
    }

    public static boolean isEmpty(AyuMessageBase message) {
        if (message == null) {
            return true;
        }

        var hasText = !TextUtils.isEmpty(message.text);
        var hasSerializedDocument = message.documentSerialized != null && message.documentSerialized.length > 0;
        var hasRichMessage = message.richMessageSerialized != null && message.richMessageSerialized.length > 0;
        if (hasText || hasSerializedDocument || hasRichMessage) {
            return false;
        }

        var hasMediaPath = !TextUtils.isEmpty(message.mediaPath) && !"/".equals(message.mediaPath);
        if (hasMediaPath) {
            try {
                hasMediaPath = new File(message.mediaPath).exists();
            } catch (Throwable ignored) {
                hasMediaPath = false;
            }
        }

        return !hasMediaPath;
    }

    public static TLRPC.TL_message map(DeletedMessageFull ayuMessage, int accountId) {
        var msg = new TLRPC.TL_message();
        AyuMapper.getInstance(accountId).map(ayuMessage.message, msg);
        AyuMapper.getInstance(accountId).mapMedia(ayuMessage.message, msg);

        if (ayuMessage.reactions != null && !ayuMessage.reactions.isEmpty()) {
            msg.reactions = new TLGen_MessageReactions_messageReactions();
            var i = 0;
            for (var ayuReaction : ayuMessage.reactions) {
                var reaction = new TLRPC.TL_reactionCount();
                reaction.count = ayuReaction.count;
                reaction.chosen = ayuReaction.selfSelected;
                reaction.chosen_order = ++i;

                if (ayuReaction.isCustom) {
                    var r = new TLRPC.TL_reactionCustomEmoji();
                    r.document_id = ayuReaction.documentId;
                    reaction.reaction = r;
                } else if (ayuReaction.isPaid) {
                    var r = new TLRPC.TL_reactionPaid();
                    reaction.reaction = r;
                } else {
                    var r = new TLRPC.TL_reactionEmoji();
                    r.emoticon = ayuReaction.emoticon;
                    reaction.reaction = r;
                }

                msg.reactions.results.add(reaction);
            }
        }

        MessageObject.normalizeFlags(msg);
        msg.ayuDeleted = true;

        return msg;
    }

    public static ArrayList<TLRPC.Message> loadDeletedRepliesForLoad(int currentAccount, long dialogId, List<Integer> messageIds) {
        if (AyuConfig.getDisableHook() || messageIds == null || messageIds.isEmpty() || !needHook(dialogId, 0)) {
            return new ArrayList<>();
        }

        var ayuMessagesController = AyuMessagesController.getInstance(currentAccount);
        var deletedMessages = ayuMessagesController.getMessagesByIds(dialogId, messageIds);
        if (deletedMessages.isEmpty()) {
            return new ArrayList<>();
        }

        var result = new ArrayList<TLRPC.Message>();
        var seen = new HashSet<Integer>();
        for (var deletedMessage : deletedMessages) {
            if (isEmpty(deletedMessage.message)) {
                continue;
            }
            try {
                var message = map(deletedMessage, currentAccount);
                if (message.dialog_id == 0) {
                    message.dialog_id = dialogId;
                }
                if (seen.add(message.id)) {
                    result.add(message);
                }
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.loadDeletedRepliesForLoad", t);
            }
        }

        return result;
    }

    public static void injectDeletedMedia(int currentAccount, long dialogId, long topicId, int type,
                                          TLGen_messages_Messages res, ArrayList<MessageObject> objects,
                                          int max_id, int min_id, boolean topReached) {
        if (AyuConfig.getDisableHook()) {
            return;
        }
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return;
        }
        if (!needHook(dialogId, topicId)) {
            return;
        }

        int minMid = Integer.MAX_VALUE;
        int maxMid = Integer.MIN_VALUE;
        for (var obj : objects) {
            int objId = obj.getId();
            if (objId <= 0) {
                continue;
            }
            minMid = Math.min(minMid, objId);
            maxMid = Math.max(maxMid, objId);
        }
        boolean hasReal = maxMid >= minMid;

        int lower;
        int upper;
        if (min_id != 0) {
            if (min_id == Integer.MAX_VALUE) {
                return;
            }
            lower = min_id + 1;
            upper = hasReal ? maxMid : Integer.MAX_VALUE;
        } else {
            upper = max_id != 0 ? max_id - 1 : Integer.MAX_VALUE;
            if (topReached) {
                lower = 1;
            } else if (hasReal) {
                lower = minMid;
            } else {
                return;
            }
        }
        if (lower > upper) {
            return;
        }

        List<DeletedMessageFull> deletedMessages;
        try {
            deletedMessages = AyuData.getDeletedMessageDao().getMessagesForMedia(
                    AyuMessagesController.getInstance(currentAccount).getUserId(), dialogId,
                    topicId == 0 ? null : topicId, lower, upper);
        } catch (Throwable t) {
            AyuLog.e("AyuHistoryHook.injectDeletedMedia.getMessages", t);
            return;
        }
        if (deletedMessages == null || deletedMessages.isEmpty()) {
            return;
        }

        var existingIds = new HashSet<Integer>();
        for (var obj : objects) {
            existingIds.add(obj.getId());
        }

        var fakeMessages = new ArrayList<TLRPC.Message>();
        var usersToLoad = new ArrayList<Long>();
        var chatsToLoad = new ArrayList<Long>();
        var emojiToLoad = new ArrayList<Long>();
        var seen = new HashSet<Integer>();

        for (var deletedMessage : deletedMessages) {
            if (deletedMessage == null || isEmpty(deletedMessage.message)) {
                continue;
            }

            TLRPC.Message msg;
            try {
                msg = map(deletedMessage, currentAccount);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.injectDeletedMedia.map", t);
                continue;
            }

            if (msg.dialog_id == 0) {
                msg.dialog_id = dialogId;
            }
            if (msg.id < lower || msg.id > upper || existingIds.contains(msg.id) || !seen.add(msg.id)) {
                continue;
            }
            if (!MediaDataController.canAddMessageToMedia(msg)) {
                continue;
            }
            int mediaType = MediaDataController.getMediaType(msg);
            if (type == MediaDataController.MEDIA_PHOTOS_ONLY) {
                if (!MessageObject.isPhoto(msg)) {
                    continue;
                }
            } else if (type == MediaDataController.MEDIA_VIDEOS_ONLY) {
                if (mediaType != MediaDataController.MEDIA_PHOTOVIDEO || MessageObject.isPhoto(msg)) {
                    continue;
                }
            } else if (mediaType != type) {
                continue;
            }

            fakeMessages.add(msg);
            MessagesStorage.addUsersAndChatsFromMessage(msg, usersToLoad, chatsToLoad, emojiToLoad);
        }

        if (fakeMessages.isEmpty()) {
            return;
        }

        var messagesStorage = MessagesStorage.getInstance(currentAccount);
        var entities = getEntities(messagesStorage, usersToLoad, chatsToLoad, emojiToLoad);
        var dicts = entities.getDicts();
        appendEntitiesToMessagesRes(res, entities);

        var injected = new ArrayList<MessageObject>();
        for (var msg : fakeMessages) {
            try {
                var obj = new MessageObject(currentAccount, msg, dicts.first, dicts.second, true, false);
                obj.createStrippedThumb();
                injected.add(obj);
            } catch (Throwable t) {
                AyuLog.e("AyuHistoryHook.injectDeletedMedia.createMessageObject", t);
            }
        }

        if (injected.isEmpty()) {
            return;
        }

        objects.addAll(injected);
        objects.sort(AyuHistoryHook::compareMediaDescending);
    }

    private static int compareMediaDescending(MessageObject lhs, MessageObject rhs) {
        int lhsDate = lhs.messageOwner == null ? 0 : lhs.messageOwner.date;
        int rhsDate = rhs.messageOwner == null ? 0 : rhs.messageOwner.date;
        int dateCompare = Integer.compare(rhsDate, lhsDate);
        if (dateCompare != 0) {
            return dateCompare;
        }
        return Integer.compare(rhs.getId(), lhs.getId());
    }

    private static IdRange getMinAndMaxIds(ArrayList<MessageObject> messages, boolean allowService) {
        var min = Integer.MAX_VALUE;
        var max = Integer.MIN_VALUE;
        var seen = false;
        for (var msg : messages) {
            if (msg == null || !msg.isSent() || msg.getId() == 0 || msg.getId() < 0 && !DialogObject.isEncryptedDialog(msg.getDialogId()) || MessageObject.isEphemeralMessageId(msg.getId()) || msg.messageOwner instanceof TLRPC.TL_messageEmpty || (!allowService && msg.messageOwner instanceof TLRPC.TL_messageService)) {
                continue;
            }

            seen = true;
            var id = msg.getId();
            if (id < min) {
                min = id;
            }
            if (id > max) {
                max = id;
            }
        }
        return new IdRange(min, max, seen);
    }

    private static DateRange getDateRange(List<MessageObject> messages) {
        var min = Integer.MAX_VALUE;
        var max = Integer.MIN_VALUE;
        var seen = false;
        if (messages == null) {
            return new DateRange(min, max, false);
        }

        for (var msg : messages) {
            if (msg == null || msg.messageOwner == null || msg.messageOwner.date <= 0) {
                continue;
            }

            seen = true;
            var date = msg.messageOwner.date;
            if (date < min) {
                min = date;
            }
            if (date > max) {
                max = date;
            }
        }
        return new DateRange(min, max, seen);
    }

    private static final class DateRange {
        final int min;
        final int max;
        final boolean valid;

        DateRange(int min, int max, boolean valid) {
            this.min = min;
            this.max = max;
            this.valid = valid;
        }
    }

    public static class QuadroResult {
        private final ArrayList<TLGen_User> users;
        private final ArrayList<TLGen_Chat> chats;
        private final ArrayList<TLRPC.Document> emoji;
        private LongSparseArray<TLGen_User> usersDict;
        private LongSparseArray<TLGen_Chat> chatsDict;

        public QuadroResult(ArrayList<TLGen_User> users, ArrayList<TLGen_Chat> chats, ArrayList<TLRPC.Document> emoji) {
            this.users = users == null ? new ArrayList<>() : users;
            this.chats = chats == null ? new ArrayList<>() : chats;
            this.emoji = emoji == null ? new ArrayList<>() : emoji;
        }

        public Pair<LongSparseArray<TLGen_User>, LongSparseArray<TLGen_Chat>> getDicts() {
            if (usersDict == null && chatsDict == null) {
                usersDict = new LongSparseArray<>();
                chatsDict = new LongSparseArray<>();

                for (TLGen_User u : users) {
                    usersDict.put(u.id, u);
                }
                for (TLGen_Chat c : chats) {
                    chatsDict.put(c.id, c);
                }
            }

            return new Pair<>(usersDict, chatsDict);
        }

        public ArrayList<TLGen_User> getUsers() {
            return users;
        }

        public ArrayList<TLGen_Chat> getChats() {
            return chats;
        }

        public ArrayList<TLRPC.Document> getEmoji() {
            return emoji;
        }
    }

    private static final class IdRange {
        final int min;
        final int max;
        final boolean valid;

        IdRange(int min, int max, boolean valid) {
            this.min = min;
            this.max = max;
            this.valid = valid;
        }
    }

    private static final class MessageKey {
        final long dialogId;
        final int messageId;

        MessageKey(long dialogId, int messageId) {
            this.dialogId = dialogId;
            this.messageId = messageId;
        }

        boolean matches(MessageObject object) {
            return object != null && object.getId() == messageId && object.getDialogId() == dialogId;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof MessageKey key)) {
                return false;
            }
            return dialogId == key.dialogId && messageId == key.messageId;
        }

        @Override
        public int hashCode() {
            int result = Long.hashCode(dialogId);
            result = 31 * result + messageId;
            return result;
        }
    }
}
