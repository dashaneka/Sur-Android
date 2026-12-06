package io.github.rajnish.sur.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.ListenableFuture
import io.github.rajnish.sur.data.LibraryRepository
import io.github.rajnish.sur.data.LyricsRepository
import io.github.rajnish.sur.data.SurCollectionStore
import io.github.rajnish.sur.data.SurNowPlayingHandoff
import io.github.rajnish.sur.data.SurSyncServer
import io.github.rajnish.sur.data.SurSyncServerState
import io.github.rajnish.sur.data.SurUpdateUiState
import io.github.rajnish.sur.data.SurUpdater
import io.github.rajnish.sur.data.YouTubeRepository
import io.github.rajnish.sur.model.LyricsResult
import io.github.rajnish.sur.model.SleepTimerState
import io.github.rajnish.sur.model.SurCollectionsData
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurHistoryItem
import io.github.rajnish.sur.model.SurPlayStat
import io.github.rajnish.sur.model.SurPlaylist
import io.github.rajnish.sur.model.SurPlaylistImport
import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurSavedTrack
import io.github.rajnish.sur.model.SurSearchResult
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.playback.SurAudioConfig
import io.github.rajnish.sur.playback.SurAutoEqParser
import io.github.rajnish.sur.playback.SurCrossfeedMode
import io.github.rajnish.sur.playback.SurLiveSignalInfo
import io.github.rajnish.sur.playback.SurOutputRouteInfo
import io.github.rajnish.sur.playback.SurParametricFilter
import io.github.rajnish.sur.playback.SurPlaybackHub
import io.github.rajnish.sur.playback.SurPlaybackService
import io.github.rajnish.sur.playback.SurSoundProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val SurDefaultAccent = Color(0xFF927BFF)
val SurDefaultTint = Color(0xFF2B205C)

data class SurUiState(
    val currentTrack: SurTrack? = null,
    val isPlaying: Boolean = false,
    val isLoadingTrack: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: SurRepeatMode = SurRepeatMode.OFF,
    val radioEnabled: Boolean = true,
    val soundProfile: SurSoundProfile = SurSoundProfile.STUDIO,
    val audioConfig: SurAudioConfig = SurAudioConfig(),
    val signalInfo: SurLiveSignalInfo = SurLiveSignalInfo(),
    val outputRoute: SurOutputRouteInfo = SurOutputRouteInfo(),
    val currentBitrateKbps: Int = 0,
    val crossfadeSecs: Int = 0,
    val skipSilence: Boolean = false,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val queue: List<SurTrack> = emptyList(),
    val queuePosition: Int = -1,
    val accentColor: Color = SurDefaultAccent,
    val tintColor: Color = SurDefaultTint,
    val downloadedTracks: List<SurTrack> = emptyList(),
    val deviceTracks: List<SurTrack> = emptyList(),
    val historyItems: List<SurHistoryItem> = emptyList(),
    val favorites: List<SurSavedTrack> = emptyList(),
    val favoriteKeys: Set<String> = emptySet(),
    val playlists: List<SurPlaylist> = emptyList(),
    val mostPlayed: List<SurPlayStat> = emptyList(),
    val quickPicks: List<SurSavedTrack> = emptyList(),
    val searchQuery: String = "",
    val searchSuggestions: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val searchResults: List<SurSearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val isLoadingMoreSearch: Boolean = false,
    val hasMoreSearchResults: Boolean = false,
    val searchError: String? = null,
    val importedPlaylist: SurPlaylistImport? = null,
    val isImportingPlaylist: Boolean = false,
    val syncServerState: SurSyncServerState = SurSyncServerState(),
    val updateState: SurUpdateUiState = SurUpdateUiState(),
    val downloadProgress: Map<String, Float> = emptyMap(),
    val savedUrls: Set<String> = emptySet(),
    val lyrics: LyricsResult = LyricsResult(),
    val isLoadingLyrics: Boolean = false,
    val lyricsTrackId: String? = null,
    val hasAudioPermission: Boolean = false,
)

class SurViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val libraryRepo = LibraryRepository(appContext)
    private val collectionStore = SurCollectionStore(appContext)
    private val ytRepo = YouTubeRepository()
    private val lyricsRepo = LyricsRepository()

    val audioEnergy: StateFlow<Float> = SurPlaybackHub.audioEnergy

    private val syncServer: SurSyncServer by lazy {
        SurSyncServer(
            context = appContext,
            libraryRepo = libraryRepo,
            collectionStore = collectionStore,
            onDataMerged = { refreshLibrary() },
            onHandoffPlay = { handoff -> handleDesktopHandoff(handoff) },
            onSyncEvent = { msg ->
                _uiState.update { it.copy(syncServerState = it.syncServerState.copy(lastSyncMessage = msg)) }
                postMessage(msg)
            },
        )
    }

    private val _uiState = MutableStateFlow(SurUiState())
    val uiState: StateFlow<SurUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var paletteJob: Job? = null
    private var lyricsJob: Job? = null
    private var prewarmJob: Job? = null
    private var viewportWarmJob: Job? = null
    private var quickPicksJob: Job? = null
    private var suggestionJob: Job? = null
    private var loadMoreJob: Job? = null
    private var lastArtUri: String? = null
    private var lastTrackId: String? = null
    private var lastHistoryVersion: Int = -1
    private val touchedWarmUrls = java.util.Collections.synchronizedSet(HashSet<String>())

    private val searchPrefs by lazy {
        appContext.getSharedPreferences("sur_search_prefs", android.content.Context.MODE_PRIVATE)
    }

    init {
        _uiState.update {
            it.copy(
                recentSearches = loadRecentSearches(),
                updateState = SurUpdateUiState(currentVersion = SurUpdater.currentVersionName(appContext)),
            )
        }
        connectPlaybackService()
        observePlaybackHub()
        refreshLibrary()
        startPositionTicker()
        viewModelScope.launch(Dispatchers.IO) {
            YouTubeRepository.attachCacheDir(appContext.cacheDir)
            YouTubeRepository.prewarmNetwork()
        }
    }

    private fun connectPlaybackService() {
        val token = SessionToken(appContext, ComponentName(appContext, SurPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    future.get()
                } catch (_: Exception) {
                    // Service will reconnect when needed
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    private fun observePlaybackHub() {
        viewModelScope.launch {
            SurPlaybackHub.state.collectLatest { snap ->
                val curTrack = snap.currentTrack
                val artKey = "${curTrack?.id}|${curTrack?.artworkUri}"
                if (artKey != lastArtUri) {
                    lastArtUri = artKey
                    val seed = if (curTrack != null) "${curTrack.title}|${curTrack.artist}" else ""
                    extractPaletteFor(curTrack?.artworkUri, seed)
                }
                val tid = snap.currentTrack?.id
                if (tid != lastTrackId) {
                    lastTrackId = tid
                    _uiState.update { it.copy(lyrics = LyricsResult(), lyricsTrackId = null, isLoadingLyrics = false) }
                }
                if (snap.historyVersion != lastHistoryVersion) {
                    lastHistoryVersion = snap.historyVersion
                    val history = libraryRepo.loadHistory()
                    val collections = collectionStore.load()
                    _uiState.update { applyCollections(it.copy(historyItems = history), collections) }
                }
                _uiState.update {
                    it.copy(
                        currentTrack = snap.currentTrack,
                        isPlaying = snap.isPlaying,
                        isLoadingTrack = snap.isLoadingTrack,
                        positionMs = snap.positionMs,
                        bufferedPositionMs = snap.bufferedPositionMs,
                        durationMs = snap.durationMs,
                        shuffle = snap.shuffle,
                        repeat = snap.repeat,
                        radioEnabled = snap.radioEnabled,
                        soundProfile = snap.soundProfile,
                        audioConfig = snap.audioConfig,
                        signalInfo = snap.signalInfo,
                        outputRoute = snap.outputRoute,
                        currentBitrateKbps = snap.currentBitrateKbps,
                        crossfadeSecs = snap.crossfadeSecs,
                        skipSilence = snap.skipSilence,
                        sleepTimer = snap.sleepTimer,
                        queue = snap.queue,
                        queuePosition = snap.queuePosition,
                    )
                }
            }
        }
        viewModelScope.launch {
            SurPlaybackHub.events.collectLatest { msg ->
                _messages.tryEmit(msg)
            }
        }
    }

    private fun startPositionTicker() {
        viewModelScope.launch {
            while (isActive) {
                SurPlaybackHub.pollPosition()
                delay(260L)
            }
        }
    }

    fun onPermissionChanged(granted: Boolean) {
        _uiState.update { it.copy(hasAudioPermission = granted) }
        refreshLibrary()
    }

    private fun applyCollections(state: SurUiState, data: SurCollectionsData): SurUiState {
        val topPlayed = data.playStats.values
            .sortedByDescending { it.count * 1_000_000L + (it.lastPlayedMs / 1000L) }
            .take(30)
        return state.copy(
            favorites = data.favorites,
            favoriteKeys = data.favorites.map { it.key }.toSet(),
            playlists = data.playlists,
            mostPlayed = topPlayed,
        )
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            val downloaded = libraryRepo.loadDownloadedTracks()
            val device = libraryRepo.loadAllLocalAudio()
            val history = libraryRepo.loadHistory()
            val savedMap = libraryRepo.loadSavedUrlMap()
            val collections = collectionStore.load()
            val cachedPicks = collectionStore.loadQuickPicks()
            val initialPicks = buildLocalQuickPicks(cachedPicks, collections, history, downloaded)
            _uiState.update {
                applyCollections(
                    it.copy(
                        downloadedTracks = downloaded,
                        deviceTracks = device,
                        historyItems = history,
                        savedUrls = savedMap.keys,
                        quickPicks = initialPicks,
                    ),
                    collections,
                )
            }
            val slowNet = YouTubeRepository.isSlowConnection(appContext)
            // Speculatively pre-resolve + pre-buffer top 2 Quick Picks / recent online tracks for instant click-to-play!
            val warmCandidates = (
                initialPicks.asSequence().filter { it.isOnline && !it.pageUrl.isNullOrBlank() }.mapNotNull { it.pageUrl } +
                    history.asSequence().filter { it.isOnline && !it.pageUrl.isNullOrBlank() }.mapNotNull { it.pageUrl }
                )
                .filter { it !in savedMap }
                .distinct()
                .take(3)
                .toList()
            warmCandidates.forEachIndexed { idx, url ->
                viewModelScope.launch(Dispatchers.IO) {
                    val resolved = ytRepo.warmResolve(url, lowBandwidth = slowNet)
                    if (resolved != null && idx < 2 && !slowNet) {
                        SurPlaybackHub.prebufferAudioHead(url, resolved.streamUrl, resolved.codecBadge)
                    }
                }
            }
            // Refresh personalized zero-account Quick Picks discoveries in background
            refreshQuickPicksDiscovery(collections, history, downloaded, savedMap.keys)
        }
    }

    private fun buildLocalQuickPicks(
        cached: List<SurSavedTrack>,
        collections: SurCollectionsData,
        history: List<SurHistoryItem>,
        downloaded: List<SurTrack>,
    ): List<SurSavedTrack> {
        val out = LinkedHashMap<String, SurSavedTrack>()
        fun put(t: SurSavedTrack) {
            if (out.size < 14 && t.key !in out) out[t.key] = t
        }
        // Interleave cached fresh discoveries with local Jump-Back-In favorites & Most Played
        val topPlayed = collections.playStats.values
            .sortedByDescending { it.count * 1_000_000L + (it.lastPlayedMs / 1000L) }
            .map { it.track }
        val maxLen = maxOf(cached.size, topPlayed.size, collections.favorites.size)
        for (i in 0 until maxLen) {
            if (i < cached.size) put(cached[i])
            if (i < topPlayed.size) put(topPlayed[i])
            if (i < collections.favorites.size) put(collections.favorites[i])
        }
        history.forEach { h ->
            put(
                SurSavedTrack(
                    key = h.pageUrl?.lowercase()?.let { "url:$it" } ?: "id:${h.id}",
                    id = h.id,
                    title = h.title,
                    artist = h.artist,
                    uri = if (h.isOnline) "" else h.uri,
                    isOnline = h.isOnline,
                    pageUrl = h.pageUrl,
                    artworkUri = h.artworkUri,
                    durationMs = h.durationMs,
                    codecBadge = h.codecBadge,
                ),
            )
        }
        downloaded.take(6).forEach { d ->
            put(
                SurSavedTrack(
                    key = "uri:${d.uri}",
                    id = d.id,
                    title = d.title,
                    artist = d.artist,
                    album = d.album,
                    uri = d.uri,
                    isOnline = false,
                    pageUrl = d.pageUrl,
                    artworkUri = d.artworkUri,
                    durationMs = d.durationMs,
                    codecBadge = d.codecBadge,
                    isDownloaded = true,
                ),
            )
        }
        return out.values.toList()
    }

    private fun refreshQuickPicksDiscovery(
        collections: SurCollectionsData,
        history: List<SurHistoryItem>,
        downloaded: List<SurTrack>,
        savedUrls: Set<String>,
    ) {
        if (YouTubeRepository.isSlowConnection(appContext)) return
        val seedUrls = (
            collections.playStats.values
                .sortedByDescending { it.count }
                .mapNotNull { it.track.pageUrl } +
                collections.favorites.mapNotNull { it.pageUrl } +
                history.mapNotNull { it.pageUrl }
            )
            .filter { it.isNotBlank() }
            .distinct()
            .take(2)
        if (seedUrls.isEmpty()) return

        quickPicksJob?.cancel()
        quickPicksJob = viewModelScope.launch(Dispatchers.IO) {
            val discovered = mutableListOf<SurSavedTrack>()
            val seen = HashSet<String>(seedUrls.map { it.lowercase() })
            for (seed in seedUrls) {
                val related = ytRepo.fetchRelatedLazy(seed)
                for (r in related) {
                    val norm = r.pageUrl.lowercase()
                    if (seen.add(norm)) {
                        discovered.add(
                            SurSavedTrack(
                                key = "url:$norm",
                                id = "online:${r.pageUrl}",
                                title = r.title,
                                artist = r.artist,
                                uri = "",
                                isOnline = true,
                                pageUrl = r.pageUrl,
                                artworkUri = r.thumbnailUrl,
                                durationMs = r.durationSecs.coerceAtLeast(0L) * 1000L,
                            ),
                        )
                    }
                    if (discovered.size >= 10) break
                }
            }
            if (discovered.isNotEmpty()) {
                collectionStore.saveQuickPicks(discovered)
                val merged = buildLocalQuickPicks(discovered, collections, history, downloaded)
                _uiState.update { it.copy(quickPicks = merged) }
                // Pre-warm top 2 discovered Quick Picks for instant <35ms click-to-play!
                discovered.asSequence()
                    .filter { !it.pageUrl.isNullOrBlank() && it.pageUrl !in savedUrls }
                    .take(2)
                    .forEach { pick ->
                        val url = pick.pageUrl ?: return@forEach
                        launch {
                            val resolved = ytRepo.warmResolve(url, lowBandwidth = false)
                            if (resolved != null) {
                                SurPlaybackHub.prebufferAudioHead(url, resolved.streamUrl, resolved.codecBadge)
                            }
                        }
                    }
            }
        }
    }

    /**
     * Finger-down speculative pre-resolve + audio head pre-buffer: fires the millisecond a finger
     * touches down (~100ms BEFORE onClick fires!) anywhere in Search, Quick Picks, History, or Favorites.
     */
    fun prewarmOnTouch(pageUrl: String?) {
        if (pageUrl.isNullOrBlank()) return
        if (pageUrl in _uiState.value.savedUrls) return
        val slowNet = YouTubeRepository.isSlowConnection(appContext)
        val already = YouTubeRepository.peekCachedResolved(pageUrl, preferM4a = false, lowBandwidth = slowNet)
        if (already != null) {
            if (!slowNet) {
                SurPlaybackHub.prebufferAudioHead(pageUrl, already.streamUrl, already.codecBadge, 64L * 1024L)
            }
            return
        }
        if (touchedWarmUrls.size > 64) touchedWarmUrls.clear()
        if (!touchedWarmUrls.add(pageUrl)) return
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = ytRepo.warmResolve(pageUrl, lowBandwidth = slowNet)
            if (resolved != null && !slowNet) {
                SurPlaybackHub.prebufferAudioHead(pageUrl, resolved.streamUrl, resolved.codecBadge, 64L * 1024L)
            }
        }
    }

    /**
     * Rolling on-screen audio pre-buffer (TikTok/Reels style): whenever scrolling settles for 120ms,
     * resolves AND pre-buffers the first 64 KB (~4s Opus) of all 5 currently visible Search songs
     * into local SSD SimpleCache, while immediately cancelling off-screen pre-buffers!
     */
    fun prewarmVisibleSearchResults(pageUrls: List<String>) {
        if (pageUrls.isEmpty()) return
        val slowNet = YouTubeRepository.isSlowConnection(appContext)
        if (slowNet) return
        val saved = _uiState.value.savedUrls
        val targets = pageUrls.asSequence()
            .filter { it.isNotBlank() && it !in saved }
            .distinct()
            .take(5)
            .toList()
        if (targets.isEmpty()) return
        viewportWarmJob?.cancel()
        viewportWarmJob = viewModelScope.launch(Dispatchers.IO) {
            delay(120L)
            SurPlaybackHub.cancelStalePrebuffers(targets.toSet())
            targets.forEach { url ->
                launch {
                    val resolved = YouTubeRepository.peekCachedResolved(url, preferM4a = false, lowBandwidth = false)
                        ?: ytRepo.warmResolve(url, lowBandwidth = false)
                    if (resolved != null) {
                        SurPlaybackHub.prebufferAudioHead(
                            pageUrl = url,
                            streamUrl = resolved.streamUrl,
                            codecBadge = resolved.codecBadge,
                            bytes = 64L * 1024L,
                        )
                    }
                }
            }
        }
    }

    fun openExternalUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val tracks = uris.map { libraryRepo.trackFromContentUri(it) }
        playQueue(tracks, 0)
    }

    fun playQueue(tracks: List<SurTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val clamped = startIndex.coerceIn(0, tracks.lastIndex)
        // Frame-0 optimistic UI update so Mini-Player & active row react on the exact tap frame (<8ms!)
        _uiState.update { st ->
            st.copy(
                currentTrack = tracks[clamped],
                positionMs = 0L,
                durationMs = tracks[clamped].durationMs,
            )
        }
        if (SurPlaybackHub.service == null) {
            connectPlaybackService()
        }
        SurPlaybackHub.playQueue(tracks, clamped)
    }

    fun playHistoryItem(item: SurHistoryItem) {
        val allHistory = _uiState.value.historyItems
        val idx = allHistory.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val tracks = allHistory.map { h ->
            SurTrack(
                id = h.id,
                title = h.title,
                artist = h.artist,
                uri = if (h.isOnline) "" else h.uri,
                isOnline = h.isOnline,
                pageUrl = h.pageUrl,
                artworkUri = h.artworkUri,
                durationMs = h.durationMs,
                codecBadge = h.codecBadge,
            )
        }
        if (tracks.isNotEmpty()) {
            playQueue(tracks, idx)
        }
    }

    fun playSearchResult(result: SurSearchResult) {
        // Start only the tapped search result so YouTube Music Smart Radio (RDAMVM)
        // queues genuinely similar songs next instead of duplicate search results!
        val canonicalUrl = YouTubeRepository.canonicalizeVideoUrl(result.pageUrl)
        val track = SurTrack(
            id = "online:$canonicalUrl",
            title = result.title,
            artist = result.artist,
            uri = "",
            isOnline = true,
            pageUrl = canonicalUrl,
            artworkUri = result.thumbnailUrl,
            durationMs = (result.durationSecs.coerceAtLeast(0L)) * 1000L,
        )
        playQueue(listOf(track), 0)
    }

    fun addSearchResultToQueue(result: SurSearchResult) {
        val track = SurTrack(
            id = "online:${result.pageUrl}",
            title = result.title,
            artist = result.artist,
            uri = "",
            isOnline = true,
            pageUrl = result.pageUrl,
            artworkUri = result.thumbnailUrl,
            durationMs = (result.durationSecs.coerceAtLeast(0L)) * 1000L,
        )
        val startedNow = SurPlaybackHub.appendTrack(track)
        if (!startedNow) {
            postMessage("Added to Up Next: ${result.title}")
        }
    }

    fun playNextTrack(track: SurTrack) {
        if (SurPlaybackHub.service == null) connectPlaybackService()
        val startedNow = SurPlaybackHub.insertPlayNext(track)
        if (!startedNow) {
            postMessage("Playing next: ${track.title}")
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        SurPlaybackHub.moveQueueItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        SurPlaybackHub.removeQueueItem(index)
    }

    fun jumpToQueueIndex(index: Int) { SurPlaybackHub.jumpTo(index) }
    fun togglePlayPause() { SurPlaybackHub.togglePlayPause() }
    fun seekTo(ms: Long) { SurPlaybackHub.seekTo(ms) }
    fun seekBy(deltaMs: Long) { SurPlaybackHub.seekBy(deltaMs) }
    fun skipNext() { SurPlaybackHub.skipNext() }
    fun skipPrevious() { SurPlaybackHub.skipPrevious() }
    fun toggleRadio() { ensureAudioService(); SurPlaybackHub.toggleRadio() }
    private fun ensureAudioService() {
        if (SurPlaybackHub.service == null) connectPlaybackService()
    }

    fun cycleSoundProfile() { ensureAudioService(); SurPlaybackHub.cycleSoundProfile() }
    fun setSoundProfile(profile: SurSoundProfile) { ensureAudioService(); SurPlaybackHub.setSoundProfile(profile) }
    fun setCustomEqBand(index: Int, gainDb: Float) { ensureAudioService(); SurPlaybackHub.setCustomEqBand(index, gainDb) }
    fun applyHeadphonePreset(
        name: String,
        bandsDb: List<Float>,
        parametricFilters: List<SurParametricFilter> = emptyList(),
        preampDb: Float = 0f,
    ) {
        ensureAudioService()
        SurPlaybackHub.applyHeadphonePreset(name, bandsDb, parametricFilters, preampDb)
    }
    fun resetCustomEq() { ensureAudioService(); SurPlaybackHub.resetCustomEq() }
    fun importAutoEqText(name: String, rawText: String): Boolean {
        val parsed = SurAutoEqParser.parseDetailed(rawText) ?: run {
            postMessage("Paste a valid AutoEQ / Wavelet / Peace EQ preset")
            return false
        }
        val cleanName = name.trim().ifBlank { "Imported AutoEQ" }
        ensureAudioService()
        SurPlaybackHub.applyHeadphonePreset(cleanName, parsed.bandsDb, parsed.parametricFilters, parsed.preampDb)
        return true
    }
    fun setStereoWidth(width: Float) { ensureAudioService(); SurPlaybackHub.setStereoWidth(width) }
    fun setCrossfeedMode(mode: SurCrossfeedMode) { ensureAudioService(); SurPlaybackHub.setCrossfeedMode(mode) }
    fun toggleLoudnessNorm() { ensureAudioService(); SurPlaybackHub.toggleLoudnessNorm() }
    fun toggleBitPerfectUsb() { ensureAudioService(); SurPlaybackHub.toggleBitPerfectUsb() }
    fun toggleAnalogWarmth() { ensureAudioService(); SurPlaybackHub.toggleAnalogWarmth() }
    fun cycleCrossfade() { ensureAudioService(); SurPlaybackHub.cycleCrossfade() }
    fun toggleSkipSilence() { ensureAudioService(); SurPlaybackHub.toggleSkipSilence() }
    fun setSleepTimerMinutes(minutes: Int) { ensureAudioService(); SurPlaybackHub.setSleepTimerMinutes(minutes) }
    fun setSleepTimerEndOfTrack() { ensureAudioService(); SurPlaybackHub.setSleepTimerEndOfTrack() }
    fun cancelSleepTimer() { ensureAudioService(); SurPlaybackHub.cancelSleepTimer() }

    fun toggleFavorite(track: SurTrack) {
        viewModelScope.launch {
            val (updated, added) = collectionStore.toggleFavorite(track)
            _uiState.update { applyCollections(it, updated) }
            postMessage(if (added) "Added to Favorites" else "Removed from Favorites")
        }
    }

    fun createPlaylist(name: String, initialTracks: List<SurTrack> = emptyList()) {
        viewModelScope.launch {
            val (updated, pl) = collectionStore.createPlaylist(name, initialTracks)
            _uiState.update { applyCollections(it, updated) }
            postMessage("Created playlist: ${pl.name}")
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            val updated = collectionStore.deletePlaylist(playlistId)
            _uiState.update { applyCollections(it, updated) }
            postMessage("Deleted playlist")
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: SurTrack) {
        viewModelScope.launch {
            val (updated, added) = collectionStore.addTrackToPlaylist(playlistId, track)
            _uiState.update { applyCollections(it, updated) }
            postMessage(if (added) "Added to playlist" else "Already in playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackKey: String) {
        viewModelScope.launch {
            val updated = collectionStore.removeTrackFromPlaylist(playlistId, trackKey)
            _uiState.update { applyCollections(it, updated) }
        }
    }

    fun handleSharedUrl(rawText: String) {
        val url = SurFormatters.extractFirstUrl(rawText) ?: return
        if (SurFormatters.looksLikePlaylistUrl(url)) {
            importPlaylistUrl(url)
        } else {
            val canonicalUrl = YouTubeRepository.canonicalizeVideoUrl(url)
            postMessage("Opening shared link in Sur...")
            viewModelScope.launch {
                try {
                    val hits = ytRepo.search(canonicalUrl)
                    val first = hits.firstOrNull()
                    if (first != null) {
                        val track = SurTrack(
                            id = "online:${first.pageUrl}",
                            title = first.title,
                            artist = first.artist,
                            uri = "",
                            isOnline = true,
                            pageUrl = first.pageUrl,
                            artworkUri = first.thumbnailUrl,
                            durationMs = (first.durationSecs.coerceAtLeast(0L)) * 1000L,
                        )
                        playQueue(listOf(track), 0)
                    } else {
                        postMessage("Could not load shared link")
                    }
                } catch (e: Exception) {
                    postMessage("Shared link error: ${e.message ?: "failed"}")
                }
            }
        }
    }

    fun importPlaylistUrl(url: String) {
        _uiState.update { it.copy(isImportingPlaylist = true, importedPlaylist = null) }
        postMessage("Loading YouTube playlist...")
        viewModelScope.launch {
            try {
                val imported = ytRepo.extractPlaylist(url)
                _uiState.update { it.copy(isImportingPlaylist = false, importedPlaylist = imported) }
                if (imported.tracks.isEmpty()) {
                    postMessage("No playable tracks found in playlist")
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isImportingPlaylist = false, importedPlaylist = null) }
                postMessage("Playlist import failed: ${e.message ?: "error"}")
            }
        }
    }

    fun dismissImportedPlaylist() {
        _uiState.update { it.copy(importedPlaylist = null, isImportingPlaylist = false) }
    }

    fun playImportedPlaylist(shuffle: Boolean = false) {
        val imp = _uiState.value.importedPlaylist ?: return
        val tracks = imp.tracks.map { r ->
            SurTrack(
                id = "online:${r.pageUrl}",
                title = r.title,
                artist = r.artist,
                uri = "",
                isOnline = true,
                pageUrl = r.pageUrl,
                artworkUri = r.thumbnailUrl,
                durationMs = (r.durationSecs.coerceAtLeast(0L)) * 1000L,
            )
        }
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        playQueue(ordered, 0)
        dismissImportedPlaylist()
    }

    fun saveImportedPlaylist() {
        val imp = _uiState.value.importedPlaylist ?: return
        val tracks = imp.tracks.map { r ->
            SurTrack(
                id = "online:${r.pageUrl}",
                title = r.title,
                artist = r.artist,
                uri = "",
                isOnline = true,
                pageUrl = r.pageUrl,
                artworkUri = r.thumbnailUrl,
                durationMs = (r.durationSecs.coerceAtLeast(0L)) * 1000L,
            )
        }
        createPlaylist(imp.title, tracks)
        dismissImportedPlaylist()
    }

    fun downloadImportedPlaylist() {
        val imp = _uiState.value.importedPlaylist ?: return
        val saved = _uiState.value.savedUrls
        val toDownload = imp.tracks.filter { it.pageUrl !in saved }.take(25)
        if (toDownload.isEmpty()) {
            postMessage("All tracks already saved offline!")
            dismissImportedPlaylist()
            return
        }
        postMessage("Downloading ${toDownload.size} tracks to Music/Sur...")
        dismissImportedPlaylist()
        viewModelScope.launch {
            for (item in toDownload) {
                downloadOnline(item.pageUrl, item.title)
            }
        }
    }

    fun toggleSyncServer() {
        val running = _uiState.value.syncServerState.running
        if (running) {
            syncServer.stop()
            _uiState.update { it.copy(syncServerState = SurSyncServerState()) }
            postMessage("Desktop sync server stopped")
        } else {
            val state = syncServer.start(viewModelScope)
            _uiState.update { it.copy(syncServerState = state) }
            postMessage("Sync ready at ${state.url} (PIN ${state.pin})")
        }
    }

    private fun handleDesktopHandoff(handoff: SurNowPlayingHandoff) {
        val url = handoff.pageUrl ?: return
        viewModelScope.launch(Dispatchers.Main) {
            val track = SurTrack(
                id = "online:$url",
                title = handoff.title,
                artist = handoff.artist,
                uri = "",
                isOnline = true,
                pageUrl = url,
                artworkUri = handoff.artworkUri,
                durationMs = handoff.durationMs,
            )
            playQueue(listOf(track), 0)
            if (handoff.positionMs > 2000L) {
                delay(1200L)
                seekTo(handoff.positionMs)
            }
        }
    }

    fun toggleShuffle() {
        val on = SurPlaybackHub.toggleShuffle()
        postMessage(if (on) "Shuffle on" else "Shuffle off")
    }

    fun cycleRepeat() {
        val mode = SurPlaybackHub.cycleRepeat()
        postMessage(mode.label())
    }

    fun loadLyricsForCurrent() {
        val track = _uiState.value.currentTrack ?: return
        if (_uiState.value.lyricsTrackId == track.id && !_uiState.value.isLoadingLyrics) return
        lyricsJob?.cancel()
        _uiState.update { it.copy(isLoadingLyrics = true, lyrics = LyricsResult(), lyricsTrackId = track.id) }
        lyricsJob = viewModelScope.launch {
            val res = lyricsRepo.fetchLyrics(track.title, track.artist, _uiState.value.durationMs)
            _uiState.update { st ->
                if (st.currentTrack?.id == track.id) {
                    st.copy(lyrics = res, isLoadingLyrics = false, lyricsTrackId = track.id)
                } else {
                    st
                }
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepo.clearHistory()
            _uiState.update { it.copy(historyItems = emptyList()) }
            postMessage("Cleared playback history")
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        suggestionJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2 || SurFormatters.looksLikeUrl(trimmed)) {
            _uiState.update { it.copy(searchSuggestions = emptyList()) }
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(150L)
            val list = ytRepo.fetchSuggestions(trimmed)
            _uiState.update { cur ->
                if (cur.searchQuery.trim() == trimmed) cur.copy(searchSuggestions = list) else cur
            }
            // Speculatively pre-search the #1 YouTube suggestion so tapping it renders in 0ms!
            val topSuggestion = list.firstOrNull()
            if (topSuggestion != null && !YouTubeRepository.isSlowConnection(appContext)) {
                launch(Dispatchers.IO) {
                    ytRepo.prefetchSearch(topSuggestion)
                }
            }
        }
    }

    fun clearSearchSuggestions() {
        suggestionJob?.cancel()
        _uiState.update { it.copy(searchSuggestions = emptyList()) }
    }

    fun selectSearchSuggestion(suggestion: String) {
        suggestionJob?.cancel()
        _uiState.update { it.copy(searchQuery = suggestion, searchSuggestions = emptyList()) }
        runOnlineSearch(suggestion)
    }

    fun fillSearchSuggestion(suggestion: String) {
        onSearchQueryChanged(suggestion)
    }

    fun runOnlineSearch(explicitQuery: String? = null) {
        val q = (explicitQuery ?: _uiState.value.searchQuery).trim()
        if (q.isEmpty()) return
        suggestionJob?.cancel()
        loadMoreJob?.cancel()
        if (SurFormatters.looksLikePlaylistUrl(q)) {
            _uiState.update { it.copy(searchSuggestions = emptyList()) }
            importPlaylistUrl(q)
            return
        }
        if (!SurFormatters.looksLikeUrl(q)) {
            recordRecentSearch(q)
        }
        _uiState.update {
            it.copy(
                searchQuery = q,
                searchSuggestions = emptyList(),
                isSearching = true,
                isLoadingMoreSearch = false,
                hasMoreSearchResults = false,
                searchError = null,
            )
        }
        viewModelScope.launch {
            try {
                val (results, hasMore) = ytRepo.searchPaginated(q)
                _uiState.update {
                    it.copy(
                        searchResults = results,
                        isSearching = false,
                        hasMoreSearchResults = hasMore,
                        searchError = if (results.isEmpty()) "No results found" else null,
                    )
                }
                // Immediately warm-resolve top 8 results (~200ms parallel via InnerTube) AND pre-buffer
                // the first 128 KB (~8s Opus) of the top 5 into SSD SimpleCache for <35ms instant tap-to-play!
                prewarmJob?.cancel()
                val slowNet = YouTubeRepository.isSlowConnection(appContext)
                val saved = _uiState.value.savedUrls
                prewarmJob = viewModelScope.launch(Dispatchers.IO) {
                    results.asSequence()
                        .filter { it.pageUrl !in saved }
                        .take(8)
                        .forEachIndexed { idx, hit ->
                            launch {
                                val resolved = ytRepo.warmResolve(hit.pageUrl, lowBandwidth = slowNet)
                                if (resolved != null && idx < 5 && !slowNet) {
                                    SurPlaybackHub.prebufferAudioHead(
                                        pageUrl = hit.pageUrl,
                                        streamUrl = resolved.streamUrl,
                                        codecBadge = resolved.codecBadge,
                                    )
                                }
                            }
                        }
                }
                // Silently fetch Page 2 right after Page 1 renders so 35+ results are already waiting!
                if (hasMore && results.size < 25) {
                    loadMoreSearchResults()
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        hasMoreSearchResults = false,
                        searchError = e.message ?: "Search failed",
                    )
                }
            }
        }
    }

    private fun loadRecentSearches(): List<String> {
        val raw = searchPrefs.getString("recent_queries", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split('\u001F').map { it.trim() }.filter { it.isNotEmpty() }.take(8)
    }

    private fun saveRecentSearches(items: List<String>) {
        val clean = items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8)
        searchPrefs.edit().putString("recent_queries", clean.joinToString("\u001F")).apply()
        _uiState.update { it.copy(recentSearches = clean) }
    }

    private fun recordRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val updated = listOf(clean) + _uiState.value.recentSearches.filterNot { it.equals(clean, ignoreCase = true) }
        saveRecentSearches(updated)
    }

    fun removeRecentSearch(query: String) {
        saveRecentSearches(_uiState.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) })
    }

    fun clearRecentSearches() {
        saveRecentSearches(emptyList())
    }

    fun checkForAppUpdate() {
        if (_uiState.value.updateState.isChecking || _uiState.value.updateState.isDownloading) return
        val current = SurUpdater.currentVersionName(appContext)
        _uiState.update {
            it.copy(
                updateState = it.updateState.copy(
                    currentVersion = current,
                    isChecking = true,
                    error = null,
                    statusMessage = "Checking GitHub Releases…",
                ),
            )
        }
        viewModelScope.launch {
            try {
                val info = SurUpdater.checkForUpdate(appContext)
                _uiState.update {
                    it.copy(
                        updateState = SurUpdateUiState(
                            currentVersion = current,
                            isChecking = false,
                            info = info,
                            statusMessage = if (info.isUpdateAvailable) {
                                "Update available: v${info.latestVersion}"
                            } else {
                                "You're up to date (v$current)"
                            },
                        ),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            isChecking = false,
                            statusMessage = null,
                            error = e.message ?: "Unable to check for updates",
                        ),
                    )
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _uiState.value.updateState.info ?: return
        val apkUrl = info.apkUrl
        if (apkUrl.isNullOrBlank()) {
            postMessage("No APK asset attached to v${info.latestVersion}")
            return
        }
        if (_uiState.value.updateState.isDownloading) return
        _uiState.update {
            it.copy(
                updateState = it.updateState.copy(
                    isDownloading = true,
                    downloadProgress = 0.02f,
                    error = null,
                    statusMessage = "Downloading Sur v${info.latestVersion}…",
                ),
            )
        }
        viewModelScope.launch {
            try {
                val apkFile = SurUpdater.downloadApk(
                    context = appContext,
                    apkUrl = apkUrl,
                    onProgress = { pct ->
                        _uiState.update { st ->
                            st.copy(updateState = st.updateState.copy(downloadProgress = pct))
                        }
                    },
                )
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            statusMessage = "Opening Android installer…",
                        ),
                    )
                }
                SurUpdater.launchInstaller(appContext, apkFile)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            isDownloading = false,
                            downloadProgress = 0f,
                            statusMessage = null,
                            error = e.message ?: "Update download failed",
                        ),
                    )
                }
            }
        }
    }

    fun clearAppCache() {
        viewModelScope.launch(Dispatchers.IO) {
            SurLocalArtwork.trimMemory()
            var freedBytes = 0L
            listOf("sur_art_cache", "updates").forEach { name ->
                val dir = java.io.File(appContext.cacheDir, name)
                if (dir.exists()) {
                    dir.walkBottomUp().forEach { f ->
                        if (f.isFile) freedBytes += f.length()
                        f.delete()
                    }
                }
            }
            val mb = String.format(java.util.Locale.US, "%.1f MB", freedBytes / (1024.0 * 1024.0))
            postMessage("Cleared image & update cache ($mb freed)")
        }
    }

    fun loadMoreSearchResults() {
        val st = _uiState.value
        if (st.isSearching || st.isLoadingMoreSearch || !st.hasMoreSearchResults) return
        _uiState.update { it.copy(isLoadingMoreSearch = true) }
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            val (more, hasMore) = ytRepo.loadMoreSearchResults()
            _uiState.update { cur ->
                val existingUrls = cur.searchResults.asSequence().map { it.pageUrl }.toHashSet()
                val unique = more.filter { it.pageUrl !in existingUrls }
                cur.copy(
                    searchResults = cur.searchResults + unique,
                    isLoadingMoreSearch = false,
                    hasMoreSearchResults = hasMore && unique.isNotEmpty(),
                )
            }
        }
    }

    fun downloadOnline(pageUrl: String, titleHint: String) {
        val st = _uiState.value
        if (pageUrl in st.downloadProgress || pageUrl in st.savedUrls) return
        _uiState.update { it.copy(downloadProgress = it.downloadProgress + (pageUrl to 0.01f)) }
        postMessage("Saving best audio + cover art: $titleHint")

        viewModelScope.launch {
            try {
                val (savedUri, fileName) = ytRepo.downloadBestAudio(
                    context = appContext,
                    pageUrl = pageUrl,
                    titleHint = titleHint,
                    onProgress = { pct ->
                        _uiState.update { cur ->
                            cur.copy(downloadProgress = cur.downloadProgress + (pageUrl to pct))
                        }
                    },
                )
                val updatedMap = libraryRepo.recordSavedDownload(pageUrl, savedUri)
                _uiState.update {
                    it.copy(
                        downloadProgress = it.downloadProgress - pageUrl,
                        savedUrls = updatedMap.keys,
                    )
                }
                refreshLibrary()
                postMessage("Saved to Music/Sur: $fileName")
            } catch (e: Exception) {
                _uiState.update { it.copy(downloadProgress = it.downloadProgress - pageUrl) }
                postMessage("Download failed: ${e.message ?: "error"}")
            }
        }
    }

    private fun extractPaletteFor(artworkUri: String?, trackSeed: String) {
        paletteJob?.cancel()
        paletteJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val bmp: Bitmap? = if (!artworkUri.isNullOrBlank()) {
                    val loader = SurLocalArtwork.imageLoader(appContext)
                    val req = ImageRequest.Builder(appContext)
                        .data(artworkUri)
                        .size(160)
                        .allowHardware(false)
                        .build()
                    val res = loader.execute(req)
                    (res as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                } else {
                    null
                } ?: SurLocalArtwork.heroBitmap(appContext)
                if (bmp != null) {
                    val palette = Palette.from(bmp).generate()
                    val rawAccent = palette.getVibrantColor(
                        palette.getLightVibrantColor(
                            palette.getDominantColor(0xFF927BFF.toInt()),
                        ),
                    )
                    val rawTint = palette.getDarkVibrantColor(
                        palette.getDarkMutedColor(
                            palette.getDominantColor(0xFF2B205C.toInt()),
                        ),
                    )
                    val accentInt = brightenForDarkUi(rawAccent)
                    val tintInt = darkenForBackdrop(rawTint)
                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                accentColor = Color(accentInt),
                                tintColor = Color(tintInt),
                            )
                        }
                    }
                } else if (trackSeed.isNotBlank()) {
                    val vinyl = SurLocalArtwork.paletteForTrack(trackSeed)
                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            it.copy(
                                accentColor = vinyl.ink,
                                tintColor = vinyl.backdropTint,
                            )
                        }
                    }
                } else {
                    _uiState.update { it.copy(accentColor = SurDefaultAccent, tintColor = SurDefaultTint) }
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(accentColor = SurDefaultAccent, tintColor = SurDefaultTint) }
            }
        }
    }

    private fun brightenForDarkUi(colorInt: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(colorInt, hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.90f)
        hsl[2] = hsl[2].coerceIn(0.62f, 0.78f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun darkenForBackdrop(colorInt: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(colorInt, hsl)
        hsl[1] = hsl[1].coerceIn(0.30f, 0.75f)
        hsl[2] = hsl[2].coerceIn(0.18f, 0.30f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun postMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    override fun onCleared() {
        syncServer.stop()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
