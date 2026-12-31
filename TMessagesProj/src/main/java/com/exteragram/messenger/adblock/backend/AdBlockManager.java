/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.adblock.backend;

import androidx.annotation.Nullable;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.adblock.interop.AdBlock;
import com.exteragram.messenger.adblock.interop.NativeAdBlock;
import com.exteragram.messenger.utils.network.RemoteUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DispatchQueue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class AdBlockManager {

    private static final String[] FILTERS = new String[]{
            "https://ublockorigin.github.io/uAssetsCDN/filters/filters.min.txt",
            "https://ublockorigin.github.io/uAssetsCDN/filters/badware.min.txt",
            "https://ublockorigin.github.io/uAssetsCDN/filters/privacy.min.txt",
            "https://ublockorigin.github.io/uAssetsCDN/filters/unbreak.min.txt",
            "https://ublockorigin.github.io/uAssetsCDN/filters/quick-fixes.min.txt",
            "https://filters.adtidy.org/extension/ublock/filters/11.txt",
            "https://filters.adtidy.org/extension/ublock/filters/2_without_easylist.txt",
            "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssetsCDN@main/thirdparties/easylist.txt",
            "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssetsCDN@main/thirdparties/easyprivacy.txt",
            "https://cdn.jsdelivr.net/gh/dimisa-RUAdList/RUAdListCDN@main/lists/ruadlist.ubo.min.txt"
    };

    private static final Object waitLock = new Object();
    private static final ArrayList<Runnable> readyCallbacks = new ArrayList<>();
    private static DispatchQueue queue;
    private static boolean loading;
    private static volatile boolean networkDownloadOnly;
    private static volatile CountDownLatch buildLatch;

    private static synchronized DispatchQueue getQueue() {
        if (queue == null) {
            queue = new DispatchQueue("AdBlockManager");
        }
        return queue;
    }

    private static void releaseBuildLatch() {
        CountDownLatch latch;
        synchronized (waitLock) {
            latch = buildLatch;
            buildLatch = null;
        }
        if (latch != null) {
            latch.countDown();
        }
    }

    public static boolean isAvailable() {
        return RemoteUtils.getBooleanConfigValue(RemoteUtils.USE_ADBLOCK, false) && !NativeAdBlock.isLoadFailed();
    }

    public static boolean isActive() {
        return ExteraConfig.getEnableAdBlock() && AdBlock.isReady();
    }

    public static boolean isBuilding() {
        return buildLatch != null;
    }

    public static void post(Runnable runnable) {
        getQueue().postRunnable(runnable);
    }

    public static void awaitReady(long timeoutMs) {
        if (AdBlock.isReady() || !ExteraConfig.getEnableAdBlock()) {
            return;
        }
        CountDownLatch latch = buildLatch;
        if (latch == null) {
            return;
        }
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static void initialize() {
        if (!ExteraConfig.getEnableAdBlock() || AdBlock.isReady() || !isAvailable()) {
            return;
        }
        synchronized (waitLock) {
            if (!AdBlock.isReady() && !networkDownloadOnly && buildLatch == null) {
                buildLatch = new CountDownLatch(1);
            }
        }
        getQueue().postRunnable(() -> load(null));
    }

    public static void setEnabled(boolean enabled, @Nullable Runnable onReady) {
        ExteraConfig.setEnableAdBlock(enabled);
        if (!enabled) {
            networkDownloadOnly = false;
            releaseBuildLatch();
        }
        getQueue().postRunnable(() -> {
            if (enabled) {
                load(onReady);
            } else {
                loading = false;
                networkDownloadOnly = false;
                readyCallbacks.clear();
                AdBlock.destroy();
                releaseBuildLatch();
            }
        });
    }

    private static void load(Runnable onReady) {
        if (!ExteraConfig.getEnableAdBlock()) {
            networkDownloadOnly = false;
            releaseBuildLatch();
            return;
        }
        if (AdBlock.isReady()) {
            networkDownloadOnly = false;
            releaseBuildLatch();
            if (onReady != null) {
                AndroidUtilities.runOnUIThread(onReady);
            }
            return;
        }
        if (!RemoteUtils.getBooleanConfigValue(RemoteUtils.USE_ADBLOCK, false) || !NativeAdBlock.loadLibraries()) {
            networkDownloadOnly = false;
            releaseBuildLatch();
            return;
        }
        if (onReady != null) {
            readyCallbacks.add(onReady);
        }
        if (loading) {
            releaseBuildLatch();
            return;
        }
        loading = true;

        var scriptlets = ScriptletsManager.getInstance();
        if (!scriptlets.isDownloaded()) {
            scriptlets.download(success -> getQueue().postRunnable(AdBlock::applyResources));
        }

        var subscriptions = SubscriptionsManager.getInstance();
        var filterPaths = subscriptions.getSubscriptionFilePaths();
        if (!filterPaths.isEmpty()) {
            try {
                build(filterPaths);
            } finally {
                releaseBuildLatch();
            }
            subscriptions.update(FILTERS, null);
        } else {
            networkDownloadOnly = true;
            releaseBuildLatch();
            subscriptions.update(FILTERS, () -> getQueue().postRunnable(() -> build(subscriptions.getSubscriptionFilePaths())));
        }
    }

    private static void build(List<String> filterPaths) {
        loading = false;
        networkDownloadOnly = false;
        if (ExteraConfig.getEnableAdBlock()) {
            AdBlock.build(filterPaths);
        }
        if (readyCallbacks.isEmpty()) {
            return;
        }
        var callbacks = new ArrayList<>(readyCallbacks);
        readyCallbacks.clear();
        if (AdBlock.isReady()) {
            AndroidUtilities.runOnUIThread(() -> {
                for (var callback : callbacks) {
                    callback.run();
                }
            });
        }
    }
}
