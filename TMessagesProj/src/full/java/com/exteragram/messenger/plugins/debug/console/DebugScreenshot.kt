/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.debug.console

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.View
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object DebugScreenshot {
    private class Root(val view: View, val x: Int, val y: Int, val width: Int, val height: Int)

    private const val KEEP_MS = 10 * 60 * 1000L

    @JvmStatic
    fun capture(): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "capture() blocks and cannot run on the UI thread" }
        val roots = onUi {
            val location = IntArray(2)
            AndroidUtilities.allGlobalViews().orEmpty()
                .filter { it.visibility == View.VISIBLE && it.isAttachedToWindow && it.width > 0 && it.height > 0 }
                .map {
                    it.getLocationOnScreen(location)
                    Root(it, location[0], location[1], it.width, it.height)
                }
        }.orEmpty()
        check(roots.isNotEmpty()) { "the app has no visible window" }

        val screen = Bitmap.createBitmap(
            roots.maxOf { it.x + it.width },
            roots.maxOf { it.y + it.height },
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(screen)
        for (root in roots) {
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val copied = copy(root.view, bitmap) ?: continue
            if (copied) {
                canvas.drawBitmap(bitmap, root.x.toFloat(), root.y.toFloat(), null)
            }
            bitmap.recycle()
        }

        val directory = DebugConsole.directory()
        val now = System.currentTimeMillis()
        directory.listFiles()?.forEach {
            if (now - it.lastModified() > KEEP_MS) {
                it.delete()
            }
        }
        val file = File(directory, "screen-$now.png")
        FileOutputStream(file).use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screen.recycle()
        return file.absolutePath
    }

    private fun copy(view: View, bitmap: Bitmap): Boolean? {
        val done = CountDownLatch(1)
        var status = PixelCopy.ERROR_UNKNOWN
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val request = PixelCopy.Request.Builder.ofWindow(view).setDestinationBitmap(bitmap).build()
                PixelCopy.request(request, ApplicationLoader.applicationContext.mainExecutor) {
                    status = it.status
                    done.countDown()
                }
            } else {
                val surface = surfaceOf(view) ?: return draw(view, bitmap)
                PixelCopy.request(surface, bitmap, {
                    status = it
                    done.countDown()
                }, Handler(Looper.getMainLooper()))
            }
        } catch (_: Throwable) {
            return draw(view, bitmap)
        }
        if (!done.await(3, TimeUnit.SECONDS)) {
            return null
        }
        return status == PixelCopy.SUCCESS || draw(view, bitmap)
    }

    private fun surfaceOf(view: View): Surface? {
        return try {
            val root = View::class.java.getMethod("getViewRootImpl").invoke(view) ?: return null
            val field = root.javaClass.getDeclaredField("mSurface")
            field.isAccessible = true
            (field.get(root) as? Surface)?.takeIf { it.isValid }
        } catch (_: Throwable) {
            null
        }
    }

    private fun draw(view: View, bitmap: Bitmap): Boolean {
        return onUi {
            try {
                view.draw(Canvas(bitmap))
                true
            } catch (_: Throwable) {
                false
            }
        } == true
    }

    private fun <T> onUi(block: () -> T): T? {
        val done = CountDownLatch(1)
        var value: T? = null
        AndroidUtilities.runOnUIThread {
            try {
                value = block()
            } finally {
                done.countDown()
            }
        }
        done.await(5, TimeUnit.SECONDS)
        return value
    }
}
