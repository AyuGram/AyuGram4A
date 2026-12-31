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

package com.radolyn.ayugram.controllers.messages;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuInfra;
import com.radolyn.ayugram.database.AyuData;

import com.radolyn.ayugram.utils.AyuLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

public class AttachmentsCacheManager {

    private static final long BYTES_PER_GB = 1024L * 1024L * 1024L;

    private static final AtomicBoolean cleaningUp = new AtomicBoolean(false);

    static void deleteUnreferencedMedia(String mediaPath) {
        if (TextUtils.isEmpty(mediaPath) || AyuData.getDeletedMessageDao().hasMediaReference(mediaPath)) {
            return;
        }
        var file = new File(mediaPath);
        try {
            if (file.isFile() && !isProtectedFile(file) && isFileWithinDirectory(file, AyuConfig.getSavePathJava().getCanonicalPath())) {
                if (!file.delete()) {
                    file.deleteOnExit();
                }
            }
        } catch (Exception e) {
            AyuLog.e("deleteUnreferencedMedia", e);
        }
    }

    public static void clearAll() {
        var time = (int) (System.currentTimeMillis() / 1000);
        Utilities.clearDir(AyuConfig.getSavePathJava().getAbsolutePath(), 0, time, true);
        AyuInfra.initializeAttachmentsFolder();

        AyuData.getDeletedMessageDao().clearAllMediaPaths();
        AyuData.getEditedMessageDao().clearAllMediaPaths();
    }

    public static void cleanUp() {
        if (!cleaningUp.compareAndSet(false, true)) {
            return;
        }

        try {
            if (AyuConfig.getSaveMediaMaxCacheSize() == Integer.MAX_VALUE) {
                return;
            }

            var currentSize = calculateCurrentCacheSize();
            var limit = calculateCacheSizeLimit();

            while (currentSize > limit) {
                var messages = AyuData.getDeletedMessageDao().getMessagesForCleanUp();
                if (messages == null || messages.isEmpty()) {
                    break;
                }

                var saveDir = AyuConfig.getSavePathJava();
                var basePath = saveDir.getCanonicalPath();

                var deletedAny = false;
                for (var message : messages) {
                    if (TextUtils.isEmpty(message.mediaPath)) {
                        continue;
                    }

                    var file = new File(message.mediaPath);
                    if (!isFileWithinDirectory(file, basePath)) {
                        continue;
                    }

                    var deletedSize = deleteAttachmentFile(message.mediaPath);
                    if (deletedSize > 0) {
                        deletedAny = true;
                        currentSize -= deletedSize;
                        AyuLog.d("Deleted attachment file: " + message.mediaPath + ", size: " + deletedSize + " as a part of cleanup.");
                    }

                    if (currentSize <= limit) {
                        break;
                    }
                }

                if (!deletedAny) {
                    AyuLog.d("Attachments cleanup: no more deletable attachment files found in database.");
                    break;
                }
            }

            if (currentSize > limit) {
                var saveDir = AyuConfig.getSavePathJava();
                var basePath = saveDir.getCanonicalPath();

                var fileIterator = findOldestFiles(saveDir, basePath);
                while (fileIterator.hasNext() && currentSize > limit) {
                    var file = fileIterator.next();

                    var size = file.length();
                    if (file.delete()) {
                        currentSize -= size;
                        AyuLog.d("Deleted dangling attachment file: " + file.getAbsolutePath() + ", size: " + size + " as a part of cleanup.");
                    }
                }
            }

            AyuInfra.initializeAttachmentsFolder();
        } catch (Throwable e) {
            AyuLog.e("attachmentsCleanUp", e);
        } finally {
            cleaningUp.set(false);
        }
    }

    private static long calculateCurrentCacheSize() {
        return Utilities.getDirSize(AyuConfig.getSavePathJava().getAbsolutePath(), 0, true);
    }

    private static long calculateCacheSizeLimit() {
        return AyuConfig.getSaveMediaMaxCacheSize() * BYTES_PER_GB;
    }

    private static long deleteAttachmentFile(String mediaPath) {
        var file = new File(mediaPath);
        if (isProtectedFile(file)) {
            return 0;
        }
        if (!file.exists()) {
            updateDatabaseAfterDeletion(mediaPath);
            return 0;
        }

        var size = file.length();
        if (file.delete()) {
            updateDatabaseAfterDeletion(mediaPath);
            return size;
        }

        return 0;
    }

    private static void updateDatabaseAfterDeletion(String mediaPath) {
        AyuData.getDeletedMessageDao().deleteMediaByPath(mediaPath);
        AyuData.getEditedMessageDao().deleteMediaByPath(mediaPath);
    }

    private static Iterator<File> findOldestFiles(File dir, String basePath) {
        var files = dir.listFiles();
        if (files == null || files.length == 0) {
            return Collections.emptyIterator();
        }

        var validFiles = new ArrayList<File>();
        for (var file : files) {
            if (!file.isFile() || isProtectedFile(file) || isSymlink(file) || !isFileWithinDirectory(file, basePath)) {
                continue;
            }
            validFiles.add(file);
        }

        validFiles.sort(Comparator.comparingLong(File::lastModified));
        return validFiles.iterator();
    }

    private static boolean isProtectedFile(File file) {
        return ".nomedia".equals(file.getName());
    }

    private static boolean isSymlink(File file) {
        try {
            var parent = file.getParentFile();
            var canonicalInParent = parent == null
                    ? file
                    : new File(parent.getCanonicalFile(), file.getName());
            return !canonicalInParent.getCanonicalFile().equals(canonicalInParent.getAbsoluteFile());
        } catch (Exception e) {
            return true;
        }
    }

    private static boolean isFileWithinDirectory(File file, String basePath) {
        try {
            var canonicalPath = file.getCanonicalPath();
            return canonicalPath.startsWith(basePath + File.separator) || canonicalPath.equals(basePath);
        } catch (Exception e) {
            return false;
        }
    }
}
