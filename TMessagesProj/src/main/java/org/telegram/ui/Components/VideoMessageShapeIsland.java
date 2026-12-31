package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.LinearLayout;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.roundvideo.RoundVideoShapes;

public class VideoMessageShapeIsland extends LinearLayout {

    public interface Listener {
        void onShapeSelected(int shape);
    }

    public static final int CLOSED_DP = 44, OPEN_DP = 160;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final AnimatedFloat openProgress = new AnimatedFloat(this, 280, CubicBezierInterpolator.EASE_OUT_QUINT);
    private BlurredBackgroundDrawable glass;
    private Listener listener;
    private int selected, closedWidth;
    private boolean shapesEnabled, open;
    private int idle = 0xFF404040, accent = 0xFF2C9BF0;
    private final Runnable closeRunnable = () -> setOpen(false);

    public VideoMessageShapeIsland(Context context) {
        super(context);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(AndroidUtilities.dpf2(1.6f));
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setGlass(BlurredBackgroundDrawable glass) {
        this.glass = glass;
        invalidate();
    }

    public void setColors(int idle, int accent) {
        this.idle = idle;
        this.accent = accent;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setShapesEnabled(boolean enabled) {
        shapesEnabled = enabled;
        setOpen(false);
        openProgress.force(false);
        requestLayout();
    }

    public void setSelected(int shape) {
        selected = shape;
        invalidate();
    }

    public int getSelectedShape() {
        return selected;
    }

    public boolean isOpen() {
        return open;
    }

    public void setOpen(boolean open) {
        if (this.open == open || open && !shapesEnabled) return;
        this.open = open;
        removeCallbacks(closeRunnable);
        if (open) postDelayed(closeRunnable, 4000);
        setImportantForAccessibility(open ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        setOpen(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (!shapesEnabled) return;
        final int padding = getPaddingLeft() + getPaddingRight();
        closedWidth = getMeasuredWidth() - padding + dp(CLOSED_DP);
        setMeasuredDimension(resolveSize(Math.max(closedWidth, dp(OPEN_DP)) + padding, widthMeasureSpec), getMeasuredHeight());
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        final float progress = openProgress.set(open);
        final int left = getPaddingLeft(), top = getPaddingTop();
        final int h = dp(CLOSED_DP);
        final float width = shapesEnabled ? AndroidUtilities.lerp((float) closedWidth, dp(OPEN_DP), progress)
                : getWidth() - left - getPaddingRight();
        if (glass != null) {
            glass.setRadius(h / 2f);
            glass.setBounds(left, top, left + Math.round(width), top + h);
            glass.draw(canvas);
        }
        if (progress == 0f) {
            super.dispatchDraw(canvas);
        } else if (progress < 0.5f) {
            canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * (1f - 2f * progress)));
            super.dispatchDraw(canvas);
            canvas.restore();
        }
        if (!shapesEnabled) return;
        final float cy = top + h / 2f;
        final float glyphR = AndroidUtilities.dpf2(8.7f);
        final float slot = (float) dp(OPEN_DP) / RoundVideoShapes.COUNT;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < RoundVideoShapes.COUNT; i++) {
                final boolean isSel = i == selected;
                if ((pass == 1) != isSel) continue;
                final float alpha = isSel ? 1f : Math.max(0f, 2f * progress - 1f);
                if (alpha <= 0) continue;
                final float x = left + AndroidUtilities.lerp(closedWidth - h / 2f, (i + 0.5f) * slot, progress);
                RoundVideoShapes.outline(path, RoundVideoShapes.profile(i), x, cy, i == RoundVideoShapes.HEXAGON ? glyphR * 0.9f : glyphR);
                if (isSel && progress > 0) {
                    fill.setColor(accent);
                    fill.setAlpha(Math.round(255 * progress));
                    canvas.drawPath(path, fill);
                }
                stroke.setColor(isSel ? ColorUtils.blendARGB(idle, accent, progress) : idle);
                stroke.setAlpha(Math.round(255 * alpha));
                canvas.drawPath(path, stroke);
            }
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return open || openProgress.getValue() > 0.5f || super.onInterceptTouchEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!shapesEnabled) return false;
        final float x = event.getX() - getPaddingLeft();
        final boolean inside = x >= (open ? 0 : closedWidth - dp(CLOSED_DP)) && x < (open ? dp(OPEN_DP) : closedWidth)
                && event.getY() >= 0 && event.getY() < getHeight();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!inside) return false;
                removeCallbacks(closeRunnable);
                break;
            case MotionEvent.ACTION_UP:
                if (!inside) {
                    setOpen(false);
                } else if (!open) {
                    setOpen(true);
                } else {
                    final int i = Utilities.clamp((int) (x * RoundVideoShapes.COUNT / dp(OPEN_DP)), RoundVideoShapes.COUNT - 1, 0);
                    if (i != selected) {
                        selected = i;
                        if (listener != null) listener.onShapeSelected(i);
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    }
                    setOpen(false);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                setOpen(false);
                break;
        }
        return true;
    }
}
