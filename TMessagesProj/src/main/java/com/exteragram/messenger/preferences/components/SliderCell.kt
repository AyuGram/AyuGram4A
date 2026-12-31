/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.components

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.exteragram.messenger.utils.ui.SliderHapticsHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedTextView
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.ScaleStateListAnimator
import org.telegram.ui.Components.SeekBarView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import org.telegram.ui.Components.UniversalRecyclerView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class SliderCell @JvmOverloads constructor(
    context: Context,
    val style: Style,
    private val resourcesProvider: Theme.ResourcesProvider? = null,
) : FrameLayout(context), Theme.Colorable {

    enum class Style {
        HEADER,
        ROW,
    }

    fun interface OnValueChanged {
        fun onChanged(value: Float)
    }

    fun interface OnStepChanged {
        fun onChanged(index: Int, value: Float)
    }

    fun interface ValueFormatter {
        fun format(value: Float): CharSequence
    }

    fun interface OnTrackingChanged {
        fun onTrackingChanged(dragging: Boolean)
    }

    class Data private constructor(
        val style: Style,
        val key: String?,
        val title: CharSequence,
        val leftLabel: CharSequence,
        val rightLabel: CharSequence,
        val min: Float,
        val max: Float,
        val values: FloatArray?,
        var value: Float,
        var index: Int,
        var defaultValue: Float?,
        val defaultIndex: Int,
        val defaultTolerance: Float,
        private val formatter: ValueFormatter?,
        val onValueChanged: OnValueChanged?,
        val onStepChanged: OnStepChanged?,
        val onTrackingChanged: OnTrackingChanged?,
    ) {
        val isDiscrete: Boolean
            get() = values != null

        val stepsCount: Int
            get() = values?.lastIndex?.coerceAtLeast(0) ?: 0

        val hasDefault: Boolean
            get() = if (isDiscrete) defaultIndex >= 0 else defaultValue != null

        fun format(v: Float): CharSequence {
            formatter?.let { return it.format(v) }
            val rounded = v.roundToInt()
            val text = when {
                rounded <= min.roundToInt() -> leftLabel
                rounded >= max.roundToInt() -> rightLabel
                else -> rounded.toString()
            }
            return text.toString().uppercase(Locale.getDefault())
        }

        fun sameAs(other: Data): Boolean {
            if (style != other.style || key != other.key) return false
            if (!TextUtils.equals(title, other.title)) return false
            if (!TextUtils.equals(leftLabel, other.leftLabel) || !TextUtils.equals(rightLabel, other.rightLabel)) return false
            val vals = values
            val otherVals = other.values
            if (vals != null || otherVals != null) {
                return vals != null && otherVals != null &&
                    index == other.index && defaultIndex == other.defaultIndex &&
                    vals.contentEquals(otherVals)
            }
            return min == other.min && max == other.max &&
                value == other.value && defaultValue == other.defaultValue
        }

        companion object {
            @JvmStatic
            @JvmOverloads
            fun continuous(
                key: String?,
                title: CharSequence,
                min: Float,
                max: Float,
                value: Float,
                leftLabel: CharSequence,
                rightLabel: CharSequence,
                onChanged: OnValueChanged,
                defaultValue: Float? = null,
                formatValue: ValueFormatter? = null,
                style: Style = Style.HEADER,
                defaultTolerance: Float = DEFAULT_TOLERANCE,
                onTrackingChanged: OnTrackingChanged? = null,
            ): Data = Data(
                style = style,
                key = key,
                title = title,
                leftLabel = leftLabel,
                rightLabel = rightLabel,
                min = min,
                max = max,
                values = null,
                value = value.coerceIn(min, max),
                index = 0,
                defaultValue = defaultValue?.coerceIn(min, max),
                defaultIndex = -1,
                defaultTolerance = defaultTolerance,
                formatter = formatValue,
                onValueChanged = onChanged,
                onStepChanged = null,
                onTrackingChanged = onTrackingChanged,
            )

            @JvmStatic
            @JvmOverloads
            fun discrete(
                key: String?,
                title: CharSequence,
                values: FloatArray,
                index: Int,
                defaultIndex: Int = -1,
                formatValue: ValueFormatter,
                onChanged: OnStepChanged,
                leftLabel: CharSequence = if (values.isNotEmpty()) formatValue.format(values.first()) else "",
                rightLabel: CharSequence = if (values.isNotEmpty()) formatValue.format(values.last()) else "",
                style: Style = Style.ROW,
                onTrackingChanged: OnTrackingChanged? = null,
            ): Data {
                val safeIndex = if (values.isNotEmpty()) index.coerceIn(0, values.lastIndex) else 0
                val initialValue = if (values.isNotEmpty()) values[safeIndex] else 0f
                val safeDefault = if (defaultIndex in values.indices) defaultIndex else -1
                return Data(
                    style = style,
                    key = key,
                    title = title,
                    leftLabel = leftLabel,
                    rightLabel = rightLabel,
                    min = if (values.isNotEmpty()) values.first() else 0f,
                    max = if (values.isNotEmpty()) values.last() else 0f,
                    values = values,
                    value = initialValue,
                    index = safeIndex,
                    defaultValue = null,
                    defaultIndex = safeDefault,
                    defaultTolerance = DEFAULT_TOLERANCE,
                    formatter = formatValue,
                    onValueChanged = null,
                    onStepChanged = onChanged,
                    onTrackingChanged = onTrackingChanged,
                )
            }
        }
    }

    private val titleView = TextView(context)
    private val valueView: AnimatedTextView
    private val minView = TextView(context)
    private val maxView = TextView(context)
    private val haptics = SliderHapticsHelper()
    private val seekBarView: SeekBarView
    private val exclusionRects = listOf(Rect(), Rect())

    private val resetTarget: View
    private val resetClickable: View
    private val resetIcon: ImageView
    private var resetText: TextView? = null
    private var resetContainer: FrameLayout? = null
    private var valueBadgeDrawable: Drawable? = null

    private var boundKey: String? = null
    private var boundData: Data? = null
    private var currentValue = 0f
    private var currentIndex = 0
    private var visualProgress = 0f
    private var displayedValueText: CharSequence? = null
    private var needDivider = false
    private var dragging = false
    private var resetShown = false
    private var resetting = false
    private var resetProgress = 0f
    private var resetVisibilityAnimator: ValueAnimator? = null
    private var progressAnimator: ValueAnimator? = null
    private var lastMeasuredWidth = 0
    private var lastHeaderMaxWidth = -1
    private var fullTitleWidth = 0

    init {
        setWillNotDraw(false)
        val rtl = LocaleController.isRTL
        val start = if (rtl) Gravity.RIGHT else Gravity.LEFT
        val end = if (rtl) Gravity.LEFT else Gravity.RIGHT

        titleView.gravity = start
        titleView.includeFontPadding = false
        titleView.maxLines = 1
        titleView.ellipsize = TextUtils.TruncateAt.END
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        titleView.typeface = if (style == Style.HEADER) AndroidUtilities.bold() else AndroidUtilities.regular()

        valueView = object : AnimatedTextView(context, false, true, true) {
            override fun onDraw(canvas: Canvas) {
                val bg = valueBadgeDrawable
                if (bg != null) {
                    val bgWidth = (paddingLeft + drawable.currentWidth + paddingRight).toInt()
                    if (LocaleController.isRTL) {
                        bg.setBounds(measuredWidth - bgWidth, 0, measuredWidth, measuredHeight)
                    } else {
                        bg.setBounds(0, 0, bgWidth, measuredHeight)
                    }
                    bg.draw(canvas)
                }
                super.onDraw(canvas)
            }
        }
        valueView.setAllowCancel(true)
        valueView.setTypeface(AndroidUtilities.bold())

        resetIcon = ImageView(context).apply {
            setImageResource(R.drawable.msg_reset)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        if (style == Style.HEADER) {
            valueView.setAnimationProperties(.45f, 0, 240, CubicBezierInterpolator.EASE_OUT_QUINT)
            valueView.setGravity(start)
            valueView.setPadding(dp(5.33f), dp(2f), dp(5.33f), dp(2f))
            valueView.setTextSize(dp(12f).toFloat())

            val headerRow = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
            }
            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = start or Gravity.CENTER_VERTICAL
            }
            val titleLp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL)
            if (rtl) {
                titleRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 17, Gravity.CENTER_VERTICAL, 0, 1, 6, 0))
                titleRow.addView(titleView, titleLp)
            } else {
                titleRow.addView(titleView, titleLp)
                titleRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 17, Gravity.CENTER_VERTICAL, 6, 1, 0, 0))
            }
            headerRow.addView(titleRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL))

            val container = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
            }
            val pill = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(if (rtl) 10f else 8f), 0, dp(if (rtl) 8f else 10f), 0)
                contentDescription = LocaleController.getString(R.string.Reset)
                setOnClickListener { resetToDefault() }
                isEnabled = false
                isClickable = false
            }
            ScaleStateListAnimator.apply(pill, 0.08f, 1.5f)

            val label = TextView(context).apply {
                text = LocaleController.getString(R.string.Reset)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                typeface = AndroidUtilities.bold()
                includeFontPadding = false
                maxLines = 1
            }
            if (rtl) {
                pill.addView(label, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
                pill.addView(resetIcon, LayoutHelper.createLinear(14, 14, Gravity.CENTER_VERTICAL, 4, 0, 0, 0))
            } else {
                pill.addView(resetIcon, LayoutHelper.createLinear(14, 14, Gravity.CENTER_VERTICAL))
                pill.addView(label, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 4, 0, 0, 0))
            }
            container.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 26, Gravity.CENTER))
            headerRow.addView(container, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, end or Gravity.CENTER_VERTICAL))
            addView(headerRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 32f, Gravity.TOP or Gravity.FILL_HORIZONTAL, SIDE_PADDING, 11f, SIDE_PADDING, 0f))

            resetContainer = container
            resetText = label
            resetTarget = container
            resetClickable = pill
        } else {
            valueView.setAnimationProperties(.45f, 0, 180, CubicBezierInterpolator.EASE_OUT_QUINT)
            valueView.setTextSize(dp(14f).toFloat())
            valueView.setGravity(end)
            addView(valueView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 22f, Gravity.TOP, SIDE_PADDING, 11f, SIDE_PADDING, 0f))

            val iconPad = dp(8f)
            resetIcon.setPadding(iconPad, iconPad, iconPad, iconPad)
            resetIcon.contentDescription = LocaleController.getString(R.string.Reset)
            resetIcon.setOnClickListener { resetToDefault() }
            resetIcon.isEnabled = false
            resetIcon.isClickable = false

            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = start or Gravity.CENTER_VERTICAL
            }
            val titleLp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL)
            val resetLp = LayoutHelper.createLinear(ROW_RESET_SIZE, ROW_RESET_SIZE, Gravity.CENTER_VERTICAL)
            if (rtl) {
                titleRow.addView(resetIcon, resetLp)
                titleRow.addView(titleView, titleLp)
            } else {
                titleRow.addView(titleView, titleLp)
                titleRow.addView(resetIcon, resetLp)
            }
            addView(
                titleRow,
                LayoutHelper.createFrame(
                    LayoutHelper.MATCH_PARENT, ROW_RESET_SIZE.toFloat(), start or Gravity.TOP,
                    if (rtl) ROW_VALUE_RESERVE else SIDE_PADDING, 5f, if (rtl) SIDE_PADDING else ROW_VALUE_RESERVE, 0f
                )
            )

            resetTarget = resetIcon
            resetClickable = resetIcon
        }
        applyResetProgress(0f)

        seekBarView = object : SeekBarView(context, resourcesProvider) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                haptics.onTouchEvent(event)
                return super.dispatchTouchEvent(event)
            }
        }
        seekBarView.setReportChanges(true)
        seekBarView.setDelegate(object : SeekBarView.SeekBarViewDelegate {
            override fun onSeekBarPressed(pressed: Boolean) {
                if (pressed) {
                    cancelProgressAnimator()
                }
                setDragging(pressed)
                if (!pressed) {
                    updateResetButton(!isAtDefault(), isAttachedToWindow)
                }
            }

            override fun onSeekBarDrag(stop: Boolean, progress: Float) {
                val data = boundData ?: return
                cancelProgressAnimator()
                if (data.isDiscrete) {
                    val values = data.values ?: return
                    val maxIndex = values.lastIndex
                    if (maxIndex <= 0) return
                    val index = (progress * maxIndex).roundToInt().coerceIn(0, maxIndex)
                    if (index != currentIndex) {
                        haptics.onDrag(seekBarView, progress, maxIndex, true, stop)
                        currentIndex = index
                        data.index = index
                        val value = values[index]
                        currentValue = value
                        data.value = value
                        visualProgress = index.toFloat() / maxIndex
                        updateValueText(data.format(value), true)
                        updateEndpointLabelColors()
                        syncResetAfterDrag(stop)
                        data.onStepChanged?.onChanged(index, value)
                        data.onValueChanged?.onChanged(value)
                        if (stop) {
                            setDragging(false)
                        }
                    } else if (stop) {
                        visualProgress = currentIndex.toFloat() / maxIndex
                        setDragging(false)
                        updateResetButton(!isAtDefault(), isAttachedToWindow)
                    }
                } else {
                    val value = clampValue(data.min + (data.max - data.min) * progress, data.min, data.max)
                    haptics.onDrag(seekBarView, progress, CONTINUOUS_HAPTIC_STEPS, true, stop)
                    currentValue = value
                    data.value = value
                    visualProgress = progressFor(data, value)
                    updateValueText(data.format(value), true)
                    updateEndpointLabelColors()
                    syncResetAfterDrag(stop)
                    data.onValueChanged?.onChanged(value)
                    if (stop) {
                        setDragging(false)
                    }
                }
            }

            override fun getStepsCount(): Int = boundData?.stepsCount ?: 0

            override fun needVisuallyDivideSteps(): Boolean = false

            override fun getContentDescription(): CharSequence? {
                val data = boundData ?: return null
                val text = displayedValueText ?: data.format(currentValue)
                return "${data.title}, $text"
            }
        })
        val sliderTop = if (style == Style.HEADER) 68f else 34f
        addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 38f, Gravity.TOP, 6f, sliderTop, 6f, 0f))

        val labelSize = if (style == Style.HEADER) 13f else 12f
        val labelTop = if (style == Style.HEADER) 52f else 68f

        minView.gravity = Gravity.LEFT
        minView.includeFontPadding = false
        minView.maxLines = 1
        minView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, labelSize)
        minView.typeface = AndroidUtilities.regular()
        addView(minView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.LEFT or Gravity.TOP, SIDE_PADDING, labelTop, SIDE_PADDING, 0f))

        maxView.gravity = Gravity.RIGHT
        maxView.includeFontPadding = false
        maxView.maxLines = 1
        maxView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, labelSize)
        maxView.typeface = AndroidUtilities.regular()
        addView(maxView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.RIGHT or Gravity.TOP, SIDE_PADDING, labelTop, SIDE_PADDING, 0f))

        updateColors()
    }

    override fun updateColors() {
        if (style == Style.HEADER) {
            val accentColor = color(Theme.key_windowBackgroundWhiteBlueHeader)
            titleView.setTextColor(accentColor)
            valueView.setTextColor(accentColor)
            valueBadgeDrawable = Theme.createRoundRectDrawable(dp(4f), Theme.multAlpha(accentColor, 0.15f))
            valueView.invalidate()
            resetClickable.background = Theme.createSimpleSelectorRoundRectDrawable(
                dp(13f),
                Theme.multAlpha(accentColor, 0.12f),
                Theme.multAlpha(accentColor, 0.22f)
            )
            resetIcon.colorFilter = PorterDuffColorFilter(accentColor, PorterDuff.Mode.SRC_IN)
            resetText?.setTextColor(accentColor)
            updateEndpointLabelColors()
        } else {
            val valueColor = color(Theme.key_windowBackgroundWhiteValueText)
            titleView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText))
            valueView.setTextColor(valueColor)
            resetIcon.colorFilter = PorterDuffColorFilter(valueColor, PorterDuff.Mode.SRC_IN)
            resetClickable.background = Theme.createSelectorDrawable(color(Theme.key_listSelector), Theme.RIPPLE_MASK_CIRCLE_20DP, dp(16f))
            val grayColor = color(Theme.key_windowBackgroundWhiteGrayText)
            minView.setTextColor(grayColor)
            maxView.setTextColor(grayColor)
        }
        seekBarView.setColors(color(Theme.key_player_progressBackground), color(Theme.key_player_progress))
        seekBarView.invalidate()
    }

    fun bind(data: Data, divider: Boolean) {
        if (data.isDiscrete && (data.values == null || data.values.isEmpty())) return
        val animate = boundKey != null && boundKey == data.key && isAttachedToWindow
        val startProgress = visualProgress
        cancelProgressAnimator()
        setDragging(false)
        boundKey = data.key
        boundData = data
        needDivider = divider

        titleView.text = data.title
        if (style == Style.HEADER) {
            fullTitleWidth = ceil(titleView.paint.measureText(data.title, 0, data.title.length)).toInt()
            lastHeaderMaxWidth = -1
        }
        minView.text = data.leftLabel
        maxView.text = data.rightLabel

        val progress: Float
        val values = data.values
        if (values != null) {
            val maxIndex = values.lastIndex
            currentIndex = data.index.coerceIn(0, maxOf(0, maxIndex))
            data.index = currentIndex
            currentValue = values[currentIndex]
            data.value = currentValue
            progress = if (maxIndex > 0) currentIndex.toFloat() / maxIndex else 0f
        } else {
            currentValue = clampValue(data.value, data.min, data.max)
            data.value = currentValue
            progress = progressFor(data, currentValue)
        }

        updateValueText(data.format(currentValue), animate, force = true)
        if (animate && abs(startProgress - progress) > 0.001f) {
            animateProgress(data, startProgress, progress, notifyContinuous = false)
        } else {
            setVisualProgress(progress)
        }
        updateEndpointLabelColors()
        updateResetButton(!isAtDefault(), animate)
        invalidate()
    }

    fun setDefaultValue(value: Float) {
        val data = boundData ?: return
        if (data.isDiscrete) return
        data.defaultValue = clampValue(value, data.min, data.max)
        updateResetButton(!isAtDefault(), false)
    }

    fun updateStyle() {
        setDragging(false)
        val data = boundData
        if (data != null) {
            setVisualProgress(currentProgress(data))
        }
        seekBarView.requestLayout()
        seekBarView.invalidate()
    }

    private fun isAtDefault(): Boolean {
        val data = boundData ?: return true
        if (!data.hasDefault) return true
        return if (data.isDiscrete) {
            currentIndex == data.defaultIndex
        } else {
            val def = data.defaultValue ?: return true
            abs(currentValue - def) < data.defaultTolerance
        }
    }

    private fun syncResetAfterDrag(stop: Boolean) {
        if (!isAtDefault()) {
            updateResetButton(true, isAttachedToWindow)
        } else if (stop || !dragging) {
            updateResetButton(false, isAttachedToWindow)
        }
    }

    private fun resetToDefault() {
        val data = boundData ?: return
        if (!data.hasDefault || resetting || isAtDefault()) return
        setDragging(false)
        val startProgress = visualProgress
        cancelProgressAnimator()
        AndroidUtilities.vibrateCursor(resetClickable)

        if (data.isDiscrete) {
            val values = data.values ?: return
            val maxIndex = values.lastIndex
            if (maxIndex < 0) return
            val defIndex = data.defaultIndex.coerceIn(0, maxIndex)
            currentIndex = defIndex
            data.index = defIndex
            val value = values[defIndex]
            currentValue = value
            data.value = value
            val targetProgress = if (maxIndex > 0) defIndex.toFloat() / maxIndex else 0f
            updateValueText(data.format(value), true)
            updateEndpointLabelColors()
            resetting = true
            updateResetButton(false, true)
            animateProgress(data, startProgress, targetProgress, notifyContinuous = false)
            data.onStepChanged?.onChanged(defIndex, value)
            data.onValueChanged?.onChanged(value)
            return
        }

        val defValue = clampValue(data.defaultValue ?: return, data.min, data.max)
        val startValue = currentValue
        resetting = true
        updateResetButton(false, true)
        animateProgress(data, startProgress, progressFor(data, defValue), notifyContinuous = true, startValue = startValue, targetValue = defValue)
    }

    private fun animateProgress(
        data: Data,
        startProgress: Float,
        targetProgress: Float,
        notifyContinuous: Boolean,
        startValue: Float = currentValue,
        targetValue: Float = currentValue,
    ) {
        progressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            addUpdateListener { animation ->
                val fraction = animation.animatedValue as Float
                if (notifyContinuous) {
                    val value = clampValue(AndroidUtilities.lerp(startValue, targetValue, fraction), data.min, data.max)
                    currentValue = value
                    data.value = value
                    setVisualProgress(progressFor(data, value))
                    updateValueText(data.format(value), true)
                    updateEndpointLabelColors()
                    data.onValueChanged?.onChanged(value)
                } else {
                    setVisualProgress(AndroidUtilities.lerp(startProgress, targetProgress, fraction))
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (progressAnimator === animation) {
                        progressAnimator = null
                        val wasResetting = resetting
                        resetting = false
                        if (!notifyContinuous) {
                            setVisualProgress(targetProgress)
                        }
                        if (wasResetting) {
                            updateResetButton(!isAtDefault(), isAttachedToWindow)
                        }
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (progressAnimator === animation) {
                        progressAnimator = null
                        resetting = false
                    }
                }
            })
            start()
        }
    }

    private fun setVisualProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        visualProgress = clamped
        seekBarView.setProgress(clamped, false)
    }

    private fun cancelProgressAnimator() {
        progressAnimator?.cancel()
        progressAnimator = null
        resetting = false
    }

    private fun updateValueText(text: CharSequence, animated: Boolean, force: Boolean = false) {
        if (!force && TextUtils.equals(displayedValueText, text)) {
            return
        }
        displayedValueText = text
        valueView.cancelAnimation()
        valueView.setText(text, animated)
        if (style == Style.HEADER) {
            updateHeaderMaxWidth()
        }
    }

    private fun updateEndpointLabelColors() {
        if (style != Style.HEADER) return
        val gray = color(Theme.key_windowBackgroundWhiteGrayText)
        val data = boundData
        if (data == null || data.max <= data.min) {
            minView.setTextColor(gray)
            maxView.setTextColor(gray)
            return
        }
        val accent = color(Theme.key_windowBackgroundWhiteBlueText)
        val progress = currentProgress(data)
        when {
            progress >= 0.75f -> {
                maxView.setTextColor(ColorUtils.blendARGB(gray, accent, (progress - 0.75f) / 0.25f))
                minView.setTextColor(gray)
            }
            progress <= 0.25f -> {
                minView.setTextColor(ColorUtils.blendARGB(gray, accent, (0.25f - progress) / 0.25f))
                maxView.setTextColor(gray)
            }
            else -> {
                minView.setTextColor(gray)
                maxView.setTextColor(gray)
            }
        }
    }

    private fun updateResetButton(shown: Boolean, animated: Boolean) {
        val visible = shown && boundData?.hasDefault == true && !resetting
        if (resetShown == visible && (animated || resetVisibilityAnimator == null)) {
            if (!animated) {
                applyResetProgress(if (visible) 1f else 0f)
            }
            return
        }
        resetShown = visible
        resetClickable.isEnabled = visible
        resetClickable.isClickable = visible
        resetVisibilityAnimator?.cancel()
        resetVisibilityAnimator = null
        val target = if (visible) 1f else 0f
        if (!animated) {
            applyResetProgress(target)
            return
        }
        resetVisibilityAnimator = ValueAnimator.ofFloat(resetProgress, target).apply {
            duration = if (style == Style.HEADER) 200 else 180
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            addUpdateListener { applyResetProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (resetVisibilityAnimator === animation) {
                        resetVisibilityAnimator = null
                    }
                }
            })
            start()
        }
    }

    private fun applyResetProgress(progress: Float) {
        resetProgress = progress
        resetTarget.alpha = progress
        val minScale = if (style == Style.HEADER) 0.75f else 0.6f
        val scale = AndroidUtilities.lerp(minScale, 1f, progress)
        resetTarget.scaleX = scale
        resetTarget.scaleY = scale
        resetTarget.visibility = if (progress > 0f) VISIBLE else INVISIBLE
        if (style == Style.HEADER) {
            updateHeaderMaxWidth()
        }
    }

    private fun updateHeaderMaxWidth() {
        if (lastMeasuredWidth <= 0) return
        val availableWidth = lastMeasuredWidth - dp(SIDE_PADDING * 2f)
        val badgeWidth = ceil(valueView.drawable.animateToWidth).toInt() +
            valueView.paddingLeft + valueView.paddingRight + dp(6f)
        val resetWidth = resetContainer?.measuredWidth ?: 0
        val resetReserve = if (resetWidth > 0) ((resetWidth + dp(8f)) * resetProgress).roundToInt() else 0
        val maxWidth = maxOf(0, availableWidth - badgeWidth - resetReserve)
        val effectiveMaxWidth = if (maxWidth >= fullTitleWidth) Int.MAX_VALUE else maxWidth
        if (effectiveMaxWidth != lastHeaderMaxWidth) {
            lastHeaderMaxWidth = effectiveMaxWidth
            titleView.maxWidth = effectiveMaxWidth
        }
    }

    private fun setDragging(active: Boolean) {
        if (dragging == active) return
        dragging = active
        boundData?.onTrackingChanged?.onTrackingChanged(active)
    }

    override fun onDetachedFromWindow() {
        setDragging(false)
        val finishData = if (resetting) boundData?.takeIf { !it.isDiscrete && it.defaultValue != null } else null
        val snapData = boundData
        cancelProgressAnimator()
        if (finishData != null) {
            val defValue = clampValue(finishData.defaultValue ?: currentValue, finishData.min, finishData.max)
            currentValue = defValue
            finishData.value = defValue
            setVisualProgress(progressFor(finishData, defValue))
            updateValueText(finishData.format(defValue), false)
            updateEndpointLabelColors()
            finishData.onValueChanged?.onChanged(defValue)
        } else if (snapData != null) {
            setVisualProgress(currentProgress(snapData))
        }
        resetVisibilityAnimator?.cancel()
        resetVisibilityAnimator = null
        applyResetProgress(if (resetShown) 1f else 0f)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        lastMeasuredWidth = width
        val heightDp: Float
        if (style == Style.HEADER) {
            val container = resetContainer
            if (container != null && container.measuredWidth == 0) {
                container.measure(
                    MeasureSpec.makeMeasureSpec(maxOf(0, width - dp(SIDE_PADDING * 2f)), MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(dp(32f), MeasureSpec.AT_MOST)
                )
            }
            updateHeaderMaxWidth()
            heightDp = HEIGHT_HEADER
        } else {
            titleView.maxWidth = maxOf(0, width - dp(SIDE_PADDING + ROW_VALUE_RESERVE + ROW_RESET_SIZE))
            heightDp = HEIGHT_ROW
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dp(heightDp), MeasureSpec.EXACTLY)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val edge = dp(80f)
            exclusionRects[0].set(0, 0, edge, measuredHeight)
            exclusionRects[1].set(measuredWidth - edge, 0, measuredWidth, measuredHeight)
            systemGestureExclusionRects = exclusionRects
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (!needDivider) return
        val inset = dp(SIDE_PADDING).toFloat()
        val y = measuredHeight - 1f
        if (LocaleController.isRTL) {
            canvas.drawLine(0f, y, measuredWidth - inset, y, Theme.dividerPaint)
        } else {
            canvas.drawLine(inset, y, measuredWidth.toFloat(), y, Theme.dividerPaint)
        }
    }

    private fun currentProgress(data: Data): Float = if (data.isDiscrete) {
        val maxIndex = data.stepsCount
        if (maxIndex > 0) currentIndex.toFloat() / maxIndex else 0f
    } else {
        progressFor(data, currentValue)
    }

    private fun progressFor(data: Data, value: Float): Float {
        val range = data.max - data.min
        if (range <= 0f) return 0f
        return ((value - data.min) / range).coerceIn(0f, 1f)
    }

    private fun clampValue(value: Float, min: Float, max: Float): Float =
        if (max >= min) value.coerceIn(min, max) else min

    private fun color(key: Int) = Theme.getColor(key, resourcesProvider)

    abstract class BaseFactory(private val style: Style) : UItem.UItemFactory<SliderCell>() {

        override fun createView(
            context: Context,
            listView: RecyclerListView?,
            currentAccount: Int,
            classGuid: Int,
            resourcesProvider: Theme.ResourcesProvider?,
        ): SliderCell = SliderCell(context, style, resourcesProvider)

        override fun bindView(
            view: View,
            item: UItem,
            divider: Boolean,
            adapter: UniversalAdapter?,
            listView: UniversalRecyclerView?,
        ) {
            (view as SliderCell).bind(item.object2 as Data, divider)
        }

        override fun isClickable(): Boolean = false

        override fun equals(a: UItem, b: UItem): Boolean = a.id == b.id

        override fun contentsEquals(a: UItem, b: UItem): Boolean =
            a.id == b.id && (a.object2 as Data).sameAs(b.object2 as Data)
    }

    class HeaderFactory : BaseFactory(Style.HEADER)

    class RowFactory : BaseFactory(Style.ROW)

    companion object {
        private const val HEIGHT_HEADER = 112f
        private const val HEIGHT_ROW = 90f
        private const val SIDE_PADDING = 21f
        private const val ROW_VALUE_RESERVE = 78f
        private const val ROW_RESET_SIZE = 34
        private const val DEFAULT_TOLERANCE = 0.05f
        private const val CONTINUOUS_HAPTIC_STEPS = 100

        init {
            UItem.UItemFactory.setup(HeaderFactory())
            UItem.UItemFactory.setup(RowFactory())
        }

        @JvmStatic
        fun of(id: Int, data: Data): UItem {
            val factoryClass = when (data.style) {
                Style.HEADER -> HeaderFactory::class.java
                Style.ROW -> RowFactory::class.java
            }
            return UItem.ofFactory(factoryClass).apply {
                this.id = id
                this.text = data.title
                object2 = data
            }
        }
    }
}
