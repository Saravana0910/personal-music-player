package com.personal.saavnplayer

import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnMapper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongCreditsTest {
    @Test
    fun keepsOnlyMatchingRecordAndDeduplicatesEachRole() {
        val payload = Json.parseToJsonElement("""
            {"songs":[
              {"id":"unrelated","more_info":{"label":"Wrong"}},
              {"id":"target","year":"2025","more_info":{
                "album":"Day &amp; Night","label":"Studio","release_date":"2025-04-28",
                "artistMap":{
                  "primary_artists":[{"name":"A","role":"singer"}],
                  "artists":[{"name":"A","role":"singer"},{"name":"A","role":"composer"},
                             {"name":"B","role":"lyricist"},{"name":"C","role":"lyricist"}],
                  "featured_artists":[{"name":"D"}]
                }
              }}
            ]}
        """).jsonObject
        val result = requireNotNull(JioSaavnMapper.parseCredits(payload, "target"))
        assertEquals("Day & Night", result.album)
        assertEquals("2025-04-28", result.release)
        assertEquals("Studio", result.label)
        assertEquals("A", result.peopleByRole["Vocals"])
        assertEquals("A", result.peopleByRole["Composer"])
        assertEquals("B, C", result.peopleByRole["Lyrics"])
        assertEquals("D", result.peopleByRole["Featured"])
        assertNull(JioSaavnMapper.parseCredits(payload, "missing"))
    }

    @Test
    fun incompleteCatalogEntryDoesNotInventAWriter() {
        val payload = Json.parseToJsonElement("""
            {"songs":[{"id":"x","year":"2020","more_info":{
              "artistMap":{"primary_artists":[{"name":"Performer"}],"artists":[null,{}]}
            }}]}
        """).jsonObject
        val credits = requireNotNull(JioSaavnMapper.parseCredits(payload, "x"))
        assertEquals("2020", credits.release)
        assertTrue(credits.peopleByRole.isEmpty())
    }
}
