package org.telegram.ui.Components.ListView;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import org.telegram.ui.Components.RecyclerListView;

public class RecyclerListViewWithOverlayDraw extends RecyclerListView {

    boolean invalidated;
    public RecyclerListViewWithOverlayDraw(Context context) {
        super(context);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        invalidated = false;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof OverlayView) {
                drawOverlayChild(canvas, child);
            }
        }
        super.dispatchDraw(canvas);
    }

    protected void drawOverlayChild(Canvas canvas, View child) {
        canvas.save();
        canvas.translate(child.getX(), child.getY());
        ((OverlayView) child).preDraw(this, canvas);
        canvas.restore();
    }

    @Override
    protected void captureChildren(Canvas canvas, RectF position, long drawingTime) {
        super.captureChildren(canvas, position, drawingTime);
        for (int i = 0, N = getChildCount(); i < N; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof OverlayView)) {
                continue;
            }

            final float left = child.getX();
            final float top = child.getY();
            final float right = left + child.getWidth();
            final float bottom = top + child.getHeight();

            if (!position.intersects(left, top, right, bottom)) {
                continue;
            }

            drawOverlayChild(canvas, child);
        }
    }

    @Override
    public void invalidate() {
        if (invalidated) {
            return;
        }
        super.invalidate();
        invalidated = true;
    }

    public interface OverlayView {
        void preDraw(View view, Canvas canvas);
        float getX();
        float getY();
    }
}
