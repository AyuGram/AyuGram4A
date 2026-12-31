package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.exteragram.messenger.utils.chats.GlassMenuHelper;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;

import java.util.ArrayList;
import java.util.List;

public class ChatScrimPopupContainerLayout extends LinearLayout {

    private ReactionsContainerLayout reactionsLayout;
    private ActionBarPopupWindow.ActionBarPopupWindowLayout popupWindowLayout;
    private View topView;
    private final List<View> bottomViews = new ArrayList<>();
    private int maxHeight;
    private int basePopupRightMargin;
    private boolean basePopupRightMarginSet;
    private boolean submenuExpanded;
    private float popupLayoutLeftOffset;
    private float progressToSwipeBack;
    private float bottomViewYOffset;
    private float expandSize;
    private float bottomViewReactionsOffset;
    private float lastReactionsTransitionProgress = 0f;
    private float currentPopupAlpha = 1f;

    public ChatScrimPopupContainerLayout(Context context) {
        super(context);
        setOrientation(LinearLayout.VERTICAL);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        updateBottomViewPosition();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (maxHeight != 0) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
        }
        // the popup window is first measured with a narrower preferred width and only widened when content reports it's too small
        boolean tooSmall = false;
        if (popupWindowLayout != null) {
            final LayoutParams popupLayoutParams = (LayoutParams) popupWindowLayout.getLayoutParams();
            if (!basePopupRightMarginSet) {
                basePopupRightMargin = popupLayoutParams.rightMargin;
                basePopupRightMarginSet = true;
            }
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.AT_MOST) {
                popupWindowLayout.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightMeasureSpec);
                final PopupSwipeBackLayout swipeBack = popupWindowLayout.getSwipeBack();
                final View menuContainer = swipeBack != null && swipeBack.getChildCount() > 0
                        ? swipeBack.getChildAt(0)
                        : popupWindowLayout.getChildAt(0);
                final int visibleMenuW = menuContainer != null ? menuContainer.getMeasuredWidth() : 0;
                final int fullPopupW = popupWindowLayout.getMeasuredWidth();
                final int popupPadH = popupWindowLayout.getPaddingLeft() + popupWindowLayout.getPaddingRight();
                final int visibleCardW = visibleMenuW > 0 ? Math.min(fullPopupW, visibleMenuW + popupPadH) : fullPopupW;
                final int widthDiff = swipeBack != null ? Math.max(0, swipeBack.getMeasuredWidth() - visibleMenuW) : 0;
                final int effectiveRightMargin = Math.max(0, basePopupRightMargin - widthDiff);
                popupLayoutParams.rightMargin = effectiveRightMargin;
                final int requiredWidth = submenuExpanded
                        ? fullPopupW + popupLayoutParams.leftMargin + effectiveRightMargin
                        : visibleCardW + popupLayoutParams.leftMargin + basePopupRightMargin;
                tooSmall = requiredWidth > MeasureSpec.getSize(widthMeasureSpec);
            }
        }

        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        if (popupWindowLayout != null) {
            boolean changed = false;

            if (reactionsLayout != null) {
                reactionsLayout.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                ((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin = 0;
            }

            final PopupSwipeBackLayout swipeBack = popupWindowLayout.getSwipeBack();
            final View menuContainer = swipeBack != null && swipeBack.getChildCount() > 0
                    ? swipeBack.getChildAt(0)
                    : popupWindowLayout.getChildAt(0);
            final int visibleMenuWidth = menuContainer != null ? menuContainer.getMeasuredWidth() : 0;
            final int fullPopupWidth = popupWindowLayout.getMeasuredWidth();
            final int popupPadH = popupWindowLayout.getPaddingLeft() + popupWindowLayout.getPaddingRight();
            final int visibleCardWidth = visibleMenuWidth > 0 ? Math.min(fullPopupWidth, visibleMenuWidth + popupPadH) : fullPopupWidth;
            final int widthDiff = swipeBack != null ? Math.max(0, swipeBack.getMeasuredWidth() - visibleMenuWidth) : 0;
            final LayoutParams popupLayoutParams = (LayoutParams) popupWindowLayout.getLayoutParams();
            final int effectiveRightMargin = Math.max(0, basePopupRightMargin - widthDiff);
            if (popupLayoutParams.rightMargin != effectiveRightMargin) {
                popupLayoutParams.rightMargin = effectiveRightMargin;
                changed = true;
            }

            final int visiblePopupWidth = visibleCardWidth + popupLayoutParams.leftMargin + basePopupRightMargin;
            final int fullPopupTotalWidth = fullPopupWidth + popupLayoutParams.leftMargin + effectiveRightMargin;
            final int reactionsMeasuredWidth = reactionsLayout != null ? reactionsLayout.getMeasuredWidth() : 0;
            final int baseMaxWidth = Math.max(reactionsMeasuredWidth, visiblePopupWidth);
            final int maxWidth = submenuExpanded ? Math.max(baseMaxWidth, fullPopupTotalWidth) : baseMaxWidth;
            final int extraRight = Math.max(0, maxWidth - baseMaxWidth);

            if ((reactionsLayout != null && reactionsLayout.showCustomEmojiReaction()) || (!submenuExpanded && getMeasuredWidth() > maxWidth)) {
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY);
                if (getMeasuredWidth() != maxWidth) {
                    changed = true;
                }
            }

            if (reactionsLayout != null) {
                reactionsLayout.measureHint();

                int reactionsLayoutTotalWidth = reactionsLayout.getTotalWidth();
                int maxReactionsLayoutWidth = visibleMenuWidth + dp(16) + dp(16) + dp(36);
                int hintTextWidth = reactionsLayout.getHintTextWidth();

                if (hintTextWidth > maxReactionsLayoutWidth) {
                    maxReactionsLayoutWidth = hintTextWidth;
                } else if (maxReactionsLayoutWidth > baseMaxWidth) {
                    maxReactionsLayoutWidth = baseMaxWidth;
                }

                reactionsLayout.bigCircleOffset = dp(36);

                if (reactionsLayout.showCustomEmojiReaction()) {
                    if (reactionsLayout.getLayoutParams().width != reactionsLayoutTotalWidth) {
                        reactionsLayout.getLayoutParams().width = reactionsLayoutTotalWidth;
                        changed = true;
                    }
                    reactionsLayout.bigCircleOffset = Math.max(reactionsLayoutTotalWidth - visibleMenuWidth - dp(36), dp(36));
                } else if (reactionsLayoutTotalWidth > maxReactionsLayoutWidth) {
                    int maxFullCount = ((maxReactionsLayoutWidth - dp(16)) / dp(36)) + 1;
                    int newWidth = maxFullCount * dp(36) + dp(8);
                    if (hintTextWidth + dp(24) > newWidth) {
                        newWidth = hintTextWidth + dp(24);
                    }
                    if (newWidth > reactionsLayoutTotalWidth || maxFullCount == reactionsLayout.getItemsCount()) {
                        newWidth = reactionsLayoutTotalWidth;
                    }
                    if (reactionsLayout.getLayoutParams().width != newWidth) {
                        reactionsLayout.getLayoutParams().width = newWidth;
                        changed = true;
                    }
                } else {
                    if (reactionsLayout.getLayoutParams().width != LayoutHelper.WRAP_CONTENT) {
                        reactionsLayout.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
                        changed = true;
                    }
                }

                if (reactionsMeasuredWidth != baseMaxWidth || !reactionsLayout.showCustomEmojiReaction()) {
                    int reactionsRightMargin = extraRight;
                    final int rlTargetW = reactionsLayout.getLayoutParams().width != LayoutHelper.WRAP_CONTENT
                            ? reactionsLayout.getLayoutParams().width
                            : reactionsMeasuredWidth;
                    if (rlTargetW > 0 && rlTargetW + reactionsRightMargin > maxWidth) {
                        reactionsRightMargin = Math.max(0, maxWidth - rlTargetW);
                    }
                    if (((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin != reactionsRightMargin) {
                        ((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin = reactionsRightMargin;
                        changed = true;
                    }
                    popupLayoutLeftOffset = 0;
                } else {
                    int reactionsRightMargin = extraRight;
                    if (reactionsLayoutTotalWidth > 0 && reactionsLayoutTotalWidth + reactionsRightMargin > maxWidth) {
                        reactionsRightMargin = Math.max(0, maxWidth - reactionsLayoutTotalWidth);
                    }
                    if (((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin != reactionsRightMargin) {
                        ((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin = reactionsRightMargin;
                        changed = true;
                    }
                    popupLayoutLeftOffset = (baseMaxWidth - visibleMenuWidth) * 0.25f;
                    reactionsLayout.bigCircleOffset -= (int) popupLayoutLeftOffset;
                    if (reactionsLayout.bigCircleOffset < dp(36)) {
                        popupLayoutLeftOffset = 0;
                        reactionsLayout.bigCircleOffset = dp(36);
                    }
                }
            }

            final int cardLeftMargin = popupLayoutParams.leftMargin;
            final int cardRightMargin = basePopupRightMargin + extraRight;
            if (updateCardLayoutParams(topView, visibleMenuWidth, fullPopupWidth, cardLeftMargin, cardRightMargin)) {
                changed = true;
            }
            for (View bottomView : bottomViews) {
                if (updateCardLayoutParams(bottomView, visibleMenuWidth, fullPopupWidth, cardLeftMargin, cardRightMargin)) {
                    changed = true;
                }
            }

            if (changed) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }

            updatePopupTranslation();
        }
        if (tooSmall) {
            setMeasuredDimension(getMeasuredWidthAndState() | MEASURED_STATE_TOO_SMALL, getMeasuredHeightAndState());
        }
    }

    private boolean updateCardLayoutParams(View cardView, int visibleMenuWidth, int fullPopupWidth, int targetLeftMargin, int targetRightMargin) {
        if (cardView == null) {
            return false;
        }
        LayoutParams lp = (LayoutParams) cardView.getLayoutParams();
        int targetWidth;
        if ((reactionsLayout != null && reactionsLayout.showCustomEmojiReaction()) || cardView.getTag(R.id.fit_width_tag) != null) {
            targetWidth = visibleMenuWidth + dp(16);
            if (fullPopupWidth > 0 && targetWidth > fullPopupWidth) {
                targetWidth = fullPopupWidth;
            }
        } else {
            targetWidth = LayoutHelper.MATCH_PARENT;
        }
        boolean changed = false;
        if (lp.width != targetWidth || lp.leftMargin != targetLeftMargin || lp.rightMargin != targetRightMargin) {
            lp.width = targetWidth;
            lp.leftMargin = targetLeftMargin;
            lp.rightMargin = targetRightMargin;
            changed = true;
        }
        if (progressToSwipeBack > 0) {
            cardView.setAlpha(1f - progressToSwipeBack);
        }
        return changed;
    }

    private float getTopViewSlotHeight() {
        if (topView == null || topView.getMeasuredHeight() <= 0) {
            return 0f;
        }
        return Math.max(0f, topView.getMeasuredHeight() - dp(8));
    }

    private void updatePopupTranslation() {
        float targetOffset = popupLayoutLeftOffset;
        if (popupWindowLayout != null && popupLayoutLeftOffset > 0f && getMeasuredWidth() > 0) {
            final LayoutParams lp = (LayoutParams) popupWindowLayout.getLayoutParams();
            final int leftMargin = lp != null ? lp.leftMargin : 0;
            final float maxOffset = Math.max(0f, getMeasuredWidth() - getPaddingLeft() - getPaddingRight() - leftMargin - popupWindowLayout.getMeasuredWidth());
            targetOffset = Math.min(popupLayoutLeftOffset, maxOffset);
        }
        float x = popupLayoutLeftOffset + (targetOffset - popupLayoutLeftOffset) * progressToSwipeBack;
        popupWindowLayout.setTranslationX(x);

        boolean hasReactions = reactionsLayout != null
                && reactionsLayout.getItemsCount() > 0
                && reactionsLayout.getVisibility() == View.VISIBLE;

        float baseAlpha = hasReactions ? lastReactionsTransitionProgress : 1f;
        final GlassMenuHelper.EnterAnimation glassEnter = popupWindowLayout != null ? popupWindowLayout.getGlassEnterAnimation() : null;
        if (glassEnter != null && glassEnter.isRunning()) {
            baseAlpha *= glassEnter.getBottomViewAlpha();
        }
        float attachedAlpha = baseAlpha * (1f - progressToSwipeBack) * currentPopupAlpha;

        if (topView != null) {
            topView.setTranslationX(x);
            topView.setAlpha(attachedAlpha);
            topView.setVisibility(progressToSwipeBack < 0.99f ? VISIBLE : INVISIBLE);
        }

        for (View bottomView : bottomViews) {
            if (bottomView != null) {
                bottomView.setTranslationX(x);
                bottomView.setAlpha(attachedAlpha);
            }
        }
    }

    public void applyViewTop(FrameLayout topView) {
        this.topView = topView;
        if (popupWindowLayout != null) {
            updateBottomOffset();
        }
    }

    public void applyViewBottom(FrameLayout bottomView) {
        if (bottomView != null) {
            this.bottomViews.add(bottomView);
            updateBottomOffset();
        }
    }

    public void setReactionsLayout(ReactionsContainerLayout reactionsLayout) {
        this.reactionsLayout = reactionsLayout;
        if (reactionsLayout != null) {
            reactionsLayout.setChatScrimView(this);
        }
    }

    private void updateBottomOffset() {
        if (popupWindowLayout == null) {
            return;
        }
        bottomViewYOffset = popupWindowLayout.getVisibleHeight() - popupWindowLayout.getMeasuredHeight();
        updateBottomViewPosition();
    }

    public void setPopupWindowLayout(ActionBarPopupWindow.ActionBarPopupWindowLayout popupWindowLayout) {
        this.popupWindowLayout = popupWindowLayout;
        if (popupWindowLayout.getLayoutParams() instanceof LayoutParams lp) {
            basePopupRightMargin = lp.rightMargin;
            basePopupRightMarginSet = true;
        }
        popupWindowLayout.setOnSizeChangedListener(this::updateBottomOffset);
        if (popupWindowLayout.getSwipeBack() != null) {
            popupWindowLayout.getSwipeBack().addOnSwipeBackProgressListener((layout, toProgress, progress) -> {
                if (!submenuExpanded && (toProgress > 0f || progress > 0f)) {
                    submenuExpanded = true;
                    popupWindowLayout.requestLayout();
                    requestLayout();
                }

                boolean hasReactions = reactionsLayout != null
                        && reactionsLayout.getItemsCount() > 0
                        && reactionsLayout.getVisibility() == View.VISIBLE;

                float baseAlpha = hasReactions ? lastReactionsTransitionProgress : 1f;
                float attachedAlpha = baseAlpha * (1f - progress) * currentPopupAlpha;

                if (topView != null) {
                    topView.setAlpha(attachedAlpha);
                    topView.setVisibility(progress < 0.99f ? VISIBLE : INVISIBLE);
                }
                for (View bottomView : bottomViews) {
                    if (bottomView != null) {
                        bottomView.setAlpha(attachedAlpha);
                    }
                }
                progressToSwipeBack = progress;
                updatePopupTranslation();
                updateBottomViewPosition();
            });
        }
        updateBottomOffset();
    }

    private void updateBottomViewPosition() {
        if (popupWindowLayout == null) {
            return;
        }
        final float topSlotH = getTopViewSlotHeight();
        final float topSwipeShiftY = -topSlotH * progressToSwipeBack;
        final GlassMenuHelper.EnterAnimation glassEnter = popupWindowLayout.getGlassEnterAnimation();
        if (glassEnter != null && (glassEnter.isRunning() || !glassEnter.isOpened())) {
            final float bottomDeltaY = glassEnter.getBottomDeltaY(popupWindowLayout.getMeasuredHeight());
            final float bottomAlpha = glassEnter.getBottomViewAlpha();
            final float bottomScale = glassEnter.getBottomViewScale();
            final float topScaleShiftY = topSlotH > 0f ? -topSlotH * (1f - bottomScale) : 0f;
            final float popupShiftY = expandSize + topSwipeShiftY + topScaleShiftY;
            popupWindowLayout.setTranslationY(popupShiftY);
            if (topView != null) {
                topView.setPivotX(LocaleController.isRTL ? 0 : topView.getMeasuredWidth());
                topView.setPivotY(dp(8));
                topView.setScaleX(bottomScale);
                topView.setScaleY(bottomScale);
                final float topAlpha = bottomAlpha * (1f - progressToSwipeBack) * currentPopupAlpha;
                topView.setAlpha(topAlpha);
                topView.setVisibility(progressToSwipeBack < 0.99f ? VISIBLE : INVISIBLE);
                topView.setTranslationY(expandSize);
            }
            for (View bottomView : bottomViews) {
                if (bottomView != null) {
                    bottomView.setPivotX(LocaleController.isRTL ? 0 : bottomView.getMeasuredWidth());
                    bottomView.setPivotY(0);
                    bottomView.setScaleX(bottomScale);
                    bottomView.setScaleY(bottomScale);
                    bottomView.setAlpha(bottomAlpha * (1f - progressToSwipeBack) * currentPopupAlpha);
                    bottomView.setTranslationY(bottomViewYOffset + popupShiftY + bottomDeltaY);
                }
            }
            if (!glassEnter.isOpened() && reactionsLayout != null) {
                reactionsLayout.setAlpha(glassEnter.getReactionsCloseAlpha() * (1f - progressToSwipeBack));
            }
            return;
        }

        boolean hasReactions = reactionsLayout != null
                && reactionsLayout.getItemsCount() > 0
                && reactionsLayout.getVisibility() == View.VISIBLE;

        float effectiveProgress = hasReactions ? lastReactionsTransitionProgress : 1f;
        float topReactionsShiftY = topSlotH > 0f && effectiveProgress < 1f ? -topSlotH * 0.5f * (1f - effectiveProgress) : 0f;
        float popupShiftY = expandSize + topSwipeShiftY + topReactionsShiftY;
        popupWindowLayout.setTranslationY(popupShiftY);

        float finalAlpha = 1f;
        if (effectiveProgress < 1f) {
            finalAlpha *= effectiveProgress;
        }
        if (progressToSwipeBack > 0) {
            finalAlpha *= (1f - progressToSwipeBack);
        }
        finalAlpha *= currentPopupAlpha;

        if (topView != null) {
            if (glassEnter != null) {
                topView.setScaleX(1f);
                topView.setScaleY(1f);
            }
            topView.setAlpha(finalAlpha);
            topView.setVisibility(progressToSwipeBack < 0.99f ? VISIBLE : INVISIBLE);
            topView.setTranslationY(expandSize);
        }

        for (View bottomView : bottomViews) {
            if (bottomView != null) {
                if (glassEnter != null) {
                    bottomView.setScaleX(1f);
                    bottomView.setScaleY(1f);
                }
                if (effectiveProgress < 1f && bottomView.getMeasuredHeight() > 0) {
                    bottomViewReactionsOffset = -bottomView.getMeasuredHeight() * (1f - effectiveProgress);
                } else {
                    bottomViewReactionsOffset = 0;
                }

                bottomView.setAlpha(finalAlpha);
                bottomView.setTranslationY(bottomViewYOffset + popupShiftY + bottomViewReactionsOffset);
            }
        }
    }

    public void startGlassEnterAnimation() {
        if (popupWindowLayout != null) {
            if (popupWindowLayout.getSwipeBack() != null) {
                popupWindowLayout.getSwipeBack().deferForegroundResize();
            }
            setClipToPadding(false);
            setClipChildren(false);
            popupWindowLayout.startGlassEnterAnimation(this::updateBottomViewPosition);
        }
    }

    public void setMaxHeight(int maxHeight) {
        this.maxHeight = maxHeight;
    }

    public void setExpandSize(float expandSize) {
        this.expandSize = expandSize;
        updateBottomViewPosition();
    }

    public void setPopupAlpha(float alpha) {
        this.currentPopupAlpha = alpha;
        if (popupWindowLayout != null) {
            popupWindowLayout.setAlpha(alpha);
        }
        float attachedAlpha = alpha * (1f - progressToSwipeBack);
        if (topView != null) {
            topView.setAlpha(attachedAlpha);
        }
        for (View bottomView : bottomViews) {
            if (bottomView != null) {
                bottomView.setAlpha(attachedAlpha);
            }
        }
    }

    public void setReactionsTransitionProgress(float v) {
        lastReactionsTransitionProgress = v;
        if (popupWindowLayout != null) {
            popupWindowLayout.setReactionsTransitionProgress(v);
        }

        boolean hasReactions = reactionsLayout != null && reactionsLayout.getItemsCount() > 0;
        float effectiveProgress = hasReactions ? v : 1f;
        float scale = 0.5f + effectiveProgress * 0.5f;

        if (topView != null) {
            if (progressToSwipeBack == 0) {
                topView.setAlpha(effectiveProgress);
            }
            topView.setPivotX(LocaleController.isRTL ? 0 : topView.getMeasuredWidth());
            topView.setPivotY(dp(8));
            topView.setScaleX(scale);
            topView.setScaleY(scale);
        }

        for (View bottomView : bottomViews) {
            if (bottomView != null) {
                if (progressToSwipeBack == 0) {
                    bottomView.setAlpha(effectiveProgress);
                }

                bottomView.setPivotX(bottomView.getMeasuredWidth());
                bottomView.setPivotY(0);

                bottomView.setScaleX(scale);
                bottomView.setScaleY(scale);
            }
        }
        updateBottomViewPosition();
    }
}