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

package com.radolyn.ayugram.utils.filters;

import android.content.DialogInterface;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.radolyn.ayugram.AyuConfig;
import com.radolyn.ayugram.controllers.AyuFilterCacheController;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.RegexFilter;
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion;
import com.radolyn.ayugram.preferences.FiltersPreferencesActivity;
import com.radolyn.ayugram.preferences.utils.FiltersImportBottomSheet;
import com.radolyn.ayugram.utils.AyuMessageUtils;
import com.radolyn.ayugram.utils.network.AyuRequestUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class AyuFilterUtils {
    private static final int BACKUP_VERSION = 2;

    private static final Object SHADOW_BAN_LOCK = new Object();

    private static volatile Set<Long> shadowBanList;

    static {
        reloadShadowBan();
    }

    public static void reloadShadowBan() {
        synchronized (SHADOW_BAN_LOCK) {
            HashSet<Long> loaded = new HashSet<>();
            for (String value : AyuConfig.getShadowBanList()) {
                try {
                    long dialogId = Long.parseLong(value);
                    if (dialogId != 0) {
                        loaded.add(dialogId);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            shadowBanList = Collections.unmodifiableSet(loaded);
        }
    }

    public static Set<Long> getShadowBanList() {
        return shadowBanList;
    }

    public static void addShadowBan(long dialogId) {
        synchronized (SHADOW_BAN_LOCK) {
            HashSet<Long> updated = new HashSet<>(shadowBanList);
            if (updated.add(dialogId)) {
                publishShadowBanList(updated);
            }
        }
    }

    public static void removeShadowBan(long dialogId) {
        synchronized (SHADOW_BAN_LOCK) {
            HashSet<Long> updated = new HashSet<>(shadowBanList);
            if (updated.remove(dialogId)) {
                publishShadowBanList(updated);
            }
        }
    }

    public static boolean isShadowBanned(long dialogId) {
        return shadowBanList.contains(dialogId);
    }

    private static void publishShadowBanList(Set<Long> updated) {
        Set<Long> snapshot = Collections.unmodifiableSet(updated);
        shadowBanList = snapshot;
        AyuConfig.setShadowBanList(snapshot.stream().map(String::valueOf).collect(Collectors.toSet()));
    }

    public static void importFromLink(DialogInterface dialog, BaseFragment fragment, String link) {
        var url = HttpUrl.parse(link);
        if (url == null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.FiltersToastFailFetch)).show();
            return;
        }

        var client = new OkHttpClient.Builder().followRedirects(true).build();
        client.newCall(new Request.Builder().url(url).build()).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (dialog != null) {
                        dialog.dismiss();
                    }

                    BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.FiltersToastFailFetch)).show();
                });
            }

            @Override
            public void onResponse(Call call, Response response) {
                String text = null;
                try (response) {
                    var body = response.body();
                    if (response.isSuccessful() && body != null) {
                        text = body.string();
                    }
                } catch (IOException ignored) {

                }

                String finalText = text;
                AndroidUtilities.runOnUIThread(() -> {
                    if (dialog != null) {
                        dialog.dismiss();
                    }

                    if (finalText != null) {
                        importFilters(fragment, finalText);
                        AyuConfig.getEditor().putString("lastFiltersImportLink", link).apply();
                    } else {
                        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.FiltersToastFailImport)).show();
                    }
                });
            }
        });
    }

    public static void importFilters(BaseFragment fragment, String data) {
        var changes = AyuFilterUtils.prepareChanges(data);
        if (changes == null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.FiltersToastFailImport)).show();
            return;
        }

        var any = !changes.newFilters.isEmpty() || !changes.removeFiltersById.isEmpty() || !changes.filtersOverrides.isEmpty() || !changes.newExclusions.isEmpty() || !changes.removeExclusions.isEmpty() || !changes.peersToBeResolved.isEmpty();
        if (!any) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, LocaleController.getString(R.string.FiltersToastFailNoChanges)).show();
            return;
        }

        var sheet = new FiltersImportBottomSheet(fragment, changes, () -> {
            if (fragment instanceof FiltersPreferencesActivity fr) {
                fr.onResume();
            }
        });
        sheet.show();
    }

    public static String export() {
        var gson = new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .create();

        var backup = new Backup();
        backup.version = BACKUP_VERSION;

        backup.filters = AyuData.getRegexFilterDao().getAll();
        backup.exclusions = AyuData.getRegexFilterDao().getAllExclusions().stream().map(ex -> {
            var be = new Backup.BackupExclusion();
            be.dialogId = ex.dialogId;
            be.filterId = ex.filterId.toString();
            return be;
        }).collect(Collectors.toList());
        backup.peers = new HashMap<>();

        for (var filter : backup.filters) {
            if (filter.dialogId != null) {
                var existing = AyuMessageUtils.getDialogInAnyWay(filter.dialogId, UserConfig.selectedAccount, false);
                if (existing != null) {
                    var username = DialogObject.getPublicUsername(existing);
                    if (username != null) {
                        backup.peers.put(filter.dialogId, "@" + username);
                    }
                }
            }
        }

        return gson.toJson(backup);
    }

    public static ApplyChanges prepareChanges(String text) {
        var gson = new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .create();

        try {
            var backup = gson.fromJson(text, Backup.class);
            if (backup == null || backup.version > BACKUP_VERSION) {
                return null;
            }

            var existingFilters = AyuData.getRegexFilterDao().getAll();
            var existingExclusions = AyuData.getRegexFilterDao().getAllExclusions();

            var newFilters = new LinkedHashMap<UUID, RegexFilter>();
            var removeFiltersById = new ArrayList<String>();
            var filtersOverrides = new ArrayList<RegexFilter>();
            var newExclusions = new ArrayList<RegexFilterGlobalExclusion>();
            var removeExclusions = new ArrayList<RegexFilterGlobalExclusion>();
            var peersToBeResolved = new HashMap<Long, String>();

            if (backup.filters != null) {
                for (var filter : backup.filters) {
                    var existing = existingFilters.stream().filter(f -> f.id.equals(filter.id)).findFirst().orElse(null);
                    if (existing != null) {
                        if (!filterEquals(existing, filter)) {
                            filtersOverrides.add(filter);
                        }
                    } else {
                        newFilters.put(filter.id, filter);
                    }
                }
            }

            if (backup.exclusions != null) {
                for (var exclusion : backup.exclusions) {
                    var existing = existingExclusions.stream().filter(ex -> ex.filterId.toString().equals(exclusion.filterId) && ex.dialogId == exclusion.dialogId).findFirst().orElse(null);
                    if (existing == null) {
                        var ex = new RegexFilterGlobalExclusion();
                        ex.filterId = UUID.fromString(exclusion.filterId);
                        ex.dialogId = exclusion.dialogId;
                        newExclusions.add(ex);
                    }
                }
            }

            if (backup.removeFiltersById != null) {
                removeFiltersById.addAll(backup.removeFiltersById.stream().filter(x -> existingFilters.stream().anyMatch(f -> f.id.equals(UUID.fromString(x)))).collect(Collectors.toList()));
            }

            if (backup.removeExclusions != null) {
                removeExclusions.addAll(backup.removeExclusions.stream().filter(f -> existingExclusions.stream().anyMatch(x -> x.filterId.equals(UUID.fromString(f.filterId)) && x.dialogId == f.dialogId)).map(ex -> {
                    var ex2 = new RegexFilterGlobalExclusion();
                    ex2.filterId = UUID.fromString(ex.filterId);
                    ex2.dialogId = ex.dialogId;
                    return ex2;
                }).collect(Collectors.toList()));
            }

            if (backup.peers != null) {
                for (var entry : backup.peers.entrySet()) {
                    var chat = AyuMessageUtils.getDialogInAnyWay(entry.getKey(), UserConfig.selectedAccount, false);
                    if (chat == null) {
                        peersToBeResolved.put(entry.getKey(), entry.getValue());
                    }
                }
            }

            var changes = new ApplyChanges();
            changes.newFilters = new ArrayList<>(newFilters.values());
            changes.removeFiltersById = removeFiltersById;
            changes.filtersOverrides = filtersOverrides;
            changes.newExclusions = newExclusions;
            changes.removeExclusions = removeExclusions;
            changes.peersToBeResolved = peersToBeResolved;

            return changes;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    public static void applyChanges(ApplyChanges changes) {
        if (changes == null) {
            return;
        }

        if (!changes.newFilters.isEmpty()) {
            for (var filter : changes.newFilters) {
                AyuData.getRegexFilterDao().insert(filter);
            }
        }

        if (!changes.removeFiltersById.isEmpty()) {
            for (var id : changes.removeFiltersById) {
                AyuData.getRegexFilterDao().delete(UUID.fromString(id));
            }
        }

        if (!changes.filtersOverrides.isEmpty()) {
            for (var filter : changes.filtersOverrides) {
                AyuData.getRegexFilterDao().update(filter);
            }
        }

        if (!changes.newExclusions.isEmpty()) {
            for (var exclusion : changes.newExclusions) {
                AyuData.getRegexFilterDao().insertExclusion(exclusion);
            }
        }

        if (!changes.removeExclusions.isEmpty()) {
            for (var exclusion : changes.removeExclusions) {
                AyuData.getRegexFilterDao().deleteExclusion(exclusion.dialogId, exclusion.filterId);
            }
        }

        if (!changes.peersToBeResolved.isEmpty()) {
            AyuRequestUtils.resolveAllChats(changes.peersToBeResolved);
        }

        AyuFilterCacheController.rebuildCache();
    }

    private static boolean filterEquals(RegexFilter a, RegexFilter b) {
        return a.id.equals(b.id) && a.text.equals(b.text) && a.caseInsensitive == b.caseInsensitive && a.reversed == b.reversed && Objects.equals(a.dialogId, b.dialogId) && a.enabled == b.enabled;
    }

    public static class Backup {
        public int version;

        public List<RegexFilter> filters;
        public List<BackupExclusion> exclusions;

        public List<String> removeFiltersById;
        public List<BackupExclusion> removeExclusions;

        public HashMap<Long, String> peers;

        public static class BackupExclusion {
            public long dialogId;
            public String filterId;
        }
    }

    public static class ApplyChanges {
        public ArrayList<RegexFilter> newFilters;
        public ArrayList<String> removeFiltersById;

        public ArrayList<RegexFilter> filtersOverrides;

        public ArrayList<RegexFilterGlobalExclusion> newExclusions;
        public ArrayList<RegexFilterGlobalExclusion> removeExclusions;

        public HashMap<Long, String> peersToBeResolved;
    }
}
