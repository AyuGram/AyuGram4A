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

package com.radolyn.ayugram;

import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;

import com.radolyn.ayugram.controllers.AyuFilterCacheController;
import com.radolyn.ayugram.utils.AyuUtils;
import com.radolyn.ayugram.utils.fcm.CloudMessagingUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import com.radolyn.ayugram.utils.AyuLog;

import java.io.File;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Formatter;

public class AyuInfra {
    private static final String[] EXPECTED_SIGNATURES = new String[]{"dbe511bc799a0d56b6dc20416af7b141416fa7ef"};
    private static final String[] EXPECTED_PACKAGE_NAMES = new String[]{"com.radolyn.ayugram", "org.telegram.messenger", "org.telegram.messenger.web"};
    private static Boolean isModified;

    public static void init() {
        AyuFilterCacheController.rebuildCache();

        initializeAttachmentsFolder();

        if (isModified()) {
            AyuLog.d("AyuGram is modified");
        }
    }

    public static boolean isModified() {
        if (isModified == null) {
            isModified = isAppModified();
        }
        return isModified;
    }

    public static String getVersionString() {
        var builder = new StringBuilder();

        builder.append("AyuGram");

        if (BuildVars.IS_LITE_VERSION) {
            builder.append(" Lite");
        }

        builder.append(' ').append(BuildVars.AYU_VERSION);

        if (CloudMessagingUtils.spoofingNeeded()) {
            builder.append(' ').append(getPackageVersion().toUpperCase());
        }

        if (isModified()) {
            builder.append(" mod \uD83D\uDC80");
        }

        return builder.toString();
    }

    private static final String PREF_LAST_NOMEDIA_SCANNED_PATH = "last_nomedia_scanned_path";

    public static void initializeAttachmentsFolder() {
        var saveDir = AyuConfig.getSavePathJava();
        var nomedia = new File(saveDir, ".nomedia");

        try {
            saveDir.mkdirs();
            if (!saveDir.isDirectory()) {
                return;
            }
            var created = false;
            if (!nomedia.exists()) {
                AndroidUtilities.createEmptyFile(nomedia);
                if (!nomedia.exists()) {
                    var tmpNomedia = new File(saveDir, "nomedia_tmp" + AyuUtils.generateRandomString(3));
                    AndroidUtilities.createEmptyFile(tmpNomedia);
                    if (tmpNomedia.exists()) {
                        if (!tmpNomedia.renameTo(nomedia)) {
                            if (!tmpNomedia.delete()) {
                                tmpNomedia.deleteOnExit();
                            }
                        }
                    }
                }
                created = nomedia.exists();
            }
            if (nomedia.exists() && ApplicationLoader.applicationContext != null) {
                var savePath = saveDir.getAbsolutePath();
                var prefs = AyuConfig.getPreferences();
                if (created || !savePath.equals(prefs.getString(PREF_LAST_NOMEDIA_SCANNED_PATH, null))) {
                    prefs.edit().putString(PREF_LAST_NOMEDIA_SCANNED_PATH, savePath).apply();
                    MediaScannerConnection.scanFile(
                            ApplicationLoader.applicationContext,
                            new String[]{nomedia.getAbsolutePath(), savePath},
                            null,
                            null
                    );
                }
            }
        } catch (Throwable e) {
            AyuLog.e(e);
        }
    }

    public static String getPackageVersion() {
        var packageName = ApplicationLoader.applicationContext.getPackageName();
        return switch (packageName) {
            case "org.telegram.messenger" -> "fcm";
            case "org.telegram.messenger.web" -> "fcmweb";
            default -> "default";
        };
    }

    private static boolean isAppModified() {
        try {
            var packageManager = ApplicationLoader.applicationLoaderInstance.getPackageManager();
            var packageInfo = packageManager
                    .getPackageInfo(ApplicationLoader.applicationContext.getPackageName(), PackageManager.GET_SIGNATURES);

            var currentPackageName = packageInfo.packageName;

            var signature = ApplicationLoader.applicationLoaderInstance.getAyuPackageManager().getOriginalSignature();

            var md = MessageDigest.getInstance("SHA-1");
            var signatureBytes = signature.toByteArray();
            var hash = md.digest(signatureBytes);
            var formatter = new Formatter();
            for (byte b : hash) {
                formatter.format("%02x", b);
            }
            var currentSignature = formatter.toString();

            return !Arrays.asList(EXPECTED_PACKAGE_NAMES).contains(currentPackageName)
                    || !Arrays.asList(EXPECTED_SIGNATURES).contains(currentSignature);
        } catch (Exception e) {
            AyuLog.e(e);
        }

        return true;
    }

    public static String getAppVersion() {
        LocalDate date = LocalDate.parse(BuildVars.AYU_VERSION, DateTimeFormatter.ofPattern("yyyyMMdd"));
        return date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"));
    }
}
