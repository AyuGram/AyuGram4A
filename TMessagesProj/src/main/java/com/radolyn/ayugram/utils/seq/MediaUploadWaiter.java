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
import org.telegram.tlgen.*;

public class MediaUploadWaiter extends SyncWaiter {

    private final String path;
    public volatile TLGen_InputFile inputFile;

    public MediaUploadWaiter(int currentAccount, String path) {
        super(currentAccount);
        this.path = path;

        notifications.add(NotificationCenter.fileUploaded);
        notifications.add(NotificationCenter.fileUploadFailed);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id != NotificationCenter.fileUploaded && id != NotificationCenter.fileUploadFailed) {
            return;
        }

        if (!TextUtils.equals(path, (String) args[0])) {
            return;
        }

        if (id == NotificationCenter.fileUploaded) {
            inputFile = (TLGen_InputFile) args[1];
        }

        unsubscribe();
    }
}
