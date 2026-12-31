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

package com.radolyn.ayugram.utils.seq;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuAttachments;
import com.radolyn.ayugram.utils.AyuLog;
import com.radolyn.ayugram.utils.AyuMessageUtils;
import com.radolyn.ayugram.utils.network.AyuRequestUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageSuggestionParams;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessageChatArguments;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class AyuSequentialUtils {
    private static final int UPLOAD_MEDIA_TIMEOUT_SECONDS = 300;

    private static class DownloadRequest {
        private final MessageObject message;
        private final TLRPC.Document document;
        private final ImageLocation photoLocation;

        private DownloadRequest(MessageObject message, TLRPC.Document document, ImageLocation photoLocation) {
            this.message = message;
            this.document = document;
            this.photoLocation = photoLocation;
        }
    }

    public static void loadDocumentsSync(int currentAccount, ArrayList<MessageObject> toBeDownloaded) {
        if (toBeDownloaded == null || toBeDownloaded.isEmpty()) {
            return;
        }

        var tbd = new ArrayList<MessageObject>();
        var requests = new ArrayList<DownloadRequest>();
        for (var message : toBeDownloaded) {
            if (!AyuMessageUtils.isMediaDownloadable(message, false)) {
                continue;
            }

            var possiblePathStr = AyuAttachments.getInstance(currentAccount).getExistingPath(message, false);
            if (!TextUtils.isEmpty(possiblePathStr)) {
                var possiblePath = new File(possiblePathStr);
                if (possiblePath.exists() && !possiblePath.isDirectory() && possiblePath.length() == AyuMessageUtils.getMessageSize(message)
                        || possiblePathStr.startsWith(AyuConfig.getSavePath())) {
                    continue;
                }
            }

            var doc = AyuMessageUtils.getDocument(message.messageOwner);
            var photo = AyuMessageUtils.getPhoto(message.messageOwner);

            if (doc != null) {
                tbd.add(message);
                requests.add(new DownloadRequest(message, doc, null));
            } else if (photo != null) {
                var size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true));
                var path = ImageLocation.getForPhoto(size, photo);
                if (path != null) {
                    tbd.add(message);
                    requests.add(new DownloadRequest(message, null, path));
                }
            }
        }

        if (tbd.isEmpty()) {
            return;
        }

        var waiter = new FileDownloadWaiter(currentAccount, tbd);
        waiter.subscribe();

        var fileLoader = FileLoader.getInstance(currentAccount);
        for (var request : requests) {
            AndroidUtilities.runOnUIThread(() -> {
                if (request.document != null) {
                    fileLoader.loadFile(request.document, request.message, FileLoader.PRIORITY_HIGH, 0);
                } else {
                    fileLoader.loadFile(request.photoLocation, request.message, null, FileLoader.PRIORITY_HIGH, 0);
                }
            });
        }

        waiter.await();
    }

    public static void loadMediaSync(int currentAccount, Object parentObject, ArrayList<TLObject> media) {
        if (media == null || media.isEmpty()) {
            return;
        }

        var fileLoader = FileLoader.getInstance(currentAccount);

        var fileNames = new ArrayList<String>();
        var requests = new ArrayList<Runnable>();
        for (var item : media) {
            if (item instanceof TLRPC.Document document) {
                fileNames.add(FileLoader.getAttachFileName(document));
                requests.add(() -> fileLoader.loadFile(document, parentObject, FileLoader.PRIORITY_HIGH, 0));
            } else if (item instanceof TLRPC.Photo photo) {
                var size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true));
                var location = ImageLocation.getForPhoto(size, photo);
                var fileName = FileLoader.getAttachFileName(size);
                if (location == null || TextUtils.isEmpty(fileName)) {
                    continue;
                }

                fileNames.add(fileName);
                requests.add(() -> fileLoader.loadFile(location, parentObject, null, FileLoader.PRIORITY_HIGH, 0));
            }
        }

        if (requests.isEmpty()) {
            return;
        }

        var waiter = new MediaDownloadWaiter(currentAccount, fileNames);
        waiter.subscribe();

        for (var request : requests) {
            AndroidUtilities.runOnUIThread(request);
        }

        waiter.await();
    }

    public static TLGen_InputFile uploadFileSync(int currentAccount, String path, boolean small, int fileType) {
        var waiter = new MediaUploadWaiter(currentAccount, path);
        waiter.subscribe();

        AndroidUtilities.runOnUIThread(() -> FileLoader.getInstance(currentAccount).uploadFile(path, false, small, fileType));

        waiter.await();

        return waiter.inputFile;
    }

    public static TLRPC.MessageMedia uploadMediaSync(int currentAccount, TLRPC.InputMedia media) {
        var req = new TLMethod_messages_uploadMedia();
        req.peer = new TLGen_InputPeer_inputPeerSelf();
        req.media = media;

        var result = new TLRPC.MessageMedia[1];
        var latch = new CountDownLatch(1);

        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (response, error) -> {
            if (response instanceof TLRPC.MessageMedia messageMedia) {
                result[0] = messageMedia;
            } else if (error != null) {
                AyuLog.w("failed to upload media: " + error.text);
            }

            latch.countDown();
        });

        try {
            if (!latch.await(UPLOAD_MEDIA_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }

        return result[0];
    }

    public static void sendRichMessageSync(
            int currentAccount,
            TLGen_RichMessage richMessage,
            ArrayList<TLGen_InputUser> richMessageUsers,
            long peer,
            MessageObject replyToMsg,
            MessageObject replyToTopMsg,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var waiter = new MessageSendWaiter(currentAccount);
        waiter.prepare(dialogId);
        waiter.subscribe();

        var helper = SendMessagesHelper.getInstance(currentAccount);
        var params = SendMessagesHelper.SendMessageParams.ofRichMessage(
                richMessage,
                peer,
                replyToMsg,
                replyToTopMsg,
                null,
                null,
                notify,
                scheduleDate,
                scheduleRepeatPeriod
        );
        params.richMessageInputUsers = richMessageUsers == null || richMessageUsers.isEmpty() ? null : richMessageUsers;
        params.payStars = payStars;
        params.monoForumPeer = monoForumPeerId;
        params.suggestionParams = suggestionParams;

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendMessage(params);
        });

        waiter.trySetSendingId(dialogId);

        waiter.await();
    }

    public static void sendTextMessageSync(
            int currentAccount,
            String message,
            long peer,
            MessageObject replyToMsg,
            MessageObject replyToTopMsg,
            TLGen_WebPage webPage,
            boolean searchLinks,
            ArrayList<TLRPC.MessageEntity> entities,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var waiter = new MessageSendWaiter(currentAccount);
        waiter.prepare(dialogId);
        waiter.subscribe();

        var helper = SendMessagesHelper.getInstance(currentAccount);
        var params = SendMessagesHelper.SendMessageParams.of(
                message,
                peer,
                replyToMsg,
                replyToTopMsg,
                webPage,
                searchLinks,
                entities,
                null,
                null,
                notify,
                scheduleDate,
                scheduleRepeatPeriod,
                null,
                false
        );
        params.payStars = payStars;
        params.monoForumPeer = monoForumPeerId;
        params.suggestionParams = suggestionParams;

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendMessage(params);
        });

        waiter.trySetSendingId(dialogId);

        waiter.await();
    }

    public static void sendDocumentMessageSync(
            int currentAccount,
            TLRPC.TL_document document,
            String path,
            long peer,
            MessageObject replyToMsg,
            MessageObject replyToTopMsg,
            String caption,
            ArrayList<TLRPC.MessageEntity> entities,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            Long groupId,
            boolean isFinalInGroup,
            boolean hasMediaSpoiler,
            boolean invertMedia,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var groupParams = createParams(groupId, isFinalInGroup);
        var params = SendMessagesHelper.SendMessageParams.of(
                null,
                caption,
                null,
                null,
                null,
                null,
                document,
                null,
                null,
                null,
                peer,
                path,
                replyToMsg,
                replyToTopMsg,
                null,
                false,
                null,
                entities,
                null,
                groupParams,
                notify,
                scheduleDate,
                scheduleRepeatPeriod,
                0,
                null,
                null,
                false,
                hasMediaSpoiler
        );
        params.invert_media = invertMedia;
        params.payStars = payStars;
        params.monoForumPeer = monoForumPeerId;
        params.suggestionParams = suggestionParams;

        sendDocumentMessageSync(currentAccount, path, dialogId, groupId, isFinalInGroup, params);
    }

    public static void sendDocumentMessageSync(
            int currentAccount, String path, long dialogId, long groupId, boolean isFinalInGroup,
            SendMessagesHelper.SendMessageParams params
    ) {
        var waitToSend = groupId == 0 || isFinalInGroup;
        MessageSendWaiter sendWaiter = null;
        if (waitToSend) {
            sendWaiter = new MessageSendWaiter(currentAccount);
            sendWaiter.prepare(dialogId);
            sendWaiter.subscribe();
        }

        FileUploadWaiter uploadWaiter = null;
        if (groupId == 0) {
            uploadWaiter = new FileUploadWaiter(currentAccount, path);
            uploadWaiter.subscribe();
        }

        var helper = SendMessagesHelper.getInstance(currentAccount);

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendMessage(params);
        });

        if (waitToSend) {
            sendWaiter.trySetSendingId(dialogId);
        }

        if (groupId == 0) {
            uploadWaiter.setMessageId(sendWaiter.sendingId);
            uploadWaiter.await();
        }

        if (waitToSend) {
            sendWaiter.await();
        }
    }

    public static void sendStickerMessageSync(
            int currentAccount,
            TLRPC.Document document,
            String query,
            long peer,
            MessageObject replyToMsg,
            MessageObject replyToTopMsg,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            boolean updateStickersOrder,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var waiter = new MessageSendWaiter(currentAccount);
        waiter.prepare(dialogId);
        waiter.subscribe();

        var helper = SendMessagesHelper.getInstance(currentAccount);

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendSticker(
                    document,
                    query,
                    peer,
                    replyToMsg,
                    replyToTopMsg,
                    null,
                    null,
                    null,
                    notify,
                    scheduleDate,
                    scheduleRepeatPeriod,
                    updateStickersOrder,
                    null,
                    SendMessageChatArguments.EMPTY,
                    payStars,
                    monoForumPeerId,
                    suggestionParams
            );
        });

        waiter.trySetSendingId(dialogId);

        waiter.await();
    }

    public static boolean sendPhotoMessageSync(
            int currentAccount,
            TLRPC.TL_photo photo,
            String path,
            long peer,
            MessageObject replyToMsg,
            MessageObject replyToTopMsg,
            String caption,
            ArrayList<TLRPC.MessageEntity> entities,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            Long groupId,
            boolean isFinalInGroup,
            boolean hasMediaSpoiler,
            boolean invertMedia,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var bigPhoto = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true));
        if (bigPhoto == null || bigPhoto.location == null) {
            return false;
        }
        var filename = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE) + "/" + bigPhoto.location.volume_id + "_" + bigPhoto.location.local_id + ".jpg";

        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var waitToSend = groupId == 0 || isFinalInGroup;
        MessageSendWaiter sendWaiter = null;
        if (waitToSend) {
            sendWaiter = new MessageSendWaiter(currentAccount);
            sendWaiter.prepare(dialogId);
            sendWaiter.subscribe();
        }

        FileUploadWaiter uploadWaiter = null;
        if (groupId == 0) {
            uploadWaiter = new FileUploadWaiter(currentAccount, filename);
            uploadWaiter.subscribe();
        }

        var helper = SendMessagesHelper.getInstance(currentAccount);

        var groupParams = createParams(groupId, isFinalInGroup);
        if (groupParams != null) {
            groupParams.put("originalPath", filename);
        }
        var params = SendMessagesHelper.SendMessageParams.of(
                photo,
                path,
                peer,
                replyToMsg,
                replyToTopMsg,
                caption,
                entities,
                null,
                groupParams,
                notify,
                scheduleDate,
                scheduleRepeatPeriod,
                0,
                null,
                false,
                hasMediaSpoiler
        );
        params.invert_media = invertMedia;
        params.payStars = payStars;
        params.monoForumPeer = monoForumPeerId;
        params.suggestionParams = suggestionParams;

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendMessage(params);
        });

        if (waitToSend) {
            sendWaiter.trySetSendingId(dialogId);
        }

        if (groupId == 0) {
            uploadWaiter.setMessageId(sendWaiter.sendingId);
            uploadWaiter.await();
        }

        if (waitToSend) {
            sendWaiter.await();
        }
        return true;
    }

    public static void forwardMessagesSync(
            int currentAccount,
            ArrayList<MessageObject> messages,
            final long peer,
            boolean forwardFromMyName,
            boolean hideCaption,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            MessageObject replyToTopMsg,
            int videoTimestamp,
            long payStars,
            long monoForumPeerId,
            MessageSuggestionParams suggestionParams
    ) {
        var dialogId = AyuRequestUtils.getDialogId(MessagesController.getInstance(currentAccount).getInputPeer(peer));

        var waiter = new MessageSendWaiter(currentAccount);
        waiter.prepare(dialogId);
        waiter.subscribe();

        var helper = SendMessagesHelper.getInstance(currentAccount);

        AndroidUtilities.runOnUIThread(() -> {
            helper.sendMessage(messages, peer, forwardFromMyName, hideCaption, notify, scheduleDate, scheduleRepeatPeriod, replyToTopMsg, videoTimestamp, payStars, monoForumPeerId, suggestionParams);
        });

        waiter.trySetSendingIds(dialogId, messages.size());

        waiter.await();
    }

    private static HashMap<String, String> createParams(long groupId, boolean isFinalInGroup) {
        if (groupId == 0) {
            return null;
        }

        var params = new HashMap<String, String>();

        params.put("groupId", String.valueOf(groupId));

        if (isFinalInGroup) {
            params.put("final", "1");
        }

        return params;
    }
}
