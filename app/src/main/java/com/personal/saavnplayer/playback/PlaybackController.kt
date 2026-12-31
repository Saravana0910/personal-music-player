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
import com.personal.saavnplayer.data.local.PlaybackBookmarks
import com.personal.saavnplayer.data.local.ResumePoint
import com.personal.saavnplayer.data.prefs.SettingsRepository
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import com.personal.saavnplayer.domain.provider.MusicProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.IOException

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
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val streamInfo: StreamInfo? = null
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
    private val radio = SongRadio(musicProvider)
    private val _radioNotice = MutableStateFlow<RadioNotice?>(null)
    val radioNotice = _radioNotice.asStateFlow()

    private var mediaController: MediaController? = null
    private var connectJob: Job? = null
    private var progressJob: Job? = null
    private var progressVisible = false
    private var playRequest: Job? = null
    private var recoveryJob: Job? = null
    private val bookmarks = PlaybackBookmarks(context)
    private val saves = Channel<ResumePoint?>(Channel.CONFLATED)
    private var checkpointJob: Job? = null
    private var restoreJob: Job? = null
    private var queueVersion = 0L
    private var autoplayJob: Job? = null
    private var currentSettings: UserSettings = UserSettings()

    // Track per-song recovery attempts to avoid infinite retry loops.
    private var refreshedForSongId: String? = null
    private var triedLowerQuality = false
    private var streamId: String? = null
    private var streamUrl: String? = null
    private var latestInfo: StreamInfo? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        // A single writer keeps seeks, track changes and Clear Queue in order.
        scope.launch(Dispatchers.IO) {
            var last: ResumePoint? = null
            for (point in saves) {
                if (point != null && point == last) continue
                try {
                    bookmarks.write(point)
                    last = point
                } catch (_: IOException) {
                    // A full or temporarily unavailable disk must not interrupt playback.
                }
            }
        }
        restoreJob = scope.launch {
            val pair = try {
                withContext(Dispatchers.IO) {
                    val point = bookmarks.read() ?: return@withContext null
                    val song = libraryRepository.recentPlayById(point.songId) ?: return@withContext null
                    song to point
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return@launch
            ensureActive()
            if (mediaController == null && queueManager.currentSong == null) {
                restorePaused(pair.first, pair.second)
            }
        }
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                val previous = currentSettings
                currentSettings = settings
                if (previous.recommendedLanguage != settings.recommendedLanguage) {
                    cancelRadioOnEdit()
                    autoplayJob?.cancel()
                }
                if (previous.audioQuality != settings.audioQuality && mediaController == null) {
                    _state.update { it.copy(activeVariant = it.currentSong?.resolveVariant(settings.audioQuality)) }
                }
                if (previous.shuffleEnabled != settings.shuffleEnabled || previous.repeatMode != settings.repeatMode) {
                    applyPlayerModes(settings.shuffleEnabled, settings.repeatMode)
                }
                _state.update {
                    it.copy(
                        shuffleEnabled = settings.shuffleEnabled,
                        repeatMode = settings.repeatMode
                    )
                }
            }
        }
    }

    // Browsing the catalog should not start an audio service. Bind on first playback.
    private fun connect() {
        if (mediaController != null || connectJob?.isActive == true) return
        connectJob = scope.launch {
            try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val future = MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(controller: MediaController) {
                            if (controller === mediaController) {
                                mediaController = null
                                resetPlaybackState()
                            }
                        }
                    }).buildAsync()
                val controller = try {
                    future.await()
                } catch (e: CancellationException) {
                    MediaController.releaseFuture(future)
                    throw e
                }
                mediaController = controller
                controller.addListener(playerListener)
                applyPlayerModes(currentSettings.shuffleEnabled, currentSettings.repeatMode)
                if (controller.mediaItemCount > 0) syncStateFromPlayer(controller)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(errorMessage = "Couldn’t connect to the player. Please try again.") }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            checkpointJob?.cancel()
            if (isPlaying) {
                startProgressLoop()
                checkpointJob = scope.launch {
                    while (isActive) {
                        delay(10_000L)
                        savePosition()
                    }
                }
            } else {
                stopProgressLoop()
                savePosition()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (newPosition.mediaItemIndex != queueManager.currentIndex ||
                mediaController?.currentMediaItem?.mediaId != queueManager.currentSong?.id) return
            _state.update { it.copy(positionMs = newPosition.positionMs.coerceAtLeast(0L)) }
            if (reason == Player.DISCONTINUITY_REASON_SEEK) savePosition()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) savePosition()
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update { it.copy(isBuffering = buffering) }
            if (playbackState == Player.STATE_READY) {
                mediaController?.let { c ->
                    _state.update {
                        it.copy(
                            durationMs = c.duration.coerceAtLeast(0L),
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            errorMessage = null, canRetry = false
                        )
                    }
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val controller = mediaController ?: return
            val idx = controller.currentMediaItemIndex
            if (mediaItem == null || mediaItem.mediaId != queueManager.idAt(idx)) return
            // An explicit load already published its selection. Replacing the URI for
            // a quality change must not re-record the song or reset recovery attempts.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                _state.value.currentSong?.id == mediaItem.mediaId) return
            if (_state.value.currentSong?.id != mediaItem.mediaId) cancelRadioOnEdit()
            val song = queueManager.selectIndex(idx)
            if (song != null) {
                recoveryJob?.cancel()
                refreshedForSongId = null
                triedLowerQuality = false
                val live = currentStreamVariant(song)
                val variant = live ?: song.resolveVariant(currentSettings.audioQuality)
                _state.update {
                    it.copy(
                        currentSong = song,
                        currentIndex = idx,
                        activeVariant = variant,
                        streamInfo = if (live != null) latestInfo else null,
                        canRetry = false,
                        positionMs = controller.currentPosition.coerceAtLeast(0L),
                        durationMs = (song.durationSec * 1000L).coerceAtLeast(controller.duration.coerceAtLeast(0L)),
                        errorMessage = null
                    )
                }
                recordSelection(song, explicitRadio = false)
            }
        }
    }

    private fun currentStreamVariant(song: Song): StreamVariant? =
        if (song.id == streamId) song.streamVariants.firstOrNull { it.url == streamUrl } else null

    // Both the service listener and the controller run on the main thread. They may
    // learn about a transition in either order, so match both the track and its URI.
    internal fun updateStream(id: String?, url: String?, info: StreamInfo?) {
        streamId = id
        streamUrl = url
        latestInfo = info
        if (id == null) {
            recoveryJob?.cancel()
            _state.update { it.copy(streamInfo = null) }
            return
        }
        val song = _state.value.currentSong ?: return
        val variant = currentStreamVariant(song) ?: return
        _state.update { it.copy(activeVariant = variant, streamInfo = info) }
    }

    internal fun onStreamFailed(source: Player, error: PlaybackException, failure: PlaybackFailure) {
        val item = source.currentMediaItem ?: return
        val savedPosition = source.currentPosition.coerceAtLeast(0L)
        val wasPlaying = source.playWhenReady
        recoveryJob?.cancel()
        recoveryJob = scope.launch {
            // Leave Media3's error dispatch before touching the queue. A manual
            // retry, new selection or service shutdown invalidates a pending fix.
            yield()
            val controller = mediaController ?: return@launch
            val song = queueManager.currentSong ?: return@launch
            fun stillCurrent() = controller === mediaController && controller.isConnected &&
                source.playerError === error && source.currentMediaItem == item &&
                queueManager.currentSong?.id == item.mediaId && song.id == item.mediaId
            if (!stillCurrent()) return@launch

            fun stopForRetry(problem: PlaybackFailure) {
                _state.update {
                    it.copy(isPlaying = false, isBuffering = false, positionMs = savedPosition,
                        errorMessage = problem.message, canRetry = true)
                }
                saves.trySend(ResumePoint(song.id, savedPosition, _state.value.durationMs))
            }
            if (failure != PlaybackFailure.MISSING && failure != PlaybackFailure.EXPIRED) {
                stopForRetry(failure)
                return@launch
            }

            val current = song.streamVariants.firstOrNull { it.url == item.localConfiguration?.uri?.toString() }
                ?: _state.value.activeVariant
            fun replace(nextSong: Song, variant: StreamVariant) {
                val index = source.currentMediaItemIndex
                if (index !in 0 until source.mediaItemCount || !stillCurrent()) return
                queueManager.replaceSong(nextSong)
                _state.update {
                    it.copy(currentSong = nextSong, queue = queueManager.items, activeVariant = variant,
                        streamInfo = null, canRetry = false, positionMs = savedPosition, errorMessage = null)
                }
                source.replaceMediaItem(index, nextSong.toMediaItem(variant.url))
                source.seekTo(index, savedPosition)
                source.prepare()
                if (wasPlaying) source.play()
            }

            // A real HTTP 404 permits one step down. No downgrade for an outage,
            // timeout, HTTP 403, rate limit, service error or codec failure.
            if (failure.allowLowerQuality(triedLowerQuality) && current != null) {
                val lower = song.lowerQualityFallback(current.bitrateKbps)
                if (lower != null) {
                    triedLowerQuality = true
                    replace(song, lower)
                    return@launch
                }
            }
            if (refreshedForSongId != song.id) {
                refreshedForSongId = song.id
                val fresh = musicProvider.getSongById(song.id)
                ensureActive()
                if (!stillCurrent()) return@launch
                if (fresh is AppResult.Success && fresh.data.id == song.id) {
                    // Refresh only the current tier. A missing entry in a partial
                    // metadata response is not proof of a lower-quality stream.
                    val variant = fresh.data.streamVariants.firstOrNull { it.bitrateKbps == current?.bitrateKbps }
                    if (variant != null && variant.url != current?.url) {
                        replace(fresh.data, variant)
                        return@launch
                    }
                } else if (fresh is AppResult.Error && fresh.cause is IOException) {
                    stopForRetry(PlaybackFailure.NETWORK)
                    return@launch
                }
            }
            stopForRetry(failure)
        }
    }

    fun retryPlayback() {
        val saved = _state.value
        val controller = mediaController ?: return
        if (!saved.canRetry || controller.currentMediaItem?.mediaId != saved.currentSong?.id) return
        recoveryJob?.cancel()
        clearError()
        controller.seekTo(saved.positionMs.coerceAtLeast(0L))
        controller.prepare()
        controller.play()
    }

    fun cancelPendingSelection() {
        playRequest?.cancel()
        if (_radioNotice.value?.loading == true) _radioNotice.value = null
    }

    fun dismissRadioNotice(notice: RadioNotice) {
        if (_radioNotice.value == notice) _radioNotice.value = null
    }

    private fun cancelRadioOnEdit() {
        if (_radioNotice.value?.loading == true) cancelPendingSelection()
    }

    private fun radioFailure(message: String) {
        _radioNotice.value = RadioNotice("$message Queue unchanged.")
    }

    fun playSong(song: Song, contextQueue: List<Song> = listOf(song), startIndex: Int = 0) {
        startSelection(song, contextQueue, startIndex)
    }

    fun startSongRadio(seedSong: Song) {
        if (_radioNotice.value?.loading == true) return
        val active = _state.value.takeIf { it.currentSong?.id == seedSong.id }
        val seed = active?.currentSong ?: seedSong
        startSelection(seed, listOf(seed), 0, positionMs = active?.positionMs ?: 0L,
            explicitRadio = true, resumeVariant = active?.activeVariant)
    }

    private fun startSelection(
        song: Song,
        contextQueue: List<Song>,
        startIndex: Int,
        positionMs: Long = 0L,
        explicitRadio: Boolean = false,
        resumeVariant: StreamVariant? = null
    ) {
        restoreJob?.cancel()
        cancelPendingSelection()
        if (explicitRadio) {
            autoplayJob?.cancel()
            _radioNotice.value = RadioNotice("Starting song radio…", loading = true)
        } else {
            _radioNotice.value = null
            recoveryJob?.cancel()
        }
        val originalId = queueManager.currentSong?.id
        playRequest = scope.launch {
            // Fetch first. A failed or empty station must not clear the queue or restart audio.
            val batch = if (explicitRadio) {
                val result = radio.load(song, currentSettings.recommendedLanguage)
                ensureActive()
                when (result) {
                    is AppResult.Success -> result.data
                    is AppResult.Error -> {
                        radioFailure(result.message)
                        return@launch
                    }
                }
            } else null
            val ensured = ensurePlayable(song)
            ensureActive()
            if (ensured == null) {
                if (explicitRadio) radioFailure("Couldn’t load the selected song.")
                return@launch
            }
            val selected = resumeVariant?.takeIf { it in ensured.streamVariants }
                ?: ensured.resolveVariant(currentSettings.audioQuality)
            if (selected == null || ensured.id != song.id) {
                if (explicitRadio) radioFailure("This song is unavailable.")
                else _state.update { it.copy(errorMessage = "This song is unavailable.") }
                return@launch
            }
            val controller = awaitController()
            ensureActive()
            if (controller == null) {
                if (explicitRadio) radioFailure("Couldn’t connect to the player.")
                return@launch
            }
            if (batch != null) {
                if (queueManager.currentSong?.id != originalId) {
                    radioFailure("The track changed while loading radio.")
                    return@launch
                }
                if (originalId == song.id && controller.mediaItemCount > 0 &&
                    controller.playbackState != Player.STATE_ENDED && controller.playbackState != Player.STATE_IDLE) {
                    startRadioInPlace(controller, ensured, batch)
                    return@launch
                }
                recoveryJob?.cancel()
            }
            // Always honor the tapped ID. A stale list must never start a different song.
            val targetIndex = selectionIndex(contextQueue, song.id, startIndex)
            val source = when {
                batch != null -> listOf(ensured) + batch.songs
                targetIndex == null -> listOf(song)
                else -> contextQueue
            }
            val target = targetIndex ?: 0
            val playable = ArrayList<Song>(source.size)
            val mediaItems = ArrayList<MediaItem>(source.size)
            var index = 0
            for ((i, entry) in source.withIndex()) {
                val item = if (i == target) ensured else entry
                val variant = if (i == target) selected else item.resolveVariant(currentSettings.audioQuality) ?: continue
                if (i == target) index = playable.size
                playable.add(item)
                mediaItems.add(item.toMediaItem(variant.url))
            }
            queueVersion++
            autoplayJob?.cancel()
            autoplayJob = null
            refreshedForSongId = null
            triedLowerQuality = false
            val initialPosition = if (batch != null && controller.playbackState == Player.STATE_ENDED) 0L else positionMs
            if (batch != null) queueManager.setRadio(ensured, batch.songs)
            else queueManager.setQueue(playable, index)
            _state.update {
                it.copy(
                    currentSong = ensured,
                    queue = playable,
                    currentIndex = index,
                    activeVariant = selected,
                    streamInfo = null, canRetry = false,
                    durationMs = ensured.durationSec * 1000L,
                    positionMs = initialPosition,
                    isFetchingAutoplay = false,
                    errorMessage = null
                )
            }
            controller.setMediaItems(mediaItems, index, initialPosition)
            controller.prepare()
            controller.play()
            recordSelection(ensured, explicitRadio)
            if (batch != null) _radioNotice.value = batch.notice()
        }
    }

    private fun startRadioInPlace(controller: MediaController, seed: Song, batch: RadioBatch) {
        if (!controller.isConnected || !controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
            radioFailure("The player can’t update the queue right now.")
            return
        }
        val index = controller.currentMediaItemIndex
        if (index !in 0 until controller.mediaItemCount || controller.currentMediaItem?.mediaId != seed.id ||
            queueManager.idAt(index) != seed.id) {
            radioFailure("The player changed tracks.")
            return
        }
        val items = batch.songs.map { song ->
            val variant = song.resolveVariant(currentSettings.audioQuality)
            if (variant == null) {
                radioFailure("The station returned an unavailable song.")
                return
            }
            song.toMediaItem(variant.url)
        }
        // Replace only the surrounding items. The current MediaItem, decoder, play/pause
        // state and position stay intact. No prepare, seek or duplicate history entry.
        queueVersion++
        if (index + 1 == controller.mediaItemCount) controller.addMediaItems(items)
        else controller.replaceMediaItems(index + 1, controller.mediaItemCount, items)
        if (index > 0) controller.removeMediaItems(0, index)
        queueManager.setRadio(seed, batch.songs)
        _state.update {
            it.copy(queue = queueManager.items, currentIndex = 0, isFetchingAutoplay = false)
        }
        _radioNotice.value = batch.notice()
    }

    private fun recordSelection(song: Song, explicitRadio: Boolean) {
        scope.launch(Dispatchers.IO) { libraryRepository.recordPlayed(song) }
        // Save the chosen seek position even before the remote controller acknowledges it.
        val shown = _state.value
        saves.trySend(ResumePoint(song.id, shown.positionMs, shown.durationMs))
        if (!explicitRadio) maybeTopUpAutoplay(song)
    }

    fun addToQueue(song: Song) {
        cancelRadioOnEdit()
        val version = queueVersion
        scope.launch {
            val ensured = ensurePlayable(song) ?: return@launch
            if (version != queueVersion || ensured.id != song.id || ensured.streamVariants.isEmpty()) return@launch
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
        cancelRadioOnEdit()
        val version = queueVersion
        scope.launch {
            val ensured = ensurePlayable(song) ?: return@launch
            if (version != queueVersion || ensured.id != song.id || ensured.streamVariants.isEmpty()) return@launch
            if (queueManager.currentSong == null) {
                playSong(ensured)
                return@launch
            }
            val prevSize = queueManager.size
            val prevIdx = queueManager.indexOfId(ensured.id)
            val targetIdx = queueManager.playNext(ensured)
            if (prevIdx != -1 && prevIdx != targetIdx) {
                mediaController?.moveMediaItem(prevIdx, targetIdx)
            } else if (queueManager.size > prevSize) {
                val url = ensured.resolveVariant(currentSettings.audioQuality)?.url ?: return@launch
                mediaController?.addMediaItem(targetIdx, ensured.toMediaItem(url))
            }
            _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
        }
    }

    fun removeFromQueue(index: Int) {
        cancelRadioOnEdit()
        val previous = queueManager.currentSong
        if (!queueManager.removeAt(index)) return
        if (queueManager.size == 0) {
            clearQueue()
            return
        }
        mediaController?.removeMediaItem(index)
        val next = queueManager.currentSong
        if (mediaController == null && next != null && next.id != previous?.id) {
            _state.update { it.copy(positionMs = 0L, durationMs = next.durationSec * 1000L,
                activeVariant = next.resolveVariant(currentSettings.audioQuality)) }
        }
        _state.update {
            it.copy(
                queue = queueManager.items,
                currentIndex = queueManager.currentIndex,
                currentSong = queueManager.currentSong
            )
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        cancelRadioOnEdit()
        if (!queueManager.move(fromIndex, toIndex)) return
        mediaController?.moveMediaItem(fromIndex, toIndex)
        _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
    }

    fun skipToQueueIndex(index: Int, songId: String) {
        if (index == queueManager.currentIndex || queueManager.idAt(index) != songId) return
        val song = queueManager.selectIndex(index) ?: return
        val controller = mediaController
        if (controller == null) {
            startSelection(song, queueManager.items, index)
            return
        }
        cancelPendingSelection()
        controller.seekToDefaultPosition(index)
        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
        controller.play()
    }

    private fun restorePaused(song: Song, point: ResumePoint) {
        val duration = point.durationMs.takeIf { it > 0 } ?: (song.durationSec * 1000L).coerceAtLeast(0)
        queueManager.setQueue(listOf(song))
        _state.update {
            it.copy(
                currentSong = song, currentIndex = 0, queue = queueManager.items,
                durationMs = duration, positionMs = point.copy(durationMs = duration).startMs(),
                activeVariant = song.resolveVariant(currentSettings.audioQuality),
                isPlaying = false, isBuffering = false, isFetchingAutoplay = false
            )
        }
    }

    private fun currentPoint(): ResumePoint? {
        val shown = _state.value
        val song = shown.currentSong ?: return null
        val active = mediaController?.takeIf { it.currentMediaItem?.mediaId == song.id }
        val duration = active?.duration?.takeIf { it > 0L } ?: shown.durationMs
        val position = when {
            active == null -> shown.positionMs
            active.playbackState == Player.STATE_ENDED -> 0L
            else -> active.currentPosition
        }
        return ResumePoint(song.id, position, duration)
    }

    fun savePosition() {
        val point = currentPoint() ?: return
        saves.trySend(point)
    }

    private fun resetPlaybackState() {
        queueVersion++
        restoreJob?.cancel()
        cancelPendingSelection()
        recoveryJob?.cancel()
        autoplayJob?.cancel()
        checkpointJob?.cancel()
        connectJob?.cancel()
        stopProgressLoop()
        queueManager.clear()
        streamId = null
        streamUrl = null
        latestInfo = null
        _radioNotice.value = null
        _state.value = PlaybackUiState(
            shuffleEnabled = currentSettings.shuffleEnabled,
            repeatMode = currentSettings.repeatMode
        )
    }

    private fun disconnect() {
        val old = mediaController
        mediaController = null
        old?.removeListener(playerListener)
        old?.clearMediaItems()
        old?.stop()
        old?.release()
        resetPlaybackState()
    }

    // Swiping away a paused task can release the service without forgetting progress.
    fun releaseInactiveSession() {
        val song = _state.value.currentSong
        val point = currentPoint()
        if (point != null) saves.trySend(point)
        disconnect()
        if (song != null && point != null) restorePaused(song, point)
    }

    fun clearQueue() {
        disconnect()
        saves.trySend(null)
    }

    fun togglePlayPause() {
        val c = mediaController
        if (c == null || c.mediaItemCount == 0) {
            val saved = _state.value
            val song = saved.currentSong ?: return
            if (playRequest?.isActive != true) {
                startSelection(song, saved.queue, saved.currentIndex, saved.positionMs,
                    resumeVariant = saved.activeVariant)
            }
            return
        }
        if (_state.value.canRetry && c.playbackState == Player.STATE_IDLE) {
            retryPlayback()
            return
        }
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) {
            c.pause()
            savePosition()
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        mediaController?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        _state.value.currentSong?.let { saves.trySend(ResumePoint(it.id, clamped, _state.value.durationMs)) }
    }

    fun skipNext() {
        val c = mediaController
        if (c == null) {
            val next = queueManager.currentIndex + 1
            queueManager.idAt(next)?.let { skipToQueueIndex(next, it) }
        } else if (c.hasNextMediaItem()) {
            cancelPendingSelection()
            c.seekToNextMediaItem()
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
        }
    }

    fun skipPrevious() {
        val c = mediaController
        if (c == null) {
            seekTo(0L)
        } else if (c.currentPosition > 3_500L || !c.hasPreviousMediaItem()) {
            seekTo(0L)
        } else {
            cancelPendingSelection()
            c.seekToPreviousMediaItem()
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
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
        val song = queueManager.currentSong ?: return
        if (variant !in song.streamVariants) return
        val controller = mediaController
        if (controller == null) {
            _state.update { it.copy(activeVariant = variant) }
            return
        }
        val idx = controller.currentMediaItemIndex
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val wasPlaying = controller.playWhenReady
        recoveryJob?.cancel()
        refreshedForSongId = null
        triedLowerQuality = false
        if (idx in 0 until controller.mediaItemCount) {
            controller.replaceMediaItem(idx, song.toMediaItem(variant.url))
            controller.seekTo(idx, pos)
            controller.prepare()
            if (wasPlaying) controller.play()
            _state.update { it.copy(activeVariant = variant, streamInfo = null, canRetry = false, errorMessage = null) }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null, canRetry = false) }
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

    private val preserveRadioOrder: Boolean
        get() = currentSettings.shuffleEnabled || currentSettings.repeatMode != RepeatModeOption.OFF

    private fun maybeTopUpAutoplay(seedSong: Song) {
        if (_radioNotice.value?.loading == true) return
        if (!queueManager.shouldFetchMoreRecommendations(
                currentSettings.autoplayEnabled, threshold = 2, keepOrder = preserveRadioOrder
            )) return
        if (autoplayJob?.isActive == true) return
        val version = queueVersion
        autoplayJob = scope.launch {
            _state.update { it.copy(isFetchingAutoplay = true) }
            try {
                val result = musicProvider.getSongRecommendations(
                    seedSongId = seedSong.id,
                    limit = 10,
                    language = currentSettings.recommendedLanguage
                )
                ensureActive()
                if (version != queueVersion || !currentSettings.autoplayEnabled) return@launch
                if (result is AppResult.Success) appendSongsToPlayer(result.data)
            } finally {
                if (queueVersion == version) _state.update { it.copy(isFetchingAutoplay = false) }
            }
        }
    }

    private fun appendSongsToPlayer(songs: List<Song>) {
        val controller = mediaController ?: return
        val valid = songs.filter { it.streamVariants.isNotEmpty() }
        val update = queueManager.appendRadio(valid, keepOrder = preserveRadioOrder)
        update.removed.forEach { controller.removeMediaItems(it.first, it.last + 1) }
        if (update.added.isNotEmpty()) {
            controller.addMediaItems(update.added.map { item ->
                item.toMediaItem(checkNotNull(item.resolveVariant(currentSettings.audioQuality)).url)
            })
            _state.update { it.copy(queue = queueManager.items, currentIndex = queueManager.currentIndex) }
        }
    }

    private suspend fun ensurePlayable(song: Song): Song? {
        if (song.streamVariants.isNotEmpty()) return song
        return when (val fetched = musicProvider.getSongById(song.id)) {
            is AppResult.Success -> fetched.data
            is AppResult.Error -> {
                val message = if (fetched.cause is IOException) "Check your connection and try again."
                    else "Couldn’t load this song. Please try again."
                _state.update { it.copy(errorMessage = message) }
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

    fun setProgressVisible(visible: Boolean) {
        progressVisible = visible
        if (visible) {
            mediaController?.takeIf { it.mediaItemCount > 0 }?.let(::syncStateFromPlayer)
        } else stopProgressLoop()
    }

    private fun startProgressLoop() {
        if (!progressVisible || progressJob?.isActive == true) return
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
