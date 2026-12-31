/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug.console

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.ViewGroup
import com.exteragram.messenger.pluginsDebugConsole
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.BuildConfig
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.LaunchActivity

object DebugConsoleController {
    class Entry(val command: String, val remote: Boolean) {
        var output: String? = null
        var code = 0
    }

    private const val MAX_ENTRIES = 200

    val entries = ArrayList<Entry>()

    @SuppressLint("StaticFieldLeak")
    private var view: DebugConsoleButton? = null

    @SuppressLint("StaticFieldLeak")
    private var sheet: DebugConsoleSheet? = null
    private var registered = false

    @JvmStatic
    fun update() {
        AndroidUtilities.runOnUIThread {
            register()
            val activity = LaunchActivity.instance
            if (!pluginsDebugConsole || !DebugConsole.isAvailable()) {
                detach()
                if (BuildConfig.DEBUG_VERSION) {
                    DebugRemoteSession.stop(true)
                }
                return@runOnUIThread
            }
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                detach()
                return@runOnUIThread
            }
            val container = activity.mainContainerFrameLayout ?: return@runOnUIThread
            if (view?.parent === container) {
                return@runOnUIThread
            }
            detach()
            view = DebugConsoleButton(activity).also {
                container.addView(it, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
            }
        }
    }

    fun add(command: String, remote: Boolean): Entry {
        val entry = Entry(command, remote)
        entries.add(entry)
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(0)
        }
        sheet?.onEntriesChanged(true)
        return entry
    }

    fun finish(entry: Entry, result: DebugConsole.Result) {
        entry.output = result.output.trimEnd().ifEmpty { "ok" }
        entry.code = result.code
        sheet?.onEntriesChanged(false) ?: view?.showDot()
    }

    fun clear() {
        entries.removeAll { it.output != null }
        sheet?.onEntriesChanged(false)
    }

    fun onRemoteChanged() {
        view?.applyColors()
        sheet?.onRemoteChanged()
    }

    fun openSheet() {
        val activity = view?.context as? LaunchActivity ?: return
        if (sheet != null) {
            return
        }
        sheet = DebugConsoleSheet(activity).also {
            it.setOnDismissListener(Runnable {
                if (sheet === it) {
                    sheet = null
                }
            })
            it.show()
        }
    }

    private fun detach() {
        sheet?.dismiss()
        sheet = null
        val current = view ?: return
        view = null
        (current.parent as? ViewGroup)?.removeView(current)
    }

    private fun register() {
        if (registered) {
            return
        }
        registered = true
        ApplicationLoader.applicationContext.let { it as? Application ?: it.applicationContext as? Application }
            ?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    if (activity is LaunchActivity) {
                        update()
                    }
                }

                override fun onActivityDestroyed(activity: Activity) {
                    if (view?.context === activity) {
                        detach()
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            })
    }
}
