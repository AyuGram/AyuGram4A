/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.feed.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.config.BottomNavigationBar;
import com.exteragram.messenger.feed.FeedController;
import com.exteragram.messenger.feed.FeedConfig;
import com.exteragram.messenger.feed.FeedRecommendations;
import com.exteragram.messenger.feed.FeedTranslationHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.exteragram.messenger.utils.ui.tabs.MainTabsUiHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.TranslateController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChatActivityContainer;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.MainTabsActivityController;
import org.telegram.ui.NewsActivity;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.ChatSearchTabs;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Dictation.DictationController;
import org.telegram.ui.Gifts.GiftMarketMorphMenu;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import java.util.ArrayList;
import java.util.List;

public class FeedActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, MainTabsActivity.TabFragmentDelegate {

    private final static int feed_settings = 75;
    private final static int feed_mark_read = 76;
    private final static int feed_search = 77;
    private final static int feed_interests = 78;
    private final static int feed_other = 79;
    private final static int feed_refresh = 80;
    private final static int feed_other_settings = 81;
    private final static int feed_translate = 82;
    private final static long SEARCH_DELAY_MS = 400;
    private final static long CATEGORY_FADE_OUT_MS = 120;
    private final static long CATEGORY_FADE_IN_MS = 280;
    private final static int NO_PENDING_CATEGORY = -1;

    private ChatActivityContainer chatContainer;
    private FeedCategoryTabsView categoryTabs;
    private int lastConfigGeneration;
    private int lastCategoriesVersion;
    private int lastSelectedCategoryId;
    private int headerAvatarShift;
    private int pendingCategoryId = NO_PENDING_CATEGORY;
    private ValueAnimator categoryTransitionAnimator;
    private ActionBarMenuItem markReadItem;
    private ActionBarMenuItem settingsItem;
    private ActionBarMenuItem searchItem;
    private ActionBarMenuItem otherItem;
    private ActionBarMenuItem translateItem;
    private boolean recommendationsShown;
    private boolean searchOpen;
    private Runnable searchRunnable;
    private final Runnable interestsPromptListener = this::maybeShowInterestsPrompt;
    private GiftMarketMorphMenu modeMenu;
    private AnimatedTextView titleOverlay;
    private Runnable titleOverlayEnd;
    private Drawable modeArrowDrawable;
    private ValueAnimator headerButtonsAnimator;
    private Boolean titleRecommendations;
    private final int[] backdropLocation = new int[2];
    private final int[] rootLocation = new int[2];
    private final int[] headerLocation = new int[2];
    private final View.OnLayoutChangeListener headerAlignmentListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
        if (left != oldLeft || right != oldRight) {
            v.post(this::updateHeaderAvatarAlignment);
        }
    };
    private boolean hasMainTabs;
    private boolean resumedOnce;
    private boolean uiActiveHeld;
    private boolean uiResumedHeld;
    private boolean embeddedChatCreated;
    private boolean viewportFullyVisible;
    private WindowInsetsCompat lastWindowInsets;
    private Runnable parentTabsGlassInvalidationCallback;
    private MainTabsActivityController mainTabsActivityController;

    public FeedActivity() {
        this(null);
    }

    public FeedActivity(Bundle args) {
        super(args);
    }

    public void setMainTabsActivityController(MainTabsActivityController controller) {
        mainTabsActivityController = controller;
    }

    @Override
    public void updateMainTabsVisibility() {
        if (mainTabsActivityController != null) {
            mainTabsActivityController.setTabsVisible(BottomNavigationBar.visible());
        }
    }

    public ChatActivity getChatActivity() {
        return chatContainer != null ? chatContainer.chatActivity : null;
    }

    public static void presentFeed(BaseFragment from) {
        if (AndroidUtilities.isTablet() && LaunchActivity.instance != null && LaunchActivity.instance.getRightActionBarLayout() != null) {
            final INavigationLayout layout = LaunchActivity.instance.getRightActionBarLayout();
            if (layout.getLastFragment() instanceof FeedActivity) {
                return;
            }
            if (!layout.getFragmentStack().isEmpty()) {
                for (int a = 0; a < layout.getFragmentStack().size() - 1; a++) {
                    layout.removeFragmentFromStack(layout.getFragmentStack().get(0));
                    a--;
                }
                layout.closeLastFragment(false);
            }
            layout.presentFragment(new INavigationLayout.NavigationParams(new FeedActivity()).setNoAnimation(true).forceRightLayout());
        } else if (from != null) {
            from.presentFragment(new FeedActivity());
        }
    }

    public static void presentNews(BaseFragment from) {
        if (from == null) {
            return;
        }
        Bundle args = new Bundle();
        args.putBoolean("standalone", true);
        from.presentFragment(new NewsActivity(args));
    }

    private final Runnable loadNewPosts = () -> {
        if (chatContainer == null || chatContainer.chatActivity == null) {
            return;
        }
        if (!uiResumedHeld) {
            return;
        }
        chatContainer.chatActivity.loadNewerFeed(true);
    };

    @Override
    public boolean onFragmentCreate() {
        hasMainTabs = arguments != null && arguments.getBoolean("hasMainTabs", false);
        viewportFullyVisible = !hasMainTabs;
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.didReceiveNewMessages);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.feedNeedReload);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.dialogTranslate);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.dialogIsTranslatable);
        FeedController.getInstance(currentAccount).restoreRecommendationsMode();
        FeedController.getInstance(currentAccount).activateSelectedTimeline();
        lastConfigGeneration = FeedConfig.getInstance(currentAccount).getGeneration();
        lastSelectedCategoryId = FeedConfig.getInstance(currentAccount).getSelectedCategoryId();
        recommendationsShown = FeedController.getInstance(currentAccount).isRecommendationsMode();
        FeedRecommendations.getInstance(currentAccount).setInterestsPromptListener(interestsPromptListener);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(loadNewPosts);
        if (searchRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(searchRunnable);
            searchRunnable = null;
        }
        FeedRecommendations.getInstance(currentAccount).removeInterestsPromptListener(interestsPromptListener);
        destroyEmbeddedChat();
        if (uiResumedHeld) {
            uiResumedHeld = false;
            FeedController.getInstance(currentAccount).setUiResumed(false);
        }
        if (uiActiveHeld) {
            uiActiveHeld = false;
            FeedController.getInstance(currentAccount).setUiActive(false);
        }
        Bulletin.removeDelegate(this);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.didReceiveNewMessages);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.feedNeedReload);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.dialogTranslate);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.dialogIsTranslatable);
        super.onFragmentDestroy();
    }

    private void destroyEmbeddedChat() {
        cancelCategoryTransition();
        if (modeMenu != null) {
            if (modeMenu.getParent() instanceof ViewGroup) {
                ((ViewGroup) modeMenu.getParent()).removeView(modeMenu);
            }
            modeMenu = null;
        }
        if (titleOverlayEnd != null) {
            AndroidUtilities.cancelRunOnUIThread(titleOverlayEnd);
            titleOverlayEnd = null;
        }
        if (headerButtonsAnimator != null) {
            ValueAnimator animator = headerButtonsAnimator;
            headerButtonsAnimator = null;
            animator.cancel();
        }
        if (titleOverlay != null) {
            if (titleOverlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) titleOverlay.getParent()).removeView(titleOverlay);
            }
            titleOverlay = null;
        }
        titleRecommendations = null;
        modeArrowDrawable = null;
        if (chatContainer != null && chatContainer.chatActivity != null) {
            if (!hasMainTabs && embeddedChatCreated) {
                chatContainer.chatActivity.saveFeedScrollPosition();
            }
            chatContainer.chatActivity.setFeedChannelsChangedCallback(null);
            chatContainer.chatActivity.setParentGlass(null, null);
            if (embeddedChatCreated) {
                chatContainer.chatActivity.onFragmentDestroy();
            }
        }
        embeddedChatCreated = false;
        chatContainer = null;
        categoryTabs = null;
        markReadItem = null;
        settingsItem = null;
        searchItem = null;
        otherItem = null;
        translateItem = null;
        searchOpen = false;
        headerAvatarShift = 0;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (modeMenu != null) {
            if (invoked) {
                modeMenu.close(null);
            }
            return false;
        }
        ActionBar chatActionBar = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.getActionBar() : null;
        if (chatActionBar != null && chatActionBar.getOpenMenuOverlay() != null) {
            if (invoked) {
                chatActionBar.closeMenuOverlay(true);
            }
            return false;
        }
        if (chatActionBar != null && chatActionBar.isSearchFieldVisible()) {
            if (invoked) {
                chatActionBar.closeSearchField();
            }
            return false;
        }
        if (chatContainer != null && chatContainer.chatActivity != null
                && chatContainer.chatActivity.getActionBar() != null
                && chatContainer.chatActivity.getActionBar().isActionModeShowed()) {
            if (invoked) {
                chatContainer.chatActivity.clearSelectionMode();
            }
            return false;
        }
        return super.onBackPressed(invoked);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didReceiveNewMessages) {
            boolean scheduled = (Boolean) args[2];
            if (scheduled || chatContainer == null) {
                return;
            }
            if (!FeedController.getInstance(currentAccount).isIncludedChannelPost((Long) args[0])) {
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(loadNewPosts);
            AndroidUtilities.runOnUIThread(loadNewPosts, 1000);
        } else if (id == NotificationCenter.feedNeedReload) {
            if (chatContainer != null && chatContainer.chatActivity != null) {
                boolean needsReload = args.length > 0 && Boolean.TRUE.equals(args[0]);
                chatContainer.chatActivity.onFeedChannelsChanged(needsReload);
            }
            updateFeedSubtitle();
        } else if (id == NotificationCenter.dialogTranslate || id == NotificationCenter.dialogIsTranslatable) {
            if (args.length > 0 && args[0] instanceof Long && (Long) args[0] == FeedTranslationHelper.FEED_DIALOG_ID) {
                updateFeedTranslateActionBarItem();
            }
        }
    }

    @Override
    public View createView(Context context) {
        destroyEmbeddedChat();
        lastWindowInsets = null;

        actionBar.setAddToContainer(false);
        actionBar.setVisibility(View.GONE);

        fragmentView = new FrameLayout(context);
        FrameLayout frameLayout = (FrameLayout) fragmentView;
        frameLayout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        if (hasMainTabs) {
            ViewCompat.setOnApplyWindowInsetsListener(frameLayout, (v, insets) -> {
                lastWindowInsets = insets;
                int tabsInset = BottomNavigationBar.visible() ? dp(MainTabsUiHelper.getTabsViewHeightDp()) : 0;
                if (tabsInset == 0) {
                    return insets;
                }
                return addTabsBottomInset(insets, tabsInset);
            });
            frameLayout.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {
                    if (lastWindowInsets != null) {
                        ViewCompat.dispatchApplyWindowInsets(v, lastWindowInsets);
                    } else {
                        v.requestApplyInsets();
                    }
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                }
            });
        }

        FrameLayout contentView = new FrameLayout(context);
        frameLayout.addView(contentView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        Bundle args = new Bundle();
        args.putInt("chatMode", ChatActivity.MODE_SEARCH);
        args.putInt("searchType", ChatActivity.SEARCH_FEED);
        args.putBoolean("hasMainTabs", hasMainTabs);
        chatContainer = new ChatActivityContainer(context, getParentLayout(), args) {
            boolean activityCreated = false;
            @Override
            protected void initChatActivity() {
                if (!activityCreated) {
                    activityCreated = true;
                    embeddedChatCreated = true;
                    super.initChatActivity();
                    applyFloatingWindowLayout();
                    setupChatActionBar();
                    setupChatTitle(false);
                    setupCategoryTabs();
                    if (lastWindowInsets != null && fragmentView != null) {
                        ViewCompat.dispatchApplyWindowInsets(fragmentView, lastWindowInsets);
                    }
                    invalidateParentTabsGlass();
                }
            }
        };
        chatContainer.chatActivity.isInsideContainer = false;
        chatContainer.chatActivity.setFeedChannelsChangedCallback(this::updateFeedSubtitle);
        chatContainer.chatActivity.setParentGlass(parentGlassPosition.isEmpty() ? null : parentGlassPosition, parentGlassCaptured);
        updateFeedViewportActive(viewportFullyVisible);
        if (!uiResumedHeld) {
            chatContainer.onPause();
        }
        contentView.addView(chatContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));
        if (!uiActiveHeld) {
            uiActiveHeld = true;
            FeedController.getInstance(currentAccount).setUiActive(true);
        }

        Bulletin.addDelegate(this, new Bulletin.Delegate() {
            @Override
            public int getTopOffset(int tag) {
                if (chatContainer != null && chatContainer.chatActivity != null) {
                    return chatContainer.chatActivity.getBulletinTopOffset();
                }
                return AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();
            }

            @Override
            public int getBottomOffset(int tag) {
                if (chatContainer != null && chatContainer.chatActivity != null) {
                    return chatContainer.chatActivity.getBulletinBottomOffset();
                }
                return 0;
            }
        });

        return fragmentView;
    }

    @SuppressWarnings("deprecation")
    private static WindowInsetsCompat addTabsBottomInset(WindowInsetsCompat insets, int tabsInset) {
        final int systemBars = WindowInsetsCompat.Type.systemBars();
        final int navigationBars = WindowInsetsCompat.Type.navigationBars();
        return new WindowInsetsCompat.Builder(insets)
                .setStableInsets(addBottomInset(insets.getInsetsIgnoringVisibility(systemBars), tabsInset))
                .setInsets(systemBars, addBottomInset(insets.getInsets(systemBars), tabsInset))
                .setInsets(navigationBars, addBottomInset(insets.getInsets(navigationBars), tabsInset))
                .setInsetsIgnoringVisibility(systemBars, addBottomInset(insets.getInsetsIgnoringVisibility(systemBars), tabsInset))
                .setInsetsIgnoringVisibility(navigationBars, addBottomInset(insets.getInsetsIgnoringVisibility(navigationBars), tabsInset))
                .build();
    }

    private static Insets addBottomInset(Insets insets, int bottom) {
        return Insets.of(insets.left, insets.top, insets.right, insets.bottom + bottom);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateMainTabsVisibility();
        if (chatContainer != null) {
            chatContainer.onResume();
            updateFeedViewportActive(viewportFullyVisible);
        }
        if (!uiResumedHeld) {
            uiResumedHeld = true;
            FeedController.getInstance(currentAccount).setUiResumed(true);
        }
        if (hasMainTabs && fragmentView != null && lastWindowInsets != null) {
            ViewCompat.dispatchApplyWindowInsets(fragmentView, lastWindowInsets);
        }
        reattachCurrentFeedVideoTexture();
        syncRecommendationsMode();
        boolean categorySwitched = applyCategoryChanges();
        int generation = FeedConfig.getInstance(currentAccount).getGeneration();
        if (categorySwitched) {
            lastConfigGeneration = generation;
        } else if (generation != lastConfigGeneration) {
            lastConfigGeneration = generation;
            if (chatContainer != null && chatContainer.chatActivity != null) {
                chatContainer.chatActivity.applyFeedConfigChange();
            }
        } else if (resumedOnce && chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.reconcileFeedList();
            chatContainer.chatActivity.refreshFeedUnreadDivider();
            if (!FeedController.getInstance(currentAccount).getMessages().isEmpty()) {
                chatContainer.chatActivity.loadNewerFeed(true);
            }
        }
        resumedOnce = true;
        updateModeUi(false);
        updateFeedTranslateActionBarItem();
        maybeShowInterestsPrompt();
    }

    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        viewportFullyVisible = true;
        updateMainTabsVisibility();
        updateFeedViewportActive(true);
        reattachCurrentFeedVideoTexture();
        maybeShowInterestsPrompt();
    }

    @Override
    public void onBecomeFullyHidden() {
        viewportFullyVisible = false;
        updateFeedViewportActive(false);
        if (hasMainTabs && isLeavingForAnotherTab()) {
            closeSearchField();
            if (modeMenu != null) {
                modeMenu.close(null);
            }
        }
        super.onBecomeFullyHidden();
    }

    @Override
    public void onTransitionAnimationStart(boolean isOpen, boolean backward) {
        if (hasMainTabs) {
            viewportFullyVisible = false;
            updateFeedViewportActive(false);
            if (!isOpen && searchItem != null && searchItem.isSearchFieldVisible() && isLeavingForAnotherTab()) {
                AndroidUtilities.hideKeyboard(searchItem.getSearchField());
            }
        }
        super.onTransitionAnimationStart(isOpen, backward);
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (hasMainTabs) {
            viewportFullyVisible = isOpen;
            updateFeedViewportActive(isOpen);
        }
    }

    @Override
    public void onParentBecomeFullyVisible() {
        reattachCurrentFeedVideoTexture();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (chatContainer != null) {
            updateFeedViewportActive(false);
            chatContainer.onPause();
        }
        if (uiResumedHeld) {
            uiResumedHeld = false;
            FeedController.getInstance(currentAccount).setUiResumed(false);
        }
    }

    private void updateFeedViewportActive(boolean active) {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.setFeedViewportActive(active);
        }
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        if (categoryTabs != null && categoryTabs.isTouchInside(ev)) {
            return false;
        }
        if (chatContainer != null && chatContainer.chatActivity != null
                && chatContainer.chatActivity.getActionBar() != null
                && chatContainer.chatActivity.getActionBar().isActionModeShowed()) {
            return false;
        }
        return true;
    }

    @Override
    public boolean isLightStatusBar() {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            return chatContainer.chatActivity.isLightStatusBar();
        }
        return !Theme.isCurrentThemeDark();
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public boolean drawEdgeNavigationBar() {
        return false;
    }

    private void reattachCurrentFeedVideoTexture() {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.reattachCurrentFeedVideoTexture();
        }
    }

    private void setupChatActionBar() {
        if (chatContainer == null || chatContainer.chatActivity == null) {
            return;
        }
        ActionBar chatActionBar = chatContainer.chatActivity.getActionBar();
        if (chatActionBar == null) {
            return;
        }
        ActionBarMenu menu = chatActionBar.createMenu();
        if (menu.getItem(feed_translate) == null) {
            ActionBarMenuItem item = menu.addItem(feed_translate, R.drawable.msg_translate, chatContainer.chatActivity.themeDelegate);
            item.setContentDescription(LocaleController.getString(R.string.TranslateMessage));
            item.setVisibility(View.GONE);
        }
        if (menu.getItem(feed_mark_read) == null) {
            ActionBarMenuItem markReadItem = menu.addItem(feed_mark_read, R.drawable.msg_markread, chatContainer.chatActivity.themeDelegate);
            markReadItem.setContentDescription(LocaleController.getString(R.string.MarkAllAsRead));
        }
        if (menu.getItem(feed_settings) == null) {
            ActionBarMenuItem feedSettingsItem = menu.addItem(feed_settings, R.drawable.msg_settings, chatContainer.chatActivity.themeDelegate);
            feedSettingsItem.setContentDescription(LocaleController.getString(R.string.FeedSettings));
        }
        if (menu.getItem(feed_search) == null) {
            ActionBarMenuItem item = menu.addItem(feed_search, R.drawable.outline_header_search, chatContainer.chatActivity.themeDelegate);
            item.setIsSearchField(true);
            if (hasMainTabs) {
                chatActionBar.menuOccupyBack = true;
                item.setSearchPaddingStart(20);
            } else {
                item.setSearchPaddingStart(7);
            }
            item.setSearchFiltersStartOffset(9);
            item.setSearchFieldHint(LocaleController.getString(R.string.Search));
            item.setContentDescription(LocaleController.getString(R.string.Search));
            item.setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                @Override
                public void onSearchExpand() {
                    searchOpen = true;
                    ImageView clearButton = item.getSearchClearButton();
                    if (clearButton != null) {
                        clearButton.setOnClickListener(v -> closeSearchField());
                    }
                    setHeaderTitleVisible(false);
                    updateHeaderButtons(false);
                }

                @Override
                public boolean forceShowClear() {
                    return true;
                }

                @Override
                public void onSearchCollapse() {
                    searchOpen = false;
                    setHeaderTitleVisible(true);
                    applySearchQuery(null);
                    updateHeaderButtons(false);
                }

                @Override
                public void onTextChanged(EditText editText) {
                    scheduleSearch(editText.getText().toString());
                }

                @Override
                public void onSearchPressed(EditText editText) {
                    applySearchQuery(editText.getText().toString());
                }
            });
        }
        if (menu.getItem(feed_other) == null) {
            ActionBarMenuItem item = menu.addItem(feed_other, R.drawable.ic_ab_other, chatContainer.chatActivity.themeDelegate);
            item.setSubMenuOverlayProvider(chatContainer.chatActivity::getSimpleMenuOverlay);
            item.setContentDescription(LocaleController.getString(R.string.AccDescrMoreOptions));
            item.addSubItem(feed_refresh, R.drawable.msg_retry, LocaleController.getString(R.string.Refresh));
            item.addSubItem(feed_interests, R.drawable.msg_customize, LocaleController.getString(R.string.FeedInterests));
            item.addSubItem(feed_other_settings, R.drawable.msg_settings, LocaleController.getString(R.string.FeedSettings));
        }
        markReadItem = menu.getItem(feed_mark_read);
        settingsItem = menu.getItem(feed_settings);
        searchItem = menu.getItem(feed_search);
        otherItem = menu.getItem(feed_other);
        translateItem = menu.getItem(feed_translate);
        updateHeaderButtons(false);
        updateHeaderAvatarLayout();
        ActionBar.ActionBarMenuOnItemClick chatClickListener = chatActionBar.getActionBarMenuOnItemClick();
        chatActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1 && hasMainTabs && !chatActionBar.isActionModeShowed()) {
                    return;
                }
                if (id == feed_translate) {
                    TranslateController translateController = MessagesController.getInstance(currentAccount).getTranslateController();
                    translateController.setHideTranslateDialog(FeedTranslationHelper.FEED_DIALOG_ID, false, true);
                    if (!translateController.toggleTranslatingDialog(FeedTranslationHelper.FEED_DIALOG_ID, true)) {
                        if (chatContainer != null && chatContainer.chatActivity != null) {
                            chatContainer.chatActivity.updateTopPanel(true);
                        }
                    }
                    updateFeedTranslateActionBarItem();
                    return;
                }
                if (id == feed_mark_read) {
                    showMarkAllReadDialog();
                    return;
                }
                if (id == feed_settings || id == feed_other_settings) {
                    presentFragment(new FeedChannelsActivity());
                    return;
                }
                if (id == feed_interests) {
                    showInterestsSheet();
                    return;
                }
                if (id == feed_refresh) {
                    ChatActivity chatActivity = getChatActivity();
                    if (chatActivity != null && FeedController.getInstance(currentAccount).isShowingRecommendations()) {
                        chatActivity.reloadFeed();
                    }
                    return;
                }
                if (chatClickListener != null) {
                    chatClickListener.onItemClick(id);
                }
            }

            @Override
            public boolean canOpenMenu() {
                return chatClickListener == null || chatClickListener.canOpenMenu();
            }
        });
        updateFeedTranslateActionBarItem();
    }

    private void updateFeedTranslateActionBarItem() {
        if (translateItem == null || headerButtonsAnimator != null) {
            return;
        }
        TranslateController translateController = MessagesController.getInstance(currentAccount).getTranslateController();
        boolean visible = !searchOpen
                && translateController.isTranslateDialogHidden(FeedTranslationHelper.FEED_DIALOG_ID)
                && translateController.isDialogTranslatable(FeedTranslationHelper.FEED_DIALOG_ID);
        translateItem.setVisibility(visible ? View.VISIBLE : View.GONE);
        updateHeaderAvatarLayout();
    }

    private void applyFloatingWindowLayout() {
        if (getParentLayout() == null || !getParentLayout().isLayersLayout()) {
            return;
        }
        if (chatContainer == null || chatContainer.chatActivity == null) {
            return;
        }
        ChatActivity chatActivity = chatContainer.chatActivity;
        if (chatActivity.getActionBar() != null) {
            chatActivity.getActionBar().setOccupyStatusBar(false);
        }
        if (chatActivity.avatarContainer != null) {
            chatActivity.avatarContainer.setOccupyStatusBar(false);
        }
        if (chatActivity.contentView != null) {
            chatActivity.contentView.setOccupyStatusBar(false);
        }
    }

    private int getVisibleHeaderButtonCount() {
        if (searchOpen) {
            return 0;
        }
        boolean recommendations = FeedController.getInstance(currentAccount).isRecommendationsMode();
        int count = recommendations
                ? (searchItem != null ? 1 : 0) + (otherItem != null ? 1 : 0)
                : (markReadItem != null ? 1 : 0) + (settingsItem != null ? 1 : 0);
        if (translateItem != null) {
            TranslateController translateController = MessagesController.getInstance(currentAccount).getTranslateController();
            if (translateController.isTranslateDialogHidden(FeedTranslationHelper.FEED_DIALOG_ID)
                    && translateController.isDialogTranslatable(FeedTranslationHelper.FEED_DIALOG_ID)) {
                count++;
            }
        }
        return count;
    }

    private void updateHeaderAvatarLayout() {
        if (chatContainer == null || chatContainer.chatActivity == null || chatContainer.chatActivity.avatarContainer == null) {
            return;
        }
        var layoutParams = chatContainer.chatActivity.avatarContainer.getLayoutParams();
        if (!(layoutParams instanceof ViewGroup.MarginLayoutParams marginLayoutParams)) {
            return;
        }
        boolean changed = false;
        if (hasMainTabs) {
            int leftMargin = dp(ExteraConfig.getNewChatHeaderStyle() ? 12 : 0) + headerAvatarShift;
            if (marginLayoutParams.leftMargin != leftMargin) {
                marginLayoutParams.leftMargin = leftMargin;
                changed = true;
            }
        }
        int visibleButtons = getVisibleHeaderButtonCount();
        if (visibleButtons > 0) {
            int rightMargin = dp(52 + (visibleButtons - 1) * 40);
            if (marginLayoutParams.rightMargin != rightMargin) {
                marginLayoutParams.rightMargin = rightMargin;
                changed = true;
            }
        }
        if (changed) {
            chatContainer.chatActivity.avatarContainer.setLayoutParams(marginLayoutParams);
        }
    }

    private void setupCategoryTabs() {
        if (chatContainer == null || chatContainer.chatActivity == null || chatContainer.chatActivity.hashtagSearchTabs == null) {
            return;
        }
        ChatSearchTabs host = chatContainer.chatActivity.hashtagSearchTabs;
        categoryTabs = new FeedCategoryTabsView(chatContainer.getContext(), this, currentAccount, chatContainer.chatActivity.getResourceProvider(), new FeedCategoryTabsView.Delegate() {
            @Override
            public void onCategorySelected(int categoryId) {
                switchCategoryAnimated(categoryId);
            }

            @Override
            public void onCreateCategory() {
                presentFragment(new FeedCategoryEditActivity(0, true));
            }

            @Override
            public void onEditCategory(FeedConfig.Category category) {
                presentFragment(new FeedCategoryEditActivity(category.getId(), false));
            }

            @Override
            public void onHideCategory(FeedConfig.Category category) {
                hideCategory(category);
            }

            @Override
            public void onDeleteCategory(FeedConfig.Category category) {
                FeedCategoryEditActivity.showDeleteDialog(FeedActivity.this, category, FeedActivity.this::onCategoryRemoved);
            }
        });
        categoryTabs.attachTo(host);
        lastCategoriesVersion = FeedConfig.getInstance(currentAccount).getCategoriesVersion();
        host.show(shouldShowCategoryTabs(), false);
        if (hasMainTabs) {
            categoryTabs.addOnLayoutChangeListener(headerAlignmentListener);
            if (chatContainer.chatActivity.avatarContainer != null) {
                chatContainer.chatActivity.avatarContainer.addOnLayoutChangeListener(headerAlignmentListener);
            }
        }
    }

    private void updateHeaderAvatarAlignment() {
        if (!hasMainTabs || chatContainer == null || chatContainer.chatActivity == null || chatContainer.chatActivity.avatarContainer == null) {
            return;
        }
        View avatar = chatContainer.chatActivity.avatarContainer.getAvatarImageView();
        View host = chatContainer.chatActivity.hashtagSearchTabs;
        int shift = 0;
        if (!LocaleController.isRTL && categoryTabs != null && categoryTabs.hasCategories() && host != null && categoryTabs.getWidth() > 0 && avatar.getWidth() > 0) {
            host.getLocationInWindow(headerLocation);
            int stripLeft = headerLocation[0] + categoryTabs.getLeft();
            avatar.getLocationInWindow(headerLocation);
            shift = headerAvatarShift + stripLeft - headerLocation[0];
        }
        if (shift != headerAvatarShift) {
            headerAvatarShift = shift;
            updateHeaderAvatarLayout();
        }
    }

    private boolean applyCategoryChanges() {
        FeedConfig config = FeedConfig.getInstance(currentAccount);
        if (categoryTabs != null && lastCategoriesVersion != config.getCategoriesVersion()) {
            lastCategoriesVersion = config.getCategoriesVersion();
            categoryTabs.update();
            ChatSearchTabs host = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.hashtagSearchTabs : null;
            if (host != null && host.isShown() != shouldShowCategoryTabs()) {
                host.show(shouldShowCategoryTabs());
            }
            updateHeaderAvatarAlignment();
        }
        if (config.getSelectedCategoryId() != lastSelectedCategoryId) {
            onCategorySwitched();
            return true;
        }
        return false;
    }

    private void onCategorySwitched() {
        FeedConfig config = FeedConfig.getInstance(currentAccount);
        int previousCategoryId = lastSelectedCategoryId;
        lastSelectedCategoryId = config.getSelectedCategoryId();
        lastConfigGeneration = config.getGeneration();
        if (categoryTabs != null) {
            lastCategoriesVersion = config.getCategoriesVersion();
            categoryTabs.update();
        }
        if (chatContainer != null && chatContainer.chatActivity != null) {
            ChatActivity chatActivity = chatContainer.chatActivity;
            if (chatActivity.getActionBar() != null && chatActivity.getActionBar().isActionModeShowed()) {
                chatActivity.clearSelectionMode();
            }
            chatActivity.switchFeedTimeline(previousCategoryId);
        } else {
            FeedController.getInstance(currentAccount).activateSelectedTimeline();
        }
        updateFeedSubtitle();
        updateFeedTranslateActionBarItem();
    }

    private void hideCategory(FeedConfig.Category category) {
        FeedConfig config = FeedConfig.getInstance(currentAccount);
        boolean wasSelected = config.getSelectedCategoryId() == category.getId();
        if (!config.setCategoryHidden(category.getId(), true)) {
            return;
        }
        FeedController.getInstance(currentAccount).notifyCategoriesChanged();
        onCategoryRemoved();
        BulletinFactory.of(this).createSimpleBulletin(R.raw.caption_hide, AndroidUtilities.replaceTags(LocaleController.formatString(R.string.FeedCategoryHiddenInfo, category.getTitle())), LocaleController.getString(R.string.Undo), () -> {
            if (!config.setCategoryHidden(category.getId(), false)) {
                return;
            }
            FeedController.getInstance(currentAccount).notifyCategoriesChanged();
            applyCategoryChanges();
            if (wasSelected) {
                switchCategoryAnimated(category.getId());
            }
        }).show();
    }

    private void onCategoryRemoved() {
        int selectedCategoryId = FeedConfig.getInstance(currentAccount).getSelectedCategoryId();
        if (selectedCategoryId != lastSelectedCategoryId) {
            switchCategoryAnimated(selectedCategoryId);
        } else {
            applyCategoryChanges();
        }
    }

    private void switchCategoryAnimated(int categoryId) {
        if (categoryTabs != null) {
            categoryTabs.setSelectedCategory(categoryId);
        }
        View listView = getFeedListView();
        if (listView == null || !viewportFullyVisible) {
            pendingCategoryId = NO_PENDING_CATEGORY;
            FeedController.getInstance(currentAccount).selectCategory(categoryId);
            applyCategoryChanges();
            return;
        }
        boolean fadingOut = pendingCategoryId != NO_PENDING_CATEGORY;
        pendingCategoryId = categoryId;
        if (fadingOut) {
            return;
        }
        animateFeedOut(listView, -getTransitionDirection(lastSelectedCategoryId, categoryId) * dp(24), this::applyPendingCategory);
    }

    private void animateFeedOut(View listView, float toTranslation, Runnable onEnd) {
        if (categoryTransitionAnimator != null) {
            categoryTransitionAnimator.cancel();
        }
        final float fromAlpha = listView.getAlpha();
        final float fromTranslation = listView.getTranslationX();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            setFeedContentTransform(listView, AndroidUtilities.lerp(fromAlpha, 0f, t), AndroidUtilities.lerp(fromTranslation, toTranslation, t));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (categoryTransitionAnimator == animation) {
                    categoryTransitionAnimator = null;
                    onEnd.run();
                }
            }
        });
        animator.setDuration((long) (CATEGORY_FADE_OUT_MS * fromAlpha));
        animator.setInterpolator(CubicBezierInterpolator.EASE_IN);
        categoryTransitionAnimator = animator;
        animator.start();
    }

    private void animateFeedIn(View listView, float fromTranslation) {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            setFeedContentTransform(listView, t, fromTranslation * (1f - t));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (categoryTransitionAnimator == animation) {
                    categoryTransitionAnimator = null;
                }
            }
        });
        animator.setDuration(CATEGORY_FADE_IN_MS);
        animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        categoryTransitionAnimator = animator;
        animator.start();
    }

    private void applyPendingCategory() {
        int categoryId = pendingCategoryId;
        int previousCategoryId = lastSelectedCategoryId;
        pendingCategoryId = NO_PENDING_CATEGORY;
        if (categoryId != NO_PENDING_CATEGORY) {
            FeedController.getInstance(currentAccount).selectCategory(categoryId);
        }
        if (!applyCategoryChanges() && categoryTabs != null) {
            categoryTabs.update();
        }
        View listView = getFeedListView();
        if (listView == null) {
            return;
        }
        final float fromTranslation = lastSelectedCategoryId == previousCategoryId
                ? listView.getTranslationX()
                : getTransitionDirection(previousCategoryId, lastSelectedCategoryId) * dp(24);
        animateFeedIn(listView, fromTranslation);
    }

    private boolean shouldShowCategoryTabs() {
        return categoryTabs != null && categoryTabs.hasCategories() && !FeedController.getInstance(currentAccount).isRecommendationsMode();
    }

    private void showModeMenu() {
        ChatActivity chatActivity = getChatActivity();
        if (chatActivity == null || chatActivity.avatarContainer == null || !(fragmentView instanceof FrameLayout) || modeMenu != null) {
            return;
        }
        boolean recommendations = FeedController.getInstance(currentAccount).isRecommendationsMode();
        if (!recommendations && !FeedRecommendations.getInstance(currentAccount).isAvailable()) {
            return;
        }
        Context context = fragmentView.getContext();
        GiftMarketMorphMenu menu = new GiftMarketMorphMenu(context, chatActivity.avatarContainer.getAvatarImageView(), chatActivity.getResourceProvider(), this::drawModeMenuBackdrop);
        menu.setMinWidth(220).setAnchorFill(0).setKeepAnchorBackground(true);
        int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, chatActivity.getResourceProvider());
        menu.addRow(DictationController.makeCheckRow(context, LocaleController.getString(R.string.FeedMyChannels), textColor, !recommendations), 44, () -> switchModeAnimated(false));
        menu.addRow(DictationController.makeCheckRow(context, LocaleController.getString(R.string.FeedRecommendations), textColor, recommendations), 44, () -> switchModeAnimated(true));
        menu.setOnClosed(() -> {
            if (modeMenu == menu) {
                modeMenu = null;
            }
        });
        menu.setFocusableInTouchMode(true);
        menu.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                menu.close(null);
            }
            return true;
        });
        ((FrameLayout) fragmentView).addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        modeMenu = menu;
        menu.requestFocus();
        menu.open();
    }

    private void drawModeMenuBackdrop(Canvas canvas) {
        if (chatContainer == null || fragmentView == null) {
            return;
        }
        chatContainer.getLocationInWindow(backdropLocation);
        fragmentView.getLocationInWindow(rootLocation);
        canvas.save();
        canvas.translate(backdropLocation[0] - rootLocation[0], backdropLocation[1] - rootLocation[1]);
        chatContainer.draw(canvas);
        canvas.restore();
    }

    private boolean isLeavingForAnotherTab() {
        return getParentLayout() != null && getParentLayout().getLastFragment() instanceof MainTabsActivity;
    }

    private void switchModeAnimated(boolean recommendations) {
        if (FeedController.getInstance(currentAccount).isRecommendationsMode() == recommendations) {
            return;
        }
        FeedController.getInstance(currentAccount).saveRecommendationsMode(recommendations);
        closeSearchField();
        View listView = getFeedListView();
        if (listView == null || !viewportFullyVisible) {
            cancelCategoryTransition();
            applyRecommendationsMode(recommendations);
            return;
        }
        cancelCategoryTransition();
        final float translation = (recommendations ? 1 : -1) * dp(24);
        animateFeedOut(listView, -translation, () -> {
            applyRecommendationsMode(recommendations);
            View currentListView = getFeedListView();
            if (currentListView != null) {
                animateFeedIn(currentListView, translation);
            }
        });
    }

    private void applyRecommendationsMode(boolean recommendations) {
        FeedController controller = FeedController.getInstance(currentAccount);
        int previousTimelineId = controller.getActiveTimelineId();
        controller.setRecommendationsMode(recommendations);
        recommendationsShown = recommendations;
        switchTimeline(previousTimelineId);
        updateModeUi(viewportFullyVisible);
        maybeShowInterestsPrompt();
    }

    private void syncRecommendationsMode() {
        FeedController controller = FeedController.getInstance(currentAccount);
        if (controller.isRecommendationsMode() && !FeedRecommendations.getInstance(currentAccount).isAvailable()) {
            closeSearchField();
            applyRecommendationsMode(false);
        } else if (controller.isRecommendationsMode() != recommendationsShown) {
            recommendationsShown = controller.isRecommendationsMode();
            switchTimeline(controller.getActiveTimelineId());
        }
    }

    private void switchTimeline(int previousTimelineId) {
        ChatActivity chatActivity = getChatActivity();
        if (chatActivity == null) {
            FeedController.getInstance(currentAccount).activateSelectedTimeline();
            return;
        }
        if (chatActivity.getActionBar() != null && chatActivity.getActionBar().isActionModeShowed()) {
            chatActivity.clearSelectionMode();
        }
        chatActivity.switchFeedTimeline(previousTimelineId);
    }

    private void updateModeUi(boolean animated) {
        updateHeaderButtons(animated);
        setupChatTitle(animated);
        ChatSearchTabs host = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.hashtagSearchTabs : null;
        if (host != null && categoryTabs != null && host.isShown() != shouldShowCategoryTabs()) {
            host.show(shouldShowCategoryTabs());
        }
    }

    private void updateHeaderButtons(boolean animated) {
        boolean recommendations = FeedController.getInstance(currentAccount).isRecommendationsMode();
        boolean searching = searchOpen;
        ArrayList<View> hide = new ArrayList<>();
        ArrayList<View> show = new ArrayList<>();
        collectHeaderButton(markReadItem, !recommendations, hide, show);
        collectHeaderButton(settingsItem, !recommendations, hide, show);
        collectHeaderButton(searchItem, recommendations && !searching, hide, show);
        collectHeaderButton(otherItem, recommendations && !searching, hide, show);
        TranslateController translateController = MessagesController.getInstance(currentAccount).getTranslateController();
        boolean showTranslate = !searching
                && translateController.isTranslateDialogHidden(FeedTranslationHelper.FEED_DIALOG_ID)
                && translateController.isDialogTranslatable(FeedTranslationHelper.FEED_DIALOG_ID);
        collectHeaderButton(translateItem, showTranslate, hide, show);
        updateHeaderAvatarLayout();
        if (headerButtonsAnimator != null) {
            ValueAnimator animator = headerButtonsAnimator;
            headerButtonsAnimator = null;
            animator.cancel();
        }
        if (!animated || hide.isEmpty() && show.isEmpty()) {
            for (View view : hide) {
                setHeaderButtonState(view, 1f);
                view.setVisibility(View.GONE);
            }
            for (View view : show) {
                setHeaderButtonState(view, 1f);
                view.setVisibility(View.VISIBLE);
            }
            return;
        }
        final float split = .35f;
        final boolean[] swapped = new boolean[1];
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.addUpdateListener(a -> {
            float value = (float) a.getAnimatedValue();
            if (value < split) {
                float t = CubicBezierInterpolator.EASE_IN.getInterpolation(value / split);
                for (View view : hide) {
                    setHeaderButtonState(view, 1f - t);
                }
                return;
            }
            if (!swapped[0]) {
                swapped[0] = true;
                for (View view : hide) {
                    view.setVisibility(View.GONE);
                    setHeaderButtonState(view, 1f);
                }
                for (View view : show) {
                    setHeaderButtonState(view, 0f);
                    view.setVisibility(View.VISIBLE);
                }
            }
            float t = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation((value - split) / (1f - split));
            for (View view : show) {
                setHeaderButtonState(view, t);
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (headerButtonsAnimator != animation) {
                    return;
                }
                headerButtonsAnimator = null;
                for (View view : hide) {
                    view.setVisibility(View.GONE);
                    setHeaderButtonState(view, 1f);
                }
                for (View view : show) {
                    view.setVisibility(View.VISIBLE);
                    setHeaderButtonState(view, 1f);
                }
                updateFeedTranslateActionBarItem();
            }
        });
        animator.setDuration(340);
        headerButtonsAnimator = animator;
        animator.start();
    }

    private static void collectHeaderButton(View view, boolean visible, ArrayList<View> hide, ArrayList<View> show) {
        if (view == null) {
            return;
        }
        boolean shown = view.getVisibility() == View.VISIBLE;
        if (visible && !shown) {
            show.add(view);
        } else if (!visible && shown) {
            hide.add(view);
        }
    }

    private static void setHeaderButtonState(View view, float progress) {
        view.setAlpha(progress);
        view.setScaleX(.6f + .4f * progress);
        view.setScaleY(.6f + .4f * progress);
    }

    private void setHeaderTitleVisible(boolean visible) {
        View avatarContainer = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.avatarContainer : null;
        if (avatarContainer == null) {
            return;
        }
        avatarContainer.animate().cancel();
        if (visible) {
            avatarContainer.setVisibility(View.VISIBLE);
        }
        avatarContainer.animate().alpha(visible ? 1f : 0f).setDuration(150).withEndAction(visible ? null : () -> avatarContainer.setVisibility(View.INVISIBLE)).start();
    }

    private void closeSearchField() {
        if (searchRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(searchRunnable);
            searchRunnable = null;
        }
        ActionBar chatActionBar = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.getActionBar() : null;
        if (chatActionBar != null && chatActionBar.isSearchFieldVisible()) {
            chatActionBar.closeSearchField();
        }
    }

    private void scheduleSearch(String query) {
        if (searchRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(searchRunnable);
            searchRunnable = null;
        }
        if (TextUtils.isEmpty(query.trim())) {
            applySearchQuery(null);
            return;
        }
        searchRunnable = () -> {
            searchRunnable = null;
            applySearchQuery(query);
        };
        AndroidUtilities.runOnUIThread(searchRunnable, SEARCH_DELAY_MS);
    }

    private void applySearchQuery(String query) {
        if (searchRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(searchRunnable);
            searchRunnable = null;
        }
        FeedController controller = FeedController.getInstance(currentAccount);
        if (!controller.isRecommendationsMode()) {
            return;
        }
        int previousTimelineId = controller.getActiveTimelineId();
        if (controller.setRecommendationsQuery(query)) {
            switchTimeline(previousTimelineId);
        }
    }

    private void showInterestsSheet() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(new FeedInterestsSheet(this, this::onInterestsSaved));
    }

    private void onInterestsSaved() {
        ChatActivity chatActivity = getChatActivity();
        if (chatActivity != null && FeedController.getInstance(currentAccount).getActiveTimelineId() == FeedController.RECOMMENDATIONS_TIMELINE) {
            chatActivity.reloadFeed();
        }
    }

    private void maybeShowInterestsPrompt() {
        if (!viewportFullyVisible || isPaused() || getParentActivity() == null || !FeedController.getInstance(currentAccount).isRecommendationsMode()) {
            return;
        }
        FeedRecommendations recommendations = FeedRecommendations.getInstance(currentAccount);
        if (!recommendations.consumeInterestsPrompt()) {
            return;
        }
        recommendations.loadInterests(loaded -> {
            if (loaded && recommendations.getSelectedInterests().isEmpty() && fragmentView != null && viewportFullyVisible && !isPaused()
                    && FeedController.getInstance(currentAccount).isRecommendationsMode()) {
                showInterestsSheet();
            }
        });
    }

    private void cancelCategoryTransition() {
        pendingCategoryId = NO_PENDING_CATEGORY;
        if (categoryTransitionAnimator != null) {
            ValueAnimator animator = categoryTransitionAnimator;
            categoryTransitionAnimator = null;
            animator.cancel();
        }
        View listView = getFeedListView();
        if (listView != null) {
            setFeedContentTransform(listView, 1f, 0f);
        }
    }

    private void setFeedContentTransform(View listView, float alpha, float translationX) {
        listView.setAlpha(alpha);
        listView.setTranslationX(translationX);
        View emptyView = chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.getFeedEmptyView() : null;
        if (emptyView != null) {
            emptyView.setAlpha(alpha);
            emptyView.setTranslationX(translationX);
        }
    }

    private View getFeedListView() {
        return chatContainer != null && chatContainer.chatActivity != null ? chatContainer.chatActivity.getChatListView() : null;
    }

    private int getTransitionDirection(int fromCategoryId, int toCategoryId) {
        return getCategoryOrder(toCategoryId) >= getCategoryOrder(fromCategoryId) ? 1 : -1;
    }

    private int getCategoryOrder(int categoryId) {
        List<FeedConfig.Category> categories = FeedConfig.getInstance(currentAccount).getCategories();
        for (int i = 0; i < categories.size(); i++) {
            if (categories.get(i).getId() == categoryId) {
                return i + 1;
            }
        }
        return 0;
    }

    private void showMarkAllReadDialog() {
        if (getParentActivity() == null) {
            return;
        }
        var builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.MarkAllAsRead));
        builder.setMessage(LocaleController.getString(R.string.FeedMarkAllReadConfirm));
        builder.setPositiveButton(LocaleController.getString(R.string.MarkAsRead), (dialog, which) -> {
            markAllRead();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.FeedMarkAllReadDone)).show();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    public void markAllRead() {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.markFeedAsRead();
        } else {
            FeedController.getInstance(currentAccount).markAllRead();
        }
    }

    @Override
    public void onParentScrollToTop() {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.onPageDownClicked(false);
        }
    }

    private void setupChatTitle(boolean animated) {
        if (chatContainer == null || chatContainer.chatActivity == null || chatContainer.chatActivity.avatarContainer == null) {
            return;
        }
        boolean recommendations = FeedController.getInstance(currentAccount).isRecommendationsMode();
        boolean titleChanged = titleRecommendations == null || titleRecommendations != recommendations;
        titleRecommendations = recommendations;
        CharSequence title = LocaleController.getString(recommendations ? R.string.FeedRecommendations : R.string.Feed);
        boolean showArrow = recommendations || FeedRecommendations.getInstance(currentAccount).isAvailable();
        if (titleChanged || titleOverlayEnd == null) {
            setHeaderTitle(title, showArrow, animated && titleChanged);
        }
        chatContainer.chatActivity.avatarContainer.setFeedAvatar();
        chatContainer.chatActivity.avatarContainer.setOnClickListener(v -> showModeMenu());
        chatContainer.chatActivity.avatarContainer.getAvatarImageView().setOnClickListener(v -> showModeMenu());
        updateFeedSubtitle();
        updateFeedTranslateActionBarItem();
    }

    private CharSequence buildOverlayTitle(CharSequence title) {
        SpannableStringBuilder text = new SpannableStringBuilder(title).append(" \uFFFC");
        ColoredImageSpan arrow = new ColoredImageSpan(getContext(), R.drawable.news_menu_arrow, ColoredImageSpan.ALIGN_CENTER);
        arrow.setSize(dp(18));
        text.setSpan(arrow, text.length() - 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private Drawable getModeArrowDrawable(SimpleTextView titleView) {
        if (modeArrowDrawable == null) {
            Context context = getContext();
            if (context == null) {
                return null;
            }
            Drawable raw = ContextCompat.getDrawable(context, R.drawable.news_menu_arrow);
            if (raw == null) {
                return null;
            }
            Drawable arrow = raw.mutate();
            ThemeBind.drawableColorFilter(titleView, arrow, Theme.key_actionBarDefaultTitle, chatContainer.chatActivity.getResourceProvider(), PorterDuff.Mode.SRC_IN);
            modeArrowDrawable = new AnimatedEmojiDrawable.WrapSizeDrawable(arrow, dp(18), dp(18));
        }
        return modeArrowDrawable;
    }

    private void setHeaderTitle(CharSequence title, boolean showArrow, boolean animated) {
        ChatAvatarContainer avatarContainer = chatContainer.chatActivity.avatarContainer;
        SimpleTextView titleView = avatarContainer.getTitleTextView();
        if (titleOverlayEnd != null) {
            AndroidUtilities.cancelRunOnUIThread(titleOverlayEnd);
            titleOverlayEnd = null;
        }
        if (!animated || !(fragmentView instanceof FrameLayout) || titleView.getWidth() <= 0) {
            hideTitleOverlay(titleView);
            avatarContainer.setTitle(title);
            titleView.setRightDrawable(showArrow ? getModeArrowDrawable(titleView) : null);
            return;
        }
        if (titleOverlay == null) {
            titleOverlay = new AnimatedTextView(fragmentView.getContext(), true, true, true);
            titleOverlay.setAnimationProperties(.3f, 0, 320, CubicBezierInterpolator.EASE_OUT_QUINT);
            titleOverlay.setEllipsizeByGradient(true);
            titleOverlay.setIncludeFontPadding(false);
            titleOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ((FrameLayout) fragmentView).addView(titleOverlay, new FrameLayout.LayoutParams(0, 0));
        }
        if (titleOverlay.getVisibility() != View.VISIBLE) {
            titleOverlay.setTextSize(titleView.getTextPaint().getTextSize());
            titleOverlay.setTypeface(titleView.getTextPaint().getTypeface());
            titleOverlay.setTextColor(titleView.getTextPaint().getColor());
            titleOverlay.setPadding(titleView.getPaddingLeft(), titleView.getPaddingTop(), titleView.getPaddingRight(),
                    Math.max(0, titleView.getHeight() - titleView.getPaddingTop() - titleView.getTextHeight()));
            ViewGroup.LayoutParams params = titleOverlay.getLayoutParams();
            params.width = titleView.getWidth();
            params.height = titleView.getHeight();
            titleOverlay.setLayoutParams(params);
            titleView.getLocationInWindow(backdropLocation);
            fragmentView.getLocationInWindow(rootLocation);
            titleOverlay.setTranslationX(backdropLocation[0] - rootLocation[0]);
            titleOverlay.setTranslationY(backdropLocation[1] - rootLocation[1]);
            CharSequence prevTitle = titleView.getText();
            titleOverlay.setText(showArrow ? buildOverlayTitle(prevTitle) : prevTitle, false);
            titleOverlay.setVisibility(View.VISIBLE);
            titleView.setAlpha(0f);
        }
        titleOverlay.setText(showArrow ? buildOverlayTitle(title) : title, true);
        avatarContainer.setTitle(title);
        titleView.setRightDrawable(showArrow ? getModeArrowDrawable(titleView) : null);
        titleOverlayEnd = () -> {
            titleOverlayEnd = null;
            hideTitleOverlay(titleView);
        };
        AndroidUtilities.runOnUIThread(titleOverlayEnd, 360);
    }

    private void hideTitleOverlay(SimpleTextView titleView) {
        if (titleOverlay != null) {
            titleOverlay.setVisibility(View.GONE);
        }
        titleView.setAlpha(1f);
    }

    private void updateFeedSubtitle() {
        FeedController controller = FeedController.getInstance(currentAccount);
        if (controller.isRecommendationsMode()) {
            setFeedSubtitle(LocaleController.getString(R.string.NewsForYou));
            return;
        }
        setFeedSubtitle(controller.getIncludedChannelCount());
        controller.loadChannels((channels, includedCount, failed, configGeneration) -> {
            if (!controller.isRecommendationsMode()) {
                setFeedSubtitle(failed ? controller.getIncludedChannelCount() : includedCount);
            }
        });
    }

    private void setFeedSubtitle(int count) {
        setFeedSubtitle(count < 0
                ? LocaleController.getString(R.string.Loading)
                : LocaleController.formatPluralString("Channels", count));
    }

    private void setFeedSubtitle(CharSequence text) {
        if (chatContainer == null || chatContainer.chatActivity == null || chatContainer.chatActivity.avatarContainer == null) {
            return;
        }
        chatContainer.chatActivity.avatarContainer.setSubtitle(text);
        View subtitle = chatContainer.chatActivity.avatarContainer.getSubtitleTextView();
        if (subtitle != null) {
            subtitle.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public GlassSourceRenderNode getGlassSource() {
        if (chatContainer != null && chatContainer.chatActivity != null) {
            return chatContainer.chatActivity.getGlassSource();
        }
        return null;
    }

    @Override
    public GlassSourceRenderNode getFrostedGlassSource() {
        return getGlassSource();
    }

    private final RectF parentGlassPosition = new RectF();
    private Runnable parentGlassCaptured;

    @Override
    public void setParentGlass(@Nullable RectF position, @Nullable Runnable onCaptured) {
        if (position == null) {
            parentGlassPosition.setEmpty();
        } else {
            parentGlassPosition.set(position);
        }
        parentGlassCaptured = onCaptured;
        if (chatContainer != null && chatContainer.chatActivity != null) {
            chatContainer.chatActivity.setParentGlass(position, onCaptured);
        }
    }

    @Override
    public void setParentTabsGlassInvalidationCallback(Runnable callback) {
        parentTabsGlassInvalidationCallback = callback;
    }

    private void invalidateParentTabsGlass() {
        if (parentTabsGlassInvalidationCallback != null) {
            parentTabsGlassInvalidationCallback.run();
        }
    }
}