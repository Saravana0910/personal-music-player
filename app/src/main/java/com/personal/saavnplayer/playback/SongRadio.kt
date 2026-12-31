package com.personal.saavnplayer.playback

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.provider.MusicProvider
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException

data class RadioNotice(val message: String, val loading: Boolean = false, val queued: Boolean = false)

internal data class RadioBatch(val songs: List<Song>, val fallbackReason: String? = null) {
    fun notice(): RadioNotice {
        val count = songs.size
        val label = if (count == 1) "song" else "songs"
        val source = if (fallbackReason != null) "$fallbackReason Artist mix" else "Song radio"
        return RadioNotice("$source · $count $label up next", queued = true)
    }
}

/** Explicit Start Song Radio uses one station and at most one artist request.
 * Background autoplay stays on its existing station-only path. */
internal class SongRadio(
    private val station: suspend (String, Int, LanguageOption) -> AppResult<List<Song>>,
    private val byArtistId: suspend (String) -> AppResult<List<Song>>,
    private val byArtistName: suspend (String) -> AppResult<List<Song>>
) {
    constructor(provider: MusicProvider) : this(
        provider::getSongRecommendations,
        { id -> provider.getArtistSongs(id) },
        { name -> provider.searchSongs(name, limit = 24) }
    )

    suspend fun load(seed: Song, language: LanguageOption): AppResult<RadioBatch> =
        withContext(Dispatchers.Default) {
            val response = safeRequest { station(seed.id, LIMIT, language) }
            ensureActive()
            val matches = playable(response, seed.id, language).take(LIMIT)
            if (matches.isNotEmpty()) return@withContext AppResult.Success(RadioBatch(matches))

            val failure = response as? AppResult.Error
            if (failure != null && (failure.cause is IOException || failure.message.contains("HTTP 429"))) {
                return@withContext failure
            }
            val artistId = seed.primaryArtistId?.takeIf { it.isNotBlank() }
            val name = seed.artistNames.substringBefore(',').trim()
            val alternative = when {
                artistId != null -> safeRequest { byArtistId(artistId) }
                name.isNotBlank() && !name.equals("Unknown artist", true) -> safeRequest { byArtistName(name) }
                else -> null
            }
            ensureActive()
            val picks = playable(alternative, seed.id, language).filter {
                artistId != null || it.artistNames.split(',').any { credit -> credit.trim().equals(name, true) }
            }.take(LIMIT)
            when {
                picks.isNotEmpty() -> AppResult.Success(RadioBatch(picks, failure?.message ?: "No station matches."))
                failure != null -> failure
                else -> {
                    val label = if (language.isAll) "" else "${language.displayName} "
                    AppResult.Error("No matching ${label}songs for this track.")
                }
            }
        }

    private fun playable(result: AppResult<List<Song>>?, seedId: String, language: LanguageOption): List<Song> {
        if (result !is AppResult.Success) return emptyList()
        return RecommendationLanguageFilter.filterRecommendations(result.data, language).asSequence()
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.id != seedId && it.streamVariants.isNotEmpty() }
            .distinctBy { it.id }
            .toList()
    }

    private suspend fun safeRequest(block: suspend () -> AppResult<List<Song>>): AppResult<List<Song>> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Error("Couldn’t load radio recommendations.", e)
        }

    private companion object {
        const val LIMIT = 15
    }
}
