package org.telegram.ui.Components.chat.layouts;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.BlurredBackgroundWithFadeDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.source.GlassSourceColor;
import java.util.HashSet;

public class ChatActivityFadeView extends View implements Theme.Colorable {
    private static final PorterDuffXfermode SRC_ATOP = new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP);
    private static final Paint scrimFadeMaskPaint = new Paint();
    private static final Paint scrimFadeDimPaint = new Paint();
    private static final Paint scrimViewDimPaint = new Paint();
    private static float scrimViewDimTop = Float.NaN, scrimViewDimBottom = Float.NaN;

    static {
        scrimFadeMaskPaint.setXfermode(SRC_ATOP);
        scrimFadeDimPaint.setXfermode(SRC_ATOP);
        scrimFadeDimPaint.setColor(Color.BLACK);
        scrimViewDimPaint.setXfermode(SRC_ATOP);
    }

    private final Paint contentFadeMaskPaint = new Paint();

    private BlurredBackgroundWithFadeDrawable fadeDrawableTop;
    private BlurredBackgroundWithFadeDrawable fadeDrawableBottom;
    private int fadeZoneTop, fadeZoneBottom;
    private View topFadeAnchor;
    private int topFadeOffset;
    private final ViewTreeObserver.OnPreDrawListener topFadePositionListener = () -> {
        final int offset = topFadeAnchor != null && topFadeAnchor.getParent() == getParent()
                ? Math.round(topFadeAnchor.getY() - getY()) : 0;
        if (topFadeOffset != offset) {
            topFadeOffset = offset;
            checkBounds();
            invalidate();
        }
        return true;
    };

    public ChatActivityFadeView(Context context) {
        super(context);
        contentFadeMaskPaint.setXfermode(SRC_ATOP);
    }

    public void setTopFadeAnchor(View anchor) {
        topFadeAnchor = anchor;
        topFadePositionListener.onPreDraw();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(topFadePositionListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(topFadePositionListener);
        super.onDetachedFromWindow();
    }


    private GlassSourceColor sourceColor;
    private BlurredBackgroundDrawableViewFactory factory;
    private int colorKey;

    public void setupColorKey(int colorKey) {
        this.colorKey = colorKey;
        if (sourceColor == null) {
            sourceColor = new GlassSourceColor();
            sourceColor.setColor(Theme.getColor(colorKey));
            factory = new BlurredBackgroundDrawableViewFactory(sourceColor);
            setup(factory);
        }
    }


    public void setup(BlurredBackgroundDrawableViewFactory factory) {
        setup(factory, null);
    }

    public void setup(BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colorProvider) {
        fadeDrawableTop = new BlurredBackgroundWithFadeDrawable(factory.create(this).setColorProvider(colorProvider));
        fadeDrawableTop.setFadeHeight(-dp(30), true);

        fadeDrawableBottom = new BlurredBackgroundWithFadeDrawable(factory.create(this).setColorProvider(colorProvider));
        fadeDrawableBottom.setFadeHeight(dp(30), true);
    }

    public void setFadeHeightTop(int height, boolean opacity) {
        fadeDrawableTop.setFadeHeight(-height, opacity);
    }

    public void setFadeHeightTop(int height) {
        fadeDrawableTop.setFadeHeight(-height, true);
    }

    public void setFadeHeightBottom(int height) {
        fadeDrawableBottom.setFadeHeight(height, true);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        checkBounds();
    }

    public void setFadeZoneTop(int height) {
        if (fadeZoneTop != height) {
            fadeZoneTop = height;
            checkBounds();
            invalidate();
        }
    }

    public int getFadeZoneTop() {
        return topFadeOffset + fadeZoneTop;
    }

    public void setFadeZoneBottom(int height) {
        if (fadeZoneBottom != height) {
            fadeZoneBottom = height;
            checkBounds();
            invalidate();
        }
    }

    public void setFadeTopAlpha(int alpha) {
        if (fadeDrawableTop.getAlpha() != alpha) {
            fadeDrawableTop.setAlpha(alpha);
            invalidate();
        }
    }

    public void setTopFadeColor(int color) {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        fadeDrawableTop.setOverrideFadeColor(color, isDark);
        invalidate();
    }

    private void checkBounds() {
        fadeDrawableTop.setBounds(0, topFadeOffset, getMeasuredWidth(), topFadeOffset + fadeZoneTop);
        fadeDrawableBottom.setBounds(0, getMeasuredHeight() - fadeZoneBottom, getMeasuredWidth(), getMeasuredHeight());
        overlayShaderTop = overlayShaderBottom = null;
    }

    // extra tint over the fades, e.g. a subtle shadow when the background is a plain color
    private int overlayColor;
    private final Paint overlayPaint = new Paint();
    private Shader overlayShaderTop, overlayShaderBottom;

    private Theme.ResourcesProvider resourcesProvider;

    public void setResourcesProvider(Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
    }

    public void setOverlayColor(int color) {
        if (overlayColor != color) {
            overlayColor = color;
            overlayShaderTop = overlayShaderBottom = null;
            invalidate();
        }
    }

    private Shader createOverlayShader(boolean top) {
        final int edge = overlayColor;
        final int middle = ColorUtils.setAlphaComponent(overlayColor, Color.alpha(overlayColor) * 2 / 3);
        final int none = ColorUtils.setAlphaComponent(overlayColor, 0);
        if (top) {
            return new LinearGradient(0, 0, 0, fadeZoneTop, new int[]{edge, middle, none}, new float[]{0, 0.82f, 1}, Shader.TileMode.CLAMP);
        }
        final int y = getMeasuredHeight() - fadeZoneBottom;
        return new LinearGradient(0, y, 0, getMeasuredHeight(), new int[]{none, middle, edge}, new float[]{0, 0.18f, 1}, Shader.TileMode.CLAMP);
    }

    private void drawOverlay(Canvas canvas, boolean top, boolean bottom) {
        if (Color.alpha(overlayColor) == 0) {
            return;
        }
        if (top && fadeZoneTop > 0 && fadeDrawableTop.getAlpha() > 0) {
            if (overlayShaderTop == null) {
                overlayShaderTop = createOverlayShader(true);
            }
            overlayPaint.setShader(overlayShaderTop);
            overlayPaint.setAlpha(fadeDrawableTop.getAlpha());
            canvas.drawRect(0, 0, getMeasuredWidth(), fadeZoneTop, overlayPaint);
        }
        if (bottom && fadeZoneBottom > 0) {
            if (overlayShaderBottom == null) {
                overlayShaderBottom = createOverlayShader(false);
            }
            overlayPaint.setShader(overlayShaderBottom);
            overlayPaint.setAlpha(0xFF);
            canvas.drawRect(0, getMeasuredHeight() - fadeZoneBottom, getMeasuredWidth(), getMeasuredHeight(), overlayPaint);
        }
    }

    public void setIgnoreFastWay(boolean ignoreFastWay) {
        fadeDrawableTop.setIgnoreFastWay(ignoreFastWay);
        fadeDrawableBottom.setIgnoreFastWay(ignoreFastWay);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        drawFades(canvas, true, true);
    }

    private void drawFades(Canvas canvas, boolean top, boolean bottom) {
        final boolean overrideTop = top && fadeDrawableTop.isOverrideFadeEnabled();
        if (Theme.isCompactMode(resourcesProvider)) {
            if (overrideTop) {
                fadeDrawableTop.draw(canvas);
                drawCompactFades(canvas, false, bottom);
            } else {
                drawCompactFades(canvas, top, bottom);
            }
        } else {
            if (top) {
                fadeDrawableTop.draw(canvas);
            }
            if (bottom) {
                fadeDrawableBottom.draw(canvas);
            }
        }
        drawOverlay(canvas, top && !overrideTop, bottom);
    }

    // compact mode follows the design: the background fades out from the edges, through the middle color at 56% (theme keys)
    private final Paint compactFadePaint = new Paint();
    private Shader compactShaderTop, compactShaderBottom;
    private int compactShaderMiddle;
    private int compactShaderColor, compactShaderTopHeight, compactShaderBottomHeight, compactShaderHeight;

    private static final float COMPACT_FADE_SHADE_DAY = .04f, COMPACT_FADE_SHADE_NIGHT = .04f, COMPACT_FADE_MIDDLE = .56f;

    private static int shaded(int color, float black) {
        final int a = Color.alpha(color);
        final int opaque = ColorUtils.setAlphaComponent(color, 0xFF);
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(opaque, Color.BLACK, black), a);
    }

    private void drawCompactFades(Canvas canvas, boolean top, boolean bottom) {
        final int color = Theme.getColor(Theme.key_chat_compact_fadeEdge, resourcesProvider);
        final int middle = Theme.getColor(Theme.key_chat_compact_fadeMiddle, resourcesProvider);
        final int h = getMeasuredHeight();
        if (compactShaderTop == null || compactShaderColor != color || compactShaderMiddle != middle || compactShaderTopHeight != fadeZoneTop || compactShaderBottomHeight != fadeZoneBottom || compactShaderHeight != h) {
            compactShaderColor = color;
            compactShaderMiddle = middle;
            compactShaderTopHeight = fadeZoneTop;
            compactShaderBottomHeight = fadeZoneBottom;
            compactShaderHeight = h;
            // a touch of black on the same curve, so the header and the input read a little above the content
            final boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final float shade = dark ? COMPACT_FADE_SHADE_NIGHT : COMPACT_FADE_SHADE_DAY;
            final int[] colors = new int[] {
                shaded(color, shade),
                shaded(middle, shade * COMPACT_FADE_MIDDLE),
                ColorUtils.setAlphaComponent(middle, 0)
            };
            compactShaderTop = new LinearGradient(0, 0, 0, Math.max(1, fadeZoneTop), colors, new float[] { 0, .557f, 1 }, Shader.TileMode.CLAMP);
            compactShaderBottom = new LinearGradient(0, h, 0, h - Math.max(1, fadeZoneBottom), colors, new float[] { 0, .557f, 1 }, Shader.TileMode.CLAMP);
        }
        if (top && fadeZoneTop > 0 && fadeDrawableTop.getAlpha() > 0) {
            compactFadePaint.setShader(compactShaderTop);
            compactFadePaint.setAlpha(fadeDrawableTop.getAlpha());
            canvas.drawRect(0, 0, getMeasuredWidth(), fadeZoneTop, compactFadePaint);
        }
        if (bottom && fadeZoneBottom > 0) {
            compactFadePaint.setShader(compactShaderBottom);
            compactFadePaint.setAlpha(0xFF);
            canvas.drawRect(0, h - fadeZoneBottom, getMeasuredWidth(), h, compactFadePaint);
        }
    }

    public boolean intersectsEdgeFade(float top, float bottom) {
        if (getVisibility() != VISIBLE || bottom <= top) {
            return false;
        }
        final boolean topIntersects = fadeZoneTop > 0 && fadeDrawableTop != null && fadeDrawableTop.getAlpha() > 0
                && Math.max(top, topFadeOffset) < Math.min(bottom, getFadeZoneTop());
        final boolean bottomIntersects = fadeZoneBottom > 0 && fadeDrawableBottom != null && fadeDrawableBottom.getAlpha() > 0
                && Math.max(top, getMeasuredHeight() - fadeZoneBottom) < Math.min(bottom, getMeasuredHeight());
        return topIntersects || bottomIntersects;
    }

    public void drawEdgeFadeOverContent(@NonNull Canvas canvas, float left, float top, float right, float bottom, float alpha) {
        if (getVisibility() != VISIBLE || left >= right || top >= bottom) {
            return;
        }
        final int layerAlpha = Math.round(0xFF * MathUtils.clamp(alpha, 0f, 1f));
        if (layerAlpha <= 0) {
            return;
        }
        contentFadeMaskPaint.setAlpha(layerAlpha);
        if (fadeZoneTop > 0 && fadeDrawableTop != null && fadeDrawableTop.getAlpha() > 0) {
            final float bandTop = Math.max(top, topFadeOffset);
            final float bandBottom = Math.min(bottom, getFadeZoneTop());
            if (bandTop < bandBottom) {
                final int restoreTo = canvas.saveLayer(left, bandTop, right, bandBottom, contentFadeMaskPaint);
                drawFades(canvas, true, false);
                canvas.restoreToCount(restoreTo);
            }
        }
        if (fadeZoneBottom > 0 && fadeDrawableBottom != null && fadeDrawableBottom.getAlpha() > 0) {
            final int h = getMeasuredHeight();
            final float bandTop = Math.max(top, h - fadeZoneBottom);
            final float bandBottom = Math.min(bottom, h);
            if (bandTop < bandBottom) {
                final int restoreTo = canvas.saveLayer(left, bandTop, right, bandBottom, contentFadeMaskPaint);
                drawFades(canvas, false, true);
                canvas.restoreToCount(restoreTo);
            }
        }
    }

    public void drawOverScrim(Canvas canvas, float left, float top, float right, float bottom, float dim, boolean rampDim) {
        top = Math.max(top, topFadeOffset);
        final int fadeBottomBound = getFadeZoneTop();
        final float fadeBottom = Math.min(bottom, fadeBottomBound);
        if (top >= fadeBottom || left >= right) {
            return;
        }
        final int dimAlpha = (int) (0xFF * MathUtils.clamp(dim, 0f, 1f));
        if (rampDim && dimAlpha > 0) {
            if (scrimViewDimTop != top || scrimViewDimBottom != fadeBottomBound) {
                scrimViewDimTop = top;
                scrimViewDimBottom = fadeBottomBound;
                scrimViewDimPaint.setShader(new LinearGradient(0, top, 0, fadeBottomBound, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            }
            scrimViewDimPaint.setAlpha(dimAlpha);
            canvas.drawRect(left, top, right, fadeBottom, scrimViewDimPaint);
        }
        final int restoreTo = canvas.saveLayer(left, top, right, fadeBottom, scrimFadeMaskPaint);
        fadeDrawableTop.draw(canvas);
        if (dimAlpha > 0) {
            scrimFadeDimPaint.setAlpha(dimAlpha);
            canvas.drawRect(left, top, right, fadeBottom, scrimFadeDimPaint);
        }
        canvas.restoreToCount(restoreTo);
    }

    @Override
    public void updateColors() {
        if (sourceColor != null && colorKey != -1) {
            sourceColor.setColor(Theme.getColor(colorKey));
            invalidate();
        }
    }
    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(colorKey);
    }
}

