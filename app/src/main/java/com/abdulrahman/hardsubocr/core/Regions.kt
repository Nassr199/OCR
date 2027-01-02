package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: the lines of several regions of one video in one subtitle: the first region's and, beside them, those of the
 * others with their own times — a second character talking at the top of the picture while the first talks at the bottom.
 * Each region was read and merged on its own; here they only meet.
 */
object Regions {
    /** As many regions as one video may have. */
    const val MAX = 3

    /** One region's lines; [mark]: what is written before each of them ([TOP], [MIDDLE]), or nothing. */
    class Lines(val entries: List<SubEntry>, val mark: String = "")

    /** SubRip's mark for a line at the top, as Subtitle Edit writes it and players read it: a further region's, set at the top of the picture. */
    const val TOP = "{\\an8}"
    /** 3.0.61: ...and the one of the picture's own texts ([SCREEN]): in the middle, where they are neither the dialogue's lines nor those of the top. */
    const val MIDDLE = "{\\an5}"

    /** Where a line is written to show. */
    enum class Place { BOTTOM, MIDDLE, TOP }

    /** The share of the picture's width at each side where logos stand ([middle]). */
    private const val SIDE = 0.17f

    /** A region's place on the picture: its top and bottom edges, as shares of the height. */
    data class Span(val top: Float, val bottom: Float) {
        val middle: Float get() = (top + bottom) / 2
    }

    /** 3.0.60: the place of the texts of the picture itself ([ScreenTexts]) among the regions: none of its own. */
    val SCREEN = Span(0f, 0f)

    /**
     * Whether the lines of region [n] of [all] are written to show at the top: with another region below it; or alone (3.0.52),
     * all of it in the picture's upper half. 3.0.60: a region that is there twice (its light lines, and its dark ones) is one
     * place. 3.0.61: the picture's own texts ([SCREEN]) have a mark of their own ([MIDDLE]).
     */
    fun atTop(all: List<Span>, n: Int): Boolean {
        val own = all[n]; if (own == SCREEN) return false
        val places = all.filter { it != SCREEN }.distinct(); val mid = own.middle
        if (places.size == 1) return mid < 0.4f && own.bottom <= 0.5f
        return mid < 0.4f && places.any { it != own && it.middle > mid && it.bottom > own.bottom }
    }

    /** Which of [all] a picture cut at [place] is of: the nearest one (a name keeps whole pixels, a region has shares). */
    fun nearest(all: List<Span>, place: Span): Int = all.indices.minByOrNull { Math.abs(all[it].top - place.top) + Math.abs(all[it].bottom - place.bottom) } ?: 0

    /**
     * Where a new region goes: the top of the picture (a second character's lines are there), or the bottom, or the
     * middle, whichever is free first; the top again when none is.
     */
    fun place(all: List<Span>): Span {
        val places = listOf(Span(0.02f, 0.28f), Span(0.70f, 0.98f), Span(0.36f, 0.62f))
        return places.firstOrNull { p -> all.none { minOf(it.bottom, p.bottom) - maxOf(it.top, p.top) > 0.02f } } ?: places[0]
    }

    /**
     * The columns of a further region ([left] to [right], shares of the picture's width; [w] columns) whose letters begin
     * and end a line: the middle of the picture, where a second character's lines are centred as every subtitle is. What
     * stands at its sides is a channel's or a team's logo: there when no one talks, and changing by itself. The region's
     * picture stays whole, a long line's ends with it. Null (all of them) for a region drawn at one side.
     */
    fun middle(left: Float, right: Float, w: Int): IntRange? {
        if (left > 0.35f || right < 0.65f || right <= left) return null
        fun at(x: Float) = Math.round((x - left) / (right - left) * w)
        return maxOf(0, at(SIDE)) until minOf(w, at(1 - SIDE))
    }

    /** A letters mask ([w] columns) with the letters of the columns [keep] alone. */
    fun only(mask: IntArray?, w: Int, keep: IntRange?): IntArray? {
        if (mask == null || keep == null) return mask
        return IntArray(mask.size) { if (it % w in keep) mask[it] else -1 }
    }

    /**
     * The columns of a further region's picture ([argb], [w] columns) that are its line's, when it is sure that nothing of
     * the line is beyond them; null: all of them. [inks]: how the line is drawn and its box ([LetterTrack.Line.inks]), among
     * the columns [keep] it was followed by. A line is centred: one that ends well inside them does so at both sides, and
     * nothing beyond them is of it. One that comes near their end may go on past it: as far as its letters do, no further
     * apart than words are — believed when that is as far to the one side as to the other; if not, the picture stays whole.
     */
    fun span(argb: IntArray, w: Int, inks: List<IntArray>, keep: IntRange): IntRange? {
        if (inks.isEmpty()) return null
        var from = keep.first; var to = keep.last
        if (inks.any { it[4] < from + 2 * it[3] || it[6] > to - 2 * it[3] }) {
            val tall = inks.maxOf { it[3] }; val h = argb.size / w
            val mask = ClassicViews.engineLetters(argb, w, h) ?: return null
            val lit = BooleanArray(w)
            for (y in maxOf(0, inks.minOf { it[5] })..minOf(h - 1, inks.maxOf { it[7] })) for (x in 0 until w) if (mask[y * w + x] != -1) lit[x] = true
            val space = tall * 3 / 2
            var x0 = inks.minOf { it[4] }; var x1 = inks.maxOf { it[6] }
            while (true) x1 = (x1 + 1..minOf(w - 1, x1 + space)).lastOrNull { lit[it] } ?: break
            while (true) x0 = (maxOf(0, x0 - space) until x0).firstOrNull { lit[it] } ?: break
            if (Math.abs(x0 + x1 - keep.first - keep.last) > tall) return null
            from = x0 - space; to = x1 + space
        }
        return if (from <= 0 && to >= w - 1) null else maxOf(0, from)..minOf(w - 1, to)
    }

    /** A picture ([argb], [w] columns) with grey where a logo may stand: beyond [span]. */
    fun cleared(argb: IntArray, w: Int, span: IntRange?): IntArray = if (span == null) argb else IntArray(argb.size) { if (it % w in span) argb[it] else GREY }

    /**
     * 3.0.60: what is to be filled in on a line's picture ([w]×[h]) so that no logo beside it is read: the boxes [marks]
     * ([Standing]) with their edges, up to the line's own letters where they come near it. [rows]: its boxes
     * ([LetterTrack.Line.inks]); a logo in the middle of them is left as it is.
     */
    fun fills(w: Int, h: Int, marks: List<IntArray>, rows: List<IntArray>): List<IntArray> = marks.mapNotNull { m ->
        var x0 = maxOf(0, m[0] - EDGE); val y0 = maxOf(0, m[1] - EDGE); var x1 = minOf(w - 1, m[2] + EDGE); val y1 = minOf(h - 1, m[3] + EDGE)
        for (r in rows) if (r[5] <= y1 && r[7] >= y0) { if (r[4] in x0 + 1..x1 && r[4] > m[2]) x1 = r[4] - 1 else if (r[6] in x0 until x1 && r[6] < m[0]) x0 = r[6] + 1 }
        intArrayOf(x0, y0, x1, y1).takeIf { x1 >= x0 && y1 >= y0 && rows.none { r -> r[5] <= y1 && r[7] >= y0 && r[4] <= x1 && r[6] >= x0 } }
    }

    /** 3.0.61: what lies beyond the [rows] a line of a high area is read by ([LetterTrack.Line.rows]): over them and under them, to be filled in. */
    fun beyond(w: Int, h: Int, rows: IntArray?): List<IntArray> = if (rows == null) emptyList() else
        listOf(intArrayOf(0, 0, w - 1, rows[0] - 1), intArrayOf(0, rows[1] + 1, w - 1, h - 1)).filter { it[3] >= it[1] }

    /** [argb] ([w] columns) with the boxes [fills] filled in from what is at their sides, row by row: boxes that overlap, as one. */
    fun filled(argb: IntArray, w: Int, fills: List<IntArray>): IntArray {
        if (fills.isEmpty()) return argb
        val h = argb.size / w; val out = argb.copyOf(); val sorted = fills.sortedBy { it[0] }
        for (y in maxOf(0, fills.minOf { it[1] })..minOf(h - 1, fills.maxOf { it[3] })) {
            val row = ArrayList<IntArray>()
            for (q in sorted) if (y in q[1]..q[3]) { val x0 = maxOf(0, q[0]); val x1 = minOf(w - 1, q[2]); val l = row.lastOrNull(); if (l != null && x0 <= l[1] + 1) l[1] = maxOf(l[1], x1) else if (x1 >= x0) row.add(intArrayOf(x0, x1)) }
            fun side(at: IntRange): IntArray? {
                var n = 0; val c = IntArray(3)
                for (x in at) if (x in 0 until w && row.none { x in it[0]..it[1] }) { val p = argb[y * w + x]; for (k in 0..2) c[k] += (p shr (16 - 8 * k)) and 255; n++ }
                if (n == 0) return null
                for (k in 0..2) c[k] /= n
                return c
            }
            for ((x0, x1) in row) {
                val l = side(x0 - 4 until x0); val r = side(x1 + 1..x1 + 4); val a = l ?: r ?: intArrayOf(128, 128, 128); val b = r ?: a
                for (x in x0..x1) { val t = (x - x0 + 1).toFloat() / (x1 - x0 + 2); var c = 0xFF
                    for (k in 0..2) c = (c shl 8) or Math.round(a[k] + (b[k] - a[k]) * t); out[y * w + x] = c }
            }
        }
        return out
    }
    private const val EDGE = 3   // a logo's edge, beyond its letters

    /** The picture a further region's line is read from: [span], [cleared]. */
    fun cleared(argb: IntArray, w: Int, inks: List<IntArray>, keep: IntRange): IntArray = cleared(argb, w, span(argb, w, inks, keep))
    private const val GREY = 0xFF808080.toInt()

    /** Where a line is written to show: at the top of the picture ({\\an7}, {\\an8}, {\\an9}, alone or among other marks), in the middle ({\\an4} to {\\an6}), or at the bottom. */
    fun placeOf(text: String): Place {
        if (!text.startsWith("{\\")) return Place.BOTTOM
        val end = text.indexOf('}')
        val at = text.indexOf("\\an")
        return if (at !in 0 until end) Place.BOTTOM else when (text.getOrNull(at + 3)) { in '7'..'9' -> Place.TOP; in '4'..'6' -> Place.MIDDLE; else -> Place.BOTTOM }
    }

    fun isTop(text: String): Boolean = placeOf(text) == Place.TOP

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
                out.add(k to if (o.mark.isNotEmpty() && !e.text.startsWith("{\\an")) e.copy(text = o.mark + e.text) else e)
            }
        }
        return out.sortedWith(compareBy({ it.second.startMs }, { it.first })).map { it.second }
    }

    /** The same words, on screen together for most of the shorter one's time. */
    private fun same(a: SubEntry, b: SubEntry): Boolean {
        val both = minOf(a.endMs, b.endMs) - maxOf(a.startMs, b.startMs)
        if (both <= 0 || both * 2 < minOf(a.endMs - a.startMs, b.endMs - b.startMs)) return false
        fun key(e: SubEntry) = Merge.matchKey(e.text.removePrefix(TOP).removePrefix(MIDDLE))
        val key = key(b)
        return key.isNotEmpty() && key == key(a)
    }
}
