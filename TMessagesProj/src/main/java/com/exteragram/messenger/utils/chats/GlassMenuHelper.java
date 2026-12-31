/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.ScrimOptions;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.blur3.utils.Blur3Utils;
import org.telegram.utils.glass.source.GlassSourceBitmap;

public class GlassMenuHelper {

    private static final int MENU_RADIUS_DP = 26;
    private static final int COMPACT_PANEL_RADIUS_DP = 20;
    private static final int CLASSIC_MENU_RADIUS_DP = 12;
    private static final int MENU_PADDING_DP = 8;
    private static final int ITEM_PRESS_PILL_RADIUS = 100;
    private static final int ITEM_PRESS_GAP = 4;
    private static final int ITEM_EXTRA_HEIGHT = 4;
    private static final float GAP_ALPHA_LIGHT = 0.06f;
    private static final float GAP_ALPHA_DARK = 0.03f;

    private GlassMenuHelper() {
    }

    public static void captureBlur(int currentAccount, Theme.ResourcesProvider resourcesProvider, GlassSourceBitmap source, BlurredBackgroundDrawableViewFactory factory, View root) {
        if (!BlurredBackgroundProviderImpl.checkBlurEnabled(currentAccount, resourcesProvider)) {
            return;
        }
        ScrimOptions.makeGlobalBlurBitmaps((bitmapBackground, bitmapMenu) -> {
            source.setBitmap(bitmapMenu);
            Blur3Utils.checkBitmapSourceMatrixScale(source, root);
            factory.invalidateAllLinkedViews();
        });
    }

    public static boolean isEnabled(Theme.ResourcesProvider resourcesProvider) {
        return ExteraConfig.getRoundedGlassMessageMenu()
                || (ExteraConfig.getGlassMessageMenu() && BlurredBackgroundProviderImpl.checkBlurEnabled(resourcesProvider));
    }

    public static boolean isEnabled(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        return ExteraConfig.getRoundedGlassMessageMenu()
                || (ExteraConfig.getGlassMessageMenu() && BlurredBackgroundProviderImpl.checkBlurEnabled(currentAccount, resourcesProvider));
    }

    public static int separatorColor(boolean glass, Theme.ResourcesProvider resourcesProvider) {
        if (!glass) {
            return Theme.getColor(Theme.key_actionBarDefaultSubmenuSeparator, resourcesProvider);
        }
        final boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        return Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider), dark ? GAP_ALPHA_DARK : GAP_ALPHA_LIGHT);
    }

    public static BlurredBackgroundDrawable createPanelBackground(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, View view) {
        return createPanelBackground(factory, resourcesProvider, view, ExteraConfig.getRoundedGlassMessageMenu() ? MENU_RADIUS_DP : CLASSIC_MENU_RADIUS_DP);
    }

    public static BlurredBackgroundDrawable createCompactPanelBackground(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, View view) {
        return createPanelBackground(factory, resourcesProvider, view, ExteraConfig.getRoundedGlassMessageMenu() ? COMPACT_PANEL_RADIUS_DP : CLASSIC_MENU_RADIUS_DP);
    }

    public static BlurredBackgroundDrawable createPillPanelBackground(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, View view, int heightDp) {
        return createPanelBackground(factory, resourcesProvider, view, ExteraConfig.getRoundedGlassMessageMenu() ? heightDp / 2 : CLASSIC_MENU_RADIUS_DP);
    }

    private static BlurredBackgroundDrawable createPanelBackground(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, View view, int radiusDp) {
        return factory.create(view, true)
                .setColorProvider(scrimMenuBackground(resourcesProvider))
                .setRadius(dp(radiusDp))
                .setPadding(dp(MENU_PADDING_DP))
                .setHasPadding(true);
    }

    public static BlurredBackgroundDrawable createFill(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, View view) {
        return factory.create(view, true)
                .setColorProvider(scrimMenuBackgroundFill(resourcesProvider));
    }

    public static void applyToPopup(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
        popupLayout.setBackground(createPanelBackground(factory, resourcesProvider, popupLayout));
        popupLayout.setGlassBackgroundFactory(factory);
        if (ExteraConfig.getRoundedGlassMessageMenu()) {
            popupLayout.setClipChildren(false);
            popupLayout.setClipToPadding(false);
            popupLayout.setItemsSelectorOverride(ITEM_PRESS_PILL_RADIUS, ITEM_PRESS_GAP, ITEM_EXTRA_HEIGHT);
            popupLayout.setGapColorOverride(separatorColor(true, resourcesProvider));
            popupLayout.setEdgeRowsInset(0);
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundOnGlass(true);
                popupLayout.getSwipeBack().setForegroundDrawable(null);
                popupLayout.getSwipeBack().setCornerRadius(dp(MENU_RADIUS_DP));
            }
        } else {
            popupLayout.setClipChildren(true);
            popupLayout.setClipToPadding(true);
            popupLayout.setItemsSelectorOverride(-1, -1, 0);
            popupLayout.setGapColorOverride(null);
            popupLayout.setEdgeRowsInset(0);
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundOnGlass(false);
                popupLayout.getSwipeBack().setForegroundDrawable(createFill(factory, resourcesProvider, popupLayout.getSwipeBack()));
                popupLayout.getSwipeBack().setCornerRadius(-1);
            }
        }
    }

    public static void applyToReusedMenu(BlurredBackgroundDrawableViewFactory factory, GlassSourceBitmap source, Theme.ResourcesProvider resourcesProvider, ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout, View root, boolean glass) {
        applyToReusedMenu(factory, resourcesProvider, popupLayout, glass);
        if (popupLayout != null && glass) {
            captureBlur(UserConfig.selectedAccount, resourcesProvider, source, factory, root);
        }
    }

    public static void applyToReusedMenu(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout, boolean glass) {
        if (popupLayout == null) {
            return;
        }
        if (glass) {
            applyToPopup(factory, resourcesProvider, popupLayout);
            applyToGaps(popupLayout, separatorColor(true, resourcesProvider));
        } else {
            popupLayout.setGlassBackgroundFactory(null);
            popupLayout.setBackgroundDrawable(ContextCompat.getDrawable(popupLayout.getContext(), R.drawable.popup_fixed_alert4).mutate());
            popupLayout.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider));
            popupLayout.setClipChildren(true);
            popupLayout.setClipToPadding(true);
            popupLayout.setItemsSelectorOverride(-1, -1, 0);
            popupLayout.setGapColorOverride(null);
            popupLayout.setEdgeRowsInset(0);
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundOnGlass(false);
                popupLayout.getSwipeBack().setForegroundDrawable(null);
                popupLayout.getSwipeBack().setCornerRadius(-1);
            }
            applyToGaps(popupLayout, separatorColor(false, resourcesProvider), true);
        }
    }

    public static void applyToReactions(BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider resourcesProvider, ReactionsContainerLayout reactionsLayout) {
        if (ExteraConfig.getRoundedGlassMessageMenu()) {
            reactionsLayout.setGlassBackground(factory, scrimMenuBackgroundSurface(resourcesProvider), scrimMenuBackgroundFill(resourcesProvider));
        } else {
            reactionsLayout.setGlassBackground(factory, scrimMenuBackgroundFill(resourcesProvider));
        }
    }

    public static void applyToGaps(View view, int color) {
        applyToGaps(view, color, false);
    }

    public static void applyToGaps(View view, int color, boolean dividerVisible) {
        if (view instanceof ActionBarPopupWindow.GapView) {
            ((ActionBarPopupWindow.GapView) view).setColor(color);
            ((ActionBarPopupWindow.GapView) view).setDividerVisible(dividerVisible);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); ++i) {
                applyToGaps(group.getChildAt(i), color, dividerVisible);
            }
        }
    }

    public static void draw(BlurredBackgroundDrawable drawable, Canvas canvas, RectF rect, float radius, int alpha) {
        draw(drawable, canvas, rect, radius, alpha, 0, 0);
    }

    public static void draw(BlurredBackgroundDrawable drawable, Canvas canvas, RectF rect, float radius, int alpha, float offsetX, float offsetY) {
        final boolean shifted = offsetX != 0 || offsetY != 0;
        if (shifted) {
            canvas.save();
            canvas.translate(-offsetX, -offsetY);
        }
        drawable.setRadius(radius);
        drawable.setAlpha(alpha);
        drawable.setBounds(
                Math.round(rect.left + offsetX), Math.round(rect.top + offsetY),
                Math.round(rect.right + offsetX), Math.round(rect.bottom + offsetY));
        drawable.draw(canvas);
        if (shifted) {
            canvas.restore();
        }
    }

    private static BlurredBackgroundProviderBuilder scrimMenuGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    final int color = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r);
                    if (!BlurredBackgroundProviderImpl.checkBlurEnabled(r)) {
                        return ColorUtils.setAlphaComponent(color, 255);
                    }
                    return Theme.multAlpha(color, isDark ? 0.85f : 0.825f);
                })
                .setStrokeColorTop(0, 0)
                .setStrokeColorBottom(0, 0)
                .setStrokeColorFull(0, 0)
                .setStrokeWidth(0, 0);
    }

    private static BlurredBackgroundProviderBuilder scrimMenuGlassWithRim(Theme.ResourcesProvider resourcesProvider) {
        return scrimMenuGlass(resourcesProvider)
                .setStrokeColorTop(0xFFFFFFFF, 0x20FFFFFF)
                .setStrokeColorBottom(0xFFFFFFFF, 0x14FFFFFF)
                .setStrokeColorFull((r, isDark) -> Theme.getDividerColor(r))
                .setStrokeWidth(dpf2(0.55f), dpf2(0.55f));
    }

    public static BlurredBackgroundProvider scrimMenuBackground(Theme.ResourcesProvider resourcesProvider) {
        return (ExteraConfig.getRoundedGlassMessageMenu() ? scrimMenuGlassWithRim(resourcesProvider) : scrimMenuGlass(resourcesProvider))
                .setShadowColor(0x26000000, 0x40000000)
                .setShadowLayer(dpf2(4f), 0, 0)
                .setShadowAlwaysVisible()
                .build();
    }

    public static BlurredBackgroundProvider scrimMenuBackgroundSurface(Theme.ResourcesProvider resourcesProvider) {
        return scrimMenuGlassWithRim(resourcesProvider)
                .setShadowColor(0, 0)
                .build();
    }

    public static BlurredBackgroundProvider scrimMenuBackgroundFill(Theme.ResourcesProvider resourcesProvider) {
        return scrimMenuGlass(resourcesProvider)
                .setShadowColor(0, 0)
                .build();
    }

    public static final class EnterAnimation {

        private static final float OPEN_SETTLE_SECONDS = 0.7f;
        private static final float CLOSE_DURATION_SECONDS = 0.2f;
        private static final float CLOSE_WIDTH_DURATION_SECONDS = 0.17f;
        private static final int CASCADE_OFFSET_DP = 12;
        private static final long CASCADE_START_DELAY_MS = 0L;
        private static final long CASCADE_STEP_MS = 22L;
        private static final long CASCADE_DURATION_MS = 320L;

        private final AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();
        private long startTime;
        private boolean running;
        private boolean opened = true;
        private float closeFromW = 1f;
        private float closeFromH = 1f;
        private float pw = 1f;
        private float ph = 1f;
        @Nullable private Runnable onUpdate;
        @Nullable private ActionBarPopupWindow.ActionBarPopupWindowLayout layout;

        public boolean isRunning() {
            return running;
        }

        public boolean isOpened() {
            return opened;
        }

        public void start(ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout, @Nullable Runnable onUpdate) {
            cancel();
            this.layout = popupLayout;
            this.onUpdate = onUpdate;
            opened = true;
            closeFromW = 1f;
            closeFromH = 1f;
            if (getAnimatorDurationScale(popupLayout.getContext()) <= 0f) {
                pw = 1f;
                ph = 1f;
                running = false;
                if (onUpdate != null) {
                    onUpdate.run();
                }
                return;
            }
            running = true;
            startTime = 0L;
            pw = 0f;
            ph = 0f;
            notificationsLocker.lock();
            startItemsCascade(popupLayout);
            if (onUpdate != null) {
                onUpdate.run();
            }
            popupLayout.invalidate();
        }

        public boolean startClose() {
            if (layout == null || getAnimatorDurationScale(layout.getContext()) <= 0f) {
                cancel();
                return false;
            }
            opened = false;
            closeFromW = running ? Math.max(0f, pw) : 1f;
            closeFromH = running ? Math.max(0f, ph) : 1f;
            startTime = 0L;
            if (!running) {
                running = true;
                notificationsLocker.lock();
            }
            if (onUpdate != null) {
                onUpdate.run();
            }
            layout.invalidate();
            return true;
        }

        public void cancel() {
            if (running) {
                running = false;
                pw = 1f;
                ph = 1f;
                notificationsLocker.unlock();
            }
            opened = true;
            closeFromW = 1f;
            closeFromH = 1f;
            restoreRadius();
            if (layout != null) {
                resetItemsCascade(layout);
            }
            layout = null;
            onUpdate = null;
        }

        public boolean step(Context context) {
            if (!running) {
                return false;
            }
            final float t = animationTime(context);
            if (opened) {
                if (t > OPEN_SETTLE_SECONDS) {
                    pw = 1f;
                    ph = 1f;
                    running = false;
                    notificationsLocker.unlock();
                    restoreRadius();
                } else {
                    pw = (float) springStep(t, 0.78, 0.30);
                    ph = (float) springStep(t - 0.02, 0.80, 0.34);
                }
            } else {
                final float u = Utilities.clamp01(t / CLOSE_DURATION_SECONDS);
                final float uw = Utilities.clamp01(t / CLOSE_WIDTH_DURATION_SECONDS);
                pw = closeFromW * (1f - uw * uw * (3f - 2f * uw));
                ph = closeFromH * (1f - u * u * (3f - 2f * u));
                if (t >= CLOSE_DURATION_SECONDS) {
                    pw = 0f;
                    ph = 0f;
                    running = false;
                    notificationsLocker.unlock();
                }
            }
            if (onUpdate != null) {
                onUpdate.run();
            }
            return running;
        }

        private void restoreRadius() {
            if (layout != null && layout.getBackgroundDrawable() instanceof BlurredBackgroundDrawable) {
                ((BlurredBackgroundDrawable) layout.getBackgroundDrawable()).setRadius(dp(MENU_RADIUS_DP));
            }
        }

        public boolean applyBackgroundBounds(Rect fullBounds, Rect outBounds, boolean rtl, @Nullable BlurredBackgroundDrawable drawable) {
            final int pad = dp(MENU_PADDING_DP);
            final float fullL = fullBounds.left + pad;
            final float fullT = fullBounds.top + pad;
            final float fullR = fullBounds.right - pad;
            final float fullB = fullBounds.bottom - pad;
            final float anchorX = rtl ? fullL : fullR;
            final float curL = AndroidUtilities.lerp(anchorX, fullL, pw);
            final float curR = AndroidUtilities.lerp(anchorX, fullR, pw);
            final float curT = fullT;
            final float curB = AndroidUtilities.lerp(fullT, fullB, ph);
            final float curW = curR - curL;
            final float curH = curB - curT;
            if (curW < 2f || curH < 2f) {
                outBounds.setEmpty();
                return false;
            }
            outBounds.set(Math.round(curL) - pad, Math.round(curT) - pad, Math.round(curR) + pad, Math.round(curB) + pad);
            if (drawable != null) {
                final float radius = Math.round(Math.min(Math.min(curW, curH) / 2f, (float) dp(MENU_RADIUS_DP)));
                drawable.setRadius(radius);
            }
            return true;
        }

        private float progress() {
            return Utilities.clamp01((pw + ph) * 0.5f);
        }

        public int getBackgroundAlpha() {
            final float m = progress();
            final float a = opened ? smooth(0f, 0.65f, m) : smooth(0.10f, 0.95f, m);
            return Math.round(255f * a);
        }

        public float getContentAlpha() {
            final float m = progress();
            return opened ? smooth(0.08f, 0.65f, m) : smooth(0.25f, 0.95f, m);
        }

        public float getContentScale(Rect fullBounds, Rect currentBounds) {
            final int pad2 = dp(MENU_PADDING_DP * 2);
            final float fullW = Math.max(1f, fullBounds.width() - pad2);
            final float curW = Math.max(0f, currentBounds.width() - pad2);
            return Math.max(0.3f, curW / fullW);
        }

        public float getBottomDeltaY(int fullMeasuredHeight) {
            if (fullMeasuredHeight <= 0) {
                return 0f;
            }
            if (!running) {
                return opened ? 0f : -fullMeasuredHeight;
            }
            final float fullH = Math.max(1f, fullMeasuredHeight - dp(MENU_PADDING_DP * 2));
            return (ph - 1f) * fullH;
        }

        public float getBottomViewAlpha() {
            if (!running) {
                return opened ? 1f : 0f;
            }
            return getContentAlpha();
        }

        public float getBottomViewScale() {
            if (!running) {
                return opened ? 1f : 0.3f;
            }
            return Math.max(0.3f, pw);
        }

        public float getReactionsCloseAlpha() {
            if (opened) {
                return 1f;
            }
            if (!running) {
                return 0f;
            }
            return smooth(0.10f, 0.95f, progress());
        }

        private float animationTime(Context context) {
            final long now = AnimationUtils.currentAnimationTimeMillis();
            if (startTime == 0L) {
                startTime = now;
            }
            final float scale = getAnimatorDurationScale(context);
            return scale <= 0f ? 10f : (now - startTime) / 1000f / scale;
        }

        private static float getAnimatorDurationScale(Context context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ValueAnimator.getDurationScale();
            }
            try {
                return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            } catch (Exception e) {
                return 1f;
            }
        }

        private static double springStep(double t, double z, double period) {
            if (t <= 0) {
                return 0;
            }
            final double w0 = 2 * Math.PI / period;
            final double wd = w0 * Math.sqrt(1 - z * z);
            return 1 - Math.exp(-z * w0 * t) * (Math.cos(wd * t) + z / Math.sqrt(1 - z * z) * Math.sin(wd * t));
        }

        private static float smooth(float from, float to, float x) {
            final float u = Utilities.clamp01((x - from) / (to - from));
            return u * u * (3f - 2f * u);
        }

        private static void startItemsCascade(ActionBarPopupWindow.ActionBarPopupWindowLayout content) {
            final float offset = dp(content.shownFromBottom ? CASCADE_OFFSET_DP : -CASCADE_OFFSET_DP);
            final int count = content.getItemsCount();
            int index = 0;
            for (int i = 0; i < count; i++) {
                final View child = content.getItemAt(content.shownFromBottom ? count - 1 - i : i);
                if (child == null || child.getVisibility() != View.VISIBLE || child instanceof ActionBarPopupWindow.GapView) {
                    continue;
                }
                child.animate().cancel();
                child.setAlpha(0f);
                child.setTranslationY(offset);
                child.animate()
                        .alpha(child.isEnabled() ? 1f : 0.5f)
                        .translationY(0)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .setStartDelay(CASCADE_START_DELAY_MS + index * CASCADE_STEP_MS)
                        .setDuration(CASCADE_DURATION_MS)
                        .start();
                index++;
            }
        }

        private static void resetItemsCascade(ActionBarPopupWindow.ActionBarPopupWindowLayout content) {
            for (int i = 0, count = content.getItemsCount(); i < count; i++) {
                final View child = content.getItemAt(i);
                if (child == null || child instanceof ActionBarPopupWindow.GapView) {
                    continue;
                }
                child.animate().cancel();
                child.setTranslationY(0);
                child.setAlpha(child.isEnabled() ? 1f : 0.5f);
            }
        }
    }
}
