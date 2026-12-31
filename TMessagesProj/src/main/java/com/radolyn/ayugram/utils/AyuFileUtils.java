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

package com.radolyn.ayugram.utils;

import android.graphics.BitmapFactory;
import android.text.TextUtils;

import androidx.core.util.Pair;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;

public class AyuFileUtils {
    public static boolean moveOrCopyFile(File from, File to, boolean copyOnly) {
        boolean success = false;

        if (!copyOnly) {
            try {
                success = from.renameTo(to);
            } catch (Throwable e) {
                AyuLog.e(e);
            }
        }

        if (!success) {
            try {
                success = AndroidUtilities.copyFile(from, to);
            } catch (Throwable e) {
                AyuLog.e(e);
            }
        }

        return success;
    }

    public static String removeExtension(String filename) {
        if (TextUtils.isEmpty(filename)) {
            return filename;
        }

        int index = filename.lastIndexOf('.');
        if (index == -1) {
            return filename;
        }

        return filename.substring(0, index);
    }

    public static String getExtension(String filename) {
        if (TextUtils.isEmpty(filename)) {
            return "";
        }

        int index = filename.lastIndexOf('.');
        if (index == -1) {
            return "";
        }

        return filename.substring(index);
    }

    public static String getFilename(TLObject obj) {
        String filename = null;
        if (obj instanceof TLRPC.Message && ((TLRPC.Message) obj).media != null) {
            filename = FileLoader.getDocumentFileName(((TLRPC.Message) obj).media.document);
        }

        if (obj instanceof TLRPC.Document) {
            filename = FileLoader.getDocumentFileName((TLRPC.Document) obj);
        }
        if (obj instanceof TLRPC.PhotoSize) {
            filename = FileLoader.getAttachFileName(obj);
        }

        if (TextUtils.isEmpty(filename) && obj instanceof TLRPC.Message) {
            filename = FileLoader.getMessageFileName((TLRPC.Message) obj);
        }
        if (TextUtils.isEmpty(filename)) {
            filename = "unnamed";
        }

        var f = removeExtension(filename);

        if (obj instanceof TLRPC.Message && ((TLRPC.Message) obj).media instanceof TLRPC.TL_messageMediaPhoto && ((TLRPC.Message) obj).media.photo.sizes != null && !((TLRPC.Message) obj).media.photo.sizes.isEmpty()) {
            var photoSize = FileLoader.getClosestPhotoSizeWithSize(((TLRPC.Message) obj).media.photo.sizes, AndroidUtilities.getPhotoSize(true));

            if (photoSize != null) {
                f += "#" + photoSize.w + "x" + photoSize.h;
            }
        }

        f += "@" + AyuUtils.generateRandomString(6);
        f += getExtension(filename);

        return f;
    }

    public static String getReadableFilename(String name) {
        var ext = getExtension(name);
        var index = name.lastIndexOf("@");
        if (index == -1) {
            return name;
        }

        return name.substring(0, index) + ext;
    }

    public static Pair<Integer, Integer> extractImageSizeFromName(String name) {
        var start = name.lastIndexOf("#") + 1;
        if (start == 0) {
            return null;
        }

        var end = name.lastIndexOf("@");
        if (end == -1) {
            return null;
        }

        try {
            var size = name.substring(start, end).split("x");
            var w = Integer.parseInt(size[0]);
            var h = Integer.parseInt(size[1]);

            return new Pair<>(w, h);
        } catch (Exception e) {
            return null;
        }
    }

    public static Pair<Integer, Integer> extractImageSizeFromFile(String path) {
        try {
            var options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);

            var w = options.outWidth;
            var h = options.outHeight;

            return new Pair<>(w, h);
        } catch (Exception e) {
            return null;
        }
    }
}
