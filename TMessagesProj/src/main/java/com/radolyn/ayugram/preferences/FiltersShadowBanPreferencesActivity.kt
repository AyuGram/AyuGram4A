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
import android.os.Bundle
import android.view.View
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.radolyn.ayugram.controllers.AyuFilterCacheController
import com.radolyn.ayugram.preferences.components.EmptyFiltersView
import com.radolyn.ayugram.preferences.utils.ShadowBanPopup
import com.radolyn.ayugram.utils.AyuMessageUtils
import com.radolyn.ayugram.utils.filters.AyuFilterUtils
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.DialogsActivity
import java.util.ArrayList

class FiltersShadowBanPreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val PEER_BASE = 40_000
    }

    private lateinit var addItem: ActionBarMenuItem
    private var emptyView: EmptyFiltersView? = null

    private var shadowBanned: List<Long> = emptyList()
    private val idToPeer = HashMap<Int, Long>()

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        shadowBanned = AyuFilterUtils.getShadowBanList().sorted()
        idToPeer.clear()
        if (shadowBanned.isNotEmpty()) {
            items.add(UItem.asHeader(getString(R.string.RegexFiltersHeader)))
            shadowBanned.forEachIndexed { i, dialogId ->
                val id = PEER_BASE + i
                idToPeer[id] = dialogId
                val subtext = when (val obj = AyuMessageUtils.getDialogInAnyWay(dialogId, UserConfig.selectedAccount, false)) {
                    is TLGen_Chat -> getString(R.string.ProfileChannel)
                    is TLGen_User -> if (obj.bot) getString(R.string.StarsSubscriptionBot) else getString(R.string.NotificationHiddenChatUserName)
                    else -> null
                }
                items.add(UItem.asAyuPeerCell(id, dialogId, null, subtext))
            }
        } else {
            val view = emptyView ?: EmptyFiltersView(context, resourceProvider).also { emptyView = it }
            items.add(UItem.asFullscreenCustom(view, 0, true).setTransparent(true))
        }
    }

    override fun createView(context: Context): View {
        val view = super.createView(context)

        addItem = actionBar.createMenu().addItem(0, R.drawable.msg_add).apply {
            contentDescription = getString(R.string.Add)
            visibility = View.VISIBLE
            tag = null
            setOnClickListener {
                val args = Bundle().apply {
                    putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_USERS_AND_CHANNELS)
                    putBoolean("onlySelect", true)
                    putBoolean("canSelectTopics", false)
                    putBoolean("allowSwitchAccount", true)
                    putBoolean("checkCanWrite", false)
                }
                val fragment = DialogsActivity(args)
                fragment.setDelegate { fragment1, dids, _, _, _, _, _, _ ->
                    if (dids.isNullOrEmpty()) return@setDelegate true
                    AyuFilterUtils.addShadowBan(dids[0].dialogId)
                    AyuFilterCacheController.rebuildCache()
                    fragment1.finishFragment()
                    listView.adapter.update(true)
                    true
                }
                presentFragment(fragment)
            }
        }

        return view
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id >= PEER_BASE) {
            idToPeer[item.id]?.let { ShadowBanPopup.show(this, view, x, y, it) { listView.adapter.update(false) } }
        }
    }

    override fun getTitle(): String = getString(R.string.FiltersShadowBan)
}
