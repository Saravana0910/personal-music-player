package com.personal.saavnplayer

import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.playback.QueueManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueManagerTest {

    private fun song(id: String) = Song(id, "Title $id", "Sub", "Artist")

    @Test
    fun addPlayNextRemoveReorderAndClear() {
        val qm = QueueManager()
        qm.setQueue(listOf(song("a"), song("b"), song("c")), startIndex = 0)
        assertEquals("a", qm.currentSong?.id)

        // Play next inserts right after current index
        qm.playNext(song("d"))
        assertEquals(listOf("a", "d", "b", "c"), qm.items.map { it.id })

        // Deduplicates addToEnd
        assertFalse(qm.addToEnd(song("b")))
        assertTrue(qm.addToEnd(song("e")))

        // Reorder current song from 0 to 2
        assertTrue(qm.move(0, 2))
        assertEquals(2, qm.currentIndex)
        assertEquals("a", qm.currentSong?.id)

        // Remove before current shifts index down
        assertTrue(qm.removeAt(0))
        assertEquals(1, qm.currentIndex)

        qm.clear()
        assertTrue(qm.items.isEmpty())
        assertEquals(-1, qm.currentIndex)
    }

    @Test
    fun lowQueueAndRepeatTransitions() {
        val qm = QueueManager(listOf(song("1"), song("2")), initialIndex = 1)
        assertTrue(qm.shouldFetchMoreRecommendations(autoplayEnabled = true, threshold = 2))
        assertFalse(qm.shouldFetchMoreRecommendations(autoplayEnabled = false, threshold = 2))

        assertNull(qm.nextIndex(RepeatModeOption.OFF))
        assertEquals(0, qm.nextIndex(RepeatModeOption.ALL))
        assertEquals(1, qm.nextIndex(RepeatModeOption.ONE))
    }
}
