/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.stage;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManagerFixed;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.messagemenu.MessageMenuController;
import com.exteragram.messenger.messagemenu.MessageMenuRequest;
import com.exteragram.messenger.messagemenu.appearance.CompactMessageCardHelper;
import com.exteragram.messenger.utils.ui.GroupedMessageDecoration;
import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.ChatMessageTransitionParams;
import org.telegram.ui.Cells.Messages.ChatItemType;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.GradientClip;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;

@SuppressLint("ViewConstructor")
public final class MessageStageView extends RecyclerListView {

    private static final int UNBOUNDED_MEASURE_HEIGHT = 1 << 20;

    private static final class VisiblePartState {
        int viewTop;
        int visibleHeight;
        int hostWidth;
        int hostHeight;
        int yBits;

        boolean matches(int viewTop, int visibleHeight, int hostWidth, int hostHeight, int yBits) {
            return this.viewTop == viewTop
                    && this.visibleHeight == visibleHeight
                    && this.hostWidth == hostWidth
                    && this.hostHeight == hostHeight
                    && this.yBits == yBits;
        }

        void set(int viewTop, int visibleHeight, int hostWidth, int hostHeight, int yBits) {
            this.viewTop = viewTop;
            this.visibleHeight = visibleHeight;
            this.hostWidth = hostWidth;
            this.hostHeight = hostHeight;
            this.yBits = yBits;
        }
    }

    private static final class ReadOnlyActionDelegate implements ChatActionCell.ChatActionCellDelegate {
        @Nullable
        private final WeakReference<ChatActionCell.ChatActionCellDelegate> wrappedRef;

        ReadOnlyActionDelegate(@Nullable ChatActionCell.ChatActionCellDelegate wrapped) {
            this.wrappedRef = wrapped != null ? new WeakReference<>(wrapped) : null;
        }

        @Nullable
        private ChatActionCell.ChatActionCellDelegate getWrapped() {
            return wrappedRef != null ? wrappedRef.get() : null;
        }

        @Override
        public boolean canDrawOutboundsContent() {
            return false;
        }

        @Override
        public long getDialogId() {
            final ChatActionCell.ChatActionCellDelegate d = getWrapped();
            return d != null ? d.getDialogId() : 0;
        }

        @Override
        public long getTopicId() {
            final ChatActionCell.ChatActionCellDelegate d = getWrapped();
            return d != null ? d.getTopicId() : 0;
        }
    }

    private final MessageMenuRequest request;
    private final ViewGroup coordinateHostView;
    private final ArrayList<MessageObject> items = new ArrayList<>();
    private final SparseArray<ChatMessageCell> visibleSourceCells = new SparseArray<>();
    private final SparseIntArray naturalChildTops = new SparseIntArray();
    private final ArrayList<PreviewChatMessageCell> previewCells = new ArrayList<>();
    private final IdentityHashMap<View, VisiblePartState> lastVisiblePartState = new IdentityHashMap<>();
    private final CompactMessageCardHelper compactCardHelper = new CompactMessageCardHelper();
    private final RectF compactContentTmp = new RectF();
    private final RectF compactCardTmp = new RectF();
    private final RectF compactGroupContentTmp = new RectF();
    private final GridLayoutManagerFixed layoutManager;
    private final GradientClip gradientClip = new GradientClip();
    private final AnimatedFloat topFade = new AnimatedFloat(this, 0, 280, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final AnimatedFloat bottomFade = new AnimatedFloat(this, 0, 280, CubicBezierInterpolator.EASE_OUT_QUINT);

    private int maxHeight;
    private int scrollFromOpeningOffset;
    private float compactScrimAlpha = 1f;
    private boolean hasViewportReveal;
    private float viewportRevealTop;
    private float viewportRevealBottom;
    private float viewportFadeScale = 1f;
    private boolean hasAvatarMaxY;
    private float avatarMaxY;
    private boolean hasGroup;
    private boolean groupEdgePinnedTop;
    private boolean groupEdgePinnedBottom;
    private boolean groupEdgeFirstInChat;
    private boolean groupEdgeLastInChatList;
    private Runnable onEmptyAreaTap;
    @Nullable
    private Runnable onLiveFallback;
    private float downX;
    private float downY;
    private boolean potentialTap;
    private boolean liveMode;
    private boolean fallbackAdapterAttached;
    private boolean isDrawingLiveCell;
    private boolean skipNextLiveCompactCard;
    private boolean visiblePartModified;
    private boolean sourcePinnedBottom;
    private boolean sourcePinnedTop;
    private boolean sourceFirstInChat;
    private boolean sourceLastInChatList;
    @Nullable
    private ChatMessageCell attachedLiveCell;
    private final Runnable liveInvalidateRunnable = this::onLiveCellInvalidated;

    public MessageStageView(
            @NonNull Context context,
            @NonNull MessageMenuRequest request,
            @NonNull ViewGroup coordinateHostView
    ) {
        super(context, request.resourcesProvider);
        this.request = request;
        this.coordinateHostView = coordinateHostView;

        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipChildren(false);
        setClipToPadding(false);
        setItemAnimator(null);
        setSelectorDrawableColor(0);
        setDrawSelection(false);

        populateItems();

        if (request.sourceView instanceof ChatMessageCell srcCell) {
            sourcePinnedBottom = srcCell.pinnedBottom;
            sourcePinnedTop = srcCell.pinnedTop;
            sourceFirstInChat = srcCell.firstInChat;
            sourceLastInChatList = srcCell.lastInChatList;
        }

        if (hasGroup) {
            setItemViewCacheSize(Math.max(12, items.size()));
        }

        layoutManager = new GridLayoutManagerFixed(context, 1000, LinearLayoutManager.VERTICAL, true) {
            @Override
            public boolean supportsPredictiveItemAnimations() {
                return false;
            }

            @Override
            public boolean shouldLayoutChildFromOpositeSide(View child) {
                return child instanceof ChatMessageCell && !((ChatMessageCell) child).getMessageObject().isOutOwner();
            }

            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extraLayoutSpace) {
                if (hasGroup) {
                    final int extra = Math.max(dp(4000), AndroidUtilities.displaySize.y * 4);
                    extraLayoutSpace[0] = extra;
                    extraLayoutSpace[1] = extra;
                } else {
                    super.calculateExtraLayoutSpace(state, extraLayoutSpace);
                }
            }

            @Override
            protected boolean hasSiblingChild(int position) {
                if (!hasGroup || request.groupedMessages == null) {
                    return false;
                }
                final MessageObject message = itemAt(position);
                if (message == null) {
                    return false;
                }
                return GroupedMessageDecoration.hasSiblingChild(request.groupedMessages, message);
            }
        };
        layoutManager.setSpanSizeLookup(new GridLayoutManagerFixed.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                if (hasGroup && request.groupedMessages != null) {
                    final MessageObject message = itemAt(position);
                    if (message != null) {
                        final MessageObject.GroupedMessagePosition pos = request.groupedMessages.getPosition(message);
                        if (pos != null) {
                            return pos.spanSize;
                        }
                    }
                }
                return 1000;
            }
        });
        layoutManager.setCanScrollVertically(false);
        setLayoutManager(layoutManager);

        if (hasGroup) {
            addItemDecoration(new GroupedMessageDecoration());
        }

        liveMode = !hasGroup
                && request.sourceView instanceof ChatMessageCell
                && !hasUnrevealedMediaSpoiler(request.messageObject);
        if (liveMode) {
            setClipChildren(false);
            setClipToPadding(false);
            syncLiveCell();
        } else {
            ensureFallbackAdapter();
        }
    }

    private static boolean hasUnrevealedMediaSpoiler(@NonNull MessageObject message) {
        if (message.hasMediaSpoilers() && !message.isMediaSpoilersRevealed) {
            return true;
        }
        return message.hasValidReplyMessageObject()
                && message.replyMessageObject.hasMediaSpoilers()
                && !message.replyMessageObject.isMediaSpoilersRevealed;
    }

    private void ensureFallbackAdapter() {
        if (fallbackAdapterAttached) {
            return;
        }
        fallbackAdapterAttached = true;
        setAdapter(new StageAdapter());
    }

    private boolean isValidLiveCell(@Nullable ChatMessageCell cell) {
        return cell != null
                && cell.isCellAttachedToWindow()
                && cell.getParent() == request.chatListView
                && cell.getVisibility() == VISIBLE
                && cell.getHeight() > 0
                && MessageMenuController.isSameMessage(cell.getMessageObject(), request.messageObject);
    }

    @Nullable
    public ChatMessageCell syncLiveCell() {
        if (!liveMode) {
            return null;
        }
        ChatMessageCell resolved = isValidLiveCell(attachedLiveCell) ? attachedLiveCell : null;
        if (resolved == null && request.sourceView instanceof ChatMessageCell src && isValidLiveCell(src)) {
            resolved = src;
        }
        if (resolved == null) {
            for (int i = 0, count = request.chatListView.getChildCount(); i < count; i++) {
                final View child = request.chatListView.getChildAt(i);
                if (child instanceof ChatMessageCell cell && isValidLiveCell(cell)) {
                    resolved = cell;
                    break;
                }
            }
        }
        if (resolved != attachedLiveCell) {
            detachLiveCell();
            attachedLiveCell = resolved;
            if (attachedLiveCell != null) {
                if (attachedLiveCell.isPressed()) {
                    attachedLiveCell.setPressed(false);
                }
                attachedLiveCell.setInvalidateListener(liveInvalidateRunnable);
            }
        }
        if (attachedLiveCell == null) {
            switchToFallbackCopy();
            return null;
        }
        return attachedLiveCell;
    }

    private void detachLiveCell() {
        if (attachedLiveCell != null) {
            attachedLiveCell.setCompactScrimProgress(0f);
            attachedLiveCell.setInvalidateListener(null);
            attachedLiveCell = null;
        }
    }

    public void switchToFallbackCopy() {
        if (!liveMode) {
            return;
        }
        detachLiveCell();
        liveMode = false;
        setClipChildren(layoutManager.canScrollVertically());
        if (onLiveFallback != null) {
            onLiveFallback.run();
        }
        ensureFallbackAdapter();
    }

    private void onLiveCellInvalidated() {
        if (!liveMode) {
            return;
        }
        if (isDrawingLiveCell) {
            postInvalidateOnAnimation();
            if (getParent() instanceof View parent) {
                parent.postInvalidateOnAnimation();
            }
        } else {
            invalidate();
            if (getParent() instanceof View parent) {
                parent.invalidate();
            }
        }
    }

    public boolean isLiveMode() {
        return liveMode;
    }

    @Nullable
    public ChatMessageCell getLiveCell() {
        return liveMode ? attachedLiveCell : null;
    }

    public boolean hasRenderableContent() {
        return liveMode ? attachedLiveCell != null : getChildCount() > 0;
    }

    public void setOnLiveFallback(@Nullable Runnable onLiveFallback) {
        this.onLiveFallback = onLiveFallback;
    }

    public void release() {
        detachLiveCell();
        clearFrozenVideoFrames();
        if (visiblePartModified) {
            visiblePartModified = false;
            request.host.restoreVisiblePart();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        detachLiveCell();
    }

    private void populateItems() {
        if (request.sourceView instanceof ChatActionCell) {
            items.add(request.messageObject);
            return;
        }

        final MessageObject.GroupedMessages group = request.groupedMessages;
        if (group != null && group.messages.size() > 1) {
            hasGroup = true;
            groupEdgePinnedTop = group.transitionParams.pinnedTop;
            groupEdgePinnedBottom = group.transitionParams.pinnedBotton;
            items.addAll(group.messages);
            for (int i = 0, count = request.chatListView.getChildCount(); i < count; i++) {
                final View child = request.chatListView.getChildAt(i);
                if (child instanceof ChatMessageCell cell) {
                    if (cell.getCurrentMessagesGroup() == group && cell.getMessageObject() != null) {
                        visibleSourceCells.put(cell.getMessageObject().getId(), cell);
                        final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
                        if (pos != null) {
                            if ((pos.flags & MessageObject.POSITION_FLAG_TOP) != 0) {
                                groupEdgePinnedTop = cell.pinnedTop;
                                groupEdgeFirstInChat = cell.firstInChat;
                            }
                            if ((pos.flags & MessageObject.POSITION_FLAG_BOTTOM) != 0) {
                                groupEdgePinnedBottom = cell.pinnedBottom;
                                groupEdgeLastInChatList = cell.lastInChatList;
                            }
                        }
                    }
                }
            }
        } else {
            items.add(request.messageObject);
            if (request.sourceView instanceof ChatMessageCell) {
                visibleSourceCells.put(request.messageObject.getId(), (ChatMessageCell) request.sourceView);
            }
        }
    }

    @Nullable
    private MessageObject itemAt(int adapterPosition) {
        if (adapterPosition < 0 || adapterPosition >= items.size()) {
            return null;
        }
        if (hasGroup && request.groupedMessages != null && request.groupedMessages.reversed) {
            return items.get(adapterPosition);
        }
        return items.get(items.size() - 1 - adapterPosition);
    }

    public void setMaxHeight(int maxHeight) {
        if (this.maxHeight != maxHeight) {
            this.maxHeight = maxHeight;
            requestLayout();
        }
    }

    public void setCompactScrimAlpha(float alpha) {
        if (compactScrimAlpha != alpha) {
            compactScrimAlpha = alpha;
            for (int i = 0, count = previewCells.size(); i < count; i++) {
                updateDeletedOpacity(previewCells.get(i));
            }
            invalidate();
        }
    }

    /** A semi-transparent deleted message becomes opaque together with the menu's backdrop, and fades back with it. */
    private void updateDeletedOpacity(@NonNull PreviewChatMessageCell cell) {
        if (cell.ayuDeleted && AyuConfig.getSemiTransparentDeletedMessages()) {
            cell.setAlpha(AndroidUtilities.lerp(0.7f, 1f, compactScrimAlpha));
        }
    }

    /** Whether the message in the chat is see-through, so that two copies of it at once look like a flash. */
    public boolean isSourceTranslucent() {
        for (int i = 0, count = visibleSourceCells.size(); i < count; i++) {
            if (visibleSourceCells.valueAt(i).getAlpha() < 1f) {
                return true;
            }
        }
        return attachedLiveCell != null && attachedLiveCell.getAlpha() < 1f;
    }

    public void setViewportReveal(boolean active, float localTop, float localBottom, float fadeScale) {
        final float clampedFade = Utilities.clamp01(fadeScale);
        final boolean changed = hasViewportReveal != active
                || (active && (Math.abs(viewportRevealTop - localTop) > 0.25f
                || Math.abs(viewportRevealBottom - localBottom) > 0.25f))
                || Math.abs(viewportFadeScale - clampedFade) > 0.005f;
        hasViewportReveal = active;
        viewportRevealTop = localTop;
        viewportRevealBottom = localBottom;
        viewportFadeScale = clampedFade;
        if (changed) {
            invalidate();
        }
    }

    public void setAvatarMaxY(boolean active, float localMaxY) {
        final boolean changed = hasAvatarMaxY != active
                || (active && Math.abs(avatarMaxY - localMaxY) > 0.25f);
        hasAvatarMaxY = active;
        avatarMaxY = localMaxY;
        if (changed) {
            invalidate();
        }
    }

    public void setOnEmptyAreaTap(@Nullable Runnable onEmptyAreaTap) {
        this.onEmptyAreaTap = onEmptyAreaTap;
    }

    public boolean isActionCell() {
        return request.sourceView instanceof ChatActionCell;
    }

    public void setVerticalScrollEnabled(boolean enabled) {
        if (enabled && liveMode) {
            switchToFallbackCopy();
        }
        layoutManager.setCanScrollVertically(enabled);
        setClipChildren(enabled);
    }

    private static boolean isCompactIncomingCell(@Nullable ChatMessageCell cell) {
        return cell != null
                && cell.isCompactMode()
                && cell.getMessageObject() != null
                && !cell.getMessageObject().isOutOwner();
    }

    private int computeCompactCellBounds(
            @NonNull ChatMessageCell cell,
            float offsetX,
            float offsetY,
            int stageW,
            int stageH,
            boolean clampVertical,
            @NonNull RectF out
    ) {
        out.setEmpty();
        if (!isCompactIncomingCell(cell)) {
            return 0;
        }
        final int kind = compactCardHelper.computeMenuBounds(cell, compactContentTmp);
        if (kind == 0) {
            return 0;
        }
        compactContentTmp.offset(offsetX, offsetY);
        if (kind == 1) {
            out.set(
                    Math.max(0f, compactContentTmp.left),
                    compactContentTmp.top,
                    Math.min(stageW, compactContentTmp.right),
                    compactContentTmp.bottom
            );
            return out.isEmpty() ? 0 : 1;
        }
        return CompactMessageCardHelper.computeCardBounds(compactContentTmp, stageW, stageH, clampVertical, out) ? 2 : 0;
    }

    public void drawLiveCompactCardUnderlay(@NonNull Canvas canvas) {
        if (!liveMode) {
            return;
        }
        final ChatMessageCell cell = syncLiveCell();
        if (cell == null) {
            return;
        }
        final int cellH = Math.max(cell.getMeasuredHeight(), getLiveVisualHeight(cell));
        drawCompactCellCard(canvas, cell, 0f, 0f, getWidth() > 0 ? getWidth() : cell.getWidth(), Math.max(getHeight(), cellH));
        skipNextLiveCompactCard = true;
    }

    public void resetLiveCompactCardUnderlay() {
        skipNextLiveCompactCard = false;
    }

    private void drawCompactCellCard(
            @NonNull Canvas canvas,
            @NonNull ChatMessageCell cell,
            float offsetX,
            float offsetY,
            int stageW,
            int stageH
    ) {
        if (!isCompactIncomingCell(cell)) {
            cell.setCompactScrimProgress(0f);
            return;
        }
        final boolean drawCard = compactScrimAlpha > 0f
                && computeCompactCellBounds(cell, offsetX, offsetY, stageW, stageH, isScrollable(), compactCardTmp) == 2;
        cell.setCompactScrimProgress(drawCard && CompactMessageCardHelper.liftsSurface(request.resourcesProvider) ? compactScrimAlpha : 0f);
        if (drawCard) {
            compactCardTmp.offset(-offsetX, -offsetY);
            compactCardHelper.drawCard(canvas, compactCardTmp, request.resourcesProvider, compactScrimAlpha);
        }
    }

    private int computeCompactGroupBounds(int stageW, int stageH, boolean clampVertical, @NonNull RectF out) {
        out.setEmpty();
        if (!hasGroup || request.groupedMessages == null) {
            return 0;
        }
        compactGroupContentTmp.setEmpty();
        boolean needsCard = false;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)
                    || cell.getCurrentMessagesGroup() != request.groupedMessages
                    || cell.getCurrentPosition() == null
                    || !isCompactIncomingCell(cell)) {
                continue;
            }
            final int kind = compactCardHelper.computeMenuBounds(cell, compactContentTmp);
            if (kind == 0) {
                continue;
            }
            if (kind == 2) {
                needsCard = true;
            }
            compactContentTmp.offset(cell.getX(), cell.getY());
            compactGroupContentTmp.union(compactContentTmp);
        }
        if (compactGroupContentTmp.isEmpty()) {
            return 0;
        }
        if (!needsCard) {
            out.set(
                    Math.max(0f, compactGroupContentTmp.left),
                    compactGroupContentTmp.top,
                    Math.min(stageW, compactGroupContentTmp.right),
                    compactGroupContentTmp.bottom
            );
            return out.isEmpty() ? 0 : 1;
        }
        return CompactMessageCardHelper.computeCardBounds(compactGroupContentTmp, stageW, stageH, clampVertical, out) ? 2 : 0;
    }

    private boolean isScrollable() {
        return !liveMode && layoutManager.canScrollVertically() && (canScrollVertically(-1) || canScrollVertically(1));
    }

    public void clearFrozenVideoFrames() {
        for (int i = 0, count = previewCells.size(); i < count; i++) {
            previewCells.get(i).clearFrozenVideoFrame();
        }
    }

    public void resetInitialScrollState() {
        scrollFromOpeningOffset = 0;
        if (!liveMode) {
            layoutManager.scrollToPositionWithOffset(0, 0);
        }
    }

    public void refreshThemeColors() {
        lastVisiblePartState.clear();
        if (liveMode) {
            final ChatMessageCell cell = syncLiveCell();
            if (cell != null) {
                cell.invalidate();
                cell.invalidateOutbounds();
            }
            invalidate();
            return;
        }
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            if (child instanceof ChatMessageCell cell) {
                cell.invalidate();
                cell.invalidateOutbounds();
            } else if (child instanceof ChatActionCell actionCell) {
                actionCell.setInvalidateColors(true);
                actionCell.invalidate();
            } else {
                child.invalidate();
            }
        }
        invalidate();
    }

    public static int getLiveVisualHeight(@NonNull ChatMessageCell cell) {
        final int baseH = cell.getHeight();
        if (baseH <= 0) {
            return baseH;
        }
        final ChatMessageTransitionParams params = cell.getTransitionParams();
        if (params.imageChangeBoundsTransition && params.animateToImageH > 0f) {
            final ImageReceiver photo = cell.getPhotoImage();
            if (photo != null && photo.getImageHeight() > 0f) {
                return Math.max(1, baseH + Math.round(photo.getImageHeight() - params.animateToImageH));
            }
        }
        if (params.animateBackgroundBoundsInner && (params.deltaBottom != 0f || params.deltaTop != 0f)) {
            return Math.max(1, baseH + Math.round(params.deltaBottom - params.deltaTop));
        }
        return baseH;
    }

    public int measureNaturalHeight(int widthPx) {
        final int w = Math.max(1, widthPx);
        maxHeight = 0;
        if (liveMode) {
            final ChatMessageCell cell = syncLiveCell();
            if (cell != null && cell.getWidth() == w && cell.getHeight() > 0) {
                return Math.max(1, getLiveVisualHeight(cell));
            }
            switchToFallbackCopy();
        }
        measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(UNBOUNDED_MEASURE_HEIGHT, MeasureSpec.AT_MOST)
        );
        int naturalHeight = Math.max(1, getMeasuredHeight());
        layout(0, 0, w, naturalHeight);
        int minTop = Integer.MAX_VALUE;
        int maxBottom = Integer.MIN_VALUE;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            minTop = Math.min(minTop, child.getTop());
            maxBottom = Math.max(maxBottom, child.getBottom());
        }
        if (minTop < maxBottom) {
            final int span = maxBottom - minTop;
            if (span > naturalHeight) {
                naturalHeight = span;
                measure(
                        MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(naturalHeight, MeasureSpec.EXACTLY)
                );
                layout(0, 0, w, naturalHeight);
            }
        }
        recordNaturalChildTops();
        return naturalHeight;
    }

    @Override
    public void onScrolled(int dx, int dy) {
        super.onScrolled(dx, dy);
        scrollFromOpeningOffset += dy;
    }

    public int getContentOffset(int naturalHeight) {
        if (liveMode) {
            return 0;
        }
        final int maxOffset = Math.max(0, naturalHeight - getHeight());
        if (maxOffset == 0) {
            return 0;
        }
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            final int naturalTop = naturalChildTops.get(getChildAdapterPosition(child), Integer.MIN_VALUE);
            if (naturalTop != Integer.MIN_VALUE) {
                return Utilities.clamp(naturalTop - child.getTop(), maxOffset, 0);
            }
        }
        return -1;
    }

    public void recordNaturalChildTops() {
        naturalChildTops.clear();
        float groupOriginY = Float.NaN;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            final int position = getChildAdapterPosition(child);
            if (position != NO_POSITION) {
                final int top = child.getTop();
                naturalChildTops.put(position, top);
                if (hasGroup && !Float.isFinite(groupOriginY) && child instanceof PreviewChatMessageCell previewCell) {
                    final float srcY = previewCell.getSourceGradientY();
                    if (Float.isFinite(srcY)) {
                        groupOriginY = srcY - top;
                    }
                }
            }
        }
        if (hasGroup && Float.isFinite(groupOriginY)) {
            for (int i = 0, count = getChildCount(); i < count; i++) {
                final View child = getChildAt(i);
                if (child instanceof PreviewChatMessageCell previewCell && !Float.isFinite(previewCell.getSourceGradientY())) {
                    final int position = getChildAdapterPosition(child);
                    final int top = naturalChildTops.get(position, Integer.MIN_VALUE);
                    if (top != Integer.MIN_VALUE) {
                        previewCell.setSourceGradientY(groupOriginY + top);
                    }
                }
            }
        }
    }

    public int getNaturalTop(@NonNull MessageObject message) {
        if (liveMode) {
            return MessageMenuController.isSameMessage(request.messageObject, message) ? 0 : Integer.MIN_VALUE;
        }
        for (int i = 0, count = items.size(); i < count; i++) {
            if (MessageMenuController.isSameMessage(itemAt(i), message)) {
                return naturalChildTops.get(i, Integer.MIN_VALUE);
            }
        }
        return Integer.MIN_VALUE;
    }

    public float getTouchAnchorY(float touchYInSource) {
        if (liveMode && attachedLiveCell != null) {
            return Utilities.clamp(touchYInSource, Math.max(0, attachedLiveCell.getHeight() - 1), 0);
        }
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            if (itemAt(getChildAdapterPosition(child)) == request.messageObject) {
                return child.getY() + Utilities.clamp(touchYInSource, Math.max(0, child.getHeight() - 1), 0);
            }
        }
        return Float.NaN;
    }

    public int scrollToInitialOffset(int offsetY, int naturalHeight, int viewportHeight) {
        if (!layoutManager.canScrollVertically() || getChildCount() == 0) {
            return 0;
        }
        final int maxScroll = Math.max(0, naturalHeight - viewportHeight);
        if (maxScroll <= 0) {
            return 0;
        }
        final int targetTop = Utilities.clamp(offsetY, maxScroll, 0);
        final int measuredTop = getContentOffset(naturalHeight);
        final int currentTop = measuredTop >= 0 ? measuredTop : maxScroll;
        final int dy = targetTop - currentTop;
        scrollFromOpeningOffset = 0;
        if (dy != 0) {
            scrollBy(0, dy);
        }
        final int top = Utilities.clamp(currentTop + scrollFromOpeningOffset, maxScroll, 0);
        scrollFromOpeningOffset = 0;
        return top;
    }

    public void computeBubbleBounds(@NonNull RectF out, boolean forLayout) {
        out.setEmpty();
        if (liveMode) {
            final ChatMessageCell cell = syncLiveCell();
            if (cell == null) {
                return;
            }
            final int w = getWidth() > 0 ? getWidth() : cell.getWidth();
            final int liveH = Math.max(1, getLiveVisualHeight(cell));
            final int h = Math.max(getHeight(), liveH);
            if (computeCompactCellBounds(cell, 0f, 0f, w, h, false, compactCardTmp) != 0) {
                out.set(compactCardTmp);
                return;
            }
            final float cl;
            final float cr;
            final float ct;
            final float cb;
            final ChatMessageTransitionParams params = cell.getTransitionParams();
            final ImageReceiver photo = cell.getPhotoImage();
            if (params.imageChangeBoundsTransition && cell.getMessageObject() != null
                    && cell.getMessageObject().isRoundVideo()
                    && photo != null && photo.getImageWidth() > 0f && photo.getImageHeight() > 0f) {
                cl = photo.getImageX();
                cr = photo.getImageX() + photo.getImageWidth();
                ct = cell.getPaddingTop() + photo.getImageY();
                cb = ct + photo.getImageHeight();
            } else {
                final int bgLeft = cell.getBackgroundDrawableLeft();
                final int bgRight = cell.getBackgroundDrawableRight();
                if (bgRight > bgLeft) {
                    final int edgeInset = forLayout ? dp(cell.isDrawPinnedBottom() ? 2 : 8) : 0;
                    final float dLeft = params.animateBackgroundBoundsInner ? params.deltaLeft : 0f;
                    final float dRight = params.animateBackgroundBoundsInner ? params.deltaRight : 0f;
                    final float dTop = params.animateBackgroundBoundsInner ? params.deltaTop : 0f;
                    final float dBottom = params.animateBackgroundBoundsInner ? params.deltaBottom : 0f;
                    cl = bgLeft + dLeft + (request.isOut() ? 0 : edgeInset);
                    cr = bgRight + dRight - (request.isOut() ? edgeInset : 0);
                    ct = cell.getPaddingTop() + cell.getBackgroundDrawableTop() + dTop;
                    cb = cell.getPaddingTop() + cell.getBackgroundDrawableBottom() + dBottom;
                } else {
                    cl = cell.getBoundsLeft();
                    cr = cell.getBoundsRight();
                    ct = 0f;
                    cb = liveH;
                }
            }
            if (cl < cr && ct < cb) {
                out.set(Math.max(0f, cl), Math.max(0f, ct), Math.min(w, cr), Math.min(h, cb));
            }
            return;
        }
        final int count = getChildCount();
        if (count == 0) {
            return;
        }
        if (hasGroup && request.groupedMessages != null) {
            if (computeCompactGroupBounds(getWidth(), getHeight(), false, compactCardTmp) != 0) {
                out.set(compactCardTmp);
                return;
            }
        } else if (count == 1 && getChildAt(0) instanceof ChatMessageCell cell) {
            if (computeCompactCellBounds(cell, cell.getX(), cell.getY(), getWidth(), getHeight(), false, compactCardTmp) != 0) {
                out.set(compactCardTmp);
                return;
            }
        }
        float left = Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float right = -Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (child instanceof ChatActionCell actionCell) {
                final float cl = child.getX() + actionCell.getBoundsLeft();
                final float cr = child.getX() + actionCell.getBoundsRight();
                final float ct = child.getY();
                final float cb = child.getY() + child.getHeight();
                left = Math.min(left, cl);
                top = Math.min(top, ct);
                right = Math.max(right, cr);
                bottom = Math.max(bottom, cb);
            } else if (child instanceof ChatMessageCell cell) {
                final float cl;
                final float cr;
                final float ct;
                final float cb;
                final int bgLeft = cell.getBackgroundDrawableLeft();
                final int bgRight = cell.getBackgroundDrawableRight();
                if (bgRight > bgLeft) {
                    final int edgeInset = forLayout ? dp(cell.isDrawPinnedBottom() ? 2 : 8) : 0;
                    cl = child.getX() + bgLeft + (request.isOut() ? 0 : edgeInset);
                    cr = child.getX() + bgRight - (request.isOut() ? edgeInset : 0);
                    ct = child.getY() + cell.getPaddingTop() + cell.getBackgroundDrawableTop();
                    cb = child.getY() + cell.getPaddingTop() + cell.getBackgroundDrawableBottom();
                } else {
                    cl = child.getX() + cell.getBoundsLeft();
                    cr = child.getX() + cell.getBoundsRight();
                    ct = child.getY();
                    cb = child.getY() + child.getHeight();
                }
                left = Math.min(left, cl);
                top = Math.min(top, ct);
                right = Math.max(right, cr);
                bottom = Math.max(bottom, cb);
            }
        }
        if (left < right && top < bottom) {
            out.set(Math.max(0f, left), Math.max(0f, top), Math.min(getWidth(), right), Math.min(getHeight(), bottom));
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (liveMode) {
            final ChatMessageCell cell = attachedLiveCell != null ? attachedLiveCell : syncLiveCell();
            if (liveMode) {
                final int w = Math.max(1, MeasureSpec.getSize(widthSpec));
                int h = cell != null && cell.getHeight() > 0 ? Math.max(1, getLiveVisualHeight(cell)) : 1;
                if (maxHeight > 0) {
                    h = Math.min(h, maxHeight);
                }
                final int mode = MeasureSpec.getMode(heightSpec);
                final int specSize = MeasureSpec.getSize(heightSpec);
                if (mode == MeasureSpec.EXACTLY) {
                    h = specSize;
                } else if (mode == MeasureSpec.AT_MOST) {
                    h = Math.min(h, specSize);
                }
                setMeasuredDimension(w, Math.max(1, h));
                return;
            }
        }
        if (maxHeight > 0) {
            final int specSize = MeasureSpec.getSize(heightSpec);
            final int cap = specSize > 0 ? Math.min(specSize, maxHeight) : maxHeight;
            heightSpec = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (liveMode) {
            return;
        }
        super.onLayout(changed, l, t, r, b);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                potentialTap = true;
                if (!isScrollable()) {
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (potentialTap && Math.hypot(e.getX() - downX, e.getY() - downY) > AndroidUtilities.touchSlop) {
                    potentialTap = false;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (potentialTap) {
                    potentialTap = false;
                    if (onEmptyAreaTap != null) {
                        onEmptyAreaTap.run();
                    }
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                potentialTap = false;
                break;
        }
        if (!isScrollable()) {
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (liveMode) {
            final ChatMessageCell cell = syncLiveCell();
            if (cell != null) {
                drawLiveCell(canvas, cell);
                return;
            }
        }
        updateVisibleParts();

        final float clipTop = hasViewportReveal ? viewportRevealTop : getScrollY();
        final float clipBottom = hasViewportReveal ? viewportRevealBottom : (getScrollY() + getHeight());
        final boolean scrollable = layoutManager.canScrollVertically();
        final float topAlpha = scrollable ? topFade.set(canScrollVertically(-1)) * viewportFadeScale : 0f;
        final float bottomAlpha = scrollable ? bottomFade.set(canScrollVertically(1)) * viewportFadeScale : 0f;
        final boolean needFadeLayer = (topAlpha > 0f || bottomAlpha > 0f) && clipBottom > clipTop;

        final int layerSave = needFadeLayer
                ? canvas.saveLayerAlpha(0, clipTop, getWidth(), clipBottom, 0xFF)
                : -1;

        drawGroupBackgrounds(canvas);
        super.dispatchDraw(canvas);
        drawGroupOverlays(canvas);

        if (needFadeLayer) {
            final int fadeH = dp(16);
            if (topAlpha > 0f) {
                AndroidUtilities.rectTmp.set(0, clipTop, getWidth(), clipTop + fadeH);
                gradientClip.draw(canvas, AndroidUtilities.rectTmp, true, topAlpha);
            }
            if (bottomAlpha > 0f) {
                AndroidUtilities.rectTmp.set(0, clipBottom - fadeH, getWidth(), clipBottom);
                gradientClip.draw(canvas, AndroidUtilities.rectTmp, false, bottomAlpha);
            }
            canvas.restoreToCount(layerSave);
        }

        drawAvatars(canvas);
    }

    private void updateVisibleParts() {
        final int hostHeight = Math.max(1, coordinateHostView.getMeasuredHeight());
        final int hostWidth = Math.max(1, coordinateHostView.getMeasuredWidth());
        final int listHeight = request.chatListView.getMeasuredHeight() > 0 ? request.chatListView.getMeasuredHeight() : hostHeight;
        final int listWidth = request.chatListView.getMeasuredWidth() > 0 ? request.chatListView.getMeasuredWidth() : hostWidth;
        final int viewportHeight = getHeight() > 0 ? getHeight() : hostHeight;
        final int revealTop = hasViewportReveal ? Math.round(viewportRevealTop) : 0;
        final int revealBottom = hasViewportReveal ? Math.round(viewportRevealBottom) : viewportHeight;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            final float y = ViewPositionWatcher.computeYCoordinateInParent(child, coordinateHostView);
            if (child instanceof PreviewChatMessageCell cell) {
                final int childTop = Math.round(child.getY());
                final int viewTop = Utilities.clamp(revealTop - childTop, child.getMeasuredHeight(), 0);
                final int viewBottom = Math.min(child.getMeasuredHeight(), Math.max(viewTop, revealBottom - childTop));
                final int visibleH = Math.max(0, viewBottom - viewTop);
                final int parentW = cell.getSourceParentWidth(listWidth);
                final int parentH = cell.getSourceParentHeight(listHeight);
                final int bgH = cell.getSourceBackgroundHeight(parentH);
                final float serviceTop = cell.getSourceVisibleTop(y);
                final int yBits = Float.floatToIntBits(serviceTop);
                VisiblePartState state = lastVisiblePartState.get(child);
                if (state != null && state.matches(viewTop, visibleH, parentW, parentH, yBits)) {
                    continue;
                }
                if (state == null) {
                    state = new VisiblePartState();
                    lastVisiblePartState.put(child, state);
                }
                state.set(viewTop, visibleH, parentW, parentH, yBits);
                cell.setVisiblePart(
                        viewTop,
                        visibleH,
                        parentH,
                        cell.getSourceParentViewTopOffset(),
                        serviceTop,
                        parentW,
                        bgH,
                        cell.getSourceBlurredViewTopOffset(),
                        cell.getSourceBlurredViewBottomOffset(),
                        0
                );
            } else if (child instanceof ChatActionCell) {
                ((ChatActionCell) child).setVisiblePart(y, hostHeight);
            }
        }
    }

    private void drawGroupBackgrounds(@NonNull Canvas canvas) {
        if (!hasGroup || request.groupedMessages == null) {
            return;
        }
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        boolean pinnedTop = false;
        boolean pinnedBottom = false;
        ChatMessageCell anchorCell = null;

        final float groupScrimProgress = CompactMessageCardHelper.liftsSurface(request.resourcesProvider) ? compactScrimAlpha : 0f;
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
            if (cell.getCurrentMessagesGroup() != request.groupedMessages || pos == null) {
                continue;
            }
            if (anchorCell == null) {
                anchorCell = cell;
            }
            if (isCompactIncomingCell(cell)) {
                cell.setCompactScrimProgress(groupScrimProgress);
            } else {
                cell.setCompactScrimProgress(0f);
            }
            if ((pos.flags & MessageObject.POSITION_FLAG_TOP) != 0) {
                pinnedTop = cell.isPinnedTop();
            }
            if ((pos.flags & MessageObject.POSITION_FLAG_BOTTOM) != 0) {
                pinnedBottom = cell.isPinnedBottom();
            }
            final int cellY = Math.round(cell.getY());
            final int cellX = Math.round(cell.getX());
            int cl = cellX + cell.getBackgroundDrawableLeft();
            int cr = cellX + cell.getBackgroundDrawableRight();
            int ct = cellY + cell.getPaddingTop() + cell.getBackgroundDrawableTop();
            int cb = cellY + cell.getPaddingTop() + cell.getBackgroundDrawableBottom();
            if ((pos.flags & MessageObject.POSITION_FLAG_TOP) == 0) {
                ct -= dp(10);
            }
            if ((pos.flags & MessageObject.POSITION_FLAG_BOTTOM) == 0) {
                cb += dp(10);
            }
            if (cl < left) left = cl;
            if (ct < top) top = ct;
            if (cr > right) right = cr;
            if (cb > bottom) bottom = cb;
        }

        if (anchorCell != null && left < right && top < bottom) {
            if (isCompactIncomingCell(anchorCell)
                    && compactScrimAlpha > 0f
                    && computeCompactGroupBounds(getWidth(), getHeight(), isScrollable(), compactCardTmp) == 2) {
                compactCardHelper.drawCard(canvas, compactCardTmp, request.resourcesProvider, compactScrimAlpha);
            }
            final float x = anchorCell.getNonAnimationTranslationX(true);
            int gradientTopOffset = 0;
            if (anchorCell instanceof PreviewChatMessageCell previewCell) {
                final float srcY = previewCell.getSourceGradientY();
                if (Float.isFinite(srcY)) {
                    gradientTopOffset = Math.round(srcY - previewCell.getY());
                }
            }
            anchorCell.drawBackground(canvas, Math.round(left + x), top, Math.round(right + x), bottom, pinnedTop, pinnedBottom, false, gradientTopOffset);
        }
    }

    private void drawGroupOverlays(@NonNull Canvas canvas) {
        if (!hasGroup || request.groupedMessages == null) {
            return;
        }
        final int count = getChildCount();

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
            if (cell.getCurrentMessagesGroup() == null || pos == null || !pos.last) {
                continue;
            }
            cell.setInvalidatesParent(true);
            canvas.save();
            canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
            cell.drawTime(canvas, cell.getAlpha(), true);
            canvas.restore();
            cell.setInvalidatesParent(false);
        }

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
            if (cell.getCurrentMessagesGroup() == null || pos == null || pos.minX != 0 || pos.minY != 0 || !cell.hasNameLayout()) {
                continue;
            }
            cell.setInvalidatesParent(true);
            canvas.save();
            canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
            cell.drawNamesLayout(canvas, cell.getAlpha());
            canvas.restore();
            cell.setInvalidatesParent(false);
        }

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
            final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
            if (group == null || pos == null) {
                continue;
            }
            if (group.isDocuments && (pos.flags & MessageObject.POSITION_FLAG_BOTTOM) == 0) {
                continue;
            }
            if ((pos.flags & cell.captionFlag()) != 0 && (pos.flags & MessageObject.POSITION_FLAG_LEFT) != 0) {
                cell.setInvalidatesParent(true);
                canvas.save();
                canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
                cell.drawCaptionLayout(canvas, false, cell.getCaptionAlpha());
                canvas.restore();
                cell.setInvalidatesParent(false);
            }
        }

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();
            final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
            if (group == null || pos == null) {
                continue;
            }
            if ((pos.flags & MessageObject.POSITION_FLAG_BOTTOM) != 0 && (pos.flags & MessageObject.POSITION_FLAG_LEFT) != 0) {
                cell.setInvalidatesParent(true);
                canvas.save();
                canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
                cell.drawReactionsLayout(canvas, cell.getGroupAlpha(), null);
                if ((pos.flags & cell.captionFlag()) == 0) {
                    cell.drawCommentLayout(canvas, cell.getAlpha());
                }
                canvas.restore();
                cell.setInvalidatesParent(false);
            }
        }

        for (int i = 0; i < count; i++) {
            final View child = getChildAt(i);
            if (!(child instanceof ChatMessageCell cell)) {
                continue;
            }
            if (cell.getCurrentMessagesGroup() == null || cell.getCurrentPosition() == null || !cell.hasOutboundsContent()) {
                continue;
            }
            cell.setInvalidatesParent(true);
            canvas.save();
            canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
            cell.drawOutboundsContent(canvas);
            canvas.restore();
            cell.setInvalidatesParent(false);
        }
    }

    @Override
    public boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        if (child instanceof ChatActionCell actionCell) {
            if (actionCell.hasGradientService()) {
                canvas.save();
                canvas.translate(actionCell.getX() + actionCell.sideMenuWidth / 2f, actionCell.getY() + actionCell.getPaddingTop());
                actionCell.drawBackground(canvas, true);
                actionCell.drawReactions(canvas, true, null);
                canvas.restore();
            }
            final boolean result = super.drawChild(canvas, child, drawingTime);
            canvas.save();
            canvas.translate(actionCell.getX(), actionCell.getY());
            actionCell.drawOutboundsContent(canvas);
            canvas.restore();
            return result;
        }

        if (!(child instanceof ChatMessageCell cell)) {
            return super.drawChild(canvas, child, drawingTime);
        }

        final MessageObject.GroupedMessages group = cell.getCurrentMessagesGroup();

        cell.setInvalidatesParent(true);
        if (group == null) {
            canvas.save();
            canvas.translate(cell.getX(), cell.getY());
            if (cell.drawBackgroundInParent()) {
                canvas.save();
                canvas.translate(0, cell.getPaddingTop());
                cell.drawBackgroundInternal(canvas, true);
                canvas.restore();
            }
            drawCompactCellCard(canvas, cell, cell.getX(), cell.getY(), getWidth(), getHeight());
            canvas.restore();
        }

        final boolean result = super.drawChild(canvas, child, drawingTime);

        if (group == null && cell.hasOutboundsContent()) {
            canvas.save();
            canvas.translate(cell.getX(), cell.getY() + cell.getPaddingTop());
            cell.drawOutboundsContent(canvas);
            canvas.restore();
        }

        cell.setInvalidatesParent(false);
        return result;
    }

    private void drawLiveCell(@NonNull Canvas canvas, @NonNull ChatMessageCell cell) {
        final int cellH = Math.max(cell.getMeasuredHeight(), getLiveVisualHeight(cell));
        if (cellH > 0 && (cell.childPosition != 0 || cell.visibleHeight < cellH || cell.childPosition2 != 0)) {
            visiblePartModified = true;
            cell.setVisiblePart(
                    0,
                    cellH,
                    cell.visibleParent,
                    cell.visibleParentOffset,
                    cell.visibleTop,
                    cell.parentWidth,
                    cell.backgroundHeight,
                    cell.blurredViewTopOffset,
                    cell.blurredViewBottomOffset,
                    0
            );
        }
        final boolean skipCompactCard = skipNextLiveCompactCard;
        skipNextLiveCompactCard = false;
        isDrawingLiveCell = true;
        cell.setInvalidatesParent(true);
        final float opacity = AndroidUtilities.lerp(cell.getAlpha(), 1f, compactScrimAlpha);
        // the compact card sticks out of the cell, and a layer without bounds is cut to the view
        final int layerOverflow = dp(16);
        final int save = opacity < 1f
                ? canvas.saveLayerAlpha(0f, -layerOverflow, Math.max(getWidth(), cell.getWidth()), Math.max(getHeight(), cellH) + layerOverflow, Math.round(0xFF * opacity))
                : canvas.save();
        cell.setDrawOpaque(true);
        try {
            if (cell.drawBackgroundInParent()) {
                canvas.save();
                canvas.translate(0f, cell.getPaddingTop());
                cell.drawBackgroundInternal(canvas, true);
                canvas.restore();
            }
            if (!skipCompactCard) {
                drawCompactCellCard(canvas, cell, 0f, 0f, getWidth() > 0 ? getWidth() : cell.getWidth(), Math.max(getHeight(), cellH));
            }
            cell.draw(canvas);
            if (cell.getTransitionParams().animateBackgroundBoundsInner) {
                final float alpha = cell.shouldDrawAlphaLayer() ? cell.getAlpha() : 1f;
                canvas.save();
                canvas.translate(0f, cell.getPaddingTop());
                cell.drawTime(canvas, alpha, true);
                if (cell.hasNameLayout()) {
                    cell.drawNamesLayout(canvas, alpha);
                }
                cell.drawCaptionLayout(canvas, false, alpha);
                cell.drawCommentLayout(canvas, alpha);
                cell.drawReactionsLayout(canvas, alpha, null);
                canvas.restore();
            }
            if (cell.hasOutboundsContent()) {
                canvas.save();
                canvas.translate(0f, cell.getPaddingTopAnimated());
                cell.drawOutboundsContent(canvas);
                canvas.restore();
            }
            canvas.restoreToCount(save);
            cell.setDrawOpaque(false);
            // outside the layer, the avatar fades the way the chat fades it
            drawLiveCellAvatar(canvas, cell, opacity);
        } finally {
            cell.setDrawOpaque(false);
            canvas.restoreToCount(save);
            cell.setInvalidatesParent(false);
            isDrawingLiveCell = false;
        }
    }

    private void drawLiveCellAvatar(@NonNull Canvas canvas, @NonNull ChatMessageCell cell, float opacity) {
        final ImageReceiver avatar = cell.getAvatarImage();
        if (avatar == null || !cell.needDrawAvatarOutside() || cell.sideMenuAlpha >= 1f) {
            return;
        }
        if (cell.drawPinnedBottom() && !request.sourceHasStickyAvatar) {
            return;
        }
        final int top = Math.round(cell.getPaddingTopAnimated());
        final int cellBottom = top + cell.getLayoutHeight() + Math.round(cell.getTransitionParams().deltaBottom);
        final int maxY = hasAvatarMaxY
                ? Math.round(avatarMaxY)
                : hasViewportReveal ? Math.round(viewportRevealBottom) : (getMeasuredHeight() - getPaddingBottom());
        int y;
        if (cell.isPlayingRound() || cell.getTransitionParams().animatePlayingRound) {
            if (cell.getTransitionParams().animatePlayingRound) {
                float progressLocal = cell.getTransitionParams().animateChangeProgress;
                if (!cell.isPlayingRound()) {
                    progressLocal = 1f - progressLocal;
                }
                final int toY = Math.min(cellBottom, maxY);
                y = Math.round(cellBottom * progressLocal + toY * (1f - progressLocal));
            } else {
                y = cellBottom;
            }
        } else {
            y = Math.min(maxY, cellBottom);
            if (y - dp(48) < top) {
                y = top + dp(48);
            }
            if (y > cellBottom) {
                y = cellBottom;
            }
        }
        final float oldY = avatar.getImageY();
        final float oldAlpha = avatar.getAlpha();
        final boolean oldVisible = avatar.getVisible();
        final float tx = cell.getSlidingOffsetX() + cell.getCheckBoxTranslation();
        canvas.save();
        if (tx != 0f) {
            canvas.translate(tx, 0f);
        }
        avatar.setImageY(y - dp(44));
        avatar.setAlpha((1f - cell.sideMenuAlpha) * opacity);
        avatar.setVisible(true, false);
        if (cell.sideMenuAlpha > 0f) {
            canvas.scale(1f - cell.sideMenuAlpha, 1f - cell.sideMenuAlpha, avatar.getImageX2(), avatar.getImageY2());
            canvas.translate(dp(24) * cell.sideMenuAlpha, 0f);
        }
        cell.drawAvatarWithOnlineStatus(canvas, avatar);
        canvas.restore();
        avatar.setImageY(oldY);
        avatar.setAlpha(oldAlpha);
        avatar.setVisible(oldVisible, false);
    }

    private void drawAvatars(@NonNull Canvas canvas) {
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final View child = getChildAt(i);
            if (child instanceof ChatMessageCell) {
                drawCellAvatar(canvas, (ChatMessageCell) child);
            }
        }
    }

    private void drawCellAvatar(@NonNull Canvas canvas, @NonNull ChatMessageCell cell) {
        final ImageReceiver avatar = cell.getAvatarImage();
        if (avatar == null || !cell.needDrawAvatarOutside() || cell.sideMenuAlpha >= 1f) {
            return;
        }
        if (cell.drawPinnedBottom() && !request.sourceHasStickyAvatar) {
            return;
        }
        final int cellTop = Math.round(cell.getY()) + cell.getPaddingTop();
        final int top = hasGroup ? getPaddingTop() : cellTop;
        final int cellBottom = cellTop + cell.getLayoutHeight() + Math.round(cell.getDeltaBottom());
        final int maxY = hasAvatarMaxY
                ? Math.round(avatarMaxY)
                : hasViewportReveal ? Math.round(viewportRevealBottom) : (getMeasuredHeight() - getPaddingBottom());
        int y = Math.min(maxY, cellBottom);
        if (y - dp(48) < top) {
            y = top + dp(48);
        }
        if (y > cellBottom) {
            y = cellBottom;
        }
        final float tx = cell.getSlidingOffsetX() + cell.getCheckBoxTranslation();
        canvas.save();
        if (tx != 0f) {
            canvas.translate(tx, 0f);
        }
        avatar.setImageY(y - dp(44));
        avatar.setAlpha((1f - cell.sideMenuAlpha) * cell.getAlpha());
        avatar.setVisible(true, false);
        if (cell.sideMenuAlpha > 0f) {
            canvas.scale(1f - cell.sideMenuAlpha, 1f - cell.sideMenuAlpha, avatar.getImageX2(), avatar.getImageY2());
            canvas.translate(dp(24) * cell.sideMenuAlpha, 0f);
        }
        cell.drawAvatarWithOnlineStatus(canvas, avatar);
        canvas.restore();
    }

    private final class StageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @Override
        public int getItemViewType(int position) {
            if (request.sourceView instanceof ChatActionCell) {
                final MessageObject msg = itemAt(position);
                return (msg != null ? ChatItemType.actionCard(msg) : ((ChatActionCell) request.sourceView).getItemType()).viewType();
            }
            return ChatItemType.MESSAGE.viewType();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            final ChatItemType itemType = ChatItemType.of(viewType);
            if (itemType.isAction()) {
                final ChatActionCell actionCell = ChatActionCell.create(getContext(), itemType, true, request.resourcesProvider);
                actionCell.setInvalidateColors(true);
                final ChatActionCell.ChatActionCellDelegate srcDelegate = request.sourceView instanceof ChatActionCell
                        ? ((ChatActionCell) request.sourceView).getDelegate()
                        : null;
                actionCell.setDelegate(new ReadOnlyActionDelegate(srcDelegate));
                return new Holder(actionCell);
            }
            final PreviewChatMessageCell messageCell = new PreviewChatMessageCell(
                    getContext(),
                    request.currentAccount,
                    request.sharedResources,
                    request.resourcesProvider,
                    coordinateHostView
            );
            previewCells.add(messageCell);
            final Holder holder = new Holder(messageCell);
            if (hasGroup) {
                holder.setIsRecyclable(false);
            }
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            final MessageObject msg = itemAt(position);
            if (msg == null) {
                return;
            }
            if (holder.itemView instanceof ChatActionCell target && request.sourceView instanceof ChatActionCell src) {
                target.isAllChats = src.isAllChats;
                target.isSideMenued = src.isSideMenued;
                target.sideMenuWidth = src.sideMenuWidth;
                target.isForum = src.isForum;
                target.isMonoForum = src.isMonoForum;
                target.isBotForum = src.isBotForum;
                target.firstInChat = src.firstInChat;
                target.setShowTopic(true);
                target.setSpoilersSuppressed(false);
                target.setMessageObject(msg, true);
                return;
            }

            if (holder.itemView instanceof PreviewChatMessageCell target && request.sourceView instanceof ChatMessageCell) {
                ChatMessageCell matched = visibleSourceCells.get(msg.getId());
                if (matched != null && !MessageMenuController.isSameMessage(matched.getMessageObject(), msg)) {
                    matched = null;
                }
                final ChatMessageCell src = matched != null ? matched : (ChatMessageCell) request.sourceView;
                final MessageObject.GroupedMessages group = hasGroup ? request.groupedMessages : null;

                final boolean pinnedBottom;
                final boolean pinnedTop;
                final boolean firstInChat;
                final boolean lastInChatList;
                if (matched != null) {
                    pinnedBottom = matched.pinnedBottom;
                    pinnedTop = matched.pinnedTop;
                    firstInChat = matched.firstInChat;
                    lastInChatList = matched.lastInChatList;
                } else if (group != null) {
                    final MessageObject.GroupedMessagePosition pos = group.getPosition(msg);
                    final boolean isTopRow = pos != null && (pos.flags & MessageObject.POSITION_FLAG_TOP) != 0;
                    final boolean isBottomRow = pos != null && (pos.flags & MessageObject.POSITION_FLAG_BOTTOM) != 0;
                    pinnedTop = !isTopRow || groupEdgePinnedTop;
                    pinnedBottom = !isBottomRow || groupEdgePinnedBottom;
                    firstInChat = isTopRow && groupEdgeFirstInChat;
                    lastInChatList = isBottomRow && groupEdgeLastInChatList;
                } else {
                    pinnedBottom = sourcePinnedBottom;
                    pinnedTop = sourcePinnedTop;
                    firstInChat = sourceFirstInChat;
                    lastInChatList = sourceLastInChatList;
                }

                final Bitmap frozen = msg.getId() == request.frozenVideoMessageId ? request.frozenVideoFrame : null;
                target.bindFromSource(src, matched != null, msg, group, pinnedBottom, pinnedTop, firstInChat, lastInChatList, frozen);
                updateDeletedOpacity(target);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
