package com.personal.saavnplayer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personal.saavnplayer.ui.MainViewModel
import com.personal.saavnplayer.ui.components.ActiveTrackQualityDialog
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

@Composable
private fun MusicPlayerRoot(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playbackState by viewModel.playback.state.collectAsStateWithLifecycle()
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val languageOptions by viewModel.languageOptions.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showQualityPrefDialog by remember { mutableStateOf(false) }
    var showActiveQualityDialog by remember { mutableStateOf(false) }
    var showRepeatDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }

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
                        onBack = viewModel::closeDetail,
                        onPlaySong = { song, list -> viewModel.playback.playSong(song, list) },
                        onPlayNext = viewModel.playback::playNext,
                        onAddToQueue = viewModel.playback::addToQueue,
                        onStartRadio = viewModel.playback::startSongRadio
                    )
                } else {
                    when (currentTab) {
                        MainTab.HOME -> HomeScreen(
                            playbackState = playbackState,
                            recentPlays = recentPlays,
                            homeState = homeState,
                            selectedLanguage = settings.recommendedLanguage,
                            onOpenSettings = { currentTab = MainTab.SETTINGS },
                            onOpenSearch = { currentTab = MainTab.SEARCH },
                            onOpenLanguagePicker = { showLanguageDialog = true },
                            onOpenNowPlaying = { showNowPlaying = true },
                            onTogglePlayPause = viewModel.playback::togglePlayPause,
                            onPlaySong = { song, list -> viewModel.playback.playSong(song, list) },
                            onPlayNext = viewModel.playback::playNext,
                            onAddToQueue = viewModel.playback::addToQueue,
                            onStartRadio = viewModel.playback::startSongRadio,
                            onRefreshRecommendations = { viewModel.loadHomeRecommendations() }
                        )

                        MainTab.SEARCH -> SearchScreen(
                            state = searchState,
                            recentSearches = searchHistory,
                            currentSongId = playbackState.currentSong?.id,
                            onQueryChange = viewModel::onSearchQueryChanged,
                            onSubmitQuery = viewModel::submitSearch,
                            onFilterChange = viewModel::onSearchFilterChanged,
                            onDeleteRecent = viewModel::deleteSearchHistoryItem,
                            onPlaySong = { song, list -> viewModel.playback.playSong(song, list) },
                            onPlayNext = viewModel.playback::playNext,
                            onAddToQueue = viewModel.playback::addToQueue,
                            onStartRadio = viewModel.playback::startSongRadio,
                            onOpenDetail = viewModel::openDetail
                        )

                        MainTab.LIBRARY -> LibraryScreen(
                            favorites = favorites,
                            recentPlays = recentPlays,
                            currentSongId = playbackState.currentSong?.id,
                            onPlaySong = { song, list -> viewModel.playback.playSong(song, list) },
                            onPlayNext = viewModel.playback::playNext,
                            onAddToQueue = viewModel.playback::addToQueue,
                            onStartRadio = viewModel.playback::startSongRadio
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            onOpenLanguagePicker = { showLanguageDialog = true },
                            onToggleAutoplay = viewModel::setAutoplayEnabled,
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

            // Persistent Mini-Player above bottom navigation (shown whenever a song is loaded
            // outside the Home hero view or actively playing on any tab)
            val currentSong = playbackState.currentSong
            if (currentSong != null && (currentTab != MainTab.HOME || detailState.target != null)) {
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
                onSelect = { tab ->
                    if (detailState.target != null) viewModel.closeDetail()
                    currentTab = tab
                }
            )
        }

        // Full-screen Now Playing Overlay
        AnimatedVisibility(
            visible = showNowPlaying,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            NowPlayingScreen(
                state = playbackState,
                isFavorite = playbackState.currentSong?.id in favoriteIds,
                onDismiss = { showNowPlaying = false },
                onTogglePlayPause = viewModel.playback::togglePlayPause,
                onPrevious = viewModel.playback::skipPrevious,
                onNext = viewModel.playback::skipNext,
                onSeekTo = viewModel.playback::seekTo,
                onToggleShuffle = viewModel.playback::toggleShuffle,
                onCycleRepeat = viewModel.playback::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onOpenQueue = { showQueueSheet = true },
                onOpenLyrics = {
                    playbackState.currentSong?.id?.let(viewModel::loadLyricsFor)
                    showLyricsSheet = true
                },
                onOpenQualityPicker = { showActiveQualityDialog = true },
                onStartRadio = viewModel.playback::startSongRadio,
                onOpenDetail = { target ->
                    viewModel.openDetail(target)
                },
                onClearError = viewModel.playback::clearError
            )
        }
    }

    // Dialogs & Sheets
    if (showLanguageDialog) {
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
        ActiveTrackQualityDialog(
            variants = playbackState.currentSong?.streamVariants.orEmpty(),
            active = playbackState.activeVariant,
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
        QueueBottomSheet(
            state = playbackState,
            onDismiss = { showQueueSheet = false },
            onSelectIndex = viewModel.playback::skipToQueueIndex,
            onMoveItem = viewModel.playback::moveQueueItem,
            onRemoveItem = viewModel.playback::removeFromQueue,
            onClearQueue = viewModel.playback::clearQueue
        )
    }

    if (showLyricsSheet) {
        LyricsBottomSheet(
            lyricsState = lyricsState,
            currentPositionMs = playbackState.positionMs,
            onDismiss = { showLyricsSheet = false }
        )
    }
}
