/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui.components

import com.exteragram.messenger.plugins.PythonPluginsEngine
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.UItem

internal class AnalyzerUpdateAlert(
    fragment: BaseFragment,
    analyzerVersion: String,
    document: TLRPC.Document,
    private val firstInstall: Boolean = false,
    private val confirm: () -> Unit,
) : ComponentUpdateSheet(
    fragment,
    R.drawable.plugin_analysis_shield,
    getString(if (firstInstall) R.string.PluginAnalyzerComponent else R.string.PluginAnalyzerUpdateTitle),
    analyzerVersion,
    document.size,
    getString(if (firstInstall) R.string.InstallPlugin else R.string.UpdatePlugin),
) {
    private val infoView = if (firstInstall) null else textCard(getString(R.string.PluginAnalyzerUpdateInfo))

    init {
        contentReady()
    }

    override fun fillContent(items: ArrayList<UItem>) {
        if (infoView != null) {
            items.add(UItem.asCustom(infoView))
            return
        }
        val color = getThemedColor(Theme.key_featuredStickers_addButton)
        FEATURES.forEach { (icon, title, subtitle) ->
            val row = AnalysisStatementRow(
                key = "feature:$title",
                iconRes = icon,
                color = color,
                title = getString(title),
                subtitle = getString(subtitle),
                values = emptyList(),
                evidence = null,
            )
            items.add(AnalysisStatementCell.Factory.of(row, false, null))
        }
    }

    override fun onConfirm(enableAutoUpdate: Boolean) {
        if (enableAutoUpdate) {
            PythonPluginsEngine.Updater.enableAutoUpdate()
        }
        confirm()
    }

    private companion object {
        val FEATURES = listOf(
            Triple(R.drawable.plugin_analysis_code, R.string.PluginAnalyzerFeatureCheck, R.string.PluginAnalyzerFeatureCheckInfo),
            Triple(R.drawable.plugin_analysis_device, R.string.PluginAnalyzerFeatureLocal, R.string.PluginAnalyzerFeatureLocalInfo),
            Triple(R.drawable.plugin_analysis_download, R.string.PluginAnalyzerFeatureSeparate, R.string.PluginAnalyzerFeatureSeparateInfo),
        )
    }
}
