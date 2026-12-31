package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnProvider
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.LyricsResult
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class JioSaavnProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var provider: JioSaavnProvider

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        provider = JioSaavnProvider(baseUrl = server.url("/api.php").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun encrypt(plain: String): String {
        val keySpec = SecretKeySpec("38346591".toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun searchSongsParsesPolymorphicFieldsAndVariants() = runTest {
        val encUrl = encrypt("https://aac.saavncdn.com/999/test_96.mp4")
        val mockJson = """
            {
              "results": [
                {
                  "id": "song1",
                  "title": "Sample &amp; Track",
                  "subtitle": "Artist A",
                  "language": "tamil",
                  "image": "http://c.saavncdn.com/111/art-150x150.jpg",
                  "more_info": {
                    "album_id": "alb1",
                    "album": "Test Album",
                    "duration": "215",
                    "320kbps": "true",
                    "encrypted_media_url": "$encUrl",
                    "artistMap": {
                      "primary_artists": [{"id": "ar1", "name": "Artist One"}]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setBody(mockJson).setResponseCode(200))
        val res = provider.searchSongs("sample")
        assertTrue(res is AppResult.Success)
        val songs = (res as AppResult.Success).data
        assertEquals(1, songs.size)
        assertEquals("Sample & Track", songs[0].title)
        assertEquals("Artist One", songs[0].artistNames)
        assertEquals("tamil", songs[0].language)
        assertEquals(215L, songs[0].durationSec)
        assertEquals(5, songs[0].streamVariants.size)
        assertEquals("320 kbps", songs[0].streamVariants.first().qualityLabel)
    }

    @Test
    fun handlesHttp500AndHtmlErrorPagesGracefully() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("Internal error"))
        val httpErr = provider.searchSongs("fail")
        assertTrue(httpErr is AppResult.Error)

        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>blocked</html>"))
        val htmlErr = provider.searchSongs("blocked")
        assertTrue(htmlErr is AppResult.Error)
    }

    @Test
    fun recommendationFiltersByLanguageMetadata() = runTest {
        val encTa = encrypt("https://aac.saavncdn.com/1/ta_96.mp4")
        val encHi = encrypt("https://aac.saavncdn.com/2/hi_96.mp4")
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"stationid": "st123"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "stationid": "st123",
                  "0": {
                    "song": {
                      "id": "ta1", "title": "Tamil Song", "language": "tamil",
                      "more_info": { "encrypted_media_url": "$encTa", "320kbps": "false", "duration": 180 }
                    }
                  },
                  "1": {
                    "song": {
                      "id": "hi1", "title": "Hindi Song", "language": "hindi",
                      "more_info": { "encrypted_media_url": "$encHi", "320kbps": "false", "duration": 200 }
                    }
                  }
                }
                """.trimIndent()
            )
        )
        val res = provider.getSongRecommendations("seed1", language = LanguageOption("tamil", "Tamil"))
        assertTrue(res is AppResult.Success)
        val list = (res as AppResult.Success).data
        assertEquals(1, list.size)
        assertEquals("ta1", list[0].id)
    }

    @Test
    fun lyricsReadsOnlyTheRequestedSongAndLabelsItsExcerpt() = runTest {
        server.enqueue(MockResponse().setBody("""{"songs":[
            {"id":"other","more_info":{"lyrics_snippet":"unrelated"}},
            {"id":"requested","more_info":{"lyrics_snippet":"A &amp; B<br/>C"}}
        ]}"""))
        val result = provider.getLyrics("requested")
        assertEquals(AppResult.Success(LyricsResult.Excerpt("A & B\nC")), result)
        val query = server.takeRequest().requestUrl!!
        assertEquals("song.getDetails", query.queryParameter("__call"))
        assertEquals("requested", query.queryParameter("pids"))
    }

    @Test
    fun lyricsReturnsUnavailableHonestly() = runTest {
        server.enqueue(MockResponse().setBody("""{"songs":[
            {"id":"other","more_info":{"lyrics_snippet":"unrelated"}},
            {"id":"any_id","more_info":{"has_lyrics":"true","lyrics_snippet":null}}
        ]}"""))
        val res = provider.getLyrics("any_id")
        assertTrue(res is AppResult.Success)
        assertTrue((res as AppResult.Success).data is LyricsResult.Unavailable)
    }
}
