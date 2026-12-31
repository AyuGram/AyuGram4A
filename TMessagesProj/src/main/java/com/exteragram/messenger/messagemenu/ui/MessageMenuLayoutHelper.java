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
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import org.telegram.messenger.Utilities;

final class MessageMenuLayoutHelper {

    public static final int STACK_GAP_DP = 8;
    public static final int VERTICAL_EDGE_MARGIN_DP = 12;
    public static final int HORIZONTAL_EDGE_MARGIN_DP = 8;
    private static final int MIN_STAGE_WITH_REACTIONS_DP = 32;
    private static final int SIDE_BY_SIDE_MIN_WIDTH_DP = 520;
    private static final int SIDE_BY_SIDE_MAX_HEIGHT_DP = 360;
    private static final int SIDE_BY_SIDE_GAP_DP = 12;
    private static final float LIFT_SCALE_DEFAULT = 1.015f;
    private static final float WIDE_BUBBLE_RATIO = 0.85f;

    public static final class Input {
        public int safeLeft;
        public int safeTop;
        public int safeRight;
        public int safeBottom;
        public int verticalEdgeSlack;
        public int listX;
        public int listWidth;
        public float originStageY;
        public float clipTop;
        public float touchAnchorY = Float.NaN;
        public int messageNaturalHeight;
        public final RectF bubbleBoundsInStage = new RectF();
        public int reactionsWidth;
        public int reactionsHeight;
        public int reactionsPaddingH;
        public int menuNaturalWidth;
        public int menuNaturalHeight;
        public int menuControlsHeight;
        public int menuPaddingLeft;
        public int menuPaddingRight;
        public int menuPaddingTop;
        public boolean isOut;
        public boolean isCentered;
    }

    public static final class Result {
        public boolean sideBySide;
        public int safeTop;
        public int safeBottom;
        public int stageX;
        public int stageWidth;
        public int stageMaxHeight;
        public int stageExtraTop;
        public int stageExtraBottom;
        public float stageY;
        public int initialStageScrollY;
        public int stackScrollRange;
        public float bubbleScale = 1f;
        public float bubblePivotX;
        public float bubblePivotY;
        public boolean showReactions;
        public float reactionsX;
        public float reactionsY;
        public float reactionsPivotX;
        public float menuX;
        public float menuY;
        public int menuMaxWidth;
        public int menuMaxHeight;
        public float menuPivotX;
        public boolean swipeBackRight;
    }

    private MessageMenuLayoutHelper() {
    }

    public static void compute(@NonNull Input in, @NonNull Result out) {
        compute(in, out, in.safeTop, in.safeBottom);

        final int missing = out.sideBySide
                ? in.messageNaturalHeight - out.stageMaxHeight
                : out.stackScrollRange + Math.max(0, in.menuNaturalHeight - out.menuMaxHeight);
        final int slack = in.verticalEdgeSlack;
        if (out.stageMaxHeight <= 0 || missing <= 0 || missing > slack * 2) {
            return;
        }

        final boolean sideBySide = out.sideBySide;
        final boolean showReactions = out.showReactions;
        final int menuHeight = out.menuMaxHeight;
        final int topSlack = missing / 2;
        compute(in, out, in.safeTop - topSlack, in.safeBottom + missing - topSlack);
        if (out.stackScrollRange > 0 || out.stageMaxHeight != in.messageNaturalHeight || out.menuMaxHeight < menuHeight
                || out.sideBySide != sideBySide || out.showReactions != showReactions) {
            compute(in, out, in.safeTop, in.safeBottom);
        }
    }

    private static void compute(@NonNull Input in, @NonNull Result out, int safeTop, int safeBottom) {
        out.safeTop = safeTop;
        out.safeBottom = safeBottom;
        final int gap = dp(STACK_GAP_DP);
        final int availW = Math.max(0, in.safeRight - in.safeLeft);
        final int availH = Math.max(0, safeBottom - safeTop);
        final int nominalH = Math.max(0, in.safeBottom - in.safeTop);
        final int reactionsBlockH = in.reactionsHeight > 0 ? in.reactionsHeight + gap : 0;
        final int minStageWithReactions = Math.min(in.messageNaturalHeight, dp(MIN_STAGE_WITH_REACTIONS_DP));
        final int menuVisualOffsetTop = Math.max(0, in.menuPaddingTop);
        final int menuGap = in.menuNaturalHeight > 0 ? Math.min(Math.max(0, availH - 1), Math.max(0, gap - menuVisualOffsetTop)) : 0;

        out.stageX = in.listX;
        out.stageWidth = Math.max(1, in.listWidth);
        out.sideBySide = false;
        out.stageExtraTop = 0;
        out.stageExtraBottom = 0;
        out.stackScrollRange = 0;
        out.menuMaxWidth = 0;

        final boolean hasBubble = !in.bubbleBoundsInStage.isEmpty();
        final int stageExtraTop = hasBubble ? Math.max(0, (int) Math.ceil(-in.bubbleBoundsInStage.top)) : 0;
        final int stageExtraBottom = hasBubble ? Math.max(0, (int) Math.ceil(in.bubbleBoundsInStage.bottom - in.messageNaturalHeight)) : 0;
        final float bLeft = in.listX + (hasBubble ? in.bubbleBoundsInStage.left : 0f);
        final float bRight = in.listX + (hasBubble ? in.bubbleBoundsInStage.right : out.stageWidth);
        final float bCenter = (bLeft + bRight) * 0.5f;
        out.reactionsX = computeReactionsX(in, bLeft, bRight, bCenter);
        out.reactionsPivotX = computeReactionsPivotX(in);

        if (availW >= dp(SIDE_BY_SIDE_MIN_WIDTH_DP) && nominalH < dp(SIDE_BY_SIDE_MAX_HEIGHT_DP) && in.menuNaturalWidth > 0 && !in.isCentered) {
            out.showReactions = reactionsBlockH > 0 && reactionsBlockH + minStageWithReactions <= availH;
            final float rVisLeft = out.reactionsX + in.reactionsPaddingH;
            final float rVisRight = out.reactionsX + in.reactionsWidth - in.reactionsPaddingH;
            final float previewLeft = out.showReactions ? Math.min(bLeft, rVisLeft) : bLeft;
            final float previewRight = out.showReactions ? Math.max(bRight, rVisRight) : bRight;
            final int sideGap = dp(SIDE_BY_SIDE_GAP_DP);
            final int menuVisibleW = Math.max(0, in.menuNaturalWidth - in.menuPaddingLeft - in.menuPaddingRight);
            final float leftRoom = previewLeft - in.safeLeft;
            final float rightRoom = in.safeRight - previewRight;
            final boolean placeLeft = in.isOut
                    ? leftRoom >= menuVisibleW + sideGap
                    : rightRoom < menuVisibleW + sideGap && leftRoom >= menuVisibleW + sideGap;
            final boolean placeRight = !placeLeft && rightRoom >= menuVisibleW + sideGap;
            if (placeLeft || placeRight) {
                out.sideBySide = true;
                final int reactionsH = out.showReactions ? reactionsBlockH : 0;
                final int stageExtras = stageExtraTop + stageExtraBottom;
                final boolean fitsWithExtras = in.messageNaturalHeight + stageExtras <= availH - reactionsH;
                if (fitsWithExtras) {
                    out.stageMaxHeight = in.messageNaturalHeight;
                    out.stageExtraTop = stageExtraTop;
                    out.stageExtraBottom = stageExtraBottom;
                } else {
                    final int capped = availH - reactionsH - stageExtras;
                    out.stageMaxHeight = capped > 0
                            ? Math.min(in.messageNaturalHeight, capped)
                            : Math.min(in.messageNaturalHeight, Math.max(0, availH - reactionsH));
                    out.stageExtraTop = 0;
                    out.stageExtraBottom = 0;
                }
                final float minStageY = safeTop + reactionsH + out.stageExtraTop;
                final float maxStageY = Math.max(minStageY, safeBottom - out.stageMaxHeight - out.stageExtraBottom);
                out.stageY = Utilities.clamp(in.originStageY, maxStageY, minStageY);
                out.menuMaxHeight = Math.min(in.menuNaturalHeight, availH);
                out.menuMaxWidth = Math.max(1, (int) Math.floor((placeLeft ? leftRoom : rightRoom) - sideGap) + in.menuPaddingLeft + in.menuPaddingRight);
                out.menuY = Utilities.clamp(out.stageY - out.stageExtraTop - menuVisualOffsetTop, Math.max(safeTop, safeBottom - out.menuMaxHeight), safeTop);
                out.swipeBackRight = placeLeft;
                recomputeMenuHorizontal(in, out);
                out.reactionsY = Math.max(safeTop, out.stageY - out.stageExtraTop - gap - in.reactionsHeight);
                finishStageMeta(in, out);
                return;
            }
        }

        final int minControlsH = Math.min(in.menuNaturalHeight, in.menuControlsHeight);
        out.showReactions = reactionsBlockH > 0 && reactionsBlockH + menuGap + minControlsH <= availH;
        final int reactionsH = out.showReactions ? reactionsBlockH : 0;
        out.stageMaxHeight = in.messageNaturalHeight;
        out.stageExtraTop = stageExtraTop;
        out.stageExtraBottom = stageExtraBottom;
        final int maxMenuH = Math.max(0, availH - reactionsH - menuGap);
        out.menuMaxHeight = Math.min(in.menuNaturalHeight, maxMenuH);
        out.stackScrollRange = Math.max(0, reactionsH + stageExtraTop + out.stageMaxHeight + stageExtraBottom + menuGap + out.menuMaxHeight - availH);

        final float minStageY = safeTop + reactionsH + stageExtraTop;
        final float maxStageY = Math.max(minStageY, safeBottom - out.stageMaxHeight - stageExtraBottom - menuGap - out.menuMaxHeight);
        out.stageY = Utilities.clamp(in.originStageY, maxStageY, minStageY);

        out.reactionsY = Math.max(safeTop, out.stageY - stageExtraTop - gap - in.reactionsHeight);
        out.menuY = out.stageY + out.stageMaxHeight + stageExtraBottom + menuGap;

        recomputeMenuHorizontal(in, out);

        finishStageMeta(in, out);
    }

    public static void recomputeMenuHorizontal(@NonNull Input in, @NonNull Result out) {
        final boolean hasBubble = !in.bubbleBoundsInStage.isEmpty();
        final float bLeft = in.listX + (hasBubble ? in.bubbleBoundsInStage.left : 0f);
        final float bRight = in.listX + (hasBubble ? in.bubbleBoundsInStage.right : out.stageWidth);
        final float bCenter = (bLeft + bRight) * 0.5f;
        final float minMenuX = in.safeLeft - in.menuPaddingLeft;
        final float maxMenuX = Math.max(minMenuX, in.safeRight + in.menuPaddingRight - in.menuNaturalWidth);

        if (out.sideBySide) {
            final int sideGap = dp(SIDE_BY_SIDE_GAP_DP);
            final float rVisLeft = out.reactionsX + in.reactionsPaddingH;
            final float rVisRight = out.reactionsX + in.reactionsWidth - in.reactionsPaddingH;
            if (out.swipeBackRight) {
                final float previewLeft = out.showReactions ? Math.min(bLeft, rVisLeft) : bLeft;
                final float rawX = previewLeft - sideGap + in.menuPaddingRight - in.menuNaturalWidth;
                out.menuX = Utilities.clamp(rawX, maxMenuX, minMenuX);
                out.menuPivotX = in.menuNaturalWidth - in.menuPaddingRight;
            } else {
                final float previewRight = out.showReactions ? Math.max(bRight, rVisRight) : bRight;
                final float rawX = previewRight + sideGap - in.menuPaddingLeft;
                out.menuX = Utilities.clamp(rawX, maxMenuX, minMenuX);
                out.menuPivotX = in.menuPaddingLeft;
            }
            return;
        }

        final float rawMenuX;
        if (in.isCentered) {
            rawMenuX = bCenter - in.menuNaturalWidth * 0.5f;
            out.swipeBackRight = false;
            out.menuPivotX = in.menuNaturalWidth * 0.5f;
        } else if (in.isOut) {
            rawMenuX = bRight + in.menuPaddingRight - in.menuNaturalWidth;
            out.swipeBackRight = true;
            out.menuPivotX = in.menuNaturalWidth - in.menuPaddingRight;
        } else {
            rawMenuX = bLeft - in.menuPaddingLeft;
            out.swipeBackRight = false;
            out.menuPivotX = in.menuPaddingLeft;
        }
        out.menuX = Utilities.clamp(rawMenuX, maxMenuX, minMenuX);
    }

    private static float computeReactionsX(@NonNull Input in, float bLeft, float bRight, float bCenter) {
        if (in.reactionsWidth <= 0) {
            return in.safeLeft - in.reactionsPaddingH;
        }
        final float rawX;
        if (in.isCentered) {
            rawX = bCenter - in.reactionsWidth * 0.5f;
        } else if (in.isOut) {
            rawX = bRight + in.reactionsPaddingH - in.reactionsWidth;
        } else {
            rawX = bLeft - in.reactionsPaddingH;
        }
        final float minX = in.safeLeft - in.reactionsPaddingH;
        final float maxX = Math.max(minX, in.safeRight + in.reactionsPaddingH - in.reactionsWidth);
        return Utilities.clamp(rawX, maxX, minX);
    }

    private static float computeReactionsPivotX(@NonNull Input in) {
        if (in.reactionsWidth <= 0) {
            return 0f;
        }
        if (in.isCentered) {
            return in.reactionsWidth * 0.5f;
        }
        return in.isOut ? in.reactionsWidth - in.reactionsPaddingH : in.reactionsPaddingH;
    }

    private static void finishStageMeta(@NonNull Input in, @NonNull Result out) {
        final boolean scrollable = out.stageMaxHeight < in.messageNaturalHeight;
        final float bubbleRatio = !in.bubbleBoundsInStage.isEmpty() && out.stageWidth > 0
                ? in.bubbleBoundsInStage.width() / out.stageWidth
                : 0f;
        final float wideT = Utilities.clamp01((bubbleRatio - (WIDE_BUBBLE_RATIO - 0.1f)) / 0.1f);
        out.bubbleScale = (scrollable || out.stackScrollRange > 0) ? 1f : lerp(LIFT_SCALE_DEFAULT, 1f, wideT);
        if (!in.bubbleBoundsInStage.isEmpty()) {
            out.bubblePivotX = in.isCentered ? in.bubbleBoundsInStage.centerX()
                    : in.isOut ? in.bubbleBoundsInStage.right : in.bubbleBoundsInStage.left;
            out.bubblePivotY = Utilities.clamp(in.bubbleBoundsInStage.centerY(), out.stageMaxHeight, 0f);
        } else {
            out.bubblePivotX = out.stageWidth * 0.5f;
            out.bubblePivotY = out.stageMaxHeight * 0.5f;
        }
        if (scrollable && out.stageMaxHeight > 0) {
            final int maxOffset = in.messageNaturalHeight - out.stageMaxHeight;
            final int clippedTop = Utilities.clamp(Math.round(in.clipTop - in.originStageY), maxOffset, 0);
            int offset = clippedTop;
            if (Float.isFinite(in.touchAnchorY)) {
                final int touchY = Utilities.clamp(Math.round(in.touchAnchorY), in.messageNaturalHeight - 1, 0);
                if (touchY < clippedTop || touchY >= clippedTop + out.stageMaxHeight) {
                    offset = Utilities.clamp(touchY - out.stageMaxHeight / 2, maxOffset, 0);
                }
            }
            out.initialStageScrollY = offset;
        } else {
            out.initialStageScrollY = 0;
        }
    }
}
