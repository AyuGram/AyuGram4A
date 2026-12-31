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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.concurrent.Executor;

public final class AyuPerMessageExecutor {
    private final Executor executor;
    private final HashMap<AyuMessageKey, ArrayDeque<Runnable>> queues = new HashMap<>();

    public AyuPerMessageExecutor(Executor executor) {
        this.executor = executor;
    }

    public synchronized void execute(AyuMessageKey key, Runnable task) {
        var queue = queues.get(key);
        if (queue != null) {
            queue.add(task);
            return;
        }
        queue = new ArrayDeque<>();
        queue.add(task);
        queues.put(key, queue);
        try {
            executor.execute(() -> drain(key));
        } catch (RuntimeException e) {
            queues.remove(key);
            throw e;
        }
    }

    private void drain(AyuMessageKey key) {
        while (true) {
            Runnable task;
            synchronized (this) {
                var queue = queues.get(key);
                task = queue.poll();
                if (task == null) {
                    queues.remove(key);
                    return;
                }
            }
            try {
                task.run();
            } catch (Throwable e) {
                Thread.currentThread().getUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), e);
            }
        }
    }
}
