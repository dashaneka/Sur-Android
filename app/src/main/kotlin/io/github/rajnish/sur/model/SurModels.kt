package io.github.rajnish.sur.model

import kotlinx.serialization.Serializable
import java.util.Locale

enum class SurRepeatMode {
    OFF,
    ALL,
    ONE;

    fun next(): SurRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    fun label(): String = when (this) {
        OFF -> "Repeat off"
        ALL -> "Repeat all"
        ONE -> "Repeat one"
    }
}

data class SurTrack(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val uri: String,
    val isOnline: Boolean = false,
    val pageUrl: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
    val codecBadge: String = "",
    val isDownloaded: Boolean = false,
) {
    val subtitle: String
        get() {
            val cleanAlbum = album.trim()
            val redundantAlbum = cleanAlbum.isBlank() ||
                cleanAlbum.equals("Sur", ignoreCase = true) ||
                cleanAlbum.equals(title.trim(), ignoreCase = true) ||
                (title.length >= 10 && cleanAlbum.startsWith(title.take(10), ignoreCase = true))
            return when {
                artist.isNotBlank() && !redundantAlbum -> "$artist · $cleanAlbum"
                artist.isNotBlank() -> artist
                !redundantAlbum -> cleanAlbum
                isOnline -> "Online Stream"
                else -> ""
            }
        }
}

@Serializable
data class SurHistoryItem(
    val id: String,
    val title: String,
    val artist: String = "",
    val uri: String,
    val isOnline: Boolean = false,
    val pageUrl: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
    val codecBadge: String = "",
)

@Serializable
data class SurSavedTrack(
    val key: String,
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val uri: String = "",
    val isOnline: Boolean = false,
    val pageUrl: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
    val codecBadge: String = "",
    val isDownloaded: Boolean = false,
) {
    fun toTrack(): SurTrack = SurTrack(
        id = id,
        title = title,
        artist = artist,
        album = album,
        uri = uri,
        isOnline = isOnline,
        pageUrl = pageUrl,
        artworkUri = artworkUri,
        durationMs = durationMs,
        codecBadge = codecBadge,
        isDownloaded = isDownloaded,
    )
}

@Serializable
data class SurPlaylist(
    val id: String,
    val name: String,
    val tracks: List<SurSavedTrack> = emptyList(),
    val createdAtMs: Long = 0L,
)

@Serializable
data class SurPlayStat(
    val track: SurSavedTrack,
    val count: Int = 1,
    val lastPlayedMs: Long = 0L,
)

@Serializable
data class SurCollectionsData(
    val favorites: List<SurSavedTrack> = emptyList(),
    val playlists: List<SurPlaylist> = emptyList(),
    val playStats: Map<String, SurPlayStat> = emptyMap(),
)

data class SurPlaylistImport(
    val title: String,
    val uploader: String,
    val tracks: List<SurSearchResult>,
)

fun SurTrack.stableKey(): String {
    val url = pageUrl?.trim()?.lowercase(Locale.US)
    if (!url.isNullOrBlank()) return "url:$url"
    if (uri.isNotBlank()) return "uri:${uri.trim()}"
    return "id:${id.trim()}"
}

fun SurTrack.toSavedTrack(): SurSavedTrack = SurSavedTrack(
    key = stableKey(),
    id = id,
    title = title,
    artist = artist,
    album = album,
    uri = if (isOnline) "" else uri,
    isOnline = isOnline,
    pageUrl = pageUrl,
    artworkUri = artworkUri,
    durationMs = durationMs,
    codecBadge = codecBadge,
    isDownloaded = isDownloaded,
)

data class SurSearchResult(
    val title: String,
    val artist: String,
    val durationSecs: Long,
    val pageUrl: String,
    val thumbnailUrl: String? = null,
)

data class ResolvedAudio(
    val streamUrl: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val codecBadge: String,
    val mimeType: String,
    val fileExt: String,
    val related: List<SurSearchResult> = emptyList(),
    val loudnessDb: Float? = null,
    val bitrateKbps: Int = 0,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class LyricsResult(
    val synced: List<LyricLine> = emptyList(),
    val plain: String? = null,
) {
    val isEmpty: Boolean
        get() = synced.isEmpty() && plain.isNullOrBlank()
}

data class SleepTimerState(
    val active: Boolean = false,
    val endOfTrack: Boolean = false,
    val remainingMs: Long = 0L,
) {
    fun badgeLabel(): String = when {
        !active -> ""
        endOfTrack -> "End"
        else -> SurFormatters.formatTime(remainingMs)
    }
}

object SurFormatters {
    fun formatTime(ms: Long): String {
        val totalSecs = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSecs / 3600L
        val mins = (totalSecs % 3600L) / 60L
        val secs = totalSecs % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatSeconds(secs: Long): String = if (secs < 0L) "" else formatTime(secs * 1000L)

    fun codecFromName(name: String?): String {
        if (name.isNullOrBlank()) return ""
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "opus", "webm" -> "OPUS"
            "m4a", "mp4", "aac" -> "M4A"
            "flac" -> "FLAC"
            "mp3" -> "MP3"
            "ogg", "oga" -> "OGG"
            "wav" -> "WAV"
            "alac" -> "ALAC"
            "wv" -> "WV"
            "ape" -> "APE"
            else -> ext.take(5).uppercase(Locale.US)
        }
    }

    fun cleanTitleFromName(name: String): String {
        val base = name.substringAfterLast('/').substringBeforeLast('.')
        return base.replace('_', ' ').trim().ifBlank { name }
    }

    fun looksLikeUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val t = raw.trim().lowercase(Locale.US)
        return t.startsWith("https://") ||
            t.startsWith("http://") ||
            t.startsWith("youtube.com/") ||
            t.startsWith("www.youtube.com/") ||
            t.startsWith("m.youtube.com/") ||
            t.startsWith("music.youtube.com/") ||
            t.startsWith("youtu.be/")
    }

    fun extractFirstUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val match = Regex("""https?://\S+""").find(raw)
        if (match != null) return match.value.trimEnd('.', ',', ')', ']', '>', '"', '\'')
        val trimmed = raw.trim()
        return if (looksLikeUrl(trimmed)) "https://$trimmed" else null
    }

    fun looksLikePlaylistUrl(raw: String?): Boolean {
        val url = extractFirstUrl(raw)?.lowercase(Locale.US) ?: return false
        return (url.contains("youtube.com/playlist") || url.contains("music.youtube.com/playlist")) &&
            url.contains("list=")
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
        return cleaned.take(96).ifBlank { "Sur_Track" }
    }
}
