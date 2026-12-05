package io.github.rajnish.sur.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.rajnish.sur.R
import io.github.rajnish.sur.data.SurSyncServerState
import io.github.rajnish.sur.data.SurUpdateUiState
import io.github.rajnish.sur.model.LyricsResult
import io.github.rajnish.sur.model.SleepTimerState
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurHistoryItem
import io.github.rajnish.sur.model.SurPlaylist
import io.github.rajnish.sur.model.SurPlaylistImport
import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurSavedTrack
import io.github.rajnish.sur.model.SurSearchResult
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.model.stableKey
import io.github.rajnish.sur.playback.SurSoundProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private fun View.surTick() {
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

private fun View.surTap() {
    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurApp(
    viewModel: SurViewModel,
    onPickFiles: () -> Unit,
    onRequestAudioPermission: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAudioStudioSheet by remember { mutableStateOf(false) }
    var playlistPickerTrack by remember { mutableStateOf<SurTrack?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<SurTrack?>(null) }

    val accent by animateColorAsState(state.accentColor, tween(450), label = "accent")
    val tint by animateColorAsState(state.tintColor, tween(550), label = "tint")

    LaunchedEffect(Unit) {
        viewModel.messages.collectLatest { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(showLyrics, state.currentTrack?.id) {
        if (showLyrics && state.currentTrack != null) {
            viewModel.loadLyricsForCurrent()
        }
    }

    val anyModalOpen = showQueueSheet || showSleepSheet || showSettingsSheet || showAudioStudioSheet ||
        playlistPickerTrack != null || state.importedPlaylist != null

    // Back navigation priority: Modals -> Lyrics -> Now Playing -> Library tab -> Exit
    BackHandler(enabled = selectedTab != 0 && !showNowPlaying && !anyModalOpen) {
        selectedTab = 0
    }
    BackHandler(enabled = showNowPlaying && !showLyrics && !anyModalOpen) {
        showNowPlaying = false
    }
    BackHandler(enabled = showNowPlaying && showLyrics && !anyModalOpen) {
        showLyrics = false
    }
    BackHandler(enabled = showQueueSheet) { showQueueSheet = false }
    BackHandler(enabled = showSleepSheet) { showSleepSheet = false }
    BackHandler(enabled = showSettingsSheet) { showSettingsSheet = false }
    BackHandler(enabled = showAudioStudioSheet) { showAudioStudioSheet = false }
    BackHandler(enabled = playlistPickerTrack != null) { playlistPickerTrack = null }
    BackHandler(enabled = state.importedPlaylist != null) { viewModel.dismissImportedPlaylist() }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0F))) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = Color(0xFFF3F2F8),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column(modifier = Modifier.background(Color(0xFF0E0E15))) {
                    AnimatedVisibility(
                        visible = state.currentTrack != null,
                        enter = slideInVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            initialOffsetY = { it },
                        ) + fadeIn(tween(180)),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(150)),
                    ) {
                        state.currentTrack?.let { track ->
                            MiniPlayerBar(
                                track = track,
                                isPlaying = state.isPlaying,
                                isLoading = state.isLoadingTrack,
                                positionMs = state.positionMs,
                                durationMs = state.durationMs,
                                accent = accent,
                                tint = tint,
                                onExpand = { showNowPlaying = true },
                                onPlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::skipNext,
                                onPrev = viewModel::skipPrevious,
                            )
                        }
                    }
                    NavigationBar(
                        containerColor = Color(0xFF0E0E15),
                        tonalElevation = 0.dp,
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accent,
                            selectedTextColor = accent,
                            indicatorColor = accent.copy(alpha = 0.18f),
                            unselectedIconColor = Color(0xFF9E9BB2),
                            unselectedTextColor = Color(0xFF9E9BB2),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = "Library") },
                            label = { Text("Library") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                            label = { Text("Search") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.History, contentDescription = "History") },
                            label = { Text("History") },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(tint.copy(alpha = 0.28f), Color(0xFF0A0A0F)),
                            endY = 700f,
                        ),
                    )
                    .padding(innerPadding),
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val slideIn = slideInHorizontally(
                            animationSpec = spring(
                                dampingRatio = 0.92f,
                                stiffness = 540f,
                            ),
                            initialOffsetX = { if (forward) it / 8 else -it / 8 },
                        ) + fadeIn(tween(180, easing = FastOutSlowInEasing))
                        val slideOut = slideOutHorizontally(
                            animationSpec = tween(140, easing = FastOutSlowInEasing),
                            targetOffsetX = { if (forward) -it / 10 else it / 10 },
                        ) + fadeOut(tween(120))
                        slideIn togetherWith slideOut
                    },
                    label = "tab_content",
                ) { tab ->
                    when (tab) {
                        0 -> LibraryTab(
                            state = state,
                            accent = accent,
                            onPlayTracks = { list, idx ->
                                viewModel.playQueue(list, idx)
                            },
                            onPlayNext = viewModel::playNextTrack,
                            onPlayHistory = { item ->
                                viewModel.playHistoryItem(item)
                            },
                            onWarmTouch = viewModel::prewarmOnTouch,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onCreatePlaylist = {
                                pendingTrackForNewPlaylist = null
                                showCreatePlaylistDialog = true
                            },
                            onDeletePlaylist = viewModel::deletePlaylist,
                            onRemoveFromPlaylist = viewModel::removeTrackFromPlaylist,
                            onOpenSettings = { showSettingsSheet = true },
                            onOpenSearch = { selectedTab = 1 },
                            onPickFiles = onPickFiles,
                            onRefresh = viewModel::refreshLibrary,
                            onRequestAudioPermission = onRequestAudioPermission,
                        )

                        1 -> SearchTab(
                            state = state,
                            accent = accent,
                            onQueryChange = viewModel::onSearchQueryChanged,
                            onSearch = { viewModel.runOnlineSearch() },
                            onSelectSuggestion = viewModel::selectSearchSuggestion,
                            onFillSuggestion = viewModel::fillSearchSuggestion,
                            onRemoveRecentSearch = viewModel::removeRecentSearch,
                            onClearRecentSearches = viewModel::clearRecentSearches,
                            onLoadMore = viewModel::loadMoreSearchResults,
                            onWarmTouch = viewModel::prewarmOnTouch,
                            onPrewarmVisible = viewModel::prewarmVisibleSearchResults,
                            onPlay = { res ->
                                viewModel.playSearchResult(res)
                            },
                            onPlayNext = { res ->
                                viewModel.playNextTrack(
                                    SurTrack(
                                        id = "online:${res.pageUrl}",
                                        title = res.title,
                                        artist = res.artist,
                                        uri = "",
                                        isOnline = true,
                                        pageUrl = res.pageUrl,
                                        artworkUri = res.thumbnailUrl,
                                        durationMs = (res.durationSecs.coerceAtLeast(0L)) * 1000L,
                                    ),
                                )
                            },
                            onAddQueue = viewModel::addSearchResultToQueue,
                            onDownload = { res -> viewModel.downloadOnline(res.pageUrl, res.title) },
                        )

                        2 -> HistoryTab(
                            state = state,
                            accent = accent,
                            onPlayHistory = { item ->
                                viewModel.playHistoryItem(item)
                            },
                            onPlayNext = viewModel::playNextTrack,
                            onWarmTouch = viewModel::prewarmOnTouch,
                            onPlayDownloaded = { list, idx ->
                                viewModel.playQueue(list, idx)
                            },
                            onClearHistory = viewModel::clearHistory,
                        )
                    }
                }
            }
        }

        // Full-screen Now Playing overlay with 120Hz spring morph enter/exit
        AnimatedVisibility(
            visible = showNowPlaying && state.currentTrack != null,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 380f,
                ),
                initialOffsetY = { (it * 0.45f).roundToInt() },
            ) + scaleIn(
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 380f,
                ),
                initialScale = 0.93f,
            ) + fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = slideOutVertically(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                targetOffsetY = { (it * 0.40f).roundToInt() },
            ) + scaleOut(
                animationSpec = tween(210, easing = FastOutSlowInEasing),
                targetScale = 0.94f,
            ) + fadeOut(tween(170)),
        ) {
            state.currentTrack?.let { track ->
                NowPlayingScreen(
                    track = track,
                    state = state,
                    audioEnergyFlow = viewModel.audioEnergy,
                    accent = accent,
                    tint = tint,
                    showLyrics = showLyrics,
                    onToggleLyrics = { showLyrics = !showLyrics },
                    onCollapse = {
                        showLyrics = false
                        showNowPlaying = false
                    },
                    onPlayPause = viewModel::togglePlayPause,
                    onNext = viewModel::skipNext,
                    onPrev = viewModel::skipPrevious,
                    onSeek = viewModel::seekTo,
                    onSeekBy = viewModel::seekBy,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeat,
                    onOpenQueue = { showQueueSheet = true },
                    onOpenSleepTimer = { showSleepSheet = true },
                    onCycleSoundProfile = { showAudioStudioSheet = true },
                    onToggleFavorite = { viewModel.toggleFavorite(track) },
                    onSaveOffline = {
                        track.pageUrl?.let { url -> viewModel.downloadOnline(url, track.title) }
                    },
                )
            }
        }

        SurBottomSheet(
            visible = showQueueSheet,
            onDismiss = { showQueueSheet = false },
        ) {
            QueueSheetContent(
                queue = state.queue,
                activeIndex = state.queuePosition,
                radioEnabled = state.radioEnabled,
                accent = accent,
                onToggleRadio = viewModel::toggleRadio,
                onMove = viewModel::moveQueueItem,
                onRemove = viewModel::removeQueueItem,
                onJump = { idx ->
                    viewModel.jumpToQueueIndex(idx)
                    showQueueSheet = false
                },
            )
        }

        SurBottomSheet(
            visible = showSleepSheet,
            onDismiss = { showSleepSheet = false },
        ) {
            SleepTimerSheetContent(
                sleepTimer = state.sleepTimer,
                crossfadeSecs = state.crossfadeSecs,
                skipSilence = state.skipSilence,
                hasCurrentTrack = state.currentTrack != null,
                accent = accent,
                onSelectMinutes = { mins ->
                    viewModel.setSleepTimerMinutes(mins)
                    showSleepSheet = false
                },
                onSelectEndOfTrack = {
                    viewModel.setSleepTimerEndOfTrack()
                    showSleepSheet = false
                },
                onCancelTimer = {
                    viewModel.cancelSleepTimer()
                    showSleepSheet = false
                },
                onCycleCrossfade = viewModel::cycleCrossfade,
                onToggleSkipSilence = viewModel::toggleSkipSilence,
                onAddCurrentToPlaylist = {
                    showSleepSheet = false
                    playlistPickerTrack = state.currentTrack
                },
            )
        }

        SurBottomSheet(
            visible = showSettingsSheet,
            onDismiss = { showSettingsSheet = false },
        ) {
            SettingsSheetContent(
                updateState = state.updateState,
                soundProfile = state.soundProfile,
                crossfadeSecs = state.crossfadeSecs,
                skipSilence = state.skipSilence,
                radioEnabled = state.radioEnabled,
                syncState = state.syncServerState,
                accent = accent,
                onCheckUpdate = viewModel::checkForAppUpdate,
                onDownloadUpdate = viewModel::downloadAndInstallUpdate,
                onCycleSoundProfile = {
                    showSettingsSheet = false
                    showAudioStudioSheet = true
                },
                onCycleCrossfade = viewModel::cycleCrossfade,
                onToggleSkipSilence = viewModel::toggleSkipSilence,
                onToggleRadio = viewModel::toggleRadio,
                onToggleSyncServer = viewModel::toggleSyncServer,
                onClearCache = viewModel::clearAppCache,
            )
        }

        SurBottomSheet(
            visible = showAudioStudioSheet,
            onDismiss = { showAudioStudioSheet = false },
        ) {
            AudioStudioSheetContent(
                config = state.audioConfig,
                signalInfo = state.signalInfo,
                outputRoute = state.outputRoute,
                codecBadge = state.currentTrack?.codecBadge.orEmpty(),
                bitrateKbps = state.currentBitrateKbps,
                accent = accent,
                onSelectProfile = viewModel::setSoundProfile,
                onSetBand = viewModel::setCustomEqBand,
                onApplyPreset = viewModel::applyHeadphonePreset,
                onImportAutoEq = viewModel::importAutoEqText,
                onResetEq = viewModel::resetCustomEq,
                onSetStereoWidth = viewModel::setStereoWidth,
                onSetCrossfeed = viewModel::setCrossfeedMode,
                onToggleLoudnessNorm = viewModel::toggleLoudnessNorm,
                onToggleBitPerfectUsb = viewModel::toggleBitPerfectUsb,
                onToggleAnalogWarmth = viewModel::toggleAnalogWarmth,
            )
        }

        var lastPickerTrack by remember { mutableStateOf<SurTrack?>(null) }
        if (playlistPickerTrack != null) lastPickerTrack = playlistPickerTrack
        SurBottomSheet(
            visible = playlistPickerTrack != null,
            onDismiss = { playlistPickerTrack = null },
        ) {
            lastPickerTrack?.let { targetTrack ->
                PlaylistPickerSheetContent(
                    track = targetTrack,
                    playlists = state.playlists,
                    accent = accent,
                    onSelectPlaylist = { plId ->
                        viewModel.addTrackToPlaylist(plId, targetTrack)
                        playlistPickerTrack = null
                    },
                    onCreateNew = {
                        pendingTrackForNewPlaylist = targetTrack
                        playlistPickerTrack = null
                        showCreatePlaylistDialog = true
                    },
                )
            }
        }

        var lastImportedPlaylist by remember { mutableStateOf<SurPlaylistImport?>(null) }
        if (state.importedPlaylist != null) lastImportedPlaylist = state.importedPlaylist
        SurBottomSheet(
            visible = state.importedPlaylist != null,
            onDismiss = viewModel::dismissImportedPlaylist,
        ) {
            lastImportedPlaylist?.let { imported ->
                ImportedPlaylistSheetContent(
                    imported = imported,
                    accent = accent,
                    onPlayAll = { viewModel.playImportedPlaylist(shuffle = false) },
                    onShuffle = { viewModel.playImportedPlaylist(shuffle = true) },
                    onSavePlaylist = viewModel::saveImportedPlaylist,
                    onDownloadAll = viewModel::downloadImportedPlaylist,
                )
            }
        }

        if (showCreatePlaylistDialog) {
            var newName by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                containerColor = Color(0xFF181824),
                titleContentColor = Color.White,
                textContentColor = Color.White,
                title = { Text("New Playlist", fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        placeholder = { Text("e.g. Late Night, Gym, Drive") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val initial = pendingTrackForNewPlaylist?.let { listOf(it) } ?: emptyList()
                            viewModel.createPlaylist(newName, initial)
                            pendingTrackForNewPlaylist = null
                            showCreatePlaylistDialog = false
                        },
                    ) {
                        Text("Create", color = accent, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistDialog = false }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                    }
                },
            )
        }
    }
}

@Composable
private fun LibraryTab(
    state: SurUiState,
    accent: Color,
    onPlayTracks: (List<SurTrack>, Int) -> Unit,
    onPlayNext: (SurTrack) -> Unit,
    onPlayHistory: (SurHistoryItem) -> Unit,
    onWarmTouch: (String?) -> Unit,
    onToggleFavorite: (SurTrack) -> Unit,
    onCreatePlaylist: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onPickFiles: () -> Unit,
    onRefresh: () -> Unit,
    onRequestAudioPermission: () -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var expandedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val heroBitmap = remember(context) { SurLocalArtwork.heroImageBitmap(context) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Sur",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPickFiles) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Open Music Files", tint = Color.White)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Library", tint = Color.White)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = "Settings & Updates",
                        tint = if (state.syncServerState.running || state.updateState.info?.isUpdateAvailable == true) accent else Color.White,
                    )
                }
            }
        }

        item {
            val chipColors = surChipColors(accent)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter == 0,
                    onClick = { filter = 0 },
                    colors = chipColors,
                    border = surChipBorder(filter == 0, accent),
                    label = { Text("Downloaded (${state.downloadedTracks.size})") },
                )
                FilterChip(
                    selected = filter == 2,
                    onClick = { filter = 2 },
                    colors = chipColors,
                    border = surChipBorder(filter == 2, accent),
                    label = { Text("Favorites (${state.favorites.size})") },
                )
                FilterChip(
                    selected = filter == 3,
                    onClick = { filter = 3 },
                    colors = chipColors,
                    border = surChipBorder(filter == 3, accent),
                    label = { Text("Playlists (${state.playlists.size})") },
                )
                FilterChip(
                    selected = filter == 4,
                    onClick = { filter = 4 },
                    colors = chipColors,
                    border = surChipBorder(filter == 4, accent),
                    label = { Text("Most Played") },
                )
                FilterChip(
                    selected = filter == 1,
                    onClick = {
                        filter = 1
                        if (!state.hasAudioPermission) onRequestAudioPermission()
                    },
                    colors = chipColors,
                    border = surChipBorder(filter == 1, accent),
                    label = { Text("On Device (${state.deviceTracks.size})") },
                )
            }
        }

        if (filter == 0) {
            val hasDownloads = state.downloadedTracks.isNotEmpty()

            if (hasDownloads && heroBitmap == null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Saved in Music/Sur",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${state.downloadedTracks.size} offline tracks with cover art",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(onClick = { onPlayTracks(state.downloadedTracks, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play All")
                        }
                    }
                }
            } else {
                item {
                    val count = state.downloadedTracks.size
                    Surface(
                        shape = RoundedCornerShape(if (heroBitmap != null) 24.dp else 22.dp),
                        color = if (heroBitmap != null) Color(0xFF12121B) else Color(0xFF151520),
                        contentColor = Color(0xFFF3F2F8),
                        border = if (heroBitmap != null) BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (heroBitmap != null) {
                                Image(
                                    bitmap = heroBitmap,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillWidth,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.00f to Color.Transparent,
                                                0.46f to Color(0x140C0C14),
                                                0.62f to Color(0xBD0C0C14),
                                                0.78f to Color(0xF50C0C14),
                                                1.00f to Color(0xFF0C0C14),
                                            ),
                                        ),
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (heroBitmap != null) 18.dp else 22.dp,
                                        end = if (heroBitmap != null) 18.dp else 22.dp,
                                        top = if (heroBitmap != null) 160.dp else 22.dp,
                                        bottom = if (heroBitmap != null) 16.dp else 22.dp,
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(if (heroBitmap != null) 8.dp else 10.dp),
                            ) {
                                if (heroBitmap == null) {
                                    Box(
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(accent.copy(alpha = 0.24f), Color(0xFF151520)),
                                                ),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.sur_default_vinyl),
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(accent),
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().padding(4.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "Listen Without Clutter",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (hasDownloads) {
                                        "$count offline ${if (count == 1) "track" else "tracks"} · Saved in Music/Sur"
                                    } else {
                                        "Play local music or search & save best-quality audio with cover art to Music/Sur"
                                    },
                                    style = if (heroBitmap != null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                    color = if (heroBitmap != null) Color(0xFFE0DDEA) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            if (hasDownloads) onPlayTracks(state.downloadedTracks, 0) else onOpenSearch()
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = Color(0xFF0A0A0F),
                                        ),
                                    ) {
                                        Icon(
                                            if (hasDownloads) Icons.Rounded.PlayArrow else Icons.Rounded.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (hasDownloads) "Play All" else "Search Online",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            if (hasDownloads) onPlayTracks(state.downloadedTracks.shuffled(), 0) else onPickFiles()
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        colors = if (heroBitmap != null) {
                                            ButtonDefaults.filledTonalButtonColors(
                                                containerColor = Color(0xCC1B1B29),
                                                contentColor = Color.White,
                                            )
                                        } else {
                                            ButtonDefaults.filledTonalButtonColors()
                                        },
                                        border = if (heroBitmap != null) BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)) else null,
                                    ) {
                                        Icon(
                                            if (hasDownloads) Icons.Rounded.Shuffle else Icons.Rounded.FolderOpen,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (hasDownloads) "Shuffle" else "Open Files",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Zero-Account Discovery Shelf: Quick Picks / Jump Back In (instant local + background related)
            if (state.quickPicks.isNotEmpty()) {
                val pickTracks = state.quickPicks.map { it.toTrack() }
                item(key = "quick_picks_shelf") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Quick Picks",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                                Text(
                                    text = "Jump back in & similar picks",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { onPlayTracks(pickTracks, 0) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("Play Mix", color = accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 6.dp),
                        ) {
                            itemsIndexed(pickTracks, key = { i, t -> "qp:${t.id}:$i" }) { idx, track ->
                                QuickPickCard(
                                    track = track,
                                    isActive = state.currentTrack?.id == track.id,
                                    isPlaying = state.isPlaying,
                                    accent = accent,
                                    onWarmTouch = { onWarmTouch(track.pageUrl) },
                                    onClick = { onPlayTracks(pickTracks, idx) },
                                )
                            }
                        }
                    }
                }
            }

            if (hasDownloads) {
                if (state.quickPicks.isNotEmpty()) {
                    item(key = "downloads_section_header") {
                        Text(
                            text = "Downloaded",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                itemsIndexed(state.downloadedTracks, key = { _, t -> t.id }) { idx, track ->
                    SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                        TrackRow(
                            track = track,
                            isActive = state.currentTrack?.id == track.id,
                            isPlaying = state.isPlaying,
                            accent = accent,
                            onClick = { onPlayTracks(state.downloadedTracks, idx) },
                        )
                    }
                }
            } else {

                if (state.historyItems.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    itemsIndexed(state.historyItems.take(8), key = { i, h -> "${h.id}:$i" }) { _, item ->
                        HistoryRow(
                            item = item,
                            isSavedOffline = item.pageUrl != null && item.pageUrl in state.savedUrls,
                            accent = accent,
                            onWarmTouch = { if (item.isOnline) onWarmTouch(item.pageUrl) },
                            onClick = { onPlayHistory(item) },
                        )
                    }
                } else if (state.deviceTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "On This Device",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    itemsIndexed(state.deviceTracks.take(10), key = { _, t -> t.id }) { idx, track ->
                        SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                            TrackRow(
                                track = track,
                                isActive = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                accent = accent,
                                onClick = { onPlayTracks(state.deviceTracks, idx) },
                            )
                        }
                    }
                }
            }
        } else if (filter == 2) {
            // Favorites ❤️
            val favTracks = state.favorites.map { it.toTrack() }
            if (favTracks.isEmpty()) {
                item {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.FavoriteBorder,
                        title = "No Favorites Yet",
                        subtitle = "Tap the heart on Now Playing to save your favorite songs here.",
                        accent = accent,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${favTracks.size} liked tracks",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = { onPlayTracks(favTracks, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play")
                        }
                        TextButton(onClick = { onPlayTracks(favTracks.shuffled(), 0) }) {
                            Text("Shuffle", color = accent)
                        }
                    }
                }
                itemsIndexed(favTracks, key = { i, t -> "fav:${t.id}:$i" }) { idx, track ->
                    SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                        TrackRow(
                            track = track,
                            isActive = state.currentTrack?.id == track.id,
                            isPlaying = state.isPlaying,
                            accent = accent,
                            onWarmTouch = { if (track.isOnline) onWarmTouch(track.pageUrl) },
                            onClick = { onPlayTracks(favTracks, idx) },
                            trailingContent = {
                                IconButton(onClick = { onToggleFavorite(track) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Favorite, contentDescription = "Unfavorite", tint = accent, modifier = Modifier.size(19.dp))
                                }
                            },
                        )
                    }
                }
            }
        } else if (filter == 3) {
            // Custom Playlists
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.playlists.size} playlists",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = onCreatePlaylist) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
            }
            if (state.playlists.isEmpty()) {
                item {
                    SurEmptyStateCard(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        title = "No Custom Playlists Yet",
                        subtitle = "Create a playlist here or share any YouTube playlist straight to Sur.",
                        accent = accent,
                    )
                }
            } else {
                itemsIndexed(state.playlists, key = { _, p -> p.id }) { _, pl ->
                    val expanded = expandedPlaylistId == pl.id
                    val plTracks = pl.tracks.map { it.toTrack() }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF14141E),
                        border = BorderStroke(1.dp, if (expanded) accent.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.06f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { expandedPlaylistId = if (expanded) null else pl.id },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(
                                        "${pl.tracks.size} ${if (pl.tracks.size == 1) "track" else "tracks"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (plTracks.isNotEmpty()) {
                                    IconButton(onClick = { onPlayTracks(plTracks, 0) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist", tint = accent)
                                    }
                                    IconButton(onClick = { onPlayTracks(plTracks.shuffled(), 0) }) {
                                        Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle playlist", tint = Color.White.copy(alpha = 0.8f))
                                    }
                                }
                                IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist", tint = Color.White.copy(alpha = 0.55f))
                                }
                            }
                            if (expanded) {
                                if (plTracks.isEmpty()) {
                                    Text(
                                        "Empty playlist — add tracks from Now Playing!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    plTracks.forEachIndexed { idx, track ->
                                        val savedKey = pl.tracks[idx].key
                                        TrackRow(
                                            track = track,
                                            isActive = state.currentTrack?.id == track.id,
                                            isPlaying = state.isPlaying,
                                            accent = accent,
                                            onWarmTouch = { if (track.isOnline) onWarmTouch(track.pageUrl) },
                                            onClick = { onPlayTracks(plTracks, idx) },
                                            trailingContent = {
                                                IconButton(
                                                    onClick = { onRemoveFromPlaylist(pl.id, savedKey) },
                                                    modifier = Modifier.size(30.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (filter == 4) {
            // Most Played auto-mix
            val topTracks = state.mostPlayed.map { it.track.toTrack() }
            if (topTracks.isEmpty()) {
                item {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.MusicNote,
                        title = "No Most Played Yet",
                        subtitle = "Your top tracks will appear here automatically as you listen.",
                        accent = accent,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Top ${topTracks.size} Most Played",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = { onPlayTracks(topTracks, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play Mix")
                        }
                    }
                }
                itemsIndexed(state.mostPlayed, key = { i, s -> "top:${s.track.key}:$i" }) { idx, stat ->
                    val track = stat.track.toTrack()
                    SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                        TrackRow(
                            track = track,
                            isActive = state.currentTrack?.id == track.id,
                            isPlaying = state.isPlaying,
                            accent = accent,
                            onWarmTouch = { if (track.isOnline) onWarmTouch(track.pageUrl) },
                            onClick = { onPlayTracks(topTracks, idx) },
                            trailingContent = {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accent.copy(alpha = 0.18f),
                                ) {
                                    Text(
                                        text = "${stat.count}×",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        } else {
            if (!state.hasAudioPermission && state.deviceTracks.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF151520),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("Allow Music Access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Grant audio permission to browse all local songs on your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(onClick = onRequestAudioPermission) {
                                Text("Grant Access")
                            }
                        }
                    }
                }
            } else if (state.deviceTracks.isEmpty()) {
                item {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.FolderOpen,
                        title = "No Local Audio Found",
                        subtitle = "Add music files to your device or tap the folder icon above to open tracks.",
                        accent = accent,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${state.deviceTracks.size} tracks on device",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onPlayTracks(state.deviceTracks, 0) }) {
                            Text("Play All")
                        }
                    }
                }
                itemsIndexed(state.deviceTracks, key = { _, t -> t.id }) { idx, track ->
                    SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                        TrackRow(
                            track = track,
                            isActive = state.currentTrack?.id == track.id,
                            isPlaying = state.isPlaying,
                            accent = accent,
                            onClick = { onPlayTracks(state.deviceTracks, idx) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPickCard(
    track: SurTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    accent: Color,
    onWarmTouch: () -> Unit,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "qp_scale",
    )
    val displayTitle = remember(track.title) {
        if ('_' in track.title && !track.title.contains(' ')) {
            track.title.replace('_', ' ').trim()
        } else {
            track.title
        }
    }
    Column(
        modifier = Modifier
            .width(124.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(track.pageUrl) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onWarmTouch()
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    view.surTick()
                    onClick()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .size(124.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF191926)),
        ) {
            ArtworkThumbnail(
                uri = track.artworkUri,
                size = 124.dp,
                seed = "${track.title}|${track.artist}",
                cornerRadius = 16.dp,
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.34f)),
                    contentAlignment = Alignment.Center,
                ) {
                    LiveEqualizerBars(isPlaying = isPlaying, accent = accent)
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isActive) accent else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (track.subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchTab(
    state: SurUiState,
    accent: Color,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onFillSuggestion: (String) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onLoadMore: () -> Unit,
    onWarmTouch: (String?) -> Unit,
    onPrewarmVisible: (List<String>) -> Unit,
    onPlay: (SurSearchResult) -> Unit,
    onPlayNext: (SurSearchResult) -> Unit,
    onAddQueue: (SurSearchResult) -> Unit,
    onDownload: (SurSearchResult) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    // Quietly pre-resolve visible Search results as user scrolls so tapping ANY row is instant!
    LaunchedEffect(listState, state.searchResults) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                state.searchResults.getOrNull(info.index)?.pageUrl
            }
        }
            .distinctUntilChanged()
            .collectLatest { urls ->
                if (urls.isNotEmpty()) onPrewarmVisible(urls)
            }
    }

    // Trigger infinite-scroll pagination automatically when user scrolls within 5 items of the bottom
    val shouldLoadMore by remember(state.searchResults.size, state.hasMoreSearchResults, state.isLoadingMoreSearch) {
        derivedStateOf {
            if (!state.hasMoreSearchResults || state.isLoadingMoreSearch || state.searchResults.isEmpty()) {
                false
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= state.searchResults.lastIndex - 5
            }
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Search Online",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (state.searchResults.isNotEmpty()) {
                Text(
                    text = "${state.searchResults.size} results",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.56f),
                )
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    "Search songs, artists, or URL",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.78f)) },
            trailingIcon = {
                if (state.isSearching || state.isImportingPlaylist) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent)
                } else if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.78f))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                onSearch()
            }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = accent,
                focusedContainerColor = Color(0xFF151520),
                unfocusedContainerColor = Color(0xFF151520),
                focusedBorderColor = accent,
                unfocusedBorderColor = Color(0xFF282738),
            ),
        )

        // YouTube-style live autocomplete suggestions dropdown while typing
        AnimatedVisibility(
            visible = state.searchSuggestions.isNotEmpty(),
            enter = expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(130)) + fadeOut(tween(100)),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF151520),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    state.searchSuggestions.forEachIndexed { idx, suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboard?.hide()
                                    onSelectSuggestion(suggestion)
                                }
                                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = suggestion,
                                color = Color.White.copy(alpha = 0.92f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onFillSuggestion(suggestion) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.NorthWest,
                                    contentDescription = "Fill search",
                                    tint = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        if (idx < state.searchSuggestions.lastIndex) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.05f),
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.searchError != null) {
            Text(
                text = state.searchError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (state.searchResults.isEmpty() && !state.isSearching && state.searchError == null && state.searchSuggestions.isEmpty()) {
            if (state.recentSearches.isNotEmpty() && state.searchQuery.isBlank()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Recent Searches",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onClearRecentSearches) {
                            Text("Clear", color = accent)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF151520),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            state.recentSearches.forEachIndexed { idx, recent ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            keyboard?.hide()
                                            onSelectSuggestion(recent)
                                        }
                                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.52f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = recent,
                                        color = Color.White.copy(alpha = 0.90f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { onRemoveRecentSearch(recent) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove",
                                            tint = Color.White.copy(alpha = 0.45f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                if (idx < state.recentSearches.lastIndex) {
                                    HorizontalDivider(
                                        color = Color.White.copy(alpha = 0.05f),
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().padding(bottom = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.Public,
                        title = "Search Songs, Artists & Playlists",
                        subtitle = "Paste a YouTube link, share straight to Sur, or swipe right on any song to Play Next.",
                        accent = accent,
                    )
                }
            }
        } else if (state.searchResults.isNotEmpty()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                itemsIndexed(state.searchResults, key = { i, r -> "${r.pageUrl}:$i" }) { _, res ->
                    val progress = state.downloadProgress[res.pageUrl]
                    val isSaved = res.pageUrl in state.savedUrls
                    Box(modifier = Modifier.animateItem()) {
                        SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(res) }) {
                            SearchResultRow(
                                result = res,
                                downloadProgress = progress,
                                isSaved = isSaved,
                                accent = accent,
                                onWarmTouch = { onWarmTouch(res.pageUrl) },
                                onPlay = { onPlay(res) },
                                onAddQueue = { onAddQueue(res) },
                                onDownload = { onDownload(res) },
                            )
                        }
                    }
                }
                if (state.isLoadingMoreSearch || state.hasMoreSearchResults) {
                    item(key = "load_more_footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isLoadingMoreSearch) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accent,
                                    )
                                    Text(
                                        text = "Loading more results…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.65f),
                                    )
                                }
                            } else {
                                TextButton(onClick = onLoadMore) {
                                    Text("Load more results", color = accent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(
    state: SurUiState,
    accent: Color,
    onPlayHistory: (SurHistoryItem) -> Unit,
    onPlayNext: (SurTrack) -> Unit,
    onWarmTouch: (String?) -> Unit,
    onPlayDownloaded: (List<SurTrack>, Int) -> Unit,
    onClearHistory: () -> Unit,
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "History",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (mode == 0 && state.historyItems.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear", color = accent)
                }
            } else if (mode == 1 && state.downloadedTracks.isNotEmpty()) {
                TextButton(onClick = { onPlayDownloaded(state.downloadedTracks, 0) }) {
                    Text("Play All", color = accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        val historyChipColors = surChipColors(accent)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == 0,
                onClick = { mode = 0 },
                colors = historyChipColors,
                border = surChipBorder(mode == 0, accent),
                label = { Text("Recent") },
            )
            FilterChip(
                selected = mode == 1,
                onClick = { mode = 1 },
                colors = historyChipColors,
                border = surChipBorder(mode == 1, accent),
                label = { Text("Downloaded") },
            )
        }

        if (mode == 0) {
            if (state.historyItems.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.Center) {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = "No Recent Tracks Yet",
                        subtitle = "Songs you stream or play from your library will appear here.",
                        accent = accent,
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.historyItems, key = { i, h -> "${h.id}:$i" }) { _, item ->
                        val asTrack = SurTrack(
                            id = item.id,
                            title = item.title,
                            artist = item.artist,
                            uri = if (item.isOnline) "" else item.uri,
                            isOnline = item.isOnline,
                            pageUrl = item.pageUrl,
                            artworkUri = item.artworkUri,
                            durationMs = item.durationMs,
                            codecBadge = item.codecBadge,
                        )
                        SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(asTrack) }) {
                            HistoryRow(
                                item = item,
                                isSavedOffline = item.pageUrl != null && item.pageUrl in state.savedUrls,
                                accent = accent,
                                onWarmTouch = { if (item.isOnline) onWarmTouch(item.pageUrl) },
                                onClick = { onPlayHistory(item) },
                            )
                        }
                    }
                }
            }
        } else {
            if (state.downloadedTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.Center) {
                    SurEmptyStateCard(
                        icon = Icons.Rounded.Download,
                        title = "No Downloaded Tracks Yet",
                        subtitle = "Tap the download icon on any online song to save it offline to Music/Sur.",
                        accent = accent,
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.downloadedTracks, key = { _, t -> t.id }) { idx, track ->
                        SwipeToPlayNextRow(accent = accent, onPlayNext = { onPlayNext(track) }) {
                            TrackRow(
                                track = track,
                                isActive = state.currentTrack?.id == track.id,
                                isPlaying = state.isPlaying,
                                accent = accent,
                                onClick = { onPlayDownloaded(state.downloadedTracks, idx) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun surChipColors(accent: Color) = FilterChipDefaults.filterChipColors(
    containerColor = Color(0xFF14141E),
    labelColor = Color(0xFFC5C2D6),
    iconColor = Color(0xFFC5C2D6),
    selectedContainerColor = accent.copy(alpha = 0.20f),
    selectedLabelColor = accent,
    selectedLeadingIconColor = accent,
)

@Composable
private fun surChipBorder(selected: Boolean, accent: Color) = BorderStroke(
    width = 1.dp,
    color = if (selected) accent.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.10f),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToPlayNextRow(
    accent: Color,
    onPlayNext: () -> Unit,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) {
                view.surTap()
                onPlayNext()
            }
            false // Spring smoothly right back into place like Spotify!
        },
        positionalThreshold = { totalDistance -> totalDistance * 0.28f },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            // Only reveal "Play Next" while actively dragging right — NEVER bleed behind resting rows!
            val isSwipingRight = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd &&
                dismissState.progress > 0.02f &&
                dismissState.progress < 1f
            if (isSwipingRight) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.22f).compositeOver(Color(0xFF0E0E15)))
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.QueuePlayNext, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        Text("Play Next", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = accent)
                    }
                }
            }
        },
        content = { content() },
    )
}

@Composable
private fun LiveEqualizerBars(
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "eq")
    val b1 by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b1",
    )
    val b2 by infinite.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "b2",
    )
    val b3 by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
        label = "b3",
    )
    val heights = if (isPlaying) listOf(b1, b2, b3) else listOf(0.32f, 0.50f, 0.28f)
    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((16f * frac).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
        }
    }
}

@Composable
private fun TrackRow(
    track: SurTrack,
    isActive: Boolean,
    accent: Color,
    onClick: () -> Unit,
    isPlaying: Boolean = true,
    onWarmTouch: () -> Unit = {},
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "row_scale",
    )
    val rowBg = if (isActive) {
        accent.copy(alpha = 0.16f).compositeOver(Color(0xFF14141E))
    } else {
        Color(0xFF14141E)
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = rowBg,
        border = if (isActive) BorderStroke(1.dp, accent.copy(alpha = 0.24f)) else null,
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(
                if (track.isOnline && !track.pageUrl.isNullOrBlank()) {
                    Modifier.pointerInput(track.pageUrl) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            onWarmTouch()
                        }
                    }
                } else {
                    Modifier
                },
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    view.surTick()
                    onClick()
                },
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkThumbnail(uri = track.artworkUri, size = 46.dp, seed = "${track.title}|${track.artist}")
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = if (isActive) accent else Color.White,
                )
                val sub = buildString {
                    if (track.subtitle.isNotBlank()) append(track.subtitle)
                    if (track.codecBadge.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(track.codecBadge)
                    }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (track.durationMs > 0L) {
                Text(
                    text = SurFormatters.formatTime(track.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isActive) {
                LiveEqualizerBars(isPlaying = isPlaying, accent = accent)
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
private fun HistoryRow(
    item: SurHistoryItem,
    isSavedOffline: Boolean,
    accent: Color,
    onWarmTouch: () -> Unit = {},
    onClick: () -> Unit,
) {
    val view = LocalView.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF14141E),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(item.pageUrl) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onWarmTouch()
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = {
                view.surTick()
                onClick()
            }),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArtworkThumbnail(uri = item.artworkUri, size = 44.dp, seed = "${item.title}|${item.artist}")
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
                val sub = when {
                    isSavedOffline -> if (item.artist.isNotBlank()) "${item.artist} · Offline" else "Saved Offline"
                    item.isOnline -> if (item.artist.isNotBlank()) "${item.artist} · Online" else "Online Stream"
                    else -> item.artist.ifBlank { item.codecBadge }
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                when {
                    isSavedOffline -> Icons.Rounded.CheckCircle
                    item.isOnline -> Icons.Rounded.Public
                    else -> Icons.Rounded.PlayArrow
                },
                contentDescription = null,
                tint = if (isSavedOffline) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SearchResultRow(
    result: SurSearchResult,
    downloadProgress: Float?,
    isSaved: Boolean,
    accent: Color,
    onWarmTouch: () -> Unit,
    onPlay: () -> Unit,
    onAddQueue: () -> Unit,
    onDownload: () -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "search_row_scale",
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF14141E),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .pointerInput(result.pageUrl) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onWarmTouch()
                }
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    view.surTick()
                    onPlay()
                },
            ),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ArtworkThumbnail(uri = result.thumbnailUrl, size = 48.dp, seed = "${result.title}|${result.artist}")
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
                val dur = SurFormatters.formatSeconds(result.durationSecs)
                val meta = buildString {
                    append(result.artist)
                    if (dur.isNotBlank()) append(" · $dur")
                    if (isSaved) append(" · Offline")
                }
                Text(
                    text = meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSaved) accent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onAddQueue) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to Up Next", tint = Color.White.copy(alpha = 0.85f))
            }
            IconButton(onClick = onDownload, enabled = downloadProgress == null && !isSaved) {
                DownloadStatusIcon(progress = downloadProgress, isSaved = isSaved, accent = accent)
            }
        }
    }
}

@Composable
private fun DownloadStatusIcon(
    progress: Float?,
    isSaved: Boolean,
    accent: Color,
) {
    when {
        progress != null -> {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(26.dp)) {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.4.dp,
                    color = accent,
                    trackColor = Color.White.copy(alpha = 0.16f),
                )
                Text(
                    text = "${(progress * 100).roundToInt()}",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        isSaved -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Saved Offline", tint = accent)
        else -> Icon(Icons.Rounded.Download, contentDescription = "Save Best Audio", tint = Color.White.copy(alpha = 0.88f))
    }
}

@Composable
private fun MiniPlayerBar(
    track: SurTrack,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    tint: Color,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
) {
    val view = LocalView.current
    val rawProgress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val progress by animateFloatAsState(targetValue = rawProgress, animationSpec = tween(220), label = "mini_prog")

    // Elastic swipe left/right on Mini-Player to skip Next/Prev + tactile press spring!
    var miniDragPx by remember { mutableFloatStateOf(0f) }
    val animatedMiniX by animateFloatAsState(
        targetValue = miniDragPx,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 480f,
        ),
        label = "mini_swipe_x",
    )
    val swipeThresholdPx = with(LocalDensity.current) { 58.dp.toPx() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "mini_press_scale",
    )

    val miniBg = accent.copy(alpha = 0.15f).compositeOver(Color(0xFF151520))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = miniBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.22f)),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .graphicsLayer {
                translationX = animatedMiniX * 0.45f
                scaleX = pressScale
                scaleY = pressScale
            }
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            miniDragPx < -swipeThresholdPx -> {
                                view.surTick()
                                onNext()
                            }
                            miniDragPx > swipeThresholdPx -> {
                                view.surTick()
                                onPrev()
                            }
                        }
                        miniDragPx = 0f
                    },
                    onDragCancel = { miniDragPx = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        miniDragPx = (miniDragPx + dragAmount).coerceIn(-140f, 140f)
                    },
                )
            }
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    view.surTick()
                    onExpand()
                },
            ),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ArtworkThumbnail(uri = track.artworkUri, size = 42.dp, seed = "${track.title}|${track.artist}")
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = Color.White,
                    )
                    if (track.subtitle.isNotBlank()) {
                        Text(
                            text = track.subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                }
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
                } else {
                    IconButton(onClick = onPlayPause) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(accent),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NowPlayingScreen(
    track: SurTrack,
    state: SurUiState,
    audioEnergyFlow: StateFlow<Float>,
    accent: Color,
    tint: Color,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onCycleSoundProfile: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSaveOffline: () -> Unit,
) {
    val view = LocalView.current
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekPos by remember { mutableFloatStateOf(0f) }

    // Double-tap left/right (-10s / +10s) YouTube-style overlay state
    var doubleTapDir by remember { mutableIntStateOf(0) } // -1 = rewind, +1 = forward
    var doubleTapSecs by remember { mutableIntStateOf(0) }
    var doubleTapTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(doubleTapTick) {
        if (doubleTapTick > 0) {
            delay(720L)
            doubleTapDir = 0
            doubleTapSecs = 0
        }
    }

    // Track skip direction (+1 Next, -1 Prev) for directional cover-art glide transitions
    var skipDirection by remember { mutableIntStateOf(1) }

    // Interactive swipe-down to collapse with live card-morph scale & rounded corners
    var verticalDragPx by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(
        targetValue = verticalDragPx,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
        label = "offsetY",
    )
    val collapseThresholdPx = with(LocalDensity.current) { 115.dp.toPx() }
    val collapseProgress = (animatedOffsetY / (collapseThresholdPx * 2.4f)).coerceIn(0f, 1f)

    // Interactive 3D perspective horizontal swipe on cover art
    var artDragPx by remember { mutableFloatStateOf(0f) }
    val animatedArtX by animateFloatAsState(
        targetValue = artDragPx,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "artX",
    )
    val skipThresholdPx = with(LocalDensity.current) { 74.dp.toPx() }

    // Living slow-drifting GPU ambient backdrop glow while playing (zero CPU overhead!)
    val ambientInfinite = rememberInfiniteTransition(label = "ambient_drift")
    val ambientBreath by ambientInfinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 13_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ambient_breath",
    )

    val sliderValue = if (isDraggingSeek) {
        dragSeekPos
    } else if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val dlProgress = track.pageUrl?.let { state.downloadProgress[it] }
    val isSaved = track.isDownloaded || (track.pageUrl != null && track.pageUrl in state.savedUrls)
    val isFavorite = track.stableKey() in state.favoriteKeys
    val context = LocalContext.current
    val fallbackHero = remember(context) { SurLocalArtwork.heroImageBitmap(context) }
    val backdropArtRequest = remember(context, track.artworkUri) {
        track.artworkUri?.takeIf { it.isNotBlank() }?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .size(320)
                .memoryCacheKey("bg:$uri")
                .placeholderMemoryCacheKey("bg:$uri")
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = animatedOffsetY.coerceAtLeast(0f)
                val s = 1f - (collapseProgress * 0.08f)
                scaleX = s
                scaleY = s
                alpha = 1f - (collapseProgress * 0.16f)
            }
            .clip(RoundedCornerShape((collapseProgress * 34f).dp))
            .background(Color(0xFF0A0A0F))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .pointerInput(showLyrics) {
                if (!showLyrics) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (verticalDragPx > collapseThresholdPx) {
                                view.surTick()
                                onCollapse()
                            }
                            verticalDragPx = 0f
                        },
                        onDragCancel = { verticalDragPx = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            verticalDragPx = (verticalDragPx + dragAmount).coerceAtLeast(0f)
                        },
                    )
                }
            },
    ) {
        // Full-bleed living blurred ambient album-art backdrop (One UI 8 lock-screen pattern)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.60f
                        val drift = if (state.isPlaying) ambientBreath else 0.5f
                        val sc = 1.16f + drift * 0.09f
                        scaleX = sc
                        scaleY = sc
                        translationX = (drift - 0.5f) * 26f
                    }
                    .blur(64.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
            ) {
                if (backdropArtRequest != null) {
                    AsyncImage(
                        model = backdropArtRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (fallbackHero != null) {
                    Image(
                        bitmap = fallbackHero,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // Rich atmospheric vignette scrim (keeps controls razor-sharp on all API 26-36 devices)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to tint.copy(alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.56f else 0.78f),
                        0.45f to Color(0x9A0E0D14),
                        0.76f to Color(0xE609080D),
                        1.0f to Color(0xFA06060A),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle pill drag handle
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.24f)),
            )
            Spacer(Modifier.height(6.dp))

            // Clean symmetrical top bar: 2 icons left + exact screen-centered status + 2 icons right (zero overlap on any screen width)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Collapse",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Bedtime,
                            contentDescription = "Sleep & Playback",
                            tint = if (state.sleepTimer.active) accent else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            track.isDownloaded -> "OFFLINE · SUR"
                            track.isOnline -> "ONLINE STREAM"
                            else -> "NOW PLAYING"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.2.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.sleepTimer.active) {
                        Text(
                            text = "Sleep: ${state.sleepTimer.badgeLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = onToggleLyrics, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Lyrics,
                            contentDescription = "Lyrics",
                            tint = if (showLyrics) accent else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    IconButton(onClick = onOpenQueue, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Up Next Queue",
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(0.55f))

            // Large One UI 8 rounded cover-art card with Title + Artist overlaid at bottom
            val cardShape = RoundedCornerShape(30.dp)
            AnimatedContent(
                targetState = showLyrics,
                label = "cover_or_lyrics",
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            ) { lyricsVisible ->
                if (lyricsVisible) {
                    SyncedLyricsPanel(
                        lyrics = state.lyrics,
                        isLoading = state.isLoadingLyrics,
                        positionMs = state.positionMs,
                        accent = accent,
                        onSeek = onSeek,
                    )
                } else {
                    val coverBreathScale by animateFloatAsState(
                        targetValue = if (state.isPlaying) 1.0f else 0.95f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                        label = "cover_breath",
                    )
                    AnimatedContent(
                        targetState = track,
                        contentKey = { it.id },
                        transitionSpec = {
                            val enterSlide = slideInHorizontally(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                initialOffsetX = { (it * 0.24f * skipDirection).roundToInt() },
                            ) + scaleIn(
                                initialScale = 0.92f,
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                            ) + fadeIn(tween(200, easing = FastOutSlowInEasing))
                            val exitSlide = slideOutHorizontally(
                                animationSpec = tween(170, easing = FastOutSlowInEasing),
                                targetOffsetX = { (-it * 0.22f * skipDirection).roundToInt() },
                            ) + scaleOut(
                                targetScale = 0.94f,
                                animationSpec = tween(170),
                            ) + fadeOut(tween(150))
                            enterSlide togetherWith exitSlide
                        },
                        label = "cover_track_swap",
                    ) { shownTrack ->
                        val coverArtRequest = remember(context, shownTrack.artworkUri) {
                            shownTrack.artworkUri?.takeIf { it.isNotBlank() }?.let { uri ->
                                ImageRequest.Builder(context)
                                    .data(uri)
                                    .size(720)
                                    .memoryCacheKey("cover:$uri")
                                    .placeholderMemoryCacheKey("cover:$uri")
                                    .crossfade(false)
                                    .build()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val dragScale = 1f - (abs(animatedArtX) / 1800f).coerceAtMost(0.08f)
                                    scaleX = coverBreathScale * dragScale
                                    scaleY = coverBreathScale * dragScale
                                    translationX = animatedArtX
                                    rotationY = -(animatedArtX / 20f).coerceIn(-11f, 11f)
                                    rotationZ = (animatedArtX / 48f).coerceIn(-4f, 4f)
                                    cameraDistance = 14f * density
                                }
                                .pointerInput("double_tap_${shownTrack.id}") {
                                    detectTapGestures(
                                        onDoubleTap = { offset ->
                                            if (state.durationMs > 0L) {
                                                view.surTick()
                                                val isRight = offset.x >= size.width / 2f
                                                val dir = if (isRight) 1 else -1
                                                doubleTapSecs = if (doubleTapDir == dir) doubleTapSecs + 10 else 10
                                                doubleTapDir = dir
                                                doubleTapTick++
                                                onSeekBy(dir * 10_000L)
                                            }
                                        },
                                    )
                                }
                                .pointerInput("art_swipe_${shownTrack.id}") {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            when {
                                                artDragPx < -skipThresholdPx -> {
                                                    skipDirection = 1
                                                    view.surTick()
                                                    onNext()
                                                }
                                                artDragPx > skipThresholdPx -> {
                                                    skipDirection = -1
                                                    view.surTick()
                                                    onPrev()
                                                }
                                            }
                                            artDragPx = 0f
                                        },
                                        onDragCancel = { artDragPx = 0f },
                                        onHorizontalDrag = { _, dragAmount ->
                                            artDragPx = (artDragPx + dragAmount).coerceIn(-200f, 200f)
                                        },
                                    )
                                }
                                .shadow(28.dp, cardShape)
                                .clip(cardShape)
                                .background(Color(0xFF191926)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (fallbackHero != null) {
                                Image(
                                    bitmap = fallbackHero,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                DefaultVinylArt(
                                    seed = "${shownTrack.title}|${shownTrack.artist}",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (coverArtRequest != null) {
                                AsyncImage(
                                    model = coverArtRequest,
                                    contentDescription = shownTrack.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            // YouTube-style double-tap -10s / +10s seek overlay ripple
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = doubleTapDir == -1,
                                        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.82f, animationSpec = tween(120)),
                                        exit = fadeOut(tween(220)),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(22.dp),
                                            color = Color.Black.copy(alpha = 0.58f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Icon(Icons.Rounded.FastRewind, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                                Text("-${doubleTapSecs}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = doubleTapDir == 1,
                                        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.82f, animationSpec = tween(120)),
                                        exit = fadeOut(tween(220)),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(22.dp),
                                            color = Color.Black.copy(alpha = 0.58f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                                Text("+${doubleTapSecs}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            // Top-end circular frosted Save Offline button
                            if (shownTrack.isOnline && shownTrack.pageUrl != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.52f),
                                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(14.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = dlProgress == null && !isSaved, onClick = onSaveOffline),
                                ) {
                                    Box(modifier = Modifier.padding(9.dp), contentAlignment = Alignment.Center) {
                                        DownloadStatusIcon(progress = dlProgress, isSaved = isSaved, accent = accent)
                                    }
                                }
                            }
                            // Soft bottom gradient scrim + overlaid marquee Title (with smooth edge fade) & Artist
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color.Transparent,
                                            0.46f to Color.Transparent,
                                            0.74f to Color(0x9A08080D),
                                            1.0f to Color(0xEE08080D),
                                        ),
                                    ),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    0.0f to Color.Transparent,
                                                    0.07f to Color.Black,
                                                    0.93f to Color.Black,
                                                    1.0f to Color.Transparent,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = shownTrack.title,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            shadow = Shadow(
                                                color = Color.Black.copy(alpha = 0.65f),
                                                offset = Offset(0f, 2f),
                                                blurRadius = 8f,
                                            ),
                                        ),
                                        color = Color.White,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .basicMarquee(iterations = Int.MAX_VALUE)
                                            .padding(horizontal = 12.dp),
                                    )
                                }
                                if (shownTrack.subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = shownTrack.subtitle,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            shadow = Shadow(
                                                color = Color.Black.copy(alpha = 0.55f),
                                                offset = Offset(0f, 1.5f),
                                                blurRadius = 6f,
                                            ),
                                        ),
                                        color = Color.White.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    )
                                }
                            }
                            if (state.isLoadingTrack) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = accent)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Output, Favorite & Sound Boost row (aligned flush with timeline track ends)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val audioLabel = buildString {
                    append(state.outputRoute.deviceName)
                    append(" · ")
                    if (state.outputRoute.isBitPerfectActive) {
                        append("USB Bit-Perfect")
                    } else if (state.audioConfig.autoEqName != null && state.soundProfile == SurSoundProfile.CUSTOM) {
                        append(state.audioConfig.autoEqName)
                    } else {
                        append(state.soundProfile.label)
                    }
                }
                Text(
                    text = audioLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCycleSoundProfile)
                        .padding(vertical = 4.dp),
                )
                val favScale by animateFloatAsState(
                    targetValue = if (isFavorite) 1.12f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "fav_pop",
                )
                IconButton(
                    onClick = {
                        view.surTap()
                        onToggleFavorite()
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                        tint = if (isFavorite) Color(0xFFFF4F8B) else Color.White.copy(alpha = 0.82f),
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { scaleX = favScale; scaleY = favScale },
                    )
                }
                IconButton(
                    onClick = onCycleSoundProfile,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = "Sound Profile: ${state.soundProfile.label}",
                        tint = if (state.soundProfile != SurSoundProfile.OFF) accent else Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(23.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Dedicated audio-reactive One UI 8 liquid-wave seekbar (isolated scope so 30fps PCM energy never recomposes cover art!)
            LiquidWaveSeekBar(
                sliderValue = sliderValue,
                bufferedPositionMs = state.bufferedPositionMs,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                isDraggingSeek = isDraggingSeek,
                accent = accent,
                audioEnergyFlow = audioEnergyFlow,
                onValueChange = {
                    isDraggingSeek = true
                    dragSeekPos = it
                },
                onValueChangeFinished = {
                    if (state.durationMs > 0L) {
                        onSeek((dragSeekPos * state.durationMs).toLong())
                    }
                    isDraggingSeek = false
                },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-4).dp)
                    .padding(horizontal = 10.dp),
            ) {
                val shownPos = if (isDraggingSeek && state.durationMs > 0L) (dragSeekPos * state.durationMs).toLong() else state.positionMs
                Text(
                    text = SurFormatters.formatTime(shownPos),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = SurFormatters.formatTime(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }

            Spacer(Modifier.height(16.dp))

            // Frosted Circular Glass Transport Controls (One UI 8 lock-screen pattern)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffle) accent else Color.White.copy(alpha = 0.52f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    FrostedTransportButton(
                        size = 56.dp,
                        onClick = {
                            skipDirection = -1
                            view.surTick()
                            onPrev()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    FrostedTransportButton(
                        size = 62.dp,
                        onClick = {
                            view.surTick()
                            onPlayPause()
                        },
                    ) {
                        AnimatedContent(
                            targetState = state.isPlaying,
                            transitionSpec = {
                                (fadeIn(tween(130)) + scaleIn(initialScale = 0.78f, animationSpec = tween(130))) togetherWith
                                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.78f, animationSpec = tween(100)))
                            },
                            label = "play_pause_icon",
                        ) { playing ->
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playing) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                    FrostedTransportButton(
                        size = 56.dp,
                        onClick = {
                            skipDirection = 1
                            view.surTick()
                            onNext()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                IconButton(onClick = onCycleRepeat) {
                    val repeatIcon = if (state.repeat == SurRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                    Icon(
                        repeatIcon,
                        contentDescription = state.repeat.label(),
                        tint = if (state.repeat != SurRepeatMode.OFF) accent else Color.White.copy(alpha = 0.52f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.weight(0.5f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiquidWaveSeekBar(
    sliderValue: Float,
    bufferedPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isDraggingSeek: Boolean,
    accent: Color,
    audioEnergyFlow: StateFlow<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val liveEnergy by audioEnergyFlow.collectAsState()
    val animatedEnergy by animateFloatAsState(
        targetValue = if (isPlaying && !isDraggingSeek) liveEnergy else 0f,
        animationSpec = tween(durationMillis = 85),
        label = "pcm_energy_smooth",
    )
    val waveInfinite = rememberInfiniteTransition(label = "liquid_wave_seek")
    val wavePhase by waveInfinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "liquid_wave_phase",
    )
    val density = LocalDensity.current
    val baseAmpPx by animateFloatAsState(
        targetValue = if (isPlaying && !isDraggingSeek) with(density) { 12.dp.toPx() } else 0f,
        animationSpec = tween(durationMillis = 340),
        label = "liquid_wave_amp",
    )
    // Live PCM bass-weighted music energy drives the wave height dynamically!
    val reactiveAmpPx = baseAmpPx * (0.48f + animatedEnergy * 0.98f)
    val thumbSizeDp by animateFloatAsState(
        targetValue = if (isDraggingSeek) 24f else 20f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "orb_thumb_size",
    )
    val waveHighlight = remember(accent) { lerp(accent, Color.White, 0.45f) }

    Slider(
        value = sliderValue,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = durationMs > 0L,
        thumb = {
            Box(
                modifier = Modifier
                    .size(thumbSizeDp.dp)
                    .drawBehind {
                        val glowRadius = size.minDimension * (1.12f + animatedEnergy * 0.25f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.56f),
                                    accent.copy(alpha = 0.18f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = glowRadius,
                            ),
                            radius = glowRadius,
                        )
                        val orbRadius = size.minDimension / 2f
                        val borderStroke = 2.6.dp.toPx()
                        drawCircle(
                            color = accent,
                            radius = orbRadius - borderStroke * 0.45f,
                        )
                        drawCircle(
                            color = Color.White,
                            radius = orbRadius - borderStroke / 2f,
                            style = Stroke(width = borderStroke),
                        )
                    },
            )
        },
        track = { sliderState ->
            val frac = if (sliderState.valueRange.endInclusive > sliderState.valueRange.start) {
                ((sliderState.value - sliderState.valueRange.start) /
                    (sliderState.valueRange.endInclusive - sliderState.valueRange.start))
                    .coerceIn(0f, 1f)
            } else {
                0f
            }
            val bufferedFrac = if (durationMs > 0L) {
                (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
            ) {
                val cy = size.height / 2f
                val activeX = size.width * frac
                val bufferedX = size.width * bufferedFrac
                val trackStroke = 4.6.dp.toPx()

                if (activeX < size.width) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.24f),
                        start = Offset(activeX, cy),
                        end = Offset(size.width, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
                if (bufferedX > activeX) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.42f),
                        start = Offset(activeX, cy),
                        end = Offset(bufferedX, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
                if (activeX > 1f) {
                    if (reactiveAmpPx > 0.25f && activeX > 16f) {
                        val wavelength1 = (activeX * 0.62f).coerceIn(58.dp.toPx(), 135.dp.toPx())
                        val wavelength2 = wavelength1 * 0.56f
                        val k1 = (2.0 * PI).toFloat() / wavelength1
                        val k2 = (2.0 * PI).toFloat() / wavelength2
                        val step = 3f
                        val maxRise = cy - 1.dp.toPx()

                        fun drawLiquidRibbon(
                            phaseShift: Float,
                            freqScale: Float,
                            ampScale: Float,
                            brush: Brush,
                        ) {
                            val path = Path()
                            path.moveTo(0f, cy)
                            var x = 0f
                            while (x < activeX) {
                                val t = (x / activeX).coerceIn(0f, 1f)
                                val edgeEnv = sin(PI * t).toFloat().coerceAtLeast(0f).pow(0.82f)
                                val harmonic = 0.56f +
                                    0.30f * sin(x * k1 * freqScale - wavePhase + phaseShift) +
                                    0.14f * sin(x * k2 * freqScale + wavePhase * 0.72f - phaseShift * 1.25f)
                                val h = (reactiveAmpPx * ampScale * edgeEnv * harmonic.coerceIn(0f, 1.15f))
                                    .coerceAtMost(maxRise)
                                path.lineTo(x, cy - h)
                                x += step
                            }
                            path.lineTo(activeX, cy)
                            path.close()
                            drawPath(path = path, brush = brush)
                        }

                        drawLiquidRibbon(
                            phaseShift = 1.65f,
                            freqScale = 0.84f,
                            ampScale = 1.08f,
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.36f), accent.copy(alpha = 0.12f)),
                                startY = (cy - maxRise).coerceAtLeast(0f),
                                endY = cy,
                            ),
                        )
                        drawLiquidRibbon(
                            phaseShift = 0.75f,
                            freqScale = 1.06f,
                            ampScale = 0.92f,
                            brush = Brush.verticalGradient(
                                colors = listOf(waveHighlight.copy(alpha = 0.62f), accent.copy(alpha = 0.34f)),
                                startY = (cy - maxRise).coerceAtLeast(0f),
                                endY = cy,
                            ),
                        )
                        drawLiquidRibbon(
                            phaseShift = 0f,
                            freqScale = 1.24f,
                            ampScale = 0.76f,
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.90f),
                                    waveHighlight.copy(alpha = 0.96f),
                                    accent.copy(alpha = 0.94f),
                                ),
                                startX = 0f,
                                endX = activeX.coerceAtLeast(1f),
                            ),
                        )
                    }

                    drawLine(
                        color = accent.copy(alpha = 0.24f),
                        start = Offset(0f, cy),
                        end = Offset(activeX, cy),
                        strokeWidth = 10.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accent, waveHighlight, accent),
                            startX = 0f,
                            endX = activeX.coerceAtLeast(1f),
                        ),
                        start = Offset(0f, cy),
                        end = Offset(activeX, cy),
                        strokeWidth = trackStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        },
        colors = SliderDefaults.colors(
            thumbColor = accent,
            activeTrackColor = accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.20f),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FrostedTransportButton(
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "frosted_btn_scale",
    )
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = if (pressed) 0.22f else 0.13f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun SyncedLyricsPanel(
    lyrics: LyricsResult,
    isLoading: Boolean,
    positionMs: Long,
    accent: Color,
    onSeek: (Long) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = Color.Black.copy(alpha = 0.48f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxSize(),
    ) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp)
                        Text("Fetching lyrics…", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                    }
                }
            }

            lyrics.synced.isNotEmpty() -> {
                val activeIdx = remember(positionMs, lyrics.synced) {
                    val idx = lyrics.synced.indexOfLast { it.timeMs <= positionMs + 250L }
                    idx.coerceAtLeast(0)
                }
                val listState = rememberLazyListState()
                LaunchedEffect(activeIdx) {
                    listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(lyrics.synced, key = { i, l -> "${l.timeMs}:$i" }) { idx, line ->
                        val view = LocalView.current
                        val isCurrent = idx == activeIdx
                        val dist = abs(idx - activeIdx)
                        val targetAlpha = when {
                            isCurrent -> 1f
                            dist == 1 -> 0.56f
                            dist == 2 -> 0.36f
                            else -> 0.22f
                        }
                        val lineAlpha by animateFloatAsState(
                            targetValue = targetAlpha,
                            animationSpec = tween(220),
                            label = "lyric_alpha",
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = if (isCurrent) 1.03f else 0.98f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "lyric_scale",
                        )
                        Text(
                            text = line.text,
                            fontSize = if (isCurrent) 20.sp else 15.5.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = Color.White.copy(alpha = lineAlpha),
                            lineHeight = if (isCurrent) 27.sp else 23.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    view.surTick()
                                    onSeek(line.timeMs)
                                }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            !lyrics.plain.isNullOrBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                ) {
                    Text(
                        text = lyrics.plain,
                        fontSize = 15.sp,
                        lineHeight = 24.sp,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }

            else -> {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(36.dp))
                        Text(
                            text = "No lyrics found for this track",
                            color = Color.White.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepTimerSheetContent(
    sleepTimer: SleepTimerState,
    crossfadeSecs: Int,
    skipSilence: Boolean,
    hasCurrentTrack: Boolean,
    accent: Color,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
    onCycleCrossfade: () -> Unit,
    onToggleSkipSilence: () -> Unit,
    onAddCurrentToPlaylist: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = accent)
            Spacer(Modifier.width(10.dp))
            Text("Sleep & Playback", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (sleepTimer.active) {
                TextButton(onClick = onCancelTimer) { Text("Turn Off", color = accent) }
            }
        }
        if (sleepTimer.active) {
            Text(
                text = if (sleepTimer.endOfTrack) "Pausing at end of current track" else "Pausing in ${sleepTimer.badgeLabel()} (with fade-out)",
                style = MaterialTheme.typography.bodySmall,
                color = accent,
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        if (hasCurrentTrack) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1B1B28),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onAddCurrentToPlaylist),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Text("Add Current Track to Playlist", fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
        // Crossfade & Skip Silence quick toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (crossfadeSecs > 0) accent.copy(alpha = 0.18f) else Color(0xFF1B1B28),
                border = BorderStroke(1.dp, if (crossfadeSecs > 0) accent.copy(alpha = 0.45f) else Color.Transparent),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onCycleCrossfade),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text("Crossfade", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                    Text(
                        if (crossfadeSecs > 0) "${crossfadeSecs}s smooth" else "Off",
                        fontWeight = FontWeight.Bold,
                        color = if (crossfadeSecs > 0) accent else Color.White,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (skipSilence) accent.copy(alpha = 0.18f) else Color(0xFF1B1B28),
                border = BorderStroke(1.dp, if (skipSilence) accent.copy(alpha = 0.45f) else Color.Transparent),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleSkipSilence),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text("Skip Silence", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                    Text(
                        if (skipSilence) "On" else "Off",
                        fontWeight = FontWeight.Bold,
                        color = if (skipSilence) accent else Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val options = listOf(15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "60 minutes")
        options.forEach { (mins, label) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1B1B28),
                contentColor = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectMinutes(mins) },
            ) {
                Text(label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), fontWeight = FontWeight.Medium, color = Color.White)
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF1B1B28),
            contentColor = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onSelectEndOfTrack),
        ) {
            Text("End of current track", modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), fontWeight = FontWeight.Medium, color = Color.White)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun QueueSheetContent(
    queue: List<SurTrack>,
    activeIndex: Int,
    radioEnabled: Boolean,
    accent: Color,
    onToggleRadio: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onJump: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Up Next",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${queue.size} tracks · tap ↑↓ to reorder",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilterChip(
                selected = radioEnabled,
                onClick = onToggleRadio,
                colors = surChipColors(accent),
                border = surChipBorder(radioEnabled, accent),
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Auto-Radio") },
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Spacer(Modifier.height(8.dp))
        if (queue.isEmpty()) {
            Text(
                text = "Queue is empty",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 28.dp),
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(queue, key = { i, t -> "${t.id}:$i" }) { idx, track ->
                    val isCurrent = idx == activeIndex
                    Box(modifier = Modifier.animateItem()) {
                        TrackRow(
                            track = track,
                            isActive = isCurrent,
                            accent = accent,
                            onClick = { onJump(idx) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (idx > 0) {
                                        IconButton(onClick = { onMove(idx, idx - 1) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (idx < queue.lastIndex) {
                                        IconButton(onClick = { onMove(idx, idx + 1) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (!isCurrent) {
                                        IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SurEmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF151520),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent.copy(alpha = 0.85f),
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun SettingsSheetContent(
    updateState: SurUpdateUiState,
    soundProfile: SurSoundProfile,
    crossfadeSecs: Int,
    skipSilence: Boolean,
    radioEnabled: Boolean,
    syncState: SurSyncServerState,
    accent: Color,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onCycleSoundProfile: () -> Unit,
    onCycleCrossfade: () -> Unit,
    onToggleSkipSilence: () -> Unit,
    onToggleRadio: () -> Unit,
    onToggleSyncServer: () -> Unit,
    onClearCache: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Settings, contentDescription = null, tint = accent)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Sur v${updateState.currentVersion.ifBlank { "1.2.3" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        // 1. In-App Updates Card (GitHub Releases)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(
                1.dp,
                if (updateState.info?.isUpdateAvailable == true) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.07f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("App Updates", fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = updateState.error
                                ?: updateState.statusMessage
                                ?: "Installed: v${updateState.currentVersion.ifBlank { "1.2.3" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                updateState.error != null -> MaterialTheme.colorScheme.error
                                updateState.info?.isUpdateAvailable == true -> accent
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (updateState.isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent)
                    }
                }
                if (updateState.isDownloading) {
                    LinearProgressIndicator(
                        progress = { updateState.downloadProgress.coerceIn(0.02f, 1f) },
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
                val info = updateState.info
                if (info != null && info.isUpdateAvailable) {
                    val sizeMb = if (info.apkSizeBytes > 0L) {
                        String.format(java.util.Locale.US, " · %.1f MB", info.apkSizeBytes / (1024.0 * 1024.0))
                    } else {
                        ""
                    }
                    if (info.notes.isNotBlank()) {
                        Text(
                            text = info.notes.lines().filter { it.isNotBlank() }.take(4).joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onDownloadUpdate,
                        enabled = !updateState.isDownloading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0A0A0F)),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (updateState.isDownloading) {
                                "Downloading ${(updateState.downloadProgress * 100).roundToInt()}%…"
                            } else {
                                "Download & Install v${info.latestVersion}$sizeMb"
                            },
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = onCheckUpdate,
                        enabled = !updateState.isChecking && !updateState.isDownloading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Check for Updates")
                    }
                }
            }
        }

        // 2. Audio & Playback Settings Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AUDIO & PLAYBACK", style = MaterialTheme.typography.labelSmall, color = accent, letterSpacing = 1.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onCycleSoundProfile)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Studio", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(
                            "64-bit DSP · 10-band EQ · AutoEQ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(soundProfile.label, color = accent, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onCycleCrossfade)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Crossfade", color = Color.White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(if (crossfadeSecs > 0) "${crossfadeSecs}s" else "Off", color = accent, fontWeight = FontWeight.SemiBold)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                val switchColors = surSwitchColors(accent)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Skip Silence", color = Color.White, fontWeight = FontWeight.Medium)
                        Text(
                            "Trims quiet pauses · keep off for spoken videos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = skipSilence, onCheckedChange = { onToggleSkipSilence() }, colors = switchColors)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-Radio Up Next", color = Color.White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Switch(checked = radioEnabled, onCheckedChange = { onToggleRadio() }, colors = switchColors)
                }
            }
        }

        // 3. Sync with Desktop Sur Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1B1B28),
            border = BorderStroke(
                1.dp,
                if (syncState.running) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.07f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Devices, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sync with Desktop Sur", fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Local Wi-Fi sync & handoff",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = syncState.running, onCheckedChange = { onToggleSyncServer() }, colors = surSwitchColors(accent))
                }
                if (syncState.running) {
                    Text(
                        text = "${syncState.url} · PIN: ${syncState.pin}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0E0E15),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "sur --sync ${syncState.url} --pin ${syncState.pin}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    syncState.lastSyncMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = accent)
                    }
                }
            }
        }

        // 4. Storage & Memory Card
        FilledTonalButton(
            onClick = onClearCache,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Clear Image & Update Cache")
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PlaylistPickerSheetContent(
    track: SurTrack,
    playlists: List<SurPlaylist>,
    accent: Color,
    onSelectPlaylist: (String) -> Unit,
    onCreateNew: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Add to Playlist", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(track.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(onClick = onCreateNew) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        if (playlists.isEmpty()) {
            Text(
                "Tap + New to create your first playlist with this song.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            playlists.forEach { pl ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1B1B28),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectPlaylist(pl.id) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(pl.name, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
                        Text("${pl.tracks.size} tracks", style = MaterialTheme.typography.labelMedium, color = accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ImportedPlaylistSheetContent(
    imported: SurPlaylistImport,
    accent: Color,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onSavePlaylist: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(imported.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            "${imported.uploader} · ${imported.tracks.size} tracks",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onPlayAll,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF0A0A0F)),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Play All", fontWeight = FontWeight.Bold)
            }
            FilledTonalButton(onClick = onShuffle, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Shuffle")
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onSavePlaylist, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Playlist")
            }
            FilledTonalButton(onClick = onDownloadAll, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Offline")
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        LazyColumn(
            modifier = Modifier.height(260.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(imported.tracks, key = { i, r -> "${r.pageUrl}:$i" }) { idx, item ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("${idx + 1}", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.width(22.dp))
                    ArtworkThumbnail(uri = item.thumbnailUrl, size = 38.dp, seed = "${item.title}|${item.artist}")
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, fontWeight = FontWeight.Medium)
                        Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DefaultVinylArt(
    seed: String,
    modifier: Modifier = Modifier,
) {
    val palette = remember(seed) { SurLocalArtwork.paletteForTrack(seed) }
    Box(
        modifier = modifier.background(
            Brush.radialGradient(
                colors = listOf(palette.sleeveCenter, palette.sleeveEdge),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.sur_default_vinyl),
            contentDescription = null,
            colorFilter = ColorFilter.tint(palette.ink),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        )
    }
}

@Composable
private fun ArtworkThumbnail(
    uri: String?,
    size: androidx.compose.ui.unit.Dp,
    seed: String,
    cornerRadius: androidx.compose.ui.unit.Dp = 10.dp,
) {
    val context = LocalContext.current
    val fallbackHero = remember(context) { SurLocalArtwork.heroImageBitmap(context) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xFF1F1E2D)),
        contentAlignment = Alignment.Center,
    ) {
        if (fallbackHero != null) {
            Image(
                bitmap = fallbackHero,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            DefaultVinylArt(
                seed = seed,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!uri.isNullOrBlank()) {
            val thumbRequest = remember(context, uri) {
                ImageRequest.Builder(context)
                    .data(uri)
                    .size(160)
                    .memoryCacheKey("thumb:$uri")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = thumbRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun surSwitchColors(accent: Color) = SwitchDefaults.colors(
    checkedThumbColor = Color(0xFF0A0A0F),
    checkedTrackColor = accent,
    uncheckedThumbColor = Color.White.copy(alpha = 0.65f),
    uncheckedTrackColor = Color(0xFF242434),
    uncheckedBorderColor = Color.White.copy(alpha = 0.14f),
)

/**
 * Pure in-window Compose bottom sheet (no separate Android Dialog window).
 * Completely immune to Android 15/16 & Samsung One UI live status-bar inset ticks
 * (e.g., active calls or screen recording pills) that cause Material 3 ModalBottomSheet to bounce.
 */
@Composable
private fun SurBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 105.dp.toPx() }
    var dragOffsetPx by remember(visible) { mutableFloatStateOf(0f) }
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sur_sheet_drag",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = Color(0xFF14141E),
                contentColor = Color(0xFFF3F2F8),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 24.dp)
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            initialOffsetY = { it },
                        ),
                        exit = slideOutVertically(
                            animationSpec = tween(170, easing = FastOutSlowInEasing),
                            targetOffsetY = { it },
                        ),
                    )
                    .graphicsLayer {
                        translationY = animatedDragY.coerceAtLeast(0f)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dragOffsetPx > dismissThresholdPx) {
                                            view.surTick()
                                            onDismiss()
                                        }
                                        dragOffsetPx = 0f
                                    },
                                    onDragCancel = { dragOffsetPx = 0f },
                                    onVerticalDrag = { _, dragAmount ->
                                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                    },
                                )
                            }
                            .padding(top = 12.dp, bottom = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.28f)),
                        )
                    }
                    content()
                }
            }
        }
    }
}
