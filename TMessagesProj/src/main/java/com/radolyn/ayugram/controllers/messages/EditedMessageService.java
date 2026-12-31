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

import com.radolyn.ayugram.utils.AyuMessageSnapshot;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuSaveExclusions;
import com.radolyn.ayugram.controllers.AyuMapper;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.EditedMessage;

import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.util.Arrays;
import java.util.List;

public class EditedMessageService {

    private final AyuMessagesController controller;

    public EditedMessageService(AyuMessagesController controller) {
        this.controller = controller;
    }

    public void onMessageEdited(SaveMessageRequest prefs, TLRPC.Message newMessage) {
        var snapshot = prefs.snapshot();
        var newSnapshot = AyuMessageSnapshot.copyMessage(newMessage);
        if (snapshot == null || (!prefs.isForce() && newSnapshot == null)) {
            return;
        }
        controller.executeForMessage(snapshot.getDialogId(), snapshot.getMessageId(),
                () -> processMessageEdited(snapshot, newSnapshot), "saveEditedMessage");
    }

    private void processMessageEdited(SaveMessageRequest prefs, TLRPC.Message newMessage) {
        boolean sameMedia;
        boolean saveHistory;
        try {
            saveHistory = AyuSaveExclusions.saveEditedMessageFor(controller.getCurrentAccount(), prefs.getDialogId(), MessageObject.getFromChatId(prefs.getMessage())) || prefs.isForce();
            if (!saveHistory && !AyuConfig.getSaveLocalOnline()) {
                return;
            }

            var oldMessage = prefs.getMessage();
            sameMedia = !prefs.isForce() && isSameMedia(oldMessage, newMessage);
            if (sameMedia && TextUtils.equals(oldMessage.message, newMessage.message)
                    && Arrays.equals(AyuMapper.serializeMultiple(oldMessage.entities), AyuMapper.serializeMultiple(newMessage.entities))
                    && isSameRichMessage(oldMessage, newMessage)) {
                return;
            }
            if (!prefs.isForce() && newMessage.from_id != null && newMessage.from_id.user_id != 0 && !newMessage.edit_hide) {
                var spy = controller.getAyuSpyControllerInternal();
                if (spy.saveOnlineActivity(newMessage.from_id.user_id, newMessage.edit_date)) {
                    spy.updateInterfaces();
                }
            }
        } catch (Throwable e) {
            AyuLog.e("onMessageEdited", e);
            return;
        }

        if (saveHistory) {
            saveEditedMessage(prefs, sameMedia);
        }
    }

    private static boolean isSameMedia(TLRPC.Message oldMessage, TLRPC.Message newMessage) {
        boolean sameMedia = oldMessage.media == newMessage.media ||
                (oldMessage.media != null && newMessage.media != null && oldMessage.media.getClass() == newMessage.media.getClass());

        if (oldMessage.media instanceof TLRPC.TL_messageMediaPhoto && newMessage.media instanceof TLRPC.TL_messageMediaPhoto) {
            if (oldMessage.media.photo != null && newMessage.media.photo != null) {
                sameMedia = oldMessage.media.photo.id == newMessage.media.photo.id;
            }
        } else if (oldMessage.media instanceof TLRPC.TL_messageMediaDocument && newMessage.media instanceof TLRPC.TL_messageMediaDocument) {
            if (oldMessage.media.document != null && newMessage.media.document != null) {
                sameMedia = oldMessage.media.document.id == newMessage.media.document.id;
            }
        }

        return sameMedia;
    }

    private static boolean isSameRichMessage(TLRPC.Message oldMessage, TLRPC.Message newMessage) {
        var oldRich = oldMessage.rich_message;
        var newRich = newMessage.rich_message;
        if (oldRich == null && newRich == null) {
            return true;
        }
        if (oldRich == null || newRich == null) {
            return false;
        }
        return Arrays.equals(AyuMapper.serializeSingle(oldRich), AyuMapper.serializeSingle(newRich));
    }

    private void saveEditedMessage(SaveMessageRequest prefs, boolean sameMedia) {
        var revision = new EditedMessage();
        controller.getAyuMapperInternal().map(prefs, revision);
        try {
            controller.getAyuMapperInternal().mapMedia(prefs, revision, !sameMedia);
        } catch (Exception e) {
            AyuLog.e("Failed to map media for edited message " + prefs.getMessageId(), e);
        }

        if (!sameMedia && !TextUtils.isEmpty(revision.mediaPath)) {
            var lastRevision = AyuData.getEditedMessageDao().getLastRevision(
                    controller.getUserId(),
                    prefs.getDialogId(),
                    prefs.getMessageId()
            );

            if (lastRevision != null
                    && !TextUtils.equals(revision.mediaPath, lastRevision.mediaPath)
                    && lastRevision.mediaPath != null
                    && !lastRevision.mediaPath.contains(AyuConfig.getSavePathFolder())) {
                AyuData.getEditedMessageDao().updateMediaPathForRevisionsBetweenDates(
                        controller.getUserId(),
                        prefs.getDialogId(),
                        prefs.getMessageId(),
                        lastRevision.mediaPath,
                        revision.mediaPath
                );
            }
        }

        AyuData.getEditedMessageDao().insert(revision);
    }

    public boolean hasAnyRevisions(long dialogId, int messageId) {
        return AyuData.getEditedMessageDao().hasAnyRevisions(controller.getUserId(), dialogId, messageId);
    }

    public List<EditedMessage> getRevisions(long dialogId, int messageId, int beforeDate, long beforeFakeId, int limit) {
        if (beforeDate == Integer.MAX_VALUE) {
            return AyuData.getEditedMessageDao().getAllRevisions(
                    controller.getUserId(),
                    dialogId,
                    messageId,
                    limit
            );
        }

        return AyuData.getEditedMessageDao().getAllRevisionsBefore(
                controller.getUserId(),
                dialogId,
                messageId,
                beforeDate,
                beforeFakeId,
                limit
        );
    }

    public boolean deleteRevision(long dialogId, long fakeId) {
        var revision = AyuData.getEditedMessageDao().getRevision(controller.getUserId(), dialogId, fakeId);
        if (revision == null) {
            return false;
        }

        AyuData.getEditedMessageDao().deleteRevision(controller.getUserId(), dialogId, fakeId);

        AttachmentsCacheManager.deleteUnreferencedMedia(revision.mediaPath);

        return true;
    }
}
