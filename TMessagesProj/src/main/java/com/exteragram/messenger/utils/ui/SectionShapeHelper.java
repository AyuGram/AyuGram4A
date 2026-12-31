/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.IdentityHashMap;

import static org.telegram.messenger.AndroidUtilities.dp;

public final class SectionShapeHelper {
    private final IdentityHashMap<View, Shape> shapes = new IdentityHashMap<>();
    private final ArrayList<Shape> rows = new ArrayList<>();

    public static final class DragBackground extends GradientDrawable {
        private final float[] radii = new float[8];

        public DragBackground(int color) {
            setColor(color);
        }

        public void update(Shape shape) {
            if (radii[0] == shape.topRadius && radii[4] == shape.bottomRadius) return;
            radii[0] = radii[1] = radii[2] = radii[3] = shape.topRadius;
            radii[4] = radii[5] = radii[6] = radii[7] = shape.bottomRadius;
            setCornerRadii(radii);
        }
    }

    public static final class Shape {
        private final AnimatedFloat top;
        private final AnimatedFloat bottom;
        public float topRadius, bottomRadius;
        public float visibleTop, visibleBottom;
        private final RectF bounds = new RectF();
        private float alpha;
        private Shape group;

        public Shape clipToGroup(Canvas canvas, RectF rect) {
            if (group == null) return this;
            canvas.clipRect(rect);
            if (rect.top >= group.bounds.top + group.topRadius && rect.bottom <= group.bounds.bottom - group.bottomRadius) return null;
            rect.set(group.bounds);
            return group;
        }

        private Shape(View parent) {
            top = new AnimatedFloat(parent, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
            bottom = new AnimatedFloat(parent, 220, CubicBezierInterpolator.EASE_OUT_QUINT);
        }
    }

    public void addRow(Shape shape, RectF rect, float alpha) {
        shape.bounds.set(rect);
        shape.alpha = alpha;
        int i = rows.size();
        while (i > 0 && rows.get(i - 1).bounds.top > rect.top) i--;
        rows.add(i, shape);
    }

    public void drawGroups(Canvas canvas, float radius, Utilities.Callback5<Canvas, RectF, Float, Float, Float> drawer) {
        int i = 0;
        while (i < rows.size()) {
            Shape group = rows.get(i++);
            group.group = group;
            float alpha = group.alpha;
            Shape last = group;
            while (i < rows.size()) {
                Shape next = rows.get(i);
                if (next.bounds.top > group.bounds.bottom + 1.5f || next.bounds.left != group.bounds.left || next.bounds.right != group.bounds.right) break;
                next.group = group;
                if (next.bounds.bottom > group.bounds.bottom) {
                    group.bounds.bottom = next.bounds.bottom;
                    last = next;
                }
                alpha = Math.max(alpha, next.alpha);
                i++;
            }
            if (group.alpha < 1f) group.topRadius = radius;
            group.bottomRadius = last.alpha < 1f ? radius : last.bottomRadius;
            drawer.run(canvas, group.bounds, group.topRadius, group.bottomRadius, alpha);
        }
        rows.clear();
    }

    public void detach(View child) {
        shapes.remove(child);
    }

    public Shape get(View child) {
        return shapes.get(child);
    }

    public Shape update(RecyclerListView list, View child, float radius, boolean above, boolean below, int gap, Utilities.CallbackReturn<View, Boolean> isSection) {
        Shape shape = shapes.get(child);
        boolean initial = shape == null;
        if (initial) {
            shape = new Shape(list);
            shapes.put(child, shape);
        }
        RecyclerView.ViewHolder holder = list.getChildViewHolder(child);
        boolean removed = holder.isRemoved();
        if (initial || !removed) {
            float outer = !above && !below && RecyclerListView.isRoundSectionView(child) ? child.getHeight() / 2f : radius;
            float inner = gap == 0 ? 0 : Math.min(radius, dp(4));
            shape.topRadius = shape.top.set(above ? inner : outer);
            shape.bottomRadius = shape.bottom.set(below ? inner : outer);
        }
        shape.group = null;
        shape.visibleTop = Float.NEGATIVE_INFINITY;
        shape.visibleBottom = Float.POSITIVE_INFINITY;
        if (list.isAnimating() && child.getAlpha() < 1f) {
            int position = holder.getLayoutPosition();
            for (int i = 0; i < list.getChildCount(); i++) {
                View other = list.getChildAt(i);
                if (other == child || other.getVisibility() != View.VISIBLE || other.getAlpha() < 1f) continue;
                if (other.getTranslationY() == 0 && !removed) continue;
                int otherPosition = list.getChildAdapterPosition(other);
                if (otherPosition == RecyclerView.NO_POSITION) continue;
                int otherGap = gap != 0 && isSection != null && isSection.run(other) ? gap : 0;
                if (otherPosition <= position) {
                    shape.visibleTop = Math.max(shape.visibleTop, RecyclerListView.bottom(other) + otherGap);
                } else {
                    shape.visibleBottom = Math.min(shape.visibleBottom, RecyclerListView.top(other) - otherGap);
                }
            }
        }
        return shape;
    }
}
