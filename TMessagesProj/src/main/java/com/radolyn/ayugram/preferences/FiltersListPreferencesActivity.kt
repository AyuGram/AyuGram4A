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
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.controllers.AyuFilterCacheController
import com.radolyn.ayugram.database.AyuData
import com.radolyn.ayugram.database.entities.RegexFilter
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion
import com.radolyn.ayugram.preferences.components.EmptyFiltersView
import com.radolyn.ayugram.preferences.utils.RegexFilterPopup
import com.radolyn.ayugram.utils.AyuMessageUtils
import org.telegram.messenger.ContactsController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.BackDrawable
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList
import java.util.UUID
import java.util.function.Consumer
import kotlin.math.abs

class FiltersListPreferencesActivity(private val dialogId: Long?) : BasePreferencesActivity() {

    companion object {
        private const val ACTION_DELETE = 100
        private const val ACTION_TOGGLE_ENABLED = 101
        private const val ACTION_CONFIRM_SELECTION = 102

        private const val FILTER_BASE = 20_000
        private const val EXCLUSION_BASE = 30_000
    }

    private lateinit var excludeItem: ActionBarMenuItem
    private lateinit var addItem: ActionBarMenuItem
    private lateinit var deleteItem: ActionBarMenuItem
    private lateinit var toggleEnabledItem: ActionBarMenuItem
    private lateinit var confirmSelectionItem: ActionBarMenuItem
    private var selectedCountTextView: TextView? = null
    private var emptyView: EmptyFiltersView? = null

    private var filters: MutableList<RegexFilter>? = null
    private var exclusions: List<RegexFilter>? = null

    private var onFilterChosen: Consumer<RegexFilter>? = null
    private var filtersReducer: Consumer<MutableList<RegexFilter>>? = null

    private val idToFilter = HashMap<Int, RegexFilter>()
    private val idToExclusion = HashMap<Int, RegexFilter>()
    private val selectedFilterIds = HashSet<UUID>()
    private var selectionKind: SelectionKind? = null

    private enum class SelectionKind {
        FILTER,
        EXCLUSION
    }

    fun setIsChooseMode(onFilterChosen: Consumer<RegexFilter>) {
        this.onFilterChosen = onFilterChosen
    }

    fun setReduce(reduce: Consumer<MutableList<RegexFilter>>) {
        this.filtersReducer = reduce
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)

        actionBar.setBackButtonDrawable(BackDrawable(false))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> if (isSelectionMode()) clearSelection(false) else finishFragment()
                    ACTION_DELETE -> deleteSelected()
                    ACTION_TOGGLE_ENABLED -> toggleSelectedEnabled()
                    ACTION_CONFIRM_SELECTION -> confirmSelectedFilters()
                }
            }
        })

        val menu = actionBar.createMenu()

        excludeItem = menu.addItem(0, R.drawable.msg_blur_radial).apply {
            visibility = View.VISIBLE
            tag = null
            setOnClickListener {
                val activity = FiltersListPreferencesActivity(null)
                activity.setIsChooseMode { f ->
                    val exclusion = RegexFilterGlobalExclusion()
                    exclusion.dialogId = dialogId!!
                    exclusion.filterId = f.id
                    AyuData.getRegexFilterDao().insertExclusion(exclusion)
                    AyuFilterCacheController.rebuildCache()
                    listView.adapter.update(true)
                }
                if (exclusions != null) {
                    activity.setReduce { list ->
                        exclusions?.forEach { excluded -> list.removeIf { it.id == excluded.id } }
                    }
                }
                presentFragment(activity)
            }
        }

        addItem = menu.addItem(1, R.drawable.msg_add).apply {
            contentDescription = getString(R.string.Add)
            visibility = View.VISIBLE
            tag = null
            setOnClickListener { presentFragment(RegexFilterEditActivity(dialogId)) }
        }

        if (dialogId == null) excludeItem.visibility = View.GONE
        if (onFilterChosen != null) {
            addItem.visibility = View.GONE
            excludeItem.visibility = View.GONE
        }

        createActionMode(context)
        return view
    }

    private fun createActionMode(context: Context) {
        val actionMode = actionBar.createActionMode()

        selectedCountTextView = TextView(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_actionBarDefaultTitle, resourceProvider))
            setOnTouchListener { _, _ -> true }
        }
        actionMode.addView(selectedCountTextView, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1.0f, 72, 0, 0, 0))

        actionBar.setActionModeColor(Theme.getColor(Theme.key_actionBarDefault, resourceProvider))
        actionBar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon, resourceProvider), true)
        actionBar.setItemsBackgroundColor(Theme.getColor(Theme.key_actionBarDefaultSelector, resourceProvider), true)

        toggleEnabledItem = actionMode.addItem(ACTION_TOGGLE_ENABLED, R.drawable.msg_noise_off)
        confirmSelectionItem = actionMode.addItem(ACTION_CONFIRM_SELECTION, R.drawable.ic_ab_done)
        confirmSelectionItem.contentDescription = getString(R.string.Done)
        deleteItem = actionMode.addItem(ACTION_DELETE, R.drawable.msg_delete)
        deleteItem.contentDescription = getString(R.string.Delete)
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val filters: MutableList<RegexFilter>
        val exclusions: List<RegexFilter>?
        if (dialogId == null) {
            filters = AyuData.getRegexFilterDao().getShared().toMutableList()
            exclusions = null
        } else {
            filters = AyuData.getRegexFilterDao().getByDialogId(dialogId).toMutableList()
            exclusions = AyuData.getRegexFilterDao().getExcludedByDialogId(dialogId)
        }
        this.filters = filters
        this.exclusions = exclusions
        filtersReducer?.accept(filters)
        idToFilter.clear()
        idToExclusion.clear()

        if (filters.isNotEmpty()) {
            items.add(UItem.asHeader(getString(R.string.RegexFiltersHeader)))
            filters.forEachIndexed { i, f ->
                val id = FILTER_BASE + i
                idToFilter[id] = f
                val btn = UItem.asButton(id, f.text)
                if (!f.enabled) {
                    btn.gray()
                } else if (AyuFilterCacheController.getCompileError(f.id) != null) {
                    btn.red()
                }
                bindSelectionHighlight(btn, f.id, SelectionKind.FILTER)
                items.add(btn)
            }
        }

        if (!exclusions.isNullOrEmpty()) {
            if (filters.isNotEmpty()) items.add(UItem.asShadow())
            items.add(UItem.asHeader(getString(R.string.RegexFiltersExcluded)))
            exclusions.forEachIndexed { i, f ->
                val id = EXCLUSION_BASE + i
                idToExclusion[id] = f
                val btn = UItem.asButton(id, f.text)
                bindSelectionHighlight(btn, f.id, SelectionKind.EXCLUSION)
                items.add(btn)
            }
        }

        if (filters.isEmpty() && exclusions.isNullOrEmpty()) {
            val view = emptyView ?: EmptyFiltersView(context, resourceProvider).also { emptyView = it }
            items.add(UItem.asFullscreenCustom(view, 0, true).setTransparent(true))
        }
    }

    private fun bindSelectionHighlight(item: UItem, filterId: UUID, kind: SelectionKind) {
        item.onBind { view ->
            view.setBackgroundColor(if (isSelected(filterId, kind)) getSelectedRowColor() else 0x00000000)
        }
    }

    private fun getSelectedRowColor(): Int {
        val fragmentBackground = Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider)
        val rowBackground = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider), 255)
        val rowSurface = ColorUtils.blendARGB(fragmentBackground, rowBackground, 0.96f)

        val selector = Theme.getColor(Theme.key_settings_listSelector, resourceProvider)
        val selectorAlpha = (Color.alpha(selector) * 0.85f).toInt().coerceIn(14, 28)
        val selectorOverlay = ColorUtils.setAlphaComponent(selector, selectorAlpha)

        val highlight = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundChecked, resourceProvider), 255)
        val highlightAlpha = if (ColorUtils.calculateLuminance(rowBackground) < 0.5) 26 else 18
        val highlightOverlay = ColorUtils.setAlphaComponent(highlight, highlightAlpha)

        val selectedColor = Theme.blendOver(Theme.blendOver(rowSurface, selectorOverlay), highlightOverlay)
        return ensureSelectedRowContrast(selectedColor, fragmentBackground, rowBackground, highlight)
    }

    private fun ensureSelectedRowContrast(selectedColor: Int, fragmentBackground: Int, rowBackground: Int, highlight: Int): Int {
        if (colorDistance(selectedColor, fragmentBackground) >= 18) {
            return selectedColor
        }
        var color = selectedColor
        if (colorDistance(rowBackground, fragmentBackground) >= 10) {
            color = ColorUtils.blendARGB(color, rowBackground, 0.38f)
        }
        if (colorDistance(color, fragmentBackground) < 18) {
            color = Theme.blendOver(color, ColorUtils.setAlphaComponent(highlight, 28))
        }
        if (colorDistance(color, fragmentBackground) < 18) {
            val contrast = if (ColorUtils.calculateLuminance(fragmentBackground) >= 0.5) Color.BLACK else Color.WHITE
            color = Theme.blendOver(color, ColorUtils.setAlphaComponent(contrast, 16))
        }
        return color
    }

    private fun colorDistance(first: Int, second: Int): Float =
        (abs(Color.red(first) - Color.red(second))
                + abs(Color.green(first) - Color.green(second))
                + abs(Color.blue(first) - Color.blue(second))) / 3.0f

    private fun updateSelectionVisibleRows() {
        if (fragmentView == null) {
            return
        }
        for (i in 0 until listView.childCount) {
            val child = listView.getChildAt(i)
            val item = getItemAtPosition(listView.getChildAdapterPosition(child))
            val filter = item?.let { getFilterById(it.id) }
            val kind = item?.let { getItemKind(it.id) }
            if (filter != null && kind != null) {
                child.setBackgroundColor(if (isSelected(filter.id, kind)) getSelectedRowColor() else 0x00000000)
            }
        }
    }

    private fun cancelPressedRipple(view: View?) {
        view?.apply {
            isPressed = false
            jumpDrawablesToCurrentState()
        }
        if (fragmentView != null) {
            listView.cancelClickRunnables(true)
            listView.jumpDrawablesToCurrentState()
            listView.invalidate()
        }
    }

    private fun isExclusionItem(id: Int): Boolean = id >= EXCLUSION_BASE && idToExclusion.containsKey(id)

    private fun getFilterById(id: Int): RegexFilter? = idToFilter[id] ?: idToExclusion[id]

    private fun getItemAtPosition(position: Int): UItem? =
        if (fragmentView != null) listView.adapter?.getItem(position) else null

    private fun isSelectionMode(): Boolean = selectionKind != null && selectedFilterIds.isNotEmpty()

    private fun isSelected(filterId: UUID, kind: SelectionKind): Boolean =
        selectionKind == kind && filterId in selectedFilterIds

    private fun getItemKind(itemId: Int): SelectionKind? = when {
        idToFilter.containsKey(itemId) -> SelectionKind.FILTER
        idToExclusion.containsKey(itemId) -> SelectionKind.EXCLUSION
        else -> null
    }

    private fun setSelectionMode(kind: SelectionKind) {
        selectionKind = kind
    }

    private fun setSelectionState(item: UItem, selected: Boolean) {
        val filter = getFilterById(item.id) ?: return
        val kind = getItemKind(item.id) ?: return
        if (!isSelectionMode()) {
            setSelectionMode(kind)
        } else if (selectionKind != kind) {
            return
        }
        if (selected) {
            selectedFilterIds.add(filter.id)
        } else {
            selectedFilterIds.remove(filter.id)
        }
        if (selectedFilterIds.isEmpty()) {
            clearSelection(false)
            return
        }
        updateSelectionActionMode()
        if (!actionBar.isActionModeShowed) {
            actionBar.showActionMode()
        }
        updateSelectionVisibleRows()
    }

    private fun toggleSelection(item: UItem) {
        val filter = getFilterById(item.id) ?: return
        setSelectionState(item, filter.id !in selectedFilterIds)
    }

    private fun canSelectKind(kind: SelectionKind): Boolean =
        onFilterChosen == null || kind == SelectionKind.FILTER

    private fun startSwipeSelection(position: Int, startFilter: RegexFilter, kind: SelectionKind) {
        if (fragmentView == null || selectionKind != kind) {
            return
        }
        val unselect = startFilter.id !in selectedFilterIds
        val alreadySelectedFilterIds = HashSet(selectedFilterIds)
        listView.startMultiselect(position, false, object : RecyclerListView.onMultiSelectionChanged {
            override fun onSelectionChanged(position: Int, selected: Boolean, x: Float, y: Float) {
                val item = getItemAtPosition(position) ?: return
                val filter = getFilterById(item.id) ?: return
                val newSelected = if (unselect) !selected else selected
                if (newSelected == (filter.id in selectedFilterIds)) {
                    return
                }
                setSelectionState(item, newSelected)
            }

            override fun canSelect(position: Int): Boolean {
                val item = getItemAtPosition(position) ?: return false
                val filter = getFilterById(item.id)
                if (filter == null || getItemKind(item.id) != kind) {
                    return false
                }
                if (unselect) {
                    return filter.id in alreadySelectedFilterIds
                }
                return filter.id !in alreadySelectedFilterIds
            }

            override fun checkPosition(position: Int, selectionFromTop: Boolean): Int = position

            override fun limitReached(): Boolean = false

            override fun getPaddings(paddings: IntArray) {
                paddings[0] = listView.paddingTop
                paddings[1] = listView.paddingBottom
            }

            override fun scrollBy(dy: Int) {
                listView.scrollBy(0, dy)
            }
        })
    }

    private fun clearSelection(animated: Boolean) {
        selectedFilterIds.clear()
        selectionKind = null
        if (actionBar.isActionModeShowed) {
            actionBar.hideActionMode()
        }
        if (animated && fragmentView != null) {
            listView.adapter.update(animated)
        } else {
            updateSelectionVisibleRows()
        }
    }

    private fun updateSelectionActionMode() {
        selectedCountTextView?.text = selectedFilterIds.size.toString()
        if (onFilterChosen != null) {
            confirmSelectionItem.visibility = if (selectionKind == SelectionKind.FILTER) View.VISIBLE else View.GONE
            deleteItem.visibility = View.GONE
            toggleEnabledItem.visibility = View.GONE
            return
        }
        confirmSelectionItem.visibility = View.GONE
        deleteItem.visibility = View.VISIBLE
        if (selectionKind == SelectionKind.FILTER) {
            val enabledState = getSelectedFiltersEnabledState()
            toggleEnabledItem.visibility = if (enabledState == null) View.GONE else View.VISIBLE
            if (enabledState != null) {
                val shouldEnable = !enabledState
                toggleEnabledItem.setIcon(if (shouldEnable) R.drawable.msg_noise_on else R.drawable.msg_noise_off)
                toggleEnabledItem.contentDescription = getString(if (shouldEnable) R.string.Enable else R.string.Disable)
            }
        } else {
            toggleEnabledItem.visibility = View.GONE
        }
    }

    private fun getSelectedFiltersEnabledState(): Boolean? {
        var state: Boolean? = null
        val filters = filters ?: return null
        for (filter in filters) {
            if (filter.id !in selectedFilterIds) {
                continue
            }
            if (state == null) {
                state = filter.enabled
            } else if (state != filter.enabled) {
                return null
            }
        }
        return state
    }

    private fun getSelectedFiltersFrom(source: List<RegexFilter>?): List<RegexFilter> =
        source?.filter { it.id in selectedFilterIds }.orEmpty()

    private fun deleteSelected() {
        if (!isSelectionMode()) {
            return
        }
        if (selectionKind == SelectionKind.FILTER) {
            for (filter in getSelectedFiltersFrom(filters)) {
                AyuData.getRegexFilterDao().delete(filter.id)
                AyuData.getRegexFilterDao().deleteExclusionsByFilterId(filter.id)
            }
        } else if (selectionKind == SelectionKind.EXCLUSION && dialogId != null) {
            for (filter in getSelectedFiltersFrom(exclusions)) {
                AyuData.getRegexFilterDao().deleteExclusion(dialogId, filter.id)
            }
        }
        AyuFilterCacheController.rebuildCache()
        clearSelection(true)
    }

    private fun toggleSelectedEnabled() {
        if (selectionKind != SelectionKind.FILTER) {
            return
        }
        val enabledState = getSelectedFiltersEnabledState() ?: return
        val newState = !enabledState
        for (filter in getSelectedFiltersFrom(filters)) {
            filter.enabled = newState
            AyuData.getRegexFilterDao().update(filter)
        }
        AyuFilterCacheController.rebuildCache()
        clearSelection(true)
    }

    private fun confirmSelectedFilters() {
        val onFilterChosen = onFilterChosen
        if (onFilterChosen == null || selectionKind != SelectionKind.FILTER) {
            return
        }
        for (filter in getSelectedFiltersFrom(filters)) {
            onFilterChosen.accept(filter)
        }
        finishFragment()
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val filter = getFilterById(item.id) ?: return
        if (isSelectionMode()) {
            toggleSelection(item)
            return
        }
        onFilterChosen?.let {
            it.accept(filter)
            finishFragment()
            return
        }
        RegexFilterPopup.show(this, view, x, y, filter, if (isExclusionItem(item.id)) dialogId else null) { listView.adapter.update(false) }
    }

    override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean {
        val filter = getFilterById(item.id) ?: return super.onLongClick(item, view, position, x, y)
        val kind = getItemKind(item.id)
        if (kind != null && canSelectKind(kind)) {
            val wasSelectionMode = isSelectionMode()
            toggleSelection(item)
            if (!wasSelectionMode && isSelectionMode()) {
                cancelPressedRipple(view)
            }
            startSwipeSelection(position, filter, kind)
            return true
        }
        if (onFilterChosen != null || isExclusionItem(item.id)) {
            return super.onLongClick(item, view, position, x, y)
        }
        RegexFilterPopup.show(this, view, x, y, filter, null) { listView.adapter.update(false) }
        return true
    }

    override fun onResume() {
        if (fragmentView != null) listView.adapter.update(false)
        super.onResume()
    }

    override fun onBackPressed(invoked: Boolean): Boolean {
        if (isSelectionMode()) {
            if (invoked) {
                clearSelection(false)
            }
            return false
        }
        return super.onBackPressed(invoked)
    }

    override fun canBeginSlide(): Boolean = !isSelectionMode() && super.canBeginSlide()

    override fun isSwipeBackEnabled(event: MotionEvent?): Boolean = !isSelectionMode() && super.isSwipeBackEnabled(event)

    override fun getTitle(): String {
        if (dialogId == null) {
            return getString(R.string.RegexFiltersShared)
        }
        val obj = AyuMessageUtils.getDialogInAnyWay(dialogId, UserConfig.selectedAccount)
        val title = ContactsController.formatName(obj)
        return if (title.isNullOrEmpty()) "?" else AyuMessageUtils.shortify(title, 20).toString()
    }
}
