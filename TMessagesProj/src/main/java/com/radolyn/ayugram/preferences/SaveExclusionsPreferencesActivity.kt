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

import android.view.View
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.saveExclusionsAlways
import com.radolyn.ayugram.saveExclusionsAlwaysFlags
import com.radolyn.ayugram.saveExclusionsNever
import com.radolyn.ayugram.saveExclusionsNeverFlags
import com.radolyn.ayugram.saveExclusionsWhitelist
import com.radolyn.ayugram.setSaveExclusions
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.util.ArrayList

class SaveExclusionsPreferencesActivity : BasePreferencesActivity() {

    private enum class ItemId {
        MODE_ALL,
        MODE_SELECTED,
        ALWAYS,
        NEVER;

        val id: Int = ordinal + 1
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val whitelist = saveExclusionsWhitelist
        val modeInfo = when {
            !whitelist -> getString(R.string.SaveExclusionsAllChatsInfo)
            saveExclusionsAlways.isEmpty() && saveExclusionsAlwaysFlags == 0 -> getString(R.string.SaveExclusionsSelectedChatsInfo) + " " + getString(R.string.SaveExclusionsNothingSaved)
            else -> getString(R.string.SaveExclusionsSelectedChatsInfo)
        }

        items.add(UItem.asTopView(getTitle(), getString(R.string.SaveExclusionsTopInfo), "RestrictedEmoji", "\uD83D\uDCE5"))

        items.add(UItem.asHeader(getString(R.string.SaveExclusionsModeHeader)))
        items.add(UItem.asRadio(ItemId.MODE_ALL.id, getString(R.string.FilterAllChats)).setChecked(!whitelist))
        items.add(UItem.asRadio(ItemId.MODE_SELECTED.id, getString(R.string.SaveExclusionsOnlySelected)).setChecked(whitelist))
        items.add(UItem.asShadow(AndroidUtilities.replaceTags(modeInfo)))

        val mainFlags = if (whitelist) saveExclusionsAlwaysFlags else saveExclusionsNeverFlags
        val overrideIds = if (whitelist) saveExclusionsNever else saveExclusionsAlways
        val overrideFlags = if (whitelist) saveExclusionsNeverFlags else saveExclusionsAlwaysFlags
        val showOverride = mainFlags != 0 || overrideIds.isNotEmpty() || overrideFlags != 0

        items.add(UItem.asHeader(getString(R.string.SaveExclusionsHeader)))
        items.add(listButton(whitelist))
        if (showOverride) {
            items.add(listButton(!whitelist))
        }
        items.add(UItem.asShadow(AndroidUtilities.replaceTags(getString(R.string.SaveExclusionsInfo))))
    }

    private fun listButton(always: Boolean): UItem = if (always) {
        UItem.asButton(ItemId.ALWAYS.id, getListTitle(true), getListValue(saveExclusionsAlways, saveExclusionsAlwaysFlags))
    } else {
        UItem.asButton(ItemId.NEVER.id, getListTitle(false), getListValue(saveExclusionsNever, saveExclusionsNeverFlags))
    }

    private fun getListTitle(always: Boolean): String =
        getString(if (always) R.string.SaveExclusionsAlwaysSave else R.string.SaveExclusionsNeverSave)

    private fun getListValue(ids: Set<String>, flags: Int): String {
        val categories = SaveExclusionsSelectActivity.categories.filter { flags and it.flag != 0 }
        return when {
            categories.isEmpty() && ids.isEmpty() -> getString(R.string.FilterAddChats)
            categories.isEmpty() -> LocaleController.formatPluralString("Chats", ids.size)
            categories.size == 1 && ids.isEmpty() -> getString(categories[0].title)
            else -> "${getString(categories[0].title)} +${categories.size - 1 + ids.size}"
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            ItemId.MODE_ALL.id, ItemId.MODE_SELECTED.id -> {
                val whitelist = item.id == ItemId.MODE_SELECTED.id
                if (saveExclusionsWhitelist != whitelist) {
                    saveExclusionsWhitelist = whitelist
                    listView.adapter.update(true)
                }
            }
            ItemId.ALWAYS.id, ItemId.NEVER.id -> {
                val always = item.id == ItemId.ALWAYS.id
                val ids = (if (always) saveExclusionsAlways else saveExclusionsNever).mapNotNull { it.toLongOrNull() }
                val flags = if (always) saveExclusionsAlwaysFlags else saveExclusionsNeverFlags
                presentFragment(SaveExclusionsSelectActivity(getListTitle(always), ids, flags) { newIds, newFlags ->
                    setSaveExclusions(always, newIds.mapTo(HashSet()) { it.toString() }, newFlags)
                })
            }
        }
    }

    override fun needHideTitle(): Boolean = true

    override fun getTitle(): String = getString(R.string.SaveExclusions)
}
