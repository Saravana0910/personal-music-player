package com.personal.saavnplayer.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class StreamVariant(
    val qualityLabel: String,   // e.g. "320 kbps", "160 kbps", "96 kbps", "48 kbps", "12 kbps"
    val bitrateKbps: Int,
    val url: String
)

@Serializable
data class Song(
    val id: String,
    val title: String,
    val subtitle: String,
    val artistNames: String,
    val primaryArtistId: String? = null,
    val albumId: String? = null,
    val albumName: String? = null,
    val year: String? = null,
    val durationSec: Long = 0L,
    val language: String? = null,
    val explicit: Boolean = false,
    val artworkSmallUrl: String? = null,
    val artworkLargeUrl: String? = null,
    val streamVariants: List<StreamVariant> = emptyList(),
    val has320KbpsFlag: Boolean = false,
    val permUrl: String? = null
) {
    fun bestArtwork(large: Boolean): String? =
        if (large) artworkLargeUrl ?: artworkSmallUrl else artworkSmallUrl ?: artworkLargeUrl

    fun resolveVariant(preference: AudioQualityPreference): StreamVariant? {
        if (streamVariants.isEmpty()) return null
        val sortedDesc = streamVariants.sortedByDescending { it.bitrateKbps }
        return when (preference) {
            AudioQualityPreference.BEST_AVAILABLE -> sortedDesc.firstOrNull()
            AudioQualityPreference.KBPS_320 -> sortedDesc.firstOrNull { it.bitrateKbps == 320 } ?: sortedDesc.firstOrNull()
            AudioQualityPreference.KBPS_160 -> sortedDesc.firstOrNull { it.bitrateKbps == 160 }
                ?: sortedDesc.firstOrNull { it.bitrateKbps <= 160 }
                ?: sortedDesc.lastOrNull()
            AudioQualityPreference.KBPS_96 -> sortedDesc.firstOrNull { it.bitrateKbps == 96 }
                ?: sortedDesc.firstOrNull { it.bitrateKbps <= 96 }
                ?: sortedDesc.lastOrNull()
            AudioQualityPreference.KBPS_48 -> sortedDesc.firstOrNull { it.bitrateKbps == 48 }
                ?: sortedDesc.lastOrNull()
        }
    }

    fun lowerQualityFallback(currentBitrate: Int): StreamVariant? {
        return streamVariants
            .filter { it.bitrateKbps < currentBitrate }
            .maxByOrNull { it.bitrateKbps }
    }
}

/** Optional catalog credits. A performer is not automatically a songwriter. */
data class SongCredits(
    val peopleByRole: Map<String, String>,
    val album: String?,
    val release: String?,
    val label: String?,
    val copyright: String?
)

data class AlbumSummary(
    val id: String,
    val title: String,
    val subtitle: String,
    val year: String? = null,
    val language: String? = null,
    val artworkSmallUrl: String? = null,
    val artworkLargeUrl: String? = null
)

data class AlbumDetail(
    val id: String,
    val title: String,
    val subtitle: String,
    val year: String? = null,
    val language: String? = null,
    val artworkLargeUrl: String? = null,
    val songCount: Int = 0,
    val songs: List<Song> = emptyList()
)

@Serializable
data class ArtistSummary(
    val id: String,
    val name: String,
    val role: String,
    val artworkSmallUrl: String? = null,
    val artworkLargeUrl: String? = null
)

data class ArtistDetail(
    val id: String,
    val name: String,
    val subtitle: String,
    val artworkLargeUrl: String? = null,
    val followerCount: String? = null,
    val topSongs: List<Song> = emptyList(),
    val topAlbums: List<AlbumSummary> = emptyList()
)

data class PlaylistSummary(
    val id: String,
    val title: String,
    val subtitle: String,
    val language: String? = null,
    val songCount: Int = 0,
    val artworkSmallUrl: String? = null,
    val artworkLargeUrl: String? = null
)

data class PlaylistDetail(
    val id: String,
    val title: String,
    val description: String,
    val language: String? = null,
    val artworkLargeUrl: String? = null,
    val songCount: Int = 0,
    val songs: List<Song> = emptyList()
)

data class SearchAllResults(
    val songs: List<Song> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList()
)

enum class SearchFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

sealed interface LyricsResult {
    data class Excerpt(val text: String) : LyricsResult
    data class Plain(val text: String) : LyricsResult
    data class Synced(val lines: List<LyricLine>) : LyricsResult
    data class Unavailable(val reason: String) : LyricsResult
}

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

enum class RepeatModeOption(val label: String) {
    OFF("Off"),
    ALL("Repeat All"),
    ONE("Repeat One")
}

enum class AudioQualityPreference(val label: String, val targetBitrate: Int?) {
    BEST_AVAILABLE("Best available", null),
    KBPS_320("320 kbps (if available)", 320),
    KBPS_160("160 kbps", 160),
    KBPS_96("96 kbps", 96),
    KBPS_48("48 kbps (data saver)", 48)
}

@Serializable
data class LanguageOption(
    val code: String,
    val displayName: String
) {
    val isAll: Boolean get() = code == ALL_CODE

    companion object {
        const val ALL_CODE = "all"

        val ALL = LanguageOption(ALL_CODE, "All Languages")

        /**
         * Initial practical language list. Additional languages can be appended
         * dynamically without redesigning Settings.
         */
        val DEFAULT_OPTIONS: List<LanguageOption> = listOf(
            ALL,
            LanguageOption("tamil", "Tamil"),
            LanguageOption("english", "English"),
            LanguageOption("hindi", "Hindi"),
            LanguageOption("telugu", "Telugu"),
            LanguageOption("malayalam", "Malayalam"),
            LanguageOption("kannada", "Kannada"),
            LanguageOption("punjabi", "Punjabi"),
            LanguageOption("bengali", "Bengali"),
            LanguageOption("marathi", "Marathi")
        )

        fun fromCode(code: String, extras: List<LanguageOption> = emptyList()): LanguageOption {
            val normalized = code.trim().lowercase()
            return (DEFAULT_OPTIONS + extras).firstOrNull { it.code == normalized }
                ?: if (normalized.isBlank() || normalized == ALL_CODE) ALL
                else LanguageOption(normalized, normalized.replaceFirstChar { it.uppercase() })
        }
    }
}

sealed interface DetailTarget {
    val id: String
    data class Album(override val id: String, val fallbackTitle: String) : DetailTarget
    data class Artist(override val id: String, val fallbackTitle: String) : DetailTarget
    data class Playlist(override val id: String, val fallbackTitle: String) : DetailTarget
}

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val message: String, val cause: Throwable? = null, val isHttp403Or404: Boolean = false) : AppResult<Nothing>
}
