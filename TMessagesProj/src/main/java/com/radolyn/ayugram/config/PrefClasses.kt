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

package com.radolyn.ayugram.config

import com.exteragram.messenger.backup.PreferencesUtils.BackupItem
import kotlin.reflect.KProperty
import com.radolyn.ayugram.editor as ayuEditor
import com.radolyn.ayugram.preferences as ayuPreferences

val allDelegates = mutableListOf<BasePref<*>>()
val registeredKeys = mutableListOf<BackupItem>()

abstract class BasePref<T>(
    val defaultValue: T,
    val backupKey: String? = null
) {
    protected var cache: T? = null
    lateinit var key: String

    protected abstract fun createBackupItem(): BackupItem

    operator fun provideDelegate(thisRef: Any?, property: KProperty<*>): BasePref<T> {
        key = backupKey ?: property.name
        registeredKeys.add(createBackupItem())
        allDelegates.add(this)
        return this
    }

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T =
        cache ?: fetch(key, defaultValue).also { cache = it }

    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        if (cache == value) return
        save(key, value.also { cache = it })
    }

    fun invalidate() {
        cache = null
    }

    abstract fun fetch(key: String, default: T): T
    abstract fun save(key: String, value: T)
}

class BooleanPref(def: Boolean, backupKey: String? = null) : BasePref<Boolean>(def, backupKey) {
    override fun createBackupItem() = BackupItem.ofBoolean(key)
    override fun fetch(key: String, default: Boolean) = ayuPreferences.getBoolean(key, default)
    override fun save(key: String, value: Boolean) = ayuEditor.putBoolean(key, value).apply()
}

class IntegerPref(
    def: Int,
    backupKey: String? = null,
    private val migrate: (Int) -> Int = { it },
    private val validator: (Int) -> Boolean
) : BasePref<Int>(def, backupKey) {
    override fun createBackupItem() = BackupItem.ofInt(key) { validator(migrate(it)) }
    override fun fetch(key: String, default: Int) = migrate(ayuPreferences.getInt(key, default)).takeIf(validator) ?: default
    override fun save(key: String, value: Int) = ayuEditor.putInt(key, value).apply()
}

class LongPref(
    def: Long,
    backupKey: String? = null,
    private val validator: (Long) -> Boolean
) : BasePref<Long>(def, backupKey) {
    override fun createBackupItem() = BackupItem.ofLong(key) { validator(it) }
    override fun fetch(key: String, default: Long) = ayuPreferences.getLong(key, default)
    override fun save(key: String, value: Long) = ayuEditor.putLong(key, value).apply()
}

class StringPref(
    def: String,
    backupKey: String? = null,
    private val validator: (String) -> Boolean
) : BasePref<String>(def, backupKey) {
    override fun createBackupItem() = BackupItem.ofString(key) { validator(it) }
    override fun fetch(key: String, default: String) =
        ayuPreferences.getString(key, default) ?: default

    override fun save(key: String, value: String) = ayuEditor.putString(key, value).apply()
}

class StringSetPref(
    def: Set<String>,
    backupKey: String? = null,
    private val validator: (Set<String>) -> Boolean
) : BasePref<Set<String>>(def, backupKey) {
    override fun createBackupItem() = BackupItem.ofStringSet(key) { validator(it) }
    override fun fetch(key: String, default: Set<String>) =
        ayuPreferences.getStringSet(key, default) ?: default

    override fun save(key: String, value: Set<String>) = ayuEditor.putStringSet(key, value).apply()
}
