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

package com.radolyn.ayugram.controllers;

import android.text.TextUtils;

import com.radolyn.ayugram.AyuConstants;
import com.radolyn.ayugram.database.AyuData;
import com.radolyn.ayugram.database.entities.RegexFilter;
import com.radolyn.ayugram.database.entities.RegexFilterGlobalExclusion;
import com.radolyn.ayugram.utils.AyuLog;
import com.radolyn.ayugram.utils.filters.HashablePattern;
import com.radolyn.ayugram.utils.filters.ReversiblePattern;

import org.telegram.messenger.BaseController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class AyuFilterCacheController extends BaseController {
    private static final AyuFilterCacheController[] Instance = new AyuFilterCacheController[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int MAX_RESULTS_PER_DIALOG = 2000;

    private static volatile Snapshot snapshot;
    private static final AtomicBoolean firstBuildRequested = new AtomicBoolean();
    private static final Object buildLock = new Object();

    private volatile Results results = new Results(null);

    public AyuFilterCacheController(int num) {
        super(num);
    }

    public static AyuFilterCacheController getInstance(int num) {
        AyuFilterCacheController localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (AyuFilterCacheController.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new AyuFilterCacheController(num);
                }
            }
        }
        return localInstance;
    }

    public static final class Snapshot {
        public final List<HashablePattern> sharedPatterns;
        private final Map<Long, List<ReversiblePattern>> patternsByDialogId;
        private final Map<Long, Set<HashablePattern>> exclusionsByDialogId;
        private final Map<UUID, String> compileErrors;

        Snapshot(List<HashablePattern> sharedPatterns, Map<Long, List<ReversiblePattern>> patternsByDialogId,
                 Map<Long, Set<HashablePattern>> exclusionsByDialogId, Map<UUID, String> compileErrors) {
            this.sharedPatterns = sharedPatterns;
            this.patternsByDialogId = patternsByDialogId;
            this.exclusionsByDialogId = exclusionsByDialogId;
            this.compileErrors = compileErrors;
        }

        public List<ReversiblePattern> getPatternsByDialogId(long dialogId) {
            return patternsByDialogId.get(dialogId);
        }

        public Set<HashablePattern> getExclusionsByDialogId(long dialogId) {
            return exclusionsByDialogId.get(dialogId);
        }

        public String compileErrorFor(UUID filterId) {
            return compileErrors.get(filterId);
        }

        public boolean hasPatternsFor(long dialogId) {
            if (patternsByDialogId.containsKey(dialogId)) {
                return true;
            }
            var exclusions = exclusionsByDialogId.get(dialogId);
            return exclusions == null ? !sharedPatterns.isEmpty() : !exclusions.containsAll(sharedPatterns);
        }
    }

    public static final class Results {
        public final Snapshot snapshot;
        private final ConcurrentHashMap<Long, ConcurrentHashMap<Integer, Boolean>> messages = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Boolean>> groups = new ConcurrentHashMap<>();

        Results(Snapshot snapshot) {
            this.snapshot = snapshot;
        }

        public Boolean get(MessageObject msg, MessageObject.GroupedMessages group) {
            var dialog = messages.get(msg.getDialogId());
            var single = dialog != null ? dialog.get(msg.getId()) : null;
            if (single != null || group == null) {
                return single;
            }
            var grouped = groups.get(msg.getDialogId());
            return grouped != null ? grouped.get(group.groupId) : null;
        }

        public void put(MessageObject msg, MessageObject.GroupedMessages group, boolean res) {
            if (snapshot == null) {
                return;
            }
            boundedPut(messages, msg.getDialogId(), msg.getId(), res);

            var groupId = group == null ? msg.getGroupId() : group.groupId;
            if (groupId != 0) {
                boundedPut(groups, msg.getDialogId(), groupId, res);
            }
        }

        private void invalidate(MessageObject msg) {
            var dialog = messages.get(msg.getDialogId());
            if (dialog != null) {
                dialog.remove(msg.getId());
            }
            var grouped = groups.get(msg.getDialogId());
            if (grouped != null) {
                grouped.remove(msg.getGroupId());
            }
        }

        private static <K> void boundedPut(ConcurrentHashMap<Long, ConcurrentHashMap<K, Boolean>> map, long dialogId, K key, boolean value) {
            var dialog = map.computeIfAbsent(dialogId, k -> new ConcurrentHashMap<>());
            if (dialog.size() >= MAX_RESULTS_PER_DIALOG) {
                dialog.clear();
            }
            dialog.put(key, value);
        }
    }

    public static Snapshot getSnapshot() {
        var current = snapshot;
        if (current == null && firstBuildRequested.compareAndSet(false, true)) {
            rebuildCache();
        }
        return current;
    }

    public static String getCompileError(UUID filterId) {
        var current = getSnapshot();
        return current != null ? current.compileErrorFor(filterId) : null;
    }

    public static void rebuildCache() {
        firstBuildRequested.set(true);
        Utilities.globalQueue.postRunnable(AyuFilterCacheController::build);
    }

    private static void build() {
        synchronized (buildLock) {
            var built = buildSnapshot(AyuData.getRegexFilterDao().getAll(), AyuData.getRegexFilterDao().getAllExclusions());
            snapshot = built;
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).postNotificationNameOnUIThread(AyuConstants.FILTERS_UPDATED);
        }
    }

    public static Snapshot buildSnapshot(List<RegexFilter> filters, List<RegexFilterGlobalExclusion> exclusions) {
        var shared = new ArrayList<HashablePattern>();
        var byDialogId = new HashMap<Long, List<ReversiblePattern>>();
        var errors = new HashMap<UUID, String>();

        for (var filter : filters) {
            if (!filter.enabled || TextUtils.isEmpty(filter.text)) {
                continue;
            }

            var flags = Pattern.MULTILINE;
            if (filter.caseInsensitive) {
                flags |= Pattern.CASE_INSENSITIVE;
            }

            Pattern pattern;
            try {
                pattern = Pattern.compile(filter.text, flags);
            } catch (PatternSyntaxException e) {
                AyuLog.e("AyuFilterCacheController: skipping filter " + filter.id + " with invalid regex", e);
                errors.put(filter.id, e.getDescription());
                continue;
            }

            if (filter.dialogId != null) {
                byDialogId.computeIfAbsent(filter.dialogId, k -> new ArrayList<>()).add(new ReversiblePattern(pattern, filter.reversed));
            } else {
                shared.add(new HashablePattern(filter.id, new ReversiblePattern(pattern, filter.reversed)));
            }
        }

        return new Snapshot(Collections.unmodifiableList(shared), byDialogId, buildExclusions(exclusions, shared), errors);
    }

    private static Map<Long, Set<HashablePattern>> buildExclusions(List<RegexFilterGlobalExclusion> exclusions, List<HashablePattern> shared) {
        var exclusionsByDialogId = new HashMap<Long, Set<HashablePattern>>();

        for (var exclusion : exclusions) {
            HashablePattern pattern = null;
            for (var filter : shared) {
                if (filter.getId().equals(exclusion.filterId)) {
                    pattern = filter;
                    break;
                }
            }

            if (pattern == null) {
                continue;
            }

            exclusionsByDialogId.computeIfAbsent(exclusion.dialogId, k -> new HashSet<>()).add(pattern);
        }
        return exclusionsByDialogId;
    }

    public Results getResults() {
        var current = getSnapshot();
        var r = results;
        if (r.snapshot != current) {
            r = new Results(current);
            results = r;
        }
        return r;
    }

    public void invalidate(MessageObject msg) {
        results.invalidate(msg);
    }
}
