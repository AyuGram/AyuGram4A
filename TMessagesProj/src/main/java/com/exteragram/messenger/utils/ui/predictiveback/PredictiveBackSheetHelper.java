/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.predictiveback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.ui.Components.AttachSheetDialog;

import java.util.function.BooleanSupplier;

public final class PredictiveBackSheetHelper {

    private final AttachSheetDialog sheet;
    private final BooleanSupplier closesSheet;
    private final BooleanSupplier roundTopCorners;
    private final Runnable takeSheet;
    private final Runnable returnSheet;

    @Nullable
    private OnBackInvokedDispatcher dispatcher;
    @Nullable
    private OnBackAnimationCallback callback;
    private boolean registered;
    private boolean inProgress;
    private boolean moving;
    private boolean roundTop;
    @Nullable
    private Animator cancelAnimator;

    public PredictiveBackSheetHelper(@NonNull AttachSheetDialog sheet, @NonNull BooleanSupplier closesSheet,
                                     @NonNull BooleanSupplier roundTopCorners, @NonNull Runnable takeSheet,
                                     @NonNull Runnable returnSheet) {
        this.sheet = sheet;
        this.closesSheet = closesSheet;
        this.roundTopCorners = roundTopCorners;
        this.takeSheet = takeSheet;
        this.returnSheet = returnSheet;
    }

    public void attach() {
        if (callback != null || !PredictiveBackAnimationHelper.isEnabled()) {
            return;
        }
        final Window window = sheet.getWindow();
        if (window == null) {
            return;
        }
        dispatcher = window.getOnBackInvokedDispatcher();
        callback = createCallback();
        update();
    }

    public void detach() {
        if (Build.VERSION.SDK_INT >= 34 && registered && dispatcher != null && callback != null) {
            dispatcher.unregisterOnBackInvokedCallback(callback);
        }
        registered = false;
        callback = null;
        dispatcher = null;
        reset();
    }

    public void reset() {
        inProgress = false;
        moving = false;
        cancelScaleAnimation();
        final View view = sheet.getContainerView();
        if (view != null) {
            final boolean wasScaled = view.getScaleX() != 1f || view.getScaleY() != 1f;
            PredictiveBackSheetScale.reset(view);
            if (wasScaled) {
                sheet.getContainer().invalidate();
                view.invalidate();
            }
        }
    }

    public void update() {
        if (Build.VERSION.SDK_INT < 34 || dispatcher == null || callback == null) {
            return;
        }
        final boolean register = !sheet.isKeyboardVisible();
        if (registered == register) {
            return;
        }
        if (register) {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
        } else {
            dispatcher.unregisterOnBackInvokedCallback(callback);
            if (inProgress) {
                callback.onBackCancelled();
            }
        }
        registered = register;
    }

    public boolean isInProgress() {
        return inProgress;
    }

    @RequiresApi(34)
    private OnBackAnimationCallback createCallback() {
        return new OnBackAnimationCallback() {
            @Override
            public void onBackStarted(@NonNull BackEvent backEvent) {
                cancelTouch();
                inProgress = true;
                moving = sheet.getContainerView() != null && !sheet.isDismissed() && closesSheet.getAsBoolean();
                if (moving) {
                    cancelScaleAnimation();
                    takeSheet.run();
                    roundTop = roundTopCorners.getAsBoolean();
                }
            }

            @Override
            public void onBackProgressed(@NonNull BackEvent backEvent) {
                final View view = sheet.getContainerView();
                if (!moving || view == null || sheet.isDismissed()) {
                    return;
                }
                final boolean wasScaled = view.getScaleX() != 1f || view.getScaleY() != 1f;
                PredictiveBackSheetScale.apply(view, sheet.getBackgroundPaddingLeft(), PredictiveBackAnimationHelper.getGestureProgress(backEvent.getProgress()), roundTop);
                final boolean isScaled = view.getScaleX() != 1f || view.getScaleY() != 1f;
                sheet.getContainer().invalidate();
                if (wasScaled != isScaled) {
                    view.invalidate();
                }
            }

            @SuppressWarnings("deprecation")
            @Override
            public void onBackInvoked() {
                final boolean moved = moving;
                inProgress = false;
                moving = false;
                sheet.onBackPressed();
                if (moved && !sheet.isDismissed()) {
                    restoreSheet();
                }
            }

            @Override
            public void onBackCancelled() {
                final boolean moved = moving;
                inProgress = false;
                moving = false;
                if (moved && !sheet.isDismissed()) {
                    restoreSheet();
                }
            }
        };
    }

    private void cancelTouch() {
        final MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        sheet.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    private void restoreSheet() {
        final View view = sheet.getContainerView();
        if (view != null && view.getTranslationY() > 0f) {
            returnSheet.run();
        }
        cancelScaleAnimation();
        if (view == null) {
            return;
        }
        final Animator animator = PredictiveBackSheetScale.createCancelAnimator(view);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelAnimator == animation) {
                    cancelAnimator = null;
                }
                sheet.getContainer().invalidate();
                view.invalidate();
            }
        });
        cancelAnimator = animator;
        animator.start();
    }

    private void cancelScaleAnimation() {
        if (cancelAnimator != null) {
            final Animator animator = cancelAnimator;
            cancelAnimator = null;
            animator.cancel();
        }
    }
}
