/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.notifications;

import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

public class LiveTransferService extends Service {
    private static final int ID = 43;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    private static Session session;
    private boolean foreground;

    public static void download(int account, String path, TLRPC.Document document, MessageObject message) {
        AndroidUtilities.runOnUIThread(() -> track(account, path, document, message, false));
    }

    public static void upload(int account, MessageObject message) {
        if (message.type != MessageObject.TYPE_FILE && message.type != MessageObject.TYPE_MUSIC &&
                (message.type != MessageObject.TYPE_VIDEO || message.videoEditedInfo != null && message.videoEditedInfo.needConvert())) {
            return;
        }
        track(account, message.messageOwner.attachPath, null, message, true);
    }

    private static void track(int account, String path, TLRPC.Document document, MessageObject message, boolean upload) {
        long size = document != null && document.size > 0 ? document.size : message.getSize();
        if (TextUtils.isEmpty(path) || size <= 0 || !UserConfig.getInstance(account).isClientActivated()) {
            return;
        }
        FileLoader loader = FileLoader.getInstance(account);
        boolean encrypted = DialogObject.isEncryptedDialog(message.getDialogId());
        if (!(upload ? loader.isUploadingFile(path, encrypted) : loader.isLoadingFile(path))) {
            return;
        }
        if (session == null) {
            session = new Session();
        }
        session.add(account, path, document, message, size, upload, encrypted);
    }

    private static class Transfer {
        final int account;
        final String path;
        final TLRPC.Document document;
        final MessageObject message;
        final boolean upload;
        final boolean encrypted;
        long bytes;
        long size;
        boolean hasProgress;

        Transfer(int account, String path, TLRPC.Document document, MessageObject message, long size, boolean upload, boolean encrypted) {
            this.account = account;
            this.path = path;
            this.document = document;
            this.message = message;
            this.size = size;
            this.upload = upload;
            this.encrypted = encrypted;
        }

        boolean active() {
            FileLoader loader = FileLoader.getInstance(account);
            return UserConfig.getInstance(account).isClientActivated() && (upload
                    ? loader.isUploadingFile(path, encrypted)
                    : loader.isLoadingFile(path));
        }
    }

    private static class Session implements NotificationCenter.NotificationCenterDelegate, ForegroundDetector.Listener {
        final ArrayList<Transfer> items = new ArrayList<>();
        final boolean[] observing = new boolean[UserConfig.MAX_ACCOUNT_COUNT];
        final Runnable refresh = this::refresh;
        LiveTransferService service;
        long revision = SystemClock.elapsedRealtimeNanos();
        long lastBytes;
        long lastTime;
        boolean starting;
        boolean waitingForForeground;
        boolean showingSpeed;

        Session() {
            ForegroundDetector.getInstance().addListener(this);
            AndroidUtilities.runOnUIThread(refresh, 5000);
        }

        Transfer find(int account, String path, boolean upload, boolean encrypted) {
            for (Transfer item : items) {
                if (item.account == account && item.upload == upload && item.path.equals(path) && (!upload || item.encrypted == encrypted)) {
                    return item;
                }
            }
            return null;
        }

        boolean hasPath(int account, String path, boolean upload) {
            for (Transfer item : items) {
                if (item.account == account && item.upload == upload && item.path.equals(path)) {
                    return true;
                }
            }
            return false;
        }

        boolean prune() {
            if (items.removeIf(item -> !item.active())) {
                revision++;
                lastTime = 0;
                return true;
            }
            return false;
        }

        void add(int account, String path, TLRPC.Document document, MessageObject message, long size, boolean upload, boolean encrypted) {
            if (find(account, path, upload, encrypted) != null) {
                return;
            }
            if (!observing[account]) {
                observing[account] = true;
                NotificationCenter center = NotificationCenter.getInstance(account);
                center.addObserver(this, NotificationCenter.fileLoadProgressChanged);
                center.addObserver(this, NotificationCenter.fileUploadProgressChanged);
                center.addObserver(this, NotificationCenter.fileLoaded);
                center.addObserver(this, NotificationCenter.fileLoadFailed);
                center.addObserver(this, NotificationCenter.fileUploaded);
                center.addObserver(this, NotificationCenter.fileUploadFailed);
            }
            items.add(new Transfer(account, path, document, message, size, upload, encrypted));
            revision++;
            lastTime = 0;
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            if (id == NotificationCenter.fileLoadProgressChanged || id == NotificationCenter.fileUploadProgressChanged) {
                boolean upload = id == NotificationCenter.fileUploadProgressChanged;
                boolean encrypted = upload && (boolean) args[3];
                Transfer item = find(account, (String) args[0], upload, encrypted);
                long total = (long) args[2];
                if (item != null && total > 0) {
                    long loaded = Math.max(0, (long) args[1]);
                    if (!item.hasProgress && loaded > 0) {
                        item.hasProgress = true;
                        lastTime = 0;
                    }
                    item.bytes = loaded;
                    item.size = total;
                }
            } else if (id == NotificationCenter.fileLoaded || id == NotificationCenter.fileLoadFailed ||
                    id == NotificationCenter.fileUploaded || id == NotificationCenter.fileUploadFailed) {
                boolean upload = id == NotificationCenter.fileUploaded || id == NotificationCenter.fileUploadFailed;
                if (hasPath(account, (String) args[0], upload)) {
                    boolean changed = prune();
                    if (items.isEmpty()) {
                        finish();
                    } else if (changed && service != null) {
                        refresh();
                    }
                }
            }
        }

        @Override
        public void onBecameForeground() {
            if (waitingForForeground && service == null && !starting) {
                waitingForForeground = false;
                refresh();
            }
        }

        @Override
        public void onBecameBackground() {
            if (service == null && !starting && !waitingForForeground) {
                refresh();
            }
        }

        void onStartFailed() {
            starting = false;
            if (service != null) {
                LiveTransferService s = service;
                service = null;
                if (s.foreground) {
                    s.foreground = false;
                    s.stopForeground(STOP_FOREGROUND_REMOVE);
                }
                s.stopSelf();
            }
            if (ForegroundDetector.getInstance().isBackground()) {
                waitingForForeground = true;
            } else {
                finish();
            }
        }

        void refresh() {
            AndroidUtilities.cancelRunOnUIThread(refresh);
            prune();
            if (items.isEmpty()) {
                finish();
            } else if (service == null) {
                starting = true;
                try {
                    Context context = ApplicationLoader.applicationContext;
                    if (context.startService(new Intent(context, LiveTransferService.class)) == null) {
                        onStartFailed();
                    }
                } catch (RuntimeException e) {
                    FileLog.e(e);
                    onStartFailed();
                }
            } else {
                try {
                    service.publish(this);
                    AndroidUtilities.runOnUIThread(refresh, 1000);
                } catch (RuntimeException e) {
                    FileLog.e(e);
                    onStartFailed();
                }
            }
        }

        void finish() {
            AndroidUtilities.cancelRunOnUIThread(refresh);
            ForegroundDetector.getInstance().removeListener(this);
            for (int account = 0; account < observing.length; account++) {
                if (observing[account]) {
                    NotificationCenter center = NotificationCenter.getInstance(account);
                    center.removeObserver(this, NotificationCenter.fileLoadProgressChanged);
                    center.removeObserver(this, NotificationCenter.fileUploadProgressChanged);
                    center.removeObserver(this, NotificationCenter.fileLoaded);
                    center.removeObserver(this, NotificationCenter.fileLoadFailed);
                    center.removeObserver(this, NotificationCenter.fileUploaded);
                    center.removeObserver(this, NotificationCenter.fileUploadFailed);
                }
            }
            session = null;
            if (service != null) {
                service.foreground = false;
                service.stopForeground(STOP_FOREGROUND_REMOVE);
                service.stopSelf();
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (session == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        session.service = this;
        session.starting = false;
        if (intent != null && intent.getLongExtra("revision", -1) == session.revision && session.items.size() == 1) {
            Transfer item = session.items.get(0);
            if (item.active()) {
                if (item.upload) {
                    SendMessagesHelper.getInstance(item.account).cancelSendingMessage(item.message);
                } else {
                    FileLoader.getInstance(item.account).cancelLoadFile(item.document != null ? item.document : item.message.getDocument());
                    if ("cancel".equals(intent.getAction())) {
                        item.message.putInDownloadsStore = false;
                        DownloadController.getInstance(item.account).onDownloadFail(item.message, 1);
                    }
                }
            }
        }
        session.refresh();
        return START_NOT_STICKY;
    }

    private PendingIntent action(Session state, String name) {
        Intent intent = new Intent(this, LiveTransferService.class).setAction(name).putExtra("revision", state.revision);
        return PendingIntent.getService(this, ID, intent, FLAGS);
    }

    private void publish(Session state) {
        long bytes = 0, size = 0;
        int uploads = 0;
        for (Transfer item : state.items) {
            bytes += Math.min(item.bytes, item.size);
            size += item.size;
            if (item.upload) {
                uploads++;
            }
        }
        long now = SystemClock.elapsedRealtime();
        long elapsed = state.lastTime != 0 ? now - state.lastTime : 0;
        long delta = bytes - state.lastBytes;
        if (foreground && state.lastTime != 0 && delta == 0 && !state.showingSpeed) {
            state.lastTime = now;
            return;
        }
        int count = state.items.size();
        int progress = (int) Math.min(100, 100.0 * bytes / size);
        String title = LocaleController.getString(uploads == 0 ? R.string.Downloading : uploads == count ? R.string.LiveTransferUpload : R.string.Files);
        String text = LocaleController.formatString(R.string.OfS, AndroidUtilities.formatFileSize(bytes), AndroidUtilities.formatFileSize(size));
        long speed = elapsed > 0 && delta > 0 ? delta * 1000 / elapsed : 0;
        state.showingSpeed = speed > 0;
        if (state.showingSpeed) {
            text += " · " + LocaleController.formatString(R.string.LiveTransferSpeed, AndroidUtilities.formatFileSize(speed));
            long eta = (size - bytes) / speed;
            if (eta > 0 && eta <= 86400 * 7) {
                text += " · " + AndroidUtilities.formatShortDuration((int) eta);
            }
        }
        state.lastTime = now;
        state.lastBytes = bytes;
        if (!foreground) {
            NotificationsController.checkOtherNotificationsChannel();
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL)
                .setSmallIcon(uploads == count ? R.drawable.notify_upload : R.drawable.notify_download)
                .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
                .setProgress(100, progress, false).setShortCriticalText(progress + "%").setRequestPromotedOngoing(true);
        Transfer first = state.items.get(0);
        Intent open = new Intent(this, LaunchActivity.class);
        if (count == 1) {
            long dialog = first.message.getDialogId();
            open.setAction("com.tmessages.openchat.transfer").putExtra("currentAccount", first.account);
            if (DialogObject.isEncryptedDialog(dialog)) {
                open.putExtra("encId", DialogObject.getEncryptedChatId(dialog));
            } else {
                open.putExtra(dialog > 0 ? "userId" : "chatId", Math.abs(dialog));
                if (dialog < 0 && MessagesController.getInstance(first.account).isForum(dialog)) {
                    long topicId = MessageObject.getTopicId(first.account, first.message.messageOwner, true);
                    if (topicId != 0) {
                        open.putExtra("topicId", topicId);
                    }
                }
                if (!first.upload) {
                    open.putExtra("message_id", first.message.getId());
                }
                if (TextUtils.isEmpty(SharedConfig.passcodeHash)) {
                    String name = FileLoader.getDocumentFileName(first.document != null ? first.document : first.message.getDocument());
                    if (TextUtils.isEmpty(name) && first.document != null) {
                        name = FileLoader.getDocumentFileName(first.message.getDocument());
                    }
                    if (!TextUtils.isEmpty(name)) {
                        title += " · " + name;
                    }
                }
            }
            if (!first.upload) {
                builder.addAction(0, LocaleController.getString(R.string.AccActionPause), action(state, "pause"));
            }
            builder.addAction(0, LocaleController.getString(R.string.Cancel), action(state, "cancel"));
        } else {
            title += " · " + LocaleController.formatPluralString("Files", count);
        }
        builder.setContentTitle(title).setContentIntent(PendingIntent.getActivity(this, ID, open, FLAGS));
        if (foreground) {
            NotificationManagerCompat.from(this).notify(ID, builder.build());
        } else {
            startForeground(ID, builder.build());
            foreground = true;
        }
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        if (session != null && session.service == this) {
            session.finish();
        } else {
            stopSelf(startId);
        }
    }

    @Override
    public void onDestroy() {
        if (session != null && session.service == this) {
            session.service = null;
            session.finish();
        }
        super.onDestroy();
    }
}
