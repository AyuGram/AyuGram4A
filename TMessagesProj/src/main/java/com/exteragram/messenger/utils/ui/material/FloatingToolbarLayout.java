/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.material;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.utils.ViewOutlineProviderImpl;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.glass.GlassTabView;

import java.util.HashSet;

@SuppressLint("ViewConstructor")
public class FloatingToolbarLayout extends ViewGroup implements Theme.Colorable {

    private static final int CONTAINER_HEIGHT_DP = 64;
    private static final int CONTENT_PADDING_DP = 8;
    private static final int ITEM_SPACE_DP = 4;
    private static final int EXTERNAL_SPACE_DP = 16;
    private static final int FAB_SPACE_DP = 8;
    private static final int SHADOW_INSET_DP = 7;
    private static final float FADE_END_INSET_DP = 2f;
    private static final float STROKE_WIDTH_DP = 0.4f;
    private static final int STROKE_COLOR_LIGHT = 0x17000000;
    private static final int STROKE_COLOR_DARK = 0x17FFFFFF;
    private static final float MONET_CONTAINER_LIGHT_TONE_STEP = -4f;
    private static final float MONET_CONTAINER_DARK_TONE_STEP = 6f;
    private static final double MONET_CONTAINER_MAX_CHROMA = 8.0;

    private static final float TOOLBAR_SHADOW_RADIUS_DP = 3f;
    private static final float TOOLBAR_SHADOW_DY_DP = 1f;
    private static final float FAB_SHADOW_RADIUS_DP = 6f;
    private static final float FAB_SHADOW_DY_DP = 2f;
    private static final int SHADOW_COLOR = 0x30000000;

    public static final int PANEL_HEIGHT_DP = CONTAINER_HEIGHT_DP + SHADOW_INSET_DP * 2;
    public static final int RESERVED_HEIGHT_DP = PANEL_HEIGHT_DP - 8;
    private static final int LIST_PADDING_DP = SHADOW_INSET_DP + CONTENT_PADDING_DP;

    private final Theme.ResourcesProvider resourcesProvider;
    private final ToolbarView toolbarView;
    private final FrameLayout fabView;
    private final ImageView fabButton;
    private final SpringAnimation fabSpring;

    private RecyclerListView listView;
    private boolean fabVisible;
    private float fabProgress;
    private float toolbarLeft;
    private float toolbarWidth;
    private boolean localLayoutPending;
    private int fabIconColor;
    private View revealingChild;
    private float revealAnchor;
    private float revealStartProgress;

    private final ViewTreeObserver.OnPreDrawListener preDrawListener = () -> {
        if (localLayoutPending) {
            layoutLocally();
        }
        return true;
    };

    public FloatingToolbarLayout(@NonNull Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        toolbarView = new ToolbarView(context);
        addView(toolbarView);

        fabView = new FrameLayout(context);
        fabView.setVisibility(GONE);
        addView(fabView);

        fabButton = new ImageView(context);
        fabButton.setScaleType(ImageView.ScaleType.CENTER);
        final int inset = SHADOW_INSET_DP;
        fabView.addView(fabButton, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER, inset, inset, inset, inset));

        fabSpring = Material3Tokens.createSpring(Material3Tokens.FAST_SPATIAL_DAMPING, Material3Tokens.FAST_SPATIAL_STIFFNESS, Material3Tokens.MIN_VISIBLE_CHANGE, this::setFabProgress);
        updateColors();
    }

    public ImageView getFabButton() {
        return fabButton;
    }

    public void setFabIcon(@DrawableRes int icon) {
        fabButton.setImageResource(icon);
    }

    public void setBackgroundFactory(BlurredBackgroundDrawableViewFactory factory) {
        final BlurredBackgroundDrawable toolbarBackground = factory.create(toolbarView, createBackgroundProvider(TOOLBAR_SHADOW_RADIUS_DP, TOOLBAR_SHADOW_DY_DP));
        toolbarBackground.setRadius(dpf2(CONTAINER_HEIGHT_DP / 2f));
        toolbarBackground.setPadding(dp(SHADOW_INSET_DP));
        toolbarView.setBackground(toolbarBackground);

        final BlurredBackgroundDrawable fabBackground = factory.create(fabView, createBackgroundProvider(FAB_SHADOW_RADIUS_DP, FAB_SHADOW_DY_DP));
        fabBackground.setRadius(dpf2(CONTAINER_HEIGHT_DP / 2f));
        fabBackground.setPadding(dp(SHADOW_INSET_DP));
        fabView.setBackground(fabBackground);
    }

    private BlurredBackgroundProvider createBackgroundProvider(float shadowRadiusDp, float shadowDyDp) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final int surface = Theme.getColor(Theme.key_windowBackgroundWhite, r);
                    return BlurredBackgroundProviderImpl.solveSrcColor(surface, getContainerColor(surface, r), LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
                })
                .setStrokeColorTop(STROKE_COLOR_LIGHT, STROKE_COLOR_DARK)
                .setStrokeColorBottom(STROKE_COLOR_LIGHT, STROKE_COLOR_DARK)
                .setStrokeWidth(dpf2(STROKE_WIDTH_DP), dpf2(STROKE_WIDTH_DP))
                .setShadowColor(SHADOW_COLOR, SHADOW_COLOR)
                .setShadowLayer(dpf2(shadowRadiusDp), 0, dpf2(shadowDyDp))
                .build();
    }

    private static int getContainerColor(int surface, Theme.ResourcesProvider resourcesProvider) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.isCurrentThemeMonet(resourcesProvider)) {
            final float step = ColorTones.isLightSurface(surface) ? MONET_CONTAINER_LIGHT_TONE_STEP : MONET_CONTAINER_DARK_TONE_STEP;
            return ColorTones.withTone(surface, ColorTones.getTone(surface) + step, MONET_CONTAINER_MAX_CHROMA);
        }
        return Theme.getColor(Theme.key_glass_targetMainTabs, resourcesProvider);
    }

    public void setListView(RecyclerListView listView) {
        this.listView = listView;
        final int padding = dp(LIST_PADDING_DP);
        listView.setPadding(padding, padding, padding, padding);
        listView.setClipToOutline(true);
        listView.setOutlineProvider(ViewOutlineProviderImpl.boundsWithPaddingRoundRect(dp(SHADOW_INSET_DP), dpf2(CONTAINER_HEIGHT_DP / 2f)));
        listView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                outRect.left = parent.getChildAdapterPosition(view) > 0 ? dp(ITEM_SPACE_DP) : 0;
            }
        });
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                toolbarView.updateFadeState();
            }
        });
        listView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> toolbarView.updateFadeState());
        toolbarView.addView(listView, LayoutHelper.createFrameMatchParent());
    }

    public void setFabVisible(boolean visible, boolean animated) {
        if (fabVisible == visible) {
            return;
        }
        fabVisible = visible;
        final float target = visible ? 1f : 0f;
        if (animated && isLaidOut()) {
            Material3Tokens.animate(fabSpring, fabProgress, target);
        } else {
            fabSpring.cancel();
            setFabProgress(target);
        }
    }

    private void setFabProgress(float progress) {
        fabProgress = progress;
        final float scale = Math.max(0, progress);
        fabView.setVisibility(scale > 0 ? VISIBLE : GONE);
        fabView.setScaleX(scale);
        fabView.setScaleY(scale);
        fabView.setAlpha(Utilities.clamp01(progress));
        fabView.setTranslationX((LocaleController.isRTL ? -1f : 1f) * (1f - progress) * dpf2(CONTAINER_HEIGHT_DP / 2f));
        requestLayout();
    }

    @Override
    public void updateColors() {
        final int color = Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider);
        if (color == fabIconColor) {
            return;
        }
        fabIconColor = color;
        fabButton.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        fabButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                dp(CONTAINER_HEIGHT_DP / 2f), 0,
                ColorUtils.setAlphaComponent(color, Math.round(0xFF * Material3Tokens.PRESSED_STATE_LAYER_OPACITY))));
    }

    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(Theme.key_glass_tabUnselected);
        colors.add(Theme.key_glass_targetMainTabs);
        colors.add(Theme.key_windowBackgroundWhite);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDrawListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
        if (fabSpring.isRunning()) {
            fabSpring.cancel();
            setFabProgress(fabVisible ? 1f : 0f);
        }
        super.onDetachedFromWindow();
    }

    @Override
    public void requestLayout() {
        if (toolbarView != null && isLaidOut() && !isLayoutRequested()) {
            localLayoutPending = true;
            invalidate();
            return;
        }
        super.requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
        trackRevealingItem();
        measureChildren();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        layoutChildren();
        if (Math.abs(getTargetToolbarWidth() - toolbarWidth) >= 1f) {
            localLayoutPending = true;
            invalidate();
        }
        keepRevealingItemInPlace();
        toolbarView.updateFadeState();
    }

    private void layoutLocally() {
        localLayoutPending = false;
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        trackRevealingItem();
        measureChildren();
        layoutChildren();
        if (Math.abs(getTargetToolbarWidth() - toolbarWidth) >= 1f) {
            measureChildren();
            layoutChildren();
        }
        keepRevealingItemInPlace();
        toolbarView.updateFadeState();
    }

    private float getFabSpace() {
        return Math.max(0, fabProgress) * dp(CONTAINER_HEIGHT_DP + FAB_SPACE_DP);
    }

    private float getTargetToolbarWidth() {
        final float available = getMeasuredWidth() - dp(EXTERNAL_SPACE_DP) * 2 - getFabSpace();
        return Math.max(dp(CONTAINER_HEIGHT_DP), Math.min(getContentWidth(), available));
    }

    private float getContentWidth() {
        final RecyclerView.Adapter<?> adapter = listView != null ? listView.getAdapter() : null;
        if (adapter == null) {
            return Float.MAX_VALUE;
        }
        final int count = adapter.getItemCount();
        float width = dp(CONTENT_PADDING_DP) * 2 + dp(ITEM_SPACE_DP) * Math.max(0, count - 1);
        int measured = 0;
        for (int a = 0, N = listView.getChildCount(); a < N; a++) {
            final GlassTabView tab = findTab(listView.getChildAt(a));
            if (tab != null) {
                width += tab.measureAttachTabWidth();
                measured++;
            }
        }
        return width + Math.max(0, count - measured) * dp(FloatingToolbarItem.SIZE_DP);
    }

    @Nullable
    private static GlassTabView findTab(View child) {
        if (child instanceof GlassTabView) {
            return (GlassTabView) child;
        }
        if (child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0 && ((ViewGroup) child).getChildAt(0) instanceof GlassTabView) {
            return (GlassTabView) ((ViewGroup) child).getChildAt(0);
        }
        return null;
    }

    private void measureChildren() {
        final int inset = dp(SHADOW_INSET_DP);
        final int size = dp(CONTAINER_HEIGHT_DP) + inset * 2;
        final float fabSpace = getFabSpace();
        toolbarWidth = getTargetToolbarWidth();
        toolbarLeft = (getMeasuredWidth() - toolbarWidth - fabSpace) / 2f + (LocaleController.isRTL ? fabSpace : 0);
        toolbarView.measure(
                MeasureSpec.makeMeasureSpec(Math.round(toolbarWidth) + inset * 2, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY));
        fabView.measure(
                MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY));
    }

    private void layoutChildren() {
        final int inset = dp(SHADOW_INSET_DP);
        final int left = Math.round(toolbarLeft) - inset;
        toolbarView.layout(left, 0, left + toolbarView.getMeasuredWidth(), toolbarView.getMeasuredHeight());

        final float fabSpace = getFabSpace();
        final float groupLeft = toolbarLeft - (LocaleController.isRTL ? fabSpace : 0);
        final float fabLeft = LocaleController.isRTL ? groupLeft : groupLeft + toolbarWidth + fabSpace - dp(CONTAINER_HEIGHT_DP);
        final int fabViewLeft = Math.round(fabLeft) - inset;
        fabView.layout(fabViewLeft, 0, fabViewLeft + fabView.getMeasuredWidth(), fabView.getMeasuredHeight());
    }

    @Nullable
    private static FloatingToolbarItem getRevealingItem(@Nullable View child) {
        final GlassTabView tab = child != null ? findTab(child) : null;
        final FloatingToolbarItem item = tab != null ? tab.getToolbarItem() : null;
        return item != null && item.isRevealing() ? item : null;
    }

    private void trackRevealingItem() {
        View revealing = null;
        if (listView != null) {
            for (int a = 0, N = listView.getChildCount(); a < N; a++) {
                final View child = listView.getChildAt(a);
                if (getRevealingItem(child) != null) {
                    revealing = child;
                    break;
                }
            }
        }
        if (revealing == revealingChild) {
            return;
        }
        revealingChild = revealing;
        final FloatingToolbarItem item = getRevealingItem(revealing);
        if (item != null) {
            revealAnchor = revealing.getLeft();
            revealStartProgress = Math.min(item.getRevealProgress(), 0.99f);
        }
    }

    private void keepRevealingItemInPlace() {
        final View child = revealingChild;
        final FloatingToolbarItem item = getRevealingItem(child);
        if (item == null || child.getParent() != listView) {
            return;
        }
        final float start = listView.getPaddingLeft();
        final float end = listView.getWidth() - listView.getPaddingRight();
        final float target = Math.max(start, Math.min(revealAnchor, end - item.getExpandedWidth()));
        final float progress = Utilities.clamp01((item.getRevealProgress() - revealStartProgress) / (1f - revealStartProgress));
        final int delta = Math.round(child.getLeft() - lerp(revealAnchor, target, progress));
        if (delta != 0) {
            listView.scrollBy(delta, 0);
        }
    }

    private final class ToolbarView extends FrameLayout {

        private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean lastFadeLeft;
        private boolean lastFadeRight;

        ToolbarView(Context context) {
            super(context);
            final float radius = dpf2(CONTAINER_HEIGHT_DP / 2f);
            fadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            fadePaint.setShader(new RadialGradient(0, 0, radius,
                    new int[]{0, 0, 0xFF000000, 0xFF000000},
                    new float[]{0f, dpf2(FloatingToolbarItem.SIZE_DP / 2f) / radius, (radius - dpf2(FADE_END_INSET_DP)) / radius, 1f},
                    Shader.TileMode.CLAMP));
        }

        private boolean needsFadeLeft() {
            if (listView == null) {
                return false;
            }
            if (listView.canScrollHorizontally(-1)) {
                return true;
            }
            final int paddingLeft = listView.getPaddingLeft();
            for (int a = 0, N = listView.getChildCount(); a < N; a++) {
                final View child = listView.getChildAt(a);
                if (child.getLeft() + child.getTranslationX() < paddingLeft) {
                    return true;
                }
            }
            return false;
        }

        private boolean needsFadeRight() {
            if (listView == null) {
                return false;
            }
            if (listView.canScrollHorizontally(1)) {
                return true;
            }
            final int limit = listView.getWidth() - listView.getPaddingRight();
            for (int a = 0, N = listView.getChildCount(); a < N; a++) {
                final View child = listView.getChildAt(a);
                if (child.getRight() + child.getTranslationX() > limit) {
                    return true;
                }
            }
            return false;
        }

        void updateFadeState() {
            if (needsFadeLeft() != lastFadeLeft || needsFadeRight() != lastFadeRight) {
                invalidate();
            }
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
            if (child != listView) {
                return super.drawChild(canvas, child, drawingTime);
            }
            final boolean fadeLeft = needsFadeLeft();
            final boolean fadeRight = needsFadeRight();
            lastFadeLeft = fadeLeft;
            lastFadeRight = fadeRight;
            if (!fadeLeft && !fadeRight) {
                return super.drawChild(canvas, child, drawingTime);
            }
            final float inset = dp(SHADOW_INSET_DP);
            final float radius = dpf2(CONTAINER_HEIGHT_DP / 2f);
            final float capStart = inset + radius;
            final float capEnd = Math.max(capStart, getWidth() - inset - radius);
            final float clipStart = fadeLeft ? Math.round(capStart) : 0;
            final float clipEnd = fadeRight ? Math.max(clipStart, Math.round(capEnd)) : getWidth();

            canvas.save();
            canvas.clipRect(clipStart, 0, clipEnd, getHeight());
            final boolean result = super.drawChild(canvas, child, drawingTime);
            canvas.restore();

            if (fadeLeft) {
                drawFadedCap(canvas, child, drawingTime, 0, clipStart, capStart);
            }
            if (fadeRight) {
                drawFadedCap(canvas, child, drawingTime, clipEnd, getWidth(), capEnd);
            }
            return result;
        }

        private void drawFadedCap(Canvas canvas, View child, long drawingTime, float left, float right, float centerX) {
            if (right <= left) {
                return;
            }
            final float centerY = getHeight() / 2f;
            canvas.saveLayer(left, 0, right, getHeight(), null);
            super.drawChild(canvas, child, drawingTime);
            canvas.translate(centerX, centerY);
            canvas.drawRect(left - centerX, -centerY, right - centerX, centerY, fadePaint);
            canvas.restore();
        }
    }
}
