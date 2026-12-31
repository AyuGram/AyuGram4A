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

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.messages.SaveMessageRequest;
import com.radolyn.ayugram.utils.AyuFileUtils;
import com.radolyn.ayugram.utils.AyuMessageUtils;
import com.radolyn.ayugram.utils.seq.AyuSequentialUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BaseController;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;

public class AyuAttachments extends BaseController {
    private static final AyuAttachments[] Instance = new AyuAttachments[UserConfig.MAX_ACCOUNT_COUNT];

    public AyuAttachments(int num) {
        super(num);
    }

    public static AyuAttachments getInstance(int num) {
        AyuAttachments localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuAttachments.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuAttachments(num);
                }
            }
        }
        return localInstance;
    }

    public String getExistingPath(TLRPC.Message message, boolean tryLoad) {
        return getExistingPath(new MessageObject(currentAccount, message, false, true), tryLoad);
    }

    public String getExistingPath(MessageObject messageObject, boolean tryLoad) {
        var fileLoader = FileLoader.getInstance(messageObject.currentAccount);
        var fileSize = AyuMessageUtils.getMessageSize(messageObject);

        String path = messageObject.messageOwner.attachPath;
        if (!TextUtils.isEmpty(path)) {
            File temp = new File(path);
            if (!temp.exists() || temp.length() != fileSize || temp.isDirectory()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path)) {
            var defaultPath = fileLoader.getPathToMessage(messageObject.messageOwner).toString();
            File temp = new File(defaultPath);
            if (temp.exists() && temp.length() == fileSize && !temp.isDirectory()) {
                path = defaultPath;
            } else if (!TextUtils.isEmpty(defaultPath)) {
                var res = tryEncrypted(temp, new File(defaultPath), !tryLoad);
                if (!res.getAbsolutePath().equals("/")) {
                    return res.getAbsolutePath();
                }
            }
        }
        if (TextUtils.isEmpty(path)) {
            path = fileLoader.getPathToAttach(messageObject.getDocument(), null, false).toString();
            File temp = new File(path);
            if (!temp.exists() || temp.length() != fileSize || temp.isDirectory()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path)) {
            path = fileLoader.getPathToAttach(messageObject.getDocument(), null, true).toString();
            File temp = new File(path);
            if (!temp.exists() || temp.length() != fileSize || temp.isDirectory()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path) && messageObject.messageOwner.media != null) {
            path = fileLoader.getPathToAttach(messageObject.messageOwner.media.photo, null, false).toString();
            File temp = new File(path);
            if (!temp.exists() || temp.isDirectory()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path) && messageObject.messageOwner.media != null) {
            path = fileLoader.getPathToAttach(messageObject.messageOwner.media.photo, null, true).toString();
            File temp = new File(path);
            if (!temp.exists() || temp.isDirectory()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path)) {
            var media = AyuMessageUtils.getMedia(messageObject.messageOwner);
            if (media != null) {
                path = fileLoader.getPathToAttach(media, null, false).toString();
                File temp = new File(path);
                if (!temp.exists() || temp.isDirectory()) {
                    path = null;
                }
            }
        }

        if (tryLoad && TextUtils.isEmpty(path)) {
            if (Thread.currentThread() == ApplicationLoader.applicationHandler.getLooper().getThread()) {
                return "/";
            }

            if (ApplicationLoader.isConnectedToWiFi()) {
                if (fileSize > AyuConfig.getSaveMediaOnWiFiLimit()) {
                    return "/";
                }
            } else {
                if (fileSize > AyuConfig.getSaveMediaOnCellularDataLimit()) {
                    return "/";
                }
            }

            AyuSequentialUtils.loadDocumentsSync(messageObject.currentAccount, new ArrayList<>() {{
                add(messageObject);
            }});
            return getExistingPath(messageObject, false);
        }

        // well, at least return path so a caller can get a filename
        if (TextUtils.isEmpty(path) || new File(path).isDirectory()) {
            path = fileLoader.getPathToMessage(messageObject.messageOwner).toString();
        }
        if (TextUtils.isEmpty(path) || new File(path).isDirectory()) {
            path = fileLoader.getPathToAttach(messageObject.getDocument(), null, false).toString();
        }
        if (TextUtils.isEmpty(path) || new File(path).isDirectory()) {
            path = fileLoader.getPathToAttach(messageObject.getDocument(), null, true).toString();
        }
        if (TextUtils.isEmpty(path) || new File(path).isDirectory()) {
            var media = AyuMessageUtils.getMedia(messageObject.messageOwner);
            if (media != null) {
                path = fileLoader.getPathToAttach(media, null, false).toString();
            }
        }
        if (TextUtils.isEmpty(path) || new File(path).isDirectory()) {
            path = "/";
        }

        return path;
    }

    public String getExistingPath(MessageObject messageObject) {
        return getExistingPath(messageObject, true);
    }

    public String getExistingPathPhoto(TLRPC.TL_photoSize photo) {
        var fileLoader = FileLoader.getInstance(currentAccount);

        String path = "";
        if (TextUtils.isEmpty(path)) {
            path = fileLoader.getPathToAttach(photo, null, false, false).toString();
            File temp = new File(path);
            if (!temp.exists()) {
                path = null;
            }
        }
        if (TextUtils.isEmpty(path)) {
            path = fileLoader.getPathToAttach(photo, null, true, false).toString();
        }

        return path;
    }

    public File processThumb(TLRPC.TL_photoSize thumb) {
        var attachPathFile = new File(getExistingPathPhoto(thumb));

        var f = AyuFileUtils.getFilename(thumb);
        var dest = new File(AyuConfig.getSavePathJava(), f);

        return copyFile(attachPathFile, dest, true);
    }

    public File processAttachment(SaveMessageRequest prefs) {
        return processAttachment(prefs, prefs.isForce());
    }

    public File processAttachment(SaveMessageRequest prefs, boolean copyOnly) {
        var msg = prefs.getMessage();

        var attachPathFile = new File(getExistingPath(new MessageObject(currentAccount, msg, false, true)));

        var f = AyuFileUtils.getFilename(msg);
        var dest = new File(AyuConfig.getSavePathJava(), f);

        return copyFile(attachPathFile, dest, copyOnly);
    }

    private File copyFile(File attachPathFile, File dest, boolean copyOnly) {
        File result = new File("/");

        if (attachPathFile.exists() && !attachPathFile.isDirectory()) {
            boolean success = false;
            try {
                success = AyuFileUtils.moveOrCopyFile(attachPathFile, dest, copyOnly);
            } catch (Throwable ignored) {
            }

            if (success) {
                result = new File(dest.getAbsolutePath());
            }
        } else {
            result = tryEncrypted(attachPathFile, dest, false);
        }

        return result;
    }

    private File tryEncrypted(File attachPathFile, File dest, boolean lightOnly) {
        var possibleEncrypted = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), attachPathFile.getName() + ".enc");
        if (!possibleEncrypted.exists() || lightOnly && possibleEncrypted.length() > 1024 * 1024 * 8) {
            return new File("/");
        }

        var keyFile = new File(FileLoader.getInternalCacheDir(), possibleEncrypted.getName() + ".key");

        if (keyFile.exists() && possibleEncrypted.length() > 0 && keyFile.length() > 0) {
            try {
                try (var stream = new EncryptedFileInputStream(possibleEncrypted, keyFile)) {
                    try (var outStream = new FileOutputStream(dest)) {
                        var buffer = new byte[1024];
                        int read;
                        while ((read = stream.read(buffer)) != -1) {
                            outStream.write(buffer, 0, read);
                        }

                        return dest;
                    }
                }
            } catch (Exception e) {
                dest.delete();
            }
        }

        return new File("/");
    }

    public boolean shouldSaveMedia(SaveMessageRequest prefs) {
        if (!AyuConfig.getSaveMedia()) {
            return false;
        }

        var message = prefs.getMessage();
        if (message == null || message.media == null) {
            return false;
        }

        if (DialogObject.isUserDialog(prefs.getDialogId()) || DialogObject.isEncryptedDialog(prefs.getDialogId())) {
            return AyuConfig.getSaveMediaInPrivateChats();
        }

        var chat = getMessagesController().getChat(Math.abs(prefs.getDialogId()));
        if (chat == null) {
            chat = getMessagesStorage().getChatSync(Math.abs(prefs.getDialogId()));
            if (chat != null) {
                getMessagesController().putChat(chat, true);
            }
        }
        if (chat == null) {
            return true;
        }
        var isPublic = ChatObject.isPublic(chat);

        if (ChatObject.isChannelAndNotMegaGroup(chat)) {
            return isPublic ? AyuConfig.getSaveMediaInPublicChannels() : AyuConfig.getSaveMediaInPrivateChannels();
        }

        return isPublic ? AyuConfig.getSaveMediaInPublicGroups() : AyuConfig.getSaveMediaInPrivateGroups();
    }
}
