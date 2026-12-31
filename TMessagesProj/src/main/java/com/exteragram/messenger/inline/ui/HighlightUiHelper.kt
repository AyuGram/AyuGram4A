/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.inline.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.ScrollView

import androidx.recyclerview.widget.RecyclerView

import com.exteragram.messenger.inline.InlineHighlights
import com.exteragram.messenger.inline.highlight.Highlight

import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.AndroidUtilities.dpf2
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBarMenuSubItem
import org.telegram.ui.ActionBar.ActionBarPopupWindow
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.ChatMessageCell
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.LinkSpanDrawable
import org.telegram.ui.Components.TypefaceSpan
import org.telegram.ui.Stories.StoriesListPlaceProvider
import org.telegram.ui.Stories.recorder.HintView2

import java.lang.ref.WeakReference
import java.util.WeakHashMap

import kotlin.math.max
import kotlin.math.min

object HighlightUiHelper {

    private const val MAX_MENU_ITEMS = 10
    private const val MENU_ITEM_HEIGHT = 56
    private const val MAX_VISIBLE_ITEMS = 6
    private const val SUMMARY_ITEMS = 2
    private const val HINT_ROOM = 72f
    private const val HINT_DURATION = 3000L
    private const val CHIP_ALPHA = .16f
    private const val PRESSED_ALPHA = .2f
    private const val CHIP_INSET = 1f
    private const val CHIP_GAP = 2f
    private const val CHIP_RADIUS = 6f

    private class Row(val title: String, val source: String, val icon: Int, val value: String)

    private class Chip(val span: HighlightSpan, val rects: List<RectF>)

    private class Anchor(val x: Float, val top: Float, val bottom: Float, val areaTop: Float, val areaBottom: Float) {
        fun fits(below: Boolean): Boolean = if (below) {
            bottom >= areaTop && bottom + dp(HINT_ROOM) <= areaBottom
        } else {
            top <= areaBottom && top - dp(HINT_ROOM) >= areaTop
        }

        fun y(below: Boolean): Float = if (below) bottom + dp(2f) else top - dp(2f)
    }

    private class HintTracker(
        val fragment: ChatActivity,
        val hint: HintView2,
        private var cell: ChatMessageCell,
        private var span: HighlightSpan,
        private val segment: Int,
        private val below: Boolean
    ) {
        private val messageId = cell.messageObject.id
        private val dialogId = cell.messageObject.dialogId
        private val occurrence = sameSource(cell, span).indexOfFirst { it === span }

        fun update() {
            if (!hint.shown()) {
                return
            }
            val anchor = if (resolve()) anchor(fragment, cell, span, segment) else null
            if (anchor != null && anchor.fits(below)) {
                hint.showAt(anchor.x, anchor.y(below), true)
            } else {
                hint.hide()
            }
        }

        private fun resolve(): Boolean {
            if (matches(cell) && resolve(cell)) {
                return true
            }
            val listView = fragment.chatListView ?: return false
            for (i in 0 until listView.childCount) {
                val child = listView.getChildAt(i)
                if (child is ChatMessageCell && child !== cell && matches(child) && resolve(child)) {
                    cell = child
                    return true
                }
            }
            return false
        }

        private fun matches(cell: ChatMessageCell): Boolean {
            val message = cell.messageObject
            return cell.isAttachedToWindow && message != null && message.id == messageId && message.dialogId == dialogId
        }

        private fun resolve(cell: ChatMessageCell): Boolean {
            val spans = sameSource(cell, span)
            if (spans.any { it === span }) {
                return true
            }
            span = spans.getOrNull(occurrence) ?: return false
            return true
        }
    }

    private class SummaryItem(context: Context, top: Boolean, resourcesProvider: Theme.ResourcesProvider?) :
        ActionBarMenuSubItem(context, top, false, resourcesProvider) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val params = subtextView?.layoutParams
            if (params == null) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                return
            }
            params.width = 0
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            params.width = LayoutHelper.MATCH_PARENT
            super.onMeasure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), heightMeasureSpec)
        }
    }

    private class SelectionRects : Path() {
        val rects = ArrayList<RectF>(1)

        override fun addRect(left: Float, top: Float, right: Float, bottom: Float, dir: Direction) {
            rects.add(RectF(left, top, right, bottom))
        }
    }

    private val chips = WeakHashMap<Layout, List<Chip>>()
    private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selection = SelectionRects()

    private var currentHint: WeakReference<HintTracker>? = null

    private fun chipColor(layout: Layout): Int {
        val paint = layout.paint
        val color = if (paint.linkColor != 0) paint.linkColor else paint.color
        return if (Color.alpha(color) == 0) 0 else color
    }

    @JvmStatic
    fun drawChips(canvas: Canvas, layout: Layout?) {
        layout ?: return
        val list = chips.getOrPut(layout) { measure(layout) }
        if (list.isEmpty()) {
            return
        }
        val color = chipColor(layout)
        if (color == 0) {
            return
        }
        chipPaint.color = Theme.multAlpha(color, CHIP_ALPHA)
        for (chip in list) {
            chip.span.pressedColor = Theme.multAlpha(color, PRESSED_ALPHA)
            for (rect in chip.rects) {
                val radius = radius(rect)
                canvas.drawRoundRect(rect, radius, radius, chipPaint)
            }
        }
    }

    @JvmStatic
    fun applyPressedLink(link: LinkSpanDrawable<*>, layout: Layout?, span: HighlightSpan) {
        val color = if (span.pressedColor != 0) span.pressedColor else layout?.let(::chipColor)?.takeIf { it != 0 }?.let { Theme.multAlpha(it, PRESSED_ALPHA) } ?: 0
        if (color != 0) {
            link.setColor(color)
        }
        layout ?: return
        val chip = chips.getOrPut(layout) { measure(layout) }.firstOrNull { it.span === span } ?: return
        span.pressedSegment = segment(chip.rects, link.touchX, link.touchY)
        link.reset()
        val path = link.obtainNewPath()
        path.setCurrentLayout(null, 0, 0f)
        for (rect in chip.rects) {
            val radius = radius(rect)
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        }
    }

    private fun segment(rects: List<RectF>, x: Float, y: Float): Int {
        var best = 0
        var bestDistance = Float.MAX_VALUE
        rects.forEachIndexed { index, rect ->
            val dx = max(0f, max(rect.left - x, x - rect.right))
            val dy = max(0f, max(rect.top - y, y - rect.bottom))
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                best = index
                bestDistance = distance
            }
        }
        return best
    }

    private fun radius(rect: RectF): Float = min(dpf2(CHIP_RADIUS), rect.height() / 2f)

    private fun measure(layout: Layout): List<Chip> {
        val text = layout.text as? Spanned ?: return emptyList()
        val spans = text.getSpans(0, text.length, HighlightSpan::class.java)
        if (spans.isEmpty()) {
            return emptyList()
        }
        val result = ArrayList<Chip>(spans.size)
        for (span in spans) {
            InlineHighlights.requestRates(span.highlight)
            val rects = segments(layout, text, text.getSpanStart(span), text.getSpanEnd(span))
            if (rects.isNotEmpty()) {
                result.add(Chip(span, rects))
            }
        }
        separate(result)
        return result
    }

    private fun separate(chips: List<Chip>) {
        val rects = chips.flatMap { it.rects }.sortedWith(compareBy<RectF>({ it.top }, { it.left }))
        val gap = dpf2(CHIP_GAP)
        for (i in 1 until rects.size) {
            val previous = rects[i - 1]
            val next = rects[i]
            if (previous.top == next.top && previous.right > next.left - gap) {
                val middle = (previous.right + next.left) / 2f
                previous.right = middle - gap / 2f
                next.left = middle + gap / 2f
            }
        }
    }

    private fun segments(layout: Layout, text: CharSequence, start: Int, end: Int): List<RectF> {
        val rects = ArrayList<RectF>(1)
        if (start < 0 || end <= start) {
            return rects
        }
        var line = layout.getLineForOffset(start)
        while (line < layout.lineCount) {
            val lineStart = layout.getLineStart(line)
            if (lineStart >= end) {
                break
            }
            val from = max(start, lineStart)
            var to = min(end, layout.getLineEnd(line))
            while (to > from && Character.isWhitespace(text[to - 1])) {
                to--
            }
            if (to > from) {
                selection.rects.clear()
                layout.getSelectionPath(from, to, selection)
                if (selection.rects.isNotEmpty()) {
                    var left = Float.MAX_VALUE
                    var right = -Float.MAX_VALUE
                    for (rect in selection.rects) {
                        left = min(left, rect.left)
                        right = max(right, rect.right)
                    }
                    val inset = dpf2(CHIP_INSET)
                    rects.add(
                        RectF(
                            left - padding(text, from - 1), layout.getLineTop(line) + inset,
                            right + padding(text, to), layout.getLineTop(line + 1) - inset
                        )
                    )
                }
            }
            line++
        }
        return rects
    }

    private fun padding(text: CharSequence, neighbor: Int): Float =
        dpf2(if (neighbor < 0 || neighbor >= text.length || Character.isWhitespace(text[neighbor])) 3f else .5f)

    @JvmStatic
    fun showHint(fragment: ChatActivity, cell: ChatMessageCell?, span: HighlightSpan) {
        showHint(fragment, cell, span, true)
    }

    private fun showHint(fragment: ChatActivity, cell: ChatMessageCell?, span: HighlightSpan, wait: Boolean) {
        val message = cell?.messageObject ?: return
        val converted = InlineHighlights.convert(span.highlight)
        if (converted == null) {
            if (InlineHighlights.needsRates(span.highlight)) {
                InlineHighlights.onRatesUpdated = if (wait) pending(fragment, cell, message, span) else null
            }
            return
        }
        val context = fragment.context ?: return
        val contentView = fragment.contentView ?: return
        val listView = fragment.chatListView ?: return
        val segment = span.pressedSegment
        val anchor = anchor(fragment, cell, span, segment) ?: return
        val below = !anchor.fits(false)
        if (!anchor.fits(below)) {
            return
        }
        currentHint?.get()?.hint?.hide()

        val title = title(span.highlight, converted)
        val text = SpannableStringBuilder(title).append('\n').append(span.source)
        text.setSpan(TypefaceSpan(AndroidUtilities.bold(), dp(17f)), 0, title.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(ForegroundColorSpan(0x99ffffff.toInt()), title.length + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        val hint = HintView2(context, if (below) HintView2.DIRECTION_TOP else HintView2.DIRECTION_BOTTOM)
            .setMultilineText(true)
            .setTextAlign(Layout.Alignment.ALIGN_CENTER)
            .setTextSize(13f)
            .setTextTypeface(AndroidUtilities.regular())
            .setDuration(HINT_DURATION)
            .setHideByTouch(true)
            .useScale(true)
            .setInnerPadding(12f, 6f, 12f, 7f)
        hint.setPadding(dp(8f), 0, dp(8f), 0)
        hint.setGlass(fragment.glassHintFactory)
        hint.setText(text)
        val tracker = HintTracker(fragment, hint, cell, span, segment, below)
        val touchListener = object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    hint.hide()
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = Unit

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        }
        hint.setOnHiddenListener {
            if (currentHint?.get() === tracker) {
                currentHint = null
            }
            listView.removeOnItemTouchListener(touchListener)
            contentView.removeView(hint)
        }
        contentView.addView(hint, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 150, Gravity.TOP or Gravity.FILL_HORIZONTAL))
        listView.addOnItemTouchListener(touchListener)
        currentHint = WeakReference(tracker)
        hint.showAt(anchor.x, anchor.y(below), true)
    }

    @JvmStatic
    fun updateHint(fragment: ChatActivity) {
        val tracker = currentHint?.get() ?: return
        if (tracker.fragment === fragment) {
            tracker.update()
        }
    }

    private fun anchor(fragment: ChatActivity, cell: ChatMessageCell, span: HighlightSpan, segment: Int): Anchor? {
        val contentView = fragment.contentView ?: return null
        val listView = fragment.chatListView ?: return null
        val rect = RectF()
        if (!findSpan(cell, span, segment, rect)) {
            return null
        }
        val location = IntArray(2)
        contentView.getLocationInWindow(location)
        val contentX = location[0]
        val contentY = location[1]
        cell.getLocationInWindow(location)
        rect.offset((location[0] - contentX).toFloat(), (location[1] - contentY).toFloat())
        listView.getLocationInWindow(location)
        val listTop = location[1] - contentY
        val clip = intArrayOf(0, listView.height)
        (listView as? StoriesListPlaceProvider.ClippedView)?.updateClip(clip)
        return Anchor(rect.centerX(), rect.top, rect.bottom, (listTop + clip[0]).toFloat(), (listTop + clip[1]).toFloat())
    }

    private fun sameSource(cell: ChatMessageCell, span: HighlightSpan): List<HighlightSpan> {
        val own = sameSource(cell.messageObject, span)
        if (own.any { it === span }) {
            return own
        }
        val captionMessage = cell.currentMessagesGroup?.captionMessage
        if (captionMessage == null || captionMessage === cell.messageObject) {
            return own
        }
        val group = sameSource(captionMessage, span)
        return if (own.isEmpty() || group.any { it === span }) group else own
    }

    private fun sameSource(message: MessageObject?, span: HighlightSpan): List<HighlightSpan> {
        val result = ArrayList<HighlightSpan>()
        for (text in texts(message)) {
            if (text !is Spanned) {
                continue
            }
            val spans = text.getSpans(0, text.length, HighlightSpan::class.java)
            spans.sortBy { text.getSpanStart(it) }
            spans.filterTo(result) { it.source == span.source }
        }
        return result
    }

    private fun pending(fragment: ChatActivity, cell: ChatMessageCell, message: MessageObject, span: HighlightSpan): Runnable {
        val fragmentRef = WeakReference(fragment)
        val cellRef = WeakReference(cell)
        val messageRef = WeakReference(message)
        return Runnable {
            val pendingFragment = fragmentRef.get()
            val pendingCell = cellRef.get()
            if (pendingFragment != null && pendingCell != null && pendingCell.isAttachedToWindow && pendingCell.messageObject === messageRef.get()) {
                showHint(pendingFragment, pendingCell, span, false)
            }
        }
    }

    @JvmStatic
    fun hasMenuItems(message: MessageObject?): Boolean =
        texts(message).any { it is Spanned && it.getSpans(0, it.length, HighlightSpan::class.java).isNotEmpty() }

    @JvmStatic
    fun addMenuItems(
        fragment: ChatActivity,
        layout: ActionBarPopupWindow.ActionBarPopupWindowLayout,
        message: MessageObject?,
        resourcesProvider: Theme.ResourcesProvider?,
        closeMenu: Runnable
    ) {
        val context = fragment.context ?: return
        val rows = rows(message)
        if (rows.isEmpty()) {
            return
        }
        val swipeBack = layout.swipeBack
        if (rows.size == 1 || swipeBack == null) {
            for (row in rows) {
                layout.addView(item(fragment, row, layout.viewsCount == 0, resourcesProvider, closeMenu))
            }
        } else {
            val content = LinearLayout(context)
            content.orientation = LinearLayout.VERTICAL
            val back = ActionBarMenuSubItem(context, true, false, resourcesProvider)
            back.setItemHeight(44)
            back.setTextAndIcon(getString(R.string.Back), R.drawable.msg_arrow_back)
            back.textView.setPadding(if (LocaleController.isRTL) 0 else dp(40f), 0, if (LocaleController.isRTL) dp(40f) else 0, 0)
            back.setOnClickListener { swipeBack.closeForeground() }
            content.addView(back, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            content.addView(ActionBarPopupWindow.GapView(context, resourcesProvider), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8))
            val list = LinearLayout(context)
            list.orientation = LinearLayout.VERTICAL
            for (row in rows) {
                list.addView(item(fragment, row, false, resourcesProvider, closeMenu), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, MENU_ITEM_HEIGHT))
            }
            val scroll = ScrollView(context)
            scroll.isVerticalScrollBarEnabled = false
            scroll.addView(list)
            val height = if (rows.size > MAX_VISIBLE_ITEMS) MAX_VISIBLE_ITEMS * MENU_ITEM_HEIGHT else LayoutHelper.WRAP_CONTENT
            content.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, height))
            val index = layout.addViewToSwipeBack(content)

            val item = SummaryItem(context, layout.viewsCount == 0, resourcesProvider)
            item.minimumWidth = dp(200f)
            item.setTextAndIcon(getString(R.string.InlineHighlightsMenu), R.drawable.msg_calculator)
            item.setSubtext(rows.take(SUMMARY_ITEMS).joinToString(", ") { it.value } + if (rows.size > SUMMARY_ITEMS) "…" else "")
            item.subtextView?.typeface = AndroidUtilities.regular()
            item.setItemHeight(MENU_ITEM_HEIGHT)
            item.setRightIcon(R.drawable.msg_arrowright)
            item.setOnClickListener { swipeBack.openForeground(index) }
            layout.addView(item)
        }
        layout.addView(ActionBarPopupWindow.GapView(context, resourcesProvider), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8))
    }

    private fun item(
        fragment: ChatActivity,
        row: Row,
        top: Boolean,
        resourcesProvider: Theme.ResourcesProvider?,
        closeMenu: Runnable
    ): ActionBarMenuSubItem {
        val item = ActionBarMenuSubItem(fragment.context, top, false, resourcesProvider)
        item.minimumWidth = dp(200f)
        item.setTextAndIcon(row.title, row.icon)
        item.setSubtext(row.source)
        item.subtextView?.typeface = AndroidUtilities.regular()
        item.setItemHeight(MENU_ITEM_HEIGHT)
        item.setOnClickListener {
            closeMenu.run()
            if (AndroidUtilities.addToClipboard(row.value)) {
                BulletinFactory.of(fragment).createCopyBulletin(getString(R.string.InlineHighlightCopied)).show()
            }
        }
        return item
    }

    private fun texts(message: MessageObject?): List<CharSequence?> {
        message ?: return emptyList()
        val texts = arrayListOf<CharSequence?>(message.messageText, message.caption)
        message.richLayout?.textBlocks?.forEach { texts.add(it.layout?.text) }
        return texts
    }

    private fun rows(message: MessageObject?): List<Row> {
        val rows = ArrayList<Row>()
        val seen = HashSet<String>()
        for (text in texts(message)) {
            if (text !is Spanned) {
                continue
            }
            val spans = text.getSpans(0, text.length, HighlightSpan::class.java)
            spans.sortBy { text.getSpanStart(it) }
            for (span in spans) {
                if (rows.size >= MAX_MENU_ITEMS) {
                    return rows
                }
                val converted = InlineHighlights.convert(span.highlight) ?: continue
                if (seen.add(converted)) {
                    rows.add(Row(title(span.highlight, converted), span.source, icon(span.highlight), converted))
                }
            }
        }
        return rows
    }

    private fun title(highlight: Highlight, converted: String): String =
        if (highlight.base is Highlight.Time) converted else "≈ $converted"

    private fun icon(highlight: Highlight): Int = when {
        highlight.base is Highlight.Time -> R.drawable.msg_language
        InlineHighlights.needsRates(highlight) -> R.drawable.menu_feature_paid
        else -> R.drawable.msg_ruler
    }

    private fun findSpan(cell: ChatMessageCell, span: HighlightSpan, segment: Int, out: RectF): Boolean {
        val message = cell.messageObject ?: return false
        val caption = cell.captionLayout
        return findSpan(cell, message.textLayoutBlocks, message.textXOffset, cell.textX.toFloat(), cell.textY.toFloat(), span, segment, out) ||
                caption != null && findSpan(cell, caption.textLayoutBlocks, caption.textXOffset, cell.captionX, cell.captionY, span, segment, out) ||
                findRichSpan(cell, message, span, segment, out)
    }

    private fun chipRect(layout: Layout, span: HighlightSpan, segment: Int): RectF? {
        val rects = chips.getOrPut(layout) { measure(layout) }.firstOrNull { it.span === span }?.rects ?: return null
        return rects.getOrNull(segment) ?: rects.firstOrNull()
    }

    private fun findRichSpan(cell: ChatMessageCell, message: MessageObject, span: HighlightSpan, segment: Int, out: RectF): Boolean {
        val found = message.richLayout?.findLink(span.click) ?: return false
        val layout = found.layout ?: return false
        val rect = chipRect(layout, span, segment) ?: return false
        out.set(rect)
        out.offset(cell.textX + found.x, cell.textY + found.y)
        return true
    }

    private fun findSpan(
        cell: ChatMessageCell,
        blocks: ArrayList<MessageObject.TextLayoutBlock>?,
        rtlOffset: Float,
        textX: Float,
        textY: Float,
        span: HighlightSpan,
        segment: Int,
        out: RectF
    ): Boolean {
        blocks ?: return false
        for (block in blocks) {
            val layout = block.textLayout ?: continue
            val rect = chipRect(layout, span, segment) ?: continue
            val left = textX - (if (block.isRtl) rtlOffset - (if (block.quote) dp(10f) else 0) else 0f)
            val top = textY + block.textYOffset(blocks, cell.transitionParams) + block.padTop
            out.set(rect)
            out.offset(left, top)
            return true
        }
        return false
    }
}
