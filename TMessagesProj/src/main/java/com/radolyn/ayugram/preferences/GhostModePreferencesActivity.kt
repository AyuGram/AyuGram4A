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

package com.radolyn.ayugram.preferences

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.exteragram.messenger.getAvatarCorners
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.AyuState
import com.radolyn.ayugram.GhostModeSettings
import com.radolyn.ayugram.getGhostModeAccounts
import com.radolyn.ayugram.getGhostModeSettings
import com.radolyn.ayugram.isGhostModeActive
import com.radolyn.ayugram.isGlobalOverride
import com.radolyn.ayugram.preferences.components.AccountCell
import com.radolyn.ayugram.preferences.components.GhostModeAccountCell
import com.radolyn.ayugram.reloadGhostConfig
import com.radolyn.ayugram.setGlobalOverride
import com.radolyn.ayugram.toggleGhostMode
import com.radolyn.ayugram.utils.AyuWorker
import org.telegram.messenger.AccountInstance
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BotWebViewVibrationEffect
import org.telegram.messenger.ImageLocation
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList
import java.util.Locale

class GhostModePreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val GHOST_MODE_OPTIONS_COUNT = 5
    }

    private lateinit var switchItem: ActionBarMenuItem

    private lateinit var sendWithoutSoundItems: Array<CharSequence>

    private lateinit var currentSettings: GhostModeSettings

    private var ghostModeMenuExpanded = false

    private enum class ItemId {
        HEADER,
        GHOST_MODE,
        DONT_READ_MESSAGES,
        DONT_READ_STORIES,
        DONT_SEND_ONLINE,
        DONT_SEND_UPLOAD,
        SEND_OFFLINE_AFTER_ONLINE,
        GHOST_LONG_TAP_DESC,
        MARK_READ_AFTER_ACTION,
        MARK_READ_DESC,
        USE_SCHEDULED,
        USE_SCHEDULED_DESC,
        SEND_WITHOUT_SOUND,
        SEND_WITHOUT_SOUND_DESC,
        SUGGEST_BEFORE_STORY,
        SUGGEST_BEFORE_STORY_DESC;

        val id: Int = ordinal + 1
    }

    override fun initializeOptionStrings() {
        sendWithoutSoundItems = arrayOf(
            getString(R.string.SendWithoutSoundByDefaultNever),
            getString(R.string.SendWithoutSoundByDefaultInGhostMode),
            getString(R.string.SendWithoutSoundByDefaultAlways),
        )
    }

    override fun createView(context: Context): View {
        if (UserConfig.getActivatedAccountsCount() == 1 && !isGlobalOverride()) {
            val oldSettings = getGhostModeSettings(userConfig.clientUserId)
            oldSettings.userId = -1L
            oldSettings.save()
            setGlobalOverride(true, BulletinFactory.of(this))
            reloadGhostConfig()
        }
        currentSettings = getGhostModeSettings(userConfig.clientUserId)

        val contentView = super.createView(context)

        val menu = actionBar.menu
        switchItem = menu.addItemWithWidth(1, 0, dp(48f))
        actionBar.setGlassMenuRadius(minOf(dp(23f), getAvatarCorners(36f) + dp(5f)).toFloat())
        val avatarDrawable = AvatarDrawable()
        avatarDrawable.setTextSize(dp(12f))

        val imageView = BackupImageView(context)
        imageView.setRoundRadius(getAvatarCorners(36f))
        switchItem.addView(imageView, LayoutHelper.createFrame(36, 36, Gravity.CENTER))

        val cells = HashMap<Long, FrameLayout>()
        val globalCell = AccountCell(context)
        globalCell.isSelected = isGlobalOverride()
        switchItem.addSubItem(10, globalCell, dp(268f), dp(48f))
        cells[10L] = globalCell

        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            val u = AccountInstance.getInstance(a).userConfig.currentUser
            if (u != null) {
                val cell = GhostModeAccountCell(context)
                cell.setAccount(a)
                cell.isSelected = !isGlobalOverride() && u.id == currentSettings.userId
                switchItem.addSubItem(20 + a, cell, dp(268f), dp(48f))
                cells[(20 + a).toLong()] = cell
            }
        }

        val user = userConfig.currentUser
        avatarDrawable.setInfo(currentAccount, user)
        imageView.imageReceiver.setCurrentAccount(currentAccount)
        val thumb: Drawable = user?.photo?.strippedBitmap ?: avatarDrawable

        updateImage(imageView, user, if (isGlobalOverride()) globalCell.avatarDrawable else thumb)

        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) {
                    finishFragment()
                } else if (id == 10) {
                    setGlobalOverride(true)
                    currentSettings = getGhostModeSettings(-1L)
                    updateImage(imageView, user, globalCell.avatarDrawable)
                } else {
                    setGlobalOverride(false)
                    val accountId = id - 20
                    val selectedUser = UserConfig.getInstance(accountId).currentUser
                    if (selectedUser != null) {
                        currentSettings = getGhostModeSettings(selectedUser.id)
                        avatarDrawable.setInfo(accountId, selectedUser)
                        val thumb2: Drawable = selectedUser.photo?.strippedBitmap ?: avatarDrawable
                        updateImage(imageView, selectedUser, thumb2)
                    }
                }

                switchItem.setOnMenuDismiss {
                    for ((cellId, cell) in cells) {
                        cell.isSelected = cellId == id.toLong()
                    }
                }

                listView.adapter.update(true)
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.mainUserInfoChanged)
            }
        })

        if (UserConfig.getActivatedAccountsCount() == 1) {
            switchItem.visibility = View.GONE
        }

        return contentView
    }

    private fun updateImage(imageView: BackupImageView, user: TLGen_User?, image: Drawable) {
        if (isGlobalOverride()) {
            imageView.setImageDrawable(image)
        } else {
            imageView.setImage(ImageLocation.getForUserOrChat(user, ImageLocation.TYPE_SMALL), "50_50", ImageLocation.getForUserOrChat(user, ImageLocation.TYPE_STRIPPED), "50_50", image, user)
        }
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.GhostEssentialsHeader)))
        val selectedCount = getGhostModeSelectedCount()
        items.add(UItem.asExteraExpandableSwitch(ItemId.GHOST_MODE.id, getString(R.string.GhostModeToggle), String.format(Locale.US, "%d/$GHOST_MODE_OPTIONS_COUNT", selectedCount)) {
            toggleGhostMode(currentSettings.userId, BulletinFactory.of(this))
            listView.adapter.update(true)
        }
            .setChecked(isGhostModeActive(currentSettings.userId))
            .setCollapsed(!ghostModeMenuExpanded)
            .setSearchable(this)
            .setLinkAlias("ghostModeToggle", this))
        if (ghostModeMenuExpanded) {
            items.add(UItem.asRoundCheckbox(ItemId.DONT_READ_MESSAGES.id, getString(R.string.DontReadMessages))
                .setChecked(!currentSettings.sendReadMessagePackets)
                .setEnabled(!currentSettings.sendReadMessagePacketsLocked)
                .pad())
            items.add(UItem.asRoundCheckbox(ItemId.DONT_READ_STORIES.id, getString(R.string.DontReadStories))
                .setChecked(!currentSettings.sendReadStoryPackets)
                .setEnabled(!currentSettings.sendReadStoryPacketsLocked)
                .pad())
            items.add(UItem.asRoundCheckbox(ItemId.DONT_SEND_ONLINE.id, getString(R.string.DontSendOnlinePackets))
                .setChecked(!currentSettings.sendOnlinePackets)
                .setEnabled(!currentSettings.sendOnlinePacketsLocked)
                .pad())
            items.add(UItem.asRoundCheckbox(ItemId.DONT_SEND_UPLOAD.id, getString(R.string.DontSendUploadProgress))
                .setChecked(!currentSettings.sendUploadProgress)
                .setEnabled(!currentSettings.sendUploadProgressLocked)
                .pad())
            items.add(UItem.asRoundCheckbox(ItemId.SEND_OFFLINE_AFTER_ONLINE.id, getString(R.string.SendOfflinePacketAfterOnline))
                .setChecked(currentSettings.sendOfflinePacketAfterOnline)
                .setEnabled(!currentSettings.sendOfflinePacketAfterOnlineLocked)
                .pad())
            items.add(UItem.asShadow(getString(R.string.GhostModeOptionLongTapDescription)))
        }

        items.add(uCheck(ItemId.MARK_READ_AFTER_ACTION, getString(R.string.MarkReadAfterAction), currentSettings.markReadAfterAction, linkAlias = "markReadAfterAction"))
        items.add(UItem.asShadow(getString(R.string.MarkReadAfterActionDescription)))

        items.add(uCheck(ItemId.USE_SCHEDULED, getString(R.string.UseScheduledMessages), currentSettings.useScheduledMessages, linkAlias = "useScheduledMessages"))
        items.add(UItem.asShadow(getString(R.string.UseScheduledMessagesDescription)))

        items.add(uButton(ItemId.SEND_WITHOUT_SOUND, getString(R.string.SendWithoutSoundByDefault), value = sendWithoutSoundItems[currentSettings.sendWithoutSound], linkAlias = "sendWithoutSound"))
        items.add(UItem.asShadow(getString(R.string.SendWithoutSoundByDefaultDescription)))

        items.add(uCheck(ItemId.SUGGEST_BEFORE_STORY, getString(R.string.SuggestGhostModeBeforeViewingStory), currentSettings.suggestGhostModeBeforeViewingStory, linkAlias = "suggestGhostModeBeforeViewingStory"))
        items.add(UItem.asShadow(getString(R.string.SuggestGhostModeBeforeViewingStoryDescription)))
    }

    private fun getGhostModeSelectedCount(): Int = with(currentSettings) {
        listOf(
            !sendReadMessagePackets,
            !sendReadStoryPackets,
            !sendOnlinePackets,
            !sendUploadProgress,
            sendOfflinePacketAfterOnline,
        ).count { it }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        if (item.id in ItemId.DONT_READ_MESSAGES.id..ItemId.SEND_OFFLINE_AFTER_ONLINE.id) {
            val disabledCount = with(currentSettings) {
                listOf(
                    sendReadMessagePacketsLocked,
                    sendReadStoryPacketsLocked,
                    sendOnlinePacketsLocked,
                    sendUploadProgressLocked,
                    sendOfflinePacketAfterOnlineLocked,
                ).count { it }
            }

            val wannaDisable = (item.id == ItemId.DONT_READ_MESSAGES.id && !currentSettings.sendReadMessagePacketsLocked) ||
                    (item.id == ItemId.DONT_READ_STORIES.id && !currentSettings.sendReadStoryPacketsLocked) ||
                    (item.id == ItemId.DONT_SEND_ONLINE.id && !currentSettings.sendOnlinePacketsLocked) ||
                    (item.id == ItemId.DONT_SEND_UPLOAD.id && !currentSettings.sendUploadProgressLocked) ||
                    (item.id == ItemId.SEND_OFFLINE_AFTER_ONLINE.id && !currentSettings.sendOfflinePacketAfterOnlineLocked)

            if (disabledCount == 4 && wannaDisable) {
                BotWebViewVibrationEffect.NOTIFICATION_WARNING.vibrate()
                return false
            }

            when (ItemId.entries[item.id - 1]) {
                ItemId.DONT_READ_MESSAGES -> currentSettings.sendReadMessagePacketsLocked = !currentSettings.sendReadMessagePacketsLocked
                ItemId.DONT_READ_STORIES -> currentSettings.sendReadStoryPacketsLocked = !currentSettings.sendReadStoryPacketsLocked
                ItemId.DONT_SEND_ONLINE -> currentSettings.sendOnlinePacketsLocked = !currentSettings.sendOnlinePacketsLocked
                ItemId.DONT_SEND_UPLOAD -> currentSettings.sendUploadProgressLocked = !currentSettings.sendUploadProgressLocked
                ItemId.SEND_OFFLINE_AFTER_ONLINE -> currentSettings.sendOfflinePacketAfterOnlineLocked = !currentSettings.sendOfflinePacketAfterOnlineLocked
                else -> return super.onLongClick(item, view, position, x, y)
            }
            currentSettings.save()
            listView.adapter.update(true)
            return true
        }
        return super.onLongClick(item, view, position, x, y)
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > ItemId.entries.size) return
        when (ItemId.entries[item.id - 1]) {
            ItemId.GHOST_MODE -> {
                ghostModeMenuExpanded = !ghostModeMenuExpanded
                listView.adapter.update(true)
            }
            ItemId.DONT_READ_MESSAGES -> {
                if (currentSettings.sendReadMessagePacketsLocked) return
                currentSettings.sendReadMessagePackets = !currentSettings.sendReadMessagePackets
                currentSettings.save()
                listView.adapter.update(true)
            }
            ItemId.DONT_READ_STORIES -> {
                if (currentSettings.sendReadStoryPacketsLocked) return
                currentSettings.sendReadStoryPackets = !currentSettings.sendReadStoryPackets
                currentSettings.save()
                listView.adapter.update(true)
            }
            ItemId.DONT_SEND_ONLINE -> {
                if (currentSettings.sendOnlinePacketsLocked) return
                currentSettings.sendOnlinePackets = !currentSettings.sendOnlinePackets
                currentSettings.save()
                listView.adapter.update(true)
            }
            ItemId.DONT_SEND_UPLOAD -> {
                if (currentSettings.sendUploadProgressLocked) return
                currentSettings.sendUploadProgress = !currentSettings.sendUploadProgress
                currentSettings.save()
                listView.adapter.update(true)
            }
            ItemId.SEND_OFFLINE_AFTER_ONLINE -> {
                if (currentSettings.sendOfflinePacketAfterOnlineLocked) return
                currentSettings.sendOfflinePacketAfterOnline = !currentSettings.sendOfflinePacketAfterOnline
                currentSettings.save()
                if (currentSettings.sendOfflinePacketAfterOnline) {
                    for (account in getGhostModeAccounts(currentSettings)) {
                        AyuWorker.setOnline(account, true)
                    }
                }
                listView.adapter.update(true)
            }
            ItemId.MARK_READ_AFTER_ACTION -> {
                currentSettings.markReadAfterAction = !currentSettings.markReadAfterAction
                currentSettings.save()
                if (currentSettings.markReadAfterAction && currentSettings.useScheduledMessages) {
                    currentSettings.useScheduledMessages = false
                    currentSettings.save()
                }
                listView.adapter.update(true)
            }
            ItemId.USE_SCHEDULED -> {
                currentSettings.useScheduledMessages = !currentSettings.useScheduledMessages
                currentSettings.save()
                AyuState.resetGhostMode()
                if (currentSettings.useScheduledMessages && currentSettings.markReadAfterAction) {
                    currentSettings.markReadAfterAction = false
                    currentSettings.save()
                }
                listView.adapter.update(true)
            }
            ItemId.SEND_WITHOUT_SOUND -> {
                parentActivity ?: return
                showListDialog(item, sendWithoutSoundItems, getString(R.string.SendWithoutSoundByDefault), currentSettings.sendWithoutSound) { i ->
                    if (currentSettings.sendWithoutSound == i) return@showListDialog
                    currentSettings.sendWithoutSound = i
                    currentSettings.save()
                }
            }
            ItemId.SUGGEST_BEFORE_STORY -> {
                currentSettings.suggestGhostModeBeforeViewingStory = !currentSettings.suggestGhostModeBeforeViewingStory
                currentSettings.save()
                listView.adapter.update(true)
            }
            else -> {}
        }
    }

    override fun getTitle(): String = getString(R.string.CategoryGhostMode)
}
