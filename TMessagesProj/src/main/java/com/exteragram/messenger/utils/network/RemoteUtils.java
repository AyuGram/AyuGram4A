/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.exteragram.messenger.utils.AppUtils;
import com.exteragram.messenger.utils.chats.ChatUtils;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.utils.remote.RemoteFetcher;
import com.radolyn.ayugram.utils.remote.RemoteHttp;
import com.radolyn.ayugram.utils.remote.RemoteTelegram;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class RemoteUtils {

    public static class Ayu {
        public static final String
                FCM_CHANNEL = "fcm_channel";

        public static final String
                INTEGRITY_PASS_METHOD = "integrity_pass_method",
                INTEGRITY_PASS_RANDOM = "integrity_pass_random",
                INTEGRITY_PASS_EXCEPTION_ID = "integrity_pass_exception_id";

        public static final String
                JUMPSCARES_KEYS = "jumpscares_k",
                JUMPSCARES_VALUES = "jumpscares_v",
                JUMPSCARES_CHANNEL = "jumpscares_channel";

        public static final String
                FEED_ADS_FORCE_DISABLE = "feed_ads_force_disable";

        public static final String
                ALLOWED_PASTE_SERVICES = "allowed_paste_services";

        public static final String
                DONATES = "donates_ayu",
                DONATES_USERNAME = "donates_username";

        public static final String
                MODERATORS = "moders";

        public static final String
                UPDATES_CHANNEL_USERNAME = "updates_username",
                UPDATES_CHANNEL_ID = "updates_id";

        private static final String
                RC_TRANSPORT = "rc_transport";

        private static final long FALLBACK_THRESHOLD = 14 * 24 * 60 * 60 * 1000L;
        private static final String LAST_SUCCESSFUL_FETCH = "last_successful_fetch";
        private static final String LAST_ATTEMPT_FAILED = "last_attempt_failed";
    }

    public static final String REMOTE_CONFIG_TAG = "remote_config";
    public static final String TAG = "RemoteUtils";
    public static final String ROUND_VIDEO_RESOLUTION = "round_video_resolution",
            ROUND_VIDEO_BITRATE = "round_video_bitrate",
            ROUND_AUDIO_BITRATE = "round_audio_bitrate",
            USE_ADBLOCK = "use_adblock",
            LOCAL_PREMIUM_EMOJIS = "local_premium_emojis",
            DNS_URL = "dns_url",
            HIDE_ADS = "hide_ads",
            DONATES = "donates",
            DONATES_BANKS = "donates_banks",
            DONATES_AMOUNT_USD = "donates_amount_usd",
            DONATES_CUSTOM_BADGE_AMOUNT_USD = "donates_custom_badge_amount_usd",
            DONATES_TON_MARKUP_PERCENT = "donates_ton_markup_percent",
            TRUSTED_PLUGINS = "trusted_plugins",
            SEARCH_BOT = "search_bot",
            EXTERA_API_BOT = "extera_api_bot",
            SEPARATE_MUSIC_STYLES = "separate_music_styles",
            PREFERENCES_PREVIEW_STYLE = "preferences_preview_style",
            SUPPORTERS_CHANNEL_LINK = "supporters_channel_link",
            WS_PROXY_DC_IPS = "ws_proxy_dc_ips";

    private static final long CHANNEL_ID = 2227431611L;
    private static final String CHANNEL_USERNAME = "XS6GEcz5ZXMu82UvXQc";
    private static final String PREFS_NAME = "exteraremoteconfig";
    private static final int SEARCH_MAX_ATTEMPTS = 3;
    private static final String LAST_FETCH_ATTEMPT_KEY = "__last_fetch_attempt_time";
    private static final long CONFIG_REFRESH_INTERVAL = Duration.ofMinutes(10).toMillis();
    private static final long MESSAGES_REQUEST_TIMEOUT = Duration.ofSeconds(20).toMillis();
    private static final long CONFIG_RETRY_INTERVAL = Duration.ofSeconds(30).toMillis();
    public static SharedPreferences sharedPreferences;

    private static final AtomicBoolean fetchInProgress = new AtomicBoolean();
    private static volatile long lastFailedFetchTime;

    private static RemoteFetcher fetcher;
    private static final Object messagesRequestLock = new Object();
    private static long messagesRequestGeneration;
    private static Runnable pendingMessagesTimeout;
    private static ArrayList<Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error>> pendingMessagesCallbacks;

    @Nullable
    private static SharedPreferences getPrefs() {
        if (sharedPreferences == null) {
            initCached();
        }
        return sharedPreferences;
    }

    public static void initCached() {
        if (sharedPreferences == null) {
            sharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }
    }

    public static void init() {
        initCached();
        long now = System.currentTimeMillis();
        long lastSuccess = sharedPreferences.getLong(LAST_FETCH_ATTEMPT_KEY, 0L);
        if (Math.abs(now - lastSuccess) < CONFIG_REFRESH_INTERVAL) {
            return;
        }
        if (lastFailedFetchTime != 0L && Math.abs(now - lastFailedFetchTime) < CONFIG_RETRY_INTERVAL) {
            return;
        }
        loadConfig();
    }

    public static void forceRefresh() {
        initCached();
        lastFailedFetchTime = 0L;
        loadConfig();
    }

    private static void loadConfig() {
        if (!fetchInProgress.compareAndSet(false, true)) {
            return;
        }
        getMessages((messages, error) -> {
            fetchInProgress.set(false);
            SharedPreferences.Editor editor = sharedPreferences.edit();
            if (error != null || messages == null) {
                lastFailedFetchTime = System.currentTimeMillis();
                editor.putBoolean(Ayu.LAST_ATTEMPT_FAILED, true);
                editor.apply();
                checkAndHandleFallback();
                return;
            }

            Map<String, ?> allEntries = sharedPreferences.getAll();
            Map<String, Object> parsedConfig = new HashMap<>();
            boolean sawConfigMessage = false;

            for (int i = messages.messages.size() - 1; i >= 0; i--) {
                TLRPC.Message msg = messages.messages.get(i);
                if (msg instanceof TLRPC.TL_message) {
                    if (msg.message.startsWith(RemoteUtils.REMOTE_CONFIG_TAG)) {
                        sawConfigMessage = true;
                        String[] split = msg.message.split("\n");
                        if (split.length > 1) {
                            for (String line : split) {
                                String[] keyValue = line.split("=", 2);
                                if (keyValue.length == 2) {
                                    String key = keyValue[0].trim();
                                    String newValue = keyValue[1].trim();
                                    if (!newValue.equals("null")) {
                                        parsedConfig.put(key, parseConfigValue(newValue));
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!sawConfigMessage || parsedConfig.isEmpty()) {
                lastFailedFetchTime = System.currentTimeMillis();
                return;
            }

            for (Map.Entry<String, Object> entry : parsedConfig.entrySet()) {
                if (!areValuesEqual(allEntries.get(entry.getKey()), entry.getValue())) {
                    saveConfigValueToPreferences(editor, entry.getKey(), entry.getValue());
                }
            }

            lastFailedFetchTime = 0L;
            editor.putLong(LAST_FETCH_ATTEMPT_KEY, System.currentTimeMillis());
            editor.putLong(Ayu.LAST_SUCCESSFUL_FETCH, System.currentTimeMillis());
            editor.putBoolean(Ayu.LAST_ATTEMPT_FAILED, false);
            for (String key : allEntries.keySet()) {
                if (!parsedConfig.containsKey(key)
                        && !LAST_FETCH_ATTEMPT_KEY.equals(key)
                        && !Ayu.RC_TRANSPORT.equals(key)
                        && !Ayu.LAST_SUCCESSFUL_FETCH.equals(key)
                        && !Ayu.LAST_ATTEMPT_FAILED.equals(key)) {
                    editor.remove(key);
                }
            }
            editor.apply();
        });
    }

    private static void checkAndHandleFallback() {
        String currentTransport = getStringConfigValue(Ayu.RC_TRANSPORT, "telegram");

        if ("telegram".equals(currentTransport)) {
            boolean lastAttemptFailed = sharedPreferences.getBoolean(Ayu.LAST_ATTEMPT_FAILED, false);
            long lastSuccessfulFetch = sharedPreferences.getLong(Ayu.LAST_SUCCESSFUL_FETCH, 0);
            long now = System.currentTimeMillis();

            if (lastSuccessfulFetch == 0) {
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.putLong(Ayu.LAST_SUCCESSFUL_FETCH, now);
                editor.apply();
            } else if (lastAttemptFailed && (now - lastSuccessfulFetch >= Ayu.FALLBACK_THRESHOLD)) {
                FileLog.d("Telegram rc transport failed for 2 weeks, falling back to HTTP");
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.putString(Ayu.RC_TRANSPORT, "http");
                editor.putBoolean(Ayu.LAST_ATTEMPT_FAILED, false);
                editor.apply();

                loadConfig();
            }
        }
    }

    private static boolean areValuesEqual(Object currentValue, Object newValue) {
        if (currentValue == null || newValue == null) {
            return currentValue == newValue;
        }
        if (newValue instanceof StringListWrapper) {
            return currentValue.equals(((StringListWrapper) newValue).getValue());
        }
        return currentValue.equals(newValue);
    }

    private static Object parseConfigValue(String value) {
        if (value.matches("-?\\d+")) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException ignored) {
                return Float.parseFloat(value);
            }
        }
        if (value.matches("-?\\d+(\\.\\d+)")) {
            return Float.parseFloat(value);
        }
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        if (value.startsWith("{") && value.endsWith("}")) {
            return new StringListWrapper(value);
        }
        if (value.startsWith("[") && value.endsWith("]")) {
            String listContent = value.substring(1, value.length() - 1);
            if (listContent.isEmpty()) {
                return new HashSet<>();
            }
            String[] items = listContent.split(",\\s*");
            return new HashSet<>(Arrays.asList(items));
        }
        return value;
    }

    private static void saveConfigValueToPreferences(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof StringListWrapper) {
            editor.putString(key, ((StringListWrapper) value).getValue());
        } else if (value instanceof Set) {
            //noinspection unchecked
            editor.putStringSet(key, (Set<String>) value);
        } else if (value instanceof String) {
            editor.putString(key, (String) value);
        }
    }

    public static void getMessages(Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        final long generation;
        final Runnable timeout;
        synchronized (messagesRequestLock) {
            if (pendingMessagesCallbacks != null) {
                pendingMessagesCallbacks.add(callback);
                return;
            }
            pendingMessagesCallbacks = new ArrayList<>();
            pendingMessagesCallbacks.add(callback);
            generation = ++messagesRequestGeneration;
            timeout = () -> deliverMessagesResult(generation, null, createMessagesError(408, "REQUEST_TIMEOUT"));
            pendingMessagesTimeout = timeout;
        }

        if (ApplicationLoader.applicationHandler == null) {
            deliverMessagesResult(generation, null, createMessagesError(503, "APP_NOT_READY"));
            return;
        }

        try {
            AndroidUtilities.runOnUIThread(timeout, MESSAGES_REQUEST_TIMEOUT);
            var transport = getStringConfigValue(Ayu.RC_TRANSPORT, "telegram");
            if (transport.equals("telegram")) {
                if (!(fetcher instanceof RemoteTelegram)) {
                    fetcher = new RemoteTelegram();
                }
            } else {
                if (!(fetcher instanceof RemoteHttp)) {
                    fetcher = new RemoteHttp();
                }
            }
            fetcher.fetch((res, error) -> deliverMessagesResult(generation, res, error));
        } catch (Exception e) {
            FileLog.e("Failed to start remote config fetch", e);
            deliverMessagesResult(generation, null, createMessagesError(500, "REMOTE_FETCH_FAILED"));
        }
    }

    public static void getUpdateMessages(Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback) {
        var updatesChannelId = RemoteUtils.getLongConfigValue(Ayu.UPDATES_CHANNEL_ID, AyuConstants.UPDATES_CHANNEL_ID);
        var updatesUsername = RemoteUtils.getStringConfigValue(Ayu.UPDATES_CHANNEL_USERNAME, AyuConstants.UPDATES_CHANNEL_USERNAME);
        if (updatesChannelId == 0 || TextUtils.isEmpty(updatesUsername)) {
            callback.run(null, null);
            return;
        }

        int account = UserConfig.selectedAccount;
        AccountInstance accountInstance = AccountInstance.getInstance(account);
        TLMethod_messages_getHistory req = new TLMethod_messages_getHistory();
        req.offset_id = 0;
        req.limit = 75;

        Runnable sendReq = () -> accountInstance.getConnectionsManager().sendRequest(req, (resp, error) -> {
            if (error != null || resp == null) {
                callback.run(null, error);
                return;
            }
            callback.run((TLGen_messages_Messages) resp, null);
        });

        AndroidUtilities.runOnUIThread(() -> ChatUtils.getInstance(account).resolveChannelInputPeer(-updatesChannelId, updatesUsername, peer -> {
            if (peer != null) {
                req.peer = peer;
                sendReq.run();
            } else {
                TLRPC.TL_error error = new TLRPC.TL_error();
                error.code = 400;
                error.text = "CHANNEL_RESOLVE_FAILED";
                callback.run(null, error);
            }
        }));
    }

    private static void deliverMessagesResult(long generation, TLGen_messages_Messages res, TLRPC.TL_error error) {
        ArrayList<Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error>> callbacks;
        Runnable timeout;
        synchronized (messagesRequestLock) {
            if (messagesRequestGeneration != generation || pendingMessagesCallbacks == null) {
                return;
            }
            callbacks = pendingMessagesCallbacks;
            pendingMessagesCallbacks = null;
            timeout = pendingMessagesTimeout;
            pendingMessagesTimeout = null;
        }
        AndroidUtilities.cancelRunOnUIThread(timeout);
        if (res == null && error == null) {
            error = createMessagesError(500, "REMOTE_FETCH_FAILED");
        }
        for (Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> cb : callbacks) {
            try {
                cb.run(res, error);
            } catch (Exception e) {
                FileLog.e("Remote config callback failed", e);
            }
        }
    }

    private static TLRPC.TL_error createMessagesError(int code, String text) {
        TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = code;
        error.text = text;
        return error;
    }

    public static void searchMessages(String query, TLGen_MessagesFilter filter, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback, int timeout) {
        searchMessages(50, query, filter, callback, timeout);
    }

    public static void searchMessages(String query, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback, int timeout) {
        searchMessages(50, query, new TLGen_MessagesFilter_inputMessagesFilterEmpty(), callback, timeout);
    }

    public static void searchMessages(int limit, String query, TLGen_MessagesFilter filter, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback, int timeout) {
        searchMessages(UserConfig.selectedAccount, limit, query, filter, callback, timeout);
    }

    public static void searchMessages(int account, int limit, String query, TLGen_MessagesFilter filter, Utilities.Callback2<TLGen_messages_Messages, TLRPC.TL_error> callback, int timeout) {
        AccountInstance accountInstance = AccountInstance.getInstance(account);

        TLMethod_messages_search req = new TLMethod_messages_search();
        req.q = query;
        req.offset_id = 0;
        req.limit = limit;
        req.filter = filter;

        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger reqId = new AtomicInteger();
        AtomicReference<Runnable> checkReq = new AtomicReference<>(() -> {});

        Runnable timeoutCallback = () -> {
            if (completed.compareAndSet(false, true)) {
                TLRPC.TL_error error = new TLRPC.TL_error();
                error.code = 408;
                error.text = "REQUEST_TIMEOUT";
                callback.run(null, error);
            }
        };

        Runnable sendReq = () -> {
            if (completed.get()) {
                return;
            }
            attempts.incrementAndGet();
            reqId.set(accountInstance.getConnectionsManager().sendRequest(req, (resp, error) -> {
                if (!completed.compareAndSet(false, true)) {
                    return;
                }
                AndroidUtilities.cancelRunOnUIThread(checkReq.get());
                if (error != null || resp == null) {
                    callback.run(null, error);
                    return;
                }
                TLGen_messages_Messages res = (TLGen_messages_Messages) resp;
                callback.run(res, null);
            }));
        };

        checkReq.set(() -> {
            if (completed.get()) {
                return;
            }
            accountInstance.getConnectionsManager().cancelRequest(reqId.get(), false);
            if (attempts.get() < SEARCH_MAX_ATTEMPTS) {
                AndroidUtilities.runOnUIThread(sendReq);
                AndroidUtilities.runOnUIThread(checkReq.get(), timeout);
            } else {
                timeoutCallback.run();
            }
        });

        AndroidUtilities.runOnUIThread(() -> ChatUtils.getInstance(account).resolveChannelInputPeer(CHANNEL_ID, CHANNEL_USERNAME, peer -> {
            if (peer != null) {
                req.peer = peer;
                sendReq.run();
                AndroidUtilities.runOnUIThread(checkReq.get(), timeout);
            } else if (completed.compareAndSet(false, true)) {
                TLRPC.TL_error error = new TLRPC.TL_error();
                error.code = 400;
                error.text = "CHANNEL_RESOLVE_FAILED";
                callback.run(null, error);
            }
        }));
    }

    public static Integer getIntConfigValue(String key, int defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null || !prefs.contains(key)) {
                return defaultValue;
            }
            try {
                return (int) prefs.getLong(key, defaultValue);
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                if (value instanceof String) {
                    return Integer.parseInt((String) value);
                } else if (value instanceof Integer) {
                    return (Integer) value;
                }
            }
        } catch (Exception e) {
            AppUtils.log("Error getting int config value for key: " + key, e);
        }
        return defaultValue;
    }

    public static Long getLongConfigValue(String key, long defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null || !prefs.contains(key)) {
                return defaultValue;
            }
            try {
                return prefs.getLong(key, defaultValue);
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                if (value instanceof String) {
                    return Long.parseLong((String) value);
                } else if (value instanceof Integer) {
                    return ((Integer) value).longValue();
                }
            }
        } catch (Exception e) {
            AppUtils.log("Error getting value for key: " + key, e);
        }
        return defaultValue;
    }

    public static Float getFloatConfigValue(String key, float defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null || !prefs.contains(key)) {
                return defaultValue;
            }
            try {
                return prefs.getFloat(key, defaultValue);
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                if (value instanceof String) {
                    return Float.parseFloat((String) value);
                } else if (value instanceof Long) {
                    return ((Long) value).floatValue();
                } else if (value instanceof Integer) {
                    return ((Integer) value).floatValue();
                }
            }
        } catch (Exception e) {
            AppUtils.log("Error getting value for key: " + key, e);
        }
        return defaultValue;
    }

    public static Boolean getBooleanConfigValue(String key, boolean defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null) {
                return defaultValue;
            }
            try {
                return prefs.getBoolean(key, defaultValue);
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                return value instanceof String ? Boolean.parseBoolean((String) value) : defaultValue;
            }
        } catch (Exception e) {
            AppUtils.log("Error getting value for key: " + key, e);
        }
        return defaultValue;
    }

    public static Set<String> getStringSetConfigValue(String key, Set<String> defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null || !prefs.contains(key)) {
                return defaultValue;
            }
            try {
                Set<String> value = prefs.getStringSet(key, defaultValue);
                return value != null ? value : defaultValue;
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                if (value instanceof String) {
                    String[] items = ((String) value).split(",\\s*");
                    return new HashSet<>(Arrays.asList(items));
                }
            }
        } catch (Exception e) {
            AppUtils.log("Error getting value for key: " + key, e);
        }
        return defaultValue;
    }

    public static ArrayList<String> getStringListConfigValue(String key, ArrayList<String> defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null) {
                return defaultValue;
            }
            Object value = prefs.getAll().get(key);
            if (value instanceof String s) {
                String listContent = s.substring(1, s.length() - 1);
                if (listContent.isEmpty()) {
                    return new ArrayList<>();
                }
                String[] items = listContent.split(",\\s*");
                return new ArrayList<>(Arrays.asList(items));
            } else {
                FileLog.e("Unexpected type for config value " + key + ": " + value);
            }
        } catch (Exception e) {
            FileLog.e("Error getting string list config value for key: " + key, e);
        }
        return defaultValue;
    }

    public static String getStringConfigValue(String key, String defaultValue) {
        try {
            SharedPreferences prefs = getPrefs();
            if (prefs == null || !prefs.contains(key)) {
                return defaultValue;
            }
            try {
                String value = prefs.getString(key, defaultValue);
                return value != null ? value : defaultValue;
            } catch (ClassCastException e) {
                Object value = prefs.getAll().get(key);
                if (value != null) {
                    return String.valueOf(value);
                }
            }
        } catch (Exception e) {
            AppUtils.log("Error getting value for key: " + key, e);
        }
        return defaultValue;
    }

    private static class StringListWrapper {
        private final String value;

        public StringListWrapper(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }
}
