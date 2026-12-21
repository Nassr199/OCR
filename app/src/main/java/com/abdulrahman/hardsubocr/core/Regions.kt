package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: the lines of several regions of one video in one subtitle: the first region's and, beside them, those of the
 * others with their own times — a second character talking at the top of the picture while the first talks at the bottom.
 * Each region was read and merged on its own; here they only meet.
 */
object Regions {
    /** As many regions as one video may have. */
    const val MAX = 3

    /** One region's lines; [top]: they stay at the top of the picture ([TOP]). */
    class Lines(val entries: List<SubEntry>, val top: Boolean)

    /** SubRip's mark for a line at the top, as Subtitle Edit writes it and players read it. */
    const val TOP = "{\\an8}"

    /** A region's place on the picture: its top and bottom edges, as shares of the height. */
    data class Span(val top: Float, val bottom: Float) {
        val middle: Float get() = (top + bottom) / 2
    }

    /** Whether region [n] of [all] is the top of the picture, with another one below it. */
    fun atTop(all: List<Span>, n: Int): Boolean {
        val mid = all[n].middle
        return mid < 0.4f && all.indices.any { it != n && all[it].middle > mid && all[it].bottom > all[n].bottom }
    }

    /**
     * Where a new region goes: the top of the picture (a second character's lines are there), or the bottom, or the
     * middle, whichever is free first; the top again when none is.
     */
    fun place(all: List<Span>): Span {
        val places = listOf(Span(0.02f, 0.28f), Span(0.70f, 0.98f), Span(0.36f, 0.62f))
        return places.firstOrNull { p -> all.none { minOf(it.bottom, p.bottom) - maxOf(it.top, p.top) > 0.02f } } ?: places[0]
    }

    /** A line written for the top of the picture ({\\an7}, {\\an8}, {\\an9}, alone or among other marks). */
    fun isTop(text: String): Boolean {
        if (!text.startsWith("{\\")) return false
        val end = text.indexOf('}')
        val at = text.indexOf("\\an")
        return at in 0 until end && text.getOrNull(at + 3)?.let { it in '7'..'9' } == true
    }

    /**
     * All lines in the order they begin (at the same time the first region's first). Where two regions overlap on the
     * picture the same line is read in both: the earlier region's stands ([same] words at the same time).
     */
    fun together(all: List<Lines>): List<SubEntry> {
        val out = ArrayList<Pair<Int, SubEntry>>(all.sumOf { it.entries.size })
        for ((k, o) in all.withIndex()) {
            val before = out.toList()
            for (e in o.entries) {
                if (before.any { (_, x) -> same(x, e) }) continue
                out.add(k to if (o.top && !e.text.startsWith("{\\an")) e.copy(text = TOP + e.text) else e)
            }
        }
        return out.sortedWith(compareBy({ it.second.startMs }, { it.first })).map { it.second }
    }

    /** The same words, on screen together for most of the shorter one's time. */
    private fun same(a: SubEntry, b: SubEntry): Boolean {
        val both = minOf(a.endMs, b.endMs) - maxOf(a.startMs, b.startMs)
        if (both <= 0 || both * 2 < minOf(a.endMs - a.startMs, b.endMs - b.startMs)) return false
        val key = Merge.matchKey(b.text.removePrefix(TOP))
        return key.isNotEmpty() && key == Merge.matchKey(a.text.removePrefix(TOP))
    }
}
