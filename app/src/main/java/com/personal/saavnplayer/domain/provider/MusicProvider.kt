package com.personal.saavnplayer.domain.provider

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

/**
 * Provider abstraction isolating UI, local library, and Media3 playback
 * from unofficial upstream API specifics.
 */
interface MusicProvider {
    val providerName: String

    suspend fun searchAll(query: String): AppResult<SearchAllResults>
    suspend fun searchSongs(query: String, page: Int = 1, limit: Int = 20): AppResult<List<Song>>
    suspend fun searchAlbums(query: String, page: Int = 1, limit: Int = 20): AppResult<List<AlbumSummary>>
    suspend fun searchArtists(query: String, page: Int = 1, limit: Int = 20): AppResult<List<ArtistSummary>>
    suspend fun searchPlaylists(query: String, page: Int = 1, limit: Int = 20): AppResult<List<PlaylistSummary>>

    suspend fun getSongById(songId: String): AppResult<Song>
    suspend fun getSongCredits(songId: String): AppResult<SongCredits>
    suspend fun getAlbumById(albumId: String): AppResult<AlbumDetail>
    suspend fun getArtistById(artistId: String): AppResult<ArtistDetail>
    suspend fun getArtistSongs(artistId: String, page: Int = 1): AppResult<List<Song>>
    suspend fun getPlaylistById(playlistId: String, page: Int = 1, limit: Int = 50): AppResult<PlaylistDetail>

    /**
     * Fetches recommendations/radio tracks seeded from [seedSongId].
     * Implementations must apply [language] only where reliably supported
     * (and/or via verified track metadata filtering).
     */
    suspend fun getSongRecommendations(
        seedSongId: String,
        limit: Int = 15,
        language: LanguageOption = LanguageOption.ALL
    ): AppResult<List<Song>>

    /**
     * Fetches Home discovery items for the preferred language.
     * Note: Because saavn-extension-main has no dedicated home/trending module,
     * adapters may derive this from transparent language-seeded search queries.
     */
    suspend fun getDiscoveryRecommendations(
        language: LanguageOption = LanguageOption.ALL,
        limit: Int = 15
    ): AppResult<List<Song>>

    /**
     * Returns real lyrics only when provided by the upstream repository.
     * Never fabricate lyric text or timestamps.
     */
    suspend fun getLyrics(songId: String): AppResult<LyricsResult>
}
