/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.chats.components;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.MessageMenuGroupingMode;
import com.exteragram.messenger.ai.AiController;
import com.exteragram.messenger.components.ActionRow;
import com.exteragram.messenger.messagemenu.appearance.MessageMenuBackdrop;
import com.exteragram.messenger.messagemenu.appearance.MessageMenuStyleHelper;
import com.exteragram.messenger.preferences.components.CustomPreferenceCell;
import com.exteragram.messenger.utils.chats.GlassMenuHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.BackgroundGradientDrawable;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import me.vkryl.core.reference.ReferenceList;

@SuppressLint("ViewConstructor")
public class MessageMenuPreviewCell extends FrameLayout implements CustomPreferenceCell, Theme.Colorable {

    public static final int ITEM_NONE = 0;
    public static final int ITEM_GROUP_TOGGLE = -1;
    public static final int ITEM_REPLY = 1;
    public static final int ITEM_COPY = 2;
    public static final int ITEM_CLEAR = 3;
    public static final int ITEM_COPY_PHOTO = 4;
    public static final int ITEM_FORWARD = 5;
    public static final int ITEM_SAVE = 6;
    public static final int ITEM_REPEAT = 7;
    public static final int ITEM_HISTORY = 8;
    public static final int ITEM_PIN = 9;
    public static final int ITEM_TRANSLATE = 10;
    public static final int ITEM_REPORT = 11;
    public static final int ITEM_DELETE = 12;
    public static final int ITEM_GENERATE = 13;
    public static final int ITEM_DETAILS = 14;
    private static final int ITEM_COPY_LINK = 15;
    private static final int ITEM_EDIT = 16;

    private static final int PREVIEW_HEIGHT_DP = 424;
    private static final int TOP_INSET_DP = 14;
    private static final int BOTTOM_INSET_DP = 14;
    private static final int MSG_GAP_DP = 4;
    private static final int MENU_CARD_GAP_DP = 8;
    private static final int MIN_MENU_INNER_WIDTH_DP = 228;
    private static final int MAX_MENU_WIDTH_DP = 272;
    private static final int MAX_REACTIONS_WIDTH_DP = 320;
    private static final int REACTIONS_PAD_H_DP = 8;
    private static final int REACTIONS_PAD_V_DP = 4;
    private static final int REACTIONS_CLASSIC_PAD_BOTTOM_DP = 22;
    private static final int REACTIONS_PILL_HEIGHT_DP = 48;
    private static final long ELEVATED_ANIM_DURATION_MS = 380L;
    private static final long MENU_ANIM_DURATION_MS = 340L;
    private static final long BLUR_ANIM_DURATION_MS = 340L;
    private static final long ACTION_ROW_POS_ANIM_DURATION_MS = 360L;
    private static final int BLUR_DOWNSCALE = 12;
    private static final int CLASSIC_DIM_ALPHA_LIGHT = 0x24;
    private static final int CLASSIC_DIM_ALPHA_DARK = 0x38;
    private static final float LIFT_SCALE = 1.015f;

    private static final class MenuEntry {
        final int id;
        final CharSequence title;
        @DrawableRes
        final int iconRes;

        MenuEntry(int id, CharSequence title, @DrawableRes int iconRes) {
            this.id = id;
            this.title = title;
            this.iconRes = iconRes;
        }
    }

    private static final class TrackedGlass {
        final WeakReference<View> viewRef;
        final WeakReference<BlurredBackgroundDrawable> drawableRef;

        TrackedGlass(View view, BlurredBackgroundDrawable drawable) {
            this.viewRef = new WeakReference<>(view);
            this.drawableRef = new WeakReference<>(drawable);
        }
    }

    private static final class RowSnapshot {
        final float visualY;
        final float alpha;
        final float scale;

        RowSnapshot(float visualY, float alpha, float scale) {
            this.visualY = visualY;
            this.alpha = alpha;
            this.scale = scale;
        }
    }

    private static final class RowAnimation {
        final View view;
        final float fromTranslationY;
        final float fromAlpha;
        final float fromScale;

        RowAnimation(View view, float fromTranslationY, float fromAlpha, float fromScale) {
            this.view = view;
            this.fromTranslationY = fromTranslationY;
            this.fromAlpha = fromAlpha;
            this.fromScale = fromScale;
        }
    }

    private static final class ExitingRow {
        final int id;
        final View view;
        final float visualY;
        final float fromAlpha;
        final float fromScale;
        float currentAlpha;
        float currentScale;
        float currentTranslationY;

        ExitingRow(int id, View view, float visualY, float fromAlpha, float fromScale) {
            this.id = id;
            this.view = view;
            this.visualY = visualY;
            this.fromAlpha = fromAlpha;
            this.fromScale = fromScale;
            this.currentAlpha = fromAlpha;
            this.currentScale = fromScale;
        }
    }

    private final int currentAccount;
    @Nullable
    private final INavigationLayout parentLayout;
    @Nullable
    private final Theme.ResourcesProvider resourcesProvider;
    private final BubblePreviewMessageCell.BubbleResourcesProvider bubbleResourcesProvider;

    private final BackdropSceneView backdropScene;
    private final View scrimOverlayView;
    private final ChatMessageCell selectedCell;
    private final ChatMessageCell[] backgroundCells;
    private final MessageObject selectedMessage;
    private final MessageObject[] backgroundMessages;
    private final ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout;
    @Nullable
    private final ScrollView popupScrollView;
    @Nullable
    private final LinearLayout popupLinearLayout;
    private final ActionRow actionRow;
    private final FrameLayout actionRowWrapper;
    private final ReactionsContainerLayout reactionsView;

    private Drawable shadowDrawable;
    private final ViewPositionWatcher viewPositionWatcher;
    private final GlassSourceBitmap glassSourceBitmap;
    private final ReferenceList<View> linkedViews = new ReferenceList<>();
    private final ReferenceList<BlurredBackgroundDrawable> linkedDrawables = new ReferenceList<>();
    private final ArrayList<TrackedGlass> trackedGlassDrawables = new ArrayList<>();
    private final BlurredBackgroundDrawableViewFactory glassFactory;

    private final Paint surfacePaint = new Paint();
    private final Paint cardStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scrimVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint classicDimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix blurMatrix = new Matrix();
    private final Matrix glassMatrix = new Matrix();
    private final Rect menuBgPaddings = new Rect();
    private final Rect actionRowBgPaddings = new Rect();
    private final RectF tmpRectF = new RectF();
    private final RectF borderRectF = new RectF();

    private BackgroundGradientDrawable.Disposable backgroundGradientDisposable;
    private BackgroundGradientDrawable.Disposable oldBackgroundGradientDisposable;
    private Drawable backgroundDrawable;
    private Drawable oldBackgroundDrawable;

    @Nullable
    private Bitmap blurBitmap;
    @Nullable
    private Bitmap optionsBitmap;
    @Nullable
    private BitmapShader blurBitmapShader;
    @Nullable
    private Paint blurBitmapPaint;
    private int blurWidth;
    private int blurHeight;
    private boolean blurDirty = true;
    private int veilMaxAlpha;
    private int fallbackMaxAlpha;
    private int classicDimMaxAlpha;

    private float elevatedProgress;
    private float elevatedAnimStart;
    private float elevatedAnimTarget;
    private float backdropBlurProgress;
    private float actionRowAboveProgress;
    private float groupProgress;
    private float groupAnimStart;
    private float groupAnimTarget;
    private float currentPopupHeight = -1f;
    private float animStartPopupHeight = -1f;
    private float animTargetPopupHeight = -1f;
    private int naturalPopupHeight;
    private boolean popupHeightAnimating;
    private boolean pendingElevatedTransition;
    private boolean pendingMenuTransition;
    private int pendingFocusedItemId;
    private boolean pendingItemAdded;
    private int pendingRemovedIndex = -1;
    private float pendingRemovedVisualY = Float.NaN;
    private int pendingRemovedRowHeight;
    private int pendingOldScrollY;
    private final SparseArray<RowSnapshot> pendingOldRows = new SparseArray<>();
    private final SparseArray<RowSnapshot> pendingReaddedRows = new SparseArray<>();
    private final ArrayList<RowAnimation> activeRowAnimations = new ArrayList<>();
    private final ArrayList<ExitingRow> exitingRows = new ArrayList<>();
    @Nullable
    private ValueAnimator elevatedAnimator;
    @Nullable
    private ValueAnimator backdropBlurAnimator;
    @Nullable
    private ValueAnimator actionRowAboveAnimator;
    @Nullable
    private ValueAnimator menuTransitionAnimator;
    @Nullable
    private ValueAnimator popupHeightAnimator;
    @Nullable
    private ViewTreeObserver.OnPreDrawListener pendingPreDrawListener;

    private int selectedClassicY;
    private int selectedElevatedY;
    private int reactionsClassicY;
    private int reactionsElevatedY;
    private float reactionsScale = 1f;
    private int menuVisualTopClassic;
    private int menuVisualTopElevated;
    private int backdropSelectedGapBottom;
    private boolean touchInScrollableMenu;
    private boolean released;

    public MessageMenuPreviewCell(
            @NonNull Context context,
            @NonNull BaseFragment parentFragment,
            @Nullable INavigationLayout parentLayout,
            @Nullable Theme.ResourcesProvider resourcesProvider
    ) {
        super(context);
        this.currentAccount = parentFragment.getCurrentAccount();
        this.parentLayout = parentLayout;
        this.resourcesProvider = resourcesProvider;
        this.bubbleResourcesProvider = new BubblePreviewMessageCell.BubbleResourcesProvider(context, resourcesProvider, false);
        this.elevatedProgress = ExteraConfig.getElevatedMessageMenu() ? 1f : 0f;
        this.elevatedAnimStart = this.elevatedProgress;
        this.elevatedAnimTarget = this.elevatedProgress;
        final MessageMenuGroupingMode groupingMode = ExteraConfig.getMessageMenuGroupingMode();
        this.backdropBlurProgress = ExteraConfig.getElevatedMessageMenuBlur() ? 1f : 0f;
        this.actionRowAboveProgress = groupingMode == MessageMenuGroupingMode.TOP ? 1f : 0f;
        this.groupProgress = groupingMode != MessageMenuGroupingMode.OFF ? 1f : 0f;
        this.groupAnimStart = this.groupProgress;
        this.groupAnimTarget = this.groupProgress;

        setWillNotDraw(false);
        setClipChildren(true);
        setClipToPadding(true);

        shadowDrawable = Theme.getThemedDrawableByKey(context, R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow, resourcesProvider);
        classicDimPaint.setColor(Color.BLACK);
        cardStrokePaint.setStyle(Paint.Style.STROKE);
        cardStrokePaint.setStrokeWidth(dpf2(0.66f));

        viewPositionWatcher = new ViewPositionWatcher(this);
        glassSourceBitmap = new GlassSourceBitmap();
        glassFactory = new BlurredBackgroundDrawableViewFactory(glassSourceBitmap) {
            @Override
            public BlurredBackgroundDrawable create(View view, BlurredBackgroundColorProvider provider, boolean multiwindow) {
                final BlurredBackgroundDrawable drawable = super.create(view, provider, multiwindow);
                if (view != null) {
                    trackedGlassDrawables.add(new TrackedGlass(view, drawable));
                    if (view.isLaidOut() && ViewPositionWatcher.computeRectInParent(view, MessageMenuPreviewCell.this, tmpRectF)) {
                        drawable.setSourceOffset(tmpRectF.left, tmpRectF.top);
                    }
                }
                return drawable;
            }
        };
        glassFactory.setLinkedViewsRef(linkedViews);
        glassFactory.setLinkedDrawablesRef(linkedDrawables);
        glassFactory.setSourceRootView(viewPositionWatcher, this);
        glassFactory.setTrackReattach(true);

        final int baseDate = (int) (System.currentTimeMillis() / 1000) - 60 * 10;
        backgroundMessages = new MessageObject[] {
                createMessage(R.string.MessageMenuPreviewTop, baseDate, true, 1),
                createMessage(R.string.MessageMenuPreviewMiddle, baseDate + 60, true, 3),
                createMessage(R.string.MessageMenuPreviewReply1, baseDate + 90, false, 4),
                createMessage(R.string.MessageMenuPreviewBottom, baseDate + 120, true, 5),
                createMessage(R.string.MessageMenuPreviewReply2, baseDate + 150, false, 6),
                createMessage(R.string.MessageMenuPreviewReply3, baseDate + 180, true, 7)
        };
        selectedMessage = createMessage(R.string.MessageMenuPreviewMessage, baseDate + 30, false, 2);

        backdropScene = new BackdropSceneView(context);
        backgroundCells = new ChatMessageCell[backgroundMessages.length];
        for (int i = 0; i < backgroundMessages.length; i++) {
            final ChatMessageCell cell = createPreviewMessageCell(context, backgroundMessages[i]);
            backgroundCells[i] = cell;
            backdropScene.addView(cell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        }
        addView(backdropScene, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        scrimOverlayView = new View(context) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                drawBackdropOverlay(canvas, getWidth(), getHeight());
            }
        };
        scrimOverlayView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(scrimOverlayView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        selectedCell = createPreviewMessageCell(context, selectedMessage);
        addView(selectedCell, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        reactionsView = new ReactionsContainerLayout(ReactionsContainerLayout.TYPE_DEFAULT, parentFragment, context, currentAccount, resourcesProvider) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                return false;
            }
        };
        reactionsView.setDelegate(new ReactionsContainerLayout.ReactionsContainerDelegate() {
            @Override
            public void onReactionClicked(View v, ReactionsLayoutInBubble.VisibleReaction visibleReaction, boolean longpress, boolean addToRecent) {
            }
        });
        reactionsView.forceAttachToParent = true;
        reactionsView.setTransitionProgress(1f);
        reactionsView.bigCircleOffset = dp(36);
        final int reactionsPadH = dp(REACTIONS_PAD_H_DP);
        final int reactionsPadTop = dp(REACTIONS_PAD_V_DP);
        final int reactionsPadBottom = dp(REACTIONS_CLASSIC_PAD_BOTTOM_DP);
        reactionsView.setPadding(reactionsPadH, reactionsPadTop, reactionsPadH, reactionsPadBottom);
        addView(reactionsView, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT,
                REACTIONS_PILL_HEIGHT_DP + REACTIONS_PAD_V_DP + REACTIONS_CLASSIC_PAD_BOTTOM_DP,
                Gravity.TOP | Gravity.LEFT
        ));
        applyReactionsMode(ExteraConfig.getElevatedMessageMenu());
        reactionsView.setMessage(selectedMessage, null, false);

        actionRow = new ActionRow(context, resourcesProvider, createActionRowItems(), false);
        actionRowWrapper = new FrameLayout(context);
        actionRowWrapper.setTag(R.id.fit_width_tag, 1);
        actionRowWrapper.addView(actionRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56));
        actionRowWrapper.setVisibility(groupingMode != MessageMenuGroupingMode.OFF ? VISIBLE : GONE);
        addView(actionRowWrapper, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        popupLayout = new PreviewPopupLayout(context, resourcesProvider);
        popupLayout.setAnimationEnabled(false);
        popupLayout.setCascadeEnabled(false);
        popupLayout.setFitItems(true);
        popupScrollView = popupLayout.getChildCount() > 0 && popupLayout.getChildAt(0) instanceof ScrollView
                ? (ScrollView) popupLayout.getChildAt(0)
                : null;
        popupLinearLayout = popupScrollView != null && popupScrollView.getChildCount() > 0 && popupScrollView.getChildAt(0) instanceof LinearLayout
                ? (LinearLayout) popupScrollView.getChildAt(0)
                : null;
        if (popupScrollView != null) {
            popupScrollView.setOverScrollMode(OVER_SCROLL_NEVER);
            popupScrollView.setVerticalScrollBarEnabled(false);
        }
        addView(popupLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));

        updateScrimColors();
        rebuildMenuItems(ITEM_NONE, false, false);
        applyMenuStyle();
    }

    private ChatMessageCell createPreviewMessageCell(Context context, MessageObject messageObject) {
        final ChatMessageCell cell = new BubblePreviewMessageCell(context, currentAccount, bubbleResourcesProvider) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                return false;
            }

            @Override
            public void setPressed(boolean pressed) {
            }
        };
        cell.isChat = false;
        cell.setFullyDraw(true);
        cell.setMessageObject(messageObject, null, false, false, false);
        return cell;
    }

    private MessageObject createMessage(int textRes, int date, boolean out, int id) {
        final TLRPC.TL_message message = new TLRPC.TL_message();
        message.message = LocaleController.getString(textRes);
        message.date = date;
        message.dialog_id = out ? 1 : -1;
        message.flags = 257;
        message.id = id;
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.out = out;
        message.from_id = new TLGen_Peer_peerUser();
        message.from_id.user_id = out ? UserConfig.getInstance(currentAccount).getClientUserId() : 2;
        message.peer_id = new TLGen_Peer_peerUser();
        message.peer_id.user_id = out ? 2 : 1;
        return BubblePreviewMessageCell.createMessageObject(currentAccount, message);
    }

    private List<ActionRow.ActionItem> createActionRowItems() {
        return Arrays.asList(
                new ActionRow.ActionItem(R.drawable.menu_reply, true, v -> {}),
                new ActionRow.ActionItem(R.drawable.msg_delete, true, v -> {}),
                new ActionRow.ActionItem(R.drawable.msg_copy, true, v -> {}),
                new ActionRow.ActionItem(R.drawable.msg_forward, true, v -> {})
        );
    }

    private List<MenuEntry> buildMenuEntries(boolean grouped) {
        final ArrayList<MenuEntry> entries = new ArrayList<>();
        if (!grouped) {
            entries.add(new MenuEntry(ITEM_REPLY, LocaleController.getString(R.string.Reply), R.drawable.menu_reply));
            entries.add(new MenuEntry(ITEM_COPY, LocaleController.getString(R.string.Copy), R.drawable.msg_copy));
        }
        entries.add(new MenuEntry(ITEM_COPY_LINK, LocaleController.getString(R.string.CopyLink), R.drawable.msg_link));
        if (ExteraConfig.getShowClearButton()) {
            entries.add(new MenuEntry(ITEM_CLEAR, LocaleController.getString(R.string.Clear), R.drawable.msg_clear));
        }
        if (ExteraConfig.getShowCopyPhotoButton()) {
            entries.add(new MenuEntry(ITEM_COPY_PHOTO, LocaleController.getString(R.string.CopyPhoto), R.drawable.msg_copy_photo));
        }
        if (!grouped) {
            entries.add(new MenuEntry(ITEM_FORWARD, LocaleController.getString(R.string.Forward), R.drawable.msg_forward));
        }
        if (ExteraConfig.getShowSaveMessageButton()) {
            entries.add(new MenuEntry(ITEM_SAVE, LocaleController.getString(R.string.Save), R.drawable.msg_saved));
        }
        if (ExteraConfig.getShowRepeatMessageButton()) {
            entries.add(new MenuEntry(ITEM_REPEAT, LocaleController.getString(R.string.Repeat), R.drawable.msg_repeat));
        }
        if (ExteraConfig.getShowHistoryButton()) {
            entries.add(new MenuEntry(ITEM_HISTORY, LocaleController.getString(R.string.MessageHistory), R.drawable.msg_recent));
        }
        entries.add(new MenuEntry(ITEM_PIN, LocaleController.getString(R.string.PinMessage), R.drawable.msg_pin));
        entries.add(new MenuEntry(ITEM_TRANSLATE, LocaleController.getString(R.string.TranslateMessage), R.drawable.msg_translate));
        entries.add(new MenuEntry(ITEM_EDIT, LocaleController.getString(R.string.Edit), R.drawable.msg_edit));
        if (ExteraConfig.getShowReportButton()) {
            entries.add(new MenuEntry(ITEM_REPORT, LocaleController.getString(R.string.ReportChat), R.drawable.msg_report));
        }
        if (!grouped) {
            entries.add(new MenuEntry(ITEM_DELETE, LocaleController.getString(R.string.Delete), R.drawable.msg_delete));
        }
        if (AiController.canUseAI() && ExteraConfig.getShowGenerateButton()) {
            entries.add(new MenuEntry(ITEM_GENERATE, LocaleController.getString(R.string.Generate), R.drawable.ai_chat));
        }
        if (ExteraConfig.getShowDetailsButton()) {
            entries.add(new MenuEntry(ITEM_DETAILS, LocaleController.getString(R.string.Details), R.drawable.msg_info));
        }
        return entries;
    }

    public void updateStyle() {
        if (released) {
            return;
        }
        finishRunningAnimationsToTarget();
        currentPopupHeight = -1f;
        popupLayout.setBackScaleY(1f);
        blurDirty = true;
        updateScrimColors();
        applyMenuStyle();
        requestLayout();
        if (isLaidOut() && getWidth() > 0 && getHeight() > 0) {
            post(this::rebuildBlurIfNeeded);
        }
        invalidate();
    }

    public void updateElevated(boolean animated) {
        if (released) {
            return;
        }
        final boolean elevated = ExteraConfig.getElevatedMessageMenu();
        final float target = elevated ? 1f : 0f;
        if (elevatedAnimator != null) {
            elevatedAnimator.cancel();
            elevatedAnimator = null;
        }
        if (!animated || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0) {
            pendingElevatedTransition = false;
            elevatedProgress = target;
            elevatedAnimStart = target;
            elevatedAnimTarget = target;
            applyReactionsMode(elevated);
            currentPopupHeight = -1f;
            popupHeightAnimating = false;
            if (popupHeightAnimator != null) {
                popupHeightAnimator.cancel();
                popupHeightAnimator = null;
            }
            popupLayout.setBackScaleY(1f);
            requestLayout();
            applyTransforms();
            scrimOverlayView.invalidate();
            return;
        }
        if ((blurDirty || (needBackdropBlur() && blurBitmap == null)) && isLaidOut()) {
            blurDirty = true;
            rebuildBlurIfNeeded();
        }
        capturePopupHeightStart();
        elevatedAnimStart = elevatedProgress;
        elevatedAnimTarget = target;
        pendingElevatedTransition = true;
        schedulePreDrawTransition();
        requestLayout();
    }

    public void updateBackdropBlur(boolean animated) {
        if (released) {
            return;
        }
        final float target = ExteraConfig.getElevatedMessageMenuBlur() ? 1f : 0f;
        if (backdropBlurAnimator != null) {
            backdropBlurAnimator.cancel();
            backdropBlurAnimator = null;
        }
        if (target > 0f && (blurDirty || blurBitmap == null) && isLaidOut()) {
            blurDirty = true;
            rebuildBlurIfNeeded();
        }
        if (!animated || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0
                || Math.abs(target - backdropBlurProgress) < 0.001f) {
            backdropBlurProgress = target;
            if (target <= 0.001f) {
                clearBackdropBlurBitmap();
            }
            scrimOverlayView.invalidate();
            return;
        }
        backdropBlurAnimator = ValueAnimator.ofFloat(backdropBlurProgress, target);
        backdropBlurAnimator.setDuration(BLUR_ANIM_DURATION_MS);
        backdropBlurAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        backdropBlurAnimator.addUpdateListener(anim -> {
            backdropBlurProgress = (float) anim.getAnimatedValue();
            scrimOverlayView.invalidate();
        });
        backdropBlurAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (backdropBlurAnimator == animation) {
                    backdropBlurAnimator = null;
                }
                if (!cancelled && !released && backdropBlurProgress <= 0.001f && !ExteraConfig.getElevatedMessageMenuBlur()) {
                    clearBackdropBlurBitmap();
                }
            }
        });
        backdropBlurAnimator.start();
    }

    public void updateGroupingMode(boolean animated) {
        if (released) {
            return;
        }
        final MessageMenuGroupingMode mode = ExteraConfig.getMessageMenuGroupingMode();
        final boolean targetGrouped = mode != MessageMenuGroupingMode.OFF;
        final float targetAbove = mode == MessageMenuGroupingMode.TOP ? 1f : 0f;
        final boolean wasGrouped = groupAnimTarget > 0.5f;
        if (targetGrouped != wasGrouped) {
            if (targetGrouped) {
                if (groupProgress <= 0.001f || !animated) {
                    if (actionRowAboveAnimator != null) {
                        actionRowAboveAnimator.cancel();
                        actionRowAboveAnimator = null;
                    }
                    actionRowAboveProgress = targetAbove;
                } else {
                    animateActionRowAbove(targetAbove, animated);
                }
            }
            updateMenuItems(ITEM_GROUP_TOGGLE, targetGrouped, animated);
        } else if (targetGrouped) {
            animateActionRowAbove(targetAbove, animated);
        }
    }

    private void animateActionRowAbove(float target, boolean animated) {
        if (actionRowAboveAnimator != null) {
            actionRowAboveAnimator.cancel();
            actionRowAboveAnimator = null;
        }
        if (!animated || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0
                || Math.abs(target - actionRowAboveProgress) < 0.001f) {
            actionRowAboveProgress = target;
            applyTransforms();
            return;
        }
        actionRowAboveAnimator = ValueAnimator.ofFloat(actionRowAboveProgress, target);
        actionRowAboveAnimator.setDuration(ACTION_ROW_POS_ANIM_DURATION_MS);
        actionRowAboveAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        actionRowAboveAnimator.addUpdateListener(anim -> {
            actionRowAboveProgress = (float) anim.getAnimatedValue();
            applyTransforms();
        });
        actionRowAboveAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (actionRowAboveAnimator == animation) {
                    actionRowAboveAnimator = null;
                }
            }
        });
        actionRowAboveAnimator.start();
    }

    public void updateMenuItems(int focusedItemId, boolean itemAdded, boolean animated) {
        if (released) {
            return;
        }
        rebuildMenuItems(focusedItemId, itemAdded, animated);
        requestLayout();
    }

    private void rebuildMenuItems(int focusedItemId, boolean itemAdded, boolean animated) {
        final MessageMenuGroupingMode groupingMode = ExteraConfig.getMessageMenuGroupingMode();
        final boolean grouped = groupingMode != MessageMenuGroupingMode.OFF;
        final List<MenuEntry> entries = buildMenuEntries(grouped);
        final boolean canAnimate = animated && isAttachedToWindow() && getWidth() > 0 && getHeight() > 0 && popupLinearLayout != null;

        if (!canAnimate) {
            cancelMenuTransitionOnly();
            pendingMenuTransition = false;
            pendingOldRows.clear();
            pendingReaddedRows.clear();
            activeRowAnimations.clear();
            exitingRows.clear();
            applyMenuEntriesImmediate(entries);
            actionRowAboveProgress = groupingMode == MessageMenuGroupingMode.TOP ? 1f : 0f;
            groupProgress = grouped ? 1f : 0f;
            groupAnimStart = groupProgress;
            groupAnimTarget = groupProgress;
            actionRowWrapper.setVisibility(grouped ? VISIBLE : GONE);
            if (!popupHeightAnimating && !pendingElevatedTransition) {
                currentPopupHeight = -1f;
                popupLayout.setBackScaleY(1f);
            }
            applyTransforms();
            return;
        }

        cancelMenuTransitionOnly();
        capturePopupHeightStart();
        pendingOldRows.clear();
        pendingReaddedRows.clear();
        activeRowAnimations.clear();

        pendingOldScrollY = popupScrollView != null ? popupScrollView.getScrollY() : 0;
        pendingFocusedItemId = focusedItemId;
        pendingItemAdded = itemAdded;
        pendingRemovedIndex = -1;
        pendingRemovedVisualY = Float.NaN;
        pendingRemovedRowHeight = 0;

        final SparseArray<MenuEntry> entryMap = new SparseArray<>(entries.size());
        for (int i = 0, count = entries.size(); i < count; i++) {
            final MenuEntry entry = entries.get(i);
            entryMap.put(entry.id, entry);
        }

        for (int i = exitingRows.size() - 1; i >= 0; i--) {
            final ExitingRow exiting = exitingRows.get(i);
            if (entryMap.get(exiting.id) != null) {
                pendingReaddedRows.put(exiting.id, new RowSnapshot(
                        exiting.visualY + exiting.currentTranslationY,
                        exiting.currentAlpha,
                        exiting.currentScale
                ));
                exitingRows.remove(i);
            } else {
                exitingRows.set(i, new ExitingRow(
                        exiting.id,
                        exiting.view,
                        exiting.visualY + exiting.currentTranslationY,
                        exiting.currentAlpha,
                        exiting.currentScale
                ));
            }
        }

        for (int i = popupLinearLayout.getChildCount() - 1; i >= 0; i--) {
            final View child = popupLinearLayout.getChildAt(i);
            final int id = child.getTag() instanceof Integer ? (Integer) child.getTag() : ITEM_NONE;
            final float visualY = child.getTop() - pendingOldScrollY + child.getTranslationY();
            final float alpha = child.getAlpha();
            final float scale = child.getScaleX();
            if (entryMap.get(id) != null) {
                pendingOldRows.put(id, new RowSnapshot(visualY, alpha, scale));
            } else {
                if (!itemAdded && id == focusedItemId) {
                    pendingRemovedIndex = i;
                    pendingRemovedVisualY = visualY;
                    pendingRemovedRowHeight = child.getHeight();
                }
                popupLinearLayout.removeViewAt(i);
                child.animate().cancel();
                child.setPressed(false);
                child.jumpDrawablesToCurrentState();
                child.setAlpha(1f);
                child.setTranslationY(0f);
                child.setScaleX(1f);
                child.setScaleY(1f);
                exitingRows.add(new ExitingRow(id, child, visualY, alpha, scale));
            }
        }

        final Context context = getContext();
        for (int i = 0, count = entries.size(); i < count; i++) {
            final MenuEntry entry = entries.get(i);
            final View existing = i < popupLinearLayout.getChildCount() ? popupLinearLayout.getChildAt(i) : null;
            if (existing != null && Integer.valueOf(entry.id).equals(existing.getTag())) {
                continue;
            }
            final ActionBarMenuSubItem subItem = createMenuSubItem(context, entry, i == 0, i == count - 1);
            popupLinearLayout.addView(subItem, i);
        }
        popupLayout.updateRadialSelectors();

        groupAnimStart = groupProgress;
        groupAnimTarget = grouped ? 1f : 0f;
        if (grouped || groupProgress > 0.001f) {
            actionRowWrapper.setVisibility(VISIBLE);
        }
        pendingMenuTransition = true;
        schedulePreDrawTransition();
    }

    private void applyMenuEntriesImmediate(List<MenuEntry> entries) {
        popupLayout.removeInnerViews();
        final Context context = getContext();
        for (int i = 0, count = entries.size(); i < count; i++) {
            final MenuEntry entry = entries.get(i);
            final ActionBarMenuSubItem subItem = createMenuSubItem(context, entry, i == 0, i == count - 1);
            popupLayout.addView(subItem);
        }
        popupLayout.updateRadialSelectors();
    }

    private ActionBarMenuSubItem createMenuSubItem(Context context, MenuEntry entry, boolean top, boolean bottom) {
        final ActionBarMenuSubItem subItem = new ActionBarMenuSubItem(context, top, bottom, resourcesProvider);
        subItem.setMinimumWidth(dp(MIN_MENU_INNER_WIDTH_DP));
        subItem.setTextAndIcon(entry.title, entry.iconRes);
        if (entry.id == ITEM_DETAILS) {
            subItem.setRightIcon(R.drawable.msg_arrowright);
        }
        subItem.setTag(entry.id);
        subItem.setOnClickListener(v -> {});
        return subItem;
    }

    private void capturePopupHeightStart() {
        final float curH = getCurrentVisualPopupHeight();
        if (popupHeightAnimator != null) {
            popupHeightAnimator.cancel();
            popupHeightAnimator = null;
        }
        if (curH > 0f) {
            currentPopupHeight = curH;
            animStartPopupHeight = curH;
        }
    }

    private float getCurrentVisualPopupHeight() {
        if (currentPopupHeight > 0f) {
            return currentPopupHeight;
        }
        final int measuredH = popupLayout.getMeasuredHeight();
        if (measuredH > 0) {
            return measuredH * popupLayout.getBackScaleY();
        }
        return -1f;
    }

    private void schedulePreDrawTransition() {
        if (pendingPreDrawListener != null) {
            return;
        }
        final ViewTreeObserver vto = getViewTreeObserver();
        if (!vto.isAlive()) {
            return;
        }
        pendingPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                cancelPendingPreDraw();
                if (!released) {
                    runPendingTransitions();
                }
                return true;
            }
        };
        vto.addOnPreDrawListener(pendingPreDrawListener);
    }

    private void cancelPendingPreDraw() {
        if (pendingPreDrawListener != null) {
            final ViewTreeObserver vto = getViewTreeObserver();
            if (vto.isAlive()) {
                vto.removeOnPreDrawListener(pendingPreDrawListener);
            }
            pendingPreDrawListener = null;
        }
    }

    private void runPendingTransitions() {
        final boolean runElevated = pendingElevatedTransition;
        final boolean runMenu = pendingMenuTransition;
        pendingElevatedTransition = false;
        pendingMenuTransition = false;

        if (!runElevated && !runMenu) {
            return;
        }

        final float startPopupH = animStartPopupHeight > 0f ? animStartPopupHeight : naturalPopupHeight;
        final float targetPopupH = naturalPopupHeight;
        final long heightDuration = runElevated ? ELEVATED_ANIM_DURATION_MS : MENU_ANIM_DURATION_MS;
        startPopupHeightAnimation(startPopupH, targetPopupH, heightDuration);

        if (runElevated) {
            startElevatedAnimation();
        }
        if (runMenu) {
            startMenuTransitionAnimation();
        }
    }

    private void startElevatedAnimation() {
        if (elevatedAnimator != null) {
            elevatedAnimator.cancel();
            elevatedAnimator = null;
        }
        final float from = elevatedAnimStart;
        final float to = elevatedAnimTarget;
        elevatedProgress = from;
        applyTransforms();
        scrimOverlayView.invalidate();
        if (Math.abs(to - from) < 0.001f) {
            elevatedProgress = to;
            applyReactionsMode(to >= 0.5f);
            applyTransforms();
            scrimOverlayView.invalidate();
            return;
        }
        elevatedAnimator = ValueAnimator.ofFloat(from, to);
        elevatedAnimator.setDuration(ELEVATED_ANIM_DURATION_MS);
        elevatedAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        elevatedAnimator.addUpdateListener(anim -> {
            elevatedProgress = (float) anim.getAnimatedValue();
            applyTransforms();
            scrimOverlayView.invalidate();
        });
        elevatedAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (elevatedAnimator == animation) {
                    elevatedAnimator = null;
                }
            }
        });
        elevatedAnimator.start();
    }

    private void startMenuTransitionAnimation() {
        if (popupLinearLayout == null) {
            return;
        }
        final int appliedScrollY = applyMenuTargetScroll();
        activeRowAnimations.clear();

        for (int i = 0, count = popupLinearLayout.getChildCount(); i < count; i++) {
            final View child = popupLinearLayout.getChildAt(i);
            final int id = child.getTag() instanceof Integer ? (Integer) child.getTag() : ITEM_NONE;
            final float newVisualY = child.getTop() - appliedScrollY;
            final RowSnapshot oldSnap = pendingOldRows.get(id);
            if (oldSnap != null) {
                final float dy = oldSnap.visualY - newVisualY;
                if (Math.abs(dy) > 0.5f || Math.abs(oldSnap.alpha - 1f) > 0.01f || Math.abs(oldSnap.scale - 1f) > 0.005f) {
                    activeRowAnimations.add(new RowAnimation(child, dy, oldSnap.alpha, oldSnap.scale));
                } else {
                    child.setTranslationY(0f);
                    child.setAlpha(1f);
                    child.setScaleX(1f);
                    child.setScaleY(1f);
                }
            } else {
                final RowSnapshot readded = pendingReaddedRows.get(id);
                if (readded != null) {
                    activeRowAnimations.add(new RowAnimation(child, readded.visualY - newVisualY, readded.alpha, readded.scale));
                } else {
                    activeRowAnimations.add(new RowAnimation(child, -dp(10), 0f, 0.92f));
                }
            }
        }
        pendingOldRows.clear();
        pendingReaddedRows.clear();

        final boolean animateGroup = Math.abs(groupAnimTarget - groupAnimStart) > 0.001f;
        if (activeRowAnimations.isEmpty() && exitingRows.isEmpty() && !animateGroup) {
            groupProgress = groupAnimTarget;
            actionRowWrapper.setVisibility(groupAnimTarget > 0.5f ? VISIBLE : GONE);
            applyTransforms();
            return;
        }

        applyMenuTransitionProgress(0f);

        menuTransitionAnimator = ValueAnimator.ofFloat(0f, 1f);
        menuTransitionAnimator.setDuration(MENU_ANIM_DURATION_MS);
        menuTransitionAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        menuTransitionAnimator.addUpdateListener(anim -> applyMenuTransitionProgress((float) anim.getAnimatedValue()));
        menuTransitionAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (menuTransitionAnimator == animation) {
                    menuTransitionAnimator = null;
                }
                if (cancelled || released) {
                    return;
                }
                applyMenuTransitionProgress(1f);
                activeRowAnimations.clear();
                exitingRows.clear();
                if (groupAnimTarget <= 0.001f) {
                    actionRowWrapper.setVisibility(GONE);
                }
                popupLayout.invalidate();
            }
        });
        menuTransitionAnimator.start();
    }

    private int applyMenuTargetScroll() {
        if (popupScrollView == null || popupLinearLayout == null) {
            return 0;
        }
        final int contentH = popupLinearLayout.getHeight();
        final int scrollViewH = popupScrollView.getHeight();
        final int maxScroll = Math.max(0, contentH - scrollViewH);
        final int naturalViewportH = Math.max(1, Math.min(scrollViewH, naturalPopupHeight - menuBgPaddings.top - menuBgPaddings.bottom));

        int targetScrollY;
        if (pendingFocusedItemId == ITEM_GROUP_TOGGLE) {
            targetScrollY = 0;
        } else if (pendingItemAdded && pendingFocusedItemId > 0) {
            View addedView = null;
            for (int i = 0, count = popupLinearLayout.getChildCount(); i < count; i++) {
                final View child = popupLinearLayout.getChildAt(i);
                if (Integer.valueOf(pendingFocusedItemId).equals(child.getTag())) {
                    addedView = child;
                    break;
                }
            }
            if (addedView != null) {
                final int margin = dp(12);
                final int top = addedView.getTop();
                final int bottom = addedView.getBottom();
                if (top >= pendingOldScrollY + margin && bottom <= pendingOldScrollY + naturalViewportH - margin) {
                    targetScrollY = pendingOldScrollY;
                } else {
                    targetScrollY = top - (naturalViewportH - addedView.getHeight()) / 2;
                }
            } else {
                targetScrollY = pendingOldScrollY;
            }
        } else if (!pendingItemAdded && pendingRemovedIndex >= 0 && popupLinearLayout.getChildCount() > 0) {
            final boolean wasVisible = !Float.isNaN(pendingRemovedVisualY)
                    && pendingRemovedVisualY >= -dp(4)
                    && pendingRemovedVisualY + pendingRemovedRowHeight <= naturalViewportH + dp(4);
            if (wasVisible) {
                targetScrollY = pendingOldScrollY;
            } else {
                final int clampedIndex = Math.min(pendingRemovedIndex, popupLinearLayout.getChildCount() - 1);
                final View neighbor = popupLinearLayout.getChildAt(clampedIndex);
                targetScrollY = neighbor != null
                        ? neighbor.getTop() - (naturalViewportH - neighbor.getHeight()) / 2
                        : pendingOldScrollY;
            }
        } else {
            targetScrollY = pendingOldScrollY;
        }

        targetScrollY = Utilities.clamp(targetScrollY, maxScroll, 0);
        popupScrollView.scrollTo(0, targetScrollY);
        return popupScrollView.getScrollY();
    }

    private void applyMenuTransitionProgress(float p) {
        groupProgress = lerp(groupAnimStart, groupAnimTarget, p);
        for (int i = 0, count = activeRowAnimations.size(); i < count; i++) {
            final RowAnimation row = activeRowAnimations.get(i);
            row.view.setTranslationY(lerp(row.fromTranslationY, 0f, p));
            row.view.setAlpha(lerp(row.fromAlpha, 1f, p));
            final float s = lerp(row.fromScale, 1f, p);
            row.view.setScaleX(s);
            row.view.setScaleY(s);
        }
        final float exitP = Utilities.clamp01(p * 1.4f);
        for (int i = 0, count = exitingRows.size(); i < count; i++) {
            final ExitingRow row = exitingRows.get(i);
            row.currentAlpha = lerp(row.fromAlpha, 0f, exitP);
            row.currentScale = lerp(row.fromScale, 0.92f, exitP);
            row.currentTranslationY = lerp(0f, -dp(4), exitP);
        }
        applyTransforms();
    }

    private void startPopupHeightAnimation(float fromH, float toH, long durationMs) {
        if (popupHeightAnimator != null) {
            popupHeightAnimator.cancel();
            popupHeightAnimator = null;
        }
        if (toH <= 0f || Math.abs(toH - fromH) < 0.5f) {
            popupHeightAnimating = false;
            currentPopupHeight = toH;
            popupLayout.setBackScaleY(1f);
            applyTransforms();
            if (toH > 0f && popupLayout.getMeasuredHeight() != naturalPopupHeight) {
                requestLayout();
            }
            return;
        }
        popupHeightAnimating = true;
        animStartPopupHeight = fromH;
        animTargetPopupHeight = toH;
        currentPopupHeight = fromH;
        applyTransforms();

        popupHeightAnimator = ValueAnimator.ofFloat(0f, 1f);
        popupHeightAnimator.setDuration(durationMs);
        popupHeightAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        popupHeightAnimator.addUpdateListener(anim -> {
            final float p = (float) anim.getAnimatedValue();
            currentPopupHeight = lerp(animStartPopupHeight, animTargetPopupHeight, p);
            applyTransforms();
        });
        popupHeightAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (popupHeightAnimator == animation) {
                    popupHeightAnimator = null;
                }
                if (cancelled || released) {
                    return;
                }
                popupHeightAnimating = false;
                currentPopupHeight = naturalPopupHeight;
                popupLayout.setBackScaleY(1f);
                applyTransforms();
                if (popupLayout.getMeasuredHeight() != naturalPopupHeight) {
                    requestLayout();
                }
            }
        });
        popupHeightAnimator.start();
    }

    private void cancelMenuTransitionOnly() {
        if (menuTransitionAnimator != null) {
            menuTransitionAnimator.cancel();
            menuTransitionAnimator = null;
        }
    }

    private void finishRunningAnimationsToTarget() {
        cancelPendingPreDraw();
        if (elevatedAnimator != null) {
            elevatedAnimator.cancel();
            elevatedAnimator = null;
        }
        if (backdropBlurAnimator != null) {
            backdropBlurAnimator.cancel();
            backdropBlurAnimator = null;
        }
        if (actionRowAboveAnimator != null) {
            actionRowAboveAnimator.cancel();
            actionRowAboveAnimator = null;
        }
        if (menuTransitionAnimator != null) {
            menuTransitionAnimator.cancel();
            menuTransitionAnimator = null;
        }
        if (popupHeightAnimator != null) {
            popupHeightAnimator.cancel();
            popupHeightAnimator = null;
        }
        pendingElevatedTransition = false;
        pendingMenuTransition = false;
        popupHeightAnimating = false;
        pendingOldRows.clear();
        pendingReaddedRows.clear();
        for (int i = 0, count = activeRowAnimations.size(); i < count; i++) {
            final View v = activeRowAnimations.get(i).view;
            v.setTranslationY(0f);
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
        }
        activeRowAnimations.clear();
        exitingRows.clear();

        final boolean elevated = ExteraConfig.getElevatedMessageMenu();
        elevatedProgress = elevated ? 1f : 0f;
        elevatedAnimStart = elevatedProgress;
        elevatedAnimTarget = elevatedProgress;
        final MessageMenuGroupingMode groupingMode = ExteraConfig.getMessageMenuGroupingMode();
        final boolean grouped = groupingMode != MessageMenuGroupingMode.OFF;
        backdropBlurProgress = ExteraConfig.getElevatedMessageMenuBlur() ? 1f : 0f;
        actionRowAboveProgress = groupingMode == MessageMenuGroupingMode.TOP ? 1f : 0f;
        applyReactionsMode(elevated);

        groupProgress = grouped ? 1f : 0f;
        groupAnimStart = groupProgress;
        groupAnimTarget = groupProgress;
        actionRowWrapper.setVisibility(grouped ? VISIBLE : GONE);
        popupLayout.setBackScaleY(1f);
        if (naturalPopupHeight > 0) {
            currentPopupHeight = naturalPopupHeight;
        }
        applyTransforms();
        scrimOverlayView.invalidate();
    }

    private void applyReactionsMode(boolean elevated) {
        if (reactionsView.elevatedMenu != elevated) {
            reactionsView.elevatedMenu = elevated;
            reactionsView.setMirrorX(elevated);
            reactionsView.invalidate();
        }
    }

    private void applyMenuStyle() {
        viewPositionWatcher.clear();
        trackedGlassDrawables.clear();
        linkedViews.clear();
        linkedDrawables.clear();

        final boolean glass = GlassMenuHelper.isEnabled(currentAccount, resourcesProvider);
        GlassMenuHelper.applyToReusedMenu(glassFactory, resourcesProvider, popupLayout, glass);
        for (int i = 0, count = popupLayout.getItemsCount(); i < count; i++) {
            final View child = popupLayout.getItemAt(i);
            if (child != null) {
                child.jumpDrawablesToCurrentState();
            }
        }
        MessageMenuStyleHelper.applyActionRowPanel(actionRowWrapper, glassFactory, resourcesProvider, currentAccount, actionRow);
        if (glass) {
            GlassMenuHelper.applyToReactions(glassFactory, resourcesProvider, reactionsView);
        } else {
            reactionsView.setGlassBackground(null, null, null);
        }
        syncGlassDrawableOffsets();
        glassFactory.invalidateAllLinkedViews();
        popupLayout.invalidate();
        actionRowWrapper.invalidate();
        reactionsView.invalidate();
    }

    private void readSurfacePaddings() {
        menuBgPaddings.setEmpty();
        final Drawable popupBg = popupLayout.getBackgroundDrawable();
        if (popupBg == null || !popupBg.getPadding(menuBgPaddings)) {
            final int fallback = dp(MessageMenuStyleHelper.SURFACE_PADDING_DP);
            menuBgPaddings.set(fallback, fallback, fallback, fallback);
        }

        actionRowBgPaddings.setEmpty();
        final Drawable actionBg = actionRowWrapper.getBackground();
        if (actionBg == null || !actionBg.getPadding(actionRowBgPaddings)) {
            final int fallback = dp(MessageMenuStyleHelper.SURFACE_PADDING_DP);
            actionRowBgPaddings.set(fallback, fallback, fallback, fallback);
        }
    }

    private void syncGlassDrawableOffsets() {
        for (int i = trackedGlassDrawables.size() - 1; i >= 0; i--) {
            final TrackedGlass entry = trackedGlassDrawables.get(i);
            final View view = entry.viewRef.get();
            final BlurredBackgroundDrawable drawable = entry.drawableRef.get();
            if (view == null || drawable == null) {
                trackedGlassDrawables.remove(i);
                continue;
            }
            if (ViewPositionWatcher.computeRectInParent(view, this, tmpRectF)) {
                drawable.setSourceOffset(tmpRectF.left, tmpRectF.top);
            }
        }
    }

    private void applyTransforms() {
        final float t = elevatedProgress;
        selectedCell.setTranslationY(lerp((float) selectedClassicY, (float) selectedElevatedY, t));
        final float scale = lerp(1f, LIFT_SCALE, t);
        selectedCell.setScaleX(scale);
        selectedCell.setScaleY(scale);
        reactionsView.setTranslationY(lerp((float) reactionsClassicY, (float) reactionsElevatedY, t));
        applyReactionsMode(t >= 0.25f);

        final int measuredH = popupLayout.getMeasuredHeight();
        final float visPopupH = currentPopupHeight > 0f ? currentPopupHeight : measuredH;
        if (measuredH > 0) {
            popupLayout.setBackScaleY(Utilities.clamp(visPopupH / measuredH, 1f, 0.01f));
        }

        final float gp = Utilities.clamp01(groupProgress);
        final float topF = Utilities.clamp01(actionRowAboveProgress);
        final float curStackVisualTop = lerp((float) menuVisualTopClassic, (float) menuVisualTopElevated, t);
        final float visPopupVisualH = Math.max(0f, visPopupH - menuBgPaddings.top - menuBgPaddings.bottom);
        final int rowMeasuredH = actionRowWrapper.getMeasuredHeight();
        final float rowVisualH = Math.max(0f, rowMeasuredH - actionRowBgPaddings.top - actionRowBgPaddings.bottom);
        final float rowSlotH = rowVisualH > 0f ? rowVisualH + dp(MENU_CARD_GAP_DP) : 0f;

        final float popupVisualTop = curStackVisualTop + rowSlotH * gp * topF;
        final float rowVisualTopBelow = curStackVisualTop + visPopupVisualH + dp(MENU_CARD_GAP_DP) - dp(16) * (1f - gp);
        final float rowVisualTopAbove = curStackVisualTop - dp(8) * (1f - gp);
        final float rowVisualTop = lerp(rowVisualTopBelow, rowVisualTopAbove, topF);

        popupLayout.setTranslationY(popupVisualTop - menuBgPaddings.top);

        final float rowScale = lerp(0.86f, 1f, gp);
        actionRowWrapper.setPivotX(actionRowWrapper.getMeasuredWidth() * 0.5f);
        actionRowWrapper.setPivotY(lerp((float) actionRowBgPaddings.top, rowMeasuredH * 0.5f, topF));
        actionRowWrapper.setScaleX(rowScale);
        actionRowWrapper.setScaleY(rowScale);
        actionRowWrapper.setAlpha(gp);
        actionRowWrapper.setTranslationY(rowVisualTop - actionRowBgPaddings.top);

        syncGlassDrawableOffsets();
        glassFactory.invalidateAllLinkedViews();
        popupLayout.invalidate();
        actionRowWrapper.invalidate();
        reactionsView.invalidate();
    }

    private void updateScrimColors() {
        final boolean dark = isDark();
        scrimVeilPaint.setColor(MessageMenuBackdrop.resolveScrimVeilColor(resourcesProvider, dark));
        veilMaxAlpha = MessageMenuBackdrop.getVeilMaxAlpha(dark);
        fallbackMaxAlpha = MessageMenuBackdrop.getFallbackMaxAlpha(dark);
        classicDimMaxAlpha = dark ? CLASSIC_DIM_ALPHA_DARK : CLASSIC_DIM_ALPHA_LIGHT;
        cardStrokePaint.setColor(ColorUtils.setAlphaComponent(
                Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider),
                dark ? 22 : 16
        ));
        for (BlurredBackgroundDrawable drawable : linkedDrawables) {
            drawable.updateColors();
        }
    }

    private int resolveSurfaceBackgroundColor() {
        final int pageBg = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        final int cardBg = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final Drawable cached = Theme.getCachedWallpaperNonBlocking();
        if (cached instanceof ColorDrawable colorDrawable) {
            final int wallColor = colorDrawable.getColor();
            if (Math.abs(ColorUtils.calculateLuminance(wallColor) - ColorUtils.calculateLuminance(pageBg)) > 0.015) {
                return wallColor;
            }
        }
        return cardBg;
    }

    @Nullable
    private Drawable resolveWallpaperDrawable() {
        final Drawable cached = Theme.getCachedWallpaperNonBlocking();
        if (cached == null || cached instanceof ColorDrawable) {
            return null;
        }
        return cached;
    }

    private boolean isDark() {
        return resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
    }

    private boolean needBackdropBlur() {
        return ExteraConfig.getElevatedMessageMenuBlur() || backdropBlurProgress > 0.001f;
    }

    private boolean needGlassOptions() {
        return MessageMenuBackdrop.needsGlassSource(currentAccount, resourcesProvider);
    }

    private void rebuildBlurIfNeeded() {
        if (released || !isAttachedToWindow()) {
            return;
        }
        final int w = getWidth();
        final int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        final boolean wantBackdrop = needBackdropBlur();
        final boolean wantOptions = needGlassOptions();
        final boolean hasRequired = (!wantBackdrop || blurBitmap != null) && (!wantOptions || optionsBitmap != null);
        if (!blurDirty && blurWidth == w && blurHeight == h && hasRequired) {
            return;
        }
        blurDirty = false;
        blurWidth = w;
        blurHeight = h;

        if (!wantBackdrop && !wantOptions) {
            clearBlurBitmaps();
            scrimOverlayView.invalidate();
            return;
        }

        final int bw = Math.max(1, w / BLUR_DOWNSCALE);
        final int bh = Math.max(1, h / BLUR_DOWNSCALE);
        Bitmap raw = null;
        try {
            raw = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(raw);
            canvas.drawColor(resolveSurfaceBackgroundColor());
            canvas.scale((float) bw / w, (float) bh / h);
            backdropScene.draw(canvas);
            Utilities.stackBlurBitmap(raw, Math.max(12, Math.max(bw, bh) / 8));

            final boolean dark = isDark();
            Bitmap nextBlur = null;
            if (wantBackdrop) {
                final ColorMatrix colorMatrixBg = new ColorMatrix();
                AndroidUtilities.adjustSaturationColorMatrix(colorMatrixBg, dark ? 0.04f : 0.25f);
                AndroidUtilities.adjustBrightnessColorMatrix(colorMatrixBg, dark ? -0.04f : -0.07f);
                nextBlur = AndroidUtilities.applyColorMatrix(raw, colorMatrixBg);
                nextBlur.setHasAlpha(false);
            }

            Bitmap nextOptions = null;
            if (wantOptions) {
                final ColorMatrix colorMatrixOptions = new ColorMatrix();
                colorMatrixOptions.setSaturation(dark ? 2f : 3f);
                if (!dark) {
                    AndroidUtilities.adjustBrightnessColorMatrix(colorMatrixOptions, -0.07f);
                }
                nextOptions = AndroidUtilities.applyColorMatrix(raw, colorMatrixOptions);
                nextOptions.setHasAlpha(false);
            }

            raw.recycle();
            raw = null;

            replaceBlurBitmaps(nextBlur, nextOptions, w, h);
            scrimOverlayView.invalidate();
        } catch (Throwable ignored) {
            if (raw != null && !raw.isRecycled()) {
                raw.recycle();
            }
            clearBlurBitmaps();
        }
    }

    private void replaceBlurBitmaps(@Nullable Bitmap nextBlur, @Nullable Bitmap nextOptions, int w, int h) {
        final Bitmap oldBlur = blurBitmap;
        final Bitmap oldOptions = optionsBitmap;

        blurBitmap = nextBlur;
        optionsBitmap = nextOptions;

        if (nextBlur != null && !nextBlur.isRecycled()) {
            blurBitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            blurBitmapShader = new BitmapShader(nextBlur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            blurBitmapPaint.setShader(blurBitmapShader);
        } else {
            blurBitmapPaint = null;
            blurBitmapShader = null;
        }

        if (nextOptions != null && !nextOptions.isRecycled()) {
            glassSourceBitmap.setBitmap(nextOptions);
            glassMatrix.reset();
            glassMatrix.setScale((float) w / Math.max(1, nextOptions.getWidth()), (float) h / Math.max(1, nextOptions.getHeight()));
            glassSourceBitmap.setMatrix(glassMatrix);
        } else {
            glassSourceBitmap.setBitmap(null);
        }

        syncGlassDrawableOffsets();
        glassFactory.invalidateAllLinkedViews();

        if (oldBlur != null && !oldBlur.isRecycled()) {
            oldBlur.recycle();
        }
        if (oldOptions != null && !oldOptions.isRecycled()) {
            oldOptions.recycle();
        }
    }

    private void clearBackdropBlurBitmap() {
        final Bitmap oldBlur = blurBitmap;
        blurBitmap = null;
        blurBitmapPaint = null;
        blurBitmapShader = null;
        if (oldBlur != null && !oldBlur.isRecycled()) {
            oldBlur.recycle();
        }
    }

    private void clearBlurBitmaps() {
        clearBackdropBlurBitmap();
        final Bitmap oldOptions = optionsBitmap;
        optionsBitmap = null;
        glassSourceBitmap.setBitmap(null);
        glassFactory.invalidateAllLinkedViews();
        if (oldOptions != null && !oldOptions.isRecycled()) {
            oldOptions.recycle();
        }
    }

    private void drawBackdropOverlay(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        final float t = Utilities.clamp01(elevatedProgress);
        if (t < 1f) {
            classicDimPaint.setAlpha(Math.round(classicDimMaxAlpha * (1f - t)));
            canvas.drawRect(0, 0, width, height, classicDimPaint);
        }
        if (t > 0f) {
            final boolean hasBlur = blurBitmapPaint != null && blurBitmap != null && !blurBitmap.isRecycled();
            final float bp = hasBlur ? Utilities.clamp01(backdropBlurProgress) : 0f;
            if (bp > 0.001f) {
                blurMatrix.reset();
                blurMatrix.postScale(
                        (float) width / Math.max(1, blurBitmap.getWidth()),
                        (float) height / Math.max(1, blurBitmap.getHeight())
                );
                blurBitmapShader.setLocalMatrix(blurMatrix);
                blurBitmapPaint.setAlpha(Math.round(0xFF * t * bp));
                canvas.drawRect(0, 0, width, height, blurBitmapPaint);
            }
            final float veilAlpha = lerp((float) fallbackMaxAlpha, (float) veilMaxAlpha, bp) * t;
            scrimVeilPaint.setAlpha(Math.round(veilAlpha));
            canvas.drawRect(0, 0, width, height, scrimVeilPaint);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        final int exactW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        final int unspecH = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

        readSurfacePaddings();
        selectedCell.measure(exactW, unspecH);
        backgroundCells[0].measure(exactW, unspecH);

        final int topInset = dp(TOP_INSET_DP);
        final int bottomInset = dp(BOTTOM_INSET_DP);
        final int msgGap = dp(MSG_GAP_DP);
        final int bg0H = backgroundCells[0].getMeasuredHeight();
        final int selectedH = selectedCell.getMeasuredHeight();

        selectedClassicY = topInset + bg0H + msgGap;
        final int nextGapBottom = selectedClassicY + selectedH;
        if (backdropSelectedGapBottom != nextGapBottom) {
            backdropSelectedGapBottom = nextGapBottom;
            backdropScene.forceLayout();
        }

        final int padV = dp(REACTIONS_PAD_V_DP);
        final int pillH = dp(REACTIONS_PILL_HEIGHT_DP);
        reactionsElevatedY = topInset - padV;
        selectedElevatedY = topInset + pillH + dp(MENU_CARD_GAP_DP);
        menuVisualTopElevated = selectedElevatedY + selectedH + dp(MENU_CARD_GAP_DP);

        final int reactionsClassicPillTop = selectedClassicY + selectedH + dp(6);
        reactionsClassicY = reactionsClassicPillTop - padV;
        menuVisualTopClassic = reactionsClassicPillTop + pillH + dp(10);

        final int height = Math.max(dp(PREVIEW_HEIGHT_DP), menuVisualTopClassic + dp(188) + bottomInset);
        final int exactH = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        backdropScene.measure(exactW, exactH);
        scrimOverlayView.measure(exactW, exactH);

        final boolean elevated = ExteraConfig.getElevatedMessageMenu();
        final boolean targetGrouped = ExteraConfig.getMessageMenuGroupingMode() != MessageMenuGroupingMode.OFF;
        final int activeMenuVisualTop = elevated ? menuVisualTopElevated : menuVisualTopClassic;
        final int availMenuVisualH = Math.max(dp(120), height - bottomInset - activeMenuVisualTop);

        final boolean measureActionRow = targetGrouped || actionRowWrapper.getVisibility() == VISIBLE;
        final int maxPopupW = Math.min(dp(MAX_MENU_WIDTH_DP), Math.max(dp(224), width - dp(20)));
        final int minInnerW = Math.min(dp(MIN_MENU_INNER_WIDTH_DP), Math.max(dp(196), maxPopupW - menuBgPaddings.left - menuBgPaddings.right));
        for (int i = 0, count = popupLayout.getItemsCount(); i < count; i++) {
            final View item = popupLayout.getItemAt(i);
            if (item instanceof ActionBarMenuSubItem) {
                item.setMinimumWidth(minInnerW);
            }
        }

        int actionRowReservedVisual = 0;
        if (measureActionRow) {
            actionRowWrapper.measure(
                    MeasureSpec.makeMeasureSpec(maxPopupW, MeasureSpec.AT_MOST),
                    unspecH
            );
            if (targetGrouped) {
                final int rowVisualH = Math.max(0, actionRowWrapper.getMeasuredHeight() - actionRowBgPaddings.top - actionRowBgPaddings.bottom);
                actionRowReservedVisual = rowVisualH + dp(MENU_CARD_GAP_DP);
            }
        }
        final int maxPopupVisualH = Math.max(dp(96), availMenuVisualH - actionRowReservedVisual);
        final int maxPopupTotalH = maxPopupVisualH + menuBgPaddings.top + menuBgPaddings.bottom;

        popupLayout.measure(
                MeasureSpec.makeMeasureSpec(maxPopupW, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(maxPopupTotalH, MeasureSpec.AT_MOST)
        );
        naturalPopupHeight = popupLayout.getMeasuredHeight();

        final boolean holdHeightForAnim = popupHeightAnimating || pendingMenuTransition || pendingElevatedTransition;
        if (holdHeightForAnim) {
            final float refH = currentPopupHeight > 0f ? currentPopupHeight : animStartPopupHeight;
            final int layoutPopupH = Math.max(naturalPopupHeight, Math.round(refH));
            if (layoutPopupH > naturalPopupHeight) {
                popupLayout.measure(
                        MeasureSpec.makeMeasureSpec(popupLayout.getMeasuredWidth(), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(layoutPopupH, MeasureSpec.EXACTLY)
                );
            }
        }
        if (measureActionRow) {
            final int menuVisualW = Math.max(1, popupLayout.getMeasuredWidth() - menuBgPaddings.left - menuBgPaddings.right);
            final int rowTotalW = menuVisualW + actionRowBgPaddings.left + actionRowBgPaddings.right;
            actionRowWrapper.measure(
                    MeasureSpec.makeMeasureSpec(rowTotalW, MeasureSpec.EXACTLY),
                    unspecH
            );
        }

        final int padH = dp(REACTIONS_PAD_H_DP);
        final int maxReactionsW = Math.min(width - dp(8) + padH * 2, dp(MAX_REACTIONS_WIDTH_DP));
        final int totalReactionsW = reactionsView.getTotalWidth();
        final boolean showCustom = reactionsView.showCustomEmojiReaction();
        final int desiredReactionsW = totalReactionsW > 0 ? Math.min(dp(MAX_REACTIONS_WIDTH_DP), totalReactionsW) : maxReactionsW;
        final int reactionsW;
        if (showCustom && desiredReactionsW > maxReactionsW && maxReactionsW > 0) {
            reactionsW = desiredReactionsW;
            reactionsScale = (float) maxReactionsW / desiredReactionsW;
        } else {
            reactionsW = Math.min(maxReactionsW, desiredReactionsW);
            reactionsScale = 1f;
        }
        final int reactionsH = reactionsView.getLayoutParams() != null
                ? reactionsView.getLayoutParams().height
                : dp(REACTIONS_PILL_HEIGHT_DP + REACTIONS_PAD_V_DP + REACTIONS_CLASSIC_PAD_BOTTOM_DP);
        reactionsView.measure(
                MeasureSpec.makeMeasureSpec(Math.max(1, reactionsW), showCustom ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(Math.max(1, reactionsH), MeasureSpec.EXACTLY)
        );

        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int w = right - left;
        final int h = bottom - top;

        backdropScene.layout(0, 0, w, h);
        scrimOverlayView.layout(0, 0, w, h);

        final int selectedH = selectedCell.getMeasuredHeight();
        selectedCell.layout(0, 0, w, selectedH);

        final int bgLeft = selectedCell.getBackgroundDrawableLeft();
        final int edgeInset = dp(selectedCell.isDrawPinnedBottom() ? 2 : 8);
        final int bubbleVisualLeft = bgLeft > 0 ? bgLeft + edgeInset : dp(11);
        selectedCell.setPivotX(bubbleVisualLeft);
        selectedCell.setPivotY(selectedH * 0.5f);

        final int menuW = popupLayout.getMeasuredWidth();
        final int menuH = popupLayout.getMeasuredHeight();
        final int menuMinLeft = dp(2);
        final int menuMaxLeft = Math.max(menuMinLeft, w - dp(2) - menuW);
        final int menuLeft = Utilities.clamp(bubbleVisualLeft - menuBgPaddings.left, menuMaxLeft, menuMinLeft);
        popupLayout.layout(menuLeft, 0, menuLeft + menuW, menuH);

        if (!popupHeightAnimating && !pendingMenuTransition && !pendingElevatedTransition) {
            currentPopupHeight = menuH;
        }

        if (actionRowWrapper.getVisibility() == VISIBLE) {
            final int rowW = actionRowWrapper.getMeasuredWidth();
            final int rowH = actionRowWrapper.getMeasuredHeight();
            final int rowLeft = menuLeft + menuBgPaddings.left - actionRowBgPaddings.left;
            actionRowWrapper.layout(rowLeft, 0, rowLeft + rowW, rowH);
        }

        final int padH = dp(REACTIONS_PAD_H_DP);
        final int reactionsW = reactionsView.getMeasuredWidth();
        final int reactionsH = reactionsView.getMeasuredHeight();
        final int scaledReactionsW = Math.round(reactionsW * reactionsScale);
        final int reactionsMinLeft = dp(4) - padH;
        final int reactionsMaxLeft = Math.max(reactionsMinLeft, w - dp(4) + padH - scaledReactionsW);
        final int reactionsLeft = Utilities.clamp(bubbleVisualLeft - padH, reactionsMaxLeft, reactionsMinLeft);
        reactionsView.layout(reactionsLeft, 0, reactionsLeft + reactionsW, reactionsH);
        reactionsView.setPivotX(LocaleController.isRTL ? reactionsW : 0f);
        reactionsView.setPivotY(dp(REACTIONS_PAD_V_DP) + dp(REACTIONS_PILL_HEIGHT_DP) * 0.5f);
        reactionsView.setScaleX(reactionsScale);
        reactionsView.setScaleY(reactionsScale);
        reactionsView.bigCircleOffset = dp(36);

        applyTransforms();

        if (changed || blurDirty || blurWidth != w || blurHeight != h) {
            blurDirty = true;
            post(this::rebuildBlurIfNeeded);
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (getParent() instanceof RecyclerListView listView && listView.hasSections()) {
            final float inset = cardStrokePaint.getStrokeWidth() * 0.5f;
            final float radius = Math.max(0f, dp(ExteraConfig.getSectionRadiusDp()) - inset);
            borderRectF.set(inset, inset, getMeasuredWidth() - inset, getMeasuredHeight() - inset);
            canvas.drawRoundRect(borderRectF, radius, radius, cardStrokePaint);
        } else {
            shadowDrawable.setBounds(0, 0, getMeasuredWidth(), getMeasuredHeight());
            shadowDrawable.draw(canvas);
        }
    }

    @Override
    protected void dispatchSetPressed(boolean pressed) {
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchInScrollableMenu = false;
            final float menuX = popupLayout.getX();
            final float menuY = popupLayout.getY();
            if (popupScrollView != null
                    && ev.getX() >= menuX && ev.getX() <= menuX + popupLayout.getWidth()
                    && ev.getY() >= menuY && ev.getY() <= menuY + popupLayout.getVisibleHeight()
                    && (popupScrollView.canScrollVertically(1) || popupScrollView.canScrollVertically(-1))) {
                touchInScrollableMenu = true;
                final ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (touchInScrollableMenu) {
                touchInScrollableMenu = false;
                final ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!released && getWidth() > 0 && getHeight() > 0) {
            blurDirty = true;
            post(this::rebuildBlurIfNeeded);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        finishRunningAnimationsToTarget();
        if (backgroundGradientDisposable != null) {
            backgroundGradientDisposable.dispose();
            backgroundGradientDisposable = null;
        }
        if (oldBackgroundGradientDisposable != null) {
            oldBackgroundGradientDisposable.dispose();
            oldBackgroundGradientDisposable = null;
        }
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        cancelPendingPreDraw();
        if (elevatedAnimator != null) {
            elevatedAnimator.cancel();
            elevatedAnimator = null;
        }
        if (backdropBlurAnimator != null) {
            backdropBlurAnimator.cancel();
            backdropBlurAnimator = null;
        }
        if (actionRowAboveAnimator != null) {
            actionRowAboveAnimator.cancel();
            actionRowAboveAnimator = null;
        }
        if (menuTransitionAnimator != null) {
            menuTransitionAnimator.cancel();
            menuTransitionAnimator = null;
        }
        if (popupHeightAnimator != null) {
            popupHeightAnimator.cancel();
            popupHeightAnimator = null;
        }
        pendingOldRows.clear();
        pendingReaddedRows.clear();
        activeRowAnimations.clear();
        exitingRows.clear();
        viewPositionWatcher.shutdown();
        trackedGlassDrawables.clear();
        linkedViews.clear();
        linkedDrawables.clear();
        if (backgroundGradientDisposable != null) {
            backgroundGradientDisposable.dispose();
            backgroundGradientDisposable = null;
        }
        if (oldBackgroundGradientDisposable != null) {
            oldBackgroundGradientDisposable.dispose();
            oldBackgroundGradientDisposable = null;
        }
        clearBlurBitmaps();
    }

    @Override
    public void updateColors() {
        if (released) {
            return;
        }
        bubbleResourcesProvider.invalidate();
        shadowDrawable = Theme.getThemedDrawableByKey(getContext(), R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow, resourcesProvider);
        for (int i = 0; i < backgroundCells.length; i++) {
            backgroundMessages[i].forceUpdate = true;
            backgroundCells[i].setMessageObject(backgroundMessages[i], null, false, false, false);
            backgroundCells[i].invalidate();
        }
        selectedMessage.forceUpdate = true;
        selectedCell.setMessageObject(selectedMessage, null, false, false, false);
        selectedCell.invalidate();
        final int itemColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider);
        final int itemIconColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuItemIcon, resourcesProvider);
        for (int i = 0, count = popupLayout.getItemsCount(); i < count; i++) {
            final View child = popupLayout.getItemAt(i);
            if (child instanceof ActionBarMenuSubItem subItem) {
                subItem.setColors(itemColor, itemIconColor);
            }
        }
        MessageMenuStyleHelper.updateActionRowColors(actionRow, resourcesProvider);
        reactionsView.updateColors();
        updateStyle();
    }

    @Override
    public boolean isSameCell(@Nullable Object object) {
        return this == object;
    }

    private final class PreviewPopupLayout extends ActionBarPopupWindow.ActionBarPopupWindowLayout {

        PreviewPopupLayout(Context context, @Nullable Theme.ResourcesProvider resourcesProvider) {
            super(context, R.drawable.popup_fixed_alert4, resourcesProvider);
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            if (child == popupScrollView && (getBackScaleY() < 0.999f || !exitingRows.isEmpty())) {
                final int clipLeft = getPaddingLeft();
                final int clipTop = getPaddingTop();
                final int clipRight = getMeasuredWidth() - getPaddingRight();
                final int visH = Math.round(getMeasuredHeight() * getBackScaleY());
                final int clipBottom = Math.max(clipTop, visH - getPaddingBottom());
                final int clipSave = canvas.save();
                canvas.clipRect(clipLeft, clipTop, clipRight, clipBottom);
                for (int i = 0, count = exitingRows.size(); i < count; i++) {
                    final ExitingRow row = exitingRows.get(i);
                    if (row.currentAlpha <= 0.005f) {
                        continue;
                    }
                    final int rw = row.view.getWidth();
                    final int rh = row.view.getHeight();
                    if (rw <= 0 || rh <= 0) {
                        continue;
                    }
                    final float drawX = popupScrollView.getLeft() + row.view.getLeft();
                    final float drawY = popupScrollView.getTop() + row.visualY + row.currentTranslationY;
                    if (drawY + rh < clipTop || drawY > clipBottom) {
                        continue;
                    }
                    final int layer = canvas.saveLayerAlpha(drawX, drawY, drawX + rw, drawY + rh, Math.round(row.currentAlpha * 255f));
                    canvas.translate(drawX, drawY);
                    if (row.currentScale != 1f) {
                        canvas.scale(row.currentScale, row.currentScale, rw * 0.5f, rh * 0.5f);
                    }
                    row.view.draw(canvas);
                    canvas.restoreToCount(layer);
                }
                final boolean res = super.drawChild(canvas, child, drawingTime);
                canvas.restoreToCount(clipSave);
                return res;
            }
            return super.drawChild(canvas, child, drawingTime);
        }
    }

    private final class BackdropSceneView extends FrameLayout {

        BackdropSceneView(Context context) {
            super(context);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            return false;
        }

        @Override
        protected void dispatchSetPressed(boolean pressed) {
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            final int w = right - left;
            final int msgGap = dp(MSG_GAP_DP);
            if (backgroundCells.length == 0) {
                return;
            }
            final int topY = dp(TOP_INSET_DP);
            final ChatMessageCell first = backgroundCells[0];
            first.layout(0, topY, w, topY + first.getMeasuredHeight());

            int curY = backdropSelectedGapBottom > topY + first.getMeasuredHeight()
                    ? backdropSelectedGapBottom + msgGap
                    : topY + first.getMeasuredHeight() + msgGap;
            for (int i = 1; i < backgroundCells.length; i++) {
                final ChatMessageCell cell = backgroundCells[i];
                final int cellH = cell.getMeasuredHeight();
                cell.layout(0, curY, w, curY + cellH);
                curY += cellH + msgGap;
            }
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            surfacePaint.setColor(resolveSurfaceBackgroundColor());
            canvas.drawRect(0, 0, getMeasuredWidth(), getMeasuredHeight(), surfacePaint);

            final Drawable newDrawable = resolveWallpaperDrawable();
            if (newDrawable != backgroundDrawable) {
                if (Theme.isAnimatingColor()) {
                    oldBackgroundDrawable = backgroundDrawable;
                    oldBackgroundGradientDisposable = backgroundGradientDisposable;
                } else if (backgroundGradientDisposable != null) {
                    backgroundGradientDisposable.dispose();
                    backgroundGradientDisposable = null;
                }
                backgroundDrawable = newDrawable;
            }
            final float themeAnimationValue = parentLayout != null ? parentLayout.getThemeAnimationValue() : 1f;
            for (int a = 0; a < 2; a++) {
                final Drawable drawable = a == 0 ? oldBackgroundDrawable : backgroundDrawable;
                if (drawable == null) {
                    continue;
                }
                if (a == 1 && oldBackgroundDrawable != null) {
                    drawable.setAlpha((int) (255 * themeAnimationValue));
                } else {
                    drawable.setAlpha(255);
                }
                if (drawable instanceof ColorDrawable || drawable instanceof GradientDrawable || drawable instanceof MotionBackgroundDrawable) {
                    drawable.setBounds(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    if (drawable instanceof BackgroundGradientDrawable gradient) {
                        backgroundGradientDisposable = gradient.drawExactBoundsSize(canvas, this);
                    } else {
                        drawable.draw(canvas);
                    }
                } else if (drawable instanceof BitmapDrawable bitmapDrawable) {
                    canvas.save();
                    if (bitmapDrawable.getTileModeX() == Shader.TileMode.REPEAT) {
                        final float scale = 2.0f / AndroidUtilities.density;
                        canvas.scale(scale, scale);
                        drawable.setBounds(0, 0, (int) Math.ceil(getMeasuredWidth() / scale), (int) Math.ceil(getMeasuredHeight() / scale));
                    } else {
                        final int viewHeight = getMeasuredHeight();
                        final float scaleX = (float) getMeasuredWidth() / Math.max(1, drawable.getIntrinsicWidth());
                        final float scaleY = (float) viewHeight / Math.max(1, drawable.getIntrinsicHeight());
                        final float scale = Math.max(scaleX, scaleY);
                        final int width = (int) Math.ceil(drawable.getIntrinsicWidth() * scale);
                        final int height = (int) Math.ceil(drawable.getIntrinsicHeight() * scale);
                        final int x = (getMeasuredWidth() - width) / 2;
                        final int y = (viewHeight - height) / 2;
                        canvas.clipRect(0, 0, getMeasuredWidth(), viewHeight);
                        drawable.setBounds(x, y, x + width, y + height);
                    }
                    drawable.draw(canvas);
                    canvas.restore();
                }
                if (a == 0 && oldBackgroundDrawable != null && themeAnimationValue >= 1.0f) {
                    if (oldBackgroundGradientDisposable != null) {
                        oldBackgroundGradientDisposable.dispose();
                        oldBackgroundGradientDisposable = null;
                    }
                    oldBackgroundDrawable = null;
                    invalidate();
                }
            }
        }
    }
}
