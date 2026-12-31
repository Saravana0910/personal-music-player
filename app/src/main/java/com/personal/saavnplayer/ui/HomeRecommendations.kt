package com.personal.saavnplayer.ui

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.provider.MusicProvider
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.coroutineContext

data class HomeUiState(
    val language: LanguageOption = LanguageOption.ALL,
    val isLoading: Boolean = false,
    val recommendations: List<Song> = emptyList(),
    val error: String? = null,
    val emptyLanguageMessage: String? = null
)

/**
 * Main-thread owner for one Home shelf. No station creation, history writes,
 * player operations, or background refresh timer. Only catalog work goes off Main.
 */
internal class HomeRecommendations(
    private val provider: MusicProvider,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onSongs: (List<Song>) -> Unit = {}
) {
    private data class Batch(val songs: List<Song>, val playlistId: String?, val fetchedAt: Long)
    private val cache = LinkedHashMap<String, Batch>(4, 0.75f, true)
    private val current = MutableStateFlow(HomeUiState(isLoading = true))
    val state = current.asStateFlow()
    private var request: Job? = null

    // Called on Home entry, foregrounding, or a change to the saved language.
    fun show(language: LanguageOption, refresh: Boolean = false) {
        if (current.value.language == language && request?.isActive == true) return
        request?.cancel()
        val prior = cache[language.code]
        val age = prior?.let { now() - it.fetchedAt } ?: Long.MAX_VALUE
        if (!refresh && prior != null && age in 0 until FRESH_MS) {
            current.value = HomeUiState(language, recommendations = prior.songs)
            return
        }
        val previous = if (age in 0 until MAX_AGE_MS) prior?.songs.orEmpty() else emptyList()
        current.value = HomeUiState(language, isLoading = true, recommendations = previous)
        request = scope.launch {
            val result = try {
                withContext(dispatcher) { load(language, prior?.playlistId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AppResult.Error("Recommendations are unavailable. Please retry.")
            }
            // The provider may still finish a blocking request after the user switches.
            ensureActive()
            when (result) {
                is AppResult.Success -> {
                    val batch = result.data
                    if (batch.songs.isNotEmpty()) {
                        cache[language.code] = batch
                        if (cache.size > MAX_LANGUAGES) cache.remove(cache.keys.first())
                        onSongs(batch.songs)
                        current.value = HomeUiState(language, recommendations = batch.songs)
                    } else if (previous.isNotEmpty()) {
                        current.value = HomeUiState(language, recommendations = previous,
                            error = "No new recommendations. Showing the previous selection.")
                    } else {
                        val label = if (language.isAll) "" else "${language.displayName} "
                        current.value = HomeUiState(language,
                            emptyLanguageMessage = "No ${label}recommendations right now. Try again later.")
                    }
                }
                is AppResult.Error -> current.value = HomeUiState(
                    language, recommendations = previous,
                    error = if (previous.isEmpty()) "Couldn’t load recommendations. Please retry."
                            else "Couldn’t refresh. Showing the previous selection."
                )
            }
        }
    }

    private suspend fun load(language: LanguageOption, previousId: String?): AppResult<Batch> {
        // The existing search terms often match playlist titles better than song titles.
        val query = if (language.isAll) "Top hits" else "${language.displayName} hits"
        val lists = provider.searchPlaylists(query, limit = 6)
        coroutineContext.ensureActive()
        var failure = lists as? AppResult.Error
        if (lists is AppResult.Success) {
            val valid = lists.data.distinctBy { it.id }.filter { it.id.isNotBlank() }
            val matching = valid.filter {
                language.isAll || RecommendationLanguageFilter.normalize(it.language) == language.code
            }.ifEmpty {
                valid.filter { it.language.isNullOrBlank() || it.title.contains(language.displayName, true) }
            }
            if (matching.isNotEmpty()) {
                val index = (matching.indexOfFirst { it.id == previousId } + 1) % matching.size
                val id = matching[index].id
                when (val playlist = provider.getPlaylistById(id, limit = 24)) {
                    is AppResult.Success -> {
                        val songs = select(playlist.data.songs, language)
                        if (songs.isNotEmpty()) return AppResult.Success(Batch(songs, id, now()))
                    }
                    is AppResult.Error -> failure = playlist
                }
            }
        }
        // Avoid a second network timeout offline. Otherwise try one song search.
        failure?.let { if (it.cause is IOException) return it }
        coroutineContext.ensureActive()
        val seed = RecommendationLanguageFilter.discoverySeedQuery(language)
        return when (val fallback = provider.searchSongs(seed, limit = 24)) {
            is AppResult.Error -> fallback
            is AppResult.Success -> {
                val songs = select(fallback.data, language)
                if (songs.isEmpty() && failure != null) failure
                else AppResult.Success(Batch(songs, null, now()))
            }
        }
    }

    private fun select(rows: List<Song>, language: LanguageOption): List<Song> =
        RecommendationLanguageFilter.filterRecommendations(rows, language)
            .asSequence()
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
            .take(MAX_TILES)
            .toList()

    private companion object {
        const val MAX_TILES = 12
        const val MAX_LANGUAGES = 3
        const val FRESH_MS = 30 * 60 * 1000L
        const val MAX_AGE_MS = 2 * 60 * 60 * 1000L
    }
}
