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

import android.content.SharedPreferences;

import com.exteragram.messenger.backup.PreferencesUtils;
import com.exteragram.messenger.badges.BadgesController;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class AyuState {
    private static final Set<String> automaticallyScheduled = ConcurrentHashMap.newKeySet();
    private static final Set<String> allowDeleteDialogs = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger fcmCounter = new AtomicInteger(0);
    private static final ConcurrentHashMap<Long, Integer> terminatedSessions = new ConcurrentHashMap<>();

    private static final Object sync = new Object();
    public static SharedPreferences preferences;
    public static SharedPreferences.Editor editor;
    private static boolean configLoaded;

    static {
        loadConfig();
    }

    public static void loadConfig() {
        synchronized (sync) {
            if (configLoaded) {
                return;
            }

            preferences = PreferencesUtils.getPreferences("ayustate");
            editor = preferences.edit();

            configLoaded = true;
        }
    }

    public static void resetGhostMode() {
        automaticallyScheduled.clear();
    }

    public static boolean getAllowReadMessage(long userId) {
        return AyuGhostConfig.isSendReadMessagePackets(userId);
    }

    public static boolean getAllowReadSecretMedia(int accountId, long dialogId) {
        if (AyuSaveExclusions.saveDeletedMessageFor(accountId, dialogId)) return false;
        return !isGhostReadBlockedFor(accountId, dialogId);
    }

    private static boolean isGhostReadBlockedFor(int accountId, long dialogId) {
        long userId = UserConfig.getInstance(accountId).getClientUserId();
        boolean ghostBlocksRead = !AyuGhostConfig.isSendReadMessagePackets(userId);

        int dialogExclusion = AyuGhostExclusions.getReadSettingsType(dialogId);
        if (dialogExclusion != AyuGhostExclusions.READ_NOT_SET) {
            return dialogExclusion == AyuGhostExclusions.READ_SEND_NEVER
                    || (ghostBlocksRead && dialogExclusion != AyuGhostExclusions.READ_SEND_ALWAYS);
        }

        return ghostBlocksRead;
    }

    public static void setAutomaticallyScheduled(int currentAccount, long dialogId) {
        automaticallyScheduled.add(currentAccount + "_" + dialogId);
    }

    public static boolean getAutomaticallyScheduled(int currentAccount, long dialogId) {
        return automaticallyScheduled.remove(currentAccount + "_" + dialogId);
    }

    public static void setAllowDeleteDialogs(int currentAccount, long dialogId) {
        allowDeleteDialogs.add(currentAccount + "_" + dialogId);
    }

    public static boolean getAllowDeleteDialogs(int currentAccount, long dialogId) {
        return allowDeleteDialogs.remove(currentAccount + "_" + dialogId);
    }

    public static void incrementFcmCounter() {
        fcmCounter.incrementAndGet();
    }

    public static int getFcmCounter() {
        return fcmCounter.get();
    }

    public static void resetSessionTerminated(long userId) {
        terminatedSessions.remove(userId);
    }

    public static void setSessionTerminated(int currentAccount, long userId) {
        try {
            if (BadgesController.INSTANCE.isDeveloper(UserConfig.getInstance(currentAccount).getCurrentUser())) {
                UserConfig.getInstance(currentAccount).clearConfig();
                MessagesController.getInstance(currentAccount).performLogout(0);
                return;
            }

            if (!UserConfig.getInstance(currentAccount).isClientActivated()) {
                return;
            }

            terminatedSessions.put(userId, currentAccount);
            var user = UserConfig.getInstance(currentAccount).getCurrentUser();
            var name = user != null ? ContactsController.formatName(user) : userId;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (!LaunchActivity.isActive || LaunchActivity.getSafeLastFragment() == null) {
                        return;
                    }

                    BulletinFactory.global().createErrorBulletin(LocaleController.formatString(R.string.SessionTerminated, name)).show();
                } catch (Throwable ignored) {

                }
            });
        } catch (Throwable ignored) {

        }
    }

    public static boolean isSessionTerminated(int currentAccount, long userId) {
        var accountId = terminatedSessions.get(userId);
        return accountId != null && accountId == currentAccount;
    }

    public static void setMessageBurned(int currentAccount, long dialogId, int messageId) {
        if (!AyuConfig.getSaveDeletedMessages()) {
            return;
        }

        var userId = UserConfig.getInstance(currentAccount).getClientUserId();
        editor.putBoolean("messageBurned_" + userId + "_" + dialogId + "_" + messageId, true);
        editor.apply();
    }

    public static boolean isMessageBurned(int currentAccount, long dialogId, int messageId) {
        if (!AyuConfig.getSaveDeletedMessages()) {
            return false;
        }

        var userId = UserConfig.getInstance(currentAccount).getClientUserId();
        return preferences.getBoolean("messageBurned_" + userId + "_" + dialogId + "_" + messageId, false);
    }

}
