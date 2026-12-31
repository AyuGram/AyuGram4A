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

package com.radolyn.ayugram.utils

import android.content.Intent
import com.exteragram.messenger.preferences.utils.SettingsRegistry
import org.telegram.ui.LaunchActivity.getSafeLastFragment

object AyuIntentsController {
    fun handleIntent(intent: Intent): Boolean {
        val data = intent.data
        if (
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 ||
            data == null ||
            data.scheme == null ||
            intent.action != Intent.ACTION_VIEW
        ) {
            return false
        }

        val url = data.toString()
        when (data.scheme) {
            "tg" -> {
                when {
                    url.startsWith("tg:xiaomi") || url.startsWith("tg://xiaomi") -> {
                        getSafeLastFragment()?.let { AyuInAppHandlers.handleXiaomi(it) }
                        return true
                    }

                    url.startsWith("tg://ayu") -> {
                        getSafeLastFragment()?.let { AyuInAppHandlers.handleAyuPath(url, it) }
                        return true
                    }

                    url.startsWith("tg://nya") -> {
                        getSafeLastFragment()?.let { AyuInAppHandlers.handleNekogram(it) }
                        return true
                    }
                }
            }

            "https", "http" -> {
                when (data.host) {
                    "t.me", "telegram.org", "telegram.me", "telegram.dog" -> {
                        if (data.pathSegments.isNotEmpty()) {
                            if (data.pathSegments[0] == SettingsRegistry.deeplinkPrefixAyu) {
                                SettingsRegistry.getInstance().handleLink(
                                    data.getQueryParameter(SettingsRegistry.deeplinkSettingQueryKey),
                                    data.getQueryParameter(SettingsRegistry.deeplinkPluginIdQueryKey)
                                )
                                return true
                            }
                        }
                    }
                }
            }
        }

        return false
    }
}
