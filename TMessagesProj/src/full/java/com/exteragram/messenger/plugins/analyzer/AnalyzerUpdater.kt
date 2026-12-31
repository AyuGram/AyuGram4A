/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.analyzer

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import com.exteragram.messenger.plugins.ui.components.AnalyzerUpdateAlert
import com.exteragram.messenger.plugins.updates.TelegramUpdateSource
import com.exteragram.messenger.pluginsEngine
import com.exteragram.messenger.pluginsPySdkAutoUpdate
import com.exteragram.messenger.pluginsPySdkBetaVersions
import com.exteragram.messenger.pluginsStaticAnalysis
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildConfig
import org.telegram.messenger.FileLoader
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.*
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.LaunchActivity
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

internal object AnalyzerUpdater {
    enum class Status { IDLE, CHECKING, CURRENT, LOADING, FAILED }

    private val download = TelegramUpdateSource.Download()
    var status = Status.IDLE
        private set(value) {
            field = value
            refreshInfo()
        }

    val canCheck: Boolean
        get() = AnalyzerUpdate.enabled && wanted && !inProgress && prompt?.get()?.isShowing != true

    private val wanted: Boolean
        get() = pluginsEngine && pluginsStaticAnalysis

    private val inProgress: Boolean
        get() = status == Status.CHECKING || status == Status.LOADING
    private var prompt: WeakReference<AnalyzerUpdateAlert>? = null
    private var nextCheck = 0L
    private var lastCheckTime = 0L
    private var lastCheckLoaded = false
    private var loadingLastCheck = false
    private var waitingInstall: Runnable? = null
    private var lastFailure: String? = null

    fun check(force: Boolean = false, source: BaseFragment? = null, report: ((String) -> Unit)? = null) {
        if (!AnalyzerUpdate.enabled) {
            report?.invoke("Analyzer OTA is unavailable in this build")
            return
        }
        AndroidUtilities.runOnUIThread {
            val account = UserConfig.selectedAccount
            val blocker = when {
                !wanted -> "Plugin analysis is disabled"
                inProgress || prompt?.get()?.isShowing == true -> "An analyzer update check is already running"
                !UserConfig.getInstance(account).isClientActivated -> "No active account"
                !force && SystemClock.elapsedRealtime() < nextCheck -> "Analyzer update check is throttled"
                !force && lastCheckLoaded && checkedRecently() -> "Analyzer update check is throttled"
                else -> null
            }
            if (blocker != null) {
                report?.invoke(blocker)
                return@runOnUIThread
            }
            if (!force && !lastCheckLoaded) {
                if (loadingLastCheck) {
                    report?.invoke("An analyzer update check is already running")
                    return@runOnUIThread
                }
                loadingLastCheck = true
                Utilities.globalQueue.postRunnable {
                    val last = preferences.getLong(KEY_LAST_CHECK, 0L)
                    AndroidUtilities.runOnUIThread {
                        loadingLastCheck = false
                        lastCheckTime = last
                        lastCheckLoaded = true
                        check(force = false, source = source, report = report)
                    }
                }
                return@runOnUIThread
            }
            status = Status.CHECKING
            searchPackages(account) { response, error ->
                if (error != null || response == null) {
                    finish(false, if (force) Status.FAILED else Status.IDLE)
                    report?.invoke("Search failed: ${error?.text ?: "no response"}")
                } else {
                    val skipped = if (report != null) mutableListOf<String>() else null
                    PluginAnalyzer.selectUpdate(response, force, skipped) { result, installed ->
                        val candidate = result.getOrNull()
                        val noUpdate = "No compatible analyzer update among ${response.messages.size} channel files" +
                            skipped.orEmpty().joinToString("") { "\n$it" } +
                            lastFailure?.let { "\nLast install failure: $it" }.orEmpty()
                        if (account != UserConfig.selectedAccount || !wanted) {
                            finish(false)
                        } else if (result.isFailure) {
                            finish(false, if (force) Status.FAILED else Status.IDLE)
                            report?.invoke("Could not select an analyzer update")
                        } else if (!installed && (!force || candidate == null)) {
                            finish(!force, if (force) Status.FAILED else Status.IDLE)
                            report?.invoke(if (candidate == null) noUpdate else "The analyzer is not installed")
                        } else if (candidate == null) {
                            finish(true, Status.CURRENT)
                            report?.invoke(noUpdate)
                        } else if (!force && isSnoozed(candidate)) {
                            finish(true)
                            report?.invoke("Analyzer ${candidate.version} is snoozed")
                        } else if (report != null) {
                            install(account, candidate, retryRejected = true) { staged ->
                                report(
                                    if (staged) "Analyzer ${candidate.version} is staged"
                                    else "Analyzer ${candidate.version} was not installed\n${lastFailure ?: "unknown failure"}"
                                )
                            }
                        } else if (!force && pluginsPySdkAutoUpdate) {
                            install(account, candidate, retryRejected = false)
                        } else if (!offer(account, candidate, source, !installed)) {
                            report?.invoke("Could not show the update sheet")
                        }
                    }
                }
            }
        }
    }

    fun installMissing(callback: (Boolean) -> Unit) {
        if (inProgress) {
            waitingInstall = Runnable { installMissing(callback) }
            return
        }
        val account = UserConfig.selectedAccount
        if (!AnalyzerUpdate.enabled || !UserConfig.getInstance(account).isClientActivated) {
            callback(false)
            return
        }
        status = Status.CHECKING
        searchPackages(account) { response, error ->
            if (error != null || response == null) {
                finish(false, Status.FAILED)
                callback(false)
                return@searchPackages
            }
            PluginAnalyzer.selectUpdate(response, retryRejected = true) { result, installed ->
                val candidate = result.getOrNull()
                if (installed) {
                    finish(true)
                    callback(true)
                } else if (candidate == null) {
                    finish(false, Status.FAILED)
                    callback(false)
                } else {
                    install(account, candidate, retryRejected = true, callback)
                }
            }
        }
    }

    private fun searchPackages(account: Int, callback: (TLGen_messages_Messages?, TLRPC.TL_error?) -> Unit) {
        TelegramUpdateSource.search(account, SEARCH_QUERY) { response, error ->
            if (response != null && response.messages.none(::isPackage)) {
                TelegramUpdateSource.search(account, "", callback)
            } else {
                callback(response, error)
            }
        }
    }

    private fun isPackage(message: TLRPC.Message): Boolean {
        val document = (message.media as? TLRPC.TL_messageMediaDocument)?.document ?: return false
        return FileLoader.getDocumentFileName(document)?.startsWith(SEARCH_QUERY) == true
    }

    private fun offer(account: Int, candidate: Candidate, source: BaseFragment?, firstInstall: Boolean): Boolean {
        val fragment = source ?: LaunchActivity.getSafeLastFragment()
        val activity = fragment?.parentActivity
        if (account != UserConfig.selectedAccount || !wanted || fragment == null ||
            fragment.isPaused || fragment.visibleDialog?.isShowing == true ||
            activity == null || activity.isFinishing || activity.isDestroyed
        ) {
            finish(false)
            return false
        }

        var confirmed = false
        val alert = AnalyzerUpdateAlert(fragment, candidate.version, candidate.document, firstInstall) {
            if (!inProgress) {
                confirmed = true
                install(account, candidate, retryRejected = true)
            }
        }
        val shown = fragment.showDialog(alert) {
            if (!confirmed) snooze(candidate)
            prompt = null
            refreshInfo()
        } != null
        if (shown) prompt = WeakReference(alert)
        finish(shown)
        return shown
    }

    private fun install(
        account: Int,
        candidate: Candidate,
        retryRejected: Boolean,
        callback: ((Boolean) -> Unit)? = null,
    ) {
        if (account != UserConfig.selectedAccount || callback == null && !wanted ||
            !UserConfig.getInstance(account).isClientActivated
        ) {
            finish(false)
            callback?.invoke(false)
            return
        }
        status = Status.LOADING
        download.start(account, candidate.message, candidate.document) { file ->
            if (file == null) {
                lastFailure = "${candidate.version}: download failed"
                finishInstall(candidate, false, callback)
            } else {
                PluginAnalyzer.stageUpdate(candidate, file, retryRejected) { result, problem ->
                    if (result == PluginAnalyzer.StageResult.INVALID) reject(candidate)
                    lastFailure = problem?.let { "${candidate.version}: $it" }
                    finishInstall(candidate, result == PluginAnalyzer.StageResult.STAGED, callback)
                }
            }
        }
    }

    private fun finishInstall(candidate: Candidate, success: Boolean, callback: ((Boolean) -> Unit)?) {
        if (!success) snooze(candidate)
        finish(success, if (success) Status.IDLE else Status.FAILED)
        if (callback != null) {
            callback(success)
            return
        }
        val fragment = LaunchActivity.getSafeLastFragment() ?: return
        if (fragment.isPaused || fragment.parentActivity == null) return
        val bulletin = BulletinFactory.of(fragment)
        if (success) {
            bulletin.createSimpleBulletin(R.raw.contact_check, getString(R.string.PluginAnalyzerUpdateReady)).show()
        } else {
            bulletin.createErrorBulletin(getString(R.string.PluginAnalyzerUpdateFailed)).show()
        }
    }

    private fun finish(success: Boolean, result: Status = Status.IDLE) {
        nextCheck = SystemClock.elapsedRealtime() + if (success) CHECK_INTERVAL_MS else TimeUnit.MINUTES.toMillis(5)
        if (success) {
            val now = System.currentTimeMillis()
            lastCheckTime = now
            lastCheckLoaded = true
            preferences.edit { putLong(KEY_LAST_CHECK, now) }
        }
        status = result
        waitingInstall?.let {
            waitingInstall = null
            AndroidUtilities.runOnUIThread(it)
        }
    }

    private fun checkedRecently(): Boolean {
        return lastCheckTime != 0L && kotlin.math.abs(System.currentTimeMillis() - lastCheckTime) < CHECK_INTERVAL_MS
    }

    fun clearResult() {
        if (status == Status.CURRENT || status == Status.FAILED) status = Status.IDLE
    }

    fun refreshInfo() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.pluginAnalyzerUpdateChanged)
    }

    private val preferences by lazy {
        ApplicationLoader.applicationContext.getSharedPreferences("plugin_analyzer_updates", Context.MODE_PRIVATE)
    }

    private fun snooze(candidate: Candidate) {
        preferences.edit {
            putString(KEY_SNOOZED_ID, candidate.key)
            putLong(KEY_SNOOZED_UNTIL, System.currentTimeMillis() + SNOOZE_MS)
        }
    }

    private fun isSnoozed(candidate: Candidate): Boolean {
        if (preferences.getString(KEY_SNOOZED_ID, null) != candidate.key) return false
        val until = preferences.getLong(KEY_SNOOZED_UNTIL, 0)
        return System.currentTimeMillis() in (until - SNOOZE_MS)..<until
    }

    private fun reject(candidate: Candidate) {
        val rejected = rejectedKeys().plus(candidate.key).distinct().takeLast(MAX_REJECTED)
        preferences.edit {
            putString(KEY_REJECTED, rejected.joinToString(","))
            putInt(KEY_REJECTED_APP, BuildConfig.EXTERA_ANALYZER_APP_VERSION_CODE)
        }
    }

    private fun rejectedKeys(): List<String> {
        if (preferences.getInt(KEY_REJECTED_APP, 0) != BuildConfig.EXTERA_ANALYZER_APP_VERSION_CODE) return emptyList()
        return preferences.getString(KEY_REJECTED, null)?.split(',')?.filter(String::isNotEmpty).orEmpty()
    }

    private const val KEY_SNOOZED_ID = "snoozed_id"
    private const val KEY_SNOOZED_UNTIL = "snoozed_until"
    private const val KEY_LAST_CHECK = "last_check_time"
    private const val KEY_REJECTED = "rejected_documents"
    private const val KEY_REJECTED_APP = "rejected_app_version"
    private const val MAX_REJECTED = 16
    private val CHECK_INTERVAL_MS = TimeUnit.MINUTES.toMillis(60)
    private val SNOOZE_MS = TimeUnit.DAYS.toMillis(1)
    private const val SEARCH_QUERY = "extera-analyzer"
    private val FILE_NAME = Regex("extera-analyzer-([0-9][0-9A-Za-z.-]{4,31})\\.zip")

    internal class Candidate(
        val version: String,
        val release: Long,
        val message: TLRPC.Message,
        val document: TLRPC.Document,
    ) {
        val key: String = "${document.id}:$version"
    }

    fun select(
        response: TLGen_messages_Messages,
        canOffer: (Long) -> Boolean,
        retryRejected: Boolean,
        skipped: MutableList<String>? = null,
    ): Candidate? {
        val rejected = rejectedKeys().toSet()
        return response.messages.asSequence().mapNotNull { message ->
            val document = (message.media as? TLRPC.TL_messageMediaDocument)?.document ?: return@mapNotNull null
            val name = FileLoader.getDocumentFileName(document) ?: return@mapNotNull null
            fun skip(reason: String): Candidate? {
                if (name.startsWith("extera-analyzer")) skipped?.add("$name: $reason")
                return null
            }
            if (document.size !in 1..AnalyzerUpdate.MAX_ARCHIVE_BYTES) return@mapNotNull skip("size ${document.size}")
            val version = FILE_NAME.matchEntire(name)?.groupValues?.get(1) ?: return@mapNotNull skip("name")
            val release = AnalyzerUpdate.versionCode(version) ?: return@mapNotNull skip("version")
            val channel = AnalyzerUpdate.channelOf(version)
            when {
                !AnalyzerUpdate.isChannelAllowed(channel) -> skip("$channel builds only")
                channel == "beta" && !pluginsPySdkBetaVersions -> skip("beta versions are off")
                !canOffer(release) -> skip("not newer than the installed release, or it failed to start")
                !retryRejected && "${document.id}:$version" in rejected -> skip("rejected earlier")
                else -> Candidate(version, release, message, document)
            }
        }.maxWithOrNull(compareBy<Candidate> { it.release }.thenBy { it.message.id })
    }
}
