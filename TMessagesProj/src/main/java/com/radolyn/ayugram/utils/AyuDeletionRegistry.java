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

import java.util.HashMap;
import java.util.function.LongSupplier;

public final class AyuDeletionRegistry<T> {
    public enum Intent { SAVE, PURGE }
    public record Deletion<T>(AyuMessageKey key, Intent intent, T snapshot, boolean first) { }

    private static final class Entry<T> {
        final Intent intent;
        final boolean channel;
        final long createdAt;
        T snapshot;
        boolean consumed;

        Entry(Intent intent, boolean channel, T snapshot, long createdAt) {
            this.intent = intent;
            this.channel = channel;
            this.snapshot = snapshot;
            this.createdAt = createdAt;
        }
    }

    private final HashMap<AyuMessageKey, Entry<T>> entries = new HashMap<>();
    private final LongSupplier clock;
    private final long retentionMillis;

    public AyuDeletionRegistry(LongSupplier clock, long retentionMillis) {
        this.clock = clock;
        this.retentionMillis = retentionMillis;
    }

    public synchronized void register(AyuMessageKey key, boolean channel, Intent intent, T snapshot) {
        cleanup();
        entries.put(key, new Entry<>(intent, channel, snapshot, clock.getAsLong()));
    }

    public synchronized Deletion<T> takeLocal(AyuMessageKey key) {
        cleanup();
        var entry = entries.get(key);
        if (entry == null && key.dialogId() == 0) {
            AyuMessageKey match = null;
            for (var item : entries.entrySet()) {
                var candidate = item.getKey();
                if (candidate.accountId() == key.accountId() && candidate.messageId() == key.messageId() && !item.getValue().channel) {
                    if (match != null) {
                        return null;
                    }
                    match = candidate;
                    entry = item.getValue();
                }
            }
            if (match != null) {
                key = match;
            }
        }
        if (entry == null) {
            return null;
        }
        var result = new Deletion<>(key, entry.intent, entry.snapshot, !entry.consumed);
        entry.snapshot = null;
        entry.consumed = true;
        return result;
    }

    public synchronized Deletion<T> takeLocalOrRegister(AyuMessageKey key, boolean channel, T snapshot) {
        cleanup();
        entries.putIfAbsent(key, new Entry<>(Intent.SAVE, channel, snapshot, clock.getAsLong()));
        return takeLocal(key);
    }

    public synchronized boolean suppressServer(int accountId, long dialogId, int messageId) {
        cleanup();
        if (dialogId != 0) {
            return entries.containsKey(new AyuMessageKey(accountId, dialogId, messageId));
        }
        for (var item : entries.entrySet()) {
            var key = item.getKey();
            if (key.accountId() == accountId && key.messageId() == messageId && !item.getValue().channel) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean isPurge(AyuMessageKey key) {
        cleanup();
        var entry = entries.get(key);
        return entry != null && entry.intent == Intent.PURGE;
    }

    public synchronized void remove(AyuMessageKey key) {
        entries.remove(key);
    }

    public synchronized void cleanup() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now - entry.createdAt >= retentionMillis);
    }
}
