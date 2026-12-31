package com.personal.saavnplayer.data.provider.lyrics

import com.personal.saavnplayer.domain.model.LyricLine

internal object LineTimings {
    private val tag = Regex("""\[(\d{1,3}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
    private val offset = Regex("""(?im)^\s*\[offset:([+-]?\d{1,7})]\s*$""")

    /** Parse actual LRC line tags, including repeated timestamps for a single line. */
    fun parse(lrc: String, durationSec: Long): List<LyricLine> {
        if (lrc.isBlank() || lrc.length > 96_000) return emptyList()
        val correction = offset.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<LyricLine>()
        for (raw in lrc.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (!line.startsWith('[') || line.length > 2048) continue
            val times = mutableListOf<Long>()
            var index = 0
            while (index < line.length && times.size < 16) {
                val match = tag.matchAt(line, index) ?: break
                val (minutes, seconds, fraction) = match.destructured
                val time = minutes.toLong() * 60_000 + seconds.toLong() * 1_000 +
                    fraction.padEnd(3, '0').toLong() + correction
                if (durationSec <= 0 || time <= (durationSec + 2) * 1_000) times.add(time.coerceAtLeast(0))
                index = match.range.last + 1
                while (index < line.length && line[index].isWhitespace()) index++
            }
            val text = line.substring(index).trim()
            if (text.isEmpty()) continue
            for (time in times) {
                if (lines.size >= 1500) return emptyList()
                lines.add(LyricLine(time, text))
            }
        }
        return lines.distinct().sortedBy { it.timestampMs }
    }

    /** A negative index is deliberate during the intro before the first timestamp. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timestampMs <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }
}
