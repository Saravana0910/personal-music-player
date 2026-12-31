package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnProvider
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import com.personal.saavnplayer.data.prefs.ArtistPreferences
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.ui.ArtistSpotlight
import com.personal.saavnplayer.ui.HomeMix
import com.personal.saavnplayer.ui.HomeRecommendations
import com.personal.saavnplayer.ui.screens.recommendationQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Local JSON fixtures only. No playback, media requests, or connection to the catalog. */
class HomeRecommendationsTest {
    private val server = MockWebServer()
    private val tamil = LanguageOption.fromCode("tamil")
    private val hindi = LanguageOption.fromCode("hindi")
    private var time = 0L
    private val lists = """{"results":[
        {"id":"a","title":"Mix A","language":"tamil"},
        {"id":"b","title":"Mix B","language":"tamil"}]}"""
    private fun row(id: String, lang: String) = """{"id":"$id","title":"Item $id","language":"$lang"}"""
    private fun album(rows: String) = """{"id":"a","title":"Mix","list":[$rows]}"""
    private fun search(rows: String) = """{"results":[$rows]}"""
    private fun reply(body: String, status: Int = 200, pause: Long = 0) {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body)
            .setBodyDelay(pause, TimeUnit.MILLISECONDS))
    }
    private fun feed(scope: CoroutineScope) = HomeRecommendations(
        JioSaavnProvider(baseUrl = server.url("/api.php").toString()), scope, { time }
    )
    private suspend fun HomeRecommendations.ready() = withTimeout(5000) { state.first { !it.isLoading } }

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    @Test fun newInstallUsesActualSongLanguageAndAvoidsDuplicateCalls() = runBlocking {
        reply(lists)
        reply(album(listOf(row("x", "Tamil"), row("x", "tamil"), row("y", "hindi"),
            """{"id":"z","title":"Unknown"}""").joinToString()))
        val home = feed(this)
        home.show(tamil)
        home.show(tamil)
        val result = home.ready()
        assertEquals(listOf("x"), result.recommendations.map { it.id })
        home.show(tamil)
        assertEquals(result, home.ready())
        assertEquals(2, server.requestCount)
        val query = server.takeRequest().requestUrl!!
        assertEquals("Tamil hits", query.queryParameter("q"))
        assertNull(query.queryParameter("language"))
        assertEquals("a", server.takeRequest().requestUrl!!.queryParameter("listid"))
    }

    @Test fun emptyPlaylistLookupFallsBackToFilteredBoundedSongSearch() = runBlocking {
        reply(search(""))
        reply(search((0..28).joinToString { row("$it", if (it % 2 == 0) "Tamil" else "English") }))
        val home = feed(this)
        home.show(tamil)
        val out = home.ready()
        assertEquals(12, out.recommendations.size)
        assertTrue(out.recommendations.all { it.language == "tamil" })
        assertEquals(2, server.requestCount)
    }

    @Test fun languageSwitchNeverShowsTheOldLanguageAndRefreshKeepsGoodData() = runBlocking {
        val home = feed(this)
        reply(lists)
        reply(album(row("ta", "Tamil")))
        home.show(tamil)
        val initial = home.ready()
        reply(search(""))
        reply(search(row("hi", "Hindi")))
        home.show(hindi)
        assertTrue(home.state.value.recommendations.isEmpty())
        assertEquals("hi", home.ready().recommendations.single().id)
        home.show(tamil)
        assertEquals(initial, home.ready())
        assertEquals(4, server.requestCount)
        reply("{}", 503)
        reply("{}", 503)
        home.show(tamil, refresh = true)
        val failed = home.ready()
        assertNotNull(failed.error)
        assertEquals(initial.recommendations, failed.recommendations)
    }

    @Test fun slowOldReplyCannotOverwriteAChangedPreference() = runBlocking {
        val home = feed(this)
        reply(lists, pause = 250)
        reply(search(""))
        reply(search(row("new", "Hindi")))
        home.show(tamil)
        kotlinx.coroutines.yield()
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        home.show(hindi)
        assertEquals("new", home.ready().recommendations.single().id)
        kotlinx.coroutines.delay(350)
        assertEquals(hindi, home.state.value.language)
        assertEquals(3, server.requestCount)
    }

    @Test fun expirationRotatesPlaylistsAndManualRefreshBypassesTheCache() = runBlocking {
        val home = feed(this)
        for (n in 1..3) {
            reply(lists)
            reply(album(row("$n", "tamil")))
            home.show(tamil, refresh = n == 3)
            assertEquals("$n", home.ready().recommendations.single().id)
            server.takeRequest()
            assertEquals(if (n == 2) "b" else "a", server.takeRequest().requestUrl!!.queryParameter("listid"))
            if (n == 1) time += 31 * 60 * 1000L
        }
    }

    @Test fun allAllowsUnknownButSpecificLanguageExplainsAnEmptyResult() = runBlocking {
        val home = feed(this)
        val noLang = """{"id":"unknown","title":"Unspecified"}"""
        reply(search(""))
        reply(search(noLang))
        home.show(LanguageOption.ALL)
        assertEquals("unknown", home.ready().recommendations.single().id)
        reply(search(""))
        reply(search(noLang))
        home.show(tamil)
        val result = home.ready()
        assertTrue(result.recommendations.isEmpty())
        assertTrue(result.emptyLanguageMessage.orEmpty().contains("Tamil"))
        assertNull(result.error)
    }

    @Test fun moodsAndLanguageHaveIndependentCoversAndCaches() = runBlocking {
        val home = feed(this)
        reply("""{"results":[
            {"id":"ta","title":"First","more_info":{"language":"Tamil","song_count":"2"}},
            {"id":"en","title":"Other","more_info":{"language":"english"}},
            {"id":"unknown","title":"Tamil"}]}""")
        reply(album(row("t", "tamil")))
        home.show(tamil, mix = HomeMix.LOVE)
        val love = home.ready()
        assertEquals("ta", love.playlists.single().id)
        assertEquals(2, love.playlists.single().songCount)
        assertEquals("Tamil love songs", server.takeRequest().requestUrl!!.queryParameter("q"))
        server.takeRequest()
        reply(lists)
        reply(album(row("p", "tamil")))
        home.show(tamil, mix = HomeMix.PARTY)
        assertEquals("p", home.ready().recommendations.single().id)
        home.show(tamil, mix = HomeMix.LOVE)
        assertEquals(love, home.ready())
        assertEquals(4, server.requestCount)
    }

    @Test fun artistCardsRoundTripWithoutDuplicatesOrFullSizeImages() {
        val first = ArtistSummary("a", "Sample", "Artist", "small", "large")
        val saved = ArtistPreferences.encode(listOf(first, first, first.copy(id = "")))
        assertEquals(listOf(first.copy(artworkLargeUrl = null)), ArtistPreferences.decode(saved))
        assertTrue(ArtistPreferences.decode("invalid").isEmpty())
        assertTrue(ArtistPreferences.decode(null).isEmpty())
        assertEquals(12, ArtistPreferences.cards((0..25).map { first.copy(id = it.toString()) }).size)
    }

    @Test fun artistFeedIsOptionalBoundedAndRotatesWithoutLeakingLanguages() = runBlocking {
        val artists = listOf(ArtistSummary("1", "A", "Artist"), ArtistSummary("2", "B", "Artist"))
        val spotlight = ArtistSpotlight(JioSaavnProvider(server.url("/api.php").toString()), this) { time }
        spotlight.show(tamil, emptyList())
        assertEquals(0, server.requestCount)
        reply("""{"topSongs":{"songs":[${row("x", "Tamil")},${row("y", "Hindi")}]}}""")
        spotlight.show(tamil, artists)
        val ready = withTimeout(5_000) { spotlight.state.first { !it.isLoading } }
        assertEquals(listOf("x"), ready.songs.map { it.id })
        spotlight.show(tamil, artists)
        assertEquals(1, server.requestCount)
        assertEquals("1", server.takeRequest().requestUrl!!.queryParameter("artistId"))
        reply("{}", 503)
        spotlight.show(tamil, artists, refresh = true)
        val next = withTimeout(5_000) { spotlight.state.first { !it.isLoading } }
        assertTrue(next.failed)
        assertTrue(next.songs.isEmpty())
        assertEquals("2", server.takeRequest().requestUrl!!.queryParameter("artistId"))
        spotlight.show(tamil, emptyList())
        assertNull(spotlight.state.value.artist)
    }

    @Test fun queueRetainsTheTappedSummaryAndAlreadyResolvedTracksInOrder() {
        val song = Song("a", "One", "", "Artist")
        val ready = song.copy(id = "b", streamVariants = listOf(StreamVariant("Example", 96, "https://example.invalid/test")))
        val selected = song.copy(id = "c")
        val songs = listOf(song, ready, selected)
        assertEquals(listOf(ready, selected), recommendationQueue(selected, songs))
        assertEquals(listOf(ready), recommendationQueue(ready, songs))
    }
}
