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

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.view.AttachedSurfaceControl;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceControl;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.window.SurfaceSyncGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.MessageMenuGroupingMode;
import com.exteragram.messenger.messagemenu.MessageMenuController;
import com.exteragram.messenger.messagemenu.MessageMenuRequest;
import com.exteragram.messenger.messagemenu.appearance.MessageMenuBackdrop;
import com.exteragram.messenger.messagemenu.appearance.MessageMenuStyleHelper;
import com.exteragram.messenger.messagemenu.appearance.MessageMenuWindow;
import com.exteragram.messenger.messagemenu.motion.MessageMenuAnimator;
import com.exteragram.messenger.messagemenu.stage.MenuVideoOverlay;
import com.exteragram.messenger.messagemenu.stage.MessageStageView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.ChatMessageTransitionParams;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.Reactions.CustomEmojiReactionsWindow;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.chat.layouts.ChatActivityFadeView;
import org.telegram.ui.Components.spoilers.SpoilerEffect2;
import org.telegram.ui.GradientClip;

import java.util.ArrayList;
import java.util.List;

public final class ElevatedMessageMenuDialog extends Dialog {

    private static final int MIN_VERTICAL_EDGE_MARGIN_DP = 6;
    private static final int MAX_MENU_WIDTH_DP = 304;
    private static final int MAX_REACTIONS_WIDTH_DP = 320;
    private static final int REACTIONS_PAD_H_DP = 8;
    private static final int REACTIONS_PAD_V_DP = 4;
    private static final int REACTIONS_PILL_HEIGHT_DP = 48;
    private static final int REACTIONS_HINT_EXTRA_WIDTH_DP = 64;
    private static final int STACK_EDGE_FADE_HEIGHT_DP = 30;

    public final MessageMenuRequest request;
    private final Window sourceWindow;
    private final Runnable onFinalClosed;

    private final MenuWindowView windowView;
    private final StackScrollView stackViewport;
    private final FrameLayout stageHost;
    private final MenuStackLayout menuStack;
    private final ReactionsHost reactionsHost;
    private final MessageMenuBackdrop backdrop;
    private final MessageMenuAnimator animator;
    private final StageLayer stageLayer;
    private final MessageStageView stageView;
    @Nullable
    private final MenuVideoOverlay videoOverlay;
    private final MessageMenuLayoutHelper.Input layoutInput = new MessageMenuLayoutHelper.Input();
    private final MessageMenuLayoutHelper.Result layoutResult = new MessageMenuLayoutHelper.Result();
    private final Rect menuBgPaddings = new Rect();
    private final RectF naturalBubbleBounds = new RectF();
    private final RectF bubbleBoundsTmp = new RectF();
    private final int[] locTmp1 = new int[2];
    private final int[] locTmp2 = new int[2];
    private final int[] edgeLocTmp1 = new int[2];
    private final int[] edgeLocTmp2 = new int[2];
    private final int[] clipBoundsTmp = new int[2];
    private final float[] stageClipTmp = new float[2];
    private final GradientClip stackGradientClip = new GradientClip();
    private final GradientClip reactionsGradientClip = new GradientClip();
    private final RectF stackFadeRect = new RectF();
    private final RectF reactionsFadeRect = new RectF();
    private static final class BulletinOverlayEntry {
        View view;
        float dx;
        float dy;
        final RectF rect = new RectF();
    }

    private final RectF sideOverlayRect = new RectF();
    private final RectF bulletinOverlayRect = new RectF();
    private final ArrayList<BulletinOverlayEntry> bulletinOverlays = new ArrayList<>(2);
    private int bulletinOverlayCount;
    private final Paint sideControlsOverlayPaint = new Paint();
    private final Runnable reflowRunnable = this::reflowIfActive;
    private final Runnable firstFrameFallback = this::onFirstFrameFallback;

    private final View primaryMenuView;
    private final List<FrameLayout> bottomCardWrappers = new ArrayList<>();
    @Nullable
    private ReactionsContainerLayout reactionsView;

    private Insets systemInsets = Insets.NONE;
    private float originStageY;
    private float originClipTop;
    private float originClipBottom;
    private float originAvatarMaxY;
    private boolean originAvailable = true;
    private int messageNaturalHeight;
    private int measuredStageWidth;
    private int lastStageMaxHeight = -1;
    private long lastLiveHorizontalKey = Long.MIN_VALUE;
    private boolean pendingStageRemeasure;
    private int appliedStageScrollY;
    private int lastSafeLeft;
    private int lastSafeTop;
    private int lastSafeRight;
    private int lastSafeBottom;
    private boolean hasNaturalBubbleBounds;
    private boolean layoutInitialized;
    private boolean openAnimationRequested;
    private boolean openAnimationFinished;
    private boolean initialScrollApplied;
    private boolean sourceHiddenInList;
    private boolean capturingBlur;
    private boolean spoilersPaused;
    private boolean reactionsEntered;
    private boolean reactionsDrivenBySpatial;
    private boolean focusable;
    private boolean dismissing;
    private boolean dismissingWithAlpha;
    private boolean menuHiddenForCustomEmojiOnDismiss;
    private boolean cleanedUp;
    private boolean dismissCallbackFired;
    private float fadeStageClipTop;
    private float fadeStageClipBottom;
    private float fadeStageStartProgress;
    private float swipeBackProgress;
    private float customEmojiEnterProgress;
    private boolean wasDrawingListEdge;
    private boolean wasDrawingBulletinOverlay;
    private float lastListCutTop = Float.NaN;
    private float lastListCutBottom = Float.NaN;
    private float lastListTranslateY = Float.NaN;
    @Nullable
    private MessageObject originAnchor;
    private float returnStartY;
    private float returnStartProgress;
    private final ViewTreeObserver.OnPreDrawListener sourcePreDrawListener = this::onSourcePreDraw;
    @Nullable
    private ViewTreeObserver sourcePreDrawObserver;
    private boolean trackingLiveSource;
    private boolean trackingReturnSource;
    private boolean returnDrawFired;
    @Nullable
    private ViewTreeObserver pendingReturnDrawObserver;
    @Nullable
    private ViewTreeObserver.OnDrawListener pendingReturnDrawListener;
    @Nullable
    private Runnable pendingReturnFallback;
    @Nullable
    private ValueAnimator reflowAnimator;
    private float reflowStageShiftY;
    private float reflowMenuShiftY;
    private float reflowReactionsShiftY;

    public ElevatedMessageMenuDialog(
            @NonNull Activity context,
            @NonNull MessageMenuRequest request,
            @NonNull Runnable onFinalClosed
    ) {
        super(context, R.style.TransparentDialog);
        this.request = request;
        sourceWindow = context.getWindow();
        this.onFinalClosed = onFinalClosed;
        sideControlsOverlayPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));

        windowView = new MenuWindowView(context);
        windowView.setOnClickListener(v -> dismiss(true));

        backdrop = new MessageMenuBackdrop(windowView, request.resourcesProvider);

        stackViewport = new StackScrollView(context);
        windowView.addView(stackViewport, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));

        stageHost = new StageHost(context);
        stageHost.setOnClickListener(v -> dismiss(true));
        stageHost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stackViewport.addView(stageHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        stageLayer = new StageLayer(context);
        final int listW = Math.max(1, request.chatListView.getWidth());
        stageHost.addView(stageLayer, new FrameLayout.LayoutParams(listW, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        stageView = new MessageStageView(context, request, windowView);
        stageView.setOnEmptyAreaTap(() -> dismiss(true));

        if (stageView.isLiveMode() && (request.messageObject.isRoundVideo() || request.messageObject.isVideo())) {
            videoOverlay = new MenuVideoOverlay(
                    context,
                    request.messageObject,
                    request.frozenVideoFrame,
                    request.host::restorePlayingVideo,
                    () -> {
                        stageLayer.invalidate();
                        stageView.invalidate();
                    }
            );
            stageView.setOnLiveFallback(() -> videoOverlay.detach(true));
        } else {
            videoOverlay = null;
        }
        if (videoOverlay != null && videoOverlay.isUnderlay()) {
            stageLayer.addView(videoOverlay.getContainer(), new FrameLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
            stageLayer.addView(stageView, new FrameLayout.LayoutParams(listW, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        } else {
            stageLayer.addView(stageView, new FrameLayout.LayoutParams(listW, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
            if (videoOverlay != null) {
                stageLayer.addView(videoOverlay.getContainer(), new FrameLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
            }
        }

        primaryMenuView = request.primaryMenuView;
        menuStack = new MenuStackLayout(context, primaryMenuView) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                if (layoutInitialized && !dismissing) {
                    final int cardW = getCardWidth();
                    if (cardW > 0 && cardW != layoutInput.menuNaturalWidth) {
                        realignMenuX(cardW);
                    }
                    applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
                }
            }
        };
        menuStack.setOnNaturalSizeChanged(() -> {
            if (layoutInitialized && !dismissing) {
                requestReflow();
            }
        });
        menuStack.setPivotY(0f);
        menuStack.setAlpha(0f);
        stageHost.addView(menuStack, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        reactionsHost = new ReactionsHost(context);
        windowView.addView(reactionsHost, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        animator = new MessageMenuAnimator(this::applyAnimationProgress);
        attachMenuContent();
        attachReactions();

        ViewCompat.setOnApplyWindowInsetsListener(windowView, (v, insets) -> {
            final Insets bars = AndroidUtilities.getDefaultWindowInsets(insets, false);
            final boolean barsChanged = !systemInsets.equals(bars);
            systemInsets = bars;
            if (focusable && reactionsView != null) {
                final int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                reactionsView.setCustomEmojiBottomInset(Math.max(0, ime - bars.bottom));
            }
            if (barsChanged && !dismissing && v.getWidth() > 0 && v.getHeight() > 0) {
                computeAndApplyLayout(layoutInitialized);
            }
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void attachMenuContent() {
        AndroidUtilities.removeFromParent(primaryMenuView);
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup) {
            MessageMenuStyleHelper.stylePopupLayout(
                    backdrop.getGlassFactory(), request.resourcesProvider, request.currentAccount, popup
            );
        }
        menuStack.addView(primaryMenuView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        if (request.popupLayout == null) {
            return;
        }
        request.popupLayout.setFitItems(true);
        request.popupLayout.setOnSizeChangedListener(() -> {
            if (layoutInitialized && !dismissing) {
                applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
            } else {
                menuStack.updateBottomCards(swipeBackProgress);
                updateMenuTransform();
            }
        });
        final PopupSwipeBackLayout swipeBack = request.popupLayout.getSwipeBack();
        if (swipeBack != null) {
            swipeBack.setOnClickListener(v -> dismiss(true));
            swipeBack.addOnSwipeBackProgressListener((layout, toProgress, progress) -> {
                swipeBackProgress = progress;
                if (progress <= 0f) {
                    animateReactionsIfReady();
                }
                if (layoutInitialized && !dismissing) {
                    applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
                } else {
                    menuStack.updateBottomCards(swipeBackProgress);
                    updateMenuTransform();
                    updateReactionsAlpha();
                    stageHost.invalidate();
                }
            });
        }
        if (request.actionRow != null) {
            AndroidUtilities.removeFromParent(request.actionRow);
            final FrameLayout actionRowWrapper = MessageMenuStyleHelper.wrapActionRow(
                    getContext(),
                    backdrop.getGlassFactory(),
                    request.resourcesProvider,
                    request.currentAccount,
                    request.actionRow
            );
            bottomCardWrappers.add(actionRowWrapper);
            if (ExteraConfig.getMessageMenuGroupingMode() == MessageMenuGroupingMode.TOP) {
                menuStack.addTopCard(actionRowWrapper);
            } else {
                menuStack.addBottomCard(actionRowWrapper);
            }
        }
        for (int i = 0, size = request.extraBottomViews.size(); i < size; i++) {
            final View extra = request.extraBottomViews.get(i);
            if (extra == null) {
                continue;
            }
            AndroidUtilities.removeFromParent(extra);
            final FrameLayout wrapped = MessageMenuStyleHelper.wrapInfoCard(
                    getContext(),
                    backdrop.getGlassFactory(),
                    request.resourcesProvider,
                    request.currentAccount,
                    extra
            );
            bottomCardWrappers.add(wrapped);
            menuStack.addBottomCard(wrapped);
        }
    }

    private void attachReactions() {
        if (request.reactionsLayout == null) {
            return;
        }
        AndroidUtilities.removeFromParent(request.reactionsLayout);
        reactionsView = request.reactionsLayout;
        MessageMenuStyleHelper.styleReactions(
                backdrop.getGlassFactory(),
                request.resourcesProvider,
                request.currentAccount,
                reactionsView
        );
        final int padH = dp(REACTIONS_PAD_H_DP);
        final int padV = dp(REACTIONS_PAD_V_DP);
        reactionsView.setPadding(padH, padV, padH, padV);
        reactionsView.setMirrorX(!request.isOut() && !stageView.isActionCell());
        reactionsView.setCustomEmojiBottomInset(0);
        reactionsView.onCustomEmojiWindowDismissed = this::restoreNonFocusable;
        reactionsView.setTransitionProgress(1f);
        reactionsView.setAlpha(0f);
        reactionsView.setOnMenuReactionsReady(this::requestReflow);
        reactionsView.customEmojiEnterProgressListener = progress -> {
            customEmojiEnterProgress = Utilities.clamp01(progress);
            updateMenuAlpha();
        };
        final int heightPx = dp(REACTIONS_PILL_HEIGHT_DP) + Math.round(reactionsView.getTopOffset()) + padV * 2;
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(LayoutHelper.WRAP_CONTENT, heightPx, Gravity.TOP | Gravity.LEFT);
        reactionsHost.addView(reactionsView, lp);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final Window window = getWindow();
        if (window == null) {
            return;
        }
        window.setWindowAnimations(R.style.DialogNoAnimation);
        setContentView(windowView, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final WindowManager.LayoutParams params = window.getAttributes();
        params.width = ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = ViewGroup.LayoutParams.MATCH_PARENT;
        params.gravity = Gravity.FILL;
        params.dimAmount = 0f;
        params.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR;
        MessageMenuWindow.configureLayout(params);
        window.setAttributes(params);

        AndroidUtilities.enableEdgeToEdge(window);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.setNavigationBarDividerColor(0);
        }

        updateSystemBarAppearance();
    }

    private void updateSystemBarAppearance() {
        final Window window = getWindow();
        if (window == null) {
            return;
        }
        MessageMenuWindow.copyBarAppearance(sourceWindow, window);
    }

    public boolean isSourceHiddenInList() {
        return sourceHiddenInList || capturingBlur;
    }

    public boolean isActive() {
        return !dismissing && isShowing();
    }

    @Nullable
    public TextureView getPlayingVideoTextureView() {
        return videoOverlay != null ? videoOverlay.getTextureView() : null;
    }

    public void onPlayingVideoChanged() {
        if (!cleanedUp && videoOverlay != null && stageView.isLiveMode()) {
            videoOverlay.syncWithCell(stageView.syncLiveCell());
            stageLayer.invalidate();
            stageView.invalidate();
        }
    }

    public void makeFocusable() {
        if (focusable || dismissing) {
            return;
        }
        try {
            final Window window = getWindow();
            if (window != null) {
                final WindowManager.LayoutParams params = window.getAttributes();
                params.flags &= ~WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
                window.setAttributes(params);
                focusable = true;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void restoreNonFocusable() {
        if (!focusable || dismissing) {
            return;
        }
        try {
            final Window window = getWindow();
            if (window != null) {
                final WindowManager.LayoutParams params = window.getAttributes();
                params.flags |= WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
                window.setAttributes(params);
                focusable = false;
            }
            if (reactionsView != null) {
                reactionsView.setCustomEmojiBottomInset(0);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public void updateThemeColors() {
        backdrop.updateScrimColors();
        updateSystemBarAppearance();
        MessageMenuStyleHelper.updateColors(
                request.resourcesProvider,
                request.currentAccount,
                primaryMenuView,
                request.actionRow,
                bottomCardWrappers
        );
        stageView.refreshThemeColors();
        windowView.invalidate();
    }

    @Override
    public void show() {
        if (!AndroidUtilities.isSafeToShow(getContext())) {
            return;
        }
        inheritSecureFlag();
        capturingBlur = true;
        try {
            backdrop.prepare(windowView, request.currentAccount);
        } finally {
            capturingBlur = false;
        }
        SpoilerEffect2.pause(SpoilerEffect2.TYPE_DEFAULT, true);
        spoilersPaused = true;
        try {
            super.show();
        } catch (Exception e) {
            FileLog.e(e);
            dismissImmediate();
            return;
        }
        windowView.performHapticFeedback(request.longPress ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.KEYBOARD_TAP);
        startLiveSourceTracking();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!cleanedUp) {
            dismissImmediate();
        }
    }

    private boolean inheritSecureFlag() {
        final int secure = WindowManager.LayoutParams.FLAG_SECURE;
        final Window window = getWindow();
        if (window == null || (window.getAttributes().flags & secure) != 0
                || (sourceWindow.getAttributes().flags & secure) == 0) {
            return false;
        }
        window.addFlags(secure);
        return true;
    }

    @Override
    public void onBackPressed() {
        handleBackPress();
    }

    public void handleBackPress() {
        if (dismissing) {
            return;
        }
        if (reactionsView != null) {
            final CustomEmojiReactionsWindow rw = reactionsView.getReactionsWindow();
            if (rw != null && rw.isShowing()) {
                reactionsView.dismissWindow();
                return;
            }
        }
        if (request.popupLayout != null && request.popupLayout.getSwipeBack() != null && request.popupLayout.getSwipeBack().isForegroundOpen()) {
            request.popupLayout.getSwipeBack().closeForeground();
            return;
        }
        dismiss(true);
    }

    @Override
    public void dismiss() {
        dismiss(true);
    }

    public void dismiss(boolean backIntoMessage) {
        dismiss(backIntoMessage, null);
    }

    public void dismiss(boolean backIntoMessage, @Nullable Runnable showComposer) {
        if (dismissing) {
            if (!backIntoMessage && !dismissingWithAlpha && !cleanedUp) {
                switchToAlphaDismiss();
            }
            return;
        }
        dismissing = true;
        reactionsDrivenBySpatial = false;
        menuHiddenForCustomEmojiOnDismiss = customEmojiEnterProgress > 0.01f;
        makeWindowNonInteractive();
        dismissReactionsWindow(true);

        captureStageFadeState();
        stageView.stopScroll();
        dismissingWithAlpha = !backIntoMessage || !prepareReturn();
        cancelReflowAnimation();
        fireDismissCallbackOnce();
        if (showComposer != null && !cleanedUp) {
            showComposer.run();
        }

        if (!cleanedUp) {
            animator.animate(MessageMenuAnimator.Transition.CLOSE, () -> {
                if (dismissingWithAlpha) {
                    finishAndDismiss();
                } else {
                    finishReturnAndDismiss();
                }
            });
        }
    }

    public void dismissImmediate() {
        if (cleanedUp) {
            return;
        }
        dismissing = true;
        animator.cancel();
        dismissReactionsWindow(false);
        finishForeground();
        stageView.release();
        fireDismissCallbackOnce();
        dismissSuperSafe();
        performCleanup();
    }

    private void dismissReactionsWindow(boolean animated) {
        final CustomEmojiReactionsWindow window = reactionsView == null ? null : reactionsView.getReactionsWindow();
        if (window != null) {
            window.dismiss(animated);
        }
    }

    private void makeWindowNonInteractive() {
        try {
            final Window window = getWindow();
            if (window != null) {
                final WindowManager.LayoutParams params = window.getAttributes();
                params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                window.setAttributes(params);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void invalidateSource() {
        request.chatListView.invalidate();
        if (request.chatListView.getParent() instanceof View parent) {
            parent.invalidate();
        }
    }

    private void setSourceHiddenInList(boolean hidden) {
        if (sourceHiddenInList == hidden) {
            return;
        }
        sourceHiddenInList = hidden;
        invalidateSource();
        stageHost.invalidate();
    }

    /**
     * A see-through message must be on screen exactly once: two copies look like a flash and none like a blink. The chat
     * and the menu are separate windows, so only a sync group can swap the copies in one frame.
     */
    private boolean canSwapSourceInOneFrame() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && stageView.isSourceTranslucent();
    }

    private void swapSource(boolean hiddenInList) {
        if (sourceHiddenInList != hiddenInList && canSwapSourceInOneFrame()
                && request.chatListView.isAttachedToWindow() && windowView.isAttachedToWindow()) {
            final SurfaceSyncGroup sync = new SurfaceSyncGroup("MessageMenuSource");
            sync.add(request.chatListView.getRootSurfaceControl(), null);
            sync.add(windowView.getRootSurfaceControl(), null);
            sync.markSyncReady();
        }
        setSourceHiddenInList(hiddenInList);
    }

    private void computeStageClipBounds(@NonNull float[] outTopBottom) {
        final float hostHeight = windowView.getHeight();
        if (!originAvailable) {
            outTopBottom[0] = 0f;
            outTopBottom[1] = hostHeight;
            return;
        }
        if (dismissingWithAlpha) {
            outTopBottom[0] = fadeStageClipTop;
            outTopBottom[1] = fadeStageClipBottom;
            return;
        }
        final float t = Utilities.clamp01(animator.getSpatialProgress());
        if (layoutResult.stackScrollRange > 0) {
            outTopBottom[0] = lerp(originClipTop, 0f, t);
            outTopBottom[1] = lerp(originClipBottom, hostHeight, t);
        } else if (isStageScrollable()) {
            outTopBottom[0] = lerp(originClipTop, layoutResult.stageY, t);
            outTopBottom[1] = lerp(originClipBottom, layoutResult.stageY + layoutResult.stageMaxHeight, t);
        } else {
            final int scaleMargin = dp(16);
            final float stageSwipeShiftY = computeStageSwipeShiftY();
            final float minStageY = Math.min(layoutResult.stageY, layoutResult.stageY + stageSwipeShiftY);
            final float maxStageBottom = Math.max(layoutResult.stageY, layoutResult.stageY + stageSwipeShiftY) + layoutResult.stageMaxHeight;
            final float targetTop = Math.max(0f, Math.min(originClipTop, minStageY - scaleMargin));
            final float targetBottom = Math.min(hostHeight, Math.max(originClipBottom, maxStageBottom + scaleMargin));
            outTopBottom[0] = lerp(originClipTop, targetTop, t);
            outTopBottom[1] = lerp(originClipBottom, targetBottom, t);
        }
    }

    private float computeListCutTopInWindow(float stageClipTop, float backdropProgress) {
        if (isStageScrollable()) {
            if (stageClipTop > originClipTop) {
                final float bp = Utilities.clamp01(backdropProgress);
                return lerp(stageClipTop, originClipTop, bp * bp);
            }
            return stageClipTop;
        }
        return Math.min(originClipTop, stageClipTop);
    }

    private float computeListEdgeTranslateY(float spatial) {
        if (isStageScrollable()) {
            final float maxDelta = layoutResult.stageY - appliedStageScrollY - originStageY;
            return Math.abs(maxDelta) <= dp(64) ? maxDelta * spatial : 0f;
        }
        final float stageSwipeShiftY = !dismissing ? computeStageSwipeShiftY() : 0f;
        return layoutResult.stageY - stackViewport.getScrollY() + computeStageDeltaY(spatial) + stageSwipeShiftY + reflowStageShiftY - originStageY;
    }

    public boolean fillListEdgeClip(@NonNull View chatListView, @NonNull MessageMenuController.ListEdgeClip out) {
        if (!layoutInitialized || !originAvailable || dismissingWithAlpha || !sourceHiddenInList
                || !windowView.isAttachedToWindow() || !chatListView.isAttachedToWindow()) {
            return false;
        }
        windowView.getLocationOnScreen(edgeLocTmp1);
        chatListView.getLocationOnScreen(edgeLocTmp2);
        final float listOffsetY = edgeLocTmp2[1] - edgeLocTmp1[1];
        computeStageClipBounds(stageClipTmp);
        final float cutTopWin = computeListCutTopInWindow(stageClipTmp[0], animator.getEffectsProgress());
        final float cutBottomWin = Math.max(originClipBottom, stageClipTmp[1]);
        final float cutTop = cutTopWin - listOffsetY + 1f;
        final float cutBottom = Math.max(cutTop, cutBottomWin - listOffsetY - 1f);
        final float spatial = animator.getSpatialProgress();
        final float translateY = computeListEdgeTranslateY(spatial);
        final float scale;
        final float pivotX;
        final float pivotY;
        if (isStageScrollable()) {
            scale = 1f;
            pivotX = 0f;
            pivotY = 0f;
        } else {
            scale = lerp(1f, layoutResult.bubbleScale, spatial);
            pivotX = layoutResult.bubblePivotX;
            pivotY = (originStageY - listOffsetY) + layoutResult.bubblePivotY;
        }
        final float originLocalTop = originStageY - listOffsetY;
        final float margin = scale > 1f ? dp(12) : dp(2);
        final float msgTop = originLocalTop + translateY - margin;
        final float msgBottom = originLocalTop + messageNaturalHeight + translateY + margin;
        if (msgTop >= cutTop && msgBottom <= cutBottom) {
            return false;
        }
        out.cutTop = cutTop;
        out.cutBottom = cutBottom;
        out.translateY = translateY;
        out.scale = scale;
        out.pivotX = pivotX;
        out.pivotY = pivotY;
        return true;
    }

    private void switchToAlphaDismiss() {
        clearReturnSourceTracking();
        if (!animator.isRunning()) {
            finishAndDismiss();
            return;
        }
        captureStageFadeState();
        dismissingWithAlpha = true;
        if (wasDrawingListEdge) {
            wasDrawingListEdge = false;
            invalidateSource();
        }
        applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
    }

    private void captureStageFadeState() {
        final float spatial = Utilities.clamp01(animator.getSpatialProgress());
        computeStageClipBounds(stageClipTmp);
        fadeStageClipTop = stageClipTmp[0];
        fadeStageClipBottom = stageClipTmp[1];
        fadeStageStartProgress = sourceHiddenInList ? Math.max(spatial, animator.getEffectsProgress()) : 0f;
        if (!sourceHiddenInList) {
            stageHost.setVisibility(View.INVISIBLE);
        }
    }

    private boolean prepareReturn() {
        if (!sourceHiddenInList || !layoutInitialized || stageLayer.getHeight() <= 0
                || stageLayer.getWidth() != request.chatListView.getWidth()) {
            return false;
        }
        final int offset = stageView.getContentOffset(messageNaturalHeight);
        if (offset < 0 || !refreshOriginFromLiveList(offset)) {
            return false;
        }
        appliedStageScrollY = offset;
        originAvailable = true;
        returnStartY = stageLayer.getTranslationY() + stackViewport.getTop() - stackViewport.getScrollY();
        returnStartProgress = Utilities.clamp01(animator.getSpatialProgress());
        trackingReturnSource = true;
        ensureSourcePreDrawRegistered();
        return true;
    }

    private void ensureSourcePreDrawRegistered() {
        if (cleanedUp || sourcePreDrawObserver != null || (!trackingLiveSource && !trackingReturnSource)) {
            return;
        }
        final ViewTreeObserver observer = request.chatListView.getViewTreeObserver();
        if (observer.isAlive()) {
            sourcePreDrawObserver = observer;
            observer.addOnPreDrawListener(sourcePreDrawListener);
        }
    }

    private void syncSourcePreDrawRegistration() {
        if (!trackingLiveSource && !trackingReturnSource) {
            clearSourcePreDrawTracking();
        } else {
            ensureSourcePreDrawRegistered();
        }
    }

    private void clearSourcePreDrawTracking() {
        trackingLiveSource = false;
        trackingReturnSource = false;
        final ViewTreeObserver cached = sourcePreDrawObserver;
        sourcePreDrawObserver = null;
        if (cached != null && cached.isAlive()) {
            cached.removeOnPreDrawListener(sourcePreDrawListener);
        }
        final ViewTreeObserver current = request.chatListView.getViewTreeObserver();
        if (current != cached && current.isAlive()) {
            current.removeOnPreDrawListener(sourcePreDrawListener);
        }
    }

    private void startLiveSourceTracking() {
        if (!stageView.isLiveMode()) {
            return;
        }
        trackingLiveSource = true;
        ensureSourcePreDrawRegistered();
    }

    private void clearReturnSourceTracking() {
        trackingReturnSource = false;
        syncSourcePreDrawRegistration();
    }

    private static long computeLiveHorizontalKey(@NonNull ChatMessageCell cell) {
        final ChatMessageTransitionParams params = cell.getTransitionParams();
        if (params.imageChangeBoundsTransition && cell.getMessageObject() != null && cell.getMessageObject().isRoundVideo()) {
            final ImageReceiver photo = cell.getPhotoImage();
            if (photo != null) {
                return (((long) Math.round(photo.getImageX())) << 32)
                        | (Math.round(photo.getImageWidth()) & 0xFFFFFFFFL);
            }
        }
        final int bgSpan = cell.getBackgroundDrawableRight() - cell.getBackgroundDrawableLeft();
        final int deltaX = params.animateBackgroundBoundsInner
                ? Math.round(params.deltaRight - params.deltaLeft)
                : 0;
        return bgSpan + deltaX;
    }

    private boolean onSourcePreDraw() {
        if (cleanedUp) {
            clearSourcePreDrawTracking();
            return true;
        }
        if (trackingLiveSource) {
            updateLiveSourceOnPreDraw();
        }
        if (trackingReturnSource) {
            trackReturnSource();
        }
        if (!cleanedUp && windowView.getVisibility() == View.VISIBLE
                && (wasDrawingBulletinOverlay || (dismissing && hasVisibleBulletin()))) {
            stageHost.invalidate();
        }
        if (!trackingLiveSource && !trackingReturnSource) {
            clearSourcePreDrawTracking();
        }
        return true;
    }

    private void updateLiveSourceOnPreDraw() {
        if (!stageView.isLiveMode()) {
            trackingLiveSource = false;
            return;
        }
        final ChatMessageCell cell = stageView.syncLiveCell();
        if (cell == null) {
            trackingLiveSource = false;
            if (!dismissing && layoutInitialized) {
                requestLiveStageReflow();
            }
            return;
        }
        if (videoOverlay != null) {
            videoOverlay.syncWithCell(cell);
        }
        final int liveH = MessageStageView.getLiveVisualHeight(cell);
        final long liveHKey = computeLiveHorizontalKey(cell);
        final ChatMessageTransitionParams params = cell.getTransitionParams();
        final boolean animatingBounds = params.animateBackgroundBoundsInner
                || params.animatePlayingRound
                || params.imageChangeBoundsTransition;
        if (layoutInitialized && liveH > 0) {
            if (!dismissing) {
                final boolean sizeChanged = liveH != messageNaturalHeight
                        || (lastLiveHorizontalKey != Long.MIN_VALUE && liveHKey != lastLiveHorizontalKey);
                if (sizeChanged || (animatingBounds && Math.abs(cell.getTranslationY()) > 0.5f)) {
                    lastLiveHorizontalKey = liveHKey;
                    pendingStageRemeasure = true;
                    computeAndApplyLayout(true);
                }
            } else if (!dismissingWithAlpha && liveH != messageNaturalHeight) {
                messageNaturalHeight = liveH;
                layoutResult.stageMaxHeight = liveH;
                applyStageSize(layoutResult.stageWidth, liveH);
                applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
            }
        }
        if (animatingBounds || (videoOverlay != null && videoOverlay.isActive())) {
            stageLayer.invalidate();
            stageView.invalidate();
        }
    }

    private boolean hasSourceShiftedHorizontally() {
        if (!windowView.isAttachedToWindow() || !request.chatListView.isAttachedToWindow()) {
            return true;
        }
        windowView.getLocationOnScreen(locTmp1);
        request.chatListView.getLocationOnScreen(locTmp2);
        return Math.abs((locTmp2[0] - locTmp1[0]) - layoutInput.listX) > dp(2);
    }

    private void trackReturnSource() {
        if (!request.chatListView.isShown() || hasSourceShiftedHorizontally()) {
            animator.cancel();
            clearPendingReturnDismiss();
            finishForeground();
            clearSourcePreDrawTracking();
            windowView.setVisibility(View.INVISIBLE);
            AndroidUtilities.runOnUIThread(this::dismissImmediate);
            return;
        }
        final float previousY = originStageY;
        final float previousTop = originClipTop;
        final float previousBottom = originClipBottom;
        final float spatial = animator.getSpatialProgress();
        if (stageLayer.getWidth() != request.chatListView.getWidth() || !refreshOriginFromLiveList(appliedStageScrollY)) {
            captureStageFadeState();
            dismissingWithAlpha = true;
            clearReturnSourceTracking();
        } else if (previousY != originStageY) {
            returnStartY = getReturnY(previousY, spatial);
            returnStartProgress = Utilities.clamp01(spatial);
        } else if (previousTop == originClipTop && previousBottom == originClipBottom) {
            return;
        }
        applyAnimationProgress(spatial, animator.getEffectsProgress());
    }

    private void requestLiveStageReflow() {
        if (!dismissing) {
            pendingStageRemeasure = true;
            requestReflow();
        }
    }

    private float getReturnY(float sourceY, float spatial) {
        final float progress = returnStartProgress > 0f ? Utilities.clamp01(spatial / returnStartProgress) : 0f;
        return lerp(sourceY + appliedStageScrollY, returnStartY, progress);
    }

    private void finishReturnAndDismiss() {
        if (videoOverlay != null) {
            videoOverlay.handoffBackForReturn();
        }
        swapSource(false);
        clearPendingReturnDismiss();
        if (!request.chatListView.isAttachedToWindow()) {
            finishAndDismiss();
            return;
        }
        final ViewTreeObserver vto = request.chatListView.getViewTreeObserver();
        if (!vto.isAlive()) {
            finishAndDismiss();
            return;
        }
        returnDrawFired = false;
        pendingReturnFallback = () -> {
            clearPendingReturnDismiss();
            if (!cleanedUp) {
                finishAndDismiss();
            }
        };
        pendingReturnDrawListener = () -> {
            if (returnDrawFired) {
                return;
            }
            returnDrawFired = true;
            if (pendingReturnFallback != null) {
                windowView.removeCallbacks(pendingReturnFallback);
            }
            request.chatListView.post(() -> {
                clearPendingReturnDismiss();
                if (!cleanedUp) {
                    windowView.postOnAnimation(() -> {
                        if (!cleanedUp) {
                            finishAndDismiss();
                        }
                    });
                }
            });
        };
        pendingReturnDrawObserver = vto;
        vto.addOnDrawListener(pendingReturnDrawListener);
        request.chatListView.invalidate();
        windowView.postDelayed(pendingReturnFallback, 80);
    }

    private void clearPendingReturnDismiss() {
        if (pendingReturnFallback != null) {
            windowView.removeCallbacks(pendingReturnFallback);
            pendingReturnFallback = null;
        }
        if (pendingReturnDrawListener != null) {
            final ViewTreeObserver cached = pendingReturnDrawObserver;
            pendingReturnDrawObserver = null;
            if (cached != null && cached.isAlive()) {
                cached.removeOnDrawListener(pendingReturnDrawListener);
            }
            final ViewTreeObserver current = request.chatListView.getViewTreeObserver();
            if (current != cached && current.isAlive()) {
                current.removeOnDrawListener(pendingReturnDrawListener);
            }
            pendingReturnDrawListener = null;
        }
    }

    private void finishForeground() {
        if (videoOverlay != null) {
            videoOverlay.detach(true);
        }
        stageHost.setVisibility(View.INVISIBLE);
        reactionsHost.setVisibility(View.INVISIBLE);
        setSourceHiddenInList(false);
    }

    private void finishAndDismiss() {
        finishForeground();
        stageView.release();
        dismissSuperSafe();
        performCleanup();
    }

    private void fireDismissCallbackOnce() {
        if (dismissCallbackFired) {
            return;
        }
        dismissCallbackFired = true;
        request.onDismiss();
    }

    private void releaseSpoilerEffect() {
        if (spoilersPaused) {
            spoilersPaused = false;
            SpoilerEffect2.pause(SpoilerEffect2.TYPE_DEFAULT, false);
        }
    }

    private void performCleanup() {
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;
        cancelReflowAnimation();
        clearSourcePreDrawTracking();
        clearPendingReturnDismiss();
        if (videoOverlay != null) {
            videoOverlay.release();
        }
        stageView.release();
        reactionsDrivenBySpatial = false;
        windowView.removeCallbacks(reflowRunnable);
        windowView.removeCallbacks(firstFrameFallback);
        dismissReactionsWindow(false);
        if (request.popupLayout != null) {
            request.popupLayout.setOnSizeChangedListener(null);
        }
        if (reactionsView != null) {
            reactionsView.setOnMenuReactionsReady(null);
            reactionsView.customEmojiEnterProgressListener = null;
            reactionsView.onCustomEmojiWindowDismissed = null;
        }
        animator.cancel();
        releaseSpoilerEffect();
        backdrop.release();
        if (request.frozenVideoFrame != null && !request.frozenVideoFrame.isRecycled()) {
            request.frozenVideoFrame.recycle();
        }
        onFinalClosed.run();
    }

    private void dismissSuperSafe() {
        try {
            if (isShowing()) {
                super.dismiss();
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private boolean refreshOriginFromLiveList(int returnOffset) {
        if (windowView.getWidth() <= 0 || !request.chatListView.isAttachedToWindow() || MessageMenuController.isRemoved(request.messageObject)) {
            return false;
        }
        windowView.getLocationOnScreen(locTmp1);
        final int winY = locTmp1[1];
        request.host.getClipBounds(clipBoundsTmp);
        final float clipTop = Math.max(0f, clipBoundsTmp[0] - winY);
        final float clipBottom = Math.min(windowView.getHeight(), clipBoundsTmp[1] - winY);
        if (clipBottom <= clipTop) {
            return false;
        }

        final MessageObject.GroupedMessages group = request.groupedMessages;
        final boolean hasGroup = group != null && group.messages.size() > 1;
        final MessageObject preferred = originAnchor != null ? originAnchor : request.messageObject;
        float bestVisibleHeight = 0f;
        float bestOriginY = 0f;
        MessageObject anchor = null;
        for (int i = 0, count = request.chatListView.getChildCount(); i < count; i++) {
            final View child = request.chatListView.getChildAt(i);
            final MessageObject message = MessageMenuController.getBoundMessage(child);
            if (message == null || MessageMenuController.isRemoved(message) || message.currentAccount != request.currentAccount
                    || child.getVisibility() != View.VISIBLE || child.getHeight() <= 0
                    || request.chatListView.getChildAdapterPosition(child) == RecyclerView.NO_POSITION) {
                continue;
            }
            final int naturalTop;
            if (hasGroup) {
                if (!(child instanceof ChatMessageCell)
                        || !MessageMenuController.isSameGroup(((ChatMessageCell) child).getCurrentMessagesGroup(), group)) {
                    continue;
                }
                naturalTop = stageView.getNaturalTop(message);
                if (naturalTop == Integer.MIN_VALUE) {
                    continue;
                }
            } else {
                if (!MessageMenuController.isSameMessage(message, request.messageObject)
                        || (child instanceof ChatMessageCell) != (request.sourceView instanceof ChatMessageCell)) {
                    continue;
                }
                naturalTop = 0;
            }
            child.getLocationOnScreen(locTmp2);
            final float top = locTmp2[1] - winY;
            final float visibleHeight = Math.min(clipBottom, top + child.getHeight()) - Math.max(clipTop, top);
            if (visibleHeight <= 0f) {
                continue;
            }
            final float originY = top - naturalTop;
            if (returnOffset >= 0 && (originY + returnOffset >= clipBottom
                    || originY + returnOffset + stageView.getHeight() <= clipTop)) {
                continue;
            }
            final boolean isPreferred = MessageMenuController.isSameMessage(message, preferred);
            if (isPreferred || visibleHeight > bestVisibleHeight) {
                anchor = message;
                bestOriginY = originY;
                bestVisibleHeight = visibleHeight;
                if (isPreferred) {
                    break;
                }
            }
        }
        if (anchor == null) {
            return false;
        }
        originAnchor = anchor;
        originStageY = bestOriginY;
        originClipTop = clipTop;
        originClipBottom = clipBottom;
        request.chatListView.getLocationOnScreen(locTmp2);
        originAvatarMaxY = (locTmp2[1] - winY) + request.chatListView.getMeasuredHeight() - request.chatListView.getPaddingBottom();
        return true;
    }

    public void requestReflow() {
        if (!dismissing) {
            windowView.removeCallbacks(reflowRunnable);
            windowView.post(reflowRunnable);
        }
    }

    public void onMenuContentChanged() {
        if (dismissing || cleanedUp) {
            return;
        }
        if (!layoutInitialized) {
            requestReflow();
            return;
        }
        if (!openAnimationRequested) {
            cancelReflowAnimation();
            windowView.removeCallbacks(reflowRunnable);
            computeAndApplyLayout(true);
            animateReactionsIfReady();
            return;
        }
        final int prevScrollY = stackViewport.getScrollY();
        final float prevStageY = stageLayer.getTop() + stageLayer.getTranslationY() - prevScrollY;
        final float prevMenuY = menuStack.getTop() + menuStack.getTranslationY() - prevScrollY;
        final float prevReactionsY = reactionsView != null ? reactionsView.getTop() + reactionsView.getTranslationY() : 0f;
        cancelReflowAnimation();
        windowView.removeCallbacks(reflowRunnable);
        computeAndApplyLayout(true);
        animateReactionsIfReady();
        final int newScrollY = stackViewport.getScrollY();
        final float dStage = prevStageY - (stageLayer.getTop() + stageLayer.getTranslationY() - newScrollY);
        final float dMenu = prevMenuY - (menuStack.getTop() + menuStack.getTranslationY() - newScrollY);
        final float dReactions = reactionsView != null ? prevReactionsY - (reactionsView.getTop() + reactionsView.getTranslationY()) : 0f;
        if (Math.abs(dStage) > 0.5f || Math.abs(dMenu) > 0.5f || Math.abs(dReactions) > 0.5f) {
            reflowStageShiftY = dStage;
            reflowMenuShiftY = dMenu;
            reflowReactionsShiftY = dReactions;
            applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
            reflowAnimator = ValueAnimator.ofFloat(1f, 0f);
            reflowAnimator.setDuration(180);
            reflowAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            reflowAnimator.addUpdateListener(anim -> {
                final float f = (float) anim.getAnimatedValue();
                reflowStageShiftY = dStage * f;
                reflowMenuShiftY = dMenu * f;
                reflowReactionsShiftY = dReactions * f;
                applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
            });
            reflowAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (reflowAnimator == animation) {
                        reflowAnimator = null;
                        reflowStageShiftY = 0f;
                        reflowMenuShiftY = 0f;
                        reflowReactionsShiftY = 0f;
                    }
                }
            });
            reflowAnimator.start();
        }
    }

    private void cancelReflowAnimation() {
        if (reflowAnimator != null) {
            reflowAnimator.cancel();
            reflowAnimator = null;
        }
        reflowStageShiftY = 0f;
        reflowMenuShiftY = 0f;
        reflowReactionsShiftY = 0f;
    }

    private void reflowIfActive() {
        if (dismissing || cleanedUp) {
            return;
        }
        if (layoutInitialized && openAnimationRequested) {
            onMenuContentChanged();
            return;
        }
        computeAndApplyLayout(layoutInitialized);
        animateReactionsIfReady();
    }

    private void prepareReactionsForOpen() {
        if (reactionsView != null && layoutResult.showReactions && !reactionsEntered && swipeBackProgress <= 0f) {
            reactionsEntered = true;
            reactionsDrivenBySpatial = true;
            reactionsView.setTransitionProgress(Utilities.clamp(animator.getSpatialProgress(), 1.03f, 0f));
            updateReactionsAlpha();
        }
    }

    private void animateReactionsIfReady() {
        if (reactionsView != null && layoutResult.showReactions && !reactionsEntered && swipeBackProgress <= 0f) {
            if (openAnimationFinished || animator.getSpatialProgress() >= 0.99f) {
                reactionsEntered = true;
                reactionsDrivenBySpatial = false;
                reactionsView.startEnterAnimation(false);
                updateReactionsAlpha();
            } else {
                prepareReactionsForOpen();
            }
        }
    }

    private void measureReactions(int winW, int winH, int availW) {
        final ViewGroup.MarginLayoutParams hlp = (ViewGroup.MarginLayoutParams) reactionsHost.getLayoutParams();
        hlp.setMargins(systemInsets.left, systemInsets.top, systemInsets.right, systemInsets.bottom);
        final int rhW = Math.max(1, winW - systemInsets.left - systemInsets.right);
        final int rhH = Math.max(1, winH - systemInsets.top - systemInsets.bottom);
        if (reactionsHost.getWidth() != rhW || reactionsHost.getHeight() != rhH
                || reactionsHost.getLeft() != systemInsets.left || reactionsHost.getTop() != systemInsets.top) {
            reactionsHost.measure(
                    View.MeasureSpec.makeMeasureSpec(rhW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(rhH, View.MeasureSpec.EXACTLY)
            );
            reactionsHost.layout(systemInsets.left, systemInsets.top, systemInsets.left + rhW, systemInsets.top + rhH);
        }

        layoutInput.reactionsWidth = 0;
        layoutInput.reactionsHeight = 0;
        final int reactionsPadH = dp(REACTIONS_PAD_H_DP);
        layoutInput.reactionsPaddingH = reactionsPadH;
        if (reactionsView.getVisibility() == View.VISIBLE && reactionsView.getItemsCount() > 1) {
            final int padV = dp(REACTIONS_PAD_V_DP);
            final int totalW = reactionsView.getTotalWidth();
            final boolean showCustom = reactionsView.showCustomEmojiReaction();
            final int maxReactionsW = Math.min(availW + reactionsPadH * 2, dp(MAX_REACTIONS_WIDTH_DP));
            int targetW = totalW > 0 ? Math.min(maxReactionsW, totalW) : maxReactionsW;
            int targetH = dp(REACTIONS_PILL_HEIGHT_DP) + Math.round(reactionsView.getTopOffset()) + padV * 2;
            final ViewGroup.LayoutParams rlp = reactionsView.getLayoutParams();
            rlp.height = targetH;
            reactionsView.measure(
                    View.MeasureSpec.makeMeasureSpec(targetW, showCustom ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
            );
            if (reactionsView.hasHint) {
                reactionsView.measureHint();
                final int hintW = reactionsView.getHintTextWidth() + dp(REACTIONS_HINT_EXTRA_WIDTH_DP);
                targetW = Math.min(availW + reactionsPadH * 2, Math.max(targetW, hintW));
                targetH = dp(REACTIONS_PILL_HEIGHT_DP) + Math.round(reactionsView.getTopOffset()) + padV * 2;
                rlp.height = targetH;
                reactionsView.measure(
                        View.MeasureSpec.makeMeasureSpec(targetW, showCustom ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY)
                );
            }
            final int reactionsW = reactionsView.getMeasuredWidth();
            layoutInput.reactionsWidth = reactionsW;
            final int reactionsH = reactionsView.getMeasuredHeight();
            layoutInput.reactionsHeight = reactionsH;
            rlp.width = reactionsW;
            rlp.height = reactionsH;
            reactionsView.layout(0, 0, reactionsW, reactionsH);
        }
    }

    private void computeAndApplyLayout(boolean isReflow) {
        final int winW = windowView.getWidth();
        final int winH = windowView.getHeight();
        if (winW <= 0 || winH <= 0) {
            return;
        }

        windowView.getLocationOnScreen(locTmp1);
        request.chatListView.getLocationOnScreen(locTmp2);
        final int listX = locTmp2[0] - locTmp1[0];
        final int listW = Math.max(1, request.chatListView.getWidth());

        if (!isReflow || pendingStageRemeasure || measuredStageWidth != listW) {
            pendingStageRemeasure = false;
            measuredStageWidth = listW;
            stageView.setMaxHeight(0);
            stageView.resetInitialScrollState();
            initialScrollApplied = false;
            lastStageMaxHeight = -1;
            messageNaturalHeight = Math.max(1, stageView.measureNaturalHeight(listW));
            applyStageSize(listW, messageNaturalHeight);
            stageView.recordNaturalChildTops();
            stageView.computeBubbleBounds(naturalBubbleBounds, true);
            hasNaturalBubbleBounds = !naturalBubbleBounds.isEmpty();
            bubbleBoundsTmp.set(naturalBubbleBounds);
            final ChatMessageCell liveCell = stageView.getLiveCell();
            lastLiveHorizontalKey = liveCell != null
                    ? computeLiveHorizontalKey(liveCell)
                    : Long.MIN_VALUE;
            originAvailable = refreshOriginFromLiveList(-1);
            layoutInput.touchAnchorY = Float.NaN;
            if (originAvailable && request.touchY > 0 && MessageMenuController.isSourceBound(request)) {
                final float touchYInSource = request.touchY;
                if (touchYInSource >= 0 && touchYInSource < request.sourceView.getHeight()) {
                    layoutInput.touchAnchorY = stageView.getTouchAnchorY(touchYInSource);
                    if (!Float.isFinite(layoutInput.touchAnchorY)) {
                        request.sourceView.getLocationOnScreen(locTmp2);
                        layoutInput.touchAnchorY = locTmp2[1] + touchYInSource - locTmp1[1] - originStageY;
                    }
                }
            }
        } else if (hasNaturalBubbleBounds) {
            bubbleBoundsTmp.set(naturalBubbleBounds);
        } else if (stageView.getHeight() > 0) {
            stageView.computeBubbleBounds(bubbleBoundsTmp, true);
            if (!bubbleBoundsTmp.isEmpty()) {
                naturalBubbleBounds.set(bubbleBoundsTmp);
                hasNaturalBubbleBounds = true;
            }
        }

        final int edge = dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP);
        final int horizontalEdge = dp(MessageMenuLayoutHelper.HORIZONTAL_EDGE_MARGIN_DP);
        final int safeLeft = systemInsets.left + horizontalEdge;
        final int safeTop = systemInsets.top + edge;
        final int safeRight = winW - systemInsets.right - horizontalEdge;
        final int safeBottom = Math.max(safeTop, winH - systemInsets.bottom - edge);
        final int availW = Math.max(1, safeRight - safeLeft);
        final int availH = Math.max(1, safeBottom - safeTop);
        final int maxMenuW = Math.min(availW + dp(MessageMenuStyleHelper.SURFACE_PADDING_DP * 2), dp(MAX_MENU_WIDTH_DP));
        lastSafeLeft = safeLeft;
        lastSafeRight = safeRight;

        if (reactionsView != null) {
            measureReactions(winW, winH, availW);
        }
        menuStack.measureStack(maxMenuW, 0, 0);
        final int menuW = menuStack.getCardWidth();
        final int menuH = menuStack.getVisibleStackHeight();

        menuBgPaddings.setEmpty();
        if (primaryMenuView instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
            menuBgPaddings.set(((ActionBarPopupWindow.ActionBarPopupWindowLayout) primaryMenuView).getPadding());
        } else if (primaryMenuView.getBackground() != null) {
            primaryMenuView.getBackground().getPadding(menuBgPaddings);
        }

        layoutInput.safeLeft = safeLeft;
        layoutInput.safeTop = safeTop;
        layoutInput.safeRight = safeRight;
        layoutInput.safeBottom = safeBottom;
        layoutInput.verticalEdgeSlack = availH > 1 ? Math.max(0, edge - dp(MIN_VERTICAL_EDGE_MARGIN_DP)) : 0;
        layoutInput.listX = listX;
        layoutInput.listWidth = listW;
        layoutInput.originStageY = originAvailable ? originStageY : safeTop;
        layoutInput.clipTop = originAvailable ? originClipTop : safeTop;
        layoutInput.messageNaturalHeight = messageNaturalHeight;
        layoutInput.bubbleBoundsInStage.set(bubbleBoundsTmp);
        layoutInput.menuNaturalWidth = menuW;
        layoutInput.menuNaturalHeight = menuH;
        layoutInput.menuControlsHeight = menuStack.getMinimumControlsHeight();
        layoutInput.menuPaddingLeft = menuBgPaddings.left;
        layoutInput.menuPaddingRight = menuBgPaddings.right;
        layoutInput.menuPaddingTop = menuBgPaddings.top;
        layoutInput.isOut = request.isOut();
        layoutInput.isCentered = stageView.isActionCell();

        final int previousScroll = stackViewport.getScrollY();
        final boolean followBottom = !isReflow || previousScroll == layoutResult.stackScrollRange;
        MessageMenuLayoutHelper.compute(layoutInput, layoutResult);
        lastSafeTop = layoutResult.safeTop;
        lastSafeBottom = layoutResult.safeBottom;

        final boolean stageScrollable = layoutResult.stageMaxHeight > 0 && layoutResult.stageMaxHeight < messageNaturalHeight;
        if (lastStageMaxHeight >= 0 && lastStageMaxHeight != layoutResult.stageMaxHeight) {
            initialScrollApplied = false;
            stageView.resetInitialScrollState();
        }
        lastStageMaxHeight = layoutResult.stageMaxHeight;
        final boolean wasLive = stageView.isLiveMode();
        stageView.setMaxHeight(stageScrollable ? layoutResult.stageMaxHeight : 0);
        stageView.setVerticalScrollEnabled(stageScrollable);
        if (wasLive && !stageView.isLiveMode()) {
            stageView.measure(
                    View.MeasureSpec.makeMeasureSpec(layoutResult.stageWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(layoutResult.stageMaxHeight, View.MeasureSpec.EXACTLY)
            );
            stageView.layout(0, 0, layoutResult.stageWidth, layoutResult.stageMaxHeight);
            stageView.recordNaturalChildTops();
        }
        stageLayer.setVisibility(layoutResult.stageMaxHeight > 0 ? View.VISIBLE : View.INVISIBLE);
        applyStageSize(layoutResult.stageWidth, layoutResult.stageMaxHeight);
        if (videoOverlay != null && stageView.isLiveMode()) {
            videoOverlay.syncWithCell(stageView.getLiveCell());
        }
        if (!initialScrollApplied && stageScrollable) {
            initialScrollApplied = true;
            appliedStageScrollY = stageView.scrollToInitialOffset(layoutResult.initialStageScrollY, messageNaturalHeight, layoutResult.stageMaxHeight);
        } else if (!stageScrollable) {
            appliedStageScrollY = 0;
        }

        if (request.popupLayout != null && request.popupLayout.getSwipeBack() != null) {
            final PopupSwipeBackLayout swipeBack = request.popupLayout.getSwipeBack();
            if (stageView.isActionCell()) {
                swipeBack.setStickToCenterHorizontal(true);
            } else {
                swipeBack.setStickToRight(layoutResult.swipeBackRight);
            }
        }

        final int effectiveMaxMenuW = layoutResult.sideBySide && layoutResult.menuMaxWidth > 0
                ? Math.min(maxMenuW, layoutResult.menuMaxWidth)
                : maxMenuW;
        final int availableMenuRoom = Math.max(1, layoutResult.safeBottom + layoutResult.stackScrollRange - Math.round(layoutResult.menuY));
        final int submenuRoom = lastSafeBottom - lastSafeTop + menuBgPaddings.top + menuBgPaddings.bottom;
        menuStack.measureStack(effectiveMaxMenuW, availableMenuRoom, submenuRoom);
        final int menuTop = layoutResult.stackScrollRange > 0 ? Math.round(layoutResult.menuY) : 0;
        final FrameLayout.LayoutParams menuLp = (FrameLayout.LayoutParams) menuStack.getLayoutParams();
        menuLp.topMargin = menuTop;
        menuStack.layout(0, menuTop, menuStack.getMeasuredWidth(), menuTop + menuStack.getMeasuredHeight());
        final int targetScroll = followBottom
                ? layoutResult.stackScrollRange
                : Utilities.clamp(previousScroll, layoutResult.stackScrollRange, 0);
        stackViewport.layoutStack(winW, winH, targetScroll);
        final int liveCardW = menuStack.getCardWidth();
        if (liveCardW != layoutInput.menuNaturalWidth) {
            realignMenuX(liveCardW);
        }
        if (request.popupLayout != null && request.popupLayout.getSwipeBack() != null) {
            request.popupLayout.getSwipeBack().invalidateTransforms();
        }
        menuStack.updateBottomCards(swipeBackProgress);

        stageLayer.setPivotX(layoutResult.bubblePivotX);
        stageLayer.setPivotY(layoutResult.bubblePivotY);

        layoutInitialized = true;
        applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
    }

    private void applyStageSize(int width, int height) {
        final ViewGroup.LayoutParams llp = stageLayer.getLayoutParams();
        llp.width = width;
        llp.height = height;
        final ViewGroup.LayoutParams slp = stageView.getLayoutParams();
        slp.width = width;
        slp.height = height;
        if (stageLayer.getWidth() != width || stageLayer.getHeight() != height) {
            stageLayer.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            );
            stageLayer.layout(0, 0, width, height);
        }
        if (stageView.getWidth() != width || stageView.getHeight() != height) {
            stageView.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            );
            stageView.layout(0, 0, width, height);
        }
    }

    private boolean isStageScrollable() {
        return layoutResult.stageMaxHeight > 0 && layoutResult.stageMaxHeight < messageNaturalHeight;
    }

    private float computeStageDeltaY(float spatial) {
        if (dismissingWithAlpha || !originAvailable) {
            return 0f;
        }
        if (dismissing) {
            return getReturnY(originStageY, spatial) - layoutResult.stageY + stackViewport.getScrollY();
        }
        return (originStageY + appliedStageScrollY - layoutResult.stageY + stackViewport.getScrollY()) * (1f - spatial);
    }

    private float computeMenuDeltaY(float spatial) {
        if (dismissingWithAlpha || !originAvailable) {
            return 0f;
        }
        if (isStageScrollable()) {
            final float t = Utilities.clamp01(spatial);
            final float startBottom = Math.min(originClipBottom, originStageY + messageNaturalHeight);
            final float targetBottom = layoutResult.stageY + layoutResult.stageMaxHeight;
            return lerp(startBottom, targetBottom, t) - targetBottom;
        }
        return computeStageDeltaY(spatial);
    }

    private float computeReactionsDeltaY(float spatial) {
        final int stageVisualHeight = layoutResult.stageMaxHeight + layoutResult.stageExtraTop + layoutResult.stageExtraBottom;
        final int pushOff = Math.max(0, stackViewport.getScrollY() - stageVisualHeight);
        if (dismissingWithAlpha || !originAvailable) {
            return -pushOff;
        }
        if (isStageScrollable() || layoutResult.stackScrollRange > 0) {
            final float t = Utilities.clamp01(spatial);
            final float startTop = Math.max(originClipTop, originStageY);
            return lerp(startTop, layoutResult.stageY - pushOff, t) - layoutResult.stageY;
        }
        return computeStageDeltaY(spatial);
    }

    private void applyAnimationProgress(float spatial, float effects) {
        if (!layoutInitialized) {
            windowView.invalidate();
            return;
        }
        final float clampedAlpha = Utilities.clamp01(effects);
        final float clampedSpatial = Utilities.clamp01(spatial);
        final float stageSwipeShiftY = !dismissing ? computeStageSwipeShiftY() : 0f;
        final float stageDeltaY = computeStageDeltaY(spatial);
        final float stageCurrentY = layoutResult.stageY + stageDeltaY + stageSwipeShiftY + reflowStageShiftY;

        stageView.setCompactScrimAlpha(clampedAlpha);
        if (videoOverlay != null && videoOverlay.isUnderlay() && videoOverlay.isActive()) {
            stageLayer.invalidate();
        }
        if (dismissingWithAlpha) {
            stageView.setViewportReveal(false, 0f, stageView.getHeight(), 1f);
            stageView.setAvatarMaxY(false, 0f);
            final float progress = Math.max(clampedSpatial, clampedAlpha);
            final float stageAlpha = fadeStageStartProgress > 0f ? Utilities.clamp01(progress / fadeStageStartProgress) : 0f;
            stageLayer.setAlpha(stageAlpha);
            if (sourceHiddenInList && (progress == 0f || stageAlpha <= 0.05f && clampedAlpha < 0.35f)) {
                finishForeground();
            }
        } else if (!originAvailable) {
            stageView.setViewportReveal(false, 0f, stageView.getHeight(), 1f);
            stageView.setAvatarMaxY(false, 0f);
            stageLayer.setTranslationX(layoutResult.stageX);
            stageLayer.setTranslationY(layoutResult.stageY + stageSwipeShiftY - stackViewport.getTop() + reflowStageShiftY);
            final float s = lerp(0.96f, layoutResult.bubbleScale, spatial);
            stageLayer.setScaleX(s);
            stageLayer.setScaleY(s);
            stageLayer.setAlpha(clampedAlpha);
        } else {
            final float stageWindowY = stageCurrentY - stackViewport.getScrollY();
            if (layoutResult.stackScrollRange > 0 || (!isStageScrollable() && stageSwipeShiftY != 0f)) {
                computeStageClipBounds(stageClipTmp);
                final float top = Math.max(stackViewport.getTop(), stageClipTmp[0]) - stageWindowY;
                final float bottom = Math.min(stackViewport.getBottom(), stageClipTmp[1]) - stageWindowY;
                stageView.setViewportReveal(true, top, bottom, 0f);
                final float targetAvatarMaxY = layoutResult.stackScrollRange > 0
                        ? Math.min(stackViewport.getBottom(), lastSafeBottom > 0 ? lastSafeBottom : stackViewport.getBottom())
                        : Math.min(stackViewport.getBottom(), stageClipTmp[1]);
                final float avatarWinMaxY = lerp(originAvatarMaxY, targetAvatarMaxY, clampedSpatial);
                stageView.setAvatarMaxY(true, avatarWinMaxY - stageWindowY);
            } else if (isStageScrollable() && clampedSpatial < 0.999f) {
                final float animClipTop = lerp(originClipTop, layoutResult.stageY, clampedSpatial);
                final float animClipBottom = lerp(originClipBottom, layoutResult.stageY + layoutResult.stageMaxHeight, clampedSpatial);
                stageView.setViewportReveal(true, animClipTop - stageCurrentY, animClipBottom - stageCurrentY, animator.getEffectsProgress());
                final float avatarWinMaxY = lerp(originAvatarMaxY, layoutResult.stageY + layoutResult.stageMaxHeight, clampedSpatial);
                stageView.setAvatarMaxY(true, avatarWinMaxY - stageCurrentY);
            } else {
                stageView.setViewportReveal(false, 0f, stageView.getHeight(), 1f);
                if (clampedSpatial < 0.999f) {
                    final float targetAvatarMaxY = Math.max(originAvatarMaxY, layoutResult.stageY + layoutResult.stageMaxHeight);
                    final float avatarWinMaxY = lerp(originAvatarMaxY, targetAvatarMaxY, clampedSpatial);
                    stageView.setAvatarMaxY(true, avatarWinMaxY - stageWindowY);
                } else {
                    stageView.setAvatarMaxY(false, 0f);
                }
            }
            stageLayer.setTranslationX(layoutResult.stageX);
            stageLayer.setTranslationY(stageCurrentY - stackViewport.getTop());
            final float s = lerp(1f, layoutResult.bubbleScale, spatial);
            stageLayer.setScaleX(s);
            stageLayer.setScaleY(s);
            stageLayer.setAlpha(1f);
        }

        updateMenuTransform();
        final float menuScale = Math.max(0.75f, lerp(0.86f, 1f, spatial));
        menuStack.setScaleX(menuScale);
        menuStack.setScaleY(menuScale);
        updateMenuAlpha();
        menuStack.updateBottomCards(swipeBackProgress);

        if (reactionsView != null) {
            final float reactionsDeltaY = computeReactionsDeltaY(spatial);
            reactionsView.setTranslationX(layoutResult.reactionsX - systemInsets.left);
            reactionsView.setTranslationY(layoutResult.reactionsY - systemInsets.top + reactionsDeltaY + stageSwipeShiftY + dp(8) * (1f - spatial) + reflowReactionsShiftY);
            reactionsView.setPivotX(layoutResult.reactionsPivotX);
            reactionsView.setPivotY(reactionsView.getHeight());
            if (!dismissing && reactionsDrivenBySpatial) {
                reactionsView.setTransitionProgress(Utilities.clamp(spatial, 1.03f, 0f));
                reactionsView.setScaleX(1f);
                reactionsView.setScaleY(1f);
            } else {
                final float rs = dismissing ? Math.max(0.75f, lerp(0.86f, 1f, spatial)) : 1f;
                reactionsView.setScaleX(rs);
                reactionsView.setScaleY(rs);
            }
            updateReactionsAlpha();
        }

        if (sourceHiddenInList && originAvailable && !dismissingWithAlpha) {
            computeStageClipBounds(stageClipTmp);
            final float cutTopWin = computeListCutTopInWindow(stageClipTmp[0], animator.getEffectsProgress());
            final float cutBottomWin = Math.max(originClipBottom, stageClipTmp[1]);
            final float translateY = computeListEdgeTranslateY(spatial);
            final float s = isStageScrollable() ? 1f : lerp(1f, layoutResult.bubbleScale, spatial);
            final float margin = s > 1f ? dp(12) : dp(2);
            final float topWin = originStageY + translateY - margin;
            final float bottomWin = originStageY + messageNaturalHeight + translateY + margin;
            final boolean nowDrawingEdge = topWin < cutTopWin + 1f || bottomWin > cutBottomWin - 1f;
            final boolean stateChanged = cutTopWin != lastListCutTop
                    || cutBottomWin != lastListCutBottom
                    || translateY != lastListTranslateY;
            if ((nowDrawingEdge && stateChanged) || nowDrawingEdge != wasDrawingListEdge) {
                lastListCutTop = cutTopWin;
                lastListCutBottom = cutBottomWin;
                lastListTranslateY = translateY;
                wasDrawingListEdge = nowDrawingEdge;
                invalidateSource();
            }
        }

        stageHost.invalidate();
        if (reactionsView != null) {
            reactionsHost.invalidate();
        }
        windowView.invalidate();
    }

    private float computeStackEdgeFadeScale() {
        if (layoutResult.stackScrollRange <= 0 && swipeBackProgress <= 0f) {
            return 0f;
        }
        return (!originAvailable || dismissingWithAlpha)
                ? 1f
                : animator.getEffectsProgress();
    }

    private static float computeEdgeFadeAlpha(float penetration) {
        if (penetration <= 0f) {
            return 0f;
        }
        return Utilities.clamp01(penetration / dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP));
    }

    private int computeTopStackFadeHeight(int viewportHeight) {
        if (viewportHeight <= 0) {
            return 0;
        }
        final int preferred = Math.max(dp(STACK_EDGE_FADE_HEIGHT_DP), systemInsets.top + dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP));
        return Math.min(preferred, viewportHeight / 3);
    }

    private int computeBottomStackFadeHeight(int viewportHeight) {
        if (viewportHeight <= 0) {
            return 0;
        }
        final int preferred = Math.max(dp(STACK_EDGE_FADE_HEIGHT_DP), systemInsets.bottom + dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP));
        return Math.min(preferred, viewportHeight / 3);
    }

    private void updateMenuTransform() {
        final float spatial = animator.getSpatialProgress();
        final int fullW = menuStack.getMeasuredWidth();
        final int cardW = menuStack.getCardWidth();
        final PopupSwipeBackLayout sb = request.popupLayout != null ? request.popupLayout.getSwipeBack() : null;
        float child0OffsetX = 0f;
        if (sb != null && fullW > cardW) {
            if (sb.stickToRight) {
                child0OffsetX = fullW - cardW;
            } else if (sb.stickToCenterHorizontal) {
                child0OffsetX = (fullW - cardW) * 0.5f;
            }
        }
        final float baseX = layoutResult.menuX - child0OffsetX;
        float shiftX = 0f;
        if (sb != null && swipeBackProgress > 0f && request.popupLayout != null) {
            final int liveW = Math.round(request.popupLayout.getMeasuredWidth() * request.popupLayout.getBackScaleX());
            float liveOffsetX = 0f;
            if (fullW > liveW) {
                if (sb.stickToRight) {
                    liveOffsetX = fullW - liveW;
                } else if (sb.stickToCenterHorizontal) {
                    liveOffsetX = (fullW - liveW) * 0.5f;
                }
            }
            final float visLeft = baseX + liveOffsetX + menuBgPaddings.left;
            final float visRight = baseX + liveOffsetX + liveW - menuBgPaddings.right;
            if (visRight > lastSafeRight) {
                shiftX += lastSafeRight - visRight;
            }
            if (visLeft + shiftX < lastSafeLeft) {
                shiftX += lastSafeLeft - (visLeft + shiftX);
            }
        }
        menuStack.setTranslationX(baseX + shiftX);
        menuStack.setPivotX(child0OffsetX + layoutResult.menuPivotX);

        final float menuDeltaY = computeMenuDeltaY(spatial);
        final float menuLiftOffset = dp(8) * (1f - spatial);
        final float swipeShiftY = computeMenuSwipeShiftY();
        final float baseY = layoutResult.menuY - stackViewport.getTop() - menuStack.getTop();
        menuStack.setTranslationY(baseY + swipeShiftY + menuDeltaY - menuLiftOffset + reflowMenuShiftY);
    }

    private float computeMenuSwipeShiftY() {
        if (swipeBackProgress <= 0f || request.popupLayout == null) {
            return 0f;
        }
        final int visibleH = request.popupLayout.getVisibleHeight();
        final float menuY = layoutResult.menuY - stackViewport.getScrollY() + menuStack.getPrimaryMenuTopOffset(swipeBackProgress);
        final float minY = lastSafeTop - menuBgPaddings.top;
        final float maxY = Math.max(minY, lastSafeBottom - visibleH + menuBgPaddings.bottom);
        float swipeShiftY = Utilities.clamp(menuY, maxY, minY) - menuY;
        if (swipeShiftY > 0f) {
            swipeShiftY *= swipeBackProgress;
        }
        return swipeShiftY;
    }

    private float computeStageSwipeShiftY() {
        return layoutResult.sideBySide ? 0f : computeMenuSwipeShiftY();
    }

    private void realignMenuX(int liveCardWidth) {
        if (liveCardWidth <= 0) {
            return;
        }
        layoutInput.menuNaturalWidth = liveCardWidth;
        MessageMenuLayoutHelper.recomputeMenuHorizontal(layoutInput, layoutResult);
        updateMenuTransform();
    }

    private void updateMenuAlpha() {
        if (!layoutInitialized) {
            return;
        }
        if (dismissing && menuHiddenForCustomEmojiOnDismiss) {
            menuStack.setPivotY(0f);
            menuStack.setAlpha(0f);
            menuStack.setVisibility(View.INVISIBLE);
            return;
        }
        final float effects = animator.getEffectsProgress();
        final float menuCurve = dismissing
                ? effects
                : Utilities.clamp01((effects - 0.12f) / 0.88f);
        final float a = menuCurve * (1f - customEmojiEnterProgress);
        menuStack.setAlpha(a);
        menuStack.setVisibility(layoutResult.menuMaxHeight > 0 && (a > 0.01f || !dismissing && customEmojiEnterProgress < 0.99f) ? View.VISIBLE : View.INVISIBLE);
    }

    private void updateReactionsAlpha() {
        if (reactionsView == null || !layoutInitialized) {
            return;
        }
        final float a = layoutResult.showReactions
                ? animator.getEffectsProgress() * (1f - swipeBackProgress)
                : 0f;
        reactionsView.setAlpha(a);
    }

    private boolean resolveMenuTouchPoint(MotionEvent event, @Nullable float[] outXY) {
        menuStack.getLocationOnScreen(locTmp1);
        final float sx = menuStack.getScaleX();
        final float sy = menuStack.getScaleY();
        final float x = (event.getRawX() - locTmp1[0]) / (sx > 0.01f ? sx : 1f);
        final float y = (event.getRawY() - locTmp1[1]) / (sy > 0.01f ? sy : 1f);
        if (outXY != null) {
            outXY[0] = x;
            outXY[1] = y;
        }
        return menuStack.isInsideVisibleCard(x, y);
    }

    private void onFirstFrameFallback() {
        windowView.onFirstFrameCommitted();
    }

    private static boolean isVisibleBulletinLayer(@NonNull View child) {
        return child instanceof Bulletin.ParentLayout
                && child.getVisibility() == View.VISIBLE
                && child.getAlpha() > 0.001f
                && child.getWidth() > 0
                && child.getHeight() > 0;
    }

    private boolean hasVisibleBulletin() {
        final ViewGroup container = request.bulletinContainer;
        if (container == null || !container.isAttachedToWindow()) {
            return false;
        }
        for (int i = 0, count = container.getChildCount(); i < count; i++) {
            if (isVisibleBulletinLayer(container.getChildAt(i))) {
                return true;
            }
        }
        return false;
    }

    private boolean computeVisibleOverlayBounds(
            @NonNull View overlayView,
            float dx,
            float dy,
            int pad,
            float stageTop,
            float stageBottom,
            float clipTop,
            float clipBottom,
            @NonNull RectF outRect
    ) {
        if (clipBottom <= clipTop) {
            return false;
        }
        float minL = Float.MAX_VALUE;
        float minT = Float.MAX_VALUE;
        float maxR = -Float.MAX_VALUE;
        float maxB = -Float.MAX_VALUE;
        if (overlayView instanceof ViewGroup group) {
            for (int i = 0, count = group.getChildCount(); i < count; i++) {
                final View btn = group.getChildAt(i);
                if (btn.getVisibility() != View.VISIBLE || btn.getAlpha() <= 0.001f || btn.getWidth() <= 0 || btn.getHeight() <= 0) {
                    continue;
                }
                final float l = dx + btn.getX() - pad;
                final float t = dy + btn.getY() - pad;
                final float r = dx + btn.getX() + btn.getWidth() + pad;
                final float b = dy + btn.getY() + btn.getHeight() + pad;
                if (b <= stageTop || t >= stageBottom || b <= clipTop || t >= clipBottom) {
                    continue;
                }
                minL = Math.min(minL, l);
                minT = Math.min(minT, t);
                maxR = Math.max(maxR, r);
                maxB = Math.max(maxB, b);
            }
        } else {
            minL = dx;
            minT = dy;
            maxR = dx + overlayView.getWidth();
            maxB = dy + overlayView.getHeight();
        }
        if (minL >= maxR || minT >= maxB) {
            return false;
        }
        final float clippedT = Math.max(clipTop, minT);
        final float clippedB = Math.min(clipBottom, maxB);
        if (clippedB <= clippedT) {
            return false;
        }
        outRect.set(Math.max(0f, minL), clippedT, Math.min(stageHost.getWidth(), maxR), clippedB);
        return !outRect.isEmpty();
    }

    private final class MenuWindowView extends FrameLayout {
        private static final long FIRST_FRAME_FALLBACK_DELAY_MS = 100L;

        private float downX;
        private float downY;
        private float lastPullY;
        private boolean trackingPull;
        private boolean pulling;
        private boolean firstFrameCommitArmed;
        private boolean firstFrameCommitted;
        private boolean waitingPreTiramisuShow;

        MenuWindowView(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        private void armFirstFrameCommit() {
            if (firstFrameCommitArmed || firstFrameCommitted) {
                return;
            }
            firstFrameCommitArmed = true;
            postDelayed(firstFrameFallback, FIRST_FRAME_FALLBACK_DELAY_MS);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isHardwareAccelerated()) {
                final AttachedSurfaceControl surfaceControl = getRootSurfaceControl();
                if (surfaceControl != null) {
                    final SurfaceControl.Transaction tx = new SurfaceControl.Transaction();
                    tx.addTransactionCommittedListener(getContext().getMainExecutor(), this::onFirstFrameCommitted);
                    if (surfaceControl.applyTransactionOnDraw(tx)) {
                        return;
                    }
                    tx.close();
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isHardwareAccelerated()) {
                getViewTreeObserver().registerFrameCommitCallback(this::onPreTiramisuFrameDrawn);
            } else {
                postOnAnimation(this::onPreTiramisuFrameDrawn);
            }
        }

        private void onPreTiramisuFrameDrawn() {
            if (firstFrameCommitted || !isAttachedToWindow() || !isActive()) {
                return;
            }
            if (hasWindowFocus()) {
                onFirstFrameCommitted();
                return;
            }
            waitingPreTiramisuShow = true;
            postOnAnimation(() -> postOnAnimation(this::onFirstFrameCommitted));
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(hasWindowFocus);
            if (hasWindowFocus && waitingPreTiramisuShow && !firstFrameCommitted) {
                onFirstFrameCommitted();
            }
        }

        private void onFirstFrameCommitted() {
            removeCallbacks(firstFrameFallback);
            waitingPreTiramisuShow = false;
            if (firstFrameCommitted || !isAttachedToWindow() || !isActive()) {
                return;
            }
            firstFrameCommitted = true;
            updateSourceVisibility();
            startOpenAnimationIfNeeded();
        }

        private void startOpenAnimationIfNeeded() {
            if (openAnimationRequested || dismissing || !layoutInitialized) {
                return;
            }
            openAnimationRequested = true;
            prepareReactionsForOpen();
            animator.animate(MessageMenuAnimator.Transition.OPEN, () -> {
                openAnimationFinished = true;
                if (reactionsDrivenBySpatial && reactionsView != null) {
                    reactionsDrivenBySpatial = false;
                    reactionsView.setTransitionProgress(1f);
                }
                if (!dismissing) {
                    request.host.focusFirstItem();
                }
            });
        }

        private void updateSourceVisibility() {
            swapSource(stageLayer.getVisibility() == VISIBLE && stageLayer.getAlpha() > 0f
                    && stageLayer.getHeight() > 0 && stageView.hasRenderableContent());
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            if (inheritSecureFlag()) {
                postInvalidateOnAnimation();
                return;
            }
            if (!dismissing && !layoutInitialized && getWidth() > 0 && getHeight() > 0) {
                computeAndApplyLayout(false);
            }
            backdrop.draw(canvas, getWidth(), getHeight(), animator.getEffectsProgress());
            super.dispatchDraw(canvas);
            if (!dismissing && layoutInitialized) {
                if (firstFrameCommitted) {
                    updateSourceVisibility();
                    startOpenAnimationIfNeeded();
                } else {
                    armFirstFrameCommit();
                }
            }
        }

        private boolean canPullReactions() {
            return openAnimationFinished && isActive() && swipeBackProgress == 0f && customEmojiEnterProgress == 0f
                    && reactionsView != null && layoutResult.showReactions && reactionsView.isShown()
                    && reactionsView.showCustomEmojiReaction() && reactionsView.getReactionsWindow() == null
                    && stackViewport.getScrollY() == 0 && !stageView.canScrollVertically(-1);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pulling = false;
                downX = event.getX();
                downY = event.getY();
                trackingPull = canPullReactions() && !isInsideMenu(event);
            } else if (trackingPull) {
                if (action != MotionEvent.ACTION_MOVE || !canPullReactions()) {
                    trackingPull = false;
                    if (pulling) {
                        reactionsView.finishReactionPull(action == MotionEvent.ACTION_UP && canPullReactions());
                    }
                } else {
                    final float dy = event.getY() - downY;
                    final float dx = Math.abs(event.getX() - downX);
                    if (!pulling && (dx > AndroidUtilities.touchSlop || Math.abs(dy) > AndroidUtilities.touchSlop)) {
                        if (dy <= dx) {
                            trackingPull = false;
                        } else {
                            pulling = true;
                            lastPullY = downY + AndroidUtilities.touchSlop;
                            final MotionEvent cancel = MotionEvent.obtain(event);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                        }
                    }
                    if (pulling) {
                        reactionsView.pullReactions(event.getY() - lastPullY);
                        lastPullY = event.getY();
                    }
                }
            }
            return pulling || super.dispatchTouchEvent(event);
        }

        private boolean isInsideMenu(MotionEvent event) {
            return resolveMenuTouchPoint(event, null);
        }

        @Override
        public boolean dispatchKeyEventPreIme(KeyEvent event) {
            if (!focusable && event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK
                    && event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                handleBackPress();
                return true;
            }
            return super.dispatchKeyEventPreIme(event);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (!dismissing && getWidth() > 0 && getHeight() > 0 && (!layoutInitialized || changed)) {
                computeAndApplyLayout(layoutInitialized);
                if (openAnimationRequested) {
                    animateReactionsIfReady();
                }
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            backdrop.updateMatrix(this);
        }
    }

    private final class StageLayer extends FrameLayout {
        StageLayer(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            stageView.resetLiveCompactCardUnderlay();
            super.dispatchDraw(canvas);
            stageView.resetLiveCompactCardUnderlay();
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
            final boolean isVideo = videoOverlay != null && child == videoOverlay.getContainer();
            if (isVideo) {
                if (videoOverlay.isUnderlay() && videoOverlay.isActive()) {
                    stageView.drawLiveCompactCardUnderlay(canvas);
                }
                videoOverlay.drawRoundShadowIfNeeded(canvas, stageView.getLiveCell());
            }
            final boolean result = super.drawChild(canvas, child, drawingTime);
            if (isVideo) {
                videoOverlay.drawVideoTopOverlaysIfNeeded(canvas, stageView.getLiveCell());
            }
            return result;
        }
    }

    private final class StageHost extends FrameLayout {
        StageHost(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
            final int vpTop = stackViewport.getScrollY();
            final int vpHeight = stackViewport.getHeight();
            final int vpBottom = vpTop + vpHeight;
            final float stackFadeScale = computeStackEdgeFadeScale();
            final int topFadeH = stackFadeScale > 0.001f ? computeTopStackFadeHeight(vpHeight) : 0;
            final int bottomFadeH = stackFadeScale > 0.001f ? computeBottomStackFadeHeight(vpHeight) : 0;
            final int topSafeY = vpTop + systemInsets.top + dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP);
            final int bottomSafeY = vpBottom - systemInsets.bottom - dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP);

            final boolean stage = child == stageLayer;
            if (!stage && child != menuStack) {
                return super.drawChild(canvas, child, drawingTime);
            }
            if (stage && !sourceHiddenInList && canSwapSourceInOneFrame()) {
                return false;
            }
            final float fadeScale = stage ? stackFadeScale : stackFadeScale * (1f - Utilities.clamp01(swipeBackProgress));
            if (!stage && (fadeScale <= 0.001f || topFadeH + bottomFadeH == 0)) {
                return super.drawChild(canvas, child, drawingTime);
            }

            final float scale = child.getScaleY();
            final float childTop = child.getY() + child.getPivotY() * (1f - scale);
            final float childBottom = childTop + (stage ? child.getHeight() : menuStack.getVisibleStackHeight()) * scale;
            final int margin = dp(stage ? 16 : 8);
            final float topAlpha = topFadeH > 0 && childTop - margin < vpTop + topFadeH && childBottom + margin > vpTop
                    ? computeEdgeFadeAlpha(topSafeY - childTop) * fadeScale : 0f;
            final float bottomAlpha = bottomFadeH > 0 && childBottom + margin > vpBottom - bottomFadeH && childTop - margin < vpBottom
                    ? computeEdgeFadeAlpha(childBottom - bottomSafeY) * fadeScale : 0f;
            final boolean stackFade = topAlpha > 0.001f || bottomAlpha > 0.001f;
            if (!stage && !stackFade) {
                return super.drawChild(canvas, child, drawingTime);
            }

            final float stageVisualTop = childTop - margin;
            final float stageVisualBottom = Math.max(childBottom, childTop + child.getHeight() * scale) + margin;
            float top = stageVisualTop;
            float bottom = stageVisualBottom;
            final ChatActivityFadeView fadeView = request.fadeView;
            final View sideControlsView = request.sideControlsView;
            final ViewGroup bulletinContainer = request.bulletinContainer;
            final float fadeAlpha = 1f - animator.getEffectsProgress();
            float fadeDx = 0f;
            float fadeDy = 0f;
            boolean edgeFade = false;
            float sideDx = 0f;
            float sideDy = 0f;
            boolean sideControlsOverlay = false;
            bulletinOverlayCount = 0;
            float layerTop = Math.max(top, vpTop);
            float layerBottom = Math.min(bottom, vpBottom);
            if (stage) {
                computeStageClipBounds(stageClipTmp);
                final int offsetY = vpTop - stackViewport.getTop();
                top = stageClipTmp[0] + offsetY;
                bottom = stageClipTmp[1] + offsetY;
                layerTop = Math.max(top, vpTop);
                layerBottom = Math.min(bottom, vpBottom);
                if (fadeAlpha > 0.001f && layerBottom > layerTop) {
                    final boolean allowChatOverlays = !dismissingWithAlpha && originAvailable;
                    final boolean canFade = allowChatOverlays && fadeView != null && fadeView.getVisibility() == VISIBLE && fadeView.isAttachedToWindow();
                    final boolean canSide = allowChatOverlays && sideControlsView != null && sideControlsView.getVisibility() == VISIBLE
                            && sideControlsView.getAlpha() > 0.001f && sideControlsView.isAttachedToWindow();
                    int hostScreenX = 0;
                    int hostScreenY = 0;
                    boolean hasHostLoc = false;
                    if (canFade || canSide) {
                        getLocationOnScreen(locTmp1);
                        hostScreenX = locTmp1[0];
                        hostScreenY = locTmp1[1];
                        hasHostLoc = true;
                    }
                    if (canFade) {
                        fadeView.getLocationOnScreen(locTmp2);
                        fadeDx = locTmp2[0] - hostScreenX;
                        fadeDy = locTmp2[1] - hostScreenY;
                        edgeFade = fadeView.intersectsEdgeFade(top - fadeDy, bottom - fadeDy);
                    }
                    if (canSide) {
                        sideControlsView.getLocationOnScreen(locTmp2);
                        sideDx = locTmp2[0] - hostScreenX;
                        sideDy = locTmp2[1] - hostScreenY;
                        sideControlsOverlay = computeVisibleOverlayBounds(
                                sideControlsView, sideDx, sideDy, dp(6),
                                stageVisualTop, stageVisualBottom,
                                layerTop, layerBottom,
                                sideOverlayRect
                        );
                    }
                    if (bulletinContainer != null && bulletinContainer.isAttachedToWindow()) {
                        for (int i = 0, count = bulletinContainer.getChildCount(); i < count; i++) {
                            final View overlayChild = bulletinContainer.getChildAt(i);
                            if (!isVisibleBulletinLayer(overlayChild)) {
                                continue;
                            }
                            if (!hasHostLoc) {
                                getLocationOnScreen(locTmp1);
                                hostScreenX = locTmp1[0];
                                hostScreenY = locTmp1[1];
                                hasHostLoc = true;
                            }
                            overlayChild.getLocationOnScreen(locTmp2);
                            final float bDx = locTmp2[0] - hostScreenX;
                            final float bDy = locTmp2[1] - hostScreenY;
                            if (computeVisibleOverlayBounds(
                                    overlayChild, bDx, bDy, dp(12),
                                    stageVisualTop, stageVisualBottom,
                                    layerTop, layerBottom,
                                    bulletinOverlayRect
                            )) {
                                final BulletinOverlayEntry entry;
                                if (bulletinOverlayCount < bulletinOverlays.size()) {
                                    entry = bulletinOverlays.get(bulletinOverlayCount);
                                } else {
                                    entry = new BulletinOverlayEntry();
                                    bulletinOverlays.add(entry);
                                }
                                entry.view = overlayChild;
                                entry.dx = bDx;
                                entry.dy = bDy;
                                entry.rect.set(bulletinOverlayRect);
                                bulletinOverlayCount++;
                            }
                        }
                    }
                }
                wasDrawingBulletinOverlay = bulletinOverlayCount > 0;
            }
            final boolean needLayer = (edgeFade || sideControlsOverlay || bulletinOverlayCount > 0 || stackFade) && layerBottom > layerTop;
            final int save = needLayer ? canvas.saveLayer(0f, layerTop, getWidth(), layerBottom, null) : canvas.save();
            if (stage) {
                canvas.clipRect(0f, top, getWidth(), bottom);
            }
            final boolean result = super.drawChild(canvas, child, drawingTime);
            if (needLayer && edgeFade) {
                canvas.save();
                canvas.translate(fadeDx, fadeDy);
                fadeView.drawEdgeFadeOverContent(canvas, -fadeDx, top - fadeDy, getWidth() - fadeDx, bottom - fadeDy, fadeAlpha);
                canvas.restore();
            }
            if (needLayer && sideControlsOverlay) {
                sideControlsOverlayPaint.setAlpha(Math.round(0xFF * fadeAlpha * sideControlsView.getAlpha()));
                final int scSave = canvas.saveLayer(
                        sideOverlayRect.left, sideOverlayRect.top,
                        sideOverlayRect.right, sideOverlayRect.bottom,
                        sideControlsOverlayPaint
                );
                canvas.translate(sideDx, sideDy);
                sideControlsView.draw(canvas);
                canvas.restoreToCount(scSave);
            }
            if (needLayer && bulletinOverlayCount > 0) {
                for (int i = 0; i < bulletinOverlayCount; i++) {
                    final BulletinOverlayEntry entry = bulletinOverlays.get(i);
                    sideControlsOverlayPaint.setAlpha(Math.round(0xFF * fadeAlpha * entry.view.getAlpha()));
                    final int bSave = canvas.saveLayer(
                            entry.rect.left, entry.rect.top,
                            entry.rect.right, entry.rect.bottom,
                            sideControlsOverlayPaint
                    );
                    canvas.translate(entry.dx, entry.dy);
                    entry.view.draw(canvas);
                    canvas.restoreToCount(bSave);
                    entry.view = null;
                }
                bulletinOverlayCount = 0;
            } else if (bulletinOverlayCount > 0) {
                for (int i = 0; i < bulletinOverlayCount; i++) {
                    bulletinOverlays.get(i).view = null;
                }
                bulletinOverlayCount = 0;
            }
            if (needLayer && topAlpha > 0.001f) {
                stackFadeRect.set(0f, vpTop, getWidth(), vpTop + topFadeH);
                stackGradientClip.draw(canvas, stackFadeRect, GradientClip.TOP, topAlpha);
            }
            if (needLayer && bottomAlpha > 0.001f) {
                stackFadeRect.set(0f, vpBottom - bottomFadeH, getWidth(), vpBottom);
                stackGradientClip.draw(canvas, stackFadeRect, GradientClip.BOTTOM, bottomAlpha);
            }
            canvas.restoreToCount(save);
            return result;
        }
    }

    private final class ReactionsHost extends FrameLayout {
        ReactionsHost(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
            final int stageVisualHeight = layoutResult.stageMaxHeight + layoutResult.stageExtraTop + layoutResult.stageExtraBottom;
            if (child == reactionsView && layoutResult.stackScrollRange > stageVisualHeight) {
                final int pushOff = Math.max(0, stackViewport.getScrollY() - stageVisualHeight);
                if (pushOff > 0) {
                    final float topEdge = -systemInsets.top;
                    final float scaleY = child.getScaleY();
                    final float pivotY = child.getPivotY();
                    final float baseTop = child.getTop() + child.getTranslationY();
                    final float childTop = baseTop + pivotY - pivotY * scaleY;
                    final float childBottom = baseTop + pivotY + (child.getHeight() - pivotY) * scaleY;
                    if (childBottom <= topEdge) {
                        return false;
                    }
                    final float topAlpha = computeEdgeFadeAlpha(dp(MessageMenuLayoutHelper.VERTICAL_EDGE_MARGIN_DP) - childTop)
                            * computeStackEdgeFadeScale();
                    final int fadeH = computeTopStackFadeHeight(stackViewport.getHeight());
                    if (topAlpha > 0.001f && fadeH > 0 && childTop < topEdge + fadeH) {
                        final float saveBottom = Math.min(getHeight(), childBottom + dp(8));
                        if (saveBottom <= topEdge) {
                            return false;
                        }
                        final int save = canvas.saveLayer(0f, topEdge, getWidth(), saveBottom, null);
                        final boolean r = super.drawChild(canvas, child, drawingTime);
                        reactionsFadeRect.set(0f, topEdge, getWidth(), topEdge + fadeH);
                        reactionsGradientClip.draw(canvas, reactionsFadeRect, GradientClip.TOP, topAlpha);
                        canvas.restoreToCount(save);
                        return r;
                    }
                    if (childTop < topEdge) {
                        final int save = canvas.save();
                        canvas.clipRect(0f, topEdge, getWidth(), getHeight());
                        final boolean r = super.drawChild(canvas, child, drawingTime);
                        canvas.restoreToCount(save);
                        return r;
                    }
                }
            }
            return super.drawChild(canvas, child, drawingTime);
        }
    }

    private final class StackScrollView extends ScrollView {
        private final float[] menuTouchTmp = new float[2];
        private float downY;
        private float downMenuX;
        private float downMenuY;
        private boolean downInsideMenu;
        private boolean deferToMenu;

        StackScrollView(@NonNull Context context) {
            super(context);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setVerticalFadingEdgeEnabled(false);
            setFocusable(false);
        }

        void layoutStack(int width, int height, int scrollY) {
            if (stageHost.getMeasuredHeight() != height + layoutResult.stackScrollRange) {
                forceLayout();
            }
            measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            layout(0, 0, width, height);
            scrollTo(0, scrollY);
        }

        @Override
        protected void measureChildWithMargins(View child, int widthSpec, int widthUsed, int heightSpec, int heightUsed) {
            final int height = MeasureSpec.getSize(heightSpec) + layoutResult.stackScrollRange;
            child.measure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            final int save = canvas.save();
            canvas.clipRect(0, getScrollY(), getWidth(), getScrollY() + getHeight());
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            if (layoutResult.stackScrollRange <= 0 || swipeBackProgress > 0f) {
                downInsideMenu = false;
                deferToMenu = false;
                return false;
            }
            final int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downY = event.getY();
                deferToMenu = false;
                downInsideMenu = resolveMenuTouchPoint(event, menuTouchTmp);
                downMenuX = menuTouchTmp[0];
                downMenuY = menuTouchTmp[1];
            } else if (action == MotionEvent.ACTION_MOVE && downInsideMenu) {
                if (deferToMenu) {
                    return false;
                }
                final float dy = event.getY() - downY;
                if (dy != 0f) {
                    final int dir = dy < 0f ? 1 : -1;
                    if ((dir < 0 || !canScrollVertically(1))
                            && menuStack.canScrollContentVertically(downMenuX, downMenuY, dir)) {
                        if (Math.abs(dy) > AndroidUtilities.touchSlop) {
                            deferToMenu = true;
                        }
                        return false;
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                downInsideMenu = false;
                deferToMenu = false;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override
        public boolean onStartNestedScroll(View child, View target, int axes) {
            return false;
        }

        @Override
        public void computeScroll() {
            if (!dismissing) {
                super.computeScroll();
            }
        }

        @Override
        protected void onScrollChanged(int x, int y, int oldX, int oldY) {
            super.onScrollChanged(x, y, oldX, oldY);
            if (y != oldY && layoutInitialized && !dismissing) {
                applyAnimationProgress(animator.getSpatialProgress(), animator.getEffectsProgress());
            }
        }
    }
}
