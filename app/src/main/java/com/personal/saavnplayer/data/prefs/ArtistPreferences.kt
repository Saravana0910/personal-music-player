package com.personal.saavnplayer.data.prefs

import com.personal.saavnplayer.domain.model.ArtistSummary
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Store only small artist cards. A bad or older entry must not break playback settings. */
internal object ArtistPreferences {
    const val MAX_ARTISTS = 12
    private val json = Json { ignoreUnknownKeys = true }

    fun cards(artists: List<ArtistSummary>): List<ArtistSummary> = artists.asSequence()
        .filter { it.id.isNotBlank() && it.id.length <= 128 && it.name.isNotBlank() }
        .distinctBy { it.id }
        .take(MAX_ARTISTS)
        .map {
            it.copy(
                name = it.name.trim().take(160),
                role = it.role.take(80),
                artworkSmallUrl = it.artworkSmallUrl?.takeIf { url -> url.length <= 1024 },
                artworkLargeUrl = it.artworkLargeUrl?.takeIf { url -> url.length <= 1024 }
            )
        }.toList()

    fun encode(artists: List<ArtistSummary>): String = json.encodeToString(cards(artists))

    fun decode(raw: String?): List<ArtistSummary> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { cards(json.decodeFromString<List<ArtistSummary>>(raw)) }
            .getOrDefault(emptyList())
    }
}
