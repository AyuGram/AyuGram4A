/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public final class SheetTouchUiHelper {

    public interface Dispatcher {
        boolean dispatchTouchEvent(MotionEvent ev);
    }

    private final int touchSlop;
    private final int[] location = new int[2];

    private boolean trackingOutsideTap;
    private boolean outsideTapMoved;
    private float outsideTapX, outsideTapY;

    @Nullable
    private MotionEvent heldEdgeDown;
    private boolean heldEdgeDownMoved;
    @Nullable
    private Dispatcher heldDispatcher;
    @Nullable
    private View heldRoot;
    private final Runnable releaseHeldEdgeDown = () -> {
        if (heldEdgeDown != null && !heldEdgeDownMoved) {
            dispatchHeldEdgeDown();
        }
    };

    public SheetTouchUiHelper(@NonNull Context context) {
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void startOutsideTap(@NonNull MotionEvent ev) {
        trackingOutsideTap = true;
        outsideTapMoved = ev.getActionMasked() == MotionEvent.ACTION_MOVE;
        outsideTapX = ev.getX();
        outsideTapY = ev.getY();
    }

    public boolean isTrackingOutsideTap() {
        return trackingOutsideTap;
    }

    public boolean onOutsideTapEvent(@Nullable MotionEvent ev) {
        final int action = ev == null ? MotionEvent.ACTION_CANCEL : ev.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) {
            if (!outsideTapMoved && Math.hypot(ev.getX() - outsideTapX, ev.getY() - outsideTapY) > touchSlop) {
                outsideTapMoved = true;
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            outsideTapMoved = true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            final boolean tap = action == MotionEvent.ACTION_UP && !outsideTapMoved;
            trackingOutsideTap = false;
            outsideTapMoved = false;
            return tap;
        }
        return false;
    }

    public boolean dispatchTouchEvent(@NonNull View root, @NonNull MotionEvent ev, boolean enabled, @NonNull Dispatcher dispatcher) {
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dropHeldEdgeDown();
            if (enabled && isInSystemGestureEdge(root, ev)) {
                heldEdgeDown = MotionEvent.obtain(ev);
                heldDispatcher = dispatcher;
                heldRoot = root;
                root.postDelayed(releaseHeldEdgeDown, ViewConfiguration.getTapTimeout());
                return true;
            }
        } else if (heldEdgeDown != null) {
            if (action == MotionEvent.ACTION_CANCEL) {
                dropHeldEdgeDown();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                final float dx = ev.getX() - heldEdgeDown.getX();
                final float dy = ev.getY() - heldEdgeDown.getY();
                if (!heldEdgeDownMoved && Math.hypot(dx, dy) > touchSlop) {
                    heldEdgeDownMoved = true;
                    root.removeCallbacks(releaseHeldEdgeDown);
                    if (Math.abs(dy) > Math.abs(dx)) {
                        dispatchHeldEdgeDown();
                        return dispatcher.dispatchTouchEvent(ev);
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP && heldEdgeDownMoved) {
                dropHeldEdgeDown();
                return true;
            }
            dispatchHeldEdgeDown();
        }
        return dispatcher.dispatchTouchEvent(ev);
    }

    public void reset() {
        trackingOutsideTap = false;
        outsideTapMoved = false;
        dropHeldEdgeDown();
    }

    private boolean isInSystemGestureEdge(View root, MotionEvent ev) {
        final WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(root);
        if (insets == null) {
            return false;
        }
        final Insets gestureInsets = insets.getInsets(WindowInsetsCompat.Type.systemGestures());
        if (gestureInsets.left == 0 && gestureInsets.right == 0) {
            return false;
        }
        root.getLocationInWindow(location);
        final float x = location[0] + ev.getX();
        return x < gestureInsets.left || x > root.getRootView().getWidth() - gestureInsets.right;
    }

    private void dispatchHeldEdgeDown() {
        final MotionEvent down = heldEdgeDown;
        final Dispatcher dispatcher = heldDispatcher;
        clearHeldEdgeDown();
        if (down != null) {
            if (dispatcher != null) {
                dispatcher.dispatchTouchEvent(down);
            }
            down.recycle();
        }
    }

    private void dropHeldEdgeDown() {
        final MotionEvent down = heldEdgeDown;
        clearHeldEdgeDown();
        if (down != null) {
            down.recycle();
        }
    }

    private void clearHeldEdgeDown() {
        if (heldRoot != null) {
            heldRoot.removeCallbacks(releaseHeldEdgeDown);
        }
        heldEdgeDown = null;
        heldEdgeDownMoved = false;
        heldDispatcher = null;
        heldRoot = null;
    }
}
