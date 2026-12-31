package com.personal.saavnplayer.ui

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LyricsUiState(
    val songId: String? = null,
    val isLoading: Boolean = false,
    val result: LyricsResult? = null,
    val error: String? = null,
    val notice: String? = null,
    val fromLrclib: Boolean = false
)

/** One in-memory result. Changing the track or consent invalidates it immediately. */
internal class LyricsLoader(
    private val scope: CoroutineScope,
    private val primary: suspend (String) -> AppResult<LyricsResult>,
    private val secondary: suspend (Song) -> AppResult<LyricsResult>
) {
    private val current = MutableStateFlow(LyricsUiState())
    val state = current.asStateFlow()
    private var request: Job? = null
    private var permission = false

    fun dismiss() {
        request?.cancel()
        request = null
        if (current.value.isLoading) current.value = LyricsUiState()
    }

    fun show(song: Song, allowLrclib: Boolean, retry: Boolean = false) {
        val old = current.value
        if (!retry && old.songId == song.id && permission == allowLrclib &&
            (request?.isActive == true || (old.error == null && old.result != null &&
                old.result !is LyricsResult.Unavailable))) return
        dismiss()
        permission = allowLrclib
        current.value = LyricsUiState(song.id, isLoading = true)
        request = scope.launch {
            try {
                val first = primary(song.id)
                ensureActive()
                val original = (first as? AppResult.Success<LyricsResult>)?.data
                if (!allowLrclib || original is LyricsResult.Synced || original is LyricsResult.Plain) {
                    current.value = LyricsUiState(song.id, result = original, error = (first as? AppResult.Error)?.message)
                    return@launch
                }
                val excerpt = original as? LyricsResult.Excerpt
                current.value = LyricsUiState(song.id, isLoading = true, result = excerpt,
                    notice = "Checking LRCLIB…")
                val other = secondary(song)
                ensureActive()
                current.value = when (other) {
                    is AppResult.Error -> LyricsUiState(song.id, result = excerpt, error = other.message)
                    is AppResult.Success -> {
                        val result = other.data
                        if (result is LyricsResult.Unavailable && excerpt != null) {
                            LyricsUiState(song.id, result = excerpt, notice = result.reason)
                        } else {
                            LyricsUiState(song.id, result = result, fromLrclib = true)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                current.value = LyricsUiState(song.id, result = current.value.result,
                    error = "Couldn’t load lyrics. Please retry.")
            }
        }
    }
}
