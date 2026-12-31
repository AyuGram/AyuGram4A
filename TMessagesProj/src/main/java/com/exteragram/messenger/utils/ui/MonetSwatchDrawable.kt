package com.exteragram.messenger.utils.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

class MonetSwatchDrawable(private val dark: Boolean) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        val size = minOf(bounds.width(), bounds.height()) * 0.86f
        rect.set(bounds.exactCenterX() - size / 2f, bounds.exactCenterY() - size / 2f, bounds.exactCenterX() + size / 2f, bounds.exactCenterY() + size / 2f)
        paint.color = MonetUtils.getColor(if (dark) "a1_200" else "a1_600")
        canvas.drawArc(rect, 180f, 180f, true, paint)
        paint.color = MonetUtils.getColor(if (dark) "a2_600" else "a1_100")
        canvas.drawArc(rect, 90f, 90f, true, paint)
        paint.color = MonetUtils.getColor(if (dark) "a3_300" else "a3_200")
        canvas.drawArc(rect, 0f, 90f, true, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
