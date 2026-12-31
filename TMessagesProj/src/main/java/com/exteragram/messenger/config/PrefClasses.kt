/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.config

import com.exteragram.messenger.backup.PreferencesUtils.BackupItem
import com.exteragram.messenger.editor as exteraEditor
import com.exteragram.messenger.preferences as exteraPreferences
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KProperty

val allDelegates: MutableList<BasePref<*>> = CopyOnWriteArrayList()
val registeredKeys: MutableList<BackupItem> = CopyOnWriteArrayList()

fun registerBackupKey(item: BackupItem) {
    registeredKeys.add(item)
}

private fun requireDisabledBackup(backup: Boolean, type: String): Boolean {
    require(!backup) { "$type with backup=true requires a range or validator" }
    return false
}

private val UNSET = Any()

abstract class BasePref<T>(
    val defaultValue: T,
    val backupKey: String? = null,
    val backup: Boolean = true
) {
    @Volatile
    private var cached: Any? = UNSET
    lateinit var key: String

    protected abstract fun createBackupItem(): BackupItem?

    operator fun provideDelegate(thisRef: Any?, property: KProperty<*>): BasePref<T> {
        key = backupKey ?: property.name
        if (backup) {
            createBackupItem()?.let { registeredKeys.add(it) }
        }
        allDelegates.add(this)
        return this
    }

    @Suppress("UNCHECKED_CAST")
    operator fun getValue(thisRef: Any?, property: KProperty<*>): T {
        val value = cached
        if (value !== UNSET) return value as T
        synchronized(this) {
            val current = cached
            if (current !== UNSET) return current as T
            val fetched = fetch(key, defaultValue)
            cached = fetched
            return fetched
        }
    }

    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        synchronized(this) {
            val current = cached
            if (current !== UNSET && current == value) return
            cached = value
            save(key, value)
        }
    }

    fun invalidate() {
        synchronized(this) {
            cached = UNSET
        }
    }

    abstract fun fetch(key: String, default: T): T
    abstract fun save(key: String, value: T)
}

class BooleanPref(
    def: Boolean,
    backupKey: String? = null,
    backup: Boolean = true
) : BasePref<Boolean>(def, backupKey, backup) {
    override fun createBackupItem() = BackupItem.ofBoolean(key)
    override fun fetch(key: String, default: Boolean) = exteraPreferences.getBoolean(key, default)
    override fun save(key: String, value: Boolean) = exteraEditor.putBoolean(key, value).apply()
}

class IntegerPref private constructor(
    def: Int,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((Int) -> Boolean)?
) : BasePref<Int>(def, backupKey, backup) {
    constructor(def: Int, range: IntRange, backupKey: String? = null) : this(def, backupKey, true, { it in range })
    constructor(def: Int, backupKey: String? = null, validator: (Int) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: Int, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "IntegerPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofInt(key) { check(it) } }
    override fun fetch(key: String, default: Int) = exteraPreferences.getInt(key, default)
    override fun save(key: String, value: Int) = exteraEditor.putInt(key, value).apply()
}

class SanitizedIntegerPref private constructor(
    def: Int,
    backupKey: String? = null,
    backup: Boolean,
    private val sanitize: (Int) -> Int,
    private val validator: ((Int) -> Boolean)?
) : BasePref<Int>(def, backupKey, backup) {
    constructor(
        def: Int,
        range: IntRange,
        backupKey: String? = null,
        sanitize: (Int) -> Int
    ) : this(def, backupKey, true, sanitize, { it in range })

    constructor(
        def: Int,
        backupKey: String? = null,
        sanitize: (Int) -> Int,
        validator: (Int) -> Boolean
    ) : this(def, backupKey, true, sanitize, validator)

    constructor(
        def: Int,
        backupKey: String? = null,
        backup: Boolean,
        sanitize: (Int) -> Int
    ) : this(def, backupKey, requireDisabledBackup(backup, "SanitizedIntegerPref"), sanitize, null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofInt(key) { check(it) } }
    override fun fetch(key: String, default: Int) = sanitize(exteraPreferences.getInt(key, default))
    override fun save(key: String, value: Int) = exteraEditor.putInt(key, sanitize(value)).apply()
}

class FloatPref private constructor(
    def: Float,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((Float) -> Boolean)?
) : BasePref<Float>(def, backupKey, backup) {
    constructor(def: Float, range: ClosedFloatingPointRange<Float>, backupKey: String? = null) : this(def, backupKey, true, { it.isFinite() && it in range })
    constructor(def: Float, backupKey: String? = null, validator: (Float) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: Float, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "FloatPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofFloat(key) { check(it) } }
    override fun fetch(key: String, default: Float): Float = try {
        exteraPreferences.getFloat(key, default)
    } catch (_: ClassCastException) {
        try { exteraPreferences.getInt(key, default.toInt()).toFloat() } catch (_: Exception) { default }
    }
    override fun save(key: String, value: Float) = exteraEditor.putFloat(key, value).apply()
}

class LongPref private constructor(
    def: Long,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((Long) -> Boolean)?
) : BasePref<Long>(def, backupKey, backup) {
    constructor(def: Long, range: LongRange, backupKey: String? = null) : this(def, backupKey, true, { it in range })
    constructor(def: Long, backupKey: String? = null, validator: (Long) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: Long, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "LongPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofLong(key) { check(it) } }
    override fun fetch(key: String, default: Long) = exteraPreferences.getLong(key, default)
    override fun save(key: String, value: Long) = exteraEditor.putLong(key, value).apply()
}

class StringPref private constructor(
    def: String,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((String) -> Boolean)?
) : BasePref<String>(def, backupKey, backup) {
    constructor(def: String, regex: Regex, backupKey: String? = null) : this(def, backupKey, true, { regex.matches(it) })
    constructor(def: String, backupKey: String? = null, validator: (String) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: String, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "StringPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofString(key) { check(it) } }
    override fun fetch(key: String, default: String) = exteraPreferences.getString(key, default) ?: default
    override fun save(key: String, value: String) = exteraEditor.putString(key, value).apply()
}

class NullableStringPref private constructor(
    def: String?,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((String) -> Boolean)?
) : BasePref<String?>(def, backupKey, backup) {
    constructor(def: String?, regex: Regex, backupKey: String? = null) : this(def, backupKey, true, { regex.matches(it) })
    constructor(def: String?, backupKey: String? = null, validator: (String) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: String?, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "NullableStringPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofString(key) { check(it) } }
    override fun fetch(key: String, default: String?) = exteraPreferences.getString(key, default)
    override fun save(key: String, value: String?) = exteraEditor.putString(key, value).apply()
}

class StringSetPref private constructor(
    def: Set<String>,
    backupKey: String? = null,
    backup: Boolean,
    private val validator: ((Set<String>) -> Boolean)?
) : BasePref<Set<String>>(def, backupKey, backup) {
    constructor(def: Set<String>, backupKey: String? = null, validator: (Set<String>) -> Boolean) : this(def, backupKey, true, validator)
    constructor(def: Set<String>, backupKey: String? = null, backup: Boolean) : this(def, backupKey, requireDisabledBackup(backup, "StringSetPref"), null)

    override fun createBackupItem() = validator?.let { check -> BackupItem.ofStringSet(key) { check(it) } }
    override fun fetch(key: String, default: Set<String>) = exteraPreferences.getStringSet(key, default) ?: default
    override fun save(key: String, value: Set<String>) = exteraEditor.putStringSet(key, value).apply()
}

interface PrefEnum {
    val prefId: Int
}

class EnumPref<E>(
    def: E,
    backupKey: String? = null,
    backup: Boolean = true
) : BasePref<E>(def, backupKey, backup) where E : Enum<E>, E : PrefEnum {
    override fun createBackupItem(): BackupItem {
        val constants = defaultValue.declaringJavaClass.enumConstants
        return BackupItem.ofInt(key) { id -> constants != null && constants.any { it.prefId == id } }
    }

    override fun fetch(key: String, default: E): E {
        val id = exteraPreferences.getInt(key, default.prefId)
        return try {
            default.declaringJavaClass.enumConstants?.firstOrNull { it.prefId == id } ?: default
        } catch (_: Exception) {
            default
        }
    }

    override fun save(key: String, value: E) = exteraEditor.putInt(key, value.prefId).apply()
}
