package com.personal.saavnplayer.data.provider.jiosaavn

/**
 * Isolated upstream endpoint constants for the unofficial JioSaavn API v4 schema
 * associated with the `saavn-extension-main` / `sumitkolhe/jiosaavn-api` layout.
 *
 * The radio context and metadata call were checked against the supplied TypeScript
 * use cases. Other playback calls retain the app's existing behavior.
 */
object JioSaavnEndpoints {
    const val DEFAULT_BASE_URL = "https://www.jiosaavn.com/api.php"

    const val CALL_SEARCH_ALL = "autocomplete.get"
    const val CALL_SEARCH_SONGS = "search.getResults"
    const val CALL_SEARCH_ALBUMS = "search.getAlbumResults"
    const val CALL_SEARCH_ARTISTS = "search.getArtistResults"
    const val CALL_SEARCH_PLAYLISTS = "search.getPlaylistResults"

    const val CALL_SONG_DETAILS = "songs.getDetails"
    // The extension's song-by-ID call supplies radio metadata and lyrics excerpts.
    // Keep this independent of the existing playback resolver.
    const val CALL_TRACK_METADATA = "song.getDetails"
    const val CALL_ALBUM_DETAILS = "content.getAlbumDetails"
    const val CALL_ARTIST_DETAILS = "artist.getArtistPageDetails"
    const val CALL_ARTIST_SONGS = "artist.getArtistMoreSong"
    const val CALL_PLAYLIST_DETAILS = "playlist.getDetails"

    const val CALL_CREATE_STATION = "webradio.createEntityStation"
    const val CALL_GET_STATION_SONGS = "webradio.getSong"

    // Both station requests in the supplied TypeScript specify ApiContextEnum.ANDROID.
    fun contextFor(call: String): String = when (call) {
        CALL_CREATE_STATION, CALL_GET_STATION_SONGS -> "android"
        else -> "web6dot0"
    }

    // Lightweight User-Agent rotation pool (keeps requests working without bloated lists).
    val USER_AGENTS = listOf(
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Safari/605.1.15"
    )
}
