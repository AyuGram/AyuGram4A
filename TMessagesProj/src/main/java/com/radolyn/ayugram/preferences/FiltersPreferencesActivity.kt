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

import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.AyuConstants
import com.radolyn.ayugram.controllers.AyuFilterCacheController
import com.radolyn.ayugram.database.AyuData
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion
import com.radolyn.ayugram.filtersEnabled
import com.radolyn.ayugram.hideFromBlocked
import com.radolyn.ayugram.preferences as ayuPreferences
import com.radolyn.ayugram.preferences.components.PeerCell
import com.radolyn.ayugram.regexFiltersInChats
import com.radolyn.ayugram.utils.AyuMessageUtils
import com.radolyn.ayugram.utils.filters.AyuFilterUtils
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ContactsController
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.EditTextSettingsCell
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.DialogsActivity
import java.io.IOException
import java.util.ArrayList
import java.util.UUID

class FiltersPreferencesActivity : BasePreferencesActivity(), NotificationCenter.NotificationCenterDelegate {

    companion object {
        private const val DIALOG_ENTRY_BASE = 10_000
    }

    private lateinit var menuItem: ActionBarMenuItem

    private lateinit var exportItemItem: ActionBarMenuItem.Item

    private enum class ItemId {
        HEADER_GENERAL,
        ENABLE,
        ENABLE_IN_CHATS,
        HIDE_FROM_BLOCKED,
        SHADOW_DIVIDER,
        SHARED_FILTERS,
        SHADOWBAN,
        // dynamic chat entries start from DIALOG_ENTRY_BASE
        ;

        val id: Int = ordinal + 1
    }

    private val filtersByDialogId = HashMap<Long, FilterItem>()
    private val idToDialog = HashMap<Int, Long>()
    private var sharedCount = 0

    private class FilterItem {
        var plus = 0
        var minus = 0
    }

    override fun onFragmentCreate(): Boolean {
        super.onFragmentCreate()
        NotificationCenter.getGlobalInstance().addObserver(this, AyuConstants.PEER_RESOLVED_NOTIFICATION)
        return true
    }

    override fun onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, AyuConstants.PEER_RESOLVED_NOTIFICATION)
        super.onFragmentDestroy()
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        if (id == AyuConstants.PEER_RESOLVED_NOTIFICATION) {
            if (fragmentView != null) listView.adapter.update(false)
        }
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)

        val menu = actionBar.createMenu()
        menuItem = menu.addItem(0, R.drawable.ic_ab_other)
        menuItem.visibility = if (filtersEnabled) View.VISIBLE else View.GONE
        menuItem.lazilyAddSubItem(1, R.drawable.msg_user_search, getString(R.string.FiltersMenuSelectChat))
        menuItem.lazilyAddSubItem(2, R.drawable.msg_archive, getString(R.string.FiltersMenuImport))
        exportItemItem = menuItem.lazilyAddSubItem(3, R.drawable.msg_unarchive, getString(R.string.FiltersMenuExport))
        exportItemItem.setVisibility(View.GONE)
        val cleanItem = menuItem.lazilyAddSubItem(4, R.drawable.msg_clear, getString(R.string.FiltersMenuClear))
        cleanItem.setColors(Theme.getColor(Theme.key_color_red), Theme.getColor(Theme.key_color_red))

        menuItem.setSubMenuDelegate(object : ActionBarMenuItem.ActionBarSubMenuItemDelegate {
            override fun onShowSubMenu() {
                exportItemItem.setVisibility(if (filtersByDialogId.isNotEmpty() || sharedCount > 0) View.VISIBLE else View.GONE)
            }

            override fun onHideSubMenu() {}
        })

        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> finishFragment()
                    1 -> selectChat()
                    2 -> importFilters()
                    3 -> exportFilters()
                    4 -> clearFilters()
                }
            }
        })

        return view
    }

    override fun getTitle(): String = getString(R.string.RegexFilters)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        sharedCount = 0
        filtersByDialogId.clear()
        idToDialog.clear()
        val filters = AyuData.getRegexFilterDao().getAll()
        val exclusions = AyuData.getRegexFilterDao().getAllExclusions()
        for (filter in filters) {
            if (filter.dialogId == null) {
                sharedCount++
            } else {
                filtersByDialogId.getOrPut(filter.dialogId) { FilterItem() }.plus += 1
            }
        }
        for (exclusion in exclusions) {
            filtersByDialogId.getOrPut(exclusion.dialogId) { FilterItem() }.minus += 1
        }

        items.add(
            UItem.asRippleCheck(ItemId.ENABLE.id, getString(R.string.RegexFiltersEnable))
                .setChecked(filtersEnabled)
                .setSearchable(this)
                .setLinkAlias("filtersEnabled", this)
        )
        if (!filtersEnabled) {
            items.add(UItem.asShadow(getString(R.string.RegexFiltersEnableInfo)))
            return
        }
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.General)))
        items.add(uCheck(ItemId.ENABLE_IN_CHATS, getString(R.string.RegexFiltersEnableSharedInChats), regexFiltersInChats, linkAlias = "filtersInChats"))
        items.add(uCheck(ItemId.HIDE_FROM_BLOCKED, getString(R.string.FiltersHideFromBlocked), hideFromBlocked, linkAlias = "hideFromBlocked"))
        items.add(UItem.asShadow())

        items.add(
            UItem.asAyuPeerCell(
                DIALOG_ENTRY_BASE - 2,
                PeerCell.PEER_ID_SHARED_FILTERS,
                getString(R.string.RegexFiltersShared),
                LocaleController.formatPluralString("RegexFiltersAmount", sharedCount)
            )
                .setSearchable(this)
                .setLinkAlias("sharedFilters", this)
        )
        items.add(
            UItem.asAyuPeerCell(
                DIALOG_ENTRY_BASE - 1,
                PeerCell.PEER_ID_SHADOW_BAN,
                getString(R.string.FiltersShadowBan),
                LocaleController.formatPluralString("RegexFiltersAmount", AyuFilterUtils.getShadowBanList().size)
            )
                .setSearchable(this)
                .setLinkAlias("shadowBanList", this)
        )

        items.add(UItem.asShadow())

        var i = 0
        for ((dialogId, fi) in filtersByDialogId) {
            val obj = AyuMessageUtils.getDialogInAnyWay(dialogId, currentAccount)
            val title = if (obj != null) {
                ContactsController.formatName(obj).takeUnless { it.isNullOrEmpty() } ?: "?"
            } else {
                dialogId.toString()
            }
            val s = buildString {
                if (fi.plus > 0) append(LocaleController.formatPluralString("RegexFiltersAmount", fi.plus))
                if (fi.plus > 0 && fi.minus > 0) append(", ")
                if (fi.minus > 0) append(LocaleController.formatPluralString("RegexFiltersExcludedAmount", fi.minus))
            }
            val id = DIALOG_ENTRY_BASE + i
            idToDialog[id] = dialogId
            items.add(UItem.asAyuPeerCell(id, dialogId, title, s))
            i++
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id == DIALOG_ENTRY_BASE - 2) {
            presentFragment(FiltersListPreferencesActivity(null))
            return
        }
        if (item.id == DIALOG_ENTRY_BASE - 1) {
            presentFragment(FiltersShadowBanPreferencesActivity())
            return
        }
        if (item.id >= DIALOG_ENTRY_BASE) {
            idToDialog[item.id]?.let { presentFragment(FiltersListPreferencesActivity(it)) }
            return
        }

        if (item.id <= 0 || item.id > ItemId.entries.size) return
        when (ItemId.entries[item.id - 1]) {
            ItemId.ENABLE -> {
                toggleBooleanSettingAndRefresh(item) { filtersEnabled = it }
                (view as TextCheckCell).setBackgroundColorAnimated(filtersEnabled, Theme.getColor(if (filtersEnabled) Theme.key_windowBackgroundChecked else Theme.key_windowBackgroundUnchecked))
                menuItem.visibility = if (filtersEnabled) View.VISIBLE else View.GONE
            }
            ItemId.ENABLE_IN_CHATS -> toggleBooleanSettingAndRefresh(item) { regexFiltersInChats = it }
            ItemId.HIDE_FROM_BLOCKED -> {
                toggleBooleanSettingAndRefresh(item) { hideFromBlocked = it }
                if (hideFromBlocked) {
                    messagesController.getBlockedPeersFull(true)
                    if (!filtersEnabled) {
                        filtersEnabled = true
                        listView.adapter.update(true)
                        AyuFilterCacheController.rebuildCache()
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.FiltersHideFromBlockedNote)).show()
                    }
                }
            }
            else -> {}
        }
    }

    private fun selectChat() {
        val args = Bundle().apply {
            putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_CHANNELS_AND_GROUPS_AND_BOTS)
            putBoolean("onlySelect", true)
            putBoolean("canSelectTopics", false)
            putBoolean("allowSwitchAccount", true)
            putBoolean("checkCanWrite", false)
        }
        val fragment = DialogsActivity(args)
        fragment.setDelegate { fragment1, dids, _, _, _, _, _, _ ->
            if (dids.isNullOrEmpty()) return@setDelegate true
            val dialogId = dids[0].dialogId
            if (fragment === fragment1) {
                presentFragment(FiltersListPreferencesActivity(dialogId), true)
            } else {
                fragment1.presentFragment(FiltersListPreferencesActivity(dialogId), true)
            }
            true
        }
        presentFragment(fragment)
    }

    private fun importFilters() {
        val builder = BottomSheet.Builder(context)
        builder.setTitle(getString(R.string.FiltersImportTitle))
        builder.setItems(
            arrayOf<CharSequence>(
                getString(R.string.FiltersImportClipboard),
                getString(R.string.FiltersImportURL)
            )
        ) { _, i ->
            val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val data = clipboardManager.text?.toString() ?: ""
            if (i == 0) {
                try {
                    AyuFilterUtils.importFilters(this, data)
                } catch (_: Exception) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.error, getString(R.string.FiltersToastFailImport)).show()
                }
            } else if (i == 1) {
                val lastLink = ayuPreferences.getString("lastFiltersImportLink", "")
                val link = if (data.contains(".txt") || data.contains("github") || data.contains("bin") || data.contains("paste")) data else lastLink
                val builder2 = AlertDialog.Builder(context)
                builder2.setTitle(getString(R.string.FiltersImportURL))
                val layout = LinearLayout(context)
                val input = EditTextSettingsCell(context)
                input.setText(link, true)
                layout.gravity = LinearLayout.VERTICAL
                layout.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 24, 0))
                builder2.setView(layout)
                builder2.setPositiveButton(getString(R.string.FiltersImportAction)) { dialog, _ ->
                    AyuFilterUtils.importFromLink(dialog, this, input.text)
                }
                builder2.setNegativeButton(getString(R.string.Cancel)) { dialog, _ -> dialog.cancel() }
                builder2.show()
            }
        }
        builder.create().show()
    }

    private fun exportFilters() {
        val builder = BottomSheet.Builder(context)
        builder.setTitle(getString(R.string.FiltersExportTitle))
        builder.setItems(
            arrayOf<CharSequence>(
                getString(R.string.FiltersExportClipboard),
                getString(R.string.FiltersExportURL)
            )
        ) { _, i ->
            val exported = AyuFilterUtils.export()
            if (i == 0) {
                AndroidUtilities.addToClipboard(exported)
                if (AndroidUtilities.shouldShowClipboardToast()) {
                    try {
                        Toast.makeText(parentActivity, getString(R.string.TextCopied), Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                    }
                }
            } else if (i == 1) {
                val client = OkHttpClient.Builder().followRedirects(true).build()
                client.newCall(
                    Request.Builder()
                        .url("https://dpaste.com/api/v2/")
                        .post(
                            MultipartBody.Builder()
                                .setType(MultipartBody.FORM)
                                .addFormDataPart("content", exported)
                                .addFormDataPart("syntax", "json")
                                .addFormDataPart("title", "AyuGram Filters")
                                .build()
                        )
                        .build()
                ).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        AndroidUtilities.runOnUIThread {
                            BulletinFactory.of(this@FiltersPreferencesActivity).createSimpleBulletin(R.raw.error, getString(R.string.FiltersToastFailFetch)).show()
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val url = response.use { if (it.isSuccessful) it.header("Location") else null }

                        AndroidUtilities.runOnUIThread {
                            if (url != null) {
                                AndroidUtilities.addToClipboard("$url.txt")
                                if (AndroidUtilities.shouldShowClipboardToast()) {
                                    try {
                                        Toast.makeText(parentActivity, getString(R.string.TextCopied), Toast.LENGTH_SHORT).show()
                                    } catch (_: Exception) {
                                    }
                                }
                            } else {
                                BulletinFactory.of(this@FiltersPreferencesActivity).createSimpleBulletin(R.raw.error, getString(R.string.FiltersToastFailPublish)).show()
                            }
                        }
                    }
                })
            }
        }
        builder.create().show()
    }

    private fun clearFilters() {
        val builder = AlertDialog.Builder(context)
        builder.setTitle(getString(R.string.FiltersClearPopupTitle))
        builder.setMessage(getString(R.string.FiltersClearPopupText))
        builder.setPositiveButton(getString(R.string.FiltersClearPopupActionText)) { _, _ ->
            AyuData.clearRegexFilterDatabase()
            AyuFilterCacheController.rebuildCache()
            listView.adapter.update(true)
        }
        builder.setNegativeButton(getString(R.string.Cancel), null)

        val unknown = getUnknown()
        val unknownExclusions = getUnknownExclusions()
        if (unknown.isNotEmpty() || unknownExclusions.isNotEmpty()) {
            builder.setNeutralButton(getString(R.string.FiltersClearPopupAltActionText)) { _, _ ->
                for (filterId in unknown) {
                    AyuData.getRegexFilterDao().delete(filterId)
                }
                for (exclusion in unknownExclusions) {
                    AyuData.getRegexFilterDao().deleteExclusion(exclusion.dialogId, exclusion.filterId)
                }
                AyuFilterCacheController.rebuildCache()
                listView.adapter.update(true)
            }
        }

        val dialog = builder.create()
        showDialog(dialog)
        (dialog.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)?.setTextColor(Theme.getColor(Theme.key_text_RedBold))
    }

    private fun getUnknown(): List<UUID> {
        val unknown = HashSet<UUID>()
        for (filter in AyuData.getRegexFilterDao().getAll()) {
            if (filter.dialogId != null && AyuMessageUtils.getDialogInAnyWay(filter.dialogId, UserConfig.selectedAccount, false) == null) {
                unknown.add(filter.id)
            }
        }
        return ArrayList(unknown)
    }

    private fun getUnknownExclusions(): List<RegexFilterGlobalExclusion> {
        val unknown = HashSet<RegexFilterGlobalExclusion>()
        for (exclusion in AyuData.getRegexFilterDao().getAllExclusions()) {
            if (AyuMessageUtils.getDialogInAnyWay(exclusion.dialogId, UserConfig.selectedAccount, false) == null || AyuData.getRegexFilterDao().getById(exclusion.filterId) == null) {
                unknown.add(exclusion)
            }
        }
        return ArrayList(unknown)
    }
}
