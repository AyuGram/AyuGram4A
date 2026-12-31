/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts

import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import androidx.annotation.RequiresApi
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import com.exteragram.messenger.FontMode
import com.exteragram.messenger.customFontId
import com.exteragram.messenger.fontMode
import com.exteragram.messenger.utils.ui.FontUtils
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.UserConfig
import org.telegram.messenger.Utilities
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.LaunchActivity
import org.telegram.ui.PhotoViewer
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

class FontFace(
    val file: String,
    val style: String,
    val weight: Int,
    val italic: Boolean,
    val minWeight: Int,
    val maxWeight: Int,
    val italicAxis: Boolean,
    val minSlant: Float,
    val cyrillic: Boolean,
    val hasOtherAxes: Boolean = false,
) {
    val hasWeightAxis get() = maxWeight > minWeight
    val canSlant get() = italicAxis || minSlant < 0f
    val isVariable get() = hasWeightAxis || canSlant || hasOtherAxes
}

class CustomFont(
    val id: String,
    val name: String,
    val faces: List<FontFace>,
    val fallbacks: List<String> = emptyList(),
    val variations: Map<FontRole, Map<String, Float>> = emptyMap(),
) {
    val isVariable get() = faces.any { it.isVariable }
    val cyrillic get() = faces.filter { !it.italic }.ifEmpty { faces }.all { it.cyrillic }
}

enum class FontRole(val key: String) {
    REGULAR("regular"),
    BOLD("bold"),
    ITALIC("italic"),
    BOLD_ITALIC("bold_italic");

    val isBold get() = this == BOLD || this == BOLD_ITALIC
    val isItalic get() = this == ITALIC || this == BOLD_ITALIC

    companion object {
        fun fromKey(key: String): FontRole? = entries.firstOrNull { it.key == key }
    }
}

class FontMeta(val family: String, val weight: Int, val italic: Boolean)

class ParsedFonts(val files: List<FontFile>, val failures: List<Int>, val meta: Map<FontFile, FontMeta> = emptyMap()) {
    val families: Map<String, List<FontFile>> get() = files.groupBy { meta[it]?.family ?: CustomFonts.familyName(it) }
}

object CustomFonts {

    private const val META_FILE = "font.json"
    private const val CYRILLIC_SAMPLE = "АБВЖЩЫЯабвжщыя"
    private const val BOLD_WEIGHT = 700
    private const val MEDIUM_WEIGHT = 500
    internal const val AXIS_EPSILON = 0.005f

    private const val FADE_DURATION = 220L

    private val unsafeFileChars = Regex("[\\\\/:*?\"<>|\\s]+")

    private val weightNames = mapOf(
        100 to "Thin", 200 to "ExtraLight", 300 to "Light", 400 to "Regular", 500 to "Medium",
        600 to "SemiBold", 700 to "Bold", 800 to "ExtraBold", 900 to "Black",
    )

    private val styleWeights = listOf(
        "extralight" to 200, "ultralight" to 200, "thin" to 100, "hairline" to 100, "light" to 300,
        "semibold" to 600, "demibold" to 600, "extrabold" to 800, "ultrabold" to 800,
        "black" to 900, "heavy" to 900, "medium" to 500, "bold" to 700,
    )

    @Volatile
    private var cached: List<CustomFont>? = null
    private val previews = HashMap<String, Typeface?>()
    private val axesCache = HashMap<String, List<FontFile.Axis>>()
    private val cacheGeneration = AtomicInteger()

    private val root: File
        get() = File(ApplicationLoader.applicationContext.filesDir, "fonts")

    @JvmStatic
    val supportsFallbacks: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    @JvmStatic
    val supportsVariations: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    @JvmStatic
    fun cachedList(): List<CustomFont>? = cached

    @JvmStatic
    fun cachedFind(id: String?): CustomFont? = if (id == null) null else cached?.firstOrNull { it.id == id }

    fun preloadListAsync(onLoaded: () -> Unit) {
        Utilities.globalQueue.postRunnable {
            list()
            AndroidUtilities.runOnUIThread(onLoaded)
        }
    }

    fun preloadPreviewsAsync(fonts: List<CustomFont>, onLoaded: () -> Unit) {
        val missingIds = fonts.filter { !hasCachedPreview(it) }.map { it.id }
        if (missingIds.isEmpty()) {
            AndroidUtilities.runOnUIThread(onLoaded)
            return
        }
        Utilities.globalQueue.postRunnable {
            for (id in missingIds) {
                val gen = cacheGeneration.get()
                val font = find(id) ?: continue
                previewTypeface(font, gen)
            }
            AndroidUtilities.runOnUIThread(onLoaded)
        }
    }

    fun preloadStylesAsync(fontId: String, onLoaded: () -> Unit) {
        Utilities.globalQueue.postRunnable {
            val gen = cacheGeneration.get()
            val font = find(fontId)
            if (font != null) {
                for (face in font.faces) {
                    if (cacheGeneration.get() != gen) break
                    axes(font, face, gen)
                    val roles = roles(font, face)
                    if (canEditVariations(font, face) && roles.any { editableAxes(font, face, it).isNotEmpty() }) {
                        for (role in roles) {
                            if (cacheGeneration.get() != gen) break
                            roleTypeface(font, role, gen)
                        }
                    } else {
                        faceTypeface(font, face, gen)
                    }
                }
                if (supportsFallbacks && cacheGeneration.get() == gen) {
                    for (fallback in fallbacks(font)) {
                        if (cacheGeneration.get() != gen) break
                        previewTypeface(fallback, gen)
                    }
                }
            }
            AndroidUtilities.runOnUIThread(onLoaded)
        }
    }

    @JvmStatic
    fun list(): List<CustomFont> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val fonts = root.listFiles()?.mapNotNull(::read)?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()
            cached = fonts
            return fonts
        }
    }

    @JvmStatic
    fun selected(): CustomFont? {
        val id = customFontId ?: return null
        return list().firstOrNull { it.id == id }
    }

    @JvmStatic
    fun find(id: String?): CustomFont? = if (id == null) null else list().firstOrNull { it.id == id }

    @JvmStatic
    fun isActive(font: CustomFont): Boolean = fontMode == FontMode.CUSTOM && customFontId == font.id

    @JvmStatic
    fun isInUse(font: CustomFont): Boolean {
        if (isActive(font)) return true
        if (fontMode != FontMode.CUSTOM) return false
        val active = selected() ?: return false
        return fallbacks(active).any { it.id == font.id }
    }

    fun fallbacks(font: CustomFont): List<CustomFont> {
        if (!supportsFallbacks) return emptyList()
        return font.fallbacks.mapNotNull { id -> if (id == font.id) null else find(id) }
    }

    fun fallbackCandidates(font: CustomFont): List<CustomFont> =
        list().filter { it.id != font.id && it.id !in font.fallbacks }

    fun setFallbacks(font: CustomFont, ids: List<String>): CustomFont {
        synchronized(this) {
            val current = find(font.id) ?: return font
            val dir = File(root, current.id)
            if (!dir.isDirectory) return current
            val updated = CustomFont(current.id, current.name, current.faces, ids.distinct().filter { it != current.id }, current.variations)
            try {
                write(dir, updated)
            } catch (e: Exception) {
                FileLog.e(e)
                return current
            }
            updateCachedFont(updated, clearAxes = false)
            return updated
        }
    }

    fun setFallbacksAsync(font: CustomFont, ids: List<String>, onDone: (Boolean) -> Unit) {
        val active = isActive(font)
        Utilities.globalQueue.postRunnable {
            val wrote = synchronized(this) {
                val current = find(font.id) ?: return@synchronized false
                val dir = File(root, current.id)
                if (!dir.isDirectory) return@synchronized false
                val updated = CustomFont(current.id, current.name, current.faces, ids.distinct().filter { it != current.id }, current.variations)
                try {
                    write(dir, updated)
                } catch (e: Exception) {
                    FileLog.e(e)
                    return@synchronized false
                }
                updateCachedFont(updated, clearAxes = false)
                true
            }
            AndroidUtilities.runOnUIThread {
                val applied = wrote && (active || isActive(font))
                if (applied) apply()
                onDone(applied)
            }
        }
    }

    fun setVariations(font: CustomFont, variations: Map<FontRole, Map<String, Float>>): CustomFont {
        val cleaned = LinkedHashMap<FontRole, Map<String, Float>>()
        for (role in FontRole.entries) {
            val raw = variations[role] ?: continue
            val face = faceForRole(font, role) ?: continue
            val fileAxes = axes(font, face).associateBy { it.tag }
            val roleMap = LinkedHashMap<String, Float>()
            for ((tag, value) in raw) {
                val axis = fileAxes[tag] ?: continue
                if (axis.hidden || tag == FontFile.AXIS_ITALIC) continue
                if (tag == FontFile.AXIS_SLANT && !supportsSlantEdit(face, role)) continue
                val clamped = value.coerceIn(axis.min, axis.max)
                val defaultVal = defaultAxisValue(font, face, role, axis)
                if (abs(clamped - defaultVal) >= AXIS_EPSILON) {
                    roleMap[tag] = clamped
                }
            }
            if (roleMap.isNotEmpty()) cleaned[role] = roleMap
        }
        val updated = CustomFont(font.id, font.name, font.faces, font.fallbacks, cleaned)
        synchronized(this) {
            try {
                write(File(root, font.id), updated)
            } catch (e: Exception) {
                FileLog.e(e)
                return font
            }
            updateCachedFont(updated, clearAxes = false)
        }
        return updated
    }

    fun cachedAxes(font: CustomFont, face: FontFace): List<FontFile.Axis>? =
        synchronized(axesCache) { axesCache["${font.id}/${face.file}"] }

    fun axes(font: CustomFont, face: FontFace): List<FontFile.Axis> = axes(font, face, null)

    private fun axes(font: CustomFont, face: FontFace, expectedGen: Int?): List<FontFile.Axis> {
        val key = "${font.id}/${face.file}"
        val checkGen: Int
        synchronized(axesCache) {
            axesCache[key]?.let { return it }
            checkGen = expectedGen ?: cacheGeneration.get()
        }
        val loaded = FontFile.readAxes(File(File(root, font.id), face.file))
        synchronized(axesCache) {
            if (cacheGeneration.get() == checkGen) {
                axesCache[key] = loaded
            }
        }
        return loaded
    }

    fun visibleAxes(font: CustomFont, face: FontFace): List<FontFile.Axis> =
        axes(font, face).filter { !it.hidden && it.tag != FontFile.AXIS_ITALIC }

    fun supportsSlantEdit(face: FontFace, role: FontRole): Boolean =
        role.isItalic && !face.italic && !face.italicAxis && face.minSlant < 0f

    fun editableAxes(font: CustomFont, face: FontFace, role: FontRole): List<FontFile.Axis> {
        if (!supportsVariations) return emptyList()
        return visibleAxes(font, face).filter { axis ->
            axis.tag != FontFile.AXIS_SLANT || supportsSlantEdit(face, role)
        }
    }

    fun canEditVariations(font: CustomFont, face: FontFace): Boolean =
        supportsVariations && visibleAxes(font, face).isNotEmpty()

    fun resolvedWeight(font: CustomFont, role: FontRole): Int? {
        val (weight, italic) = roleParams(role)
        return resolve(font, weight, italic)?.weight
    }

    fun editableRoles(font: CustomFont): List<FontRole> {
        if (!supportsVariations) return emptyList()
        return FontRole.entries.filter { role ->
            val face = faceForRole(font, role) ?: return@filter false
            editableAxes(font, face, role).isNotEmpty()
        }
    }

    fun faceForRole(font: CustomFont, role: FontRole): FontFace? {
        val (weight, italic) = roleParams(role)
        return resolve(font, weight, italic)?.face
    }

    fun defaultAxisValue(font: CustomFont, face: FontFace, role: FontRole, axis: FontFile.Axis): Float = when (axis.tag) {
        FontFile.AXIS_WEIGHT -> defaultRoleWeight(face, role).toFloat().coerceIn(axis.min, axis.max)
        FontFile.AXIS_SLANT -> if (supportsSlantEdit(face, role)) face.minSlant.coerceIn(axis.min, axis.max) else 0f.coerceIn(axis.min, axis.max)
        else -> axis.def.coerceIn(axis.min, axis.max)
    }

    fun effectiveAxisValue(
        font: CustomFont,
        face: FontFace,
        role: FontRole,
        axis: FontFile.Axis,
        overrides: Map<String, Float>? = font.variations[role],
    ): Float = (overrides?.get(axis.tag) ?: defaultAxisValue(font, face, role, axis)).coerceIn(axis.min, axis.max)

    fun previewVariationSettings(
        font: CustomFont,
        face: FontFace,
        role: FontRole,
        overrides: Map<String, Float>? = font.variations[role],
    ): String? {
        if (!supportsVariations) return null
        val fileAxes = axes(font, face)
        if (fileAxes.isEmpty()) return null
        val settings = ArrayList<String>(fileAxes.size)
        for (axis in fileAxes) {
            if (axis.hidden) continue
            val value = when (axis.tag) {
                FontFile.AXIS_ITALIC -> if (role.isItalic && !face.italic) 1f else 0f
                else -> effectiveAxisValue(font, face, role, axis, overrides)
            }
            settings.add("'${axis.tag}' ${formatAxisValue(value.coerceIn(axis.min, axis.max))}")
        }
        return settings.joinToString(", ").ifEmpty { null }
    }

    internal fun faceFile(font: CustomFont, face: FontFace): File = File(File(root, font.id), face.file)

    internal fun formatAxisValue(value: Float): String {
        val rounded = value.roundToInt()
        if (abs(value - rounded) < AXIS_EPSILON) return (if (rounded == 0) 0 else rounded).toString()
        val formatted = String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        return if (formatted == "-0") "0" else formatted
    }

    private fun defaultRoleWeight(face: FontFace, role: FontRole): Int {
        val regular = 400.coerceIn(face.minWeight, face.maxWeight)
        if (!role.isBold) return regular
        val medium = MEDIUM_WEIGHT.coerceIn(face.minWeight, face.maxWeight)
        return if (medium > regular) medium else (regular + MEDIUM_WEIGHT - 400).coerceIn(face.minWeight, face.maxWeight)
    }

    private fun roleParams(role: FontRole): Pair<Int, Boolean> = when (role) {
        FontRole.REGULAR -> 400 to false
        FontRole.BOLD -> MEDIUM_WEIGHT to false
        FontRole.ITALIC -> 400 to true
        FontRole.BOLD_ITALIC -> MEDIUM_WEIGHT to true
    }

    private fun roleFor(weight: Int, italic: Boolean): FontRole = when {
        weight >= MEDIUM_WEIGHT && italic -> FontRole.BOLD_ITALIC
        weight >= MEDIUM_WEIGHT -> FontRole.BOLD
        italic -> FontRole.ITALIC
        else -> FontRole.REGULAR
    }

    @JvmStatic
    fun coversCyrillic(font: CustomFont): Boolean = font.cyrillic || fallbacks(font).any { it.cyrillic }

    @JvmStatic
    fun familyName(file: FontFile): String = file.family?.takeIf(String::isNotBlank) ?: "Font"

    fun hasCachedPreview(font: CustomFont): Boolean = synchronized(previews) { previews.containsKey("${font.id}/preview") }

    fun cachedPreviewTypeface(font: CustomFont): Typeface? = synchronized(previews) { previews["${font.id}/preview"] }

    fun hasCachedFaceTypeface(font: CustomFont, face: FontFace): Boolean = synchronized(previews) { previews.containsKey("${font.id}/${face.file}") }

    fun cachedFaceTypeface(font: CustomFont, face: FontFace): Typeface? = synchronized(previews) { previews["${font.id}/${face.file}"] }

    fun hasCachedRoleTypeface(font: CustomFont, role: FontRole): Boolean = synchronized(previews) { previews.containsKey("${font.id}/role/${role.key}") }

    fun cachedRoleTypeface(font: CustomFont, role: FontRole): Typeface? = synchronized(previews) { previews["${font.id}/role/${role.key}"] }

    fun previewTypeface(font: CustomFont): Typeface? = previewTypeface(font, null)

    private fun previewTypeface(font: CustomFont, expectedGen: Int?): Typeface? = cachedTypeface("${font.id}/preview", expectedGen) {
        build(font, 400, false)
    }

    fun faceTypeface(font: CustomFont, face: FontFace): Typeface? = faceTypeface(font, face, null)

    private fun faceTypeface(font: CustomFont, face: FontFace, expectedGen: Int?): Typeface? = cachedTypeface("${font.id}/${face.file}", expectedGen) {
        loadFile(File(File(root, font.id), face.file))
    }

    fun roleTypeface(font: CustomFont, role: FontRole): Typeface? = roleTypeface(font, role, null)

    private fun roleTypeface(font: CustomFont, role: FontRole, expectedGen: Int?): Typeface? = cachedTypeface("${font.id}/role/${role.key}", expectedGen) {
        val (weight, italic) = roleParams(role)
        build(font, weight, italic)
    }

    fun sampleTypeface(font: FontFile): Typeface? {
        val file = File(ApplicationLoader.applicationContext.cacheDir, "font_sample_${UUID.randomUUID()}.ttf")
        return try {
            file.writeBytes(font.normalized())
            loadFile(file)
        } catch (e: Exception) {
            FileLog.e(e)
            null
        } finally {
            file.delete()
        }
    }

    fun roles(font: CustomFont, face: FontFace): List<FontRole> {
        val roles = ArrayList<FontRole>(4)
        if (resolve(font, 400, false)?.face === face) roles.add(FontRole.REGULAR)
        if (resolve(font, MEDIUM_WEIGHT, false)?.face === face) roles.add(FontRole.BOLD)
        if (resolve(font, 400, true)?.face === face) roles.add(FontRole.ITALIC)
        if (resolve(font, MEDIUM_WEIGHT, true)?.face === face) roles.add(FontRole.BOLD_ITALIC)
        return roles
    }

    private fun cachedTypeface(key: String, expectedGen: Int?, create: () -> Typeface?): Typeface? {
        val checkGen: Int
        synchronized(previews) {
            if (previews.containsKey(key)) return previews[key]
            checkGen = expectedGen ?: cacheGeneration.get()
            if (expectedGen != null && cacheGeneration.get() != expectedGen) return null
        }
        val typeface = try {
            create()
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
        synchronized(previews) {
            if (cacheGeneration.get() == checkGen) {
                previews[key] = typeface
            }
        }
        return typeface
    }

    internal fun loadFile(file: File): Typeface? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val builder = Typeface.Builder(file)
        FontUtils.getSystemFallbackFamily()?.let(builder::setFallback)
        builder.build()
    } else {
        Typeface.createFromFile(file)
    }

    private fun updateCachedFont(updated: CustomFont, clearAxes: Boolean) {
        cached = cached?.map { if (it.id == updated.id) updated else it }
        cacheGeneration.incrementAndGet()
        synchronized(previews) { previews.clear() }
        if (clearAxes) {
            synchronized(axesCache) { axesCache.keys.removeAll { it.startsWith("${updated.id}/") } }
        }
    }

    private fun invalidate(clearAxes: Boolean = true) {
        cached = null
        cacheGeneration.incrementAndGet()
        synchronized(previews) { previews.clear() }
        if (clearAxes) {
            synchronized(axesCache) { axesCache.clear() }
        }
    }

    @JvmStatic
    fun getTypeface(assetPath: String): Typeface? {
        val font = selected() ?: return null
        val (weight, italic) = when (assetPath) {
            AndroidUtilities.TYPEFACE_ROBOTO_REGULAR -> 400 to false
            AndroidUtilities.TYPEFACE_ROBOTO_ITALIC -> 400 to true
            AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM -> MEDIUM_WEIGHT to false
            AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC -> MEDIUM_WEIGHT to true
            AndroidUtilities.TYPEFACE_ROBOTO_CONDENSED_BOLD -> BOLD_WEIGHT to false
            AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD,
            AndroidUtilities.TYPEFACE_NUNITO_EXTRABOLD -> 800 to false
            else -> return null
        }
        return try {
            build(font, weight, italic)
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
    }

    private class Resolved(val face: FontFace, val weight: Int, val distinct: Boolean)

    private class FaceSpec(val file: File, val settings: String?, val weight: Int, val slanted: Boolean, val distinct: Boolean)

    private fun build(font: CustomFont, weight: Int, italic: Boolean): Typeface? {
        val spec = spec(font, weight, italic) ?: return null
        val bold = weight >= MEDIUM_WEIGHT
        val fakeBold = bold && !spec.distinct
        val fakeItalic = italic && !spec.slanted
        val declared = when {
            fakeBold -> 400
            bold -> maxOf(BOLD_WEIGHT, spec.weight)
            else -> spec.weight
        }
        val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            buildStack(font, spec, declared, if (fakeBold) BOLD_WEIGHT else declared, weight, italic)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val builder = Typeface.Builder(spec.file)
            spec.settings?.let(builder::setFontVariationSettings)
            builder.setWeight(declared)
            builder.setItalic(spec.slanted)
            builder.build()
        } else {
            Typeface.createFromFile(spec.file)
        } ?: return null
        val style = (if (fakeBold) Typeface.BOLD else 0) or (if (fakeItalic) Typeface.ITALIC else 0)
        return if (style != 0) Typeface.create(base, style) else base
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildStack(font: CustomFont, spec: FaceSpec, declared: Int, wanted: Int, weight: Int, italic: Boolean): Typeface {
        val builder = Typeface.CustomFallbackBuilder(family(spec, declared))
        for (fallback in fallbacks(font)) {
            try {
                val fallbackSpec = spec(fallback, weight, italic) ?: continue
                val fakeBold = weight >= MEDIUM_WEIGHT && !fallbackSpec.distinct
                builder.addCustomFallback(family(fallbackSpec, if (fakeBold) 400 else wanted))
            } catch (e: Exception) {
                FileLog.e(e)
            }
        }
        FontUtils.getSystemFallbackFamily()?.let(builder::setSystemFallback)
        builder.setStyle(FontStyle(declared, slant(spec)))
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun family(spec: FaceSpec, declared: Int): FontFamily {
        val builder = Font.Builder(spec.file)
        spec.settings?.let(builder::setFontVariationSettings)
        builder.setWeight(declared)
        builder.setSlant(slant(spec))
        return FontFamily.Builder(builder.build()).build()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun slant(spec: FaceSpec): Int =
        if (spec.slanted) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT

    private fun spec(font: CustomFont, weight: Int, italic: Boolean): FaceSpec? {
        val resolved = resolve(font, weight, italic) ?: return null
        val face = resolved.face
        val role = roleFor(weight, italic)
        val overrides = font.variations[role]
        val axesSupported = supportsVariations
        val settings = ArrayList<String>(4)
        if (axesSupported && face.hasWeightAxis) settings.add("'wght' ${resolved.weight}")
        var slanted = face.italic
        if (axesSupported && italic && !face.italic) {
            if (face.italicAxis) {
                settings.add("'ital' 1")
                slanted = true
            } else if (face.minSlant < 0f) {
                val slantAxis = axes(font, face).firstOrNull { it.tag == FontFile.AXIS_SLANT }
                val rawSlant = overrides?.get(FontFile.AXIS_SLANT) ?: face.minSlant
                val slantVal = if (slantAxis != null) rawSlant.coerceIn(slantAxis.min, slantAxis.max) else rawSlant
                settings.add("'slnt' ${formatAxisValue(slantVal)}")
                slanted = true
            }
        }
        if (axesSupported && !overrides.isNullOrEmpty()) {
            for (axis in axes(font, face)) {
                if (axis.hidden || axis.tag == FontFile.AXIS_WEIGHT || axis.tag == FontFile.AXIS_ITALIC || axis.tag == FontFile.AXIS_SLANT) {
                    continue
                }
                val value = overrides[axis.tag] ?: continue
                settings.add("'${axis.tag}' ${formatAxisValue(value.coerceIn(axis.min, axis.max))}")
            }
        }
        return FaceSpec(
            file = File(File(root, font.id), face.file),
            settings = settings.joinToString(", ").ifEmpty { null },
            weight = resolved.weight,
            slanted = slanted,
            distinct = resolved.distinct,
        )
    }

    private fun resolve(font: CustomFont, weight: Int, italic: Boolean): Resolved? {
        val pool = pool(font, italic)
        val regular = pick(pool, 400) ?: return null
        val regularRole = if (italic) FontRole.ITALIC else FontRole.REGULAR
        val regularOverride = if (hasUsableWeightAxis(regular)) font.variations[regularRole]?.get(FontFile.AXIS_WEIGHT)?.roundToInt() else null
        val regularWeight = rendered(regular, regularOverride ?: 400)
        if (weight < MEDIUM_WEIGHT) return Resolved(regular, regularWeight, true)
        val face = pick(pool, weight) ?: return null
        val boldRole = roleFor(weight, italic)
        val boldOverride = if (hasUsableWeightAxis(face)) font.variations[boldRole]?.get(FontFile.AXIS_WEIGHT)?.roundToInt() else null
        if (boldOverride != null) {
            val target = if (weight > MEDIUM_WEIGHT) {
                val shifted = if (boldOverride < MEDIUM_WEIGHT) weight + (boldOverride - MEDIUM_WEIGHT) else maxOf(weight, boldOverride)
                shifted.coerceIn(maxOf(face.minWeight, boldOverride), face.maxWeight)
            } else {
                boldOverride.coerceIn(face.minWeight, face.maxWeight)
            }
            return Resolved(face, target, true)
        }
        val faceWeight = rendered(face, weight)
        if (faceWeight > regularWeight) return Resolved(face, faceWeight, true)
        val target = regularWeight + weight - 400
        var best: Resolved? = null
        for (candidate in pool) {
            val variable = hasUsableWeightAxis(candidate)
            if ((if (variable) candidate.maxWeight else candidate.weight) <= regularWeight) continue
            val candidateWeight = if (variable) {
                target.coerceIn(maxOf(candidate.minWeight, regularWeight + 1), candidate.maxWeight)
            } else {
                candidate.weight
            }
            if (best == null || abs(candidateWeight - target) < abs(best.weight - target)) {
                best = Resolved(candidate, candidateWeight, true)
            }
        }
        return best ?: Resolved(face, faceWeight, false)
    }

    private fun hasUsableWeightAxis(face: FontFace): Boolean =
        face.hasWeightAxis && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    private fun rendered(face: FontFace, weight: Int): Int =
        if (hasUsableWeightAxis(face)) weight.coerceIn(face.minWeight, face.maxWeight) else face.weight

    private fun pool(font: CustomFont, italic: Boolean): List<FontFace> {
        val faces = font.faces
        return faces.filter { it.italic == italic }
            .ifEmpty { if (italic) faces.filter { it.canSlant } else emptyList() }
            .ifEmpty { faces.filter { !it.italic } }
            .ifEmpty { faces }
    }

    private fun pick(pool: List<FontFace>, weight: Int): FontFace? {
        pool.firstOrNull { it.hasWeightAxis && weight >= it.minWeight && weight <= it.maxWeight }?.let { return it }
        if (weight >= MEDIUM_WEIGHT) {
            pool.filter { it.weight >= weight && it.weight <= weight + 200 }.minByOrNull { it.weight }?.let { return it }
            pool.filter { it.weight >= MEDIUM_WEIGHT }.minByOrNull { abs(it.weight - weight) }?.let { return it }
        }
        return pool.minWithOrNull(compareBy({ abs(it.weight - 400) }, { it.weight }))
    }

    fun readUris(uris: List<Uri>): ParsedFonts {
        val resolver = ApplicationLoader.applicationContext.contentResolver
        return read(uris.map { uri -> { resolver.openInputStream(uri) } })
    }

    fun readFiles(files: List<File>): ParsedFonts = read(files.map { file -> { file.inputStream() } })

    private fun read(sources: List<() -> InputStream?>): ParsedFonts {
        val parsed = ArrayList<FontFile>()
        val failures = ArrayList<Int>()
        for (source in sources) {
            try {
                val bytes = source()?.use { it.readNBytesCompat(FontFile.MAX_SIZE + 1) }
                when {
                    bytes == null -> failures.add(FontFile.ERROR_INVALID)
                    bytes.size > FontFile.MAX_SIZE -> failures.add(FontFile.ERROR_TOO_LARGE)
                    else -> parsed.add(FontFile.parse(bytes))
                }
            } catch (e: FontFile.InvalidFontException) {
                failures.add(e.reason)
            } catch (e: Exception) {
                FileLog.e(e)
                failures.add(FontFile.ERROR_INVALID)
            }
        }
        return ParsedFonts(parsed, failures)
    }

    fun install(parsed: ParsedFonts, into: CustomFont? = null): ImportResult {
        val failures = ArrayList(parsed.failures)
        val imported = ArrayList<CustomFont>()
        synchronized(this) {
            val existing = list()
            val target = into?.let { font -> existing.firstOrNull { it.id == font.id } }
            val groups = if (target != null) mapOf(target.name to parsed.files) else parsed.families
            for ((name, files) in groups) {
                if (files.isEmpty()) continue
                val previous = target ?: existing.firstOrNull { it.name.equals(name, ignoreCase = true) }
                val id = previous?.id ?: UUID.randomUUID().toString()
                val dir = File(root, id)
                dir.mkdirs()
                val faces = previous?.faces?.toMutableList() ?: ArrayList()
                val obsolete = ArrayList<File>()
                val written = ArrayList<File>()
                var added = false
                for (file in files) {
                    val fileName = UUID.randomUUID().toString() + ".ttf"
                    val stored = File(dir, fileName)
                    if (!store(file, stored)) {
                        stored.delete()
                        failures.add(FontFile.ERROR_UNSUPPORTED)
                        continue
                    }
                    written.add(stored)
                    added = true
                    val meta = parsed.meta[file]
                    val weight = meta?.weight ?: effectiveWeight(file)
                    val italic = meta?.italic ?: file.italic
                    faces.firstOrNull { it.weight == weight && it.italic == italic && it.hasWeightAxis == file.hasWeightAxis }?.let {
                        faces.remove(it)
                        obsolete.add(File(dir, it.file))
                    }
                    faces.add(
                        FontFace(
                            file = fileName,
                            style = file.style?.takeIf { meta == null && it.isNotBlank() } ?: styleName(weight, italic),
                            weight = weight,
                            italic = italic,
                            minWeight = if (file.hasWeightAxis) file.minWeight else weight,
                            maxWeight = if (file.hasWeightAxis) file.maxWeight else weight,
                            italicAxis = file.hasItalicAxis,
                            minSlant = if (file.hasSlantAxis) file.minSlant else 0f,
                            cyrillic = file.supports(CYRILLIC_SAMPLE),
                            hasOtherAxes = file.hasOtherAxes(),
                        )
                    )
                }
                if (!added) {
                    if (previous == null) dir.deleteRecursively()
                    continue
                }
                val font = CustomFont(id, previous?.name ?: name, sorted(faces), previous?.fallbacks ?: emptyList(), previous?.variations ?: emptyMap())
                try {
                    write(dir, font)
                } catch (e: Exception) {
                    FileLog.e(e)
                    for (file in written) file.delete()
                    if (previous == null) dir.deleteRecursively()
                    failures.add(FontFile.ERROR_INVALID)
                    continue
                }
                for (file in obsolete) file.delete()
                imported.add(font)
            }
            invalidate()
            list()
        }
        return ImportResult(imported, failures)
    }

    fun export(font: CustomFont, faces: List<FontFace>): List<File> {
        val source = File(root, font.id)
        val target = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE)
        val family = fileNamePart(font.name).ifEmpty { "Font" }
        val used = HashSet<String>()
        return faces.mapNotNull { face ->
            try {
                val stored = File(source, face.file)
                val style = fileNamePart(face.style)
                val base = if (font.faces.size == 1 || style.isEmpty()) family else "$family-$style"
                var name = base
                var index = 2
                while (!used.add(name.lowercase(Locale.ROOT))) name = "$base-${index++}"
                val file = File(target, name + if (isOpenTypeCff(stored)) ".otf" else ".ttf")
                stored.copyTo(file, overwrite = true)
                file
            } catch (e: Exception) {
                FileLog.e(e)
                null
            }
        }
    }

    private fun fileNamePart(text: String): String = text.replace(unsafeFileChars, "")

    private fun isOpenTypeCff(file: File): Boolean = file.inputStream().use { stream ->
        val magic = ByteArray(4)
        stream.read(magic) == 4 && String(magic, Charsets.ISO_8859_1) == "OTTO"
    }

    fun removeFace(font: CustomFont, face: FontFace): CustomFont? {
        val updated = synchronized(this) {
            val current = find(font.id) ?: return null
            val faces = current.faces.filter { it.file != face.file }
            if (faces.isEmpty()) {
                return@synchronized null
            }
            val dir = File(root, current.id)
            if (!dir.isDirectory) return current
            val next = CustomFont(current.id, current.name, faces, current.fallbacks, if (faces.any { it.isVariable }) current.variations else emptyMap())
            try {
                write(dir, next)
            } catch (e: Exception) {
                FileLog.e(e)
                return current
            }
            File(dir, face.file).delete()
            updateCachedFont(next, clearAxes = false)
            synchronized(axesCache) { axesCache.remove("${current.id}/${face.file}") }
            next
        }
        if (updated == null) {
            delete(font)
            return null
        }
        if (isInUse(updated)) apply()
        return updated
    }

    fun removeFaceAsync(font: CustomFont, face: FontFace, onDone: (Boolean) -> Unit) {
        val active = isInUse(font)
        val fallback = !isActive(font) && active
        Utilities.globalQueue.postRunnable {
            var deleted = false
            val updated = synchronized(this) {
                val current = find(font.id) ?: return@synchronized null
                val faces = current.faces.filter { it.file != face.file }
                if (faces.isEmpty()) {
                    deleteFontFilesLocked(current.id)
                    deleted = true
                    return@synchronized null
                }
                val dir = File(root, current.id)
                if (!dir.isDirectory) return@synchronized null
                val next = CustomFont(current.id, current.name, faces, current.fallbacks, if (faces.any { it.isVariable }) current.variations else emptyMap())
                try {
                    write(dir, next)
                } catch (e: Exception) {
                    FileLog.e(e)
                    return@synchronized null
                }
                File(dir, face.file).delete()
                updateCachedFont(next, clearAxes = false)
                synchronized(axesCache) { axesCache.remove("${current.id}/${face.file}") }
                next
            }
            AndroidUtilities.runOnUIThread {
                val applied = if (deleted) {
                    applyAfterDelete(font.id, fallback)
                } else if (updated != null && (active || isInUse(updated))) {
                    apply()
                    true
                } else {
                    false
                }
                onDone(applied)
            }
        }
    }

    fun delete(font: CustomFont) {
        val fallback = !isActive(font) && isInUse(font)
        synchronized(this) {
            deleteFontFilesLocked(font.id)
        }
        applyAfterDelete(font.id, fallback)
    }

    fun deleteAsync(font: CustomFont, onDone: () -> Unit) {
        val fallback = !isActive(font) && isInUse(font)
        Utilities.globalQueue.postRunnable {
            synchronized(this) {
                deleteFontFilesLocked(font.id)
            }
            AndroidUtilities.runOnUIThread {
                applyAfterDelete(font.id, fallback)
                onDone()
            }
        }
    }

    private fun deleteFontFilesLocked(fontId: String) {
        File(root, fontId).deleteRecursively()
        cached = cached?.filter { it.id != fontId }
        cacheGeneration.incrementAndGet()
        synchronized(previews) { previews.clear() }
        synchronized(axesCache) { axesCache.keys.removeAll { it.startsWith("$fontId/") } }
    }

    private fun applyAfterDelete(fontId: String, fallback: Boolean): Boolean {
        if (customFontId == fontId) {
            customFontId = null
            if (fontMode == FontMode.CUSTOM) {
                fontMode = FontMode.SYSTEM
                apply()
                return true
            }
        } else if (fallback) {
            apply()
            return true
        }
        return false
    }

    fun select(mode: FontMode, font: CustomFont? = null) {
        if (mode == FontMode.CUSTOM) {
            customFontId = font?.id ?: return
        }
        fontMode = mode
        apply()
    }

    fun apply() {
        AndroidUtilities.clearTypefaceCache()
        FontUtils.applyDefaultTypeface()
        val activity = LaunchActivity.instance ?: return
        val fade = snapshot(activity)
        Theme.chat_msgTextPaint = null
        Theme.chat_infoPaint = null
        Theme.dialogs_countTextPaint = null
        Theme.createCommonDialogResources(activity)
        Theme.createCommonChatResources()
        Theme.reloadAllResources(activity)
        for (layout in arrayOf(activity.actionBarLayout, activity.layersActionBarLayout, activity.rightActionBarLayout)) {
            for (fragment in layout?.fragmentStack ?: continue) {
                if (fragment !is ChatActivity) continue
                for (message in fragment.messages) {
                    message.resetLayout()
                    message.forceUpdate = true
                }
            }
        }
        activity.rebuildAllFragments(true)
        if (PhotoViewer.hasInstance() && !PhotoViewer.getInstance().isVisible) {
            PhotoViewer.getInstance().destroyPhotoViewer()
        }
        fade?.run()
    }

    private fun snapshot(activity: LaunchActivity): Runnable? {
        val content = activity.drawerLayoutContainer ?: return null
        val parent = content.parent as? ViewGroup ?: return null
        if (content.width <= 0 || content.height <= 0 || !content.isLaidOut) return null
        val bitmap: Bitmap = try {
            AndroidUtilities.snapshotView(content)
        } catch (e: Throwable) {
            FileLog.e(e)
            return null
        }
        val overlay = ImageView(activity)
        overlay.setImageBitmap(bitmap)
        parent.addView(overlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
        return Runnable {
            overlay.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    overlay.viewTreeObserver.removeOnPreDrawListener(this)
                    overlay.post {
                        overlay.animate().alpha(0f).setDuration(FADE_DURATION).setInterpolator(CubicBezierInterpolator.DEFAULT).withEndAction {
                            parent.removeView(overlay)
                            overlay.setImageDrawable(null)
                            bitmap.recycle()
                        }.start()
                    }
                    return true
                }
            })
            overlay.invalidate()
        }
    }

    @JvmStatic
    fun needsCyrillicWarning(font: CustomFont?): Boolean = font != null && !coversCyrillic(font) && cyrillicMatters()

    @JvmStatic
    fun cyrillicMatters(): Boolean {
        if (LocaleController.getInstance().currentLocale?.language == "ru") return true
        for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            val config = UserConfig.getInstance(account)
            if (config.isClientActivated && config.currentUser?.phone?.startsWith("7") == true) return true
        }
        return false
    }

    private fun store(font: FontFile, target: File): Boolean = try {
        target.writeBytes(font.normalized())
        loadFile(target) != null
    } catch (e: Exception) {
        FileLog.e(e)
        false
    }

    private fun styleName(weight: Int, italic: Boolean): String {
        val name = weightNames[weight] ?: weight.toString()
        return when {
            !italic -> name
            weight == 400 -> "Italic"
            else -> "$name Italic"
        }
    }

    private fun sorted(faces: List<FontFace>): List<FontFace> =
        faces.sortedWith(compareBy({ it.weight }, { it.italic }))

    private fun effectiveWeight(file: FontFile): Int {
        if (file.hasWeightAxis || file.weight != 400) return file.weight
        val style = file.style?.lowercase(Locale.ROOT)?.filter { it.isLetter() } ?: return file.weight
        return styleWeights.firstOrNull { style.contains(it.first) }?.second ?: file.weight
    }

    private fun read(dir: File): CustomFont? {
        val meta = File(dir, META_FILE)
        return try {
            val bytes = AtomicFile(meta).readFully()
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val cyrillic = json.optBoolean("cyrillic", true)
            val array = json.getJSONArray("faces")
            val faces = ArrayList<FontFace>(array.length())
            for (i in 0 until array.length()) {
                val face = array.getJSONObject(i)
                if (!File(dir, face.getString("file")).isFile) continue
                val weight = face.getInt("weight")
                val italic = face.getBoolean("italic")
                faces.add(
                    FontFace(
                        file = face.getString("file"),
                        style = face.optString("style").ifBlank { styleName(weight, italic) },
                        weight = weight,
                        italic = italic,
                        minWeight = face.getInt("minWeight"),
                        maxWeight = face.getInt("maxWeight"),
                        italicAxis = face.getBoolean("italicAxis"),
                        minSlant = face.getDouble("minSlant").toFloat(),
                        cyrillic = face.optBoolean("cyrillic", cyrillic),
                        hasOtherAxes = face.optBoolean("hasOtherAxes", false),
                    )
                )
            }
            val fallbacks = ArrayList<String>()
            json.optJSONArray("fallbacks")?.let { ids ->
                for (i in 0 until ids.length()) fallbacks.add(ids.getString(i))
            }
            val variations = LinkedHashMap<FontRole, Map<String, Float>>()
            json.optJSONObject("variations")?.let { varsJson ->
                val keys = varsJson.keys()
                while (keys.hasNext()) {
                    val roleKey = keys.next()
                    val role = FontRole.fromKey(roleKey) ?: continue
                    val axesJson = varsJson.optJSONObject(roleKey) ?: continue
                    val roleMap = LinkedHashMap<String, Float>()
                    val axisKeys = axesJson.keys()
                    while (axisKeys.hasNext()) {
                        val tag = axisKeys.next()
                        val value = axesJson.optDouble(tag, Double.NaN)
                        if (!value.isNaN() && !value.isInfinite()) roleMap[tag] = value.toFloat()
                    }
                    if (roleMap.isNotEmpty()) variations[role] = roleMap
                }
            }
            if (faces.isEmpty()) null else CustomFont(dir.name, json.getString("name"), sorted(faces), fallbacks, variations)
        } catch (_: FileNotFoundException) {
            null
        } catch (e: Exception) {
            FileLog.e(e)
            null
        }
    }

    private fun write(dir: File, font: CustomFont) {
        val faces = JSONArray()
        for (face in font.faces) {
            faces.put(
                JSONObject()
                    .put("file", face.file)
                    .put("style", face.style)
                    .put("cyrillic", face.cyrillic)
                    .put("weight", face.weight)
                    .put("italic", face.italic)
                    .put("minWeight", face.minWeight)
                    .put("maxWeight", face.maxWeight)
                    .put("italicAxis", face.italicAxis)
                    .put("minSlant", face.minSlant.toDouble())
                    .put("hasOtherAxes", face.hasOtherAxes)
            )
        }
        val rootJson = JSONObject()
            .put("name", font.name)
            .put("faces", faces)
            .put("fallbacks", JSONArray(font.fallbacks))
        if (font.variations.isNotEmpty()) {
            val varsJson = JSONObject()
            for ((role, roleAxes) in font.variations) {
                if (roleAxes.isEmpty()) continue
                val axesJson = JSONObject()
                for ((tag, value) in roleAxes) axesJson.put(tag, value.toDouble())
                varsJson.put(role.key, axesJson)
            }
            if (varsJson.length() > 0) rootJson.put("variations", varsJson)
        }
        val payload = rootJson
            .toString()
            .toByteArray(Charsets.UTF_8)
        val atomicFile = AtomicFile(File(dir, META_FILE))
        var stream: FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(payload)
            stream.flush()
            atomicFile.finishWrite(stream)
        } catch (e: Exception) {
            if (stream != null) atomicFile.failWrite(stream)
            throw e
        }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    class ImportResult(val fonts: List<CustomFont>, val failures: List<Int>)
}
