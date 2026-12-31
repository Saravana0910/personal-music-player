package com.personal.saavnplayer.data.provider.lyrics

import com.personal.saavnplayer.BuildConfig
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.random.Random

/** Opt-in, text-only metadata lookup. Never send a catalog ID, stream URL or listening history. */
internal class LrclibProvider(
    private val endpoint: String = "https://lrclib.net/api/get",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(9, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
) {
    @Serializable
    private data class Record(
        val trackName: String,
        val artistName: String,
        val duration: Double,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val requests = Mutex()
    private var blockedUntil = 0L
    private var lastRequest = 0L
    private val noMatch = AppResult.Success(LyricsResult.Unavailable("No matching lyrics on LRCLIB."))
    private val busy = AppResult.Error("LRCLIB is busy. Try again later.")

    suspend fun lookup(song: Song): AppResult<LyricsResult> = withContext(Dispatchers.IO) {
        val title = song.title.trim()
        val artists = song.artistNames.trim()
        if (title.isEmpty() || artists.isEmpty() || artists.equals("Unknown artist", true) ||
            song.durationSec > 3600) return@withContext noMatch
        requests.withLock {
            val exact = request(song, title, artists, song.albumName)
            // On a miss, retry once for film credits that differ between the two catalogs.
            // Keep the duration and require an artist and title match on the returned record.
            val firstArtist = artists.substringBefore(',').trim()
            val simpleTitle = title.replace(filmCredit, "").trim()
            if (exact === noMatch && song.durationSec in 1..3600 && firstArtist.isNotEmpty() &&
                simpleTitle.isNotEmpty() && (firstArtist != artists || simpleTitle != title)) {
                request(song, simpleTitle, firstArtist, null)
            } else exact
        }
    }

    private suspend fun request(
        song: Song,
        title: String,
        artists: String,
        album: String?
    ): AppResult<LyricsResult> {
        if (System.currentTimeMillis() < blockedUntil) return busy
        val gap = lastRequest + 300 - System.currentTimeMillis()
        if (gap > 0) delay(gap.coerceAtMost(300))
        coroutineContext.ensureActive()
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artists)
            .apply {
                if (!album.isNullOrBlank()) addQueryParameter("album_name", album)
                if (song.durationSec in 1..3600) addQueryParameter("duration", song.durationSec.toString())
            }.build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "PersonalMusicPlayer v${BuildConfig.VERSION_NAME} (https://github.com/Saravana0910/personal-music-player)")
            .header("Accept", "application/json").build()
        val call = client.newCall(request)
        // Already on IO. Tie the socket to the sheet so closing or skipping cancels the call.
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            val result = try {
                call.execute().use { response -> parse(response, song) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AppResult.Error("Couldn’t load lyrics from LRCLIB. Please retry.")
            } finally {
                lastRequest = System.currentTimeMillis()
            }
            continuation.resume(result)
        }
    }

    private fun parse(response: Response, song: Song): AppResult<LyricsResult> {
        when (response.code) {
            404 -> return noMatch
            429, 503 -> {
                val seconds = response.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 86_400) ?: 30L
                blockedUntil = System.currentTimeMillis() + seconds * 1000 + Random.nextLong(100, 500)
                return busy
            }
        }
        val body = response.body
        if (!response.isSuccessful || body == null || body.contentType()?.subtype != "json" ||
            body.source().request(512 * 1024L + 1)) {
            return AppResult.Error("LRCLIB sent an unexpected response. Please retry later.")
        }
        val record = json.decodeFromString<Record>(body.string())
        val names = song.artistNames.split(artistSeparator).map(::normalize).filter { it.isNotEmpty() }
        val correctArtist = normalize(song.artistNames) == normalize(record.artistName) ||
            record.artistName.split(artistSeparator).any { normalize(it) in names }
        if (!correctArtist || normalizeTitle(record.trackName) != normalizeTitle(song.title) ||
            (song.durationSec > 0 && abs(record.duration - song.durationSec) > 2.0)) {
            return AppResult.Success(LyricsResult.Unavailable("No reliable match on LRCLIB."))
        }
        if (record.instrumental) {
            return AppResult.Success(LyricsResult.Unavailable("LRCLIB lists this track as instrumental."))
        }
        val lines = LineTimings.parse(record.syncedLyrics.orEmpty(), song.durationSec)
        if (lines.isNotEmpty()) return AppResult.Success(LyricsResult.Synced(lines))
        val plain = record.plainLyrics?.trim()?.takeIf { it.isNotEmpty() && it.length <= 96_000 }
        return if (plain != null) AppResult.Success(LyricsResult.Plain(plain))
        else AppResult.Success(LyricsResult.Unavailable("No readable lyrics on LRCLIB."))
    }

    private fun normalizeTitle(title: String) = normalize(title.replace(filmCredit, ""))
    private fun normalize(value: String) = value.lowercase().replace(punctuation, "")

    private companion object {
        val filmCredit = Regex("""(?i)\s*[\[(]from\s+[^)\]]+[)\]]\s*$""")
        val artistSeparator = Regex("""(?i)\s*(?:,|;| & | feat\.? )\s*""")
        val punctuation = Regex("""[^\p{L}\p{M}\p{N}]+""")
    }
}
