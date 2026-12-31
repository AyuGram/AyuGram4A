/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.exteragram.messenger.TabIconsMode
import com.exteragram.messenger.fonts.CustomFont
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.fonts.FontFace
import com.exteragram.messenger.fonts.FontFile
import com.exteragram.messenger.fonts.FontRole
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.components.SliderCell
import com.exteragram.messenger.utils.ui.UIUtil
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.FilterTabsView
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl
import org.telegram.ui.Stories.recorder.ButtonWithCounterView
import java.util.ArrayList
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

class FontVariationsActivity(
    private val fontId: String,
    initialRole: FontRole = FontRole.REGULAR,
) : BasePreferencesActivity() {

    private var selectedRole: FontRole = initialRole
    private var roles: List<FontRole> = emptyList()
    private var draftInitialized = false
    private var initialVariations: Map<FontRole, Map<String, Float>> = emptyMap()
    private val draft = LinkedHashMap<FontRole, LinkedHashMap<String, Float>>()
    private var shareAxes = true

    private data class PreviewStyle(
        val file: String,
        val settings: String?,
        val fakeBold: Boolean,
        val skewX: Float,
    )

    private val scales = HashMap<String, FloatArray>()
    private val previewTypefaces = HashMap<String, Typeface?>()
    private val appliedPreviewStyles = HashMap<TextView, PreviewStyle>()
    private val rolePreviewViews = LinkedHashMap<FontRole, TextView>()
    private val axisDataByTag = HashMap<String, SliderCell.Data>()

    private var mainPreviewView: TextView? = null
    private var tabsView: FilterTabsView? = null
    private var resetItem: ActionBarMenuItem? = null
    private var applyContainer: FrameLayout? = null
    private var applyAnimator: ValueAnimator? = null
    private var applyVisible = false
    private var applyProgress = 0f
    private var draggingAxes = 0

    private val font: CustomFont?
        get() = CustomFonts.find(fontId)

    override val pinnedHeaderMargin = 4f
    override val pinnedHeaderGap = 0f
    override val pinnedHeaderHeight: Float
        get() = if (roles.size > 1) PREVIEW_HEIGHT + TABS_HEIGHT else PREVIEW_HEIGHT

    override fun getTitle(): String = font?.name ?: getString(R.string.FontStyles)

    override fun onFragmentCreate(): Boolean {
        val font = font ?: return false
        roles = CustomFonts.editableRoles(font)
        if (roles.isEmpty()) return false
        if (selectedRole !in roles) selectedRole = roles.first()
        if (!draftInitialized) {
            initDraft(font)
            draftInitialized = true
        }
        return super.onFragmentCreate()
    }

    override fun createPinnedHeader(context: Context, glassFactory: BlurredBackgroundDrawableViewFactory): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val previewCard = object : FrameLayout(context), Theme.Colorable {
            private val bg = glassFactory.create(this, BlurredBackgroundProviderImpl.topPanelChatActivity(resourceProvider)).apply {
                setRadius(dp(18f).toFloat())
                setPadding(dp(6.666f))
                setShadowAlpha(0f)
                updateColors()
            }

            init {
                background = bg
                setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
            }

            override fun updateColors() {
                bg.updateColors()
                mainPreviewView?.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
                updatePreviewColors()
            }
        }

        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val main = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = if (LocaleController.isRTL) Gravity.RIGHT else Gravity.LEFT
            text = getString(R.string.FontPreviewOutgoing)
        }
        mainPreviewView = main
        inner.addView(main, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        rolePreviewViews.clear()
        appliedPreviewStyles.clear()
        if (roles.size > 1) {
            val strip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for ((index, role) in roles.withIndex()) {
                val sample = TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                    maxLines = 1
                    text = roleShortTitle(role)
                    setOnClickListener { selectRole(role, fromTabs = false) }
                }
                rolePreviewViews[role] = sample
                val leftMargin = if (index == 0) 0f else 12f
                strip.addView(sample, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, leftMargin, 0f, 0f, 0f))
            }
            val scroller = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(strip, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT.toFloat()))
            }
            inner.addView(scroller, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 8f, 0f, 0f))
        }

        previewCard.addView(inner, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        container.addView(previewCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, PREVIEW_HEIGHT.toInt()))

        if (roles.size > 1) {
            val tabs = FilterTabsView(context, resourceProvider).apply {
                val bg = glassFactory.create(this, BlurredBackgroundProviderImpl.topPanelChatActivity(resourceProvider))
                bg.setRadius(dp(18f).toFloat())
                bg.setPadding(dp(6.666f))
                bg.setShadowAlpha(0f)
                setPadding(0, dp(TABS_PADDING), 0, dp(TABS_PADDING))
                setBlurredBackground(bg)
                setFillWidth(true)
                setForcedTabIcons(TabIconsMode.TITLES_ONLY)
                setDelegate(object : FilterTabsView.FilterTabsViewDelegate {
                    override fun onPageSelected(tab: FilterTabsView.Tab, forward: Boolean) {
                        roles.getOrNull(tab.id)?.let { selectRole(it, fromTabs = true) }
                    }

                    override fun onPageScrolled(progress: Float) {}

                    override fun onSamePageSelected() {
                        listView.smoothScrollToPosition(0)
                    }

                    override fun getTabCounter(tabId: Int): Int = 0

                    override fun didSelectTab(tabView: FilterTabsView.TabView, selected: Boolean): Boolean = false

                    override fun isTabMenuVisible(): Boolean = false

                    override fun onDeletePressed(id: Int) {}

                    override fun onPageReorder(fromId: Int, toId: Int) {}

                    override fun canPerformActions(): Boolean = true
                })
                roles.forEachIndexed { index, role ->
                    addTab(index, role.ordinal, roleShortTitle(role), null, false, false, false)
                }
                selectTabWithStableId(selectedRole.ordinal)
                finishAddingTabs(false)
            }
            tabsView = tabs
            container.addView(tabs, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, TABS_HEIGHT.toInt()))
        }

        return container
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)

        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> finishFragment()
                    MENU_RESET -> onResetClick()
                }
            }
        })
        resetItem = actionBar.createMenu().addItem(MENU_RESET, R.drawable.msg_reset).apply {
            contentDescription = getString(R.string.Reset)
        }

        val button = ButtonWithCounterView(context, true, resourceProvider).apply {
            setRound()
            setText(getString(R.string.Apply), false)
            setOnClickListener { applyChanges() }
        }
        applyContainer = object : FrameLayout(context), Theme.Colorable {
            init {
                updateColors()
                addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, APPLY_BUTTON_HEIGHT, Gravity.BOTTOM, 16f, APPLY_BUTTON_PADDING, 16f, APPLY_BUTTON_PADDING))
            }

            override fun updateColors() {
                background = UIUtil.createBottomFade(getThemedColor(Theme.key_windowBackgroundGray))
                button.updateColors()
            }
        }
        (view as FrameLayout).addView(applyContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM))
        applyAnimator?.cancel()
        applyAnimator = null
        applyVisible = false
        setApplyProgress(0f)

        updatePreview()
        updateResetVisibility(false)
        updateApplyButton(false)
        return view
    }

    override fun onInsets(left: Int, top: Int, right: Int, bottom: Int) {
        super.onInsets(left, top, right, bottom)
        applyContainer?.setPadding(0, 0, 0, bottom)
        setApplyProgress(applyProgress)
    }

    override fun getBulletinBottomOffset(): Int =
        bottomInset + if (applyVisible) dp(APPLY_BUTTON_HEIGHT + APPLY_BUTTON_PADDING) else 0

    override fun clearViews() {
        clearViewRefs()
        super.clearViews()
    }

    override fun onFragmentDestroy() {
        clearViewRefs()
        previewTypefaces.clear()
        scales.clear()
        super.onFragmentDestroy()
    }

    private fun clearViewRefs() {
        applyAnimator?.cancel()
        applyAnimator = null
        applyContainer = null
        tabsView = null
        mainPreviewView = null
        rolePreviewViews.clear()
        appliedPreviewStyles.clear()
        axisDataByTag.clear()
        resetItem = null
        draggingAxes = 0
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        axisDataByTag.clear()
        val font = font ?: return
        val face = CustomFonts.faceForRole(font, selectedRole) ?: return
        val axes = CustomFonts.editableAxes(font, face, selectedRole)

        val styleAxes = ArrayList<FontFile.Axis>(2)
        val extraAxes = ArrayList<FontFile.Axis>(axes.size)
        axes.firstOrNull { it.tag == FontFile.AXIS_WEIGHT }?.let(styleAxes::add)
        axes.firstOrNull { it.tag == FontFile.AXIS_SLANT }?.let(styleAxes::add)
        for (axis in axes) {
            if (axis.tag != FontFile.AXIS_WEIGHT && axis.tag != FontFile.AXIS_SLANT) {
                extraAxes.add(axis)
            }
        }

        if (styleAxes.isNotEmpty()) {
            items.add(UItem.asHeader(getString(R.string.FontAxesStyle)))
            for (axis in styleAxes) {
                items.add(axisItem(font, face, axis, isExtra = false))
            }
            items.add(UItem.asShadow())
        }

        if (extraAxes.isNotEmpty()) {
            items.add(UItem.asHeader(getString(R.string.FontAxesExtra)))
            if (roles.size > 1) {
                items.add(
                    uCheck(
                        ID_SHARE_AXES,
                        getString(R.string.FontShareAxes),
                        shareAxes,
                        shareAxesSubtitle(),
                        searchable = false,
                    )
                )
            }
            for (axis in extraAxes) {
                items.add(axisItem(font, face, axis, isExtra = true))
            }
            items.add(UItem.asShadow())
        }
    }

    private fun shareAxesSubtitle(): String = if (shareAxes) {
        getString(R.string.FontShareAxesInfo)
    } else {
        LocaleController.formatString(R.string.FontShareAxesInfoRole, roleShortTitle(selectedRole))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id == ID_SHARE_AXES) {
            shareAxes = !shareAxes
            val subtitle = shareAxesSubtitle()
            item.checked = shareAxes
            item.textValue = subtitle
            (view as? TextCheckCell)?.apply {
                setChecked(shareAxes)
                valueTextView.text = subtitle
            }
            if (shareAxes) {
                syncExtraAxesFrom(selectedRole)
                updatePreview()
                updateResetVisibility()
                updateApplyButton(true)
            }
        }
    }

    private fun axisItem(font: CustomFont, face: FontFace, axis: FontFile.Axis, isExtra: Boolean): UItem {
        val values = axisScale(font, face, axis)
        val current = CustomFonts.effectiveAxisValue(font, face, selectedRole, axis, draft[selectedRole])
        val def = CustomFonts.defaultAxisValue(font, face, selectedRole, axis)
        val index = closestIndex(values, current)
        val defaultIndex = closestIndex(values, def)
        val suffix = if (axis.tag == FontFile.AXIS_SLANT) "°" else ""
        val tag = axis.tag
        val data = SliderCell.Data.discrete(
            key = tag,
            title = FontUi.axisTitle(axis),
            values = values,
            index = index,
            defaultIndex = defaultIndex,
            formatValue = { CustomFonts.formatAxisValue(it) + suffix },
            onChanged = { newIndex, value -> onAxisChanged(tag, newIndex, value, isExtra && shareAxes) },
            onTrackingChanged = ::onAxisTrackingChanged,
        )
        axisDataByTag[tag] = data
        return SliderCell.of(AXIS_ID_FLAG or (tag.hashCode() and AXIS_ID_MASK), data)
    }

    private fun onAxisTrackingChanged(dragging: Boolean) {
        if (dragging) {
            draggingAxes++
        } else {
            draggingAxes = maxOf(0, draggingAxes - 1)
            if (draggingAxes == 0) {
                updateResetVisibility()
                updateApplyButton(true)
            }
        }
    }

    private fun onAxisChanged(tag: String, index: Int, value: Float, propagate: Boolean) {
        axisDataByTag[tag]?.index = index
        val font = font ?: return
        val targets = if (propagate) roles else listOf(selectedRole)
        for (role in targets) {
            val face = CustomFonts.faceForRole(font, role) ?: continue
            val roleAxis = CustomFonts.editableAxes(font, face, role).firstOrNull { it.tag == tag } ?: continue
            setDraftAxis(font, role, face, roleAxis, value)
        }
        updatePreview()
        updateResetVisibility()
        updateApplyButton(true)
    }

    private fun setDraftAxis(font: CustomFont, role: FontRole, face: FontFace, axis: FontFile.Axis, value: Float) {
        val clamped = value.coerceIn(axis.min, axis.max)
        val def = CustomFonts.defaultAxisValue(font, face, role, axis)
        val map = draft.getOrPut(role) { LinkedHashMap() }
        if (abs(clamped - def) < CustomFonts.AXIS_EPSILON) {
            map.remove(axis.tag)
        } else {
            map[axis.tag] = clamped
        }
    }

    private fun selectRole(role: FontRole, fromTabs: Boolean) {
        if (selectedRole == role) return
        draggingAxes = 0
        selectedRole = role
        if (!fromTabs) {
            val index = roles.indexOf(role)
            if (index >= 0) tabsView?.selectTabWithId(index, 1f)
        }
        updatePreview()
        updateResetVisibility(false)
        listView.adapter?.update(true)
    }

    private fun initDraft(font: CustomFont) {
        draft.clear()
        initialVariations = font.variations
        for (role in roles) {
            val map = LinkedHashMap<String, Float>()
            font.variations[role]?.let(map::putAll)
            draft[role] = map
        }
        shareAxes = areExtraAxesShared(font)
    }

    private fun areExtraAxesShared(font: CustomFont): Boolean {
        if (roles.size <= 1) return true
        val baseline = extraAxesSignature(font, roles.first())
        return roles.drop(1).all { extraAxesSignature(font, it) == baseline }
    }

    private fun extraAxesSignature(font: CustomFont, role: FontRole): Map<String, Int> {
        val face = CustomFonts.faceForRole(font, role) ?: return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (axis in CustomFonts.editableAxes(font, face, role)) {
            if (axis.tag == FontFile.AXIS_WEIGHT || axis.tag == FontFile.AXIS_SLANT) continue
            val value = CustomFonts.effectiveAxisValue(font, face, role, axis, draft[role])
            out[axis.tag] = (value * 100f).roundToInt()
        }
        return out
    }

    private fun syncExtraAxesFrom(sourceRole: FontRole) {
        val font = font ?: return
        val sourceFace = CustomFonts.faceForRole(font, sourceRole) ?: return
        val sourceValues = HashMap<String, Float>()
        for (axis in CustomFonts.editableAxes(font, sourceFace, sourceRole)) {
            if (axis.tag == FontFile.AXIS_WEIGHT || axis.tag == FontFile.AXIS_SLANT) continue
            sourceValues[axis.tag] = CustomFonts.effectiveAxisValue(font, sourceFace, sourceRole, axis, draft[sourceRole])
        }
        for (role in roles) {
            if (role == sourceRole) continue
            val face = CustomFonts.faceForRole(font, role) ?: continue
            for (axis in CustomFonts.editableAxes(font, face, role)) {
                if (axis.tag == FontFile.AXIS_WEIGHT || axis.tag == FontFile.AXIS_SLANT) continue
                val value = sourceValues[axis.tag] ?: continue
                setDraftAxis(font, role, face, axis, value)
            }
        }
    }

    private fun normalizedDraft(font: CustomFont): Map<FontRole, Map<String, Float>> {
        val out = LinkedHashMap<FontRole, Map<String, Float>>()
        for (role in roles) {
            val map = normalizedRole(font, role)
            if (map.isNotEmpty()) out[role] = map
        }
        return out
    }

    private fun normalizedRole(font: CustomFont, role: FontRole): Map<String, Float> {
        val raw = draft[role] ?: return emptyMap()
        val face = CustomFonts.faceForRole(font, role) ?: return emptyMap()
        val editable = CustomFonts.editableAxes(font, face, role).associateBy { it.tag }
        val out = LinkedHashMap<String, Float>()
        for ((tag, value) in raw) {
            val axis = editable[tag] ?: continue
            val clamped = value.coerceIn(axis.min, axis.max)
            val def = CustomFonts.defaultAxisValue(font, face, role, axis)
            if (abs(clamped - def) >= CustomFonts.AXIS_EPSILON) out[tag] = clamped
        }
        return out
    }

    private fun hasChanges(): Boolean {
        val font = font ?: return false
        val current = normalizedDraft(font)
        if (current.keys != initialVariations.keys) return true
        for ((role, map) in current) {
            val initial = initialVariations[role] ?: return true
            if (map.keys != initial.keys) return true
            for ((tag, value) in map) {
                val prev = initial[tag] ?: return true
                if (abs(value - prev) >= CustomFonts.AXIS_EPSILON) return true
            }
        }
        return false
    }

    private fun modifiedRoles(font: CustomFont): List<FontRole> =
        roles.filter { normalizedRole(font, it).isNotEmpty() }

    private fun hasAnyOverrides(): Boolean {
        val font = font ?: return false
        return modifiedRoles(font).isNotEmpty()
    }

    private fun onResetClick() {
        val font = font ?: return
        val modified = modifiedRoles(font)
        if (modified.isEmpty()) return
        if (roles.size <= 1 || modified.size == 1 && modified.first() == selectedRole) {
            confirmResetRole(selectedRole)
            return
        }
        val anchor = resetItem ?: return
        ItemOptions.makeOptions(this, anchor).apply {
            if (selectedRole in modified) {
                add(R.drawable.msg_reset, getString(R.string.FontResetRole)) { confirmResetRole(selectedRole) }
            }
            add(R.drawable.msg_delete, getString(R.string.FontResetAll), true) { confirmResetAll() }
            setGravity(Gravity.RIGHT)
            setOnTopOfScrim()
            val padding = Rect()
            ContextCompat.getDrawable(anchor.context, R.drawable.popup_fixed_alert4)?.getPadding(padding)
            translate(0f, -padding.top.toFloat())
            actionBar.showMenuOverlay(anchor, this)
        }
    }

    private fun confirmResetRole(role: FontRole) {
        showConfirmResetDialog(
            getString(R.string.FontResetRole),
            AndroidUtilities.replaceTags(LocaleController.formatString(R.string.FontResetRoleInfo, roleShortTitle(role))),
        ) { resetRole(role) }
    }

    private fun confirmResetAll() {
        showConfirmResetDialog(
            getString(R.string.FontResetAll),
            getString(R.string.FontResetAllInfo),
            ::resetAll
        )
    }

    private fun resetRole(role: FontRole) {
        val font = font ?: return
        draft[role]?.clear()
        if (shareAxes && !areExtraAxesShared(font)) {
            shareAxes = false
        }
        updatePreview()
        updateResetVisibility()
        updateApplyButton(true)
        listView.adapter?.update(true)
    }

    private fun resetAll() {
        for (role in roles) draft[role]?.clear()
        updatePreview()
        updateResetVisibility()
        updateApplyButton(true)
        listView.adapter?.update(true)
    }

    private fun applyChanges() {
        val font = font ?: return
        val updated = CustomFonts.setVariations(font, normalizedDraft(font))
        initialVariations = updated.variations
        for (role in roles) {
            val map = draft.getOrPut(role) { LinkedHashMap() }
            map.clear()
            updated.variations[role]?.let(map::putAll)
        }
        updateApplyButton(true)
        updateResetVisibility()
        if (CustomFonts.isInUse(updated)) {
            AndroidUtilities.runOnUIThread { CustomFonts.apply() }
        } else if (BulletinFactory.canShowBulletin(this)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, getString(R.string.FontVariationsSaved)).show()
        }
    }

    private fun willOpenResetMenu(): Boolean {
        val font = font ?: return false
        if (roles.size <= 1) return false
        val modified = modifiedRoles(font)
        return modified.size > 1 || modified.size == 1 && modified.first() != selectedRole
    }

    private fun updateResetVisibility(animated: Boolean = true) {
        val item = resetItem ?: return
        val visible = hasAnyOverrides()
        if (!visible && draggingAxes > 0) return
        item.setOpensMenuOnClick(willOpenResetMenu())
        AndroidUtilities.updateViewVisibilityAnimated(item, visible, 0.5f, animated)
    }

    private fun updateApplyButton(animated: Boolean) {
        val visible = hasChanges()
        if (!visible && draggingAxes > 0) return
        if (applyVisible == visible) return
        applyVisible = visible
        applyAnimator?.cancel()
        applyAnimator = null
        val target = if (visible) 1f else 0f
        if (!animated || fragmentView == null) {
            setApplyProgress(target)
            return
        }
        applyAnimator = ValueAnimator.ofFloat(applyProgress, target).apply {
            duration = 220
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            addUpdateListener { setApplyProgress(it.animatedValue as Float) }
            start()
        }
    }

    private fun setApplyProgress(progress: Float) {
        applyProgress = progress
        applyContainer?.apply {
            alpha = progress
            translationY = dp(24f) * (1f - progress)
            visibility = if (progress > 0f) View.VISIBLE else View.GONE
        }
        listView.setPadding(0, listView.paddingTop, 0, bottomInset + (dp(APPLY_BUTTON_AREA) * progress).roundToInt())
    }

    private fun updatePreview() {
        val font = font ?: return
        mainPreviewView?.let { applyPreviewStyle(it, font, selectedRole) }
        for ((role, view) in rolePreviewViews) {
            applyPreviewStyle(view, font, role)
        }
        updatePreviewColors()
    }

    private fun updatePreviewColors() {
        val activeColor = getThemedColor(Theme.key_windowBackgroundWhiteBlueText2)
        val inactiveColor = Theme.multAlpha(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), 0.6f)
        for ((role, view) in rolePreviewViews) {
            view.setTextColor(if (role == selectedRole) activeColor else inactiveColor)
        }
    }

    private fun applyPreviewStyle(view: TextView, font: CustomFont, role: FontRole) {
        val face = CustomFonts.faceForRole(font, role) ?: return
        val fakeBold = role.isBold && !face.hasWeightAxis
        val skewX = if (role.isItalic && !face.italic && !face.canSlant) -0.25f else 0f
        val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CustomFonts.previewVariationSettings(font, face, role, effectivePreviewOverrides(font, face, role))
        } else {
            null
        }
        val next = PreviewStyle(face.file, settings, fakeBold, skewX)
        val prev = appliedPreviewStyles[view]
        if (prev == next) return
        appliedPreviewStyles[view] = next
        view.paint.isFakeBoldText = fakeBold
        view.paint.textSkewX = skewX
        if (prev == null || prev.file != face.file || prev.settings != settings) {
            val base = previewTypefaces.getOrPut(face.file) { CustomFonts.loadFile(CustomFonts.faceFile(font, face)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && view.fontVariationSettings == settings) {
                view.setFontVariationSettings(null)
            }
            view.typeface = base ?: AndroidUtilities.regular()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                view.setFontVariationSettings(settings)
            }
        } else if (prev.fakeBold != fakeBold || prev.skewX != skewX) {
            view.requestLayout()
        }
        view.invalidate()
    }

    private fun effectivePreviewOverrides(font: CustomFont, face: FontFace, role: FontRole): Map<String, Float> {
        val current = draft[role] ?: emptyMap()
        if (!role.isBold || !face.hasWeightAxis || current.containsKey(FontFile.AXIS_WEIGHT)) return current
        val regularRole = if (role.isItalic) FontRole.ITALIC else FontRole.REGULAR
        val regularWeight = draft[regularRole]?.get(FontFile.AXIS_WEIGHT)?.roundToInt() ?: return current
        val weightAxis = CustomFonts.axes(font, face).firstOrNull { it.tag == FontFile.AXIS_WEIGHT } ?: return current
        val defaultBold = CustomFonts.defaultAxisValue(font, face, role, weightAxis).roundToInt()
        if (defaultBold > regularWeight) return current
        val adjusted = LinkedHashMap(current)
        adjusted[FontFile.AXIS_WEIGHT] = (regularWeight + 100).coerceIn(face.minWeight, face.maxWeight).toFloat()
        return adjusted
    }

    private fun axisScale(font: CustomFont, face: FontFace, axis: FontFile.Axis): FloatArray =
        scales.getOrPut("${face.file}/${axis.tag}") { buildAxisScale(font, face, axis) }

    private fun buildAxisScale(font: CustomFont, face: FontFace, axis: FontFile.Axis): FloatArray {
        val span = axis.max - axis.min
        val step = when {
            axis.tag == FontFile.AXIS_WEIGHT || span >= 400f -> 10f
            span >= 40f -> 1f
            span >= 5f -> 0.5f
            span > 1f -> 0.1f
            else -> 0.05f
        }
        val list = ArrayList<Float>()
        list.add(axis.min)
        val start = floor((axis.min / step).toDouble()).toInt() + 1
        val end = ceil((axis.max / step).toDouble()).toInt() - 1
        for (k in start..end) {
            val v = k * step
            if (v > axis.min + 0.001f && v < axis.max - 0.001f) {
                list.add(v)
            }
        }
        list.add(axis.max)
        fun ensure(target: Float) {
            val clamped = target.coerceIn(axis.min, axis.max)
            if (list.none { abs(it - clamped) < 0.001f }) list.add(clamped)
        }
        ensure(axis.def)
        if (axis.tag == FontFile.AXIS_WEIGHT) {
            ensure(CustomFonts.defaultAxisValue(font, face, FontRole.REGULAR, axis))
            ensure(CustomFonts.defaultAxisValue(font, face, FontRole.BOLD, axis))
        }
        list.sort()
        if (axis.tag == FontFile.AXIS_SLANT && axis.max <= 0f) {
            list.reverse()
        }
        return list.toFloatArray()
    }

    private fun closestIndex(values: FloatArray, target: Float): Int {
        var best = 0
        var bestDist = Float.MAX_VALUE
        for (i in values.indices) {
            val d = abs(values[i] - target)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    private fun roleShortTitle(role: FontRole): String = getString(
        when (role) {
            FontRole.REGULAR -> R.string.FontRoleRegularShort
            FontRole.BOLD -> R.string.FontRoleBoldShort
            FontRole.ITALIC -> R.string.FontRoleItalicShort
            FontRole.BOLD_ITALIC -> R.string.FontRoleBoldItalicShort
        }
    )

    private companion object {
        const val MENU_RESET = 1
        const val ID_SHARE_AXES = 1
        const val AXIS_ID_FLAG = 0x40000000
        const val AXIS_ID_MASK = 0x3fffffff
        const val PREVIEW_HEIGHT = 116f
        const val TABS_PADDING = 6f
        const val TABS_HEIGHT = 36f + TABS_PADDING * 2
        const val APPLY_BUTTON_HEIGHT = 48f
        const val APPLY_BUTTON_PADDING = 12f
        const val APPLY_BUTTON_AREA = APPLY_BUTTON_HEIGHT + APPLY_BUTTON_PADDING * 2
    }
}
