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

package com.radolyn.ayugram.controllers.search;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuMessagesController;
import com.radolyn.ayugram.controllers.search.AyuDeletedSearchMerger.Batch;
import com.radolyn.ayugram.controllers.search.AyuDeletedSearchMerger.Loader;
import com.radolyn.ayugram.controllers.search.AyuDeletedSearchMerger.Page;
import com.radolyn.ayugram.controllers.search.AyuDeletedSearchMerger.Results;
import com.radolyn.ayugram.database.entities.DeletedMessageFull;
import com.radolyn.ayugram.utils.AyuHistoryHook;
import com.radolyn.ayugram.utils.AyuLog;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.List;

public final class AyuDeletedSearch {
    public static final int PAGE_SIZE = 50;

    private static final AyuDeletedSearchMerger.Key<MessageObject> KEY = new AyuDeletedSearchMerger.Key<>() {
        @Override
        public int date(MessageObject item) {
            return item.messageOwner.date;
        }

        @Override
        public int id(MessageObject item) {
            return item.getId();
        }

        @Override
        public long dialogId(MessageObject item) {
            return item.getDialogId();
        }
    };

    public static final class Session {
        private final Loader<MessageObject> loader;
        private final Results<MessageObject> results = new Results<>(KEY);
        private volatile boolean cancelled;
        private boolean tailLoading;

        private Session(Loader<MessageObject> loader) {
            this.loader = loader;
        }

        private Batch<MessageObject> take(MessageObject boundary, int minCount) {
            try {
                return loader.take(boundary, minCount);
            } catch (Throwable t) {
                AyuLog.e("AyuDeletedSearch.take", t);
                Batch<MessageObject> batch = new Batch<>();
                batch.exhausted = true;
                return batch;
            }
        }
    }

    private final int currentAccount;
    private Session session;

    public AyuDeletedSearch(int currentAccount) {
        this.currentAccount = currentAccount;
    }

    public void start(String query, long dialogId, long mergeDialogId, long topicId) {
        reset();
        if (TextUtils.isEmpty(query) || AyuConfig.getDisableHook() || !AyuHistoryHook.needHook(dialogId, topicId)) {
            return;
        }
        long merge = mergeDialogId != 0 && mergeDialogId != dialogId && AyuHistoryHook.needHook(mergeDialogId, 0) ? mergeDialogId : 0;
        var fetcher = new DatabaseFetcher(currentAccount, query, new long[]{dialogId, merge}, new long[]{topicId, 0});
        session = new Session(new Loader<>(fetcher, KEY, merge != 0 ? 2 : 1, PAGE_SIZE));
    }

    public void reset() {
        if (session != null) {
            session.cancelled = true;
            session = null;
        }
    }

    public Session getSession() {
        return session;
    }

    public static void afterServerPage(Session session, List<MessageObject> page, Runnable ui) {
        if (session == null || session.cancelled) {
            AndroidUtilities.runOnUIThread(ui);
            return;
        }
        MessageObject oldest = null;
        for (MessageObject m : page) {
            if (oldest == null || AyuDeletedSearchMerger.compare(KEY, m, oldest) < 0) {
                oldest = m;
            }
        }
        final MessageObject boundary = oldest;
        Utilities.searchQueue.postRunnable(() -> {
            final Batch<MessageObject> batch = session.cancelled ? null : session.take(boundary, 0);
            AndroidUtilities.runOnUIThread(() -> {
                if (batch != null && !session.cancelled) {
                    session.results.append(batch);
                }
                ui.run();
            });
        });
    }

    public boolean loadTail(Runnable published) {
        final Session s = session;
        if (s == null || s.tailLoading || !s.results.hasMore()) {
            return false;
        }
        s.tailLoading = true;
        final int missing = Math.max(0, PAGE_SIZE - s.results.unreleased());
        Utilities.searchQueue.postRunnable(() -> {
            final Batch<MessageObject> batch = s.cancelled ? null : s.take(null, missing);
            AndroidUtilities.runOnUIThread(() -> {
                if (s.cancelled) {
                    return;
                }
                s.tailLoading = false;
                if (batch != null) {
                    s.results.append(batch);
                }
                s.results.releaseTail(PAGE_SIZE);
                published.run();
            });
        });
        return true;
    }

    public void merge(ArrayList<MessageObject> results) {
        if (session != null) {
            session.results.merge(results);
        }
    }

    public boolean hasMore() {
        return session != null && session.results.hasMore();
    }

    public int getCount() {
        return session == null ? 0 : session.results.count();
    }

    public void remove(int id) {
        if (session != null) {
            session.results.remove(id);
        }
    }

    private static final class DatabaseFetcher implements AyuDeletedSearchMerger.Fetcher<MessageObject> {
        private final int currentAccount;
        private final String query;
        private final long[] dialogIds;
        private final long[] topicIds;

        DatabaseFetcher(int currentAccount, String query, long[] dialogIds, long[] topicIds) {
            this.currentAccount = currentAccount;
            this.query = query;
            this.dialogIds = dialogIds;
            this.topicIds = topicIds;
        }

        @Override
        public int count(int source) {
            return AyuMessagesController.getInstance(currentAccount).countDeletedSearchMessages(dialogIds[source], topicIds[source], query);
        }

        @Override
        public Page<MessageObject> fetch(int source, int beforeDate, int beforeId, int limit) {
            List<DeletedMessageFull> rows = AyuMessagesController.getInstance(currentAccount)
                    .searchDeletedMessages(dialogIds[source], topicIds[source], query, beforeDate, beforeId, limit);
            if (rows.isEmpty()) {
                return new Page<>(new ArrayList<>(), true, beforeDate, beforeId);
            }

            var fakeMessages = new ArrayList<TLRPC.Message>();
            var usersToLoad = new ArrayList<Long>();
            var chatsToLoad = new ArrayList<Long>();
            var emojiToLoad = new ArrayList<Long>();
            for (var row : rows) {
                if (AyuHistoryHook.isEmpty(row.message)) {
                    continue;
                }
                try {
                    var msg = AyuHistoryHook.map(row, currentAccount);
                    fakeMessages.add(msg);
                    MessagesStorage.addUsersAndChatsFromMessage(msg, usersToLoad, chatsToLoad, emojiToLoad);
                } catch (Throwable t) {
                    AyuLog.e("AyuDeletedSearch.map", t);
                }
            }

            var items = new ArrayList<MessageObject>();
            if (!fakeMessages.isEmpty()) {
                var entities = AyuHistoryHook.getEntities(MessagesStorage.getInstance(currentAccount), usersToLoad, chatsToLoad, emojiToLoad);
                var dicts = entities.getDicts();
                var users = entities.getUsers();
                var chats = entities.getChats();
                AndroidUtilities.runOnUIThread(() -> {
                    var messagesController = MessagesController.getInstance(currentAccount);
                    if (!users.isEmpty()) {
                        messagesController.putUsers(users, true);
                    }
                    if (!chats.isEmpty()) {
                        messagesController.putChats(chats, true);
                    }
                });
                for (var msg : fakeMessages) {
                    try {
                        var obj = new MessageObject(currentAccount, msg, dicts.first, dicts.second, true, true, false);
                        obj.createStrippedThumb();
                        obj.setQuery(query, true);
                        if (obj.hasValidGroupId()) {
                            obj.isPrimaryGroupMessage = true;
                        }
                        items.add(obj);
                    } catch (Throwable t) {
                        AyuLog.e("AyuDeletedSearch.object", t);
                    }
                }
            }

            var last = rows.get(rows.size() - 1).message;
            return new Page<>(items, rows.size() < limit, last.date, last.messageId);
        }
    }
}
