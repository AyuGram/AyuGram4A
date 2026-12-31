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

package com.radolyn.ayugram.controllers;

import com.radolyn.ayugram.controllers.messages.AttachmentsCacheManager;
import com.radolyn.ayugram.controllers.messages.DeletedDialogService;
import com.radolyn.ayugram.controllers.messages.DeletedMessageService;
import com.radolyn.ayugram.controllers.messages.EditedMessageService;
import com.radolyn.ayugram.controllers.messages.MessageDeleteWrapper;
import com.radolyn.ayugram.controllers.messages.SaveMessageRequest;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.database.entities.EditedMessage;
import com.radolyn.ayugram.utils.AyuMessageKey;
import com.radolyn.ayugram.utils.AyuPerMessageExecutor;

import org.telegram.messenger.BaseController;
import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AyuMessagesController extends BaseController {

    private static final int EXECUTOR_POOL_SIZE = 3;

    private static final AyuMessagesController[] Instance = new AyuMessagesController[UserConfig.MAX_ACCOUNT_COUNT];

    private final ExecutorService executor;
    private final AyuPerMessageExecutor messageExecutor;
    private final ConcurrentHashMap<Long, MessageObject> lastMessages;
    // dialogId -> (topicId -> last deleted message)
    private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, MessageObject>> lastTopicMessages;

    private final DeletedMessageService deletedMessageService;
    private final EditedMessageService editedMessageService;
    private final DeletedDialogService deletedDialogService;

    public AyuMessagesController(int num) {
        super(num);

        this.executor = Executors.newFixedThreadPool(EXECUTOR_POOL_SIZE, r -> {
            var thread = new Thread(r);
            thread.setName("ctrl_" + num);
            return thread;
        });
        this.messageExecutor = new AyuPerMessageExecutor(executor);
        this.lastMessages = new ConcurrentHashMap<>();
        this.lastTopicMessages = new ConcurrentHashMap<>();

        this.deletedMessageService = new DeletedMessageService(this);
        this.editedMessageService = new EditedMessageService(this);
        this.deletedDialogService = new DeletedDialogService(this);

        executeAsync(deletedDialogService::loadLastMessages, "loadLastMessages");
    }

    public static AyuMessagesController getInstance(int num) {
        AyuMessagesController localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuMessagesController.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuMessagesController(num);
                }
            }
        }
        return localInstance;
    }

    public static void clear() {
        AyuData.clearMessageDatabase();

        for (var instance : Instance) {
            if (instance != null) {
                instance.resetCaches();
            }
        }
    }

    public void resetCaches() {
        lastMessages.clear();
        lastTopicMessages.clear();
        executeAsync(deletedDialogService::loadLastMessages, "loadLastMessages");
    }

    public static void clearAttachments() {
        AttachmentsCacheManager.clearAll();
    }

    public static void onAttachmentsCleanUp() {
        getInstance(UserConfig.selectedAccount).executeAsync(
                AttachmentsCacheManager::cleanUp,
                "attachmentsCleanUp"
        );
    }

    public void onMessageEdited(SaveMessageRequest prefs, TLRPC.Message newMessage) {
        editedMessageService.onMessageEdited(prefs, newMessage);
    }

    public void onMessageDeleted(SaveMessageRequest prefs) {
        deletedMessageService.onMessageDeleted(prefs);
    }

    public void onHistoryFlushed(TLGen_Dialog dialog, int maxId, Runnable callback) {
        deletedMessageService.onHistoryFlushed(dialog, maxId, callback);
    }

    public void onDialogDeleted(long dialogId) {
        deletedDialogService.onDialogDeleted(dialogId);
    }

    public void updateDeletedDialogsFolder(ArrayList<Long> dialogIds, int folderId) {
        deletedDialogService.updateDeletedDialogsFolder(dialogIds, folderId);
    }

    public void deleteExistingDialogs(ArrayList<Long> dialogIds) {
        deletedDialogService.deleteExistingDialogs(dialogIds);
    }

    public boolean hasAnyRevisions(long dialogId, int messageId) {
        return editedMessageService.hasAnyRevisions(dialogId, messageId);
    }

    public List<EditedMessage> getRevisions(long dialogId, int messageId, int beforeDate, long beforeFakeId, int limit) {
        return editedMessageService.getRevisions(dialogId, messageId, beforeDate, beforeFakeId, limit);
    }

    public boolean deleteRevision(long dialogId, long fakeId) {
        return editedMessageService.deleteRevision(dialogId, fakeId);
    }

    public DeletedMessageFull getMessage(long dialogId, int messageId) {
        return deletedMessageService.getMessage(dialogId, messageId);
    }

    public List<DeletedMessageFull> getMessagesByIds(long dialogId, List<Integer> messageIds) {
        return deletedMessageService.getMessagesByIds(dialogId, messageIds);
    }

    public List<DeletedMessageFull> getMessages(long dialogId, long topicId, int startId, int endId) {
        return deletedMessageService.getMessages(dialogId, topicId, startId, endId);
    }

    public List<DeletedMessageFull> getMessagesByDate(long dialogId, long topicId, int startDate, int endDate) {
        return deletedMessageService.getMessagesByDate(dialogId, topicId, startDate, endDate);
    }

    public List<DeletedMessageFull> getMessagesForScroll(long dialogId, long topicId, String searchQuery, long fromId, int beforeId, int limit) {
        return deletedMessageService.getMessagesForScroll(dialogId, topicId, searchQuery, fromId, beforeId, limit);
    }

    public List<DeletedMessageFull> searchDeletedMessages(long dialogId, long topicId, String query, int beforeDate, int beforeId, int limit) {
        return deletedMessageService.searchMessages(dialogId, topicId, query, beforeDate, beforeId, limit);
    }

    public int countDeletedSearchMessages(long dialogId, long topicId, String query) {
        return deletedMessageService.countSearchMessages(dialogId, topicId, query);
    }

    public int getDeletedCount(long dialogId, long topicId, String searchQuery, long fromId) {
        return deletedMessageService.getDeletedCount(dialogId, topicId, searchQuery, fromId);
    }

    public List<DeletedMessageFull> getDeletedMessagesForFeed(String searchQuery, long fromId, int beforeDate, long beforeDialogId, int beforeId, int limit) {
        return deletedMessageService.getMessagesForFeed(searchQuery, fromId, beforeDate, beforeDialogId, beforeId, limit);
    }

    public int getDeletedCountForAllDialogs(String searchQuery, long fromId) {
        return deletedMessageService.getDeletedCountForAllDialogs(searchQuery, fromId);
    }

    public List<Long> getDeletedSenders(long dialogId, long topicId) {
        return deletedMessageService.getSenders(dialogId, topicId);
    }

    public List<Long> getDeletedSendersForAllDialogs() {
        return deletedMessageService.getSendersForAllDialogs();
    }

    public void clearDeletedFromDialog(long dialogId, long mergeDialogId, Long topicId) {
        deletedMessageService.clearDeletedFromDialog(dialogId, mergeDialogId, topicId);
    }

    public void deleteDialog(long dialogId) {
        deletedDialogService.deleteDialog(dialogId);
    }

    public MessageObject getLastMessageCached(long dialogId) {
        return lastMessages.get(dialogId);
    }

    public MessageObject getLastTopicMessageCached(long dialogId, long topicId) {
        var byTopic = lastTopicMessages.get(dialogId);
        return byTopic == null ? null : byTopic.get(topicId);
    }

    public void putLastTopicMessage(long dialogId, long topicId, MessageObject message) {
        if (message == null) {
            return;
        }
        lastTopicMessages.computeIfAbsent(dialogId, k -> new ConcurrentHashMap<>()).put(topicId, message);
    }

    public void removeTopicMessages(long dialogId) {
        lastTopicMessages.remove(dialogId);
    }

    public void clearTopicMessages() {
        lastTopicMessages.clear();
    }

    public int getLastMessagesCount() {
        return lastMessages.size();
    }

    public MessageDeleteWrapper wrapDelete() {
        return new MessageDeleteWrapper(this, deletedMessageService);
    }

    public void executeAsync(Runnable task, String tag) {
        if (executor.isShutdown() || executor.isTerminated()) {
            AyuLog.w("executor is shut down, cannot execute task: " + tag);
            return;
        }

        executor.execute(() -> {
            try {
                task.run();
            } catch (Throwable e) {
                AyuLog.e(tag, e);
            }
        });
    }

    public void executeForMessage(long dialogId, int messageId, Runnable task, String tag) {
        if (executor.isShutdown() || executor.isTerminated()) {
            AyuLog.w("executor is shut down, cannot execute task: " + tag);
            return;
        }
        messageExecutor.execute(new AyuMessageKey(currentAccount, dialogId, messageId), () -> {
            try {
                task.run();
            } catch (Throwable e) {
                AyuLog.e(tag, e);
            }
        });
    }

    public void purgeMessage(long dialogId, int messageId) {
        executeForMessage(dialogId, messageId, () -> wrapDelete().deleteMessage(dialogId, messageId).commit(), "purgeMessage");
    }

    public long getUserId() {
        return getUserConfig().getClientUserId();
    }

    public int getCurrentAccount() {
        return currentAccount;
    }

    public ConcurrentHashMap<Long, MessageObject> getLastMessages() {
        return lastMessages;
    }

    public void updateLastMessage(long dialogId, long topicId, TLRPC.Message newMessage) {
        deletedDialogService.updateLastMessage(dialogId, topicId, newMessage);
    }

    public AyuMapper getAyuMapperInternal() {
        return getAyuMapper();
    }

    public AyuAttachments getAyuAttachmentsInternal() {
        return getAyuAttachments();
    }

    public MessagesController getMessagesControllerInternal() {
        return getMessagesController();
    }

    public MessagesStorage getMessagesStorageInternal() {
        return getMessagesStorage();
    }

    public NotificationCenter getNotificationCenterInternal() {
        return getNotificationCenter();
    }

    public AyuSpyController getAyuSpyControllerInternal() {
        return getAyuSpyController();
    }

    public DeletedDialogService getDeletedDialogServiceInternal() {
        return deletedDialogService;
    }
}
