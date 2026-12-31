/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.EditText
import androidx.core.content.ContextCompat
import com.exteragram.messenger.components.EmptyStateView
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.fonts.FontInstaller
import com.exteragram.messenger.fonts.FontMeta
import com.exteragram.messenger.fonts.GoogleFamily
import com.exteragram.messenger.fonts.GoogleFontCategory
import com.exteragram.messenger.fonts.GoogleFonts
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList
import java.util.Locale

class GoogleFontsActivity : BasePreferencesActivity() {

    private var families: List<GoogleFamily>? = null
    private var failed = false
    private var query = ""
    private var category: GoogleFontCategory? = null
    private val cyrillicMatters = CustomFonts.cyrillicMatters()
    private var cyrillicOnly = cyrillicMatters
    private var filterItem: ActionBarMenuItem? = null
    private var emptyView: EmptyStateView? = null

    override fun getTitle(): String = getString(R.string.GoogleFonts)

    override fun onFragmentCreate(): Boolean {
        GoogleFonts.sampleListener = ::onSample
        GoogleFonts.retrySamples()
        loadCatalog()
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        GoogleFonts.sampleListener = null
        super.onFragmentDestroy()
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)
        query = ""
        emptyView = null

        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> finishFragment()
                    MENU_FILTER -> showFilter()
                }
            }
        })

        val menu = actionBar.createMenu()
        val searchItem = menu.addItem(0, R.drawable.outline_header_search)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(object : ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                override fun onSearchExpand() {
                    filterItem?.visibility = View.GONE
                }

                override fun onSearchCollapse() {
                    filterItem?.visibility = View.VISIBLE
                    setQuery("")
                }

                override fun onTextChanged(editText: EditText) {
                    setQuery(editText.text.toString().trim().lowercase(Locale.ROOT))
                }
            })
        searchItem.setSearchPaddingStart(7)
        searchItem.setSearchFieldHint(getString(R.string.Search))
        filterItem = menu.addItem(MENU_FILTER, R.drawable.msg_filter).apply { setOpensMenuOnClick(true) }
        return view
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val families = families
        if (families == null) {
            if (failed) {
                items.add(stub(STUB_FAILED))
            } else {
                for (i in 0 until SKELETONS) items.add(FontSkeletonCell.Factory.of(SKELETON_ID_BASE + i, i))
                items.add(UItem.asShadow(SHADOW_SKELETON, getString(R.string.GoogleFontsInfo)))
            }
            return
        }
        val installed = CustomFonts.list().mapTo(HashSet()) { it.name.lowercase(Locale.ROOT) }
        var count = 0
        for (family in families) {
            if (query.isNotEmpty()) {
                if (!family.searchName.contains(query)) continue
            } else {
                if (category != null && family.category != category) continue
                if (cyrillicOnly && !family.cyrillic) continue
            }
            val isInstalled = family.searchName in installed
            val warning = !isInstalled && cyrillicMatters && !family.cyrillic
            val sample = GoogleFonts.sample(family)
            items.add(
                FontCell.Factory.of(
                    FAMILY_ID_BASE + family.index,
                    FontCell.Data(
                        title = family.name,
                        subtitle = when {
                            isInstalled -> getString(R.string.FontInstalledLabel)
                            warning -> getString(R.string.FontNoCyrillicShort)
                            else -> categoryName(family.category)
                        },
                        sample = sample,
                        warning = warning,
                        radio = false,
                        accent = isInstalled,
                        pending = true,
                    ),
                    tag = family,
                )
            )
            count++
        }
        if (count == 0) {
            items.add(stub(STUB_EMPTY))
        } else {
            items.add(UItem.asShadow(SHADOW_INFO, getString(R.string.GoogleFontsInfo)))
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        val family = item.`object` as? GoogleFamily ?: return
        val context = context ?: return
        AndroidUtilities.hideKeyboard(parentActivity?.currentFocus)
        val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
        val cancel = GoogleFonts.download(family) { downloads ->
            progress.dismiss()
            if (downloads == null) {
                FontUi.showError(this, getString(R.string.GoogleFontsDownloadFailed))
            } else {
                FontInstaller.offer(this, downloads.map { FontInstaller.Candidate(it.font, FontMeta(family.name, it.weight, it.italic)) })
            }
        }
        progress.setOnCancelListener { cancel.run() }
        progress.showDelayed(PROGRESS_DELAY)
    }

    override fun onResume() {
        super.onResume()
        if (fragmentView != null) listView.adapter?.update(false)
    }

    private fun stub(kind: Int): UItem {
        val view = emptyView ?: EmptyStateView(context, resourceProvider).also { emptyView = it }
        if (view.tag != kind) {
            view.tag = kind
            if (kind == STUB_FAILED) {
                view.setAnimation(R.raw.utyan_empty)
                view.setText(getString(R.string.GoogleFontsLoadFailed))
                view.setButton(getString(R.string.Retry), ::retry)
            } else {
                view.setEmoji(currentAccount, EMPTY_EMOJI)
                view.setText(getString(R.string.NoResult))
                view.setButton(null, null)
            }
        }
        return UItem.asFullscreenCustom(view, dp(if (query.isEmpty()) STUB_OFFSET else STUB_OFFSET * 2), true).setTransparent(true)
    }

    private fun retry() {
        failed = false
        listView.adapter?.update(true)
        loadCatalog()
    }

    private fun loadCatalog() {
        GoogleFonts.loadCatalog { result ->
            families = result
            failed = result == null
            if (fragmentView != null) {
                listView.adapter?.update(true)
                layoutManager.scrollToPositionWithOffset(0, 0)
            }
        }
    }

    private fun setQuery(value: String) {
        if (query == value) return
        query = value
        listView.adapter?.update(false)
        listView.scrollToPosition(0)
    }

    private fun showFilter() {
        val anchor = filterItem ?: return
        ItemOptions.makeOptions(this, anchor).apply {
            if (cyrillicMatters) {
                addChecked(cyrillicOnly, getString(R.string.GoogleFontsCyrillicOnly)) {
                    cyrillicOnly = !cyrillicOnly
                    applyFilter()
                }
                addGap()
            }
            addChecked(category == null, getString(R.string.FontCategoryAll)) { setCategory(null) }
            for (entry in GoogleFontCategory.entries) {
                addChecked(category == entry, categoryName(entry)) { setCategory(entry) }
            }
            setGravity(Gravity.RIGHT)
            setOnTopOfScrim()
            val padding = Rect()
            ContextCompat.getDrawable(anchor.context, R.drawable.popup_fixed_alert4)?.getPadding(padding)
            translate(0f, -padding.top.toFloat())
            actionBar.showMenuOverlay(anchor, this)
        }
    }

    private fun setCategory(value: GoogleFontCategory?) {
        if (category == value) return
        category = value
        applyFilter()
    }

    private fun applyFilter() {
        listView.adapter?.update(false)
        listView.scrollToPosition(0)
    }

    private fun onSample(family: GoogleFamily, typeface: Typeface) {
        if (fragmentView == null) return
        for (i in 0 until listView.childCount) {
            val cell = listView.getChildAt(i) as? FontCell ?: continue
            if (cell.tag === family) cell.setSample(typeface)
        }
    }

    private fun categoryName(category: GoogleFontCategory): String = getString(
        when (category) {
            GoogleFontCategory.SANS -> R.string.FontCategorySans
            GoogleFontCategory.SERIF -> R.string.FontCategorySerif
            GoogleFontCategory.DISPLAY -> R.string.FontCategoryDisplay
            GoogleFontCategory.HANDWRITING -> R.string.FontCategoryHandwriting
            GoogleFontCategory.MONOSPACE -> R.string.FontCategoryMonospace
        }
    )

    private companion object {
        const val MENU_FILTER = 1
        const val SHADOW_SKELETON = 1
        const val SHADOW_INFO = 2
        const val SKELETON_ID_BASE = 10
        const val SKELETONS = 14
        const val STUB_FAILED = 1
        const val STUB_EMPTY = 2
        const val STUB_OFFSET = 74f
        const val EMPTY_EMOJI = "\uD83D\uDD0E"
        const val FAMILY_ID_BASE = 100
        const val PROGRESS_DELAY = 300L
    }
}
