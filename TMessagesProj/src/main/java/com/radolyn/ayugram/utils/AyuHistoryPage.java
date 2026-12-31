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

import android.util.SparseArray;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ChatActivity;

import java.util.ArrayList;
import java.util.List;

public final class AyuHistoryPage {
    public static final int SIZE = 120;
    public final int originalLiveCount;
    private Pending older;
    public Pending newer;
    private Pending source;
    private boolean split;
    private int direction;

    private AyuHistoryPage(int originalLiveCount) {
        this.originalLiveCount = originalLiveCount;
    }

    static AyuHistoryPage create(int account, ArrayList<MessageObject> messages, TLGen_messages_Messages response,
                                 SparseArray<MessageObject>[] existing, int startId, int endId, int startDate, int endDate,
                                 long dialogId, long topicId, boolean secret, long mergeDialogId, int type, int anchorId) {
        int liveCount = 0;
        for (var message : messages) {
            if (!AyuMessageUtils.isAyuDeleted(message)) liveCount++;
        }
        var page = new AyuHistoryPage(liveCount);
        MessageObject anchor = null;
        if (anchorId != 0 && (type == MessagesController.LOAD_AROUND_MESSAGE || type == MessagesController.LOAD_AROUND_DATE || type == MessagesController.LOAD_FROM_UNREAD)) {
            for (var message : messages) {
                if (anchor == null || Math.abs((long) message.getId() - anchorId) < Math.abs((long) anchor.getId() - anchorId)) {
                    anchor = message;
                }
            }
        }
        if (anchor != null && anchor.getId() != anchorId) {
            var savedDate = AyuData.getDeletedMessageDao().getMessageDate(AyuMessagesController.getInstance(account).getUserId(), dialogId, anchorId);
            anchor = position(account, dialogId, anchorId, savedDate == null ? anchor.messageOwner.date : savedDate);
        }
        page.split = anchor != null;
        page.direction = type == MessagesController.LOAD_FORWARD ? 1 : 0;
        var live = new ArrayList<>(messages);
        messages.clear();
        for (int direction = 0; direction < 2; direction++) {
            boolean forward = direction == 1;
            if (anchor == null && forward != (type == MessagesController.LOAD_FORWARD)) {
                continue;
            }
            var selected = new ArrayList<MessageObject>();
            for (var message : live) {
                if (anchor == null || (AyuHistoryHook.compareMessages(message, anchor, secret) < 0) == forward) {
                    selected.add(message);
                }
            }
            var primary = new Source(dialogId, topicId, startId, endId, 0, 0, false, secret != forward, anchor, forward);
            Source merged = mergeDialogId == 0 || startDate == 0 ? null :
                    new Source(mergeDialogId, 0, Integer.MIN_VALUE, Integer.MAX_VALUE, startDate, endDate, true, forward, anchor, forward);
            var pending = new Pending(account, dialogId, topicId, secret, forward, selected, primary, merged, page.originalLiveCount);
            int limit = anchor == null ? SIZE : forward ? SIZE - messages.size() : SIZE / 2;
            var result = pending.read(response, existing, limit);
            messages.addAll(result.messages);
            if (forward) page.newer = result.next;
            else page.older = result.next;
        }
        messages.sort((a, b) -> AyuHistoryHook.compareMessages(a, b, secret));
        return page;
    }

    public boolean isForwardEnd() {
        return source != null && source.forward && source.terminalEnd;
    }

    public void apply(ChatActivity chat, Object[] args, int dialogIndex, boolean[] end, boolean[] cacheEnd, boolean[] forwardEnd) {
        if (source != null) {
            if (source.forward) {
                forwardEnd[dialogIndex] = source.terminalEnd;
            } else {
                end[dialogIndex] = source.terminalEnd;
                cacheEnd[dialogIndex] = source.terminalCacheEnd;
            }
        }
        for (int direction = 0; direction < 2; direction++) {
            if (source != null ? direction != (source.forward ? 1 : 0) : !split && direction != this.direction) continue;
            var pending = direction == 0 ? older : newer;
            chat.ayuHistoryPending[dialogIndex][direction] = pending;
            if (pending != null) {
                pending.args = args.clone();
                pending.args[2] = null;
                pending.args[15] = null;
                pending.terminalEnd = direction == 0 ? end[dialogIndex] : forwardEnd[dialogIndex];
                pending.terminalCacheEnd = cacheEnd[dialogIndex];
                if (direction == 0) end[dialogIndex] = false;
                else forwardEnd[dialogIndex] = false;
            }
        }
    }

    public static boolean loadNext(int account, long dialogId, int classGuid, int mode, long topicId, int type, int loadIndex) {
        if (mode != ChatActivity.MODE_DEFAULT || (type != MessagesController.LOAD_BACKWARD && type != MessagesController.LOAD_FORWARD)) return false;
        var chat = AyuHistoryHook.getActivity(classGuid);
        if (chat == null || chat.getCurrentAccount() != account || chat.getChatMode() != mode) return false;
        int dialogIndex = dialogId == chat.getDialogId() ? 0 : dialogId == chat.getMergeDialogId() ? 1 : -1;
        if (dialogIndex < 0 || dialogIndex == 0 && topicId != chat.getTopicId()) return false;
        int direction = type == MessagesController.LOAD_FORWARD ? 1 : 0;
        var pending = chat.ayuHistoryPending[dialogIndex][direction];
        if (pending == null || pending.topicId != (dialogIndex == 1 ? 0 : chat.getAyuDeletedMessagesTopicId()) || chat.willClearMessagesOnLoad(loadIndex)) return false;
        if (AyuConfig.getDisableHook()) {
            chat.ayuHistoryPending[dialogIndex][direction] = null;
            return false;
        }
        Utilities.stageQueue.postRunnable(() -> {
            var response = new TLGen_messages_Messages_messages();
            var result = pending.read(response, chat.messagesDict, SIZE);
            var page = new AyuHistoryPage(pending.originalLiveCount);
            page.source = pending;
            if (pending.forward) page.newer = result.next;
            else page.older = result.next;
            AndroidUtilities.runOnUIThread(() -> {
                if (AyuHistoryHook.getActivity(classGuid) != chat || chat.ayuHistoryPending[dialogIndex][direction] != pending) return;
                var controller = MessagesController.getInstance(account);
                controller.putUsers(response.users, true);
                controller.putChats(response.chats, true);
                var args = pending.args.clone();
                args[2] = result.messages;
                args[4] = 0;
                args[6] = 0;
                args[8] = type;
                args[11] = loadIndex;
                args[15] = page;
                Runnable deliver = () -> {
                    if (AyuHistoryHook.getActivity(classGuid) == chat && chat.ayuHistoryPending[dialogIndex][direction] == pending) {
                        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.messagesDidLoad, args);
                    }
                };
                if (pending.secret) deliver.run();
                else org.telegram.messenger.MediaDataController.getInstance(account).loadReplyMessagesForMessages(result.messages, dialogId, mode, topicId, deliver, classGuid, null);
            });
        });
        return true;
    }

    public static final class Pending {
        private final int account;
        private final long dialogId;
        private final long topicId;
        private final boolean secret;
        private final boolean forward;
        private final ArrayList<MessageObject> live;
        private final Source primary;
        private final Source merged;
        private final int originalLiveCount;
        private Object[] args;
        private boolean terminalEnd;
        private boolean terminalCacheEnd;

        private Pending(int account, long dialogId, long topicId, boolean secret, boolean forward, ArrayList<MessageObject> live,
                        Source primary, Source merged, int originalLiveCount) {
            this.account = account;
            this.dialogId = dialogId;
            this.topicId = topicId;
            this.secret = secret;
            this.forward = forward;
            this.live = live;
            this.primary = primary;
            this.merged = merged;
            this.originalLiveCount = originalLiveCount;
        }

        private Result read(TLGen_messages_Messages response, SparseArray<MessageObject>[] existing, int limit) {
            var primaryRows = primary == null ? List.<DeletedMessageFull>of() : primary.load(account);
            var mergedRows = merged == null ? List.<DeletedMessageFull>of() : merged.load(account);
            var rows = new ArrayList<>(primaryRows);
            rows.addAll(mergedRows);
            var messages = new ArrayList<>(live);
            AyuHistoryHook.appendDeletedMessages(account, messages, response, existing, rows, secret);
            messages.sort((a, b) -> (forward ? -1 : 1) * AyuHistoryHook.compareMessages(a, b, secret));
            int take = Math.min(limit, messages.size());
            if (take > 0) {
                var edge = messages.get(take - 1);
                while (take < messages.size() && take < limit + 10 && edge.getGroupId() != 0
                        && messages.get(take).getDialogId() == edge.getDialogId() && messages.get(take).getGroupId() == edge.getGroupId()) take++;
            }
            MessageObject cutoff = take < messages.size() ? messages.get(take - 1) : null;
            for (var fetched : List.of(primaryRows, mergedRows)) {
                if (fetched.size() < SIZE) continue;
                var last = fetched.get(fetched.size() - 1).message;
                var frontier = position(account, last.dialogId, last.messageId, last.date);
                if (cutoff == null || (forward ? -1 : 1) * AyuHistoryHook.compareMessages(frontier, cutoff, secret) < 0) cutoff = frontier;
            }
            while (take > 0 && cutoff != null && (forward ? -1 : 1) * AyuHistoryHook.compareMessages(messages.get(take - 1), cutoff, secret) > 0) take--;
            var remainingLive = new ArrayList<MessageObject>();
            for (var message : live) {
                if (cutoff != null && (forward ? -1 : 1) * AyuHistoryHook.compareMessages(message, cutoff, secret) > 0) remainingLive.add(message);
            }
            var nextPrimary = primary == null ? null : primary.advance(primaryRows, cutoff, secret, forward);
            var nextMerged = merged == null ? null : merged.advance(mergedRows, cutoff, secret, forward);
            var selected = new ArrayList<>(messages.subList(0, take));
            selected.sort((a, b) -> AyuHistoryHook.compareMessages(a, b, secret));
            Pending next = remainingLive.isEmpty() && nextPrimary == null && nextMerged == null ? null :
                    new Pending(account, dialogId, topicId, secret, forward, remainingLive, nextPrimary, nextMerged, originalLiveCount);
            return new Result(selected, next);
        }
    }

    private static final class Source {
        final long dialogId, topicId;
        final int startId, endId, startDate, endDate;
        final boolean byDate, ascending, hasCursor;
        final int cursorId, cursorDate;
        final long cursorFakeId;

        Source(long dialogId, long topicId, int startId, int endId, int startDate, int endDate, boolean byDate, boolean ascending,
               MessageObject anchor, boolean forward) {
            this(dialogId, topicId, startId, endId, startDate, endDate, byDate, ascending, anchor != null,
                    anchor == null ? 0 : anchor.getId(), anchor == null ? 0 : anchor.messageOwner.date, forward ? 0 : Long.MAX_VALUE);
        }

        Source(long dialogId, long topicId, int startId, int endId, int startDate, int endDate, boolean byDate, boolean ascending,
               boolean hasCursor, int cursorId, int cursorDate, long cursorFakeId) {
            this.dialogId = dialogId;
            this.topicId = topicId;
            this.startId = startId;
            this.endId = endId;
            this.startDate = startDate;
            this.endDate = endDate;
            this.byDate = byDate;
            this.ascending = ascending;
            this.hasCursor = hasCursor;
            this.cursorId = cursorId;
            this.cursorDate = cursorDate;
            this.cursorFakeId = cursorFakeId;
        }

        List<DeletedMessageFull> load(int account) {
            return AyuData.getDeletedMessageDao().getHistoryPage(AyuMessagesController.getInstance(account).getUserId(), dialogId,
                    topicId == 0 ? null : topicId, startId, endId, startDate, endDate, byDate, ascending, hasCursor, cursorId, cursorDate, cursorFakeId);
        }

        Source advance(List<DeletedMessageFull> rows, MessageObject cutoff, boolean secret, boolean forward) {
            DeletedMessageFull last = null;
            for (var row : rows) {
                var message = row.message;
                int comparison;
                if (cutoff == null) comparison = 0;
                else if (secret) comparison = Integer.compare(message.messageId, cutoff.getId());
                else if (dialogId == cutoff.getDialogId() && !MessageObject.isEphemeralMessageId(cutoff.getId())) comparison = Integer.compare(cutoff.getId(), message.messageId);
                else {
                    comparison = Integer.compare(cutoff.messageOwner.date, message.date);
                    if (comparison == 0) comparison = Integer.compare(cutoff.getId(), message.messageId);
                }
                if ((forward ? -1 : 1) * comparison > 0) break;
                last = row;
            }
            if (last == null) return rows.isEmpty() ? null : this;
            if (last == rows.get(rows.size() - 1) && rows.size() < SIZE) return null;
            return new Source(dialogId, topicId, startId, endId, startDate, endDate, byDate, ascending, true,
                    last.message.messageId, last.message.date, last.message.fakeId);
        }
    }

    private static MessageObject position(int account, long dialogId, int id, int date) {
        var message = new TLRPC.TL_message();
        message.dialog_id = dialogId;
        message.id = id;
        message.date = date;
        message.message = "";
        return new MessageObject(account, message, false, false);
    }

    private static final class Result {
        final ArrayList<MessageObject> messages;
        final Pending next;

        Result(ArrayList<MessageObject> messages, Pending next) {
            this.messages = messages;
            this.next = next;
        }
    }
}
