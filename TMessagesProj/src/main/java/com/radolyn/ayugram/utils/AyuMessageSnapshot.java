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

import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

public final class AyuMessageSnapshot {
    public static TLRPC.Message copyMessage(TLRPC.Message original) {
        if (original == null) {
            return null;
        }
        SerializedData output = new SerializedData();
        SerializedData input = null;
        int flags = original.flags;
        int flags2 = original.flags2;
        int mediaFlags = original.media != null ? original.media.flags : 0;
        int replyFlags = original.reply_to != null ? original.reply_to.flags : 0;
        try {
            if (original.getClass() == TLRPC.TL_message.class) {
                if (original.media != null) {
                    original.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA;
                    if (original.media instanceof TLRPC.TL_messageMediaPhoto && original.media.photo != null
                            || original.media instanceof TLRPC.TL_messageMediaDocument && original.media.document != null) {
                        original.media.flags |= 1;
                    }
                }
                if (original.from_id != null) {
                    original.flags |= TLRPC.MESSAGE_FLAG_HAS_FROM_ID;
                }
                if (original.reply_to != null) {
                    original.flags |= TLRPC.MESSAGE_FLAG_REPLY;
                    if (original.reply_to instanceof TLRPC.TL_messageReplyHeader && original.reply_to.reply_to_top_id != 0) {
                        original.reply_to.flags |= 2;
                    }
                }
            }
            original.serializeToStream(output);
            input = new SerializedData(output.toByteArray());
            var copy = TLRPC.Message.TLdeserialize(input, input.readInt32(true), true);
            if (copy != null) {
                copy.attachPath = original.attachPath;
                copy.unread = original.unread;
                copy.media_unread = original.media_unread;
                copy.send_state = original.send_state;
                copy.dialog_id = original.dialog_id;
                copy.random_id = original.random_id;
                copy.ttl = original.ttl;
            }
            return copy;
        } catch (Throwable e) {
            AyuLog.e("Failed to snapshot message " + original.id, e);
            return null;
        } finally {
            original.flags = flags;
            original.flags2 = flags2;
            if (original.media != null) {
                original.media.flags = mediaFlags;
            }
            if (original.reply_to != null) {
                original.reply_to.flags = replyFlags;
            }
            output.cleanup();
            if (input != null) {
                input.cleanup();
            }
        }
    }
}
