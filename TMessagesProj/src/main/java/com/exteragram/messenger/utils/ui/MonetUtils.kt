/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.PatternMatcher
import android.util.SparseIntArray
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import com.exteragram.messenger.monetDarkBrightness
import com.exteragram.messenger.newSettingsStyle
import com.google.android.material.color.MaterialColors
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ActionBar.ThemeColors
import org.telegram.ui.Components.IconBackgroundColors
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

object MonetUtils {

    const val SCHEME_KEY = "monetScheme"
    const val SCHEME_DARK = "dark"
    const val REFERENCE_PREFIX = "@"

    @JvmField
    val DARK_BRIGHTNESS_LABELS = arrayOf("40%", "55%", "70%", "85%", "100%")
    private val DARK_TONE_SCALES = floatArrayOf(0.40f, 0.55f, 0.70f, 0.85f, 1.0f)

    private val COLOR_MAP = hashMapOf<String, Int>()
    private val SEMANTIC_MAP = hashMapOf<String, SemanticColor>()
    private val ACCENT_PREFIXES = arrayOf("a1_", "a2_", "a3_")

    private val PARAM_PATTERN = Pattern.compile("^([^(]+)\\(([^)]+)\\)?$")

    private const val ACTION_OVERLAY_CHANGED = "android.intent.action.OVERLAY_CHANGED"
    private val overlayChangeReceiver = OverlayChangeReceiver()

    private const val KEY_ALPHA = "a"
    private const val KEY_SATURATION = "s"
    private const val KEY_LIGHTNESS = "l"
    private const val KEY_TONE = "t"

    @Volatile
    private var harmonizeContextColor = 0
    @Volatile
    private var cachedDarkBrightness = -1
    private val cacheLock = Any()
    private val lightColorCache = ConcurrentHashMap<String, Int>()
    private val darkColorCache = ConcurrentHashMap<String, Int>()

    init {
        COLOR_MAP["mBlack"] = R.color.black
        COLOR_MAP["mWhite"] = R.color.white

        COLOR_MAP["mRed200"] = R.color.mRed200
        COLOR_MAP["mRed500"] = R.color.mRed500
        COLOR_MAP["mRed800"] = R.color.mRed800
        COLOR_MAP["mGreen200"] = R.color.mGreen200
        COLOR_MAP["mGreen500"] = R.color.mGreen500
        COLOR_MAP["mGreen800"] = R.color.mGreen800

        COLOR_MAP["mError10"] = R.color.mError10
        COLOR_MAP["mError20"] = R.color.mError20
        COLOR_MAP["mError30"] = R.color.mError30
        COLOR_MAP["mError40"] = R.color.mError40
        COLOR_MAP["mError80"] = R.color.mError80
        COLOR_MAP["mError90"] = R.color.mError90

        if (isSupported()) {
            initSystemColors()
            initSemanticColors()
        }
    }

    private class ColorValue(val key: String, val alpha: Int, val saturation: Int, val lightness: Int, val tone: Int)

    private fun parseColorValue(colorString: String): ColorValue {
        var colorKey = colorString.trim()
        var alpha = 100
        var saturation = 100
        var lightness = 100
        var tone = -1

        val matcher = PARAM_PATTERN.matcher(colorString)
        if (matcher.find()) {
            colorKey = matcher.group(1)?.trim() ?: colorKey
            val params = matcher.group(2)

            if (params != null) {
                val pairs = params.split(",")
                for (pair in pairs) {
                    val kv = pair.split("=")
                    if (kv.size == 2) {
                        try {
                            val key = kv[0].trim()
                            val value = kv[1].trim().toInt()

                            when (key) {
                                KEY_ALPHA -> alpha = value
                                KEY_SATURATION -> saturation = value
                                KEY_LIGHTNESS -> lightness = value
                                KEY_TONE -> tone = value
                            }
                        } catch (_: NumberFormatException) {
                        }
                    }
                }
            }
        }
        return ColorValue(colorKey, alpha, saturation, lightness, tone)
    }

    @ColorInt
    private fun applyModifiers(@ColorInt color: Int, value: ColorValue): Int {
        var colorValue = color
        if (value.tone in 0..100) {
            val hct = FloatArray(3)
            ColorUtils.colorToM3HCT(colorValue, hct)
            colorValue = ColorUtils.setAlphaComponent(ColorUtils.M3HCTToColor(hct[0], hct[1], value.tone.toFloat()), Color.alpha(colorValue))
        }
        if (value.saturation != 100) {
            colorValue = ColorUtils.blendARGB(Color.WHITE, colorValue, value.saturation / 100f)
        }
        if (value.lightness != 100) {
            colorValue = ColorUtils.blendARGB(Color.BLACK, colorValue, value.lightness / 100f)
        }
        if (value.alpha != 100) {
            colorValue = ColorUtils.setAlphaComponent(colorValue, (value.alpha * 2.55f).toInt())
        }
        return colorValue
    }

    @JvmStatic
    fun clearColorCache() {
        synchronized(cacheLock) {
            lightColorCache.clear()
            darkColorCache.clear()
        }
    }

    @JvmStatic
    @JvmOverloads
    @ColorInt
    fun getColor(colorString: String, dark: Boolean = false): Int {
        if (colorString.isEmpty()) return 0

        val brightness = monetDarkBrightness
        if (cachedDarkBrightness != brightness) {
            synchronized(cacheLock) {
                if (cachedDarkBrightness != brightness) {
                    lightColorCache.clear()
                    darkColorCache.clear()
                    cachedDarkBrightness = brightness
                }
            }
        }
        val cache = if (dark) darkColorCache else lightColorCache
        cache[colorString]?.let { return it }

        try {
            val value = parseColorValue(colorString)
            val colorKey = value.key

            var colorValue: Int
            val semantic = SEMANTIC_MAP[colorKey]
            if (semantic != null) {
                colorValue = resolveSemantic(semantic, dark)
            } else {
                val resId = COLOR_MAP[colorKey]
                if (resId == null || resId == 0) {
                    return 0
                }
                colorValue = ApplicationLoader.applicationContext.getColor(resId)
            }

            colorValue = applyModifiers(colorValue, value)

            if (colorKey.startsWith("mR") || colorKey.startsWith("mG")) {
                colorValue = harmonize(colorValue)
            }

            if (colorValue != 0) {
                cache[colorString] = colorValue
            }
            return colorValue

        } catch (e: Exception) {
            FileLog.e(e)
            return 0
        }
    }

    @JvmStatic
    fun isReference(value: String): Boolean = value.trim().startsWith(REFERENCE_PREFIX)

    @JvmStatic
    fun resolveReferences(colors: SparseIntArray, references: Map<String, String>) {
        val resolved = HashMap<String, Int>()
        for (key in references.keys) {
            resolveReference(key, colors, references, resolved, HashSet())
        }
    }

    @ColorInt
    private fun resolveReference(key: String, colors: SparseIntArray, references: Map<String, String>, resolved: MutableMap<String, Int>, visiting: MutableSet<String>): Int {
        resolved[key]?.let { return it }
        val keyId = ThemeColors.stringKeyToInt(key)
        val reference = references[key]
        if (reference == null) {
            return when {
                keyId < 0 -> 0
                colors.indexOfKey(keyId) >= 0 -> colors.get(keyId)
                else -> Theme.getDefaultColor(keyId)
            }
        }
        if (!visiting.add(key)) {
            FileLog.e("monet theme reference cycle at $key")
            return 0
        }
        val value = parseColorValue(reference.trim().substring(REFERENCE_PREFIX.length))
        val color = applyModifiers(resolveReference(value.key, colors, references, resolved, visiting), value)
        visiting.remove(key)
        resolved[key] = color
        if (keyId >= 0) {
            colors.put(keyId, color)
        }
        return color
    }

    @JvmStatic
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    @JvmStatic
    fun isHarmonized(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.endsWith("h") && !SEMANTIC_MAP.containsKey(trimmed) && !isReference(trimmed)
    }

    private fun darkToneScale(): Float {
        return DARK_TONE_SCALES[monetDarkBrightness.coerceIn(0, DARK_TONE_SCALES.lastIndex)]
    }

    @ColorInt
    private fun resolveFallback(fallback: String): Int {
        val separator = fallback.indexOf(':')
        if (separator < 0) {
            return ApplicationLoader.applicationContext.getColor(COLOR_MAP[fallback] ?: return 0)
        }
        val base = COLOR_MAP[fallback.substring(0, separator) + "_500"] ?: return 0
        val hct = FloatArray(3)
        ColorUtils.colorToM3HCT(ApplicationLoader.applicationContext.getColor(base), hct)
        return ColorUtils.M3HCTToColor(hct[0], hct[1], fallback.substring(separator + 1).toFloat())
    }

    @ColorInt
    private fun resolveSemantic(color: SemanticColor, dark: Boolean): Int {
        val fallback = if (dark) color.fallbackDark else color.fallbackLight
        var resolved = if (Build.VERSION.SDK_INT >= color.sinceSdk) {
            ApplicationLoader.applicationContext.getColor(if (dark) color.dark else color.light)
        } else {
            resolveFallback(fallback)
        }
        if (resolved == 0) {
            return 0
        }
        val minTone = if (dark) color.darkMinTone else -1f
        val maxTone = if (dark) color.darkMaxTone else color.lightMaxTone
        var hct: FloatArray? = null
        var fellBack = false
        if (minTone >= 0f || maxTone >= 0f) {
            hct = FloatArray(3)
            ColorUtils.colorToM3HCT(resolved, hct)
            if ((minTone >= 0f && hct[2] < minTone) || (maxTone >= 0f && hct[2] > maxTone)) {
                resolved = resolveFallback(fallback)
                if (resolved == 0) {
                    return 0
                }
                ColorUtils.colorToM3HCT(resolved, hct)
                fellBack = true
            }
        }
        val chromaCap = if (fellBack && color.fallbackMaxChroma >= 0f) color.fallbackMaxChroma else color.maxChroma
        if (chromaCap >= 0f) {
            if (hct == null) {
                hct = FloatArray(3)
                ColorUtils.colorToM3HCT(resolved, hct)
            }
            if (hct[1] > chromaCap) {
                hct[1] = chromaCap
                resolved = ColorUtils.M3HCTToColor(hct[0], hct[1], hct[2])
            }
        }
        if (dark && color.darkSurface) {
            val scale = darkToneScale()
            if (scale < 1f) {
                if (hct == null) {
                    hct = FloatArray(3)
                    ColorUtils.colorToM3HCT(resolved, hct)
                }
                if (hct[2] <= 45f) {
                    val tone = if (hct[2] <= 8f) hct[2] * scale else 8f * scale + (hct[2] - 8f) * (0.45f + 0.55f * scale)
                    resolved = ColorUtils.M3HCTToColor(hct[0], hct[1], tone)
                }
            }
        }
        return resolved
    }

    @JvmStatic
    @ColorInt
    fun getSystemAccentColor(index: Int, isDark: Boolean): Int {
        if (!isSupported() || index !in ACCENT_PREFIXES.indices) {
            return 0
        }
        val tone = if (isDark) 200 else 600
        return getColor(ACCENT_PREFIXES[index] + tone)
    }

    @JvmStatic
    fun dialogsBackgroundKey(): Int {
        return if (Theme.isCurrentThemeMonet() && Theme.isCurrentThemeDark()) Theme.key_windowBackgroundGray else Theme.key_windowBackgroundWhite
    }

    @JvmStatic
    @ColorInt
    fun resolveDarkSurfaceColor(key: Int, resourcesProvider: Theme.ResourcesProvider?): Int {
        val monet = Theme.isCurrentThemeMonet(resourcesProvider)
        val isDark = resourcesProvider?.isDark() ?: Theme.isCurrentThemeDark()
        if (monet && !isDark && isSupported()) {
            when (key) {
                Theme.key_chat_editMediaButton,
                Theme.key_chat_messagePanelSend,
                Theme.key_featuredStickers_addButton,
                Theme.key_dialogFloatingButton,
                Theme.key_chats_actionBackground,
                Theme.key_chat_attachCheckBoxBackground -> return getColor("primary", true)

                Theme.key_chats_actionIcon,
                Theme.key_chat_messagePanelVoicePressed,
                Theme.key_featuredStickers_buttonText,
                Theme.key_dialogFloatingIcon,
                Theme.key_chat_attachCheckBoxCheck,
                Theme.key_chat_messagePanelBackground -> return getColor("onPrimary", true)
            }
        }
        return Theme.getColor(key, resourcesProvider)
    }

    @JvmField
    val DARK_SURFACE_RESOURCES_PROVIDER: Theme.ResourcesProvider = object : Theme.ResourcesProvider {
        override fun getColor(key: Int): Int = resolveDarkSurfaceColor(key, null)

        override fun isDark(): Boolean = true
    }

    private val SETTINGS_ICON_TONES = arrayOf(
        intArrayOf(0xFFA1C9FF.toInt(), 0xFFD0E4FF.toInt(), 0xFF04409F.toInt()),
        intArrayOf(0xFF67D4FF.toInt(), 0xFFBDE9FF.toInt(), 0xFF004D68.toInt()),
        intArrayOf(0xFFFFAEE4.toInt(), 0xFFFFD8EF.toInt(), 0xFF8D0053.toInt()),
        intArrayOf(0xFFFFB683.toInt(), 0xFFFFDCC3.toInt(), 0xFF753403.toInt()),
        intArrayOf(0xFFFCBD00.toInt(), 0xFFFFE07C.toInt(), 0xFF6D3A01.toInt()),
        intArrayOf(0xFF80DA88.toInt(), 0xFFBEEFBB.toInt(), 0xFF00522C.toInt()),
        intArrayOf(0xFFC7C7C7.toInt(), 0xFFE3E3E3.toInt(), 0xFF474747.toInt()),
        intArrayOf(0xFF60D5F3.toInt(), 0xFFACEDFF.toInt(), 0xFF004E5D.toInt()),
    )

    @JvmStatic
    fun settingsIconTone(top: Int, bottom: Int): Int {
        val colors = IconBackgroundColors.values().firstOrNull { it.top == top && it.bottom == bottom } ?: return -1
        return when (colors) {
            IconBackgroundColors.BLUE, IconBackgroundColors.BLUE_DEEP -> 0
            IconBackgroundColors.BLUE_ALT, IconBackgroundColors.BLUE_LIGHT -> 1
            IconBackgroundColors.RED -> 2
            IconBackgroundColors.ORANGE -> 3
            IconBackgroundColors.ORANGE_BRIGHT, IconBackgroundColors.ORANGE_DEEP -> 4
            IconBackgroundColors.GREEN, IconBackgroundColors.GREEN_DEEP -> 5
            IconBackgroundColors.PURPLE, IconBackgroundColors.GRAY -> 6
            IconBackgroundColors.CYAN -> 7
        }
    }

    @JvmStatic
    fun settingsIconBackground(tone: Int, dark: Boolean): Int {
        return SETTINGS_ICON_TONES[tone][if (dark) 0 else 1]
    }

    @JvmStatic
    fun settingsIconGlyph(tone: Int): Int {
        return SETTINGS_ICON_TONES[tone][2]
    }

    @JvmStatic
    fun useColorfulIcons(): Boolean {
        return newSettingsStyle && Theme.isCurrentThemeMonet()
    }

    @JvmStatic
    fun iconBackground(top: Int, bottom: Int, dark: Boolean): Int {
        val tone = settingsIconTone(top, bottom)
        return if (tone >= 0) settingsIconBackground(tone, dark) else brandIconBackground(top, bottom, dark)
    }

    @JvmStatic
    fun iconForeground(top: Int, bottom: Int): Int {
        if (!Theme.isCurrentThemeMonet()) {
            return Color.WHITE
        }
        if (!newSettingsStyle) {
            return Theme.getColor(Theme.key_chats_actionIcon)
        }
        val tone = settingsIconTone(top, bottom)
        return if (tone >= 0) settingsIconGlyph(tone) else brandIconGlyph(top, bottom)
    }

    @JvmStatic
    fun brandIconBackground(top: Int, bottom: Int, dark: Boolean): Int {
        val hct = FloatArray(3)
        ColorUtils.colorToM3HCT(ColorUtils.blendARGB(top, bottom, 0.5f), hct)
        return ColorUtils.M3HCTToColor(hct[0], if (dark) hct[1] else hct[1] * 0.5f, if (dark) 80f else 90f)
    }

    @JvmStatic
    fun brandIconGlyph(top: Int, bottom: Int): Int {
        val hct = FloatArray(3)
        ColorUtils.colorToM3HCT(ColorUtils.blendARGB(top, bottom, 0.5f), hct)
        return ColorUtils.M3HCTToColor(hct[0], hct[1], 30f)
    }

    @JvmStatic
    fun dialogsActionBarKey(): Int {
        return if (Theme.isCurrentThemeMonet() && Theme.isCurrentThemeDark()) Theme.key_windowBackgroundGray else Theme.key_actionBarDefault
    }

    @JvmStatic
    fun dialogsCardKey(): Int {
        return if (Theme.isCurrentThemeMonet() && Theme.isCurrentThemeDark()) Theme.key_windowBackgroundWhite else Theme.key_windowBackgroundGray
    }

    @JvmStatic
    @ColorInt
    fun getSecondaryContainerColor(isDark: Boolean): Int {
        return getColor("secondaryContainer", isDark)
    }

    @JvmStatic
    @ColorInt
    fun getOnSecondaryContainerColor(isDark: Boolean): Int {
        return getColor("onSecondaryContainer", isDark)
    }

    @JvmStatic
    @JvmOverloads
    @ColorInt
    fun mutedCounterTextColor(resourcesProvider: Theme.ResourcesProvider? = null): Int {
        if (Theme.isCurrentThemeMonet(resourcesProvider)) {
            val dark = resourcesProvider?.isDark ?: Theme.isCurrentThemeDark()
            return getOnSecondaryContainerColor(dark)
        }
        return Theme.getColor(Theme.key_chats_unreadCounterText, resourcesProvider)
    }

    @JvmStatic
    @ColorInt
    fun harmonize(@ColorInt color: Int): Int {
        val contextColor = getHarmonizeContextColor()
        if (contextColor == 0) {
            return color
        }
        return ColorUtils.setAlphaComponent(MaterialColors.harmonize(color, contextColor), Color.alpha(color))
    }

    @JvmStatic
    @ColorInt
    fun getHarmonizeContextColor(): Int {
        if (!isSupported()) {
            return 0
        }
        var color = harmonizeContextColor
        if (color == 0) {
            color = ApplicationLoader.applicationContext.getColor(android.R.color.system_accent1_600)
            harmonizeContextColor = color
        }
        return color
    }

    @JvmStatic
    fun registerReceiver(context: Context) {
        try {
            harmonizeContextColor = 0
            clearColorCache()
            overlayChangeReceiver.register(context)
        } catch (e: Exception) {
            FileLog.e(e)
        }
    }

    @JvmStatic
    fun unregisterReceiver(context: Context) {
        try {
            overlayChangeReceiver.unregister(context)
        } catch (_: Exception) {
        }
    }

    private class OverlayChangeReceiver : BroadcastReceiver() {
        private var isRegistered = false

        fun register(context: Context) {
            if (isRegistered) return
            val packageFilter = IntentFilter(ACTION_OVERLAY_CHANGED)
            packageFilter.addDataScheme("package")
            packageFilter.addDataSchemeSpecificPart("android", PatternMatcher.PATTERN_LITERAL)
            context.applicationContext.registerReceiver(this, packageFilter)
            isRegistered = true
        }

        fun unregister(context: Context) {
            if (!isRegistered) return
            context.applicationContext.unregisterReceiver(this)
            isRegistered = false
        }

        override fun onReceive(context: Context, intent: Intent) {
            if (ACTION_OVERLAY_CHANGED == intent.action) {
                harmonizeContextColor = 0
                clearColorCache()
                Theme.refreshMonetColors()
                if (Theme.isCurrentThemeMonet() || Theme.isCurrentAccentMonet()) {
                    Theme.applyTheme(Theme.getActiveTheme(), Theme.isCurrentThemeNight())
                }
            }
        }
    }

    private class SemanticColor(
        val light: Int,
        val dark: Int,
        val sinceSdk: Int,
        val fallbackLight: String,
        val fallbackDark: String,
        val darkSurface: Boolean,
        val darkMinTone: Float = -1f,
        val darkMaxTone: Float = -1f,
        val lightMaxTone: Float = -1f,
        val maxChroma: Float = -1f,
        val fallbackMaxChroma: Float = -1f,
    )

    private fun semantic(
        name: String,
        sinceSdk: Int,
        light: Int,
        dark: Int,
        fallbackLight: String,
        fallbackDark: String,
        darkSurface: Boolean = false,
        darkMinTone: Float = -1f,
        darkMaxTone: Float = -1f,
        lightMaxTone: Float = -1f,
        maxChroma: Float = -1f,
        fallbackMaxChroma: Float = -1f,
    ) {
        SEMANTIC_MAP[name] = SemanticColor(light, dark, sinceSdk, fallbackLight, fallbackDark, darkSurface, darkMinTone, darkMaxTone, lightMaxTone, maxChroma, fallbackMaxChroma)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun initSemanticColors() {
        val u = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val c = 37

        semantic("primary", u, android.R.color.system_primary_light, android.R.color.system_primary_dark, "a1_600", "a1_200")
        semantic("onPrimary", u, android.R.color.system_on_primary_light, android.R.color.system_on_primary_dark, "mWhite", "a1_800")
        semantic("primaryContainer", u, android.R.color.system_primary_container_light, android.R.color.system_primary_container_dark, "a1_100", "a1_700", darkSurface = true, darkMaxTone = 45f)
        semantic("onPrimaryContainer", u, android.R.color.system_on_primary_container_light, android.R.color.system_on_primary_container_dark, "a1_900", "a1_100", darkMinTone = 60f, fallbackMaxChroma = 12f)
        semantic("inversePrimary", c, android.R.color.system_inverse_primary_light, android.R.color.system_inverse_primary_dark, "a1_200", "a1_600")
        semantic("primaryFixed", u, android.R.color.system_primary_fixed, android.R.color.system_primary_fixed, "a1_100", "a1_100")
        semantic("primaryFixedDim", u, android.R.color.system_primary_fixed_dim, android.R.color.system_primary_fixed_dim, "a1_200", "a1_200")
        semantic("onPrimaryFixed", u, android.R.color.system_on_primary_fixed, android.R.color.system_on_primary_fixed, "a1_900", "a1_900", darkMaxTone = 50f, lightMaxTone = 50f)
        semantic("onPrimaryFixedVariant", u, android.R.color.system_on_primary_fixed_variant, android.R.color.system_on_primary_fixed_variant, "a1_700", "a1_700", darkMaxTone = 55f, lightMaxTone = 55f)

        semantic("secondary", u, android.R.color.system_secondary_light, android.R.color.system_secondary_dark, "a2_600", "a2_200")
        semantic("onSecondary", u, android.R.color.system_on_secondary_light, android.R.color.system_on_secondary_dark, "mWhite", "a2_800")
        semantic("secondaryContainer", u, android.R.color.system_secondary_container_light, android.R.color.system_secondary_container_dark, "a2_100", "a2_700", true)
        semantic("onSecondaryContainer", u, android.R.color.system_on_secondary_container_light, android.R.color.system_on_secondary_container_dark, "a2_900", "a2_100")
        semantic("secondaryFixed", u, android.R.color.system_secondary_fixed, android.R.color.system_secondary_fixed, "a2_100", "a2_100")
        semantic("secondaryFixedDim", u, android.R.color.system_secondary_fixed_dim, android.R.color.system_secondary_fixed_dim, "a2_200", "a2_200")
        semantic("onSecondaryFixed", u, android.R.color.system_on_secondary_fixed, android.R.color.system_on_secondary_fixed, "a2_900", "a2_900")
        semantic("onSecondaryFixedVariant", u, android.R.color.system_on_secondary_fixed_variant, android.R.color.system_on_secondary_fixed_variant, "a2_700", "a2_700")

        semantic("tertiary", u, android.R.color.system_tertiary_light, android.R.color.system_tertiary_dark, "a3_600", "a3_200")
        semantic("onTertiary", u, android.R.color.system_on_tertiary_light, android.R.color.system_on_tertiary_dark, "mWhite", "a3_800")
        semantic("tertiaryContainer", u, android.R.color.system_tertiary_container_light, android.R.color.system_tertiary_container_dark, "a3_100", "a3_700")
        semantic("onTertiaryContainer", u, android.R.color.system_on_tertiary_container_light, android.R.color.system_on_tertiary_container_dark, "a3_900", "a3_100")
        semantic("tertiaryFixed", u, android.R.color.system_tertiary_fixed, android.R.color.system_tertiary_fixed, "a3_100", "a3_100")
        semantic("tertiaryFixedDim", u, android.R.color.system_tertiary_fixed_dim, android.R.color.system_tertiary_fixed_dim, "a3_200", "a3_200")
        semantic("onTertiaryFixed", u, android.R.color.system_on_tertiary_fixed, android.R.color.system_on_tertiary_fixed, "a3_900", "a3_900")
        semantic("onTertiaryFixedVariant", u, android.R.color.system_on_tertiary_fixed_variant, android.R.color.system_on_tertiary_fixed_variant, "a3_700", "a3_700")

        semantic("error", u, android.R.color.system_error_light, android.R.color.system_error_dark, "mError40", "mError80")
        semantic("onError", u, android.R.color.system_on_error_light, android.R.color.system_on_error_dark, "mWhite", "mError20")
        semantic("errorContainer", u, android.R.color.system_error_container_light, android.R.color.system_error_container_dark, "mError90", "mError30")
        semantic("onErrorContainer", u, android.R.color.system_on_error_container_light, android.R.color.system_on_error_container_dark, "mError10", "mError90")

        semantic("background", u, android.R.color.system_background_light, android.R.color.system_background_dark, "n1:98", "n1:6", true)
        semantic("onBackground", u, android.R.color.system_on_background_light, android.R.color.system_on_background_dark, "n1_900", "n1_100", maxChroma = 12f)
        semantic("surface", u, android.R.color.system_surface_light, android.R.color.system_surface_dark, "n1:98", "n1:6", true)
        semantic("onSurface", u, android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark, "n1_900", "n1_100", maxChroma = 12f)
        semantic("surfaceVariant", u, android.R.color.system_surface_variant_light, android.R.color.system_surface_variant_dark, "n2_100", "n2_700", true)
        semantic("onSurfaceVariant", u, android.R.color.system_on_surface_variant_light, android.R.color.system_on_surface_variant_dark, "n2_700", "n2_200")
        semantic("surfaceDim", u, android.R.color.system_surface_dim_light, android.R.color.system_surface_dim_dark, "n1:87", "n1:6", true)
        semantic("surfaceBright", u, android.R.color.system_surface_bright_light, android.R.color.system_surface_bright_dark, "n1:98", "n1:24", true)
        semantic("surfaceContainerLowest", u, android.R.color.system_surface_container_lowest_light, android.R.color.system_surface_container_lowest_dark, "mWhite", "n1:4", true)
        semantic("surfaceContainerLow", u, android.R.color.system_surface_container_low_light, android.R.color.system_surface_container_low_dark, "n1:96", "n1_900", true)
        semantic("surfaceContainer", u, android.R.color.system_surface_container_light, android.R.color.system_surface_container_dark, "n1:94", "n1:12", true)
        semantic("surfaceContainerHigh", u, android.R.color.system_surface_container_high_light, android.R.color.system_surface_container_high_dark, "n1:92", "n1:17", true)
        semantic("surfaceContainerHighest", u, android.R.color.system_surface_container_highest_light, android.R.color.system_surface_container_highest_dark, "n1_100", "n1:22", true)
        semantic("inverseSurface", c, android.R.color.system_inverse_surface_light, android.R.color.system_inverse_surface_dark, "n1_800", "n1_100")
        semantic("inverseOnSurface", c, android.R.color.system_inverse_on_surface_light, android.R.color.system_inverse_on_surface_dark, "n1_50", "n1_800")
        semantic("surfaceTint", c, android.R.color.system_surface_tint_light, android.R.color.system_surface_tint_dark, "a1_600", "a1_200")
        semantic("outline", u, android.R.color.system_outline_light, android.R.color.system_outline_dark, "n2_500", "n2_400")
        semantic("outlineVariant", u, android.R.color.system_outline_variant_light, android.R.color.system_outline_variant_dark, "n2_200", "n2_700", true)
        semantic("scrim", c, android.R.color.system_scrim_light, android.R.color.system_scrim_dark, "mBlack", "mBlack")
        semantic("shadow", c, android.R.color.system_shadow_light, android.R.color.system_shadow_dark, "mBlack", "mBlack")
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun initSystemColors() {
        COLOR_MAP["a1_10"] = android.R.color.system_accent1_10
        COLOR_MAP["a1_50"] = android.R.color.system_accent1_50
        COLOR_MAP["a1_100"] = android.R.color.system_accent1_100
        COLOR_MAP["a1_200"] = android.R.color.system_accent1_200
        COLOR_MAP["a1_300"] = android.R.color.system_accent1_300
        COLOR_MAP["a1_400"] = android.R.color.system_accent1_400
        COLOR_MAP["a1_500"] = android.R.color.system_accent1_500
        COLOR_MAP["a1_600"] = android.R.color.system_accent1_600
        COLOR_MAP["a1_700"] = android.R.color.system_accent1_700
        COLOR_MAP["a1_800"] = android.R.color.system_accent1_800
        COLOR_MAP["a1_900"] = android.R.color.system_accent1_900

        COLOR_MAP["a2_10"] = android.R.color.system_accent2_10
        COLOR_MAP["a2_50"] = android.R.color.system_accent2_50
        COLOR_MAP["a2_100"] = android.R.color.system_accent2_100
        COLOR_MAP["a2_200"] = android.R.color.system_accent2_200
        COLOR_MAP["a2_300"] = android.R.color.system_accent2_300
        COLOR_MAP["a2_400"] = android.R.color.system_accent2_400
        COLOR_MAP["a2_500"] = android.R.color.system_accent2_500
        COLOR_MAP["a2_600"] = android.R.color.system_accent2_600
        COLOR_MAP["a2_700"] = android.R.color.system_accent2_700
        COLOR_MAP["a2_800"] = android.R.color.system_accent2_800
        COLOR_MAP["a2_900"] = android.R.color.system_accent2_900

        COLOR_MAP["a3_10"] = android.R.color.system_accent3_10
        COLOR_MAP["a3_50"] = android.R.color.system_accent3_50
        COLOR_MAP["a3_100"] = android.R.color.system_accent3_100
        COLOR_MAP["a3_200"] = android.R.color.system_accent3_200
        COLOR_MAP["a3_300"] = android.R.color.system_accent3_300
        COLOR_MAP["a3_400"] = android.R.color.system_accent3_400
        COLOR_MAP["a3_500"] = android.R.color.system_accent3_500
        COLOR_MAP["a3_600"] = android.R.color.system_accent3_600
        COLOR_MAP["a3_700"] = android.R.color.system_accent3_700
        COLOR_MAP["a3_800"] = android.R.color.system_accent3_800
        COLOR_MAP["a3_900"] = android.R.color.system_accent3_900

        COLOR_MAP["n1_10"] = android.R.color.system_neutral1_10
        COLOR_MAP["n1_50"] = android.R.color.system_neutral1_50
        COLOR_MAP["n1_100"] = android.R.color.system_neutral1_100
        COLOR_MAP["n1_200"] = android.R.color.system_neutral1_200
        COLOR_MAP["n1_300"] = android.R.color.system_neutral1_300
        COLOR_MAP["n1_400"] = android.R.color.system_neutral1_400
        COLOR_MAP["n1_500"] = android.R.color.system_neutral1_500
        COLOR_MAP["n1_600"] = android.R.color.system_neutral1_600
        COLOR_MAP["n1_700"] = android.R.color.system_neutral1_700
        COLOR_MAP["n1_800"] = android.R.color.system_neutral1_800
        COLOR_MAP["n1_900"] = android.R.color.system_neutral1_900

        COLOR_MAP["n2_10"] = android.R.color.system_neutral2_10
        COLOR_MAP["n2_50"] = android.R.color.system_neutral2_50
        COLOR_MAP["n2_100"] = android.R.color.system_neutral2_100
        COLOR_MAP["n2_200"] = android.R.color.system_neutral2_200
        COLOR_MAP["n2_300"] = android.R.color.system_neutral2_300
        COLOR_MAP["n2_400"] = android.R.color.system_neutral2_400
        COLOR_MAP["n2_500"] = android.R.color.system_neutral2_500
        COLOR_MAP["n2_600"] = android.R.color.system_neutral2_600
        COLOR_MAP["n2_700"] = android.R.color.system_neutral2_700
        COLOR_MAP["n2_800"] = android.R.color.system_neutral2_800
        COLOR_MAP["n2_900"] = android.R.color.system_neutral2_900
    }
}
