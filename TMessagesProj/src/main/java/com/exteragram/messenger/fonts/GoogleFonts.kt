/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts

import android.graphics.Typeface
import android.net.Uri
import android.util.LruCache
import com.exteragram.messenger.utils.network.ExteraHttpClient
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.DispatchQueue
import org.telegram.messenger.FileLog
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

enum class GoogleFontCategory(val key: String) {
    SANS("Sans Serif"), SERIF("Serif"), DISPLAY("Display"), HANDWRITING("Handwriting"), MONOSPACE("Monospace")
}

class GoogleFontStyle(val weight: Int, val italic: Boolean)

class GoogleFamily(
    val index: Int,
    val name: String,
    val category: GoogleFontCategory,
    val cyrillic: Boolean,
    val styles: List<GoogleFontStyle>,
) {
    val searchName: String = name.lowercase()

    val regular: GoogleFontStyle
        get() = styles.filter { !it.italic }.ifEmpty { styles }
            .minWith(compareBy({ abs(it.weight - 400) }, { it.weight }))

    fun installStyles(): List<GoogleFontStyle> {
        val regular = regular
        val picked = arrayListOf(regular)
        if (regular.italic) return picked
        val bold = styles.filter { !it.italic && it.weight > regular.weight && it.weight in 500..700 }.minByOrNull { it.weight }
        if (bold != null) picked.add(bold)
        for (upright in picked.toList()) {
            styles.firstOrNull { it.italic && it.weight == upright.weight }?.let(picked::add)
        }
        return picked
    }
}

object GoogleFonts {

    class Download(val weight: Int, val italic: Boolean, val font: FontFile)

    private class FontSource(val family: String, val weight: Int, val italic: Boolean, val url: String)

    private const val CATALOG_URL = "https://fonts.google.com/metadata/fonts"
    private const val CSS_URL = "https://fonts.googleapis.com/css2"
    private const val FILES_HOST = "fonts.gstatic.com"
    private const val CATALOG_TTL = 7L * 24 * 60 * 60 * 1000
    private const val SAMPLE_TEXT = "Aa"
    private const val SAMPLE_BATCH = 12
    private const val SAMPLE_BACKLOG = 36
    private const val SAMPLE_DELAY = 80L
    private const val SAMPLE_MAX_SIZE = 512 * 1024
    private const val SAMPLE_CACHE = 400

    private val faceRule = Regex("@font-face\\s*\\{([^}]*)\\}")
    private val familyRule = Regex("font-family:\\s*'([^']+)'")
    private val styleRule = Regex("font-style:\\s*(\\w+)")
    private val weightRule = Regex("font-weight:\\s*(\\d+)")
    private val sourceRule = Regex("src:\\s*url\\(([^)]+)\\)\\s*format\\('truetype'\\)")

    private val queue = DispatchQueue("googleFonts")
    private val samples = LruCache<String, Typeface>(SAMPLE_CACHE)
    private val failedSamples = HashSet<String>()
    private val loadingSamples = HashSet<String>()
    private val pendingSamples = LinkedHashMap<String, GoogleFamily>()
    private var samplesScheduled = false
    private var catalog: List<GoogleFamily>? = null

    var sampleListener: ((GoogleFamily, Typeface) -> Unit)? = null

    private val dir: File
        get() = File(ApplicationLoader.applicationContext.cacheDir, "google_fonts").apply { mkdirs() }

    fun loadCatalog(callback: (List<GoogleFamily>?) -> Unit) {
        catalog?.let {
            callback(it)
            return
        }
        queue.postRunnable {
            val file = File(dir, "catalog.json")
            val fresh = file.isFile && System.currentTimeMillis() - file.lastModified() < CATALOG_TTL
            var families = if (fresh) readCatalog(file) else null
            if (families == null) {
                families = fetchCatalog(file) ?: if (file.isFile) readCatalog(file) else null
            }
            AndroidUtilities.runOnUIThread {
                if (families != null) catalog = families
                callback(families)
            }
        }
    }

    fun sample(family: GoogleFamily): Typeface? = samples.get(family.name)

    fun retrySamples() {
        failedSamples.clear()
    }

    fun requestSample(family: GoogleFamily) {
        if (samples.get(family.name) != null || family.name in failedSamples || family.name in loadingSamples) return
        pendingSamples.remove(family.name)
        pendingSamples[family.name] = family
        while (pendingSamples.size > SAMPLE_BACKLOG) {
            pendingSamples.remove(pendingSamples.keys.first())
        }
        scheduleSamples()
    }

    fun download(family: GoogleFamily, callback: (List<Download>?) -> Unit): Runnable {
        val cancelled = AtomicBoolean()
        queue.postRunnable {
            val result = try {
                val styles = family.installStyles()
                val sources = fetchSources(listOf(family to styles), null)
                styles.mapNotNull { style ->
                    if (cancelled.get()) return@postRunnable
                    val source = sources.firstOrNull { it.weight == style.weight && it.italic == style.italic } ?: return@mapNotNull null
                    Download(style.weight, style.italic, FontFile.parse(fetchBytes(source.url, FontFile.MAX_SIZE)))
                }.takeIf { it.isNotEmpty() }
            } catch (e: Exception) {
                FileLog.e(e)
                null
            }
            AndroidUtilities.runOnUIThread {
                if (!cancelled.get()) callback(result)
            }
        }
        return Runnable { cancelled.set(true) }
    }

    private fun scheduleSamples() {
        if (samplesScheduled || pendingSamples.isEmpty()) return
        samplesScheduled = true
        AndroidUtilities.runOnUIThread({
            val batch = pendingSamples.values.toList().takeLast(SAMPLE_BATCH)
            for (family in batch) {
                pendingSamples.remove(family.name)
                loadingSamples.add(family.name)
            }
            queue.postRunnable {
                loadSamples(batch)
                AndroidUtilities.runOnUIThread {
                    samplesScheduled = false
                    scheduleSamples()
                }
            }
        }, SAMPLE_DELAY)
    }

    private fun loadSamples(batch: List<GoogleFamily>) {
        val missing = ArrayList<GoogleFamily>()
        for (family in batch) {
            val file = sampleFile(family)
            val typeface = if (file.isFile) loadTypeface(file) else null
            if (typeface != null) deliverSample(family, typeface) else missing.add(family)
        }
        if (missing.isEmpty()) return
        val sources = try {
            fetchSources(missing.map { it to listOf(it.regular) }, SAMPLE_TEXT)
        } catch (e: Exception) {
            FileLog.e(e)
            emptyList()
        }
        for (family in missing) {
            val source = sources.firstOrNull { it.family == family.name }
            if (source == null) {
                failSample(family)
                continue
            }
            try {
                ExteraHttpClient.client.newCall(Request.Builder().url(source.url).build()).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = failSample(family)

                    override fun onResponse(call: Call, response: Response) {
                        val typeface = try {
                            val bytes = response.use { readBody(it, SAMPLE_MAX_SIZE) }
                            val file = sampleFile(family)
                            file.writeBytes(FontFile.parse(bytes).normalized())
                            loadTypeface(file)
                        } catch (e: Exception) {
                            null
                        }
                        if (typeface != null) deliverSample(family, typeface) else failSample(family)
                    }
                })
            } catch (e: Exception) {
                failSample(family)
            }
        }
    }

    private fun deliverSample(family: GoogleFamily, typeface: Typeface) {
        AndroidUtilities.runOnUIThread {
            loadingSamples.remove(family.name)
            samples.put(family.name, typeface)
            sampleListener?.invoke(family, typeface)
        }
    }

    private fun failSample(family: GoogleFamily) {
        AndroidUtilities.runOnUIThread {
            loadingSamples.remove(family.name)
            failedSamples.add(family.name)
        }
    }

    private fun sampleFile(family: GoogleFamily): File {
        val samples = File(dir, "samples").apply { mkdirs() }
        return File(samples, family.name.replace(Regex("[^A-Za-z0-9]"), "_") + ".ttf")
    }

    private fun loadTypeface(file: File): Typeface? = try {
        CustomFonts.loadFile(file)
    } catch (e: Exception) {
        null
    }

    private fun fetchSources(requests: List<Pair<GoogleFamily, List<GoogleFontStyle>>>, text: String?): List<FontSource> {
        val url = StringBuilder(CSS_URL)
        for ((index, request) in requests.withIndex()) {
            val (family, styles) = request
            url.append(if (index == 0) '?' else '&').append("family=").append(Uri.encode(family.name).replace("%20", "+"))
            val sorted = styles.sortedWith(compareBy({ it.italic }, { it.weight }))
            if (sorted.any { it.italic }) {
                url.append(":ital,wght@").append(sorted.joinToString(";") { "${if (it.italic) 1 else 0},${it.weight}" })
            } else {
                url.append(":wght@").append(sorted.joinToString(";") { it.weight.toString() })
            }
        }
        if (text != null) url.append("&text=").append(Uri.encode(text))
        val css = String(fetchBytes(url.toString(), SAMPLE_MAX_SIZE))
        return faceRule.findAll(css).mapNotNull { match ->
            val block = match.groupValues[1]
            val source = sourceRule.find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            val parsed = Uri.parse(source)
            if (parsed.scheme != "https" || parsed.host != FILES_HOST) return@mapNotNull null
            FontSource(
                family = familyRule.find(block)?.groupValues?.get(1) ?: return@mapNotNull null,
                weight = weightRule.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 400,
                italic = styleRule.find(block)?.groupValues?.get(1) == "italic",
                url = source,
            )
        }.toList()
    }

    private fun fetchBytes(url: String, limit: Int): ByteArray =
        ExteraHttpClient.client.newCall(Request.Builder().url(url).build()).execute().use { readBody(it, limit) }

    private fun readBody(response: Response, limit: Int): ByteArray {
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val body = response.body
        if (body.contentLength() > limit) throw IOException("too large")
        val source = body.source()
        if (source.request(limit.toLong() + 1)) throw IOException("too large")
        return source.readByteArray()
    }

    private fun fetchCatalog(cache: File): List<GoogleFamily>? = try {
        val raw = String(fetchBytes(CATALOG_URL, 16 * 1024 * 1024))
        val list = JSONObject(raw.substring(raw.indexOf('{'))).getJSONArray("familyMetadataList")
        val compact = JSONArray()
        val order = (0 until list.length()).map { list.getJSONObject(it) }.sortedBy { it.optInt("popularity", Int.MAX_VALUE) }
        for (item in order) {
            val subsets = item.optJSONArray("subsets") ?: continue
            val names = (0 until subsets.length()).map { subsets.getString(it) }
            if ("latin" !in names) continue
            val category = GoogleFontCategory.entries.firstOrNull { it.key == item.optString("category") } ?: continue
            val styles = item.optJSONObject("fonts")?.keys()?.asSequence()?.toList().orEmpty()
            if (styles.isEmpty()) continue
            compact.put(
                JSONObject()
                    .put("n", item.getString("family"))
                    .put("c", category.ordinal)
                    .put("y", "cyrillic" in names)
                    .put("s", styles.joinToString(","))
            )
        }
        cache.writeText(compact.toString())
        parseCatalog(compact)
    } catch (e: Exception) {
        FileLog.e(e)
        null
    }

    private fun readCatalog(file: File): List<GoogleFamily>? = try {
        parseCatalog(JSONArray(file.readText()))
    } catch (e: Exception) {
        FileLog.e(e)
        null
    }

    private fun parseCatalog(array: JSONArray): List<GoogleFamily>? {
        val families = ArrayList<GoogleFamily>(array.length())
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val styles = item.getString("s").split(',').mapNotNull { key ->
                val weight = key.removeSuffix("i").toIntOrNull() ?: return@mapNotNull null
                GoogleFontStyle(weight, key.endsWith("i"))
            }
            if (styles.isEmpty()) continue
            families.add(
                GoogleFamily(
                    index = families.size,
                    name = item.getString("n"),
                    category = GoogleFontCategory.entries[item.getInt("c")],
                    cyrillic = item.getBoolean("y"),
                    styles = styles,
                )
            )
        }
        return families.takeIf { it.isNotEmpty() }
    }
}
