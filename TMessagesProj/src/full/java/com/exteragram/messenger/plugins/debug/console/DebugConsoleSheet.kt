/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/
package com.exteragram.messenger.plugins.debug.console

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.LocaleList
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.exteragram.messenger.pluginsDebugConsole
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BuildConfig
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.messenger.utils.ViewOutlineProviderImpl
import org.telegram.ui.ActionBar.AdjustPanLayoutHelper
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.ItemOptions
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.ScaleStateListAnimator
import org.telegram.ui.LaunchActivity
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@SuppressLint("ViewConstructor")
class DebugConsoleSheet(activity: LaunchActivity) : BottomSheet(activity, true, null) {
    private val monospace = AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MONO)
    private val subtitleView = TextView(context)
    private val root: LinearLayout
    private val header = FrameLayout(context)
    private val slot: FrameLayout
    private val card = FrameLayout(context)
    private val extensionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val extensionRect = RectF()
    private val listView = RecyclerListView(context)
    private val layoutManager = LinearLayoutManager(context)
    private val adapter = Adapter()
    private val emptyView = LinearLayout(context)
    private val anchor = View(context)
    private val input = EditTextBoldCursor(context)
    private val location = IntArray(2)
    private var historyIndex = -1
    private var measuredKeyboard = 0
    private var cardHeight = 0
    private var extra = 0
    private var extraAnimator: ValueAnimator? = null
    private var swipeAllowed = true
    private var defaultOutline: ViewOutlineProvider? = null
    private val topClip = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val radius = dp(SHEET_RADIUS)
            outline.setRoundRect(0, backgroundPaddingTop - extra, view.width, view.height + radius, radius.toFloat())
        }
    }

    init {
        fixNavigationBar()
        smoothKeyboardAnimationEnabled = true
        smoothKeyboardByBottom = true

        val textColor = getThemedColor(Theme.key_dialogTextBlack)
        val grayColor = getThemedColor(Theme.key_dialogTextGray3)
        val fill = Theme.multAlpha(textColor, 0.07f)
        val pressedFill = Theme.multAlpha(textColor, 0.15f)

        extensionPaint.color = getThemedColor(Theme.key_dialogBackground)
        root = object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                syncKeyboard()
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }

            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                containerView?.clipChildren = false
                containerView?.clipToPadding = false
            }

            override fun dispatchDraw(canvas: Canvas) {
                if (extra > 0) {
                    extensionRect.set(0f, -extra - backgroundPaddingTop.toFloat(), width.toFloat(), dp(48f).toFloat())
                    canvas.drawRoundRect(extensionRect, dp(SHEET_RADIUS).toFloat(), dp(SHEET_RADIUS).toFloat(), extensionPaint)
                }
                super.dispatchDraw(canvas)
            }
        }
        root.orientation = LinearLayout.VERTICAL
        root.clipChildren = false
        root.clipToPadding = false
        container.clipChildren = false
        root.isFocusable = true
        root.isFocusableInTouchMode = true

        val closeButton = headerButton(R.drawable.ic_close_white, getString(R.string.Close), textColor, fill, pressedFill)
        closeButton.setOnClickListener { dismiss() }
        header.addView(closeButton, LayoutHelper.createFrame(40, 40f, Gravity.LEFT or Gravity.CENTER_VERTICAL, 12f, 0f, 0f, 0f))

        val titles = LinearLayout(context)
        titles.orientation = LinearLayout.VERTICAL
        titles.gravity = Gravity.CENTER_HORIZONTAL
        val titleView = TextView(context)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f)
        titleView.typeface = AndroidUtilities.bold()
        titleView.setTextColor(textColor)
        titleView.setSingleLine()
        titleView.gravity = Gravity.CENTER
        titleView.text = getString(R.string.DebugConsoleTitle)
        titles.addView(titleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        subtitleView.typeface = AndroidUtilities.regular()
        subtitleView.setTextColor(grayColor)
        subtitleView.setSingleLine()
        subtitleView.gravity = Gravity.CENTER
        titles.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        header.addView(titles, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.CENTER, 64f, 0f, 64f, 0f))

        val menuButton = headerButton(R.drawable.ic_ab_other, getString(R.string.AccDescrMoreOptions), textColor, fill, pressedFill)
        menuButton.setOnClickListener { showMenu(menuButton) }
        header.addView(menuButton, LayoutHelper.createFrame(40, 40f, Gravity.RIGHT or Gravity.CENTER_VERTICAL, 0f, 0f, 12f, 0f))
        root.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 60, 0f, 6f, 0f, 6f))

        slot = object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = MeasureSpec.getSize(widthMeasureSpec)
                setMeasuredDimension(width, cardHeight)
                card.measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(max(dp(60f), cardHeight + extra), MeasureSpec.EXACTLY),
                )
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                card.layout(0, bottom - top - card.measuredHeight, right - left, bottom - top)
            }
        }
        slot.clipChildren = false
        slot.addView(card)
        card.setBackgroundColor(TERMINAL_BACKGROUND)
        card.outlineProvider = ViewOutlineProviderImpl.boundsWithRoundRect(dp(16f).toFloat())
        card.clipToOutline = true

        layoutManager.stackFromEnd = true
        listView.layoutManager = layoutManager
        listView.adapter = adapter
        listView.setPadding(0, dp(6f), 0, dp(6f))
        listView.clipToPadding = false
        listView.setSelectorDrawableColor(Theme.multAlpha(TERMINAL_TEXT, 0.1f))
        listView.setOnItemClickListener(RecyclerListView.OnItemClickListenerExtended { view, position, x, y ->
            val entry = DebugConsoleController.entries.getOrNull(position) ?: return@OnItemClickListenerExtended
            view.getLocationInWindow(location)
            val left = location[0] + x
            val top = location[1] + y
            card.getLocationInWindow(location)
            anchor.translationX = left - location[0]
            anchor.translationY = top - location[1]
            val options = ItemOptions.makeOptions(container, resourcesProvider, anchor).setDrawScrim(false)
            entry.output?.let { output ->
                options.add(R.drawable.msg_copy, getString(R.string.DebugConsoleCopyOutput)) { copy(output) }
            }
            options.add(R.drawable.msg_copy, getString(R.string.DebugConsoleCopyCommand)) { copy(entry.command) }
            options.add(R.drawable.msg_retry, getString(R.string.DebugConsoleRepeat)) { setInput(entry.command) }
            options.show()
        })
        card.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))

        emptyView.orientation = LinearLayout.VERTICAL
        emptyView.gravity = Gravity.CENTER_HORIZONTAL
        val emptyTitle = TextView(context)
        emptyTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        emptyTitle.setTextColor(TERMINAL_DIM)
        emptyTitle.gravity = Gravity.CENTER
        emptyTitle.text = getString(R.string.DebugConsoleEmpty)
        emptyView.addView(emptyTitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 6f))
        for (example in EXAMPLES) {
            val exampleView = TextView(context)
            exampleView.text = example
            exampleView.typeface = monospace
            exampleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            exampleView.setTextColor(TERMINAL_COMMAND)
            exampleView.gravity = Gravity.CENTER
            exampleView.setPadding(dp(14f), 0, dp(14f), 0)
            exampleView.background = Theme.createSimpleSelectorRoundRectDrawable(dp(16f), 0, Theme.multAlpha(TERMINAL_TEXT, 0.1f))
            exampleView.setOnClickListener { setInput(example) }
            emptyView.addView(exampleView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 32))
        }
        card.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER))
        card.addView(anchor, LayoutHelper.createFrame(1, 1, Gravity.TOP or Gravity.LEFT))
        root.addView(slot, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12f, 0f, 12f, 0f))

        val keys = LinearLayout(context)
        keys.orientation = LinearLayout.HORIZONTAL
        keys.setPadding(dp(8f), 0, dp(8f), 0)
        for (key in KEYS) {
            val keyView = TextView(context)
            keyView.text = key
            keyView.typeface = monospace
            keyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            keyView.setTextColor(grayColor)
            keyView.gravity = Gravity.CENTER
            keyView.minWidth = dp(40f)
            keyView.background = Theme.createSelectorDrawable(pressedFill, Theme.RIPPLE_MASK_ROUNDRECT_6DP)
            keyView.setOnClickListener { onKey(key) }
            keys.addView(keyView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36))
        }
        val keysScroll = HorizontalScrollView(context)
        keysScroll.isHorizontalScrollBarEnabled = false
        keysScroll.addView(keys, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36f))
        root.addView(keysScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 0f, 6f, 0f, 0f))

        input.typeface = monospace
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        input.setTextColor(textColor)
        input.setHintTextColor(getThemedColor(Theme.key_dialogTextHint))
        input.hint = getString(R.string.DebugConsoleHint)
        input.background = null
        input.setCursorColor(getThemedColor(Theme.key_dialogTextBlue))
        input.setCursorSize(dp(19f))
        input.setCursorWidth(1.5f)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        input.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
        input.imeHintLocales = LocaleList(Locale.ENGLISH)
        input.maxLines = 4
        input.gravity = Gravity.CENTER_VERTICAL or Gravity.LEFT
        input.setPadding(dp(18f), dp(13f), dp(4f), dp(13f))
        val send = ImageView(context)
        send.scaleType = ImageView.ScaleType.CENTER
        send.setImageResource(R.drawable.attach_send)
        send.colorFilter = PorterDuffColorFilter(getThemedColor(Theme.key_dialogFloatingIcon), PorterDuff.Mode.SRC_IN)
        send.background = Theme.createSimpleSelectorCircleDrawable(
            dp(36f), getThemedColor(Theme.key_dialogFloatingButton), getThemedColor(Theme.key_dialogFloatingButtonPressed),
        )
        send.contentDescription = getString(R.string.Send)
        send.setOnClickListener { submit() }
        ScaleStateListAnimator.apply(send, .1f, 1.5f)
        val field = FrameLayout(context)
        field.background = Theme.createRoundRectDrawable(dp(24f), fill)
        field.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.LEFT or Gravity.CENTER_VERTICAL, 0f, 0f, 48f, 0f))
        field.addView(send, LayoutHelper.createFrame(36, 36f, Gravity.RIGHT or Gravity.BOTTOM, 0f, 0f, 6f, 6f))
        root.addView(field, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12f, 6f, 12f, 10f))

        setCustomView(root)
        onRemoteChanged()
        updateEmpty()
        scrollToEnd()
    }

    private fun targetCardHeight(): Int {
        val screen = AndroidUtilities.displaySize.y
        val height = if (measuredKeyboard > 0) {
            screen - measuredKeyboard - dp(CHROME_HEIGHT + 24f)
        } else {
            min((screen * 0.6f).toInt(), screen - dp(CHROME_HEIGHT + 90f))
        }
        return max(dp(120f), height)
    }

    private fun syncKeyboard() {
        if (cardHeight == 0 || measuredKeyboard == keyboardHeight) {
            measuredKeyboard = keyboardHeight
            if (extraAnimator == null) {
                val height = targetCardHeight()
                if (height != cardHeight) {
                    cardHeight = height
                    slot.forceLayout()
                }
            }
            return
        }
        val shown = cardHeight + extra
        measuredKeyboard = keyboardHeight
        cardHeight = targetCardHeight()
        slot.forceLayout()
        extraAnimator?.cancel()
        applyExtra(shown - cardHeight)
        val animator = ValueAnimator.ofInt(extra, 0)
        animator.addUpdateListener {
            applyExtra(it.animatedValue as Int)
            slot.requestLayout()
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (extraAnimator === animation) {
                    extraAnimator = null
                    applyExtra(0)
                    slot.requestLayout()
                    scrollToEnd()
                }
            }
        })
        animator.duration = AdjustPanLayoutHelper.keyboardDuration
        animator.interpolator = AdjustPanLayoutHelper.keyboardInterpolator
        extraAnimator = animator
        animator.start()
    }

    private fun applyExtra(value: Int) {
        extra = value
        header.translationY = -value.toFloat()
        containerView?.let {
            if (value < 0) {
                if (it.outlineProvider !== topClip) {
                    defaultOutline = it.outlineProvider
                    it.outlineProvider = topClip
                }
                it.clipToOutline = true
                it.invalidateOutline()
            } else if (it.outlineProvider === topClip) {
                it.clipToOutline = false
                it.outlineProvider = defaultOutline
            }
        }
        root.invalidate()
    }

    override fun dismissInternal() {
        extraAnimator?.cancel()
        super.dismissInternal()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            card.getLocationOnScreen(location)
            swipeAllowed = event.rawY < location[1]
        }
        return super.dispatchTouchEvent(event)
    }

    override fun canDismissWithSwipe(): Boolean = swipeAllowed

    private fun headerButton(icon: Int, description: String, color: Int, fill: Int, pressedFill: Int): ImageView {
        val button = ImageView(context)
        button.scaleType = ImageView.ScaleType.CENTER
        button.setImageResource(icon)
        button.setColorFilter(color)
        button.background = Theme.createSimpleSelectorCircleDrawable(dp(40f), fill, pressedFill)
        button.contentDescription = description
        ScaleStateListAnimator.apply(button, .1f, 1.5f)
        return button
    }

    private fun showMenu(button: View) {
        val options = ItemOptions.makeOptions(container, resourcesProvider, button)
        options.add(R.drawable.msg_copy, getString(R.string.DebugConsoleCopyAll)) {
            copy(DebugConsoleController.entries.joinToString("\n\n") { "> ${it.command}\n${it.output.orEmpty()}" })
        }
        options.add(R.drawable.msg_clear, getString(R.string.DebugConsoleClear)) { DebugConsoleController.clear() }
        if (BuildConfig.DEBUG_VERSION) {
            options.addGap()
            if (DebugRemoteSession.isActive) {
                options.add(R.drawable.msg_cancel, getString(R.string.DebugRemoteStop)) { DebugRemoteSession.stop(true) }
            } else {
                options.add(R.drawable.msg_bot, getString(R.string.DebugRemoteStart)) {
                    DebugRemoteSession.showDialog(context) { error, text -> showBulletin(error, text) }
                }
            }
            options.add(R.drawable.msg_link, getString(R.string.DebugRemoteCopyKey)) {
                AndroidUtilities.addToClipboard(DebugRemoteSession.pairingKey())
                showBulletin(false, getString(R.string.DebugRemoteKeyCopied))
            }
        }
        options.addGap()
        options.add(R.drawable.msg_disable, getString(R.string.DebugConsoleHide)) {
            pluginsDebugConsole = false
            DebugConsoleController.update()
        }
        options.show()
    }

    fun onEntriesChanged(added: Boolean) {
        val atEnd = layoutManager.findLastVisibleItemPosition() >= adapter.itemCount - 2
        adapter.notifyDataSetChanged()
        updateEmpty()
        if (added || atEnd) {
            scrollToEnd()
        }
    }

    fun onRemoteChanged() {
        var subtitle: String? = null
        if (BuildConfig.DEBUG_VERSION && DebugRemoteSession.isActive) {
            subtitle = LocaleController.formatString(R.string.DebugRemoteUntil, DebugRemoteSession.untilText())
        }
        subtitleView.text = subtitle
        subtitleView.visibility = if (subtitle == null) View.GONE else View.VISIBLE
    }

    private fun updateEmpty() {
        emptyView.visibility = if (DebugConsoleController.entries.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun scrollToEnd() {
        if (adapter.itemCount > 0) {
            listView.post { layoutManager.scrollToPositionWithOffset(adapter.itemCount - 1, -100000) }
        }
    }

    private fun setInput(text: String) {
        input.setText(text)
        input.setSelection(input.length())
        input.requestFocus()
        AndroidUtilities.showKeyboard(input)
    }

    private fun submit() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            return
        }
        input.setText("")
        historyIndex = -1
        val entry = DebugConsoleController.add(text, false)
        val run = Runnable {
            DebugConsole.run(text) { DebugConsoleController.finish(entry, it) }
        }
        if (DebugConsole.usesScreen(text)) {
            dismiss()
            AndroidUtilities.runOnUIThread(run, 450)
        } else {
            run.run()
        }
    }

    private fun onKey(key: String) {
        when (key) {
            KEY_UP, KEY_DOWN -> {
                val commands = DebugConsoleController.entries.filter { !it.remote }.map { it.command }.distinct()
                if (commands.isEmpty()) {
                    return
                }
                historyIndex = if (key == KEY_UP) {
                    if (historyIndex < 0) commands.size - 1 else max(0, historyIndex - 1)
                } else {
                    if (historyIndex < 0) return else historyIndex + 1
                }
                if (historyIndex >= commands.size) {
                    historyIndex = -1
                    input.setText("")
                } else {
                    input.setText(commands[historyIndex])
                    input.setSelection(input.length())
                }
            }

            else -> {
                val editable = input.text ?: return
                val start = max(0, input.selectionStart)
                val end = max(0, input.selectionEnd)
                editable.replace(min(start, end), max(start, end), if (key == KEY_TAB) "    " else key)
            }
        }
    }

    private fun copy(text: String) {
        if (AndroidUtilities.addToClipboard(text)) {
            BulletinFactory.of(container, resourcesProvider).createCopyBulletin(getString(R.string.TextCopied)).show()
        }
    }

    private fun showBulletin(error: Boolean, text: String) {
        BulletinFactory.of(container, resourcesProvider).createSimpleBulletin(if (error) R.raw.error else R.raw.contact_check, text).show()
    }

    private inner class EntryCell(context: Context) : LinearLayout(context) {
        private val commandView = TextView(context)
        private val outputView = TextView(context)

        init {
            orientation = VERTICAL
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            commandView.typeface = monospace
            commandView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            commandView.setTextColor(TERMINAL_COMMAND)
            addView(commandView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            outputView.typeface = monospace
            outputView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            outputView.setLineSpacing(dp(1.5f).toFloat(), 1f)
            addView(outputView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 3f, 0f, 0f))
        }

        fun bind(entry: DebugConsoleController.Entry) {
            commandView.text = (if (entry.remote) "bot> " else "> ") + entry.command
            val output = entry.output
            outputView.setTextColor(
                when {
                    output == null -> TERMINAL_DIM
                    entry.code != 0 -> TERMINAL_ERROR
                    else -> TERMINAL_TEXT
                }
            )
            outputView.text = when {
                output == null -> getString(R.string.DebugConsoleRunning)
                output.length > MAX_SHOWN -> output.substring(0, MAX_SHOWN) + "\n… +" + (output.length - MAX_SHOWN)
                else -> output
            }
        }
    }

    private inner class Adapter : RecyclerListView.SelectionAdapter() {
        override fun getItemCount(): Int = DebugConsoleController.entries.size

        override fun isEnabled(holder: RecyclerView.ViewHolder): Boolean = true

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val cell = EntryCell(context)
            cell.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return RecyclerListView.Holder(cell)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            (holder.itemView as EntryCell).bind(DebugConsoleController.entries[position])
        }
    }

    private companion object {
        const val CHROME_HEIGHT = 196f
        const val SHEET_RADIUS = 22f
        const val MAX_SHOWN = 6000
        const val TERMINAL_BACKGROUND = 0xff000000.toInt()
        const val TERMINAL_TEXT = 0xffe6e6e6.toInt()
        const val TERMINAL_DIM = 0xff8a8a8e.toInt()
        const val TERMINAL_COMMAND = 0xff6cb6ff.toInt()
        const val TERMINAL_ERROR = 0xffff7b72.toInt()
        const val KEY_UP = "↑"
        const val KEY_DOWN = "↓"
        const val KEY_TAB = "⇥"
        val KEYS = listOf(KEY_UP, KEY_DOWN, KEY_TAB, ".", "(", ")", "'", "\"", "_", "-", "=", "$", "[", "]", ":", "*")
        val EXAMPLES = listOf("help", "fragment()", "snippet fragments", "find --text ")
    }
}
