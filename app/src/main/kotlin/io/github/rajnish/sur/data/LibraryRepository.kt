package io.github.rajnish.sur.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurHistoryItem
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.ui.SurLocalArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class LibraryRepository(private val context: Context) {
    companion object {
        private val LOSSLESS_CODECS = setOf("FLAC", "WAV", "ALAC", "AIFF")
        // normalizedTitle -> Pair(contentUri, codecBadge) for instant O(1) local lossless priority!
        private val localLosslessIndex = ConcurrentHashMap<String, Pair<String, String>>()

        private fun normalizeKey(value: String): String =
            value.lowercase().replace(Regex("[^a-z0-9\\u0900-\\u097f]+"), " ").trim()
    }

    fun findLocalLosslessMatch(title: String): Pair<String, String>? {
        val key = normalizeKey(title)
        if (key.length < 3) return null
        val hit = localLosslessIndex[key] ?: return null
        return if (isLocalUriAccessible(hit.first)) hit else {
            localLosslessIndex.remove(key)
            null
        }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val historyFile: File
        get() = File(context.filesDir, "sur_history.json")
    private val savedMapFile: File
        get() = File(context.filesDir, "sur_saved_map.json")

    suspend fun loadDownloadedTracks(): List<SurTrack> = withContext(Dispatchers.IO) {
        queryMediaStoreAudio(onlySurDownloads = true)
    }

    suspend fun loadAllLocalAudio(): List<SurTrack> = withContext(Dispatchers.IO) {
        queryMediaStoreAudio(onlySurDownloads = false)
    }

    suspend fun loadSavedUrlMap(): Map<String, String> = withContext(Dispatchers.IO) {
        try {
            if (!savedMapFile.exists()) return@withContext emptyMap()
            val raw = json.decodeFromString<Map<String, String>>(savedMapFile.readText())
            // Keep only entries whose content URI or file is still accessible
            raw.filterValues { uriStr -> isLocalUriAccessible(uriStr) }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun recordSavedDownload(pageUrl: String, localUri: Uri): Map<String, String> =
        withContext(Dispatchers.IO) {
            val current = loadSavedUrlMap().toMutableMap()
            current[pageUrl] = localUri.toString()
            try {
                savedMapFile.writeText(json.encodeToString(current))
            } catch (_: Exception) {
                // Non-fatal
            }
            current
        }

    fun resolveOfflineUri(pageUrl: String): String? {
        return try {
            if (!savedMapFile.exists()) return null
            val raw = json.decodeFromString<Map<String, String>>(savedMapFile.readText())
            val candidate = raw[pageUrl] ?: return null
            if (isLocalUriAccessible(candidate)) candidate else null
        } catch (_: Exception) {
            null
        }
    }

    private fun isLocalUriAccessible(uriStr: String): Boolean {
        return try {
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file") {
                File(uri.path ?: return false).exists()
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun loadSavedUriToPageUrlSync(): Map<String, String> {
        return try {
            if (!savedMapFile.exists()) return emptyMap()
            val raw = json.decodeFromString<Map<String, String>>(savedMapFile.readText())
            raw.entries.associate { (pageUrl, localUri) -> localUri to pageUrl }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun queryMediaStoreAudio(onlySurDownloads: Boolean): List<SurTrack> {
        val result = mutableListOf<SurTrack>()
        val uriToPageUrl = loadSavedUriToPageUrlSync()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            pathCol,
        )

        val selection = if (onlySurDownloads) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            } else {
                "$pathCol LIKE ?"
            }
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 5000"
        }

        val selectionArgs = if (onlySurDownloads) arrayOf("%Music/Sur%") else null
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val relIdx = cursor.getColumnIndexOrThrow(pathCol)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val displayName = cursor.getString(nameIdx) ?: ""
                    val rawTitle = cursor.getString(titleIdx)?.trim().orEmpty()
                    val title = if (rawTitle.isNotBlank() && !rawTitle.equals("<unknown>", true)) {
                        rawTitle
                    } else {
                        SurFormatters.cleanTitleFromName(displayName)
                    }
                    val rawArtist = cursor.getString(artistIdx)?.trim().orEmpty()
                    val artist = if (rawArtist.equals("<unknown>", true)) "" else rawArtist
                    val rawAlbum = cursor.getString(albumIdx)?.trim().orEmpty()
                    val album = if (rawAlbum.equals("<unknown>", true)) "" else rawAlbum
                    val duration = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val relPath = cursor.getString(relIdx) ?: ""

                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val contentUriStr = contentUri.toString()
                    // Load embedded cover art directly from each file instead of Android's shared albumId cache.
                    val artUri = SurLocalArtwork.embeddedArtUriFor(contentUriStr)
                    val isSurDl = relPath.contains("Music/Sur", ignoreCase = true)
                    val linkedPageUrl = uriToPageUrl[contentUriStr]

                    val badge = SurFormatters.codecFromName(displayName)
                    if (badge in LOSSLESS_CODECS) {
                        val k = normalizeKey(title)
                        if (k.length >= 3) localLosslessIndex[k] = contentUriStr to badge
                    }

                    result.add(
                        SurTrack(
                            id = "local:$id",
                            title = title,
                            artist = artist,
                            album = album,
                            uri = contentUriStr,
                            isOnline = false,
                            pageUrl = linkedPageUrl,
                            artworkUri = artUri,
                            durationMs = duration,
                            codecBadge = badge,
                            isDownloaded = isSurDl || linkedPageUrl != null,
                        ),
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission not granted yet; MediaStore still returns own app-created files on API 29+.
        } catch (_: Exception) {
            // Keep UI resilient
        }
        return result
    }

    fun trackFromContentUri(uri: Uri): SurTrack {
        var displayName = uri.lastPathSegment ?: "Audio Track"
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val n = c.getString(idx)
                        if (!n.isNullOrBlank()) displayName = n
                    }
                }
            }
        } catch (_: Exception) {
            // Use URI segment fallback
        }
        val uriStr = uri.toString()
        return SurTrack(
            id = "uri:$uri",
            title = SurFormatters.cleanTitleFromName(displayName),
            artist = "",
            uri = uriStr,
            isOnline = false,
            artworkUri = SurLocalArtwork.embeddedArtUriFor(uriStr),
            codecBadge = SurFormatters.codecFromName(displayName),
        )
    }

    private fun normalizeMeta(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9\\u0900-\\u097f]+"), " ").trim()

    private fun isSameTrack(
        aTitle: String,
        aArtist: String,
        aPageUrl: String?,
        aUri: String,
        bTitle: String,
        bArtist: String,
        bPageUrl: String?,
        bUri: String,
    ): Boolean {
        if (aUri.isNotBlank() && aUri == bUri) return true
        if (!aPageUrl.isNullOrBlank() && aPageUrl == bPageUrl) return true
        val normATitle = normalizeMeta(aTitle)
        val normBTitle = normalizeMeta(bTitle)
        if (normATitle.isNotBlank() && normATitle == normBTitle) {
            val normAArtist = normalizeMeta(aArtist)
            val normBArtist = normalizeMeta(bArtist)
            if (normAArtist.isBlank() || normBArtist.isBlank() || normAArtist == normBArtist) {
                return true
            }
        }
        return false
    }

    private fun migrateAndDeduplicateHistory(
        raw: List<SurHistoryItem>,
        uriToPageUrl: Map<String, String>,
    ): List<SurHistoryItem> {
        val cleaned = mutableListOf<SurHistoryItem>()
        for (entry in raw) {
            val fixedArt = if (!entry.isOnline &&
                (entry.artworkUri.isNullOrBlank() || entry.artworkUri.startsWith("content://media/external/audio/albumart"))
            ) {
                SurLocalArtwork.embeddedArtUriFor(entry.uri)
            } else {
                entry.artworkUri
            }
            val fixedPageUrl = entry.pageUrl ?: uriToPageUrl[entry.uri]
            val candidate = entry.copy(artworkUri = fixedArt, pageUrl = fixedPageUrl)

            val dupIdx = cleaned.indexOfFirst { existing ->
                isSameTrack(
                    existing.title, existing.artist, existing.pageUrl, existing.uri,
                    candidate.title, candidate.artist, candidate.pageUrl, candidate.uri,
                )
            }
            if (dupIdx < 0) {
                cleaned.add(candidate)
            } else {
                // Keep the newer entry at dupIdx, preserving any pageUrl or valid art from the older duplicate
                val existing = cleaned[dupIdx]
                cleaned[dupIdx] = existing.copy(
                    pageUrl = existing.pageUrl ?: candidate.pageUrl,
                    artworkUri = existing.artworkUri ?: candidate.artworkUri,
                )
            }
        }
        return cleaned
    }

    suspend fun loadHistory(): List<SurHistoryItem> = withContext(Dispatchers.IO) {
        try {
            if (!historyFile.exists()) return@withContext emptyList()
            val raw = json.decodeFromString<List<SurHistoryItem>>(historyFile.readText())
            val cleaned = migrateAndDeduplicateHistory(raw, loadSavedUriToPageUrlSync())
            if (cleaned != raw) {
                try {
                    historyFile.writeText(json.encodeToString(cleaned))
                } catch (_: Exception) {
                    // Non-fatal
                }
            }
            cleaned
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun recordPlayed(track: SurTrack): List<SurHistoryItem> = withContext(Dispatchers.IO) {
        val uriToPageUrl = loadSavedUriToPageUrlSync()
        val current = loadHistory().toMutableList()
        val existingMatch = current.firstOrNull { item ->
            isSameTrack(
                item.title, item.artist, item.pageUrl, item.uri,
                track.title, track.artist, track.pageUrl, track.uri,
            )
        }
        current.removeAll { item ->
            isSameTrack(
                item.title, item.artist, item.pageUrl, item.uri,
                track.title, track.artist, track.pageUrl, track.uri,
            )
        }
        val effectivePageUrl = track.pageUrl ?: existingMatch?.pageUrl ?: uriToPageUrl[track.uri]
        val effectiveArt = if (!track.isOnline) {
            SurLocalArtwork.embeddedArtUriFor(track.uri)
        } else {
            track.artworkUri ?: existingMatch?.artworkUri
        }
        current.add(
            0,
            SurHistoryItem(
                id = track.id,
                title = track.title,
                artist = track.artist,
                uri = track.uri,
                isOnline = track.isOnline,
                pageUrl = effectivePageUrl,
                artworkUri = effectiveArt,
                durationMs = track.durationMs,
                codecBadge = track.codecBadge,
            ),
        )
        val trimmed = current.take(60)
        try {
            historyFile.writeText(json.encodeToString(trimmed))
        } catch (_: Exception) {
            // Non-fatal
        }
        trimmed
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        try {
            if (historyFile.exists()) historyFile.delete()
        } catch (_: Exception) {
            // Non-fatal
        }
    }
}
