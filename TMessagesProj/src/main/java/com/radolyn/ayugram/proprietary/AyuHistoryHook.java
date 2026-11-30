package com.radolyn.ayugram.proprietary;

import android.util.SparseArray;

import androidx.core.util.Pair;

import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.messages.AyuMessagesController;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Loads locally archived deletions into the normal chat timeline. */
public final class AyuHistoryHook {
    private AyuHistoryHook() {
    }

    public static Pair<Integer, Integer> getMinAndMaxIds(ArrayList<MessageObject> messages) {
        if (messages == null || messages.isEmpty()) return new Pair<>(Integer.MAX_VALUE, Integer.MIN_VALUE);
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (MessageObject object : messages) {
            if (object == null) continue;
            int id = object.getId();
            min = Math.min(min, id);
            max = Math.max(max, id);
        }
        return new Pair<>(min, max);
    }

    public static void doHook(int account, ArrayList<MessageObject> messages,
                              SparseArray<MessageObject>[] messagesDict,
                              int startId, int endId, long dialogId, int limit,
                              int topicId, boolean secretChat) {
        if (messages == null || limit <= 0) return;
        long userId = UserConfig.getInstance(account).getClientUserId();
        List<DeletedMessageFull> archived = AyuMessagesController.getInstance()
                .getMessages(userId, dialogId, topicId, startId, endId, limit);
        if (archived == null || archived.isEmpty()) return;

        for (DeletedMessageFull item : archived) {
            if (item == null || item.message == null) continue;
            TLRPC.TL_message restored = new TLRPC.TL_message();
            AyuMessageUtils.map(item.message, restored, account);
            AyuMessageUtils.mapMedia(item.message, restored);
            restored.ayuDeleted = true;
            restored.dialog_id = dialogId;
            restored.id = item.message.messageId;
            if (restored.peer_id == null) {
                if (dialogId > 0) {
                    TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
                    peer.user_id = dialogId;
                    restored.peer_id = peer;
                } else {
                    TLRPC.TL_peerChat peer = new TLRPC.TL_peerChat();
                    peer.chat_id = -dialogId;
                    restored.peer_id = peer;
                }
            }
            if (restored.from_id == null && dialogId > 0) {
                TLRPC.TL_peerUser from = new TLRPC.TL_peerUser();
                from.user_id = dialogId;
                restored.from_id = from;
            }
            MessageObject object = new MessageObject(account, restored, false, true);
            messages.add(object);
        }

        // Telegram's chat adapter expects messages in chronological id order.
        messages.sort(Comparator.comparingInt(MessageObject::getId));
    }
}
