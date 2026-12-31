/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.util.SparseArray;
import android.view.View;

import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.Objects;
import java.util.function.IntFunction;
import java.util.function.BooleanSupplier;

public final class MediaGridTransition {
    private final IdentityHashMap<View, Motion> motions = new IdentityHashMap<>();
    private OneShotPreDrawListener pending;
    private ValueAnimator animator;
    private float progress = 1f;
    private float previewScale = 1f;
    private float focusX, focusY;
    private RecyclerView activeGrid;
    private IntFunction<Object> currentKeyAt;
    private ValueAnimator settleAnimator;

    public void setFocus(View panel, RecyclerView grid, float x, float y) {
        int[] panelLocation = new int[2];
        int[] gridLocation = new int[2];
        panel.getLocationInWindow(panelLocation);
        grid.getLocationInWindow(gridLocation);
        activeGrid = grid;
        focusX = x + panelLocation[0] - gridLocation[0];
        focusY = y + panelLocation[1] - gridLocation[1];
    }

    public void preview(View grid, float scale) {
        previewScale = scale;
        grid.invalidate();
    }

    public void settlePreview(View grid, boolean animate) {
        if (previewScale == 1f) {
            return;
        }
        if (!animate) {
            preview(grid, 1f);
            return;
        }
        settleAnimator = ValueAnimator.ofFloat(previewScale, 1f);
        settleAnimator.setDuration(190);
        settleAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        settleAnimator.addUpdateListener(value -> preview(grid, (float) value.getAnimatedValue()));
        settleAnimator.start();
    }

    public static final class Visible {
        private final HashMap<Object, SparseArray<Frame>> frames = new HashMap<>();
    }

    private record Frame(View view, Object key, int occurrence, float x, float y, float size) {}
    private record Motion(Object key, float dx, float dy, float scale) {}

    public Visible capture(RecyclerView grid, IntFunction<Object> keyAt, int imageSize) {
        Visible visible = new Visible();
        for (Frame frame : frames(grid, keyAt, imageSize)) {
            SparseArray<Frame> occurrences = visible.frames.get(frame.key);
            if (occurrences == null) {
                occurrences = new SparseArray<>();
                visible.frames.put(frame.key, occurrences);
            }
            Motion motion = motions.get(frame.view);
            float remaining = 1f - progress;
            float x = frame.x, y = frame.y, size = frame.size;
            if (motion != null && Objects.equals(motion.key, frame.key)) {
                x += motion.dx * remaining;
                y += motion.dy * remaining;
                size *= 1f + (motion.scale - 1f) * remaining;
            }
            occurrences.put(frame.occurrence, new Frame(frame.view, frame.key, frame.occurrence,
                    focusX + (x - focusX) * previewScale, focusY + (y - focusY) * previewScale, size * previewScale));
        }
        return visible;
    }

    public void startAfterLayout(RecyclerView grid, Visible before, IntFunction<Object> keyAt, int imageSize,
                                 BooleanSupplier dataUnchanged) {
        if (before.frames.size() == 0 || !grid.isAttachedToWindow()) {
            return;
        }
        RecyclerView.Adapter<?> adapter = grid.getAdapter();
        int width = grid.getWidth();
        int height = grid.getHeight();
        pending = OneShotPreDrawListener.add(grid, () -> {
            pending = null;
            if (grid.getAdapter() != adapter || grid.getWidth() != width || grid.getHeight() != height
                    || grid.hasPendingAdapterUpdates() || !dataUnchanged.getAsBoolean()) {
                return;
            }
            currentKeyAt = keyAt;
            for (Frame frame : frames(grid, keyAt, imageSize)) {
                SparseArray<Frame> occurrences = before.frames.get(frame.key);
                Frame previous = occurrences == null ? null : occurrences.get(frame.occurrence);
                motions.put(frame.view, previous == null ? new Motion(frame.key, 0, 0, 0.84f)
                        : new Motion(frame.key, focusX + (previous.x - focusX) / previewScale - frame.x,
                                focusY + (previous.y - focusY) / previewScale - frame.y,
                                previous.size / (frame.size * previewScale)));
            }
            if (motions.isEmpty()) {
                return;
            }
            progress = 0f;
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(220);
            animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            animator.addUpdateListener(value -> {
                progress = (float) value.getAnimatedValue();
                if (progress >= 1f) {
                    motions.clear();
                }
                grid.invalidate();
            });
            animator.start();
        });
    }

    public boolean isAnimating(RecyclerView grid) {
        return activeGrid == grid && (previewScale != 1f || !motions.isEmpty());
    }

    public void cancel() {
        cancel(activeGrid);
    }

    public void cancel(View grid) {
        if (grid == null || grid != activeGrid) {
            return;
        }
        currentKeyAt = null;
        if (settleAnimator != null) {
            settleAnimator.cancel();
            settleAnimator = null;
        }
        if (previewScale != 1f) {
            preview(grid, 1f);
        }
        if (pending != null) {
            pending.removeListener();
            pending = null;
        }
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        if (!motions.isEmpty()) {
            motions.clear();
            grid.invalidate();
        }
        progress = 1f;
    }

    public int transform(Canvas canvas, View view, float rowY) {
        if (!(view.getParent() instanceof RecyclerView grid) || !isAnimating(grid)) {
            return -1;
        }
        Motion motion = motions.get(view);
        if (motion != null && currentKeyAt != null) {
            int position = grid.getChildAdapterPosition(view);
            if (position == RecyclerView.NO_POSITION || !Objects.equals(motion.key, currentKeyAt.apply(position))) {
                motion = null;
            }
        }
        if (motion == null && previewScale == 1f) {
            return -1;
        }
        int save = canvas.save();
        canvas.translate(0, -rowY);
        if (previewScale != 1f) {
            canvas.scale(previewScale, previewScale, focusX, focusY);
        }
        if (motion != null) {
            float remaining = 1f - progress;
            float scale = 1f + (motion.scale - 1f) * remaining;
            canvas.translate(motion.dx * remaining, motion.dy * remaining);
            canvas.scale(scale, scale, view.getX() + view.getWidth() * 0.5f, view.getY() + view.getHeight() * 0.5f);
        }
        canvas.translate(0, rowY);
        return save;
    }

    private static ArrayList<Frame> frames(RecyclerView grid, IntFunction<Object> keyAt, int imageSize) {
        SparseArray<View> views = new SparseArray<>();
        for (int i = 0; i < grid.getChildCount(); i++) {
            View view = grid.getChildAt(i);
            int position = grid.getChildAdapterPosition(view);
            if (position != RecyclerView.NO_POSITION
                    && view.getWidth() > 0 && view.getHeight() > 0) {
                views.put(position, view);
            }
        }
        ArrayList<Frame> frames = new ArrayList<>(views.size());
        if (views.size() == 0) {
            return frames;
        }
        HashMap<Object, Integer> occurrences = new HashMap<>();
        for (int position = 0, last = views.keyAt(views.size() - 1); position <= last; position++) {
            Object key = keyAt.apply(position);
            if (key == null) {
                continue;
            }
            int occurrence = occurrences.getOrDefault(key, 0);
            occurrences.put(key, occurrence + 1);
            View view = views.get(position);
            if (view != null) {
                frames.add(new Frame(view, key, occurrence, view.getX() + view.getWidth() * 0.5f,
                        view.getY() + view.getHeight() * 0.5f, Math.min(imageSize, Math.min(view.getWidth(), view.getHeight()))));
            }
        }
        return frames;
    }
}
