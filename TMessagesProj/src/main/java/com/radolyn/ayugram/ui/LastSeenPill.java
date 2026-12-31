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

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.exteragram.messenger.pillstack.core.PillStackConfig;
import com.exteragram.messenger.pillstack.core.PillType;
import com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity;
import com.exteragram.messenger.pillstack.ui.pills.BasePill;
import com.exteragram.messenger.utils.ui.MonetUtils;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.controllers.AyuGhostController;
import com.radolyn.ayugram.utils.AyuWorker;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.LaunchActivity;

import java.util.Calendar;
import java.util.Date;

@SuppressLint("ViewConstructor")
public class LastSeenPill extends BasePill implements NotificationCenter.NotificationCenterDelegate {

    private static final int STATUS_TEXT_SPACING_DP = 4;
    private static final long AUTO_REFRESH_INTERVAL_MS = 60_000L;
    private static final long STATUS_HIDE_DELAY_MS = 3_000L;
    private static final long STATUS_HIDE_POLL_MS = 16L;
    private static final long EXTERNAL_UPDATE_DELAY_MS = 250L;
    private static final long DIALOGS_UPDATE_DEBOUNCE_MS = 6_500L;
    private static final long[] dialogsLifecycleUpdatedAt = new long[UserConfig.MAX_ACCOUNT_COUNT];

    private final ImageView iconView;
    private final View textSpacer;
    private final AnimatedTextView textView;
    private final LinearLayout layout;

    private boolean statusExpanded;
    private boolean requestInFlight;
    private boolean waitingForWorkerFetch;
    private boolean pendingPersistentRequest;
    private final Runnable hideStatusRunnable;
    private final Runnable finishHideRunnable;
    private final Runnable externalUpdateRunnable;

    public LastSeenPill(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context, resourcesProvider);

        layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER);
        layout.setMinimumWidth(dp(48));
        layout.setPadding(dp(8), 0, dp(8), 0);
        addView(layout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 28, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)));

        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iconView.setImageResource(R.drawable.msg_view_file);
        layout.addView(iconView, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL, 0, 0, 0, 0));

        textSpacer = new View(context);
        layout.addView(textSpacer, LayoutHelper.createLinear(0, 0, Gravity.CENTER_VERTICAL));

        textView = new AnimatedTextView(context, true, true, true);
        textView.setTextSize(dp(13));
        textView.setTypeface(AndroidUtilities.bold());
        textView.setIncludeFontPadding(false);
        textView.adaptWidth = true;
        textView.setText("", false);
        textView.setVisibility(GONE);
        layout.addView(textView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        hideStatusRunnable = () -> hideStatusText(true);
        finishHideRunnable = new Runnable() {
            @Override
            public void run() {
                if (textView.isAnimating()) {
                    postDelayed(this, STATUS_HIDE_POLL_MS);
                    return;
                }
                if (!statusExpanded && TextUtils.isEmpty(textView.getText())) {
                    textView.setVisibility(GONE);
                }
            }
        };
        externalUpdateRunnable = () -> {
            if (isPeriodicOnlineEnabled()) {
                requestStatus(true);
            }
        };

        setLoadingTargetView(layout);
        updateColors();
        ScaleStateListAnimator.apply(layout);
    }

    @Override
    public long getRefreshInterval() {
        return isPeriodicOnlineEnabled() ? AUTO_REFRESH_INTERVAL_MS : 0;
    }

    @Override
    public int getPillId() {
        return PillType.LAST_SEEN.getId();
    }

    public static void markDialogsLifecycleRefresh(int accountId) {
        if (accountId < 0 || accountId >= dialogsLifecycleUpdatedAt.length) {
            return;
        }
        dialogsLifecycleUpdatedAt[accountId] = SystemClock.elapsedRealtime();
    }

    @Override
    public void onPillClicked() {
        if (loading || requestInFlight) {
            return;
        }

        if (isPeriodicOnlineEnabled()) {
            requestStatus(true);
            return;
        }

        if (statusExpanded || textView.isAnimating()) {
            return;
        }

        requestStatus(false);
    }

    @Override
    public void onUpdateData(boolean force) {
        if (!isPeriodicOnlineEnabled()) {
            hideStatusText(force);
            markDataUpdated();
            return;
        }

        if (TextUtils.isEmpty(textView.getText())) {
            showCachedStatus();
        }

        requestStatus(true);
    }

    private void requestStatus(boolean persistent) {
        if (requestInFlight || waitingForWorkerFetch) {
            return;
        }

        int account = getAccount();
        long clientUserId = UserConfig.getInstance(account).getClientUserId();
        if (clientUserId == 0) {
            return;
        }

        pendingPersistentRequest = persistent;
        waitingForWorkerFetch = true;
        ensureLoadingStarted();
        AyuWorker.requestLastSeenUpdate(account);
    }

    private void requestResolvedStatus() {
        if (!waitingForWorkerFetch && requestInFlight) {
            return;
        }

        int account = getAccount();
        long clientUserId = UserConfig.getInstance(account).getClientUserId();
        if (clientUserId == 0) {
            finishRequest(null);
            return;
        }

        waitingForWorkerFetch = false;
        requestInFlight = true;
        AyuGhostController.getInstance(account).refreshSelfLastOnline(true, this::finishRequest);
    }

    private void finishRequest(TLGen_User user) {
        boolean persistent = pendingPersistentRequest || isPeriodicOnlineEnabled();
        pendingPersistentRequest = false;
        waitingForWorkerFetch = false;
        requestInFlight = false;
        stopLoading();

        if (!isAttachedToWindow()) {
            return;
        }
        if (persistent && !isPeriodicOnlineEnabled()) {
            return;
        }

        String statusText = user != null ? getStatusText(user) : getCachedStatusText(getAccount());
        if (TextUtils.isEmpty(statusText)) {
            return;
        }

        showStatusText(statusText, persistent, true);
        if (persistent) {
            markDataUpdated();
        }
    }

    private void showStatusText(CharSequence statusText, boolean persistent, boolean animate) {
        removeCallbacks(hideStatusRunnable);
        removeCallbacks(finishHideRunnable);

        boolean shouldAnimate = animate && (!statusExpanded || textView.getVisibility() != VISIBLE || !TextUtils.equals(textView.getText(), statusText));
        statusExpanded = true;
        if (shouldAnimate) {
            animateSizeChange();
        }
        setTextSpacing(dp(STATUS_TEXT_SPACING_DP));
        textView.setVisibility(VISIBLE);
        textView.setText(statusText, animate);

        if (!persistent) {
            postDelayed(hideStatusRunnable, STATUS_HIDE_DELAY_MS);
        }
    }

    private void ensureLoadingStarted() {
        if (!loading) {
            startLoading();
        }
    }

    private void hideStatusText(boolean animate) {
        removeCallbacks(hideStatusRunnable);
        removeCallbacks(finishHideRunnable);

        if (!statusExpanded && textView.getVisibility() == GONE && TextUtils.isEmpty(textView.getText())) {
            return;
        }

        statusExpanded = false;
        if (animate) {
            animateSizeChange();
        }
        setTextSpacing(0);
        textView.setVisibility(VISIBLE);
        textView.setText("", animate);

        if (animate) {
            post(finishHideRunnable);
        } else {
            textView.setVisibility(GONE);
        }
    }

    private void setTextSpacing(int width) {
        LinearLayout.LayoutParams layoutParams = (LinearLayout.LayoutParams) textSpacer.getLayoutParams();
        if (layoutParams.width == width) {
            return;
        }
        layoutParams.width = width;
        textSpacer.setLayoutParams(layoutParams);
    }

    private int getAccount() {
        return UserConfig.selectedAccount;
    }

    private boolean isPeriodicOnlineEnabled() {
        return PillStackConfig.isLastSeenPeriodicOnlineEnabled(getAccount());
    }

    private boolean showCachedStatus() {
        String statusText = getCachedStatusText(getAccount());
        if (TextUtils.isEmpty(statusText)) {
            return false;
        }
        showStatusText(statusText, true, false);
        return true;
    }

    private String getCachedStatusText(int accountId) {
        TLGen_User user = AyuGhostController.getInstance(accountId).getLastKnownSelfOnlineUser();
        return user != null ? getStatusText(user) : null;
    }

    private boolean wasStatusUpdatedRecently(int accountId) {
        long updatedAt = AyuGhostController.getInstance(accountId).getSelfLastOnlineLoadedAt();
        return updatedAt > 0 && SystemClock.elapsedRealtime() - updatedAt < DIALOGS_UPDATE_DEBOUNCE_MS;
    }

    private static boolean hadRecentDialogsLifecycleRefresh(int accountId) {
        if (accountId < 0 || accountId >= dialogsLifecycleUpdatedAt.length) {
            return false;
        }
        return SystemClock.elapsedRealtime() - dialogsLifecycleUpdatedAt[accountId] < DIALOGS_UPDATE_DEBOUNCE_MS;
    }

    private boolean tryApplyDialogsLifecycleDebounceOnAttach() {
        int account = getAccount();
        if (!isPeriodicOnlineEnabled() || !hadRecentDialogsLifecycleRefresh(account) || !wasStatusUpdatedRecently(account)) {
            return false;
        }
        if (!showCachedStatus()) {
            return false;
        }
        markDataUpdated();
        return true;
    }

    private String getStatusText(TLGen_User user) {
        int currentTime = ConnectionsManager.getInstance(getAccount()).getCurrentTime();
        if (user.status instanceof TLGen_UserStatus_userStatusOnline && user.status.expires > currentTime) {
            return LocaleController.getString(R.string.Online);
        }
        return formatLastSeen(user);
    }

    private String formatLastSeen(TLGen_User user) {
        int lastSeen = 0;
        if (user.status instanceof TLGen_UserStatus_userStatusOffline || user.status instanceof TLGen_UserStatus_userStatusOnline) {
            lastSeen = user.status.expires;
        }

        if (lastSeen <= 0) {
            return LocaleController.getString(R.string.ALongTimeAgo);
        }

        long dateMillis = (long) lastSeen * 1000;
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(dateMillis);

        if (now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
                && now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) {
            return LocaleController.getInstance().getFormatterDay().format(new Date(dateMillis));
        }

        return LocaleController.formatDateTime(lastSeen, true);
    }

    @Override
    public boolean onPillLongClicked() {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment != null) {
            int account = getAccount();
            boolean periodicOnlineEnabled = PillStackConfig.isLastSeenPeriodicOnlineEnabled(account);
            ActionBarMenuSubItem autoUpdateItem = new ActionBarMenuSubItem(fragment.getContext(), false, false, fragment.getResourceProvider());
            autoUpdateItem.setTextAndIcon(LocaleController.getString(R.string.LastSeenPillAutoRefresh), R.drawable.menu_clear_recent);
            autoUpdateItem.setSubtext(LocaleController.getString(periodicOnlineEnabled ? R.string.PasswordOn : R.string.PasswordOff));
            var options = ItemOptions.makeOptions(fragment, this)
                    .add(autoUpdateItem)
                    .addGap()
                    .add(R.drawable.msg_retry, LocaleController.getString(R.string.Refresh), this::onPillClicked)
                    .add(R.drawable.msg_settings, LocaleController.getString(R.string.Settings), () -> fragment.presentFragment(new PillStackPreferencesActivity()))
                    .setDrawScrim(false)
                    .setDimAlpha(0)
                    .show();
            autoUpdateItem.setOnClickListener(v -> {
                PillStackConfig.setLastSeenPeriodicOnlineEnabled(account, !periodicOnlineEnabled);
                if (options != null) options.dismiss();
            });
            return true;
        }
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pillStackSettingsChanged);
        NotificationCenter.getGlobalInstance().addObserver(this, AyuConstants.LAST_SEEN_PILL_UPDATE);
        NotificationCenter.getGlobalInstance().addObserver(this, AyuConstants.LAST_SEEN_PILL_FETCH);

        boolean force = PillStackConfig.checkAndClearPendingUpdate(getPillId());
        if (tryApplyDialogsLifecycleDebounceOnAttach()) {
            return;
        }
        onUpdateData(force);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pillStackSettingsChanged);
        NotificationCenter.getGlobalInstance().removeObserver(this, AyuConstants.LAST_SEEN_PILL_UPDATE);
        NotificationCenter.getGlobalInstance().removeObserver(this, AyuConstants.LAST_SEEN_PILL_FETCH);
        removeCallbacks(hideStatusRunnable);
        removeCallbacks(finishHideRunnable);
        removeCallbacks(externalUpdateRunnable);
        statusExpanded = false;
        requestInFlight = false;
        waitingForWorkerFetch = false;
        pendingPersistentRequest = false;
        setTextSpacing(0);
        stopLoading();
        textView.cancelAnimation();
        textView.setText("", false);
        textView.setVisibility(GONE);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.pillStackSettingsChanged) {
            if (!PillStackConfig.shouldUpdatePill(args, getPillId())) {
                return;
            }
            PillStackConfig.checkAndClearPendingUpdate(getPillId());
            onUpdateData(true);
        } else if (id == AyuConstants.LAST_SEEN_PILL_UPDATE) {
            if (!isPeriodicOnlineEnabled() || args == null || args.length == 0 || !(args[0] instanceof Integer) || ((Integer) args[0]) != getAccount()) {
                return;
            }
            removeCallbacks(externalUpdateRunnable);
            boolean fromDialogsLifecycle = args.length > 1 && args[1] instanceof Boolean && (Boolean) args[1];
            if (fromDialogsLifecycle) {
                if (waitingForWorkerFetch || requestInFlight || loading) {
                    return;
                }
                if (wasStatusUpdatedRecently(getAccount()) && showCachedStatus()) {
                    return;
                }
            }
            postDelayed(externalUpdateRunnable, EXTERNAL_UPDATE_DELAY_MS);
        } else if (id == AyuConstants.LAST_SEEN_PILL_FETCH) {
            if (args == null || args.length == 0 || !(args[0] instanceof Integer) || ((Integer) args[0]) != getAccount()) {
                return;
            }
            if (waitingForWorkerFetch) {
                requestResolvedStatus();
            } else if (isPeriodicOnlineEnabled() && !requestInFlight) {
                pendingPersistentRequest = true;
                ensureLoadingStarted();
                requestResolvedStatus();
            }
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        if (loading) pressed = false;
        super.setPressed(pressed);
        layout.setPressed(pressed);
    }

    @Override
    public void drawableHotspotChanged(float x, float y) {
        if (loading) return;
        super.drawableHotspotChanged(x, y);
        layout.drawableHotspotChanged(x - layout.getLeft(), y - layout.getTop());
    }

    @Override
    public void updateColors() {
        int textColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText, 0.75f);
        int backgroundColor = Theme.isCurrentThemeDark() ? getThemedColor(MonetUtils.dialogsBackgroundKey()) : Theme.multAlpha(textColor, 0.09f);
        layout.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), backgroundColor, Theme.multAlpha(textColor, 0.1f)));
        textView.setTextColor(textColor);
        iconView.setColorFilter(new PorterDuffColorFilter(textColor, PorterDuff.Mode.MULTIPLY));
        updateLoadingColors();
    }
}
