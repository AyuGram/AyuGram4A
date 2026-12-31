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

import com.radolyn.ayugram.utils.AyuMessageSnapshot;
import com.radolyn.ayugram.AyuConstants;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

public class SaveMessageRequest {
    public enum Source { UI_OBJECT, STORAGE_ROW, SAME_BATCH_UPDATE, NOTIFICATION }

    private Source source = Source.UI_OBJECT;
    private long capturedAt = System.currentTimeMillis();
    private TLRPC.Message message;
    private long dialogId = -1;
    private long topicId = -1;
    private long monoForumTopicId = -1;
    private int messageId = -1;
    private int requestCatchTime = -1;
    private boolean force = false;

    public SaveMessageRequest(TLRPC.Message msg, long dialogId, long topicId, int messageId, int requestCatchTime) {
        this.message = msg;
        this.dialogId = dialogId;
        this.topicId = topicId;
        this.messageId = messageId;
        this.requestCatchTime = requestCatchTime >= AyuConstants.MIN_DATE ? requestCatchTime : (int) (System.currentTimeMillis() / 1000);
        this.monoForumTopicId = MessageObject.getMonoForumTopicId(msg);
    }

    public SaveMessageRequest(int currentAccount, TLRPC.Message msg) {
        if (msg == null) {
            return;
        }

        this.message = msg;
        this.dialogId = MessageObject.getDialogId(msg);
        this.topicId = MessageObject.getDialogId(message) == UserConfig.getInstance(currentAccount).getClientUserId() ? 0 : MessageObject.getTopicId(currentAccount, msg, MessagesController.getInstance(currentAccount).isForum(msg));
        this.messageId = msg.id;
        this.requestCatchTime = (int) (System.currentTimeMillis() / 1000);
        this.monoForumTopicId = MessageObject.getMonoForumTopicId(msg);
        if (this.topicId == 0 && MessagesController.getInstance(currentAccount).isMonoForum(this.dialogId)) {
            this.topicId = this.monoForumTopicId;
        }
    }

    public SaveMessageRequest snapshot() {
        var copy = AyuMessageSnapshot.copyMessage(message);
        if (copy == null) {
            return null;
        }
        var result = new SaveMessageRequest(copy, dialogId, topicId, messageId, requestCatchTime);
        result.force = force;
        result.source = source;
        result.capturedAt = capturedAt;
        return result;
    }

    public Source getSource() {
        return source;
    }

    public void setSource(Source source) {
        this.source = source;
    }

    public long getCapturedAt() {
        return capturedAt;
    }

    public TLRPC.Message getMessage() {
        return message;
    }

    public void setMessage(TLRPC.Message message) {
        this.message = message;
    }

    public long getDialogId() {
        return dialogId;
    }

    public void setDialogId(long dialogId) {
        if (dialogId == 0) {
            return;
        }

        this.dialogId = dialogId;
    }

    public long getTopicId() {
        return topicId;
    }

    public void setTopicId(long topicId) {
        this.topicId = topicId;
    }

    public int getMessageId() {
        return messageId;
    }

    public void setRequestCatchTime(int date) {
        if (date >= AyuConstants.MIN_DATE) {
            requestCatchTime = date;
        }
    }

    public int getRequestCatchTime() {
        return requestCatchTime;
    }

    public long getMonoForumTopicId() {
        return monoForumTopicId;
    }

    public boolean isForce() {
        return force;
    }

    public void forceSaveEdited() {
        this.force = true;
    }
}
