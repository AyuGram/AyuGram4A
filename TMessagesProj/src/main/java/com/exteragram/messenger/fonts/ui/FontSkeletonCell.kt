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
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.FlickerLoadingView
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import kotlin.math.min

@SuppressLint("ViewConstructor")
class FontSkeletonCell(context: Context, resourcesProvider: Theme.ResourcesProvider?) : FlickerLoadingView(context, resourcesProvider) {

    private val rect = RectF()
    private var needDivider = false
    private var variant = 0

    init {
        setIsSingleCell(true)
    }

    fun set(variant: Int, divider: Boolean) {
        this.variant = variant
        needDivider = divider
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(FontCell.HEIGHT))
    }

    override fun onDraw(canvas: Canvas) {
        updateColors()
        updateGradient()
        val paint = getPaint()
        val textEnd = measuredWidth - dp(FontCell.TILE_MARGIN)
        val tileTop = (FontCell.HEIGHT - FontCell.TILE) / 2f
        drawRect(canvas, FontCell.TILE_MARGIN, tileTop, dp(FontCell.TILE_MARGIN + FontCell.TILE).toFloat(), tileTop + FontCell.TILE, FontCell.tileRadius(), paint)
        drawRect(canvas, FontCell.TEXT_START, TITLE_TOP, min(dp(FontCell.TEXT_START + TITLE_WIDTHS[variant % TITLE_WIDTHS.size]), textEnd).toFloat(), TITLE_TOP + BAR, BAR / 2f, paint)
        drawRect(canvas, FontCell.TEXT_START, SUBTITLE_TOP, min(dp(FontCell.TEXT_START + SUBTITLE_WIDTH), textEnd).toFloat(), SUBTITLE_TOP + BAR, BAR / 2f, paint)

        if (needDivider) {
            val inset = dp(FontCell.TEXT_START).toFloat()
            val y = measuredHeight - 1f
            if (LocaleController.isRTL) {
                canvas.drawLine(0f, y, measuredWidth - inset, y, Theme.dividerPaint)
            } else {
                canvas.drawLine(inset, y, measuredWidth.toFloat(), y, Theme.dividerPaint)
            }
        }
        invalidate()
    }

    private fun drawRect(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, radius: Float, paint: Paint) {
        rect.set(dp(left).toFloat(), dp(top).toFloat(), right, dp(bottom).toFloat())
        if (LocaleController.isRTL) {
            rect.set(measuredWidth - rect.right, rect.top, measuredWidth - rect.left, rect.bottom)
        }
        canvas.drawRoundRect(rect, dp(radius).toFloat(), dp(radius).toFloat(), paint)
    }

    class Factory : UItem.UItemFactory<FontSkeletonCell>() {

        override fun createView(
            context: Context,
            listView: RecyclerListView?,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): FontSkeletonCell = FontSkeletonCell(context, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter?,
            listView: UniversalRecyclerView?,
        ) {
            (view as FontSkeletonCell).set(item.intValue, divider)
        }

        override fun equals(a: UItem, b: UItem): Boolean = a.id == b.id

        override fun contentsEquals(a: UItem, b: UItem): Boolean = a.intValue == b.intValue

        override fun isClickable(): Boolean = false

        companion object {
            init {
                setup(Factory())
            }

            fun of(id: Int, variant: Int): UItem = UItem.ofFactory(Factory::class.java).apply {
                this.id = id
                intValue = variant
            }
        }
    }

    private companion object {
        const val BAR = 8f
        const val TITLE_TOP = 19f
        const val SUBTITLE_TOP = 42f
        const val SUBTITLE_WIDTH = 72f
        val TITLE_WIDTHS = floatArrayOf(120f, 88f, 152f, 104f)
    }
}
