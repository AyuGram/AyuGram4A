/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/
package com.exteragram.messenger.plugins.debug.console

import android.annotation.SuppressLint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.BuildConfig
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.LaunchActivity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class DebugConsoleButton(activity: LaunchActivity) : FrameLayout(activity), NotificationCenter.NotificationCenterDelegate {
    private val button = FrameLayout(context)
    private val icon = ImageView(context)
    private val dot = View(context)
    private val location = IntArray(2)
    private var topInset = 0
    private var bottomInset = 0

    init {
        icon.setImageResource(R.drawable.formatting_code)
        button.addView(icon, LayoutHelper.createFrame(24, 24, Gravity.CENTER))
        dot.visibility = GONE
        button.addView(dot, LayoutHelper.createFrame(10, 10f, Gravity.TOP or Gravity.RIGHT, 0f, 3f, 3f, 0f))
        button.elevation = dp(4f).toFloat()
        button.contentDescription = getString(R.string.DebugConsoleTitle)
        button.setOnClickListener {
            dot.visibility = GONE
            DebugConsoleController.openSheet()
        }

        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = view.translationX
                    startY = view.translationY
                    dragging = false
                    view.animate().cancel()
                    view.isPressed = true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        view.isPressed = false
                    }
                    if (dragging) {
                        place(startX + dx, startY + dy, false)
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    if (dragging) {
                        place(view.translationX, view.translationY, true)
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performClick()
                    }
                }
            }
            true
        }
        addView(button, LayoutHelper.createFrame(SIZE, SIZE, Gravity.TOP or Gravity.LEFT))
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            requestLayout()
            insets
        }
        applyColors()
    }

    fun showDot() {
        dot.visibility = VISIBLE
    }

    fun applyColors() {
        var remote = false
        if (BuildConfig.DEBUG_VERSION) {
            remote = DebugRemoteSession.isActive
        }
        val iconColor = Theme.getColor(Theme.key_chats_actionIcon)
        button.background = Theme.createSimpleSelectorCircleDrawable(
            dp(SIZE.toFloat()), Theme.getColor(Theme.key_chats_actionBackground), Theme.getColor(Theme.key_chats_actionPressedBackground),
        )
        icon.setImageResource(if (remote) R.drawable.msg_bot else R.drawable.formatting_code)
        icon.colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
        dot.background = Theme.createCircleDrawable(dp(10f), iconColor)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme)
        applyColors()
    }

    override fun onDetachedFromWindow() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme)
        super.onDetachedFromWindow()
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
        if (id == NotificationCenter.didSetNewTheme) {
            applyColors()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        ViewCompat.getRootWindowInsets(this)?.let { insets ->
            getLocationInWindow(location)
            val below = max(0, rootView.height - location[1] - height)
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            bottomInset = max(0, bars.bottom - below)
            topInset = max(0, bars.top - location[1])
        }
        if (savedX < 0f) {
            savedX = (width - dp(SIZE + 12f)).toFloat()
            savedY = height * 0.45f
        }
        place(savedX, savedY, false)
    }

    private fun place(x: Float, y: Float, snap: Boolean) {
        if (width == 0 || height == 0) {
            return
        }
        val size = dp(SIZE.toFloat())
        val margin = dp(12f)
        val maxX = (width - size - margin).toFloat()
        val clampedY = max((topInset + margin).toFloat(), min(y, (height - size - margin - bottomInset).toFloat()))
        var clampedX = max(margin.toFloat(), min(x, maxX))
        if (snap) {
            clampedX = if (clampedX + size / 2f > width / 2f) maxX else margin.toFloat()
            button.animate().translationX(clampedX).translationY(clampedY).setDuration(180).start()
        } else {
            button.translationX = clampedX
            button.translationY = clampedY
        }
        savedX = clampedX
        savedY = clampedY
    }

    private companion object {
        const val SIZE = 48
        var savedX = -1f
        var savedY = -1f
    }
}
