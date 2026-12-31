/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.notifications;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;
import androidx.core.app.Person;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue2;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationImageProvider;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.spoilers.SpoilerEffect;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

public final class NotificationMediaPreviewHelper {

    private static final AtomicLong TEMP_FILE_SEQ = new AtomicLong();

    private NotificationMediaPreviewHelper() {
    }

    public static boolean attachMediaPreview(
            int currentAccount,
            FileLoader fileLoader,
            DispatchQueue2 cleanupQueue,
            SpoilerEffect mediaSpoilerEffect,
            MessageObject messageObject,
            String message,
            Person person,
            NotificationCompat.MessagingStyle messagingStyle,
            boolean waitingForPasscode
    ) {
        if (waitingForPasscode || messageObject == null || messageObject.isSecretMedia()) {
            return false;
        }
        boolean isPhoto = messageObject.type == MessageObject.TYPE_PHOTO;
        boolean isSticker = messageObject.type == MessageObject.TYPE_STICKER;
        boolean isStaticSticker = isSticker && !messageObject.isVideoSticker();
        boolean isAnimatedOrVideoSticker = (isSticker && messageObject.isVideoSticker())
                || (messageObject.type == MessageObject.TYPE_ANIMATED_STICKER && !messageObject.isDice());
        boolean isVideoOrGif = !messageObject.isWebpage() && (
                messageObject.type == MessageObject.TYPE_GIF
                        || messageObject.type == MessageObject.TYPE_VIDEO
                        || messageObject.type == MessageObject.TYPE_ROUND_VIDEO
        );
        if (!isPhoto && !isStaticSticker && !isAnimatedOrVideoSticker && !isVideoOrGif) {
            return false;
        }

        File attach = null;
        File tempThumb = null;
        File fallbackThumb = null;
        String mimeType = "image/jpeg";

        if (isPhoto) {
            attach = fileLoader.getPathToMessage(messageObject.messageOwner);
            if (!attach.exists() && messageObject.hasMediaSpoilers()) {
                File strippedFile = writeStrippedThumb(messageObject.photoThumbs, messageObject);
                if (strippedFile != null) {
                    attach = strippedFile;
                    tempThumb = strippedFile;
                }
            }
        } else if (isStaticSticker) {
            mimeType = "image/webp";
            attach = fileLoader.getPathToMessage(messageObject.messageOwner);
            TLRPC.Document document = messageObject.getDocument();
            if (!attach.exists() && document != null) {
                File cacheAttach = fileLoader.getPathToAttach(document, true);
                if (cacheAttach.exists()) {
                    attach = cacheAttach;
                } else if (!TextUtils.isEmpty(cacheAttach.getName()) && !fileLoader.isLoadingFile(cacheAttach.getName())) {
                    attach = cacheAttach;
                    fileLoader.loadFile(document, messageObject, FileLoader.PRIORITY_HIGH, 1);
                }
            }
        } else {
            String thumbExt = isAnimatedOrVideoSticker ? "webp" : null;
            mimeType = isAnimatedOrVideoSticker ? "image/webp" : "image/jpeg";
            ArrayList<TLRPC.PhotoSize> thumbs = messageObject.photoThumbs;
            TLObject thumbObject = messageObject.photoThumbsObject;
            TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(thumbs, 320, false, null, true);
            if (thumb instanceof TLRPC.TL_photoCachedSize && thumb.bytes != null && thumb.bytes.length > 0
                    && thumb.location != null && !(thumb.location instanceof TLRPC.TL_fileLocationUnavailable)) {
                attach = fileLoader.getPathToAttach(thumb, thumbExt, true);
                if (!attach.exists()) {
                    writeCachedThumbAtomically(attach, thumb.bytes);
                }
            } else if (thumb != null && thumbObject != null && thumb.location != null && !(thumb.location instanceof TLRPC.TL_fileLocationUnavailable)) {
                attach = fileLoader.getPathToAttach(thumb, thumbExt, true);
                if (!attach.exists() && !isAnimatedOrVideoSticker) {
                    File imageAttach = fileLoader.getPathToAttach(thumb, thumbExt, false);
                    if (imageAttach.exists()) {
                        attach = imageAttach;
                    }
                }
                if (!attach.exists()) {
                    if (!TextUtils.isEmpty(attach.getName()) && !fileLoader.isLoadingFile(attach.getName())) {
                        ImageLocation thumbLocation = ImageLocation.getForObject(thumb, thumbObject);
                        if (thumbLocation != null && thumbLocation.location != null) {
                            fileLoader.loadFile(thumbLocation, messageObject, thumbExt, FileLoader.PRIORITY_HIGH, 1);
                        }
                    }
                    if (messageObject.hasMediaSpoilers()) {
                        File strippedFile = writeStrippedThumb(thumbs, messageObject);
                        if (strippedFile != null) {
                            attach = strippedFile;
                            tempThumb = strippedFile;
                            mimeType = "image/jpeg";
                        }
                    } else if (!isAnimatedOrVideoSticker) {
                        fallbackThumb = writeStrippedThumb(thumbs, messageObject);
                    }
                }
            } else {
                File strippedFile = writeStrippedThumb(thumbs, messageObject);
                if (strippedFile != null) {
                    attach = strippedFile;
                    tempThumb = strippedFile;
                    mimeType = "image/jpeg";
                }
            }
        }

        if (attach == null) {
            deleteQuietly(tempThumb);
            deleteQuietly(fallbackThumb);
            return false;
        }

        File blurredAttach = null;
        if (attach.exists() && messageObject.hasMediaSpoilers()) {
            blurredAttach = createBlurredAttach(attach, mediaSpoilerEffect);
            if (tempThumb != null) {
                deleteQuietly(tempThumb);
                tempThumb = null;
            }
            if (blurredAttach != null && blurredAttach.exists()) {
                attach = blurredAttach;
                mimeType = "image/jpeg";
            } else {
                deleteQuietly(blurredAttach);
                deleteQuietly(fallbackThumb);
                return false;
            }
        }

        Uri uri;
        if (attach.exists()) {
            try {
                uri = FileProvider.getUriForFile(ApplicationLoader.applicationContext, ApplicationLoader.getApplicationId() + ".provider", attach);
            } catch (Exception e) {
                FileLog.e(e);
                uri = null;
            }
            if (fallbackThumb != null) {
                deleteQuietly(fallbackThumb);
                fallbackThumb = null;
            }
        } else if (!messageObject.hasMediaSpoilers() && !TextUtils.isEmpty(attach.getName()) && fileLoader.isLoadingFile(attach.getName())) {
            Uri.Builder builder = new Uri.Builder()
                    .scheme("content")
                    .authority(NotificationImageProvider.getAuthority())
                    .appendPath("msg_media_raw")
                    .appendPath(currentAccount + "")
                    .appendPath(attach.getName())
                    .appendQueryParameter("final_path", attach.getAbsolutePath());
            if (fallbackThumb != null && fallbackThumb.exists()) {
                builder.appendQueryParameter("fallback", fallbackThumb.getAbsolutePath());
            }
            uri = builder.build();
        } else {
            uri = null;
        }

        if (uri == null) {
            deleteQuietly(blurredAttach);
            deleteQuietly(tempThumb);
            deleteQuietly(fallbackThumb);
            return false;
        }

        NotificationCompat.MessagingStyle.Message msg = new NotificationCompat.MessagingStyle.Message(
                message, ((long) messageObject.messageOwner.date) * 1000L, person
        );
        msg.setData(mimeType, uri);
        messagingStyle.addMessage(msg);

        final Uri uriFinal = uri;
        final File blurredFinal = blurredAttach;
        final File tempThumbFinal = tempThumb;
        final File fallbackFinal = fallbackThumb;
        ApplicationLoader.applicationContext.grantUriPermission("com.android.systemui", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        AndroidUtilities.runOnUIThread(() -> {
            try {
                ApplicationLoader.applicationContext.revokeUriPermission(uriFinal, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }, 20_000);
        if (blurredFinal != null || tempThumbFinal != null || fallbackFinal != null) {
            Runnable cleanup = () -> {
                deleteQuietly(blurredFinal);
                deleteQuietly(tempThumbFinal);
                deleteQuietly(fallbackFinal);
            };
            if (cleanupQueue != null) {
                cleanupQueue.postRunnable(cleanup, 20_000);
            } else {
                Utilities.globalQueue.postRunnable(cleanup, 20_000);
            }
        }

        if (!TextUtils.isEmpty(messageObject.caption)) {
            messagingStyle.addMessage(messageObject.caption, ((long) messageObject.messageOwner.date) * 1000, person);
        } else if (messageObject.hasSavedTranscription()) {
            String transcription = NotificationsController.replaceSpoilers(messageObject);
            if (TextUtils.isEmpty(transcription)) {
                transcription = messageObject.messageOwner.message;
            }
            if (!TextUtils.isEmpty(transcription)) {
                messagingStyle.addMessage(transcription, ((long) messageObject.messageOwner.date) * 1000, person);
            }
        }
        return true;
    }

    private static void writeCachedThumbAtomically(File target, byte[] bytes) {
        File parent = target.getParentFile();
        if (parent == null) {
            return;
        }
        if (!parent.exists()) {
            parent.mkdirs();
        }
        File tmp = new File(parent, target.getName() + "." + TEMP_FILE_SEQ.incrementAndGet() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(bytes);
            fos.flush();
        } catch (Exception e) {
            deleteQuietly(tmp);
            FileLog.e(e);
            return;
        }
        if (!tmp.renameTo(target) && !target.exists()) {
            deleteQuietly(tmp);
        }
    }

    private static File writeStrippedThumb(ArrayList<TLRPC.PhotoSize> thumbs, MessageObject messageObject) {
        TLRPC.TL_photoStrippedSize stripped = FileLoader.getStrippedPhotoSize(thumbs);
        if (stripped == null || stripped.bytes == null || stripped.bytes.length < 3) {
            return null;
        }
        File cacheDir = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
        if (cacheDir == null) {
            return null;
        }
        if (!cacheDir.exists()) {
            cacheDir.mkdirs();
        }
        Bitmap fallbackBitmap = ImageLoader.getStrippedPhotoBitmap(null, null);
        Bitmap bitmap = null;
        try {
            bitmap = ImageLoader.getStrippedPhotoBitmap(stripped.bytes, messageObject.isRoundVideo() ? "br" : "b");
            if (bitmap == null || bitmap == fallbackBitmap || bitmap.isRecycled()) {
                bitmap = null;
                return null;
            }
            File strippedFile = new File(
                    cacheDir,
                    "notif_thumb_" + messageObject.getDialogId() + "_" + messageObject.getId() + "_" + TEMP_FILE_SEQ.incrementAndGet() + ".jpg"
            );
            boolean saved;
            try (FileOutputStream fos = new FileOutputStream(strippedFile)) {
                saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            }
            if (saved) {
                return strippedFile;
            }
            deleteQuietly(strippedFile);
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
        return null;
    }

    private static final int MAX_BLUR_PREVIEW_SIDE = 512;

    private static File createBlurredAttach(File source, SpoilerEffect mediaSpoilerEffect) {
        File cacheDir = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
        File dir = cacheDir != null ? cacheDir : source.getParentFile();
        if (dir == null) {
            return null;
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File blurredAttach = new File(dir, source.getName() + "." + TEMP_FILE_SEQ.incrementAndGet() + ".blur.jpg");
        Bitmap bitmap = null;
        Bitmap blurBitmap = null;
        Bitmap scaledBitmap = null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(source.getAbsolutePath(), opts);
            int inSampleSize = 1;
            int maxDim = Math.max(opts.outWidth, opts.outHeight);
            while (maxDim / inSampleSize > MAX_BLUR_PREVIEW_SIDE) {
                inSampleSize <<= 1;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = inSampleSize;
            bitmap = BitmapFactory.decodeFile(source.getAbsolutePath(), opts);
            if (bitmap == null) {
                return null;
            }
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            blurBitmap = Utilities.stackBlurBitmapMax(bitmap);
            bitmap.recycle();
            bitmap = null;
            if (blurBitmap == null) {
                return null;
            }

            scaledBitmap = Bitmap.createScaledBitmap(blurBitmap, w, h, true);
            Utilities.stackBlurBitmap(scaledBitmap, 5);
            if (scaledBitmap != blurBitmap) {
                blurBitmap.recycle();
            }
            blurBitmap = null;

            Canvas canvas = new Canvas(scaledBitmap);
            int sColor = Color.WHITE;
            mediaSpoilerEffect.setColor(ColorUtils.setAlphaComponent(sColor, (int) (Color.alpha(sColor) * 0.325f)));
            mediaSpoilerEffect.setBounds(0, 0, scaledBitmap.getWidth(), scaledBitmap.getHeight());
            mediaSpoilerEffect.draw(canvas);

            boolean saved;
            try (FileOutputStream fos = new FileOutputStream(blurredAttach)) {
                saved = scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 100, fos);
            }
            if (saved) {
                return blurredAttach;
            }
            deleteQuietly(blurredAttach);
        } catch (Throwable e) {
            deleteQuietly(blurredAttach);
            FileLog.e(e);
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
            if (blurBitmap != null && !blurBitmap.isRecycled()) {
                blurBitmap.recycle();
            }
            if (scaledBitmap != null && !scaledBitmap.isRecycled()) {
                scaledBitmap.recycle();
            }
        }
        return null;
    }

    private static void deleteQuietly(File file) {
        if (file == null) {
            return;
        }
        try {
            file.delete();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
