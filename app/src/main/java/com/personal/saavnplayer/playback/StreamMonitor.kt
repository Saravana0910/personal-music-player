package com.personal.saavnplayer.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.BundledExtractorsAdapter
import androidx.media3.exoplayer.source.ProgressiveMediaExtractor
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.TrackOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Observes the service's real player. A MediaController may receive only the
 * error code after IPC, so classify HTTP responses here while the cause exists.
 */
@OptIn(UnstableApi::class)
internal class StreamMonitor(
    private val scope: CoroutineScope,
    private val controller: PlaybackController
) : Player.Listener {
    private val extractors = DefaultExtractorsFactory()
    private val readings = LinkedHashMap<Uri, AudioReading>(4, 0.75f, true)
    private var player: Player? = null

    val factory = ProgressiveMediaExtractor.Factory { _ ->
        SampleExtractor(BundledExtractorsAdapter(extractors)) { uri, reading ->
            // Called once per loaded window on the loader thread. A preloaded
            // item must never overwrite the active stream's measurement.
            scope.launch {
                readings[uri] = reading
                if (readings.size > 3) readings.remove(readings.keys.first())
                player?.let { current ->
                    if (current.currentMediaItem?.localConfiguration?.uri == uri) publish(current)
                }
            }
        }
    }

    fun attach(source: Player) {
        player = source
        source.addListener(this)
    }

    fun detach() {
        player?.removeListener(this)
        player = null
        readings.clear()
        controller.updateStream(null, null, null)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_PLAYER_ERROR)) {
            player.playerError?.let { error ->
                val status = generateSequence(error.cause) { it.cause }.take(8)
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()?.responseCode
                controller.onStreamFailed(player, error, classifyFailure(error.errorCode, status))
            }
        }
        if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
            events.contains(Player.EVENT_TRACKS_CHANGED) ||
            events.contains(Player.EVENT_TIMELINE_CHANGED) ||
            events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) publish(player)
    }

    private fun publish(player: Player) {
        val item = player.currentMediaItem
        val uri = item?.localConfiguration?.uri
        if (item == null || uri == null) {
            if (item == null) readings.clear()
            controller.updateStream(null, null, null)
            return
        }
        // Keep the last valid reading while a failed stream is waiting for Retry.
        if (player.playerError != null) return
        var audio: Format? = null
        var audioTrackCount = 0
        for (group in player.currentTracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            audioTrackCount += group.length
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) audio = group.getTrackFormat(i)
            }
        }
        val info = audio?.let {
            StreamInfo(
                codec = it.codecs, mime = it.sampleMimeType, container = it.containerMimeType,
                sampleRateHz = it.sampleRate.takeIf { hz -> hz > 0 },
                channels = it.channelCount.takeIf { count -> count > 0 },
                reportedBps = it.averageBitrate.takeIf { bps -> bps > 0 },
                peakBps = it.peakBitrate.takeIf { bps -> bps > 0 },
                reading = if (audioTrackCount == 1) readings[uri] else null
            )
        }
        controller.updateStream(item.mediaId, uri.toString(), info)
    }
}

/** Delegate extraction and decoding to Media3. Only observe audio sample metadata. */
@OptIn(UnstableApi::class)
private class SampleExtractor(
    private val delegate: ProgressiveMediaExtractor,
    private val measured: (Uri, AudioReading) -> Unit
) : ProgressiveMediaExtractor by delegate {
    private val window = AudioSampleWindow()
    private var finished = false

    override fun seek(position: Long, seekTimeUs: Long) {
        if (!finished) window.reset()
        delegate.seek(position, seekTimeUs)
    }

    override fun init(
        dataReader: DataReader, uri: Uri, responseHeaders: Map<String, List<String>>,
        position: Long, length: Long, output: ExtractorOutput
    ) {
        val observingOutput = object : ExtractorOutput by output {
            private var audioId: Int? = null
            private var audioOutput: TrackOutput? = null

            override fun track(id: Int, type: Int): TrackOutput {
                if (type != C.TRACK_TYPE_AUDIO || (audioId != null && audioId != id)) {
                    return output.track(id, type)
                }
                audioOutput?.let { return it }
                audioId = id
                val forwarding = object : ForwardingTrackOutput(output.track(id, type)) {
                    override fun sampleMetadata(
                        timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?
                    ) {
                        super.sampleMetadata(timeUs, flags, size, offset, cryptoData)
                        if (finished) return
                        val result = window.add(timeUs, size) ?: return
                        finished = true
                        measured(uri, result)
                    }
                }
                audioOutput = forwarding
                return forwarding
            }
        }
        delegate.init(dataReader, uri, responseHeaders, position, length, observingOutput)
    }
}
