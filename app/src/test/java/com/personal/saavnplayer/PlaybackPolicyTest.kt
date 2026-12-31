package com.personal.saavnplayer

import com.personal.saavnplayer.data.local.ResumePoint
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.playback.BufferPolicy
import com.personal.saavnplayer.playback.QueueManager
import com.personal.saavnplayer.playback.selectionIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyTest {
    private fun song(id: String) = Song(id, "Track $id", "", "Artist")

    @Test fun selectionFollowsIdWhenResultsChangeAndPreservesDuplicateSlots() {
        val list = listOf(song("a"), song("b"), song("a"))
        assertEquals(1, selectionIndex(list, "b", 0))
        assertEquals(2, selectionIndex(list, "a", 2))
        assertEquals(0, selectionIndex(list, "a", -1))
        assertNull(selectionIndex(list, "missing", 0))
        assertNull(selectionIndex(emptyList(), "a", 0))
    }

    @Test fun restoreKeepsElapsedTimeButNeverReopensAtTheEnd() {
        assertEquals(63_321L, ResumePoint("id", 63_321L, 190_000L).startMs())
        assertEquals(63_321L, ResumePoint("id", 63_321L, 0L).startMs())
        assertEquals(0L, ResumePoint("id", -200L, 190_000L).startMs())
        assertEquals(0L, ResumePoint("id", 190_000L, 190_000L).startMs())
        assertEquals(0L, ResumePoint("id", 220_000L, 190_000L).startMs())
    }

    @Test fun preloadingNeedsAnOptInAndADistinctSuccessor() {
        assertFalse(UserSettings().preloadNextTrack)
        assertFalse(BufferPolicy.shouldPreload(false, true, false, 1, 2))
        assertFalse(BufferPolicy.shouldPreload(true, false, false, 1, 2))
        assertFalse(BufferPolicy.shouldPreload(true, true, true, 1, 2))
        assertFalse(BufferPolicy.shouldPreload(true, true, false, 1, -1))
        assertFalse(BufferPolicy.shouldPreload(true, true, false, 1, 1))
        assertTrue(BufferPolicy.shouldPreload(true, true, false, 1, 2))
        assertTrue(BufferPolicy.shouldPreload(true, true, false, 8, 2))
        assertEquals(4_000_000L, BufferPolicy.NEXT_TRACK_US)
    }

    @Test fun radioGrowthStaysBoundedAndMedia3EditsMatchTheVisibleQueue() {
        val manual = (1..60).map { song("manual-$it") }
        val q = QueueManager(manual, manual.lastIndex)
        val mirror = manual.toMutableList()
        repeat(100) { batch ->
            val current = q.currentSong
            val fresh = (1..10).map { song("$batch-$it") }
            val update = q.appendRadio(fresh + fresh + manual.last(), keepOrder = false)
            update.removed.forEach { mirror.subList(it.first, it.last + 1).clear() }
            mirror.addAll(update.added)
            assertEquals(current, q.currentSong)
            assertEquals(mirror, q.items)
            assertTrue(q.size <= manual.size + QueueManager.MAX_RADIO)
            assertEquals(manual, q.items.take(manual.size))
            assertEquals(10, update.added.size)
            q.selectIndex(q.size - 1)
        }
    }

    @Test fun manualPromotionAndRepeatKeepTheIntendedSongs() {
        val q = QueueManager(listOf(song("seed")), 0)
        val tracks = (1..QueueManager.MAX_RADIO).map { song("auto-$it") }
        q.appendRadio(tracks, keepOrder = false)
        q.selectIndex(q.size - 1)
        val untouched = q.items
        val held = q.appendRadio(listOf(song("extra")), keepOrder = true)
        assertEquals(untouched, q.items)
        assertTrue(held.removed.isEmpty())
        assertTrue(held.added.isEmpty())
        assertFalse(q.shouldFetchMoreRecommendations(true, keepOrder = true))
        q.playNext(tracks.first())
        q.selectIndex(q.size - 1)
        q.appendRadio((1..10).map { song("new-$it") }, keepOrder = false)
        assertTrue(q.items.contains(tracks.first()))
        assertEquals(tracks.first(), q.currentSong)
        q.clear()
        assertEquals(QueueManager.MAX_RADIO, q.appendRadio(tracks, keepOrder = false).added.size)
    }

    @Test fun trimmingDisjointRangesLeavesUserEditsAndNextTrackUntouched() {
        val q = QueueManager(listOf(song("start")), 0)
        q.appendRadio((1..20).map { song("a$it") }, keepOrder = false)
        q.addToEnd(song("pinned"))
        q.appendRadio((21..40).map { song("a$it") }, keepOrder = false)
        q.selectIndex(q.size - 2)
        val mirror = q.items.toMutableList()
        val update = q.appendRadio((1..23).map { song("fresh$it") }, keepOrder = false)
        assertEquals(listOf(22..24, 1..20), update.removed)
        update.removed.forEach { mirror.subList(it.first, it.last + 1).clear() }
        mirror.addAll(update.added)
        assertEquals(mirror, q.items)
        assertEquals("a39", q.currentSong?.id)
        assertEquals("a40", q.idAt(q.currentIndex + 1))
        assertEquals("pinned", q.idAt(1))
    }
}
