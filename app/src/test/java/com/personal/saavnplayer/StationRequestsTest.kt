package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnProvider
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StationRequestsTest {
    private val server = MockWebServer()
    private lateinit var provider: JioSaavnProvider

    @Before
    fun start() {
        server.start()
        provider = JioSaavnProvider(baseUrl = server.url("/api.php").toString())
    }

    @After
    fun stop() {
        server.shutdown()
    }

    @Test
    fun bothStationCallsUseAndroidWithSourceEncodingAndNoLanguageCookie() = runTest {
        server.enqueue(MockResponse().setBody("""{"stationid":"mix-1"}"""))
        server.enqueue(MockResponse().setBody("""{"stationid":"mix-1"}"""))
        val result = provider.getSongRecommendations("a/b c+", 15, LanguageOption("tamil", "Tamil"))
        assertTrue(result is AppResult.Success && result.data.isEmpty())
        assertEquals(2, server.requestCount)
        val creation = server.takeRequest()
        val songs = server.takeRequest()
        for (request in listOf(creation, songs)) {
            val url = requireNotNull(request.requestUrl)
            assertEquals("android", url.queryParameter("ctx"))
            assertEquals("4", url.queryParameter("api_version"))
            assertEquals("json", url.queryParameter("_format"))
            assertEquals("0", url.queryParameter("_marker"))
            assertEquals("application/json", request.getHeader("Content-Type"))
            assertNull(request.getHeader("Cookie"))
            assertNull(url.queryParameter("language"))
        }
        val first = requireNotNull(creation.requestUrl)
        assertEquals("webradio.createEntityStation", first.queryParameter("__call"))
        assertEquals("""["a%2Fb%20c%2B"]""", first.queryParameter("entity_id"))
        assertEquals("queue", first.queryParameter("entity_type"))
        val second = requireNotNull(songs.requestUrl)
        assertEquals("webradio.getSong", second.queryParameter("__call"))
        assertEquals("mix-1", second.queryParameter("stationid"))
        assertEquals("15", second.queryParameter("k"))
    }

    @Test
    fun incompleteCardsUseOneOrderedLookupWithoutSeedDuplicatesOrWrongLanguage() = runTest {
        server.enqueue(MockResponse().setBody("""{"stationid":"mix-2"}"""))
        server.enqueue(MockResponse().setBody("""
            {
              "stationid":"mix-2",
              "0":{"song":{"id":"seed","title":"Seed"}},
              "1":{"song":{"id":"one","title":"First","language":"tamil"}},
              "2":{"song":{"id":"one","title":"Duplicate"}},
              "3":{"song":{"id":"other","title":"Other","language":"hindi"}},
              "4":{"song":{"id":"two"}}
            }
        """.trimIndent()))
        server.enqueue(MockResponse().setBody("""{"songs":[]}"""))
        val result = provider.getSongRecommendations("seed", language = LanguageOption("tamil", "Tamil"))
        assertTrue(result is AppResult.Success && result.data.isEmpty())
        assertEquals(3, server.requestCount)
        repeat(2) { server.takeRequest() }
        val details = requireNotNull(server.takeRequest().requestUrl)
        assertEquals("song.getDetails", details.queryParameter("__call"))
        assertEquals("web6dot0", details.queryParameter("ctx"))
        assertEquals("one,two", details.queryParameter("pids"))
    }

    @Test
    fun missingStationIdStopsBeforeSecondRequest() = runTest {
        server.enqueue(MockResponse().setBody("""{"stationid":" "}"""))
        val result = provider.getSongRecommendations("seed")
        assertTrue(result is AppResult.Error && result.message.contains("station"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun httpErrorsNameTheFailedStageWithoutDisplayingResponseText() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).setBody("private response"))
        val create = provider.getSongRecommendations("seed") as AppResult.Error
        assertEquals("Couldn’t create a station (HTTP 503).", create.message)

        server.enqueue(MockResponse().setBody("""{"stationid":"mix-3"}"""))
        server.enqueue(MockResponse().setResponseCode(403).setBody("private response"))
        val load = provider.getSongRecommendations("seed") as AppResult.Error
        assertEquals("Couldn’t load station songs (HTTP 403).", load.message)
        assertEquals(3, server.requestCount)
    }
}
