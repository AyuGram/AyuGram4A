/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.appicons

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

object ThemedIconsDetector {

    private const val OPLUS_THEME_SHIFT = 4
    private const val OPLUS_THEME_MASK = 0xFL
    private const val OPLUS_THEME_THEMED = 3L
    private const val OPLUS_RELIABLE_THEME_SDK = 36

    private val GRID_CONTROL_PATHS = listOf("icon_themed", "get_icon_themed")

    private val LAUNCHERS: Map<String, List<(ContentResolver) -> Boolean?>> = mapOf(
        "com.nothing.launcher" to listOf(
            { resolver -> readSystem(resolver, "nothing_icon_pack")?.let { it == "THEMED_ICONS_NOTHING" || it == "THEMED_ICONS" } }
        ),
        "com.sec.android.app.launcher" to listOf(
            { resolver -> readGlobal(resolver, "colortheme_app_icon")?.let { readSamsungThemedIcons(resolver, it) } },
            { resolver -> readSystem(resolver, "colortheme_app_icon")?.let { readSamsungThemedIcons(resolver, it) } }
        ),
        "com.miui.home" to listOf(::readMiuiMonochrome),
        "com.mi.android.globallauncher" to listOf(::readMiuiMonochrome),
        "com.android.launcher" to listOf(::readOplusThemedIcons),
        "com.android.launcher3" to listOf(
            { resolver ->
                readSystem(resolver, "themed_icon_enabled")?.let {
                    it == "1" && readSystem(resolver, "material_you_overlay_enable") == "1"
                }
            }
        ),
        "com.transsion.hilauncher" to listOf(::readTranssionThemedIcons),
        "com.transsion.XOSLauncher" to listOf(::readTranssionThemedIcons),
        "com.meizu.flyme.launcher" to listOf(
            { resolver -> readSystem(resolver, "launcher_icon_background_color")?.let { it.isNotEmpty() } }
        ),
        "com.hihonor.android.launcher" to listOf(
            { resolver -> readGlobal(resolver, "themed_icon_enabled")?.let { it == "1" } }
        )
    )

    private val WATCHED_KEYS: Map<String, List<Uri>> by lazy {
        val miui = listOf(Settings.System.getUriFor("key_monochrome"), Settings.System.getUriFor("key_monochrome_color"))
        val transsion = listOf(Settings.System.getUriFor("themed_icons_state"))
        mapOf(
            "com.nothing.launcher" to listOf(Settings.System.getUriFor("nothing_icon_pack")),
            "com.sec.android.app.launcher" to listOf(
                Settings.Global.getUriFor("colortheme_app_icon"),
                Settings.System.getUriFor("colortheme_app_icon"),
                Settings.System.getUriFor("current_sec_appicon_theme_package")
            ),
            "com.miui.home" to miui,
            "com.mi.android.globallauncher" to miui,
            "com.android.launcher" to listOf(Settings.System.getUriFor("key_ux_icon_config")),
            "com.android.launcher3" to listOf(
                Settings.System.getUriFor("themed_icon_enabled"),
                Settings.System.getUriFor("material_you_overlay_enable")
            ),
            "com.transsion.hilauncher" to transsion,
            "com.transsion.XOSLauncher" to transsion,
            "com.meizu.flyme.launcher" to listOf(Settings.System.getUriFor("launcher_icon_background_color")),
            "com.hihonor.android.launcher" to listOf(Settings.Global.getUriFor("themed_icon_enabled"))
        )
    }

    @JvmStatic
    fun getWatchedUris(context: Context): List<Uri> {
        return try {
            val launcher = getLauncherPackage(context) ?: return emptyList()
            WATCHED_KEYS[launcher].orEmpty() + GRID_CONTROL_PATHS.map { gridControlUri(launcher, it) }
        } catch (e: Throwable) {
            emptyList()
        }
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean? {
        return try {
            val launcher = getLauncherPackage(context) ?: return null
            val resolver = context.contentResolver
            val checks = LAUNCHERS[launcher].orEmpty()
            checks.firstNotNullOfOrNull { check -> check(resolver) } ?: readGridControl(resolver, launcher)
        } catch (e: Throwable) {
            null
        }
    }

    private fun readMiuiMonochrome(resolver: ContentResolver): Boolean? {
        val enabled = readSystem(resolver, "key_monochrome") ?: return null
        val color = readSystem(resolver, "key_monochrome_color")
        return enabled == "1" && color != null && color != "0"
    }

    private fun readSamsungThemedIcons(resolver: ContentResolver, value: String): Boolean {
        return value == "1" && readSystem(resolver, "current_sec_appicon_theme_package").isNullOrEmpty()
    }

    private fun readOplusThemedIcons(resolver: ContentResolver): Boolean? {
        val config = readSystem(resolver, "key_ux_icon_config")?.toLongOrNull() ?: return null
        if (config == -1L) {
            return null
        }
        if ((config shr OPLUS_THEME_SHIFT and OPLUS_THEME_MASK) != OPLUS_THEME_THEMED) {
            return false
        }
        return if (Build.VERSION.SDK_INT >= OPLUS_RELIABLE_THEME_SDK) true else null
    }

    private fun readTranssionThemedIcons(resolver: ContentResolver): Boolean? {
        return readSystem(resolver, "themed_icons_state")?.let { it == "1" }
    }

    private fun readGridControl(resolver: ContentResolver, launcher: String): Boolean? {
        for (path in GRID_CONTROL_PATHS) {
            try {
                resolver.query(gridControlUri(launcher, path), null, null, null, null)?.use { cursor ->
                    val column = cursor.getColumnIndex("boolean_value")
                    if (column >= 0 && cursor.moveToFirst()) {
                        return cursor.getInt(column) == 1
                    }
                }
            } catch (e: Exception) {
                return null
            }
        }
        return null
    }

    private fun gridControlUri(launcher: String, path: String): Uri = Uri.parse("content://$launcher.grid_control/$path")

    private fun getLauncherPackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    private fun readSystem(resolver: ContentResolver, key: String): String? {
        return try {
            Settings.System.getString(resolver, key)
        } catch (e: Exception) {
            null
        }
    }

    private fun readGlobal(resolver: ContentResolver, key: String): String? {
        return try {
            Settings.Global.getString(resolver, key)
        } catch (e: Exception) {
            null
        }
    }
}
