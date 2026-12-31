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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class AyuDeletedSearchMerger {

    private AyuDeletedSearchMerger() {
    }

    public interface Key<T> {
        int date(T item);

        int id(T item);

        long dialogId(T item);
    }

    public static final class Page<T> {
        public final List<T> items;
        public final boolean end;
        public final int lastDate;
        public final int lastId;

        public Page(List<T> items, boolean end, int lastDate, int lastId) {
            this.items = items;
            this.end = end;
            this.lastDate = lastDate;
            this.lastId = lastId;
        }
    }

    public interface Fetcher<T> {
        Page<T> fetch(int source, int beforeDate, int beforeId, int limit);

        int count(int source);
    }

    public static <T> int compare(Key<T> key, T a, T b) {
        int result = Integer.compare(key.date(a), key.date(b));
        if (result == 0) {
            result = Integer.compare(key.id(a), key.id(b));
        }
        if (result == 0) {
            result = Long.compare(key.dialogId(a), key.dialogId(b));
        }
        return result;
    }

    private static final class Identity {
        final long dialogId;
        final int id;

        Identity(long dialogId, int id) {
            this.dialogId = dialogId;
            this.id = id;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Identity && ((Identity) o).dialogId == dialogId && ((Identity) o).id == id;
        }

        @Override
        public int hashCode() {
            return Long.hashCode(dialogId) * 31 + id;
        }
    }

    public static final class Batch<T> {
        public final ArrayList<T> items = new ArrayList<>();
        public boolean exhausted;
        public int total = -1;
    }

    public static final class Loader<T> {
        private final Fetcher<T> fetcher;
        private final Key<T> key;
        private final int pageSize;
        private final int[] beforeDate;
        private final int[] beforeId;
        private final boolean[] end;
        private final ArrayList<ArrayList<T>> buffers = new ArrayList<>();
        private final HashSet<Identity> seen = new HashSet<>();
        private boolean counted;

        public Loader(Fetcher<T> fetcher, Key<T> key, int sources, int pageSize) {
            this.fetcher = fetcher;
            this.key = key;
            this.pageSize = pageSize;
            beforeDate = new int[sources];
            beforeId = new int[sources];
            end = new boolean[sources];
            for (int i = 0; i < sources; i++) {
                beforeDate[i] = Integer.MAX_VALUE;
                beforeId[i] = Integer.MAX_VALUE;
                buffers.add(new ArrayList<>());
            }
        }

        public Batch<T> take(T boundary, int minCount) {
            Batch<T> batch = new Batch<>();
            if (!counted) {
                counted = true;
                int total = 0;
                for (int i = 0; i < buffers.size(); i++) {
                    total += fetcher.count(i);
                }
                batch.total = total;
            }
            while (true) {
                int best = -1;
                for (int i = 0; i < buffers.size(); i++) {
                    ArrayList<T> buffer = buffers.get(i);
                    while (buffer.isEmpty() && !end[i]) {
                        fill(i);
                    }
                    if (!buffer.isEmpty() && (best < 0 || compare(key, buffer.get(0), buffers.get(best).get(0)) > 0)) {
                        best = i;
                    }
                }
                if (best < 0) {
                    break;
                }
                T head = buffers.get(best).get(0);
                if ((boundary == null || compare(key, head, boundary) <= 0) && batch.items.size() >= minCount) {
                    break;
                }
                buffers.get(best).remove(0);
                batch.items.add(head);
            }
            batch.exhausted = isExhausted();
            return batch;
        }

        public boolean isExhausted() {
            for (int i = 0; i < buffers.size(); i++) {
                if (!end[i] || !buffers.get(i).isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        private void fill(int source) {
            Page<T> page = fetcher.fetch(source, beforeDate[source], beforeId[source], pageSize);
            if (page == null) {
                end[source] = true;
                return;
            }
            boolean moved = page.lastDate < beforeDate[source] || page.lastDate == beforeDate[source] && page.lastId < beforeId[source];
            beforeDate[source] = page.lastDate;
            beforeId[source] = page.lastId;
            end[source] = page.end || !moved;
            ArrayList<T> buffer = buffers.get(source);
            for (T item : page.items) {
                if (seen.add(new Identity(key.dialogId(item), key.id(item)))) {
                    buffer.add(item);
                }
            }
        }
    }

    public static final class Results<T> {
        private final Key<T> key;
        private final ArrayList<T> items = new ArrayList<>();
        private final HashSet<Identity> released = new HashSet<>();
        private final HashSet<Identity> shown = new HashSet<>();
        private ArrayList<T> merged = new ArrayList<>();
        private boolean exhausted;
        private int total;
        private int duplicates;

        public Results(Key<T> key) {
            this.key = key;
        }

        private Identity identity(T item) {
            return new Identity(key.dialogId(item), key.id(item));
        }

        public void append(Batch<T> batch) {
            items.addAll(batch.items);
            if (batch.total >= 0) {
                total = batch.total;
            }
            exhausted = batch.exhausted;
        }

        public void merge(List<T> list) {
            HashMap<Identity, T> current = new HashMap<>();
            for (T s : list) {
                current.put(identity(s), s);
            }
            HashMap<Identity, T> deleted = new HashMap<>();
            for (T d : items) {
                deleted.put(identity(d), d);
            }
            duplicates = 0;
            for (Identity id : deleted.keySet()) {
                if (current.containsKey(id)) {
                    duplicates++;
                }
            }

            ArrayList<T> out = new ArrayList<>();
            HashSet<Identity> present = new HashSet<>();
            for (T m : merged) {
                Identity id = identity(m);
                T item = shown.contains(id) ? deleted.get(id) : current.get(id);
                if (item != null && present.add(id)) {
                    out.add(item);
                }
            }
            int next = 0;
            for (T s : list) {
                Identity id = identity(s);
                if (present.contains(id)) {
                    continue;
                }
                for (; next < items.size() && compare(key, items.get(next), s) > 0; next++) {
                    show(out, present, items.get(next));
                }
                present.add(id);
                out.add(s);
            }
            for (T d : items) {
                if (released.contains(identity(d))) {
                    show(out, present, d);
                }
            }
            merged = new ArrayList<>(out);
            list.clear();
            list.addAll(out);
        }

        private void show(List<T> out, Set<Identity> present, T item) {
            Identity id = identity(item);
            if (present.add(id)) {
                shown.add(id);
                out.add(item);
            }
        }

        public int unreleased() {
            int count = 0;
            for (T d : items) {
                Identity id = identity(d);
                if (!shown.contains(id) && !released.contains(id)) {
                    count++;
                }
            }
            return count;
        }

        public void releaseTail(int count) {
            for (int i = 0; i < items.size() && count > 0; i++) {
                Identity id = identity(items.get(i));
                if (!shown.contains(id) && released.add(id)) {
                    count--;
                }
            }
        }

        public boolean hasMore() {
            return !exhausted || unreleased() > 0;
        }

        public int count() {
            int loaded = items.size() - duplicates;
            return exhausted ? loaded : Math.max(total - duplicates, loaded);
        }

        public void remove(int id) {
            for (int i = items.size() - 1; i >= 0; i--) {
                if (key.id(items.get(i)) == id) {
                    items.remove(i);
                    total = Math.max(0, total - 1);
                }
            }
        }

        public List<T> items() {
            return items;
        }
    }
}
