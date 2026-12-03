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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher as OkDispatcher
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
        private val CONTENT_RANGE_TOTAL = Regex("""bytes\s+\d+-\d+/(\d+)""")

        private data class CachedExtraction(
            val streams: List<AudioStream>,
            val title: String,
            val artist: String,
            val durationMs: Long,
            val thumbnailUrl: String?,
            val related: List<SurSearchResult>,
            val fetchedAtMs: Long,
        )

        private class ExpiredStreamException(code: Int) : IOException("Stream expired (HTTP $code)")

        private val streamCache = ConcurrentHashMap<String, CachedExtraction>()
        private val inFlightExtractions = ConcurrentHashMap<String, CompletableDeferred<CachedExtraction>>()

        @Volatile
        private var initialized = false

        val sharedHttpClient: OkHttpClient by lazy {
            val dispatcher = OkDispatcher().apply {
                maxRequests = 24
                maxRequestsPerHost = 10
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(5, 2, TimeUnit.MINUTES))
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .retryOnConnectionFailure(true)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        fun evictCachedStream(pageUrl: String) {
            streamCache.remove(pageUrl)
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

        /** Pre-warms NewPipe + DNS/TLS/HTTP2 socket to YouTube so first search & stream are instant. */
        fun prewarmNetwork() {
            ensureInit()
            try {
                val req = OkRequest.Builder()
                    .url("https://www.youtube.com/generate_204")
                    .head()
                    .header("User-Agent", USER_AGENT)
                    .build()
                sharedHttpClient.newCall(req).execute().close()
            } catch (_: Exception) {
                // Best-effort warmup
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

    suspend fun search(query: String): List<SurSearchResult> = searchPaginated(query).first

    /**
     * Searches YouTube and returns an initial rich batch (~25-35 tracks) plus whether more pages
     * can be loaded infinitely on scroll via [loadMoreSearchResults].
     */
    suspend fun searchPaginated(query: String): Pair<List<SurSearchResult>, Boolean> = withContext(Dispatchers.IO) {
        ensureInit()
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
            val extractor = ServiceList.YouTube.getStreamExtractor(normalized)
            extractor.fetchPage()
            val thumb = extractor.thumbnails.maxByOrNull { it.width }?.url
            return@withContext listOf(
                SurSearchResult(
                    title = extractor.name.ifBlank { "Online Track" },
                    artist = extractor.uploaderName.ifBlank { "YouTube" },
                    durationSecs = extractor.length,
                    pageUrl = normalized,
                    thumbnailUrl = thumb,
                ),
            ) to false
        }

        val searchExtractor = ServiceList.YouTube.getSearchExtractor(trimmed)
        searchExtractor.fetchPage()
        var page: ListExtractor.InfoItemsPage<*> = searchExtractor.initialPage
        val collected = ArrayList<SurSearchResult>(36)
        collected.addAll(mapStreamItems(page.items))

        // Automatically fetch a second page if page 1 had fewer than 24 playable tracks (just like YouTube!)
        if (collected.size < 24 && page.hasNextPage()) {
            try {
                page = searchExtractor.getPage(page.nextPage)
                collected.addAll(mapStreamItems(page.items))
            } catch (_: Exception) {
                // Keep page 1 results cleanly
            }
        }

        activeSearchExtractor = searchExtractor
        activeSearchNextPage = if (page.hasNextPage()) page.nextPage else null
        collected to (activeSearchNextPage != null)
    }

    /** Loads the next batch of YouTube search results when scrolling near the bottom. */
    suspend fun loadMoreSearchResults(): Pair<List<SurSearchResult>, Boolean> = withContext(Dispatchers.IO) {
        val extractor = activeSearchExtractor ?: return@withContext emptyList<SurSearchResult>() to false
        val next = activeSearchNextPage ?: return@withContext emptyList<SurSearchResult>() to false
        ensureInit()
        try {
            val page = extractor.getPage(next)
            val batch = mapStreamItems(page.items)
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
     * Speculatively extracts & caches a YouTube page in the background. If the user taps the track
     * while extraction is already in-flight, [resolveBestAudio] awaits the same coroutine.
     */
    suspend fun warmResolve(pageUrl: String, lowBandwidth: Boolean = false) {
        try {
            resolveBestAudio(pageUrl, preferM4a = false, bypassCache = false, lowBandwidth = lowBandwidth)
        } catch (_: Exception) {
            // Silent speculative prefetch
        }
    }

    suspend fun resolveBestAudio(
        pageUrl: String,
        preferM4a: Boolean = false,
        bypassCache: Boolean = false,
        lowBandwidth: Boolean = false,
    ): ResolvedAudio =
        withContext(Dispatchers.IO) {
            ensureInit()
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
                    val extractor = ServiceList.YouTube.getStreamExtractor(pageUrl)
                    extractor.fetchPage()

                    val candidates = extractor.audioStreams.filter { !it.content.isNullOrBlank() }
                    if (candidates.isEmpty()) {
                        throw IOException("No playable audio stream found for this track")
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

                    val fresh = CachedExtraction(
                        streams = candidates,
                        title = extractor.name.ifBlank { "Online Track" },
                        artist = extractor.uploaderName.ifBlank { "YouTube" },
                        durationMs = durMs,
                        thumbnailUrl = thumb,
                        related = related,
                        fetchedAtMs = System.currentTimeMillis(),
                    )
                    if (streamCache.size >= 24) streamCache.clear()
                    streamCache[pageUrl] = fresh
                    deferred.complete(fresh)
                    fresh
                } catch (e: Throwable) {
                    deferred.completeExceptionally(e)
                    throw e
                } finally {
                    inFlightExtractions.remove(pageUrl, deferred)
                }
            }

            val best = pickBestAudioStream(extraction.streams, preferM4a, lowBandwidth)
                ?: throw IOException("No playable audio stream found for this track")

            val fmt = best.format
            val (ext, mime, badge) = when (fmt) {
                MediaFormat.M4A, MediaFormat.MPEG_4 -> Triple("m4a", "audio/mp4", "M4A")
                MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> Triple("webm", "audio/webm", "OPUS")
                MediaFormat.OPUS -> Triple("opus", "audio/opus", "OPUS")
                MediaFormat.MP3 -> Triple("mp3", "audio/mpeg", "MP3")
                else -> Triple("m4a", fmt?.mimeType ?: "audio/mp4", (fmt?.suffix ?: "AUDIO").uppercase())
            }

            ResolvedAudio(
                streamUrl = best.content,
                title = extraction.title,
                artist = extraction.artist,
                durationMs = extraction.durationMs,
                thumbnailUrl = extraction.thumbnailUrl,
                codecBadge = badge,
                mimeType = mime,
                fileExt = ext,
                related = extraction.related,
            )
        }

    private fun pickBestAudioStream(
        streams: List<AudioStream>,
        preferM4a: Boolean,
        lowBandwidth: Boolean = false,
    ): AudioStream? {
        if (streams.isEmpty()) return null
        if (preferM4a) {
            val m4as = streams.filter { it.format == MediaFormat.M4A || it.format == MediaFormat.MPEG_4 }
            if (m4as.isNotEmpty()) return m4as.maxByOrNull { it.averageBitrate }
        }
        val preferred = streams.filter {
            it.format == MediaFormat.M4A ||
                it.format == MediaFormat.WEBMA_OPUS ||
                it.format == MediaFormat.WEBMA ||
                it.format == MediaFormat.OPUS
        }
        val pool = preferred.ifEmpty { streams }
        if (lowBandwidth) {
            // On very slow connections, crisp 48-72 kbps Opus streams 3x faster with zero stutter
            val opusLow = pool
                .filter {
                    (it.format == MediaFormat.WEBMA_OPUS || it.format == MediaFormat.OPUS || it.format == MediaFormat.WEBMA) &&
                        it.averageBitrate in 36..80
                }
                .maxByOrNull { it.averageBitrate }
            if (opusLow != null) return opusLow
            return pool.minByOrNull { if (it.averageBitrate > 0) it.averageBitrate else Int.MAX_VALUE }
        }
        // For streaming, Opus (128-160 kbps) delivers cleaner stereo imaging & highs than AAC at equal bitrate
        return pool.maxWithOrNull(
            compareBy<AudioStream> {
                val isOpus = it.format == MediaFormat.WEBMA_OPUS || it.format == MediaFormat.OPUS
                it.averageBitrate + if (isOpus) 16 else 0
            }.thenBy { if (it.format == MediaFormat.WEBMA_OPUS || it.format == MediaFormat.OPUS) 1 else 0 },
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
        onProgress(1f)
        savedUri to displayName
    }
}
