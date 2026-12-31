/*
 * This is the source code of Telegram for Android v. 1.3.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.radolyn.ayugram.AyuConfig;
import org.telegram.ui.LaunchActivity;

import java.util.Random;

public class NotificationsService extends Service {
    private static final String[] notifications = new String[]{
            "⊂(◉‿◉)つ",
            "(｡◕‿‿◕｡)",
            "(｡◕‿◕｡)",
            "¯\\_(ツ)_/¯",
            "\\(^-^)/",
            "＼(＾O＾)／",
            "\\(ᵔᵕᵔ)/",
            "ԅ(≖‿≖ԅ)",
            "(⊃｡•́‿•̀｡)⊃",
            "•ᴗ•",
            "(~‾▿‾)~",
            "｡^‿^｡",
            "(⁎˃ᆺ˂)",
            "(≧◡≦)",
            "\\(★ω★)/",
            "(✿◠‿◠)",
            "＼(٥⁀▽⁀ )／",
            "(*^.^*)",
            "( ` ω ´ )",
            "｡ﾟ･ (>﹏<) ･ﾟ｡",
            "╮(︶▽︶)╭",
            "(￣～￣;)",
            "(＾• ω •＾)",
            "╮( ˘ ､ ˘ )╭",
            "(´• ω •`)ﾉ",
            "(￣﹃￣)",
            "(๑ᵔ⤙ᵔ๑)",
            "( ￣ー￣)φ__",
            "(^_<)〜☆",
            "ヽ(・∀・)ﾉ",
            "┐(シ)┌",
            "(＞﹏＜)",
            "(⌒_⌒;)",
            "o(≧▽≦)o",
            "(￣ω￣)",
            "(=`ω´=)",
            "(－ω－) zzZ",
            "(￣▽￣)ノ",
            "(´｡• ω •｡`)",
            "(´｡• ᵕ •｡`)"
    };

    private Notification notification;

    @Override
    public void onCreate() {
        super.onCreate();

        // promote before the heavy init, so a startForegroundService() caller never misses its deadline
        updateForeground();

        ApplicationLoader.postInitApplication();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // every startForegroundService() needs its own startForeground(), even if the service is already running
        updateForeground();
        return START_STICKY;
    }

    private void updateForeground() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        if (!AyuConfig.getKeepAliveService()) {
            try {
                stopForeground(true);
            } catch (Throwable ignore) {
            }
            return;
        }

        if (notification == null) {
            notification = createNotification();
        }

        try {
            startForeground(9999, notification);
        } catch (Throwable e) {
            // e.g. ForegroundServiceStartNotAllowedException when restarted from the background
            FileLog.e(e);
        }
    }

    private Notification createNotification() {
        String CHANNEL_ID = "ayugram_push";
        NotificationChannelCompat channel = new NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("AyuGram Push Service")
                .setLightsEnabled(false)
                .setVibrationEnabled(false)
                .setSound(null, null)
                .build();

        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(this);
        notificationManager.createNotificationChannel(channel);

        var kaomoji = notifications[new Random().nextInt(notifications.length)];

        int pendingIntentFlags;
        if (Build.VERSION.SDK_INT >= 34) {
            pendingIntentFlags = PendingIntent.FLAG_IMMUTABLE;
        } else {
            pendingIntentFlags = PendingIntent.FLAG_MUTABLE;
        }

        try {
            var startIntent = new Intent(this, LaunchActivity.class);
            var pendingIntent = PendingIntent.getActivity(this, 0, startIntent, pendingIntentFlags);

            return new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentIntent(pendingIntent)
                    .setSmallIcon(R.drawable.msg_premium_badge)
                    .setShowWhen(false)
                    .setOngoing(true)
                    .setContentText(kaomoji)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .build();
        } catch (Exception e) {
            return new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.msg_premium_badge)
                    .setShowWhen(false)
                    .setOngoing(true)
                    .setContentText(kaomoji)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .build();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public void onDestroy() {
        super.onDestroy();

        if (AyuConfig.getKeepAliveService()) {
            try {
                stopForeground(true);
            } catch (Throwable ignore) {
            }
        }

        SharedPreferences preferences = MessagesController.getGlobalNotificationsSettings();
        if (preferences.getBoolean("pushService", true)) {
            Intent intent = new Intent("org.telegram.start");
            intent.setPackage(getPackageName());
            try {
                sendBroadcast(intent);
            } catch (Throwable ignore) {
            }
        }
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        super.onTimeout(startId, fgsType);

        // must stop regardless of the current setting, otherwise the system crashes the app
        try {
            stopSelf();
        } catch (Throwable ignore) {
        }
    }
}
