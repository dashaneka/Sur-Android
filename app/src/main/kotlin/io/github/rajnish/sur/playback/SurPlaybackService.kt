package io.github.rajnish.sur.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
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
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PlaybackSnapshot(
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
    fun cycleSoundProfile(): SurSoundProfile = service?.cycleSoundProfile() ?: SurSoundProfile.STUDIO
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
        private const val STREAM_CACHE_MAX_BYTES = 150L * 1024L * 1024L // 150 MB LRU stream cache

        @Volatile
        private var sharedStreamCache: SimpleCache? = null

        @OptIn(UnstableApi::class)
        private fun getStreamCache(context: android.content.Context): SimpleCache? {
            sharedStreamCache?.let { return it }
            return synchronized(this) {
                sharedStreamCache ?: try {
                    val dir = File(context.applicationContext.cacheDir, "sur_stream_cache")
                    SimpleCache(
                        dir,
                        LeastRecentlyUsedCacheEvictor(STREAM_CACHE_MAX_BYTES),
                        StandaloneDatabaseProvider(context.applicationContext),
                    ).also { sharedStreamCache = it }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = SurQueue()
    private val ytRepo = YouTubeRepository()
    private val resolvedCache = ConcurrentHashMap<String, ResolvedAudio>()
    private lateinit var libraryRepo: LibraryRepository
    private lateinit var audioEnhancer: SurAudioEnhancer

    private var exoPlayer: ExoPlayer? = null
    private var sessionPlayer: QueueForwardingPlayer? = null
    private var mediaSession: MediaSession? = null
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var retryJob: Job? = null
    private var fullTrackCacheJob: Job? = null

    private var radioEnabled: Boolean = true
    private var lastRelated: List<SurSearchResult> = emptyList()
    private var gaplessNextQueuedForPos: Int = -1
    private var suppressTransitionCallback: Boolean = false
    private var lastSeekElapsedMs: Long = 0L
    private var currentTrackRetryCount: Int = 0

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
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (::audioEnhancer.isInitialized) {
                audioEnhancer.attachToSession(audioSessionId)
            }
        }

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
            if (playbackState == Player.STATE_READY) {
                currentTrackRetryCount = 0
            }
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.currentTrack?.durationMs ?: 0L
            val bufPos = p.bufferedPosition.coerceAtLeast(0L)
            SurPlaybackHub.updateState {
                it.copy(
                    isLoadingTrack = playbackState == Player.STATE_BUFFERING && it.currentTrack != null,
                    bufferedPositionMs = bufPos,
                    durationMs = dur,
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                onTrackEnded()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val cur = queue.current()
            val p = exoPlayer
            // Auto-recover seamlessly on transient network / seek / expired-URL hiccups without stopping playback!
            if (cur != null && cur.isOnline && cur.pageUrl != null && currentTrackRetryCount < 2 && p != null) {
                currentTrackRetryCount++
                val resumeMs = p.currentPosition.coerceAtLeast(SurPlaybackHub.state.value.positionMs)
                val url = cur.pageUrl
                val forceLowBw = currentTrackRetryCount >= 2 || YouTubeRepository.isSlowConnection(applicationContext)
                resolvedCache.remove(url)
                YouTubeRepository.evictCachedStream(url)
                SurPlaybackHub.updateState { it.copy(isLoadingTrack = true) }
                retryJob?.cancel()
                retryJob = serviceScope.launch {
                    try {
                        val fresh = ytRepo.resolveBestAudio(
                            pageUrl = url,
                            preferM4a = false,
                            bypassCache = true,
                            lowBandwidth = forceLowBw,
                        )
                        resolvedCache[url] = fresh
                        val updated = applyResolved(cur, fresh)
                        if (queue.current()?.id == cur.id) {
                            queue.replaceCurrent(updated)
                            syncQueueState()
                            SurPlaybackHub.updateState {
                                it.copy(currentTrack = updated, durationMs = updated.durationMs)
                            }
                            startSingleMediaItem(updated, startPositionMs = resumeMs)
                        }
                        return@launch
                    } catch (_: Exception) {
                        // Fall through to normal error reporting
                    }
                    SurPlaybackHub.updateState { it.copy(isLoadingTrack = false, isPlaying = false) }
                    SurPlaybackHub.emitEvent("Network interrupted — tap Play to retry")
                    SurWidgetProvider.requestUpdate(applicationContext)
                }
                return
            }
            SurPlaybackHub.updateState { it.copy(isLoadingTrack = false, isPlaying = false) }
            SurPlaybackHub.emitEvent("Playback error: ${error.localizedMessage ?: "unable to play track"}")
            SurWidgetProvider.requestUpdate(applicationContext)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        libraryRepo = LibraryRepository(applicationContext)
        audioEnhancer = SurAudioEnhancer(applicationContext)
        SurPlaybackHub.updateState { it.copy(soundProfile = audioEnhancer.profile) }

        // Chunked 512 KB bounded-Range HTTP DataSource bypasses YouTube single-stream throttling!
        val httpFactory = OkHttpDataSource.Factory(YouTubeRepository.sharedHttpClient)
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0")
        val chunkedHttpFactory = ChunkedYouTubeDataSource.Factory(httpFactory)
        val baseDataSourceFactory = DefaultDataSource.Factory(this, chunkedHttpFactory)

        // Wrap in a 150 MB LRU disk SimpleCache so seeking & replaying is <30ms instant!
        val streamCache = getStreamCache(applicationContext)
        val mediaDataSourceFactory = if (streamCache != null) {
            CacheDataSource.Factory()
                .setCache(streamCache)
                .setUpstreamDataSourceFactory(baseDataSourceFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .also { cacheDataSourceFactory = it }
        } else {
            baseDataSourceFactory
        }

        // Ultra-fast start (200ms!) & instant seek resume (250ms!) + deep 5-min forward / 3-min back buffer
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 60_000,
                /* maxBufferMs = */ 300_000,
                /* bufferForPlaybackMs = */ 200,
                /* bufferForPlaybackAfterRebufferMs = */ 250,
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 180_000,
                /* retainBackBufferFromKeyframe = */ true,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(playerListener)
        exoPlayer = exo
        audioEnhancer.attachToSession(exo.audioSessionId)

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
        val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.durationMs
        val clamped = if (dur > 0L) ms.coerceIn(0L, (dur - 250L).coerceAtLeast(0L)) else ms.coerceAtLeast(0L)
        val keepPlaying = p.playWhenReady || p.isPlaying || p.playbackState == Player.STATE_ENDED
        lastSeekElapsedMs = SystemClock.elapsedRealtime()
        if (p.playbackState == Player.STATE_IDLE && queue.current() != null) {
            p.prepare()
        }
        p.seekTo(clamped)
        if (keepPlaying) {
            p.playWhenReady = true
        }
        SurPlaybackHub.updateState { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val p = exoPlayer
        // Ultra-fast path (<20ms): if next track is already pre-buffered in ExoPlayer, jump straight to it!
        if (p != null && gaplessNextQueuedForPos == queue.position && p.hasNextMediaItem()) {
            val advanced = queue.advance(manual = true)
            if (advanced != null) {
                resolveJob?.cancel()
                retryJob?.cancel()
                currentTrackRetryCount = 0
                gaplessNextQueuedForPos = -1
                val enriched = enrichFromCache(advanced)
                if (enriched !== advanced) queue.replaceCurrent(enriched)
                syncQueueState()
                suppressTransitionCallback = true
                try {
                    p.seekToNextMediaItem()
                    p.playWhenReady = true
                } finally {
                    suppressTransitionCallback = false
                }
                val dur = p.duration.takeIf { it > 0L } ?: enriched.durationMs
                SurPlaybackHub.updateState {
                    it.copy(
                        currentTrack = enriched,
                        isLoadingTrack = p.playbackState == Player.STATE_BUFFERING,
                        positionMs = 0L,
                        bufferedPositionMs = p.bufferedPosition.coerceAtLeast(0L),
                        durationMs = dur,
                    )
                }
                recordHistory(enriched)
                SurWidgetProvider.requestUpdate(applicationContext)
                schedulePrefetchAndGapless()
                return
            }
        }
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

    fun cycleSoundProfile(): SurSoundProfile {
        val next = audioEnhancer.cycleProfile()
        exoPlayer?.let { audioEnhancer.attachToSession(it.audioSessionId) }
        SurPlaybackHub.updateState { it.copy(soundProfile = next) }
        SurPlaybackHub.emitEvent("Sound: ${next.label}")
        return next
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
            val inSeekGrace = (SystemClock.elapsedRealtime() - lastSeekElapsedMs) < 450L
            val pos = if (inSeekGrace) SurPlaybackHub.state.value.positionMs else p.currentPosition.coerceAtLeast(0L)
            val buf = p.bufferedPosition.coerceAtLeast(0L)
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.durationMs
            SurPlaybackHub.updateState { st ->
                if (st.positionMs != pos || st.bufferedPositionMs != buf || st.durationMs != dur) {
                    st.copy(positionMs = pos, bufferedPositionMs = buf, durationMs = dur)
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
        retryJob?.cancel()
        currentTrackRetryCount = 0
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
                bufferedPositionMs = 0L,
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

        val slowNet = YouTubeRepository.isSlowConnection(applicationContext)
        resolveJob = serviceScope.launch {
            try {
                val resolved = ytRepo.resolveBestAudio(pageUrl, preferM4a = false, lowBandwidth = slowNet)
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
        val slowNet = YouTubeRepository.isSlowConnection(applicationContext)

        prefetchJob = serviceScope.launch {
            val readyTrack = if (!nextTrack.isOnline) {
                nextTrack
            } else {
                val url = nextTrack.pageUrl ?: return@launch
                val resolved = resolvedCache[url] ?: try {
                    ytRepo.resolveBestAudio(url, preferM4a = false, lowBandwidth = slowNet).also {
                        resolvedCache[url] = it
                    }
                } catch (_: Exception) {
                    return@launch
                }
                applyResolved(nextTrack, resolved)
            }

            // Enqueue as the next ExoPlayer MediaItem for true gapless playback & <20ms Skip Next!
            if (queue.position == curPos && gaplessNextQueuedForPos != curPos) {
                val p = exoPlayer ?: return@launch
                if (p.mediaItemCount >= 1) {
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
                if (!art.isNullOrBlank() &&
                    !art.startsWith("${io.github.rajnish.sur.ui.SurLocalArtwork.EMBEDDED_ART_SCHEME}://")
                ) {
                    setArtworkUri(Uri.parse(art))
                }
            }
            .build()
        val builder = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(meta)
        // Stable cache key per YouTube pageUrl so SimpleCache survives signed URL expiry!
        if (track.isOnline && !track.pageUrl.isNullOrBlank()) {
            builder.setCustomCacheKey("sur:${track.pageUrl}:${track.codecBadge}")
        }
        return builder.build()
    }

    @OptIn(UnstableApi::class)
    private fun startBackgroundFullTrackCache(track: SurTrack) {
        fullTrackCacheJob?.cancel()
        if (!track.isOnline || track.uri.isBlank() || track.pageUrl.isNullOrBlank()) return
        val factory = cacheDataSourceFactory ?: return
        // On slow/metered connections let ExoPlayer's own adaptive loader manage bandwidth smoothly
        if (YouTubeRepository.isSlowConnection(applicationContext)) return
        // Cap background pre-caching at tracks up to ~18 minutes to stay respectful of cache & battery
        if (track.durationMs > 18L * 60_000L) return

        val cacheKey = "sur:${track.pageUrl}:${track.codecBadge}"
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(track.uri))
            .setKey(cacheKey)
            .build()

        fullTrackCacheJob = serviceScope.launch(Dispatchers.IO) {
            // Brief yield so ExoPlayer grabs the very first playback chunk with zero contention
            delay(450L)
            try {
                val writer = CacheWriter(
                    factory.createDataSourceForDownloading(),
                    spec,
                    ByteArray(128 * 1024),
                    null,
                )
                writer.cache()
            } catch (_: Throwable) {
                // Best-effort background cache; playback never depends on it
            }
        }
    }

    private fun startSingleMediaItem(track: SurTrack, startPositionMs: Long = 0L) {
        val p = exoPlayer ?: return
        suppressTransitionCallback = true
        try {
            p.volume = 1f
            p.setMediaItem(buildMediaItem(track), startPositionMs)
            p.prepare()
            p.playWhenReady = true
        } finally {
            suppressTransitionCallback = false
        }
        startBackgroundFullTrackCache(track)
        // Populate lock-screen artwork for local files off the main thread so playback starts in <15ms
        val art = track.artworkUri
        if (!art.isNullOrBlank() &&
            art.startsWith("${io.github.rajnish.sur.ui.SurLocalArtwork.EMBEDDED_ART_SCHEME}://")
        ) {
            val expectedId = track.id
            serviceScope.launch {
                val embedded = withContext(Dispatchers.IO) {
                    io.github.rajnish.sur.ui.SurLocalArtwork
                        .extractEmbeddedPictureFromArtUri(applicationContext, art)
                } ?: return@launch
                val player = exoPlayer ?: return@launch
                if (queue.current()?.id == expectedId && player.currentMediaItem?.mediaId == expectedId) {
                    val curItem = player.currentMediaItem ?: return@launch
                    val updatedMeta = curItem.mediaMetadata.buildUpon()
                        .setArtworkData(embedded, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        .build()
                    player.replaceMediaItem(
                        player.currentMediaItemIndex,
                        curItem.buildUpon().setMediaMetadata(updatedMeta).build(),
                    )
                }
            }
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
        retryJob?.cancel()
        fullTrackCacheJob?.cancel()
        sleepTimerJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        if (::audioEnhancer.isInitialized) audioEnhancer.release()
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
        sessionPlayer = null
        super.onDestroy()
    }
}
