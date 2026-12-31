package com.personal.saavnplayer.playback

import androidx.media3.common.PlaybackException

/** Only confirmed missing renditions may trigger a quality change. */
internal enum class PlaybackFailure(val message: String) {
    NETWORK("Connection lost. Reconnect and retry."),
    BUSY("The music service is busy. Try again shortly."),
    MISSING("This stream is unavailable. Try another quality."),
    EXPIRED("This stream is unavailable. Try again later."),
    OTHER("Playback stopped. Try again or choose another track.");

    fun allowLowerQuality(alreadyTried: Boolean): Boolean = this == MISSING && !alreadyTried
}

internal fun classifyFailure(code: Int, httpStatus: Int?): PlaybackFailure = when {
    code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        code == PlaybackException.ERROR_CODE_TIMEOUT -> PlaybackFailure.NETWORK
    httpStatus == 404 -> PlaybackFailure.MISSING
    httpStatus == 403 || httpStatus == 410 -> PlaybackFailure.EXPIRED
    httpStatus == 408 -> PlaybackFailure.NETWORK
    httpStatus == 429 || (httpStatus != null && httpStatus in 500..599) -> PlaybackFailure.BUSY
    code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> PlaybackFailure.NETWORK
    else -> PlaybackFailure.OTHER
}

data class AudioReading(
    val measuredBps: Long,
    val windowUs: Long
)

data class StreamInfo(
    val codec: String?,
    val mime: String?,
    val container: String?,
    val sampleRateHz: Int?,
    val channels: Int?,
    val reportedBps: Int?,
    val peakBps: Int?,
    val reading: AudioReading?
)

/**
 * One short window of compressed audio sample sizes. A timestamp marks the start
 * of a sample, so the last sample's size belongs to the next interval. No payload
 * copies, network timing or container overhead enter the estimate.
 */
internal class AudioSampleWindow {
    private var startUs = -1L
    private var previousUs = -1L
    private var bytes = 0L
    private var complete = false

    fun reset() {
        startUs = -1L
        previousUs = -1L
        bytes = 0L
        complete = false
    }

    fun add(timeUs: Long, size: Int): AudioReading? {
        if (complete) return null
        if (timeUs < 0 || size <= 0) {
            reset()
            return null
        }
        if (previousUs < 0 || timeUs <= previousUs || timeUs - previousUs > 500_000L) {
            startUs = timeUs
            bytes = 0L
        }
        val elapsed = timeUs - startUs
        previousUs = timeUs
        if (elapsed >= 8_000_000L) {
            complete = true
            return AudioReading((bytes * 8_000_000.0 / elapsed).toLong(), elapsed)
        }
        bytes += size
        return null
    }
}
