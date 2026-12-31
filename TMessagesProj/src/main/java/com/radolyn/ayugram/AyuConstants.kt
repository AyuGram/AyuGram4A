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

package com.radolyn.ayugram

object AyuConstants {
    const val DOCUMENT_TYPE_NONE = 0
    const val DOCUMENT_TYPE_PHOTO = 1
    const val DOCUMENT_TYPE_STICKER = 2
    const val DOCUMENT_TYPE_FILE = 3

    const val OPTION_EDITS_HISTORY = 1338_01
    const val OPTION_TTL = 1338_02
    const val OPTION_READ_UNTIL = 1338_03

    const val MIN_DATE = 1397411401

    private var optionId = 80
    @JvmField
    val OPTION_CLEAR_DELETED = optionId++
    @JvmField
    val OPTION_VIEW_FILTERS = optionId++
    @JvmField
    val OPTION_SWITCH_FILTERING = optionId++
    @JvmField
    val PEEK_ONLINE_ITEM = optionId++
    @JvmField
    val SHADOW_BAN_ITEM = optionId++
    @JvmField
    val OPTION_DELETED_HISTORY = optionId++
    @JvmField
    val OPTION_SAVING_EXCLUSION = optionId++
    @JvmField
    val OPTION_GHOST_READ_EXCLUSION = optionId++
    @JvmField
    val OPTION_GHOST_TYPING_EXCLUSION = optionId++
    @JvmField
    val OPTION_DEBUG_SEND_SCREENSHOT = optionId++

    @JvmField
    var AYU_DATABASE: String = "ayu-data"

    @JvmField
    var APP_NAME: String = "AyuGram"

    @JvmField
    var BUILD_STORE_PACKAGE: String = ""

    @JvmField
    var BUILD_ORIGINAL_PACKAGE: String = "org.telegram.messenger.web"

    @JvmField
    val DEFAULT_JUMPSCARES_KEYS: ArrayList<String> = arrayListOf(
        "/lobster",
        "/komaru",
        "/saul",
        "/pipe",
        "/augh",
        "/relax",
        "/xiaomi",
    )
    @JvmField
    val DEFAULT_JUMPSCARES_VALUES: ArrayList<String> = arrayListOf(
        "5",
        "6",
        "7",
        "8",
        "9",
        "10",
        "11",
    )
    const val DEFAULT_JUMPSCARES_CHANNEL = "ayugram_easter"

    @JvmField
    val ALLOWED_PASTE_SERVICES: Set<String> = setOf(
        "dpaste.com",
        "gist.githubusercontent.com",
        "pastebin.com",
        "nekobin.com",
    )

    const val UPDATES_CHANNEL_ID = -2180718299L
    const val UPDATES_CHANNEL_USERNAME = "UFhsu4hOFEufes73fkEeuw"

    private var notificationId = 6969
    @JvmField
    val FIX_SCHEDULED_BAR = notificationId++
    @JvmField
    val FIX_FORWARD = notificationId++
    @JvmField
    val MESSAGES_DELETED_NOTIFICATION = notificationId++
    @JvmField
    val HISTORY_FLUSHED_NOTIFICATION = notificationId++
    @JvmField
    val PEER_RESOLVED_NOTIFICATION = notificationId++
    @JvmField
    val UPDATE_CHAT_RESTRICTION = notificationId++
    @JvmField
    val FORCE_MESSAGES_UPDATE = notificationId++
    @JvmField
    val LAST_SEEN_PILL_UPDATE = notificationId++
    @JvmField
    val LAST_SEEN_PILL_FETCH = notificationId++
    @JvmField
    val FILTERS_UPDATED = notificationId++
}
