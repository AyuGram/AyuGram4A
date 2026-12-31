/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.pillstack.ui.pills;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.text.format.DateUtils;
import android.util.SparseArray;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.exteragram.messenger.pillstack.core.PillStackConfig;
import com.exteragram.messenger.utils.ui.PopupUtils;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LoadingDrawable;

public abstract class BasePill extends FrameLayout {

    protected Theme.ResourcesProvider resourcesProvider;
    protected LoadingDrawable loadingDrawable;
    private final RectF rectF = new RectF();
    protected View loadingTargetView;
    protected boolean loading;

    private static final long MIN_HIDDEN_REFRESH_INTERVAL_MS = 15 * 60 * 1000L;
    private static final long HIDDEN_WARMUP_DELAY_MS = 1500L;

    private static final SparseArray<Long> globalLastUpdateTimes = new SparseArray<>();
    private static final SparseArray<Long> globalUpdatedAt = new SparseArray<>();

    private boolean stackVisible = true;
    private boolean pillSelected = true;
    private boolean customSchedulePending;

    private final Runnable autoRefreshRunnable = () -> {
        customSchedulePending = false;
        onUpdateData(false);
        if (!customSchedulePending) {
            scheduleNextUpdate();
        }
    };

    public BasePill(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setLayoutParams(new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT)
        ));
        setClipChildren(false);
        setClipToPadding(false);
    }

    public boolean isLoading() {
        return loading;
    }

    public boolean isPillSelected() {
        return pillSelected;
    }

    protected boolean isActive() {
        return stackVisible && pillSelected;
    }

    protected boolean isStackVisible() {
        return stackVisible;
    }

    public void onPillWillShow() {
        if (loading && (loadingDrawable == null || loadingDrawable.isDisappeared() || loadingDrawable.isDisappearing())) {
            startLoadingDrawable();
        }
    }

    public void onPillSelected() {
        if (pillSelected) {
            return;
        }
        pillSelected = true;
        if (loading && (loadingDrawable == null || loadingDrawable.isDisappeared() || loadingDrawable.isDisappearing())) {
            startLoadingDrawable();
        }
        onStackStateChanged();
    }

    public void onPillUnselected() {
        if (!pillSelected) {
            return;
        }
        pillSelected = false;
        onStackStateChanged();
    }

    public void onUpdateData(boolean force) {
    }

    public void onPillClicked() {
    }

    public boolean onPillLongClicked() {
        return false;
    }

    public void updateColors() {
    }

    public abstract long getRefreshInterval();

    protected long getHiddenRefreshInterval() {
        long interval = getRefreshInterval();
        return interval > 0 ? Math.max(interval, MIN_HIDDEN_REFRESH_INTERVAL_MS) : 0;
    }

    private long getEffectiveRefreshInterval() {
        return pillSelected ? getRefreshInterval() : getHiddenRefreshInterval();
    }

    public abstract int getPillId();

    private void scheduleNextUpdate() {
        customSchedulePending = false;
        removeCallbacks(autoRefreshRunnable);
        if (!stackVisible || !isAttachedToWindow()) {
            return;
        }
        long interval = getEffectiveRefreshInterval();
        if (interval > 0) {
            postDelayed(autoRefreshRunnable, interval);
        }
    }

    protected void scheduleRefreshIn(long delayMs) {
        removeCallbacks(autoRefreshRunnable);
        if (!stackVisible || !isAttachedToWindow() || getEffectiveRefreshInterval() <= 0) {
            return;
        }
        if (delayMs > 0) {
            customSchedulePending = true;
            postDelayed(autoRefreshRunnable, delayMs);
        }
    }

    private void onStackStateChanged() {
        if (!stackVisible || !isAttachedToWindow()) {
            removeCallbacks(autoRefreshRunnable);
            return;
        }
        long interval = getEffectiveRefreshInterval();
        if (interval <= 0) {
            removeCallbacks(autoRefreshRunnable);
            return;
        }
        if (pillSelected && PillStackConfig.checkAndClearPendingUpdate(getPillId())) {
            onUpdateData(true);
            scheduleNextUpdate();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long lastUpdateTime = globalLastUpdateTimes.get(getPillId(), 0L);
        if (lastUpdateTime == 0 || now - lastUpdateTime >= interval) {
            removeCallbacks(autoRefreshRunnable);
            if (pillSelected) {
                autoRefreshRunnable.run();
            } else {
                postDelayed(autoRefreshRunnable, HIDDEN_WARMUP_DELAY_MS);
            }
        } else {
            removeCallbacks(autoRefreshRunnable);
            postDelayed(autoRefreshRunnable, interval - (now - lastUpdateTime));
        }
    }

    protected boolean isRefreshDue() {
        long interval = getEffectiveRefreshInterval();
        if (interval <= 0) {
            return true;
        }
        long lastUpdateTime = globalLastUpdateTimes.get(getPillId(), 0L);
        return lastUpdateTime == 0 || SystemClock.elapsedRealtime() - lastUpdateTime >= interval;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        onStackStateChanged();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(autoRefreshRunnable);
    }

    public void onStackVisibilityChanged(boolean visible) {
        if (stackVisible == visible) {
            return;
        }
        stackVisible = visible;
        onStackStateChanged();
    }

    protected void markDataUpdated() {
        globalLastUpdateTimes.put(getPillId(), SystemClock.elapsedRealtime());
        globalUpdatedAt.put(getPillId(), System.currentTimeMillis());
        scheduleNextUpdate();
    }

    protected long getLastUpdatedAt() {
        return globalUpdatedAt.get(getPillId(), 0L);
    }

    protected ItemOptions addUpdatedAt(ItemOptions options) {
        long time = getLastUpdatedAt();
        if (time <= 0) {
            return options;
        }
        String formatted = LocaleController.getInstance().getFormatterDay().format(time);
        final String text;
        if (DateUtils.isToday(time)) {
            text = LocaleController.formatString(R.string.CustomPillUpdatedAt, formatted);
        } else {
            String date = LocaleController.formatString(R.string.formatDateAtTime, LocaleController.getInstance().getFormatterDayMonth().format(time), formatted);
            text = LocaleController.formatString(R.string.CustomPillUpdatedDate, date);
        }
        PopupUtils.addPopupNote(options, text, Theme.getColor(Theme.key_groupcreate_sectionText, resourcesProvider));
        return options;
    }

    protected void setLoadingTargetView(View view) {
        this.loadingTargetView = view;
    }

    public void startLoading() {
        loading = true;
        if (getVisibility() != View.VISIBLE && !pillSelected) {
            return;
        }
        startLoadingDrawable();
    }

    private void startLoadingDrawable() {
        if (loadingDrawable == null) {
            loadingDrawable = new LoadingDrawable(resourcesProvider);
            loadingDrawable.setCallback(this);
            loadingDrawable.setGradientScale(2.0f);
            loadingDrawable.setRadiiDp(14);
            updateLoadingColors();
        }
        loadingDrawable.reset();
        loadingDrawable.resetDisappear();
        loadingDrawable.setAlpha(255);
        invalidate();
    }

    protected void animateSizeChange() {
        if (!isLaidOut() || getVisibility() != View.VISIBLE) {
            return;
        }
        if (getParent() != null && getParent().getParent() instanceof ViewGroup) {
            TransitionManager.beginDelayedTransition((ViewGroup) getParent().getParent(), new TransitionSet()
                    .addTransition(new ChangeBounds())
                    .setDuration(300)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT));
        }
    }

    public void stopLoading() {
        loading = false;
        if (loadingDrawable != null) {
            loadingDrawable.disappear();
        }
    }

    protected void updateLoadingColors() {
        if (loadingDrawable != null) {
            int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            loadingDrawable.setColors(
                    Theme.multAlpha(textColor, 0.05f), Theme.multAlpha(textColor, 0.15f),
                    Theme.multAlpha(textColor, 0.10f), Theme.multAlpha(textColor, 0.25f));
        }
    }

    protected int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    protected int getThemedColor(int key, float alpha) {
        return Theme.multAlpha(getThemedColor(key), alpha);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (loadingDrawable != null && (loading || !loadingDrawable.isDisappeared())) {
            View target = loadingTargetView != null ? loadingTargetView : this;
            rectF.set(target.getLeft(), target.getTop(), target.getRight(), target.getBottom());
            if (loadingDrawable.stroke) {
                float half = loadingDrawable.strokePaint.getStrokeWidth() / 2f;
                rectF.inset(half, half);
            }
            loadingDrawable.setBounds(rectF);
            loadingDrawable.draw(canvas);
            if (!loadingDrawable.isDisappeared()) {
                invalidate();
            }
        }
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return who == loadingDrawable || super.verifyDrawable(who);
    }
}
