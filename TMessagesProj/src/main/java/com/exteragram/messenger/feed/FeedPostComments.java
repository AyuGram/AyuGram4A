package com.exteragram.messenger.feed;

import android.os.Bundle;

import com.exteragram.messenger.utils.chats.ChatUtils;
import com.exteragram.messenger.utils.chats.WidePosts;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

public final class FeedPostComments {

    private FeedPostComments() {
    }

    public interface Request {
        void cancel();
    }

    public static Request open(BaseFragment fragment, MessageObject post, Runnable onDone) {
        final int account = fragment.getCurrentAccount();
        final TLGen_Chat chat = MessagesController.getInstance(account).getChat(-post.getDialogId());
        if (chat == null) {
            onDone.run();
            return null;
        }
        final ConnectionsManager connections = ConnectionsManager.getInstance(account);
        final boolean[] cancelled = new boolean[1];
        final int[] requestId = new int[1];
        final TLMethod_messages_getDiscussionMessage req = new TLMethod_messages_getDiscussionMessage();
        req.peer = MessagesController.getInputPeer(chat);
        req.msg_id = post.getId();
        final int maxReadId = post.messageOwner.replies != null ? post.messageOwner.replies.read_max_id : -1;
        requestId[0] = connections.sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (cancelled[0]) {
                return;
            }
            final TLGen_messages_DiscussionMessage res = response instanceof TLGen_messages_DiscussionMessage ? (TLGen_messages_DiscussionMessage) response : null;
            TLRPC.Message root = null;
            if (res != null) {
                MessagesController.getInstance(account).putUsers(res.users, false);
                MessagesController.getInstance(account).putChats(res.chats, false);
                for (int i = 0; i < res.messages.size(); i++) {
                    if (!(res.messages.get(i) instanceof TLRPC.TL_messageEmpty)) {
                        root = res.messages.get(i);
                        break;
                    }
                }
            }
            if (root == null) {
                present(fragment, post, chat, req.msg_id, res, null, maxReadId, onDone);
                return;
            }
            final TLMethod_messages_getReplies getReplies = new TLMethod_messages_getReplies();
            getReplies.peer = MessagesController.getInstance(account).getInputPeer(root.peer_id);
            getReplies.msg_id = root.id;
            getReplies.limit = 30;
            getReplies.offset_id = maxReadId == 0 ? 1 : maxReadId;
            getReplies.add_offset = -getReplies.limit + 10;
            requestId[0] = connections.sendRequest(getReplies, (response2, error2) -> AndroidUtilities.runOnUIThread(() -> {
                if (cancelled[0]) {
                    return;
                }
                present(fragment, post, chat, req.msg_id, res, response2 instanceof TLGen_messages_Messages ? (TLGen_messages_Messages) response2 : null, maxReadId, onDone);
            }));
        }));
        return () -> {
            cancelled[0] = true;
            connections.cancelRequest(requestId[0], true);
        };
    }

    private static void present(BaseFragment fragment, MessageObject post, TLGen_Chat chat, int postId, TLGen_messages_DiscussionMessage res, TLGen_messages_Messages history, int maxReadId, Runnable onDone) {
        final int account = fragment.getCurrentAccount();
        if (fragment.getParentActivity() == null) {
            onDone.run();
            return;
        }
        final ArrayList<MessageObject> messages = new ArrayList<>();
        if (res != null) {
            for (int i = 0; i < res.messages.size(); i++) {
                final TLRPC.Message message = res.messages.get(i);
                if (message instanceof TLRPC.TL_messageEmpty) {
                    continue;
                }
                ChatUtils.applyChannelPostContent(message, post.messageOwner);
                message.isThreadMessage = true;
                final MessageObject messageObject = new MessageObject(account, message, true, true);
                WidePosts.registerCommentsPostContext(messageObject, chat, post);
                messages.add(messageObject);
            }
        }
        if (messages.isEmpty()) {
            onDone.run();
            BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.ChannelPostDeleted)).show();
            return;
        }
        if (history != null) {
            if (maxReadId != 1 && maxReadId != 0 && maxReadId != res.read_inbox_max_id) {
                history = null;
            } else if (!history.messages.isEmpty()) {
                final TLRPC.Message first = history.messages.get(0);
                final int replyId = first != null && first.reply_to != null ? (first.reply_to.reply_to_top_id != 0 ? first.reply_to.reply_to_top_id : first.reply_to.reply_to_msg_id) : 0;
                if (replyId != messages.get(messages.size() - 1).getId()) {
                    history = null;
                }
            }
        }
        final long dialogId = messages.get(0).getDialogId();
        final Bundle args = new Bundle();
        args.putLong("chat_id", -dialogId);
        args.putInt("message_id", Math.max(1, res.read_inbox_max_id));
        args.putInt("unread_count", res.unread_count);
        args.putBoolean("historyPreloaded", history != null);
        final ChatActivity chatActivity = new ChatActivity(args);
        chatActivity.setThreadMessages(messages, chat, postId, res.read_inbox_max_id, res.read_outbox_max_id, null);
        if (post.messageOwner.replies != null && chatActivity.getThreadMessage() != null && chatActivity.getThreadMessage().messageOwner.replies != null) {
            post.messageOwner.replies.replies = chatActivity.getThreadMessage().messageOwner.replies.replies;
        }
        final boolean[] opened = new boolean[1];
        final Runnable open = () -> {
            if (opened[0]) {
                return;
            }
            opened[0] = true;
            onDone.run();
            if (fragment.getParentActivity() != null) {
                fragment.presentFragment(chatActivity);
            }
        };
        if (history == null) {
            open.run();
            return;
        }
        int firstUnread = 0;
        for (int i = history.messages.size() - 1; i >= 0; i--) {
            final TLRPC.Message message = history.messages.get(i);
            if (message.id > maxReadId && !message.out) {
                firstUnread = message.id;
                break;
            }
        }
        final int firstUnreadId = firstUnread;
        final int guid = chatActivity.getClassGuid();
        final int lastThreadId = messages.get(messages.size() - 1).getId();
        final TLGen_messages_Messages loaded = history;
        final NotificationCenter center = NotificationCenter.getInstance(account);
        final NotificationCenter.NotificationCenterDelegate observer = new NotificationCenter.NotificationCenterDelegate() {
            @Override
            public void didReceivedNotification(int id, int account1, Object... notificationArgs) {
                if (id == NotificationCenter.messagesDidLoad && (Integer) notificationArgs[10] == guid) {
                    center.removeObserver(this, NotificationCenter.messagesDidLoad);
                    open.run();
                    AndroidUtilities.runOnUIThread(() -> chatActivity.didReceivedNotification(id, account1, notificationArgs), 50);
                }
            }
        };
        center.addObserver(observer, NotificationCenter.messagesDidLoad);
        AndroidUtilities.runOnUIThread(() -> {
            if (!opened[0]) {
                center.removeObserver(observer, NotificationCenter.messagesDidLoad);
                args.putBoolean("historyPreloaded", false);
                open.run();
            }
        }, 3000);
        Utilities.stageQueue.postRunnable(() -> MessagesController.getInstance(account).processLoadedMessages(loaded, loaded.messages.size(), dialogId, 0, 30, maxReadId, 0, false, guid, firstUnreadId, 0, 0, 0, 2, true, 0, lastThreadId, 1, false, 0, true, false, null));
    }
}
