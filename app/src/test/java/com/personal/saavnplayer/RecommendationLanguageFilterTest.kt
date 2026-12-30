package com.personal.saavnplayer

import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.util.RecommendationLanguageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationLanguageFilterTest {

    private val sampleSongs = listOf(
        Song("1", "Track TA", "", "A", language = "Tamil"),
        Song("2", "Track HI", "", "B", language = "hindi"),
        Song("3", "Track EN", "", "C", language = "English"),
        Song("4", "Track Unknown", "", "D", language = null)
    )

    @Test
    fun allLanguagesReturnsUnfilteredList() {
        val out = RecommendationLanguageFilter.filterRecommendations(sampleSongs, LanguageOption.ALL)
        assertEquals(4, out.size)
    }

    @Test
    fun specificLanguageFiltersCaseInsensitivelyAndExcludesUnknown() {
        val out = RecommendationLanguageFilter.filterRecommendations(sampleSongs, LanguageOption("tamil", "Tamil"))
        assertEquals(listOf("1"), out.map { it.id })
    }

    @Test
    fun mergesNewlyDiscoveredLanguagesWithoutDuplicates() {
        val merged = RecommendationLanguageFilter.mergeDiscoveredLanguages(
            LanguageOption.DEFAULT_OPTIONS,
            listOf(
                Song("5", "New", "", "E", language = "bhojpuri"),
                Song("6", "Dup", "", "F", language = "tamil")
            )
        )
        assertTrue(merged.any { it.code == "bhojpuri" && it.displayName == "Bhojpuri" })
        assertEquals(1, merged.count { it.code == "tamil" })
    }
}
