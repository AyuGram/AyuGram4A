/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui.components

import android.content.Context
import android.text.TextUtils
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ActionBar.ThemeBind
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import org.telegram.ui.Stories.recorder.HintView2

class PluginSelectorCell(
    context: Context,
    resourcesProvider: Theme.ResourcesProvider?
) : TextCell(context, resourcesProvider) {

    private var value: CharSequence = ""
    private var wrapped = false

    init {
        ThemeBind.textColor(subtitleView, Theme.key_windowBackgroundWhiteValueText, resourcesProvider)
    }

    fun bind(title: CharSequence?, value: CharSequence?, iconResId: Int, divider: Boolean) {
        if (iconResId != 0) setTextAndIcon(title, iconResId, divider) else setText(title, divider)
        this.value = value ?: ""
        showValue()
        requestLayout()
    }

    override fun setValue(value: CharSequence?, animated: Boolean) {
        this.value = value ?: ""
        if (wrapped) subtitleView.setText(this.value) else valueTextView.setText(this.value, animated)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (width > 0) {
            val titleWidth = HintView2.measureCorrectly(textView.text, textView.textPaint)
            val valueWidth = HintView2.measureCorrectly(value, valueTextView.paint)
            val wrapped = titleWidth + valueWidth + dp(16f) > width - dp(71f + leftPadding)
            if (wrapped != this.wrapped) {
                this.wrapped = wrapped
                showValue()
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun showValue() {
        heightDp = if (wrapped) 60 else 50
        imageView.translationY = if (wrapped) dp(2f).toFloat() else 0f
        if (wrapped) {
            valueTextView.setText("", false)
            valueTextView.visibility = View.GONE
            setSubtitle(value)
        } else {
            setSubtitle(null)
            valueTextView.setText(value, false)
            valueTextView.visibility = View.VISIBLE
        }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (wrapped && !TextUtils.isEmpty(textView.text) && value.isNotEmpty()) {
            info.text = TextUtils.concat(textView.text, ": ", value)
        }
    }

    class Factory : UItem.UItemFactory<PluginSelectorCell>() {
        override fun createView(
            context: Context,
            listView: RecyclerListView?,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): PluginSelectorCell = PluginSelectorCell(context, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter,
            listView: UniversalRecyclerView
        ) {
            (view as? PluginSelectorCell)?.bind(item.text, item.textValue, item.iconResId, divider)
        }

        override fun contentsEquals(a: UItem, b: UItem): Boolean =
            a.id == b.id &&
                a.iconResId == b.iconResId &&
                TextUtils.equals(a.text, b.text) &&
                TextUtils.equals(a.textValue, b.textValue)

        companion object {
            init {
                setup(Factory())
            }

            @JvmStatic
            fun of(text: CharSequence?, value: CharSequence?): UItem =
                UItem.ofFactory(Factory::class.java).apply {
                    this.text = text
                    this.textValue = value
                }
        }
    }
}
