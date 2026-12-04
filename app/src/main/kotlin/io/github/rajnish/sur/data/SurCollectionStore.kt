package io.github.rajnish.sur.data

import android.content.Context
import io.github.rajnish.sur.model.SurCollectionsData
import io.github.rajnish.sur.model.SurPlayStat
import io.github.rajnish.sur.model.SurPlaylist
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.model.stableKey
import io.github.rajnish.sur.model.toSavedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class SurCollectionStore(context: Context) {
    private val storeFile = File(context.applicationContext.filesDir, "sur_collections.json")
    private val quickPicksFile = File(context.applicationContext.filesDir, "sur_quick_picks.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    suspend fun loadQuickPicks(): List<io.github.rajnish.sur.model.SurSavedTrack> = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            if (!quickPicksFile.exists()) return@synchronized emptyList()
            try {
                json.decodeFromString<List<io.github.rajnish.sur.model.SurSavedTrack>>(quickPicksFile.readText())
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    suspend fun saveQuickPicks(picks: List<io.github.rajnish.sur.model.SurSavedTrack>) = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            try {
                val tmp = File(quickPicksFile.parentFile, "${quickPicksFile.name}.tmp")
                tmp.writeText(json.encodeToString(picks.take(16)))
                if (!tmp.renameTo(quickPicksFile)) {
                    quickPicksFile.writeText(tmp.readText())
                    tmp.delete()
                }
            } catch (_: Exception) {
                // Best-effort cache
            }
        }
    }

    suspend fun load(): SurCollectionsData = withContext(Dispatchers.IO) {
        loadSync()
    }

    fun loadSync(): SurCollectionsData = synchronized(LOCK) {
        if (!storeFile.exists()) return@synchronized SurCollectionsData()
        try {
            json.decodeFromString<SurCollectionsData>(storeFile.readText())
        } catch (_: Exception) {
            SurCollectionsData()
        }
    }

    private fun saveSync(data: SurCollectionsData) = synchronized(LOCK) {
        try {
            val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
            tmp.writeText(json.encodeToString(data))
            if (!tmp.renameTo(storeFile)) {
                storeFile.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort local persistence
        }
    }

    suspend fun toggleFavorite(track: SurTrack): Pair<SurCollectionsData, Boolean> = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            val cur = loadSync()
            val key = track.stableKey()
            val exists = cur.favorites.any { it.key == key }
            val updatedFavs = if (exists) {
                cur.favorites.filterNot { it.key == key }
            } else {
                listOf(track.toSavedTrack()) + cur.favorites
            }
            val next = cur.copy(favorites = updatedFavs)
            saveSync(next)
            next to !exists
        }
    }

    suspend fun createPlaylist(name: String, initialTracks: List<SurTrack> = emptyList()): Pair<SurCollectionsData, SurPlaylist> =
        withContext(Dispatchers.IO) {
            synchronized(LOCK) {
                val cur = loadSync()
                val cleanName = name.trim().ifBlank { "My Playlist" }
                val pl = SurPlaylist(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    tracks = initialTracks.map { it.toSavedTrack() }.distinctBy { it.key },
                    createdAtMs = System.currentTimeMillis(),
                )
                val next = cur.copy(playlists = listOf(pl) + cur.playlists)
                saveSync(next)
                next to pl
            }
        }

    suspend fun deletePlaylist(playlistId: String): SurCollectionsData = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            val cur = loadSync()
            val next = cur.copy(playlists = cur.playlists.filterNot { it.id == playlistId })
            saveSync(next)
            next
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: SurTrack): Pair<SurCollectionsData, Boolean> =
        withContext(Dispatchers.IO) {
            synchronized(LOCK) {
                val cur = loadSync()
                val saved = track.toSavedTrack()
                var added = false
                val updated = cur.playlists.map { pl ->
                    if (pl.id == playlistId) {
                        if (pl.tracks.none { it.key == saved.key }) {
                            added = true
                            pl.copy(tracks = pl.tracks + saved)
                        } else {
                            pl
                        }
                    } else {
                        pl
                    }
                }
                val next = cur.copy(playlists = updated)
                saveSync(next)
                next to added
            }
        }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackKey: String): SurCollectionsData =
        withContext(Dispatchers.IO) {
            synchronized(LOCK) {
                val cur = loadSync()
                val updated = cur.playlists.map { pl ->
                    if (pl.id == playlistId) {
                        pl.copy(tracks = pl.tracks.filterNot { it.key == trackKey })
                    } else {
                        pl
                    }
                }
                val next = cur.copy(playlists = updated)
                saveSync(next)
                next
            }
        }

    suspend fun recordPlay(track: SurTrack): SurCollectionsData = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            val cur = loadSync()
            val key = track.stableKey()
            val existing = cur.playStats[key]
            val updatedStat = SurPlayStat(
                track = track.toSavedTrack(),
                count = (existing?.count ?: 0) + 1,
                lastPlayedMs = System.currentTimeMillis(),
            )
            // Keep top 120 most-played/recent entries so JSON stays tiny (<25 KB)
            val merged = (cur.playStats + (key to updatedStat))
                .entries
                .sortedByDescending { it.value.count * 1_000_000L + (it.value.lastPlayedMs / 1000L) }
                .take(120)
                .associate { it.key to it.value }
            val next = cur.copy(playStats = merged)
            saveSync(next)
            next
        }
    }

    suspend fun mergeIncoming(incoming: SurCollectionsData): SurCollectionsData = withContext(Dispatchers.IO) {
        synchronized(LOCK) {
            val cur = loadSync()
            val mergedFavs = (cur.favorites + incoming.favorites).distinctBy { it.key }
            val playlistsByName = cur.playlists.associateBy { it.name.lowercase() }.toMutableMap()
            for (inPl in incoming.playlists) {
                val existing = playlistsByName[inPl.name.lowercase()]
                if (existing == null) {
                    playlistsByName[inPl.name.lowercase()] = inPl
                } else {
                    playlistsByName[inPl.name.lowercase()] = existing.copy(
                        tracks = (existing.tracks + inPl.tracks).distinctBy { it.key },
                    )
                }
            }
            val mergedStats = cur.playStats.toMutableMap()
            for ((k, inStat) in incoming.playStats) {
                val ex = mergedStats[k]
                if (ex == null) {
                    mergedStats[k] = inStat
                } else {
                    mergedStats[k] = ex.copy(
                        count = maxOf(ex.count, inStat.count),
                        lastPlayedMs = maxOf(ex.lastPlayedMs, inStat.lastPlayedMs),
                    )
                }
            }
            val next = SurCollectionsData(
                favorites = mergedFavs,
                playlists = playlistsByName.values.sortedByDescending { it.createdAtMs },
                playStats = mergedStats,
            )
            saveSync(next)
            next
        }
    }

    companion object {
        private val LOCK = Any()
    }
}
