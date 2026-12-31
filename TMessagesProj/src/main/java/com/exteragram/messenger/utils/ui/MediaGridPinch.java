/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.view.MotionEvent;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

public final class MediaGridPinch {
    private static final float STEP_RATIO = 1.4f;
    private static final float SETTLE_THRESHOLD = 0.30f;
    private static final int[] CELL_WIDTHS_DP = {90, 72, 56};
    private static final int[] ROW_HEIGHTS_DP = {100, 82, 64};
    private static final int[] IMAGE_SIZES_DP = {84, 66, 50};

    public interface Host {
        boolean isItem(float x, float y);
        boolean begin(MotionEvent event, float x, float y);
        void move(float travel);
        void finish(float travel, boolean cancelled);
    }

    private boolean candidate;
    private boolean owned;
    private boolean lifted, cancelled;
    private float downX, downY, initialSpan;
    private int firstPointer, secondPointer;
    private float travel;

    static float travelForRatio(float ratio) {
        return (float) (-Math.log(Math.max(0.01f, ratio)) / Math.log(STEP_RATIO));
    }

    public static int previewLevel(int level, float desired) {
        float remaining = desired - level;
        int completed = (int) (Math.abs(remaining) + 0.0001f);
        return clampLevel(level + (remaining < 0 ? -completed : completed));
    }

    public static int settledLevel(int level, float desired) {
        level = previewLevel(level, desired);
        float remaining = desired - level;
        return Math.abs(remaining) >= SETTLE_THRESHOLD - 0.0001f
                ? clampLevel(level + (remaining < 0 ? -1 : 1)) : level;
    }

    public static float previewScale(int level, float desired, IntUnaryOperator sizeAt) {
        float remaining = desired - level;
        int adjacent = clampLevel(level + (remaining < 0 ? -1 : 1));
        return (float) Math.pow((float) sizeAt.applyAsInt(adjacent) / sizeAt.applyAsInt(level),
                Math.min(1f, Math.abs(remaining)));
    }

    private static int clampLevel(int level) {
        return Math.max(0, Math.min(CELL_WIDTHS_DP.length - 1, level));
    }

    public static int cellWidthDp(int level) {
        return CELL_WIDTHS_DP[level];
    }

    public static int rowHeightDp(int level) {
        return ROW_HEIGHTS_DP[level];
    }

    public static int imageSizeDp(int level) {
        return IMAGE_SIZES_DP[level];
    }

    public void reset() {
        candidate = owned = lifted = cancelled = false;
        travel = 0f;
    }

    public boolean onTouch(MotionEvent event, int slop, Host host) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            downX = event.getX();
            downY = event.getY();
            candidate = host.isItem(downX, downY);
            return false;
        }
        if (!owned) {
            if (!candidate) {
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) {
                    candidate = false;
                }
            } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                candidate = false;
                if (event.getPointerCount() != 2 || !host.isItem(event.getX(1), event.getY(1))
                        || !host.isItem(event.getX(0), event.getY(0))) {
                    return false;
                }
                initialSpan = span(event, 0, 1);
                final float startFocusX = (event.getX(0) + event.getX(1)) / 2f;
                final float startFocusY = (event.getY(0) + event.getY(1)) / 2f;
                if (initialSpan < slop || !host.begin(event, startFocusX, startFocusY)) {
                    return false;
                }
                firstPointer = event.getPointerId(0);
                secondPointer = event.getPointerId(1);
                owned = true;
                return true;
            } else {
                candidate = false;
            }
            return false;
        }

        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            host.finish(travel, action == MotionEvent.ACTION_CANCEL || cancelled || !lifted);
            reset();
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            lifted = true;
            cancelled = true;
        } else if (!lifted && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_POINTER_UP)) {
            final int i = event.findPointerIndex(firstPointer);
            final int j = event.findPointerIndex(secondPointer);
            lifted = action == MotionEvent.ACTION_POINTER_UP;
            if (i >= 0 && j >= 0 && event.getPointerCount() == 2) {
                travel = travelForRatio(span(event, i, j) / initialSpan);
                host.move(travel);
            } else {
                cancelled = true;
                lifted = true;
            }
        }
        return true;
    }

    public static View findItem(View panel, RecyclerView grid, float x, float y, boolean nearest,
                                   int bottomInset, View search, View tabs, View controls, Predicate<View> isItem) {
        int[] panelLocation = new int[2];
        int[] viewLocation = new int[2];
        panel.getLocationInWindow(panelLocation);
        float windowX = x + panelLocation[0], windowY = y + panelLocation[1];
        if (y >= panel.getHeight() - bottomInset
                || isInsidePinchOverlay(search, windowX, windowY, viewLocation)
                || isInsidePinchOverlay(tabs, windowX, windowY, viewLocation)
                || isInsidePinchOverlay(controls, windowX, windowY, viewLocation)) {
            return null;
        }
        grid.getLocationInWindow(viewLocation);
        float gridX = windowX - viewLocation[0], gridY = windowY - viewLocation[1];
        if (gridX < 0 || gridX >= grid.getWidth() || gridY < 0 || gridY >= grid.getHeight()) {
            return null;
        }
        View child = grid.findChildViewUnder(gridX, gridY);
        if (child != null && isItem.test(child)) {
            return child;
        }
        if (!nearest) {
            return null;
        }
        View best = null;
        double minDistance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < grid.getChildCount(); i++) {
            View item = grid.getChildAt(i);
            if (isItem.test(item)) {
                double distance = Math.hypot(gridX - item.getX() - item.getWidth() / 2f,
                        gridY - item.getY() - item.getHeight() / 2f);
                if (distance < minDistance) {
                    best = item;
                    minDistance = distance;
                }
            }
        }
        return best;
    }

    private static boolean isInsidePinchOverlay(View view, float x, float y, int[] location) {
        if (view == null || !view.isShown() || view.getAlpha() == 0f) {
            return false;
        }
        view.getLocationInWindow(location);
        return x >= location[0] && x < location[0] + view.getWidth()
                && y >= location[1] && y < location[1] + view.getHeight();
    }

    public static final class Anchor {
        private final Object key;
        private final int occurrence, fallback;
        public final int offset;

        private Anchor(Object key, int occurrence, int fallback, int offset) {
            this.key = key;
            this.occurrence = occurrence;
            this.fallback = fallback;
            this.offset = offset;
        }

        public static Anchor capture(IntFunction<Object> keyAt, int position, int offset) {
            Object key = keyAt.apply(position);
            if (key == null) {
                return null;
            }
            int occurrence = 0;
            for (int i = 0; i < position; i++) {
                if (Objects.equals(key, keyAt.apply(i))) {
                    occurrence++;
                }
            }
            return new Anchor(key, occurrence, position, offset);
        }

        public int findIn(IntFunction<Object> keyAt, int count) {
            int remaining = occurrence;
            for (int i = 0; i < count; i++) {
                if (Objects.equals(key, keyAt.apply(i)) && remaining-- == 0) {
                    return i;
                }
            }
            for (int i = Math.min(fallback, count - 1); i >= 0; i--) {
                if (keyAt.apply(i) != null) {
                    return i;
                }
            }
            return RecyclerView.NO_POSITION;
        }
    }

    private static float span(MotionEvent event, int i, int j) {
        return (float) Math.hypot(event.getX(i) - event.getX(j), event.getY(i) - event.getY(j));
    }
}
