/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.preferences.utils;

import android.os.Build;
import android.os.Looper;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.Choreographer;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.ai.ui.activities.AiPreferencesActivity;
import com.exteragram.messenger.feed.ui.FeedChannelsActivity;
import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.ui.PluginsInfoActivity;
import com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity;
import com.exteragram.messenger.preferences.BasePreferencesActivity;
import com.exteragram.messenger.preferences.GeneralPreferencesActivity;
import com.exteragram.messenger.preferences.MainPreferencesActivity;
import com.exteragram.messenger.preferences.OtherPreferencesActivity;
import com.exteragram.messenger.preferences.appearance.AppearancePreferencesActivity;
import com.exteragram.messenger.preferences.appearance.AppNavigationPreferencesActivity;
import com.exteragram.messenger.preferences.chats.ChatsPreferencesActivity;
import com.exteragram.messenger.preferences.chats.InlineResultsPreferencesActivity;
import com.exteragram.messenger.preferences.chats.MediaPreferencesActivity;
import com.exteragram.messenger.preferences.chats.MessageMenuPreferencesActivity;
import com.exteragram.messenger.preferences.chats.SwipeActionsPreferencesActivity;
import com.exteragram.messenger.utils.text.LocaleUtils;

import com.radolyn.ayugram.preferences.AyuMainPreferencesActivity;
import com.radolyn.ayugram.preferences.CustomizationPreferencesActivity;
import com.radolyn.ayugram.preferences.FiltersPreferencesActivity;
import com.radolyn.ayugram.preferences.GhostModePreferencesActivity;
import com.radolyn.ayugram.preferences.SpyPreferencesActivity;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.FilterCreateActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.ProfileActivity.SearchAdapter;
import org.telegram.ui.ProxyListActivity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class SettingsRegistry {

    public static final String deeplinkPrefix = "exteraSettings";
    public static final String deeplinkPrefixAyu = "ayuSettings";
    public static final String deeplinkPluginIdQueryKey = "p";
    public static final String deeplinkSettingQueryKey = "s";
    public static final String SHRUG_MAN = "🤷‍♂️";

    private final ConcurrentHashMap<Integer, Entry> preparedEntries = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Entry> entriesStringAlias = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, String> primaryAliases = new ConcurrentHashMap<>();
    private static final Map<Class<? extends BaseFragment>, Integer> categoriesIcons = new HashMap<>(Map.ofEntries(
            Map.entry(MainPreferencesActivity.class, R.drawable.extera_outline),
            Map.entry(GeneralPreferencesActivity.class, R.drawable.msg_media),
            Map.entry(AppearancePreferencesActivity.class, R.drawable.msg_theme),
            Map.entry(ChatsPreferencesActivity.class, R.drawable.msg_discussion),
            Map.entry(PluginsInfoActivity.class, R.drawable.msg_plugins),
            Map.entry(OtherPreferencesActivity.class, R.drawable.msg_fave),
            Map.entry(AiPreferencesActivity.class, R.drawable.msg_bot),
            Map.entry(AppNavigationPreferencesActivity.class, R.drawable.msg_list),
            Map.entry(PillStackPreferencesActivity.class, R.drawable.outline_header_search),
            Map.entry(FeedChannelsActivity.class, R.drawable.ic_feed),
            Map.entry(SwipeActionsPreferencesActivity.class, R.drawable.menu_reply),
            Map.entry(InlineResultsPreferencesActivity.class, R.drawable.msg_calculator),
            Map.entry(MediaPreferencesActivity.class, R.drawable.msg_photos),
            Map.entry(MessageMenuPreferencesActivity.class, R.drawable.msg_list)
    ));
    private static final Map<Class<? extends BaseFragment>, Integer> ayuCategories = Map.of(
            AyuMainPreferencesActivity.class, R.drawable.msg2_reactions2,
            GhostModePreferencesActivity.class, R.drawable.ayu_ghost,
            SpyPreferencesActivity.class, R.drawable.msg_bots,
            FiltersPreferencesActivity.class, R.drawable.menu_tag_filter,
            CustomizationPreferencesActivity.class, R.drawable.msg_theme
    );

    static {
        categoriesIcons.putAll(ayuCategories);
    }

    public static List<String> newFeatures = Collections.unmodifiableList(Stream.of(
            // Appearance
            "eventType",
            "fonts",
            "Appearance-M3Styles-AttachToolbar",
            "Appearance-M3Styles-Settings",

            // Chats
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? "hideKeyboardOnScroll" : null,
            "glassMessageMenu",
            "elevatedMessageMenu",
            "elevatedMessageMenuBlur",
            "inlineHighlights",
            "inlineNumberFormat",

            // Feed
            "feedTelegramNews",
            "feedNewsSettings"
    ).filter(Objects::nonNull).collect(Collectors.toList()));

    private static final int WARM_UP_BATCH_SIZE = 1;

    private volatile boolean entriesFetched;
    private volatile String entriesLangCode;
    private volatile boolean indexingInProgress;
    private ArrayDeque<Class<? extends BaseFragment>> pendingFragments;
    private final ArrayList<Runnable> warmUpCallbacks = new ArrayList<>();
    private boolean warmUpScheduled;

    public static SettingsRegistry getInstance() {
        return SingletonHolder.INSTANCE;
    }

    public static boolean isValidForSearch(UItem item) {
        if (item.id == 0 || TextUtils.isEmpty(item.text)) {
            FileLog.e(String.format(
                    "[Extera] UItems with ID 0 or empty text cannot be added as search result. (UItem ID: %s; View type: %s; View: %s; Text: %s; Subtext: %s)",
                    item.id, item.viewType, item.view == null ? null : item.view.getClass().getName(), item.text, TextUtils.concat(item.subtext, item.animatedText)
            ));
            return false;
        }
        return true;
    }

    public static boolean isValidForLinkAliases(UItem item) {
        if (item.id == 0) {
            FileLog.e(String.format(
                    "[Extera] Cannot set link aliases for UItems with ID 0. (UItem ID: %s; View type: %s; View: %s; Text: %s; Subtext: %s)",
                    item.id, item.viewType, item.view == null ? null : item.view.getClass().getName(), item.text, TextUtils.concat(item.subtext, item.animatedText)
            ));
            return false;
        }
        return true;
    }

    public void addSearchEntry(BaseFragment fragment, UItem item) {
        addSearchEntry(fragment, item, null);
    }

    public void addSearchEntry(BaseFragment fragment, UItem item, String groupTitle) {
        if (!isValidForSearch(item))
            return;

        addSearchEntry(fragment, item.id, item.text, groupTitle);
    }

    public void addSearchEntry(BaseFragment fragment, int itemId, CharSequence text, String groupTitle) {
        if (itemId == 0 || TextUtils.isEmpty(text))
            return;

        ensureCurrentLanguage();
        var entry = Entry.create(fragment, itemId, text, groupTitle);
        preparedEntries.putIfAbsent(entry.guid, entry);
    }

    public static boolean markAsNewFeature(String alias) {
        if (getInstance().indexingInProgress) return false;
        if (!newFeatures.contains(alias) || ExteraConfig.getDoNotMarkAsNew().contains(alias)) return false;

        Long timestamp = ExteraConfig.getNewFeaturesShowedAt().get(alias);
        if (timestamp == null || timestamp == 0L) {
            ExteraConfig.getNewFeaturesShowedAt().put(alias, System.currentTimeMillis());
            ExteraConfig.getEditor().putString("newFeaturesShowedAt", ExteraConfig.getGSON().toJson(ExteraConfig.getNewFeaturesShowedAt())).apply();
        } else if (Math.abs(System.currentTimeMillis() - timestamp) > TimeUnit.DAYS.toMillis(1)) {
            ExteraConfig.getNewFeaturesShowedAt().remove(alias);
            ExteraConfig.getEditor().putString("newFeaturesShowedAt", ExteraConfig.getGSON().toJson(ExteraConfig.getNewFeaturesShowedAt()));

            ExteraConfig.getDoNotMarkAsNew().add(alias);
            ExteraConfig.getEditor().putString("doNotMarkAsNew", ExteraConfig.getGSON().toJson(ExteraConfig.getDoNotMarkAsNew())).apply();
            return false;
        }
        return true;
    }

    private static boolean hasNewSpan(CharSequence text) {
        return text instanceof Spanned spanned
                && spanned.getSpans(0, spanned.length(), FilterCreateActivity.NewSpan.class).length > 0;
    }

    public void addLinkAliasForOption(String alias, BaseFragment fragment, UItem item) {
        addLinkAliasForOption(alias, fragment, item, null);
    }

    public void addLinkAliasForOption(String alias, BaseFragment fragment, UItem item, String groupTitle) {
        if (!isValidForLinkAliases(item))
            return;

        ensureCurrentLanguage();
        if (markAsNewFeature(alias) && !TextUtils.isEmpty(item.text) && !hasNewSpan(item.text))
            item.text = LocaleUtils.applyNewSpan(item.text);

        registerLinkAlias(alias, fragment, item.id, item.text, groupTitle);
    }

    public void addLinkAliasForOption(String alias, BaseFragment fragment, int itemId, CharSequence text, String groupTitle) {
        if (itemId == 0 || TextUtils.isEmpty(alias))
            return;

        ensureCurrentLanguage();
        registerLinkAlias(alias, fragment, itemId, text, groupTitle);
    }

    private void registerLinkAlias(String alias, BaseFragment fragment, int itemId, CharSequence text, String groupTitle) {
        if (entriesStringAlias.containsKey(alias)) {
            return;
        }

        var guid = generateGUID(fragment.getClass(), itemId);
        var entry = preparedEntries.get(guid);
        if (entry == null)
            entry = Entry.create(fragment, itemId, text, groupTitle);

        entriesStringAlias.put(alias, entry);
        primaryAliases.putIfAbsent(entry.guid, alias);
    }

    public void handleLink(String alias, String pluginId) {
        FileLog.d("[Extera] Setting link handler called with alias " + alias);
        if (pluginId != null && !TextUtils.isEmpty(pluginId)) {
            PluginsController.openPluginSettings(pluginId, alias);
            return;
        }

        createEntriesIfNeeded();

        var entry = entriesStringAlias.get(alias);
        if (entry == null) {
            onSettingNotFound();
            return;
        }

        FileLog.d("[Extera] Found entry for alias: " + entry);
        FileLog.d("[Extera] Opening fragment...");
        openActivity(entry.fragmentClass, entry.itemId);
    }

    public void onSettingNotFound() {
        onSettingNotFound(LaunchActivity.getLastFragment());
    }

    public void onSettingNotFound(BaseFragment fragment) {
        BulletinFactory.of(fragment).createEmojiBulletin(SHRUG_MAN, LocaleController.getString(R.string.NoSuchSetting)).show();
    }

    public String getFirstSettingLink(Class<? extends BaseFragment> fragmentClass, UItem item) {
        return getSettingLinkByGuid(fragmentClass, generateGUID(fragmentClass, item.id));
    }

    private String getSettingLinkByGuid(Class<? extends BaseFragment> fragmentClass, int guid) {
        var alias = primaryAliases.get(guid);
        if (alias == null)
            return null;
        var prefix = ayuCategories.containsKey(fragmentClass) ? deeplinkPrefixAyu : deeplinkPrefix;
        return "https://t.me/" + prefix + "?" + deeplinkSettingQueryKey + "=" + alias;
    }

    public SearchAdapter.SearchResult[] getSearchResults(SearchAdapter searchAdapter) {
        createEntriesIfNeeded();
        return preparedEntries.values().stream()
                .map(e -> e.toSearchResult(searchAdapter))
                .toArray(SearchAdapter.SearchResult[]::new);
    }

    private int getCategoryIcon(Class<? extends BaseFragment> activity) {
        return Objects.requireNonNullElse(categoriesIcons.get(activity), 0);
    }

    public Entry getEntryByAlias(String alias) {
        if (TextUtils.isEmpty(alias) || !isSearchIndexReady()) {
            return null;
        }
        return entriesStringAlias.get(alias);
    }

    public void warmUpAsync(Runnable onReady) {
        if (isSearchIndexReady()) {
            if (onReady != null) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    onReady.run();
                } else {
                    AndroidUtilities.runOnUIThread(onReady);
                }
            }
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (isSearchIndexReady()) {
                if (onReady != null) {
                    onReady.run();
                }
                return;
            }
            if (onReady != null) {
                warmUpCallbacks.add(onReady);
            }
            preparePendingFragments();
            scheduleNextWarmUpFrame();
        });
    }

    private void scheduleNextWarmUpFrame() {
        if (warmUpScheduled) {
            return;
        }
        warmUpScheduled = true;
        Choreographer.getInstance().postFrameCallback(frameTimeNanos -> AndroidUtilities.runOnUIThread(this::runWarmUpBatch));
    }

    private void runWarmUpBatch() {
        warmUpScheduled = false;
        if (isSearchIndexReady()) {
            flushWarmUpCallbacks();
            return;
        }
        if (LaunchActivity.getLastFragment() == null) {
            clearEntries();
            warmUpCallbacks.clear();
            return;
        }
        preparePendingFragments();
        for (int i = 0; i < WARM_UP_BATCH_SIZE && pendingFragments != null && !pendingFragments.isEmpty(); i++) {
            initiateFragment(pendingFragments.poll());
        }
        if (pendingFragments != null && !pendingFragments.isEmpty()) {
            scheduleNextWarmUpFrame();
        } else {
            finishInitialization(getCurrentLangCode());
        }
    }

    private void ensureCurrentLanguage() {
        var langCode = getCurrentLangCode();
        if (entriesLangCode != null && !TextUtils.equals(entriesLangCode, langCode)) {
            clearEntries();
        }
        if (entriesLangCode == null) {
            entriesLangCode = langCode;
        }
    }

    private void preparePendingFragments() {
        ensureCurrentLanguage();
        if (pendingFragments == null) {
            pendingFragments = new ArrayDeque<>(categoriesIcons.keySet());
        }
    }

    private void clearEntries() {
        entriesFetched = false;
        entriesLangCode = null;
        pendingFragments = null;
        preparedEntries.clear();
        entriesStringAlias.clear();
        primaryAliases.clear();
    }

    private void finishInitialization(String langCode) {
        if (!TextUtils.equals(entriesLangCode, langCode)) {
            clearEntries();
            preparePendingFragments();
            scheduleNextWarmUpFrame();
            return;
        }
        registerDirectEntry(
                ProxyListActivity.class,
                1,
                LocaleController.getString(R.string.UseWsProxy),
                LocaleController.getString(R.string.ProxySettings),
                R.drawable.drawer_proxy_on,
                "wsProxy"
        );
        pendingFragments = null;
        entriesLangCode = langCode;
        entriesFetched = true;
        flushWarmUpCallbacks();
    }

    private void flushWarmUpCallbacks() {
        if (warmUpCallbacks.isEmpty()) {
            return;
        }
        var callbacks = new ArrayList<>(warmUpCallbacks);
        warmUpCallbacks.clear();
        for (int i = 0; i < callbacks.size(); i++) {
            callbacks.get(i).run();
        }
    }

    private void initiateFragment(Class<? extends BaseFragment> fragmentClass) {
        if (fragmentClass == null) {
            return;
        }
        if (fragmentClass == PluginsInfoActivity.class && !PluginsController.isPluginEngineSupported()) {
            return;
        }
        boolean prevIndexing = indexingInProgress;
        indexingInProgress = true;
        try {
            var lastFragment = LaunchActivity.getLastFragment();
            if (lastFragment == null)
                return;

            var fragment = fragmentClass.getDeclaredConstructor().newInstance();
            fragment.setParentFragment(lastFragment);
            fragment.clearViews();
            fragment.setParentLayout(null);
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            indexingInProgress = prevIndexing;
        }
    }

    private void openActivity(Class<? extends BaseFragment> fragmentClass, Integer itemId) {
        var lastFragment = LaunchActivity.getLastFragment();
        if (lastFragment == null)
            return;

        BaseFragment openFragment;
        try {
            openFragment = fragmentClass.getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            FileLog.e(e);
            return;
        }

        AndroidUtilities.runOnUIThread(() -> lastFragment.presentFragment(openFragment));
        if (itemId != null && openFragment instanceof BasePreferencesActivity prefs)
            AndroidUtilities.runOnUIThread(() -> prefs.scrollToItem(itemId));
    }

    public boolean isSearchIndexReady() {
        return entriesFetched && TextUtils.equals(entriesLangCode, getCurrentLangCode());
    }

    private static String getCurrentLangCode() {
        var localeInfo = LocaleController.getInstance().getCurrentLocaleInfo();
        return localeInfo == null ? "" : localeInfo.getKey();
    }

    private void createEntriesIfNeeded() {
        var langCode = getCurrentLangCode();
        if (entriesFetched && TextUtils.equals(entriesLangCode, langCode)) {
            return;
        }
        if (entriesLangCode != null && !TextUtils.equals(entriesLangCode, langCode)) {
            FileLog.d("[Extera] Language changed to " + langCode + ", rebuilding entries...");
            clearEntries();
        }
        ensureCurrentLanguage();
        if (pendingFragments == null) {
            FileLog.d("[Extera] Initialising activities...");
            pendingFragments = new ArrayDeque<>(categoriesIcons.keySet());
        }
        while (!pendingFragments.isEmpty()) {
            initiateFragment(pendingFragments.poll());
        }
        finishInitialization(langCode);
    }

    private void registerDirectEntry(
            Class<? extends BaseFragment> fragmentClass,
            int itemId,
            String title,
            String subtext,
            int icon,
            String alias
    ) {
        if (TextUtils.isEmpty(title)) {
            return;
        }
        int guid = generateGUID(fragmentClass, itemId);
        Entry entry = new Entry(guid, itemId, title, subtext, null, icon, fragmentClass);
        preparedEntries.put(guid, entry);
        if (!TextUtils.isEmpty(alias)) {
            entriesStringAlias.put(alias, entry);
            primaryAliases.putIfAbsent(guid, alias);
        }
    }

    private static int generateGUID(Class<?> fragmentClass, int itemId) {
        return Objects.hash(fragmentClass.getName(), itemId);
    }

    private static String extractCleanText(CharSequence text) {
        if (text == null) {
            return null;
        }
        if (text instanceof Spanned spanned) {
            var spans = spanned.getSpans(0, spanned.length(), FilterCreateActivity.NewSpan.class);
            if (spans.length > 0) {
                int cut = spanned.getSpanStart(spans[0]);
                for (int i = 1; i < spans.length; i++) {
                    cut = Math.min(cut, spanned.getSpanStart(spans[i]));
                }
                if (cut > 0) {
                    return spanned.subSequence(0, cut).toString().trim();
                }
            }
        }
        return text.toString();
    }

    public record Entry(int guid, int itemId, String title, String subtext, String groupTitle, int icon,
                        Class<? extends BaseFragment> fragmentClass) {

        public static Entry create(BaseFragment fragment, int itemId, CharSequence itemText, String groupTitle) {
            var fragmentClass = fragment.getClass();
            var text = extractCleanText(itemText);
            var cleanGroup = extractCleanText(groupTitle);
            if (TextUtils.isEmpty(cleanGroup))
                cleanGroup = null;
            var subtext = (fragment instanceof BasePreferencesActivity p) ? p.getTitle() : null;
            var icon = SettingsRegistry.getInstance().getCategoryIcon(fragmentClass);
            return new Entry(
                    generateGUID(fragmentClass, itemId),
                    itemId, text, subtext, cleanGroup, icon, fragmentClass
            );
        }

        public SearchAdapter.SearchResult toSearchResult(SearchAdapter adapter) {
            var path1 = subtext;
            var path2 = groupTitle;
            if (path1 == null && path2 != null) {
                path1 = path2;
                path2 = null;
            }
            var result = adapter.new SearchResult(
                    guid, title, String.valueOf(itemId), path1, path2, icon,
                    () -> SettingsRegistry.getInstance().openActivity(fragmentClass, itemId)
            );
            var link = SettingsRegistry.getInstance().getSettingLinkByGuid(fragmentClass, guid);
            if (link != null) {
                result.withLink(link);
            }
            return result;
        }
    }

    private static class SingletonHolder {
        private static final SettingsRegistry INSTANCE = new SettingsRegistry();
    }
}
