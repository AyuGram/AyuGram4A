/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug.console

import com.chaquo.python.Python
import com.exteragram.messenger.plugins.utils.PyObjectUtils
import com.exteragram.messenger.pluginsDevMode
import com.exteragram.messenger.pluginsEngine
import com.exteragram.messenger.pluginsSafeMode
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.DispatchQueue
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import java.io.File

object DebugConsole {
    class Result(val output: String, val code: Int, val files: List<String>)

    private val SCREEN_COMMAND = Regex("^\\s*(tap|swipe|text|back|open)(\\s+[^=.,:\\[(].*)?$", RegexOption.MULTILINE)
    private val queue by lazy { DispatchQueue("debugConsole") }

    @JvmStatic
    fun isAvailable(): Boolean = pluginsEngine && pluginsDevMode && !pluginsSafeMode && Python.isStarted()

    fun directory(): File {
        val parent = ApplicationLoader.applicationContext.externalCacheDir ?: FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE)
        return File(parent, "debug_console").also { it.mkdirs() }
    }

    fun usesScreen(text: String): Boolean = SCREEN_COMMAND.containsMatchIn(text)

    fun run(text: String, callback: (Result) -> Unit) {
        queue.postRunnable {
            val result = execute(text)
            AndroidUtilities.runOnUIThread { callback(result) }
        }
    }

    private fun execute(text: String): Result {
        if (!isAvailable()) {
            return Result("error: the plugin engine is not running\n", 1, emptyList())
        }
        return try {
            val answer = Python.getInstance().getModule("extera_utils.debug_console").callAttr("run_text", text)
            val json = JSONObject(answer.toString())
            PyObjectUtils.closeSafely(answer)
            val files = json.optJSONArray("files")
            Result(
                json.optString("output"),
                json.optInt("code"),
                List(files?.length() ?: 0) { files!!.getString(it) },
            )
        } catch (e: Throwable) {
            FileLog.e(e)
            Result("error: ${e.message?.lineSequence()?.firstOrNull() ?: e.javaClass.simpleName}\n", 1, emptyList())
        }
    }
}
