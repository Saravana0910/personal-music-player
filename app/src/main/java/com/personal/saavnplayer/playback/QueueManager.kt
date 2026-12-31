package com.personal.saavnplayer.playback

import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song

/** A row's old index is only a hint. A missing ID should play as a single item. */
internal fun selectionIndex(songs: List<Song>, id: String, hint: Int): Int? =
    if (songs.getOrNull(hint)?.id == id) hint else songs.indexOfFirst { it.id == id }.takeIf { it >= 0 }

/**
 * Pure Kotlin, thread-safe-when-confined queue state machine.
 * Unit-testable without Android or ExoPlayer dependencies.
 */
class QueueManager(
    initialItems: List<Song> = emptyList(),
    initialIndex: Int = -1
) {
    private val _items = initialItems.toMutableList()
    private val radioIds = HashSet<String>()
    val size: Int get() = _items.size
    fun idAt(index: Int): String? = _items.getOrNull(index)?.id
    fun indexOfId(id: String): Int = _items.indexOfFirst { it.id == id }

    companion object {
        const val MAX_RADIO = 40
    }

    val items: List<Song> get() = _items.toList()

    var currentIndex: Int = if (_items.isEmpty()) -1 else initialIndex.coerceIn(0, _items.lastIndex)
        private set

    val currentSong: Song?
        get() = _items.getOrNull(currentIndex)

    val remainingAfterCurrent: Int
        get() = if (currentIndex < 0) 0 else (_items.lastIndex - currentIndex).coerceAtLeast(0)

    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        _items.clear()
        radioIds.clear()
        _items.addAll(songs)
        currentIndex = if (_items.isEmpty()) -1 else startIndex.coerceIn(0, _items.lastIndex)
    }

    /** A successful station starts with the selected track and a bounded generated tail. */
    internal fun setRadio(seed: Song, suggestions: List<Song>) {
        setQueue(listOf(seed), 0)
        appendRadio(suggestions, keepOrder = false)
    }

    fun addToEnd(song: Song, deduplicate: Boolean = true): Boolean {
        if (deduplicate && _items.any { it.id == song.id }) return false
        _items.add(song)
        if (currentIndex == -1) currentIndex = 0
        return true
    }

    data class RadioUpdate(val removed: List<IntRange>, val added: List<Song>)

    /**
     * Only recommendations are disposable. Keep all manually queued items and
     * the current item. Descending ranges can be removed from Media3 in order.
     */
    fun appendRadio(songs: List<Song>, keepOrder: Boolean): RadioUpdate {
        val ids = _items.mapTo(HashSet()) { it.id }
        val candidates = songs.asSequence().filter { ids.add(it.id) }.take(MAX_RADIO).toList()
        val overflow = (radioIds.size + candidates.size - MAX_RADIO).coerceAtLeast(0)
        val removed = mutableListOf<IntRange>()
        if (overflow > 0 && !keepOrder) {
            // Remove the oldest generated history first, never current or upcoming items.
            val victims = (0 until currentIndex).asSequence().filter { _items[it].id in radioIds }
                .take(overflow).toList()
            for (index in victims.asReversed()) {
                val last = removed.lastOrNull()
                if (last != null && last.first == index + 1) removed[removed.lastIndex] = index..last.last
                else removed.add(index..index)
                removeAt(index)
            }
        }
        val added = candidates.take(MAX_RADIO - radioIds.size)
        for (song in added) {
            radioIds.add(song.id)
            _items.add(song)
        }
        if (currentIndex == -1 && _items.isNotEmpty()) currentIndex = 0
        return RadioUpdate(removed, added)
    }

    fun playNext(song: Song): Int {
        radioIds.remove(song.id)
        val existingIdx = indexOfId(song.id)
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
        radioIds.remove(_items.removeAt(index).id)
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
        radioIds.remove(item.id)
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
        radioIds.clear()
        currentIndex = -1
    }

    fun replaceSong(updated: Song) {
        val idx = _items.indexOfFirst { it.id == updated.id }
        if (idx != -1) _items[idx] = updated
    }

    fun shouldFetchMoreRecommendations(
        autoplayEnabled: Boolean,
        threshold: Int = 2,
        keepOrder: Boolean = false
    ): Boolean {
        if (keepOrder && radioIds.size >= MAX_RADIO) return false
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
