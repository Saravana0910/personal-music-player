package com.personal.saavnplayer.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.personal.saavnplayer.data.local.LocalLibraryRepository
import com.personal.saavnplayer.data.prefs.SettingsRepository
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import com.personal.saavnplayer.domain.provider.MusicProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeVariant: StreamVariant? = null,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val isFetchingAutoplay: Boolean = false,
    val errorMessage: String? = null
)

/**
 * App-scoped coordinator binding Compose UI to Media3's PlaybackService.
 * Survives screen navigation, handles URL refresh / quality fallback, and drives
 * non-blocking autoplay radio refills without ever interrupting active playback.
 */
class PlaybackController(
    private val context: Context,
    private val musicProvider: MusicProvider,
    private val libraryRepository: LocalLibraryRepository,
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueManager = QueueManager()

    private var mediaController: MediaController? = null
    private var connectJob: Job? = null
    private var progressJob: Job? = null
    private var autoplayJob: Job? = null
    private var currentSettings: UserSettings = UserSettings()

    // Track per-song recovery attempts to avoid infinite retry loops.
    private var refreshedForSongId: String? = null
    private var activeBitrateTried: Int? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                currentSettings = settings
                applyPlayerModes(settings.shuffleEnabled, settings.repeatMode)
                _state.update {
                    it.copy(
                        shuffleEnabled = settings.shuffleEnabled,
                        repeatMode = settings.repeatMode
                    )
                }
            }
        }
        connect()
    }

    fun connect() {
        if (mediaController != null || connectJob?.isActive == true) return
        connectJob = scope.launch {
            try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val controller = MediaController.Builder(context, token).buildAsync().await()
                mediaController = controller
                controller.addListener(playerListener)
                applyPlayerModes(currentSettings.shuffleEnabled, currentSettings.repeatMode)
                syncStateFromPlayer(controller)
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = "Could not connect to playback service: ${e.message}") }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startProgressLoop() else stopProgressLoop()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update { it.copy(isBuffering = buffering) }
            if (playbackState == Player.STATE_READY) {
                mediaController?.let { c ->
                    _state.update {
                        it.copy(
                            durationMs = c.duration.coerceAtLeast(0L),
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            errorMessage = null
                        )
                    }
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val controller = mediaController ?: return
            val idx = controller.currentMediaItemIndex
            val song = queueManager.selectIndex(idx)
            if (song != null) {
                refreshedForSongId = null
                activeBitrateTried = song.resolveVariant(currentSettings.audioQuality)?.bitrateKbps
                _state.update {
                    it.copy(
                        currentSong = song,
                        currentIndex = idx,
                        activeVariant = song.resolveVariant(currentSettings.audioQuality),
                        durationMs = (song.durationSec * 1000L).coerceAtLeast(controller.duration.coerceAtLeast(0L)),
                        errorMessage = null
                    )
                }
                scope.launch { libraryRepository.recordPlayed(song) }
                maybeTopUpAutoplay(song)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val song = queueManager.currentSong
            val controller = mediaController
            if (song == null || controller == null) {
                _state.update { it.copy(errorMessage = "Playback failed: ${error.localizedMessage ?: "Unknown error"}") }
                return
            }
            val savedPos = controller.currentPosition.coerceAtLeast(0L)
            scope.launch { recoverFromStreamError(song, savedPos, error) }
        }
    }

    private suspend fun recoverFromStreamError(song: Song, resumePosMs: Long, error: PlaybackException) {
        val controller = mediaController ?: return
        val currentBitrate = activeBitrateTried ?: _state.value.activeVariant?.bitrateKbps ?: 320
        val lower = song.lowerQualityFallback(currentBitrate)

        // Step 1: Step down bitrate variant if a derived higher-tier URL (e.g. 320kbps) returns 404/403.
        if (lower != null) {
            activeBitrateTried = lower.bitrateKbps
            val idx = controller.currentMediaItemIndex
            if (idx in 0 until controller.mediaItemCount) {
                controller.replaceMediaItem(idx, song.toMediaItem(lower.url))
                controller.seekTo(idx, resumePosMs)
                controller.prepare()
                controller.play()
                _state.update {
                    it.copy(
                        activeVariant = lower,
                        errorMessage = "Switched to ${lower.qualityLabel} (higher tier unavailable)."
                    )
                }
                return
            }
        }

        // Step 2: Re-fetch track metadata once to recover from an expired/rotated URL.
        if (refreshedForSongId != song.id) {
            refreshedForSongId = song.id
            when (val fresh = musicProvider.getSongById(song.id)) {
                is AppResult.Success -> {
                    val refreshed = fresh.data
                    val variant = refreshed.resolveVariant(currentSettings.audioQuality)
                    if (variant != null) {
                        queueManager.replaceSong(refreshed)
                        activeBitrateTried = variant.bitrateKbps
                        val idx = controller.currentMediaItemIndex
                        if (idx in 0 until controller.mediaItemCount) {
                            controller.replaceMediaItem(idx, refreshed.toMediaItem(variant.url))
                            controller.seekTo(idx, resumePosMs)
                            controller.prepare()
                            controller.play()
                            _state.update {
                                it.copy(
                                    currentSong = refreshed,
                                    queue = queueManager.items,
                                    activeVariant = variant,
                                    errorMessage = null
                                )
                            }
                            return
                        }
                    }
                }
                is AppResult.Error -> Unit
            }
        }

        _state.update {
            it.copy(
                isBuffering = false,
                errorMessage = "Cannot play \"${song.title}\": ${error.errorCodeName}. Track may be unavailable."
            )
        }
    }

    fun playSong(song: Song, contextQueue: List<Song> = listOf(song), startIndex: Int = 0) {
        scope.launch {
            val controller = awaitController() ?: return@launch
            val safeQueue = if (contextQueue.isEmpty()) listOf(song) else contextQueue
            val resolvedIndex = safeQueue.indexOfFirst { it.id == song.id }.takeIf { it >= 0 } ?: startIndex.coerceIn(0, safeQueue.lastIndex)

            // Ensure playable URLs exist (e.g. if tapped from autocomplete summary lacking encrypted URL).
            val targetSong = safeQueue[resolvedIndex]
            val ensuredSong = if (targetSong.streamVariants.isEmpty()) {
                when (val fetched = musicProvider.getSongById(targetSong.id)) {
                    is AppResult.Success -> fetched.data
                    is AppResult.Error -> {
                        _state.update { it.copy(errorMessage = fetched.message) }
                        return@launch
                    }
                }
            } else targetSong

            val mutableQueue = safeQueue.toMutableList()
            mutableQueue[resolvedIndex] = ensuredSong
            queueManager.setQueue(mutableQueue, resolvedIndex)

            val mediaItems = mutableQueue.mapNotNull { item ->
                val url = item.resolveVariant(currentSettings.audioQuality)?.url
                if (url != null) item.toMediaItem(url) else null
            }

            if (mediaItems.isEmpty()) {
                _state.update { it.copy(errorMessage = "No playable stream URL returned for this track.") }
                return@launch
            }

            val playableIndex = mutableQueue.subList(0, resolvedIndex)
                .count { it.resolveVariant(currentSettings.audioQuality) != null }

            refreshedForSongId = null
            val activeVar = ensuredSong.resolveVariant(currentSettings.audioQuality)
            activeBitrateTried = activeVar?.bitrateKbps

            controller.setMediaItems(mediaItems, playableIndex, 0L)
            controller.prepare()
            controller.play()

            // Keep QueueManager aligned with playable items.
            val playableSongs = mutableQueue.filter { it.resolveVariant(currentSettings.audioQuality) != null }
            queueManager.setQueue(playableSongs, playableIndex)

            _state.update {
                it.copy(
                    currentSong = ensuredSong,
                    queue = queueManager.items,
                    currentIndex = playableIndex,
                    activeVariant = activeVar,
                    durationMs = ensuredSong.durationSec * 1000L,
                    positionMs = 0L,
                    errorMessage = null
                )
            }
            libraryRepository.recordPlayed(ensuredSong)
            maybeTopUpAutoplay(ensuredSong)
        }
    }

    fun startSongRadio(seedSong: Song) {
        scope.launch {
            playSong(seedSong, listOf(seedSong), 0)
            _state.update { it.copy(isFetchingAutoplay = true) }
            val settings = settingsRepository.settingsFlow.first()
            when (val rec = musicProvider.getSongRecommendations(seedSong.id, limit = 15, language = settings.recommendedLanguage)) {
                is AppResult.Success -> {
                    appendSongsToPlayer(rec.data)
                    _state.update { it.copy(isFetchingAutoplay = false) }
                }
                is AppResult.Error -> {
                    _state.update {
                        it.copy(
                            isFetchingAutoplay = false,
                            errorMessage = "Radio recommendations unavailable right now; continuing current track."
                        )
                    }
                }
            }
        }
    }

    fun addToQueue(song: Song) {
        scope.launch {
            val ensured = ensurePlayable(song) ?: return@launch
            if (queueManager.currentSong == null) {
                playSong(ensured)
                return@launch
            }
            if (queueManager.addToEnd(ensured, deduplicate = true)) {
                val url = ensured.resolveVariant(currentSettings.audioQuality)?.url ?: return@launch
                mediaController?.addMediaItem(ensured.toMediaItem(url))
                _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
            }
        }
    }

    fun playNext(song: Song) {
        scope.launch {
            val ensured = ensurePlayable(song) ?: return@launch
            if (queueManager.currentSong == null) {
                playSong(ensured)
                return@launch
            }
            val prevSize = queueManager.items.size
            val prevIdx = queueManager.items.indexOfFirst { it.id == ensured.id }
            val targetIdx = queueManager.playNext(ensured)
            val controller = mediaController ?: return@launch
            if (prevIdx != -1 && prevIdx != targetIdx) {
                controller.moveMediaItem(prevIdx, targetIdx)
            } else if (queueManager.items.size > prevSize) {
                val url = ensured.resolveVariant(currentSettings.audioQuality)?.url ?: return@launch
                controller.addMediaItem(targetIdx, ensured.toMediaItem(url))
            }
            _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
        }
    }

    fun removeFromQueue(index: Int) {
        if (!queueManager.removeAt(index)) return
        mediaController?.removeMediaItem(index)
        _state.update {
            it.copy(
                queue = queueManager.items,
                currentIndex = queueManager.currentIndex,
                currentSong = queueManager.currentSong
            )
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        if (!queueManager.move(fromIndex, toIndex)) return
        mediaController?.moveMediaItem(fromIndex, toIndex)
        _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
    }

    fun skipToQueueIndex(index: Int) {
        val song = queueManager.selectIndex(index) ?: return
        mediaController?.seekToDefaultPosition(index)
        mediaController?.play()
        _state.update { it.copy(currentSong = song, currentIndex = index, errorMessage = null) }
    }

    fun clearQueue() {
        queueManager.clear()
        mediaController?.clearMediaItems()
        mediaController?.stop()
        _state.update {
            it.copy(
                currentSong = null,
                queue = emptyList(),
                currentIndex = -1,
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L
            )
        }
    }

    fun togglePlayPause() {
        val c = mediaController ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare()
            c.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val c = mediaController ?: return
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val c = mediaController ?: return
        if (c.currentPosition > 3_500L || !c.hasPreviousMediaItem()) {
            c.seekTo(0L)
        } else {
            c.seekToPreviousMediaItem()
        }
    }

    fun toggleShuffle() {
        scope.launch {
            settingsRepository.setShuffleEnabled(!currentSettings.shuffleEnabled)
        }
    }

    fun cycleRepeatMode() {
        val next = when (currentSettings.repeatMode) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        scope.launch { settingsRepository.setRepeatMode(next) }
    }

    fun setRepeatMode(mode: RepeatModeOption) {
        scope.launch { settingsRepository.setRepeatMode(mode) }
    }

    fun switchActiveQuality(variant: StreamVariant) {
        val controller = mediaController ?: return
        val song = queueManager.currentSong ?: return
        val idx = controller.currentMediaItemIndex
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.isPlaying
        activeBitrateTried = variant.bitrateKbps
        if (idx in 0 until controller.mediaItemCount) {
            controller.replaceMediaItem(idx, song.toMediaItem(variant.url))
            controller.seekTo(idx, pos)
            controller.prepare()
            if (wasPlaying) controller.play()
            _state.update { it.copy(activeVariant = variant, errorMessage = null) }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun applyPlayerModes(shuffle: Boolean, repeat: RepeatModeOption) {
        val c = mediaController ?: return
        c.shuffleModeEnabled = shuffle
        c.repeatMode = when (repeat) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    private fun maybeTopUpAutoplay(seedSong: Song) {
        if (!queueManager.shouldFetchMoreRecommendations(currentSettings.autoplayEnabled, threshold = 2)) return
        if (autoplayJob?.isActive == true) return
        autoplayJob = scope.launch {
            _state.update { it.copy(isFetchingAutoplay = true) }
            val result = musicProvider.getSongRecommendations(
                seedSongId = seedSong.id,
                limit = 10,
                language = currentSettings.recommendedLanguage
            )
            if (result is AppResult.Success && result.data.isNotEmpty()) {
                appendSongsToPlayer(result.data)
            }
            // Silently ignore autoplay failures so current playback is never interrupted.
            _state.update { it.copy(isFetchingAutoplay = false) }
        }
    }

    private fun appendSongsToPlayer(songs: List<Song>) {
        val controller = mediaController ?: return
        val added = queueManager.addAllUnique(songs)
        val items = added.mapNotNull { s ->
            s.resolveVariant(currentSettings.audioQuality)?.url?.let { s.toMediaItem(it) }
        }
        if (items.isNotEmpty()) {
            controller.addMediaItems(items)
            _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
        }
    }

    private suspend fun ensurePlayable(song: Song): Song? {
        if (song.streamVariants.isNotEmpty()) return song
        return when (val fetched = musicProvider.getSongById(song.id)) {
            is AppResult.Success -> fetched.data
            is AppResult.Error -> {
                _state.update { it.copy(errorMessage = fetched.message) }
                null
            }
        }
    }

    private suspend fun awaitController(): MediaController? {
        mediaController?.let { return it }
        connect()
        connectJob?.join()
        return mediaController
    }

    private fun syncStateFromPlayer(controller: MediaController) {
        _state.update {
            it.copy(
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controller.duration.coerceAtLeast(0L)
            )
        }
        if (controller.isPlaying) startProgressLoop()
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val c = mediaController
                if (c != null && c.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            durationMs = c.duration.coerceAtLeast(it.durationMs)
                        )
                    }
                }
                delay(400L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun Song.toMediaItem(url: String): MediaItem {
        val artUri = bestArtwork(large = true)?.let(Uri::parse)
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artistNames)
            .setAlbumTitle(albumName)
            .setArtworkUri(artUri)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(url)
            .setMediaMetadata(metadata)
            .build()
    }
}
