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

package com.radolyn.ayugram.utils.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import com.exteragram.messenger.utils.system.SystemUtils;

public class StorageUtils {
    public static boolean ensureHasPermissions(Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !SystemUtils.isStoragePermissionGranted()) {
            SystemUtils.requestStoragePermission(activity);
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            activity.startActivity(intent);
            return false;
        }

        return true;
    }

    public static boolean arePermissionsGranted() {
        return (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || SystemUtils.isStoragePermissionGranted()) &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager());
    }
}
