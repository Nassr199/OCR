package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: what stands on the picture while the subtitle's lines come and go: a translator's logo beside them, a site's name
 * under them, a channel's mark.
 *
 * A logo is drawn as a line is — often in the subtitle's own letters —, and one that was on screen before the first line was
 * taken for the subtitle itself: whatever came on its rows was then a part of it, and an episode's first two minutes were one
 * line of 109 seconds (26 lines lost). What tells the two apart is time alone: a line goes, a logo stays through the next
 * one, and the one after it.
 *
 * [LetterTrack] shows this the letters of a frame every [SAMPLE_US] ([see]) and tells it of each line that came and went
 * ([passed]). A place of text ([stands]) whose pixels were letters nearly all of the last [LONG_US] or more, through several
 * lines, stands: its letters are kept ([take]), and every later frame is looked at without them ([without]).
 */
internal class Standing(private val w: Int, private val h: Int, frameUs: Long) {
    /** Frames from one sample to the next. */
    val every = Math.round(SAMPLE_US.toDouble() / frameUs.coerceAtLeast(1)).toInt().coerceAtLeast(1)
    private var n = 0                            // samples so far
    private var lines = 0                        // lines that came and went so far
    private val keeps = Math.exp(-SAMPLE_US.toDouble() / LONG_US).toFloat()
    private val fade = FloatArray(FADED).also { f -> f[0] = 1f; for (k in 1 until FADED) f[k] = f[k - 1] * keeps }
    // of every pixel: how much of the last while it was a letter's (0 to 1), as of which sample, and the lines there had been when it began to be
    private val held = FloatArray(w * h)
    private val asOf = IntArray(w * h)
    private val since = IntArray(w * h)

    private fun now(i: Int): Float { val k = n - asOf[i]; return if (k >= FADED) 0f else held[i] * fade[k] }

    /** A frame's letters, one frame in [every]. */
    fun see(patches: List<IntArray>) {
        n++
        for (p in patches) for (i in p) {
            // away for longer than a scene hides it: it begins anew
            if (n - asOf[i] > AWAY) since[i] = lines
            held[i] = now(i) + (1 - keeps); asOf[i] = n
        }
    }

    /** A line came and went: [own] are its letters (the same text gone and back again passed nothing by). */
    fun passed(own: List<IntArray>) {
        lines++
        for (p in own) for (i in p) since[i]++
    }

    /** The share of [patches]' pixels that were letters for [least] of the last while or more, through [through] lines or more. */
    fun share(patches: List<IntArray>, least: Float, through: Int): Float {
        var all = 0; var on = 0
        for (p in patches) { all += p.size; for (i in p) if (now(i) >= least && lines - since[i] >= through) on++ }
        return if (all == 0) 0f else on.toFloat() / all
    }

    /** Whether a place of text stands. [aside]: it lies off the subtitles' alignment; one on it has to stand twice as long, through more lines. */
    fun stands(place: List<IntArray>, aside: Boolean): Boolean =
        if (aside) share(place, HALF, THROUGH) >= MOST else share(place, LONG, THROUGH_LONG) >= MOST

    /** Letters that were found to stand together, each apart: how many pixels it has, and those seen of it in the frame looked at. */
    private class Shape(val size: Int, val of: Mark) { var got = 0 }
    /** ...and the place they make: its box, whether that lies [aside] of the subtitle's own lines, and the last sample that showed it. */
    class Mark internal constructor(val box: IntArray, val aside: Boolean, internal val size: Int) { internal var got = 0; internal var seen = 0 }

    private val shapes = ArrayList<Shape>()
    private val marks = ArrayList<Mark>()
    private var at: ShortArray? = null           // the shape (from 1) each pixel belongs to, a pixel around it with it
    val any get() = marks.isNotEmpty()

    /** [place] stands: its letters that did (or [all] of them) are known from now on. */
    fun take(place: List<IntArray>, aside: Boolean, all: Boolean = false) {
        val own = if (all) place else place.filter { share(listOf(it), LITTLE, 1) >= 0.5f }
        if (own.isEmpty()) return
        val map = at ?: ShortArray(w * h).also { at = it }
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (p in own) for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        val m = Mark(intArrayOf(x0, y0, x1, y1), aside, own.sumOf { it.size }).also { it.seen = n }
        marks.add(m)
        for (p in own) {
            if (shapes.size >= Short.MAX_VALUE - 1) return
            shapes.add(Shape(p.size, m)); val id = shapes.size.toShort()
            for (i in p) map[i] = id
            for (i in p) { val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h && map[yy * w + xx] == 0.toShort()) map[yy * w + xx] = id } }
        }
    }

    /**
     * [patches] without those that stand: a patch nearly all of which lies on their pixels, where a good part of the letter it
     * lies on is seen. What was not seen for [GONE] samples (a shape of a scene that is over) counts again only when most of it is back.
     *
     * And in the place of a logo beside the subtitle's lines every shape is the logo's, however the scene behind it cuts it up
     * — unless a letter drawn as the lines are ([line]) comes next to it: a line that reaches it is seen whole. [boxOf]: a patch's box.
     */
    fun without(patches: List<IntArray>, boxOf: (IntArray) -> IntArray, line: (IntArray) -> Boolean): List<IntArray> {
        val map = at ?: return patches
        for (s in shapes) s.got = 0
        for (m in marks) m.got = 0
        val on = BooleanArray(patches.size)
        for ((k, p) in patches.withIndex()) {
            var c = 0
            for (i in p) if (map[i] > 0) c++
            if (c * 10 < p.size * 9) continue
            on[k] = true
            for (i in p) if (map[i] > 0) { val s = shapes[map[i] - 1]; s.got++; s.of.got++ }
        }
        for (m in marks) if (m.got * 4 >= m.size && n - m.seen <= GONE || m.got * 10 >= m.size * 6) m.seen = n
        val beside = marks.filter { it.aside && n - it.seen <= GONE }
        val inside = BooleanArray(patches.size)
        if (beside.isNotEmpty()) {
            val boxes = patches.map(boxOf)
            for (m in beside) {
                val b = m.box
                fun within(q: IntArray) = q[0] >= b[0] - ROUND && q[2] <= b[2] + ROUND && q[1] >= b[1] - ROUND && q[3] <= b[3] + ROUND
                if (patches.indices.any { k -> val q = boxes[k]; !on[k] && !within(q) && q[1] <= b[3] && q[3] >= b[1] && (q[3] - q[1] + 1).let { q[0] <= b[2] + it && q[2] >= b[0] - it } && line(patches[k]) }) continue
                for (k in patches.indices) if (within(boxes[k])) inside[k] = true
            }
        }
        val out = ArrayList<IntArray>(patches.size)
        for ((k, p) in patches.withIndex()) {
            if (inside[k]) continue
            if (!on[k]) { out.add(p); continue }
            var good = 0; var bad = 0
            for (i in p) if (map[i] > 0) { val s = shapes[map[i] - 1]; if (n - s.of.seen <= GONE && s.got * 5 >= s.size * 2) good++ else bad++ }
            if (good < bad) out.add(p)
        }
        return out
    }

    /** The share of [patches]' pixels that lie on what stands. */
    fun covers(patches: List<IntArray>): Float {
        val map = at ?: return 0f
        var all = 0; var on = 0
        for (p in patches) { all += p.size; for (i in p) if (map[i] > 0 && n - shapes[map[i] - 1].of.seen <= GONE) on++ }
        return if (all == 0) 0f else on.toFloat() / all
    }

    /** What stands now. */
    fun here(): List<Mark> = marks.filter { n - it.seen <= GONE }

    /** Whether [box] lies in the place of a logo beside the lines. */
    fun within(box: IntArray): Boolean = marks.any { m -> m.aside && m.box.let { b -> box[0] >= b[0] - ROUND && box[2] <= b[2] + ROUND && box[1] >= b[1] - ROUND && box[3] <= b[3] + ROUND } }

    /** Text beside the lines that came and went: a logo shown again and again. [times]: how often, with lines between; [lines]: how many there had been then. */
    private class Shown(val on: java.util.BitSet, val size: Int, var times: Int, var lines: Int)
    private val shown = ArrayList<Shown>()

    /** Text beside the lines ([letters]) is over: whether it was there twice before, the same in the same place, with lines between: a logo that comes and goes. */
    fun again(letters: List<IntArray>): Boolean {
        val on = java.util.BitSet(w * h); var size = 0
        for (p in letters) { size += p.size; for (i in p) on.set(i) }
        val same = shown.firstOrNull { o -> val both = (on.clone() as java.util.BitSet).also { it.and(o.on) }.cardinality(); both * 10 >= o.size * 7 && both * 10 >= size * 7 }
        if (same == null) { if (shown.size >= SHOWN) shown.removeAt(0); shown.add(Shown(on, size, 1, lines)); return false }
        if (lines - same.lines < THROUGH) return false
        same.times++; same.lines = lines
        return same.times >= 3
    }

    companion object {
        const val SAMPLE_US = 200_000L
        /** The while over which [held] is told: one that is there all along is at a half of it after ten seconds, at three quarters after twenty. */
        const val LONG_US = 15_000_000L
        private const val FADED = 512
        private const val AWAY = 10
        const val LITTLE = 0.3f
        const val HALF = 0.5f
        const val LONG = 0.75f
        const val THROUGH = 3
        const val THROUGH_LONG = 5
        const val MOST = 0.8f
        private const val GONE = 150
        private const val ROUND = 3
        private const val SHOWN = 40
    }
}
