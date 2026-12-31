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

package com.radolyn.ayugram.controllers;

import android.os.SystemClock;

import com.radolyn.ayugram.AyuGhostConfig;
import com.radolyn.ayugram.GhostModeSettings;
import com.radolyn.ayugram.utils.network.AyuRequestUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BaseController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tlgen.*;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;

public class AyuGhostController extends BaseController {
    private static final long LAST_ONLINE_REQUEST_INTERVAL_MS = 10_000L;
    private static final long LAST_ONLINE_MAX_AGE_MS = 5 * 60_000L;
    private static final long LAST_ONLINE_REQUEST_TIMEOUT_MS = 30_000L;
    private static final AyuGhostController[] Instance = new AyuGhostController[UserConfig.MAX_ACCOUNT_COUNT];

    private volatile TLGen_User selfLastOnlineUser;
    private volatile long selfLastOnlineLoadedAt;
    private volatile boolean selfLastOnlineOutdated = true;
    // UI thread only
    private final ArrayList<Runnable> selfStatusListeners = new ArrayList<>();
    private final ArrayList<Utilities.Callback<TLGen_User>> selfLastOnlineCallbacks = new ArrayList<>();
    private long selfLastOnlineCheckedAt;
    private long selfLastOnlineRequestedAt;
    private int selfLastOnlineRequestGeneration;
    private boolean selfLastOnlineInFlight;
    private boolean selfLastOnlineRefreshPending;

    public AyuGhostController(int num) {
        super(num);
    }

    public static AyuGhostController getInstance(int num) {
        AyuGhostController localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuGhostController.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuGhostController(num);
                }
            }
        }
        return localInstance;
    }

    public GhostModeSettings getGhostModeSettings() {
        return AyuGhostConfig.getGhostModeSettings(getUserConfig().getClientUserId());
    }

    public boolean isGhostModeActive() {
        return AyuGhostConfig.isGhostModeActive(getUserConfig().getClientUserId());
    }

    public void setGhostMode(boolean enabled, BulletinFactory bulletinFactory) {
        AyuGhostConfig.setGhostMode(getUserConfig().getClientUserId(), enabled, bulletinFactory);
    }

    public void toggleGhostMode(BulletinFactory bulletinFactory) {
        AyuGhostConfig.toggleGhostMode(getUserConfig().getClientUserId(), bulletinFactory);
    }

    public boolean isUseScheduledMessages() {
        return AyuGhostConfig.isUseScheduledMessages(getUserConfig().getClientUserId());
    }

    public boolean isSendReadMessagePackets() {
        return AyuGhostConfig.isSendReadMessagePackets(getUserConfig().getClientUserId());
    }

    public boolean isSendReadStoryPackets() {
        return AyuGhostConfig.isSendReadStoryPackets(getUserConfig().getClientUserId());
    }

    public boolean isSendOnlinePackets() {
        return AyuGhostConfig.isSendOnlinePackets(getUserConfig().getClientUserId());
    }

    public boolean isSendUploadProgress() {
        return AyuGhostConfig.isSendUploadProgress(getUserConfig().getClientUserId());
    }

    public boolean isSendOfflinePacketAfterOnline() {
        return AyuGhostConfig.isSendOfflinePacketAfterOnline(getUserConfig().getClientUserId());
    }

    public boolean isMarkReadAfterAction() {
        return AyuGhostConfig.isMarkReadAfterAction(getUserConfig().getClientUserId());
    }

    public boolean isSendWithoutSound() {
        return AyuGhostConfig.isSendWithoutSound(getUserConfig().getClientUserId());
    }

    public String getSendWithoutSoundString() {
        return isSendWithoutSound() ? LocaleController.getString(R.string.SendWithSound) : LocaleController.getString(R.string.SendWithoutSound);
    }

    public int getSendWithoutSoundIcon() {
        return isSendWithoutSound() ? R.drawable.input_notify_on : R.drawable.input_notify_off;
    }

    public boolean isSuggestGhostModeBeforeViewingStory() {
        return AyuGhostConfig.isSuggestGhostModeBeforeViewingStory(getUserConfig().getClientUserId());
    }

    public boolean showLastOnline() {
        return !isSendOnlinePackets() || isSendOfflinePacketAfterOnline() || isGhostModeActive();
    }

    public TLGen_User getSelfLastOnlineUser() {
        TLGen_User user = selfLastOnlineUser;
        if (user == null || selfLastOnlineOutdated || user.id != getUserConfig().getClientUserId() || SystemClock.elapsedRealtime() - selfLastOnlineLoadedAt > LAST_ONLINE_MAX_AGE_MS) {
            return null;
        }
        return user;
    }

    public TLGen_User getLastKnownSelfOnlineUser() {
        TLGen_User user = selfLastOnlineUser;
        if (user == null || user.id != getUserConfig().getClientUserId()) {
            return null;
        }
        return user;
    }

    public long getSelfLastOnlineLoadedAt() {
        return getSelfLastOnlineUser() != null ? selfLastOnlineLoadedAt : 0L;
    }

    public boolean isSelfOnline() {
        if (!showLastOnline()) {
            return true;
        }
        TLGen_User user = getSelfLastOnlineUser();
        return user != null && user.status.expires > getConnectionsManager().getCurrentTime();
    }

    public void addSelfStatusListener(Runnable listener) {
        if (listener != null && !selfStatusListeners.contains(listener)) {
            selfStatusListeners.add(listener);
        }
    }

    public void removeSelfStatusListener(Runnable listener) {
        selfStatusListeners.remove(listener);
    }

    public void refreshSelfLastOnline(boolean force) {
        refreshSelfLastOnline(force, null);
    }

    public void refreshSelfLastOnline(boolean force, Utilities.Callback<TLGen_User> callback) {
        if (callback == null && selfLastOnlineCallbacks.isEmpty() && !showLastOnline()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (selfLastOnlineInFlight && now - selfLastOnlineRequestedAt >= LAST_ONLINE_REQUEST_TIMEOUT_MS) {
            selfLastOnlineInFlight = false;
            selfLastOnlineRefreshPending = false;
        }
        if (selfLastOnlineInFlight) {
            if (callback != null) {
                selfLastOnlineCallbacks.add(callback);
            }
            return;
        }
        if (!force && selfLastOnlineCheckedAt != 0 && now - selfLastOnlineCheckedAt < LAST_ONLINE_REQUEST_INTERVAL_MS) {
            if (callback != null) {
                callback.run(getSelfLastOnlineUser());
            }
            return;
        }
        if (callback != null) {
            selfLastOnlineCallbacks.add(callback);
        }
        selfLastOnlineInFlight = true;
        selfLastOnlineRequestedAt = now;
        final int generation = ++selfLastOnlineRequestGeneration;
        requestSelf(user -> AndroidUtilities.runOnUIThread(() -> {
            if (generation != selfLastOnlineRequestGeneration) {
                return;
            }
            selfLastOnlineInFlight = false;
            if (selfLastOnlineRefreshPending) {
                selfLastOnlineRefreshPending = false;
                if (!selfStatusListeners.isEmpty() || !selfLastOnlineCallbacks.isEmpty()) {
                    refreshSelfLastOnline(true);
                }
                return;
            }
            // counted from the answer, so that a slow network cannot turn each answer into a new request
            selfLastOnlineCheckedAt = SystemClock.elapsedRealtime();
            TLGen_User valid = user != null
                    && user.id == getUserConfig().getClientUserId()
                    && user.status != null
                    && !(user.status instanceof TLGen_UserStatus_userStatusEmpty)
                    ? user
                    : null;
            if (valid != null) {
                selfLastOnlineLoadedAt = selfLastOnlineCheckedAt;
                selfLastOnlineUser = valid;
                selfLastOnlineOutdated = false;
                notifySelfStatusListeners();
            }
            if (!selfLastOnlineCallbacks.isEmpty()) {
                ArrayList<Utilities.Callback<TLGen_User>> callbacks = new ArrayList<>(selfLastOnlineCallbacks);
                selfLastOnlineCallbacks.clear();
                for (Utilities.Callback<TLGen_User> cb : callbacks) {
                    cb.run(valid);
                }
            }
        }));
    }

    protected void requestSelf(Utilities.Callback<TLGen_User> callback) {
        AyuRequestUtils.requestUser(currentAccount, getUserConfig().getClientUserId(), callback::run);
    }

    public void onOfflineSent() {
        selfLastOnlineCheckedAt = 0;
        selfLastOnlineOutdated = true;
        if (selfLastOnlineInFlight) {
            selfLastOnlineRefreshPending = true;
            if (!selfStatusListeners.isEmpty()) {
                notifySelfStatusListeners();
            }
            return;
        }
        if (!selfStatusListeners.isEmpty()) {
            notifySelfStatusListeners();
            refreshSelfLastOnline(true);
        }
    }

    private void notifySelfStatusListeners() {
        if (selfStatusListeners.isEmpty()) {
            return;
        }
        for (Runnable listener : new ArrayList<>(selfStatusListeners)) {
            listener.run();
        }
    }
}
