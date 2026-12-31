package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.lyrics.LineTimings
import com.personal.saavnplayer.data.provider.lyrics.LrclibProvider
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.ui.LyricsLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic metadata and markers only. All HTTP fixtures use loopback. */
class LyricsLookupTest {
    private val song = Song("internal", "Item & 1", "", "Artist A", albumName = "Album", durationSec = 120)
    private val preview = LyricsResult.Excerpt("sample")
    private val full = LyricsResult.Plain("plain")
    private val missing = LyricsResult.Unavailable("unavailable")

    @Test fun optInAndTrackArePartOfTheCacheKey() = runBlocking {
        var calls = 0
        val loader = LyricsLoader(this, { AppResult.Success(preview) }, {
            calls++
            AppResult.Success(full)
        })
        loader.show(song, false)
        yield()
        assertEquals(preview, loader.state.value.result)
        assertEquals(0, calls)
        loader.show(song, true)
        yield()
        assertTrue(loader.state.value.fromLrclib)
        assertEquals(full, loader.state.value.result)
        loader.dismiss()
        loader.show(song, true)
        yield()
        assertEquals(1, calls)
        loader.show(song, false)
        yield()
        assertEquals(preview, loader.state.value.result)
        assertEquals(1, calls)
    }

    @Test fun completePrimaryResultNeverCallsFallback() = runBlocking {
        val loader = LyricsLoader(this, { AppResult.Success(full) }, { error("Unexpected request") })
        loader.show(song, true)
        yield()
        assertEquals(full, loader.state.value.result)
        assertTrue(!loader.state.value.fromLrclib)
    }

    @Test fun lookupMissPreservesTheJioSaavnExcerpt() = runBlocking {
        val loader = LyricsLoader(this, { AppResult.Success(preview) }, { AppResult.Success(missing) })
        loader.show(song, true)
        yield()
        assertEquals(preview, loader.state.value.result)
        assertEquals(missing.reason, loader.state.value.notice)
    }

    @Test fun rapidSkipSuppressesThePreviousResult() = runBlocking {
        val first = CompletableDeferred<Unit>()
        val loader = LyricsLoader(this, { id ->
            if (id == song.id) first.await()
            AppResult.Success(LyricsResult.Plain(id))
        }, { error("Unexpected request") })
        loader.show(song, true)
        yield()
        loader.show(song.copy(id = "new"), true)
        first.complete(Unit)
        withTimeout(2_000) { loader.state.first { !it.isLoading } }
        assertEquals(LyricsResult.Plain("new"), loader.state.value.result)
    }

    @Test fun lineTimesHandleIntrosRepeatedMarkersOffsetsAndBackwardSeeks() {
        val lines = LineTimings.parse(
            "[offset:+100]\n[00:05.50][00:10.001]B\n[0:01.2]A\n[02:95.8]bad\n[90:00]outside", 120
        )
        assertEquals(listOf(1300L, 5600L, 10101L), lines.map { it.timestampMs })
        assertEquals(-1, LineTimings.activeIndex(lines, 1299L))
        assertEquals(2, LineTimings.activeIndex(lines, 10101L))
        assertEquals(0, LineTimings.activeIndex(lines, 1300L))
        assertTrue(LineTimings.parse("[ar:meta]\nplain", 100).isEmpty())
    }

    private fun response(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json").setBody(body)

    private fun record(time: Int, synced: String) =
        """{"trackName":"Item & 1","artistName":"Artist A","duration":$time,
           "syncedLyrics":"$synced","plainLyrics":"plain","instrumental":false}"""

    @Test fun metadataIsEncodedAndOnlyValidTimestampsAreSynced() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val lookup = LrclibProvider(server.url("/api/get").toString())
            server.enqueue(response(record(121, "[00:05.55]A")))
            val res = lookup.lookup(song)
            assertTrue(res is AppResult.Success && res.data is LyricsResult.Synced)
            val request = server.takeRequest()
            val url = request.requestUrl!!
            assertEquals(setOf("track_name", "artist_name", "album_name", "duration"), url.queryParameterNames)
            assertEquals(song.title, url.queryParameter("track_name"))
            assertEquals("120", url.queryParameter("duration"))
            assertTrue(request.getHeader("User-Agent").orEmpty().contains("PersonalMusicPlayer"))
            server.enqueue(response(record(120, "[00:99.12]invalid")))
            assertEquals(AppResult.Success(full), lookup.lookup(song))
            server.enqueue(response(record(150, "[00:05.55]B")))
            val wrong = lookup.lookup(song)
            assertTrue(wrong is AppResult.Success && wrong.data is LyricsResult.Unavailable)
        }
    }

    @Test fun busyResponseHonorsRetryAfterAndDoesNotFanOut() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val lookup = LrclibProvider(server.url("/api/get").toString())
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))
            assertTrue(lookup.lookup(song) is AppResult.Error)
            assertTrue(lookup.lookup(song) is AppResult.Error)
            assertEquals(1, server.requestCount)
        }
    }
}
