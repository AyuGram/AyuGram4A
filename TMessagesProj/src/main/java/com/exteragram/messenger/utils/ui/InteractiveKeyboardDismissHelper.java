/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.graphics.Insets;
import android.graphics.RectF;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimationControlListener;
import android.view.WindowInsetsAnimationController;
import android.view.WindowInsetsController;
import android.widget.OverScroller;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.HideKeyboardOnScrollMode;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.chat.ChatInputViewsContainer;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.Components.inset.WindowInsetsStateHolder;

@RequiresApi(api = Build.VERSION_CODES.R)
public class InteractiveKeyboardDismissHelper {

    private static final float SETTLE_SPRING_STIFFNESS = 450f;
    private static final float SETTLE_EPSILON_PX = 0.5f;
    private static final float HIDE_SETTLE_EPSILON_DP = 1.5f;
    private static final float FAST_FLING_HIDE_VELOCITY_DP = 600f;
    private static final float MEDIUM_FLING_HIDE_VELOCITY_DP = 300f;
    private static final float REVERSE_FLING_KEEP_VELOCITY_DP = 200f;
    private static final float MAX_SPRING_VELOCITY_DP = 2200f;
    private static final float MIN_FLING_HIDE_FRACTION = 0.08f;
    private static final float DRAG_HIDE_FRACTION = 0.35f;
    private static final long TRANSIENT_ZERO_IME_SUPPRESS_MS = 200L;
    private static final long TRANSIENT_ZERO_IME_RESYNC_BUFFER_MS = 16L;

    private final View rootView;
    private final RecyclerListView chatListView;
    private final ChatInputViewsContainer inputViewsContainer;
    private final ChatActivityEnterView enterView;
    private final WindowInsetsStateHolder insetsStateHolder;
    private final int touchSlop;
    private final int minFlingVelocity;
    private final int maxFlingVelocity;

    private boolean startedAboveInput;
    private boolean dragging;
    private boolean settling;
    private boolean needCancelChildren;
    private boolean ignoreUntilUp;
    private boolean isSystemIme;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;

    private float downX;
    private float downY;
    private float lastY;
    private float dragAnchorRawY;
    private float lastDragRawY;
    private float scrollRemainder;
    private final RectF tmpRectF = new RectF();
    private int startKeyboardHeight;
    private int startViewKeyboardHeight;
    private int windowBottomOffset;
    private float currentInset;

    private VelocityTracker velocityTracker;
    private SpringAnimation settleSpring;
    private OverScroller settleScroller;
    private float settleFlingStartInset;
    private boolean flingHandedOff;
    private boolean settleTargetHide;
    private final Runnable flingSettleStep = this::stepFlingSettle;

    private WindowInsetsAnimationController insetsController;
    private CancellationSignal cancellationSignal;
    private int controlSessionId;
    private boolean pendingFinish;
    private boolean pendingFinishShow;
    private boolean finishingControl;
    private boolean hideAfterFinish;
    private boolean finishShowRequested;
    private boolean reopenRequested;

    private long suppressTransientZeroImeUntil;
    private int suppressedImeHeight;
    private WindowInsetsCompat lastPatchedInsets;
    private final Runnable resyncAfterTransientZeroIme = this::resyncAfterTransientZeroIme;

    public InteractiveKeyboardDismissHelper(
        @NonNull View rootView,
        @Nullable RecyclerListView chatListView,
        @Nullable ChatInputViewsContainer inputViewsContainer,
        @Nullable ChatActivityEnterView enterView,
        @NonNull WindowInsetsStateHolder insetsStateHolder
    ) {
        this.rootView = rootView;
        this.chatListView = chatListView;
        this.inputViewsContainer = inputViewsContainer;
        this.enterView = enterView;
        this.insetsStateHolder = insetsStateHolder;
        ViewConfiguration vc = ViewConfiguration.get(rootView.getContext());
        this.touchSlop = vc.getScaledTouchSlop();
        this.minFlingVelocity = vc.getScaledMinimumFlingVelocity();
        this.maxFlingVelocity = vc.getScaledMaximumFlingVelocity();
    }

    public boolean isActive() {
        return dragging || settling;
    }

    public void dismiss() {
        if (dragging) {
            dragging = false;
            startedAboveInput = false;
            ignoreUntilUp = true;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            recycleVelocityTracker();
            startSettle(true, 0f);
        } else if (settling && !settleTargetHide) {
            if (finishingControl) {
                hideAfterFinish = true;
            } else {
                startSettle(true, 0f);
            }
        }
    }

    public void onKeyboardRequested() {
        if (!settling || !settleTargetHide) {
            return;
        }
        if (!isSystemIme) {
            completeHideSettleForKeyboardOpen();
        } else if (finishingControl) {
            reopenRequested = true;
        } else if (insetsController != null && insetsController.isReady()) {
            if (isInsetBelowRestingBottom(currentInset)) {
                completeHideSettleForKeyboardOpen();
            } else {
                reopenRequested = false;
                startSettle(false, 0f);
            }
        } else {
            cancelPendingControlForKeyboardOpen();
        }
    }

    private float toViewInset(float inset) {
        return Math.max(0f, inset - windowBottomOffset);
    }

    private boolean isInsetBelowRestingBottom(float inset) {
        return insetsStateHolder.getAnimatedMaxBottomInset() + windowBottomOffset > inset + SETTLE_EPSILON_PX;
    }

    private void cancelPendingControlForKeyboardOpen() {
        cancelSettleAnimation();
        controlSessionId++;
        CancellationSignal signal = cancellationSignal;
        cancellationSignal = null;
        pendingFinish = false;
        hideAfterFinish = false;
        settling = false;
        settleTargetHide = false;
        reopenRequested = false;
        if (signal != null) {
            signal.cancel();
        }
        insetsStateHolder.setInteractiveImeInset(false, 0f);
        if (rootView.isAttachedToWindow()) {
            ViewCompat.requestApplyInsets(rootView);
        }
    }

    private void completeHideSettleForKeyboardOpen() {
        reopenRequested = true;
        cancelSettleAnimation();
        if (isSystemIme) {
            if (finishingControl) {
                return;
            }
            if (insetsController != null && insetsController.isReady()) {
                updateInset(0f);
                finishSettle(true);
            } else {
                cancelPendingControlForKeyboardOpen();
            }
        } else {
            settling = false;
            settleTargetHide = false;
            reopenRequested = false;
            if (enterView != null) {
                enterView.hidePopup(true);
            }
            insetsStateHolder.finishInteractiveIme(false, 0);
        }
    }

    public boolean consumeNeedCancelChildren() {
        boolean cancel = needCancelChildren;
        needCancelChildren = false;
        return cancel;
    }

    @Nullable
    public WindowInsetsCompat filterInsets(@Nullable WindowInsetsCompat insets) {
        if (suppressTransientZeroImeUntil == 0 || insets == null || insets == lastPatchedInsets) {
            return insets;
        }
        final long remaining = suppressTransientZeroImeUntil - SystemClock.uptimeMillis();
        if (remaining <= 0) {
            clearTransientZeroImeSuppression();
            return insets;
        }
        if (insets.getInsets(WindowInsetsCompat.Type.ime()).bottom == 0) {
            AndroidUtilities.cancelRunOnUIThread(resyncAfterTransientZeroIme);
            AndroidUtilities.runOnUIThread(resyncAfterTransientZeroIme, remaining + TRANSIENT_ZERO_IME_RESYNC_BUFFER_MS);
            lastPatchedInsets = new WindowInsetsCompat.Builder(insets)
                .setInsets(WindowInsetsCompat.Type.ime(), androidx.core.graphics.Insets.of(0, 0, 0, suppressedImeHeight))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build();
            return lastPatchedInsets;
        }
        clearTransientZeroImeSuppression();
        return insets;
    }

    public void cancelIfTracking() {
        if (isActive()) {
            cancel();
        } else if (startedAboveInput || velocityTracker != null) {
            startedAboveInput = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            recycleVelocityTracker();
        }
    }

    public boolean onTouch(MotionEvent ev) {
        if (ExteraConfig.getHideKeyboardOnScrollMode() != HideKeyboardOnScrollMode.INTERACTIVE) {
            cancelIfTracking();
            return false;
        }
        if (enterView == null) {
            return false;
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            ignoreUntilUp = false;
        } else if (ignoreUntilUp) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                ignoreUntilUp = false;
            }
            return true;
        }
        if (settling) {
            if (action == MotionEvent.ACTION_DOWN) {
                flingHandedOff = true;
                if (settleTargetHide
                    && isInsetBelowRestingBottom(currentInset)
                    && ev.getY() >= getTriggerTopY(Math.round(toViewInset(currentInset)))
                    && (!isSystemIme || (insetsController != null && insetsController.isReady()))) {
                    completeHideSettleForKeyboardOpen();
                }
            }
            startedAboveInput = false;
            return false;
        }
        if (enterView.isRecordingAudioVideo() || enterView.isStickersExpanded()) {
            cancelIfTracking();
            return false;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            startedAboveInput = false;
            needCancelChildren = false;
            activePointerId = ev.getPointerId(0);

            int activeHeight = getActiveKeyboardHeight();
            if (activeHeight > 0) {
                float triggerTopY = getTriggerTopY(activeHeight);
                if (ev.getY() < triggerTopY) {
                    startedAboveInput = true;
                    downX = ev.getX();
                    downY = ev.getY();
                    lastY = downY;
                    if (velocityTracker == null) {
                        velocityTracker = VelocityTracker.obtain();
                    } else {
                        velocityTracker.clear();
                    }
                    velocityTracker.addMovement(ev);
                } else {
                    recycleVelocityTracker();
                }
            } else {
                recycleVelocityTracker();
            }
            return false;
        }

        if (action == MotionEvent.ACTION_POINTER_UP) {
            int pointerIndex = ev.getActionIndex();
            if (ev.getPointerId(pointerIndex) == activePointerId) {
                int newIndex = pointerIndex == 0 ? 1 : 0;
                if (newIndex < ev.getPointerCount()) {
                    if (dragging) {
                        float oldRawY = ev.getRawY(pointerIndex);
                        float newRawY = ev.getRawY(newIndex);
                        dragAnchorRawY += newRawY - oldRawY;
                        lastDragRawY = newRawY;
                    } else {
                        downX = ev.getX(newIndex);
                        downY = ev.getY(newIndex);
                        lastY = downY;
                    }
                    activePointerId = ev.getPointerId(newIndex);
                } else {
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                }
            }
        }

        if (action == MotionEvent.ACTION_MOVE) {
            int pointerIndex = ev.findPointerIndex(activePointerId);
            if (pointerIndex < 0) {
                pointerIndex = 0;
                activePointerId = ev.getPointerId(0);
            }
            float y = ev.getY(pointerIndex);
            float x = ev.getX(pointerIndex);
            float rawY = ev.getRawY(pointerIndex);

            if (!dragging) {
                if (!startedAboveInput) {
                    lastY = y;
                    return false;
                }
                if (velocityTracker != null) {
                    velocityTracker.addMovement(ev);
                }
                int imeBottom = getSystemImeBottomInset();
                int activeHeight = imeBottom > 0 ? imeBottom : getInAppKeyboardHeight();
                if (activeHeight <= 0) {
                    startedAboveInput = false;
                    recycleVelocityTracker();
                    return false;
                }
                float triggerTopY = getTriggerTopY(activeHeight);
                float dy = y - downY;
                float dx = x - downX;
                if (y >= triggerTopY && y > lastY && dy > touchSlop && Math.abs(dy) > Math.abs(dx)) {
                    boolean systemIme = imeBottom > 0;
                    if (systemIme && rootView.getWindowInsetsController() == null) {
                        startedAboveInput = false;
                        recycleVelocityTracker();
                        lastY = y;
                        return false;
                    }
                    clearTransientZeroImeSuppression();
                    dragging = true;
                    needCancelChildren = true;
                    isSystemIme = systemIme;
                    startViewKeyboardHeight = activeHeight;
                    windowBottomOffset = systemIme ? getWindowBottomOffset(imeBottom) : 0;
                    startKeyboardHeight = startViewKeyboardHeight + windowBottomOffset;
                    dragAnchorRawY = rawY;
                    lastDragRawY = rawY;
                    scrollRemainder = 0f;
                    currentInset = startKeyboardHeight;
                    if (chatListView != null) {
                        chatListView.stopScroll();
                    }
                    updateInset(currentInset);
                    if (isSystemIme) {
                        requestSystemImeControl();
                    }
                    lastY = y;
                    return true;
                }
                lastY = y;
                return false;
            } else {
                if (velocityTracker != null) {
                    velocityTracker.addMovement(ev);
                }
                float stepY = rawY - lastDragRawY;
                lastDragRawY = rawY;
                float prevMaxBottom = insetsStateHolder.getAnimatedMaxBottomInset();
                float deltaY = rawY - dragAnchorRawY;
                updateInset(startKeyboardHeight - deltaY);
                float newMaxBottom = insetsStateHolder.getAnimatedMaxBottomInset();
                float leftoverY = stepY - (prevMaxBottom - newMaxBottom);
                scrollRemainder += leftoverY;
                int scrollDy = (int) scrollRemainder;
                if (scrollDy != 0 && chatListView != null) {
                    scrollRemainder -= scrollDy;
                    chatListView.scrollBy(0, -scrollDy);
                }
                lastY = y;
                return true;
            }
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            startedAboveInput = false;
            if (!dragging) {
                recycleVelocityTracker();
                return false;
            }
            float velocityY = 0f;
            if (velocityTracker != null) {
                velocityTracker.addMovement(ev);
                velocityTracker.computeCurrentVelocity(1000, maxFlingVelocity);
                velocityY = velocityTracker.getYVelocity(activePointerId);
                recycleVelocityTracker();
            }
            float draggedFraction = startKeyboardHeight > 0 ? 1f - (currentInset / startKeyboardHeight) : 0f;
            boolean shouldHide = action != MotionEvent.ACTION_CANCEL
                && (velocityY > AndroidUtilities.dp(FAST_FLING_HIDE_VELOCITY_DP)
                    || (draggedFraction > MIN_FLING_HIDE_FRACTION
                        && (velocityY > AndroidUtilities.dp(MEDIUM_FLING_HIDE_VELOCITY_DP)
                            || (velocityY > -AndroidUtilities.dp(REVERSE_FLING_KEEP_VELOCITY_DP) && draggedFraction > DRAG_HIDE_FRACTION))));
            dragging = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            startSettle(shouldHide, velocityY);
            return true;
        }

        return dragging;
    }

    private int getSystemImeBottomInset() {
        return insetsStateHolder.getInsets(WindowInsetsCompat.Type.ime()).bottom;
    }

    private int getWindowBottomOffset(int viewImeBottom) {
        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(rootView);
        if (rootInsets != null) {
            int rootImeBottom = rootInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            if (rootImeBottom > 0) {
                return Math.max(0, rootImeBottom - viewImeBottom);
            }
        }
        View windowRoot = rootView.getRootView();
        if (windowRoot != null && ViewPositionWatcher.computeRectInParent(rootView, windowRoot, tmpRectF)) {
            return Math.max(0, windowRoot.getHeight() - Math.round(tmpRectF.bottom));
        }
        return 0;
    }

    private int getInAppKeyboardHeight() {
        if (enterView != null && enterView.canHidePopupByBackGesture()) {
            return insetsStateHolder.getInAppKeyboardHeight();
        }
        return 0;
    }

    private int getActiveKeyboardHeight() {
        int ime = getSystemImeBottomInset();
        return ime > 0 ? ime : getInAppKeyboardHeight();
    }

    private float getTriggerTopY(int activeKeyboardHeight) {
        if (inputViewsContainer != null && inputViewsContainer.getInputBubbleHeight() > 0) {
            return inputViewsContainer.getInputBubbleTop();
        }
        return rootView.getHeight() - activeKeyboardHeight;
    }

    private void beginTransientZeroImeSuppression(int imeHeight) {
        if (imeHeight <= 0) {
            clearTransientZeroImeSuppression();
            return;
        }
        AndroidUtilities.cancelRunOnUIThread(resyncAfterTransientZeroIme);
        suppressTransientZeroImeUntil = SystemClock.uptimeMillis() + TRANSIENT_ZERO_IME_SUPPRESS_MS;
        suppressedImeHeight = imeHeight;
        lastPatchedInsets = null;
    }

    private void clearTransientZeroImeSuppression() {
        suppressTransientZeroImeUntil = 0;
        suppressedImeHeight = 0;
        lastPatchedInsets = null;
        AndroidUtilities.cancelRunOnUIThread(resyncAfterTransientZeroIme);
    }

    private void resyncAfterTransientZeroIme() {
        clearTransientZeroImeSuppression();
        if (!insetsStateHolder.isInteractiveImeActive() && rootView.isAttachedToWindow()) {
            ViewCompat.requestApplyInsets(rootView);
        }
    }

    private void requestSystemImeControl() {
        WindowInsetsController controller = rootView.getWindowInsetsController();
        if (controller == null) {
            return;
        }
        final int sessionId = ++controlSessionId;
        WindowInsetsAnimationController prevController = insetsController;
        insetsController = null;
        if (prevController != null && prevController.isReady()) {
            prevController.finish(true);
        }
        CancellationSignal prevSignal = cancellationSignal;
        cancellationSignal = null;
        if (prevSignal != null) {
            prevSignal.cancel();
        }
        pendingFinish = false;
        finishingControl = false;
        hideAfterFinish = false;
        finishShowRequested = true;
        reopenRequested = false;
        final CancellationSignal signal = new CancellationSignal();
        cancellationSignal = signal;
        controller.controlWindowInsetsAnimation(
            WindowInsets.Type.ime(),
            -1,
            null,
            signal,
            new WindowInsetsAnimationControlListener() {
                @Override
                public void onReady(@NonNull WindowInsetsAnimationController windowInsetsAnimationController, int types) {
                    if (sessionId != controlSessionId) {
                        windowInsetsAnimationController.finish(true);
                        return;
                    }
                    cancellationSignal = null;
                    insetsController = windowInsetsAnimationController;
                    if (pendingFinish) {
                        boolean show = pendingFinishShow;
                        pendingFinish = false;
                        finishShowRequested = show;
                        finishingControl = true;
                        updateInset(show ? startKeyboardHeight : 0f);
                        windowInsetsAnimationController.finish(show);
                    } else if (dragging || settling) {
                        updateInset(currentInset);
                    } else {
                        finishShowRequested = true;
                        finishingControl = true;
                        windowInsetsAnimationController.finish(true);
                    }
                }

                @Override
                public void onFinished(@NonNull WindowInsetsAnimationController windowInsetsAnimationController) {
                    if (sessionId != controlSessionId) {
                        return;
                    }
                    boolean finishedHide = isSystemIme && !finishShowRequested;
                    boolean shouldHideAfterFinish = !finishedHide && hideAfterFinish;
                    insetsController = null;
                    cancellationSignal = null;
                    pendingFinish = false;
                    finishingControl = false;
                    hideAfterFinish = false;
                    reopenRequested = false;
                    settling = false;
                    settleTargetHide = false;
                    if (finishedHide) {
                        insetsStateHolder.finishInteractiveIme(true, 0);
                        ViewCompat.requestApplyInsets(rootView);
                    } else if (shouldHideAfterFinish) {
                        insetsStateHolder.finishInteractiveIme(true, startViewKeyboardHeight);
                        AndroidUtilities.hideKeyboard(rootView);
                    } else {
                        beginTransientZeroImeSuppression(startViewKeyboardHeight);
                        insetsStateHolder.finishInteractiveIme(true, startViewKeyboardHeight);
                    }
                }

                @Override
                public void onCancelled(@Nullable WindowInsetsAnimationController windowInsetsAnimationController) {
                    if (sessionId != controlSessionId) {
                        return;
                    }
                    boolean shouldHide = !reopenRequested && ((pendingFinish && !pendingFinishShow)
                        || (settling && settleTargetHide)
                        || hideAfterFinish);
                    boolean wasReopenRequested = reopenRequested;
                    boolean wasDragging = dragging;
                    insetsController = null;
                    cancellationSignal = null;
                    pendingFinish = false;
                    finishingControl = false;
                    hideAfterFinish = false;
                    reopenRequested = false;
                    settling = false;
                    settleTargetHide = false;
                    dragging = false;
                    startedAboveInput = false;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    if (wasDragging) {
                        ignoreUntilUp = true;
                    }
                    cancelSettleAnimation();
                    recycleVelocityTracker();
                    if (shouldHide) {
                        insetsStateHolder.finishInteractiveIme(true, 0);
                        AndroidUtilities.hideKeyboard(rootView);
                        ViewCompat.requestApplyInsets(rootView);
                    } else if (wasReopenRequested) {
                        insetsStateHolder.finishInteractiveIme(true, 0);
                        if (rootView.isAttachedToWindow()) {
                            ViewCompat.requestApplyInsets(rootView);
                        }
                    } else {
                        insetsStateHolder.setInteractiveImeInset(false, 0f);
                        if (rootView.isAttachedToWindow()) {
                            ViewCompat.requestApplyInsets(rootView);
                        }
                    }
                }
            }
        );
    }

    private void updateInset(float inset) {
        currentInset = Utilities.clamp(inset, startKeyboardHeight, 0f);
        insetsStateHolder.setInteractiveImeInset(true, toViewInset(currentInset));
        if (isSystemIme && insetsController != null && insetsController.isReady()) {
            int hiddenBottom = insetsController.getHiddenStateInsets().bottom;
            int shownBottom = insetsController.getShownStateInsets().bottom;
            int clampedBottom = Utilities.clamp(Math.round(currentInset), shownBottom, hiddenBottom);
            float fraction = startKeyboardHeight > 0 ? Utilities.clamp(1f - currentInset / startKeyboardHeight, 1f, 0f) : 0f;
            insetsController.setInsetsAndAlpha(Insets.of(0, 0, 0, clampedBottom), 1f, fraction);
        }
    }

    private void startSettle(boolean shouldHide, float velocityY) {
        settling = true;
        settleTargetHide = shouldHide;
        pendingFinish = false;
        cancelSettleAnimation();
        final float target = shouldHide ? 0f : startKeyboardHeight;
        final float hideEpsilon = Math.max(SETTLE_EPSILON_PX, AndroidUtilities.dpf2(HIDE_SETTLE_EPSILON_DP));
        if ((shouldHide && currentInset <= hideEpsilon) || (!shouldHide && Math.abs(target - currentInset) <= SETTLE_EPSILON_PX)) {
            updateInset(target);
            if (shouldHide && velocityY >= minFlingVelocity) {
                handOffChatFling(velocityY);
            }
            finishSettle(shouldHide);
            return;
        }
        if (shouldHide && velocityY >= minFlingVelocity) {
            OverScroller scroller = new OverScroller(rootView.getContext());
            scroller.fling(0, 0, 0, Math.round(velocityY), 0, 0, 0, Integer.MAX_VALUE);
            if (scroller.getFinalY() > currentInset) {
                startFlingSettle(scroller, velocityY);
                return;
            }
        }
        final float maxVelocity = AndroidUtilities.dp(MAX_SPRING_VELOCITY_DP);
        float startVelocity = Utilities.clamp(-velocityY, maxVelocity, -maxVelocity);
        if (shouldHide && startVelocity > 0f) {
            startVelocity = 0f;
        } else if (!shouldHide && startVelocity < 0f) {
            startVelocity = 0f;
        }
        SpringAnimation spring = new SpringAnimation(new FloatValueHolder(currentInset));
        spring.setSpring(new SpringForce(target)
            .setStiffness(SETTLE_SPRING_STIFFNESS)
            .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY));
        spring.setMinimumVisibleChange(1f);
        spring.setStartVelocity(startVelocity);
        spring.addUpdateListener((animation, value, velocity) -> {
            if (!settling || settleSpring != animation) {
                return;
            }
            if (shouldHide && value <= hideEpsilon) {
                updateInset(0f);
                settleSpring = null;
                animation.cancel();
                finishSettle(true);
            } else if (!shouldHide && value >= startKeyboardHeight - SETTLE_EPSILON_PX) {
                updateInset(startKeyboardHeight);
                settleSpring = null;
                animation.cancel();
                finishSettle(false);
            } else {
                updateInset(value);
            }
        });
        spring.addEndListener((animation, canceled, value, velocity) -> {
            if (settleSpring != animation) {
                return;
            }
            settleSpring = null;
            if (canceled || !settling) {
                return;
            }
            updateInset(target);
            finishSettle(shouldHide);
        });
        settleSpring = spring;
        spring.start();
    }

    private void finishSettle(boolean shouldHide) {
        if (!settling) {
            return;
        }
        if (isSystemIme) {
            if (finishingControl) {
                return;
            }
            if (insetsController != null && insetsController.isReady()) {
                finishShowRequested = !shouldHide;
                finishingControl = true;
                insetsController.finish(!shouldHide);
            } else if (cancellationSignal != null) {
                pendingFinish = true;
                pendingFinishShow = !shouldHide;
            } else {
                settling = false;
                settleTargetHide = false;
                if (shouldHide) {
                    insetsStateHolder.finishInteractiveIme(true, 0);
                    AndroidUtilities.hideKeyboard(rootView);
                    ViewCompat.requestApplyInsets(rootView);
                } else {
                    beginTransientZeroImeSuppression(startViewKeyboardHeight);
                    insetsStateHolder.finishInteractiveIme(true, startViewKeyboardHeight);
                }
            }
        } else {
            settling = false;
            settleTargetHide = false;
            if (shouldHide) {
                if (enterView != null) {
                    enterView.hidePopup(true);
                }
                insetsStateHolder.finishInteractiveIme(false, 0);
            } else {
                insetsStateHolder.setInteractiveImeInset(false, 0f);
            }
        }
    }

    private void startFlingSettle(OverScroller scroller, float initialVelocityY) {
        settleScroller = scroller;
        settleFlingStartInset = currentInset;
        flingHandedOff = false;
        if (isInsetBelowRestingBottom(currentInset)) {
            handOffChatFling(initialVelocityY);
        }
        rootView.postOnAnimation(flingSettleStep);
    }

    private void stepFlingSettle() {
        if (!settling || settleScroller == null) {
            return;
        }
        boolean more = settleScroller.computeScrollOffset();
        float nextInset = settleFlingStartInset - settleScroller.getCurrY();
        if (nextInset <= SETTLE_EPSILON_PX || !more) {
            float remainingVelocity = more ? settleScroller.getCurrVelocity() : 0f;
            settleScroller = null;
            updateInset(0f);
            if (!flingHandedOff) {
                handOffChatFling(remainingVelocity);
            }
            finishSettle(true);
            return;
        }
        updateInset(nextInset);
        if (!flingHandedOff && isInsetBelowRestingBottom(nextInset)) {
            handOffChatFling(settleScroller.getCurrVelocity());
        }
        rootView.postOnAnimation(flingSettleStep);
    }

    private void handOffChatFling(float velocityY) {
        flingHandedOff = true;
        if (chatListView != null && velocityY >= minFlingVelocity) {
            chatListView.fling(0, -Math.round(velocityY));
        }
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void cancelSettleAnimation() {
        if (settleSpring != null) {
            SpringAnimation spring = settleSpring;
            settleSpring = null;
            spring.cancel();
        }
        if (settleScroller != null) {
            settleScroller.abortAnimation();
            settleScroller = null;
        }
        flingHandedOff = false;
        rootView.removeCallbacks(flingSettleStep);
    }

    public void cancel() {
        boolean wasHiding = settling && settleTargetHide;
        controlSessionId++;
        startedAboveInput = false;
        dragging = false;
        settling = false;
        settleTargetHide = false;
        needCancelChildren = false;
        ignoreUntilUp = false;
        pendingFinish = false;
        finishingControl = false;
        hideAfterFinish = false;
        finishShowRequested = false;
        reopenRequested = false;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        clearTransientZeroImeSuppression();
        cancelSettleAnimation();
        recycleVelocityTracker();
        boolean finishedSystemImeShow = false;
        WindowInsetsAnimationController controller = insetsController;
        insetsController = null;
        CancellationSignal signal = cancellationSignal;
        cancellationSignal = null;
        if (controller != null && controller.isReady()) {
            controller.finish(!wasHiding);
            finishedSystemImeShow = !wasHiding && isSystemIme;
        } else if (signal != null) {
            signal.cancel();
            if (wasHiding && isSystemIme) {
                AndroidUtilities.hideKeyboard(rootView);
            }
        }
        if (insetsStateHolder.isInteractiveImeActive()) {
            if (wasHiding) {
                if (isSystemIme) {
                    insetsStateHolder.finishInteractiveIme(true, 0);
                    if (rootView.isAttachedToWindow()) {
                        ViewCompat.requestApplyInsets(rootView);
                    }
                } else {
                    if (enterView != null) {
                        enterView.hidePopup(true);
                    }
                    insetsStateHolder.finishInteractiveIme(false, 0);
                }
            } else if (finishedSystemImeShow) {
                if (rootView.isAttachedToWindow()) {
                    beginTransientZeroImeSuppression(startViewKeyboardHeight);
                }
                insetsStateHolder.finishInteractiveIme(true, startViewKeyboardHeight);
            } else {
                insetsStateHolder.setInteractiveImeInset(false, 0f);
                if (isSystemIme && rootView.isAttachedToWindow()) {
                    ViewCompat.requestApplyInsets(rootView);
                }
            }
        }
    }
}
