/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.backup;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.collection.LongSparseArray;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.ai.AiConfig;
import com.exteragram.messenger.ai.network.backend.OnDeviceAvailability;
import com.exteragram.messenger.debug.DebugConfig;
import com.exteragram.messenger.pillstack.core.PillStackConfig;
import com.exteragram.messenger.pillstack.custom.CustomPillStore;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.utils.chats.ChatUtils;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.AyuGhostConfig;
import com.radolyn.ayugram.AyuGhostExclusions;
import com.radolyn.ayugram.utils.filters.AyuFilterUtils;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ShareAlert;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

public class PreferencesUtils {

    public static final String EXTENSION = ".extera";
    private static final String MAIN_CONFIG = "mainconfig";
    private static final int MAX_STRING_LENGTH = 1024 * 1024;
    private static final long MAX_BACKUP_FILE_SIZE = 4 * 1024 * 1024;
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private static volatile boolean configsLoaded;

    private static final BackupItem[] extraExteraKeys = new BackupItem[]{
            BackupItem.ofIntRange("bottomNavigationBarMode", 0, 2),
            BackupItem.ofString("mainMenuLayout", value -> isExpectedMainMenuLayout(value, true)),
            BackupItem.ofString("mainMenuHiddenItems", value -> isExpectedMainMenuLayout(value, false)),
            BackupItem.ofString("targetLangSend", ExteraConfig::isValidLanguageCode),
            BackupItem.ofBoolean("pluginsEngine"),
            BackupItem.ofIntRange("stickerCornerRoundness", 0, 3),

            BackupItem.ofBoolean("hideStickerTime"),
            BackupItem.ofBoolean("tabCounter"),
            BackupItem.ofBoolean("useSystemFonts"),
            BackupItem.ofBoolean("hideKeyboardOnScroll"),
            BackupItem.ofBoolean("glassMessageMenu"),
            BackupItem.ofBoolean("groupMessageMenu"),
            BackupItem.ofBoolean("springAnimations"),
            BackupItem.ofBoolean("aospTransitions"),
    };
    private static final BackupItem[] aiConfigKeys = new BackupItem[]{
            BackupItem.ofString("roles", PreferencesUtils::isExpectedRoles),
    };
    private static final BackupItem[] pillStackConfigKeys = new BackupItem[]{
            BackupItem.ofString("activePills", PreferencesUtils::isExpectedPillsLayout),
            BackupItem.ofString("hiddenPills", PreferencesUtils::isExpectedPillsLayout),
    };
    private static final BackupItem[] customPillsKeys = new BackupItem[]{
            BackupItem.ofString(CustomPillStore.KEY_PILLS, PreferencesUtils::isExpectedCustomPills),
    };
    private static final BackupItem[] mainConfigKeys = new BackupItem[]{
            BackupItem.ofIntRange("ChatSwipeAction", 0, 5),
            BackupItem.ofIntRange("mediaColumnsCount", 2, 9),
            BackupItem.ofIntRange("bubbleRadius", 0, 17),
            BackupItem.ofIntRange("fons_size", 12, 30),
    };
    private final static String[] configs = new String[]{
            ExteraConfig.CONFIG_NAME,
            AiConfig.CONFIG_NAME,
            PillStackConfig.CONFIG_NAME,
            CustomPillStore.CONFIG_NAME,
            MAIN_CONFIG,
            AyuConfig.CONFIG_NAME,
            AyuGhostConfig.GHOST_CONFIG_NAME,
            AyuGhostExclusions.GHOST_EXCLUSIONS_CONFIG_NAME,
    };

    private final static Set<String> skipValidation = Set.of(AyuGhostConfig.GHOST_CONFIG_NAME, AyuGhostExclusions.GHOST_EXCLUSIONS_CONFIG_NAME);

    private static PreferencesUtils instance;

    public static PreferencesUtils getInstance() {
        if (instance == null) {
            instance = new PreferencesUtils();
        }
        return instance;
    }

    public static void clearPreferences() {
        AiConfig.getEditor().clear().apply();
        PillStackConfig.getEditor().clear().apply();
        ExteraConfig.getEditor().clear().apply();
        ExteraConfig.reloadConfig();
        PillStackConfig.reloadConfig();
        AyuGhostConfig.getEditor().clear().apply();
        AyuGhostConfig.reloadConfig();
        AyuGhostExclusions.getEditor().clear().apply();
        AyuConfig.getEditor().clear().apply();
        AyuConfig.reloadConfig();
        AyuFilterUtils.reloadShadowBan();
    }

    private static Context getContext() {
        if (ApplicationLoader.applicationContext != null) {
            return ApplicationLoader.applicationContext;
        }
        return AndroidUtilities.getActivity();
    }

    public static SharedPreferences getPreferences(String name) {
        return getContext().getSharedPreferences(name, Activity.MODE_PRIVATE);
    }

    public static String generateBackupName(String custom) {
        return (custom != null ? custom : "backup") + "-" +
                Utilities.generateRandomString(4) +
                EXTENSION;
    }

    public static boolean isBackupFile(@Nullable String name) {
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(EXTENSION);
    }

    private static void ensureConfigsLoaded() {
        if (configsLoaded) {
            return;
        }
        ExteraConfig.loadConfig();
        AiConfig.ensureConfigMigrated();
        PillStackConfig.loadConfig();
        DebugConfig.getDebugCameraMetrics();
        configsLoaded = true;
    }

    private BackupItem findBackupItem(String config, String key) {
        if (TextUtils.isEmpty(config) || TextUtils.isEmpty(key)) {
            return null;
        }
        return switch (config) {
            case ExteraConfig.CONFIG_NAME -> {
                ensureConfigsLoaded();
                BackupItem item = findBackupItem(extraExteraKeys, key);
                yield item != null ? item : findBackupItem(ExteraConfig.getBackupKeys(), key);
            }
            case AiConfig.CONFIG_NAME -> findBackupItem(aiConfigKeys, key);
            case PillStackConfig.CONFIG_NAME -> findBackupItem(pillStackConfigKeys, key);
            case CustomPillStore.CONFIG_NAME -> findBackupItem(customPillsKeys, key);
            case MAIN_CONFIG -> findBackupItem(mainConfigKeys, key);
            case AyuConfig.CONFIG_NAME -> findBackupItem(AyuConfig.getBackupKeys(), key);
            default -> null;
        };
    }

    private BackupItem findBackupItem(BackupItem[] items, String key) {
        for (BackupItem item : items) {
            if (item.key.equals(key)) {
                return item;
            }
        }
        return null;
    }

    private boolean isExpectedValue(String config, String key, Object value) {
        return isExpectedValue(findBackupItem(config, key), value);
    }

    private boolean isExpectedValue(BackupItem item, Object value) {
        if (item == null || value == null) {
            return false;
        }
        try {
            JsonElement element = value instanceof JsonElement
                    ? (JsonElement) value
                    : gson.toJsonTree(value);
            return item.isExpected(element);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static Integer getExactInteger(JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return new BigDecimal(element.getAsString()).intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private static Long getExactLong(JsonElement element) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            return new BigDecimal(element.getAsString()).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private static boolean isExpectedMainMenuLayout(String value, boolean allowDividers) {
        JsonElement element = gson.fromJson(value, JsonElement.class);
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() > 100) {
            return false;
        }
        HashSet<Integer> menuItems = new HashSet<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            Integer id = getExactInteger(entry);
            if (id == null) {
                return false;
            }
            if (id == -1) {
                if (!allowDividers) {
                    return false;
                }
            } else if (!menuItems.add(id)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isExpectedRoles(String value) {
        JsonElement element = gson.fromJson(value, JsonElement.class);
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() > 100) {
            return false;
        }
        HashSet<String> names = new HashSet<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            if (!entry.isJsonObject()) {
                return false;
            }
            JsonObject role = entry.getAsJsonObject();
            if (!isRequiredString(role, "name", 256)
                    || !isRequiredString(role, "prompt", 65536)
                    || !names.add(role.get("name").getAsString())) {
                return false;
            }
            if (role.has("emojiId") && !role.get("emojiId").isJsonNull() && getExactLong(role.get("emojiId")) == null) {
                return false;
            }
            if (role.has("isSuggestion")
                    && !role.get("isSuggestion").isJsonNull()
                    && (!role.get("isSuggestion").isJsonPrimitive()
                    || !role.get("isSuggestion").getAsJsonPrimitive().isBoolean())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isRequiredString(JsonObject object, String key, int maxLength) {
        return object.has(key)
                && !object.get(key).isJsonNull()
                && object.get(key).isJsonPrimitive()
                && object.get(key).getAsJsonPrimitive().isString()
                && !TextUtils.isEmpty(object.get(key).getAsString())
                && object.get(key).getAsString().length() <= maxLength;
    }

    private static boolean isExpectedCustomPills(String value) {
        JsonElement element = gson.fromJson(value, JsonElement.class);
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() > CustomPillStore.MAX_PILLS) {
            return false;
        }
        return CustomPillStore.parseList(value).size() == element.getAsJsonArray().size();
    }

    private static boolean isExpectedPillsLayout(String value) {
        if (value.length() > 4096 || TextUtils.isEmpty(value)) {
            return TextUtils.isEmpty(value);
        }
        HashSet<Integer> ids = new HashSet<>();
        for (String part : value.split(",")) {
            try {
                int id = Integer.parseInt(part.trim());
                if (id <= 0 || id > 100000 || !ids.add(id)) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return ids.size() <= 100;
    }

    public void exportSettings(BaseFragment fragment) {
        File file = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), generateBackupName(null));

        if (file.exists()) {
            file.delete();
        }

        try {
            FileOutputStream stream = new FileOutputStream(file);
            OutputStreamWriter writer = new OutputStreamWriter(stream, StandardCharsets.UTF_8);
            writer.write(getBackup(true));
            writer.flush();
            writer.close();

            fragment.showDialog(new ShareAlert(fragment.getParentActivity(), null, null, file.getAbsolutePath(), null, null, false, null, null, false, false, false, null, null) {
                @Override
                protected void onSend(LongSparseArray<TLGen_Dialog> dids, int count, TLRPC.TL_forumTopic topic, boolean showToast) {
                    if (showToast) {
                        AndroidUtilities.runOnUIThread(() -> BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, LocaleController.getString(R.string.SettingsSaved)).show(), 250);
                    }
                }
            });
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public String getBackup(boolean encrypt) {
        ensureConfigsLoaded();
        JsonObject jsonPrefs = new JsonObject();

        for (String config : configs) {
            String prefsName = config;
            if (config.equals(MAIN_CONFIG) && UserConfig.selectedAccount != 0) {
                prefsName = config + UserConfig.selectedAccount;
            }
            JsonObject object = toJsonObject(config, getPreferences(prefsName).getAll());
            if (!object.isEmpty()) {
                jsonPrefs.add(config, object);
            }
        }

        String backupData = gson.toJson(jsonPrefs);

        if (encrypt) {
            return InvisibleEncryptor.encode(backupData);
        } else {
            return backupData;
        }
    }

    private JsonObject toJsonObject(String config, Map<String, ?> map) {
        JsonObject jsonObject = new JsonObject();

        boolean ignoreValidation = skipValidation.contains(config);
        for (Map.Entry<String, ?> entry : map.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            BackupItem item = ignoreValidation ? null : findBackupItem(config, key);
            if (!ignoreValidation && item == null) {
                continue;
            }
            try {
                JsonElement jsonValue = gson.toJsonTree(value);
                if (ignoreValidation || item.isExpected(jsonValue)) {
                    jsonObject.add(key, jsonValue);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        return jsonObject;
    }

    public boolean importSettings(File backupFile, Activity activity, INavigationLayout parentLayout) {
        if (backupFile == null || !isBackupFile(backupFile.getName())) {
            return false;
        }
        return importSettings(getJsonObject(backupFile), activity, parentLayout);
    }

    public boolean importSettings(JsonObject jsonObject, Activity activity, INavigationLayout parentLayout) {
        if (jsonObject == null || activity == null || parentLayout == null) {
            return false;
        }
        ensureConfigsLoaded();
        if (!checkKeys(jsonObject)) {
            return false;
        }

        for (String config : configs) {
            importConfig(jsonObject, config);
        }

        ExteraConfig.reloadConfig();
        PillStackConfig.setConfigLoaded(false);
        CustomPillStore.reload();
        PillStackConfig.reloadConfig();
        SharedConfig.reloadConfig();
        OnDeviceAvailability.onModelConfigChanged(null);

        AyuConfig.reloadConfig();
        AyuGhostConfig.reloadConfig();
        AyuFilterUtils.reloadShadowBan();

        PluginsController.getInstance().restart();
        LocaleController.getInstance().recreateFormatters();
        Theme.reloadAllResources(activity);

        parentLayout.rebuildFragments(0);

        NotificationCenter currentAccount = AccountInstance.getInstance(UserConfig.selectedAccount).getNotificationCenter();
        currentAccount.postNotificationName(NotificationCenter.reloadInterface);
        currentAccount.postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_CHAT);
        currentAccount.postNotificationName(NotificationCenter.mainUserInfoChanged);
        currentAccount.postNotificationName(NotificationCenter.dialogFiltersUpdated);
        return true;
    }

    private void importConfig(JsonObject jsonObject, String configType) {
        JsonObject configObject = getConfigObject(jsonObject, configType);
        if (configObject == null) {
            return;
        }

        boolean ignoreValidation = skipValidation.contains(configType);
        String prefsName = configType;
        if (configType.equals(MAIN_CONFIG) && UserConfig.selectedAccount != 0) {
            prefsName = configType + UserConfig.selectedAccount;
        }
        SharedPreferences.Editor editor = getPreferences(prefsName).edit();
        for (String key : configObject.keySet()) {
            JsonElement value = configObject.get(key);

            if (ignoreValidation) {
                putRawValue(editor, key, value);
                continue;
            }

            BackupItem item = findBackupItem(configType, key);
            if (!isExpectedValue(item, value)) {
                continue;
            }
            if (item.clazz.equals(Boolean.class)) {
                editor.putBoolean(key, value.getAsBoolean());
            } else if (item.clazz.equals(Float.class)) {
                editor.putFloat(key, value.getAsFloat());
            } else if (item.clazz.equals(Long.class)) {
                editor.putLong(key, value.getAsLong());
            } else if (item.clazz.equals(String.class)) {
                editor.putString(key, value.getAsString());
            } else if (item.clazz.equals(Set.class)) {
                HashSet<String> values = new HashSet<>();
                for (JsonElement entry : value.getAsJsonArray()) {
                    values.add(entry.getAsString());
                }
                editor.putStringSet(key, values);
            } else {
                editor.putInt(key, value.getAsInt());
            }

            if (ExteraConfig.CONFIG_NAME.equals(configType) && key.equals("iconPack")) {
                editor.remove("iconPacksLayout");
                editor.remove("iconPacksHidden");
            }
        }
        editor.apply();
    }

    private void putRawValue(SharedPreferences.Editor editor, String key, JsonElement value) {
        if (value.isJsonArray()) {
            HashSet<String> set = new HashSet<>();
            for (JsonElement entry : value.getAsJsonArray()) {
                if (entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
                    set.add(entry.getAsString());
                }
            }
            editor.putStringSet(key, set);
            return;
        }
        if (!value.isJsonPrimitive()) {
            return;
        }
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            editor.putBoolean(key, primitive.getAsBoolean());
        } else if (primitive.isNumber()) {
            editor.putInt(key, primitive.getAsInt());
        } else if (primitive.isString()) {
            editor.putString(key, primitive.getAsString());
        }
    }

    private JsonObject getConfigObject(JsonObject jsonObject, String configType) {
        if (jsonObject.has(configType) && jsonObject.get(configType).isJsonObject()) {
            return jsonObject.getAsJsonObject(configType);
        }
        if (MAIN_CONFIG.equals(configType)) {
            for (String key : jsonObject.keySet()) {
                if (key.matches("^" + MAIN_CONFIG + "\\d+$") && jsonObject.get(key).isJsonObject()) {
                    return jsonObject.getAsJsonObject(key);
                }
            }
        }
        return null;
    }

    public JsonObject getJsonObject(File file) {
        try {
            String data = readAndDecryptFile(file);

            if (data != null) {
                return gson.fromJson(data, JsonObject.class);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return null;
    }

    private String readAndDecryptFile(File file) throws IOException {
        if (file.length() > MAX_BACKUP_FILE_SIZE) {
            return null;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder stringBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            String data = stringBuilder.toString();

            if (InvisibleEncryptor.isEncrypted(data)) {
                data = InvisibleEncryptor.decode(data);
            }

            return data;
        }
    }

    private boolean checkKeys(JsonObject jsonObject) {
        for (String config : configs) {
            JsonObject configObject = getConfigObject(jsonObject, config);
            if (configObject == null) {
                continue;
            }
            boolean ignoreValidation = skipValidation.contains(config);
            for (String key : configObject.keySet()) {
                JsonElement value = configObject.get(key);
                if (ignoreValidation || isExpectedValue(config, key, value)) {
                    return true;
                } else {
                    FileLog.e("Unexpected value: " + key + " " + value);
                }
            }
        }
        return false;
    }

    public boolean isBackup(MessageObject messageObject) {
        var path = ChatUtils.getInstance().getPathToMessage(messageObject);
        return messageObject != null && messageObject.getDocumentName() != null && !TextUtils.isEmpty(path) && isBackup(new File(path));
    }

    public boolean isBackup(File file) {
        if (file == null || !isBackupFile(file.getName())) {
            return false;
        }
        JsonObject jsonObject = getJsonObject(file);
        if (jsonObject == null) {
            return false;
        }
        ensureConfigsLoaded();
        return checkKeys(jsonObject);
    }

    @Nullable
    public BackupSnapshot loadBackupSnapshot(File file) {
        if (file == null || !isBackupFile(file.getName())) {
            return null;
        }
        JsonObject jsonObject = getJsonObject(file);
        if (jsonObject == null) {
            return null;
        }
        ensureConfigsLoaded();
        if (!checkKeys(jsonObject)) {
            return null;
        }
        return new BackupSnapshot(jsonObject, getDiff(jsonObject));
    }

    public static final class BackupSnapshot {
        public final JsonObject json;
        public final int diff;

        public BackupSnapshot(JsonObject json, int diff) {
            this.json = json;
            this.diff = diff;
        }
    }

    public int getDiff(File file) {
        return getDiff(getJsonObject(file));
    }

    public int getDiff(JsonObject newSettings) {
        if (newSettings == null) {
            return 0;
        }
        int differenceCount = 0;
        JsonObject currentSettings = gson.fromJson(getBackup(false), JsonObject.class);

        for (String sourceConfigType : newSettings.keySet()) {
            String configType = sourceConfigType.matches("^" + MAIN_CONFIG + "\\d+$")
                    ? MAIN_CONFIG
                    : sourceConfigType;
            if (!newSettings.get(sourceConfigType).isJsonObject()) {
                continue;
            }
            boolean ignoreValidation = skipValidation.contains(configType);
            JsonObject newConfig = newSettings.getAsJsonObject(sourceConfigType);
            if (currentSettings.has(configType)) {
                JsonObject currentConfig = currentSettings.getAsJsonObject(configType);

                for (String key : newConfig.keySet()) {
                    Object v1 = newConfig.get(key), v2 = currentConfig.get(key);
                    if (!currentConfig.has(key) || !v1.equals(v2)) {
                        if (ignoreValidation || isExpectedValue(configType, key, v1)) {
                            differenceCount++;
                        }
                    }
                }
            } else {
                for (String key : newConfig.keySet()) {
                    if (ignoreValidation || isExpectedValue(configType, key, newConfig.get(key))) {
                        differenceCount++;
                    }
                }
            }
        }

        return differenceCount;
    }

    public interface FloatPredicate {
        boolean test(float value);
    }

    public static class BackupItem {
        public final String key;
        public final Class<?> clazz;
        private final Predicate<JsonElement> validator;

        private BackupItem(String key, Class<?> clazz, Predicate<JsonElement> validator) {
            this.key = key;
            this.clazz = clazz;
            this.validator = validator;
        }

        public boolean isExpected(JsonElement element) {
            return element != null && validator.test(element);
        }

        public static BackupItem ofBoolean(String key) {
            return new BackupItem(key, Boolean.class,
                    element -> element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean());
        }

        public static BackupItem ofInt(String key, IntPredicate validator) {
            return new BackupItem(key, Integer.class, element -> {
                Integer value = getExactInteger(element);
                return value != null && validator.test(value);
            });
        }

        public static BackupItem ofIntRange(String key, int min, int max) {
            return ofInt(key, value -> value >= min && value <= max);
        }

        public static BackupItem ofFloat(String key, FloatPredicate validator) {
            return new BackupItem(key, Float.class, element -> {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
                    return false;
                }
                float value = element.getAsFloat();
                return Float.isFinite(value) && validator.test(value);
            });
        }

        public static BackupItem ofLong(String key, LongPredicate validator) {
            return new BackupItem(key, Long.class, element -> {
                Long value = getExactLong(element);
                return value != null && validator.test(value);
            });
        }

        public static BackupItem ofString(String key, Predicate<String> validator) {
            return new BackupItem(key, String.class, element -> {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    return false;
                }
                String value = element.getAsString();
                return value.length() <= MAX_STRING_LENGTH && validator.test(value);
            });
        }

        public static BackupItem ofStringSet(String key, Predicate<Set<String>> validator) {
            return new BackupItem(key, Set.class, element -> {
                if (!element.isJsonArray()) {
                    return false;
                }
                HashSet<String> values = new HashSet<>();
                for (JsonElement entry : element.getAsJsonArray()) {
                    if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
                        return false;
                    }
                    String value = entry.getAsString();
                    if (value.length() > MAX_STRING_LENGTH || !values.add(value)) {
                        return false;
                    }
                }
                return validator.test(values);
            });
        }

        @Override
        public boolean equals(@Nullable Object obj) {
            if (this == obj) {
                return true;
            }

            if (obj == null || getClass() != obj.getClass()) {
                return false;
            }

            BackupItem other = (BackupItem) obj;

            return key.equals(other.key);
        }

        @Override
        public int hashCode() {
            return key.hashCode();
        }
    }
}
