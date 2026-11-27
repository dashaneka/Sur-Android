package io.github.rajnish.sur.data

import io.github.rajnish.sur.model.LyricLine
import io.github.rajnish.sur.model.LyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

class LyricsRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, LyricsResult>()

    @Serializable
    private data class LrcLibResponse(
        val syncedLyrics: String? = null,
        val plainLyrics: String? = null,
    )

    suspend fun fetchLyrics(title: String, artist: String, durationMs: Long): LyricsResult =
        withContext(Dispatchers.IO) {
            val cleanTitle = cleanTrackForLyrics(title)
            val cleanArtist = cleanArtistForLyrics(artist)
            val cacheKey = "${cleanTitle.lowercase()}|${cleanArtist.lowercase()}"
            cache[cacheKey]?.let { return@withContext it }

            // 1. Exact lookup via /api/get when artist & title exist
            if (cleanTitle.isNotBlank() && cleanArtist.isNotBlank()) {
                val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                    .addQueryParameter("track_name", cleanTitle)
                    .addQueryParameter("artist_name", cleanArtist)
                    .apply {
                        if (durationMs > 0L) {
                            addQueryParameter("duration", (durationMs / 1000L).toString())
                        }
                    }
                    .build()
                fetchSingle(url.toString())?.let { res ->
                    if (!res.isEmpty) {
                        cache[cacheKey] = res
                        return@withContext res
                    }
                }
            }

            // 2. Broad search fallback via /api/search
            val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            if (query.isNotBlank()) {
                val searchUrl = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", query)
                    .build()
                fetchSearchBest(searchUrl.toString())?.let { res ->
                    cache[cacheKey] = res
                    return@withContext res
                }
            }

            LyricsResult()
        }

    private fun fetchSingle(url: String): LyricsResult? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "SurAndroid/1.0 (https://github.com/dashaneka/Sur-Android)")
                .build()
            YouTubeRepository.sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val parsed = json.decodeFromString<LrcLibResponse>(body)
                toLyricsResult(parsed)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchSearchBest(url: String): LyricsResult? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "SurAndroid/1.0 (https://github.com/dashaneka/Sur-Android)")
                .build()
            YouTubeRepository.sharedHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val list = json.decodeFromString<List<LrcLibResponse>>(body)
                val syncedBest = list.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
                val plainBest = list.firstOrNull { !it.plainLyrics.isNullOrBlank() }
                val picked = syncedBest ?: plainBest ?: return null
                toLyricsResult(picked)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun toLyricsResult(raw: LrcLibResponse): LyricsResult {
        val synced = parseLrc(raw.syncedLyrics)
        return LyricsResult(
            synced = synced,
            plain = raw.plainLyrics?.trim()?.ifBlank { null },
        )
    }

    companion object {
        private val LRC_TAG_REGEX = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?]")
        private val PAREN_NOISE = Regex(
            "\\s*[\\[(](official\\s*(music\\s*)?video|official\\s*audio|lyrics?|audio|hd|4k|full\\s*video|video\\s*song)[^\\])]*[\\])]",
            RegexOption.IGNORE_CASE,
        )

        fun cleanTrackForLyrics(raw: String): String {
            return raw
                .replace(PAREN_NOISE, "")
                .substringBefore("|")
                .substringBefore(" - Official")
                .trim()
        }

        fun cleanArtistForLyrics(raw: String): String {
            return raw
                .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*VEVO$", RegexOption.IGNORE_CASE), "")
                .trim()
        }

        fun parseLrc(lrc: String?): List<LyricLine> {
            if (lrc.isNullOrBlank()) return emptyList()
            val out = mutableListOf<LyricLine>()
            for (rawLine in lrc.lineSequence()) {
                val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
                if (matches.isEmpty()) continue
                val text = rawLine.replace(LRC_TAG_REGEX, "").trim()
                if (text.isEmpty()) continue
                for (m in matches) {
                    val mins = m.groupValues[1].toLongOrNull() ?: 0L
                    val secs = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracStr = m.groupValues[3]
                    val ms = when (fracStr.length) {
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        3 -> fracStr.toLongOrNull() ?: 0L
                        else -> 0L
                    }
                    out.add(LyricLine(timeMs = mins * 60_000L + secs * 1000L + ms, text = text))
                }
            }
            return out.sortedBy { it.timeMs }
        }
    }
}
