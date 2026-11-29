package com.radolyn.ayugram.proprietary;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.AyuUtils;
import com.radolyn.ayugram.database.entities.AyuMessageBase;
import com.radolyn.ayugram.messages.AyuSavePreferences;

import org.telegram.messenger.FileLoader;
import org.telegram.tgnet.AbstractSerializedData;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;

/**
 * Local message snapshot codec used by the deleted-message archive. This replaces
 * the missing upstream binary-only submodule with an auditable GPL-compatible implementation.
 */
public final class AyuMessageUtils {
    private static final int VECTOR_MAGIC = 0x1cb5c415;

    private AyuMessageUtils() {
    }

    public static void map(AyuSavePreferences preferences, AyuMessageBase target) {
        TLRPC.Message message = preferences.getMessage();
        if (message == null || target == null) return;

        target.userId = preferences.getUserId();
        target.dialogId = preferences.getDialogId();
        target.topicId = preferences.getTopicId();
        target.messageId = preferences.getMessageId();
        target.entityCreateDate = preferences.getRequestCatchTime();
        target.date = message.date;
        target.groupedId = message.grouped_id;
        target.flags = message.flags;
        target.editDate = message.edit_date;
        target.views = message.views;
        target.text = message.message;

        if (message.peer_id != null) {
            if (message.peer_id.user_id != 0) target.peerId = message.peer_id.user_id;
            else if (message.peer_id.chat_id != 0) target.peerId = -message.peer_id.chat_id;
            else if (message.peer_id.channel_id != 0) target.peerId = -message.peer_id.channel_id;
        }
        if (message.from_id != null) {
            if (message.from_id.user_id != 0) target.fromId = message.from_id.user_id;
            else if (message.from_id.chat_id != 0) target.fromId = -message.from_id.chat_id;
            else if (message.from_id.channel_id != 0) target.fromId = -message.from_id.channel_id;
        }
        if (message.fwd_from != null) {
            target.fwdFlags = message.fwd_from.flags;
            target.fwdDate = message.fwd_from.date;
            target.fwdName = message.fwd_from.from_name;
            target.fwdPostAuthor = message.fwd_from.post_author;
            if (message.fwd_from.from_id != null) {
                if (message.fwd_from.from_id.user_id != 0) target.fwdFromId = message.fwd_from.from_id.user_id;
                else if (message.fwd_from.from_id.chat_id != 0) target.fwdFromId = -message.fwd_from.from_id.chat_id;
                else if (message.fwd_from.from_id.channel_id != 0) target.fwdFromId = -message.fwd_from.from_id.channel_id;
            }
        }
        if (message.reply_to != null) {
            target.replyFlags = message.reply_to.flags;
            target.replyMessageId = message.reply_to.reply_to_msg_id;
            target.replyTopId = message.reply_to.reply_to_top_id;
            target.replyForumTopic = message.reply_to.forum_topic;
            if (message.reply_to.reply_to_peer_id != null) {
                if (message.reply_to.reply_to_peer_id.user_id != 0) target.replyPeerId = message.reply_to.reply_to_peer_id.user_id;
                else if (message.reply_to.reply_to_peer_id.chat_id != 0) target.replyPeerId = -message.reply_to.reply_to_peer_id.chat_id;
                else if (message.reply_to.reply_to_peer_id.channel_id != 0) target.replyPeerId = -message.reply_to.reply_to_peer_id.channel_id;
            }
        }
        target.textEntities = serializeEntities(message.entities);
    }

    public static void mapMedia(AyuSavePreferences preferences, AyuMessageBase target, boolean copyAttachment) {
        TLRPC.Message message = preferences.getMessage();
        if (message == null || target == null || message.media == null) return;

        target.documentSerialized = serialize(message.media);
        if (!copyAttachment) return;

        String path = message.attachPath;
        if (TextUtils.isEmpty(path)) {
            File cached = FileLoader.getInstance(preferences.getAccountId()).getPathToMessage(message);
            if (cached != null) path = cached.getAbsolutePath();
        }
        if (TextUtils.isEmpty(path)) return;

        File source = new File(path);
        if (!source.isFile()) return;
        File destination = new File(com.radolyn.ayugram.messages.AyuMessagesController.attachmentsPath,
                AyuUtils.getFilename(message, source));
        if (AyuUtils.moveOrCopyFile(source, destination)) target.mediaPath = destination.getAbsolutePath();
        else if (source.exists()) target.mediaPath = source.getAbsolutePath();
    }

    public static void map(AyuMessageBase source, TLRPC.Message message, int accountId) {
        if (source == null || message == null) return;
        message.id = source.messageId;
        message.dialog_id = source.dialogId;
        message.date = source.date;
        message.flags = source.flags;
        message.edit_date = source.editDate;
        message.views = source.views;
        message.grouped_id = source.groupedId;
        message.message = source.text == null ? "" : source.text;
        message.peer_id = peer(source.peerId);
        message.from_id = peer(source.fromId);
        message.entities = deserializeEntities(source.textEntities);

        if (source.fwdFlags != 0 || source.fwdDate != 0 || !TextUtils.isEmpty(source.fwdName)) {
            TLRPC.TL_messageFwdHeader header = new TLRPC.TL_messageFwdHeader();
            header.flags = source.fwdFlags;
            header.date = source.fwdDate;
            header.from_name = source.fwdName;
            header.post_author = source.fwdPostAuthor;
            header.from_id = peer(source.fwdFromId);
            message.fwd_from = header;
        }
        if (source.replyMessageId != 0) {
            TLRPC.TL_messageReplyHeader reply = new TLRPC.TL_messageReplyHeader();
            reply.flags = source.replyFlags;
            reply.reply_to_msg_id = source.replyMessageId;
            reply.reply_to_top_id = source.replyTopId;
            reply.forum_topic = source.replyForumTopic;
            reply.reply_to_peer_id = peer(source.replyPeerId);
            message.reply_to = reply;
        }
        if (source.documentSerialized != null) {
            try {
                SerializedData data = new SerializedData(source.documentSerialized);
                message.media = TLRPC.MessageMedia.TLdeserialize(data, data.readInt32(false), false);
                data.cleanup();
            } catch (Exception ignored) {
                message.media = null;
            }
        }
        message.attachPath = source.mediaPath == null ? "" : source.mediaPath;
    }

    public static void mapMedia(AyuMessageBase source, TLRPC.Message message) {
        if (source == null || message == null) return;
        if (source.documentSerialized != null) {
            try {
                SerializedData data = new SerializedData(source.documentSerialized);
                message.media = TLRPC.MessageMedia.TLdeserialize(data, data.readInt32(false), false);
                data.cleanup();
            } catch (Exception ignored) {
                message.media = null;
            }
        }
        message.attachPath = source.mediaPath == null ? "" : source.mediaPath;
    }

    private static TLRPC.Peer peer(long id) {
        if (id == 0) return null;
        if (id > 0) {
            TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
            peer.user_id = id;
            return peer;
        }
        TLRPC.TL_peerChat peer = new TLRPC.TL_peerChat();
        peer.chat_id = -id;
        return peer;
    }

    private static byte[] serialize(TLRPC.MessageMedia media) {
        try {
            SerializedData data = new SerializedData();
            media.serializeToStream(data);
            byte[] result = data.toByteArray();
            data.cleanup();
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static byte[] serializeEntities(ArrayList<TLRPC.MessageEntity> entities) {
        try {
            if (entities == null || entities.isEmpty()) return null;
            SerializedData data = new SerializedData();
            data.writeInt32(VECTOR_MAGIC);
            data.writeInt32(entities.size());
            for (TLRPC.MessageEntity entity : entities) entity.serializeToStream(data);
            byte[] result = data.toByteArray();
            data.cleanup();
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static ArrayList<TLRPC.MessageEntity> deserializeEntities(byte[] bytes) {
        ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        if (bytes == null) return result;
        try {
            AbstractSerializedData data = new SerializedData(bytes);
            if (data.readInt32(false) != VECTOR_MAGIC) return result;
            int count = Math.max(0, Math.min(1000, data.readInt32(false)));
            for (int i = 0; i < count; i++) {
                TLRPC.MessageEntity entity = TLRPC.MessageEntity.TLdeserialize(data, data.readInt32(false), false);
                if (entity != null) result.add(entity);
            }
            data.cleanup();
        } catch (Exception ignored) {
            result.clear();
        }
        return result;
    }
}
