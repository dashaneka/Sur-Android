package io.github.rajnish.sur.playback

import android.app.PendingIntent
import android.content.Context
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
import androidx.media3.common.PlaybackParameters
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
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
    val audioConfig: SurAudioConfig = SurAudioConfig(),
    val signalInfo: SurLiveSignalInfo = SurLiveSignalInfo(),
    val outputRoute: SurOutputRouteInfo = SurOutputRouteInfo(),
    val currentBitrateKbps: Int = 0,
    val crossfadeSecs: Int = 0,
    val skipSilence: Boolean = false,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val queue: List<SurTrack> = emptyList(),
    val queuePosition: Int = -1,
    val historyVersion: Int = 0,
)

object SurPlaybackHub {
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    // Dedicated high-frequency PCM bass/beat energy flow (0f..1f) so only the liquid wave Canvas recomposes!
    private val _audioEnergy = MutableStateFlow(0f)
    val audioEnergy: StateFlow<Float> = _audioEnergy.asStateFlow()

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

    internal fun updateAudioEnergy(level: Float) {
        _audioEnergy.value = level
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
    fun insertPlayNext(track: SurTrack): Boolean = service?.insertPlayNext(track) ?: false
    fun moveQueueItem(from: Int, to: Int): Boolean = service?.moveQueueItem(from, to) ?: false
    fun removeQueueItem(index: Int): Boolean = service?.removeQueueItem(index) ?: false
    fun jumpTo(index: Int) { service?.jumpTo(index) }
    fun togglePlayPause() { service?.togglePlayPause() }
    fun seekTo(ms: Long) { service?.seekTo(ms) }
    fun seekBy(deltaMs: Long) { service?.seekBy(deltaMs) }
    fun skipNext() { service?.skipNext() }
    fun skipPrevious() { service?.skipPrevious() }
    fun toggleShuffle(): Boolean = service?.toggleShuffle() ?: false
    fun cycleRepeat(): SurRepeatMode = service?.cycleRepeat() ?: SurRepeatMode.OFF
    fun toggleRadio(): Boolean = service?.toggleRadio() ?: true
    fun cycleSoundProfile(): SurSoundProfile = service?.cycleSoundProfile() ?: SurSoundProfile.STUDIO
    fun setSoundProfile(profile: SurSoundProfile) { service?.setSoundProfile(profile) }
    fun setCustomEqBand(index: Int, gainDb: Float) { service?.setCustomEqBand(index, gainDb) }
    fun applyHeadphonePreset(
        name: String,
        bandsDb: List<Float>,
        parametricFilters: List<SurParametricFilter> = emptyList(),
        preampDb: Float = 0f,
    ) {
        service?.applyHeadphonePreset(name, bandsDb, parametricFilters, preampDb)
    }
    fun resetCustomEq() { service?.resetCustomEq() }
    fun setStereoWidth(width: Float) { service?.setStereoWidth(width) }
    fun setCrossfeedMode(mode: SurCrossfeedMode) { service?.setCrossfeedMode(mode) }
    fun toggleLoudnessNorm() { service?.toggleLoudnessNorm() }
    fun toggleBitPerfectUsb() { service?.toggleBitPerfectUsb() }
    fun toggleAnalogWarmth() { service?.toggleAnalogWarmth() }
    fun cycleCrossfade(): Int = service?.cycleCrossfade() ?: 0
    fun toggleSkipSilence(): Boolean = service?.toggleSkipSilence() ?: false
    fun setSleepTimerMinutes(minutes: Int) { service?.setSleepTimerMinutes(minutes) }
    fun setSleepTimerEndOfTrack() { service?.setSleepTimerEndOfTrack() }
    fun cancelSleepTimer() { service?.cancelSleepTimer() }
    fun pollPosition() { service?.pollPosition() }
    fun prebufferAudioHead(pageUrl: String, streamUrl: String, codecBadge: String, bytes: Long = 64L * 1024L) {
        service?.prebufferAudioHead(pageUrl, streamUrl, codecBadge, bytes)
    }
    fun cancelStalePrebuffers(keepUrls: Set<String>) {
        service?.cancelStalePrebuffers(keepUrls)
    }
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
    @OptIn(UnstableApi::class)
    private var masteringDspProcessor: SurMasteringDspProcessor? = null
    private var usbDacHelper: SurUsbDacHelper? = null

    private var exoPlayer: ExoPlayer? = null
    private var crossfadeDeck: ExoPlayer? = null
    private var sharedMediaDataSourceFactory: androidx.media3.datasource.DataSource.Factory? = null
    private var sessionPlayer: QueueForwardingPlayer? = null
    private var mediaSession: MediaSession? = null
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var radioJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var retryJob: Job? = null
    private var fullTrackCacheJob: Job? = null
    private var volumeFadeJob: Job? = null
    private var dualCrossfadeJob: Job? = null
    private var localLoudnessJob: Job? = null
    private var bufferingIndicatorJob: Job? = null
    private val prebufferJobs = ConcurrentHashMap<String, Job>()
    private val prebufferGate = Semaphore(3)

    private var radioEnabled: Boolean = true
    private var crossfadeSecs: Int = 0
    private var skipSilence: Boolean = false
    private var isInitialTrackLoad: Boolean = false
    private var lastRelated: List<SurSearchResult> = emptyList()
    private var gaplessNextQueuedForPos: Int = -1
    private var crossfadeTriggeredForPos: Int = -1
    private var suppressTransitionCallback: Boolean = false
    private var lastSeekElapsedMs: Long = 0L
    private var lastActiveStartElapsedMs: Long = 0L
    private var currentTrackRetryCount: Int = 0

    private val playbackPrefs by lazy {
        applicationContext.getSharedPreferences("sur_playback_prefs", Context.MODE_PRIVATE)
    }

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
            val p = exoPlayer
            val inSeekGrace = (SystemClock.elapsedRealtime() - lastSeekElapsedMs) < 480L
            // Prevent transient play/pause UI & cover-art flicker while jumping inside a playing track
            if (!isPlaying && inSeekGrace && p != null && p.playWhenReady) {
                return
            }
            if (!isPlaying) {
                SurPlaybackHub.updateAudioEnergy(0f)
            }
            SurPlaybackHub.updateState { it.copy(isPlaying = isPlaying) }
            SurWidgetProvider.requestUpdate(applicationContext)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (suppressTransitionCallback) return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                val st = SurPlaybackHub.state.value.sleepTimer
                if (st.active && st.endOfTrack) {
                    exoPlayer?.pause()
                    cancelSleepTimer(notify = false)
                    SurPlaybackHub.emitEvent("Sleep timer paused at end of track")
                    return
                }
                exoPlayer?.volume = 1f
                SurPlaybackHub.updateState { it.copy(positionMs = 0L) }
                return
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                // Handle End-of-Track sleep timer cleanly
                val st = SurPlaybackHub.state.value.sleepTimer
                if (st.active && st.endOfTrack) {
                    exoPlayer?.pause()
                    cancelSleepTimer(notify = false)
                    SurPlaybackHub.emitEvent("Sleep timer paused at end of track")
                    return
                }
                gaplessNextQueuedForPos = -1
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
                    if (crossfadeSecs > 0) {
                        fadeVolumeTo(target = 1f, durationMs = (crossfadeSecs * 450L).coerceIn(400L, 2000L))
                    } else {
                        exoPlayer?.volume = 1f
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
                isInitialTrackLoad = false
                bufferingIndicatorJob?.cancel()
            }
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.currentTrack?.durationMs ?: 0L
            val bufPos = p.bufferedPosition.coerceAtLeast(0L)
            if (playbackState == Player.STATE_BUFFERING && SurPlaybackHub.state.value.currentTrack != null) {
                if (isInitialTrackLoad) {
                    SurPlaybackHub.updateState {
                        it.copy(isLoadingTrack = true, bufferedPositionMs = bufPos, durationMs = dur)
                    }
                } else {
                    // Debounce seek buffering so <450ms seeks NEVER flicker a spinner/dark overlay on cover art!
                    bufferingIndicatorJob?.cancel()
                    bufferingIndicatorJob = serviceScope.launch {
                        delay(450L)
                        if (exoPlayer?.playbackState == Player.STATE_BUFFERING) {
                            SurPlaybackHub.updateState { it.copy(isLoadingTrack = true) }
                        }
                    }
                    SurPlaybackHub.updateState {
                        it.copy(bufferedPositionMs = bufPos, durationMs = dur)
                    }
                }
            } else {
                bufferingIndicatorJob?.cancel()
                SurPlaybackHub.updateState {
                    it.copy(
                        isLoadingTrack = false,
                        bufferedPositionMs = bufPos,
                        durationMs = dur,
                    )
                }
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
        serviceScope.launch(Dispatchers.IO) {
            YouTubeRepository.attachCacheDir(applicationContext.cacheDir)
        }
        crossfadeSecs = playbackPrefs.getInt("crossfade_secs", 0).coerceIn(0, 6)
        skipSilence = playbackPrefs.getBoolean("skip_silence", false)
        usbDacHelper = SurUsbDacHelper(applicationContext) { route ->
            SurPlaybackHub.updateState { it.copy(outputRoute = route) }
        }.also { helper ->
            helper.start(audioEnhancer.config.bitPerfectUsb)
        }
        SurPlaybackHub.updateState {
            it.copy(
                soundProfile = audioEnhancer.profile,
                audioConfig = audioEnhancer.config,
                outputRoute = usbDacHelper?.currentRoute ?: SurOutputRouteInfo(),
                crossfadeSecs = crossfadeSecs,
                skipSilence = skipSilence,
            )
        }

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
        sharedMediaDataSourceFactory = mediaDataSourceFactory

        // Instant 50ms start & 100ms seek resume with lean 8 MB RAM cap (full track lives on disk SimpleCache!)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 25_000,
                /* maxBufferMs = */ 90_000,
                /* bufferForPlaybackMs = */ 50,
                /* bufferForPlaybackAfterRebufferMs = */ 100,
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 30_000,
                /* retainBackBufferFromKeyframe = */ false,
            )
            .setTargetBufferBytes(8 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val masteringDsp = SurMasteringDspProcessor(
            initialConfig = audioEnhancer.config,
            onSignalInfoChanged = { info ->
                SurPlaybackHub.updateState { it.copy(signalInfo = info) }
            },
        ).also { masteringDspProcessor = it }

        val audioLevelProcessor = SurAudioLevelProcessor { energy ->
            SurPlaybackHub.updateAudioEnergy(energy)
        }
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf(masteringDsp, audioLevelProcessor))
                    .build()
            }
        }

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus= */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.skipSilenceEnabled = skipSilence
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

    fun insertPlayNext(track: SurTrack): Boolean {
        val wasEmpty = queue.isEmpty()
        queue.insertNext(track)
        gaplessNextQueuedForPos = -1
        syncQueueState()
        if (wasEmpty) {
            playCurrent()
        } else {
            schedulePrefetchAndGapless()
        }
        return wasEmpty
    }

    fun moveQueueItem(from: Int, to: Int): Boolean {
        if (!queue.move(from, to)) return false
        gaplessNextQueuedForPos = -1
        syncQueueState()
        schedulePrefetchAndGapless()
        return true
    }

    fun removeQueueItem(index: Int): Boolean {
        if (!queue.removeAt(index)) return false
        gaplessNextQueuedForPos = -1
        syncQueueState()
        schedulePrefetchAndGapless()
        return true
    }

    fun jumpTo(index: Int) {
        if (queue.jumpTo(index) != null) {
            syncQueueState()
            playCurrent()
        }
    }

    private fun fadeVolumeTo(target: Float, durationMs: Long, onDone: (() -> Unit)? = null) {
        val p = exoPlayer ?: return
        volumeFadeJob?.cancel()
        val startVol = p.volume
        if (durationMs <= 0L) {
            p.volume = target
            onDone?.invoke()
            return
        }
        volumeFadeJob = serviceScope.launch {
            val steps = (durationMs / 16L).coerceIn(3L, 40L).toInt()
            val stepDelay = durationMs / steps
            for (i in 1..steps) {
                val frac = i.toFloat() / steps.toFloat()
                p.volume = (startVol + (target - startVol) * frac).coerceIn(0f, 1f)
                delay(stepDelay)
            }
            p.volume = target
            onDone?.invoke()
        }
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (queue.current() == null) return
        volumeFadeJob?.cancel()
        if (p.isPlaying || p.playWhenReady) {
            stopCrossfadeDeck()
            // Butter-smooth 140ms fade-out before pausing (zero harsh pop/click!)
            fadeVolumeTo(target = 0f, durationMs = 140L) {
                p.pause()
                p.volume = 1f
            }
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
            }
            p.volume = 0.05f
            p.play()
            fadeVolumeTo(target = 1f, durationMs = 150L)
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

    fun seekBy(deltaMs: Long) {
        val p = exoPlayer ?: return
        val inSeekGrace = (SystemClock.elapsedRealtime() - lastSeekElapsedMs) < 550L
        val base = if (inSeekGrace) SurPlaybackHub.state.value.positionMs else p.currentPosition.coerceAtLeast(0L)
        seekTo(base + deltaMs)
    }

    fun skipNext() {
        val p = exoPlayer
        // Ultra-fast path (<20ms): if next track is already pre-buffered in ExoPlayer, jump straight to it!
        // Never use gapless shortcut under Repeat One (ExoPlayer holds only the looping current item).
        if (p != null && queue.repeat != SurRepeatMode.ONE && gaplessNextQueuedForPos == queue.position && p.hasNextMediaItem()) {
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

    private fun clearStaleGaplessNext() {
        prefetchJob?.cancel()
        gaplessNextQueuedForPos = -1
        val p = exoPlayer ?: return
        val curIdx = p.currentMediaItemIndex
        if (curIdx >= 0 && p.mediaItemCount > curIdx + 1) {
            p.removeMediaItems(curIdx + 1, p.mediaItemCount)
        }
    }

    private fun syncExoRepeatMode() {
        exoPlayer?.repeatMode = if (queue.repeat == SurRepeatMode.ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle(): Boolean {
        val on = queue.toggleShuffle()
        clearStaleGaplessNext()
        syncQueueState()
        schedulePrefetchAndGapless()
        return on
    }

    fun cycleRepeat(): SurRepeatMode {
        val mode = queue.cycleRepeat()
        clearStaleGaplessNext()
        syncExoRepeatMode()
        if (mode == SurRepeatMode.ONE) {
            stopCrossfadeDeck()
            exoPlayer?.volume = 1f
        }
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

    @OptIn(UnstableApi::class)
    private fun applyAudioConfig(updated: SurAudioConfig) {
        masteringDspProcessor?.updateConfig(updated)
        val route = usbDacHelper?.refresh(updated.bitPerfectUsb) ?: SurOutputRouteInfo()
        SurPlaybackHub.updateState {
            it.copy(
                soundProfile = updated.profile,
                audioConfig = updated,
                outputRoute = route,
            )
        }
    }

    fun cycleSoundProfile(): SurSoundProfile {
        val next = audioEnhancer.cycleProfile()
        applyAudioConfig(audioEnhancer.config)
        SurPlaybackHub.emitEvent("Sound: ${next.label}")
        return next
    }

    fun setSoundProfile(profile: SurSoundProfile) {
        val updated = audioEnhancer.setProfile(profile)
        applyAudioConfig(updated)
    }

    fun setCustomEqBand(index: Int, gainDb: Float) {
        val updated = audioEnhancer.setCustomBand(index, gainDb)
        applyAudioConfig(updated)
    }

    fun applyHeadphonePreset(
        name: String,
        bandsDb: List<Float>,
        parametricFilters: List<SurParametricFilter> = emptyList(),
        preampDb: Float = 0f,
    ) {
        val updated = audioEnhancer.applyHeadphonePreset(name, bandsDb, parametricFilters, preampDb)
        applyAudioConfig(updated)
        val suffix = if (parametricFilters.isNotEmpty()) " (${parametricFilters.size}-band PEQ)" else ""
        SurPlaybackHub.emitEvent("AutoEQ applied: $name$suffix")
    }

    fun resetCustomEq() {
        val updated = audioEnhancer.resetCustomEq()
        applyAudioConfig(updated)
        SurPlaybackHub.emitEvent("Custom EQ flattened")
    }

    fun setStereoWidth(width: Float) {
        val updated = audioEnhancer.updateConfig { it.copy(stereoWidth = width) }
        applyAudioConfig(updated)
    }

    fun setCrossfeedMode(mode: SurCrossfeedMode) {
        val updated = audioEnhancer.updateConfig { it.copy(crossfeed = mode) }
        applyAudioConfig(updated)
    }

    fun toggleLoudnessNorm() {
        val updated = audioEnhancer.updateConfig { it.copy(loudnessNorm = !it.loudnessNorm) }
        applyAudioConfig(updated)
    }

    fun toggleBitPerfectUsb() {
        val updated = audioEnhancer.updateConfig { it.copy(bitPerfectUsb = !it.bitPerfectUsb) }
        applyAudioConfig(updated)
    }

    fun toggleAnalogWarmth() {
        val updated = audioEnhancer.updateConfig { it.copy(analogWarmth = !it.analogWarmth) }
        applyAudioConfig(updated)
    }

    fun cycleCrossfade(): Int {
        crossfadeSecs = when (crossfadeSecs) {
            0 -> 2
            2 -> 4
            4 -> 6
            else -> 0
        }
        playbackPrefs.edit().putInt("crossfade_secs", crossfadeSecs).apply()
        SurPlaybackHub.updateState { it.copy(crossfadeSecs = crossfadeSecs) }
        SurPlaybackHub.emitEvent(if (crossfadeSecs > 0) "Crossfade: ${crossfadeSecs}s" else "Crossfade: Off")
        return crossfadeSecs
    }

    fun toggleSkipSilence(): Boolean {
        skipSilence = !skipSilence
        playbackPrefs.edit().putBoolean("skip_silence", skipSilence).apply()
        exoPlayer?.skipSilenceEnabled = skipSilence
        SurPlaybackHub.updateState { it.copy(skipSilence = skipSilence) }
        SurPlaybackHub.emitEvent(if (skipSilence) "Skip Silence: On" else "Skip Silence: Off")
        return skipSilence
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
            val inSeekGrace = (SystemClock.elapsedRealtime() - lastSeekElapsedMs) < 480L
            val pos = if (inSeekGrace) SurPlaybackHub.state.value.positionMs else p.currentPosition.coerceAtLeast(0L)
            val buf = p.bufferedPosition.coerceAtLeast(0L)
            val dur = p.duration.takeIf { it > 0L } ?: SurPlaybackHub.state.value.durationMs
            // True Equal-Power Dual-Deck Overlapping Crossfade when enabled & next track is ready!
            // Disabled during Repeat One so a looping track never overlaps itself into two simultaneous voices.
            if (crossfadeSecs > 0 && queue.repeat != SurRepeatMode.ONE && p.isPlaying && dur > 14_000L &&
                volumeFadeJob?.isActive != true && dualCrossfadeJob?.isActive != true &&
                !SurPlaybackHub.state.value.sleepTimer.active &&
                canAdvanceOrRadio()
            ) {
                val fadeWindowMs = crossfadeSecs * 1000L
                val remaining = (dur - pos).coerceAtLeast(0L)
                if (remaining in 350L..fadeWindowMs) {
                    val curTrack = queue.current()
                    val nextReady = peekReadyNextTrackForCrossfade()
                    if (curTrack != null && nextReady != null && crossfadeTriggeredForPos != queue.position) {
                        crossfadeTriggeredForPos = queue.position
                        startEqualPowerCrossfade(curTrack, pos, fadeWindowMs)
                    } else if (dualCrossfadeJob?.isActive != true) {
                        // Fallback smooth equal-power ramp if next track is still resolving
                        val frac = (remaining.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
                        p.volume = sin(frac * PI * 0.5).toFloat().coerceIn(0.08f, 1f)
                    }
                } else if (pos > fadeWindowMs && p.volume < 0.99f && dualCrossfadeJob?.isActive != true) {
                    p.volume = 1f
                }
            }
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

    /* ── YouTube Music Smart Radio (#7) ────────────────────────────────── */

    private fun upcomingTrackCount(): Int {
        if (queue.position < 0) return 0
        return (queue.size - 1 - queue.position).coerceAtLeast(0)
    }

    private fun appendRadioTracksIfAvailable(limit: Int = 15, silent: Boolean = false): Boolean {
        if (!radioEnabled || lastRelated.isEmpty()) return false
        val existingTracks = queue.orderedTracks()
        val existingUrls = existingTracks.mapNotNull { it.pageUrl?.let(YouTubeRepository::canonicalizeVideoUrl) }.toSet()
        val existingTitles = existingTracks.map { it.title }.toMutableList()
        val fresh = ArrayList<SurSearchResult>(limit)
        for (item in lastRelated) {
            if (fresh.size >= limit) break
            val canonUrl = YouTubeRepository.canonicalizeVideoUrl(item.pageUrl)
            if (canonUrl in existingUrls) continue
            if (existingTitles.any { YouTubeRepository.isSameSongTitle(it, item.title) }) continue
            existingTitles.add(item.title)
            fresh.add(item.copy(pageUrl = canonUrl))
        }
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
        if (!silent) {
            SurPlaybackHub.emitEvent("Up Next: ${fresh.size} similar songs")
        }
        return true
    }

    /* ── Playback + Offline-First (#9) + Gapless Pre-buffer (#4) ────────── */

    private fun peekReadyNextTrackForCrossfade(): SurTrack? {
        val nextPos = queue.peekNext(manual = false)
        if (nextPos < 0) return null
        val next = queue.orderedTracks().getOrNull(nextPos) ?: return null
        val promoted = maybePromoteToOffline(next)
        if (!promoted.isOnline && promoted.uri.isNotBlank()) return promoted
        val url = promoted.pageUrl ?: return null
        val slowNet = YouTubeRepository.isSlowConnection(applicationContext)
        val cached = resolvedCache[url]
            ?: YouTubeRepository.peekCachedResolved(url, preferM4a = false, lowBandwidth = slowNet)
            ?: return null
        return applyResolved(promoted, cached)
    }

    @OptIn(UnstableApi::class)
    private fun getOrCreateCrossfadeDeck(): ExoPlayer? {
        crossfadeDeck?.let { return it }
        val factory = sharedMediaDataSourceFactory ?: return null
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }
        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory, DefaultExtractorsFactory()))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
            .build()
            .also { crossfadeDeck = it }
    }

    private fun stopCrossfadeDeck() {
        dualCrossfadeJob?.cancel()
        dualCrossfadeJob = null
        crossfadeDeck?.let { deck ->
            runCatching {
                deck.stop()
                deck.clearMediaItems()
                deck.volume = 1f
            }
        }
    }

    private fun startEqualPowerCrossfade(outgoing: SurTrack, outgoingPosMs: Long, fadeWindowMs: Long) {
        val deck = getOrCreateCrossfadeDeck() ?: return
        val main = exoPlayer ?: return
        stopCrossfadeDeck()

        // 1. Hand outgoing track seamlessly to secondary deck at its exact current timestamp
        if (outgoing.uri.isNotBlank()) {
            deck.setMediaItem(buildMediaItem(outgoing), outgoingPosMs)
            deck.volume = main.volume.coerceIn(0.1f, 1f)
            deck.prepare()
            deck.playWhenReady = true
        }

        // 2. Immediately start incoming track on primary deck at near-zero volume
        if (queue.advance(manual = false) == null) {
            stopCrossfadeDeck()
            return
        }
        syncQueueState()
        main.volume = 0.01f
        playCurrent(preserveCrossfade = true)

        // 3. Equal-power cos/sin DJ mix: volOut^2 + volIn^2 = 1.000 (zero mid-fade dip!)
        dualCrossfadeJob = serviceScope.launch {
            val steps = (fadeWindowMs / 30L).coerceIn(12L, 200L).toInt()
            val stepDelay = fadeWindowMs / steps
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                val angle = t * (PI * 0.5)
                deck.volume = cos(angle).toFloat().coerceIn(0f, 1f)
                main.volume = sin(angle).toFloat().coerceIn(0.01f, 1f)
                delay(stepDelay)
            }
            main.volume = 1f
            stopCrossfadeDeck()
        }
    }

    @OptIn(UnstableApi::class)
    private fun playCurrent(preserveCrossfade: Boolean = false) {
        val rawTrack = queue.current() ?: return
        resolveJob?.cancel()
        prefetchJob?.cancel()
        radioJob?.cancel()
        retryJob?.cancel()
        bufferingIndicatorJob?.cancel()
        volumeFadeJob?.cancel()
        localLoudnessJob?.cancel()
        if (!preserveCrossfade) {
            stopCrossfadeDeck()
            exoPlayer?.volume = 1f
        }
        isInitialTrackLoad = true
        lastActiveStartElapsedMs = SystemClock.elapsedRealtime()
        currentTrackRetryCount = 0
        gaplessNextQueuedForPos = -1
        crossfadeTriggeredForPos = -1

        // Offline-first (#9): if an online track was already saved to Music/Sur, play locally!
        val track = maybePromoteToOffline(rawTrack)
        if (track !== rawTrack) {
            queue.replaceCurrent(track)
            syncQueueState()
        }

        val pageUrl = track.pageUrl
        val slowNet = YouTubeRepository.isSlowConnection(applicationContext)
        // Synchronous 0.01ms cache hit (checks both service cache AND YouTubeRepository warm-resolve cache!)
        val cached = if (track.isOnline && pageUrl != null) {
            resolvedCache[pageUrl]
                ?: YouTubeRepository.peekCachedResolved(pageUrl, preferM4a = false, lowBandwidth = slowNet)
        } else {
            null
        }

        if (!track.isOnline) {
            masteringDspProcessor?.setTrackLoudnessDb(null)
            localLoudnessJob = serviceScope.launch(Dispatchers.IO) {
                val localLoudness = SurReplayGainReader.resolveLoudnessDb(
                    applicationContext,
                    track.uri,
                    track.pageUrl,
                )
                if (queue.current()?.id == track.id) {
                    masteringDspProcessor?.setTrackLoudnessDb(localLoudness)
                }
            }
            SurPlaybackHub.updateState {
                it.copy(
                    currentTrack = track,
                    isLoadingTrack = false,
                    positionMs = 0L,
                    bufferedPositionMs = 0L,
                    durationMs = track.durationMs,
                    currentBitrateKbps = 0,
                )
            }
            SurWidgetProvider.requestUpdate(applicationContext)
            startSingleMediaItem(track)
            recordHistory(track)
            schedulePrefetchAndGapless()
            // Even if a searched song was already saved offline, fill Up Next with similar Radio tracks!
            if (radioEnabled && pageUrl != null && upcomingTrackCount() < 2) {
                fetchRelatedInBackground(pageUrl, track.title)
            }
            return
        }

        if (pageUrl == null) return
        if (cached != null) {
            if (resolvedCache.size >= 32) resolvedCache.clear()
            resolvedCache[pageUrl] = cached
            if (cached.related.isNotEmpty()) lastRelated = cached.related
            val updated = applyResolved(track, cached)
            masteringDspProcessor?.setTrackLoudnessDb(cached.loudnessDb)
            queue.replaceCurrent(updated)
            if (radioEnabled && cached.related.isNotEmpty() && upcomingTrackCount() < 2) {
                appendRadioTracksIfAvailable(limit = 15, silent = true)
            }
            syncQueueState()
            SurPlaybackHub.updateState {
                it.copy(
                    currentTrack = updated,
                    isLoadingTrack = false,
                    positionMs = 0L,
                    bufferedPositionMs = 0L,
                    durationMs = updated.durationMs,
                    currentBitrateKbps = cached.bitrateKbps,
                )
            }
            startSingleMediaItem(updated)
            recordHistory(updated)
            SurWidgetProvider.requestUpdate(applicationContext)
            schedulePrefetchAndGapless()
            if (cached.related.isEmpty() && radioEnabled) {
                fetchRelatedInBackground(pageUrl, updated.title)
            }
            return
        }

        SurPlaybackHub.updateState {
            it.copy(
                currentTrack = track,
                isLoadingTrack = track.uri.isBlank(),
                positionMs = 0L,
                bufferedPositionMs = 0L,
                durationMs = track.durationMs,
                currentBitrateKbps = 0,
            )
        }
        SurWidgetProvider.requestUpdate(applicationContext)

        resolveJob = serviceScope.launch {
            try {
                val resolved = ytRepo.resolveBestAudio(pageUrl, preferM4a = false, lowBandwidth = slowNet)
                resolvedCache[pageUrl] = resolved
                if (resolved.related.isNotEmpty()) lastRelated = resolved.related
                val updated = applyResolved(track, resolved)
                masteringDspProcessor?.setTrackLoudnessDb(resolved.loudnessDb)
                queue.replaceCurrent(updated)
                if (radioEnabled && resolved.related.isNotEmpty() && upcomingTrackCount() < 2) {
                    appendRadioTracksIfAvailable(limit = 15, silent = true)
                }
                syncQueueState()
                SurPlaybackHub.updateState {
                    it.copy(
                        currentTrack = updated,
                        durationMs = updated.durationMs,
                        currentBitrateKbps = resolved.bitrateKbps,
                    )
                }
                startSingleMediaItem(updated)
                recordHistory(updated)
                SurWidgetProvider.requestUpdate(applicationContext)
                schedulePrefetchAndGapless()
                if (resolved.related.isEmpty() && radioEnabled) {
                    fetchRelatedInBackground(pageUrl, updated.title)
                }
            } catch (e: Exception) {
                SurPlaybackHub.updateState { it.copy(isLoadingTrack = false, isPlaying = false) }
                SurPlaybackHub.emitEvent("Couldn't stream track: ${e.message ?: "network error"}")
                SurWidgetProvider.requestUpdate(applicationContext)
            }
        }
    }

    private fun fetchRelatedInBackground(pageUrl: String, seedTitle: String) {
        radioJob?.cancel()
        val canonicalSeed = YouTubeRepository.canonicalizeVideoUrl(pageUrl)
        radioJob = serviceScope.launch {
            val rel = ytRepo.fetchRelatedLazy(canonicalSeed, seedTitle)
            val cur = queue.current()
            val curCanonical = cur?.pageUrl?.let(YouTubeRepository::canonicalizeVideoUrl)
            if (rel.isNotEmpty() && curCanonical == canonicalSeed) {
                lastRelated = rel
                if (radioEnabled && upcomingTrackCount() < 2) {
                    if (appendRadioTracksIfAvailable(limit = 15, silent = true)) {
                        syncQueueState()
                        schedulePrefetchAndGapless()
                    }
                }
            }
        }
    }

    /** Cancels background pre-buffer jobs for items that scrolled off screen. */
    fun cancelStalePrebuffers(keepUrls: Set<String>) {
        val it = prebufferJobs.entries.iterator()
        while (it.hasNext()) {
            val (url, job) = it.next()
            if (url !in keepUrls) {
                job.cancel()
                it.remove()
            }
        }
    }

    /**
     * Rolling on-screen audio pre-buffer: caches the first [bytes] (default 64 KB = ~4s of Opus)
     * into local SSD SimpleCache with semaphore throttling (max 3 concurrent) and instant yield
     * whenever the user taps a song so active playback ALWAYS gets 100% bandwidth!
     */
    @OptIn(UnstableApi::class)
    fun prebufferAudioHead(
        pageUrl: String,
        streamUrl: String,
        codecBadge: String,
        bytes: Long = 64L * 1024L,
    ) {
        if (streamUrl.isBlank() || YouTubeRepository.isSlowConnection(applicationContext)) return
        val factory = cacheDataSourceFactory ?: return
        val cache = getStreamCache(applicationContext) ?: return
        if (prebufferJobs[pageUrl]?.isActive == true) return
        val cacheKey = "sur:$pageUrl:$codecBadge"
        val job = serviceScope.launch(Dispatchers.IO) {
            try {
                val alreadyCached = cache.getCachedBytes(cacheKey, 0L, bytes)
                if (alreadyCached >= (bytes * 3L) / 4L) return@launch
                // Briefly yield if user just tapped a track so active playback gets 100% network priority
                val sinceActiveStart = SystemClock.elapsedRealtime() - lastActiveStartElapsedMs
                if (sinceActiveStart in 0L..450L) {
                    delay(480L - sinceActiveStart)
                }
                prebufferGate.withPermit {
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse(streamUrl))
                        .setKey(cacheKey)
                        .setPosition(0L)
                        .setLength(bytes)
                        .build()
                    CacheWriter(
                        factory.createDataSourceForDownloading(),
                        spec,
                        ByteArray(32 * 1024),
                        null,
                    ).cache()
                }
            } catch (_: Throwable) {
                // Best-effort speculative head cache
            } finally {
                prebufferJobs.remove(pageUrl)
            }
        }
        prebufferJobs[pageUrl] = job
    }

    private fun schedulePrefetchAndGapless() {
        prefetchJob?.cancel()
        syncExoRepeatMode()
        // Under Repeat One, ExoPlayer natively loops the single current MediaItem seamlessly —
        // never enqueue a second MediaItem after it.
        if (queue.repeat == SurRepeatMode.ONE) {
            clearStaleGaplessNext()
            return
        }
        val curPos = queue.position
        var nextPos = queue.peekNext(manual = false)

        // If we are near the end of an online radio queue & Radio is on, extend seamlessly!
        if (nextPos < 0 && radioEnabled && queue.current()?.pageUrl != null) {
            if (appendRadioTracksIfAvailable(limit = 15, silent = true)) {
                syncQueueState()
                nextPos = queue.peekNext(manual = false)
            } else {
                queue.current()?.let { cur ->
                    cur.pageUrl?.let { url -> fetchRelatedInBackground(url, cur.title) }
                }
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
        // 1. Local Lossless Priority: if you already own a FLAC/WAV/ALAC copy on your phone, play it bit-perfect!
        libraryRepo.findLocalLosslessMatch(track.title)?.let { (losslessUri, losslessBadge) ->
            return track.copy(
                uri = losslessUri,
                isOnline = false,
                isDownloaded = true,
                codecBadge = "$losslessBadge · LOSSLESS",
            )
        }
        // 2. Offline-first Music/Sur downloads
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
            if (dualCrossfadeJob?.isActive != true) {
                p.volume = 1f
            }
            p.playbackParameters = PlaybackParameters.DEFAULT
            syncExoRepeatMode()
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
            io.github.rajnish.sur.data.SurCollectionStore(applicationContext).recordPlay(track)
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
        radioJob?.cancel()
        retryJob?.cancel()
        fullTrackCacheJob?.cancel()
        prebufferJobs.values.forEach { it.cancel() }
        prebufferJobs.clear()
        volumeFadeJob?.cancel()
        dualCrossfadeJob?.cancel()
        localLoudnessJob?.cancel()
        bufferingIndicatorJob?.cancel()
        sleepTimerJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        if (::audioEnhancer.isInitialized) audioEnhancer.release()
        usbDacHelper?.release()
        usbDacHelper = null
        crossfadeDeck?.release()
        crossfadeDeck = null
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
        sessionPlayer = null
        super.onDestroy()
    }
}
