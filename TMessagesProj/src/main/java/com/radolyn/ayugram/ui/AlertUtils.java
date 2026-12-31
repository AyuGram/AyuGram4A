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

package com.radolyn.ayugram.ui;

import com.radolyn.ayugram.AyuConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

public class AlertUtils {
    public static void showFirstLaunchAlert(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle(LocaleController.getString(R.string.AppName));
        builder.setMessage(AndroidUtilities.replaceTags(LocaleController.getString(R.string.FirstLaunchAlert)));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);
        builder.setNeutralButton("@ayugramreleases", (v, v1) -> MessagesController.getInstance(UserConfig.selectedAccount).openByUserName("ayugramreleases", fragment, 1));

        AndroidUtilities.runOnUIThread(() -> {
            if (AyuConfig.getSawFirstLaunchAlert() || fragment.isPaused() || fragment.getVisibleDialog() != null) {
                return;
            }
            AyuConfig.setSawFirstLaunchAlert(true);
            fragment.showDialog(builder.create());
        }, 2500);
    }

    public static void showExteraChatsAlert(BaseFragment fragment, String username) {
        showExteraChatsAlert(fragment, () -> MessagesController.getInstance(UserConfig.selectedAccount).openByUserName(username, fragment, 1));
    }

    public static void showExteraChatsAlert(BaseFragment fragment, Runnable onContinue) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle(LocaleController.getString(R.string.AppName));
        builder.setMessage(AndroidUtilities.replaceTags(LocaleController.getString(R.string.ExteraChatsAlert)));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), (v, v1) -> onContinue.run());
        builder.setNeutralButton("@ayugramchat", (v, v1) -> MessagesController.getInstance(UserConfig.selectedAccount).openByUserName("ayugramchat", fragment, 1));

        AyuConfig.setSawExteraChatsAlert(true);

        fragment.showDialog(builder.create());
    }

    public static void showLocalPremiumAlert(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle(LocaleController.getString(R.string.AppName));
        builder.setMessage(AndroidUtilities.replaceTags(LocaleController.getString(R.string.LocalPremiumAlert)));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), null);

        AyuConfig.setSawLocalPremiumAlert(true);

        AndroidUtilities.runOnUIThread(() -> fragment.showDialog(builder.create()), 350);
    }
}
