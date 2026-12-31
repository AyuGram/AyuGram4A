package org.telegram.ui.Components.inset;

import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.ActionBar.AdjustPanLayoutHelper;

import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.animator.VariableFloat;
import me.vkryl.android.animator.VariableRect;

public class WindowInsetsStateHolder implements WindowInsetsProvider, WindowInsetsInAppController, WindowAnimatedInsetsProvider.Listener {
    private final FactorAnimator insetsAnimator;
    private final VariableFloat keyboardVisibility = new VariableFloat(0);
    private final VariableRect insetsMaxRect = new VariableRect();
    private final VariableRect insetsImeRect = new VariableRect();
    // a chat opened while the keyboard hides (e.g. from search) must get its messages right away
    private final AnimationNotificationsLocker locker = new AnimationNotificationsLocker(new int[]{
        NotificationCenter.messagesDidLoad
    });

    private final KeyboardState keyboardState = new KeyboardState(this::onKeyboardStateChanged);
    private final Runnable onUpdateListener;

    public WindowInsetsStateHolder(Runnable onUpdateListener) {
        this.onUpdateListener = onUpdateListener;
        this.insetsAnimator = new FactorAnimator(0, new FactorAnimator.Target() {
            @Override
            public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
                insetsMaxRect.applyAnimation(factor);
                insetsImeRect.applyAnimation(factor);
                keyboardVisibility.applyAnimation(factor);
                onUpdateListener.run();
            }

            @Override
            public void onFactorChangeFinished(int id, float finalFactor, FactorAnimator callee) {
                boolean changed = false;
                if (getAnimatedImeBottomInset() == 0 && inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_ANIMATION_END || inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_KEYBOARD_OPEN) {
                    inAppKeyboardState = IN_APP_IME_STATE_HIDDEN;
                    inAppKeyboardBackProgress = 0;
                    changed = true;
                }
                if (finalFactor == 1f) {
                    if (inAppKeyboardViewHeight != inAppKeyboardHeight) {
                        inAppKeyboardViewHeight = inAppKeyboardHeight;
                        changed = true;
                    }
                }
                if (changed) {
                    onUpdateListener.run();
                }
                checkAnimationsLocker();
            }
        }, AdjustPanLayoutHelper.keyboardInterpolator, AdjustPanLayoutHelper.keyboardDuration);
    }

    private boolean locked;

    private void checkAnimationsLocker() {
        final boolean animating = insetsAnimator.isAnimating() || interactiveImeActive;
        if (!locked && animating) {
            locked = true;
            locker.lock();
        }
        if (locked && !animating) {
            locked = false;
            locker.unlock();
        }
    }

    private void onKeyboardStateChanged(KeyboardState.State state) {
        if (state == KeyboardState.State.STATE_FULLY_VISIBLE && (inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_ANIMATION_END || inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_KEYBOARD_OPEN)) {
            inAppKeyboardState = IN_APP_IME_STATE_HIDDEN;
        }

        onUpdateListener.run();
    }

    private WindowInsetsCompat lastInsets;

    public void setInsets(@Nullable WindowInsetsCompat insets) {
        setInsets(insets, lastInsets != null);
    }

    /** The keyboard's inset (with the in-app keyboard) as this holder animates it, without the animated insets provider's. */
    public float getHolderAnimatedImeBottomInset() {
        return insetsImeRect.getBottom();
    }

    /** The system's insets animation of the IME runs now (see getSystemAnimatedImeBottomInset). */
    public boolean isSystemImeAnimating() {
        return hasActiveSystemImeProgress();
    }

    /** The IME's inset as the system's insets animation moved it last, without this holder's own animation. */
    public float getSystemAnimatedImeBottomInset() {
        return animatedImeInset;
    }

    /** This holder animates a change of its insets now (the in-app keyboard's, or insets set with an animation). */
    public boolean isAnimating() {
        return insetsAnimator.isAnimating();
    }

    /** The insets at once, without this holder's animation (the owner animates their change itself). */
    public void setInsetsWithoutAnimation(@Nullable WindowInsetsCompat insets) {
        setInsets(insets, false);
    }

    @Nullable
    protected WindowInsetsCompat filterInsets(@Nullable WindowInsetsCompat insets) {
        return insets;
    }

    public void setInsets(@Nullable WindowInsetsCompat insets, boolean animated) {
        if (interactiveImeActive) {
            return;
        }
        insets = filterInsets(insets);
        this.lastInsets = insets;

        final int insetsType = WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();
        final Insets systemInsets = insets != null ? Insets.max(
            insets.getInsets(insetsType),
            insets.getInsetsIgnoringVisibility(insetsType)
        ) : Insets.NONE;
        final Insets imeInsets = insets != null ? insets.getInsets(WindowInsetsCompat.Type.ime()) : Insets.NONE;
        systemBottomInset = systemInsets.bottom;

        final KeyboardState.State oldKeyboardState = keyboardState.getState();
        final KeyboardState.State newKeyboardState = keyboardState.setKeyboardVisibility(imeInsets.bottom > 0, !animated, false);

        if (inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_ANIMATION_END) {
            inAppKeyboardHeight = 0;
        }
        if (inAppKeyboardState == IN_APP_IME_STATE_HIDE_AFTER_KEYBOARD_OPEN && imeInsets.bottom > 0) {
            inAppKeyboardHeight = 0;
        }

        final Insets inAppInsets = Insets.of(0, 0, 0, inAppKeyboardHeight);
        final Insets inputInsets = Insets.max(imeInsets, inAppInsets);
        final Insets maxInsets = Insets.max(systemInsets, inputInsets);

        if (animated) {
            final boolean settledPending = syncPendingAnimatedInsets();
            final boolean changed = keyboardVisibility.differs(inputInsets.bottom > 0 ? 1f : 0f)
                || insetsMaxRect.differs(maxInsets.left, maxInsets.top, maxInsets.right, maxInsets.bottom)
                || insetsImeRect.differs(inputInsets.left, inputInsets.top, inputInsets.right, inputInsets.bottom);

            if (changed) {
                insetsAnimator.cancel();
                keyboardVisibility.finishAnimation(false);
                insetsMaxRect.finishAnimation(false);
                insetsImeRect.finishAnimation(false);

                keyboardVisibility.setTo(inputInsets.bottom > 0 ? 1f : 0f);
                insetsMaxRect.setTo(maxInsets.left, maxInsets.top, maxInsets.right, maxInsets.bottom);
                insetsImeRect.setTo(inputInsets.left, inputInsets.top, inputInsets.right, inputInsets.bottom);

                insetsAnimator.forceFactor(0);
                insetsAnimator.animateTo(1);
            } else {
                if (oldKeyboardState != newKeyboardState || settledPending) {
                    onUpdateListener.run();
                }
            }
        } else {
            cancelPendingFinish();
            insetsAnimator.cancel();

            animatedImeInset = imeInsets.bottom;
            hasAnimatedImeInsetProgress = false;
            keyboardVisibility.set(inputInsets.bottom > 0 ? 1 : 0);
            insetsMaxRect.set(maxInsets.left, maxInsets.top, maxInsets.right, maxInsets.bottom);
            insetsImeRect.set(inputInsets.left, inputInsets.top, inputInsets.right, inputInsets.bottom);
            onUpdateListener.run();
        }

        checkAnimationsLocker();
    }



    @Override
    public boolean inAppViewIsVisible() {
        return inAppKeyboardState != IN_APP_IME_STATE_HIDDEN;
    }

    @Override
    public int getInAppKeyboardRecommendedViewHeight() {
        return inAppKeyboardViewHeight;
    }


    @Override
    public int getCurrentNavigationBarInset() {
        return lastInsets != null ?
            lastInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom : 0;
    }

    @Override
    public Insets getInsets(int type) {
        return lastInsets != null ? lastInsets.getInsets(type) : Insets.NONE;
    }

    @Override
    public float getAnimatedMaxBottomInset() {
        if (interactiveImeActive) {
            return Math.max(systemBottomInset, interactiveImeBottomInset);
        }

        if (inAppKeyboardBackProgress > 0) {
            return Math.max(systemBottomInset, getAnimatedImeBottomInset());
        }

        if (hasActiveSystemImeProgress()) {
            return Math.max(animatedImeInset, insetsMaxRect.getBottom());
        }

        return insetsMaxRect.getBottom();
    }

    @Override
    public int getCurrentMaxBottomInset() {
        if (interactiveImeActive) {
            return Math.max(systemBottomInset, Math.round(interactiveImeBottomInset));
        }

        if (hasActiveSystemImeProgress()) {
            return Math.max(animatedImeInset, Math.max(getInsets(WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.systemBars()).bottom, inAppKeyboardHeight));
        }

        return Math.max(getInsets(WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.systemBars()).bottom, inAppKeyboardHeight);
    }

    @Override
    public float getAnimatedImeBottomInset() {
        if (interactiveImeActive) {
            return interactiveImeBottomInset;
        }

        final float inputBottomInset = insetsImeRect.getBottom() * (1f - inAppKeyboardBackProgress);
        if (hasActiveSystemImeProgress()) {
            return Math.max(animatedImeInset, inputBottomInset);
        }

        return inputBottomInset;
    }

    @Override
    public float getAnimatedKeyboardVisibility() {
        return keyboardVisibility.get();
    }



    private static final int IN_APP_IME_STATE_VISIBLE = 0;
    private static final int IN_APP_IME_STATE_HIDDEN = 1;
    private static final int IN_APP_IME_STATE_HIDE_AFTER_ANIMATION_END = 2; // wait when insets animate to zero
    private static final int IN_APP_IME_STATE_HIDE_AFTER_KEYBOARD_OPEN = 3; // wait keyboard fully visible

    private int inAppKeyboardState = IN_APP_IME_STATE_HIDDEN;
    private int inAppKeyboardHeight;
    private int inAppKeyboardViewHeight;
    private float inAppKeyboardBackProgress;
    private int systemBottomInset;
    private boolean interactiveImeActive;
    private float interactiveImeBottomInset;

    public void setInteractiveImeInset(boolean active, float insetBottom) {
        if (interactiveImeActive != active || interactiveImeBottomInset != insetBottom) {
            interactiveImeActive = active;
            interactiveImeBottomInset = active ? insetBottom : 0f;
            if (active) {
                insetsAnimator.cancel();
                keyboardVisibility.set(keyboardVisibility.get());
                insetsMaxRect.set(insetsMaxRect.getLeft(), insetsMaxRect.getTop(), insetsMaxRect.getRight(), insetsMaxRect.getBottom());
                insetsImeRect.set(insetsImeRect.getLeft(), insetsImeRect.getTop(), insetsImeRect.getRight(), insetsImeRect.getBottom());
            }
            checkAnimationsLocker();
            onUpdateListener.run();
        }
    }

    public boolean isInteractiveImeActive() {
        return interactiveImeActive;
    }

    public void finishInteractiveIme(boolean isSystemIme, int imeHeight) {
        interactiveImeActive = false;
        interactiveImeBottomInset = 0f;
        cancelPendingFinish();
        hasAnimatedImeInsetProgress = false;
        if (isSystemIme) {
            animatedImeInset = imeHeight;
            if (imeHeight == 0 && lastInsets != null) {
                lastInsets = new WindowInsetsCompat.Builder(lastInsets)
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                    .setVisible(WindowInsetsCompat.Type.ime(), false)
                    .build();
            }
            keyboardState.setKeyboardVisibility(imeHeight > 0, true, false);
        } else {
            inAppKeyboardBackProgress = 0;
            inAppKeyboardHeight = 0;
            inAppKeyboardState = IN_APP_IME_STATE_HIDDEN;
        }
        final int inputBottom = isSystemIme ? Math.max(imeHeight, inAppKeyboardHeight) : 0;
        insetsAnimator.cancel();
        keyboardVisibility.set(inputBottom > 0 ? 1 : 0);
        insetsImeRect.set(0, 0, 0, inputBottom);
        insetsMaxRect.set(insetsMaxRect.getLeft(), insetsMaxRect.getTop(), insetsMaxRect.getRight(), Math.max(systemBottomInset, inputBottom));
        checkAnimationsLocker();
        onUpdateListener.run();
    }

    @Override
    public void setInAppKeyboardBackProgress(float progress) {
        if (inAppKeyboardBackProgress != progress) {
            inAppKeyboardBackProgress = progress;
            onUpdateListener.run();
        }
    }

    @Override
    public void requestInAppKeyboardHeight(int inAppKeyboardHeight) {
        if (this.inAppKeyboardHeight != inAppKeyboardHeight || inAppKeyboardState != IN_APP_IME_STATE_VISIBLE) {
            AndroidUtilities.cancelRunOnUIThread(closeInAppKeyboard);

            inAppKeyboardViewHeight = Math.max(this.inAppKeyboardHeight, inAppKeyboardHeight);

            this.inAppKeyboardHeight = inAppKeyboardHeight;
            this.inAppKeyboardState = IN_APP_IME_STATE_VISIBLE;
            this.inAppKeyboardBackProgress = 0;

            setInsets(lastInsets);
        }
    }

    private final Runnable closeInAppKeyboard = () -> {
        if (inAppKeyboardHeight != 0) {
            resetInAppKeyboardHeight(false);
        }
    };

    public int getInAppKeyboardHeight() {
        return inAppKeyboardHeight;
    }

    @Override
    public void resetInAppKeyboardHeight(boolean waitKeyboardOpen) {
        if (inAppKeyboardHeight == 0) {
            return;
        }

        AndroidUtilities.cancelRunOnUIThread(closeInAppKeyboard);

        this.inAppKeyboardState = waitKeyboardOpen ?
            IN_APP_IME_STATE_HIDE_AFTER_KEYBOARD_OPEN :
            IN_APP_IME_STATE_HIDE_AFTER_ANIMATION_END;

        setInsets(lastInsets);

        if (waitKeyboardOpen) {
            AndroidUtilities.runOnUIThread(closeInAppKeyboard, 1000);
        }

    }
    
    private @Nullable WindowAnimatedInsetsProvider animatedInsetsProvider;
    private @Nullable View animatedInsetsProviderTarget;
    private int animatedImeInset;
    private boolean hasAnimatedImeInsetProgress;

    private boolean hasActiveSystemImeProgress() {
        return animatedInsetsProvider != null && activeAnimations > 0 && hasAnimatedImeInsetProgress;
    }

    public void setupAnimatedInsetsProvider(WindowAnimatedInsetsProvider provider, View target) {
        cancelPendingFinish();
        if (animatedInsetsProvider != null) {
            animatedInsetsProvider.unsubscribeFromWindowInsetsAnimation(this);
        }
        animatedInsetsProvider = provider;
        animatedInsetsProviderTarget = target;
        activeAnimations = 0;
        hasAnimatedImeInsetProgress = false;
        if (animatedInsetsProvider != null) {
            animatedInsetsProvider.subscribeToWindowInsetsAnimation(this);
        }
    }

    public void release() {
        AndroidUtilities.cancelRunOnUIThread(closeInAppKeyboard);
        cancelPendingFinish();
        if (animatedInsetsProvider != null) {
            animatedInsetsProvider.unsubscribeFromWindowInsetsAnimation(this);
            animatedInsetsProvider = null;
        }
        animatedInsetsProviderTarget = null;
        activeAnimations = 0;
        animatedImeInset = 0;
        hasAnimatedImeInsetProgress = false;
        interactiveImeActive = false;
        interactiveImeBottomInset = 0f;
        insetsAnimator.cancel();
        checkAnimationsLocker();
    }

    @Override
    public View getAnimatedInsetsTargetView() {
        return animatedInsetsProviderTarget;
    }

    @Override
    public void onAnimatedInsetsChanged(View view, WindowInsetsCompat insets) {
        if (animatedInsetsProviderTarget == null || !animatedInsetsProviderTarget.isAttachedToWindow()) {
            return;
        }
        if (activeAnimations == 0 && animatedInsetsProvider != null && animatedInsetsProvider.hasActiveAnimations()) {
            cancelPendingFinish();
            activeAnimations = 1;
        }
        insets = filterInsets(insets);
        animatedImeInset = insets != null ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
        if (activeAnimations > 0) {
            hasAnimatedImeInsetProgress = true;
        }
        if (!interactiveImeActive) {
            onUpdateListener.run();
        }
    }

    private int activeAnimations;
    private boolean pendingFinish;
    private final Runnable finishAnimationRunnable = this::finishAnimatedInsets;

    private void finishAnimatedInsets() {
        if (activeAnimations == 0) {
            pendingFinish = false;
            hasAnimatedImeInsetProgress = false;
            return;
        }
        if (animatedInsetsProviderTarget == null || !animatedInsetsProviderTarget.isAttachedToWindow()) {
            pendingFinish = false;
            activeAnimations = 0;
            hasAnimatedImeInsetProgress = false;
            return;
        }
        if (settleViaTreeDispatch) {
            syncPendingAnimatedInsets();
            checkAnimationsLocker();
            onUpdateListener.run();
            ViewCompat.requestApplyInsets(animatedInsetsProviderTarget);
        } else {
            final boolean hadProgress = hasAnimatedImeInsetProgress;
            pendingFinish = false;
            activeAnimations = 0;
            hasAnimatedImeInsetProgress = false;
            final WindowInsetsCompat finalInsets = useLastInsetsOnAnimationEnd
                ? lastInsets
                : WindowAnimatedInsetsProvider.calculateWindowInsets(animatedInsetsProviderTarget);
            setInsets(finalInsets, !hadProgress && insetsAnimator.isAnimating());
        }
    }

    private boolean syncPendingAnimatedInsets() {
        if (!pendingFinish) {
            return false;
        }
        final boolean hadProgress = activeAnimations > 0 && hasAnimatedImeInsetProgress;
        if (hadProgress) {
            final float syncedImeBottom = Math.max(animatedImeInset, insetsImeRect.getBottom());
            final float syncedMaxBottom = Math.max(animatedImeInset, insetsMaxRect.getBottom());
            final float syncedKeyboardVisibility = animatedImeInset > 0 ? 1f : keyboardVisibility.get();
            insetsAnimator.cancel();
            keyboardVisibility.set(syncedKeyboardVisibility);
            insetsImeRect.set(insetsImeRect.getLeft(), insetsImeRect.getTop(), insetsImeRect.getRight(), syncedImeBottom);
            insetsMaxRect.set(insetsMaxRect.getLeft(), insetsMaxRect.getTop(), insetsMaxRect.getRight(), syncedMaxBottom);
        }
        cancelPendingFinish();
        return hadProgress;
    }

    private void cancelPendingFinish() {
        if (pendingFinish) {
            pendingFinish = false;
            if (animatedInsetsProviderTarget != null) {
                animatedInsetsProviderTarget.removeCallbacks(finishAnimationRunnable);
            }
            if (activeAnimations > 0) {
                activeAnimations = 0;
            }
            hasAnimatedImeInsetProgress = false;
        }
    }

    @Override
    public void onAnimatedInsetsStarted() {
        if (animatedInsetsProviderTarget == null || !animatedInsetsProviderTarget.isAttachedToWindow()) {
            return;
        }
        if (pendingFinish) {
            pendingFinish = false;
            animatedInsetsProviderTarget.removeCallbacks(finishAnimationRunnable);
            if (activeAnimations == 0) {
                animatedImeInset = Math.round(insetsImeRect.getBottom());
                activeAnimations = 1;
            }
            hasAnimatedImeInsetProgress = false;
            return;
        }
        if (activeAnimations == 0) {
            animatedImeInset = Math.round(insetsImeRect.getBottom());
            hasAnimatedImeInsetProgress = false;
        }
        activeAnimations++;
    }

    public boolean settleViaTreeDispatch;

    /**
     * Forgets the insets, the running animations and the in-app keyboard, without an animation: a window shown again
     * starts from its next insets.
     */
    public void reset() {
        AndroidUtilities.cancelRunOnUIThread(closeInAppKeyboard);
        cancelPendingFinish();
        inAppKeyboardState = IN_APP_IME_STATE_HIDDEN;
        inAppKeyboardHeight = 0;
        inAppKeyboardViewHeight = 0;
        activeAnimations = 0;
        animatedImeInset = 0;
        hasAnimatedImeInsetProgress = false;
        interactiveImeActive = false;
        interactiveImeBottomInset = 0f;
        lastInsets = null;
        setInsets(null, false);
    }

    private boolean useLastInsetsOnAnimationEnd;

    /**
     * The owner feeds every insets dispatch of the target (the window's root) through {@link #setInsets}: at the end of
     * an animation those last insets are taken as they are instead of being read from the view again.
     */
    public void setUseLastInsetsOnAnimationEnd(boolean value) {
        useLastInsetsOnAnimationEnd = value;
    }

    @Override
    public void onAnimatedInsetsFinished() {
        if (activeAnimations == 0) {
            return;
        }
        if (animatedInsetsProviderTarget == null || !animatedInsetsProviderTarget.isAttachedToWindow()) {
            cancelPendingFinish();
            activeAnimations = 0;
            animatedImeInset = 0;
            hasAnimatedImeInsetProgress = false;
            return;
        }
        pendingFinish = true;
        animatedInsetsProviderTarget.removeCallbacks(finishAnimationRunnable);
        animatedInsetsProviderTarget.postOnAnimation(finishAnimationRunnable);
    }
}
