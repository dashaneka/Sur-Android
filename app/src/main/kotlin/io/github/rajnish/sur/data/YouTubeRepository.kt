package io.github.rajnish.sur.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.github.rajnish.sur.model.ResolvedAudio
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurPlaylistImport
import io.github.rajnish.sur.model.SurSearchResult
import io.github.rajnish.sur.playback.StreamThroughputTracker
import io.github.rajnish.sur.playback.SurReplayGainReader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher as OkDispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class YouTubeRepository {
    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"

        private const val CHUNK_SIZE_BYTES = 512 * 1024 // 512 KB avoids googlevideo single-stream throttling
        private const val PARALLEL_CHUNKS = 4
        private const val STREAM_CACHE_TTL_MS = 30 * 60_000L
        private const val SEARCH_CACHE_TTL_MS = 10 * 60_000L
        private const val INNERTUBE_PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        private const val YT_MUSIC_NEXT_URL = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
        private const val YT_NEXT_URL = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
        private const val INNERTUBE_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private val TITLE_NOISE_WORDS = setOf(
            "full", "video", "song", "official", "lyrical", "lyrics", "lyric", "hd", "4k", "8k",
            "audio", "with", "remix", "slowed", "reverb", "status", "cover", "karaoke", "from",
            "feat", "ft", "mv", "music", "version", "lofi", "lo", "fi", "whatsapp", "reels", "short",
            "shorts", "releasing", "new", "latest", "best", "hit", "hits", "jukebox",
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val CONTENT_RANGE_TOTAL = Regex("""bytes\s+\d+-\d+/(\d+)""")
        private val VIDEO_ID_REGEX = Regex("""(?:[?&]v=|youtu\.be/|youtube\.com/(?:shorts|embed|live)/)([A-Za-z0-9_-]{11})""")
        private val fastJson = Json { ignoreUnknownKeys = true }

        private val SURROUND_ITAGS = setOf(256, 258, 327, 328, 338, 380)

        @Serializable
        private data class AudioCandidate(
            val url: String,
            val isOpus: Boolean,
            val isM4a: Boolean,
            val bitrateKbps: Int,
            val ext: String,
            val mime: String,
            val badge: String,
            val priorityTier: Int = 0,
        )

        /**
         * Classifies a YouTube audio track into strict preference tiers (0 = best, 4 = fallback).
         * Guarantees clean Original Stereo audio ALWAYS beats AI auto-dubs, foreign language dubs,
         * audio descriptions, loudness-crushed DRC tracks, and 5.1/Ambisonic spatial tracks.
         */
        internal fun classifyAudioTrackTier(
            url: String,
            xtags: String?,
            trackId: String?,
            displayName: String?,
            trackTypeName: String?,
            isDefault: Boolean?,
            isDrcFlag: Boolean,
            audioChannels: Int,
            itag: Int,
            hasMultiLanguageTracks: Boolean,
        ): Int {
            val lowerUrl = url.lowercase()
            val lowerXtags = xtags.orEmpty().lowercase()
            val lowerId = trackId.orEmpty().lowercase()
            val lowerName = displayName.orEmpty().lowercase()
            val upperType = trackTypeName.orEmpty().uppercase()

            val isSurround = audioChannels > 2 || itag in SURROUND_ITAGS
            val isDrc = isDrcFlag || lowerUrl.contains("drc=1") || lowerXtags.contains("drc=1")
            val isDubbedOrDesc = upperType == "DUBBED" ||
                upperType == "DESCRIPTIVE" ||
                upperType == "SECONDARY" ||
                lowerXtags.contains("acont=dubbed") ||
                lowerXtags.contains("acont=descriptive") ||
                lowerUrl.contains("acont%3ddubbed") ||
                lowerUrl.contains("acont=dubbed") ||
                lowerUrl.contains("acont%3ddescriptive") ||
                lowerName.contains("dubbed") ||
                lowerName.contains("descriptive") ||
                lowerId.endsWith(".3") ||
                lowerId.endsWith(".10")

            val isExplicitOriginal = upperType == "ORIGINAL" ||
                lowerXtags.contains("acont=original") ||
                lowerUrl.contains("acont%3doriginal") ||
                lowerUrl.contains("acont=original") ||
                lowerName.contains("original") ||
                lowerId.endsWith(".4")

            return when {
                !isDubbedOrDesc && !isDrc && !isSurround && (isExplicitOriginal || !hasMultiLanguageTracks) -> 0
                !isDubbedOrDesc && !isDrc && !isSurround && isDefault == true -> 1
                !isDubbedOrDesc && !isSurround && isExplicitOriginal -> 2
                !isDubbedOrDesc && !isSurround -> 3
                else -> 4
            }
        }

        fun canonicalizeVideoUrl(url: String): String {
            val trimmed = url.trim()
            val vid = extractVideoId(trimmed) ?: return trimmed
            return "https://www.youtube.com/watch?v=$vid"
        }

        internal fun coreSongTokens(title: String): Set<String> {
            return title.lowercase()
                .replace(Regex("""[\(\[\{].*?[\)\]\}]"""), " ")
                .replace(Regex("""[^a-z0-9\u0900-\u097f]+"""), " ")
                .trim()
                .split(' ')
                .filter { it.length >= 2 && it !in TITLE_NOISE_WORDS }
                .toSet()
        }

        /**
         * Detects whether two YouTube titles are different uploads/versions of the same song
         * (e.g., "Tere Mast Mast Do Nain" vs "Dabangg: Tere Mast Mast Do Nain 8K Song | Salman Khan")
         * so Smart Radio always queues genuinely different similar songs.
         */
        internal fun isSameSongTitle(titleA: String, titleB: String): Boolean {
            if (titleA.isBlank() || titleB.isBlank()) return false
            val normA = titleA.lowercase().replace(Regex("""[^a-z0-9\u0900-\u097f]+"""), " ").trim()
            val normB = titleB.lowercase().replace(Regex("""[^a-z0-9\u0900-\u097f]+"""), " ").trim()
            if (normA == normB) return true
            val tokA = coreSongTokens(titleA)
            val tokB = coreSongTokens(titleB)
            if (tokA.isEmpty() || tokB.isEmpty()) return false
            val smaller = minOf(tokA.size, tokB.size)
            val intersection = tokA.count { it in tokB }
            return (smaller >= 2 && intersection == smaller) ||
                (smaller >= 3 && intersection.toFloat() / smaller.toFloat() >= 0.72f)
        }

        internal fun parseLengthTextSeconds(raw: String?): Long {
            val s = raw?.trim().orEmpty()
            if (s.isBlank()) return 0L
            val parts = s.split(':').mapNotNull { it.trim().toLongOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60L + parts[1]
                3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
                else -> 0L
            }
        }

        internal fun parseNextRadioJson(
            rawJson: String,
            seedVideoId: String,
            seedTitle: String = "",
            maxItems: Int = 20,
        ): List<SurSearchResult> {
            val root = runCatching { fastJson.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
            val out = ArrayList<SurSearchResult>(maxItems)
            val seenIds = HashSet<String>().apply { if (seedVideoId.isNotBlank()) add(seedVideoId) }
            val seenTitles = ArrayList<String>().apply { if (seedTitle.isNotBlank()) add(seedTitle) }

            fun joinRuns(obj: JsonObject?): String {
                val runs = obj?.get("runs") as? JsonArray ?: return ""
                return buildString {
                    for (r in runs) {
                        val t = (r as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
                        if (!t.isNullOrEmpty()) append(t)
                    }
                }.trim()
            }

            fun firstRun(obj: JsonObject?): String {
                val runs = obj?.get("runs") as? JsonArray ?: return ""
                for (r in runs) {
                    val t = (r as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull?.trim()
                    if (!t.isNullOrBlank() && t != "•" && t != "·") return t
                }
                return ""
            }

            fun walk(elem: JsonElement) {
                if (out.size >= maxItems) return
                when (elem) {
                    is JsonObject -> {
                        val panel = elem["playlistPanelVideoRenderer"] as? JsonObject
                        if (panel != null) {
                            val vid = panel["videoId"]?.jsonPrimitive?.contentOrNull
                            val title = joinRuns(panel["title"] as? JsonObject)
                                .ifBlank { panel["title"]?.jsonObject?.get("simpleText")?.jsonPrimitive?.contentOrNull.orEmpty() }
                            if (!vid.isNullOrBlank() && title.isNotBlank() && vid !in seenIds) {
                                val durSecs = parseLengthTextSeconds(
                                    joinRuns(panel["lengthText"] as? JsonObject)
                                        .ifBlank { panel["lengthText"]?.jsonObject?.get("simpleText")?.jsonPrimitive?.contentOrNull },
                                )
                                val validDur = durSecs == 0L || durSecs in 45L..900L
                                val isDupSong = seenTitles.any { isSameSongTitle(it, title) }
                                if (validDur && !isDupSong) {
                                    val artist = firstRun(panel["shortBylineText"] as? JsonObject)
                                        .ifBlank { firstRun(panel["longBylineText"] as? JsonObject) }
                                        .ifBlank { "YouTube Music" }
                                    val thumbs = panel["thumbnail"]?.jsonObject?.get("thumbnails") as? JsonArray
                                    val thumbUrl = thumbs
                                        ?.mapNotNull { it as? JsonObject }
                                        ?.maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
                                        ?.get("url")?.jsonPrimitive?.contentOrNull
                                    seenIds.add(vid)
                                    seenTitles.add(title)
                                    out.add(
                                        SurSearchResult(
                                            title = title,
                                            artist = artist,
                                            durationSecs = durSecs,
                                            pageUrl = "https://www.youtube.com/watch?v=$vid",
                                            thumbnailUrl = thumbUrl,
                                        ),
                                    )
                                }
                            }
                            return
                        }
                        for (v in elem.values) walk(v)
                    }
                    is JsonArray -> {
                        for (item in elem) walk(item)
                    }
                    else -> Unit
                }
            }

            walk(root)
            return out
        }

        @Serializable
        private data class CachedExtraction(
            val streams: List<AudioCandidate>,
            val title: String,
            val artist: String,
            val durationMs: Long,
            val thumbnailUrl: String?,
            @kotlinx.serialization.Transient val related: List<SurSearchResult> = emptyList(),
            val fetchedAtMs: Long,
            val loudnessDb: Float? = null,
        )

        private const val PERSISTENT_STREAM_TTL_MS = 25 * 60_000L

        @Volatile
        private var persistentCacheFile: File? = null

        fun attachCacheDir(cacheDir: File) {
            if (persistentCacheFile != null) return
            // Remove legacy cache that may hold pre-v1.4.2 dubbed/5.1 stream URLs
            runCatching { File(cacheDir, "sur_stream_urls.json").delete() }
            val file = File(cacheDir, "sur_stream_urls_v2.json")
            persistentCacheFile = file
            if (!file.exists()) return
            try {
                val now = System.currentTimeMillis()
                val loaded = fastJson.decodeFromString<Map<String, CachedExtraction>>(file.readText())
                for ((k, v) in loaded) {
                    if (now - v.fetchedAtMs < PERSISTENT_STREAM_TTL_MS && v.streams.isNotEmpty()) {
                        streamCache.putIfAbsent(k, v)
                    }
                }
            } catch (_: Exception) {
                // Ignore corrupt/stale cache file
            }
        }

        private fun persistStreamCacheSnapshot() {
            val file = persistentCacheFile ?: return
            try {
                val now = System.currentTimeMillis()
                val fresh = streamCache.entries
                    .filter { now - it.value.fetchedAtMs < PERSISTENT_STREAM_TTL_MS }
                    .sortedByDescending { it.value.fetchedAtMs }
                    .take(32)
                    .associate { it.key to it.value }
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(fastJson.encodeToString(fresh))
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                    tmp.delete()
                }
            } catch (_: Exception) {
                // Best-effort disk cache
            }
        }

        private data class CachedSearch(
            val results: List<SurSearchResult>,
            val extractor: SearchExtractor?,
            val nextPage: Page?,
            val seenUrls: Set<String>,
            val fetchedAtMs: Long,
        )

        private class ExpiredStreamException(code: Int) : IOException("Stream expired (HTTP $code)")

        private val streamCache = ConcurrentHashMap<String, CachedExtraction>()
        private val inFlightExtractions = ConcurrentHashMap<String, CompletableDeferred<CachedExtraction>>()
        private val searchCache = ConcurrentHashMap<String, CachedSearch>()
        private val inFlightSearches = ConcurrentHashMap<String, CompletableDeferred<CachedSearch>>()

        @Volatile
        private var initialized = false

        // Dedicated high-priority HTTP/2 pool for Search, InnerTube /player, and audio chunks (never shared with thumbnails!)
        val sharedHttpClient: OkHttpClient by lazy {
            val dispatcher = OkDispatcher().apply {
                maxRequests = 48
                maxRequestsPerHost = 20
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .retryOnConnectionFailure(true)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        fun evictCachedStream(pageUrl: String) {
            streamCache.remove(pageUrl)
        }

        /** Synchronous 0.01ms cache lookup so SurPlaybackService starts cached tracks with zero coroutine delay! */
        fun peekCachedResolved(
            pageUrl: String,
            preferM4a: Boolean = false,
            lowBandwidth: Boolean = false,
        ): ResolvedAudio? {
            val now = System.currentTimeMillis()
            val cached = streamCache[pageUrl]?.takeIf { now - it.fetchedAtMs < STREAM_CACHE_TTL_MS } ?: return null
            val best = pickBestCandidate(cached.streams, preferM4a, lowBandwidth) ?: return null
            return ResolvedAudio(
                streamUrl = best.url,
                title = cached.title,
                artist = cached.artist,
                durationMs = cached.durationMs,
                thumbnailUrl = cached.thumbnailUrl,
                codecBadge = best.badge,
                mimeType = best.mime,
                fileExt = best.ext,
                related = cached.related,
                loudnessDb = cached.loudnessDb,
                bitrateKbps = best.bitrateKbps,
            )
        }

        private fun extractVideoId(url: String): String? = VIDEO_ID_REGEX.find(url)?.groupValues?.getOrNull(1)

        private fun pickBestCandidate(
            streams: List<AudioCandidate>,
            preferM4a: Boolean,
            lowBandwidth: Boolean,
        ): AudioCandidate? {
            if (streams.isEmpty()) return null
            // Always restrict to the highest-priority (lowest tier) clean original stereo tracks first!
            val bestTier = streams.minOf { it.priorityTier }
            val pool = streams.filter { it.priorityTier == bestTier }
            if (preferM4a) {
                return pool.filter { it.isM4a }.maxByOrNull { it.bitrateKbps }
                    ?: streams.filter { it.isM4a && it.priorityTier <= 3 }.maxByOrNull { it.bitrateKbps }
                    ?: pool.maxByOrNull { it.bitrateKbps }
            }
            if (lowBandwidth) {
                return pool.filter { it.isOpus && it.bitrateKbps in 32..80 }.minByOrNull { it.bitrateKbps }
                    ?: pool.filter { it.isOpus }.minByOrNull { it.bitrateKbps }
                    ?: pool.minByOrNull { it.bitrateKbps }
            }
            return pool.filter { it.isOpus }.maxByOrNull { it.bitrateKbps }
                ?: pool.maxByOrNull { it.bitrateKbps }
        }

        fun isSlowConnection(context: Context): Boolean {
            if (StreamThroughputTracker.isSlowObserved()) return true
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
                val downKbps = caps.linkDownstreamBandwidthKbps
                val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                (downKbps in 1..450) || (isMetered && downKbps in 1..900)
            } catch (_: Exception) {
                false
            }
        }

        /** Pre-warms NewPipe + DNS/TLS/HTTP2 sockets to YouTube & Autocomplete so first keystroke & stream are instant. */
        fun prewarmNetwork() {
            ensureInit()
            listOf(
                "https://www.youtube.com/generate_204",
                "https://suggestqueries.google.com/generate_204",
            ).forEach { target ->
                try {
                    val req = OkRequest.Builder()
                        .url(target)
                        .head()
                        .header("User-Agent", USER_AGENT)
                        .build()
                    sharedHttpClient.newCall(req).execute().close()
                } catch (_: Exception) {
                    // Best-effort warmup
                }
            }
        }

        private fun ensureInit() {
            if (initialized) return
            synchronized(this) {
                if (!initialized) {
                    NewPipe.init(OkHttpDownloader(sharedHttpClient))
                    initialized = true
                }
            }
        }
    }

    private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val bodyBytes = request.dataToSend()
            val okBody = when {
                bodyBytes != null -> bodyBytes.toRequestBody(null)
                method.equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody(null)
                else -> null
            }

            val builder = OkRequest.Builder()
                .method(method, okBody)
                .url(request.url())
                .header("User-Agent", USER_AGENT)

            request.headers().forEach { (key, values) ->
                builder.removeHeader(key)
                values.forEach { v -> builder.addHeader(key, v) }
            }

            client.newCall(builder.build()).execute().use { resp ->
                if (resp.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                }
                val bodyStr = resp.body?.string()
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    bodyStr,
                    resp.request.url.toString(),
                )
            }
        }
    }

    private var activeSearchExtractor: SearchExtractor? = null
    private var activeSearchNextPage: Page? = null
    private val activeSearchSeenUrls = HashSet<String>()

    /** Fast YouTube-style live search autocomplete recommendations while typing. */
    suspend fun fetchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2 || SurFormatters.looksLikeUrl(q)) return@withContext emptyList()
        ensureInit()
        try {
            val extractor = ServiceList.YouTube.suggestionExtractor
            val list = extractor.suggestionList(q)
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(q, ignoreCase = true) }
                .distinct()
                .take(8)
            if (list.isNotEmpty()) return@withContext list
        } catch (_: Exception) {
            // Fall through to lightweight suggestqueries endpoint
        }
        try {
            val encoded = java.net.URLEncoder.encode(q, "UTF-8")
            val req = OkRequest.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q=$encoded")
                .header("User-Agent", USER_AGENT)
                .build()
            sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                // Firefox format: ["query",["sug1","sug2",...]]
                val arrStart = body.indexOf('[', body.indexOf(',') + 1)
                val arrEnd = body.indexOf(']', arrStart + 1)
                if (arrStart < 0 || arrEnd <= arrStart) return@withContext emptyList()
                val inner = body.substring(arrStart + 1, arrEnd)
                Regex("\"((?:\\\\.|[^\"\\\\])*)\"").findAll(inner)
                    .map { m ->
                        m.groupValues[1]
                            .replace("\\\"", "\"")
                            .replace("\\\\", "\\")
                            .trim()
                    }
                    .filter { it.isNotEmpty() && !it.equals(q, ignoreCase = true) }
                    .distinct()
                    .take(8)
                    .toList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun mapStreamItems(items: List<*>): List<SurSearchResult> {
        val out = ArrayList<SurSearchResult>(items.size)
        for (raw in items) {
            val item = raw as? StreamInfoItem ?: continue
            if (item.duration < 0) continue
            val url = item.url ?: continue
            if (!activeSearchSeenUrls.add(url)) continue
            out.add(
                SurSearchResult(
                    title = item.name.ifBlank { "Untitled" },
                    artist = item.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
                    durationSecs = item.duration,
                    pageUrl = url,
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                ),
            )
        }
        return out
    }

    private fun mapStreamItemsInto(items: List<*>, seen: MutableSet<String>): List<SurSearchResult> {
        val out = ArrayList<SurSearchResult>(items.size)
        for (raw in items) {
            val item = raw as? StreamInfoItem ?: continue
            if (item.duration < 0) continue
            val url = item.url ?: continue
            if (!seen.add(url)) continue
            out.add(
                SurSearchResult(
                    title = item.name.ifBlank { "Untitled" },
                    artist = item.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
                    durationSecs = item.duration,
                    pageUrl = url,
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                ),
            )
        }
        return out
    }

    suspend fun search(query: String): List<SurSearchResult> = searchPaginated(query).first

    /** Speculatively pre-fetches Page 1 for top autocomplete suggestions so tapping them renders in 0ms! */
    suspend fun prefetchSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || SurFormatters.looksLikeUrl(trimmed)) return
        val key = trimmed.lowercase()
        val now = System.currentTimeMillis()
        if (searchCache[key]?.let { now - it.fetchedAtMs < SEARCH_CACHE_TTL_MS } == true) return
        try {
            fetchFirstSearchPageCached(trimmed)
        } catch (_: Exception) {
            // Best-effort speculative pre-search
        }
    }

    private suspend fun fetchFirstSearchPageCached(trimmed: String): CachedSearch = withContext(Dispatchers.IO) {
        val key = trimmed.lowercase()
        val now = System.currentTimeMillis()
        searchCache[key]?.takeIf { now - it.fetchedAtMs < SEARCH_CACHE_TTL_MS }?.let { return@withContext it }

        inFlightSearches[key]?.let { return@withContext it.await() }
        val deferred = CompletableDeferred<CachedSearch>()
        val winner = inFlightSearches.putIfAbsent(key, deferred)
        if (winner != null) return@withContext winner.await()

        try {
            ensureInit()
            val searchExtractor = ServiceList.YouTube.getSearchExtractor(trimmed)
            searchExtractor.fetchPage()
            val page: ListExtractor.InfoItemsPage<*> = searchExtractor.initialPage
            val seen = HashSet<String>()
            val collected = mapStreamItemsInto(page.items, seen)
            val cached = CachedSearch(
                results = collected,
                extractor = searchExtractor,
                nextPage = if (page.hasNextPage()) page.nextPage else null,
                seenUrls = seen,
                fetchedAtMs = System.currentTimeMillis(),
            )
            if (searchCache.size >= 24) searchCache.clear()
            searchCache[key] = cached
            deferred.complete(cached)
            cached
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            inFlightSearches.remove(key, deferred)
        }
    }

    /**
     * Ultra-fast search: returns cached/pre-fetched hits in 0ms, or Page 1 immediately (~250ms)
     * without blocking on Page 2! Caller triggers background pagination after Page 1 renders.
     */
    suspend fun searchPaginated(query: String): Pair<List<SurSearchResult>, Boolean> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        activeSearchExtractor = null
        activeSearchNextPage = null
        activeSearchSeenUrls.clear()
        if (trimmed.isEmpty()) return@withContext emptyList<SurSearchResult>() to false

        if (SurFormatters.looksLikeUrl(trimmed)) {
            val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
            val resolved = resolveBestAudio(normalized, preferM4a = false, bypassCache = false, lowBandwidth = false)
            return@withContext listOf(
                SurSearchResult(
                    title = resolved.title,
                    artist = resolved.artist,
                    durationSecs = resolved.durationMs / 1000L,
                    pageUrl = normalized,
                    thumbnailUrl = resolved.thumbnailUrl,
                ),
            ) to false
        }

        val cached = fetchFirstSearchPageCached(trimmed)
        activeSearchExtractor = cached.extractor
        activeSearchNextPage = cached.nextPage
        activeSearchSeenUrls.addAll(cached.seenUrls)
        cached.results to (activeSearchNextPage != null)
    }

    /** Loads the next batch of YouTube search results when scrolling near the bottom. */
    suspend fun loadMoreSearchResults(): Pair<List<SurSearchResult>, Boolean> = withContext(Dispatchers.IO) {
        val extractor = activeSearchExtractor ?: return@withContext emptyList<SurSearchResult>() to false
        val next = activeSearchNextPage ?: return@withContext emptyList<SurSearchResult>() to false
        ensureInit()
        try {
            val page = extractor.getPage(next)
            val batch = mapStreamItemsInto(page.items, activeSearchSeenUrls)
            activeSearchNextPage = if (page.hasNextPage() && activeSearchSeenUrls.size < 160) page.nextPage else null
            batch to (activeSearchNextPage != null)
        } catch (_: Exception) {
            activeSearchNextPage = null
            emptyList<SurSearchResult>() to false
        }
    }

    /** Extracts a YouTube / YouTube Music playlist URL into tracks (up to 100 tracks). */
    suspend fun extractPlaylist(playlistUrl: String): SurPlaylistImport = withContext(Dispatchers.IO) {
        ensureInit()
        val normalized = SurFormatters.extractFirstUrl(playlistUrl) ?: playlistUrl.trim()
        val extractor = ServiceList.YouTube.getPlaylistExtractor(normalized)
        extractor.fetchPage()

        val tracks = mutableListOf<SurSearchResult>()
        val seen = HashSet<String>()
        fun collect(items: List<StreamInfoItem>) {
            for (item in items) {
                if (tracks.size >= 100) break
                val url = item.url ?: continue
                if (seen.add(url)) {
                    tracks.add(
                        SurSearchResult(
                            title = item.name.ifBlank { "Untitled" },
                            artist = item.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
                            durationSecs = item.duration.coerceAtLeast(0L),
                            pageUrl = url,
                            thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                        ),
                    )
                }
            }
        }

        var page = extractor.initialPage
        collect(page.items.filterIsInstance<StreamInfoItem>())
        var extraPages = 0
        while (page.hasNextPage() && tracks.size < 100 && extraPages < 2) {
            try {
                page = extractor.getPage(page.nextPage)
                collect(page.items.filterIsInstance<StreamInfoItem>())
                extraPages++
            } catch (_: Exception) {
                break
            }
        }

        SurPlaylistImport(
            title = extractor.name.ifBlank { "YouTube Playlist" },
            uploader = extractor.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
            tracks = tracks,
        )
    }

    /**
     * Single-request YouTube InnerTube `/player` fast-path (~180-250ms instead of ~1.6s!).
     * Returns direct un-ciphered Opus + M4A audio URLs without downloading player JS or comments.
     */
    private fun extractViaInnerTubeFast(videoId: String): CachedExtraction? {
        val bodyJson =
            """{"videoId":"$videoId","context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","osName":"Android","osVersion":"12L","androidSdkVersion":32,"hl":"en","gl":"US"}}}"""
        val req = OkRequest.Builder()
            .url(INNERTUBE_PLAYER_URL)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", INNERTUBE_VR_UA)
            .header("Content-Type", "application/json")
            .build()
        return try {
            sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val root = fastJson.parseToJsonElement(raw).jsonObject
                val status = root["playabilityStatus"]?.jsonObject?.get("status")?.jsonPrimitive?.contentOrNull
                if (status != "OK") return null

                val formats = root["streamingData"]?.jsonObject?.get("adaptiveFormats") as? JsonArray ?: return null
                val audioObjs = formats.mapNotNull { it as? JsonObject }.filter {
                    it["mimeType"]?.jsonPrimitive?.contentOrNull?.startsWith("audio/") == true &&
                        !it["url"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                }
                if (audioObjs.isEmpty()) return null
                val hasMultiLang = audioObjs.any { it["audioTrack"] is JsonObject }
                val candidates = ArrayList<AudioCandidate>(audioObjs.size)
                for (obj in audioObjs) {
                    val mimeRaw = obj["mimeType"]?.jsonPrimitive?.contentOrNull ?: continue
                    val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: continue
                    val bps = obj["averageBitrate"]?.jsonPrimitive?.intOrNull
                        ?: obj["bitrate"]?.jsonPrimitive?.intOrNull
                        ?: 0
                    val kbps = (bps / 1000).coerceAtLeast(1)
                    val lower = mimeRaw.lowercase()
                    val isOpus = lower.contains("opus") || lower.contains("webm")
                    val isM4a = lower.contains("mp4") || lower.contains("m4a") || lower.contains("aac")
                    val (ext, mime, badge) = when {
                        isOpus -> Triple("webm", "audio/webm", "OPUS")
                        isM4a -> Triple("m4a", "audio/mp4", "M4A")
                        else -> Triple("m4a", mimeRaw.substringBefore(';'), "AUDIO")
                    }
                    val audioTrack = obj["audioTrack"] as? JsonObject
                    val tier = classifyAudioTrackTier(
                        url = url,
                        xtags = obj["xtags"]?.jsonPrimitive?.contentOrNull,
                        trackId = audioTrack?.get("id")?.jsonPrimitive?.contentOrNull,
                        displayName = audioTrack?.get("displayName")?.jsonPrimitive?.contentOrNull,
                        trackTypeName = null,
                        isDefault = audioTrack?.get("audioIsDefault")?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull(),
                        isDrcFlag = obj["isDrc"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true),
                        audioChannels = obj["audioChannels"]?.jsonPrimitive?.intOrNull ?: 2,
                        itag = obj["itag"]?.jsonPrimitive?.intOrNull ?: 0,
                        hasMultiLanguageTracks = hasMultiLang,
                    )
                    candidates.add(AudioCandidate(url, isOpus, isM4a, kbps, ext, mime, badge, tier))
                }
                if (candidates.isEmpty()) return null

                val vd = root["videoDetails"]?.jsonObject
                val title = vd?.get("title")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Online Track"
                val artist = vd?.get("author")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "YouTube"
                val durMs = (vd?.get("lengthSeconds")?.jsonPrimitive?.longOrNull ?: 0L).coerceAtLeast(0L) * 1000L
                val thumbs = vd?.get("thumbnail")?.jsonObject?.get("thumbnails") as? JsonArray
                val thumbUrl = thumbs
                    ?.mapNotNull { it as? JsonObject }
                    ?.maxByOrNull { it["width"]?.jsonPrimitive?.intOrNull ?: 0 }
                    ?.get("url")?.jsonPrimitive?.contentOrNull

                val loudnessDb = root["playerConfig"]?.jsonObject
                    ?.get("audioConfig")?.jsonObject
                    ?.get("loudnessDb")?.jsonPrimitive?.floatOrNull

                CachedExtraction(
                    streams = candidates,
                    title = title,
                    artist = artist,
                    durationMs = durMs,
                    thumbnailUrl = thumbUrl,
                    related = emptyList(),
                    fetchedAtMs = System.currentTimeMillis(),
                    loudnessDb = loudnessDb,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchYouTubeMusicRadio(videoId: String, seedTitle: String): List<SurSearchResult> {
        val locale = java.util.Locale.getDefault()
        val hl = locale.language.takeIf { it.length == 2 } ?: "en"
        val gl = locale.country.takeIf { it.length == 2 } ?: "US"

        // 1. Primary (~200ms): YouTube Music Smart Radio Mix (RDAMVM<videoId>) -> clean official music recommendations
        val attempts = listOf(
            Triple(
                YT_MUSIC_NEXT_URL,
                """{"videoId":"$videoId","playlistId":"RDAMVM$videoId","context":{"client":{"clientName":"WEB_REMIX","clientVersion":"1.20250101.01.00","hl":"$hl","gl":"$gl"}}}""",
                USER_AGENT,
            ),
            Triple(
                YT_NEXT_URL,
                """{"videoId":"$videoId","playlistId":"RD$videoId","context":{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","osName":"Android","osVersion":"12L","androidSdkVersion":32,"hl":"$hl","gl":"$gl"}}}""",
                INNERTUBE_VR_UA,
            ),
        )
        for ((endpoint, body, ua) in attempts) {
            try {
                val req = OkRequest.Builder()
                    .url(endpoint)
                    .post(body.toRequestBody(JSON_MEDIA_TYPE))
                    .header("User-Agent", ua)
                    .header("Content-Type", "application/json")
                    .build()
                sharedHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val raw = resp.body?.string() ?: return@use
                    val items = parseNextRadioJson(raw, seedVideoId = videoId, seedTitle = seedTitle, maxItems = 20)
                    if (items.isNotEmpty()) return items
                }
            } catch (_: Exception) {
                // Fall through to next radio provider
            }
        }
        return emptyList()
    }

    /**
     * Fetches YouTube Music-style similar song recommendations (`RDAMVM<videoId>` Smart Radio Mix,
     * falling back to YouTube `RD<videoId>` Mix and NewPipe related items) while filtering out
     * duplicate uploads/versions of the currently playing song.
     */
    suspend fun fetchRelatedLazy(pageUrl: String, seedTitle: String = ""): List<SurSearchResult> = withContext(Dispatchers.IO) {
        val canonicalUrl = canonicalizeVideoUrl(pageUrl)
        val cachedTitle = seedTitle.ifBlank { streamCache[pageUrl]?.title ?: streamCache[canonicalUrl]?.title.orEmpty() }
        val videoId = extractVideoId(canonicalUrl)

        val radioList = if (!videoId.isNullOrBlank()) {
            fetchYouTubeMusicRadio(videoId, cachedTitle)
        } else {
            emptyList()
        }

        val finalRelated = if (radioList.isNotEmpty()) {
            radioList
        } else {
            try {
                ensureInit()
                val extractor = ServiceList.YouTube.getStreamExtractor(canonicalUrl)
                extractor.fetchPage()
                val seenTitles = ArrayList<String>().apply { if (cachedTitle.isNotBlank()) add(cachedTitle) }
                val out = ArrayList<SurSearchResult>(15)
                val items = extractor.relatedItems?.items?.filterIsInstance<StreamInfoItem>().orEmpty()
                for (item in items) {
                    if (out.size >= 15) break
                    val url = item.url ?: continue
                    if (item.duration !in 45..900 || canonicalizeVideoUrl(url) == canonicalUrl) continue
                    val title = item.name.ifBlank { "Untitled" }
                    if (seenTitles.any { isSameSongTitle(it, title) }) continue
                    seenTitles.add(title)
                    out.add(
                        SurSearchResult(
                            title = title,
                            artist = item.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
                            durationSecs = item.duration,
                            pageUrl = canonicalizeVideoUrl(url),
                            thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                        ),
                    )
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        if (finalRelated.isNotEmpty()) {
            streamCache[pageUrl]?.let { cur -> streamCache[pageUrl] = cur.copy(related = finalRelated) }
            if (canonicalUrl != pageUrl) {
                streamCache[canonicalUrl]?.let { cur -> streamCache[canonicalUrl] = cur.copy(related = finalRelated) }
            }
        }
        finalRelated
    }

    /**
     * Speculatively extracts & caches a track in the background (~200ms via InnerTube).
     * Returns the [ResolvedAudio] so caller can immediately pre-buffer its first audio chunk!
     */
    suspend fun warmResolve(pageUrl: String, lowBandwidth: Boolean = false): ResolvedAudio? {
        return try {
            resolveBestAudio(pageUrl, preferM4a = false, bypassCache = false, lowBandwidth = lowBandwidth)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveBestAudio(
        pageUrl: String,
        preferM4a: Boolean = false,
        bypassCache: Boolean = false,
        lowBandwidth: Boolean = false,
    ): ResolvedAudio =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = if (!bypassCache) {
                streamCache[pageUrl]?.takeIf { now - it.fetchedAtMs < STREAM_CACHE_TTL_MS }
            } else {
                null
            }

            val extraction = cached ?: run {
                // Coalesce concurrent resolves for the same URL (e.g. speculative warmup + user tap)
                if (!bypassCache) {
                    val existing = inFlightExtractions[pageUrl]
                    if (existing != null) {
                        return@run existing.await()
                    }
                }
                val deferred = CompletableDeferred<CachedExtraction>()
                val winner = inFlightExtractions.putIfAbsent(pageUrl, deferred)
                if (winner != null && !bypassCache) {
                    return@run winner.await()
                }
                try {
                    // 1. Ultra-fast single-POST InnerTube path (~180-250ms!)
                    val fast = extractVideoId(pageUrl)?.let { vid -> extractViaInnerTubeFast(vid) }
                    val fresh = fast ?: run {
                        // 2. Full NewPipe fallback for edge-case/non-standard videos
                        ensureInit()
                        val extractor = ServiceList.YouTube.getStreamExtractor(pageUrl)
                        extractor.fetchPage()

                        val npStreams = extractor.audioStreams.filter { !it.content.isNullOrBlank() }
                        if (npStreams.isEmpty()) {
                            throw IOException("No playable audio stream found for this track")
                        }
                        val hasMultiLangNp = npStreams.any {
                            it.audioTrackType != null || !it.audioTrackId.isNullOrBlank()
                        }
                        val candidates = npStreams.map { s ->
                            val fmt = s.format
                            val isOpus = fmt == MediaFormat.WEBMA_OPUS || fmt == MediaFormat.OPUS || fmt == MediaFormat.WEBMA
                            val isM4a = fmt == MediaFormat.M4A || fmt == MediaFormat.MPEG_4
                            val (ext, mime, badge) = when (fmt) {
                                MediaFormat.M4A, MediaFormat.MPEG_4 -> Triple("m4a", "audio/mp4", "M4A")
                                MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> Triple("webm", "audio/webm", "OPUS")
                                MediaFormat.OPUS -> Triple("opus", "audio/opus", "OPUS")
                                MediaFormat.MP3 -> Triple("mp3", "audio/mpeg", "MP3")
                                else -> Triple("m4a", fmt?.mimeType ?: "audio/mp4", (fmt?.suffix ?: "AUDIO").uppercase())
                            }
                            val tier = classifyAudioTrackTier(
                                url = s.content,
                                xtags = null,
                                trackId = s.audioTrackId,
                                displayName = s.audioTrackName,
                                trackTypeName = s.audioTrackType?.name,
                                isDefault = s.audioTrackType == AudioTrackType.ORIGINAL,
                                isDrcFlag = false,
                                audioChannels = s.itagItem?.audioChannels?.takeIf { it > 0 } ?: 2,
                                itag = s.itag,
                                hasMultiLanguageTracks = hasMultiLangNp,
                            )
                            AudioCandidate(
                                url = s.content,
                                isOpus = isOpus,
                                isM4a = isM4a,
                                bitrateKbps = s.averageBitrate.coerceAtLeast(1),
                                ext = ext,
                                mime = mime,
                                badge = badge,
                                priorityTier = tier,
                            )
                        }
                        val thumb = extractor.thumbnails.maxByOrNull { it.width }?.url
                        val durMs = if (extractor.length > 0L) extractor.length * 1000L else 0L
                        val related = try {
                            extractor.relatedItems?.items
                                ?.filterIsInstance<StreamInfoItem>()
                                ?.filter { it.duration in 30..1200 && it.url != pageUrl }
                                ?.take(10)
                                ?.map { item ->
                                    SurSearchResult(
                                        title = item.name.ifBlank { "Untitled" },
                                        artist = item.uploaderName?.ifBlank { "YouTube" } ?: "YouTube",
                                        durationSecs = item.duration,
                                        pageUrl = item.url,
                                        thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url,
                                    )
                                }
                                ?: emptyList()
                        } catch (_: Exception) {
                            emptyList()
                        }
                        CachedExtraction(
                            streams = candidates,
                            title = extractor.name.ifBlank { "Online Track" },
                            artist = extractor.uploaderName.ifBlank { "YouTube" },
                            durationMs = durMs,
                            thumbnailUrl = thumb,
                            related = related,
                            fetchedAtMs = System.currentTimeMillis(),
                        )
                    }

                    if (streamCache.size >= 32) streamCache.clear()
                    streamCache[pageUrl] = fresh
                    persistStreamCacheSnapshot()
                    deferred.complete(fresh)
                    fresh
                } catch (e: Throwable) {
                    deferred.completeExceptionally(e)
                    throw e
                } finally {
                    inFlightExtractions.remove(pageUrl, deferred)
                }
            }

            val best = pickBestCandidate(extraction.streams, preferM4a, lowBandwidth)
                ?: throw IOException("No playable audio stream found for this track")

            ResolvedAudio(
                streamUrl = best.url,
                title = extraction.title,
                artist = extraction.artist,
                durationMs = extraction.durationMs,
                thumbnailUrl = extraction.thumbnailUrl,
                codecBadge = best.badge,
                mimeType = best.mime,
                fileExt = best.ext,
                related = extraction.related,
                loudnessDb = extraction.loudnessDb,
                bitrateKbps = best.bitrateKbps,
            )
        }

    private fun fetchSquareCoverJpeg(url: String?): ByteArray? {
        if (url.isNullOrBlank()) return null
        return try {
            val req = OkRequest.Builder().url(url).header("User-Agent", USER_AGENT).build()
            sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.bytes() ?: return null
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return raw
                val side = minOf(bmp.width, bmp.height)
                val x = (bmp.width - side) / 2
                val y = (bmp.height - side) / 2
                val cropped = Bitmap.createBitmap(bmp, x, y, side, side)
                val target = if (side > 640) {
                    Bitmap.createScaledBitmap(cropped, 640, 640, true)
                } else {
                    cropped
                }
                val out = ByteArrayOutputStream()
                target.compress(Bitmap.CompressFormat.JPEG, 88, out)
                if (target !== cropped) target.recycle()
                if (cropped !== bmp) cropped.recycle()
                bmp.recycle()
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Downloads an audio-only stream at full speed using parallel 512 KB HTTP Range chunks.
     * YouTube's googlevideo.com throttles single un-ranged GET requests to ~50-120 KB/s,
     * whereas 512 KB Range chunks run at full line speed (~5-20 MB/s).
     */
    private suspend fun downloadAudioBytesChunked(
        streamUrl: String,
        onProgress: (Float) -> Unit,
    ): ByteArray = coroutineScope {
        val firstEnd = CHUNK_SIZE_BYTES - 1L
        val probeReq = OkRequest.Builder()
            .url(streamUrl)
            .header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-$firstEnd")
            .build()

        var totalSize = -1L
        var isPartial = false
        var firstChunk: ByteArray

        sharedHttpClient.newCall(probeReq).execute().use { resp ->
            if (resp.code == 403 || resp.code == 410) {
                throw ExpiredStreamException(resp.code)
            }
            if (!resp.isSuccessful) {
                throw IOException("Download failed (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IOException("Empty audio response")
            if (resp.code == 206) {
                isPartial = true
                val cr = resp.header("Content-Range").orEmpty()
                totalSize = CONTENT_RANGE_TOTAL.find(cr)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: -1L
                firstChunk = body.bytes()
            } else {
                // Server ignored Range and sent full 200 OK body; stream it once without re-requesting.
                val total = body.contentLength()
                val buffer = ByteArray(32 * 1024)
                val baos = ByteArrayOutputStream(if (total > 0 && total < 64_000_000) total.toInt() else 4_000_000)
                var downloaded = 0L
                var lastReported = 0.04f
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        baos.write(buffer, 0, n)
                        downloaded += n
                        if (total > 0L) {
                            val frac = (0.05f + 0.85f * (downloaded.toFloat() / total.toFloat())).coerceIn(0.05f, 0.90f)
                            if (frac - lastReported >= 0.03f) {
                                lastReported = frac
                                onProgress(frac)
                            }
                        }
                    }
                }
                return@coroutineScope baos.toByteArray()
            }
        }

        if (!isPartial || totalSize <= 0L) {
            return@coroutineScope firstChunk
        }
        if (firstChunk.size.toLong() >= totalSize) {
            onProgress(0.90f)
            return@coroutineScope firstChunk
        }
        if (totalSize > 96_000_000L) {
            throw IOException("Audio file too large (${totalSize / (1024 * 1024)} MB)")
        }

        val out = ByteArray(totalSize.toInt())
        System.arraycopy(firstChunk, 0, out, 0, firstChunk.size)
        val downloaded = AtomicLong(firstChunk.size.toLong())
        val progressLock = Any()
        var lastReported = (0.05f + 0.85f * (firstChunk.size.toFloat() / totalSize.toFloat())).coerceIn(0.05f, 0.90f)
        onProgress(lastReported)

        val ranges = ArrayList<Pair<Long, Long>>()
        var offset = firstChunk.size.toLong()
        while (offset < totalSize) {
            val end = minOf(offset + CHUNK_SIZE_BYTES - 1L, totalSize - 1L)
            ranges.add(offset to end)
            offset = end + 1L
        }

        val sem = Semaphore(PARALLEL_CHUNKS)
        ranges.map { (start, end) ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    var attempt = 0
                    var lastErr: Exception? = null
                    while (attempt < 3) {
                        attempt++
                        try {
                            val chunkReq = OkRequest.Builder()
                                .url(streamUrl)
                                .header("User-Agent", USER_AGENT)
                                .header("Range", "bytes=$start-$end")
                                .build()
                            sharedHttpClient.newCall(chunkReq).execute().use { resp ->
                                if (resp.code == 403 || resp.code == 410) {
                                    throw ExpiredStreamException(resp.code)
                                }
                                if (!resp.isSuccessful) {
                                    throw IOException("Chunk failed (HTTP ${resp.code})")
                                }
                                val body = resp.body ?: throw IOException("Empty chunk")
                                val expected = (end - start + 1L).toInt()
                                var pos = 0
                                val buf = ByteArray(32 * 1024)
                                body.byteStream().use { input ->
                                    while (pos < expected) {
                                        val n = input.read(buf, 0, minOf(buf.size, expected - pos))
                                        if (n < 0) break
                                        System.arraycopy(buf, 0, out, start.toInt() + pos, n)
                                        pos += n
                                        val curTotal = downloaded.addAndGet(n.toLong())
                                        val frac = (0.05f + 0.85f * (curTotal.toFloat() / totalSize.toFloat())).coerceIn(0.05f, 0.90f)
                                        synchronized(progressLock) {
                                            if (frac - lastReported >= 0.03f) {
                                                lastReported = frac
                                                onProgress(frac)
                                            }
                                        }
                                    }
                                }
                                if (pos < expected) {
                                    downloaded.addAndGet(-pos.toLong())
                                    throw IOException("Truncated chunk ($pos/$expected)")
                                }
                            }
                            lastErr = null
                            break
                        } catch (e: ExpiredStreamException) {
                            throw e
                        } catch (e: Exception) {
                            lastErr = e
                        }
                    }
                    if (lastErr != null) throw lastErr
                }
            }
        }.awaitAll()

        onProgress(0.90f)
        out
    }

    suspend fun downloadBestAudio(
        context: Context,
        pageUrl: String,
        titleHint: String?,
        onProgress: (Float) -> Unit = {},
    ): Pair<Uri, String> = withContext(Dispatchers.IO) {
        onProgress(0.02f)
        // Audio-only stream (never downloads video); prefer M4A so we can embed native cover art + tags
        var resolved = resolveBestAudio(pageUrl, preferM4a = true)
        val actualExt = if (resolved.mimeType == "audio/webm") "webm" else resolved.fileExt
        val baseName = SurFormatters.sanitizeFileName(
            resolved.title.ifBlank { titleHint ?: "Sur_Track" },
        )
        val displayName = "$baseName.$actualExt"

        val (rawAudioBytes, coverJpeg) = coroutineScope {
            val coverDeferred = if (actualExt == "m4a") {
                async(Dispatchers.IO) { fetchSquareCoverJpeg(resolved.thumbnailUrl) }
            } else {
                null
            }
            val audioBytes = try {
                downloadAudioBytesChunked(resolved.streamUrl, onProgress)
            } catch (_: ExpiredStreamException) {
                streamCache.remove(pageUrl)
                resolved = resolveBestAudio(pageUrl, preferM4a = true, bypassCache = true)
                downloadAudioBytesChunked(resolved.streamUrl, onProgress)
            }
            audioBytes to coverDeferred?.await()
        }

        // Embed cover art + title + artist metadata into M4A container.
        // Use track title as album so Android MediaStore never collides cover art across tracks.
        val uniqueAlbum = resolved.title.ifBlank { "Sur" }
        val finalBytes = if (actualExt == "m4a") {
            onProgress(0.92f)
            try {
                Mp4Tagger.embedMetadata(
                    mp4Bytes = rawAudioBytes,
                    title = resolved.title,
                    artist = resolved.artist,
                    album = uniqueAlbum,
                    coverJpeg = coverJpeg,
                )
            } catch (_: Exception) {
                rawAudioBytes
            }
        } else {
            rawAudioBytes
        }

        onProgress(0.96f)
        val savedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.TITLE, resolved.title)
                put(MediaStore.Audio.Media.ARTIST, resolved.artist)
                put(MediaStore.Audio.Media.ALBUM, uniqueAlbum)
                put(MediaStore.Audio.Media.MIME_TYPE, resolved.mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Sur")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: throw IOException("Unable to create file in Music/Sur")
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    out.write(finalBytes)
                } ?: throw IOException("Unable to open output stream")

                val done = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, done, null, null)
                itemUri
            } catch (e: Exception) {
                resolver.delete(itemUri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                "Sur",
            )
            dir.mkdirs()
            val outFile = File(dir, displayName)
            FileOutputStream(outFile).use { out ->
                out.write(finalBytes)
            }
            Uri.fromFile(outFile)
        }
        SurReplayGainReader.saveOfflineLoudness(context, pageUrl, resolved.loudnessDb)
        SurReplayGainReader.saveOfflineLoudness(context, savedUri.toString(), resolved.loudnessDb)
        onProgress(1f)
        savedUri to displayName
    }
}
