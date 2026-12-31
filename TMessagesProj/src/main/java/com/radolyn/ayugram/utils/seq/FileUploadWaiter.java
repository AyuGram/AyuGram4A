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

package com.radolyn.ayugram.utils.seq;

import android.text.TextUtils;

import org.telegram.messenger.NotificationCenter;

import java.util.ArrayList;

public class FileUploadWaiter extends SyncWaiter {
    private final String path;
    private final ArrayList<Integer> alreadySent;
    private int messageId;

    public FileUploadWaiter(int currentAccount, String path) {
        super(currentAccount);
        this.path = path;
        alreadySent = new ArrayList<>();

        notifications.add(NotificationCenter.fileUploaded);
        notifications.add(NotificationCenter.fileUploadFailed);
        notifications.add(NotificationCenter.filePreparingFailed);
        notifications.add(NotificationCenter.messageReceivedByServer);
    }

    public void setMessageId(int messageId) {
        boolean complete;

        synchronized (this) {
            this.messageId = messageId;
            complete = messageId != 0 && alreadySent.contains(messageId);
        }

        if (complete) {
            unsubscribe();
        }
    }

    private void process(String path) {
        if (!TextUtils.isEmpty(this.path) && !TextUtils.isEmpty(path) && (this.path.contains(path) || path.endsWith(this.path))) {
            unsubscribe();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.fileUploaded || id == NotificationCenter.fileUploadFailed) {
            final String location = (String) args[0];

            process(location);
        } else if (id == NotificationCenter.filePreparingFailed) {
            final String location = (String) args[1];

            process(location);
        } else if (id == NotificationCenter.messageReceivedByServer) {
            var msgId = (Integer) args[0];

            boolean complete;
            synchronized (this) {
                if (messageId == 0) {
                    if (!alreadySent.contains(msgId)) {
                        alreadySent.add(msgId);
                    }
                    return;
                }

                complete = messageId == msgId;
            }

            if (complete) {
                unsubscribe();
            }
        }
    }
}
