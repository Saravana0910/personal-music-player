package com.personal.saavnplayer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.playback.PlaybackUiState
import com.personal.saavnplayer.ui.BackStep
import com.personal.saavnplayer.ui.HomeUiState
import com.personal.saavnplayer.ui.LyricsUiState
import com.personal.saavnplayer.ui.backStep
import com.personal.saavnplayer.ui.selectTab
import com.personal.saavnplayer.ui.MainViewModel
import com.personal.saavnplayer.ui.components.ActiveTrackQualityDialog
import com.personal.saavnplayer.ui.components.ArtistPicker
import com.personal.saavnplayer.ui.components.LanguagePickerDialog
import com.personal.saavnplayer.ui.components.MainTab
import com.personal.saavnplayer.ui.components.MiniPlayerBar
import com.personal.saavnplayer.ui.components.MinimalBottomNavBar
import com.personal.saavnplayer.ui.components.QualityPreferenceDialog
import com.personal.saavnplayer.ui.components.RepeatModeDialog
import com.personal.saavnplayer.ui.screens.DetailScreen
import com.personal.saavnplayer.ui.screens.HomeScreen
import com.personal.saavnplayer.ui.screens.LibraryScreen
import com.personal.saavnplayer.ui.screens.LyricsBottomSheet
import com.personal.saavnplayer.ui.screens.NowPlayingScreen
import com.personal.saavnplayer.ui.screens.QueueBottomSheet
import com.personal.saavnplayer.ui.screens.SearchScreen
import com.personal.saavnplayer.ui.screens.SettingsScreen
import com.personal.saavnplayer.ui.theme.PersonalMusicTheme
import com.personal.saavnplayer.ui.theme.PureBlack
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            PersonalMusicTheme(pureBlack = settings.amoledPureBlack) {
                Surface(modifier = Modifier.fillMaxSize(), color = PureBlack) {
                    MusicPlayerRoot(viewModel = viewModel)
                }
            }
        }
    }
}

// Neither the tabs nor the mini-player display playback position. Keep their composition
// independent of the controller's progress ticks while Now Playing is collapsed.
internal data class PlayerSummary(val currentSong: Song?, val isPlaying: Boolean, val isBuffering: Boolean)
internal fun PlaybackUiState.summary() = PlayerSummary(currentSong, isPlaying, isBuffering)

@Composable
private fun MusicPlayerRoot(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val player = viewModel.playback
    val playbackState by remember(player) {
        player.state.map { it.summary() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = player.state.value.summary())
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()

    var tabs by rememberSaveable { mutableStateOf(listOf(MainTab.HOME)) }
    val currentTab = tabs.last()
    val tabState = rememberSaveableStateHolder()
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showArtistPicker by rememberSaveable { mutableStateOf(false) }
    var showQualityPrefDialog by remember { mutableStateOf(false) }
    var showActiveQualityDialog by remember { mutableStateOf(false) }
    var showRepeatDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }

    val radioHost = remember { SnackbarHostState() }
    val radioNotice by player.radioNotice.collectAsStateWithLifecycle()
    LaunchedEffect(radioNotice) {
        val notice = radioNotice ?: return@LaunchedEffect
        val action = when {
            notice.loading -> "Cancel"
            notice.queued -> "Queue"
            else -> null
        }
        val result = radioHost.showSnackbar(
            message = notice.message,
            actionLabel = action,
            duration = if (notice.loading) SnackbarDuration.Indefinite else SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed && player.radioNotice.value == notice) {
            if (notice.loading) player.cancelPendingSelection()
            if (notice.queued) showQueueSheet = true
        }
        player.dismissRadioNotice(notice)
    }

    fun onSongTap(song: Song, songs: List<Song>) {
        if (player.state.value.currentSong?.id == song.id) {
            player.cancelPendingSelection()
            showNowPlaying = true
        } else {
            player.playSong(song, songs)
        }
    }

    LifecycleStartEffect(player) {
        onStopOrDispose { player.savePosition() }
    }

    fun navigate(tab: MainTab) {
        if (detailState.target != null) viewModel.closeDetail(returnToOrigin = false)
        tabs = selectTab(tabs, tab)
    }

    fun goBack() {
        when (backStep(showNowPlaying, detailState.target != null, tabs)) {
            BackStep.PLAYER -> showNowPlaying = false
            BackStep.DETAIL -> showNowPlaying = viewModel.closeDetail()
            BackStep.TAB -> tabs = tabs.dropLast(1)
            BackStep.SYSTEM -> Unit
        }
    }

    BackHandler(
        enabled = backStep(showNowPlaying, detailState.target != null, tabs) != BackStep.SYSTEM,
        onBack = ::goBack
    )

    // Android 13+ notification permission for media controls
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(PureBlack)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // Content area
            Box(modifier = Modifier.weight(1f)) {
                if (detailState.target != null) {
                    DetailScreen(
                        state = detailState,
                        currentSongId = playbackState.currentSong?.id,
                        onBack = ::goBack,
                        onPlaySong = ::onSongTap,
                        onPlayAll = { songs -> player.playSong(songs.first(), songs) },
                        onPlayNext = viewModel.playback::playNext,
                        onAddToQueue = viewModel.playback::addToQueue,
                        onStartRadio = viewModel.playback::startSongRadio
                    )
                } else {
                    tabState.SaveableStateProvider(currentTab.name) {
                        when (currentTab) {
                            MainTab.HOME -> {
                                LifecycleStartEffect(viewModel) {
                                    val observer = viewModel.observeHome()
                                    onStopOrDispose { observer.cancel() }
                                }
                                val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
                                val shelf by viewModel.homeState.collectAsStateWithLifecycle()
                                val picks by viewModel.artistPicks.collectAsStateWithLifecycle()
                                val language = settings.recommendedLanguage
                                val homeState = if (shelf.language == language) shelf
                                    else HomeUiState(language = language, isLoading = true)
                                HomeScreen(
                                    currentSongId = playbackState.currentSong?.id,
                                    preferredArtists = settings.preferredArtists,
                                    artistPicks = picks,
                                    onRefreshArtist = viewModel::refreshArtist,
                                    onSelectMix = viewModel::selectMix,
                                    recentPlays = recentPlays,
                                    homeState = homeState,
                                    onOpenSettings = { navigate(MainTab.SETTINGS) },
                                    onOpenSearch = { navigate(MainTab.SEARCH) },
                                    onOpenLanguagePicker = { showLanguageDialog = true },
                                    onOpenArtistPicker = { showArtistPicker = true },
                                    onOpenDetail = viewModel::openDetail,
                                    onPlaySong = ::onSongTap,
                                    onPlayNext = viewModel.playback::playNext,
                                    onAddToQueue = viewModel.playback::addToQueue,
                                    onStartRadio = viewModel.playback::startSongRadio,
                                    onRefreshRecommendations = viewModel::refreshHome
                                )
                            }

                            MainTab.SEARCH -> {
                                val searchState by viewModel.searchState.collectAsStateWithLifecycle()
                                val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
                                SearchScreen(
                                    state = searchState,
                                    recentSearches = searchHistory,
                                    currentSongId = playbackState.currentSong?.id,
                                    onQueryChange = viewModel::onSearchQueryChanged,
                                    onSubmitQuery = viewModel::submitSearch,
                                    onFilterChange = viewModel::onSearchFilterChanged,
                                    onDeleteRecent = viewModel::deleteSearchHistoryItem,
                                    onPlaySong = ::onSongTap,
                                    onPlayNext = viewModel.playback::playNext,
                                    onAddToQueue = viewModel.playback::addToQueue,
                                    onStartRadio = viewModel.playback::startSongRadio,
                                    onOpenDetail = viewModel::openDetail
                                )
                            }

                            MainTab.LIBRARY -> {
                                val favorites by viewModel.favorites.collectAsStateWithLifecycle()
                                val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
                                LibraryScreen(
                                    favorites = favorites,
                                    recentPlays = recentPlays,
                                    currentSongId = playbackState.currentSong?.id,
                                    onPlaySong = ::onSongTap,
                                    onPlayNext = viewModel.playback::playNext,
                                    onAddToQueue = viewModel.playback::addToQueue,
                                    onStartRadio = viewModel.playback::startSongRadio
                                )
                            }

                            MainTab.SETTINGS -> {
                                SettingsScreen(
                                    settings = settings,
                                    onOpenLanguagePicker = { showLanguageDialog = true },
                                    onOpenArtistPicker = { showArtistPicker = true },
                                    onToggleLrclib = viewModel::setLrclibEnabled,
                                    onToggleAutoplay = viewModel::setAutoplayEnabled,
                                    onTogglePreload = viewModel::setPreloadNextTrack,
                                    onOpenQualityPicker = { showQualityPrefDialog = true },
                                    onToggleShuffle = viewModel::setShuffleEnabled,
                                    onOpenRepeatPicker = { showRepeatDialog = true },
                                    onToggleAmoledBlack = viewModel::setAmoledPureBlack,
                                    onClearSearchHistory = viewModel::clearSearchHistory,
                                    onClearListeningHistory = viewModel::clearListeningHistory,
                                    onClearArtworkCache = viewModel::clearArtworkCache
                                )
                            }
                        }
                    }
                }
            }

            // A single pinned bar on all tabs, including Home, while playing or paused.
            val currentSong = playbackState.currentSong
            if (currentSong != null) {
                MiniPlayerBar(
                    song = currentSong,
                    isPlaying = playbackState.isPlaying,
                    isBuffering = playbackState.isBuffering,
                    onTogglePlay = viewModel.playback::togglePlayPause,
                    onOpenNowPlaying = { showNowPlaying = true }
                )
            }

            MinimalBottomNavBar(
                currentTab = currentTab,
                onSelect = ::navigate
            )
        }

        // Full-screen Now Playing Overlay
        AnimatedVisibility(
            visible = showNowPlaying,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            // A background color doesn't stop hit testing. Put a touch target behind
            // the player controls so taps on artwork, the title and gaps end here.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = {}) })
            // The mini-player and notification don't use UI progress ticks.
            LifecycleStartEffect(player) {
                player.setProgressVisible(true)
                onStopOrDispose { player.setProgressVisible(false) }
            }
            val fullPlayer by player.state.collectAsStateWithLifecycle()
            val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
            NowPlayingScreen(
                state = fullPlayer,
                isFavorite = fullPlayer.currentSong?.id in favoriteIds,
                onDismiss = { showNowPlaying = false },
                onTogglePlayPause = viewModel.playback::togglePlayPause,
                onPrevious = viewModel.playback::skipPrevious,
                onNext = viewModel.playback::skipNext,
                onSeekTo = viewModel.playback::seekTo,
                onToggleShuffle = viewModel.playback::toggleShuffle,
                onCycleRepeat = viewModel.playback::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onOpenQueue = { showQueueSheet = true },
                onOpenLyrics = { if (fullPlayer.currentSong != null) showLyricsSheet = true },
                onOpenQualityPicker = { showActiveQualityDialog = true },
                onStartRadio = viewModel.playback::startSongRadio,
                onOpenDetail = viewModel::openPlayerAlbum,
                onRetryPlayback = player::retryPlayback,
                loadCredits = viewModel::loadCredits,
                onClearError = viewModel.playback::clearError
            )
        }
        SnackbarHost(
            hostState = radioHost,
            modifier = if (showNowPlaying) {
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp)
            } else {
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 78.dp)
            }
        )
    }

    // Dialogs & Sheets
    if (showLanguageDialog) {
        val languageOptions by viewModel.languageOptions.collectAsStateWithLifecycle()
        LanguagePickerDialog(
            options = languageOptions,
            selected = settings.recommendedLanguage,
            onSelect = {
                viewModel.setRecommendedLanguage(it)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showArtistPicker) {
        ArtistPicker(
            selected = settings.preferredArtists,
            search = viewModel::findArtists,
            onSave = {
                viewModel.savePreferredArtists(it)
                showArtistPicker = false
            },
            onDismiss = { showArtistPicker = false }
        )
    }

    if (showQualityPrefDialog) {
        QualityPreferenceDialog(
            selected = settings.audioQuality,
            onSelect = {
                viewModel.setAudioQuality(it)
                showQualityPrefDialog = false
            },
            onDismiss = { showQualityPrefDialog = false }
        )
    }

    if (showActiveQualityDialog) {
        val qualityState by player.state.collectAsStateWithLifecycle()
        ActiveTrackQualityDialog(
            variants = qualityState.currentSong?.streamVariants.orEmpty(),
            active = qualityState.activeVariant,
            onSelect = {
                viewModel.playback.switchActiveQuality(it)
                showActiveQualityDialog = false
            },
            onDismiss = { showActiveQualityDialog = false }
        )
    }

    if (showRepeatDialog) {
        RepeatModeDialog(
            selected = settings.repeatMode,
            onSelect = {
                viewModel.setRepeatMode(it)
                showRepeatDialog = false
            },
            onDismiss = { showRepeatDialog = false }
        )
    }

    if (showQueueSheet) {
        val queueState by player.state.collectAsStateWithLifecycle()
        QueueBottomSheet(
            state = queueState,
            onDismiss = { showQueueSheet = false },
            onSelectIndex = { index, id ->
                if (player.state.value.currentIndex == index && player.state.value.currentSong?.id == id) {
                    player.cancelPendingSelection()
                    showQueueSheet = false
                } else player.skipToQueueIndex(index, id)
            },
            onMoveItem = viewModel.playback::moveQueueItem,
            onRemoveItem = viewModel.playback::removeFromQueue,
            onClearQueue = {
                player.clearQueue()
                showQueueSheet = false
                showNowPlaying = false
            }
        )
    }

    if (showLyricsSheet) {
        val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
        val track = playbackState.currentSong
        if (track == null) {
            LaunchedEffect(Unit) { showLyricsSheet = false }
        } else {
            LifecycleStartEffect(track.id, settings.lrclibEnabled) {
                viewModel.loadLyricsFor(track)
                onStopOrDispose { viewModel.dismissLyrics() }
            }
            val position = if (lyricsState.result is LyricsResult.Synced) {
                player.state.collectAsStateWithLifecycle()
            } else null
            LyricsBottomSheet(
                lyricsState = lyricsState.takeIf { it.songId == track.id }
                    ?: LyricsUiState(songId = track.id, isLoading = true),
                trackTitle = track.title,
                currentPositionMs = { position?.value?.positionMs ?: 0L },
                lrclibEnabled = settings.lrclibEnabled,
                onRetry = { viewModel.loadLyricsFor(track, retry = true) },
                onDismiss = { showLyricsSheet = false }
            )
        }
    }
}
