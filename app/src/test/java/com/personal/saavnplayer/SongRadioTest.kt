package com.personal.saavnplayer

import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import com.personal.saavnplayer.playback.QueueManager
import com.personal.saavnplayer.playback.RadioBatch
import com.personal.saavnplayer.playback.SongRadio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SongRadioTest {
    private val tamil = LanguageOption("tamil", "Tamil")
    private fun track(id: String) = Song(
        id, "Track $id", "", "Example Artist", primaryArtistId = "artist-id", language = "tamil",
        streamVariants = listOf(StreamVariant("test", 96, "https://example.invalid/$id"))
    )
    private val seed = track("seed")

    private fun batch(result: AppResult<RadioBatch>): RadioBatch = when (result) {
        is AppResult.Success -> result.data
        is AppResult.Error -> error(result.message)
    }

    @Test
    fun stationKeepsOrderWithoutDuplicatesOtherLanguagesOrUnavailableTracks() = runTest {
        val radio = SongRadio(
            station = { id, count, language ->
                assertEquals(seed.id, id)
                assertEquals(15, count)
                assertEquals(tamil, language)
                AppResult.Success(listOf(
                    seed, track("first"), track("hi").copy(language = "hindi"), track("first"),
                    track("no-stream").copy(streamVariants = emptyList()),
                    track("unknown").copy(language = null), track("second")
                ))
            },
            byArtistId = { throw AssertionError("Unnecessary artist lookup") },
            byArtistName = { throw AssertionError("Unnecessary search") }
        )
        val result = batch(radio.load(seed, tamil))
        assertEquals(listOf("first", "second"), result.songs.map { it.id })
        assertNull(result.fallbackReason)
        assertTrue(result.notice().queued)
        assertTrue(result.notice().message.contains("2 songs"))
    }

    @Test
    fun stationErrorFallsBackOnceToLabelledArtistMixInChosenLanguage() = runTest {
        var calls = 0
        val radio = SongRadio(
            station = { _, _, _ -> AppResult.Error("Couldn’t create a station.") },
            byArtistId = { id ->
                calls++
                assertEquals("artist-id", id)
                AppResult.Success(listOf(seed, track("other").copy(language = "english")) +
                    (1..20).map { track(it.toString()) })
            },
            byArtistName = { throw AssertionError("Artist ID already known") }
        )
        val result = batch(radio.load(seed, tamil))
        assertEquals(1, calls)
        assertEquals((1..15).map { it.toString() }, result.songs.map { it.id })
        assertTrue(result.notice().message.contains("Artist mix"))
    }

    @Test
    fun missingArtistIdUsesOnlyExactArtistCredits() = runTest {
        val radio = SongRadio(
            station = { _, _, _ -> AppResult.Success(emptyList()) },
            byArtistId = { throw AssertionError("No artist ID") },
            byArtistName = { name ->
                assertEquals("Example Artist", name)
                AppResult.Success(listOf(
                    track("wrong").copy(artistNames = "Example Artist II"),
                    track("right").copy(artistNames = "Guest, example artist", language = null)
                ))
            }
        )
        val result = batch(radio.load(seed.copy(primaryArtistId = null), LanguageOption.ALL))
        assertEquals(listOf("right"), result.songs.map { it.id })
        assertTrue(result.notice().message.contains("1 song up next"))
    }

    @Test
    fun emptyOrWrongLanguageResultsDoNotStartAStation() = runTest {
        val radio = SongRadio(
            station = { _, _, _ -> AppResult.Success(listOf(seed)) },
            byArtistId = { AppResult.Success(listOf(track("other").copy(language = "english"))) },
            byArtistName = { throw AssertionError("Unexpected search") }
        )
        val result = radio.load(seed, tamil)
        assertTrue(result is AppResult.Error)
        assertTrue((result as AppResult.Error).message.contains("Tamil"))
    }

    @Test
    fun offlineAndRateLimitedRequestsDoNotMakeAnotherCall() = runTest {
        for (failure in listOf(AppResult.Error("Offline", IOException()), AppResult.Error("HTTP 429"))) {
            val radio = SongRadio(
                station = { _, _, _ -> failure },
                byArtistId = { throw AssertionError("Unexpected retry") },
                byArtistName = { throw AssertionError("Unexpected search") }
            )
            assertEquals(failure, radio.load(seed, tamil))
        }
    }

    @Test
    fun cancellationIsNeverConvertedIntoAnArtistMix() = runTest {
        val radio = SongRadio(
            station = { _, _, _ -> throw CancellationException("new selection") },
            byArtistId = { throw AssertionError("Unexpected retry") },
            byArtistName = { throw AssertionError("Unexpected search") }
        )
        try {
            radio.load(seed, tamil)
            throw AssertionError("Expected cancellation")
        } catch (e: CancellationException) {
            assertEquals("new selection", e.message)
        }
    }

    @Test
    fun stationPreservesSeedAndMarksGeneratedTracksForBoundedRefill() {
        val queue = QueueManager(listOf(track("old"), seed, track("former-next")), 1)
        val suggestions = (1..QueueManager.MAX_RADIO).map { track(it.toString()) }
        queue.setRadio(seed, listOf(seed) + suggestions + suggestions)
        assertEquals(listOf(seed) + suggestions, queue.items)
        assertEquals(seed, queue.currentSong)
        assertEquals(0, queue.currentIndex)
        queue.selectIndex(queue.size - 1)
        assertFalse(queue.shouldFetchMoreRecommendations(true, keepOrder = true))
        queue.appendRadio(listOf(track("extra")), keepOrder = false)
        assertEquals(seed, queue.items.first())
        assertEquals(suggestions.last(), queue.currentSong)
        assertEquals("extra", queue.items.last().id)
        assertEquals(QueueManager.MAX_RADIO + 1, queue.size)
    }
}
