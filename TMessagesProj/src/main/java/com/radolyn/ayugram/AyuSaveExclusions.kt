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

@file:JvmName("AyuSaveExclusions")

package com.radolyn.ayugram

import com.radolyn.ayugram.config.BooleanPref
import com.radolyn.ayugram.config.IntegerPref
import com.radolyn.ayugram.config.StringSetPref
import org.telegram.messenger.ChatObject
import org.telegram.messenger.DialogObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.MessagesStorage
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;

const val SAVE_EXCLUSION_BOT_DIALOGS = 1
const val SAVE_EXCLUSION_BOT_MESSAGES = 2
const val SAVE_EXCLUSION_PRIVATE_CHATS = 4
const val SAVE_EXCLUSION_PUBLIC_CHANNELS = 8
const val SAVE_EXCLUSION_PRIVATE_CHANNELS = 16
const val SAVE_EXCLUSION_PUBLIC_GROUPS = 32
const val SAVE_EXCLUSION_PRIVATE_GROUPS = 64
const val SAVE_EXCLUSION_SECRET_CHATS = 128
private const val ALL_SAVE_EXCLUSION_FLAGS = 255

const val CHAT_SAVING_DEFAULT = 0
const val CHAT_SAVING_NEVER = 1
const val CHAT_SAVING_ALWAYS = 2

var saveExclusionsWhitelist by BooleanPref(false)
var saveExclusionsAlways by StringSetPref(emptySet(), validator = ::isValidDialogIds)
var saveExclusionsAlwaysFlags by IntegerPref(0) { it in 0..ALL_SAVE_EXCLUSION_FLAGS }
var saveExclusionsNever by StringSetPref(emptySet(), validator = ::isValidDialogIds)
var saveExclusionsNeverFlags by IntegerPref(if (preferences.getBoolean("saveForBots", true)) 0 else SAVE_EXCLUSION_BOT_DIALOGS) { it in 0..ALL_SAVE_EXCLUSION_FLAGS }

internal fun registerSaveExclusionPrefs() = Unit

@JvmOverloads
fun saveDeletedMessageFor(accountId: Int, dialogId: Long, fromId: Long = 0): Boolean =
    saveDeletedMessages && isSavingAllowedFor(accountId, dialogId, fromId)

@JvmOverloads
fun saveEditedMessageFor(accountId: Int, dialogId: Long, fromId: Long = 0): Boolean =
    saveMessagesHistory && isSavingAllowedFor(accountId, dialogId, fromId)

private fun isSavingAllowedFor(accountId: Int, dialogId: Long, fromId: Long): Boolean {
    val id = dialogId.toString()
    if (saveExclusionsNever.contains(id)) return false
    if (saveExclusionsAlways.contains(id)) return true

    val always = saveExclusionsAlwaysFlags
    val never = saveExclusionsNeverFlags
    if ((always or never) and SAVE_EXCLUSION_BOT_MESSAGES != 0 && DialogObject.isChatDialog(dialogId)
        && fromId > 0 && getUser(accountId, fromId)?.bot == true) {
        return never and SAVE_EXCLUSION_BOT_MESSAGES == 0
    }
    if ((always or never) and SAVE_EXCLUSION_BOT_MESSAGES.inv() != 0) {
        val type = getSaveExclusionDialogFlag(accountId, dialogId)
        if (never and type != 0) return false
        if (always and type != 0) return true
    }
    return !saveExclusionsWhitelist
}

private fun getSaveExclusionDialogFlag(accountId: Int, dialogId: Long): Int {
    if (DialogObject.isEncryptedDialog(dialogId)) {
        return SAVE_EXCLUSION_SECRET_CHATS
    }
    if (DialogObject.isUserDialog(dialogId)) {
        return if (getUser(accountId, dialogId)?.bot == true) SAVE_EXCLUSION_BOT_DIALOGS else SAVE_EXCLUSION_PRIVATE_CHATS
    }
    val chat = getChat(accountId, -dialogId) ?: return 0
    val isPublic = ChatObject.isPublic(chat)
    return if (ChatObject.isChannelAndNotMegaGroup(chat)) {
        if (isPublic) SAVE_EXCLUSION_PUBLIC_CHANNELS else SAVE_EXCLUSION_PRIVATE_CHANNELS
    } else {
        if (isPublic) SAVE_EXCLUSION_PUBLIC_GROUPS else SAVE_EXCLUSION_PRIVATE_GROUPS
    }
}

private fun getUser(accountId: Int, userId: Long): TLGen_User? {
    val messagesController = MessagesController.getInstance(accountId)
    var user = messagesController.getUser(userId)
    if (user == null) {
        user = MessagesStorage.getInstance(accountId).getUserSync(userId)
        messagesController.putUser(user, true)
    }
    return user
}

private fun getChat(accountId: Int, chatId: Long): TLGen_Chat? {
    val messagesController = MessagesController.getInstance(accountId)
    var chat = messagesController.getChat(chatId)
    if (chat == null) {
        chat = MessagesStorage.getInstance(accountId).getChatSync(chatId)
        messagesController.putChat(chat, true)
    }
    return chat
}

fun getChatSavingType(dialogId: Long): Int {
    val id = dialogId.toString()
    return when {
        saveExclusionsNever.contains(id) -> CHAT_SAVING_NEVER
        saveExclusionsAlways.contains(id) -> CHAT_SAVING_ALWAYS
        else -> CHAT_SAVING_DEFAULT
    }
}

fun setChatSavingType(dialogId: Long, type: Int) {
    val id = dialogId.toString()
    saveExclusionsAlways = if (type == CHAT_SAVING_ALWAYS) saveExclusionsAlways + id else saveExclusionsAlways - id
    saveExclusionsNever = if (type == CHAT_SAVING_NEVER) saveExclusionsNever + id else saveExclusionsNever - id
}

fun setSaveExclusions(always: Boolean, ids: Set<String>, flags: Int) {
    if (always) {
        saveExclusionsAlways = ids
        saveExclusionsAlwaysFlags = flags
        saveExclusionsNever = saveExclusionsNever - ids
        saveExclusionsNeverFlags = saveExclusionsNeverFlags and flags.inv()
    } else {
        saveExclusionsNever = ids
        saveExclusionsNeverFlags = flags
        saveExclusionsAlways = saveExclusionsAlways - ids
        saveExclusionsAlwaysFlags = saveExclusionsAlwaysFlags and flags.inv()
    }
}
