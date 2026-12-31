package com.personal.saavnplayer.ui

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.provider.MusicProvider
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.coroutineContext

enum class HomeMix(val label: String, private val seed: String) {
    PICKS("For you", "hits"),
    LOVE("Love songs", "love songs"),
    MELODIES("Melodies", "melodies"),
    PARTY("Party", "party songs"),
    CHILL("Chill", "chill songs");

    fun query(language: LanguageOption) = when {
        !language.isAll -> "${language.displayName} $seed"
        this == PICKS -> "Top hits"
        else -> seed
    }
}

data class HomeUiState(
    val language: LanguageOption = LanguageOption.ALL,
    val isLoading: Boolean = false,
    val recommendations: List<Song> = emptyList(),
    val error: String? = null,
    val emptyLanguageMessage: String? = null,
    val mix: HomeMix = HomeMix.PICKS,
    val playlists: List<PlaylistSummary> = emptyList()
)

internal fun homeSongs(rows: List<Song>, language: LanguageOption): List<Song> =
    RecommendationLanguageFilter.filterRecommendations(rows, language)
        .asSequence()
        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.id }
        .take(12)
        .toList()

/** One playlist lookup supplies both the playlist covers and the seed for song tiles. */
internal class HomeRecommendations(
    private val provider: MusicProvider,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onSongs: (List<Song>) -> Unit = {}
) {
    private data class Key(val language: LanguageOption, val mix: HomeMix)
    private data class Batch(
        val songs: List<Song>, val playlists: List<PlaylistSummary>,
        val playlistId: String?, val fetchedAt: Long
    )
    private val cache = LinkedHashMap<Key, Batch>(4, 0.75f, true)
    private val current = MutableStateFlow(HomeUiState(isLoading = true))
    val state = current.asStateFlow()
    private var request: Job? = null

    fun show(language: LanguageOption, refresh: Boolean = false, mix: HomeMix = HomeMix.PICKS) {
        val key = Key(language, mix)
        val mixChanged = current.value.mix != mix
        if (current.value.language == language && current.value.mix == mix && request?.isActive == true) return
        request?.cancel()
        val prior = cache[key]
        val age = prior?.let { now() - it.fetchedAt } ?: Long.MAX_VALUE
        val previous = prior?.takeIf { age in 0 until MAX_AGE_MS }
        val fresh = !refresh && previous != null && age in 0 until FRESH_MS
        current.value = HomeUiState(
            language = language, mix = mix, isLoading = !fresh,
            recommendations = previous?.songs.orEmpty(), playlists = previous?.playlists.orEmpty()
        )
        if (fresh) return
        request = scope.launch {
            val result = try {
                if (mixChanged) delay(180)
                val lists = withContext(dispatcher) { provider.searchPlaylists(mix.query(language), limit = 8) }
                ensureActive()
                val valid = (lists as? AppResult.Success<List<PlaylistSummary>>)?.data.orEmpty()
                    .asSequence().filter { it.id.isNotBlank() && it.title.isNotBlank() }
                    .distinctBy { it.id }.take(8).toList()
                val covers = valid.filter {
                    language.isAll || RecommendationLanguageFilter.normalize(it.language) == language.code
                }
                // Render covers even if the request for songs is slow or fails.
                if (covers.isNotEmpty()) current.value = current.value.copy(playlists = covers)
                val seeds = covers.ifEmpty { valid.filter { it.language.isNullOrBlank() } }
                withContext(dispatcher) {
                    loadSongs(key, prior?.playlistId, seeds, covers, lists as? AppResult.Error)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AppResult.Error("Recommendations are unavailable. Please retry.")
            }
            ensureActive()
            val batch = (result as? AppResult.Success<Batch>)?.data
            val songs = batch?.songs.orEmpty()
            val lists = batch?.playlists.orEmpty().ifEmpty { previous?.playlists.orEmpty() }
            val label = if (language.isAll) "" else "${language.displayName} "
            current.value = when {
                songs.isNotEmpty() && batch != null -> {
                    cache[key] = batch.copy(playlists = lists)
                    if (cache.size > 3) cache.remove(cache.keys.first())
                    onSongs(songs)
                    HomeUiState(language, recommendations = songs, mix = mix, playlists = lists)
                }
                previous != null -> current.value.copy(isLoading = false,
                    error = "Couldn’t refresh. Showing the previous selection.")
                result is AppResult.Error -> current.value.copy(isLoading = false,
                    error = "Couldn’t load recommendations. Please retry.")
                else -> current.value.copy(isLoading = false, playlists = lists,
                    emptyLanguageMessage = "No ${label}recommendations right now. Try another mix.")
            }
        }
    }

    private suspend fun loadSongs(
        key: Key,
        previousId: String?,
        seeds: List<PlaylistSummary>,
        covers: List<PlaylistSummary>,
        searchError: AppResult.Error?
    ): AppResult<Batch> {
        val (language, mix) = key
        val query = mix.query(language)
        var failure = searchError
        // Untagged playlists can seed the song row. Each song must still match independently.
        if (seeds.isNotEmpty()) {
            val index = (seeds.indexOfFirst { it.id == previousId } + 1) % seeds.size
            val id = seeds[index].id
            when (val playlist = provider.getPlaylistById(id, limit = 24)) {
                is AppResult.Success -> {
                    val songs = homeSongs(playlist.data.songs, language)
                    if (songs.isNotEmpty()) return AppResult.Success(Batch(songs, covers, id, now()))
                }
                is AppResult.Error -> failure = playlist
            }
        }
        failure?.let { if (it.cause is IOException) return it }
        coroutineContext.ensureActive()
        val seed = if (mix == HomeMix.PICKS) RecommendationLanguageFilter.discoverySeedQuery(language) else query
        return when (val fallback = provider.searchSongs(seed, limit = 24)) {
            is AppResult.Error -> fallback
            is AppResult.Success -> {
                val songs = homeSongs(fallback.data, language)
                if (songs.isEmpty() && failure != null) failure
                else AppResult.Success(Batch(songs, covers, null, now()))
            }
        }
    }

    private companion object {
        const val FRESH_MS = 30 * 60 * 1000L
        const val MAX_AGE_MS = 2 * 60 * 60 * 1000L
    }
}
