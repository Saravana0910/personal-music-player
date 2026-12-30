package com.personal.saavnplayer

import com.personal.saavnplayer.domain.model.AudioQualityPreference
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.StreamVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongQualityResolutionTest {

    private val song = Song(
        id = "s1",
        title = "Track",
        subtitle = "Sub",
        artistNames = "Artist",
        streamVariants = listOf(
            StreamVariant("160 kbps", 160, "https://example.com/160.mp4"),
            StreamVariant("96 kbps", 96, "https://example.com/96.mp4"),
            StreamVariant("48 kbps", 48, "https://example.com/48.mp4")
        )
    )

    @Test
    fun selectsBestOrClosestAvailableWithoutFaking320() {
        assertEquals(160, song.resolveVariant(AudioQualityPreference.BEST_AVAILABLE)?.bitrateKbps)
        assertEquals(160, song.resolveVariant(AudioQualityPreference.KBPS_320)?.bitrateKbps)
        assertEquals(96, song.resolveVariant(AudioQualityPreference.KBPS_96)?.bitrateKbps)
    }

    @Test
    fun stepsDownCleanlyOnFallback() {
        assertEquals(96, song.lowerQualityFallback(160)?.bitrateKbps)
        assertEquals(48, song.lowerQualityFallback(96)?.bitrateKbps)
        assertNull(song.lowerQualityFallback(48))
    }
}
