package com.personal.saavnplayer.playback

/** Audio-only targets. Time and size targets are not hard limits on total process RAM. */
internal object BufferPolicy {
    const val MIN_BUFFER_MS = 20_000
    const val MAX_BUFFER_MS = 30_000
    const val TARGET_BYTES = 2 * 1024 * 1024
    const val CHECK_INTERVAL_BYTES = 64 * 1024
    const val NEXT_TRACK_US = 4_000_000L

    fun shouldPreload(
        enabled: Boolean,
        playing: Boolean,
        repeatOne: Boolean,
        currentIndex: Int,
        nextIndex: Int
    ): Boolean = enabled && playing && !repeatOne &&
        currentIndex >= 0 && nextIndex >= 0 && currentIndex != nextIndex
}
