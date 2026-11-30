package org.telegram.ui.Components;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/** A blur-free translucent surface with a restrained specular edge and top sheen. */
public final class GlassSurfaceDrawable extends Drawable {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path shape = new Path();
    private final float[] cornerRadii;
    private int fillColor;
    private final int edgeColor;
    private int alpha = 255;
    private ColorFilter colorFilter;

    public GlassSurfaceDrawable(int fillColor, int edgeColor, float radius) {
        this(fillColor, edgeColor, new float[] {radius, radius, radius, radius, radius, radius, radius, radius});
    }

    public GlassSurfaceDrawable(int fillColor, int edgeColor, float[] cornerRadii) {
        this.fillColor = fillColor;
        this.edgeColor = edgeColor;
        this.cornerRadii = cornerRadii.clone();
        fillPaint.setColor(fillColor);
        edgePaint.setStyle(Paint.Style.STROKE);
        edgePaint.setStrokeWidth(1f);
    }

    @Override
    protected void onBoundsChange(@NonNull android.graphics.Rect bounds) {
        rect.set(bounds.left + 0.5f, bounds.top + 0.5f, bounds.right - 0.5f, bounds.bottom - 0.5f);
        shape.reset();
        shape.addRoundRect(rect, cornerRadii, Path.Direction.CW);
        float top = rect.top;
        float bottom = Math.max(top + 1f, rect.bottom);
        sheenPaint.setShader(new LinearGradient(0, top, 0, bottom,
                new int[] {
                        ColorUtils.setAlphaComponent(Color.WHITE, 0x22),
                        ColorUtils.setAlphaComponent(Color.WHITE, 0x07),
                        Color.TRANSPARENT,
                        ColorUtils.setAlphaComponent(Color.BLACK, 0x08)
                }, new float[] {0f, 0.12f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        edgePaint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                new int[] {
                        ColorUtils.setAlphaComponent(Color.WHITE, Math.min(0x50, Color.alpha(edgeColor))),
                        ColorUtils.setAlphaComponent(edgeColor, Math.min(0x48, Color.alpha(edgeColor))),
                        ColorUtils.setAlphaComponent(Color.WHITE, Math.min(0x25, Color.alpha(edgeColor)))
                }, null, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(shape);
        fillPaint.setAlpha(alpha);
        fillPaint.setColorFilter(colorFilter);
        sheenPaint.setAlpha(alpha);
        sheenPaint.setColorFilter(colorFilter);
        edgePaint.setAlpha(alpha);
        edgePaint.setColorFilter(colorFilter);
        canvas.drawPath(shape, fillPaint);
        canvas.drawRect(rect, sheenPaint);
        canvas.restoreToCount(save);
        canvas.drawPath(shape, edgePaint);
    }

    public void setFillColor(int color) {
        fillColor = color;
        fillPaint.setColor(color);
        invalidateSelf();
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        this.colorFilter = colorFilter;
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
