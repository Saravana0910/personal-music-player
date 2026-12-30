package com.personal.saavnplayer.playback

import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song

/**
 * Pure Kotlin, thread-safe-when-confined queue state machine.
 * Unit-testable without Android or ExoPlayer dependencies.
 */
class QueueManager(
    initialItems: List<Song> = emptyList(),
    initialIndex: Int = -1
) {
    private val _items = initialItems.toMutableList()
    val items: List<Song> get() = _items.toList()

    var currentIndex: Int = if (_items.isEmpty()) -1 else initialIndex.coerceIn(0, _items.lastIndex)
        private set

    val currentSong: Song?
        get() = _items.getOrNull(currentIndex)

    val remainingAfterCurrent: Int
        get() = if (currentIndex < 0) 0 else (_items.lastIndex - currentIndex).coerceAtLeast(0)

    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        _items.clear()
        _items.addAll(songs)
        currentIndex = if (_items.isEmpty()) -1 else startIndex.coerceIn(0, _items.lastIndex)
    }

    fun addToEnd(song: Song, deduplicate: Boolean = true): Boolean {
        if (deduplicate && _items.any { it.id == song.id }) return false
        _items.add(song)
        if (currentIndex == -1) currentIndex = 0
        return true
    }

    fun addAllUnique(songs: List<Song>): List<Song> {
        val existingIds = _items.mapTo(HashSet()) { it.id }
        val added = mutableListOf<Song>()
        songs.forEach { song ->
            if (existingIds.add(song.id)) {
                _items.add(song)
                added.add(song)
            }
        }
        if (currentIndex == -1 && _items.isNotEmpty()) currentIndex = 0
        return added
    }

    fun playNext(song: Song): Int {
        val existingIdx = _items.indexOfFirst { it.id == song.id }
        if (existingIdx != -1) {
            if (existingIdx == currentIndex) return currentIndex
            val removed = _items.removeAt(existingIdx)
            if (existingIdx < currentIndex) currentIndex -= 1
            val target = (currentIndex + 1).coerceIn(0, _items.size)
            _items.add(target, removed)
            return target
        }
        val target = if (currentIndex == -1) 0 else (currentIndex + 1).coerceIn(0, _items.size)
        _items.add(target, song)
        if (currentIndex == -1) currentIndex = 0
        return target
    }

    fun removeAt(index: Int): Boolean {
        if (index !in _items.indices) return false
        _items.removeAt(index)
        currentIndex = when {
            _items.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(_items.lastIndex)
            else -> currentIndex
        }
        return true
    }

    fun move(fromIndex: Int, toIndex: Int): Boolean {
        if (fromIndex !in _items.indices || toIndex !in _items.indices || fromIndex == toIndex) return false
        val item = _items.removeAt(fromIndex)
        _items.add(toIndex, item)
        currentIndex = when (currentIndex) {
            fromIndex -> toIndex
            in (fromIndex + 1)..toIndex -> currentIndex - 1
            in toIndex until fromIndex -> currentIndex + 1
            else -> currentIndex
        }
        return true
    }

    fun selectIndex(index: Int): Song? {
        if (index !in _items.indices) return null
        currentIndex = index
        return _items[currentIndex]
    }

    fun clear() {
        _items.clear()
        currentIndex = -1
    }

    fun replaceSong(updated: Song) {
        val idx = _items.indexOfFirst { it.id == updated.id }
        if (idx != -1) _items[idx] = updated
    }

    fun shouldFetchMoreRecommendations(autoplayEnabled: Boolean, threshold: Int = 2): Boolean {
        return autoplayEnabled && currentSong != null && remainingAfterCurrent <= threshold
    }

    fun nextIndex(repeatMode: RepeatModeOption): Int? {
        if (_items.isEmpty()) return null
        return when (repeatMode) {
            RepeatModeOption.ONE -> currentIndex
            RepeatModeOption.ALL -> (currentIndex + 1) % _items.size
            RepeatModeOption.OFF -> if (currentIndex + 1 < _items.size) currentIndex + 1 else null
        }
    }
}
