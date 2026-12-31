/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.icons

import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import java.lang.ref.WeakReference

@Suppress("DEPRECATION")
class AppResources(private val mResources: Resources) : Resources(
    mResources.assets, mResources.displayMetrics, mResources.configuration
) {
    private var initialized = false
    val sourceAssets: AssetManager = mResources.assets
    val baseResources: Resources get() = mResources

    init {
        initialized = true
    }

    override fun getDrawableForDensity(id: Int, density: Int, theme: Theme?): Drawable? {
        if (density == 0) {
            val active = activeBaseResources()
            if (active != null && active.displayMetrics.densityDpi != mResources.displayMetrics.densityDpi) {
                return active.getDrawableForDensity(id, 0, theme)
            }
        }
        return mResources.getDrawableForDensity(id, density, theme)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun updateConfiguration(config: Configuration?, metrics: DisplayMetrics?) {
        super.updateConfiguration(config, metrics)
        if (initialized) {
            mResources.updateConfiguration(config, metrics)
        }
    }

    fun syncConfiguration(config: Configuration?, metrics: DisplayMetrics?) {
        super.updateConfiguration(config, metrics)
    }

    companion object {
        @Volatile
        private var activeResourcesRef: WeakReference<Resources>? = null

        @JvmStatic
        fun setActiveResources(resources: Resources?) {
            val base = when (resources) {
                is ExteraResources -> resources.baseResources
                is AppResources -> resources.baseResources
                else -> resources
            }
            activeResourcesRef = base?.let(::WeakReference)
        }

        @JvmStatic
        fun clearActiveResources(resources: Resources?) {
            val base = when (resources) {
                is ExteraResources -> resources.baseResources
                is AppResources -> resources.baseResources
                else -> resources
            } ?: return
            if (activeResourcesRef?.get() === base) {
                activeResourcesRef = null
            }
        }

        @JvmStatic
        fun activeBaseResources(): Resources? = activeResourcesRef?.get()

        @JvmStatic
        fun activeDisplayDensityDpi(): Int = activeResourcesRef?.get()?.displayMetrics?.densityDpi ?: 0
    }
}
