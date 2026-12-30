package com.personal.saavnplayer.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.personal.saavnplayer.MusicApp
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.domain.model.AlbumDetail
import com.personal.saavnplayer.domain.model.AlbumSummary
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.ArtistDetail
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.AudioQualityPreference
import com.personal.saavnplayer.domain.model.DetailTarget
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.PlaylistDetail
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.SearchAllResults
import com.personal.saavnplayer.domain.model.SearchFilter
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val isLoading: Boolean = false,
    val error: String? = null,
    val allResults: SearchAllResults = SearchAllResults(),
    val songs: List<Song> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
)

data class HomeUiState(
    val isLoading: Boolean = false,
    val recommendations: List<Song> = emptyList(),
    val error: String? = null,
    val emptyLanguageMessage: String? = null
)

data class DetailUiState(
    val target: DetailTarget? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val album: AlbumDetail? = null,
    val artist: ArtistDetail? = null,
    val playlist: PlaylistDetail? = null
)

data class LyricsUiState(
    val songId: String? = null,
    val isLoading: Boolean = false,
    val result: LyricsResult? = null,
    val error: String? = null
)

@OptIn(FlowPreview::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MusicApp
    private val provider = app.musicProvider
    private val library = app.libraryRepository
    private val settingsRepo = app.settingsRepository
    val playback = app.playbackController

    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val favorites: StateFlow<List<Song>> = library.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteIds: StateFlow<Set<String>> = library.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val recentPlays: StateFlow<List<Song>> = library.recentPlays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val searchHistory: StateFlow<List<String>> = library.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _languageOptions = MutableStateFlow(LanguageOption.DEFAULT_OPTIONS)
    val languageOptions: StateFlow<List<LanguageOption>> = _languageOptions.asStateFlow()

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val searchQueryFlow = MutableStateFlow("")
    private var searchJob: Job? = null
    private var homeJob: Job? = null

    init {
        // Refresh Home discovery recommendations whenever the preferred language changes.
        viewModelScope.launch {
            settingsRepo.settingsFlow
                .map { it.recommendedLanguage }
                .distinctUntilChanged()
                .collect { lang ->
                    loadHomeRecommendations(lang)
                }
        }

        // Debounced search input (never blocks main thread).
        viewModelScope.launch {
            searchQueryFlow
                .debounce(380L)
                .distinctUntilChanged()
                .collect { query ->
                    if (query.trim().length >= 2) {
                        executeSearch(query.trim(), _searchState.value.filter, saveHistory = true)
                    } else if (query.isBlank()) {
                        _searchState.update {
                            it.copy(
                                isLoading = false,
                                error = null,
                                allResults = SearchAllResults(),
                                songs = emptyList(),
                                albums = emptyList(),
                                artists = emptyList(),
                                playlists = emptyList()
                            )
                        }
                    }
                }
        }
    }

    fun loadHomeRecommendations(language: LanguageOption = settings.value.recommendedLanguage) {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, error = null, emptyLanguageMessage = null) }
            when (val res = provider.getDiscoveryRecommendations(language = language, limit = 12)) {
                is AppResult.Success -> {
                    if (res.data.isNotEmpty()) {
                        _languageOptions.update {
                            RecommendationLanguageFilter.mergeDiscoveredLanguages(it, res.data)
                        }
                    }
                    val emptyMsg = if (res.data.isEmpty() && !language.isAll) {
                        "No ${language.displayName} recommendations found right now. Try manual search or switch language."
                    } else null
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            recommendations = res.data,
                            error = null,
                            emptyLanguageMessage = emptyMsg
                        )
                    }
                }
                is AppResult.Error -> {
                    _homeState.update {
                        it.copy(isLoading = false, error = res.message)
                    }
                }
            }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchState.update { it.copy(query = newQuery, error = null) }
        searchQueryFlow.value = newQuery
    }

    fun onSearchFilterChanged(filter: SearchFilter) {
        _searchState.update { it.copy(filter = filter) }
        val q = _searchState.value.query.trim()
        if (q.length >= 2) {
            executeSearch(q, filter, saveHistory = false)
        }
    }

    fun submitSearch(query: String) {
        val cleaned = query.trim()
        _searchState.update { it.copy(query = cleaned) }
        searchQueryFlow.value = cleaned
        if (cleaned.length >= 2) {
            executeSearch(cleaned, _searchState.value.filter, saveHistory = true)
        }
    }

    private fun executeSearch(query: String, filter: SearchFilter, saveHistory: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (saveHistory) library.saveSearchQuery(query)
            _searchState.update { it.copy(isLoading = true, error = null) }
            when (filter) {
                SearchFilter.ALL -> {
                    when (val res = provider.searchAll(query)) {
                        is AppResult.Success -> {
                            _languageOptions.update {
                                RecommendationLanguageFilter.mergeDiscoveredLanguages(it, res.data.songs)
                            }
                            _searchState.update {
                                it.copy(isLoading = false, allResults = res.data, songs = res.data.songs)
                            }
                        }
                        is AppResult.Error -> _searchState.update { it.copy(isLoading = false, error = res.message) }
                    }
                }
                SearchFilter.SONGS -> {
                    when (val res = provider.searchSongs(query)) {
                        is AppResult.Success -> _searchState.update { it.copy(isLoading = false, songs = res.data) }
                        is AppResult.Error -> _searchState.update { it.copy(isLoading = false, error = res.message) }
                    }
                }
                SearchFilter.ALBUMS -> {
                    when (val res = provider.searchAlbums(query)) {
                        is AppResult.Success -> _searchState.update { it.copy(isLoading = false, albums = res.data) }
                        is AppResult.Error -> _searchState.update { it.copy(isLoading = false, error = res.message) }
                    }
                }
                SearchFilter.ARTISTS -> {
                    when (val res = provider.searchArtists(query)) {
                        is AppResult.Success -> _searchState.update { it.copy(isLoading = false, artists = res.data) }
                        is AppResult.Error -> _searchState.update { it.copy(isLoading = false, error = res.message) }
                    }
                }
                SearchFilter.PLAYLISTS -> {
                    when (val res = provider.searchPlaylists(query)) {
                        is AppResult.Success -> _searchState.update { it.copy(isLoading = false, playlists = res.data) }
                        is AppResult.Error -> _searchState.update { it.copy(isLoading = false, error = res.message) }
                    }
                }
            }
        }
    }

    fun openDetail(target: DetailTarget) {
        _detailState.value = DetailUiState(target = target, isLoading = true)
        viewModelScope.launch {
            when (target) {
                is DetailTarget.Album -> when (val res = provider.getAlbumById(target.id)) {
                    is AppResult.Success -> _detailState.update { it.copy(isLoading = false, album = res.data) }
                    is AppResult.Error -> _detailState.update { it.copy(isLoading = false, error = res.message) }
                }
                is DetailTarget.Artist -> when (val res = provider.getArtistById(target.id)) {
                    is AppResult.Success -> _detailState.update { it.copy(isLoading = false, artist = res.data) }
                    is AppResult.Error -> _detailState.update { it.copy(isLoading = false, error = res.message) }
                }
                is DetailTarget.Playlist -> when (val res = provider.getPlaylistById(target.id)) {
                    is AppResult.Success -> _detailState.update { it.copy(isLoading = false, playlist = res.data) }
                    is AppResult.Error -> _detailState.update { it.copy(isLoading = false, error = res.message) }
                }
            }
        }
    }

    fun closeDetail() {
        _detailState.value = DetailUiState()
    }

    fun loadLyricsFor(songId: String) {
        if (_lyricsState.value.songId == songId && _lyricsState.value.result != null) return
        _lyricsState.value = LyricsUiState(songId = songId, isLoading = true)
        viewModelScope.launch {
            when (val res = provider.getLyrics(songId)) {
                is AppResult.Success -> _lyricsState.update { it.copy(isLoading = false, result = res.data) }
                is AppResult.Error -> _lyricsState.update { it.copy(isLoading = false, error = res.message) }
            }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            library.toggleFavorite(song, song.id in favoriteIds.value)
        }
    }

    fun deleteSearchHistoryItem(query: String) {
        viewModelScope.launch { library.deleteSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { library.clearSearchHistory() }
    }

    fun clearListeningHistory() {
        viewModelScope.launch { library.clearHistory() }
    }

    fun clearArtworkCache() {
        app.imageLoader.memoryCache?.clear()
        viewModelScope.launch {
            runCatching { app.imageLoader.diskCache?.clear() }
        }
    }

    // Settings updates
    fun setRecommendedLanguage(language: LanguageOption) {
        viewModelScope.launch { settingsRepo.setRecommendedLanguage(language) }
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoplayEnabled(enabled) }
    }

    fun setAudioQuality(quality: AudioQualityPreference) {
        viewModelScope.launch { settingsRepo.setAudioQuality(quality) }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setShuffleEnabled(enabled) }
    }

    fun setRepeatMode(mode: RepeatModeOption) {
        viewModelScope.launch { settingsRepo.setRepeatMode(mode) }
    }

    fun setAmoledPureBlack(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAmoledPureBlack(enabled) }
    }
}
