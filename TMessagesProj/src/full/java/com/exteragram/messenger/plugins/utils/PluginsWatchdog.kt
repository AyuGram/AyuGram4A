/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.utils

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.edit
import com.exteragram.messenger.plugins.Plugin
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.pip.PipController
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

class PluginsWatchdog(private val controller: PluginsController) {
    private data class ExecutionInfo(val pluginId: String, var startTimeNs: Long)

    private val executingPlugins = ConcurrentHashMap<Thread, ArrayDeque<ExecutionInfo>>()
    private val frozenExecutions = ConcurrentHashMap<Thread, ExecutionInfo>()
    private val schedulerLock = Any()
    private val checkerScheduled = AtomicBoolean(false)
    @Volatile
    private var checkerFuture: ScheduledFuture<*>? = null
    @Volatile
    private var scheduler: ScheduledExecutorService? = null
    @Volatile
    private var active = false

    fun start() {
        active = true
        if (executingPlugins.isNotEmpty()) {
            ensureCheckerRunning()
        }
    }

    fun stop() {
        active = false
        synchronized(schedulerLock) {
            checkerFuture?.cancel(false)
            checkerFuture = null
            checkerScheduled.set(false)
            scheduler?.shutdownNow()
            scheduler = null
        }
        for (info in frozenExecutions.values) {
            controller.plugins[info.pluginId]?.setNotResponding(false)
        }
        frozenExecutions.clear()
        executingPlugins.clear()
    }

    private fun ensureCheckerRunning() {
        if (!active || checkerScheduled.get()) {
            return
        }
        if (!checkerScheduled.compareAndSet(false, true)) {
            return
        }
        synchronized(schedulerLock) {
            val existing = checkerFuture
            if (existing != null && !existing.isCancelled && !existing.isDone) {
                return
            }
            if (!active) {
                checkerScheduled.set(false)
                return
            }
            val currentScheduler = scheduler?.takeUnless { it.isShutdown }
                ?: ScheduledThreadPoolExecutor(1).apply {
                    removeOnCancelPolicy = true
                    setKeepAliveTime(IDLE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    allowCoreThreadTimeOut(true)
                }.also { scheduler = it }
            try {
                checkerFuture = currentScheduler.scheduleWithFixedDelay(
                    { checkFrozenExecutions() },
                    CHECK_INTERVAL_SECONDS,
                    CHECK_INTERVAL_SECONDS,
                    TimeUnit.SECONDS
                )
            } catch (_: RejectedExecutionException) {
                checkerScheduled.set(false)
            }
        }
    }

    private fun checkFrozenExecutions() {
        if (executingPlugins.isEmpty()) {
            synchronized(schedulerLock) {
                checkerScheduled.set(false)
                if (executingPlugins.isEmpty()) {
                    checkerFuture?.cancel(false)
                    checkerFuture = null
                    return
                }
                checkerScheduled.set(true)
            }
        }
        try {
            val nowNs = System.nanoTime()
            var stateChanged = false
            for ((thread, stack) in executingPlugins) {
                synchronized(stack) {
                    val top = stack.peekLast() ?: return@synchronized
                    if (nowNs - top.startTimeNs < FROZEN_TIMEOUT_NS) {
                        return@synchronized
                    }
                    if (frozenExecutions.putIfAbsent(thread, top) == null) {
                        val plugin = controller.plugins[top.pluginId]
                        if (plugin != null && !plugin.isNotResponding()) {
                            plugin.setNotResponding(true)
                            stateChanged = true
                        }
                    }
                }
            }
            if (stateChanged) {
                NotificationCenter.getGlobalInstance()
                    .postNotificationNameOnUIThread(NotificationCenter.pluginIsNotResponding)
            }
        } catch (e: Exception) {
            FileLog.e(e)
        }
    }

    fun onPluginExecutionStarted(pluginId: String?) {
        if (pluginId == null) {
            return
        }
        val thread = Thread.currentThread()
        val info = ExecutionInfo(pluginId, System.nanoTime())
        val stack = executingPlugins.computeIfAbsent(thread) { ArrayDeque(2) }
        var clearedFrozenPluginId: String? = null
        synchronized(stack) {
            stack.addLast(info)
            val previousFrozenExecution = frozenExecutions.remove(thread)
            if (previousFrozenExecution != null) {
                if (previousFrozenExecution.pluginId == pluginId) {
                    frozenExecutions[thread] = info
                } else if (frozenExecutions.values.none { it.pluginId == previousFrozenExecution.pluginId }) {
                    clearedFrozenPluginId = previousFrozenExecution.pluginId
                }
            }
        }
        if (clearedFrozenPluginId != null) {
            controller.plugins[clearedFrozenPluginId]?.setNotResponding(false)
            NotificationCenter.getGlobalInstance()
                .postNotificationNameOnUIThread(NotificationCenter.pluginIsNotResponding)
        }
        ensureCheckerRunning()
    }

    fun onPluginExecutionFinished(pluginId: String) {
        val thread = Thread.currentThread()
        val stack = executingPlugins[thread] ?: return
        var clearedFrozenPluginId: String? = null
        var popped = false
        synchronized(stack) {
            val top = stack.peekLast()
            if (top != null && top.pluginId == pluginId) {
                stack.removeLast()
                popped = true
                val parentInfo = stack.peekLast()
                if (parentInfo != null) {
                    parentInfo.startTimeNs = System.nanoTime()
                } else {
                    executingPlugins.remove(thread, stack)
                }
                val frozenExecution = frozenExecutions.remove(thread)
                if (frozenExecution != null && frozenExecutions.values.none { it.pluginId == frozenExecution.pluginId }) {
                    clearedFrozenPluginId = frozenExecution.pluginId
                }
            }
        }
        if (!popped) {
            return
        }
        if (clearedFrozenPluginId != null) {
            controller.plugins[clearedFrozenPluginId]?.setNotResponding(false)
            NotificationCenter.getGlobalInstance()
                .postNotificationNameOnUIThread(NotificationCenter.pluginIsNotResponding)
        }
    }

    fun forceDisablePlugin(pluginId: String, activity: Activity?) {
        disablePluginPref(pluginId)
        restartApp(activity)
    }

    fun forceDeletePlugin(pluginId: String, activity: Activity?) {
        disablePluginPref(pluginId)
        PluginsController.setPluginPinned(pluginId, false)
        controller.cleanupPlugin(pluginId)
        try {
            PipController.uninstallDependencies(pluginId)
        } catch (e: Exception) {
            FileLog.e("Failed to uninstall dependencies for frozen plugin $pluginId", e)
        }
        controller.clearPluginSettingsPreferences(pluginId, true)
        File(controller.pluginsDir, "$pluginId.py").delete()
        controller.plugins.remove(pluginId)
        controller.notifyPluginsChanged()
        restartApp(activity)
    }

    private fun disablePluginPref(pluginId: String) {
        controller.preferences.edit {
            putBoolean(PluginsController.PREF_PLUGIN_ENABLED_KEY_PREFIX + pluginId, false)
        }
    }

    private fun restartApp(activity: Activity?) {
        AndroidUtilities.runOnUIThread({
            if (activity != null) {
                val pm: PackageManager = activity.packageManager
                val intent: Intent? = pm.getLaunchIntentForPackage(activity.packageName)
                activity.finishAffinity()
                if (intent != null) {
                    activity.startActivity(intent)
                }
            }
            exitProcess(0)
        }, 200)
    }

    companion object {
        private const val CHECK_INTERVAL_SECONDS = 1L
        private const val IDLE_TIMEOUT_SECONDS = 30L
        private val FROZEN_TIMEOUT_NS = TimeUnit.SECONDS.toNanos(5)
        private const val PYTHON_FRAME_PREFIX = "<python>."
        private const val ELYX_PLUGINS_PREFIX = "ElyxPlugins."

        @JvmStatic
        fun findPluginInTrace(error: Throwable, ids: Collection<String>): String? {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 10) {
                var outermost: String? = null
                for (element in current.stackTrace) {
                    val className = element.className
                    if (!className.startsWith(PYTHON_FRAME_PREFIX)) {
                        continue
                    }
                    val fileName = element.fileName
                    val fileId = if (fileName != null && fileName.endsWith(".py")) fileName.dropLast(3) else null
                    val moduleId = className.substring(PYTHON_FRAME_PREFIX.length).removePrefix(ELYX_PLUGINS_PREFIX).substringBefore('.')
                    if (fileId != null && fileId in ids) {
                        outermost = fileId
                    } else if (moduleId in ids) {
                        outermost = moduleId
                    }
                }
                if (outermost != null) {
                    return outermost
                }
                current = current.cause
                depth++
            }
            return null
        }

        @JvmStatic
        fun showNotRespondingAlert(plugin: Plugin) {
            val fragment = LaunchActivity.getSafeLastFragment() ?: return
            val activity = fragment.parentActivity
            val builder = AlertDialog.Builder(activity, fragment.resourceProvider)
                .setTitle(
                    LocaleController.formatString(
                        R.string.PluginIsNotRespondingAlert,
                        plugin.getName()
                    )
                )
                .setItems(
                    arrayOf(
                        LocaleController.getString(R.string.WaitMore),
                        LocaleController.getString(R.string.Disable),
                        LocaleController.getString(R.string.Delete)
                    ),
                    intArrayOf(
                        R.drawable.msg_recent,
                        R.drawable.msg_block,
                        R.drawable.msg_delete
                    )
                ) { _, which ->
                    if (which == 1) {
                        PluginsController.getInstance().watchdog.forceDisablePlugin(
                            plugin.getId(),
                            activity
                        )
                    } else if (which == 2) {
                        PluginsController.getInstance().watchdog.forceDeletePlugin(
                            plugin.getId(),
                            activity
                        )
                    }
                }

            val dialog = builder.create()
            dialog.show()
            dialog.setItemColor(
                dialog.itemsCount - 1,
                Theme.getColor(Theme.key_text_RedBold),
                Theme.getColor(Theme.key_text_RedRegular)
            )
        }
    }
}