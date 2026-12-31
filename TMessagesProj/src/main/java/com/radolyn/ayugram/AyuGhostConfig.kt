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

@file:JvmName("AyuGhostConfig")

package com.radolyn.ayugram

import android.content.SharedPreferences
import com.exteragram.messenger.backup.PreferencesUtils
import com.radolyn.ayugram.utils.AyuWorker
import com.radolyn.ayugram.utils.network.AyuRequestUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.LaunchActivity

const val GHOST_CONFIG_NAME = "ayughostconfig"
private val ghostSync = Any()

@get:JvmName("getPreferences")
val ghostPreferences: SharedPreferences = PreferencesUtils.getPreferences(GHOST_CONFIG_NAME)

@get:JvmName("getEditor")
val ghostEditor: SharedPreferences.Editor = ghostPreferences.edit()

private var settings: HashMap<Long, GhostModeSettings> = HashMap()
private var useGlobalConfig = true
private var ghostConfigLoaded = false

private val initialGhostLoad = loadGhostConfig()

@JvmName("loadConfig")
fun loadGhostConfig() {
    synchronized(ghostSync) {
        if (ghostConfigLoaded) return

        settings = HashMap()
        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            if (!UserConfig.isValidAccount(a)) {
                continue
            }
            val userId = UserConfig.getInstance(a).getClientUserId()
            settings[userId] = GhostModeSettings(userId)
        }
        settings[-1L] = GhostModeSettings(-1L)

        useGlobalConfig = ghostPreferences.getBoolean("useGlobalConfig", true)
        ghostConfigLoaded = true
    }
}

@JvmName("reloadConfig")
fun reloadGhostConfig() {
    synchronized(ghostSync) {
        ghostConfigLoaded = false
        loadGhostConfig()
    }
}

class GhostModeSettings(@JvmField var userId: Long) {
    @JvmField
    var sendReadMessagePackets: Boolean
    @JvmField
    var sendReadMessagePacketsLocked: Boolean
    @JvmField
    var sendReadStoryPackets: Boolean
    @JvmField
    var sendReadStoryPacketsLocked: Boolean
    @JvmField
    var sendOnlinePackets: Boolean
    @JvmField
    var sendOnlinePacketsLocked: Boolean
    @JvmField
    var sendUploadProgress: Boolean
    @JvmField
    var sendUploadProgressLocked: Boolean
    @JvmField
    var sendOfflinePacketAfterOnline: Boolean
    @JvmField
    var sendOfflinePacketAfterOnlineLocked: Boolean

    @JvmField
    var markReadAfterAction: Boolean
    @JvmField
    var useScheduledMessages: Boolean
    @JvmField
    var sendWithoutSound: Int
    @JvmField
    var suggestGhostModeBeforeViewingStory: Boolean

    init {
        val postfix = if (userId == -1L) "" else "_$userId"

        sendReadMessagePackets = ghostPreferences.getBoolean("sendReadMessagePackets$postfix", true)
        sendReadMessagePacketsLocked =
            ghostPreferences.getBoolean("sendReadMessagePacketsLocked$postfix", false)
        sendReadStoryPackets = ghostPreferences.getBoolean("sendReadStoryPackets$postfix", true)
        sendReadStoryPacketsLocked =
            ghostPreferences.getBoolean("sendReadStoryPacketsLocked$postfix", false)
        sendOnlinePackets = ghostPreferences.getBoolean("sendOnlinePackets$postfix", true)
        sendOnlinePacketsLocked =
            ghostPreferences.getBoolean("sendOnlinePacketsLocked$postfix", false)
        sendUploadProgress = ghostPreferences.getBoolean("sendUploadProgress$postfix", true)
        sendUploadProgressLocked =
            ghostPreferences.getBoolean("sendUploadProgressLocked$postfix", false)
        sendOfflinePacketAfterOnline =
            ghostPreferences.getBoolean("sendOfflinePacketAfterOnline$postfix", false)
        sendOfflinePacketAfterOnlineLocked =
            ghostPreferences.getBoolean("sendOfflinePacketAfterOnlineLocked$postfix", false)

        markReadAfterAction = ghostPreferences.getBoolean("markReadAfterAction$postfix", true)
        useScheduledMessages = ghostPreferences.getBoolean("useScheduledMessages$postfix", false)
        sendWithoutSound = ghostPreferences.getInt("sendWithoutSound2$postfix", 0)
        suggestGhostModeBeforeViewingStory =
            ghostPreferences.getBoolean("suggestGhostModeBeforeViewingStory$postfix", true)
    }

    fun save() {
        val postfix = if (userId == -1L) "" else "_$userId"

        ghostEditor.putBoolean("sendReadMessagePackets$postfix", sendReadMessagePackets)
            .putBoolean("sendReadMessagePacketsLocked$postfix", sendReadMessagePacketsLocked)
            .putBoolean("sendReadStoryPackets$postfix", sendReadStoryPackets)
            .putBoolean("sendReadStoryPacketsLocked$postfix", sendReadStoryPacketsLocked)
            .putBoolean("sendOnlinePackets$postfix", sendOnlinePackets)
            .putBoolean("sendOnlinePacketsLocked$postfix", sendOnlinePacketsLocked)
            .putBoolean("sendUploadProgress$postfix", sendUploadProgress)
            .putBoolean("sendUploadProgressLocked$postfix", sendUploadProgressLocked)
            .putBoolean("sendOfflinePacketAfterOnline$postfix", sendOfflinePacketAfterOnline)
            .putBoolean(
                "sendOfflinePacketAfterOnlineLocked$postfix",
                sendOfflinePacketAfterOnlineLocked
            )
            .putBoolean("markReadAfterAction$postfix", markReadAfterAction)
            .putBoolean("useScheduledMessages$postfix", useScheduledMessages)
            .putInt("sendWithoutSound2$postfix", sendWithoutSound)
            .putBoolean(
                "suggestGhostModeBeforeViewingStory$postfix",
                suggestGhostModeBeforeViewingStory
            )
            .apply()
    }
}

@JvmOverloads
fun setGlobalOverride(value: Boolean, bulletinFactory: BulletinFactory = BulletinFactory.global()) {
    val was = useGlobalConfig
    useGlobalConfig = value
    ghostEditor.putBoolean("useGlobalConfig", value).apply()
    if (was != value) {
        if (value) {
            bulletinFactory.createSimpleBulletin(
                R.raw.info,
                LocaleController.getString(R.string.GhostModeSwitchedToGlobalSettings)
            ).show()
        } else {
            bulletinFactory.createSimpleBulletin(
                R.raw.info,
                LocaleController.getString(R.string.GhostModeSwitchedToIndividualSettings)
            ).show()
        }
    }
}

fun isGlobalOverride(): Boolean = useGlobalConfig

fun getGhostModeSettings(userId: Long): GhostModeSettings {
    val resolvedUserId = if (isGlobalOverride()) -1L else userId
    settings[resolvedUserId]?.let { return it }
    return GhostModeSettings(resolvedUserId).also { settings[resolvedUserId] = it }
}

fun isGhostModeActive(userId: Long): Boolean {
    val settings = getGhostModeSettings(userId)

    return (!settings.sendReadMessagePackets || settings.sendReadMessagePacketsLocked) &&
            (!settings.sendReadStoryPackets || settings.sendReadStoryPacketsLocked) &&
            (!settings.sendOnlinePackets || settings.sendOnlinePacketsLocked) &&
            (!settings.sendUploadProgress || settings.sendUploadProgressLocked) &&
            (settings.sendOfflinePacketAfterOnline || settings.sendOfflinePacketAfterOnlineLocked)
}

fun setGhostMode(userId: Long, enabled: Boolean, bulletinFactory: BulletinFactory?) {
    val settings = getGhostModeSettings(userId)

    if (!settings.sendReadMessagePacketsLocked) {
        settings.sendReadMessagePackets = !enabled
    }
    if (!settings.sendReadStoryPacketsLocked) {
        settings.sendReadStoryPackets = !enabled
    }
    if (!settings.sendOnlinePacketsLocked) {
        settings.sendOnlinePackets = !enabled
    }
    if (!settings.sendUploadProgressLocked) {
        settings.sendUploadProgress = !enabled
    }
    if (!settings.sendOfflinePacketAfterOnlineLocked) {
        settings.sendOfflinePacketAfterOnline = enabled
    }

    settings.save()

    AyuState.resetGhostMode()

    val accounts = getGhostModeAccounts(settings)

    for (account in accounts) {
        if (enabled && settings.sendOfflinePacketAfterOnline) {
            AyuWorker.setOnline(account, true)
        } else if (!enabled && settings.sendOnlinePackets) {
            AyuRequestUtils.sendOnline(account)
            if (settings.sendOfflinePacketAfterOnline) {
                AyuWorker.setOnline(account, true)
            }
        }
    }

    AndroidUtilities.runOnUIThread {
        for (account in accounts) {
            NotificationCenter.getInstance(account)
                .postNotificationName(NotificationCenter.mainUserInfoChanged)
            NotificationCenter.getInstance(account)
                .postNotificationName(NotificationCenter.currentUserPremiumStatusChanged)
        }

        if (bulletinFactory == null) {
            return@runOnUIThread
        }

        if (!LaunchActivity.isActive || LaunchActivity.getSafeLastFragment() == null) {
            return@runOnUIThread
        }

        try {
            if (isGhostModeActive(userId)) {
                bulletinFactory.createSuccessBulletin(LocaleController.getString(R.string.GhostModeEnabled))
                    .show()
            } else {
                bulletinFactory.createErrorBulletin(LocaleController.getString(R.string.GhostModeDisabled))
                    .show()
            }
        } catch (_: Throwable) {
        }
    }
}

fun getGhostModeAccounts(settings: GhostModeSettings): List<Int> =
    (0 until UserConfig.MAX_ACCOUNT_COUNT).filter {
        UserConfig.isValidAccount(it) &&
                (settings.userId == -1L || UserConfig.getInstance(it).getClientUserId() == settings.userId)
    }

fun toggleGhostMode(userId: Long, bulletinFactory: BulletinFactory?) {
    setGhostMode(userId, !isGhostModeActive(userId), bulletinFactory)
}

fun isUseScheduledMessages(userId: Long): Boolean {
    val settings = getGhostModeSettings(userId)
    return settings.useScheduledMessages && isGhostModeActive(userId)
}

fun isSendReadMessagePackets(userId: Long): Boolean =
    getGhostModeSettings(userId).sendReadMessagePackets

fun isSendReadStoryPackets(userId: Long): Boolean =
    getGhostModeSettings(userId).sendReadStoryPackets

fun isSendOnlinePackets(userId: Long): Boolean = getGhostModeSettings(userId).sendOnlinePackets

fun isSendUploadProgress(userId: Long): Boolean = getGhostModeSettings(userId).sendUploadProgress

fun isSendOfflinePacketAfterOnline(userId: Long): Boolean =
    getGhostModeSettings(userId).sendOfflinePacketAfterOnline

fun isMarkReadAfterAction(userId: Long): Boolean = getGhostModeSettings(userId).markReadAfterAction

fun isSendWithoutSound(userId: Long): Boolean {
    val settings = getGhostModeSettings(userId)
    return settings.sendWithoutSound == 2 || settings.sendWithoutSound == 1 && isGhostModeActive(
        userId
    )
}

fun isSuggestGhostModeBeforeViewingStory(userId: Long): Boolean =
    getGhostModeSettings(userId).suggestGhostModeBeforeViewingStory
