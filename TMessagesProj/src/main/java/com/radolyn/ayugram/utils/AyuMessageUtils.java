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

import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.Pair;

import androidx.collection.LongSparseArray;

import com.exteragram.messenger.utils.chats.ChatUtils;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuState;
import com.radolyn.ayugram.controllers.AyuGhostController;
import com.radolyn.ayugram.utils.filters.AyuRichMessageTextExtractor;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.TranscribeButton;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import kotlin.Triple;

public class AyuMessageUtils {
    private static final int MIN_SCHEDULE_TIME_SECONDS = 10;
    private static final int SCHEDULE_TIME_MARGIN_SECONDS = 2;

    private static SpannableStringBuilder trashBinIcon; // 1
    private static SpannableStringBuilder crossIcon; // 2
    private static SpannableStringBuilder eyeCrossedIcon; // 3

    private static final LinkedHashMap<String, Boolean> pseudoReplyGroupIds = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > 16;
        }
    };

    private static SpannableStringBuilder oneViewIcon;
    private static SpannableStringBuilder expiringIcon;
    private static SpannableStringBuilder burntIcon;

    public static final int INLINE_SLOT_TEXT = 0;
    public static final int INLINE_SLOT_LINK = 1;
    private static final SpannableStringBuilder[][] inlineIcons = new SpannableStringBuilder[2][3];

    public static int[] deletedColors = {
            0xffff0000,
            0xffdc2626,
            0xffdb2777,
            0xffc026d3,
            0xff9333ea,
            0xff4f46e5,
            0xff2563eb,
    };

    public static void reinitializeIcons() {
        trashBinIcon = null;
        for (var slot : inlineIcons) {
            Arrays.fill(slot, null);
        }
        initializeIcons();
    }

    private static void initializeIcons() {
        if (trashBinIcon != null) {
            return;
        }

        trashBinIcon = new SpannableStringBuilder("\u200B");
        var trashBin = new ColoredImageSpan(Theme.chat_trashBinDrawable);
        if (AyuConfig.getDeletedIconColor() > 0) {
            trashBin.setOverrideColor(deletedColors[AyuConfig.getDeletedIconColor() - 1]);
        }
        trashBinIcon.setSpan(trashBin, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        crossIcon = new SpannableStringBuilder("\u200B");
        var cross = new ColoredImageSpan(Theme.chat_crossDrawable);
        if (AyuConfig.getDeletedIconColor() > 0) {
            cross.setOverrideColor(deletedColors[AyuConfig.getDeletedIconColor() - 1]);
        }
        crossIcon.setSpan(cross, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        eyeCrossedIcon = new SpannableStringBuilder("\u200B");
        var eyeCrossed = new ColoredImageSpan(Theme.chat_eyeCrossedDrawable);
        eyeCrossed.setTranslateX(-AndroidUtilities.dp(1));
        if (AyuConfig.getDeletedIconColor() > 0) {
            eyeCrossed.setOverrideColor(deletedColors[AyuConfig.getDeletedIconColor() - 1]);
        }
        eyeCrossedIcon.setSpan(eyeCrossed, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        oneViewIcon = new SpannableStringBuilder("\u200B");
        oneViewIcon.setSpan(new ColoredImageSpan(Theme.chat_oneViewDrawable), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        expiringIcon = new SpannableStringBuilder("\u200B");
        expiringIcon.setSpan(new ColoredImageSpan(Theme.chat_expiringDrawable), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        burntIcon = new SpannableStringBuilder("\u200B");
        burntIcon.setSpan(new ColoredImageSpan(Theme.chat_burntDrawable), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    public static CharSequence getDeletedIcon() {
        initializeIcons();

        if (AyuConfig.getDeletedIcon() == 0) {
            return new SpannableStringBuilder();
        }

        return new SpannableStringBuilder().append(
                AyuConfig.getDeletedIcon() == 1 ? trashBinIcon :
                        AyuConfig.getDeletedIcon() == 2 ? crossIcon :
                                eyeCrossedIcon
        );
    }

    public static int getDeletedIconWidth() {
        initializeIcons();

        if (AyuConfig.getDeletedIcon() == 0) {
            return 0;
        }

        return
                AyuConfig.getDeletedIcon() == 1 ? Theme.chat_trashBinDrawable.getIntrinsicWidth() :
                        AyuConfig.getDeletedIcon() == 2 ? Theme.chat_crossDrawable.getIntrinsicWidth() :
                                Theme.chat_eyeCrossedDrawable.getIntrinsicWidth();
    }

    public static CharSequence getDeletedIconInline(int slot) {
        initializeIcons();

        var icon = AyuConfig.getDeletedIcon();
        if (icon == 0) {
            return new SpannableStringBuilder();
        }

        var cached = inlineIcons[slot][icon - 1];
        if (cached != null) {
            return cached;
        }

        var drawable = icon == 1 ? Theme.chat_trashBinDrawable :
                icon == 2 ? Theme.chat_crossDrawable :
                        Theme.chat_eyeCrossedDrawable;
        if (drawable == null) {
            return new SpannableStringBuilder();
        }

        var state = drawable.getConstantState();
        if (state != null) {
            drawable = state.newDrawable().mutate();
        }

        var sb = new SpannableStringBuilder("​ ");
        var span = new ColoredImageSpan(drawable);
        if (icon == 3) {
            span.setTranslateX(-AndroidUtilities.dp(1));
        }
        sb.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        inlineIcons[slot][icon - 1] = sb;
        return sb;
    }

    private static CharSequence getBurntIcon() {
        initializeIcons();
        return new SpannableStringBuilder().append(burntIcon);
    }

    private static int getBurntIconWidth() {
        initializeIcons();
        return Theme.chat_burntDrawable.getIntrinsicWidth();
    }

    public static Drawable getDeletedIconPreviewDrawable() {
        if (AyuConfig.getDeletedIcon() == 0) {
            return null;
        }

        return
                AyuConfig.getDeletedIcon() == 1 ? Theme.chat_trashBinPreviewDrawable :
                        AyuConfig.getDeletedIcon() == 2 ? Theme.chat_crossPreviewDrawable :
                                Theme.chat_eyeCrossedPreviewDrawable;
    }

    private static boolean canHoldCaption(TLRPC.TL_document document) {
        if (document == null) {
            return false;
        }

        for (var attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeSticker || attribute instanceof TLRPC.TL_documentAttributeCustomEmoji) {
                return false;
            }
            if (attribute instanceof TLRPC.TL_documentAttributeVideo && attribute.round_message) {
                return false;
            }
        }

        return !MessageObject.isAnimatedStickerDocument(document, true);
    }

    public static Pair<String, String> prependPseudoReply(String message, String caption, TLRPC.TL_photo photo, TLRPC.TL_document document, String groupId, long peer, ChatActivity.ReplyQuote replyQuote, MessageObject replyToMsg, ArrayList<TLRPC.MessageEntity> entities) {
        if (!TextUtils.isEmpty(groupId) && pseudoReplyGroupIds.containsKey(groupId)) {
            return new Pair<>(message, caption);
        }

        var captionableMedia = photo != null || canHoldCaption(document);

        if ((TextUtils.isEmpty(message) && TextUtils.isEmpty(caption) && !captionableMedia)) {
            return new Pair<>(message, caption);
        }

        if (TextUtils.isEmpty(replyToMsg.messageText) || "null".contentEquals(replyToMsg.messageText)) {
            try {
                replyToMsg.updateMessageText();
            } catch (Exception e) {
            }

            if (TextUtils.isEmpty(replyToMsg.messageText) || "null".contentEquals(replyToMsg.messageText)) {
                return new Pair<>(message, caption);
            }
        }

        var fromPeer = replyToMsg.getFromPeerObject();
        var name = "";

        if (!DialogObject.isUserDialog(peer) || Math.abs(replyToMsg.getDialogId()) != Math.abs(peer)) {
            if (fromPeer instanceof TLGen_Chat fromPeerChat) {
                name = fromPeerChat.title;
            } else if (fromPeer instanceof TLGen_User fromPeerUser) {
                name = ContactsController.formatName(fromPeerUser.first_name, fromPeerUser.last_name);
            }

            if (!TextUtils.isEmpty(name)) {
                name += "\n";
            }
        }

        if (!TextUtils.isEmpty(groupId)) {
            pseudoReplyGroupIds.put(groupId, Boolean.TRUE);
        }

        var replyToPeer = replyQuote != null ? replyQuote.peerId : replyToMsg.getSenderId();
        var msgText = replyQuote != null ? replyQuote.getText() : replyToMsg.messageText;
        var prefix = name + AyuMessageUtils.shortify(msgText, 100);

        int prefixLength;
        if (!TextUtils.isEmpty(message)) {
            message = prefix + "\n" + message;
            prefixLength = prefix.length() + 1;
        } else if (!TextUtils.isEmpty(caption)) {
            caption = prefix + "\n" + caption;
            prefixLength = prefix.length() + 1;
        } else if (captionableMedia) {
            caption = prefix;
            prefixLength = prefix.length();
        } else {
            prefixLength = 0;
        }

        AyuMessageUtils.shiftEntities(entities, prefixLength);

        var boldNameEntity = new TLRPC.TL_messageEntityBold();
        boldNameEntity.length = name.length();
        entities.add(boldNameEntity);

        var mention = new TLRPC.TL_inputMessageEntityMentionName();
        mention.user_id = ChatUtils.getInstance().getMessagesController().getInputUser(replyToPeer);
        mention.length = name.length();
        entities.add(mention);

        var quoteEntity = new TLRPC.TL_messageEntityBlockquote();
        quoteEntity.length = prefix.length();
        entities.add(quoteEntity);

        return new Pair<>(message, caption);
    }

    public static Triple<CharSequence, Integer, Boolean> formatTTL(MessageObject message, boolean withSmile) {
        if (message == null || message.messageOwner == null) {
            return null;
        }

        if (message.messageOwner.ttl == 0) {
            return null;
        }

        if (message.messageOwner.media == null || message.messageOwner.media instanceof TLRPC.TL_messageMediaEmpty) {
            return null;
        }

        if (message.messageOwner.ayuDeleted) {
            return null;
        }

        var ttl = message.messageOwner.ttl;
        if (ttl < 0) {
            ttl = 0;
        }

        initializeIcons();
        var builder = new SpannableStringBuilder();
        var burned = AyuState.isMessageBurned(message.currentAccount, message.getDialogId(), message.getId());

        if (ttl == 0x7fffffff) {
            if (message.isVoice() || message.isRoundVideo()) {
                if (!burned || !withSmile) {
                    return null;
                }

                var icon = getBurntIcon();
                var width = getBurntIconWidth();
                return new Triple<>(builder.append(icon).append(" "), width, false);
            }

            var icon2 = burned ? getBurntIcon() : oneViewIcon;
            var width2 = burned ? getBurntIconWidth() : Theme.chat_oneViewDrawable.getIntrinsicWidth();

            return new Triple<>((withSmile ? builder.append(icon2).append(" ") : builder).append(LocaleController.getString(R.string.OneViewTTL)), width2, true);
        }

        var icon = burned ? getBurntIcon() : expiringIcon;
        var width = burned ? getBurntIconWidth() : Theme.chat_expiringDrawable.getIntrinsicWidth();

        return new Triple<>((withSmile ? builder.append(icon).append(" ") : builder).append(String.valueOf(ttl)).append("s"), width, true);
    }

    public static int getMinRealId(ArrayList<MessageObject> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            var message = messages.get(i);
            if (message != null && message.getId() > 0 && !MessageObject.isEphemeralMessageId(message.getId()) && message.isSent()) {
                return message.getId();
            }
        }

        return Integer.MAX_VALUE;
    }

    public static void shiftEntities(ArrayList<TLRPC.MessageEntity> entities, int offset) {
        if (entities == null || entities.isEmpty() || offset == 0) {
            return;
        }

        for (var entity : entities) {
            entity.offset += offset;
        }
    }

    public static CharSequence shortify(CharSequence text, int maxLength) {
        if (TextUtils.isEmpty(text) || text.length() <= maxLength) {
            return text;
        }

        return text.subSequence(0, maxLength - 1) + "…";
    }

    public static boolean isMediaDownloadable(MessageObject message, boolean toGalleryOnly) {
        if (message == null || message.messageOwner == null || message.messageOwner.media == null) {
            return false;
        }

        if (message.messageOwner.media.photo instanceof TLRPC.TL_photoEmpty) {
            return false;
        }

        if (message.messageOwner.media.document instanceof TLRPC.TL_documentEmpty) {
            return false;
        }

        if (MessageObject.isMediaEmpty(message.messageOwner)) {
            return false;
        }

        if (message.messageOwner.media instanceof TLRPC.TL_messageMediaPaidMedia paidMedia) {
            if (paidMedia.stars_amount != 0) {
                return !hasUnrevealedPaidMedia(message);
            }
        }

        var res =
                (message.isSecretMedia() && !message.isVoice()) ||
                        message.isGif() ||
                        message.isNewGif() ||
                        message.isRoundVideo() ||
                        message.isVideo() ||
                        message.isPhoto() ||
                        message.isSticker() ||
                        message.isAnimatedSticker();

        if (toGalleryOnly || res) {
            return res;
        }

        return message.isDocument() ||
                message.isMusic() ||
                message.isVoice();
    }

    private static boolean hasUnrevealedPaidMedia(MessageObject message) {
        return message != null && message.messageOwner != null && hasUnrevealedPaidMedia(message.messageOwner.media);
    }

    private static boolean hasUnrevealedPaidMedia(TLRPC.MessageMedia media) {
        if (!(media instanceof TLRPC.TL_messageMediaPaidMedia paidMedia) || paidMedia.stars_amount == 0) {
            return false;
        }

        if (paidMedia.extended_media.isEmpty()) {
            return true;
        }

        for (var extendedMedia : paidMedia.extended_media) {
            if (extendedMedia instanceof TLGen_MessageExtendedMedia_messageExtendedMediaPreview) {
                return true;
            }
        }

        return false;
    }

    private static CharSequence extract(MessageObject message) {
        var text = new StringBuilder();

        if (message.type == MessageObject.TYPE_ARTICLE && message.messageOwner.rich_message != null) {
            text.append(AyuRichMessageTextExtractor.extract(message.messageOwner.rich_message));
        } else if (!TextUtils.isEmpty(message.messageText) &&
                !TextUtils.equals(message.messageText, LocaleController.getString(R.string.AttachVideo)) &&
                !TextUtils.equals(message.messageText, LocaleController.getString(R.string.AttachPhoto)) &&
                !TextUtils.equals(message.messageText, LocaleController.getString(R.string.Album))) {
            text.append(message.messageText).append("\n");
        }
        if (!TextUtils.isEmpty(message.caption)) {
            text.append(message.caption).append("\n");
        }
        if (message.isVoiceTranscriptionOpen() && !TranscribeButton.isTranscribing(message)) {
            text.append(message.getVoiceTranscription()).append("\n");
        }

        String restrictionReason = MessagesController.getInstance(message.currentAccount).getRestrictionReason(message.messageOwner.restriction_reason);
        if (!TextUtils.isEmpty(restrictionReason)) {
            text.append(restrictionReason).append("\n");
        }

        return text;
    }

    private static CharSequence extract(MessageObject message, MessageObject.GroupedMessages group) {
        if (group == null) {
            return extract(message);
        }

        var text = new StringBuilder();

        for (int a = 0, N = group.messages.size(); a < N; a++) {
            MessageObject message2 = group.messages.get(a);
            text.append(extract(message2));
        }

        return text;
    }

    public static CharSequence extractAllText(MessageObject message, MessageObject.GroupedMessages group) {
        var text = new StringBuilder(extract(message, group));

        if (message.messageOwner.entities != null && !message.messageOwner.entities.isEmpty()) {
            for (var entity : message.messageOwner.entities) {
                if (entity instanceof TLRPC.TL_messageEntityTextUrl) {
                    text.append("\n");
                    text.append(entity.url);
                }
            }
            text.append("\n");
        }

        var keyboardButtons = new ArrayList<TL_keyboard.KeyboardButtonProto>();
        if (message.messageOwner.reply_markup instanceof TLRPC.TL_replyKeyboardMarkup replyKeyboardMarkup && replyKeyboardMarkup.rows != null) {
            for (var row : replyKeyboardMarkup.rows) {
                keyboardButtons.addAll(row.buttons);
            }
        } else if (message.messageOwner.reply_markup instanceof TLRPC.TL_replyInlineMarkup replyInlineMarkup && replyInlineMarkup.rows != null) {
            for (var row : replyInlineMarkup.rows) {
                keyboardButtons.addAll(row.buttons);
            }
        }
        if (!keyboardButtons.isEmpty()) {
            text.append("\n");
            for (var button : keyboardButtons) {
                text.append("<button>").append(button.getText()).append(" ").append(button.getUrl()).append("</button>");
                text.append("\n");
            }
        }

        text.append("\n").append("<type>").append(message.type).append("</type>");

        return text;
    }

    public static long getMessageSize(MessageObject message) {
        var size = message.getSize();
        if (size != 0) {
            return size;
        }

        if (message.isPhoto()) {
            return getPhotoSize(MessageObject.getPhoto(message.messageOwner));
        }

        return 0;
    }

    public static long getMessageSize(TLRPC.Message message) {
        var size = MessageObject.getMessageSize(message);
        if (size != 0) {
            return size;
        }

        if (MessageObject.isPhoto(message)) {
            return getPhotoSize(MessageObject.getPhoto(message));
        }

        return 0;
    }

    public static long getPhotoSize(TLRPC.Photo photo) {
        if (photo == null) {
            return 0;
        }

        var photoSize = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true));
        if (photoSize == null) {
            return 0;
        }

        return photoSize.size;
    }

    public static TLObject getDialogInAnyWay(long dialogId, Integer accountNumberHint) {
        return getDialogInAnyWay(dialogId, accountNumberHint, true);
    }

    public static TLObject getDialogInAnyWay(long dialogId, Integer accountNumberHint, boolean emulate) {
        var firstTry = getDialogFromAccountNumber(accountNumberHint, dialogId);
        if (firstTry != null) {
            return firstTry;
        }

        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            if (i == accountNumberHint) {
                continue;
            }

            if (!UserConfig.isValidAccount(i)) {
                continue;
            }

            var obj = getDialogFromAccountNumber(i, dialogId);
            if (obj != null) {
                return obj;
            }
        }

        if (emulate) {
            var emulated = new TLGen_Chat_chat();
            emulated.id = dialogId;
            emulated.title = "Unknown (ID: " + dialogId + ")";

            return emulated;
        }

        return null;
    }

    private static TLObject getDialogFromAccountNumber(int i, long dialogId) {
        TLObject obj = MessagesController.getInstance(i).getUserOrChat(dialogId);
        if (obj != null) {
            return obj;
        }

        obj = MessagesStorage.getInstance(i).getUserSync(dialogId);
        if (obj != null) {
            return obj;
        }

        obj = MessagesStorage.getInstance(i).getChatSync(dialogId);
        if (obj != null) {
            return obj;
        }

        obj = MessagesStorage.getInstance(i).getChatSync(Math.abs(dialogId));
        return obj;
    }

    public static TLObject getMedia(TLRPC.Message message) {
        if (message == null) {
            return null;
        }

        var doc = MessageObject.getDocument(message);
        if (doc != null) {
            return doc;
        }
        var photo = MessageObject.getPhoto(message);
        if (photo != null) {
            return photo;
        }

        var media = MessageObject.getMedia(message);
        if (media == null) {
            return null;
        }

        if (media instanceof TLRPC.TL_messageMediaPaidMedia paidMedia) {
            if (!paidMedia.extended_media.isEmpty() && paidMedia.extended_media.get(0) instanceof TLGen_MessageExtendedMedia_messageExtendedMedia extendedMedia) {
                if (extendedMedia.media.document != null) {
                    return extendedMedia.media.document;
                } else if (extendedMedia.media.photo != null) {
                    return extendedMedia.media.photo;
                }
            }
        }

        return null;
    }

    public static TLRPC.Photo getPhoto(TLRPC.Message message) {
        if (message == null) {
            return null;
        }

        var media = getMedia(message);
        if (media instanceof TLRPC.Photo photo) {
            return photo;
        }
        return null;
    }

    public static TLRPC.Document getDocument(TLRPC.Message message) {
        if (message == null) {
            return null;
        }

        var media = getMedia(message);
        if (media instanceof TLRPC.Document document) {
            return document;
        }
        return null;
    }

    public static boolean isAyuDeleted(MessageObject message) {
        return message != null && isAyuDeleted(message.messageOwner);
    }

    public static boolean isAyuDeleted(TLRPC.Message message) {
        return message != null && message.ayuDeleted;
    }

    public static boolean isUnsaveable(MessageObject message) {
        if (message == null || message.messageOwner == null) {
            return false;
        }

        if (message.messageOwner.ayuDeleted || message.messageOwner.ayuNoforwards) {
            return true;
        }

        if (message.messageOwner.ttl != 0) {
            return true;
        }

        if (message.isVoice() || message.isRoundVideo()) {
            return true;
        }

        if (message.messageOwner.media instanceof TLRPC.TL_messageMediaPaidMedia paidMedia) {
            return paidMedia.stars_amount != 0;
        }

        return false;
    }

    public static boolean isUnforwardable(MessageObject message) {
        if (message == null || message.messageOwner == null) {
            return false;
        }

        if (message.messageOwner instanceof TLRPC.TL_message_secret || message.messageOwner instanceof TLRPC.TL_message_secret_layer72) {
            return true;
        }

        if (message.messageOwner.ayuDeleted || message.messageOwner.ayuNoforwards) {
            return true;
        }

        if (message.messageOwner.ttl != 0) {
            return true;
        }

        if (message.messageOwner.media instanceof TLRPC.TL_messageMediaPaidMedia paidMedia) {
            return paidMedia.stars_amount != 0;
        }

        return false;
    }

    public static boolean isUnrepliable(MessageObject message) {
        if (message == null || message.messageOwner == null) {
            return false;
        }

        if (message.messageOwner.ayuDeleted || message.messageOwner.ayuNoforwards) {
            return true;
        }

        var accountId = message.currentAccount;
        return isChatNoForwards(accountId, message.getDialogId());
    }

    public static boolean isChatNoForwards(int currentAccount, long dialogId) {
        var messageController = MessagesController.getInstance(currentAccount);
        var chat = messageController.getChat(dialogId);
        if (chat == null) {
            chat = messageController.getChat(-dialogId);
        }
        if (chat == null) {
            if (!DialogObject.isUserDialog(dialogId)) {
                return false;
            }

            var userFull = messageController.getUserFull(dialogId);
            if (userFull == null) {
                return false;
            }

            return userFull.ayuNoforwards_peer_enabled || userFull.ayuNoforwards_my_enabled;
        }
        if (chat instanceof TLGen_Chat_channelForbidden || chat instanceof TLGen_Chat_chatForbidden
                || chat.banned_rights != null && chat.banned_rights.view_messages
        ) {
            return true;
        }
        if (chat.migrated_to != null) {
            TLGen_Chat migratedTo = messageController.getChat(chat.migrated_to.channel_id);
            if (migratedTo != null) {
                if (migratedTo instanceof TLGen_Chat_channelForbidden || migratedTo instanceof TLGen_Chat_chatForbidden
                        || migratedTo.banned_rights != null && migratedTo.banned_rights.view_messages) {
                    return true;
                }
                return migratedTo.ayuNoforwards;
            }
        }
        return chat.ayuNoforwards;
    }

    public static boolean isExpiredMessage(MessageObject message) {
        if (message == null || message.messageOwner == null) {
            return false;
        }

        if (message.messageOwner.media instanceof TLRPC.TL_messageMediaEmpty) {
            return true;
        }

        if (message.messageOwner.media instanceof TLRPC.TL_messageMediaDocument && (message.messageOwner.media.document instanceof TLRPC.TL_documentEmpty || message.messageOwner.media.document == null) && message.messageOwner.media.ttl_seconds != 0) {
            return true;
        }

        return message.messageOwner.media instanceof TLRPC.TL_messageMediaPhoto && message.messageOwner.media.photo instanceof TLRPC.TL_photoEmpty && message.messageOwner.media.ttl_seconds != 0;
    }

    public static int compareMessages(TLRPC.Message message1, TLRPC.Message message2) {
        if (message1 == null || message2 == null) {
            return 0;
        }

        if (message1.id > 0 && message2.id > 0) {
            if (message1.id > message2.id) {
                return -1;
            } else if (message1.id < message2.id) {
                return 1;
            }
        } else if (message1.id < 0 && message2.id < 0) {
            if (message1.id < message2.id) {
                return -1;
            } else if (message1.id > message2.id) {
                return 1;
            }
        } else {
            if (message1.date > message2.date) {
                return -1;
            } else if (message1.date < message2.date) {
                return 1;
            }
        }
        return 0;
    }

    public static MessageObject extractFromUpdates(int currentAccount, long dialogId, Integer msgId, LongSparseArray<ArrayList<MessageObject>> messages, ArrayList<TLRPC.Message> messagesArr, ArrayList<MessageObject> pushMessages) {
        if (messages != null && !messages.isEmpty()) {
            var dialog = messages.get(dialogId);
            if (dialog != null) {
                for (var possibleMsg : dialog) {
                    if (possibleMsg.getId() == msgId && (possibleMsg.getDialogId() == dialogId || dialogId == 0 && (possibleMsg.messageOwner.peer_id == null || possibleMsg.messageOwner.peer_id.channel_id == 0))) {
                        return possibleMsg;
                    }
                }
            }
        }
        if (messagesArr != null && !messagesArr.isEmpty()) {
            for (var possibleMsg : messagesArr) {
                if (possibleMsg.id == msgId && (MessageObject.getDialogId(possibleMsg) == dialogId || dialogId == 0 && (possibleMsg.peer_id == null || possibleMsg.peer_id.channel_id == 0))) {
                    return new MessageObject(currentAccount, possibleMsg, false, false);
                }
            }
        }
        if (pushMessages != null && !pushMessages.isEmpty()) {
            for (var possibleMsg : pushMessages) {
                if (possibleMsg.getId() == msgId && (possibleMsg.getDialogId() == dialogId || dialogId == 0 && (possibleMsg.messageOwner.peer_id == null || possibleMsg.messageOwner.peer_id.channel_id == 0))) {
                    return possibleMsg;
                }
            }
        }
        return null;
    }

    public static int getScheduleTime() {
        return adjustScheduleTimeForProxy(MIN_SCHEDULE_TIME_SECONDS + SCHEDULE_TIME_MARGIN_SECONDS);
    }

    public static int getScheduleTime(TLRPC.TL_photo photo, TLRPC.TL_document document) {
        float time = MIN_SCHEDULE_TIME_SECONDS + SCHEDULE_TIME_MARGIN_SECONDS;

        if (document != null && document.access_hash != 0 && (MessageObject.isStickerDocument(document) || MessageObject.isAnimatedStickerDocument(document, true))) {
            return getScheduleTime();
        }

        if (document != null && document.access_hash != 0 && MessageObject.isGifDocument(document)) {
            return getScheduleTime();
        }

        var photoFileSize = getPhotoSize(photo);
        var documentFileSize = document == null ? 0 : document.size;

        if (photoFileSize != 0) {
            time += Math.max(6, (int) Math.ceil(photoFileSize / 1024.0f / 1024.0f * 4.5f));
        }
        if (documentFileSize != 0) {
            time += Math.max(6, (int) Math.ceil(documentFileSize / 1024.0f / 1024.0f * 4.5f));
        }

        return adjustScheduleTimeForProxy((int) Math.ceil(time));
    }

    private static int adjustScheduleTimeForProxy(int delaySeconds) {
        if (!SharedConfig.isProxyEnabled()) {
            return delaySeconds;
        }
        return (delaySeconds * 6 + 4) / 5;
    }

    public static boolean shouldIgnoreNotification(MessageObject message) {
        if (message == null) {
            return false;
        }

        var accountId = message.currentAccount;
        if (!AyuGhostController.getInstance(accountId).isUseScheduledMessages()) {
            return false;
        }

        if (message.messageOwner == null || !message.messageOwner.from_scheduled) {
            return false;
        }

        return UserConfig.getInstance(accountId).getClientUserId() != message.getDialogId();
    }
}
