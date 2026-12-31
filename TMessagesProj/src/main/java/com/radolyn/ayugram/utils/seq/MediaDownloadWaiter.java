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
import java.util.Collection;

public class MediaDownloadWaiter extends SyncWaiter {

    private final ArrayList<String> fileNames;

    public MediaDownloadWaiter(int currentAccount, Collection<String> fileNames) {
        super(currentAccount);
        this.fileNames = new ArrayList<>(fileNames);

        notifications.add(NotificationCenter.fileLoaded);
        notifications.add(NotificationCenter.fileLoadFailed);
    }

    private void process(String name) {
        if (TextUtils.isEmpty(name)) {
            return;
        }

        synchronized (fileNames) {
            for (var iterator = fileNames.iterator(); iterator.hasNext(); ) {
                var fileName = iterator.next();
                if (TextUtils.equals(name, fileName)) {
                    iterator.remove();
                    break;
                }
            }

            if (!fileNames.isEmpty()) {
                return;
            }
        }

        unsubscribe();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.fileLoaded || id == NotificationCenter.fileLoadFailed) {
            process((String) args[0]);
        }
    }
}
