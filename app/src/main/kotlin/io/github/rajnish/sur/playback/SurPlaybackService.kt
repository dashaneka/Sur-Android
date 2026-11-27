package io.github.rajnish.sur.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.rajnish.sur.MainActivity
import io.github.rajnish.sur.data.LibraryRepository
import io.github.rajnish.sur.data.SurQueue
import io.github.rajnish.sur.data.YouTubeRepository
import io.github.rajnish.sur.model.ResolvedAudio
import io.github.rajnish.sur.model.SleepTimerState
import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurSearchResult
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.widget.SurWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class PlaybackSnapshot(
    val currentTrack: SurTrack? = null,
    val isPlaying: Boolean = false,
    val isLoadingTrack: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: SurRepeatMode = SurRepeatMode.OFF,
    val radioEnabled: Boolean = true,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val queue: List<SurTrack> = emptyList(),
    val queuePosition: Int = -1,
    val historyVersion: Int = 0,
)

object SurPlaybackHub {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    @Volatile
    internal var service: SurPlaybackService? = null

    private var pendingTracks: Pair<List<SurTrack>, Int>? = null

    internal fun attach(svc: SurPlaybackService) {
        service = svc
        val pending = pendingTracks
        if (pending != null) {
            pendingTracks = null
            svc.playQueue(pending.first, pending.second)
        }
    }

    internal fun detach(svc: SurPlaybackService) {
        if (service === svc) service = null
    }

    internal fun updateState(transform: (PlaybackSnapshot) -> PlaybackSnapshot) {
        _state.update(transform)
    }

    internal fun emitEvent(msg: String) {
        _events.tryEmit(msg)
    }

    fun playQueue(tracks: List<SurTrack>, startIndex: Int) {
        val svc = service
        if (svc != null) {
            svc.playQueue(tracks, startIndex)
        } else {
            pendingTracks = tracks to startIndex
        }
    }

    fun appendTrack(track: SurTrack): Boolean = service?.appendTrack(track) ?: false
    fun jumpTo(index: Int) { service?.jumpTo(index) }
    fun togglePlayPause() { service?.togglePlayPause() }
    fun seekTo(ms: Long) { service?.seekTo(ms) }
    fun skipNext() { service?.skipNext() }
    fun skipPrevious() { service?.skipPrevious() }
    fun toggleShuffle(): Boolean = service?.toggleShuffle() ?: false
    fun cycleRepeat(): SurRepeatMode = service?.cycleRepeat() ?: SurRepeatMode.OFF
    fun toggleRadio(): Boolean = service?.toggleRadio() ?: true
    fun setSleepTimerMinutes(minutes: Int) { service?.setSleepTimerMinutes(minutes) }
    fun setSleepTimerEndOfTrack() { service?.setSleepTimerEndOfTrack() }
    fun cancelSleepTimer() { service?.cancelSleepTimer() }
    fun pollPosition() { service?.pollPosition() }
}

class SurPlaybackService : MediaSessionService() {
    companion object {
        const val ACTION_TOGGLE_PLAY = "io.github.rajnish.sur.action.TOGGLE_PLAY"
        const val ACTION_NEXT = "io.github.rajnish.sur.action.NEXT"
        const val ACTION_PREV = "io.github.rajnish.sur.action.PREV"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SurQueue()
    private val ytRepo = YouTubeRepository()
    private val resolvedCache = ConcurrentHashMap<String, ResolvedAudio>()
    private lateinit var libraryRepo: LibraryRepository

    private var exoPlayer: ExoPlayer? = null
    private var sessionPlayer: QueueForwardingPlayer? = null
    private var mediaSession: MediaSession? = null

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var radioEnabled: Boolean = true
    private var lastRelated: List<SurSearchResult> = emptyList()
    private var gaplessNextQueuedForPos: Int = -1
    private var suppressTransitionCallback: Boolean = false

    @OptIn(UnstableApi::class)
    private inner class QueueForwardingPlayer(player: Player) : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands {
            val builder = super.getAvailableCommands().buildUpon()
            val hasNext = canAdvanceOrRadio()
            val hasPrev = queue.current() != null
            if (hasNext) {
                builder.add(COMMAND_SEEK_TO_NEXT)
                builder.add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            } else {
                builder.remove(COMMAND_SEEK_TO_NEXT)
                builder.remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
            if (hasPrev) {
                builder.add(COMMAND_SEEK_TO_PREVIOUS)
                builder.add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            } else {
                builder.remove(COMMAND_SEEK_TO_PREVIOUS)
                builder.remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> canAdvanceOrRadio()
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> queue.current() != null
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasNextMediaItem(): Boolean = canAdvanceOrRadio()
        override fun hasPreviousMediaItem(): Boolean = queue.current() != null
        override fun seekToNext() { skipNext() }
        override fun seekToNextMediaItem() { skipNext() }
        override fun seekToPrevious() { skipPrevious() }
        override fun seekToPreviousMediaItem() { skipPrevious() }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            SurPlaybackHub.updateState { it.copy(isPlaying = isPlaying) }
            SurWidgetProvider.requestUpdate(applicationContext)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (suppressTransitionCallback) return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                // Handle End-of-Track sleep timer cleanly
                val st = SurPlaybackHub.state.value.sleepTimer
                if (st.active && st.endOfTrack) {
                    exoPlayer?.pause()
                    cancelSleepTimer(notify = false)
                    SurPlaybackHub.emitEvent("Sleep timer paused at end of track")
                    return
                }
                // Gapless transition into the pre-buffered next track succeeded!
                val advanced = queue.advance(manual = false)
                if (advanced != null) {
                    val enriched = enrichFromCache(advanced)
                    if (enriched !== advanced) queue.replaceCurrent(enriched)
                    syncQueueState()
                    val dur = exoPlayer?.duration?.takeIf { it > 0L } ?: enriched.durationMs
                    SurPlaybackHub.updateState {
                        it.copy(
                            currentTrack = enriched,
                            isLoadingTrack = false,
                            positionMs = 0L,
                            durationMs = dur,
                        )
                    }
                    recordHistory(enriched)
                    SurWidgetProvider.requestUpdate(applicationContext)
                    schedulePrefetchAndGapless()
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = exoPlayer ?: return
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.currentTrack?.durationMs ?: 0L
            SurPlaybackHub.updateState {
                it.copy(
                    isLoadingTrack = playbackState == Player.STATE_BUFFERING && it.currentTrack != null,
                    durationMs = dur,
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                onTrackEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            SurPlaybackHub.updateState { it.copy(isLoadingTrack = false, isPlaying = false) }
            SurPlaybackHub.emitEvent("Playback error: ${error.localizedMessage ?: "unable to play track"}")
            SurWidgetProvider.requestUpdate(applicationContext)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        libraryRepo = LibraryRepository(applicationContext)

        val httpFactory = OkHttpDataSource.Factory(YouTubeRepository.sharedHttpClient)
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0")
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(playerListener)
        exoPlayer = exo

        val forwarding = QueueForwardingPlayer(exo)
        sessionPlayer = forwarding

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, forwarding)
            .setSessionActivity(sessionActivity)
            .build()

        SurPlaybackHub.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> togglePlayPause()
            ACTION_NEXT -> skipNext()
            ACTION_PREV -> skipPrevious()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    private fun canAdvanceOrRadio(): Boolean {
        if (queue.canGoNext()) return true
        val cur = queue.current()
        return radioEnabled && cur != null && cur.isOnline && lastRelated.isNotEmpty()
    }

    fun playQueue(tracks: List<SurTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        queue.setTracks(tracks, startIndex)
        syncQueueState()
        playCurrent()
    }

    fun appendTrack(track: SurTrack): Boolean {
        val wasEmpty = queue.isEmpty()
        queue.append(track)
        syncQueueState()
        if (wasEmpty) {
            playCurrent()
        } else {
            schedulePrefetchAndGapless()
        }
        return wasEmpty
    }

    fun jumpTo(index: Int) {
        if (queue.jumpTo(index) != null) {
            syncQueueState()
            playCurrent()
        }
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (queue.current() == null) return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
            }
            p.play()
        }
    }

    fun seekTo(ms: Long) {
        val p = exoPlayer ?: return
        val clamped = ms.coerceAtLeast(0L)
        p.seekTo(clamped)
        SurPlaybackHub.updateState { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        if (queue.advance(manual = true) != null) {
            syncQueueState()
            playCurrent()
            return
        }
        if (appendRadioTracksIfAvailable() && queue.advance(manual = true) != null) {
            syncQueueState()
            playCurrent()
        }
    }

    fun skipPrevious() {
        val p = exoPlayer
        if (p != null && p.currentPosition > 3500L) {
            p.seekTo(0L)
            SurPlaybackHub.updateState { it.copy(positionMs = 0L) }
            return
        }
        if (queue.previous() != null) {
            syncQueueState()
            playCurrent()
        } else if (p != null && queue.current() != null) {
            p.seekTo(0L)
            SurPlaybackHub.updateState { it.copy(positionMs = 0L) }
        }
    }

    fun toggleShuffle(): Boolean {
        val on = queue.toggleShuffle()
        syncQueueState()
        schedulePrefetchAndGapless()
        return on
    }

    fun cycleRepeat(): SurRepeatMode {
        val mode = queue.cycleRepeat()
        syncQueueState()
        schedulePrefetchAndGapless()
        return mode
    }

    fun toggleRadio(): Boolean {
        radioEnabled = !radioEnabled
        SurPlaybackHub.updateState { it.copy(radioEnabled = radioEnabled) }
        SurPlaybackHub.emitEvent(if (radioEnabled) "Auto-Radio on" else "Auto-Radio off")
        if (radioEnabled) schedulePrefetchAndGapless()
        return radioEnabled
    }

    /* ── Sleep Timer (#2) ───────────────────────────────────────────────── */

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        exoPlayer?.volume = 1f
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val totalMs = minutes * 60_000L
        val endTime = System.currentTimeMillis() + totalMs
        SurPlaybackHub.updateState {
            it.copy(sleepTimer = SleepTimerState(active = true, endOfTrack = false, remainingMs = totalMs))
        }
        SurPlaybackHub.emitEvent("Sleep timer set for $minutes min")

        sleepTimerJob = serviceScope.launch {
            while (isActive) {
                val left = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                SurPlaybackHub.updateState {
                    it.copy(sleepTimer = SleepTimerState(active = true, endOfTrack = false, remainingMs = left))
                }
                // Gentle 3-second fade-out before pausing
                if (left in 1L..3000L) {
                    exoPlayer?.volume = (left.toFloat() / 3000f).coerceIn(0.05f, 1f)
                }
                if (left <= 0L) {
                    exoPlayer?.pause()
                    exoPlayer?.volume = 1f
                    SurPlaybackHub.updateState { it.copy(sleepTimer = SleepTimerState()) }
                    SurPlaybackHub.emitEvent("Sleep timer finished")
                    break
                }
                delay(500L)
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        exoPlayer?.volume = 1f
        SurPlaybackHub.updateState {
            it.copy(sleepTimer = SleepTimerState(active = true, endOfTrack = true, remainingMs = 0L))
        }
        SurPlaybackHub.emitEvent("Will pause after current track")
    }

    fun cancelSleepTimer(notify: Boolean = true) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        exoPlayer?.volume = 1f
        SurPlaybackHub.updateState { it.copy(sleepTimer = SleepTimerState()) }
        if (notify) SurPlaybackHub.emitEvent("Sleep timer off")
    }

    fun pollPosition() {
        val p = exoPlayer ?: return
        if (p.isPlaying || queue.current() != null) {
            val pos = p.currentPosition.coerceAtLeast(0L)
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.durationMs
            SurPlaybackHub.updateState { st ->
                if (st.positionMs != pos || st.durationMs != dur) {
                    st.copy(positionMs = pos, durationMs = dur)
                } else {
                    st
                }
            }
        }
    }

    private fun onTrackEnded() {
        val st = SurPlaybackHub.state.value.sleepTimer
        if (st.active && st.endOfTrack) {
            cancelSleepTimer(notify = false)
            SurPlaybackHub.updateState { it.copy(isPlaying = false) }
            SurPlaybackHub.emitEvent("Sleep timer paused at end of track")
            return
        }
        if (queue.advance(manual = false) != null) {
            syncQueueState()
            playCurrent()
            return
        }
        if (appendRadioTracksIfAvailable() && queue.advance(manual = false) != null) {
            syncQueueState()
            playCurrent()
            return
        }
        SurPlaybackHub.updateState { it.copy(isPlaying = false) }
        SurWidgetProvider.requestUpdate(applicationContext)
    }

    /* ── Auto-Related Radio (#7) ────────────────────────────────────────── */

    private fun appendRadioTracksIfAvailable(): Boolean {
        if (!radioEnabled || lastRelated.isEmpty()) return false
        val existingUrls = queue.orderedTracks().mapNotNull { it.pageUrl }.toSet()
        val fresh = lastRelated.filter { it.pageUrl !in existingUrls }.take(5)
        if (fresh.isEmpty()) return false
        for (item in fresh) {
            queue.append(
                SurTrack(
                    id = "online:${item.pageUrl}",
                    title = item.title,
                    artist = item.artist,
                    uri = "",
                    isOnline = true,
                    pageUrl = item.pageUrl,
                    artworkUri = item.thumbnailUrl,
                    durationMs = (item.durationSecs.coerceAtLeast(0L)) * 1000L,
                ),
            )
        }
        SurPlaybackHub.emitEvent("Auto-Radio added ${fresh.size} up next")
        return true
    }

    /* ── Playback + Offline-First (#9) + Gapless Pre-buffer (#4) ────────── */

    private fun playCurrent() {
        val rawTrack = queue.current() ?: return
        resolveJob?.cancel()
        prefetchJob?.cancel()
        gaplessNextQueuedForPos = -1

        // Offline-first (#9): if an online track was already saved to Music/Sur, play locally!
        val track = maybePromoteToOffline(rawTrack)
        if (track !== rawTrack) {
            queue.replaceCurrent(track)
            syncQueueState()
        }

        SurPlaybackHub.updateState {
            it.copy(
                currentTrack = track,
                isLoadingTrack = track.isOnline && track.uri.isBlank(),
                positionMs = 0L,
                durationMs = track.durationMs,
            )
        }
        SurWidgetProvider.requestUpdate(applicationContext)

        if (!track.isOnline) {
            startSingleMediaItem(track)
            recordHistory(track)
            schedulePrefetchAndGapless()
            return
        }

        val pageUrl = track.pageUrl ?: return
        val cached = resolvedCache[pageUrl]
        if (cached != null) {
            if (cached.related.isNotEmpty()) lastRelated = cached.related
            val updated = applyResolved(track, cached)
            queue.replaceCurrent(updated)
            syncQueueState()
            SurPlaybackHub.updateState {
                it.copy(currentTrack = updated, durationMs = updated.durationMs, isLoadingTrack = false)
            }
            startSingleMediaItem(updated)
            recordHistory(updated)
            SurWidgetProvider.requestUpdate(applicationContext)
            schedulePrefetchAndGapless()
            return
        }

        resolveJob = serviceScope.launch {
            try {
                val resolved = ytRepo.resolveBestAudio(pageUrl)
                resolvedCache[pageUrl] = resolved
                if (resolved.related.isNotEmpty()) lastRelated = resolved.related
                val updated = applyResolved(track, resolved)
                queue.replaceCurrent(updated)
                syncQueueState()
                SurPlaybackHub.updateState {
                    it.copy(currentTrack = updated, durationMs = updated.durationMs)
                }
                startSingleMediaItem(updated)
                recordHistory(updated)
                SurWidgetProvider.requestUpdate(applicationContext)
                schedulePrefetchAndGapless()
            } catch (e: Exception) {
                SurPlaybackHub.updateState { it.copy(isLoadingTrack = false, isPlaying = false) }
                SurPlaybackHub.emitEvent("Couldn't stream track: ${e.message ?: "network error"}")
                SurWidgetProvider.requestUpdate(applicationContext)
            }
        }
    }

    private fun schedulePrefetchAndGapless() {
        prefetchJob?.cancel()
        val curPos = queue.position
        var nextPos = queue.peekNext(manual = false)

        // If we are on the last track of an online queue & Radio is on, extend the queue proactively!
        if (nextPos < 0 && radioEnabled && queue.current()?.isOnline == true && lastRelated.isNotEmpty()) {
            if (appendRadioTracksIfAvailable()) {
                syncQueueState()
                nextPos = queue.peekNext(manual = false)
            }
        }
        if (nextPos < 0) return

        // Avoid double-queuing gapless item for the same queue position
        val nextTrackRaw = queue.orderedTracks().getOrNull(nextPos) ?: return
        val nextTrack = maybePromoteToOffline(nextTrackRaw)

        prefetchJob = serviceScope.launch {
            val readyTrack = if (!nextTrack.isOnline) {
                nextTrack
            } else {
                val url = nextTrack.pageUrl ?: return@launch
                val resolved = resolvedCache[url] ?: try {
                    ytRepo.resolveBestAudio(url).also { resolvedCache[url] = it }
                } catch (_: Exception) {
                    return@launch
                }
                applyResolved(nextTrack, resolved)
            }

            // Enqueue as the next ExoPlayer MediaItem for true gapless playback!
            if (queue.position == curPos && gaplessNextQueuedForPos != curPos) {
                val p = exoPlayer ?: return@launch
                if (p.mediaItemCount >= 1) {
                    // Trim any stale queued items beyond the currently playing index
                    val curIdx = p.currentMediaItemIndex
                    if (p.mediaItemCount > curIdx + 1) {
                        p.removeMediaItems(curIdx + 1, p.mediaItemCount)
                    }
                    p.addMediaItem(buildMediaItem(readyTrack))
                    gaplessNextQueuedForPos = curPos
                }
            }
        }
    }

    private fun maybePromoteToOffline(track: SurTrack): SurTrack {
        if (!track.isOnline) return track
        val url = track.pageUrl ?: return track
        val localUri = libraryRepo.resolveOfflineUri(url) ?: return track
        return track.copy(
            uri = localUri,
            isOnline = false,
            isDownloaded = true,
            codecBadge = track.codecBadge.ifBlank { "OFFLINE" },
        )
    }

    private fun enrichFromCache(track: SurTrack): SurTrack {
        val promoted = maybePromoteToOffline(track)
        if (!promoted.isOnline) return promoted
        val url = promoted.pageUrl ?: return promoted
        val cached = resolvedCache[url] ?: return promoted
        if (cached.related.isNotEmpty()) lastRelated = cached.related
        return applyResolved(promoted, cached)
    }

    private fun applyResolved(track: SurTrack, resolved: ResolvedAudio): SurTrack = track.copy(
        title = resolved.title,
        artist = resolved.artist,
        uri = resolved.streamUrl,
        artworkUri = resolved.thumbnailUrl ?: track.artworkUri,
        durationMs = resolved.durationMs.takeIf { it > 0L } ?: track.durationMs,
        codecBadge = resolved.codecBadge,
    )

    private fun buildMediaItem(track: SurTrack): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                val art = track.artworkUri
                if (!art.isNullOrBlank()) {
                    if (art.startsWith("${io.github.rajnish.sur.ui.SurLocalArtwork.EMBEDDED_ART_SCHEME}://")) {
                        val embedded = io.github.rajnish.sur.ui.SurLocalArtwork
                            .extractEmbeddedPictureFromArtUri(this@SurPlaybackService, art)
                        if (embedded != null) {
                            setArtworkData(embedded, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        }
                    } else {
                        setArtworkUri(Uri.parse(art))
                    }
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(meta)
            .build()
    }

    private fun startSingleMediaItem(track: SurTrack) {
        val p = exoPlayer ?: return
        suppressTransitionCallback = true
        try {
            p.volume = 1f
            p.setMediaItem(buildMediaItem(track))
            p.prepare()
            p.playWhenReady = true
        } finally {
            suppressTransitionCallback = false
        }
    }

    private fun recordHistory(track: SurTrack) {
        serviceScope.launch {
            libraryRepo.recordPlayed(track)
            SurPlaybackHub.updateState { it.copy(historyVersion = it.historyVersion + 1) }
        }
    }

    private fun syncQueueState() {
        SurPlaybackHub.updateState {
            it.copy(
                queue = queue.orderedTracks(),
                queuePosition = queue.position,
                shuffle = queue.shuffle,
                repeat = queue.repeat,
                radioEnabled = radioEnabled,
            )
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        SurPlaybackHub.detach(this)
        resolveJob?.cancel()
        prefetchJob?.cancel()
        sleepTimerJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
        sessionPlayer = null
        super.onDestroy()
    }
}
