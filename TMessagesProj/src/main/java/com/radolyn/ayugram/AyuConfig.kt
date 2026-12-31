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

@file:JvmName("AyuConfig")

package com.radolyn.ayugram

import android.content.SharedPreferences
import android.os.Environment
import android.text.TextUtils
import com.exteragram.messenger.backup.PreferencesUtils
import com.exteragram.messenger.backup.PreferencesUtils.BackupItem
import com.radolyn.ayugram.config.BooleanPref
import com.radolyn.ayugram.config.IntegerPref
import com.radolyn.ayugram.config.LongPref
import com.radolyn.ayugram.config.StringPref
import com.radolyn.ayugram.config.StringSetPref
import com.radolyn.ayugram.config.allDelegates
import com.radolyn.ayugram.config.registeredKeys
import com.radolyn.ayugram.utils.fcm.CloudMessagingUtils
import java.io.File

const val CONFIG_NAME = "ayuconfig"
private const val MAX_DIALOG_IDS = 10000
private const val MAX_DIALOG_ID_LENGTH = 20

val preferences: SharedPreferences = PreferencesUtils.getPreferences(CONFIG_NAME)
val editor: SharedPreferences.Editor = preferences.edit()

private val defaultSavePath = File(
    File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        AyuConstants.APP_NAME
    ),
    "Saved Attachments"
)

val backupKeys: Array<BackupItem>
    get() {
        registerSaveExclusionPrefs()
        return registeredKeys.toTypedArray()
    }

internal fun isValidDialogIds(ids: Set<String>): Boolean {
    if (ids.size > MAX_DIALOG_IDS) return false
    val parsed = HashSet<Long>()
    return ids.all { id ->
        val dialogId = if (id.length <= MAX_DIALOG_ID_LENGTH) id.toLongOrNull() else null
        dialogId != null && dialogId != 0L && parsed.add(dialogId)
    }
}

var saveDeletedMessages by BooleanPref(true)
var saveMessagesHistory by BooleanPref(true)

var saveReadDate by BooleanPref(false)
var saveLocalOnline by BooleanPref(false)

var saveMedia by BooleanPref(true)
var saveMediaInPrivateChats by BooleanPref(true)
var saveMediaInPublicChannels by BooleanPref(false)
var saveMediaInPrivateChannels by BooleanPref(true)
var saveMediaInPublicGroups by BooleanPref(false)
var saveMediaInPrivateGroups by BooleanPref(true)
var saveMediaOnCellularDataLimit by LongPref(16L * 1024L * 1024L) { it >= 0 }
var saveMediaOnWiFiLimit by LongPref(64L * 1024L * 1024L) { it >= 0 }
// -10 is the removed 300 MB option
var saveMediaMaxCacheSize by IntegerPref(Int.MAX_VALUE, migrate = { if (it == -10) 1 else it }) { it > 0 }
var savePathValue by StringPref(defaultSavePath.absolutePath, "savePath") { it.isNotEmpty() }

var filtersEnabled by BooleanPref(false)
var hideFromBlocked by BooleanPref(false)
var regexFiltersInChats by BooleanPref(false)
var shadowBanList by StringSetPref(emptySet(), validator = ::isValidDialogIds)

var semiTransparentDeletedMessages by BooleanPref(true)
var displayGhostStatus by BooleanPref(false)
var deletedIcon by IntegerPref(1) { it in 0..3 }
var deletedIconColor by IntegerPref(0) { it in 0..7 }

var keepAliveService by BooleanPref(!CloudMessagingUtils.spoofingNeeded())
var disableAds by BooleanPref(true)
var localPremium by BooleanPref(false)

var walMode by BooleanPref(true)
var showScreenshot by BooleanPref(false)
var forceShowDownloadButtons by BooleanPref(false)
var probeUsingOtherAccounts by BooleanPref(true)
var disableHook by BooleanPref(false)

var sawFirstLaunchAlert by BooleanPref(false)
var sawLocalPremiumAlert by BooleanPref(false)
var sawExteraChatsAlert by BooleanPref(false)
var sawSaveAttachmentsAlert by BooleanPref(false)

fun reloadConfig() {
    allDelegates.forEach { it.invalidate() }
}

fun getWALMode(): String = if (walMode) "WAL" else "OFF"

fun getSavePath(): String = savePathValue

fun getSavePathJava(): File = File(getSavePath())

fun getSavePathFolder(): String {
    val res = try {
        getSavePath()
    } catch (_: Exception) {
        return "Saved Attachments"
    }

    if (TextUtils.isEmpty(res)) {
        return "Saved Attachments"
    }

    return try {
        File(res).name
    } catch (_: Exception) {
        "Saved Attachments"
    }
}
