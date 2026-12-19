/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

/** Reads the LRC format: `[mm:ss.xx] words`, one or several time tags per line. */
object Lrc {
    private val TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** The timed lines, in time order. Lines without a time tag (the `[ar:…]` headers too) are left out. */
    fun parse(text: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in text.lines()) {
            val tags = TAG.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val words = raw.substring(tags.last().range.last + 1).trim()
            for (m in tags) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                // ".5" is half a second, ".05" a twentieth: the digits are a decimal fraction.
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                out += LyricLine((min * 60 + sec) * 1000 + ms, words)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    /** Plain text as untimed lines. */
    fun plain(text: String): List<LyricLine> = text.lines().map { LyricLine(0, it.trim()) }

    /** The index of the line sung at [positionMs] (the last one that has started), or -1 before the first. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}
