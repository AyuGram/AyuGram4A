/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.exteragram.messenger.fonts.GoogleFamily
import com.exteragram.messenger.fonts.GoogleFonts
import com.exteragram.messenger.getSectionRadiusDp
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RadioButton
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView

@SuppressLint("ViewConstructor")
class FontCell(context: Context, private val resourcesProvider: Theme.ResourcesProvider?) : FrameLayout(context) {

    class Data(
        val title: CharSequence,
        val subtitle: CharSequence?,
        val sample: Typeface?,
        val titleTypeface: Typeface? = null,
        val warning: Boolean = false,
        val radio: Boolean = true,
        val accent: Boolean = false,
        val pending: Boolean = false,
        val reorder: Boolean = false,
    ) {
        fun sameAs(other: Data): Boolean =
            TextUtils.equals(title, other.title) && TextUtils.equals(subtitle, other.subtitle) && sample === other.sample &&
                titleTypeface === other.titleTypeface && warning == other.warning && radio == other.radio &&
                accent == other.accent && pending == other.pending && reorder == other.reorder
    }

    private val sampleView = TextView(context)
    private val titleView = TextView(context)
    private val subtitleView = TextView(context)
    private val radioButton = RadioButton(context)
    private val reorderView = ImageView(context)

    private var needDivider = false
    private var boundId = 0

    init {
        setWillNotDraw(false)
        val rtl = LocaleController.isRTL
        val start = if (rtl) Gravity.RIGHT else Gravity.LEFT
        val end = if (rtl) Gravity.LEFT else Gravity.RIGHT

        sampleView.text = SAMPLE
        sampleView.gravity = Gravity.CENTER
        sampleView.includeFontPadding = false
        sampleView.isSingleLine = true
        sampleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19f)
        sampleView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText))
        sampleView.background = Theme.createRoundRectDrawable(
            dp(tileRadius()),
            Theme.multAlpha(color(Theme.key_windowBackgroundWhiteBlackText), 0.06f)
        )
        addView(
            sampleView,
            LayoutHelper.createFrame(TILE, TILE.toFloat(), start or Gravity.CENTER_VERTICAL, TILE_MARGIN, 0f, TILE_MARGIN, 0f)
        )

        titleView.gravity = start
        titleView.includeFontPadding = false
        titleView.isSingleLine = true
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
        titleView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText))

        subtitleView.gravity = start
        subtitleView.includeFontPadding = false
        subtitleView.isSingleLine = true
        subtitleView.ellipsize = TextUtils.TruncateAt.END
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)

        val texts = LinearLayout(context)
        texts.orientation = LinearLayout.VERTICAL
        texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        texts.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 4f, 0f, 0f))
        addView(
            texts,
            LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), start or Gravity.CENTER_VERTICAL,
                if (rtl) RADIO_SPACE else TEXT_START, 0f, if (rtl) TEXT_START else RADIO_SPACE, 0f
            )
        )

        radioButton.setSize(dp(20f))
        radioButton.setColor(color(Theme.key_radioBackground), color(Theme.key_radioBackgroundChecked))
        addView(radioButton, LayoutHelper.createFrame(22, 22f, end or Gravity.CENTER_VERTICAL, 18f, 0f, 18f, 0f))

        reorderView.setImageResource(R.drawable.list_reorder)
        reorderView.colorFilter = PorterDuffColorFilter(color(Theme.key_windowBackgroundWhiteGrayIcon), PorterDuff.Mode.MULTIPLY)
        reorderView.scaleType = ImageView.ScaleType.CENTER
        reorderView.visibility = GONE
        addView(reorderView, LayoutHelper.createFrame(48, 48f, end or Gravity.CENTER_VERTICAL, 4f, 0f, 4f, 0f))
    }

    fun set(id: Int, data: Data, checked: Boolean, divider: Boolean) {
        needDivider = divider
        sampleView.animate().cancel()
        sampleView.typeface = data.sample ?: AndroidUtilities.regular()
        sampleView.alpha = if (data.pending && data.sample == null) PENDING_ALPHA else 1f
        titleView.typeface = data.titleTypeface ?: AndroidUtilities.regular()
        titleView.text = data.title
        subtitleView.typeface = AndroidUtilities.regular()
        subtitleView.text = data.subtitle
        subtitleView.visibility = if (data.subtitle.isNullOrEmpty()) GONE else VISIBLE
        subtitleView.setTextColor(
            color(
                when {
                    data.warning -> Theme.key_text_RedRegular
                    data.accent -> Theme.key_windowBackgroundWhiteBlueText2
                    else -> Theme.key_windowBackgroundWhiteGrayText
                }
            )
        )
        radioButton.visibility = if (data.radio) VISIBLE else GONE
        reorderView.visibility = if (data.reorder) VISIBLE else GONE
        radioButton.setChecked(checked, boundId == id && isAttachedToWindow)
        boundId = id
        invalidate()
    }

    fun setSample(typeface: Typeface) {
        sampleView.typeface = typeface
        sampleView.animate().alpha(1f).setDuration(SAMPLE_FADE).start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(HEIGHT), MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (!needDivider) return
        val inset = dp(TEXT_START).toFloat()
        val y = measuredHeight - 1f
        if (LocaleController.isRTL) {
            canvas.drawLine(0f, y, measuredWidth - inset, y, Theme.dividerPaint)
        } else {
            canvas.drawLine(inset, y, measuredWidth.toFloat(), y, Theme.dividerPaint)
        }
    }

    private fun color(key: Int) = Theme.getColor(key, resourcesProvider)

    class Factory : UItem.UItemFactory<FontCell>() {

        override fun createView(
            context: Context,
            listView: RecyclerListView?,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): FontCell = FontCell(context, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter?,
            listView: UniversalRecyclerView?,
        ) {
            val data = item.object2 as Data
            (view as FontCell).set(item.id, data, item.checked, divider)
            view.tag = item.`object`
            if (data.pending && data.sample == null) {
                (item.`object` as? GoogleFamily)?.let(GoogleFonts::requestSample)
            }
        }

        override fun equals(a: UItem, b: UItem): Boolean = a.id == b.id

        override fun contentsEquals(a: UItem, b: UItem): Boolean =
            a.id == b.id && a.checked == b.checked && (a.object2 as Data).sameAs(b.object2 as Data)

        companion object {
            init {
                setup(Factory())
            }

            @JvmStatic
            fun of(id: Int, data: Data, checked: Boolean = false, tag: Any? = null): UItem =
                UItem.ofFactory(Factory::class.java).apply {
                    this.id = id
                    this.checked = checked
                    `object` = tag
                    object2 = data
                }
        }
    }

    companion object {
        const val TILE = 44
        const val TILE_MARGIN = 12f
        const val TEXT_START = TILE_MARGIN + TILE + TILE_MARGIN
        const val HEIGHT = TILE + TILE_MARGIN * 2
        private const val SAMPLE = "Aa"
        private const val MIN_TILE_RADIUS = 4f

        fun tileRadius(): Float {
            val sectionRadius = getSectionRadiusDp()
            return if (sectionRadius == 0) 0f else maxOf(sectionRadius - TILE_MARGIN, MIN_TILE_RADIUS)
        }
        private const val RADIO_SPACE = 58f
        private const val PENDING_ALPHA = 0.25f
        private const val SAMPLE_FADE = 150L
    }
}
