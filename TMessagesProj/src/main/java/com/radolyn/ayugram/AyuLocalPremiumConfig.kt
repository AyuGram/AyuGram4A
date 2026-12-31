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

@file:JvmName("AyuLocalPremiumConfig")

package com.radolyn.ayugram

import android.content.SharedPreferences
import android.util.Base64
import com.exteragram.messenger.backup.PreferencesUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.NativeByteBuffer
import org.telegram.tgnet.TLRPC

const val LOCAL_PREMIUM_CONFIG_NAME = "localpremiumconfig"

private const val FAKE_PREMIUM_PREFIX = "fakePremium_"
private const val LOCAL_QUOTE_COLOR_PREFIX = "localQuoteColor_"
private const val LOCAL_QUOTE_EMOJI_PREFIX = "localQuoteEmoji_"
private const val LOCAL_PROFILE_COLOR_PREFIX = "localProfileColor_"
private const val LOCAL_PROFILE_EMOJI_PREFIX = "localProfileEmoji_"
private const val LOCAL_FOLDER_TAGS_PREFIX = "localFolderTags_"
private const val LOCAL_FOLDER_COLOR_PREFIX = "localFolderColor_"

@get:JvmName("getPreferences")
val localPremiumPreferences: SharedPreferences =
    PreferencesUtils.getPreferences(LOCAL_PREMIUM_CONFIG_NAME)

@get:JvmName("getEditor")
val localPremiumEditor: SharedPreferences.Editor = localPremiumPreferences.edit()

fun setFakePremiumEmojiStatus(userId: Long, status: TLRPC.EmojiStatus?) {
    if (status == null) {
        localPremiumEditor.remove("$FAKE_PREMIUM_PREFIX$userId").apply()
        notifyPremiumStatusChanged()
        return
    }

    var buffer: NativeByteBuffer? = null
    try {
        buffer = NativeByteBuffer(status.getObjectSize())
        status.serializeToStream(buffer)

        buffer.rewind()
        val bytes = ByteArray(buffer.remaining())
        buffer.readBytes(bytes, false)

        val serialized = Base64.encodeToString(bytes, Base64.DEFAULT)
        localPremiumEditor.putString("$FAKE_PREMIUM_PREFIX$userId", serialized).apply()
    } catch (_: Throwable) {
    } finally {
        buffer?.reuse()
    }

    notifyPremiumStatusChanged()
}

fun getFakePremiumEmojiStatus(userId: Long): TLRPC.EmojiStatus? {
    val serialized = localPremiumPreferences.getString("$FAKE_PREMIUM_PREFIX$userId", null)
        ?: return null

    var buffer: NativeByteBuffer? = null
    return try {
        val bytes = Base64.decode(serialized, Base64.DEFAULT)
        buffer = NativeByteBuffer(bytes.size)
        buffer.writeBytes(bytes)
        buffer.position(0)

        TLRPC.EmojiStatus.TLdeserialize(buffer, buffer.readInt32(false), false)
    } catch (_: Throwable) {
        null
    } finally {
        buffer?.reuse()
    }
}

fun setLocalColorData(
    currentAccount: Int,
    colorId: Int,
    emojiId: Long,
    profileColorId: Int,
    profileEmojiId: Long
) {
    val userId = UserConfig.getInstance(currentAccount).getClientUserId()
    localPremiumEditor
        .putInt("$LOCAL_QUOTE_COLOR_PREFIX$userId", colorId)
        .putLong("$LOCAL_QUOTE_EMOJI_PREFIX$userId", emojiId)
        .putInt("$LOCAL_PROFILE_COLOR_PREFIX$userId", profileColorId)
        .putLong("$LOCAL_PROFILE_EMOJI_PREFIX$userId", profileEmojiId)
        .apply()
}

fun getLocalQuoteColor(userId: Long): Int =
    localPremiumPreferences.getInt("$LOCAL_QUOTE_COLOR_PREFIX$userId", -1)

fun getLocalQuoteEmoji(userId: Long): Long =
    localPremiumPreferences.getLong("$LOCAL_QUOTE_EMOJI_PREFIX$userId", -1)

fun getLocalProfileColor(userId: Long): Int =
    localPremiumPreferences.getInt("$LOCAL_PROFILE_COLOR_PREFIX$userId", -1)

fun getLocalProfileEmoji(userId: Long): Long =
    localPremiumPreferences.getLong("$LOCAL_PROFILE_EMOJI_PREFIX$userId", -1)

fun setLocalFolderTags(userId: Long, enabled: Boolean) {
    localPremiumEditor.putBoolean("$LOCAL_FOLDER_TAGS_PREFIX$userId", enabled).apply()
}

fun getLocalFolderTags(userId: Long): Boolean =
    localPremiumPreferences.getBoolean("$LOCAL_FOLDER_TAGS_PREFIX$userId", false)

fun setLocalFolderColor(userId: Long, folderId: Int, color: Int) {
    localPremiumEditor.putInt("$LOCAL_FOLDER_COLOR_PREFIX${userId}_$folderId", color).apply()
}

fun getLocalFolderColor(userId: Long, folderId: Int, defaultColor: Int): Int =
    localPremiumPreferences.getInt("$LOCAL_FOLDER_COLOR_PREFIX${userId}_$folderId", defaultColor)

private fun notifyPremiumStatusChanged() {
    AndroidUtilities.runOnUIThread {
        NotificationCenter.getInstance(UserConfig.selectedAccount)
            .postNotificationName(NotificationCenter.mainUserInfoChanged)
        NotificationCenter.getInstance(UserConfig.selectedAccount)
            .postNotificationName(NotificationCenter.currentUserPremiumStatusChanged)
    }
}
