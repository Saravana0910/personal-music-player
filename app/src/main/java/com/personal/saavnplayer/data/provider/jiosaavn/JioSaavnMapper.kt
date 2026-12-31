package com.personal.saavnplayer.data.provider.jiosaavn

import com.personal.saavnplayer.domain.model.AlbumDetail
import com.personal.saavnplayer.domain.model.AlbumSummary
import com.personal.saavnplayer.domain.model.ArtistDetail
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.PlaylistDetail
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.SearchAllResults
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.SongCredits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Tolerant JSON-tree mapper isolating unofficial API shape drift
 * (e.g., `"duration": "214"` vs `214`, missing `more_info`, string vs object artists).
 */
object JioSaavnMapper {

    fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    fun JsonElement?.asStr(): String? = when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> this.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
        else -> null
    }
    fun JsonElement?.asInt(): Int? = when (this) {
        is JsonPrimitive -> this.intOrNull ?: this.contentOrNull?.toIntOrNull()
        else -> null
    }
    fun JsonElement?.asLong(): Long? = when (this) {
        is JsonPrimitive -> this.longOrNull ?: this.contentOrNull?.toLongOrNull()
        else -> null
    }
    fun JsonElement?.asBool(): Boolean = when (this) {
        is JsonPrimitive -> this.booleanOrNull ?: (this.contentOrNull == "true" || this.contentOrNull == "1")
        else -> false
    }

    fun parseCredits(root: JsonObject, songId: String): SongCredits? {
        val record = root["songs"].asArr()?.firstOrNull { it.asObj()?.get("id").asStr() == songId }
            .asObj() ?: return null
        val more = record["more_info"].asObj()
        val map = more?.get("artistMap").asObj()
        fun clean(value: JsonElement?): String? = value.asStr()?.let {
            SaavnCrypto.decodeHtmlEntities(it.take(512)).trim().takeIf(String::isNotBlank)
        }
        val roles = linkedMapOf<String, LinkedHashSet<String>>()
        fun add(role: String, name: String) {
            roles.getOrPut(role) { linkedSetOf() }.add(name)
        }
        for (field in listOf("artists", "primary_artists", "featured_artists")) {
            for (entry in map?.get(field).asArr().orEmpty().take(64)) {
                val credit = entry.asObj() ?: continue
                val name = clean(credit["name"]) ?: continue
                val role = clean(credit["role"])?.lowercase()?.take(40)
                val title = when (role) {
                    "lyricist", "lyricists", "lyrics" -> "Lyrics"
                    "composer", "composers" -> "Composer"
                    "singer", "singers", "vocalist" -> "Vocals"
                    "music", "music director" -> "Music"
                    "writer", "songwriter", "author" -> "Written by"
                    null, "artist", "primary_artists", "primary artist" ->
                        if (field == "featured_artists") "Featured" else continue
                    else -> role.replace('_', ' ').replaceFirstChar { it.uppercase() }
                }
                add(title, name)
            }
        }
        if ("Music" !in roles && "Composer" !in roles) {
            clean(more?.get("music"))?.let { add("Music", it) }
        }
        return SongCredits(
            peopleByRole = roles.mapValues { it.value.joinToString(", ") },
            album = clean(more?.get("album")),
            release = clean(more?.get("release_date")) ?: clean(record["year"]),
            label = clean(more?.get("label")),
            copyright = clean(more?.get("copyright_text"))
        )
    }

    fun parseSong(obj: JsonObject): Song? {
        val id = obj["id"].asStr() ?: return null
        val more = obj["more_info"].asObj()
        val rawTitle = obj["title"].asStr() ?: obj["song"].asStr() ?: return null
        val title = SaavnCrypto.decodeHtmlEntities(rawTitle)

        val artistMap = more?.get("artistMap").asObj()
        val primaryArtistsArr = artistMap?.get("primary_artists").asArr()
        val artistNamesFromMap = primaryArtistsArr
            ?.mapNotNull { it.asObj()?.get("name").asStr()?.let(SaavnCrypto::decodeHtmlEntities) }
            ?.distinct()
            ?.joinToString(", ")
            ?.takeIf { it.isNotBlank() }

        val primaryArtistId = primaryArtistsArr?.firstOrNull()?.asObj()?.get("id").asStr()

        val subtitleRaw = obj["subtitle"].asStr()
            ?: more?.get("singers").asStr()
            ?: obj["primary_artists"].asStr()
            ?: ""
        val subtitle = SaavnCrypto.decodeHtmlEntities(subtitleRaw)
        val artistNames = artistNamesFromMap
            ?: SaavnCrypto.decodeHtmlEntities(
                obj["primary_artists"].asStr()
                    ?: more?.get("singers").asStr()
                    ?: subtitle.substringBefore(" - ")
            ).ifBlank { "Unknown artist" }

        val (smallArt, largeArt) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        val encrypted = more?.get("encrypted_media_url").asStr() ?: obj["encrypted_media_url"].asStr()
        val has320 = more?.get("320kbps").asBool() || obj["320kbps"].asBool()
        val variants = SaavnCrypto.buildStreamVariants(encrypted, has320)

        val duration = more?.get("duration").asLong() ?: obj["duration"].asLong() ?: 0L
        val albumId = more?.get("album_id").asStr() ?: obj["albumid"].asStr()
        val albumName = SaavnCrypto.decodeHtmlEntities(
            more?.get("album").asStr() ?: obj["album"].asStr()
        ).takeIf { it.isNotBlank() }
        val year = obj["year"].asStr() ?: more?.get("release_date").asStr()?.take(4)
        val language = obj["language"].asStr()?.lowercase()
        val explicit = obj["explicit_content"].asBool() || more?.get("explicit_content").asBool()
        val permUrl = obj["perma_url"].asStr()

        return Song(
            id = id,
            title = title,
            subtitle = subtitle.ifBlank { artistNames },
            artistNames = artistNames,
            primaryArtistId = primaryArtistId,
            albumId = albumId,
            albumName = albumName,
            year = year,
            durationSec = duration,
            language = language,
            explicit = explicit,
            artworkSmallUrl = smallArt,
            artworkLargeUrl = largeArt,
            streamVariants = variants,
            has320KbpsFlag = has320,
            permUrl = permUrl
        )
    }

    fun parseSongList(root: JsonElement): List<Song> {
        val listNode = when (root) {
            is JsonArray -> root
            is JsonObject -> root["results"].asArr()
                ?: root["songs"].asArr()
                ?: root["data"].asArr()
                ?: root["list"].asArr()
            else -> null
        } ?: return emptyList()

        return listNode.mapNotNull { el ->
            el.asObj()?.let(::parseSong)
        }
    }

    fun parseSongsByIdMap(root: JsonObject): List<Song> {
        val songsArr = root["songs"].asArr()
        if (songsArr != null) {
            return songsArr.mapNotNull { it.asObj()?.let(::parseSong) }
        }
        return root.values.mapNotNull { it.asObj()?.let(::parseSong) }
    }

    fun parseAlbumSummary(obj: JsonObject): AlbumSummary? {
        val id = obj["id"].asStr() ?: obj["albumid"].asStr() ?: return null
        val title = SaavnCrypto.decodeHtmlEntities(obj["title"].asStr() ?: obj["name"].asStr() ?: return null)
        val more = obj["more_info"].asObj()
        val subtitle = SaavnCrypto.decodeHtmlEntities(
            obj["subtitle"].asStr()
                ?: obj["description"].asStr()
                ?: more?.get("music").asStr()
                ?: ""
        )
        val (small, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        return AlbumSummary(
            id = id,
            title = title,
            subtitle = subtitle.ifBlank { "Album" },
            year = obj["year"].asStr() ?: more?.get("year").asStr(),
            language = obj["language"].asStr()?.lowercase() ?: more?.get("language").asStr()?.lowercase(),
            artworkSmallUrl = small,
            artworkLargeUrl = large
        )
    }

    fun parseAlbumDetail(obj: JsonObject): AlbumDetail? {
        val id = obj["id"].asStr() ?: obj["albumid"].asStr() ?: return null
        val title = SaavnCrypto.decodeHtmlEntities(obj["title"].asStr() ?: obj["name"].asStr() ?: "Album")
        val more = obj["more_info"].asObj()
        val subtitle = SaavnCrypto.decodeHtmlEntities(
            obj["subtitle"].asStr() ?: obj["primary_artists"].asStr() ?: ""
        )
        val (_, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        val songs = (obj["list"].asArr() ?: obj["songs"].asArr())
            ?.mapNotNull { it.asObj()?.let(::parseSong) }
            ?: emptyList()
        val count = obj["list_count"].asInt() ?: more?.get("song_count").asInt() ?: songs.size
        return AlbumDetail(
            id = id,
            title = title,
            subtitle = subtitle,
            year = obj["year"].asStr(),
            language = obj["language"].asStr()?.lowercase(),
            artworkLargeUrl = large,
            songCount = count,
            songs = songs
        )
    }

    fun parseArtistSummary(obj: JsonObject): ArtistSummary? {
        val id = obj["id"].asStr() ?: obj["artistid"].asStr() ?: return null
        val name = SaavnCrypto.decodeHtmlEntities(obj["title"].asStr() ?: obj["name"].asStr() ?: return null)
        val role = SaavnCrypto.decodeHtmlEntities(
            obj["role"].asStr() ?: obj["description"].asStr() ?: "Artist"
        )
        val (small, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        return ArtistSummary(id = id, name = name, role = role, artworkSmallUrl = small, artworkLargeUrl = large)
    }

    fun parseArtistDetail(obj: JsonObject): ArtistDetail? {
        val id = obj["artistId"].asStr() ?: obj["id"].asStr() ?: return null
        val name = SaavnCrypto.decodeHtmlEntities(obj["name"].asStr() ?: obj["title"].asStr() ?: "Artist")
        val subtitle = SaavnCrypto.decodeHtmlEntities(obj["subtitle"].asStr() ?: obj["dominantType"].asStr() ?: "Artist")
        val (_, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        val followers = obj["follower_count"].asStr()
        val topSongs = (obj["topSongs"].asArr() ?: obj["songs"].asArr())
            ?.mapNotNull { it.asObj()?.let(::parseSong) }
            ?: emptyList()
        val topAlbums = (obj["topAlbums"].asArr() ?: obj["albums"].asArr())
            ?.mapNotNull { it.asObj()?.let(::parseAlbumSummary) }
            ?: emptyList()
        return ArtistDetail(
            id = id,
            name = name,
            subtitle = subtitle,
            artworkLargeUrl = large,
            followerCount = followers,
            topSongs = topSongs,
            topAlbums = topAlbums
        )
    }

    fun parsePlaylistSummary(obj: JsonObject): PlaylistSummary? {
        val id = obj["id"].asStr() ?: obj["listid"].asStr() ?: return null
        val title = SaavnCrypto.decodeHtmlEntities(obj["title"].asStr() ?: obj["listname"].asStr() ?: return null)
        val more = obj["more_info"].asObj()
        val subtitle = SaavnCrypto.decodeHtmlEntities(
            obj["subtitle"].asStr() ?: obj["description"].asStr() ?: "Playlist"
        )
        val (small, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        val count = obj["list_count"].asInt() ?: more?.get("song_count").asInt() ?: 0
        return PlaylistSummary(
            id = id,
            title = title,
            subtitle = subtitle,
            language = obj["language"].asStr()?.lowercase() ?: more?.get("language").asStr()?.lowercase(),
            songCount = count,
            artworkSmallUrl = small,
            artworkLargeUrl = large
        )
    }

    fun parsePlaylistDetail(obj: JsonObject): PlaylistDetail? {
        val id = obj["id"].asStr() ?: obj["listid"].asStr() ?: return null
        val title = SaavnCrypto.decodeHtmlEntities(obj["title"].asStr() ?: obj["listname"].asStr() ?: "Playlist")
        val description = SaavnCrypto.decodeHtmlEntities(
            obj["header_desc"].asStr() ?: obj["subtitle"].asStr() ?: obj["description"].asStr() ?: ""
        )
        val (_, large) = SaavnCrypto.buildArtworkPair(obj["image"].asStr())
        val songs = (obj["list"].asArr() ?: obj["songs"].asArr())
            ?.mapNotNull { it.asObj()?.let(::parseSong) }
            ?: emptyList()
        val count = obj["list_count"].asInt() ?: songs.size
        return PlaylistDetail(
            id = id,
            title = title,
            description = description,
            language = obj["language"].asStr()?.lowercase(),
            artworkLargeUrl = large,
            songCount = count,
            songs = songs
        )
    }

    fun parseSearchAll(root: JsonObject): SearchAllResults {
        val songs = root["songs"].asObj()?.get("data").asArr()
            ?.mapNotNull { it.asObj()?.let(::parseSong) } ?: emptyList()
        val albums = root["albums"].asObj()?.get("data").asArr()
            ?.mapNotNull { it.asObj()?.let(::parseAlbumSummary) } ?: emptyList()
        val artists = root["artists"].asObj()?.get("data").asArr()
            ?.mapNotNull { it.asObj()?.let(::parseArtistSummary) } ?: emptyList()
        val playlists = root["playlists"].asObj()?.get("data").asArr()
            ?.mapNotNull { it.asObj()?.let(::parsePlaylistSummary) } ?: emptyList()
        return SearchAllResults(
            songs = songs,
            albums = albums,
            artists = artists,
            playlists = playlists
        )
    }

    // Keep the station ID order even when a card lacks enough fields to build a Song.
    internal data class StationCard(val id: String, val language: String?, val song: Song?)

    internal fun stationCards(root: JsonObject): Sequence<StationCard> =
        root.entries.asSequence().mapNotNull { (key, value) ->
            if (key == "stationid") return@mapNotNull null
            val wrapper = value.asObj() ?: return@mapNotNull null
            val entry = wrapper["song"].asObj() ?: wrapper
            val id = entry["id"].asStr() ?: return@mapNotNull null
            StationCard(id, entry["language"].asStr(), parseSong(entry))
        }
}
