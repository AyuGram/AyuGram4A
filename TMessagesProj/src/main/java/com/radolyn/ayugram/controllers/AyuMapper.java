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

import android.text.TextUtils;

import androidx.core.util.Pair;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.controllers.messages.SaveMessageRequest;
import com.radolyn.ayugram.database.entities.AyuMessageBase;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.DeletedDialog;
import com.radolyn.ayugram.utils.AyuFileLocation;
import com.radolyn.ayugram.utils.AyuFileUtils;
import com.radolyn.ayugram.utils.AyuMessageUtils;

import org.telegram.messenger.BaseController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.function.Function;

public class AyuMapper extends BaseController {
    private static final AyuMapper[] Instance = new AyuMapper[UserConfig.MAX_ACCOUNT_COUNT];

    public AyuMapper(int num) {
        super(num);
    }

    public static AyuMapper getInstance(int num) {
        AyuMapper localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuMapper.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuMapper(num);
                }
            }
        }
        return localInstance;
    }

    public static <T extends TLObject> ArrayList<T> deserializeMultiple(byte[] serialized, Function<NativeByteBuffer, T> mapper) {
        if (serialized == null || serialized.length == 0) {
            return new ArrayList<>();
        }

        NativeByteBuffer buffer = null;
        try {
            buffer = new NativeByteBuffer(serialized.length);
            buffer.buffer.put(serialized);
            buffer.rewind();

            var entities = new ArrayList<T>();

            while (buffer.buffer.position() < buffer.buffer.limit()) {
                var entity = mapper.apply(buffer);
                if (entity != null) {
                    entities.add(entity);
                }
            }

            return entities;
        } catch (Throwable e) {
            return new ArrayList<>();
        } finally {
            if (buffer != null) {
                buffer.reuse();
            }
        }
    }

    public static <T extends TLObject> T deserializeSingle(byte[] serialized, Function<NativeByteBuffer, T> mapper) {
        var list = deserializeMultiple(serialized, mapper);
        return list.isEmpty() ? null : list.get(0);
    }

    public static byte[] serializeMultiple(ArrayList<? extends TLObject> entities) {
        if (entities == null || entities.isEmpty()) {
            return new byte[0];
        }

        NativeByteBuffer buffer = null;
        try {
            var totalSize = entities.stream().mapToInt(TLObject::getObjectSize).sum();
            buffer = new NativeByteBuffer(totalSize);

            for (var entity : entities) {
                entity.serializeToStream(buffer);
            }

            buffer.rewind();
            byte[] result = new byte[buffer.remaining()];
            buffer.buffer.get(result);

            return result;
        } catch (Throwable e) {
            return null;
        } finally {
            if (buffer != null) {
                buffer.reuse();
            }
        }
    }

    public static byte[] serializeSingle(TLObject entity) {
        return serializeMultiple(new ArrayList<>() {{
            add(entity);
        }});
    }

    public void map(SaveMessageRequest prefs, AyuMessageBase entity) {
        var message = prefs.getMessage();

        entity.userId = getUserConfig().getClientUserId();
        entity.dialogId = prefs.getDialogId();
        entity.groupedId = message.grouped_id;
        entity.peerId = MessageObject.getPeerId(message.peer_id);
        entity.fromId = MessageObject.getPeerId(message.from_id);
        entity.topicId = prefs.getTopicId();
        if (entity.topicId == 0) {
            if (getMessagesController().isMonoForum(prefs.getDialogId())) {
                entity.topicId = prefs.getMonoForumTopicId();
            }
        }
        entity.messageId = message.id;
        entity.date = message.date;

        entity.flags = message.flags;
        if (message.unread) {
            entity.flags |= 1;
        }

        entity.editDate = message.edit_date;
        entity.views = message.views;

        if (message.fwd_from != null) {
            entity.fwdFlags = message.fwd_from.flags;
            entity.fwdFromId = MessageObject.getPeerId(message.fwd_from.from_id);
            entity.fwdName = message.fwd_from.from_name;
            entity.fwdDate = message.fwd_from.date;
            entity.fwdPostAuthor = message.fwd_from.post_author;
        }

        if (message.reply_to != null) {
            entity.replySerialized = serializeSingle(message.reply_to);
        }

        if (message.reply_markup != null) {
            entity.replyMarkupSerialized = serializeSingle(message.reply_markup);
        }

        entity.postAuthor = message.post_author;

        entity.entityCreateDate = prefs.getRequestCatchTime();

        entity.text = message.message;
        entity.textEntities = serializeMultiple(message.entities);

        if (message.rich_message != null) {
            entity.richMessageSerialized = serializeSingle(message.rich_message);
        }
    }

    public void mapMedia(SaveMessageRequest prefs, AyuMessageBase entity, boolean saveMedia) {
        var message = prefs.getMessage();

        if (!AyuMessageUtils.isMediaDownloadable(new MessageObject(currentAccount, message, false, true), false)) {
            return;
        }

        if (getAyuAttachments().shouldSaveMedia(prefs)) {
            if (message.media == null) {
                entity.documentType = AyuConstants.DOCUMENT_TYPE_NONE;
            } else if (message.media instanceof TLRPC.TL_messageMediaPhoto && message.media.photo != null) {
                entity.documentType = AyuConstants.DOCUMENT_TYPE_PHOTO;
            } else if (message.media instanceof TLRPC.TL_messageMediaDocument && message.media.document != null && (MessageObject.isStickerMessage(message) || "application/x-tgsticker".equals(message.media.document.mime_type))) {
                entity.documentType = AyuConstants.DOCUMENT_TYPE_STICKER;
                entity.mimeType = message.media.document.mime_type;

                NativeByteBuffer buffer = null;
                try {
                    buffer = new NativeByteBuffer(message.media.getObjectSize());
                    message.media.serializeToStream(buffer);

                    buffer.rewind();
                    byte[] arr = new byte[buffer.remaining()];
                    buffer.readBytes(arr, false);

                    entity.documentSerialized = arr;
                } catch (Throwable ignored) {
                } finally {
                    if (buffer != null) {
                        buffer.reuse();
                    }
                }

                if (saveMedia && MessageObject.getInputStickerSet(message.media.document) == null) {
                    try {
                        var attachPath = getAyuAttachments().processAttachment(prefs, true).getAbsolutePath();
                        entity.mediaPath = attachPath.equals("/") ? null : attachPath;
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                entity.documentType = AyuConstants.DOCUMENT_TYPE_FILE;
            }

            if (entity.documentType == AyuConstants.DOCUMENT_TYPE_PHOTO || entity.documentType == AyuConstants.DOCUMENT_TYPE_FILE) {
                var attachPathFile = new File("/");
                String previousMediaPath = null;

                try {
                    if (saveMedia) {
                        previousMediaPath = getAyuAttachments().getExistingPath(prefs.getMessage(), false);
                        attachPathFile = getAyuAttachments().processAttachment(prefs);

                        var media = MessageObject.getMedia(prefs.getMessage());
                        if (media != null && MessageObject.isVideoDocument(media.document)) {
                            for (var thumb : media.document.thumbs) {
                                if (thumb instanceof TLRPC.TL_photoSize) {
                                    var res = getAyuAttachments().processThumb((TLRPC.TL_photoSize) thumb);
                                    if (res != null && !res.getAbsolutePath().equals("/")) {
                                        entity.hqThumbPath = res.getAbsolutePath();
                                        break;
                                    }
                                }
                            }
                        }
                    } else {
                        attachPathFile = new File(getAyuAttachments().getExistingPath(prefs.getMessage(), false));
                    }

                    if (message.media.document != null) {
                        entity.documentAttributesSerialized = serializeMultiple(message.media.document.attributes);
                        entity.thumbsSerialized = serializeMultiple(message.media.document.thumbs);
                        entity.mimeType = message.media.document.mime_type;
                    }
                } catch (Throwable e) {
                }
                var attachPath = attachPathFile != null ? attachPathFile.getAbsolutePath() : null;

                entity.mediaPath = (attachPath == null || attachPath.equals("/")) ? null : attachPath;
                if (entity.mediaPath != null && previousMediaPath != null && !previousMediaPath.equals("/")) {
                    AyuData.getEditedMessageDao().relocateMediaPath(previousMediaPath, entity.mediaPath);
                }
            }
        }
    }

    public void map(AyuMessageBase entity, TLRPC.Message message) {
        var flags = entity.flags;

        message.dialog_id = entity.dialogId;
        message.grouped_id = entity.groupedId;
        message.peer_id = getMessagesController().getPeer(entity.peerId);
        message.from_id = getMessagesController().getPeer(entity.fromId);
        message.id = entity.messageId;
        message.realId = entity.messageId;
        message.date = entity.date;

        message.flags = entity.flags;

        if (entity.topicId != 0 && ((entity.flags & (1 << 28)) != 0 || getMessagesController().isMonoForum(entity.dialogId))) {
            message.saved_peer_id = getMessagesController().getPeer(entity.topicId);
            message.flags |= 1 << 28;
        }

        message.unread = (flags & 1) != 0;
        message.out = (flags & 2) != 0;
        message.mentioned = (flags & 16) != 0;
        message.media_unread = (flags & 32) != 0;
        message.silent = (flags & 8192) != 0;
        message.post = (flags & 16384) != 0;
        message.from_scheduled = (flags & 262144) != 0;
        message.legacy = (flags & 524288) != 0;
        message.edit_hide = (flags & 2097152) != 0;
        message.pinned = (flags & 16777216) != 0;
        message.noforwards = false;
        message.ayuNoforwards = (flags & 67108864) != 0;
        message.invert_media = (flags & 134217728) != 0;

        message.edit_date = entity.editDate;
        message.views = entity.views;

        if ((message.flags & 4) != 0) {
            message.fwd_from = new TLGen_MessageFwdHeader_messageFwdHeader();
            message.fwd_from.flags = entity.fwdFlags;

            if (entity.fwdFromId != 0) {
                message.fwd_from.from_id = getMessagesController().getPeer(entity.fwdFromId);
            }

            message.fwd_from.from_name = entity.fwdName;
            message.fwd_from.date = entity.fwdDate;
            message.fwd_from.post_author = entity.fwdPostAuthor;

            if ((entity.fwdFlags & 16) != 0 && entity.fromId < 0 && entity.dialogId != getUserConfig().getClientUserId()) {
                message.fwd_from.saved_from_peer = new TLGen_Peer_peerChannel();
                message.fwd_from.saved_from_peer.channel_id = -entity.fromId;
            }
        }

        if ((message.flags & 8) != 0) {

            // deprecated
            if (entity.replyFlags != 0) {
                message.reply_to = new TLRPC.TL_messageReplyHeader();
                message.reply_to.flags = entity.replyFlags;
                message.reply_to.reply_to_msg_id = entity.replyMessageId;
                message.reply_to.reply_to_peer_id = getMessagesController().getPeer(entity.replyPeerId);
                message.reply_to.reply_to_top_id = entity.replyTopId;
                message.reply_to.forum_topic = entity.replyForumTopic;
            } else {
                message.reply_to = deserializeSingle(entity.replySerialized, buffer -> TLRPC.MessageReplyHeader.TLdeserialize(buffer, buffer.readInt32(false), false));
            }
        }

        if ((flags & 64) != 0) {
            message.reply_markup = deserializeSingle(entity.replyMarkupSerialized, buffer -> TLRPC.ReplyMarkup.TLdeserialize(buffer, buffer.readInt32(false), false));
        }

        message.post_author = entity.postAuthor;

        message.message = entity.text;
        message.entities = deserializeMultiple(entity.textEntities, buffer -> TLRPC.MessageEntity.TLdeserialize(buffer, buffer.readInt32(false), false));

        message.rich_message = deserializeSingle(entity.richMessageSerialized, buffer -> TLGen_RichMessage.TLdeserialize(buffer, buffer.readInt32(false), false));
    }

    public void mapMedia(AyuMessageBase entity, TLRPC.Message message) {
        var documentType = entity.documentType;
        var documentData = entity.documentSerialized;
        var mediaPath = entity.mediaPath;
        var date = entity.date;

        if (documentType == AyuConstants.DOCUMENT_TYPE_NONE || (documentType != AyuConstants.DOCUMENT_TYPE_STICKER && TextUtils.isEmpty(mediaPath))) {
            return;
        }

        if (documentType == AyuConstants.DOCUMENT_TYPE_STICKER) {
            NativeByteBuffer data = null;
            try {
                data = new NativeByteBuffer(documentData.length);
                data.put(ByteBuffer.wrap(documentData));
                data.rewind();
                message.media = TLRPC.TL_messageMediaDocument.TLdeserialize(data, data.readInt32(false), false);
                message.stickerVerified = 1;
            } catch (Throwable ignored) {
            } finally {
                if (data != null) {
                    data.reuse();
                }
            }

            var document = message.media == null ? null : message.media.document;
            if (document != null && MessageObject.getInputStickerSet(document) == null) {
                if (!TextUtils.isEmpty(mediaPath) && new File(mediaPath).exists()) {
                    document.localPath = mediaPath;
                } else if (!getFileLoader().getPathToAttach(document, true).exists()) {
                    String alt = null;
                    for (var attribute : document.attributes) {
                        if (attribute instanceof TLRPC.TL_documentAttributeSticker) {
                            alt = attribute.alt;
                            break;
                        }
                    }
                    var sticker = LocaleController.getString(R.string.AttachSticker);
                    message.media = new TLRPC.TL_messageMediaEmpty();
                    message.message = TextUtils.isEmpty(alt) ? sticker : alt + " " + sticker;
                }
            }
            return;
        }

        message.attachPath = mediaPath;
        var file = new File(mediaPath);

        if (documentType == AyuConstants.DOCUMENT_TYPE_PHOTO) {
            var name = file.getName();
            var parsedSize = AyuFileUtils.extractImageSizeFromName(name);
            if (parsedSize == null) {
                parsedSize = AyuFileUtils.extractImageSizeFromFile(file.getAbsolutePath());
            }

            if (parsedSize == null) {
                parsedSize = new Pair<>(500, 302);
            }

            var w = parsedSize.first;
            var h = parsedSize.second;

            message.media = new TLRPC.TL_messageMediaPhoto();
            message.media.flags = 1;
            message.media.photo = new TLRPC.TL_photo();
            message.media.photo.has_stickers = false;
            message.media.photo.date = date;

            TLRPC.TL_photoSize photoSize = new TLRPC.TL_photoSize();
            photoSize.size = (int) file.length();
            photoSize.w = w;
            photoSize.h = h;
            photoSize.type = "y";
            photoSize.location = new AyuFileLocation(mediaPath);
            message.media.photo.sizes.add(photoSize);
        } else if (documentType == AyuConstants.DOCUMENT_TYPE_FILE) {
            message.media = new TLRPC.TL_messageMediaDocument();
            message.media.flags = 1;

            var readableFilename = AyuFileUtils.getReadableFilename(file.getName());

            message.media.document = new TLRPC.TL_document();
            message.media.document.date = date;
            message.media.document.localPath = mediaPath;
            message.media.document.file_name = readableFilename;
            message.media.document.file_name_fixed = readableFilename;
            message.media.document.size = file.length();
            message.media.document.mime_type = entity.mimeType;
            message.media.document.attributes = deserializeMultiple(entity.documentAttributesSerialized, buffer -> TLRPC.DocumentAttribute.TLdeserialize(buffer, buffer.readInt32(false), false));

            var thumbs = deserializeMultiple(entity.thumbsSerialized, buffer -> TLRPC.PhotoSize.TLdeserialize(0, 0, 0, buffer, buffer.readInt32(false), false));
            for (var thumb : thumbs) {
                if (thumb == null) {
                    continue;
                }

                if (thumb instanceof TLRPC.TL_photoSize && !TextUtils.isEmpty(entity.hqThumbPath) && (thumb.bytes == null || thumb.bytes.length == 0)) {
                    thumb.location = new AyuFileLocation(entity.hqThumbPath);
                }

                if ((thumb.bytes == null || thumb.bytes.length == 0) && (thumb.location == null)) {
                    continue;
                }

                message.media.document.thumbs.add(thumb);
            }
        }
    }

    public void map(TLGen_Dialog dialog, DeletedDialog deletedDialog) {
        deletedDialog.userId = getUserConfig().getClientUserId();
        deletedDialog.dialogId = dialog.id;
        deletedDialog.peerId = MessageObject.getPeerId(dialog.peer);
        deletedDialog.folderId = dialog.folder_id;
        deletedDialog.topMessage = dialog.top_message;
        deletedDialog.lastMessageDate = dialog.last_message_date;
        deletedDialog.flags = dialog.flags;
        deletedDialog.entityCreateDate = getConnectionsManager().getCurrentTime();
    }

    public void map(DeletedDialog deletedDialog, TLGen_Dialog dialog) {
        dialog.id = deletedDialog.dialogId;
        dialog.peer = getMessagesController().getPeer(deletedDialog.peerId);
        if (deletedDialog.folderId != null) { // backwards compatibility
            dialog.folder_id = deletedDialog.folderId;
        }
        dialog.top_message = deletedDialog.topMessage;
        dialog.last_message_date = deletedDialog.lastMessageDate;
        dialog.flags = deletedDialog.flags;
    }
}
