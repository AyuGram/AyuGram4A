/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug

import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

object TraceBuffer {
    private const val CAPACITY = 2000
    private const val MAX_WAIT_MS = 60_000L

    private class Entry(val sequence: Long, val json: String)

    private val lock = ReentrantLock()
    private val added = lock.newCondition()
    private val entries = ArrayDeque<Entry>()
    private var sequence = 0L

    fun push(event: JSONObject) {
        lock.withLock {
            val next = ++sequence
            entries.addLast(Entry(next, event.put("seq", next).toString()))
            if (entries.size > CAPACITY) {
                entries.removeFirst()
            }
            added.signalAll()
        }
    }

    @JvmStatic
    fun sequence(): Long = lock.withLock { sequence }

    @JvmStatic
    fun clear() {
        lock.withLock { entries.clear() }
    }

    @JvmStatic
    fun poll(since: Long, waitMs: Long, limit: Int): String {
        lock.withLock {
            var remaining = TimeUnit.MILLISECONDS.toNanos(waitMs.coerceIn(0, MAX_WAIT_MS))
            while (true) {
                val matched = entries.filter { it.sequence > since }
                if (matched.isNotEmpty() || remaining <= 0) {
                    val page = matched.take(limit.coerceAtLeast(1))
                    val next = if (page.size < matched.size) page.last().sequence else sequence
                    val oldest = entries.firstOrNull()?.sequence ?: (sequence + 1)
                    val dropped = (oldest - since - 1).coerceAtLeast(0)
                    return page.joinToString(
                        separator = ",",
                        prefix = "{\"events\":[",
                        postfix = "],\"next\":$next,\"dropped\":$dropped,\"more\":${page.size < matched.size}}"
                    ) { it.json }
                }
                remaining = added.awaitNanos(remaining)
            }
        }
    }
}
