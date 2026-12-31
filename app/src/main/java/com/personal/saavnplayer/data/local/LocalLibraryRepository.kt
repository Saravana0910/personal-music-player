package com.personal.saavnplayer.data.local

import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

class LocalLibraryRepository(private val dao: LibraryDao) {

    private val json = Json { ignoreUnknownKeys = true }

    val favorites: Flow<List<Song>> = dao.observeFavorites().map { list -> list.map { it.toSong() } }
        .flowOn(Dispatchers.Default)
    val favoriteIds: Flow<Set<String>> = dao.observeFavoriteIds().map { it.toSet() }
    val recentPlays: Flow<List<Song>> = dao.observeRecentPlays().map { list -> list.map { it.toSong() } }
        .flowOn(Dispatchers.Default)
    val searchHistory: Flow<List<String>> = dao.observeSearchHistory().map { list -> list.map { it.query } }

    suspend fun toggleFavorite(song: Song, currentlyFavorite: Boolean) {
        if (currentlyFavorite) {
            dao.deleteFavorite(song.id)
        } else {
            dao.upsertFavorite(
                FavoriteSongEntity(
                    id = song.id,
                    title = song.title,
                    subtitle = song.subtitle,
                    artistNames = song.artistNames,
                    primaryArtistId = song.primaryArtistId,
                    albumId = song.albumId,
                    albumName = song.albumName,
                    durationSec = song.durationSec,
                    language = song.language,
                    artworkSmallUrl = song.artworkSmallUrl,
                    artworkLargeUrl = song.artworkLargeUrl,
                    streamVariantsJson = encodeVariants(song.streamVariants),
                    has320KbpsFlag = song.has320KbpsFlag,
                    addedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun recordPlayed(song: Song) {
        dao.upsertRecentPlay(
            RecentPlayEntity(
                id = song.id,
                title = song.title,
                subtitle = song.subtitle,
                artistNames = song.artistNames,
                primaryArtistId = song.primaryArtistId,
                albumId = song.albumId,
                albumName = song.albumName,
                durationSec = song.durationSec,
                language = song.language,
                artworkSmallUrl = song.artworkSmallUrl,
                artworkLargeUrl = song.artworkLargeUrl,
                streamVariantsJson = encodeVariants(song.streamVariants),
                has320KbpsFlag = song.has320KbpsFlag,
                playedAt = System.currentTimeMillis()
            )
        )
        dao.trimRecentPlays()
    }

    suspend fun recentPlayById(songId: String): Song? = dao.recentPlayById(songId)?.toSong()

    suspend fun clearHistory() = dao.clearRecentPlays()

    suspend fun saveSearchQuery(query: String) {
        val cleaned = query.trim()
        if (cleaned.length < 2) return
        dao.upsertSearchQuery(SearchHistoryEntity(cleaned, System.currentTimeMillis()))
    }

    suspend fun deleteSearchQuery(query: String) = dao.deleteSearchQuery(query)
    suspend fun clearSearchHistory() = dao.clearSearchHistory()

    private fun encodeVariants(variants: List<StreamVariant>): String =
        runCatching { json.encodeToString(ListSerializer(StreamVariant.serializer()), variants) }.getOrDefault("[]")

    private fun decodeVariants(raw: String): List<StreamVariant> =
        runCatching { json.decodeFromString(ListSerializer(StreamVariant.serializer()), raw) }.getOrDefault(emptyList())

    private fun FavoriteSongEntity.toSong() = Song(
        id = id,
        title = title,
        subtitle = subtitle,
        artistNames = artistNames,
        primaryArtistId = primaryArtistId,
        albumId = albumId,
        albumName = albumName,
        durationSec = durationSec,
        language = language,
        artworkSmallUrl = artworkSmallUrl,
        artworkLargeUrl = artworkLargeUrl,
        streamVariants = decodeVariants(streamVariantsJson),
        has320KbpsFlag = has320KbpsFlag
    )

    private fun RecentPlayEntity.toSong() = Song(
        id = id,
        title = title,
        subtitle = subtitle,
        artistNames = artistNames,
        primaryArtistId = primaryArtistId,
        albumId = albumId,
        albumName = albumName,
        durationSec = durationSec,
        language = language,
        artworkSmallUrl = artworkSmallUrl,
        artworkLargeUrl = artworkLargeUrl,
        streamVariants = decodeVariants(streamVariantsJson),
        has320KbpsFlag = has320KbpsFlag
    )
}
