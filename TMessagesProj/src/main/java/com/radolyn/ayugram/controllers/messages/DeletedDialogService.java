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
import android.util.LongSparseArray;

import com.radolyn.ayugram.AyuSaveExclusions;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.DeletedDialog;
import com.radolyn.ayugram.utils.AyuHistoryHook;
import com.radolyn.ayugram.utils.AyuMessageUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

public class DeletedDialogService {

    private static final int DIALOG_RELOAD_DELAY_MS = 1500;

    private final AyuMessagesController controller;
    private final AtomicBoolean lastMessagesReloadQueued = new AtomicBoolean();

    public DeletedDialogService(AyuMessagesController controller) {
        this.controller = controller;
    }

    public void reloadLastMessages() {
        if (!lastMessagesReloadQueued.compareAndSet(false, true)) {
            return;
        }
        controller.executeAsync(() -> {
            lastMessagesReloadQueued.set(false);
            loadLastMessages();
        }, "loadLastMessages");
    }

    public synchronized void loadLastMessages() {
        var messages = AyuData.getDeletedMessageDao().getLastMessages(controller.getUserId());
        var usersLoaded = new LongSparseArray<TLGen_User>();
        var chatsLoaded = new LongSparseArray<TLGen_Chat>();

        controller.getLastMessages().clear();
        controller.clearTopicMessages();
        for (var message : messages) {
            if (AyuHistoryHook.isEmpty(message.message)) {
                continue;
            }

            var msg = new TLRPC.TL_message();
            controller.getAyuMapperInternal().map(message.message, msg);
            try {
                controller.getAyuMapperInternal().mapMedia(message.message, msg);
            } catch (Exception e) {
                AyuLog.e("Failed to map media for message " + message.message.messageId, e);
            }

            var obj = createWithEntities(msg, usersLoaded, chatsLoaded);

            if (TextUtils.isEmpty(obj.messageText)) {
                continue;
            }

            var existing = controller.getLastMessageCached(message.message.dialogId);
            if (existing == null || AyuMessageUtils.compareMessages(existing.messageOwner, obj.messageOwner) > 0) {
                controller.getLastMessages().put(message.message.dialogId, obj);
            }
            controller.putLastTopicMessage(message.message.dialogId, message.message.topicId, obj);
        }

        var users = new ArrayList<TLGen_User>(usersLoaded.size());
        for (int i = 0; i < usersLoaded.size(); i++) {
            users.add(usersLoaded.valueAt(i));
        }
        var chats = new ArrayList<TLGen_Chat>(chatsLoaded.size());
        for (int i = 0; i < chatsLoaded.size(); i++) {
            chats.add(chatsLoaded.valueAt(i));
        }

        AndroidUtilities.runOnUIThread(() -> {
            if (!users.isEmpty()) {
                controller.getMessagesControllerInternal().putUsers(users, true);
            }
            if (!chats.isEmpty()) {
                controller.getMessagesControllerInternal().putChats(chats, true);
            }

            controller.executeAsync(this::loadDeletedDialogs, "loadDeletedDialogs");
        });
    }

    private void loadDeletedDialogs() {
        var deletedDialogs = AyuData.getDeletedDialogDao().getAll(controller.getUserId());
        if (deletedDialogs.isEmpty()) {
            return;
        }

        var usersToLoad = new ArrayList<Long>();
        var chatsToLoad = new ArrayList<Long>();

        collectDialogIds(deletedDialogs, usersToLoad, chatsToLoad);

        var entities = AyuHistoryHook.getEntities(controller.getMessagesStorageInternal(), usersToLoad, chatsToLoad);
        var users = entities.getUsers();
        var chats = entities.getChats();

        var loaded = new LongSparseArray<Boolean>();
        for (var user : users) {
            loaded.put(user.id, true);
        }
        for (var chat : chats) {
            loaded.put(-chat.id, true);
        }

        restoreDialogsOnUIThread(deletedDialogs, loaded, users, chats);
    }

    private void collectDialogIds(
            java.util.List<DeletedDialog> deletedDialogs,
            ArrayList<Long> usersToLoad,
            ArrayList<Long> chatsToLoad
    ) {
        for (var deletedDialog : deletedDialogs) {
            long fromId = deletedDialog.dialogId;
            if (DialogObject.isUserDialog(fromId)) {
                if (!usersToLoad.contains(fromId)) {
                    usersToLoad.add(fromId);
                }
            } else if (DialogObject.isChatDialog(fromId)) {
                if (!chatsToLoad.contains(-fromId)) {
                    chatsToLoad.add(-fromId);
                }
            }
        }
    }

    private void restoreDialogsOnUIThread(
            java.util.List<DeletedDialog> deletedDialogs,
            LongSparseArray<Boolean> loaded,
            ArrayList<TLGen_User> users,
            ArrayList<TLGen_Chat> chats
    ) {
        AndroidUtilities.runOnUIThread(() -> {
            for (var deletedDialog : deletedDialogs) {
                long fromId = deletedDialog.dialogId;
                try {
                    if (DialogObject.isUserDialog(fromId)) {
                        if (loaded.get(fromId, false)) {
                            putDialog(deletedDialog);
                        }
                    } else if (DialogObject.isChatDialog(fromId)) {
                        if (loaded.get(fromId, false)) {
                            putDialog(deletedDialog);
                        }
                    }
                } catch (Throwable e) {
                    AyuLog.e("Failed to put deleted dialog " + fromId, e);
                }
            }

            controller.getMessagesControllerInternal().sortDialogs(null);

            try {
                if (!users.isEmpty()) {
                    controller.getMessagesControllerInternal().putUsers(users, true);
                }
                if (!chats.isEmpty()) {
                    controller.getMessagesControllerInternal().putChats(chats, true);
                }

                controller.getNotificationCenterInternal().postNotificationName(NotificationCenter.dialogsNeedReload);
            } catch (Throwable e) {
                AyuLog.e("Failed to reload dialogs after loading deleted dialogs", e);
            }
        });
    }

    private void putDialog(DeletedDialog deletedDialog) {
        var existing = controller.getMessagesControllerInternal().getDialog(deletedDialog.dialogId);
        if (existing != null) {
            return;
        }

        var dialog = new TLGen_Dialog_dialog();
        controller.getAyuMapperInternal().map(deletedDialog, dialog);

        controller.getMessagesControllerInternal().dialogs_dict.put(dialog.id, dialog);
        controller.getMessagesControllerInternal().getAllDialogs().add(dialog);

        var lastMessage = controller.getLastMessageCached(deletedDialog.dialogId);
        if (lastMessage != null) {
            var existingMessages = controller.getMessagesControllerInternal().dialogMessage.get(dialog.id);
            if (existingMessages != null && !existingMessages.isEmpty()) {
                var existingMessage = existingMessages.get(0);
                if (existingMessage.messageOwner.id >= lastMessage.messageOwner.id) {
                    return;
                }
            }

            var list = new ArrayList<MessageObject>();
            list.add(lastMessage);
            controller.getMessagesControllerInternal().dialogMessage.put(dialog.id, list);
        }
    }

    public void onDialogDeleted(long dialogId) {
        TLGen_Dialog dialog;
        try {
            dialog = controller.getMessagesControllerInternal().getDialog(dialogId);
            if (dialog == null) {
                return;
            }
        } catch (Throwable e) {
            AyuLog.e("onDialogDeleted", e);
            return;
        }

        controller.executeAsync(() -> saveDeletedDialog(dialogId, dialog), "saveDeletedDialog");
    }

    private void saveDeletedDialog(long dialogId, TLGen_Dialog dialog) {
        if (!AyuSaveExclusions.saveDeletedMessageFor(controller.getCurrentAccount(), dialogId)) {
            return;
        }

        var existing = AyuData.getDeletedDialogDao().get(controller.getUserId(), dialogId);
        if (existing != null) {
            AyuData.getDeletedDialogDao().delete(existing);
        }

        var deletedDialog = new DeletedDialog();
        controller.getAyuMapperInternal().map(dialog, deletedDialog);

        AyuData.getDeletedDialogDao().insert(deletedDialog);

        AndroidUtilities.runOnUIThread(() -> {
            putDialog(deletedDialog);

            controller.getMessagesControllerInternal().sortDialogs(null);
            controller.getNotificationCenterInternal().postNotificationName(NotificationCenter.dialogsNeedReload);
        }, DIALOG_RELOAD_DELAY_MS);
    }

    public void updateDeletedDialogsFolder(ArrayList<Long> dialogIds, int folderId) {
        if (dialogIds == null || dialogIds.isEmpty()) {
            return;
        }

        AyuData.getDeletedDialogDao().updateDialogsFolder(controller.getUserId(), dialogIds, folderId);
    }

    public void deleteExistingDialogs(ArrayList<Long> dialogIds) {
        if (dialogIds == null || dialogIds.isEmpty()) {
            return;
        }

        AyuData.getDeletedDialogDao().deleteExisting(controller.getUserId(), dialogIds);
    }

    public void deleteDialog(long dialogId) {
        AyuData.getDeletedDialogDao().delete(controller.getUserId(), dialogId);
    }

    public synchronized void updateLastMessage(long dialogId, long topicId, TLRPC.Message newMessage) {
        MessageObject obj = null;

        var oldMessage = controller.getLastMessages().get(dialogId);
        if (oldMessage == null || AyuMessageUtils.compareMessages(oldMessage.messageOwner, newMessage) > 0) {
            obj = createWithEntities(newMessage, null, null);
            controller.getLastMessages().put(dialogId, obj);
        }

        var oldTopicMessage = controller.getLastTopicMessageCached(dialogId, topicId);
        if (oldTopicMessage == null || AyuMessageUtils.compareMessages(oldTopicMessage.messageOwner, newMessage) > 0) {
            if (obj == null) {
                obj = createWithEntities(newMessage, null, null);
            }
            controller.putLastTopicMessage(dialogId, topicId, obj);
        }
    }

    private MessageObject createWithEntities(
            TLRPC.Message newMessage,
            LongSparseArray<TLGen_User> usersLoaded,
            LongSparseArray<TLGen_Chat> chatsLoaded
    ) {
        var ayuUsersToLoad = new ArrayList<Long>();
        var ayuChatsToLoad = new ArrayList<Long>();

        MessagesStorage.addUsersAndChatsFromMessage(newMessage, ayuUsersToLoad, ayuChatsToLoad, null);
        var result = AyuHistoryHook.getEntities(controller.getMessagesStorageInternal(), ayuUsersToLoad, ayuChatsToLoad);
        var dicts = result.getDicts();

        if (usersLoaded != null) {
            for (int i = 0; i < dicts.first.size(); i++) {
                var user = dicts.first.valueAt(i);
                usersLoaded.put(user.id, user);
            }
        }
        if (chatsLoaded != null) {
            for (int i = 0; i < dicts.second.size(); i++) {
                var chat = dicts.second.valueAt(i);
                chatsLoaded.put(chat.id, chat);
            }
        }

        return new MessageObject(controller.getCurrentAccount(), newMessage, dicts.first, dicts.second, false, false);
    }
}
