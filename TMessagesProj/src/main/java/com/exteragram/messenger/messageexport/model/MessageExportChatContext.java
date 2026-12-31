/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messageexport.model;

import android.text.TextUtils;
import android.util.SparseArray;

import com.exteragram.messenger.ExteraConfig;

import com.exteragram.messenger.utils.chats.WidePosts;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;

import java.util.HashSet;
import java.util.function.IntConsumer;

public final class MessageExportChatContext {

    public static final int CARD_MARGIN = 12;

    private static final int CARD_EDGE = 4;
    private static final int AVATAR_TEXT_RIGHT_SPACE = 41;
    private static final int CODE_RIGHT_SPACE = 21;
    private static final int AVATAR_CODE_RIGHT_SPACE = 25;
    private static final int AVATAR_FILE_RIGHT_SPACE = 53;
    private static final int AVATAR_CAPTIONED_FILE_RIGHT_SPACE = 32;
    private static final int AVATAR_MEDIA_RIGHT_SPACE = 43;
    private static final int AVATAR_MUSIC_RIGHT_SPACE = 42;
    private static final int AVATAR_CONTENT_RIGHT_SPACE = 53;
    private static final int AVATAR_SPACE = 52;
    private static final int FIT_STEPS = 6;

    public final int account;
    public final TLGen_Chat chat;
    public final TLGen_User user;
    public final Theme.ResourcesProvider resourcesProvider;

    private final boolean isChat;
    private final boolean isPrivate;
    private final boolean isMegagroup;
    private final boolean isForum;
    private final boolean isMonoForum;
    private final boolean isThreadChat;
    private final boolean isForumGeneral;
    private final boolean isSavedChat;
    private final boolean isBot;
    private final boolean isRepliesChat;
    private final boolean hasDiscussion;
    private final long linkedChatId;
    final boolean forumAsMessages;
    private final HashSet<Long> pinnedKeys = new HashSet<>();

    public MessageExportChatContext(ChatActivity fragment, SparseArray<MessageObject>[] selected) {
        this(fragment.getCurrentAccount(), fragment.getCurrentChat(), fragment.getCurrentUser(), fragment.getResourceProvider(),
                fragment.getThreadId() != 0, fragment.isTopic ? fragment.getTopicId() : 0, fragment.isTopic, fragment.getChatMode() == ChatActivity.MODE_SAVED,
                fragment.getCurrentChatInfo() != null ? fragment.getCurrentChatInfo().linked_chat_id : 0, fragment.isForumInViewAsMessagesMode());
        for (SparseArray<MessageObject> array : selected) {
            for (int i = 0; i < array.size(); i++) {
                MessageObject message = array.valueAt(i);
                if (fragment.isMessagePinned(message.getId())) {
                    pinnedKeys.add(pinnedKey(message));
                }
            }
        }
    }

    public MessageExportChatContext(int account, TLGen_Chat chat, TLGen_User user, Theme.ResourcesProvider resourcesProvider, boolean isThread, long topicId, boolean isTopic, boolean isSavedChat, long linkedChatId, boolean forumAsMessages) {
        this.account = account;
        this.chat = chat;
        this.user = user;
        this.resourcesProvider = resourcesProvider;
        this.isSavedChat = isSavedChat;
        this.linkedChatId = linkedChatId;
        this.forumAsMessages = forumAsMessages;
        isChat = chat != null || UserObject.isUserSelf(user) || UserObject.isReplyUser(user);
        isPrivate = user != null && !isChat;
        isMegagroup = ChatObject.isChannel(chat) && chat != null && chat.megagroup;
        isForum = ChatObject.isForum(chat);
        isMonoForum = ChatObject.isMonoForum(chat);
        isThreadChat = (isThread || isForum && isTopic) && !isMonoForum;
        isForumGeneral = isForum && isTopic && topicId == 1;
        isBot = user != null && user.bot;
        isRepliesChat = UserObject.isReplyUser(user);
        hasDiscussion = ChatObject.isChannel(chat) && chat != null && chat.has_link && !chat.megagroup;
    }

    private static long pinnedKey(MessageObject message) {
        long groupId = message.getGroupId();
        return groupId != 0 ? groupId : -message.getId();
    }

    public boolean isForum() {
        return isForum;
    }

    public boolean isMonoForum() {
        return isMonoForum;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    private boolean hasAdmins() {
        return chat != null && !ChatObject.isChannelAndNotMegaGroup(chat) && !UserObject.isBotForum(user);
    }

    public boolean isAdmin(long uid) {
        return hasAdmins() && MessagesController.getInstance(account).isAdmin(chat.id, uid);
    }

    public boolean isOwner(long uid) {
        return hasAdmins() && MessagesController.getInstance(account).isOwner(chat.id, uid);
    }

    public String getAdminRank(long uid) {
        return hasAdmins() ? MessagesController.getInstance(account).getAdminRank(chat.id, uid) : null;
    }

    boolean isSelfOrReplies() {
        return UserObject.isUserSelf(user) || UserObject.isReplyUser(user);
    }

    public void apply(ChatMessageCell cell, MessageObject message) {
        cell.isChat = (isChat || isPrivate && ExteraConfig.getMessageExportAuthors()) && !hidesSource(message) && !hidesAvatar(message);
        cell.isMegagroup = isMegagroup;
        cell.isForum = isForum;
        cell.isMonoForum = isMonoForum;
        cell.isThreadChat = isThreadChat;
        cell.isForumGeneral = isForumGeneral;
        cell.isSavedChat = isSavedChat;
        cell.isBot = isBot;
        cell.isRepliesChat = isRepliesChat;
        cell.hasDiscussion = hasDiscussion;
        cell.linkedChatId = linkedChatId;
        cell.isPinned = pinnedKeys.contains(pinnedKey(message));
    }

    public boolean addsAuthor(MessageObject message) {
        return showsSource(message) || isPrivate && ExteraConfig.getMessageExportAuthors() && !message.isOutOwner();
    }

    public boolean namesAuthor(MessageObject message) {
        return addsAuthor(message) || hidesAvatar(message);
    }

    boolean hidesAvatar(MessageObject message) {
        if (!message.isRoundVideo() || message.isCompactMode() || hidesSource(message)) {
            return false;
        }
        return addsAuthor(message) || isChat && !message.isOutOwner() && message.needDrawForwarded() && message.needDrawAvatar();
    }

    void applyMessage(MessageObject message) {
        WidePosts.setProfileHidden(message, hidesSource(message));
        boolean avatar = addsAuthor(message) && !hidesAvatar(message);
        boolean notime = !ExteraConfig.getMessageExportTime();
        if (message.forceAvatar != avatar || message.notime != notime) {
            message.forceAvatar = avatar;
            message.notime = notime;
            message.resetLayout();
        }
    }

    public static int getWidthCompensation(MessageObject message) {
        int compensation = getSafeWidthCompensation(message);
        return isFittedToCard(message) ? Math.max(compensation, AndroidUtilities.dp(CARD_MARGIN * 2 + AVATAR_SPACE)) : compensation;
    }

    public static boolean isFittedToCard(MessageObject message) {
        if (message == null || !message.forceAvatar || message.isOutOwner() || message.getGroupId() != 0 || getSafeWidthCompensation(message) == 0) {
            return false;
        }
        return switch (message.type) {
            case MessageObject.TYPE_PHOTO, MessageObject.TYPE_VIDEO, MessageObject.TYPE_GIF ->
                    isLandscape(message) || !TextUtils.isEmpty(message.caption) || message.hasReactions();
            case MessageObject.TYPE_MUSIC, MessageObject.TYPE_POLL, MessageObject.TYPE_VOICE, MessageObject.TYPE_CONTACT,
                    MessageObject.TYPE_GEO, MessageObject.TYPE_PHONE_CALL -> true;
            default -> false;
        };
    }

    public static void fitToCard(ChatMessageCell cell, int cardWidth, IntConsumer layout) {
        MessageObject message = cell.getMessageObject();
        int low = getSafeWidthCompensation(message);
        int high = getWidthCompensation(message);
        int limit = cardWidth - AndroidUtilities.dp(CARD_EDGE);
        int compensation = high;
        for (int i = 0; i < FIT_STEPS; i++) {
            int free = limit - cell.getBackgroundDrawableRight();
            if (free >= 0) {
                low = compensation;
                if (free <= AndroidUtilities.dp(1) || compensation >= high) {
                    return;
                }
            } else {
                high = compensation - 1;
            }
            if (high - low <= AndroidUtilities.dp(1)) {
                break;
            }
            compensation = Math.max(low, Math.min(high, i == 0 ? compensation + free : (low + high + 1) / 2));
            layout.accept(cardWidth + compensation);
        }
        if (compensation != low) {
            layout.accept(cardWidth + low);
        }
    }

    private static int getSafeWidthCompensation(MessageObject message) {
        if (message == null || isCompactIn(message) || WidePosts.isEnabledFor(message)) {
            return 0;
        }
        if (message.getDialogId() >= 0 && message.messageOwner.paid_message_stars > 0 || message.messageOwner.suggested_post != null) {
            return 0;
        }
        if (isGroupedMedia(message)) {
            return AndroidUtilities.dp(CARD_MARGIN) * 2;
        }
        int space;
        switch (message.type) {
            case MessageObject.TYPE_TEXT:
                if (hasCode(message)) {
                    return AndroidUtilities.dp((!message.isOutOwner() && message.needDrawAvatar() ? AVATAR_CODE_RIGHT_SPACE : CODE_RIGHT_SPACE) - CARD_EDGE);
                }
                space = AVATAR_TEXT_RIGHT_SPACE;
                break;
            case MessageObject.TYPE_FILE:
                space = TextUtils.isEmpty(message.caption) ? AVATAR_FILE_RIGHT_SPACE : AVATAR_CAPTIONED_FILE_RIGHT_SPACE;
                break;
            case MessageObject.TYPE_PHOTO:
            case MessageObject.TYPE_VIDEO:
            case MessageObject.TYPE_GIF:
                space = isLandscape(message) || !TextUtils.isEmpty(message.caption) && AndroidUtilities.displaySize.x >= AndroidUtilities.dp(360) ? AVATAR_MEDIA_RIGHT_SPACE : 0;
                break;
            case MessageObject.TYPE_MUSIC:
                space = AVATAR_MUSIC_RIGHT_SPACE;
                break;
            case MessageObject.TYPE_POLL:
            case MessageObject.TYPE_VOICE:
            case MessageObject.TYPE_CONTACT:
            case MessageObject.TYPE_GEO:
            case MessageObject.TYPE_PHONE_CALL:
                space = AVATAR_CONTENT_RIGHT_SPACE;
                break;
            default:
                return 0;
        }
        if (message.forceAvatar && space > 0) {
            return AndroidUtilities.dp(space - CARD_EDGE);
        }
        return AndroidUtilities.dp(CARD_MARGIN) * 2;
    }

    private static boolean isLandscape(MessageObject message) {
        TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(message.photoThumbs, AndroidUtilities.getPhotoSize());
        return size != null && size.w >= size.h;
    }

    public static int limitHeaderWidth(ChatMessageCell cell, int width, int cardWidth) {
        MessageObject message = cell.getMessageObject();
        if (message == null || message.type != MessageObject.TYPE_TEXT || message.messageOwner.reply_to == null || message.isOutOwner() || message.isCompactMode() || WidePosts.isEnabledFor(message)) {
            return width;
        }
        TLRPC.MessageReplyHeader reply = message.messageOwner.reply_to;
        int space = 31 + (reply.quote ? 28 : 12) + (reply.todo_item_id != 0 || reply.poll_option != null ? 16 : 0);
        return Math.min(width, cardWidth - AndroidUtilities.dp((cell.needDrawAvatarOutside() ? 48 : 0) + space + CARD_EDGE));
    }

    public static int fitReactionsWidth(ChatMessageCell cell, int width, int cardWidth) {
        MessageObject message = cell.getMessageObject();
        if (message == null || cardWidth <= 0 || isCompactIn(message) || WidePosts.isEnabledFor(message)) {
            return width;
        }
        float share;
        if (message.isRoundVideo()) {
            share = 1f;
        } else if (message.type == MessageObject.TYPE_EMOJIS) {
            share = .5f;
        } else if (message.isAnyKindOfSticker() || message.isAnimatedEmoji()) {
            share = .5f + (ExteraConfig.getStickerSize() - 14f) / 30;
        } else {
            return width;
        }
        int left = message.isOutOwner() ? AndroidUtilities.dp(16) : (cell.needDrawAvatarOutside() ? AndroidUtilities.dp(48) : 0) + AndroidUtilities.dp(11);
        int wider = width + (int) (AndroidUtilities.dp(CARD_MARGIN) * 2 * share);
        return Math.max(width, Math.min(wider, cardWidth - left - AndroidUtilities.dp(CARD_EDGE)));
    }

    public static int limitKeyboardWidth(ChatMessageCell cell, int width, int cardWidth) {
        MessageObject message = cell.getMessageObject();
        if (message == null || isCompactIn(message)) {
            return width;
        }
        int left = message.isOutOwner() ? AndroidUtilities.dp(11) : cell.getBackgroundDrawableLeft() + AndroidUtilities.dp(8);
        return Math.min(width, cardWidth - left - AndroidUtilities.dp(CARD_EDGE));
    }

    private static boolean isGroupedMedia(MessageObject message) {
        return message.getGroupId() != 0 && (message.type == MessageObject.TYPE_PHOTO || message.type == MessageObject.TYPE_VIDEO || message.type == MessageObject.TYPE_GIF);
    }

    public static boolean isCompactIn(MessageObject message) {
        return message.isCompactMode() && !message.isOutOwner();
    }

    private static boolean hasCode(MessageObject message) {
        for (TLRPC.MessageEntity entity : message.messageOwner.entities) {
            if (entity instanceof TLRPC.TL_messageEntityPre) {
                return true;
            }
        }
        return false;
    }

    private static boolean hidesSource(MessageObject message) {
        return !ExteraConfig.getMessageExportSource() && isIncomingPost(message);
    }

    private static boolean isIncomingPost(MessageObject message) {
        return message.messageOwner != null && message.messageOwner.post && !message.isOutOwner();
    }

    public static boolean showsSource(MessageObject message) {
        return ExteraConfig.getMessageExportSource() && isIncomingPost(message);
    }
}
