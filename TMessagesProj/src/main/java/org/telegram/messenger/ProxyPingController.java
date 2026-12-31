package org.telegram.messenger;

import android.os.SystemClock;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.ForegroundDetector;

public class ProxyPingController implements NotificationCenter.NotificationCenterDelegate, ForegroundDetector.Listener {
    private static final long PING_INTERVAL_MS = 10_000L;
    private static final ProxyPingController INSTANCE = new ProxyPingController();

    private boolean initialized;
    private boolean scheduled;

    private final Runnable pingRunnable = () -> {
        scheduled = false;
        if (!shouldPoll()) {
            return;
        }
        var info = SharedConfig.currentProxy;
        int currentAccount = UserConfig.selectedAccount;
        int ping = ConnectionsManager.native_getCurrentPingTime(currentAccount);
        long prevPing = info.ping;
        boolean prevAvailable = info.available;
        if (ping > 0) {
            info.ping = ping;
            info.availableCheckTime = SystemClock.elapsedRealtime();
            info.available = true;
        } else {
            info.ping = 0;
            info.available = false;
        }
        if (info.ping != prevPing || info.available != prevAvailable) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyPingUpdated, ping);
        }
        scheduleNextPing();
    };

    private boolean shouldPoll() {
        ForegroundDetector detector = ForegroundDetector.getInstance();
        return SharedConfig.isProxyEnabled()
                && SharedConfig.currentProxy != null
                && (detector == null || detector.isForeground());
    }

    private void scheduleNextPing() {
        AndroidUtilities.cancelRunOnUIThread(pingRunnable);
        if (!shouldPoll()) {
            scheduled = false;
            return;
        }
        scheduled = true;
        AndroidUtilities.runOnUIThread(pingRunnable, PING_INTERVAL_MS);
    }

    private void stopPolling() {
        if (scheduled) {
            scheduled = false;
            AndroidUtilities.cancelRunOnUIThread(pingRunnable);
        }
    }

    private void updateSchedule(boolean immediate) {
        if (!shouldPoll()) {
            stopPolling();
            return;
        }
        if (immediate) {
            AndroidUtilities.cancelRunOnUIThread(pingRunnable);
            scheduled = false;
            pingRunnable.run();
        } else if (!scheduled) {
            scheduleNextPing();
        }
    }

    private void initInternal() {
        if (initialized) {
            return;
        }
        initialized = true;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        ForegroundDetector detector = ForegroundDetector.getInstance();
        if (detector != null) {
            detector.addListener(this);
        }
        updateSchedule(false);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) {
            updateSchedule(true);
        }
    }

    @Override
    public void onBecameForeground() {
        updateSchedule(true);
    }

    @Override
    public void onBecameBackground() {
        stopPolling();
    }

    public static void init() {
        AndroidUtilities.runOnUIThread(INSTANCE::initInternal);
    }
}
