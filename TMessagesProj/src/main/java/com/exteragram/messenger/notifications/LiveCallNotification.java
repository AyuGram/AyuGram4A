/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.notifications;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;

import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.voip.VoIPActionsReceiver;
import org.telegram.messenger.voip.VoIPService;

@RequiresApi(36)
public final class LiveCallNotification {
    public static final String MICROPHONE = "com.exteragram.messenger.MICROPHONE";

    public static void configure(VoIPService service, Notification.Builder builder, boolean connected) {
        builder.setOngoing(true).setOnlyAlertOnce(true);
        builder.setColorized(!service.getSystemService(NotificationManager.class).canPostPromotedNotifications());
        builder.getExtras().putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, true);
        if (service.groupCall != null) {
            builder.setSmallIcon(service.isMicMute() ? R.drawable.voicechat_muted : R.drawable.voicechat_active);
        }
        if (!connected) {
            return;
        }
        builder.setShowWhen(true).setUsesChronometer(true).setWhen(System.currentTimeMillis() - service.getCallDuration());
        long id = service.groupCall == null ? service.getCallID() : service.getGroupCallID();
        if (id == 0 || service.mutedByAdmin() || service.getGroupCall() != null && service.getGroupCall().rtmp_stream) {
            return;
        }
        boolean muted = service.isMicMute();
        Intent intent = new Intent(service, VoIPActionsReceiver.class).setAction(MICROPHONE)
                .putExtra("call", id).putExtra("mute", !muted);
        PendingIntent action = PendingIntent.getBroadcast(service, Long.hashCode(id) * 2 + (muted ? 1 : 0), intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(service, muted ? R.drawable.msg_voice_muted : R.drawable.msg_voice_unmuted);
        builder.addAction(new Notification.Action.Builder(icon, LocaleController.getString(muted ? R.string.VoipUnmute : R.string.VoipMute), action)
                .setAuthenticationRequired(muted).build());
    }

    public static Notification refresh(VoIPService service, int id, Notification current) {
        if (current == null || current.actions == null || current.actions.length == 0) {
            return null;
        }
        try {
            Notification.Builder builder = Notification.Builder.recoverBuilder(service, current.clone()).setActions(current.actions[0]);
            configure(service, builder, true);
            Notification updated = builder.build();
            service.getSystemService(NotificationManager.class).notify(id, updated);
            return updated;
        } catch (RuntimeException e) {
            FileLog.e(e);
            return null;
        }
    }

    public static void handleMicrophone(VoIPService service, Intent intent) {
        long id = service.groupCall == null ? service.getCallID() : service.getGroupCallID();
        if (id != 0 && id == intent.getLongExtra("call", 0) && !service.mutedByAdmin()) {
            service.setMicMute(intent.getBooleanExtra("mute", true), false, true);
        }
    }
}
