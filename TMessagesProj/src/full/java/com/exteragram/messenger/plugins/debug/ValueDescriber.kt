/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug

import android.util.SparseArray
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.Modifier

object ValueDescriber {
    private const val MAX_STRING = 400
    private const val MAX_ITEMS = 24
    private const val MAX_FIELDS = 64
    private const val MAX_NODES = 1500
    private const val MAX_DEPTH = 4

    private val frameworkPrefixes = arrayOf("java.", "javax.", "android.", "androidx.", "kotlin.", "kotlinx.", "dalvik.")

    private class Budget(var nodes: Int)

    @JvmStatic
    fun describeJson(value: Any?, depth: Int): String {
        return JSONObject().put("v", describe(value, depth)).toString()
    }

    @JvmStatic
    fun describe(value: Any?, depth: Int): Any {
        return describe(value, depth.coerceIn(0, MAX_DEPTH), Budget(MAX_NODES))
    }

    @JvmStatic
    fun resolve(root: Any?, path: List<String>): Any? {
        var current = root
        for (segment in path) {
            val target = current ?: throw NullPointerException("null before '$segment'")
            current = if (segment.endsWith("()")) {
                call(target, segment.dropLast(2))
            } else {
                read(target, segment)
            }
        }
        return current
    }

    private fun describe(value: Any?, depth: Int, budget: Budget): Any {
        if (value == null) {
            return JSONObject.NULL
        }
        if (--budget.nodes < 0) {
            return "…"
        }
        return try {
            when (value) {
                is Boolean -> value
                is Float -> if (value.isNaN() || value.isInfinite()) value.toString() else value
                is Double -> if (value.isNaN() || value.isInfinite()) value.toString() else value
                is Number -> value
                is Char -> value.toString()
                is CharSequence -> clip(value.toString())
                is Class<*> -> "class ${value.name}"
                is Enum<*> -> reference(value).put("name", value.name)
                is Map<*, *> -> describeEntries(
                    value, value.size, value.entries.asSequence().map { it.key to it.value }.iterator(), depth, budget
                )
                is Collection<*> -> describeItems(value, value.size, value.iterator(), depth, budget)
                is SparseArray<*> -> describeEntries(
                    value, value.size(), sparseEntries(value.size(), value::keyAt, value::valueAt), depth, budget
                )
                is android.util.LongSparseArray<*> -> describeEntries(
                    value, value.size(), sparseEntries(value.size(), value::keyAt, value::valueAt), depth, budget
                )
                is androidx.collection.LongSparseArray<*> -> describeEntries(
                    value, value.size(), sparseEntries(value.size(), value::keyAt, value::valueAt), depth, budget
                )
                else -> if (value.javaClass.isArray) {
                    val size = java.lang.reflect.Array.getLength(value)
                    describeItems(value, size, arrayItems(value, size), depth, budget)
                } else {
                    describeObject(value, depth, budget)
                }
            }
        } catch (t: Throwable) {
            reference(value).put("error", t.toString())
        }
    }

    private fun describeObject(value: Any, depth: Int, budget: Budget): JSONObject {
        val result = reference(value)
        val framework = isFramework(value.javaClass)
        if (framework) {
            result.put("str", clip(value.toString()))
        }
        if (depth <= 0) {
            return result
        }
        val fields = JSONObject()
        var count = 0
        var type: Class<*>? = value.javaClass
        while (type != null && type != Any::class.java && count < MAX_FIELDS) {
            for (field in type.declaredFields) {
                if (count >= MAX_FIELDS) {
                    break
                }
                if (Modifier.isStatic(field.modifiers) || field.isSynthetic || fields.has(field.name)) {
                    continue
                }
                val fieldValue = try {
                    field.isAccessible = true
                    field.get(value)
                } catch (_: Throwable) {
                    continue
                }
                fields.put(field.name, describe(fieldValue, depth - 1, budget))
                count++
            }
            type = type.superclass
            if (framework || (type != null && isFramework(type))) {
                break
            }
        }
        return result.put("fields", fields)
    }

    private fun describeEntries(
        value: Any, size: Int, items: Iterator<Pair<Any?, Any?>>, depth: Int, budget: Budget
    ): JSONObject {
        val result = reference(value).put("size", size)
        if (depth < 0) {
            return result
        }
        val entries = JSONObject()
        var count = 0
        while (count++ < MAX_ITEMS && items.hasNext()) {
            val (key, item) = items.next()
            entries.put(clip(key.toString()), describe(item, depth - 1, budget))
        }
        return result.put("entries", entries)
    }

    private fun describeItems(value: Any, size: Int, items: Iterator<Any?>, depth: Int, budget: Budget): JSONObject {
        val result = reference(value).put("size", size)
        if (depth < 0) {
            return result
        }
        val array = JSONArray()
        var count = 0
        while (count++ < MAX_ITEMS && items.hasNext()) {
            array.put(describe(items.next(), depth - 1, budget))
        }
        return result.put("items", array)
    }

    private fun sparseEntries(size: Int, keyAt: (Int) -> Any, valueAt: (Int) -> Any?): Iterator<Pair<Any?, Any?>> {
        return (0 until size).asSequence().map { keyAt(it) to valueAt(it) }.iterator()
    }

    private fun arrayItems(array: Any, size: Int): Iterator<Any?> {
        return (0 until size).asSequence().map { java.lang.reflect.Array.get(array, it) }.iterator()
    }

    private fun reference(value: Any): JSONObject {
        return JSONObject()
            .put("@", value.javaClass.name)
            .put("id", Integer.toHexString(System.identityHashCode(value)))
    }

    private fun clip(text: String): String {
        return if (text.length > MAX_STRING) text.substring(0, MAX_STRING) + "…(${text.length})" else text
    }

    private fun isFramework(type: Class<*>): Boolean {
        val name = type.name
        return frameworkPrefixes.any { name.startsWith(it) }
    }

    private fun read(target: Any, name: String): Any? {
        val static = target is Class<*>
        var type: Class<*>? = if (target is Class<*>) target else target.javaClass
        while (type != null) {
            val field: Field? = try {
                type.getDeclaredField(name)
            } catch (_: NoSuchFieldException) {
                null
            }
            if (field != null) {
                field.isAccessible = true
                return field.get(if (static) null else target)
            }
            type = type.superclass
        }
        if (name == "length" && target.javaClass.isArray) {
            return java.lang.reflect.Array.getLength(target)
        }
        throw NoSuchFieldException("$name in ${target.javaClass.name}")
    }

    private fun call(target: Any, name: String): Any? {
        val static = target is Class<*>
        var type: Class<*>? = if (target is Class<*>) target else target.javaClass
        while (type != null) {
            val method = type.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
            if (method != null) {
                method.isAccessible = true
                return method.invoke(if (static) null else target)
            }
            type = type.superclass
        }
        throw NoSuchMethodException("$name() in ${target.javaClass.name}")
    }
}
