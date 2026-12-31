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
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.appearance.AppNavigationPreferencesActivity
import com.exteragram.messenger.utils.network.RemoteUtils
import com.radolyn.ayugram.deletedIcon
import com.radolyn.ayugram.deletedIconColor
import com.radolyn.ayugram.disableAds
import com.radolyn.ayugram.displayGhostStatus
import com.radolyn.ayugram.keepAliveService
import com.radolyn.ayugram.localPremium
import com.radolyn.ayugram.preferences.components.DeletedMessagePreviewCell
import com.radolyn.ayugram.sawLocalPremiumAlert
import com.radolyn.ayugram.semiTransparentDeletedMessages
import com.radolyn.ayugram.ui.AlertUtils
import com.radolyn.ayugram.utils.AyuMessageUtils
import com.radolyn.ayugram.utils.fcm.CloudMessagingUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.ColoredImageSpan
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.LaunchActivity
import org.telegram.ui.PeerColorActivity
import org.telegram.ui.Stories.recorder.HintView2
import java.util.ArrayList

class CustomizationPreferencesActivity : BasePreferencesActivity() {

    companion object {
        private val deletedMarkIcons = intArrayOf(
            R.drawable.msg_block,
            R.drawable.ayu_trash_bin_preview,
            R.drawable.ayu_cross_preview,
            R.drawable.ayu_eye_crossed_preview
        )
    }

    private enum class ItemId {
        MESSAGES_PREVIEW,
        SEMI_TRANSPARENT,
        DELETED_ICON,
        DELETED_ICON_COLOR,
        APP_NAVIGATION_SETTINGS,
        PILL_STACK,
        GESTURES,
        KEEP_ALIVE,
        LOCAL_PREMIUM,
        DISPLAY_GHOST_STATUS,
        DISABLE_ADS;

        val id: Int = ordinal + 1
    }

    private lateinit var deletedMarks: Array<CharSequence>

    private var deletedMessagesCell: DeletedMessagesCell? = null
    private var colorPicker: PeerColorActivity.PeerColorGrid? = null

    private var keepAliveServiceHint: HintView2? = null

    override fun initializeOptionStrings() {
        deletedMarks = arrayOf(
            getString(R.string.DeletedMarkNothing),
            getString(R.string.DeletedMarkTrashBin),
            getString(R.string.DeletedMarkCross),
            getString(R.string.DeletedMarkEyeCrossed)
        )
    }

    override fun createView(context: Context): View {
        val contentView = super.createView(context)
        val frameLayout = contentView as FrameLayout

        val hint = HintView2(getContext(), HintView2.DIRECTION_TOP)
            .setMultilineText(true)
            .setTextAlign(Layout.Alignment.ALIGN_NORMAL)
            .setDuration(3500)
            .setHideByTouch(true)
            .useScale(true)
            .setCloseButton(false)
            .setRounding(8f)
        keepAliveServiceHint = hint

        var text: CharSequence = ""
        if (!CloudMessagingUtils.spoofingNeeded()) {
            text = AndroidUtilities.replaceSingleTag(getString(R.string.KeepAliveServiceNote), Theme.key_undo_cancelColor, 0) {
                hideKeepAliveServiceHint()
                messagesController.openByUserName(RemoteUtils.getStringConfigValue(RemoteUtils.Ayu.FCM_CHANNEL, "ayugramfcm"), this, 1)
            }
        }
        hint.setText(text)
        hint.setMaxWidthPx(HintView2.measureCorrectly(hint.text, hint.textPaint).toInt())
        frameLayout.addView(hint, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 120f, Gravity.TOP or Gravity.FILL_HORIZONTAL, 16f, 0f, 0f, 0f))

        listView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val hintView = keepAliveServiceHint
                if (hintView != null && hintView.isShown) {
                    hintView.translationY = maxOf(0f, hintView.translationY - dy)
                    hideKeepAliveServiceHint()
                }
            }
        })

        return contentView
    }

    private fun hideKeepAliveServiceHint() {
        keepAliveServiceHint?.let { if (it.shown()) it.hide() }
    }

    override fun onPause() {
        super.onPause()
        hideKeepAliveServiceHint()
    }

    override fun onFragmentDestroy() {
        super.onFragmentDestroy()
        hideKeepAliveServiceHint()
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.CategoryCustomization)))
        if (deletedMessagesCell == null)
            deletedMessagesCell = DeletedMessagesCell(context)
        items.add(UItem.asCustom(ItemId.MESSAGES_PREVIEW.id, deletedMessagesCell))
        items.add(uCheck(ItemId.SEMI_TRANSPARENT, getString(R.string.SemiTransparentDeletedMessages), semiTransparentDeletedMessages, linkAlias = "translucentDeletedMessages"))

        items.add(uButton(ItemId.DELETED_ICON, getString(R.string.DeletedMarkText), value = getDeletedIconPreview(), linkAlias = "deletedMark"))
        if (deletedIcon != 0) {
            if (colorPicker == null) {
                val picker = PeerColorActivity.PeerColorGrid(context, PeerColorActivity.PeerColorGrid.TYPE_DELETED_MARK, currentAccount, resourceProvider)
                picker.setOverrideColors(
                    intArrayOf(
                        Theme.getColor(Theme.key_chat_inTimeText),
                        AyuMessageUtils.deletedColors[0],
                        AyuMessageUtils.deletedColors[1],
                        AyuMessageUtils.deletedColors[2],
                        AyuMessageUtils.deletedColors[3],
                        AyuMessageUtils.deletedColors[4],
                        AyuMessageUtils.deletedColors[5],
                        AyuMessageUtils.deletedColors[6]
                    )
                )
                picker.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite))
                picker.setSelected(deletedIconColor, false)
                picker.setDragSelectionEnabled(false)
                picker.setOnColorClick { colorId ->
                    picker.setSelected(colorId, true)
                    deletedIconColor = colorId
                    AyuMessageUtils.reinitializeIcons()
                    deletedMessagesCell?.invalidateTime()
                }
                picker.setDivider(false)
                colorPicker = picker
            }
            items.add(
                UItem.asCustom(ItemId.DELETED_ICON_COLOR.id, colorPicker)
                    // .setSearchable(this) doesn't have text so not searchable
                    .setLinkAlias("deletedMarkColor", this)
            )
        }

        items.add(UItem.asShadow())

        items.add(uButton(ItemId.APP_NAVIGATION_SETTINGS, getString(R.string.AppNavigation), R.drawable.msg_newphone, subtext = getString(R.string.AppNavigationInfo), searchable = false))
        items.add(uButton(ItemId.PILL_STACK, getString(R.string.PillStackPills), R.drawable.outline_header_search, subtext = getString(R.string.PillStackPillsInfo), searchable = false))
        items.add(uButton(ItemId.GESTURES, getString(R.string.Gestures), R.drawable.msg_reactions, subtext = getString(R.string.GesturesInfo), searchable = false))
        items.add(UItem.asShadow(getString(R.string.CustomizationOtherSectionsInfo)))

        items.add(UItem.asHeader(getString(R.string.QoLTogglesHeader)))
        items.add(uCheck(ItemId.KEEP_ALIVE, getString(R.string.KeepAliveService), keepAliveService, linkAlias = "keepAliveService"))
        items.add(uCheck(ItemId.LOCAL_PREMIUM, getString(R.string.LocalPremium), localPremium, linkAlias = "localPremium"))
        items.add(uCheck(ItemId.DISABLE_ADS, getString(R.string.DisableAds), disableAds, linkAlias = "disableAds"))
        items.add(uCheck(ItemId.DISPLAY_GHOST_STATUS, getString(R.string.DisplayGhostStatus), displayGhostStatus, linkAlias = "displayGhostStatus"))
        items.add(UItem.asShadow(getString(R.string.DisplayGhostStatusDescription)))
    }

    private fun toggleLocalPremium(item: UItem, anchorView: View, touchedX: Float, touchedY: Float) {
        toggleBooleanSettingAndRefresh(item) { localPremium = it }
        messagesController.updatePremium(localPremium)
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.currentUserPremiumStatusChanged)
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.mainUserInfoChanged)
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.premiumStatusChangedGlobal)
        mediaDataController.loadPremiumPromo(false)
        mediaDataController.loadReactions(false, null)
        if (localPremium) {
            var x = touchedX
            var y = touchedY
            var view = anchorView
            var skip = false
            while (view !== fragmentView) {
                val parent = view.parent
                if (parent == null) {
                    skip = true
                    break
                }
                x += view.x
                y += view.y
                view = parent as View
            }
            y += fragmentView.top
            if (AndroidUtilities.isTablet()) {
                val pv = parentLayout.view
                x += pv.x + pv.paddingLeft
                y += pv.y + pv.paddingTop
            }
            if (!skip) LaunchActivity.makeRipple(x, y, 0.9f)
            if (!sawLocalPremiumAlert) AlertUtils.showLocalPremiumAlert(this)
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > ItemId.entries.size) return
        val clickedItem = ItemId.entries[item.id - 1]
        when (clickedItem) {
            ItemId.SEMI_TRANSPARENT -> {
                toggleBooleanSettingAndRefresh(item) { semiTransparentDeletedMessages = it }
                deletedMessagesCell?.animateSemiTransparency(semiTransparentDeletedMessages)
            }
            ItemId.DELETED_ICON -> showDeletedIconDialog()
            ItemId.APP_NAVIGATION_SETTINGS -> presentFragment(AppNavigationPreferencesActivity())
            ItemId.PILL_STACK -> presentFragment(PillStackPreferencesActivity())
            ItemId.GESTURES -> {
                val fragment = ChatsPreferencesActivity()
                presentFragment(fragment)
                AndroidUtilities.runOnUIThread { fragment.scrollToItem(ChatsPreferencesActivity.ChatsItem.DOUBLE_TAP_ACTION.id) }
            }
            ItemId.KEEP_ALIVE -> {
                toggleBooleanSettingAndRefresh(item) { keepAliveService = it }
                // let the running service promote or demote itself right away
                ApplicationLoader.startPushService()
                if (!CloudMessagingUtils.spoofingNeeded() && keepAliveServiceHint?.shown() == false) {
                    val checkBox = (view as TextCheckCell).checkBox
                    val loc = IntArray(2)
                    checkBox.getLocationInWindow(loc)
                    val checkBoxCenterX = loc[0] + checkBox.width / 2f
                    if (AndroidUtilities.isTablet()) {
                        val pv = parentLayout.view
                        loc[1] -= (pv.y + pv.paddingTop).toInt()
                    }
                    keepAliveServiceHint?.apply {
                        val hintLoc = IntArray(2)
                        getLocationInWindow(hintLoc)
                        translationY = (loc[1] + checkBox.height - fragmentView.top + AndroidUtilities.dp(4f)).toFloat()
                        setJointPx(0f, checkBoxCenterX - hintLoc[0])
                        show()
                    }
                }
            }
            ItemId.LOCAL_PREMIUM -> toggleLocalPremium(item, view, x, y)
            ItemId.DISPLAY_GHOST_STATUS -> {
                toggleBooleanSettingAndRefresh(item) { displayGhostStatus = it }
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(NotificationCenter.currentUserPremiumStatusChanged)
            }
            ItemId.DISABLE_ADS -> toggleBooleanSettingAndRefresh(item) { disableAds = it }
            else -> {}
        }
    }

    override fun getTitle(): String = getString(R.string.CategoryCustomization)

    private fun getDeletedIconPreview(): CharSequence {
        val icon = AyuMessageUtils.getDeletedIconPreviewDrawable()?.let { it.constantState?.newDrawable()?.mutate() ?: it }
        val iconSb = SpannableStringBuilder("\u200B".repeat(deletedIcon + 1))
        if (icon != null) {
            val s = ColoredImageSpan(icon)
            s.setOverrideColor(Theme.getColor(Theme.key_chat_inTimeText, resourceProvider))
            s.setTranslateX(-AndroidUtilities.dp(7f).toFloat())
            iconSb.setSpan(s, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return iconSb
    }

    private fun showDeletedIconDialog() {
        parentActivity ?: return
        val options = deletedMarks
        val builder = AlertDialog.Builder(context, resourceProvider)
        builder.setTitle(getString(R.string.DeletedMarkText))

        val linearLayout = LinearLayout(context)
        linearLayout.orientation = LinearLayout.VERTICAL
        builder.setView(linearLayout)

        val iconColorFilter = PorterDuffColorFilter(
            Theme.getColor(Theme.key_chat_inTimeText, resourceProvider),
            PorterDuff.Mode.SRC_IN
        )
        val textColor = Theme.getColor(Theme.key_dialogTextBlack, resourceProvider)
        for (i in options.indices) {
            val row = FrameLayout(context)
            row.setPadding(AndroidUtilities.dp(23f), 0, AndroidUtilities.dp(23f), 0)
            row.tag = i
            row.background = Theme.createSelectorDrawable(
                Theme.getColor(Theme.key_dialogButtonSelector, resourceProvider),
                2
            )

            val imageView = ImageView(context)
            imageView.scaleType = ImageView.ScaleType.CENTER
            val hasIcon = deletedMarkIcons[i] != 0
            if (hasIcon) {
                imageView.setImageResource(deletedMarkIcons[i])
                imageView.setColorFilter(iconColorFilter)
            } else {
                imageView.visibility = View.INVISIBLE
            }
            row.addView(imageView, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT,
                40,
                Gravity.CENTER_VERTICAL or (if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT)
            ))

            val textView = TextView(context)
            textView.setLines(1)
            textView.setSingleLine(true)
            textView.ellipsize = TextUtils.TruncateAt.END
            textView.setTextColor(textColor)
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            textView.typeface = AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)
            textView.text = options[i]
            textView.setPadding(
                if (LocaleController.isRTL) 0 else AndroidUtilities.dp(46f),
                0,
                if (LocaleController.isRTL) AndroidUtilities.dp(46f) else 0,
                0
            )
            row.addView(textView, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT,
                LayoutHelper.WRAP_CONTENT,
                (if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
            ))

            linearLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50))
            row.setOnClickListener { v ->
                builder.dismissRunnable.run()
                updateDeletedIcon(v.tag as Int)
            }
        }
        builder.setNegativeButton(getString(R.string.Cancel), null)
        builder.show()
    }

    private fun updateDeletedIcon(icon: Int) {
        if (deletedIcon == icon) return
        deletedIcon = icon
        parentLayout.rebuildAllFragmentViews(false, false)
        (listView.findViewByItemId(ItemId.DELETED_ICON.id) as? TextCell)?.setValue(getDeletedIconPreview(), false)
        listView.adapter?.update(true)
        deletedMessagesCell?.invalidateTime()
    }

    private inner class DeletedMessagesCell(context: Context) : FrameLayout(context) {
        private val messagesCell: DeletedMessagePreviewCell

        init {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite))
            setWillNotDraw(false)
            messagesCell = DeletedMessagePreviewCell(context, parentLayout)
            messagesCell.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(messagesCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.LEFT or Gravity.TOP, 0f, 0f, 0f, 0f))
        }

        override fun invalidate() {
            super.invalidate()
            messagesCell.invalidate()
        }

        fun invalidateTime() = messagesCell.invalidateTime()

        fun animateSemiTransparency(newValue: Boolean) = messagesCell.animateSemiTransparency(newValue)
    }
}
