package com.personal.saavnplayer.domain.util

import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song

/**
 * Isolated, unit-testable helper for applying the user's Recommended Song Language
 * setting safely without restricting manual search or blindly appending unsupported
 * API query parameters.
 */
object RecommendationLanguageFilter {

    fun normalize(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return cleaned
    }

    /**
     * Filters recommendation/discovery songs using verified track `language` metadata.
     *
     * - When [preferredLanguage] is `All Languages`, all songs are returned unchanged.
     * - When a specific language is selected, strictly keep songs whose normalized
     *   metadata language matches. Tracks with missing/unknown language are excluded
     *   so users don't get mismatched-language recommendations.
     */
    fun filterRecommendations(
        songs: List<Song>,
        preferredLanguage: LanguageOption
    ): List<Song> {
        if (preferredLanguage.isAll) return songs
        val target = normalize(preferredLanguage.code) ?: return songs
        return songs.filter { song ->
            normalize(song.language) == target
        }
    }

    /**
     * Returns a transparent discovery seed query matching the preferred language
     * (used only because `saavn-extension-main` contains no charts/trending module).
     */
    fun discoverySeedQuery(preferredLanguage: LanguageOption): String {
        return if (preferredLanguage.isAll) {
            "latest hits"
        } else {
            "latest ${preferredLanguage.displayName.lowercase()} songs"
        }
    }

    /**
     * Discovers additional language options returned by real API payloads so Settings
     * can grow without redesigning the screen.
     */
    fun mergeDiscoveredLanguages(
        existing: List<LanguageOption>,
        songs: List<Song>
    ): List<LanguageOption> {
        val byCode = existing.associateBy { it.code }.toMutableMap()
        songs.forEach { song ->
            val code = normalize(song.language) ?: return@forEach
            if (code !in byCode) {
                byCode[code] = LanguageOption(
                    code = code,
                    displayName = code.replaceFirstChar { it.uppercase() }
                )
            }
        }
        return byCode.values.toList()
    }
}
