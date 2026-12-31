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

@file:JvmName("AyuGhostExclusions")

package com.radolyn.ayugram

import android.content.SharedPreferences
import com.exteragram.messenger.backup.PreferencesUtils
import com.radolyn.ayugram.utils.network.AyuRequestUtils
import org.telegram.tgnet.TLObject

const val GHOST_EXCLUSIONS_CONFIG_NAME = "ayughostexclusionsconfig"

const val READ_NOT_SET = 0
const val READ_SEND_NEVER = 1
const val READ_SEND_ALWAYS = 2

const val TYPING_NOT_SET = 0
const val TYPING_SEND_NEVER = 1
const val TYPING_SEND_ALWAYS = 2

@get:JvmName("getPreferences")
val ghostExclusionsPreferences: SharedPreferences =
    PreferencesUtils.getPreferences(GHOST_EXCLUSIONS_CONFIG_NAME)

@get:JvmName("getEditor")
val ghostExclusionsEditor: SharedPreferences.Editor = ghostExclusionsPreferences.edit()

fun saveReadException(id: Long?, type: Int?) {
    ghostExclusionsEditor.putInt("read_$id", type ?: READ_NOT_SET).apply()
}

fun saveTypingException(id: Long?, type: Int?) {
    ghostExclusionsEditor.putInt("typing_$id", type ?: TYPING_NOT_SET).apply()
}

fun getReadSettingsType(id: Long?): Int =
    ghostExclusionsPreferences.getInt("read_$id", READ_NOT_SET)

fun getTypingSettingsType(id: Long?): Int =
    ghostExclusionsPreferences.getInt("typing_$id", TYPING_NOT_SET)

fun getReadException(obj: TLObject): Int =
    getReadSettingsType(AyuRequestUtils.getDialogIdFromReadReq(obj))

fun getTypingException(obj: TLObject): Int =
    getTypingSettingsType(AyuRequestUtils.getDialogIdFromTypingReq(obj))
