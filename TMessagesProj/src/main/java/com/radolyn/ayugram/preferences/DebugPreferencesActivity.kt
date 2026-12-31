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

package com.radolyn.ayugram.preferences

import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.system.Os
import android.system.OsConstants
import android.util.SparseArray
import android.util.SparseIntArray
import android.util.SparseLongArray
import android.view.View
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.utils.chats.ChatUtils
import com.radolyn.ayugram.AyuState
import com.radolyn.ayugram.controllers.AyuMessagesController
import com.radolyn.ayugram.database.AyuData
import com.radolyn.ayugram.disableHook
import com.radolyn.ayugram.forceShowDownloadButtons
import com.radolyn.ayugram.probeUsingOtherAccounts
import com.radolyn.ayugram.sawExteraChatsAlert
import com.radolyn.ayugram.sawFirstLaunchAlert
import com.radolyn.ayugram.sawLocalPremiumAlert
import com.radolyn.ayugram.sawSaveAttachmentsAlert
import com.radolyn.ayugram.showScreenshot
import com.radolyn.ayugram.ui.DeletedMessagesDebugActivity
import com.radolyn.ayugram.walMode
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLoader
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.PushListenerController
import org.telegram.messenger.R
import org.telegram.messenger.SharedConfig
import org.telegram.messenger.UserConfig
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.ArrayList
import java.util.Locale

class DebugPreferencesActivity : BasePreferencesActivity() {

    companion object {
        private const val THREAD_BASE = 50_000
    }

    private enum class ItemId {
        HEADER_GENERAL,
        FORCE_SHOW_DOWNLOAD,
        PROBE_OTHER_ACCOUNTS,
        DISABLE_HOOK,
        SHADOW_BUTTONS,
        HEADER_DEBUG,
        WAL_MODE,
        SHOW_SCREENSHOT,
        SHADOW_COUNTERS,
        GOOGLE_AVAILABLE,
        FCM_TOKEN,
        PUSH_STATUS,
        PUSHES_RECEIVED,
        GET_FILE_PATH_AVG,
        RESET_ALERTS,
        DELETED_MESSAGES_GALLERY,
        SHADOW_DEBUG,
        HEADER_STATE,
        DELETED_MESSAGES_COUNT,
        DELETED_DIALOGS_COUNT,
        LAST_SEEN_COUNT,
        LAST_MESSAGES_COUNT,
        SHADOW_STATE,
        HEADER_STATS,
        MEMORY_USAGE;

        val id: Int = ordinal + 1
    }

    private val tidRowMap = SparseIntArray()
    private val threadNames = SparseArray<String>()
    private val lastTidCpu = SparseLongArray()
    private val tidCpuPercent = HashMap<Int, Double>()
    private var currentRamMb = 0.0
    private val ticksPerSecond = getTicksPerSecond()
    private val statsHandler = Handler(Looper.getMainLooper())
    private val statsRunnable = object : Runnable {
        override fun run() {
            refreshStats()
            statsHandler.postDelayed(this, 1_000)
        }
    }

    private var averageGetFilePathTime = 0.0

    override fun onFragmentCreate(): Boolean {
        super.onFragmentCreate()
        initThreadRows()
        return true
    }

    override fun onResume() {
        super.onResume()
        statsHandler.post(statsRunnable)
        listView.adapter.update(false)
    }

    override fun onPause() {
        statsHandler.removeCallbacks(statsRunnable)
        super.onPause()
    }

    override fun getTitle(): String = "\uD83E\uDD14" // 🤔

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.General)))
        items.add(uCheck(ItemId.FORCE_SHOW_DOWNLOAD, "Force show download buttons", forceShowDownloadButtons, searchable = false))
        items.add(uCheck(ItemId.PROBE_OTHER_ACCOUNTS, "Peek online using other accounts", probeUsingOtherAccounts, searchable = false))
        items.add(uCheck(ItemId.DISABLE_HOOK, "Disable hook", disableHook, searchable = false))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader(getString(R.string.SettingsDebug)))
        items.add(uCheck(ItemId.WAL_MODE, getString(R.string.WALMode), walMode, searchable = false))
        items.add(uCheck(ItemId.SHOW_SCREENSHOT, "Show screenshot btn", showScreenshot, searchable = false))
        items.add(UItem.asShadow())
        items.add(uButton(ItemId.GOOGLE_AVAILABLE, "FCM available", value = if (PushListenerController.GooglePushListenerServiceProvider.INSTANCE.hasServices()) "Yes" else "No", searchable = false))
        items.add(uButton(ItemId.FCM_TOKEN, "FCM token", value = SharedConfig.pushString, searchable = false))
        items.add(uButton(ItemId.PUSH_STATUS, "Push status", value = SharedConfig.pushStringStatus, searchable = false))
        items.add(uButton(ItemId.PUSHES_RECEIVED, getString(R.string.PushNotificationCount), value = AyuState.getFcmCounter().toString(), searchable = false))
        items.add(uButton(ItemId.GET_FILE_PATH_AVG, "getPath average", value = if (averageGetFilePathTime > 0) "$averageGetFilePathTime ms" else "...", searchable = false))
        items.add(uButton(ItemId.RESET_ALERTS, "Reset alerts", value = "click", searchable = false))
        items.add(uButton(ItemId.DELETED_MESSAGES_GALLERY, "Deleted messages gallery", value = "open", searchable = false))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader("Database State"))
        items.add(uButton(ItemId.DELETED_MESSAGES_COUNT, "Deleted messages", value = AyuData.getDeletedMessageDao().getDeletedCount().toString(), searchable = false))
        items.add(uButton(ItemId.DELETED_DIALOGS_COUNT, "Deleted dialogs", value = AyuData.getDeletedDialogDao().getDeletedCount().toString(), searchable = false))
        items.add(uButton(ItemId.LAST_SEEN_COUNT, "Last seen", value = AyuData.getSpyDao().getLastSeenCount().toString(), searchable = false))
        var totalLast = 0
        for (i in 0 until UserConfig.MAX_ACCOUNT_COUNT)
            totalLast += AyuMessagesController.getInstance(i).lastMessagesCount
        items.add(uButton(ItemId.LAST_MESSAGES_COUNT, "Last messages", value = totalLast.toString(), searchable = false))
        items.add(UItem.asShadow())

        items.add(UItem.asHeader("Stats"))
        items.add(uButton(ItemId.MEMORY_USAGE, "RAM", value = "%.2f MB".format(Locale.US, currentRamMb), searchable = false))
        val sortedTids = tidCpuPercent.keys.sortedByDescending { tidCpuPercent.getOrDefault(it, 0.0) }
        val limit = minOf(sortedTids.size, 20)
        for (i in 0 until limit) {
            val tid = sortedTids[i]
            val name = threadNames.get(tid, "TID $tid")
            val cpu = tidCpuPercent.getOrDefault(tid, 0.0)
            items.add(uButton(THREAD_BASE + i, "CPU $name", value = "%.1f %%".format(Locale.US, cpu), searchable = false))
        }
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (item.id >= THREAD_BASE) return
        if (item.id <= 0 || item.id > ItemId.entries.size) return
        val clickedItem = ItemId.entries[item.id - 1]
        when (clickedItem) {
            ItemId.FORCE_SHOW_DOWNLOAD -> toggleBooleanSettingAndRefresh(item) { forceShowDownloadButtons = it }
            ItemId.PROBE_OTHER_ACCOUNTS -> toggleBooleanSettingAndRefresh(item) { probeUsingOtherAccounts = it }
            ItemId.DISABLE_HOOK -> toggleBooleanSettingAndRefresh(item) { disableHook = it }
            ItemId.WAL_MODE -> toggleBooleanSettingAndRefresh(item) { walMode = it }
            ItemId.SHOW_SCREENSHOT -> toggleBooleanSettingAndRefresh(item) { showScreenshot = it }
            ItemId.FCM_TOKEN -> AndroidUtilities.addToClipboard(SharedConfig.pushString)
            ItemId.PUSH_STATUS -> AndroidUtilities.addToClipboard(SharedConfig.pushStringStatus)
            ItemId.GET_FILE_PATH_AVG -> {
                averageGetFilePathTime = 0.0
                setAverageGetFilePathTime()
            }
            ItemId.RESET_ALERTS -> {
                sawFirstLaunchAlert = false
                sawExteraChatsAlert = false
                sawLocalPremiumAlert = false
                sawSaveAttachmentsAlert = false
                BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, "Done~").show()
            }
            ItemId.DELETED_MESSAGES_GALLERY -> DeletedMessagesDebugActivity.choose(this)
            else -> {}
        }
    }

    private fun setAverageGetFilePathTime() {
        ChatUtils.utilsQueue.postRunnable {
            val fileLoader = FileLoader.getInstance(UserConfig.selectedAccount)
            val t = System.currentTimeMillis()
            for (i in 0 until 100) {
                fileLoader.fileDatabase.getPath(5469733571210003142L, 2, 3, true)
            }
            val avg = (System.currentTimeMillis() - t) / 100.0
            AndroidUtilities.runOnUIThread {
                averageGetFilePathTime = avg
                listView.adapter.update(true)
            }
        }
    }

    private fun initThreadRows() {
        try {
            val tasks = File("/proc/self/task").listFiles() ?: return
            for (task in tasks) {
                val tid = task.name.toInt()
                var name = "tid $tid"
                try {
                    BufferedReader(FileReader(File(task, "comm"))).use { br ->
                        val n = br.readLine()
                        if (n != null) name = n.trim()
                    }
                } catch (_: Exception) {}
                threadNames.put(tid, name)
                lastTidCpu.put(tid, getThreadCpuTicks(tid))
                tidCpuPercent[tid] = 0.0
            }
        } catch (_: Exception) {}
    }

    private fun refreshStats() {
        val mem = Debug.MemoryInfo()
        Debug.getMemoryInfo(mem)
        currentRamMb = mem.totalPss / 1024.0
        for (i in 0 until threadNames.size()) {
            val tid = threadNames.keyAt(i)
            val now = getThreadCpuTicks(tid)
            val last = lastTidCpu.get(tid, now)
            val deltaTicks = now - last
            lastTidCpu.put(tid, now)
            val cpu = if (ticksPerSecond > 0) deltaTicks * 100.0 / ticksPerSecond else 0.0
            tidCpuPercent[tid] = cpu
        }
        listView.adapter.update(false)
    }

    private fun getThreadCpuTicks(tid: Int): Long {
        return try {
            BufferedReader(FileReader("/proc/self/task/$tid/stat")).use { br ->
                val s = br.readLine() ?: return 0
                val parts = s.split("\\s+".toRegex())
                parts[13].toLong() + parts[14].toLong()
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun getTicksPerSecond(): Long {
        return try {
            Os.sysconf(OsConstants._SC_CLK_TCK)
        } catch (_: Exception) {
            100
        }
    }
}
