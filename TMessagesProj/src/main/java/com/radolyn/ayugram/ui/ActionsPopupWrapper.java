/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2026
 *
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.radolyn.ayugram.ui;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.exteragram.messenger.utils.chats.GlassMenuHelper;
import com.exteragram.messenger.utils.system.VibratorUtils;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.AyuGhostExclusions;
import com.radolyn.ayugram.AyuSaveExclusions;
import com.radolyn.ayugram.preferences.FiltersListPreferencesActivity;
import com.radolyn.ayugram.utils.AyuLocalDatabaseUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleActionBarMenuOverlay;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;

import java.util.ArrayList;

public class ActionsPopupWrapper {

    public static final int ITEM_HEIGHT = 48;
    public static final int SUBTITLE_ITEM_HEIGHT = 56;
    public static final int GAP_ITEM_HEIGHT = 8;
    private static final int ANIM_DURATION = 300;

    public FrameLayout swipeBack;
    private final ChatActivity fragment;
    private final PopupSwipeBackLayout swipeBackLayout;
    private final Theme.ResourcesProvider resourcesProvider;
    private ActionBarMenuSubItem switchFilteringItem;

    private final LinearLayout mainPage;
    private final LinearLayout detailPage;
    private final LinearLayout detailOptionsContainer;
    private boolean detailOpen;
    private View clearDeletedSeparator;
    private boolean hideClearDeletedSeparatorUntilFilteringShown;

    private float detailProgress;
    private int detailWidth;
    private int detailMainHeight;
    private int detailDetailHeight;
    private AnimatorSet detailAnimator;
    private SimpleActionBarMenuOverlay menuOverlay;

    public ActionsPopupWrapper(ChatActivity fragment, PopupSwipeBackLayout swipeBackLayout, TLGen_User user, TLGen_Chat chat, long dialogId, Runnable dismiss, ChatActivity.ThemeDelegate resourcesProvider) {
        this.fragment = fragment;
        this.swipeBackLayout = swipeBackLayout;
        this.resourcesProvider = resourcesProvider;
        var context = fragment.getParentActivity();

        int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        swipeBack = new FrameLayout(context) {
            float downX, downY;
            boolean dragging;
            boolean decided;
            final Paint dimPaint = new Paint();

            @Override
            protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
                if (child == mainPage && detailProgress > 0 && menuOverlay != null) {
                    if (detailProgress >= 1f) {
                        return false;
                    }
                    final int restore = canvas.save();
                    canvas.clipRect(0, 0, detailPage.getX(), getHeight());
                    final boolean result = super.drawChild(canvas, child, drawingTime);
                    dimPaint.setColor(Color.BLACK);
                    dimPaint.setAlpha((int) (detailProgress * 0x40));
                    canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);
                    canvas.restoreToCount(restore);
                    return result;
                }
                boolean result = super.drawChild(canvas, child, drawingTime);
                if (child == mainPage && detailProgress > 0) {
                    dimPaint.setColor(Color.BLACK);
                    dimPaint.setAlpha((int) (detailProgress * 0x40));
                    canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);
                }
                return result;
            }

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!detailOpen || detailAnimator != null) {
                    return false;
                }
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getX();
                        downY = ev.getY();
                        dragging = false;
                        decided = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!decided) {
                            float dx = ev.getX() - downX;
                            float dy = ev.getY() - downY;
                            if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                                decided = true;
                                if (dx > 0 && dx > Math.abs(dy) * 1.5f) {
                                    dragging = true;
                                    return true;
                                }
                            }
                        }
                        break;
                }
                return dragging;
            }

            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (!detailOpen) {
                    return super.onTouchEvent(ev);
                }
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        if (dragging && detailWidth > 0) {
                            float dx = Math.max(0, ev.getX() - downX);
                            applyDetailProgress(Math.max(0f, Math.min(1f, 1f - dx / detailWidth)));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) {
                            animateDetailTo(detailProgress < 0.5f ? 0f : 1f);
                        }
                        dragging = false;
                        return true;
                }
                return dragging;
            }

            @Override
            protected void onDetachedFromWindow() {
                resetDetail();
                super.onDetachedFromWindow();
            }
        };

        mainPage = new LinearLayout(context);
        mainPage.setOrientation(LinearLayout.VERTICAL);

        detailPage = new LinearLayout(context);
        detailPage.setOrientation(LinearLayout.VERTICAL);
        detailPage.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider));
        detailPage.setVisibility(View.GONE);

        swipeBack.addView(mainPage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        swipeBack.addView(detailPage, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        ActionBarMenuSubItem backCell = new ActionBarMenuSubItem(context, true, false, resourcesProvider);
        backCell.setItemHeight(44);
        backCell.setTextAndIcon(LocaleController.getString(R.string.Back), R.drawable.msg_arrow_back);
        backCell.getTextView().setPadding(LocaleController.isRTL ? 0 : AndroidUtilities.dp(40), 0, LocaleController.isRTL ? AndroidUtilities.dp(40) : 0, 0);
        backCell.setOnClickListener(v1 -> {
            if (detailOpen) {
                closeDetail();
            } else {
                swipeBackLayout.closeForeground();
            }
        });
        mainPage.addView(backCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        ActionBarMenuSubItem detailBackCell = new ActionBarMenuSubItem(context, true, false, resourcesProvider);
        detailBackCell.setItemHeight(44);
        detailBackCell.setTextAndIcon(LocaleController.getString(R.string.Back), R.drawable.msg_arrow_back);
        detailBackCell.getTextView().setPadding(LocaleController.isRTL ? 0 : AndroidUtilities.dp(40), 0, LocaleController.isRTL ? AndroidUtilities.dp(40) : 0, 0);
        detailBackCell.setOnClickListener(v -> closeDetail());
        detailPage.addView(detailBackCell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        detailPage.addView(createGap(), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, GAP_ITEM_HEIGHT));

        detailOptionsContainer = new LinearLayout(context);
        detailOptionsContainer.setOrientation(LinearLayout.VERTICAL);
        detailPage.addView(detailOptionsContainer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        ScrollView mainScrollView = new ScrollView(context) {
            Drawable topShadowDrawable;
            final AnimatedFloat alphaFloat = new AnimatedFloat(this, 350, CubicBezierInterpolator.EASE_OUT_QUINT);
            private boolean wasCanScrollVertically;

            @Override
            public void onNestedScroll(View target, int dxConsumed, int dyConsumed, int dxUnconsumed, int dyUnconsumed) {
                super.onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed);
                boolean canScrollVertically = canScrollVertically(-1);
                if (wasCanScrollVertically != canScrollVertically) {
                    invalidate();
                    wasCanScrollVertically = canScrollVertically;
                }
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                super.dispatchDraw(canvas);

                float alpha = .5f * alphaFloat.set(canScrollVertically(-1) ? 1 : 0);
                if (alpha > 0) {
                    if (topShadowDrawable == null) {
                        topShadowDrawable = ContextCompat.getDrawable(getContext(), R.drawable.header_shadow);
                    }
                    if (topShadowDrawable != null) {
                        topShadowDrawable.setBounds(0, getScrollY(), getWidth(), getScrollY() + topShadowDrawable.getIntrinsicHeight());
                        topShadowDrawable.setAlpha((int) (0xFF * alpha));
                        topShadowDrawable.draw(canvas);
                    }
                }
            }
        };
        LinearLayout mainScrollContent = new LinearLayout(context);
        mainScrollContent.setOrientation(LinearLayout.VERTICAL);
        mainScrollView.addView(mainScrollContent);
        mainScrollContent.addView(createGap(), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, GAP_ITEM_HEIGHT));

        int maxHeight = 436;
        int totalHeight = 0;

        ArrayList<Item> items = new ArrayList<>();
        if (AyuConfig.getFiltersEnabled()) {
            if (user == null || user.bot) {
                items.add(new Item(AyuConstants.OPTION_VIEW_FILTERS, R.drawable.msg_addfolder, LocaleController.getString(R.string.ViewFiltersMenuText), null));
            }
            if (AyuConfig.getRegexFiltersInChats() || user == null || user.bot) {
                items.add(new Item(AyuConstants.OPTION_SWITCH_FILTERING, R.drawable.msg_clear_recent, LocaleController.getString(R.string.ShowFilteredMessagesMenuText), null));
            }
        }
        items.add(new Item(AyuConstants.OPTION_DELETED_HISTORY, R.drawable.msg_archive, LocaleController.getString(R.string.ViewDeletedMenuText), null));
        var isDeletedUser = user != null && UserObject.isDeleted(user);
        if (!isDeletedUser && (AyuConfig.getSaveDeletedMessages() || AyuConfig.getSaveMessagesHistory())) {
            items.add(new Item(AyuConstants.OPTION_SAVING_EXCLUSION, R.drawable.msg_log, LocaleController.getString(R.string.SavingExclusionMenuText), null));
        }
        var canHaveGhostExclusions =
                !ChatObject.isChannelAndNotMegaGroup(chat) &&
                        !UserObject.isUserSelf(user) &&
                        !isDeletedUser;
        if (canHaveGhostExclusions) {
            items.add(new Item(AyuConstants.OPTION_GHOST_READ_EXCLUSION, R.drawable.msg_view_file, LocaleController.getString(R.string.ReadExclusionMenuText), null));
            items.add(new Item(AyuConstants.OPTION_GHOST_TYPING_EXCLUSION, R.drawable.msg_edit, LocaleController.getString(R.string.TypingExclusionMenuText), null));
        }
        if (user != null && AyuConfig.getShowScreenshot()) {
            items.add(new Item(AyuConstants.OPTION_DEBUG_SEND_SCREENSHOT, R.drawable.msg_camera, "Send Screenshot", null));
        }
        boolean onlyDeletedAction = true;
        boolean hasSwitchFilteringAction = false;
        for (Item item : items) {
            if (item.id == AyuConstants.OPTION_SWITCH_FILTERING) {
                hasSwitchFilteringAction = true;
                continue;
            }
            if (item.id != AyuConstants.OPTION_DELETED_HISTORY) {
                onlyDeletedAction = false;
                break;
            }
        }
        hideClearDeletedSeparatorUntilFilteringShown = onlyDeletedAction && hasSwitchFilteringAction;
        if (!onlyDeletedAction || hasSwitchFilteringAction) {
            items.add(null);
        }
        items.add(new Item(AyuConstants.OPTION_CLEAR_DELETED, R.drawable.msg_clear, LocaleController.getString(R.string.ClearDeletedMenuText), null, Theme.getColor(Theme.key_text_RedBold)));

        if (items.get(items.size() - 1) == null) {
            items.remove(items.size() - 1);
        }

        for (Item i : items) {
            if (i == null) {
                clearDeletedSeparator = createGap();
                if (hideClearDeletedSeparatorUntilFilteringShown) {
                    clearDeletedSeparator.setVisibility(View.GONE);
                }
                mainScrollContent.addView(clearDeletedSeparator, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, GAP_ITEM_HEIGHT));
                if (clearDeletedSeparator.getVisibility() != View.GONE) {
                    totalHeight += GAP_ITEM_HEIGHT;
                }
                continue;
            }

            var item = new ActionBarMenuSubItem(context, false, false, resourcesProvider);
            item.setTextAndIcon(i.title, i.resId);
            item.setMinimumWidth(AndroidUtilities.dp(196));
            if (i.color != 0) {
                item.setColors(i.color, i.color);
            }
            if (i.id == AyuConstants.OPTION_SAVING_EXCLUSION || i.id == AyuConstants.OPTION_GHOST_READ_EXCLUSION || i.id == AyuConstants.OPTION_GHOST_TYPING_EXCLUSION) {
                item.setRightIcon(R.drawable.msg_arrowright);
            }
            mainScrollContent.addView(item, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, ITEM_HEIGHT));
            totalHeight += ITEM_HEIGHT;

            if (i.subtitle != null) {
                item.setSubtext(i.subtitle);
                item.setItemHeight(SUBTITLE_ITEM_HEIGHT);
                totalHeight += GAP_ITEM_HEIGHT;
            }
            item.setOnClickListener(v1 -> {
                var id = i.id;
                if (id == AyuConstants.OPTION_CLEAR_DELETED) {
                    dismiss.run();
                    var dialog = AlertsCreator.createSimpleAlert(fragment.getContext(), LocaleController.getString(R.string.ClearDeletedMessagesTitle), LocaleController.getString(R.string.ClearDeletedMessagesText), LocaleController.getString(R.string.ClearDeletedMessagesActionText), () -> {
                        var isSavedMessagesDialog = fragment.getUserConfig().clientUserId == dialogId;
                        long currentTopicId = fragment.getAyuDeletedMessagesTopicId();
                        Long topicIdToPass = isSavedMessagesDialog ? null : currentTopicId;
                        if (currentTopicId == 0) { // when topicless view is selected
                            topicIdToPass = null;
                        }
                        fragment.getAyuMessagesController().clearDeletedFromDialog(dialogId, fragment.getMergeDialogId(), topicIdToPass);
                        fragment.getMessagesController().sortDialogs(null);
                        fragment.getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload);
                        fragment.finishFragment();
                    }, resourcesProvider).create();
                    dialog.show();
                    TextView positiveButton = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
                    if (positiveButton != null) {
                        positiveButton.setTextColor(Theme.getColor(Theme.key_text_RedBold));
                    }
                } else if (id == AyuConstants.OPTION_VIEW_FILTERS) {
                    dismiss.run();
                    fragment.presentFragment(new FiltersListPreferencesActivity(dialogId));
                } else if (id == AyuConstants.OPTION_SWITCH_FILTERING) {
                    fragment.switchHideFilteredMessages();
                    AndroidUtilities.runOnUIThread(() -> {
                        item.setText(fragment.isHideFilteredMessages() ? LocaleController.getString(R.string.ShowFilteredMessagesMenuText) : LocaleController.getString(R.string.HideFilteredMessagesMenuText));
                    }, 200);
                } else if (id == AyuConstants.OPTION_DELETED_HISTORY) {
                    dismiss.run();
                    fragment.presentFragment(new AyuMessageHistory(fragment, chat, user, fragment.getCurrentEncryptedChat(), fragment.getAyuDeletedMessagesTopicId(), resourcesProvider));
                } else if (id == AyuConstants.OPTION_SAVING_EXCLUSION) {
                    openDetail(
                            new String[]{LocaleController.getString(R.string.ExclusionUseDefault), LocaleController.getString(R.string.ExclusionDontSave), LocaleController.getString(R.string.ExclusionAlwaysSave)},
                            new int[]{AyuSaveExclusions.CHAT_SAVING_DEFAULT, AyuSaveExclusions.CHAT_SAVING_NEVER, AyuSaveExclusions.CHAT_SAVING_ALWAYS},
                            () -> AyuSaveExclusions.getChatSavingType(dialogId),
                            which -> AyuSaveExclusions.setChatSavingType(dialogId, which));
                } else if (id == AyuConstants.OPTION_GHOST_READ_EXCLUSION) {
                    openDetail(
                            new String[]{LocaleController.getString(R.string.ExclusionUseDefault), LocaleController.getString(R.string.ExclusionDontRead), LocaleController.getString(R.string.ExclusionAlwaysRead)},
                            new int[]{AyuGhostExclusions.READ_NOT_SET, AyuGhostExclusions.READ_SEND_NEVER, AyuGhostExclusions.READ_SEND_ALWAYS},
                            () -> AyuGhostExclusions.getReadSettingsType(dialogId),
                            which -> AyuGhostExclusions.saveReadException(dialogId, which));
                } else if (id == AyuConstants.OPTION_GHOST_TYPING_EXCLUSION) {
                    openDetail(
                            new String[]{LocaleController.getString(R.string.ExclusionUseDefault), LocaleController.getString(R.string.ExclusionDontType), LocaleController.getString(R.string.ExclusionAlwaysType)},
                            new int[]{AyuGhostExclusions.TYPING_NOT_SET, AyuGhostExclusions.TYPING_SEND_NEVER, AyuGhostExclusions.TYPING_SEND_ALWAYS},
                            () -> AyuGhostExclusions.getTypingSettingsType(dialogId),
                            which -> AyuGhostExclusions.saveTypingException(dialogId, which));
                } else if (id == AyuConstants.OPTION_DEBUG_SEND_SCREENSHOT) {
                    dismiss.run();
                    var res = AyuLocalDatabaseUtils.getMinAndMaxForDialog(fragment.getCurrentAccount(), dialogId);
                    SendMessagesHelper.getInstance(fragment.getCurrentAccount()).sendScreenshotMessage2(user, res.second, null);
                }
            });
            if (i.id == AyuConstants.OPTION_SWITCH_FILTERING) {
                item.setVisibility(View.GONE);
                switchFilteringItem = item;
            }
            item.setTag(i);
        }

        if (totalHeight > maxHeight && Math.abs(totalHeight - maxHeight) > SUBTITLE_ITEM_HEIGHT * 2) {
            mainPage.addView(mainScrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, maxHeight));
        } else {
            mainPage.addView(mainScrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    private static void vibrate(BaseFragment fragment) {
        try {
            fragment.getFragmentView().performHapticFeedback(VibratorUtils.getType(HapticFeedbackConstants.KEYBOARD_TAP), HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        } catch (Exception e) {
        }
    }

    private void openDetail(String[] optionNames, int[] optionValues,
                            java.util.function.IntSupplier getCurrentType, java.util.function.IntConsumer onSelected) {
        detailOptionsContainer.removeAllViews();
        var context = fragment.getParentActivity();
        menuOverlay = findMenuOverlay();
        var parent = swipeBackLayout.getParent();
        if (menuOverlay != null) {
            detailPage.setBackground(null);
        } else if (parent instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout && popupLayout.getGlassBackgroundFactory() != null) {
            detailPage.setBackground(GlassMenuHelper.createFill(popupLayout.getGlassBackgroundFactory(), resourcesProvider, detailPage));
        } else {
            detailPage.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider));
        }
        int currentType = getCurrentType.getAsInt();
        ArrayList<ActionBarMenuSubItem> optionItems = new ArrayList<>(optionValues.length);

        for (int idx = 0; idx < optionValues.length; idx++) {
            var optionItem = new ActionBarMenuSubItem(context, true, idx == 0, idx == optionValues.length - 1, resourcesProvider);
            optionItem.setTextAndIcon(optionNames[idx], 0);
            optionItem.setMinimumWidth(AndroidUtilities.dp(196));
            optionItem.setChecked(optionValues[idx] == currentType);
            int value = optionValues[idx];
            optionItem.setOnClickListener(v -> {
                int current = getCurrentType.getAsInt();
                if (value != current) {
                    onSelected.accept(value);
                    vibrate(fragment);
                    current = getCurrentType.getAsInt();
                }
                updateDetailCheckmarks(optionItems, optionValues, current);
            });
            detailOptionsContainer.addView(optionItem, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, ITEM_HEIGHT));
            optionItems.add(optionItem);
        }

        detailPage.setVisibility(View.VISIBLE);
        int currentWidth = swipeBack.getWidth() == 0 ? AndroidUtilities.dp(196) : swipeBack.getWidth();
        int availableWidth = AndroidUtilities.displaySize.x - AndroidUtilities.dp(40);
        detailPage.measure(
                View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int width = Math.min(availableWidth, Math.max(currentWidth, detailPage.getMeasuredWidth()));
        if (swipeBack.getLayoutParams() != null) {
            swipeBack.getLayoutParams().width = width;
            swipeBack.requestLayout();
        }
        int mainHeight = swipeBack.getHeight();

        detailOpen = true;
        mainPage.setAlpha(1f);

        int widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        detailPage.measure(widthSpec, heightSpec);
        int detailHeight = detailPage.getMeasuredHeight();

        detailWidth = width;
        detailMainHeight = mainHeight;
        detailDetailHeight = detailHeight;

        swipeBackLayout.setSwipeBackDisallowed(true);

        applyDetailProgress(0f);
        animateDetailTo(1f);
    }

    private void applyDetailProgress(float p) {
        detailProgress = p;
        mainPage.setTranslationX(-detailWidth * 0.5f * p);
        float scale = 1f - 0.05f * p;
        mainPage.setScaleX(scale);
        mainPage.setScaleY(scale);
        detailPage.setTranslationX(detailWidth * (1f - p));
        int idx = swipeBackLayout.indexOfChild(swipeBack);
        if (idx >= 0) {
            swipeBackLayout.setNewForegroundHeight(idx, AndroidUtilities.lerp(detailMainHeight, detailDetailHeight, p), false);
        }
        swipeBack.invalidate();
        invalidateMenuOverlay();
    }

    private SimpleActionBarMenuOverlay findMenuOverlay() {
        var parent = swipeBackLayout.getParent();
        while (parent != null) {
            if (parent instanceof SimpleActionBarMenuOverlay overlay) {
                return overlay;
            }
            parent = parent.getParent();
        }
        return null;
    }

    private void invalidateMenuOverlay() {
        if (menuOverlay != null) {
            menuOverlay.invalidate();
        }
    }

    private void animateDetailTo(float target) {
        if (detailAnimator != null) {
            detailAnimator.removeAllListeners();
            detailAnimator.cancel();
            detailAnimator = null;
        }
        var progressAnim = ValueAnimator.ofFloat(detailProgress, target);
        progressAnim.addUpdateListener(a -> applyDetailProgress((float) a.getAnimatedValue()));

        var anim = new AnimatorSet();
        anim.playTogether(progressAnim);
        anim.setDuration(ANIM_DURATION);
        anim.setInterpolator(CubicBezierInterpolator.DEFAULT);
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                detailAnimator = null;
                if (target <= 0f) {
                    resetDetail();
                }
            }
        });
        detailAnimator = anim;
        anim.start();
    }

    private static void updateDetailCheckmarks(ArrayList<ActionBarMenuSubItem> optionItems, int[] optionValues, int currentType) {
        for (int i = 0; i < optionItems.size(); i++) {
            optionItems.get(i).setChecked(optionValues[i] == currentType);
        }
    }

    private void resetDetail() {
        if (detailPage == null || mainPage == null) {
            return;
        }
        if (detailAnimator != null) {
            detailAnimator.cancel();
            detailAnimator = null;
        }
        detailOpen = false;
        detailProgress = 0f;
        swipeBackLayout.setSwipeBackDisallowed(false);
        detailPage.setVisibility(View.GONE);
        detailPage.setTranslationX(swipeBack.getWidth() == 0 ? AndroidUtilities.dp(196) : swipeBack.getWidth());
        mainPage.setTranslationX(0);
        mainPage.setAlpha(1f);
        mainPage.setScaleX(1f);
        mainPage.setScaleY(1f);
        if (swipeBack.getLayoutParams() != null) {
            swipeBack.getLayoutParams().width = FrameLayout.LayoutParams.WRAP_CONTENT;
            swipeBack.getLayoutParams().height = FrameLayout.LayoutParams.WRAP_CONTENT;
        }
        int idx = swipeBackLayout.indexOfChild(swipeBack);
        if (idx >= 0) {
            swipeBackLayout.setNewForegroundHeight(idx, 0, false);
        }
        swipeBack.requestLayout();
        if (menuOverlay != null) {
            swipeBack.post(() -> {
                swipeBackLayout.invalidateTransforms();
                invalidateMenuOverlay();
            });
        }
    }

    private void closeDetail() {
        animateDetailTo(0f);
    }

    private static class Item {
        int id;
        int resId;
        String title;
        String subtitle;
        int color;

        Item(int id, int resId, String title, String subtitle) {
            this.id = id;
            this.resId = resId;
            this.title = title;
            this.subtitle = subtitle;
        }

        Item(int id, int resId, String title, String subtitle, int color) {
            this.id = id;
            this.resId = resId;
            this.title = title;
            this.subtitle = subtitle;
            this.color = color;
        }
    }

    private View createGap() {
        ActionBarPopupWindow.GapView gap = new ActionBarPopupWindow.GapView(fragment.getContext(), resourcesProvider) {
            @Override
            public void setDividerVisible(boolean visible) {
                super.setDividerVisible(false);
            }
        };
        gap.setDividerVisible(false);
        return gap;
    }

    private boolean filteringSwitched = false;

    public void updateSwitchFilteringVisibility() {
        if (filteringSwitched) {
            return;
        }
        if (switchFilteringItem != null) {
            switchFilteringItem.setVisibility(View.VISIBLE);
            if (clearDeletedSeparator != null) {
                clearDeletedSeparator.setVisibility(View.VISIBLE);
            }
            filteringSwitched = true;
        }
    }

    public void resetSwitchFilteringVisibility() {
        filteringSwitched = false;
        if (switchFilteringItem != null) {
            switchFilteringItem.setVisibility(View.GONE);
        }
        if (hideClearDeletedSeparatorUntilFilteringShown && clearDeletedSeparator != null) {
            clearDeletedSeparator.setVisibility(View.GONE);
        }
    }
}
