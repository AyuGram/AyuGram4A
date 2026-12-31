/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.collection.LruCache
import com.exteragram.messenger.api.dto.GamePresenceDTO
import com.exteragram.messenger.api.dto.GamePresenceInfoDTO
import com.exteragram.messenger.api.dto.NowPlayingDTO
import com.exteragram.messenger.api.dto.ProfileDetailsDTO
import com.exteragram.messenger.api.dto.ProfileExtrasDTO
import com.exteragram.messenger.api.dto.ProfileLinkDTO
import com.exteragram.messenger.api.dto.SteamCheckDTO
import com.exteragram.messenger.api.model.GamePresenceServiceType
import com.exteragram.messenger.api.network.ApiClient
import com.exteragram.messenger.nowplaying.NowPlayingController
import com.exteragram.messenger.nowplaying.ui.components.NowPlayingCardData
import com.exteragram.messenger.utils.chats.ChatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.tgnet.TLRPC
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.function.Consumer
import kotlin.coroutines.resume

object ProfileExtrasController {

    private const val CACHE_TTL_MS = 60_000L
    private const val CACHE_SIZE = 100
    private const val ICON_CACHE_SIZE = 64

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val cache = LruCache<Long, CachedExtras>(CACHE_SIZE)
    private val linksCache = LruCache<Long, List<ProfileLinkDTO>>(CACHE_SIZE)
    private val cardCache = LruCache<Long, CachedCard>(CACHE_SIZE)
    private val detailsCache = LruCache<Long, ProfileDetailsDTO>(16)
    private val supporterDates = LruCache<Long, String>(CACHE_SIZE)
    private val linkIcons = LruCache<String, Bitmap>(ICON_CACHE_SIZE)
    private val loading = mutableMapOf<Long, Deferred<ProfileExtrasDTO?>>()
    private val generations = mutableMapOf<Long, Long>()
    private val ruSupporterDateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))

    private data class CachedExtras(
        val extras: ProfileExtrasDTO,
        val cachedAtMs: Long
    )

    private data class CachedCard(
        val data: NowPlayingCardData,
        val cachedAtMs: Long
    )

    fun interface ExtrasCallback {
        fun onLoaded(nowPlaying: NowPlayingDTO?, extras: ProfileExtrasDTO?, responseTimeMs: Long)
    }

    @JvmStatic
    fun getCached(userId: Long): ProfileExtrasDTO? {
        val entry = cache.get(userId) ?: return null
        val age = System.currentTimeMillis() - entry.cachedAtMs
        if (age < 0L || age > CACHE_TTL_MS) {
            return null
        }
        return entry.extras
    }

    @JvmStatic
    fun getCachedLinks(userId: Long): List<ProfileLinkDTO>? = getCached(userId)?.links ?: linksCache.get(userId)

    @JvmStatic
    fun getCachedGamePresence(userId: Long): GamePresenceDTO? = getCached(userId)?.gamePresence

    @JvmStatic
    fun getCachedCard(userId: Long): NowPlayingCardData? {
        val entry = cardCache.get(userId) ?: return null
        val age = System.currentTimeMillis() - entry.cachedAtMs
        if (age < 0L || age > CACHE_TTL_MS) {
            return null
        }
        return entry.data
    }

    @JvmStatic
    fun cacheCard(userId: Long, data: NowPlayingCardData?) {
        if (data == null) {
            cardCache.remove(userId)
        } else {
            cardCache.put(userId, CachedCard(data, System.currentTimeMillis()))
        }
    }

    @JvmStatic
    fun getCachedDetails(userId: Long): ProfileDetailsDTO? = detailsCache.get(userId)

    @JvmStatic
    fun cacheDetails(userId: Long, details: ProfileDetailsDTO) {
        detailsCache.put(userId, details)
    }

    @JvmStatic
    @JvmOverloads
    fun invalidate(userId: Long, clearDetails: Boolean = false) {
        cache.remove(userId)
        linksCache.remove(userId)
        cardCache.remove(userId)
        if (clearDetails) {
            detailsCache.remove(userId)
        }
        supporterDates.remove(userId)
        generations[userId] = (generations[userId] ?: 0L) + 1L
        loading.remove(userId)
    }

    @JvmStatic
    fun getCachedLinkIcon(url: String): Bitmap? {
        val host = hostKey(url) ?: return null
        return linkIcons.get(host)
    }

    @JvmStatic
    fun decodeLinkIcon(link: ProfileLinkDTO, callback: Consumer<Bitmap?>): Job? {
        val host = hostKey(link.url) ?: return null
        linkIcons.get(host)?.let {
            callback.accept(it)
            return null
        }
        val encoded = link.icon?.takeIf { it.isNotBlank() } ?: return null
        return scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeIconInternal(host, encoded) }
            callback.accept(bitmap)
        }
    }

    private fun hostKey(url: String): String? {
        val host = Uri.parse(url).host?.lowercase(Locale.ROOT) ?: return null
        return host.takeIf { it.isNotBlank() }
    }

    private fun decodeIconInternal(host: String, encoded: String): Bitmap? {
        linkIcons.get(host)?.let { return it }
        return try {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            linkIcons.put(host, bitmap)
            bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun warmLinkIcons(links: List<ProfileLinkDTO>?) {
        if (links.isNullOrEmpty()) return
        for (link in links) {
            val encoded = link.icon?.takeIf { it.isNotBlank() } ?: continue
            val host = hostKey(link.url) ?: continue
            if (linkIcons.get(host) == null) {
                decodeIconInternal(host, encoded)
            }
        }
    }

    @JvmStatic
    fun formatSupporterSince(isoTimestamp: String?): String? {
        if (isoTimestamp.isNullOrBlank()) return null
        return try {
            val instant = Instant.parse(isoTimestamp)
            if (instant.epochSecond <= 0L) return null
            val lang = LocaleController.getInstance().currentLocale?.language
            if (lang == "ru") {
                ruSupporterDateFormat
                    .format(instant.atZone(ZoneId.systemDefault()).withDayOfMonth(1))
                    .removePrefix("1 ")
            } else {
                LocaleController.formatYearMont(instant.epochSecond, true)
            }
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun loadProfileExtras(
        userId: Long,
        savedMusic: TLRPC.Document?,
        checkApi: Boolean,
        bypassCache: Boolean = false,
        callback: ExtrasCallback
    ): Job {
        return scope.launch {
            val startTime = System.currentTimeMillis()
            val cachedExtras = if (checkApi && !bypassCache) getCached(userId) else null
            val savedTrackDeferred = if (savedMusic != null && cachedExtras?.nowPlaying?.isPlaying != true) {
                async(Dispatchers.IO) {
                    NowPlayingController.processSavedMusic(savedMusic)
                }
            } else {
                null
            }

            val extras = cachedExtras ?: if (checkApi) loadExtras(userId, bypassCache) else null
            val liveTrack = extras?.nowPlaying
            val finalTrack = if (liveTrack != null && liveTrack.isPlaying) {
                savedTrackDeferred?.cancel()
                liveTrack
            } else {
                savedTrackDeferred?.await()
            }

            withContext(Dispatchers.Main) {
                callback.onLoaded(finalTrack, extras, System.currentTimeMillis() - startTime)
            }
        }
    }

    private suspend fun loadExtras(userId: Long, bypassCache: Boolean = false): ProfileExtrasDTO? {
        if (!ApiClient.requestsEnabled) return null
        if (!bypassCache) {
            getCached(userId)?.let { return it }
        }
        if (bypassCache) {
            loading.remove(userId)
        }
        val pending = loading.getOrPut(userId) {
            val startGen = generations[userId] ?: 0L
            scope.async(start = CoroutineStart.LAZY) {
                try {
                    val body = withContext(Dispatchers.IO) {
                        val response = ApiClient.apiService.getProfileExtras(userId)
                        if (response.code() == 404) {
                            return@withContext ProfileExtrasDTO(id = userId)
                        }
                        val extras = response.body()?.takeIf { response.isSuccessful && it.id == userId }
                            ?: return@withContext null
                        warmLinkIcons(extras.links)
                        extras
                    } ?: return@async null
                    if ((generations[userId] ?: 0L) == startGen) {
                        cache.put(userId, CachedExtras(body, System.currentTimeMillis()))
                        val links = body.links
                        if (links.isNullOrEmpty()) linksCache.remove(userId) else linksCache.put(userId, links)
                        val since = body.supporterSince
                        if (since.isNullOrBlank()) supporterDates.remove(userId) else supporterDates.put(userId, since)
                    }
                    body
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    FileLog.e(t)
                    null
                } finally {
                    if (loading[userId] === coroutineContext[Job]) loading.remove(userId)
                }
            }
        }
        return pending.await()
    }

    @JvmStatic
    fun getSupporterSince(userId: Long): String? = supporterDates.get(userId)

    @JvmStatic
    fun fetchSupporterSince(userId: Long, callback: Consumer<String?>): Job = scope.launch {
        callback.accept(getSupporterSince(userId) ?: loadExtras(userId)?.supporterSince)
    }

    @JvmStatic
    fun loadOwnProfileDetails(account: Int, callback: Consumer<ProfileDetailsDTO?>): Job? {
        if (!ApiClient.requestsEnabled) {
            callback.accept(null)
            return null
        }
        val userId = ChatUtils.getInstance(account).userConfig.getClientUserId()
        return scope.launch {
            val details = withContext(Dispatchers.IO) {
                try {
                    val response = ApiClient.apiService.getProfileDetails(userId)
                    val body = if (response.isSuccessful) response.body() else null
                    if (body != null) {
                        warmLinkIcons(body.links)
                    }
                    body
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    FileLog.e(t)
                    null
                }
            }
            if (details != null) {
                detailsCache.put(userId, details)
            }
            callback.accept(details)
        }
    }

    @JvmStatic
    fun normalizeSteamIdentifier(raw: String?): String? {
        if (raw == null) return null
        var value = raw.trim()
        if (value.isEmpty()) return null
        val lower = value.lowercase(Locale.ROOT)
        val profilesPrefix = "steamcommunity.com/profiles/"
        val idPrefix = "steamcommunity.com/id/"
        val profilesIdx = lower.indexOf(profilesPrefix)
        val idIdx = lower.indexOf(idPrefix)
        if (profilesIdx >= 0) {
            value = value.substring(profilesIdx + profilesPrefix.length)
        } else if (idIdx >= 0) {
            value = value.substring(idIdx + idPrefix.length)
        }
        val sep = value.indexOfAny(charArrayOf('/', '?', '#'))
        if (sep >= 0) {
            value = value.substring(0, sep)
        }
        value = value.trim()
        return value.takeIf { it.isNotEmpty() && it.length <= 128 }
    }

    @JvmStatic
    fun checkSteamProfile(identifier: String, callback: Consumer<SteamCheckDTO?>): Job? {
        if (!ApiClient.requestsEnabled) {
            callback.accept(null)
            return null
        }
        return scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val response = ApiClient.apiService.checkSteamProfile(identifier.trim())
                    if (response.isSuccessful) response.body() else null
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    FileLog.e(t)
                    null
                }
            }
            callback.accept(result)
        }
    }

    @JvmStatic
    fun updateGamePresence(account: Int, info: GamePresenceInfoDTO?, callback: Consumer<Boolean>) {
        val chat = ChatUtils.getInstance(account)
        val userId = chat.userConfig.getClientUserId()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val serviceType = info?.serviceType
                val query = if (serviceType == null || serviceType == GamePresenceServiceType.NONE || info.identifier.isNullOrBlank()) {
                    "clear_game_presence"
                } else {
                    "set_game_presence ${serviceType.name} ${info.identifier.trim()}"
                }
                sendBotOk(query, chat)
            }
            if (ok) {
                invalidate(userId, clearDetails = true)
            }
            callback.accept(ok)
        }
    }

    @JvmStatic
    fun updateProfileLinks(account: Int, links: List<ProfileLinkDTO>, callback: Consumer<Boolean>) {
        val chat = ChatUtils.getInstance(account)
        val userId = chat.userConfig.getClientUserId()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (links.isEmpty()) {
                    sendBotOk("clear_profile_links", chat)
                } else {
                    val payload = JSONArray()
                    for (link in links) {
                        payload.put(JSONObject().put("url", link.url).put("title", link.title))
                    }
                    val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
                    val parts = Base64.encodeToString(payload.toString().toByteArray(), flags).chunked(220)
                    val id = UUID.randomUUID().toString().replace("-", "").take(16)
                    parts.indices.all { i ->
                        chat.userConfig.getClientUserId() == userId &&
                                sendBotOk("links2 $id $i/${parts.size} ${parts[i]}", chat)
                    }
                }
            }
            if (ok) invalidate(userId, clearDetails = true)
            callback.accept(ok)
        }
    }

    private suspend fun sendBotOk(query: String, chat: ChatUtils): Boolean {
        return try {
            val response = suspendCancellableCoroutine { continuation ->
                chat.sendBotRequest(query, false) { result ->
                    continuation.resume(result)
                }
            }
            response == "ok"
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            FileLog.e(t)
            false
        }
    }
}
