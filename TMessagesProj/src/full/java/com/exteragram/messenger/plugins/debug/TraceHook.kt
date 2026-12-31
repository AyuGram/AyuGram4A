/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug

import android.os.SystemClock
import com.chaquo.python.PyObject
import de.robv.android.xposed.XC_MethodHook
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Member
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class TraceHook(
    val id: String,
    spec: String,
    private val condition: PyObject?,
    private val before: PyObject?,
    private val after: PyObject?,
) : XC_MethodHook(), AutoCloseable {

    private class Capture(val label: String, val root: String, val index: Int, val path: List<String>, val late: Boolean)

    private class Frame(
        val startNanos: Long,
        val event: JSONObject? = null,
        val values: JSONObject? = null,
        val last: Boolean = false,
        val watched: Array<String>? = null,
        val pythonError: String? = null,
    )

    private class MethodStats {
        var count = 0L
        var totalNanos = 0L
        var maxNanos = 0L
        val buckets = LongArray(BUCKET_LIMITS_NANOS.size + 1)

        @Synchronized
        fun add(nanos: Long) {
            count++
            totalNanos += nanos
            if (nanos > maxNanos) {
                maxNanos = nanos
            }
            var bucket = 0
            while (bucket < BUCKET_LIMITS_NANOS.size && nanos >= BUCKET_LIMITS_NANOS[bucket]) {
                bucket++
            }
            buckets[bucket]++
        }

        @Synchronized
        fun toJson(member: Member): JSONObject {
            val histogram = JSONObject()
            for (i in buckets.indices) {
                histogram.put(BUCKET_LABELS[i], buckets[i])
            }
            return JSONObject()
                .put("method", TraceSupport.memberName(member))
                .put("count", count)
                .put("total_ms", totalNanos / 1_000_000.0)
                .put("avg_ms", if (count == 0L) 0.0 else totalNanos / 1_000_000.0 / count)
                .put("max_ms", maxNanos / 1_000_000.0)
                .put("histogram", histogram)
        }
    }

    private val config = JSONObject(spec)
    private val captureArgs = config.optBoolean("args", true)
    private val captureResult = config.optBoolean("result", true)
    private val stackDepth = config.optInt("stack", 0)
    private val depth = config.optInt("depth", 0)
    private val limit = config.optInt("limit", 20).coerceAtLeast(1)
    private val minIntervalMs = config.optLong("interval_ms", 0)
    private val statsOnly = config.optBoolean("stats", false)
    private val captures = strings(config.optJSONArray("capture")).map { parseCapture(it, false) }
    private val watches = strings(config.optJSONArray("watch")).map { parseCapture(it, true) }
    private val deadline = SystemClock.elapsedRealtime() + config.optLong("ttl_ms", 600_000)
    private val hits = AtomicInteger()
    private val skipped = AtomicInteger()
    private val frames = ThreadLocal<ArrayDeque<Frame?>>()
    private val stats = ConcurrentHashMap<Member, MethodStats>()

    @Volatile
    private var lastHitAt = 0L

    @Volatile
    var finishReason: String? = null
        private set

    fun hits(): Int = hits.get().coerceAtMost(limit)

    fun skipped(): Int = skipped.get()

    fun statsJson(): String {
        val rows = stats.entries
            .map { it.value.toJson(it.key) }
            .sortedByDescending { it.getDouble("total_ms") }
            .take(MAX_STATS_ROWS)
        return JSONArray(rows).toString()
    }

    override fun beforeHookedMethod(param: MethodHookParam) {
        val stack = frames.get() ?: ArrayDeque<Frame?>().also(frames::set)
        stack.addLast(enter(param))
    }

    override fun afterHookedMethod(param: MethodHookParam) {
        val frame = frames.get()?.removeLastOrNull() ?: return
        val elapsed = System.nanoTime() - frame.startNanos
        if (statsOnly) {
            stats.getOrPut(param.method) { MethodStats() }.add(elapsed)
            return
        }

        var event = frame.event
        var values = frame.values
        var last = frame.last
        if (frame.watched != null) {
            val changes = changes(frame.watched, snapshot(param))
            if (changes.length() == 0) {
                return
            }
            val hit = hits.incrementAndGet()
            if (hit > limit) {
                return
            }
            last = hit == limit
            values = JSONObject()
            event = describeCall(param, hit, values).put("changes", changes)
            frame.pythonError?.let { event.put("pythonError", it) }
        }
        if (event == null || values == null) {
            return
        }

        try {
            if (after != null) {
                runPython("after") { after.call(param) }?.let { event.put("pythonError", it) }
            }
            event.put("ms", elapsed / 1_000_000.0)
            capture(param, values, true)
            if (values.length() > 0) {
                event.put("values", values)
            }
            if (param.hasThrowable()) {
                event.put("threw", param.throwable.toString())
            } else if (captureResult) {
                event.put("result", ValueDescriber.describe(param.result, depth))
            }
        } catch (t: Throwable) {
            event.put("error", t.toString())
        }
        TraceBuffer.push(event)
        if (last) {
            finishReason = "limit"
        }
    }

    override fun close() {
        if (finishReason == null) {
            finishReason = "removed"
        }
    }

    private fun enter(param: MethodHookParam): Frame? {
        if (finishReason != null) {
            return null
        }
        val now = SystemClock.elapsedRealtime()
        if (now > deadline) {
            finishReason = "ttl"
            return null
        }
        if (statsOnly) {
            return Frame(System.nanoTime())
        }
        if (minIntervalMs > 0 && now - lastHitAt < minIntervalMs) {
            skipped.incrementAndGet()
            return null
        }
        var pythonError: String? = null
        if (condition != null) {
            var passed = false
            pythonError = runPython("condition") { passed = condition.call(param)?.toBoolean() == true }
            if (pythonError == null && !passed) {
                skipped.incrementAndGet()
                return null
            }
        }
        if (watches.isNotEmpty()) {
            val watched = snapshot(param)
            if (before != null) {
                pythonError = runPython("before") { before.call(param) } ?: pythonError
            }
            return Frame(System.nanoTime(), watched = watched, pythonError = pythonError)
        }

        val hit = hits.incrementAndGet()
        if (hit > limit) {
            return null
        }
        lastHitAt = now
        val values = JSONObject()
        val event = describeCall(param, hit, values)
        if (before != null) {
            pythonError = runPython("before") { before.call(param) } ?: pythonError
        }
        pythonError?.let { event.put("pythonError", it) }
        return Frame(System.nanoTime(), event, values, hit == limit)
    }

    private fun describeCall(param: MethodHookParam, hit: Int, values: JSONObject): JSONObject {
        val event = JSONObject()
        try {
            event.put("hook", id)
            event.put("hit", hit)
            event.put("method", TraceSupport.memberName(param.method))
            event.put("thread", Thread.currentThread().name)
            event.put("time", System.currentTimeMillis())
            param.thisObject?.let { event.put("this", ValueDescriber.describe(it, 0)) }
            if (captureArgs) {
                val args = JSONArray()
                param.args?.forEach { args.put(ValueDescriber.describe(it, depth)) }
                event.put("args", args)
            }
            capture(param, values, false)
            if (stackDepth > 0) {
                event.put("stack", TraceSupport.stackTrace(stackDepth))
            }
        } catch (t: Throwable) {
            event.put("error", t.toString())
        }
        return event
    }

    private inline fun runPython(stage: String, block: () -> Unit): String? {
        return try {
            block()
            null
        } catch (t: Throwable) {
            "$stage: ${t.message}"
        }
    }

    private fun read(param: MethodHookParam, capture: Capture): Any {
        return try {
            val root = when (capture.root) {
                "this" -> param.thisObject ?: param.method.declaringClass
                "result" -> param.result
                else -> param.args[capture.index]
            }
            ValueDescriber.describe(ValueDescriber.resolve(root, capture.path), depth)
        } catch (t: Throwable) {
            JSONObject().put("error", t.toString())
        }
    }

    private fun capture(param: MethodHookParam, values: JSONObject, late: Boolean) {
        for (capture in captures) {
            if (capture.late == late) {
                values.put(capture.label, read(param, capture))
            }
        }
    }

    private fun snapshot(param: MethodHookParam): Array<String> {
        return Array(watches.size) { read(param, watches[it]).toString() }
    }

    private fun changes(before: Array<String>, after: Array<String>): JSONObject {
        val result = JSONObject()
        for (i in watches.indices) {
            if (before[i] != after[i]) {
                result.put(
                    watches[i].label,
                    JSONObject().put("from", TraceSupport.parse(before[i])).put("to", TraceSupport.parse(after[i]))
                )
            }
        }
        return result
    }

    private companion object {
        const val MAX_STATS_ROWS = 40
        val BUCKET_LIMITS_NANOS = longArrayOf(100_000, 1_000_000, 4_000_000, 16_000_000, 100_000_000)
        val BUCKET_LABELS = arrayOf("<0.1ms", "<1ms", "<4ms", "<16ms", "<100ms", ">=100ms")

        fun strings(array: JSONArray?): List<String> {
            return if (array == null) emptyList() else List(array.length()) { array.getString(it) }
        }

        fun parseCapture(label: String, watch: Boolean): Capture {
            var text = label.trim()
            var late = false
            if (text.startsWith("after:")) {
                late = true
                text = text.substring(6)
            }
            val segments = text.split('.')
            val head = segments[0]
            val path = segments.drop(1)
            return when {
                head == "this" -> Capture(label, "this", 0, path, late)
                head == "result" && !watch -> Capture(label, "result", 0, path, true)
                head.startsWith("arg") && head.length > 3 && head.substring(3).all(Char::isDigit) ->
                    Capture(label, "arg", head.substring(3).toInt(), path, late)
                else -> throw IllegalArgumentException(
                    if (watch) "watch '$label' must start with this or argN"
                    else "capture '$label' must start with this, argN or result"
                )
            }
        }
    }
}
