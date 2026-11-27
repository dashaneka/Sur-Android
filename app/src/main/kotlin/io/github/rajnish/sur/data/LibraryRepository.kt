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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

class LibraryRepository(private val context: Context) {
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

    private fun queryMediaStoreAudio(onlySurDownloads: Boolean): List<SurTrack> {
        val result = mutableListOf<SurTrack>()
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
                val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val relIdx = cursor.getColumnIndexOrThrow(pathCol)

                val albumArtBase = Uri.parse("content://media/external/audio/albumart")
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
                    val albumId = cursor.getLong(albumIdIdx)
                    val duration = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val relPath = cursor.getString(relIdx) ?: ""

                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBase, albumId).toString()
                    } else {
                        null
                    }
                    val isSurDl = relPath.contains("Music/Sur", ignoreCase = true)

                    result.add(
                        SurTrack(
                            id = "local:$id",
                            title = title,
                            artist = artist,
                            album = album,
                            uri = contentUri.toString(),
                            isOnline = false,
                            artworkUri = artUri,
                            durationMs = duration,
                            codecBadge = SurFormatters.codecFromName(displayName),
                            isDownloaded = isSurDl,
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
        return SurTrack(
            id = "uri:$uri",
            title = SurFormatters.cleanTitleFromName(displayName),
            artist = "",
            uri = uri.toString(),
            isOnline = false,
            codecBadge = SurFormatters.codecFromName(displayName),
        )
    }

    suspend fun loadHistory(): List<SurHistoryItem> = withContext(Dispatchers.IO) {
        try {
            if (!historyFile.exists()) return@withContext emptyList()
            json.decodeFromString<List<SurHistoryItem>>(historyFile.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun recordPlayed(track: SurTrack): List<SurHistoryItem> = withContext(Dispatchers.IO) {
        val current = loadHistory().toMutableList()
        val key = if (track.isOnline) track.pageUrl ?: track.uri else track.uri
        current.removeAll { item ->
            val itemKey = if (item.isOnline) item.pageUrl ?: item.uri else item.uri
            itemKey == key
        }
        current.add(
            0,
            SurHistoryItem(
                id = track.id,
                title = track.title,
                artist = track.artist,
                uri = track.uri,
                isOnline = track.isOnline,
                pageUrl = track.pageUrl,
                artworkUri = track.artworkUri,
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
