package io.github.rajnish.sur.playback

import android.content.Context
import android.net.Uri
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-dependency ReplayGain & EBU R128 loudness reader for local / offline tracks.
 *
 * Returns a loudness offset in dB using the same sign convention as YouTube's `loudnessDb`
 * relative to -14 LUFS:
 *   - Positive value (e.g. +4.0 dB): track is 4 dB louder than -14 LUFS -> DSP turns it down 4 dB
 *   - Negative value (e.g. -3.0 dB): track is 3 dB quieter than -14 LUFS -> DSP lifts it 3 dB
 *
 * Supports:
 *   1. FLAC / Ogg Opus / Vorbis Comments (`R128_TRACK_GAIN`, `REPLAYGAIN_TRACK_GAIN`, `REPLAYGAIN_ALBUM_GAIN`)
 *   2. MP3 ID3v2 TXXX & M4A/MP4 iTunes freeform atoms (`replaygain_track_gain`, `replaygain_album_gain`)
 *   3. Persistent sidecar loudness map for Sur's own `Music/Sur` offline downloads
 */
object SurReplayGainReader {
    private const val HEADER_SCAN_BYTES = 96 * 1024 // Fast <1ms header scan
    private val json = Json { ignoreUnknownKeys = true }
    private val sidecarMap = ConcurrentHashMap<String, Float>()
    private val parsedCache = ConcurrentHashMap<String, Float>()
    private const val NO_TAG_SENTINEL = Float.NaN

    @Volatile
    private var sidecarLoaded = false

    private val R128_TRACK_REGEX = Regex("""R128_TRACK_GAIN\s*[=\u0000]\s*(-?\d+)""", RegexOption.IGNORE_CASE)
    private val RG_TRACK_REGEX = Regex("""REPLAYGAIN_TRACK_GAIN[\s=\u0000:]{1,12}([+-]?\d+(?:\.\d+)?)\s*(?:dB)?""", RegexOption.IGNORE_CASE)
    private val RG_ALBUM_REGEX = Regex("""REPLAYGAIN_ALBUM_GAIN[\s=\u0000:]{1,12}([+-]?\d+(?:\.\d+)?)\s*(?:dB)?""", RegexOption.IGNORE_CASE)

    fun ensureSidecarLoaded(context: Context) {
        if (sidecarLoaded) return
        synchronized(this) {
            if (sidecarLoaded) return
            sidecarLoaded = true
            val f = File(context.applicationContext.filesDir, "sur_offline_loudness.json")
            if (f.exists()) {
                runCatching {
                    val loaded = json.decodeFromString<Map<String, Float>>(f.readText())
                    sidecarMap.putAll(loaded)
                }
            }
        }
    }

    fun saveOfflineLoudness(context: Context, key: String, loudnessDb: Float?) {
        if (loudnessDb == null || !loudnessDb.isFinite() || key.isBlank()) return
        ensureSidecarLoaded(context)
        sidecarMap[key] = loudnessDb
        runCatching {
            val f = File(context.applicationContext.filesDir, "sur_offline_loudness.json")
            f.writeText(json.encodeToString(sidecarMap.toMap()))
        }
    }

    /**
     * Resolves loudness offset relative to -14 LUFS for a local URI or offline-saved track.
     * Returns null when no loudness tag or saved measurement exists.
     */
    fun resolveLoudnessDb(context: Context, uriString: String, pageUrl: String? = null): Float? {
        ensureSidecarLoaded(context)
        if (!pageUrl.isNullOrBlank()) {
            sidecarMap[pageUrl]?.let { return it }
        }
        if (uriString.isBlank()) return null
        sidecarMap[uriString]?.let { return it }

        parsedCache[uriString]?.let { cached ->
            return if (cached.isNaN()) null else cached
        }

        val parsed = readTagLoudnessFromUri(context, uriString)
        if (parsedCache.size > 256) parsedCache.clear()
        parsedCache[uriString] = parsed ?: NO_TAG_SENTINEL
        return parsed
    }

    private fun readTagLoudnessFromUri(context: Context, uriString: String): Float? {
        return try {
            val uri = Uri.parse(uriString)
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(HEADER_SCAN_BYTES)
                var total = 0
                while (total < HEADER_SCAN_BYTES) {
                    val n = stream.read(buf, total, HEADER_SCAN_BYTES - total)
                    if (n <= 0) break
                    total += n
                }
                if (total <= 0) return null
                if (total == HEADER_SCAN_BYTES) buf else buf.copyOf(total)
            } ?: return null
            parseLoudnessFromHeaderBytes(bytes)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure-Kotlin parser testable directly on byte buffers (FLAC, Ogg Opus, MP3 ID3v2, M4A).
     * Converts standard reference targets to Sur's -14 LUFS target:
     *   - R128_TRACK_GAIN is Q7.8 fixed-point dB (value / 256.0) targeting -23 LUFS -> +9 dB shift for -14 LUFS
     *   - REPLAYGAIN_TRACK_GAIN targets -18 LUFS (89 dB SPL) -> +4 dB shift for -14 LUFS
     * Returned value uses YouTube `loudnessDb` sign convention: `loudnessDb = -gainNeededForMinus14Lufs`.
     */
    fun parseLoudnessFromHeaderBytes(bytes: ByteArray): Float? {
        if (bytes.isEmpty()) return null
        // Decode as ISO-8859-1 preserving 1:1 byte offsets while keeping ASCII tag keys/values intact
        val text = String(bytes, StandardCharsets.ISO_8859_1)

        // 1. Opus/FLAC R128_TRACK_GAIN (Q7.8 integer, -23 LUFS reference)
        R128_TRACK_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { q78 ->
            val gainToMinus23Db = q78 / 256.0f
            val gainToMinus14Db = gainToMinus23Db + 9.0f
            return (-gainToMinus14Db).coerceIn(-14f, 14f)
        }

        // 2. ReplayGain Track Gain (-18 LUFS reference)
        RG_TRACK_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { rgDb ->
            val gainToMinus14Db = rgDb + 4.0f
            return (-gainToMinus14Db).coerceIn(-14f, 14f)
        }

        // 3. Fallback: ReplayGain Album Gain
        RG_ALBUM_REGEX.find(text)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { rgDb ->
            val gainToMinus14Db = rgDb + 4.0f
            return (-gainToMinus14Db).coerceIn(-14f, 14f)
        }

        return null
    }
}
