/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.predictiveback;

import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.Utilities.clamp01;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.Build;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.WindowInsets;

import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

public final class PredictiveBackSheetScale {

    private static final int MAX_SCALE_X_DISTANCE_DP = 48;
    private static final int CANCEL_DURATION_MS = 100;

    private static final Rect CLIP_RECT = new Rect();

    private PredictiveBackSheetScale() {
    }

    public static void apply(View sheet, int sidePadding, float progress) {
        apply(sheet, sidePadding, progress, sheet != null && sheet.getTop() <= 0);
    }

    public static void apply(View sheet, int sidePadding, float progress, boolean roundTopCorners) {
        if (sheet == null) {
            return;
        }
        final float width = sheet.getWidth();
        final float height = sheet.getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        final float scale = 1f - dpf2(MAX_SCALE_X_DISTANCE_DP) / width * progress;
        sheet.setPivotX(width / 2f);
        sheet.setPivotY(height);
        sheet.setScaleX(scale);
        sheet.setScaleY(scale);
        if (roundTopCorners) {
            final TopCornerOutlineProvider provider;
            if (sheet.getOutlineProvider() instanceof TopCornerOutlineProvider) {
                provider = (TopCornerOutlineProvider) sheet.getOutlineProvider();
            } else {
                provider = new TopCornerOutlineProvider(sheet.getOutlineProvider(), sheet.getClipToOutline());
                sheet.setOutlineProvider(provider);
                sheet.setClipToOutline(true);
            }
            final int side = Math.max(0, sidePadding);
            final ViewParent parent = sheet.getParent();
            final boolean spansWidth = parent instanceof View
                    && sheet.getLeft() + side <= 0
                    && sheet.getRight() - side >= ((View) parent).getWidth();
            final float startRadius = spansWidth ? getDisplayTopCornerRadius(sheet) : 0f;
            provider.sidePadding = side;
            provider.startCornerRadius = startRadius;
            provider.targetCornerRadius = Math.max(startRadius, dpf2(PredictiveBackAnimationHelper.TARGET_CORNER_RADIUS_DP));
            sheet.invalidateOutline();
        } else if (sidePadding > 0) {
            CLIP_RECT.set(sidePadding, (int) -height, (int) width - sidePadding, (int) height * 2);
            sheet.setClipBounds(CLIP_RECT);
        }
    }

    public static Animator createCancelAnimator(View sheet) {
        final ObjectAnimator scaleX = ObjectAnimator.ofFloat(sheet, View.SCALE_X, 1f);
        final ObjectAnimator scaleY = ObjectAnimator.ofFloat(sheet, View.SCALE_Y, 1f);
        if (sheet != null && sheet.getOutlineProvider() instanceof TopCornerOutlineProvider) {
            scaleY.addUpdateListener(a -> sheet.invalidateOutline());
        }
        final AnimatorSet animatorSet = new AnimatorSet();
        animatorSet.playTogether(scaleX, scaleY);
        animatorSet.setInterpolator(new FastOutSlowInInterpolator());
        animatorSet.setDuration(CANCEL_DURATION_MS);
        animatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                reset(sheet);
            }
        });
        return animatorSet;
    }

    public static void reset(View sheet) {
        if (sheet == null) {
            return;
        }
        sheet.setScaleX(1f);
        sheet.setScaleY(1f);
        if (Build.VERSION.SDK_INT >= 28) {
            sheet.resetPivot();
        }
        sheet.setClipBounds(null);
        if (sheet.getOutlineProvider() instanceof TopCornerOutlineProvider) {
            final TopCornerOutlineProvider provider = (TopCornerOutlineProvider) sheet.getOutlineProvider();
            sheet.setOutlineProvider(provider.previousProvider);
            sheet.setClipToOutline(provider.previousClipToOutline);
        }
    }

    private static float getDisplayTopCornerRadius(View view) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return 0f;
        }
        final WindowInsets insets = view.getRootWindowInsets();
        if (insets == null) {
            return 0f;
        }
        final RoundedCorner tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
        final RoundedCorner tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT);
        return Math.max(tl != null ? tl.getRadius() : 0, tr != null ? tr.getRadius() : 0);
    }

    private static final class TopCornerOutlineProvider extends ViewOutlineProvider {

        final ViewOutlineProvider previousProvider;
        final boolean previousClipToOutline;
        int sidePadding;
        float startCornerRadius;
        float targetCornerRadius;

        TopCornerOutlineProvider(ViewOutlineProvider previousProvider, boolean previousClipToOutline) {
            this.previousProvider = previousProvider;
            this.previousClipToOutline = previousClipToOutline;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            final int width = view.getWidth();
            final int height = view.getHeight();
            final int left = sidePadding;
            final int right = Math.max(left, width - sidePadding);
            final float scale = view.getScaleY();
            final float maxScaleDelta = width > 0 ? dpf2(MAX_SCALE_X_DISTANCE_DP) / width : 0f;
            final float progress = maxScaleDelta > 0f ? clamp01((1f - scale) / maxScaleDelta) : 0f;
            final float screenRadius = lerp(startCornerRadius, targetCornerRadius, progress);
            final float radius = Math.min((right - left) / 2f, screenRadius / Math.max(0.01f, scale));
            final int r = (int) Math.ceil(radius);
            outline.setRoundRect(left, 0, right, height + r, radius);
        }
    }
}
