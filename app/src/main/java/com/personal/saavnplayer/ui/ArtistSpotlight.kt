package com.personal.saavnplayer.ui

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.provider.MusicProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ArtistPicks(
    val language: LanguageOption = LanguageOption.ALL,
    val artist: ArtistSummary? = null,
    val songs: List<Song> = emptyList(),
    val isLoading: Boolean = false,
    val failed: Boolean = false
)

/** One artist per refresh, even with 12 preferences. No polling or per-artist fan-out. */
internal class ArtistSpotlight(
    private val provider: MusicProvider,
    private val scope: CoroutineScope,
    private val now: () -> Long
) {
    private val current = MutableStateFlow(ArtistPicks())
    val state = current.asStateFlow()
    private var request: Job? = null
    private var choices: List<ArtistSummary> = emptyList()
    private var fetchedAt: Long? = null

    fun show(language: LanguageOption, artists: List<ArtistSummary>, refresh: Boolean = false) {
        val last = current.value
        val same = choices == artists && last.language == language
        if (same && request?.isActive == true) return
        val age = fetchedAt?.let { now() - it } ?: Long.MAX_VALUE
        val ttl = if (last.failed) 60_000L else 30 * 60_000L
        if (same && !refresh && age in 0 until ttl) return
        request?.cancel()
        choices = artists
        fetchedAt = null
        if (artists.isEmpty()) {
            current.value = ArtistPicks(language)
            return
        }
        val previous = if (same) artists.indexOfFirst { it.id == last.artist?.id } else -1
        val artist = artists[(previous + 1) % artists.size]
        val retain = if (same && artist == last.artist) last.songs else emptyList()
        current.value = ArtistPicks(language, artist, retain, isLoading = true)
        request = scope.launch {
            val songs = try {
                withContext(Dispatchers.Default) {
                    when (val result = provider.getArtistSongs(artist.id)) {
                        is AppResult.Success -> homeSongs(result.data, language)
                        is AppResult.Error -> null
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            fetchedAt = now()
            current.value = ArtistPicks(language, artist, songs ?: retain, failed = songs == null)
        }
    }
}
