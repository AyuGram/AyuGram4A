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
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.components.CheckBoxRow
import com.exteragram.messenger.fonts.CustomFonts
import com.exteragram.messenger.fonts.FontInstaller
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Stories.recorder.ButtonWithCounterView

class FontInstallSheet(
    context: Context,
    private val candidates: List<FontInstaller.Candidate>,
    private val sample: Typeface?,
    resourcesProvider: Theme.ResourcesProvider?,
    private val onInstall: (apply: Boolean) -> Unit,
) : BottomSheet(context, false, resourcesProvider) {

    init {
        fixNavigationBar()
        setApplyBottomPadding(false)
        setCustomView(createView(context))
    }

    private fun createView(context: Context): View {
        val families = candidates.groupBy { it.family }
        val family = candidates.first().family
        val faces = families.getValue(family)
        val installed = CustomFonts.list().firstOrNull { it.name.equals(family, ignoreCase = true) }
        val textColor = getThemedColor(Theme.key_dialogTextBlack)

        val container = LinearLayout(context)
        container.orientation = LinearLayout.VERTICAL
        container.setPadding(0, dp(16f), 0, 0)

        val card = LinearLayout(context)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(20f), dp(18f), dp(20f), dp(20f))
        card.background = Theme.createRoundRectDrawable(dp(16f), Theme.multAlpha(textColor, 0.06f))

        val glyphs = TextView(context)
        glyphs.typeface = sample
        glyphs.gravity = Gravity.CENTER
        glyphs.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 44f)
        glyphs.setTextColor(textColor)
        glyphs.text = SAMPLE
        card.addView(glyphs, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        val pangram = TextView(context)
        pangram.typeface = sample
        pangram.gravity = Gravity.CENTER
        pangram.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        pangram.setTextColor(textColor)
        pangram.text = getString(R.string.FontPreviewOutgoing)
        card.addView(pangram, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 8f, 0f, 0f))

        container.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16f, 0f, 16f, 16f))

        val titleView = TextView(context)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
        titleView.typeface = AndroidUtilities.bold()
        titleView.gravity = Gravity.CENTER
        titleView.setTextColor(textColor)
        titleView.text = if (families.size > 1) LocaleController.formatPluralString("FontsCount", families.size) else family
        container.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 0f, 24f, 0f))

        val subtitleView = TextView(context)
        subtitleView.typeface = AndroidUtilities.regular()
        subtitleView.gravity = Gravity.CENTER
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText))
        subtitleView.text = if (families.size > 1) {
            families.keys.joinToString(", ")
        } else {
            FontUi.stylesLabel(faces.any { it.font.isVariable() }, faces.size)
        }
        container.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 4f, 24f, 0f))

        if (CustomFonts.cyrillicMatters() && faces.filter { !it.italic }.ifEmpty { faces }.any { !it.font.supports(CYRILLIC) }) {
            val warningView = TextView(context)
            warningView.typeface = FontUi.systemTypeface
            warningView.gravity = Gravity.CENTER
            warningView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            warningView.setTextColor(getThemedColor(Theme.key_text_RedRegular))
            warningView.text = getString(R.string.FontNoCyrillic)
            container.addView(warningView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24f, 12f, 24f, 0f))
        }

        val button = ButtonWithCounterView(context, true, resourcesProvider)
        button.setRound()
        button.setText(
            getString(
                when {
                    families.size > 1 -> R.string.FontInstallMany
                    installed != null -> R.string.FontAddStyles
                    else -> R.string.FontInstall
                }
            ),
            false
        )
        container.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 16, 24, 16, 12))

        val applyRow = if (installed == null || !CustomFonts.isActive(installed)) {
            CheckBoxRow(context, getString(R.string.FontApplyAfterInstall), true, resourcesProvider = resourcesProvider).also {
                container.addView(it, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 8))
            }
        } else {
            null
        }

        button.setOnClickListener {
            dismiss()
            AndroidUtilities.runOnUIThread({ onInstall(applyRow?.isChecked == true) }, DISMISS_DELAY)
        }
        return container
    }

    private companion object {
        const val SAMPLE = "Aa"
        const val CYRILLIC = "АБВЖЩЫЯабвжщыя"
        const val DISMISS_DELAY = 200L
    }
}
