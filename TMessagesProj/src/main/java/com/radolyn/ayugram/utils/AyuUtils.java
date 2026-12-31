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

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Process;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableString;

import com.exteragram.messenger.utils.text.LocaleUtils;

import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;

public class AyuUtils {
    public static String generateRandomString(int length) {
        return Utilities.generateRandomString(length).toLowerCase();
    }

    public static CharSequence htmlToString(String text) {
        Spannable htmlParsed;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            htmlParsed = new SpannableString(Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY));
        } else {
            htmlParsed = new SpannableString(Html.fromHtml(text));
        }

        return LocaleUtils.formatWithURLs(htmlParsed);
    }

    public static void killApplication(Activity activity) {
        activity.finishAndRemoveTask();
        int pid = Process.myPid();
        Process.killProcess(pid);
    }

    public static void restartApplication() {
        var fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null) {
            return;
        }
        var context = fragment.getContext();
        var packageManager = context.getPackageManager();
        var intent = packageManager.getLaunchIntentForPackage(context.getPackageName());
        var componentName = intent == null ? null : intent.getComponent();
        var mainIntent = Intent.makeRestartActivityTask(componentName);
        mainIntent.setPackage(context.getPackageName());
        context.startActivity(mainIntent);
        Runtime.getRuntime().exit(0);
    }
}
