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
import android.util.Pair;

import androidx.collection.LongSparseArray;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public class AyuLocalDatabaseUtils {
    public static Pair<Integer, Integer> getMinAndMaxForDialog(int accountNum, long dialogId, long topicId) {
        var messagesStorage = MessagesStorage.getInstance(accountNum);
        return runOnStorageQueue(messagesStorage, () -> {
            if (topicId != 0) {
                return getMinAndMaxForTopicInternal(messagesStorage, dialogId, topicId);
            }
            return getMinAndMaxForDialogInternal(messagesStorage, dialogId);
        });
    }

    public static Pair<Integer, Integer> getMinAndMaxForDialog(int accountNum, long dialogId) {
        var messagesStorage = MessagesStorage.getInstance(accountNum);
        return runOnStorageQueue(messagesStorage, () -> getMinAndMaxForDialogInternal(messagesStorage, dialogId));
    }

    private static Pair<Integer, Integer> runOnStorageQueue(MessagesStorage messagesStorage, StorageQuery<Pair<Integer, Integer>> query) {
        if (Thread.currentThread() == messagesStorage.getStorageQueue()) {
            return query.run();
        }

        var result = new AtomicReference<Pair<Integer, Integer>>(new Pair<>(0, 0));
        var latch = new CountDownLatch(1);
        messagesStorage.getStorageQueue().postRunnable(() -> {
            try {
                result.set(query.run());
            } finally {
                latch.countDown();
            }
        });

        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        return result.get();
    }

    private interface StorageQuery<T> {
        T run();
    }

    private static Pair<Integer, Integer> getMinAndMaxForDialogInternal(MessagesStorage messagesStorage, long dialogId) {
        var database = messagesStorage.getDatabase();

        SQLiteCursor cursor = null;
        try {
            cursor = database.queryFinalized(String.format(Locale.US, "SELECT (SELECT MIN(mid) FROM messages_v2 WHERE uid = %d), (SELECT MAX(mid) FROM messages_v2 WHERE uid = %d)", dialogId, dialogId));
            if (cursor.next()) {
                return new Pair<>(cursor.intValue(0), cursor.intValue(1));
            }
        } catch (Exception e) {
            messagesStorage.checkSQLException(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return new Pair<>(0, 0);
    }

    private static Pair<Integer, Integer> getMinAndMaxForTopicInternal(MessagesStorage messagesStorage, long dialogId, long topicId) {
        var database = messagesStorage.getDatabase();

        SQLiteCursor cursor = null;
        try {
            cursor = database.queryFinalized(String.format(Locale.US, "SELECT (SELECT MIN(mid) FROM messages_topics WHERE uid = %d AND topic_id = %d), (SELECT MAX(mid) FROM messages_topics WHERE uid = %d AND topic_id = %d)", dialogId, topicId, dialogId, topicId));
            if (cursor.next()) {
                return new Pair<>(cursor.intValue(0), cursor.intValue(1));
            }
        } catch (Exception e) {
            messagesStorage.checkSQLException(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return new Pair<>(0, 0);
    }

    public static LongSparseArray<ArrayList<Integer>> getMessageIdsByRandomIdsInternal(int accountNum, ArrayList<Long> randoms) {
        if (randoms.isEmpty()) {
            return new LongSparseArray<>();
        }

        var messagesStorage = MessagesStorage.getInstance(accountNum);
        if (Thread.currentThread() != messagesStorage.getStorageQueue()) {
            throw new IllegalStateException("Random message ids must be read on storageQueue");
        }
        var database = messagesStorage.getDatabase();

        SQLiteCursor cursor = null;
        try {
            String ids = TextUtils.join(",", randoms);
            cursor = database.queryFinalized(String.format(Locale.US, "SELECT mid, uid FROM randoms_v2 WHERE random_id IN(%s)", ids));
            LongSparseArray<ArrayList<Integer>> dialogs = new LongSparseArray<>();
            while (cursor.next()) {
                long dialogId = cursor.longValue(1);
                ArrayList<Integer> mids = dialogs.get(dialogId);
                if (mids == null) {
                    mids = new ArrayList<>();
                    dialogs.put(dialogId, mids);
                }
                mids.add(cursor.intValue(0));
            }

            return dialogs;
        } catch (Exception e) {
            messagesStorage.checkSQLException(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return new LongSparseArray<>();
    }

    public interface MessageIterator<T> extends Iterator<T>, Closeable {
        @Override
        void close();
    }

    public static MessageIterator<TLRPC.Message> iterateThroughMessages(int accountNum, long dialogId, int maxId) {
        return iterateThroughMessages(accountNum, "SELECT data FROM messages_v2 WHERE uid = " + dialogId + " AND mid <= " + maxId);
    }

    public static MessageIterator<TLRPC.Message> iterateThroughMessages(int accountNum, String sqlQuery) {
        if (Thread.currentThread() != MessagesStorage.getInstance(accountNum).getStorageQueue()) {
            throw new IllegalStateException("Message iterators belong to storageQueue");
        }
        return new MessageIterator<TLRPC.Message>() {
            private SQLiteCursor cursor = null;
            private TLRPC.Message nextMessage = null;

            {
                try {
                    var database = MessagesStorage.getInstance(accountNum).getDatabase();
                    cursor = database.queryFinalized(sqlQuery);
                    advanceCursor();
                } catch (Exception e) {
                    handleException(e);
                }
            }

            private void advanceCursor() {
                try {
                    while (cursor != null && cursor.next()) {
                        NativeByteBuffer data = cursor.byteBufferValue(0);
                        if (data != null) {
                            TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                            if (message != null) {
                                message.readAttachPath(data, UserConfig.getInstance(accountNum).clientUserId);
                            }
                            data.reuse();
                            if (message != null) {
                                nextMessage = message;
                                return;
                            }
                        }
                    }
                    disposeCursor();
                } catch (Exception e) {
                    handleException(e);
                }
            }

            private void disposeCursor() {
                if (cursor != null) {
                    cursor.dispose();
                    cursor = null;
                }
            }

            private void handleException(Exception e) {
                var messagesStorage = MessagesStorage.getInstance(accountNum);
                messagesStorage.checkSQLException(e);
                disposeCursor();
            }

            @Override
            public void close() {
                disposeCursor();
            }

            @Override
            public boolean hasNext() {
                return nextMessage != null;
            }

            @Override
            public TLRPC.Message next() {
                TLRPC.Message currentMessage = nextMessage;
                nextMessage = null;
                advanceCursor();
                return currentMessage;
            }
        };
    }

    public static MessageIterator<Integer> iterateThroughMessageIds(int accountNum, String sqlQuery) {
        if (Thread.currentThread() != MessagesStorage.getInstance(accountNum).getStorageQueue()) {
            throw new IllegalStateException("Message iterators belong to storageQueue");
        }
        return new MessageIterator<Integer>() {
            private SQLiteCursor cursor = null;
            private Integer nextMessageId = null;

            {
                try {
                    var database = MessagesStorage.getInstance(accountNum).getDatabase();
                    cursor = database.queryFinalized(sqlQuery);
                    advanceCursor();
                } catch (Exception e) {
                    handleException(e);
                }
            }

            private void advanceCursor() {
                try {
                    while (cursor != null && cursor.next()) {
                        nextMessageId = cursor.intValue(0);
                        return;
                    }
                    disposeCursor();
                } catch (Exception e) {
                    handleException(e);
                }
            }

            private void disposeCursor() {
                if (cursor != null) {
                    cursor.dispose();
                    cursor = null;
                }
            }

            private void handleException(Exception e) {
                var messagesStorage = MessagesStorage.getInstance(accountNum);
                messagesStorage.checkSQLException(e);
                disposeCursor();
            }

            @Override
            public void close() {
                disposeCursor();
            }

            @Override
            public boolean hasNext() {
                return nextMessageId != null;
            }

            @Override
            public Integer next() {
                Integer currentMessageId = nextMessageId;
                nextMessageId = null;
                advanceCursor();
                return currentMessageId;
            }
        };
    }
}
