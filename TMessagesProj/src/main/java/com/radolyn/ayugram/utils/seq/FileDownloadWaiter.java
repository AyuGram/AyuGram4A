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

import com.radolyn.ayugram.utils.AyuMessageUtils;

import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.util.ArrayList;

public class FileDownloadWaiter extends SyncWaiter {

    private final ArrayList<MessageObject> messages;
    public final Object messagesLock = new Object();

    public FileDownloadWaiter(int currentAccount, ArrayList<MessageObject> messages) {
        super(currentAccount);
        this.messages = messages;

        notifications.add(NotificationCenter.fileLoaded);
        notifications.add(NotificationCenter.fileLoadFailed);
        notifications.add(NotificationCenter.httpFileDidLoad);
        notifications.add(NotificationCenter.httpFileDidFailedLoad);
    }

    private void process(String name, File completedFile) {
        if (TextUtils.isEmpty(name)) {
            return;
        }

        synchronized (messagesLock) {
            for (var iterator = messages.iterator(); iterator.hasNext(); ) {
                var message = iterator.next();
                var possiblePaths = new ArrayList<String>();
                var document = message.getDocument();
                var photo = MessageObject.getPhoto(message.messageOwner);
                var media = AyuMessageUtils.getMedia(message.messageOwner);

                possiblePaths.add(message.getDocumentName());
                possiblePaths.add(FileLoader.getAttachFileName(document));
                possiblePaths.add(FileLoader.getAttachFileName(photo));
                possiblePaths.add(message.messageOwner.attachPath);

                var fileLoader = FileLoader.getInstance(currentAccount);
                if (document != null) {
                    possiblePaths.add(fileLoader.getPathToAttach(document).toString());
                    possiblePaths.add(fileLoader.getPathToAttach(document, true).toString());
                }
                if (photo != null) {
                    possiblePaths.add(fileLoader.getPathToAttach(photo).toString());
                    possiblePaths.add(fileLoader.getPathToAttach(photo, true).toString());
                }
                if (media != null) {
                    possiblePaths.add(fileLoader.getPathToAttach(media).toString());
                }

                var res = false;

                for (var path : possiblePaths) {
                    if (!TextUtils.isEmpty(path) && !path.endsWith("/cache") && path.contains(name)) {
                        res = true;
                        break;
                    }
                }

                if (res) {
                    if (completedFile != null && completedFile.isFile() && !completedFile.getName().equals(name + ".enc")) {
                        message.messageOwner.attachPath = completedFile.getAbsolutePath();
                    }
                    iterator.remove();
                }
            }

            if (messages.isEmpty()) {
                unsubscribe();
            }
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.fileLoaded || id == NotificationCenter.httpFileDidLoad || id == NotificationCenter.fileLoadFailed || id == NotificationCenter.httpFileDidFailedLoad) {
            var name = (String) args[0];
            var completedFile = id == NotificationCenter.fileLoaded && args.length > 1 && args[1] instanceof File file ? file : null;

            Utilities.globalQueue.postRunnable(() -> process(name, completedFile));
        }
    }
}
