package com.personal.saavnplayer.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.personal.saavnplayer.MusicApp
import com.personal.saavnplayer.data.prefs.ArtistPreferences
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.data.provider.lyrics.LrclibProvider
import com.personal.saavnplayer.domain.model.AlbumDetail
import com.personal.saavnplayer.domain.model.AlbumSummary
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.ArtistDetail
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.AudioQualityPreference
import com.personal.saavnplayer.domain.model.DetailTarget
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.PlaylistDetail
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.SearchAllResults
import com.personal.saavnplayer.domain.model.SearchFilter
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.SongCredits
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

data class DetailUiState(
    val target: DetailTarget? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val album: AlbumDetail? = null,
    val artist: ArtistDetail? = null,
    val playlist: PlaylistDetail? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MusicApp
    private val provider = app.musicProvider
    private val library = app.libraryRepository
    private val settingsRepo = app.settingsRepository
    val playback = app.playbackController

    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val favorites: StateFlow<List<Song>> = library.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0L), emptyList())

    val favoriteIds: StateFlow<Set<String>> = library.favoriteIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val recentPlays: StateFlow<List<Song>> = library.recentPlays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0L), emptyList())

    val searchHistory: StateFlow<List<String>> = library.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0L), emptyList())

    private val _languageOptions = MutableStateFlow(LanguageOption.DEFAULT_OPTIONS)
    val languageOptions: StateFlow<List<LanguageOption>> = _languageOptions.asStateFlow()

    private val home = HomeRecommendations(provider, viewModelScope, SystemClock::elapsedRealtime) { songs ->
        _languageOptions.update { RecommendationLanguageFilter.mergeDiscoveredLanguages(it, songs) }
    }
    val homeState get() = home.state
    private val spotlight = ArtistSpotlight(provider, viewModelScope, SystemClock::elapsedRealtime)
    val artistPicks get() = spotlight.state

    // Observe persisted preferences only while the Home screen is started. This avoids
    // a speculative "All Languages" request before DataStore returns its first value.
    fun observeHome(): Job = viewModelScope.launch {
        settingsRepo.settingsFlow.map { it.recommendedLanguage to it.preferredArtists }
            .distinctUntilChanged().collect { (language, artists) ->
                home.show(language, mix = homeState.value.mix)
                spotlight.show(language, artists)
            }
    }

    fun selectMix(mix: HomeMix) {
        home.show(settings.value.recommendedLanguage, mix = mix)
    }

    fun refreshHome() {
        home.show(settings.value.recommendedLanguage, refresh = true, mix = homeState.value.mix)
        refreshArtist()
    }

    fun refreshArtist() {
        val saved = settings.value
        spotlight.show(saved.recommendedLanguage, saved.preferredArtists, refresh = true)
    }

    suspend fun findArtists(query: String): AppResult<List<ArtistSummary>> = withContext(Dispatchers.Default) {
        when (val result = provider.searchArtists(query, limit = ArtistPreferences.MAX_ARTISTS)) {
            is AppResult.Success -> AppResult.Success(ArtistPreferences.cards(result.data))
            is AppResult.Error -> result
        }
    }

    fun savePreferredArtists(artists: List<ArtistSummary>) {
        viewModelScope.launch { settingsRepo.setPreferredArtists(artists) }
    }

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val lrclib by lazy { LrclibProvider() }
    private val lyrics = LyricsLoader(viewModelScope, provider::getLyrics) { song -> lrclib.lookup(song) }
    val lyricsState = lyrics.state

    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var beforePlayerAlbum: DetailUiState? = null

    fun onSearchQueryChanged(newQuery: String) {
        val cleaned = newQuery.trim()
        if (cleaned.length < 2) {
            searchJob?.cancel()
            _searchState.update { SearchUiState(query = newQuery, filter = it.filter) }
            return
        }
        _searchState.update { it.copy(query = newQuery, error = null) }
        executeSearch(cleaned, _searchState.value.filter, saveHistory = true, delayed = true)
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
        if (cleaned.length >= 2) {
            executeSearch(cleaned, _searchState.value.filter, saveHistory = true)
        }
    }

    private fun executeSearch(query: String, filter: SearchFilter, saveHistory: Boolean, delayed: Boolean = false) {
        searchJob?.cancel()
        // Submit and filter changes replace the pending debounce instead of firing twice.
        searchJob = viewModelScope.launch {
            if (delayed) delay(380L)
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

    fun openPlayerAlbum(target: DetailTarget) {
        beforePlayerAlbum = _detailState.value
        openDetail(target)
    }

    fun openDetail(target: DetailTarget) {
        detailJob?.cancel()
        _detailState.value = DetailUiState(target = target, isLoading = true)
        detailJob = viewModelScope.launch {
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

    // When a player menu opened an album above an existing detail, restore both layers.
    fun closeDetail(returnToOrigin: Boolean = true): Boolean {
        detailJob?.cancel()
        val previous = beforePlayerAlbum.takeIf { returnToOrigin }
        beforePlayerAlbum = null
        _detailState.value = previous ?: DetailUiState()
        if (previous?.isLoading == true) previous.target?.let(::openDetail)
        return previous != null
    }

    // Hold only the most recent successful lookup. Opening the info sheet is
    // the only reason to request these fields, including for restored songs.
    private var lastCredits: Pair<String, SongCredits>? = null

    suspend fun loadCredits(songId: String): AppResult<SongCredits> {
        lastCredits?.takeIf { it.first == songId }?.let { return AppResult.Success(it.second) }
        val result = provider.getSongCredits(songId)
        if (result is AppResult.Success) lastCredits = songId to result.data
        return result
    }

    fun loadLyricsFor(song: Song, retry: Boolean = false) {
        lyrics.show(song, settings.value.lrclibEnabled, retry)
    }

    fun dismissLyrics() = lyrics.dismiss()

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
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { app.imageLoader.diskCache?.clear() }
        }
    }

    // Settings updates
    fun setRecommendedLanguage(language: LanguageOption) {
        viewModelScope.launch { settingsRepo.setRecommendedLanguage(language) }
    }

    fun setLrclibEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setLrclibEnabled(enabled) }
    }

    fun setPreloadNextTrack(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setPreloadNextTrack(enabled) }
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
