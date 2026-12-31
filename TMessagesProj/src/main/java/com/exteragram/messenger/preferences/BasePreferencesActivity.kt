/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Parcelable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.collection.LongSparseArray
import androidx.core.graphics.ColorUtils
import androidx.core.util.Consumer
import androidx.recyclerview.widget.LinearLayoutManager
import com.exteragram.messenger.preferences.utils.SettingsRegistry
import com.exteragram.messenger.utils.ui.ChatHeaderUiHelper
import com.exteragram.messenger.utils.ui.PopupUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.formatString
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.SavedMessagesController
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuSubItem
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.CheckBoxCell
import org.telegram.ui.ChatActivity
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.Bulletin
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.ShareAlert
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl
import org.telegram.ui.Dictation.DictationController
import org.telegram.ui.Gifts.GiftMarketMorphMenu
import java.util.ArrayList
import kotlin.math.roundToInt
import androidx.core.graphics.withTranslation
import androidx.core.view.isVisible

abstract class BasePreferencesActivity : BaseFragment() {

    internal lateinit var listView: UniversalRecyclerView
    private var pinnedHeader: View? = null
    protected lateinit var layoutManager: LinearLayoutManager
    private var headerFadeView: View? = null
    private var recyclerViewState: Parcelable? = null

    protected open val pinnedHeaderHeight = 48f
    protected open val pinnedHeaderMargin = 7f
    protected open val pinnedHeaderGap = 4f
    protected open val pinnedHeaderInset: Float
        get() = pinnedHeaderHeight + pinnedHeaderGap + 4.5f
    private var pinnedHeaderVisibility = 1f
    private var pinnedHeaderVisible = true
    private var pinnedHeaderAnimator: ValueAnimator? = null
    private var topInset = AndroidUtilities.statusBarHeight
    private var listMenu: GiftMarketMorphMenu? = null
    private var itemOptionsGlassColors: BlurredBackgroundColorProvider? = null
    private val listMenuLocation = IntArray(2)
    private val listMenuParentLocation = IntArray(2)
    private val switchGroups = ArrayList<SwitchGroup>()

    override fun createView(context: Context): View {
        initializeOptionStrings()

        actionBar.apply {
            setBackButtonImage(R.drawable.ic_ab_back)
            setAllowOverlayTitle(false)
            setTitle(this@BasePreferencesActivity.getTitle())
            setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
                override fun onItemClick(id: Int) {
                    if (id == -1) finishFragment()
                }
            })
            setCastShadows(false)
            setAddToContainer(false)
        }

        val contentView = HeaderContentView(context)
        contentView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray))

        actionBar.menu ?: actionBar.createMenu()

        val simpleGlass = baseSimpleGlass

        actionBar.apply {
            setGlassPadding(dp(12f))
            setGlassTitleTextSize(20)
            setupGlass(simpleGlass.factory, BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()))
            setMenuGlass(simpleGlass.menuFactory, simpleGlass.menuGlassSource)
            setMenuRise(dp(8f))
            setMenuOverlayProvider(::getSimpleMenuOverlay)
            ChatHeaderUiHelper.applyChatHeaderGlassStyle(this, true)
            setGlassSearchMorph(true)
            setTitleColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
            setItemsColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), false)
            setItemsBackgroundColor(getThemedColor(Theme.key_listSelector), false)
        }

        pinnedHeader = createPinnedHeader(context, simpleGlass.factory)

        listView = UniversalRecyclerView(this, ::fillItems, ::onClick, ::onLongClick).apply {
            setSections()
            if (needHideTitle()) actionBar.setAdaptiveBackground(this, true)
            adapter.setApplyBackground(false)
            setClipToPadding(false)
            setPadding(0, getListTopPadding(topInset) + getPinnedHeaderOffset(), 0, 0)

            setLayoutManager(LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false).also {
                this@BasePreferencesActivity.layoutManager = it
            })
            recyclerViewState?.let {
                this@BasePreferencesActivity.layoutManager.onRestoreInstanceState(it)
                recyclerViewState = null
            }
        }

        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        simpleGlass.setViews(contentView, listView, null, resourceProvider)

        if (hasHeaderFade()) {
            headerFadeView = View(context).apply {
                background = simpleGlass.createActionBarFadeDrawable(this)
            }
            contentView.addView(headerFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP))
        }

        pinnedHeader?.let {
            setPinnedHeaderVisibility(pinnedHeaderVisibility)
            contentView.addView(it, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, pinnedHeaderHeight, Gravity.TOP, pinnedHeaderMargin, 0f, pinnedHeaderMargin, 0f))
            updatePinnedHeaderPosition()
        }

        contentView.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP))

        fragmentView = contentView
        return fragmentView
    }

    internal fun updateHeaderFade() {
        headerFadeView?.let(baseSimpleGlass::updateActionBarFadeDrawable)
    }

    override fun clearViews() {
        if (fragmentView != null && ::layoutManager.isInitialized) {
            recyclerViewState = layoutManager.onSaveInstanceState()
        }
        pinnedHeaderAnimator?.cancel()
        pinnedHeaderAnimator = null
        pinnedHeader = null
        headerFadeView = null
        listMenu = null
        itemOptionsGlassColors = null
        super.clearViews()
    }

    private inner class HeaderContentView(context: Context) : FrameLayout(context), Theme.Colorable {

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            headerFadeView?.let {
                val height = actionBar.measuredHeight + getPinnedHeaderOffset()
                if (it.measuredHeight != height) {
                    it.layoutParams.height = height
                    it.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                }
            }
        }

        override fun updateColors() {
            setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray))
        }
    }

    override fun onResume() {
        super.onResume()
        listView.adapter?.update(false)
        Bulletin.addDelegate(this, object : Bulletin.Delegate {
            override fun getTopOffset(tag: Int): Int =
                AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight() + getPinnedHeaderOffset()
            override fun getBottomOffset(tag: Int): Int = getBulletinBottomOffset()
        })
    }

    protected open fun getBulletinBottomOffset(): Int = bottomInset

    override fun onPause() {
        super.onPause()
        Bulletin.removeDelegate(this)
    }

    override fun onBackPressed(invoked: Boolean): Boolean {
        val menu = listMenu
        if (menu != null && menu.isAttachedToWindow && !menu.isClosing) {
            if (invoked) menu.close(null)
            return false
        }
        return super.onBackPressed(invoked)
    }

    abstract fun getTitle(): String

    protected open fun initializeOptionStrings() {}

    internal fun registerSwitchGroup(group: SwitchGroup) {
        if (!switchGroups.contains(group)) {
            switchGroups.add(group)
        }
    }

    fun scrollToItem(itemId: Int) {
        if (!::listView.isInitialized) return
        if (switchGroups.any { it.expandForChild(itemId) }) {
            listView.adapter?.update(false)
        }
        val position = listView.findPositionByItemId(itemId)
        if (position in 0 until (listView.adapter?.itemCount ?: 0)) {
            layoutManager.scrollToPositionWithOffset(position, dp(80f))
            listView.highlightRow { listView.findPositionByItemId(itemId) }
        } else {
            SettingsRegistry.getInstance().onSettingNotFound(this)
        }
    }

    protected fun showListDialog(
        item: UItem,
        options: Array<out CharSequence>,
        title: String,
        currentValue: Int,
        onSelected: PopupUtils.OnItemClickListener
    ) = showListDialog(item, options, null, title, currentValue, onSelected)

    @JvmOverloads
    protected fun showListDialog(
        item: UItem,
        options: Array<out CharSequence>,
        icons: IntArray?,
        title: String,
        currentValue: Int,
        onSelected: PopupUtils.OnItemClickListener,
        useRadioCell: Boolean = icons == null,
        skipIfValueNotUpdated: Boolean = true
    ) {
        parentActivity ?: return
        val onItemClick = PopupUtils.OnItemClickListener { i ->
            if (skipIfValueNotUpdated && currentValue == i) return@OnItemClickListener
            onSelected.onClick(i)

            val view = listView.findViewByItemId(item.id)
            if (view is TextCell) view.setValue(options[i], true)
            listView.adapter?.update(true)
        }
        if (showListMenu(item.id, options, icons, currentValue, onItemClick)) return
        PopupUtils.showDialog(options, icons, title, currentValue, context, onItemClick, resourceProvider, useRadioCell)
    }

    protected fun showListMenu(
        itemId: Int,
        options: Array<out CharSequence>,
        icons: IntArray?,
        currentValue: Int,
        onItemClick: PopupUtils.OnItemClickListener
    ): Boolean {
        val container = fragmentView as? FrameLayout ?: return false
        val cell = listView.findViewByItemId(itemId) as? TextCell ?: return false
        if (cell.valueTextView.visibility != View.VISIBLE && cell.subtitleView.visibility != View.VISIBLE) return false
        if (listMenu?.let { it.isAttachedToWindow && !it.isClosing } == true) return true

        val anchor = View(context)
        container.addView(anchor, FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.LEFT))
        placeListMenuAnchor(anchor, cell)

        lateinit var menu: GiftMarketMorphMenu
        menu = GiftMarketMorphMenu(context, anchor, resourceProvider) { canvas ->
            canvas.drawColor(getThemedColor(Theme.key_windowBackgroundGray))
            listView.getLocationInWindow(listMenuLocation)
            menu.getLocationInWindow(listMenuParentLocation)
            canvas.withTranslation(
                (listMenuLocation[0] - listMenuParentLocation[0]).toFloat(),
                (listMenuLocation[1] - listMenuParentLocation[1]).toFloat()
            ) {
                listView.draw(this)
            }
        }
        val visibleHeight = listView.height - listView.paddingTop - listView.paddingBottom - dp(16f)
        menu.setMinWidth(220)
            .setMaxHeight((visibleHeight / AndroidUtilities.density).toInt())
            .setAnchorFill(0)
            .setKeepAnchorBackground(true)
            .setAnchorSync { (listView.findViewByItemId(itemId) as? TextCell)?.let { placeListMenuAnchor(anchor, it) } }

        val textColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText)
        options.forEachIndexed { i, option ->
            val icon = icons?.getOrNull(i) ?: 0
            val action = Runnable { onItemClick.onClick(i) }
            if (icon != 0) {
                val row = ActionBarMenuSubItem(context, 2, false, false, resourceProvider)
                row.setTextAndIcon(option, icon)
                row.setChecked(i == currentValue)
                menu.addRow(row, 48, action)
            } else {
                menu.addRow(DictationController.makeCheckRow(context, option, textColor, i == currentValue), 44, action)
            }
        }
        menu.setOnClosed {
            container.removeView(anchor)
            if (listMenu === menu) listMenu = null
        }
        container.addView(menu, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            bottomMargin = listView.paddingBottom
        })
        listMenu = menu
        menu.open()
        return true
    }

    private fun placeListMenuAnchor(anchor: View, cell: TextCell) {
        val container = anchor.parent as? View ?: return
        val value = cell.valueTextView
        val subtitle = cell.subtitleView
        container.getLocationInWindow(listMenuParentLocation)
        cell.getLocationInWindow(listMenuLocation)
        val textWidth: Int
        val textLeft: Int
        val lineTop: Int
        val lineHeight: Int
        val height: Int
        if (value.isVisible) {
            textWidth = value.finalWidth()
            textLeft = if (LocaleController.isRTL) value.left else value.right - textWidth
            lineTop = 0
            lineHeight = cell.height
            height = dp(34f)
        } else {
            textWidth = subtitle.textWidth
            textLeft = if (LocaleController.isRTL) subtitle.right - textWidth else subtitle.left
            lineTop = subtitle.top
            lineHeight = subtitle.textHeight
            height = dp(26f)
        }
        val width = textWidth + dp(12f)
        val left = listMenuLocation[0] - listMenuParentLocation[0] + textLeft - dp(6f)
        val top = listMenuLocation[1] - listMenuParentLocation[1] + lineTop + (lineHeight - height) / 2
        if (anchor.left == left && anchor.top == top && anchor.width == width && anchor.height == height) return
        (anchor.layoutParams as FrameLayout.LayoutParams).also {
            it.leftMargin = left
            it.topMargin = top
            it.width = width
            it.height = height
        }
        anchor.layout(left, top, left + width, top + height)
    }

    protected fun showRestartBulletin() {
        BulletinFactory.of(this).createSimpleBulletin(
            R.raw.info,
            getString(R.string.RestartRequired),
            getString(R.string.BotUnblock)
        ) {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val mainIntent = Intent.makeRestartActivityTask(intent?.component)
            mainIntent.setPackage(context.packageName)
            context.startActivity(mainIntent)
            Runtime.getRuntime().exit(0)
        }.show()
    }

    internal fun toggleBooleanSettingAndRefresh(item: UItem, stateSetter: Consumer<Boolean>) {
        val view = listView.findViewByItemId(item.id)
        val newValue = !item.checked
        stateSetter.accept(newValue)

        item.setChecked(newValue)
        when (view) {
            is CheckBoxCell -> view.setChecked(newValue, true)
            is TextCheckCell -> view.isChecked = newValue
        }
        listView.adapter?.update(true)
    }

    protected open fun needHideTitle(): Boolean = false

    protected open fun hasHeaderFade(): Boolean = true

    override fun isLightStatusBar(): Boolean {
        actionBar ?: return super.isLightStatusBar()
        return ChatHeaderUiHelper.isLightChatStatusBar(actionBar, getThemedColor(Theme.key_windowBackgroundGray), true)
    }

    protected abstract fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter)

    protected open fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {}

    protected open fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        SettingsRegistry.getInstance().getFirstSettingLink(this.javaClass, item)?.let {
            showCopyLinkOptions(view, it)
            return true
        }
        return false
    }

    override fun getItemOptionsGlassColors(): BlurredBackgroundColorProvider =
        itemOptionsGlassColors ?: BlurredBackgroundProviderBuilder(resourceProvider)
            .setBackgroundColor { r, isDark ->
                val target = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r)
                if (!BlurredBackgroundProviderImpl.checkBlurEnabled(r)) {
                    ColorUtils.setAlphaComponent(target, 255)
                } else {
                    val alpha = if (isDark) 0.85f else 0.825f
                    val card = Theme.getColor(Theme.key_windowBackgroundWhite, r)
                    val shift = if (isDark) -51 else -18
                    val under = Color.rgb(
                        (Color.red(card) + shift).coerceIn(0, 255),
                        (Color.green(card) + shift).coerceIn(0, 255),
                        (Color.blue(card) + shift).coerceIn(0, 255),
                    )
                    BlurredBackgroundProviderImpl.solveSrcColor(under, target, alpha)
                }
            }
            .setStrokeColorTop(0xFFFFFFFF.toInt(), 0x20FFFFFF)
            .setStrokeColorBottom(0xFFFFFFFF.toInt(), 0x14FFFFFF)
            .setStrokeColorFull { r, _ -> Theme.getDividerColor(r) }
            .setShadowColor(0x26000000, 0x40000000)
            .setShadowLayer(AndroidUtilities.dpf2(4f), 0f, 0f)
            .setStrokeWidth(AndroidUtilities.dpf2(0.55f), AndroidUtilities.dpf2(0.55f))
            .setShadowAlwaysVisible()
            .build()
            .also { itemOptionsGlassColors = it }

    protected fun showConfirmResetDialog(
        title: CharSequence,
        message: CharSequence,
        onConfirm: () -> Unit,
    ) {
        val activity = parentActivity ?: return
        val dialog = AlertDialog.Builder(activity, resourceProvider).apply {
            setTitle(title)
            setMessage(message)
            setPositiveButton(getString(R.string.Reset)) { _, _ -> onConfirm() }
            setNegativeButton(getString(R.string.Cancel), null)
        }.create()
        showDialog(dialog)
        dialog.redPositive()
    }

    protected fun showCopyLinkOptions(view: View, settingLink: String) {
        ItemOptions.makeOptions(this, view).apply {
            add(R.drawable.msg_copy, getString(R.string.CopyLink)) {
                if (AndroidUtilities.addToClipboard(settingLink))
                    BulletinFactory.of(this@BasePreferencesActivity).createCopyBulletin(getString(R.string.LinkCopied)).show()
            }

            add(R.drawable.msg_share, getString(R.string.ShareLink)) { showShareLinkAlert(settingLink) }

            setScrimViewBackground(listView.getClipBackground(view))
            setDismissOnMoveOutside(true)
            show()
        }
    }

    protected fun showShareLinkAlert(
        link: String,
        @StringRes savedMessagesRes: Int = R.string.SettingLinkToSavedMessages,
        @StringRes userRes: Int = R.string.SettingLinkToUser,
        @StringRes chatsRes: Int = R.string.SettingLinkToChats,
    ) {
        showDialog(object : ShareAlert(context, null, link, false, link, false, resourceProvider) {
            override fun onSend(dialogIds: LongSparseArray<TLGen_Dialog>?, count: Int, topic: TLRPC.TL_forumTopic?, showToast: Boolean) {
                if (showToast) showSentBulletin(dialogIds, savedMessagesRes, userRes, chatsRes)
            }
        })
    }

    fun showSentBulletin(
        dialogIds: LongSparseArray<TLGen_Dialog>?,
        @StringRes savedMessagesRes: Int,
        @StringRes userRes: Int,
        @StringRes chatsRes: Int,
        top: Boolean = true,
    ) {
        if (dialogIds == null || dialogIds.size() == 0) return

        val messageText: CharSequence = if (dialogIds.size() == 1) {
            val dialogId = dialogIds.keyAt(0)
            if (dialogId == 0L || dialogId == userConfig.clientUserId)
                AndroidUtilities.replaceSingleTag(getString(savedMessagesRes), -1, AndroidUtilities.REPLACING_TAG_TYPE_LINKBOLD, SavedMessagesController::openSavedMessages)
            else
                AndroidUtilities.replaceSingleTag(formatString(userRes, messagesController.getPeerName(dialogId, true)), -1, AndroidUtilities.REPLACING_TAG_TYPE_LINKBOLD) {
                    presentFragment(ChatActivity.of(dialogId))
                }
        } else {
            AndroidUtilities.replaceTags(formatString(chatsRes, LocaleController.formatPluralString("Chats", dialogIds.size())))
        }

        BulletinFactory.of(this).createSimpleBulletin(R.raw.forward, messageText, 2).apply {
            hideAfterBottomSheet = false
            show(top)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun isSupportEdgeToEdge(): Boolean = true

    override fun onInsets(left: Int, top: Int, right: Int, bottom: Int) {
        topInset = top
        listView.apply {
            setPadding(0, getListTopPadding(top) + getPinnedHeaderOffset(), 0, bottom)
            setClipToPadding(false)
        }
        updatePinnedHeaderPosition()
    }

    protected open fun getListTopPadding(topInset: Int): Int =
        topInset + ActionBar.getCurrentActionBarHeight()

    protected open fun createPinnedHeader(context: Context, glassFactory: BlurredBackgroundDrawableViewFactory): View? = null

    protected fun getPinnedHeaderOffset(): Int =
        if (pinnedHeader != null) (dp(pinnedHeaderInset) * pinnedHeaderVisibility).roundToInt() else 0

    protected fun setPinnedHeaderVisible(visible: Boolean, animated: Boolean) {
        if (pinnedHeaderVisible == visible && (animated || pinnedHeaderAnimator == null)) return
        pinnedHeaderVisible = visible
        pinnedHeaderAnimator?.cancel()
        pinnedHeaderAnimator = null
        val target = if (visible) 1f else 0f
        if (!animated || fragmentView == null) {
            setPinnedHeaderVisibility(target)
            return
        }
        pinnedHeaderAnimator = ValueAnimator.ofFloat(pinnedHeaderVisibility, target).apply {
            addUpdateListener { animation -> setPinnedHeaderVisibility(animation.animatedValue as Float) }
            duration = 350
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            start()
        }
    }

    private fun setPinnedHeaderVisibility(visibility: Float) {
        pinnedHeaderVisibility = visibility
        val header = pinnedHeader ?: return
        val scale = AndroidUtilities.lerp(0.98f, 1f, visibility)
        header.alpha = visibility
        header.scaleX = scale
        header.scaleY = scale
        header.visibility = if (visibility > 0f) View.VISIBLE else View.GONE
        if (fragmentView == null) return
        val atTop = !listView.canScrollVertically(-1)
        listView.setPadding(0, getListTopPadding(topInset) + getPinnedHeaderOffset(), 0, listView.paddingBottom)
        if (atTop) listView.scrollToPosition(0)
        updatePinnedHeaderPosition()
        headerFadeView?.requestLayout()
    }

    private fun updatePinnedHeaderPosition() {
        pinnedHeader?.translationY = getListTopPadding(topInset) + dp(pinnedHeaderGap) - (1f - pinnedHeaderVisibility) * dp(pinnedHeaderHeight)
    }

    internal fun uCheck(
        enumEntry: Enum<*>,
        text: CharSequence,
        checked: Boolean,
        subtext: CharSequence? = null,
        checkBoxIcon: Int = 0,
        searchable: Boolean = true,
        linkAlias: String? = null,
        multiline: Boolean = true,
        icon: Int = 0,
    ): UItem = uCheck(
        id = enumEntry.ordinal + 1,
        text = text,
        checked = checked,
        subtext = subtext,
        checkBoxIcon = checkBoxIcon,
        searchable = searchable,
        linkAlias = linkAlias,
        multiline = multiline,
        icon = icon,
    )

    internal fun uCheck(
        id: Int,
        text: CharSequence,
        checked: Boolean,
        subtext: CharSequence? = null,
        checkBoxIcon: Int = 0,
        searchable: Boolean = true,
        linkAlias: String? = null,
        multiline: Boolean = true,
        icon: Int = 0,
    ): UItem = when {
        subtext != null -> UItem.asCheck(id, text, subtext, multiline)
        else -> UItem.asCheck(id, text)
    }.apply {
        setChecked(checked)
        if (icon != 0) iconResId = icon
        if (checkBoxIcon != 0) setCheckBoxIcon(checkBoxIcon)
        if (searchable) setSearchable(this@BasePreferencesActivity)
        linkAlias?.let { setLinkAlias(it, this@BasePreferencesActivity) }
    }

    internal fun uButton(
        enumEntry: Enum<*>,
        text: CharSequence,
        icon: Int = 0,
        value: CharSequence? = null,
        subtext: CharSequence? = null,
        showDivider: Boolean? = null,
        searchable: Boolean = true,
        linkAlias: String? = null,
        red: Boolean = false,
        accent: Boolean = false,
        prioritizeTitleOverValue: Boolean? = null,
    ): UItem = uButton(
        id = enumEntry.ordinal + 1,
        text = text,
        icon = icon,
        value = value,
        subtext = subtext,
        showDivider = showDivider,
        searchable = searchable,
        linkAlias = linkAlias,
        red = red,
        accent = accent,
        prioritizeTitleOverValue = prioritizeTitleOverValue,
    )

    internal fun uButton(
        id: Int,
        text: CharSequence,
        icon: Int = 0,
        value: CharSequence? = null,
        subtext: CharSequence? = null,
        showDivider: Boolean? = null,
        searchable: Boolean = true,
        linkAlias: String? = null,
        red: Boolean = false,
        accent: Boolean = false,
        prioritizeTitleOverValue: Boolean? = null,
    ): UItem = when {
        !subtext.isNullOrEmpty() -> UItem.asButtonWithSubtext(id, icon, text, subtext, 64, 60)
        !value.isNullOrEmpty() && icon != 0 -> UItem.asButton(id, icon, text, value)
        !value.isNullOrEmpty() -> UItem.asButton(id, text, value)
        icon != 0 -> UItem.asButton(id, icon, text)
        else -> UItem.asButton(id, text)
    }.apply {
        if (red) red()
        if (accent) accent()
        if (searchable) setSearchable(this@BasePreferencesActivity)
        linkAlias?.let { setLinkAlias(it, this@BasePreferencesActivity) }
        showDivider?.let { showDivider(it) }
        prioritizeTitleOverValue?.let { prioritizeTitleOverValue(it) }
    }
}
