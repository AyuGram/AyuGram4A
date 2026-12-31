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

package com.radolyn.ayugram.preferences.components

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MediaDataController
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper

@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class EmptyFiltersView(
    context: Context,
    resourcesProvider: Theme.ResourcesProvider?,
) : FrameLayout(context) {

    init {
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(AndroidUtilities.dp(20f), 0, AndroidUtilities.dp(20f), 0)
        }

        val imageView = BackupImageView(context)
        MediaDataController.getInstance(UserConfig.selectedAccount)
            .setPlaceholderImage(imageView, "AnimatedEmojies", "📂", "100_100")
        layout.addView(imageView, LayoutHelper.createLinear(100, 100, Gravity.CENTER, 0f, 0f, 0f, 20f))

        val textView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(Theme.getColor(Theme.key_emptyListPlaceholder, resourcesProvider))
            gravity = Gravity.CENTER_HORIZONTAL
            typeface = AndroidUtilities.regular()
            text = LocaleController.getString(R.string.RegexFiltersListEmpty)
        }
        layout.addView(textView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER))

        addView(layout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER))

        setOnTouchListener { _, _ -> true }
    }

    override fun hasOverlappingRendering(): Boolean = false
}
