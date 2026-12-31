package com.personal.saavnplayer.data.provider.jiosaavn

import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnMapper.asArr
import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnMapper.asObj
import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnMapper.asStr
import com.personal.saavnplayer.domain.model.AlbumDetail
import com.personal.saavnplayer.domain.model.AlbumSummary
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.ArtistDetail
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.domain.model.PlaylistDetail
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.SearchAllResults
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.SongCredits
import com.personal.saavnplayer.domain.provider.MusicProvider
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Concrete MusicProvider targeting JioSaavn's unofficial v4 JSON API directly from Android
 * (no Cloudflare Worker or separate server required).
 */
class JioSaavnProvider(
    private val baseUrl: String = JioSaavnEndpoints.DEFAULT_BASE_URL,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) : MusicProvider {

    override val providerName: String = "JioSaavn (Unofficial API)"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override suspend fun searchAll(query: String): AppResult<SearchAllResults> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return AppResult.Success(SearchAllResults())
        // Note: autocomplete.get returns lightweight summaries; for songs we also query
        // search.getResults so playable encrypted_media_url fields are reliably populated.
        return when (
            val result = executeJson(
                call = JioSaavnEndpoints.CALL_SEARCH_ALL,
                params = mapOf("query" to cleaned)
            )
        ) {
            is AppResult.Error -> result
            is AppResult.Success -> {
                val obj = result.data.asObj()
                    ?: return AppResult.Error("Unexpected response format from search.")
                val base = JioSaavnMapper.parseSearchAll(obj)
                val detailedSongs = when (val songsRes = searchSongs(cleaned, page = 1, limit = 10)) {
                    is AppResult.Success -> songsRes.data.ifEmpty { base.songs }
                    is AppResult.Error -> base.songs
                }
                AppResult.Success(base.copy(songs = detailedSongs))
            }
        }
    }

    override suspend fun searchSongs(query: String, page: Int, limit: Int): AppResult<List<Song>> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return AppResult.Success(emptyList())
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_SEARCH_SONGS,
                params = mapOf(
                    "q" to cleaned,
                    "p" to page.coerceAtLeast(1).toString(),
                    "n" to limit.coerceIn(1, 50).toString()
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> AppResult.Success(JioSaavnMapper.parseSongList(res.data))
        }
    }

    override suspend fun searchAlbums(query: String, page: Int, limit: Int): AppResult<List<AlbumSummary>> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return AppResult.Success(emptyList())
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_SEARCH_ALBUMS,
                params = mapOf(
                    "q" to cleaned,
                    "p" to page.coerceAtLeast(1).toString(),
                    "n" to limit.coerceIn(1, 50).toString()
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val arr = res.data.asObj()?.get("results").asArr() ?: res.data.asArr()
                AppResult.Success(arr?.mapNotNull { it.asObj()?.let(JioSaavnMapper::parseAlbumSummary) } ?: emptyList())
            }
        }
    }

    override suspend fun searchArtists(query: String, page: Int, limit: Int): AppResult<List<ArtistSummary>> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return AppResult.Success(emptyList())
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_SEARCH_ARTISTS,
                params = mapOf(
                    "q" to cleaned,
                    "p" to page.coerceAtLeast(1).toString(),
                    "n" to limit.coerceIn(1, 50).toString()
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val arr = res.data.asObj()?.get("results").asArr() ?: res.data.asArr()
                AppResult.Success(arr?.mapNotNull { it.asObj()?.let(JioSaavnMapper::parseArtistSummary) } ?: emptyList())
            }
        }
    }

    override suspend fun searchPlaylists(query: String, page: Int, limit: Int): AppResult<List<PlaylistSummary>> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return AppResult.Success(emptyList())
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_SEARCH_PLAYLISTS,
                params = mapOf(
                    "q" to cleaned,
                    "p" to page.coerceAtLeast(1).toString(),
                    "n" to limit.coerceIn(1, 50).toString()
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val arr = res.data.asObj()?.get("results").asArr() ?: res.data.asArr()
                AppResult.Success(arr?.mapNotNull { it.asObj()?.let(JioSaavnMapper::parsePlaylistSummary) } ?: emptyList())
            }
        }
    }

    override suspend fun getSongById(songId: String): AppResult<Song> {
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_SONG_DETAILS,
                params = mapOf("pids" to songId)
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val obj = res.data.asObj()
                    ?: return AppResult.Error("Invalid song response.")
                val song = JioSaavnMapper.parseSongsByIdMap(obj).firstOrNull { it.id == songId }
                    ?: JioSaavnMapper.parseSongsByIdMap(obj).firstOrNull()
                if (song != null) AppResult.Success(song)
                else AppResult.Error("Track is unavailable or removed upstream.")
            }
        }
    }

    override suspend fun getAlbumById(albumId: String): AppResult<AlbumDetail> {
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_ALBUM_DETAILS,
                params = mapOf("albumid" to albumId)
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val album = res.data.asObj()?.let(JioSaavnMapper::parseAlbumDetail)
                if (album != null) AppResult.Success(album)
                else AppResult.Error("Could not parse album details.")
            }
        }
    }

    override suspend fun getArtistById(artistId: String): AppResult<ArtistDetail> {
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_ARTIST_DETAILS,
                params = mapOf(
                    "artistId" to artistId,
                    "n_song" to "20",
                    "n_album" to "10",
                    "page" to "0",
                    "sort_order" to "desc",
                    "category" to ""
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val artist = res.data.asObj()?.let(JioSaavnMapper::parseArtistDetail)
                if (artist != null) AppResult.Success(artist)
                else AppResult.Error("Could not parse artist profile.")
            }
        }
    }

    override suspend fun getArtistSongs(artistId: String, page: Int): AppResult<List<Song>> {
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_ARTIST_SONGS,
                params = mapOf(
                    "artistId" to artistId,
                    "page" to (page - 1).coerceAtLeast(0).toString(),
                    "category" to "popularity",
                    "sort_order" to "desc"
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val topSongs = res.data.asObj()?.get("topSongs").asObj()?.get("songs").asArr()
                val songs = topSongs?.mapNotNull { it.asObj()?.let(JioSaavnMapper::parseSong) }
                    ?: JioSaavnMapper.parseSongList(res.data)
                AppResult.Success(songs)
            }
        }
    }

    override suspend fun getPlaylistById(playlistId: String, page: Int, limit: Int): AppResult<PlaylistDetail> {
        return when (
            val res = executeJson(
                call = JioSaavnEndpoints.CALL_PLAYLIST_DETAILS,
                params = mapOf(
                    "listid" to playlistId,
                    "p" to page.coerceAtLeast(1).toString(),
                    "n" to limit.coerceIn(1, 100).toString()
                )
            )
        ) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val playlist = res.data.asObj()?.let(JioSaavnMapper::parsePlaylistDetail)
                if (playlist != null) AppResult.Success(playlist)
                else AppResult.Error("Could not parse playlist details.")
            }
        }
    }

    override suspend fun getSongRecommendations(
        seedSongId: String,
        limit: Int,
        language: LanguageOption
    ): AppResult<List<Song>> = withContext(Dispatchers.Default) {
        if (seedSongId.isBlank()) return@withContext AppResult.Error("Select a song to start radio.")
        val count = limit.coerceIn(1, 30)
        // Equivalent to JSON.stringify([encodeURIComponent(songId)]). OkHttp handles the
        // outer query encoding. The uploaded source sends no language cookie on either call.
        val encoded = URLEncoder.encode(seedSongId, "UTF-8").replace("+", "%20")
            .replace("%21", "!").replace("%27", "'").replace("%28", "(")
            .replace("%29", ")").replace("%7E", "~")
        val creation = executeJson(
            call = JioSaavnEndpoints.CALL_CREATE_STATION,
            params = mapOf(
                "entity_id" to JsonArray(listOf(JsonPrimitive(encoded))).toString(),
                "entity_type" to "queue"
            ),
            timeoutSeconds = 8
        )
        val stationId = when (creation) {
            is AppResult.Error -> return@withContext radioError("create a station", creation)
            is AppResult.Success -> creation.data.asObj()?.get("stationid").asStr()?.trim()
        } ?: return@withContext AppResult.Error("JioSaavn didn’t return a station for this song.")

        ensureActive()
        val response = executeJson(
            call = JioSaavnEndpoints.CALL_GET_STATION_SONGS,
            params = mapOf("stationid" to stationId, "k" to count.toString()),
            timeoutSeconds = 8
        )
        val root = when (response) {
            is AppResult.Error -> return@withContext radioError("load station songs", response)
            is AppResult.Success -> response.data.asObj()
        } ?: return@withContext AppResult.Error("JioSaavn sent an invalid station list.")

        val target = RecommendationLanguageFilter.normalize(language.code)
        val rows = JioSaavnMapper.stationCards(root)
            .filter { it.id != seedSongId }
            .filter { language.isAll || it.language.isNullOrBlank() ||
                RecommendationLanguageFilter.normalize(it.language) == target }
            .distinctBy { it.id }
            .take(30)
            .toList()
        // Request missing metadata in one bounded batch. Keep a usable subset even
        // when the additional detail request fails or returns unrelated IDs.
        val incomplete = rows.filter { row ->
            row.song?.streamVariants.isNullOrEmpty() || (!language.isAll && row.language.isNullOrBlank())
        }.take(count)
        val usable = RecommendationLanguageFilter.filterRecommendations(rows.mapNotNull { it.song }, language)
            .filter { it.streamVariants.isNotEmpty() }
        if (incomplete.isEmpty() || usable.size >= count) {
            return@withContext AppResult.Success(usable.take(count))
        }
        ensureActive()
        val details = executeJson(
            call = JioSaavnEndpoints.CALL_TRACK_METADATA,
            params = mapOf("pids" to incomplete.joinToString(",") { it.id }),
            timeoutSeconds = 6
        )
        val requested = incomplete.mapTo(HashSet()) { it.id }
        val songs = when (details) {
            is AppResult.Error -> return@withContext if (usable.isNotEmpty()) AppResult.Success(usable)
                else radioError("load station track details", details)
            is AppResult.Success -> details.data.asObj()
                ?.let(JioSaavnMapper::parseSongsByIdMap).orEmpty()
                .filter { it.id in requested }.associateBy { it.id }
        }
        val completed = rows.mapNotNull { card ->
            val detail = songs[card.id] ?: return@mapNotNull card.song
            val playable = card.song?.takeIf { it.streamVariants.isNotEmpty() } ?: detail
            playable.copy(language = detail.language ?: card.language)
        }
        AppResult.Success(RecommendationLanguageFilter.filterRecommendations(completed, language)
            .filter { it.streamVariants.isNotEmpty() }.take(count))
    }

    private fun radioError(stage: String, error: AppResult.Error): AppResult.Error {
        // Avoid exposing URLs or server payloads in the UI.
        val status = Regex("""HTTP \d{3}""").find(error.message)?.value
        val detail = when {
            status != null -> " ($status)"
            error.cause is IOException -> " (connection issue)"
            else -> ""
        }
        return AppResult.Error("Couldn’t $stage$detail.", error.cause, error.isHttp403Or404)
    }

    override suspend fun getDiscoveryRecommendations(
        language: LanguageOption,
        limit: Int
    ): AppResult<List<Song>> {
        val seedQuery = RecommendationLanguageFilter.discoverySeedQuery(language)
        return when (val res = searchSongs(seedQuery, page = 1, limit = (limit * 2).coerceAtMost(40))) {
            is AppResult.Error -> res
            is AppResult.Success -> {
                val playable = res.data.filter { it.streamVariants.isNotEmpty() }
                val filtered = RecommendationLanguageFilter.filterRecommendations(playable, language)
                AppResult.Success(filtered.take(limit))
            }
        }
    }

    override suspend fun getSongCredits(songId: String): AppResult<SongCredits> =
        withContext(Dispatchers.Default) {
            if (songId.isBlank()) return@withContext AppResult.Error("No track selected.")
            val result = executeJson(
                call = JioSaavnEndpoints.CALL_TRACK_METADATA,
                params = mapOf("pids" to songId),
                timeoutSeconds = 5
            )
            when (result) {
                is AppResult.Error -> AppResult.Error("Couldn’t load extra credits.", result.cause)
                is AppResult.Success -> {
                    val credits = result.data.asObj()?.let { JioSaavnMapper.parseCredits(it, songId) }
                    if (credits != null) AppResult.Success(credits)
                    else AppResult.Error("No extra credits available.")
                }
            }
        }

    override suspend fun getLyrics(songId: String): AppResult<LyricsResult> {
        if (songId.isBlank()) return AppResult.Error("No track selected.")
        // Upstream removed its full-lyrics use case. Read only the matching metadata
        // record, with no audio resolution, and explicitly label any excerpt.
        val result = executeJson(
            call = JioSaavnEndpoints.CALL_TRACK_METADATA,
            params = mapOf("pids" to songId),
            timeoutSeconds = 5
        )
        return when (result) {
            is AppResult.Error -> if (result.isHttp403Or404) {
                AppResult.Success(LyricsResult.Unavailable("Lyrics aren’t available for this track."))
            } else AppResult.Error("Couldn’t load lyrics. Check your connection and retry.", result.cause)
            is AppResult.Success -> {
                val song = result.data.asObj()?.get("songs").asArr()
                    ?.firstOrNull { it.asObj()?.get("id").asStr() == songId }.asObj()
                val snippet = song?.get("more_info").asObj()?.get("lyrics_snippet") as? JsonPrimitive
                val raw = snippet?.takeIf { it.isString }.asStr()
                val excerpt = SaavnCrypto.decodeHtmlEntities(raw?.take(4096))
                    .replace(Regex("""(?i)<br\s*/?>"""), "\n").trim()
                if (excerpt.isNotBlank() && !excerpt.equals("null", ignoreCase = true)) {
                    AppResult.Success(LyricsResult.Excerpt(excerpt))
                } else {
                    AppResult.Success(LyricsResult.Unavailable("No lyrics were supplied for this track."))
                }
            }
        }
    }

    private suspend fun executeJson(
        call: String,
        params: Map<String, String>,
        timeoutSeconds: Long? = null
    ): AppResult<JsonElement> = withContext(Dispatchers.IO) {
        val httpUrlBuilder = baseUrl.toHttpUrl().newBuilder()
            .addQueryParameter("__call", call)
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("api_version", "4")
            .addQueryParameter("ctx", JioSaavnEndpoints.contextFor(call))

        params.forEach { (k, v) -> httpUrlBuilder.addQueryParameter(k, v) }

        val ua = JioSaavnEndpoints.USER_AGENTS[Random.nextInt(JioSaavnEndpoints.USER_AGENTS.size)]
        val reqBuilder = Request.Builder()
            .url(httpUrlBuilder.build())
            .header("User-Agent", ua)
            .header("Accept", "application/json, text/plain, */*")

        if (JioSaavnEndpoints.contextFor(call) == "android") {
            reqBuilder.header("Content-Type", "application/json")
        }

        try {
            val request = okHttpClient.newCall(reqBuilder.build())
            if (timeoutSeconds != null) request.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
            request.execute().use { response ->
                val code = response.code
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AppResult.Error(
                        message = "Upstream returned HTTP $code.",
                        isHttp403Or404 = (code == 403 || code == 404)
                    )
                }
                if (body.isBlank()) {
                    return@withContext AppResult.Error("Received empty response from server.")
                }
                // Guard against HTML error pages returned with HTTP 200 by proxies/CDNs.
                val trimmed = body.trimStart()
                if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                    return@withContext AppResult.Error("Upstream returned non-JSON content.")
                }
                val parsed = json.parseToJsonElement(trimmed)
                AppResult.Success(parsed)
            }
        } catch (e: SocketTimeoutException) {
            AppResult.Error("Request timed out. Check your connection and retry.", e)
        } catch (e: IOException) {
            AppResult.Error("Network error: ${e.message ?: "Unable to reach JioSaavn."}", e)
        } catch (e: Exception) {
            AppResult.Error("Failed to parse API response: ${e.message ?: "Unknown error"}", e)
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
