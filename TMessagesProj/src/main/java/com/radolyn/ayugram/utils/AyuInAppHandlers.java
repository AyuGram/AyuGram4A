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

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import com.exteragram.messenger.badges.BadgesController;
import com.exteragram.messenger.utils.network.RemoteUtils;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.preferences.AyuMainPreferencesActivity;
import com.radolyn.ayugram.preferences.FiltersListPreferencesActivity;
import com.radolyn.ayugram.preferences.FiltersPreferencesActivity;
import com.radolyn.ayugram.preferences.utils.DatabaseImportExportBottomSheet;
import com.radolyn.ayugram.utils.android.AudioOutputManager;
import com.radolyn.ayugram.utils.android.AyuVendorUtils;
import com.radolyn.ayugram.utils.filters.AyuFilterUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.EmptyCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.PhotoViewer;

import java.util.HashMap;
import java.util.HashSet;

public class AyuInAppHandlers {
    private static final HashSet<String> dangerous;
    private static final HashMap<String, Integer> jumpscares;

    private static final String jumpscaresChannel;

    static {
        dangerous = new HashSet<>();
        jumpscares = new HashMap<String, Integer>();

        var keys = RemoteUtils.getStringListConfigValue(RemoteUtils.Ayu.JUMPSCARES_KEYS, AyuConstants.DEFAULT_JUMPSCARES_KEYS);
        var values = RemoteUtils.getStringListConfigValue(RemoteUtils.Ayu.JUMPSCARES_VALUES, AyuConstants.DEFAULT_JUMPSCARES_VALUES);

        for (var i = 0; i < keys.size(); i++) {
            try {
                jumpscares.put(keys.get(i), Integer.valueOf(values.get(i)));
            } catch (Exception e) {
            }
        }

        jumpscaresChannel = RemoteUtils.getStringConfigValue(RemoteUtils.Ayu.JUMPSCARES_CHANNEL, AyuConstants.DEFAULT_JUMPSCARES_CHANNEL);

        for (var subpath : jumpscares.keySet()) {
            dangerous.add("tg://ayu" + subpath);
        }
        dangerous.add("tg://ayu/push");
        dangerous.add("tg://ayu/pushes");
    }

    public static void handleAyu(BaseFragment fragment) {
        if (fragment == null) {
            return;
        }

        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.SecretMessageTecno)).show();
    }

    public static void handleXiaomi(BaseFragment fragment) {
        if (fragment == null) {
            return;
        }

        if (AyuVendorUtils.isMIUI() || AyuVendorUtils.isHyperOS()) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.SecretMessageXiaomiFailure)).show();

            Intent intent = new Intent(Intent.ACTION_DELETE);
            intent.setData(Uri.parse("package:" + BuildConfig.APPLICATION_ID));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ApplicationLoader.applicationContext.startActivity(intent);
        } else if (AyuVendorUtils.isXiaomi()) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.SecretMessageXiaomiWarning)).show();

            AndroidUtilities.runOnUIThread(() -> AyuUtils.killApplication(LaunchActivity.instance), 5000);
        } else {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.SecretMessageXiaomiSuccess)).show();
        }
    }

    public static void handleAyuPath(String url, BaseFragment fragment) {
        var path = url.replace("tg://ayu", "");

        if (TextUtils.isEmpty(path)) {
            handleAyu(fragment);
        } else if (path.equals("/settings") || path.equals("/preferences") || path.equals("/prefs")) {
            fragment.presentFragment(new AyuMainPreferencesActivity());
        } else if (path.equals("/filters")) {
            fragment.presentFragment(new FiltersPreferencesActivity());
        } else if (path.startsWith("/filters/import/")) {
            var split = path.split("/");
            if (split.length > 3) {
                var service = split[3];
                if (RemoteUtils.getStringSetConfigValue(RemoteUtils.Ayu.ALLOWED_PASTE_SERVICES, AyuConstants.ALLOWED_PASTE_SERVICES).contains(service)) {
                    var filtersUrl = "https://" + path.replace("/filters/import/", "");
                    AyuFilterUtils.importFromLink(null, fragment, filtersUrl);
                }
            }
        } else if (path.startsWith("/filter/")) {
            var dialogId = path.replace("/filter/", "");
            if (!TextUtils.isEmpty(dialogId)) {
                try {
                    var id = Long.parseLong(dialogId);
                    fragment.presentFragment(new FiltersListPreferencesActivity(id));
                } catch (Exception e) {
                    return;
                }
            }
        } else if (path.equals("/db_export")) {
            if (fragment.getParentActivity() != null) {
                new DatabaseImportExportBottomSheet(fragment, true).show();
            }
        } else if (path.equals("/db_import")) {
            if (fragment.getParentActivity() != null) {
                new DatabaseImportExportBottomSheet(fragment, false).show();
            }
        }

        if (jumpscares.containsKey(path)) {
            var messageId = jumpscares.get(path);
            if (messageId == null) {
                return;
            }

            boolean isUnclosable = true;
            try {
                isUnclosable = !BadgesController.INSTANCE.isDeveloper(UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser()) && !BadgesController.INSTANCE.isAyuModerator(UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser());
            } catch (Exception e) {
            }
            var isUnclosableFinal = isUnclosable;

            var manager = new AudioOutputManager(fragment.getContext());
            try {
                if (isUnclosableFinal) manager.beforePlay();
            } catch (Exception e) {
            }

            Browser.openUrl(fragment.getContext(), Uri.parse("https://t.me/" + jumpscaresChannel + "/" + messageId), false, false, new Browser.Progress() {
                @Override
                public void end(boolean replaced) {
                    AndroidUtilities.runOnUIThread(() -> {
                        try {
                            try {
                                if (isUnclosableFinal) manager.increaseVolume();
                            } catch (Exception e) {
                            }

                            var chatActivity = (ChatActivity) LaunchActivity.getLastFragment();
                            var cell = chatActivity.findMessageCell(messageId, false);
                            if (isUnclosableFinal)
                                chatActivity.openPhotoViewerForMessage((ChatMessageCell) cell, cell.getMessageObject2());
                            else chatActivity.setHighlightMessageId(messageId);
                            var duration = cell.getMessageObject2().getDuration();

                            var progressDialog = new AlertDialog(chatActivity.getContext(), AlertDialog.ALERT_TYPE_LOADING);
                            progressDialog.setCanceledOnTouchOutside(false);
                            progressDialog.setCancelable(false);
                            progressDialog.setCanCancel(false);
                            if (isUnclosableFinal) progressDialog.show();
                            progressDialog.setContentView(new EmptyCell(chatActivity.getContext()));

                            if (isUnclosableFinal) AndroidUtilities.runOnUIThread(() -> {
                                try {
                                    progressDialog.dismiss();
                                } catch (Exception e) {
                                }

                                try {
                                    manager.decreaseVolume();
                                } catch (Exception e) {
                                }

                                try {
                                    manager.afterPlay();
                                } catch (Exception e) {
                                }

                                try {
                                    PhotoViewer.getInstance().closePhoto(true, false);
                                } catch (Exception e) {
                                }

                                AndroidUtilities.runOnUIThread(() -> {
                                    try {
                                        chatActivity.finishFragment(true);
                                    } catch (Exception e) {
                                    }
                                }, 150);
                            }, (int) duration * 1000L + 500L);
                        } catch (Exception e) {
                        }
                    }, 700);
                }
            });
        }

        if (path.equals("/pushes") || path.equals("/push")) {
            AyuConfig.setKeepAliveService(true);

            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                SharedPreferences preferences = MessagesController.getNotificationsSettings(a);
                SharedPreferences.Editor editor = preferences.edit();
                editor.putBoolean("pushService", true);
                editor.putBoolean("pushConnection", true);
                editor.apply();
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    LaunchActivity.instance.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                } catch (Throwable e) {
                }
            }

            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.UtilityRestartRequired)).show();
            AndroidUtilities.runOnUIThread(() -> AyuUtils.killApplication(LaunchActivity.instance), 5500);
        }
    }

    public static void handleNekogram(BaseFragment fragment) {
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.SecretMessageNekogram) + " Meow :3").show();
    }

    public static boolean isDangerous(String url) {
        if (!url.startsWith("tg://")) {
            return false;
        }

        if (url.contains("?")) {
            url = url.substring(0, url.indexOf("?"));
        }

        url = url.toLowerCase();

        return dangerous.contains(url);
    }

    public static boolean canProceedWithDangerous(MessageObject messageObject) {
        if (messageObject.isOutOwner()) {
            return true;
        }
        return canProceedWithDangerous(messageObject.getFromPeerObject());
    }

    public static boolean canProceedWithDangerous(TLObject fromPeer) {
        if (fromPeer instanceof TLGen_User user) {
            return BadgesController.INSTANCE.isDeveloper(user) || BadgesController.INSTANCE.isAyuModerator(user);
        } else if (fromPeer instanceof TLGen_Chat chat) {
            return BadgesController.INSTANCE.isExtera(chat);
        } else if (fromPeer == null) {
            return false;
        }
        return false;
    }
}
