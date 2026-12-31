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

import android.os.Build;

import org.telegram.messenger.XiaomiUtilities;

public class AyuVendorUtils {
    public static boolean isMIUI() {
        return XiaomiUtilities.isMIUI();
    }

    public static boolean isHyperOS() {
        return XiaomiUtilities.isHyperOS();
    }

    public static boolean isXiaomi() {
        var vendor = Build.MANUFACTURER.toLowerCase();

        return vendor.startsWith("xiaomi") || vendor.startsWith("redmi") || vendor.startsWith("poco");
    }
}
