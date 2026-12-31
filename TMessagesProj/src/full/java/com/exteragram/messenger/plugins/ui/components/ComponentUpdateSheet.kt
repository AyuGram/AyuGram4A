/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui.components

import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.components.CheckBoxRow
import com.exteragram.messenger.pluginsPySdkAutoUpdate
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BottomSheetWithRecyclerListView
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Stories.recorder.ButtonWithCounterView

abstract class ComponentUpdateSheet(
    fragment: BaseFragment,
    iconRes: Int,
    title: CharSequence,
    version: String?,
    size: Long,
    buttonText: CharSequence,
) : BottomSheetWithRecyclerListView(
    fragment.parentActivity,
    fragment,
    false,
    false,
    false,
    true,
    ActionBarType.FADING,
    fragment.resourceProvider,
) {
    private val sheetTitle: CharSequence? = title
    private var listAdapter: UniversalAdapter? = null
    private var sheetContainer: FrameLayout? = null
    private var contentReady = false
    private var enableAutoUpdate = false
    private val headerView: View

    init {
        occupyNavigationBar = true
        setApplyBottomPadding(false)
        topPadding = 0.2f
        val sheetColor = getThemedColor(Theme.key_windowBackgroundGray)
        setBackgroundColor(sheetColor)
        actionBar.apply {
            setBackgroundColor(sheetColor)
            setCastShadows(false)
        }
        showShadow = false
        updateTitle()
        takeTranslationIntoAccount = true
        recyclerListView.apply {
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, 0)
            setSections()
        }

        headerView = buildHeader(iconRes, title, version, size)

        val button = ButtonWithCounterView(context, true, resourcesProvider).apply {
            setRound()
            setText(buttonText, false)
            setOnClickListener {
                onConfirm(enableAutoUpdate)
                dismiss()
            }
        }
        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetBottomBackdrop(sheetColor)
            @Suppress("DEPRECATION")
            setPadding(0, 0, 0, AndroidUtilities.navigationBarHeight)
            addView(
                button,
                LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, dp(48f)).apply {
                    val horizontal = backgroundPaddingLeft + dp(SECTION_GAP)
                    setMargins(horizontal, dp(12f), horizontal, dp(SECTION_GAP))
                }
            )
            if (!pluginsPySdkAutoUpdate) {
                val autoUpdateRow = CheckBoxRow(
                    context,
                    getString(R.string.PluginsPySdkAutoUpdate),
                    false,
                    resourcesProvider,
                ).apply {
                    onCheckedChange = { enableAutoUpdate = it }
                }
                addView(
                    autoUpdateRow,
                    LayoutHelper.createLinear(
                        LayoutHelper.WRAP_CONTENT,
                        LayoutHelper.WRAP_CONTENT,
                        Gravity.CENTER_HORIZONTAL,
                        0f,
                        0f,
                        0f,
                        8f
                    )
                )
            }
            addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                val height = bottom - top
                if (recyclerListView.paddingBottom != height) {
                    recyclerListView.setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, height)
                }
            }
        }
        sheetContainer?.addView(bottom, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM))
    }

    protected abstract fun fillContent(items: ArrayList<UItem>)

    protected abstract fun onConfirm(enableAutoUpdate: Boolean)

    protected fun contentReady() {
        contentReady = true
        listAdapter?.update(false)
        layoutManager.scrollToPositionWithOffset(0, 0)
    }

    override fun onViewCreated(containerView: FrameLayout) {
        super.onViewCreated(containerView)
        sheetContainer = containerView
    }

    override fun getTitle(): CharSequence = sheetTitle ?: ""

    override fun createAdapter(listView: RecyclerListView): RecyclerListView.SelectionAdapter =
        UniversalAdapter(
            listView,
            context,
            currentAccount,
            baseFragment?.classGuid ?: 0,
            true,
            this::fillItems,
            resourcesProvider,
        ).also {
            it.setApplyBackground(false)
            listAdapter = it
        }

    private fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        if (!contentReady) {
            return
        }
        items.add(UItem.asCustomShadow(headerView))
        items.add(UItem.asSpace(dp(20f)).also { it.transparent = true })
        fillContent(items)
    }

    protected fun addSection(items: ArrayList<UItem>, title: CharSequence) {
        items.add(UItem.asSpace(dp(SECTION_GAP)).also { it.transparent = true })
        items.add(pluginSheetHeader(title))
    }

    protected fun textCard(text: CharSequence): TextView = TextView(context).apply {
        gravity = Gravity.START
        typeface = AndroidUtilities.regular()
        movementMethod = AndroidUtilities.LinkMovementMethodMy()
        setLinkTextColor(getThemedColor(Theme.key_dialogTextLink))
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
        this.text = text
        setPadding(dp(16f), dp(14f), dp(16f), dp(12f))
    }

    private fun buildHeader(iconRes: Int, title: CharSequence, version: String?, size: Long): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL

            val icon = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(iconRes)
                colorFilter = PorterDuffColorFilter(
                    getThemedColor(Theme.key_featuredStickers_buttonText),
                    PorterDuff.Mode.SRC_IN
                )
                background = Theme.createCircleDrawable(dp(78f), getThemedColor(Theme.key_featuredStickers_addButton))
                val padding = dp(18f)
                setPadding(padding, padding, padding, padding)
            }
            addView(icon, LayoutHelper.createLinear(78, 78, Gravity.CENTER_HORIZONTAL, 0f, 28f, 0f, 0f))

            val titleView = TextView(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                typeface = AndroidUtilities.bold()
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
                setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
                text = title
            }
            addView(
                titleView,
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 40f, 16f, 40f, 0f)
            )

            val subtitle = listOfNotNull(
                version?.takeIf { it.isNotEmpty() }?.let { getString(R.string.PluginVersion) + " " + it },
                size.takeIf { it > 0 }?.let { AndroidUtilities.formatFileSize(it) },
            ).joinToString(" • ")
            if (subtitle.isNotEmpty()) {
                val subtitleView = TextView(context).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    typeface = AndroidUtilities.regular()
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                    setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText))
                    text = subtitle
                }
                addView(
                    subtitleView,
                    LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 21f, 4f, 21f, 0f)
                )
            }
        }

    private companion object {
        const val SECTION_GAP = 12f
    }
}
