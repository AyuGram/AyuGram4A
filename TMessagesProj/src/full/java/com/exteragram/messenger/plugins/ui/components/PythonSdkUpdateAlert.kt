/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui.components

import android.app.Activity
import android.text.SpannableStringBuilder
import com.exteragram.messenger.plugins.PythonPluginsEngine
import com.exteragram.messenger.plugins.PythonPluginsEngine.Updater.Companion.PythonSdkUpdateInfo
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.UItem
import java.io.IOException

class PythonSdkUpdateAlert(
    fragment: BaseFragment,
    private val update: PythonSdkUpdateInfo,
) : ComponentUpdateSheet(
    fragment,
    R.drawable.plugins_filled,
    getString(R.string.PluginsPySdkUpdate),
    update.version,
    update.document?.size ?: 0L,
    getString(R.string.UpdatePlugin),
) {

    internal var preview = false
    private var installStarted = false

    private val infoView = textCard(getString(R.string.PluginsPySdkUpdateInfo))
    private val changelogView = update.text?.takeIf { it.isNotBlank() }?.let { text ->
        val builder = SpannableStringBuilder(text)
        MessageObject.addEntitiesToText(builder, update.entities, false, false, false, false)
        textCard(builder)
    }

    init {
        if (update.can_not_skip) {
            setCanDismissWithSwipe(false)
            setCanDismissWithTouchOutside(false)
            setCancelable(false)
            setDelegate(object : BottomSheetDelegate() {
                override fun canDismiss(): Boolean = installStarted || isActivityGone()
            })
        }
        contentReady()
    }

    private fun isActivityGone(): Boolean {
        val activity = context as? Activity ?: return false
        return activity.isFinishing || activity.isDestroyed
    }

    override fun fillContent(items: ArrayList<UItem>) {
        items.add(UItem.asCustom(infoView))
        if (changelogView != null) {
            addSection(items, getString(R.string.PluginsPySdkWhatsNew))
            items.add(UItem.asCustom(changelogView))
        }
    }

    override fun onConfirm(enableAutoUpdate: Boolean) {
        installStarted = true
        if (preview) {
            return
        }
        if (enableAutoUpdate) {
            PythonPluginsEngine.Updater.enableAutoUpdate()
        }
        try {
            PythonPluginsEngine.Updater.savePythonSdkArchive(update, true)
        } catch (e: IOException) {
            FileLog.e(
                "Failed to load python-plugins-sdk file (${update.channel}, message id = ${update.message?.id})",
                e
            )
        }
    }
}
