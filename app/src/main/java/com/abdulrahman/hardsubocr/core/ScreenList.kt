package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: the texts of a film's picture ([ScreenTexts]), once it is over and all of them are known: what the dialogue's engine
 * gave is not given again, a text seen as light letters and as dark ones is one, and a name that comes back all through the
 * film is a logo. And their lines in the subtitle: a card's texts, there together, are one.
 */
object ScreenList {
    /** A text: when it is there, its letters' boxes and the box of them all (in the pixels of the look), and the Arabic letters the app's reader sees in it. */
    class Item(
        val startUs: Long, val endUs: Long, val beforeUs: Long, val lastUs: Long,
        val box: IntArray, val letters: List<IntArray>, val dark: Boolean, val text: String,
        /** What it was made from, for whoever asked. */
        val of: Any? = null
    ) {
        val bare = text.filter { ClassicViews.isArabicLetter(it) }
        internal val long get() = endUs - startUs
        internal fun at(from: Item, to: Item) = Item(minOf(from.startUs, startUs), maxOf(to.endUs, endUs), minOf(from.beforeUs, beforeUs), maxOf(to.lastUs, lastUs), box, letters, dark, text, of)
    }

    /** A line the dialogue's engine gave: when, and the boxes of its rows, in the pixels of the look. */
    class Spoken(val startUs: Long, val endUs: Long, val rows: List<IntArray>)

    /** A text that stands so often, over so long, in one place is a logo. */
    private const val OFTEN = 3; private const val OVER_US = 180_000_000L

    private fun both(a0: Long, a1: Long, b0: Long, b1: Long) = minOf(a1, b1) - maxOf(a0, b0)
    private fun area(b: IntArray) = maxOf(0, b[2] - b[0] + 1).toLong() * maxOf(0, b[3] - b[1] + 1)
    private fun common(a: IntArray, b: IntArray) = area(intArrayOf(maxOf(a[0], b[0]), maxOf(a[1], b[1]), minOf(a[2], b[2]), minOf(a[3], b[3])))

    /** What remains of [all], in the order they begin; [spoken]: the dialogue's lines; [stood]: where logos stood ([ScreenTexts.stood]). */
    fun settled(all: List<Item>, spoken: List<Spoken> = emptyList(), stood: List<IntArray> = emptyList()): List<Item> {
        // the dialogue's own: a good part of its letters stand on a line's rows, or right beside them, while that is there
        val lines = spoken.sortedBy { it.startUs }.map { l -> l to l.rows.map { r -> val t = r[3] - r[1] + 1; intArrayOf(r[0] - t, r[1] - t / 3, r[2] + t, r[3] + t / 3) } }
        val own = all.filter { t -> stood.none { near(it, t.box) } }.filter { t ->
            val ink = t.letters.sumOf { area(it) }.coerceAtLeast(1)
            lines.none { (l, rows) -> both(t.startUs, t.endUs, l.startUs, l.endUs).let { it > 0 && it * 2 >= minOf(t.long, l.endUs - l.startUs) } &&
                t.letters.filter { q -> rows.any { r -> common(q, r) * 2 > area(q) } }.let { on -> on.size * 5 >= t.letters.size * 2 || on.sumOf { area(it) } * 5 >= ink * 2 } }
        }
        // one text seen twice: the one with the most letters stands, from the first frame of either to the last
        val once = ArrayList<Item>()
        for (t in own.sortedWith(compareByDescending<Item> { it.bare.length }.thenByDescending { it.long })) {
            val k = once.indexOfFirst { o -> common(o.box, t.box) * 2 >= minOf(area(o.box), area(t.box)) && both(o.startUs, o.endUs, t.startUs, t.endUs).let { it > 0 && it * 2 >= minOf(o.long, t.long) } }
            if (k < 0) once.add(t) else if (alike(once[k].bare, t.bare)) once[k] = once[k].at(t, t)
        }
        // and one that was lost for a moment and found again in its place, before it was given up or right after: it never went
        var n = 0
        while (n < once.size) {
            val a = once[n]
            val k = (n + 1 until once.size).firstOrNull { val o = once[it]; a.bare.isNotEmpty() && near(a.box, o.box) && alike(a.bare, o.bare) && both(a.startUs, a.endUs, o.startUs, o.endUs) >= -ScreenTexts.BRIDGE_US }
            if (k == null) n++ else { val o = once.removeAt(k); once[n] = a.at(o, o); n = 0 }
        }
        // a logo: the same place, the same letters or nearly, all through the film; and the same name wherever else it stands
        val logos = HashSet<Item>()
        for (t in once) if (t !in logos) {
            val same = once.filter { o -> near(o.box, t.box) && (alike(o.bare, t.bare) || o.bare in t.bare || t.bare in o.bare) }
            if (same.size >= OFTEN && same.maxOf { it.endUs } - same.minOf { it.startUs } >= OVER_US) logos.addAll(same)
        }
        val names = logos.map { it.bare }.filter { it.length >= 4 }
        return once.filter { t -> t !in logos && names.none { alike(it, t.bare) } }.sortedBy { it.startUs }
    }

    /** Boxes of one place: the one's middle in the other. */
    private fun near(a: IntArray, b: IntArray): Boolean {
        fun inside(p: IntArray, q: IntArray) = (p[0] + p[2]) / 2 in q[0]..q[2] && (p[1] + p[3]) / 2 in q[1]..q[3]
        return inside(a, b) && inside(b, a) || common(a, b) * 2 >= minOf(area(a), area(b))
    }

    /** The same letters but for one in three of them: what the reader sees of one text twice. */
    internal fun alike(a: String, b: String): Boolean {
        val most = maxOf(a.length, b.length); if (most == 0) return true
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val next = IntArray(b.length + 1); next[0] = i
            for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next }
        return row[b.length] * 3 <= most
    }

    /** A text read: its line, and where on the picture it stands (its top, its right edge). */
    class Read(val entry: SubEntry, val top: Int, val right: Int)

    /** The lines of [all] as the subtitle has them: those that come and go together, as a card's do, one — from the first of them to the last, top to bottom. */
    fun cards(all: List<Read>, togetherMs: Long = ScreenTexts.TOGETHER_US / 1000): List<SubEntry> {
        val left = all.sortedWith(compareBy({ it.entry.startMs }, { it.top })).toMutableList(); val out = ArrayList<SubEntry>()
        while (left.isNotEmpty()) {
            val a = left.removeAt(0); val set = arrayListOf(a)
            left.removeAll { b -> (Math.abs(b.entry.startMs - a.entry.startMs) <= togetherMs && Math.abs(b.entry.endMs - a.entry.endMs) <= togetherMs).also { if (it) set.add(b) } }
            val rows = set.sortedWith(compareBy<Read> { it.top }.thenByDescending { it.right }).map { it.entry.text }.distinct()
            out.add(a.entry.copy(startMs = set.minOf { it.entry.startMs }, endMs = set.maxOf { it.entry.endMs }, text = rows.joinToString("\n")))
        }
        return out.sortedBy { it.startMs }
    }
}
