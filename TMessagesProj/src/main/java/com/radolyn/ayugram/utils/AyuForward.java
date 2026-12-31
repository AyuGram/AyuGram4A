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
import android.util.LongSparseArray;

import com.exteragram.messenger.utils.chats.ChatUtils;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.controllers.AyuAttachments;
import com.radolyn.ayugram.utils.seq.AyuSequentialUtils;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class AyuForward {
    private static final DispatchQueue queue;
    private static final ConcurrentMap<Long, ForwardState> forwardStates;

    static {
        queue = new DispatchQueue("AyuForward");
        forwardStates = new ConcurrentHashMap<>();
    }

    public static DispatchQueue getQueue() {
        return queue;
    }

    public static boolean isForwarding(long dialogId) {
        var state = forwardStates.get(dialogId);
        return dialogId != 0 &&
                state != null &&
                state.state != ForwardState.STATE_FINISHED &&
                state.currentChunk < state.totalChunks &&
                !state.stopRequested &&
                (state.totalChunks != 0 && state.totalMessages != 0 || state.state == ForwardState.STATE_DOWNLOADING);
    }

    public static boolean isFullAyuForwardsNeeded(int currentAccount, ArrayList<MessageObject> messages) {
        return isFullAyuForwardsNeeded(currentAccount, messages.get(0));
    }

    public static boolean isFullAyuForwardsNeeded(int currentAccount, MessageObject message) {
        return AyuMessageUtils.isChatNoForwards(currentAccount, message.getDialogId());
    }

    public static boolean isAyuForwardNeeded(ArrayList<MessageObject> messages) {
        for (var message : messages) {
            if (isAyuForwardNeeded(message)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isAyuForwardNeeded(MessageObject message) {
        return AyuMessageUtils.isUnforwardable(message);
    }

    public static void intelligentForward(int currentAccount, ArrayList<MessageObject> messages, long peer, boolean forwardFromMyName, boolean hideCaption, boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject replyToTopMsg, int videoTimestamp, long payStars, long monoForumPeerId, MessageSuggestionParams suggestionParams) {
        var context = new ForwardContext(videoTimestamp, payStars, monoForumPeerId, suggestionParams);
        var chunks = new ArrayList<ForwardChunk>();

        var currentArray = new ArrayList<MessageObject>();
        var currentChunk = new ForwardChunk(isAyuForwardNeeded(messages.get(0)), currentArray);

        for (var message : messages) {
            if (isAyuForwardNeeded(message) != currentChunk.isAyuForwardNeeded) {
                chunks.add(currentChunk);

                currentArray = new ArrayList<>();
                currentChunk = new ForwardChunk(isAyuForwardNeeded(message), currentArray);
            }

            currentArray.add(message);
        }

        chunks.add(currentChunk);

        var state = new ForwardState(chunks.size());
        forwardStates.put(peer, state);

        try {
            for (var chunk : chunks) {
                if (chunk.isAyuForwardNeeded) {
                    forwardMessages(currentAccount, chunk.messages, peer, hideCaption, notify, scheduleDate, scheduleRepeatPeriod, replyToTopMsg, state, context);
                } else {
                    state.totalMessages = chunk.messages.size();
                    state.sentMessages = 0;
                    state.setState(ForwardState.STATE_SENDING);

                    AyuSequentialUtils.forwardMessagesSync(currentAccount, chunk.messages, peer, forwardFromMyName, hideCaption, notify, scheduleDate, scheduleRepeatPeriod, replyToTopMsg, context.consumeVideoTimestamp(), context.payStars, context.monoForumPeerId, context.consumeSuggestionParams());

                    state.sentMessages = state.totalMessages;
                    state.setState(ForwardState.STATE_FINISHED);
                }

                state.increaseChunk();
            }

            state.setState(ForwardState.STATE_FINISHED);
        } finally {
            forwardStates.remove(peer, state);
        }
    }

    public static void forwardMessages(int currentAccount, ArrayList<MessageObject> messages, long peer, boolean hideCaption, boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject replyToTopMsg, ForwardState state, int videoTimestamp, long payStars, long monoForumPeerId, MessageSuggestionParams suggestionParams) {
        forwardMessages(currentAccount, messages, peer, hideCaption, notify, scheduleDate, scheduleRepeatPeriod, replyToTopMsg, state, new ForwardContext(videoTimestamp, payStars, monoForumPeerId, suggestionParams));
    }

    private static void forwardMessages(int currentAccount, ArrayList<MessageObject> messages, long peer, boolean hideCaption, boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject replyToTopMsg, ForwardState state, ForwardContext context) {
        var standalone = state == null;
        state = standalone ? new ForwardState(1) : state;

        forwardStates.put(peer, state);

        try {
            var toBeDownloaded = new ArrayList<MessageObject>();

            var groups = new LongSparseArray<Long>();
            var groupIds = new LongSparseArray<Long>();

            var fullNoforwards = isFullAyuForwardsNeeded(currentAccount, messages);

            for (var message : messages) {
                if (fullNoforwards || AyuMessageUtils.isUnforwardable(message)) {
                    if (AyuMessageUtils.isMediaDownloadable(message, false)) {
                        toBeDownloaded.add(message);
                    }
                }

                if (message.getGroupId() != 0) {
                    var currentCount = groups.get(message.getGroupId());
                    groups.put(message.getGroupId(), currentCount == null ? 1 : currentCount + 1);

                    var currentId = groupIds.get(message.getGroupId());
                    if (currentId == null) {
                        groupIds.put(message.getGroupId(), Utilities.random.nextLong());
                    }
                }
            }

            if (!toBeDownloaded.isEmpty()) {
                state.setState(ForwardState.STATE_DOWNLOADING);
                AyuSequentialUtils.loadDocumentsSync(currentAccount, toBeDownloaded);
            }

            state.totalMessages = messages.size();
            state.sentMessages = 0;
            state.setState(ForwardState.STATE_SENDING);
            for (var message : messages) {
                if (state.stopRequested) {
                    state.setState(ForwardState.STATE_FINISHED);
                    return;
                }

                if (AyuRichForward.canForward(currentAccount, message, peer)) {
                    state.setState(ForwardState.STATE_DOWNLOADING);
                    var richUsers = new ArrayList<TLGen_InputUser>();
                    var richMessage = AyuRichForward.prepare(currentAccount, message, richUsers);
                    state.setState(ForwardState.STATE_SENDING);

                    if (richMessage != null) {
                        AyuSequentialUtils.sendRichMessageSync(
                                currentAccount,
                                richMessage,
                                richUsers,
                                peer,
                                replyToTopMsg,
                                replyToTopMsg,
                                notify,
                                scheduleDate,
                                scheduleRepeatPeriod,
                                context.payStars,
                                context.monoForumPeerId,
                                context.consumeSuggestionParams()
                        );

                        state.increaseSentMessages();
                        continue;
                    }
                }

                var textExtracted = ChatUtils.getInstance().getMessageText(message, null);
                var text = textExtracted == null ? "" : textExtracted.toString();
                var mediaDownloadable = AyuMessageUtils.isMediaDownloadable(message, false);
                var groupId = message.getGroupId();
                var newGroupId = groupIds.get(groupId, 0L);

                var isFinalInGroup = false;
                if (groupId != 0) {
                    groups.put(groupId, groups.get(groupId) - 1);
                    isFinalInGroup = groups.get(groupId) == 0;
                }

                var messagePathStr = AyuAttachments.getInstance(currentAccount).getExistingPath(message, false);
                File messagePath = TextUtils.isEmpty(messagePathStr) ? null : new File(messagePathStr);

                if (TextUtils.isEmpty(text) && !mediaDownloadable) {
                    state.decreaseTotalMessages();
                    continue;
                }

                var hasMediaSpoiler = message.hasMediaSpoilers() && !message.isHiddenSensitive();

                var invertMedia = message.messageOwner.invert_media;

                var doc = AyuMessageUtils.getDocument(message.messageOwner);
                var photo = AyuMessageUtils.getPhoto(message.messageOwner);
                var isSticker = !message.isAnimatedEmoji() && (message.isSticker() || message.isAnimatedSticker());
                if (isSticker) {
                    AyuSequentialUtils.sendStickerMessageSync(
                            currentAccount,
                            doc,
                            null,
                            peer,
                            replyToTopMsg,
                            replyToTopMsg,
                            notify,
                            scheduleDate,
                            scheduleRepeatPeriod,
                            false,
                            context.payStars,
                            context.monoForumPeerId,
                            context.consumeSuggestionParams()
                    );
                } else if (!mediaDownloadable) {
                    AyuSequentialUtils.sendTextMessageSync(
                            currentAccount,
                            text,
                            peer,
                            replyToTopMsg,
                            replyToTopMsg,
                            null,
                            false,
                            message.messageOwner.entities,
                            notify,
                            scheduleDate,
                            scheduleRepeatPeriod,
                            context.payStars,
                            context.monoForumPeerId,
                            context.consumeSuggestionParams()
                    );
                } else if (doc != null) {
                    if (messagePath == null || !messagePath.exists()) {
                        state.decreaseTotalMessages();
                        continue;
                    }

                    var newDoc = mapDocument(currentAccount, message, doc, messagePath, false);

                    var caption = text;
                    var entities = message.messageOwner.entities;
                    if (hideCaption) {
                        caption = null;
                        entities = null;
                    }

                    AyuSequentialUtils.sendDocumentMessageSync(
                            currentAccount,
                            newDoc,
                            messagePath.getAbsolutePath(),
                            peer,
                            replyToTopMsg,
                            replyToTopMsg,
                            caption,
                            entities,
                            notify,
                            scheduleDate,
                            scheduleRepeatPeriod,
                            newGroupId,
                            isFinalInGroup,
                            hasMediaSpoiler,
                            invertMedia,
                            context.payStars,
                            context.monoForumPeerId,
                            context.consumeSuggestionParams()
                    );
                } else if (photo != null) {
                    if (messagePath == null || !messagePath.exists()) {
                        state.decreaseTotalMessages();
                        continue;
                    }

                    var newPhoto = mapPhoto(currentAccount, photo, messagePath);
                    if (newPhoto == null) {
                        state.decreaseTotalMessages();
                        continue;
                    }

                    var caption = TextUtils.isEmpty(photo.caption) ? text : photo.caption;
                    var entities = message.messageOwner.entities;
                    if (hideCaption) {
                        caption = null;
                        entities = null;
                    }

                    if (!AyuSequentialUtils.sendPhotoMessageSync(
                            currentAccount,
                            newPhoto,
                            messagePath.getAbsolutePath(),
                            peer,
                            replyToTopMsg,
                            replyToTopMsg,
                            caption,
                            entities,
                            notify,
                            scheduleDate,
                            scheduleRepeatPeriod,
                            newGroupId,
                            isFinalInGroup,
                            hasMediaSpoiler,
                            invertMedia,
                            context.payStars,
                            context.monoForumPeerId,
                            context.consumeSuggestionParams()
                    )) {
                        state.decreaseTotalMessages();
                        continue;
                    }
                }

                state.increaseSentMessages();
            }

            state.setState(ForwardState.STATE_FINISHED);
        } finally {
            if (standalone) {
                forwardStates.remove(peer, state);
            }
        }
    }

    private static TLRPC.TL_document mapDocument(int currentAccount, MessageObject message, TLRPC.Document doc, File messagePath, boolean isSticker) {
        var newDoc = new TLRPC.TL_document();
        newDoc.flags = doc.flags;
        newDoc.file_reference = isSticker ? doc.file_reference : new byte[0];
        newDoc.dc_id = isSticker ? doc.dc_id : Integer.MIN_VALUE;
        newDoc.user_id = doc.user_id;
        newDoc.version = doc.version;
        newDoc.mime_type = doc.mime_type;
        newDoc.file_name = doc.file_name;
        newDoc.file_name_fixed = doc.file_name_fixed;
        newDoc.date = AccountInstance.getInstance(currentAccount).getConnectionsManager().getCurrentTime();
        if (messagePath != null) {
            newDoc.size = messagePath.length();
        }

        newDoc.thumbs = doc.thumbs;
        newDoc.video_thumbs = doc.video_thumbs;
        newDoc.localThumbPath = doc.localThumbPath;

        newDoc.attributes = doc.attributes;
        if (messagePath != null) {
            newDoc.localPath = messagePath.getAbsolutePath();
        }

        if (message.isGif()) {
            newDoc.mime_type = "image/gif";
        }

        return newDoc;
    }

    private static TLRPC.TL_photo mapPhoto(int currentAccount, TLRPC.Photo photo, File messagePath) {
        var helper = SendMessagesHelper.getInstance(currentAccount);

        var newPhoto = helper.generatePhotoSizes(messagePath.getAbsolutePath(), null);
        if (newPhoto == null) {
            return null;
        }
        newPhoto.flags = photo.flags;
        newPhoto.has_stickers = photo.has_stickers;
        newPhoto.date = AccountInstance.getInstance(currentAccount).getConnectionsManager().getCurrentTime();
        newPhoto.geo = photo.geo;
        newPhoto.caption = photo.caption;

        return newPhoto;
    }

    public static String getForwardingStatus(long dialogId) {
        var state = forwardStates.get(dialogId);

        if (state == null) {
            return null;
        }

        var messagesString = LocaleController.formatString(R.string.AyuForwardStatusSentCount, state.sentMessages, state.totalMessages);
        var chunkString = LocaleController.formatString(R.string.AyuForwardStatusChunkCount, state.currentChunk + 1, state.totalChunks);

        var partString = state.totalChunks <= 1 ? messagesString : (messagesString + " • " + chunkString);

        String status;
        if (state.state == ForwardState.STATE_PREPARING) {
            status = LocaleController.getString(R.string.AyuForwardStatusPreparing);
        } else if (state.state == ForwardState.STATE_DOWNLOADING) {
            return LocaleController.getString(R.string.AyuForwardStatusLoadingMedia);
        } else if (state.state == ForwardState.STATE_SENDING) {
            status = LocaleController.getString(R.string.AyuForwardStatusForwarding);
        } else {
            status = LocaleController.getString(R.string.AyuForwardStatusFinished);
        }

        return status + "\n" + partString;
    }

    public static boolean stop(long dialogId) {
        var state = forwardStates.get(dialogId);

        if (state == null) {
            return false;
        }

        state.requestStop();
        return true;
    }

    public static void forceStop() {
        for (var state : forwardStates.values()) {
            state.requestStop();
        }
        forwardStates.clear();
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
        });
    }

    private record ForwardChunk(boolean isAyuForwardNeeded, ArrayList<MessageObject> messages) {
    }

    private static class ForwardContext {
        private final int videoTimestamp;
        private final long payStars;
        private final long monoForumPeerId;
        private final MessageSuggestionParams suggestionParams;
        private boolean videoTimestampConsumed;
        private boolean suggestionConsumed;

        private ForwardContext(int videoTimestamp, long payStars, long monoForumPeerId, MessageSuggestionParams suggestionParams) {
            this.videoTimestamp = videoTimestamp;
            this.payStars = payStars;
            this.monoForumPeerId = monoForumPeerId;
            this.suggestionParams = suggestionParams;
        }

        private int consumeVideoTimestamp() {
            if (videoTimestampConsumed || videoTimestamp < 0) {
                return -1;
            }

            videoTimestampConsumed = true;
            return videoTimestamp;
        }

        private MessageSuggestionParams consumeSuggestionParams() {
            if (suggestionConsumed) {
                return null;
            }

            suggestionConsumed = true;
            return suggestionParams;
        }
    }

    public static class ForwardState {
        public static final int STATE_PREPARING = 0;
        public static final int STATE_DOWNLOADING = 1;
        public static final int STATE_SENDING = 2;
        public static final int STATE_FINISHED = 3;

        public final int totalChunks;
        public int currentChunk = 0;

        public int totalMessages = 0;
        public int sentMessages = 0;

        public int state = STATE_PREPARING;
        public boolean stopRequested = false;

        public ForwardState(int totalChunks) {
            this.totalChunks = totalChunks;
        }

        public void increaseChunk() {
            this.currentChunk = currentChunk + 1;
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
            });
        }

        public void increaseSentMessages() {
            this.sentMessages = sentMessages + 1;
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
            });
        }

        public void decreaseTotalMessages() {
            this.totalMessages = totalMessages - 1;
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
            });
        }

        public void requestStop() {
            this.stopRequested = true;
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
            });
        }

        public void setState(int state) {
            this.state = state;
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(AyuConstants.UPDATE_CHAT_RESTRICTION);
            });
        }
    }
}
