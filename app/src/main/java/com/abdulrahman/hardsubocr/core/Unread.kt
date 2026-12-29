package com.abdulrahman.hardsubocr.core

/**
 * 3.0.61: the pictures Google Lens or Google Vision read no text in, kept in the subtitle where the user chose so: a line with a
 * dash alone, at the picture's own times, to be written by hand in the editor, instead of a gap nothing tells of. It is made once
 * all is read and the pieces of a line are put together: a picture whose line was read from another piece of it has none.
 */
object Unread {
    const val MARK = "-"

    /** From when to when a picture is. */
    class Time(val startMs: Long, val endMs: Long)

    /** Whether two times share the half of the shorter or more. */
    private fun together(a0: Long, a1: Long, b0: Long, b1: Long): Boolean { val both = minOf(a1, b1) - maxOf(a0, b0); return both > 0 && both * 2 >= minOf(a1 - a0, b1 - b0) }

    /**
     * [entries], and a line with [MARK] for each picture of [none] that none of them stands for. One that covers its time does — a
     * line's pieces are one entry —, unless a picture that was read ([read]) was there at the same time: that entry is the other's.
     */
    fun filled(entries: List<SubEntry>, none: List<Time>, read: List<Time> = emptyList()): List<SubEntry> {
        if (none.isEmpty()) return entries
        val out = ArrayList(entries)
        for (g in none.sortedBy { it.startMs }) {
            val beside = read.any { together(it.startMs, it.endMs, g.startMs, g.endMs) }
            if (beside || entries.none { together(it.startMs, it.endMs, g.startMs, g.endMs) }) out.add(SubEntry(g.startMs, maxOf(g.endMs, g.startMs + 1), MARK))
        }
        return out.sortedBy { it.startMs }
    }

    /** Whether a line is one of these, or a card one of whose texts is, whatever mark of its place it has ([Regions.TOP], [Regions.MIDDLE]). */
    fun isMark(text: String): Boolean = text.trim().let { t -> if (t.startsWith("{\\")) t.substringAfter('}') else t }.lines().any { it.trim() == MARK }
}
