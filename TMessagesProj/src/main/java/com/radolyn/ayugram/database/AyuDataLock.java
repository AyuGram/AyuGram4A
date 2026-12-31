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

package com.radolyn.ayugram.database;

import java.util.concurrent.Callable;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

public final class AyuDataLock {
    public static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock(true);

    private AyuDataLock() {
    }

    public static <T> T supplyWriteLocked(Supplier<T> action) {
        LOCK.writeLock().lock();
        try {
            return action.get();
        } finally {
            LOCK.writeLock().unlock();
        }
    }

    public static <T> T callWriteLocked(Callable<T> action) throws Exception {
        LOCK.writeLock().lock();
        try {
            return action.call();
        } finally {
            LOCK.writeLock().unlock();
        }
    }
}
