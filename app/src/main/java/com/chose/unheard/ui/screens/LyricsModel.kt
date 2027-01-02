package com.chose.unheard.ui.screens

import androidx.compose.runtime.Immutable
import com.chose.unheard.core.LrcLine
import com.chose.unheard.core.LrcWord

/** Where each timed word or syllable sits inside the text of its line. */
@Immutable
internal class WordTiming(
    val from: IntArray,
    val until: IntArray,
    val startSec: DoubleArray,
    val endSec: DoubleArray,
) {
    /** Last word that has started at [sec], or `-1` before the first one. */
    fun wordAt(sec: Double): Int {
        var found = -1
        for (i in startSec.indices) if (startSec[i] <= sec) found = i else break
        return found
    }

    /** Word under a character, for taps. */
    fun wordOf(offset: Int): Int = from.indices.lastOrNull { from[it] <= offset } ?: 0
}

/** One line on screen. [isBreak] is an instrumental gap, drawn as three dots that fill up. */
@Immutable
internal class LyricRow(
    val startSec: Double,
    val endSec: Double,
    val text: String,
    val words: WordTiming? = null,
    val isBreak: Boolean = false,
)

private const val INTRO_BREAK_SEC = 4.0
private const val INNER_BREAK_SEC = 6.0

/** Joins syllables into the text of the line, collapsing the blanks that providers leave around them. */
internal fun joinWords(words: List<LrcWord>): Pair<String, WordTiming> {
    val text = StringBuilder()
    val from = IntArray(words.size)
    val until = IntArray(words.size)
    words.forEachIndexed { i, word ->
        val core = word.text.trim()
        val apart = word.text.firstOrNull()?.isWhitespace() == true ||
            words.getOrNull(i - 1)?.text?.lastOrNull()?.isWhitespace() == true
        if (apart && text.isNotEmpty() && !text.last().isWhitespace()) text.append(' ')
        from[i] = text.length
        text.append(core)
        until[i] = text.length
    }
    return text.toString() to WordTiming(
        from,
        until,
        DoubleArray(words.size) { words[it].startTimeSec },
        DoubleArray(words.size) { words[it].endTimeSec }
    )
}

/** Turns parsed lines into rows with an end time, and opens a break wherever nobody sings for a while. */
internal fun buildLyricRows(lines: List<LrcLine>): List<LyricRow> {
    val rows = ArrayList<LyricRow>(lines.size + 4)
    var clock = 0.0
    val starts = DoubleArray(lines.size) { i ->
        clock = maxOf(clock, lines[i].timeSec ?: lines[i].words.firstOrNull()?.startTimeSec ?: clock)
        clock
    }
    val first = starts.firstOrNull() ?: return rows
    if (first >= INTRO_BREAK_SEC) rows += LyricRow(0.0, first, "", isBreak = true)
    lines.forEachIndexed { i, line ->
        val next = starts.getOrNull(i + 1) ?: Double.MAX_VALUE
        if (line.words.isEmpty()) {
            val text = line.text.trim()
            val isBreak = text.isEmpty() || text.all { it == '♪' || it.isWhitespace() }
            // The last blank line only marks the end of the song.
            if (!isBreak || next != Double.MAX_VALUE) rows += LyricRow(starts[i], next, text, isBreak = isBreak)
        } else {
            val (text, timing) = joinWords(line.words)
            val sung = timing.endSec.last()
            val gap = next != Double.MAX_VALUE && next - sung >= INNER_BREAK_SEC
            val end = if (gap) sung + 0.6 else next
            rows += LyricRow(starts[i], end, text, words = timing)
            if (gap) rows += LyricRow(end, next, "", isBreak = true)
        }
    }
    return rows
}

/** Row being sung at [sec], or `-1` before the first one. */
internal fun activeRowAt(rows: List<LyricRow>, sec: Double): Int {
    var lo = 0
    var hi = rows.lastIndex
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (rows[mid].startSec <= sec + 0.03) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}
