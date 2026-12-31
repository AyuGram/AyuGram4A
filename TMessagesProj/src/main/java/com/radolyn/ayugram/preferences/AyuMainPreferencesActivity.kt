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
import android.view.View
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.components.HeaderSettingsCell
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.BuildVars
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.LaunchActivity
import java.util.ArrayList

class AyuMainPreferencesActivity : BasePreferencesActivity() {

    private enum class PreferenceItem {
        HEADER_CELL,
        GHOST_MODE_CATEGORY,
        SPY_CATEGORY,
        FILTERS_CATEGORY,
        CUSTOMIZATION_CATEGORY,
        CHANNEL,
        CHAT,
        CROWDIN,
        DOCS;

        val id: Int = ordinal + 1
    }

    private lateinit var headerSettingsCell: HeaderSettingsCell

    override fun getTitle(): String = getString(R.string.AyuPreferences)
    override fun needHideTitle(): Boolean = true
    override fun hasHeaderFade(): Boolean = false

    override fun createView(context: Context): View {
        headerSettingsCell = HeaderSettingsCell(context).apply { setIsAyuGram(true) }
        fragmentView = super.createView(context)
        return fragmentView
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asCustomShadow(headerSettingsCell, 198).setId(PreferenceItem.HEADER_CELL.id))

        items.add(UItem.asHeader(getString(R.string.Categories)))
        items.add(uButton(PreferenceItem.GHOST_MODE_CATEGORY, getString(R.string.CategoryGhostMode), R.drawable.ayu_ghost, linkAlias = "ghostMode"))
        items.add(uButton(PreferenceItem.SPY_CATEGORY, getString(R.string.CategorySpy), R.drawable.msg_bots, linkAlias = "spy"))
        items.add(uButton(PreferenceItem.FILTERS_CATEGORY, getString(R.string.CategoryFilters), R.drawable.menu_tag_filter, linkAlias = "filters"))
        items.add(uButton(PreferenceItem.CUSTOMIZATION_CATEGORY, getString(R.string.CategoryCustomization), R.drawable.msg_theme, linkAlias = "customization"))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.Links)))
        items.add(uButton(PreferenceItem.CHANNEL, getString(R.string.ProfileChannel), R.drawable.msg_channel, "@ayugram", searchable = false))
        items.add(uButton(PreferenceItem.CHAT, getString(R.string.SearchAllChatsShort), R.drawable.msg_groups, "@ayugramchat", searchable = false))
        items.add(uButton(PreferenceItem.CROWDIN, getString(R.string.Crowdin), R.drawable.msg_translate, "Crowdin", searchable = false))
        items.add(uButton(PreferenceItem.DOCS, getString(R.string.DocsText), R.drawable.msg_language, "ayugram.one", showDivider = false, searchable = false))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id <= 0 || item.id > PreferenceItem.entries.size) return
        val clickedItem = PreferenceItem.entries[item.id - 1]
        when (clickedItem) {
            PreferenceItem.HEADER_CELL -> if (!BuildVars.PM_BUILD) (parentActivity as? LaunchActivity)?.checkAppUpdate(true)
            PreferenceItem.GHOST_MODE_CATEGORY -> presentFragment(GhostModePreferencesActivity())
            PreferenceItem.SPY_CATEGORY -> presentFragment(SpyPreferencesActivity())
            PreferenceItem.FILTERS_CATEGORY -> presentFragment(FiltersPreferencesActivity())
            PreferenceItem.CUSTOMIZATION_CATEGORY -> presentFragment(CustomizationPreferencesActivity())
            PreferenceItem.CHANNEL -> messagesController.openByUserName("ayugram", this, 1)
            PreferenceItem.CHAT -> messagesController.openByUserName("ayugramchat", this, 1)
            PreferenceItem.CROWDIN -> Browser.openUrl(parentActivity, "https://translate.ayugram.one")
            PreferenceItem.DOCS -> Browser.openUrl(parentActivity, "https://docs.ayugram.one")
        }
    }

    override fun getListTopPadding(topInset: Int): Int =
        topInset + AndroidUtilities.dp(12f)
}
