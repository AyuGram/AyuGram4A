/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

public class AppStartReceiver extends BroadcastReceiver {

    // NotificationsService.onDestroy sends org.telegram.start on every stop; one restart per 10s keeps a service that dies right away from looping
    private static final long SELF_RESTART_MIN_INTERVAL = 10_000L;
    private static long lastSelfRestart = -SELF_RESTART_MIN_INTERVAL;

    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        final String action = intent.getAction();
        final boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(action);
        if ("org.telegram.start".equals(action)) {
            final long now = SystemClock.elapsedRealtime();
            if (now - lastSelfRestart < SELF_RESTART_MIN_INTERVAL) {
                return;
            }
            lastSelfRestart = now;
        } else if (!boot && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        // an app update kills the process and nothing brought the keep-alive service back until the app was opened.
        // Boot and package replacement may start a foreground service from the background; the self-restart only works below Android 12
        AndroidUtilities.runOnUIThread(() -> {
            if (boot) {
                SharedConfig.loadConfig();
                if (SharedConfig.passcodeHash.length() > 0) {
                    SharedConfig.appLocked = true;
                    SharedConfig.saveConfig();
                }
            }
            ApplicationLoader.startPushService();
        });
    }
}
