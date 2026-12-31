/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug

import org.json.JSONArray
import org.json.JSONTokener
import java.lang.reflect.Constructor
import java.lang.reflect.Member

internal object TraceSupport {
    private const val HOOKER_PREFIX = "LSPHooker_"
    private const val HOOK_FRAMES = 48
    private val internalPrefixes = arrayOf(
        "com.exteragram.messenger.plugins.debug.",
        "com.exteragram.hook.",
        "de.robv.android.xposed.",
    )

    fun memberName(member: Member): String {
        val name = if (member is Constructor<*>) "<init>" else member.name
        return "${member.declaringClass.name}.$name"
    }

    fun parse(json: String): Any {
        return try {
            JSONTokener(json).nextValue()
        } catch (_: Throwable) {
            json
        }
    }

    fun stackTrace(depth: Int): JSONArray {
        val result = JSONArray()
        val trace = Throwable().stackTrace
        var start = 0
        for (i in 0 until minOf(trace.size, HOOK_FRAMES)) {
            if (trace[i].className.startsWith(HOOKER_PREFIX)) {
                start = i + 1
                break
            }
        }
        var index = start
        while (index < trace.size && result.length() < depth) {
            val frame = trace[index]
            val reflective = frame.className == "java.lang.reflect.Method" &&
                index + 1 < trace.size && isInternal(trace[index + 1].className)
            if (!reflective && !isInternal(frame.className)) {
                result.put(frame.toString())
            }
            index++
        }
        return result
    }

    private fun isInternal(name: String): Boolean {
        return name.length <= 3 || name.startsWith(HOOKER_PREFIX) || internalPrefixes.any { name.startsWith(it) }
    }
}
