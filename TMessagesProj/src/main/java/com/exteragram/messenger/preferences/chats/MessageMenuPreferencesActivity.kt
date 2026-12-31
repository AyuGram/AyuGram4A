/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.chats

import android.content.Context
import android.view.View
import com.exteragram.messenger.*
import com.exteragram.messenger.ai.AiController
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.chats.components.MessageMenuPreviewCell
import com.exteragram.messenger.utils.addIf
import org.telegram.messenger.LiteMode
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.SharedConfig
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class MessageMenuPreferencesActivity : BasePreferencesActivity() {

    enum class MessageMenuItem {
        PREVIEW,
        STYLE,
        ELEVATED,
        ELEVATED_BLUR,
        GROUP,
        COPY_PHOTO,
        SAVE,
        REPEAT,
        CLEAR,
        HISTORY,
        REPORT,
        GENERATE,
        DETAILS;

        val id: Int = ordinal + 1
    }

    private val messageMenuStyles = MessageMenuStyle.entries.filter { it != MessageMenuStyle.FROSTED || LiteMode.isBlurSupported() }
    private var previewCell: MessageMenuPreviewCell? = null

    override fun getTitle(): String = getString(R.string.MessageMenu)

    override fun createView(context: Context): View {
        previewCell = MessageMenuPreviewCell(context, this, parentLayout, resourceProvider)
        return super.createView(context)
    }

    override fun onResume() {
        super.onResume()
        previewCell?.updateStyle()
    }

    override fun clearViews() {
        previewCell?.release()
        previewCell = null
        super.clearViews()
    }

    override fun onFragmentDestroy() {
        previewCell?.release()
        previewCell = null
        super.onFragmentDestroy()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asCustom(MessageMenuItem.PREVIEW.id, previewCell))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.Appearance)))
        items.add(uButton(MessageMenuItem.STYLE, getString(R.string.MessageMenuStyle), value = getMessageMenuStyleName(currentMessageMenuStyle()), linkAlias = "glassMessageMenu"))
        items.add(uCheck(MessageMenuItem.ELEVATED, getString(R.string.ElevatedMessageMenu), elevatedMessageMenu, getString(R.string.ElevatedMessageMenuInfo), linkAlias = "elevatedMessageMenu"))
        items.addIf(elevatedMessageMenu, uCheck(MessageMenuItem.ELEVATED_BLUR, getString(R.string.ElevatedMessageMenuBlur), elevatedMessageMenuBlur, linkAlias = "elevatedMessageMenuBlur"))
        items.add(uButton(MessageMenuItem.GROUP, getString(R.string.GroupMessageMenu), value = getGroupingModeName(messageMenuGroupingMode), linkAlias = "groupMessageMenu"))
        items.add(UItem.asShadow(getString(R.string.GroupMessageMenuInfo)))

        items.add(UItem.asHeader(getString(R.string.MessageMenuItems)))
        items.add(uCheck(MessageMenuItem.COPY_PHOTO, getString(R.string.CopyPhoto), showCopyPhotoButton, icon = R.drawable.msg_copy_photo, linkAlias = "messageMenuCopyPhoto"))
        items.add(uCheck(MessageMenuItem.SAVE, getString(R.string.Save), showSaveMessageButton, icon = R.drawable.msg_saved, linkAlias = "messageMenuSave"))
        items.add(uCheck(MessageMenuItem.REPEAT, getString(R.string.Repeat), showRepeatMessageButton, icon = R.drawable.msg_repeat, linkAlias = "messageMenuRepeat"))
        items.add(uCheck(MessageMenuItem.CLEAR, getString(R.string.Clear), showClearButton, icon = R.drawable.msg_clear, linkAlias = "messageMenuClear"))
        items.add(uCheck(MessageMenuItem.HISTORY, getString(R.string.MessageHistory), showHistoryButton, icon = R.drawable.msg_recent, linkAlias = "messageMenuHistory"))
        items.add(uCheck(MessageMenuItem.REPORT, getString(R.string.ReportChat), showReportButton, icon = R.drawable.msg_report, linkAlias = "messageMenuReport"))
        items.addIf(AiController.canUseAI(), uCheck(MessageMenuItem.GENERATE, getString(R.string.Generate), showGenerateButton, icon = R.drawable.ai_chat, linkAlias = "messageMenuGenerate"))
        items.add(uCheck(MessageMenuItem.DETAILS, getString(R.string.Details), showDetailsButton, icon = R.drawable.msg_info, linkAlias = "messageMenuDetails"))
        items.add(UItem.asShadow(getString(R.string.MessageMenuItemsInfo)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > MessageMenuItem.entries.size) return
        when (MessageMenuItem.entries[item.id - 1]) {
            MessageMenuItem.STYLE ->
                showListDialog(item, messageMenuStyles.map(::getMessageMenuStyleName).toTypedArray(), getString(R.string.MessageMenuStyle), messageMenuStyles.indexOf(currentMessageMenuStyle())) { i ->
                    messageMenuStyle = messageMenuStyles[i]
                    previewCell?.updateStyle()
                    if (messageMenuStyle == MessageMenuStyle.FROSTED) showBlurOffBulletin()
                }
            MessageMenuItem.ELEVATED -> {
                toggleBooleanSettingAndRefresh(item) { elevatedMessageMenu = it }
                previewCell?.updateElevated(true)
            }
            MessageMenuItem.ELEVATED_BLUR -> {
                toggleBooleanSettingAndRefresh(item) { elevatedMessageMenuBlur = it }
                previewCell?.updateBackdropBlur(true)
            }
            MessageMenuItem.GROUP ->
                showListDialog(item, MessageMenuGroupingMode.entries.map(::getGroupingModeName).toTypedArray(), getString(R.string.GroupMessageMenu), messageMenuGroupingMode.ordinal) { i ->
                    messageMenuGroupingMode = MessageMenuGroupingMode.entries[i]
                    previewCell?.updateGroupingMode(true)
                }
            MessageMenuItem.COPY_PHOTO -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_COPY_PHOTO) { showCopyPhotoButton = it }
            MessageMenuItem.SAVE -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_SAVE) { showSaveMessageButton = it }
            MessageMenuItem.REPEAT -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_REPEAT) { showRepeatMessageButton = it }
            MessageMenuItem.CLEAR -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_CLEAR) { showClearButton = it }
            MessageMenuItem.HISTORY -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_HISTORY) { showHistoryButton = it }
            MessageMenuItem.REPORT -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_REPORT) { showReportButton = it }
            MessageMenuItem.GENERATE -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_GENERATE) { showGenerateButton = it }
            MessageMenuItem.DETAILS -> toggleMenuItem(item, MessageMenuPreviewCell.ITEM_DETAILS) { showDetailsButton = it }
            MessageMenuItem.PREVIEW -> {}
        }
    }

    private fun toggleMenuItem(item: UItem, previewItemId: Int, setter: (Boolean) -> Unit) {
        var added = false
        toggleBooleanSettingAndRefresh(item) {
            added = it
            setter(it)
        }
        previewCell?.updateMenuItems(previewItemId, added, true)
    }

    private fun currentMessageMenuStyle() = if (messageMenuStyle in messageMenuStyles) messageMenuStyle else MessageMenuStyle.DEFAULT

    private fun getMessageMenuStyleName(style: MessageMenuStyle): CharSequence = getString(
        when (style) {
            MessageMenuStyle.DEFAULT -> R.string.Default
            MessageMenuStyle.FROSTED -> R.string.MessageMenuStyleFrosted
            MessageMenuStyle.GLASS -> R.string.MessageMenuStyleGlass
        }
    )

    private fun getGroupingModeName(mode: MessageMenuGroupingMode): CharSequence = getString(
        when (mode) {
            MessageMenuGroupingMode.OFF -> R.string.MessageMenuGroupingOff
            MessageMenuGroupingMode.BOTTOM -> R.string.MessageMenuGroupingBottom
            MessageMenuGroupingMode.TOP -> R.string.MessageMenuGroupingTop
        }
    )

    private fun showBlurOffBulletin() {
        if (SharedConfig.chatBlurEnabled() || !LiteMode.isBlurSupported()) return
        BulletinFactory.of(this).createSimpleBulletin(
            R.raw.info,
            getString(R.string.GlassMessageMenuBlurOff),
            getString(R.string.Enable)
        ) {
            LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR)
            previewCell?.updateStyle()
        }.show()
    }
}
