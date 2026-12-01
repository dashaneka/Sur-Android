package io.github.rajnish.sur.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.rajnish.sur.R
import io.github.rajnish.sur.model.LyricsResult
import io.github.rajnish.sur.model.SleepTimerState
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurHistoryItem
import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurSearchResult
import io.github.rajnish.sur.model.SurTrack
import io.github.rajnish.sur.playback.SurSoundProfile
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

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

    // Back navigation priority: Modals -> Lyrics -> Now Playing -> Library tab -> Exit
    BackHandler(enabled = selectedTab != 0 && !showNowPlaying && !showQueueSheet && !showSleepSheet) {
        selectedTab = 0
    }
    BackHandler(enabled = showNowPlaying && !showLyrics && !showQueueSheet && !showSleepSheet) {
        showNowPlaying = false
    }
    BackHandler(enabled = showNowPlaying && showLyrics && !showQueueSheet && !showSleepSheet) {
        showLyrics = false
    }
    BackHandler(enabled = showQueueSheet) {
        showQueueSheet = false
    }
    BackHandler(enabled = showSleepSheet) {
        showSleepSheet = false
    }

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
                            )
                        }
                    }
                    NavigationBar(
                        containerColor = Color(0xFF0E0E15),
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = "Library") },
                            label = { Text("Library") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                            label = { Text("Search") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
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
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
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
                            onPlayHistory = { item ->
                                viewModel.playHistoryItem(item)
                            },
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
                            onPlay = { res ->
                                viewModel.playSearchResult(res)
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
                            onPlayDownloaded = { list, idx ->
                                viewModel.playQueue(list, idx)
                            },
                            onClearHistory = viewModel::clearHistory,
                        )
                    }
                }
            }
        }

        // Full-screen opaque Now Playing overlay with swipe-down collapse & swipe-art skip
        AnimatedVisibility(
            visible = showNowPlaying && state.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
        ) {
            state.currentTrack?.let { track ->
                NowPlayingScreen(
                    track = track,
                    state = state,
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
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeat,
                    onOpenQueue = { showQueueSheet = true },
                    onOpenSleepTimer = { showSleepSheet = true },
                    onCycleSoundProfile = viewModel::cycleSoundProfile,
                    onSaveOffline = {
                        track.pageUrl?.let { url -> viewModel.downloadOnline(url, track.title) }
                    },
                )
            }
        }

        if (showQueueSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showQueueSheet = false },
                sheetState = sheetState,
                containerColor = Color(0xFF14141E),
                contentColor = Color(0xFFF3F2F8),
            ) {
                QueueSheetContent(
                    queue = state.queue,
                    activeIndex = state.queuePosition,
                    radioEnabled = state.radioEnabled,
                    accent = accent,
                    onToggleRadio = viewModel::toggleRadio,
                    onJump = { idx ->
                        viewModel.jumpToQueueIndex(idx)
                        showQueueSheet = false
                    },
                )
            }
        }

        if (showSleepSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showSleepSheet = false },
                sheetState = sheetState,
                containerColor = Color(0xFF14141E),
                contentColor = Color(0xFFF3F2F8),
            ) {
                SleepTimerSheetContent(
                    sleepTimer = state.sleepTimer,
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
                )
            }
        }
    }
}

@Composable
private fun LibraryTab(
    state: SurUiState,
    accent: Color,
    onPlayTracks: (List<SurTrack>, Int) -> Unit,
    onPlayHistory: (SurHistoryItem) -> Unit,
    onOpenSearch: () -> Unit,
    onPickFiles: () -> Unit,
    onRefresh: () -> Unit,
    onRequestAudioPermission: () -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val heroBitmap = remember(context) { SurLocalArtwork.heroImageBitmap(context) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filter == 0,
                    onClick = { filter = 0 },
                    label = { Text("Downloaded (${state.downloadedTracks.size})") },
                )
                FilterChip(
                    selected = filter == 1,
                    onClick = {
                        filter = 1
                        if (!state.hasAudioPermission) onRequestAudioPermission()
                    },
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

            if (hasDownloads) {
                itemsIndexed(state.downloadedTracks, key = { _, t -> t.id }) { idx, track ->
                    TrackRow(
                        track = track,
                        isActive = state.currentTrack?.id == track.id,
                        isPlaying = state.isPlaying,
                        accent = accent,
                        onClick = { onPlayTracks(state.downloadedTracks, idx) },
                    )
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
                        HistoryRow(item = item, isSavedOffline = item.pageUrl != null && item.pageUrl in state.savedUrls, accent = accent, onClick = { onPlayHistory(item) })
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
                    Text(
                        text = "No local audio files found on device.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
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

@Composable
private fun SearchTab(
    state: SurUiState,
    accent: Color,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPlay: (SurSearchResult) -> Unit,
    onAddQueue: (SurSearchResult) -> Unit,
    onDownload: (SurSearchResult) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Search Online",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    "Search YouTube or paste URL…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.78f)) },
            trailingIcon = {
                if (state.isSearching) {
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

        if (state.searchError != null) {
            Text(
                text = state.searchError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (state.searchResults.isEmpty() && !state.isSearching && state.searchError == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = "Search any song, artist, or YouTube URL",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Stream gaplessly or save tagged M4A with cover art",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(state.searchResults, key = { i, r -> "${r.pageUrl}:$i" }) { _, res ->
                    val progress = state.downloadProgress[res.pageUrl]
                    val isSaved = res.pageUrl in state.savedUrls
                    SearchResultRow(
                        result = res,
                        downloadProgress = progress,
                        isSaved = isSaved,
                        accent = accent,
                        onPlay = { onPlay(res) },
                        onAddQueue = { onAddQueue(res) },
                        onDownload = { onDownload(res) },
                    )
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
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "History",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (mode == 0 && state.historyItems.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear")
                }
            } else if (mode == 1 && state.downloadedTracks.isNotEmpty()) {
                TextButton(onClick = { onPlayDownloaded(state.downloadedTracks, 0) }) {
                    Text("Play All")
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Recent") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Downloaded") })
        }

        if (mode == 0) {
            if (state.historyItems.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No recent tracks yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.historyItems, key = { i, h -> "${h.id}:$i" }) { _, item ->
                        HistoryRow(
                            item = item,
                            isSavedOffline = item.pageUrl != null && item.pageUrl in state.savedUrls,
                            accent = accent,
                            onClick = { onPlayHistory(item) },
                        )
                    }
                }
            }
        } else {
            if (state.downloadedTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No downloaded tracks in Music/Sur yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.downloadedTracks, key = { _, t -> t.id }) { idx, track ->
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
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) accent.copy(alpha = 0.16f) else Color(0xFF14141E),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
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
        }
    }
}

@Composable
private fun HistoryRow(
    item: SurHistoryItem,
    isSavedOffline: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF14141E),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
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
    onPlay: () -> Unit,
    onAddQueue: () -> Unit,
    onDownload: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF14141E),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay),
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
) {
    val rawProgress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val progress by animateFloatAsState(targetValue = rawProgress, animationSpec = tween(220), label = "mini_prog")
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = tint.copy(alpha = 0.55f),
        contentColor = Color(0xFFF3F2F8),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onExpand),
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
    accent: Color,
    tint: Color,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onCycleSoundProfile: () -> Unit,
    onSaveOffline: () -> Unit,
) {
    var isDraggingSeek by remember { mutableStateOf(false) }
    var dragSeekPos by remember { mutableFloatStateOf(0f) }

    // Swipe-down to collapse (#1)
    var verticalDragPx by remember { mutableFloatStateOf(0f) }
    val animatedOffsetY by animateFloatAsState(verticalDragPx, tween(120), label = "offsetY")
    val collapseThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }

    // Swipe left/right on cover art to skip Next/Previous (#1)
    var artDragPx by remember { mutableFloatStateOf(0f) }
    val animatedArtX by animateFloatAsState(artDragPx, tween(120), label = "artX")
    val skipThresholdPx = with(LocalDensity.current) { 78.dp.toPx() }

    val sliderValue = if (isDraggingSeek) {
        dragSeekPos
    } else if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val dlProgress = track.pageUrl?.let { state.downloadProgress[it] }
    val isSaved = track.isDownloaded || (track.pageUrl != null && track.pageUrl in state.savedUrls)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffsetY.roundToInt().coerceAtLeast(0)) }
            .background(Color(0xFF0A0A0F))
            .background(
                Brush.verticalGradient(
                    colors = listOf(tint.copy(alpha = 0.72f), Color(0xFF0C0C12), Color(0xFF07070B)),
                ),
            )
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
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle pill handle + top controls
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
            )
            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Collapse", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            track.isDownloaded -> "OFFLINE · MUSIC/SUR"
                            track.isOnline -> "ONLINE STREAM"
                            else -> "NOW PLAYING"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.3.sp,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                    if (state.sleepTimer.active) {
                        Text(
                            text = "Sleep: ${state.sleepTimer.badgeLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                    } else if (state.soundProfile != SurSoundProfile.OFF) {
                        Text(
                            text = state.soundProfile.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 0.8.sp,
                            color = accent.copy(alpha = 0.85f),
                        )
                    }
                }
                IconButton(onClick = onCycleSoundProfile) {
                    Icon(
                        Icons.Rounded.GraphicEq,
                        contentDescription = "Sound: ${state.soundProfile.label}",
                        tint = if (state.soundProfile != SurSoundProfile.OFF) accent else Color.White.copy(alpha = 0.5f),
                    )
                }
                IconButton(onClick = onOpenSleepTimer) {
                    Icon(
                        Icons.Rounded.Bedtime,
                        contentDescription = "Sleep Timer",
                        tint = if (state.sleepTimer.active) accent else Color.White.copy(alpha = 0.85f),
                    )
                }
                IconButton(onClick = onToggleLyrics) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription = "Lyrics",
                        tint = if (showLyrics) accent else Color.White.copy(alpha = 0.85f),
                    )
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Up Next Queue", tint = Color.White)
                }
            }

            Spacer(Modifier.weight(0.5f))

            // Cover Art OR Synced Lyrics Panel (#1 swipe left/right on cover art + #10 LRCLIB synced lyrics)
            AnimatedContent(
                targetState = showLyrics,
                label = "cover_or_lyrics",
                modifier = Modifier
                    .fillMaxWidth(0.86f)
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
                        targetValue = if (state.isPlaying) 1.0f else 0.94f,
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
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(220))) togetherWith
                                (fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)))
                        },
                        label = "cover_track_swap",
                    ) { shownTrack ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = coverBreathScale
                                    scaleY = coverBreathScale
                                }
                                .offset { IntOffset(animatedArtX.roundToInt(), 0) }
                                .pointerInput(shownTrack.id) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            when {
                                                artDragPx < -skipThresholdPx -> onNext()
                                                artDragPx > skipThresholdPx -> onPrev()
                                            }
                                            artDragPx = 0f
                                        },
                                        onDragCancel = { artDragPx = 0f },
                                        onHorizontalDrag = { _, dragAmount ->
                                            artDragPx = (artDragPx + dragAmount).coerceIn(-180f, 180f)
                                        },
                                    )
                                }
                                .shadow(24.dp, RoundedCornerShape(24.dp))
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF191926)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val context = LocalContext.current
                            val fallbackHero = remember(context) { SurLocalArtwork.heroImageBitmap(context) }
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
                            if (!shownTrack.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = shownTrack.artworkUri,
                                    contentDescription = shownTrack.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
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
                            if (shownTrack.isOnline && shownTrack.pageUrl != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.68f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = dlProgress == null && !isSaved, onClick = onSaveOffline),
                                ) {
                                    Box(modifier = Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                                        DownloadStatusIcon(progress = dlProgress, isSaved = isSaved, accent = accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.weight(0.6f))

            // Title (marquee) + Codec Badge + Subtitle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .basicMarquee(iterations = Int.MAX_VALUE),
                )
                if (track.codecBadge.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.22f),
                    ) {
                        Text(
                            text = track.codecBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (track.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = track.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(18.dp))

            // One UI 8 / Material 3 Expressive animated wavy timeline + time readouts
            val waveInfinite = rememberInfiniteTransition(label = "wave_seek")
            val wavePhase by waveInfinite.animateFloat(
                initialValue = 0f,
                targetValue = (2.0 * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1150, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "wave_phase",
            )
            val density = LocalDensity.current
            val waveAmpPx by animateFloatAsState(
                targetValue = if (state.isPlaying && !isDraggingSeek) with(density) { 4.2.dp.toPx() } else 0f,
                animationSpec = tween(durationMillis = 320),
                label = "wave_amp",
            )
            val thumbHeightDp by animateFloatAsState(
                targetValue = if (isDraggingSeek) 22f else 17f,
                animationSpec = tween(durationMillis = 140),
                label = "thumb_h",
            )

            Slider(
                value = sliderValue,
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
                enabled = state.durationMs > 0L,
                thumb = {
                    Box(
                        modifier = Modifier
                            .width(4.5.dp)
                            .height(thumbHeightDp.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accent),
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
                    val bufferedFrac = if (state.durationMs > 0L) {
                        (state.bufferedPositionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                    ) {
                        val cy = size.height / 2f
                        val activeX = size.width * frac
                        val bufferedX = size.width * bufferedFrac
                        val baseStroke = 3.2.dp.toPx()
                        val waveStroke = 3.6.dp.toPx()
                        val wavelengthPx = 28.dp.toPx()
                        val taperPx = 14.dp.toPx()

                        // Unplayed straight track ahead of thumb
                        if (activeX < size.width) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.14f),
                                start = Offset(activeX, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = baseStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                        // Buffered-ahead indicator
                        if (bufferedX > activeX) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.28f),
                                start = Offset(activeX, cy),
                                end = Offset(bufferedX, cy),
                                strokeWidth = baseStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                        // Animated wavy squiggle on played portion
                        if (activeX > 1f) {
                            if (waveAmpPx <= 0.15f) {
                                drawLine(
                                    color = accent,
                                    start = Offset(0f, cy),
                                    end = Offset(activeX, cy),
                                    strokeWidth = waveStroke,
                                    cap = StrokeCap.Round,
                                )
                            } else {
                                val path = Path()
                                val twoPiOverLambda = (2.0 * PI).toFloat() / wavelengthPx
                                val step = 2.5f
                                var x = 0f
                                var started = false
                                while (x <= activeX) {
                                    val edgeTaper = ((activeX - x) / taperPx).coerceIn(0f, 1f)
                                    val startTaper = (x / (taperPx * 0.6f)).coerceIn(0f, 1f)
                                    val y = cy + waveAmpPx * edgeTaper * startTaper * sin(x * twoPiOverLambda - wavePhase)
                                    if (!started) {
                                        path.moveTo(x, y)
                                        started = true
                                    } else {
                                        path.lineTo(x, y)
                                    }
                                    x += step
                                }
                                path.lineTo(activeX, cy)
                                drawPath(
                                    path = path,
                                    color = accent,
                                    style = Stroke(
                                        width = waveStroke,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                )
                            }
                        }
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                val shownPos = if (isDraggingSeek && state.durationMs > 0L) (dragSeekPos * state.durationMs).toLong() else state.positionMs
                Text(
                    text = SurFormatters.formatTime(shownPos),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = SurFormatters.formatTime(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // Transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffle) accent else Color.White.copy(alpha = 0.55f),
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                val playInteraction = remember { MutableInteractionSource() }
                val playPressed by playInteraction.collectIsPressedAsState()
                val playScale by animateFloatAsState(
                    targetValue = if (playPressed) 0.90f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "play_press_scale",
                )
                Surface(
                    shape = CircleShape,
                    color = accent,
                    modifier = Modifier
                        .size(68.dp)
                        .graphicsLayer {
                            scaleX = playScale
                            scaleY = playScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                            onClick = onPlayPause,
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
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
                                tint = Color(0xFF0A0A0F),
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = onCycleRepeat) {
                    val repeatIcon = if (state.repeat == SurRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                    Icon(
                        repeatIcon,
                        contentDescription = state.repeat.label(),
                        tint = if (state.repeat != SurRepeatMode.OFF) accent else Color.White.copy(alpha = 0.55f),
                    )
                }
            }

            Spacer(Modifier.weight(0.45f))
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
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.42f),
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
                        val isCurrent = idx == activeIdx
                        Text(
                            text = line.text,
                            fontSize = if (isCurrent) 19.sp else 15.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.42f),
                            lineHeight = 25.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSeek(line.timeMs) }
                                .padding(vertical = 2.dp),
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
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(36.dp))
                        Text("No lyrics found for this track", color = Color.White.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepTimerSheetContent(
    sleepTimer: SleepTimerState,
    accent: Color,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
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
            Text("Sleep Timer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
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
                    text = "${queue.size} tracks",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilterChip(
                selected = radioEnabled,
                onClick = onToggleRadio,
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
                    TrackRow(
                        track = track,
                        isActive = idx == activeIndex,
                        accent = accent,
                        onClick = { onJump(idx) },
                    )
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
) {
    val context = LocalContext.current
    val fallbackHero = remember(context) { SurLocalArtwork.heroImageBitmap(context) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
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
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
