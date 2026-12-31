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
import com.exteragram.hook.Chain
import com.exteragram.hook.ExperimentalPartialHooks
import com.exteragram.hook.HookTarget
import com.exteragram.hook.Interceptor
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalPartialHooks::class)
class TraceSite(val id: String, spec: String) : Interceptor, AutoCloseable {
    private val config = JSONObject(spec)
    private val kind = config.optString("kind")
    private val stackDepth = config.optInt("stack", 0)
    private val depth = config.optInt("depth", 0)
    private val limit = config.optInt("limit", 20).coerceAtLeast(1)
    private val changedOnly = config.optBoolean("changed_only", false)
    private val deadline = SystemClock.elapsedRealtime() + config.optLong("ttl_ms", 600_000)
    private val hits = AtomicInteger()
    private val skipped = AtomicInteger()

    @Volatile
    var finishReason: String? = null
        private set

    fun hits(): Int = hits.get().coerceAtMost(limit)

    fun skipped(): Int = skipped.get()

    fun statsJson(): String = "[]"

    override fun intercept(chain: Chain): Any? {
        if (finishReason != null) {
            return chain.proceed()
        }
        if (SystemClock.elapsedRealtime() > deadline) {
            finishReason = "ttl"
            return chain.proceed()
        }

        val event = JSONObject()
        var record = true
        var last = false
        var counted = false
        try {
            val target = chain.target
            val args = chain.args
            var previous: Any? = null
            var readError: Throwable? = null
            if (kind == "write" && target is HookTarget.FieldAccess) {
                val field = target.field
                field.isAccessible = true
                try {
                    previous = field.get(if (Modifier.isStatic(field.modifiers)) null else chain.thisObject)
                } catch (t: Throwable) {
                    readError = t
                }
                if (readError == null && changedOnly && same(previous, args.firstOrNull())) {
                    skipped.incrementAndGet()
                    record = false
                }
            }
            if (record) {
                val hit = hits.incrementAndGet()
                if (hit > limit) {
                    record = false
                } else {
                    counted = true
                    last = hit == limit
                    event.put("hook", id)
                    event.put("hit", hit)
                    event.put("site", kind)
                    when (target) {
                        is HookTarget.FieldAccess -> {
                            event.put("member", "${target.field.declaringClass.name}.${target.field.name}")
                            event.put("in", TraceSupport.memberName(target.inMethod))
                        }
                        is HookTarget.CallSite -> {
                            event.put("member", TraceSupport.memberName(target.callee))
                            event.put("in", TraceSupport.memberName(target.inMethod))
                        }
                        is HookTarget.Instruction -> event.put("in", TraceSupport.memberName(target.inMethod))
                        else -> event.put("in", TraceSupport.memberName(target.member))
                    }
                    event.put("thread", Thread.currentThread().name)
                    event.put("time", System.currentTimeMillis())
                    chain.caller?.let { event.put("caller", ValueDescriber.describe(it, 0)) }
                    chain.thisObject?.let { event.put("this", ValueDescriber.describe(it, 0)) }
                    if (kind == "write") {
                        if (readError == null) {
                            event.put("from", ValueDescriber.describe(previous, depth))
                        } else {
                            event.put("error", readError.toString())
                        }
                        event.put("to", ValueDescriber.describe(args.firstOrNull(), depth))
                    } else if (kind == "call") {
                        val described = JSONArray()
                        args.forEach { described.put(ValueDescriber.describe(it, depth)) }
                        event.put("args", described)
                    }
                    if (stackDepth > 0) {
                        event.put("stack", TraceSupport.stackTrace(stackDepth))
                    }
                }
            }
        } catch (t: Throwable) {
            if (!counted) {
                val hit = hits.incrementAndGet()
                if (hit > limit) {
                    record = false
                } else {
                    last = hit == limit
                    event.put("hook", id)
                    event.put("hit", hit)
                    event.put("site", kind)
                    event.put("thread", Thread.currentThread().name)
                    event.put("time", System.currentTimeMillis())
                }
            }
            if (record) {
                event.put("error", t.toString())
            }
        }
        if (!record) {
            return chain.proceed()
        }

        val start = System.nanoTime()
        try {
            val result = chain.proceed()
            if (kind != "write") {
                try {
                    event.put("result", ValueDescriber.describe(result, depth))
                } catch (t: Throwable) {
                    event.put("error", t.toString())
                }
            }
            return result
        } catch (t: Throwable) {
            event.put("threw", t.toString())
            throw t
        } finally {
            event.put("ms", (System.nanoTime() - start) / 1_000_000.0)
            TraceBuffer.push(event)
            if (last) {
                finishReason = "limit"
            }
        }
    }

    private fun same(a: Any?, b: Any?): Boolean {
        return a === b || ((a is Number || a is Boolean || a is Char || a is String) && a == b)
    }

    override fun close() {
        if (finishReason == null) {
            finishReason = "removed"
        }
    }
}
