/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed;

import com.exteragram.messenger.utils.chats.DoubleTapUtils;
import com.exteragram.messenger.utils.chats.MessageCopyUtils;
import com.radolyn.ayugram.AyuConstants;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.Cells.Messages.ChatItemType;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.Calendar;

public final class FeedMessageUtils {

    private FeedMessageUtils() {
    }

    public static boolean isPostRow(MessageObject row) {
        return row != null && !row.isDateObject && row.type != MessageObject.TYPE_LOADING && !row.isSponsored();
    }

    public static TLGen_Chat resolveDisplayChannel(MessageObject messageObject) {
        if (messageObject == null
                || messageObject.messageOwner == null
                || messageObject.searchType != ChatActivity.SEARCH_FEED
                || messageObject.preview
                || messageObject.isSponsored()
                || messageObject.type == MessageObject.TYPE_JOINED_CHANNEL
                || !messageObject.messageOwner.post
                || messageObject.messageOwner.action != null
                || messageObject.messageOwner.peer_id == null
                || messageObject.messageOwner.peer_id.channel_id == 0) {
            return null;
        }
        TLGen_Chat channel = MessagesController.getInstance(messageObject.currentAccount)
                .getChat(messageObject.messageOwner.peer_id.channel_id);
        return ChatObject.isChannelAndNotMegaGroup(channel) ? channel : null;
    }

    public static boolean hasProfileSignature(MessageObject messageObject) {
        TLGen_Chat channel = resolveDisplayChannel(messageObject);
        return channel != null && channel.signature_profiles;
    }

    public static boolean shouldMergePosts(
            MessageObject upper,
            TLGen_Chat upperChannel,
            MessageObject lower,
            TLGen_Chat lowerChannel
    ) {
        return upperChannel != null
                && lowerChannel != null
                && upperChannel.id == lowerChannel.id
                && upper.contentType == lower.contentType
                && !(upper.messageOwner.reply_markup instanceof TLRPC.TL_replyInlineMarkup)
                && upper.isOutOwner() == lower.isOutOwner()
                && Math.abs(upper.messageOwner.date - lower.messageOwner.date) <= 5 * 60
                && lower.messageOwner.paid_message_stars <= 0
                && DialogObject.getPeerDialogId(upper.messageOwner.guestchat_via_from)
                    == DialogObject.getPeerDialogId(lower.messageOwner.guestchat_via_from);
    }

    public static MessageObject createUnreadDivider(int currentAccount, int stableId) {
        TLRPC.Message dateMsg = new TLRPC.TL_message();
        dateMsg.message = "";
        dateMsg.id = 0;
        MessageObject dateObj = new MessageObject(currentAccount, dateMsg, false, false);
        dateObj.type = MessageObject.TYPE_LOADING;
        dateObj.contentType = ChatItemType.UNREAD;
        dateObj.stableId = stableId;
        return dateObj;
    }

    public static MessageObject createDateHeader(int currentAccount, MessageObject baseMsg, int stableId) {
        TLRPC.Message dateMsg = new TLRPC.TL_message();
        dateMsg.message = LocaleController.formatDateChat(baseMsg.messageOwner.date);
        dateMsg.id = 0;
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(((long) baseMsg.messageOwner.date) * 1000);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        dateMsg.date = (int) (calendar.getTimeInMillis() / 1000);
        MessageObject dateObj = new MessageObject(currentAccount, dateMsg, false, false);
        dateObj.type = MessageObject.TYPE_DATE;
        dateObj.contentType = ChatItemType.ACTION;
        dateObj.isDateObject = true;
        dateObj.stableId = stableId;
        return dateObj;
    }

    public static TLGen_InputPeer getInputPeerForMessageRequest(MessagesController messagesController, long dialogId, boolean feedSearch, MessageObject messageObject) {
        return messagesController.getInputPeer(feedSearch && messageObject != null ? messageObject.getDialogId() : dialogId);
    }

    public static boolean matchesPlaybackNotification(int currentAccount, MessageObject messageObject, int messageId) {
        if (messageObject == null) {
            return false;
        }
        if (messageObject.getId() == messageId) {
            return true;
        }
        FeedController feedController = FeedController.peekInstance(currentAccount);
        if (feedController == null) {
            return false;
        }
        long dialogId = feedController.resolveRealDialogId(messageId);
        return dialogId != 0 && dialogId == messageObject.getDialogId() && feedController.resolveRealMessageId(dialogId, messageId) == messageObject.getFeedRealId();
    }

    public static int getPlaybackScrollMessageId(boolean feedSearch, long dialogId, MessageObject messageObject) {
        if (messageObject != null && messageObject.searchType == ChatActivity.SEARCH_FEED && !feedSearch && messageObject.getDialogId() == dialogId) {
            return messageObject.getRealId();
        }
        return messageObject != null ? messageObject.getId() : 0;
    }

    public static MessageObject getForwardingMessageObject(int currentAccount, boolean feedSearch, MessageObject messageObject) {
        if (!feedSearch || messageObject == null || messageObject.getId() == messageObject.getRealId()) {
            return messageObject;
        }
        TLRPC.Message message = MessageCopyUtils.copyMessage(messageObject.messageOwner);
        message.id = messageObject.getRealId();
        message.realId = 0;
        message.dialog_id = messageObject.getDialogId();
        MessageObject result = new MessageObject(currentAccount, message, messageObject.replyMessageObject, null, null, null, null, false, true, 0, false, false, false);
        result.isPrimaryGroupMessage = messageObject.isPrimaryGroupMessage;
        result.localGroupId = messageObject.localGroupId;
        result.copyStableParams(messageObject);
        return result;
    }

    public static MessageObject createReplacement(int currentAccount, long dialogId, MessageObject source) {
        if (source == null) {
            return null;
        }
        FeedController feedController = FeedController.getInstance(currentAccount);
        MessageObject old = feedController.getMessage(dialogId, source.getRealId());
        if (old == null) {
            return null;
        }
        MessageObject replacement = createReplacementFor(currentAccount, old, source);
        feedController.replaceMessage(old, replacement);
        return replacement;
    }

    static MessageObject createReplacementFor(int currentAccount, MessageObject old, MessageObject source) {
        TLRPC.Message msg = MessageCopyUtils.copyMessage(source.messageOwner);
        msg.id = old.getId();
        msg.realId = old.getRealId();
        msg.dialog_id = old.getDialogId();
        MessageObject replacement = new MessageObject(currentAccount, msg, old.replyMessageObject, null, null, null, null, true, true, 0, false, false, false, ChatActivity.SEARCH_FEED);
        replacement.isPrimaryGroupMessage = old.isPrimaryGroupMessage;
        replacement.localGroupId = old.localGroupId;
        replacement.copyStableParams(old);
        return replacement;
    }

    public static ArrayList<MessageObject> createReplacements(int currentAccount, long dialogId, ArrayList<MessageObject> sources) {
        ArrayList<MessageObject> replacements = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            MessageObject replacement = createReplacement(currentAccount, dialogId, sources.get(i));
            if (replacement != null) {
                replacements.add(replacement);
            }
        }
        return replacements;
    }

    public static boolean isAllowedFeedOption(int option) {
        return switch (option) {
            case ChatActivity.OPTION_REPLY, ChatActivity.OPTION_FORWARD, ChatActivity.OPTION_COPY, ChatActivity.OPTION_COPY_LINK,
                 ChatActivity.OPTION_COPY_PHONE_NUMBER, ChatActivity.OPTION_COPY_PHOTO, ChatActivity.OPTION_SAVE_MESSAGE,
                 ChatActivity.OPTION_SAVE_TO_GALLERY, ChatActivity.OPTION_SAVE_TO_GALLERY2, ChatActivity.OPTION_GENERATE,
                 ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC, ChatActivity.OPTION_SHARE,
                 ChatActivity.OPTION_OPEN_IN_EXTERNAL_APP, ChatActivity.OPTION_TRANSLATE,
                 AyuConstants.OPTION_EDITS_HISTORY,
                 ChatActivity.OPTION_STATISTICS, ChatActivity.OPTION_UNVOTE,
                 ChatActivity.OPTION_VIEW_STATISTICS -> true;
            default -> false;
        };
    }

    public static boolean isAllowedDoubleTapAction(int action) {
        return switch (action) {
            case DoubleTapUtils.ACTION_REACTIONS, DoubleTapUtils.ACTION_REPLY, DoubleTapUtils.ACTION_COPY,
                 DoubleTapUtils.ACTION_FORWARD, DoubleTapUtils.ACTION_SAVE, DoubleTapUtils.ACTION_TRANSLATE -> true;
            default -> false;
        };
    }

    public static boolean isAllowedSwipeAction(int action) {
        return action != DoubleTapUtils.ACTION_REACTIONS && isAllowedDoubleTapAction(action);
    }

    public static void filterAllowedOptions(
            ArrayList<CharSequence> items,
            ArrayList<Integer> options,
            ArrayList<Integer> icons
    ) {
        for (int i = options.size() - 1; i >= 0; i--) {
            if (!isAllowedFeedOption(options.get(i))) {
                icons.remove(i);
                items.remove(i);
                options.remove(i);
            }
        }
    }

    public static void copyFeedPostLink(ChatActivity fragment, MessageObject messageObject) {
        if (fragment == null || messageObject == null) {
            return;
        }
        TLGen_Chat channel = fragment.getMessagesController().getChat(-messageObject.getDialogId());
        if (!ChatObject.isChannel(channel)) {
            return;
        }
        TLMethod_channels_exportMessageLink req = new TLMethod_channels_exportMessageLink();
        req.id = messageObject.getRealId();
        req.channel = MessagesController.getInputChannel(channel);
        fragment.getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (response instanceof TLGen_ExportedMessageLink) {
                String link = ((TLGen_ExportedMessageLink) response).link;
                if (AndroidUtilities.addToClipboard(link) && BulletinFactory.canShowBulletin(fragment)) {
                    BulletinFactory.of(fragment).createCopyLinkBulletin(link.contains("/c/")).show();
                }
            }
        }));
    }

    public static void copyTranslationState(MessageObject source, MessageObject target) {
        MessageCopyUtils.copyTranslationState(source, target);
    }
}
