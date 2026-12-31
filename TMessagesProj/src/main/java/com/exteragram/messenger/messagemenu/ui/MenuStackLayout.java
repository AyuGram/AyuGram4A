/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.exteragram.messenger.messagemenu.appearance.MessageMenuStyleHelper;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.GradientClip;

class MenuStackLayout extends LinearLayout {
    private static final int MIN_PRIMARY_MENU_HEIGHT_DP = 64;
    private static final int MIN_BOTTOM_CARDS_VIEWPORT_DP = 48;
    private static final int BOTTOM_VIEWPORT_FADE_HEIGHT_DP = 16;

    private final View primaryMenuView;
    private float cardAlpha = 1f;

    private final ScrollView bottomViewport;
    private final LinearLayout bottomColumn;
    @Nullable
    private View topCard;
    private boolean bottomScrollable;
    private int maxStackWidth;
    private int maxStackHeight;
    private int maxSubmenuHeight;
    private int lastCardWidth;
    private int lastTopHeight;
    private int lastBottomHeight;
    private int lastBottomViewportHeight;
    private int lastMinimumControlsHeight;
    private int lastNaturalWidth;
    private int lastNaturalHeight;
    private boolean inMeasureStack;
    @Nullable
    private Runnable onNaturalSizeChanged;

    MenuStackLayout(@NonNull Context context, @NonNull View primaryMenuView) {
        super(context);
        this.primaryMenuView = primaryMenuView;
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);

        bottomViewport = new ScrollView(context) {
            private final GradientClip gradientClip = new GradientClip();
            private final RectF fadeRect = new RectF();

            @Override
            public boolean onInterceptTouchEvent(MotionEvent event) {
                return bottomScrollable && super.onInterceptTouchEvent(event);
            }

            @Override
            public boolean onTouchEvent(MotionEvent event) {
                return bottomScrollable && super.onTouchEvent(event);
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (!bottomScrollable) {
                    super.dispatchDraw(canvas);
                    return;
                }
                final int scrollX = getScrollX();
                final int scrollY = getScrollY();
                final int width = getWidth();
                final int height = getHeight();
                final int fadeH = Math.min(dp(BOTTOM_VIEWPORT_FADE_HEIGHT_DP), height / 4);
                final int maxScroll = Math.max(0, bottomColumn.getHeight() - height);
                final float topAlpha = fadeH > 0 ? Utilities.clamp01(scrollY / (float) fadeH) : 0f;
                final float bottomAlpha = fadeH > 0 ? Utilities.clamp01((maxScroll - scrollY) / (float) fadeH) : 0f;
                final boolean needFade = (topAlpha > 0.001f || bottomAlpha > 0.001f) && width > 0 && height > 0;
                final int save = needFade
                        ? canvas.saveLayer(scrollX, scrollY, scrollX + width, scrollY + height, null)
                        : canvas.save();
                if (!needFade) {
                    canvas.clipRect(scrollX, scrollY, scrollX + width, scrollY + height);
                }
                super.dispatchDraw(canvas);
                if (needFade) {
                    if (topAlpha > 0.001f) {
                        fadeRect.set(scrollX, scrollY, scrollX + width, scrollY + fadeH);
                        gradientClip.draw(canvas, fadeRect, GradientClip.TOP, topAlpha);
                    }
                    if (bottomAlpha > 0.001f) {
                        fadeRect.set(scrollX, scrollY + height - fadeH, scrollX + width, scrollY + height);
                        gradientClip.draw(canvas, fadeRect, GradientClip.BOTTOM, bottomAlpha);
                    }
                }
                canvas.restoreToCount(save);
            }
        };
        bottomViewport.setFocusable(false);
        bottomViewport.setOverScrollMode(OVER_SCROLL_NEVER);
        bottomViewport.setClipChildren(false);
        bottomViewport.setClipToPadding(false);

        bottomColumn = new LinearLayout(context);
        bottomColumn.setOrientation(VERTICAL);
        bottomColumn.setClipChildren(false);
        bottomColumn.setClipToPadding(false);
        bottomViewport.addView(bottomColumn, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    void addTopCard(View card) {
        topCard = card;
        addView(card, 0, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        if (primaryMenuView.getLayoutParams() instanceof LayoutParams lp) {
            lp.topMargin = -dp(MessageMenuStyleHelper.SURFACE_PADDING_DP);
        }
    }

    float getPrimaryMenuTopOffset(float swipeBackProgress) {
        return lastTopHeight * (1f - Utilities.clamp01(swipeBackProgress));
    }

    void addBottomCard(View card) {
        final LayoutParams params = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT);
        params.topMargin = -dp(MessageMenuStyleHelper.SURFACE_PADDING_DP);
        if (bottomViewport.getParent() == null) {
            addView(bottomViewport, params);
            bottomColumn.addView(card, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        } else {
            bottomColumn.addView(card, params);
        }
    }

    void updateBottomCards(float swipeBackProgress) {
        final boolean hasTop = topCard != null && topCard.getParent() == this;
        final boolean hasBottom = bottomViewport.getParent() == this;
        if (!hasTop && !hasBottom) {
            return;
        }
        cardAlpha = 1f - swipeBackProgress;
        final ActionBarPopupWindow.ActionBarPopupWindowLayout popup = (ActionBarPopupWindow.ActionBarPopupWindowLayout) primaryMenuView;
        final PopupSwipeBackLayout swipeBack = popup.getSwipeBack();
        float offsetX = 0f;
        final int extraWidth = getMeasuredWidth() - lastCardWidth;
        if (extraWidth > 0 && swipeBack != null && swipeBack.getChildCount() > 0) {
            if (swipeBack.stickToRight) {
                offsetX = extraWidth;
            } else if (swipeBack.stickToCenterHorizontal) {
                offsetX = extraWidth * 0.5f;
            }
        }
        final float primaryShiftY = hasTop ? -lastTopHeight * swipeBackProgress : 0f;
        if (hasTop) {
            topCard.setTranslationX(offsetX);
            topCard.setAlpha(cardAlpha);
            topCard.setVisibility(lastTopHeight > 0 && cardAlpha > 0.01f ? VISIBLE : INVISIBLE);
            primaryMenuView.setTranslationY(primaryShiftY);
        }
        if (hasBottom) {
            bottomViewport.setTranslationX(offsetX);
            bottomViewport.setTranslationY(primaryShiftY + popup.getVisibleHeight() - popup.getMeasuredHeight());
            bottomViewport.setVisibility(lastBottomViewportHeight > 0 && cardAlpha > 0.01f ? VISIBLE : INVISIBLE);
            for (int i = 0; i < bottomColumn.getChildCount(); i++) {
                final View card = bottomColumn.getChildAt(i);
                card.setAlpha(cardAlpha);
                card.setVisibility(card.getMeasuredHeight() > 0 && cardAlpha > 0.01f ? VISIBLE : INVISIBLE);
            }
        }
    }

    void setOnNaturalSizeChanged(@Nullable Runnable listener) {
        onNaturalSizeChanged = listener;
    }

    void measureStack(int width, int height, int submenuHeight) {
        if (maxStackWidth != width || maxStackHeight != height || maxSubmenuHeight != submenuHeight) {
            maxStackWidth = width;
            maxStackHeight = height;
            maxSubmenuHeight = submenuHeight;
            forceLayout();
        }
        inMeasureStack = true;
        try {
            measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(submenuHeight, submenuHeight > 0 ? MeasureSpec.AT_MOST : MeasureSpec.UNSPECIFIED));
        } finally {
            inMeasureStack = false;
        }
    }

    int getCardWidth() {
        return lastCardWidth > 0 ? lastCardWidth : getMeasuredWidth();
    }

    int getMinimumControlsHeight() {
        return lastMinimumControlsHeight;
    }

    int getVisibleStackHeight() {
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
            final ActionBarPopupWindow.ActionBarPopupWindowLayout p = (ActionBarPopupWindow.ActionBarPopupWindowLayout) primaryMenuView;
            if (p.getSwipeBack() != null && p.getSwipeBack().getChildCount() > 0) {
                final int baseH = p.getSwipeBack().getChildAt(0).getMeasuredHeight() + p.getPaddingTop() + p.getPaddingBottom();
                if (baseH > 0) {
                    return lastTopHeight + Math.min(p.getMeasuredHeight(), baseH) + lastBottomHeight;
                }
            }
        }
        return getMeasuredHeight();
    }

    boolean isInsideVisibleCard(float x, float y) {
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup) {
            final int pw = primaryMenuView.getMeasuredWidth();
            final int ph = primaryMenuView.getMeasuredHeight();
            if (pw > 0 && ph > 0) {
                final float visW = pw * popup.getBackScaleX();
                final float visH = ph * popup.getBackScaleY();
                final PopupSwipeBackLayout swipeBack = popup.getSwipeBack();
                final float visLeft;
                if (swipeBack != null && swipeBack.stickToRight) {
                    visLeft = pw - visW;
                } else if (swipeBack != null && swipeBack.stickToCenterHorizontal) {
                    visLeft = (pw - visW) * 0.5f;
                } else {
                    visLeft = 0f;
                }
                final float baseLeft = primaryMenuView.getLeft() + primaryMenuView.getTranslationX() + visLeft;
                final float baseTop = primaryMenuView.getTop() + primaryMenuView.getTranslationY();
                if (x >= baseLeft + popup.getPaddingLeft()
                        && x <= baseLeft + visW - popup.getPaddingRight()
                        && y >= baseTop + popup.getPaddingTop()
                        && y <= baseTop + visH - popup.getPaddingBottom()) {
                    return true;
                }
            }
        } else if (x >= primaryMenuView.getLeft() && x <= primaryMenuView.getRight()
                && y >= primaryMenuView.getTop() && y <= primaryMenuView.getBottom()) {
            return true;
        }
        if (topCard != null && topCard.getParent() == this && topCard.getVisibility() == VISIBLE && lastTopHeight > 0) {
            final float tx = topCard.getLeft() + topCard.getTranslationX();
            final float ty = topCard.getTop() + topCard.getTranslationY();
            final int padL = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingLeft() : 0;
            final int padR = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingRight() : 0;
            final int padT = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingTop() : 0;
            final int padB = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingBottom() : 0;
            if (x >= tx + padL && x <= tx + topCard.getWidth() - padR
                    && y >= ty + padT && y <= ty + topCard.getHeight() - padB) {
                return true;
            }
        }
        if (bottomViewport.getParent() == this && bottomViewport.getVisibility() == VISIBLE && lastBottomViewportHeight > 0) {
            final float bx = bottomViewport.getLeft() + bottomViewport.getTranslationX();
            final float by = bottomViewport.getTop() + bottomViewport.getTranslationY();
            final int padL = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingLeft() : 0;
            final int padR = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingRight() : 0;
            final int padB = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup ? popup.getPaddingBottom() : 0;
            if (x >= bx + padL && x <= bx + bottomViewport.getWidth() - padR
                    && y >= by && y <= by + bottomViewport.getHeight() - padB) {
                return true;
            }
        }
        return false;
    }

    boolean canScrollContentVertically(float x, float y, int direction) {
        if (topCard != null && topCard.getParent() == this && topCard.getVisibility() == VISIBLE && lastTopHeight > 0) {
            final float tx = topCard.getLeft() + topCard.getTranslationX();
            final float ty = topCard.getTop() + topCard.getTranslationY();
            if (x >= tx && x <= tx + topCard.getWidth()
                    && y >= ty && y <= ty + topCard.getHeight()) {
                return false;
            }
        }
        if (bottomViewport.getParent() == this && bottomViewport.getVisibility() == VISIBLE && lastBottomViewportHeight > 0) {
            final float bx = bottomViewport.getLeft() + bottomViewport.getTranslationX();
            final float by = bottomViewport.getTop() + bottomViewport.getTranslationY();
            if (x >= bx && x <= bx + bottomViewport.getWidth()
                    && y >= by && y <= by + bottomViewport.getHeight()) {
                return bottomScrollable && bottomViewport.canScrollVertically(direction);
            }
        }
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup) {
            final PopupSwipeBackLayout swipeBack = popup.getSwipeBack();
            final View page = swipeBack != null && swipeBack.getChildCount() > 0
                    ? swipeBack.getChildAt(0)
                    : popup.getChildCount() > 0 ? popup.getChildAt(0) : null;
            return page != null && page.canScrollVertically(direction);
        }
        return false;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && !isInsideVisibleCard(ev.getX(), ev.getY())) {
            return false;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int rawMaxW = MeasureSpec.getSize(widthMeasureSpec);
        final int maxW = maxStackWidth > 0 ? Math.min(rawMaxW > 0 ? rawMaxW : maxStackWidth, maxStackWidth) : rawMaxW;
        final int effectiveMaxH = maxStackHeight;

        final ActionBarPopupWindow.ActionBarPopupWindowLayout popup = primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout
                ? (ActionBarPopupWindow.ActionBarPopupWindowLayout) primaryMenuView
                : null;
        final PopupSwipeBackLayout swipeBack = popup != null ? popup.getSwipeBack() : null;
        final View mainPage = swipeBack != null && swipeBack.getChildCount() > 0 ? swipeBack.getChildAt(0) : null;
        if (mainPage != null) {
            final ViewGroup.LayoutParams mainLp = mainPage.getLayoutParams();
            if (mainLp != null && mainLp.height != LayoutHelper.WRAP_CONTENT) {
                mainLp.height = LayoutHelper.WRAP_CONTENT;
                forceMeasurePrimary(popup, swipeBack, mainPage);
            }
        }

        final int wSpec = MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST);
        final int submenuCap = maxSubmenuHeight > 0 ? Math.max(effectiveMaxH, maxSubmenuHeight) : effectiveMaxH;
        final int initialHSpec = submenuCap > 0
                ? MeasureSpec.makeMeasureSpec(submenuCap, MeasureSpec.AT_MOST)
                : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        primaryMenuView.measure(wSpec, initialHSpec);
        clampSubmenuPages(popup, swipeBack, submenuCap);

        int cardWidth = primaryMenuView.getMeasuredWidth();
        int basePrimaryH = primaryMenuView.getMeasuredHeight();
        if (popup != null && mainPage != null) {
            final int baseW = mainPage.getMeasuredWidth() + popup.getPaddingLeft() + popup.getPaddingRight();
            if (baseW > 0 && baseW <= cardWidth) {
                cardWidth = baseW;
            }
            final int baseH = mainPage.getMeasuredHeight() + popup.getPaddingTop() + popup.getPaddingBottom();
            if (baseH > 0) {
                basePrimaryH = Math.min(primaryMenuView.getMeasuredHeight(), baseH);
            }
        }
        lastCardWidth = cardWidth;

        final int overlap = dp(MessageMenuStyleHelper.SURFACE_PADDING_DP);
        final int exactCardWSpec = MeasureSpec.makeMeasureSpec(Math.max(1, cardWidth), MeasureSpec.EXACTLY);
        int topHeight = 0;
        if (topCard != null && topCard.getParent() == this) {
            final LinearLayout.LayoutParams topParams = (LinearLayout.LayoutParams) topCard.getLayoutParams();
            topParams.width = cardWidth;
            topCard.measure(exactCardWSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            topHeight = Math.max(0, topCard.getMeasuredHeight() - overlap);
            if (primaryMenuView.getLayoutParams() instanceof LinearLayout.LayoutParams primaryLp) {
                primaryLp.topMargin = topHeight > 0 ? -overlap : 0;
            }
        }
        lastTopHeight = topHeight;

        int bottomNaturalHeight = 0;
        for (int i = 0, count = bottomColumn.getChildCount(); i < count; i++) {
            final View card = bottomColumn.getChildAt(i);
            final LinearLayout.LayoutParams cardParams = (LinearLayout.LayoutParams) card.getLayoutParams();
            cardParams.width = cardWidth;
            card.measure(exactCardWSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            bottomNaturalHeight += card.getMeasuredHeight() + cardParams.topMargin;
        }
        final int bottomHeight = Math.max(0, bottomNaturalHeight - overlap);
        final int naturalStackHeight = topHeight + basePrimaryH + bottomHeight;
        final boolean naturalChanged = lastNaturalWidth != cardWidth || lastNaturalHeight != naturalStackHeight;
        lastNaturalWidth = cardWidth;
        lastNaturalHeight = naturalStackHeight;
        final int minPrimaryHeight = Math.min(basePrimaryH, dp(MIN_PRIMARY_MENU_HEIGHT_DP));
        lastMinimumControlsHeight = topHeight + minPrimaryHeight + Math.min(bottomHeight, dp(MIN_BOTTOM_CARDS_VIEWPORT_DP));
        lastBottomHeight = effectiveMaxH > 0 ? Math.min(bottomHeight, Math.max(0, effectiveMaxH - topHeight - minPrimaryHeight)) : bottomHeight;

        if (effectiveMaxH > 0 && topHeight + basePrimaryH + lastBottomHeight > effectiveMaxH) {
            final int cappedPrimaryH = Math.max(1, effectiveMaxH - topHeight - lastBottomHeight);
            if (popup != null && mainPage != null && mainPage.getLayoutParams() != null) {
                final int innerCap = Math.max(1, cappedPrimaryH - popup.getPaddingTop() - popup.getPaddingBottom());
                mainPage.getLayoutParams().height = innerCap;
                forceMeasurePrimary(popup, swipeBack, mainPage);
                primaryMenuView.measure(wSpec, initialHSpec);
                clampSubmenuPages(popup, swipeBack, submenuCap);
            } else {
                primaryMenuView.measure(wSpec, MeasureSpec.makeMeasureSpec(cappedPrimaryH, MeasureSpec.AT_MOST));
            }
        }

        final int finalW = Math.max(primaryMenuView.getMeasuredWidth(), cardWidth);
        if (bottomViewport.getParent() == this) {
            final int viewportHeight = lastBottomHeight > 0 ? lastBottomHeight + overlap : 0;
            lastBottomViewportHeight = viewportHeight;
            final LinearLayout.LayoutParams vpLp = (LinearLayout.LayoutParams) bottomViewport.getLayoutParams();
            vpLp.width = cardWidth;
            vpLp.topMargin = viewportHeight > 0 ? -overlap : 0;
            bottomScrollable = viewportHeight > 0 && viewportHeight < bottomNaturalHeight;
            bottomViewport.setVerticalScrollBarEnabled(bottomScrollable);
            bottomViewport.setVisibility(viewportHeight > 0 && cardAlpha > 0.01f ? View.VISIBLE : View.INVISIBLE);
            bottomViewport.measure(
                    exactCardWSpec,
                    MeasureSpec.makeMeasureSpec(viewportHeight, MeasureSpec.EXACTLY)
            );
        } else {
            lastBottomViewportHeight = 0;
        }
        setMeasuredDimension(finalW, topHeight + primaryMenuView.getMeasuredHeight() + lastBottomHeight);
        if (!inMeasureStack && naturalChanged && onNaturalSizeChanged != null) {
            onNaturalSizeChanged.run();
        }
    }

    private static void forceMeasurePrimary(@NonNull View popup, @NonNull PopupSwipeBackLayout swipeBack, @NonNull View mainPage) {
        mainPage.forceLayout();
        swipeBack.forceLayout();
        popup.forceLayout();
    }

    private void clampSubmenuPages(@Nullable ActionBarPopupWindow.ActionBarPopupWindowLayout popup, @Nullable PopupSwipeBackLayout swipeBack, int submenuCap) {
        if (popup == null || swipeBack == null || maxSubmenuHeight <= 0 || submenuCap <= maxSubmenuHeight) {
            return;
        }
        final int pageHeight = Math.max(1, maxSubmenuHeight - popup.getPaddingTop() - popup.getPaddingBottom());
        for (int i = 1; i < swipeBack.getChildCount(); i++) {
            final View page = swipeBack.getChildAt(i);
            if (page.getMeasuredHeight() > pageHeight) {
                page.measure(MeasureSpec.makeMeasureSpec(page.getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(pageHeight, MeasureSpec.AT_MOST));
            }
        }
    }
}
