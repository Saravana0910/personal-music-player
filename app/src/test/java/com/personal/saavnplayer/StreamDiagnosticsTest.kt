package com.personal.saavnplayer

import androidx.media3.common.PlaybackException
import com.personal.saavnplayer.playback.AudioSampleWindow
import com.personal.saavnplayer.playback.PlaybackFailure
import com.personal.saavnplayer.playback.classifyFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDiagnosticsTest {
    @Test
    fun networkFailureAndTimeoutNeverStepDown() {
        for (code in listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        )) {
            val failure = classifyFailure(code, null)
            assertEquals(PlaybackFailure.NETWORK, failure)
            assertFalse(failure.allowLowerQuality(false))
            assertFalse(failure.message.contains("ERROR_CODE"))
        }
    }

    @Test
    fun onlyConfirmedMissingVariantAllowsOneDowngrade() {
        val code = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        val missing = classifyFailure(code, 404)
        assertTrue(missing.allowLowerQuality(false))
        assertFalse(missing.allowLowerQuality(true))
        for (status in listOf(null, 401, 403, 408, 410, 429, 500, 502, 503)) {
            assertFalse(classifyFailure(code, status).allowLowerQuality(false))
        }
        assertEquals(PlaybackFailure.EXPIRED, classifyFailure(code, 403))
        assertEquals(PlaybackFailure.BUSY, classifyFailure(code, 429))
        assertEquals(PlaybackFailure.OTHER, classifyFailure(PlaybackException.ERROR_CODE_DECODING_FAILED, null))
    }

    @Test
    fun measuresSampleBytesAndExcludesTheUnfinishedInterval() {
        // 800 bytes every 20 ms is 320,000 bits/s, independent of wall time.
        val window = AudioSampleWindow()
        repeat(400) { assertNull(window.add(20_000L * it, 800)) }
        val result = requireNotNull(window.add(8_000_000L, 17))
        assertEquals(320_000L, result.measuredBps)
        assertEquals(8_000_000L, result.windowUs)
        assertNull(window.add(8_020_000L, 800))
    }

    @Test
    fun variableFramesUseTheirMeanAcrossAudioTime() {
        val window = AudioSampleWindow()
        repeat(400) { window.add(1_000_000L + 20_000L * it, if (it % 2 == 0) 300 else 500) }
        assertEquals(160_000L, requireNotNull(window.add(9_000_000L, 400)).measuredBps)
    }

    @Test
    fun seekGapAndBackwardsTimestampDiscardPartialWindows() {
        val window = AudioSampleWindow()
        repeat(200) { window.add(20_000L * it, 800) }
        assertNull(window.add(90_000_000L, 800))
        assertNull(window.add(10_000_000L, 800))
        window.reset()
        repeat(400) { assertNull(window.add(10_000_000L + it * 20_000L, 240)) }
        assertEquals(96_000L, requireNotNull(window.add(18_000_000L, 100)).measuredBps)
    }

    @Test
    fun shortInvalidAndSeparatePreloadedTracksNeverInventMeasurements() {
        val current = AudioSampleWindow()
        val next = AudioSampleWindow()
        repeat(200) {
            assertNull(current.add(it * 20_000L, 800))
            assertNull(next.add(it * 20_000L, 120))
        }
        assertNull(next.add(-1L, 10))
        assertNull(next.add(8_000_000L, 0))
        for (i in 200..399) assertNull(current.add(i * 20_000L, 800))
        assertEquals(320_000L, requireNotNull(current.add(8_000_000L, 800)).measuredBps)
    }
}
