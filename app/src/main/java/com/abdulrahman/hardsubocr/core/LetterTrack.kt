package com.abdulrahman.hardsubocr.core

/**
 * 3.0.21: the subtitle followed by its own letters, frame by frame.
 *
 * The edge detector (2.1) judges a subtitle by an edge mask in which, on an anime episode, about half the
 * pixels are the drawing behind it: whenever the drawing moved, half its mask "left" and half "came", and it
 * cut a new piece — 1737 pieces on a 24-minute episode, 859 of them with no subtitle letters at all and 427
 * more cutting a line whose letters never changed. VideoSubFinder avoids part of this by comparing only the
 * pixels whose brightness stayed through the subtitle's frames.
 *
 * Here nothing but the letters decides ([ClassicViews.letters]: light closed shapes inside a dark outline, of
 * the subtitle's own colour, on the lines of its tall letters):
 * - a line begins when letters appear and stay the same, pixel for pixel, for [CONFIRM] frames;
 * - it goes on while most of its letters are still on screen, in place (±1 px) and in colour, whatever the
 *   scene behind them does;
 * - it ends at the first of [END_RUN] frames that lost them, or lost one of its lines (a two-line subtitle
 *   whose second line changed), or when a new line of letters is added beside them and stays;
 * - the same letters back within [bridgeUs] (a flash, a white frame) are the same line.
 * Each line comes out once, with the frame that showed its letters best and least of anything else.
 */
class LetterTrack(private val w: Int, private val h: Int, private val bridgeUs: Long = 440_000L) {

    class Line(val startUs: Long, val endUs: Long, val argb: IntArray, val ink: Int)

    /**
     * One frame's subtitle letters: their patches (pixel lists) and lines (row bands). Only patches of the
     * centred lines are kept — a dialogue line is centred, so each of its lines crosses the middle of the
     * picture and its letters follow each other at less than a letter's height: a white sock or a logo that
     * the letters view took for letters lies apart from it.
     */
    private inner class Shot(val us: Long, val argb: IntArray, val mask: IntArray, only: List<IntArray>? = null) {
        val patches: List<IntArray>
        val ink: Int
        val bands: List<IntArray> // y0, y1, ink, patches
        init {
            val list: List<IntArray> = only ?: centred(components(mask).filter { stroke(it) }, argb)
            patches = list; ink = list.sumOf { it.size }
            val rows = IntArray(h)
            for (p in patches) for (i in p) rows[i / w]++
            val b = ArrayList<IntArray>()
            var y = 0
            while (y < h) {
                if (rows[y] == 0) { y++; continue }
                var e = y; var sum = 0
                var gap = 0
                var k = y
                while (k < h && gap <= 3) { if (rows[k] > 0) { e = k; gap = 0 } else gap++; sum += rows[k]; k++ }
                val n = patches.count { p -> val py = p[0] / w; py >= y && py <= e }
                b.add(intArrayOf(y, e, sum, n)); y = e + 1
            }
            bands = b
        }

        /** Ink of this shot's letters that [o] still shows in place (±1 px) and in colour, per band of this shot. */
        fun keptIn(o: Shot): IntArray {
            val per = IntArray(bands.size + 1)
            for (p in patches) {
                if (!stays(p, o)) continue
                per[bands.size] += p.size
                val y = p[0] / w
                val bi = bands.indexOfFirst { y >= it[0] && y <= it[1] }
                if (bi >= 0) per[bi] += p.size
            }
            return per
        }

        /** This shot with only its patches that [o] still shows. */
        fun keptShot(o: Shot): Shot = Shot(us, argb, mask, patches.filter { stays(it, o) })

        private fun stays(p: IntArray, o: Shot): Boolean {
            run {
                var best = 0
                for (dy in -1..1) for (dx in -1..1) {
                    var hit = 0
                    for (i in p) {
                        val x = i % w + dx; val y = i / w + dy
                        if (x < 0 || x >= w || y < 0 || y >= h) continue
                        val j = y * w + x
                        if (o.mask[j] != -1 && same(argb[i], o.argb[j])) hit++
                    }
                    if (hit > best) best = hit
                }
                return best * 10 >= p.size * 8
            }
        }
    }

    /** The patches this tracker takes for the subtitle's letters in one frame (for checks and tests). */
    fun subtitlePatches(argb: IntArray, mask: IntArray): List<IntArray> = centred(components(mask).filter { stroke(it) }, argb)

    /**
     * A letter is drawn with a pen: thin strokes, thick only where strokes meet (the joint of «عم»), and then
     * long for its thickness. A collar, a desk or a chair back the letters view took for one is a solid
     * shape: thick, and about as long as it is thick.
     */
    private fun stroke(p: IntArray): Boolean {
        val d = depth(p)
        return d <= maxOf(5, h / 36) || (d <= maxOf(8, h / 21) && p.size >= 9 * d * d)
    }

    /** How many 4-neighbour erosions a patch takes to vanish: half its thickest stroke. */
    private fun depth(p: IntArray): Int {
        var x0 = w; var y0 = h; var x1 = 0; var y1 = 0
        for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        val bw = x1 - x0 + 3; val bh = y1 - y0 + 3
        val d = IntArray(bw * bh)
        for (i in p) d[(i / w - y0 + 1) * bw + (i % w - x0 + 1)] = 1 shl 20
        for (y in 1 until bh - 1) for (x in 1 until bw - 1) { val k = y * bw + x; if (d[k] != 0) d[k] = minOf(d[k], d[k - 1] + 1, d[k - bw] + 1) }
        var m = 0
        for (y in bh - 2 downTo 1) for (x in bw - 2 downTo 1) { val k = y * bw + x; if (d[k] != 0) { d[k] = minOf(d[k], d[k + 1] + 1, d[k + bw] + 1); if (d[k] > m) m = d[k] } }
        return m
    }

    private fun components(mask: IntArray): List<IntArray> {
        val seen = BooleanArray(w * h)
        val list = ArrayList<IntArray>()
        val stack = IntArray(w * h)
        val buf = IntArray(w * h)
        for (s in 0 until w * h) {
            if (seen[s] || mask[s] == -1) continue
            var sp = 0; var n = 0
            stack[sp++] = s; seen[s] = true
            while (sp > 0) {
                val i = stack[--sp]; buf[n++] = i
                val x = i % w; val y = i / w
                if (x > 0 && !seen[i - 1] && mask[i - 1] != -1) { seen[i - 1] = true; stack[sp++] = i - 1 }
                if (x < w - 1 && !seen[i + 1] && mask[i + 1] != -1) { seen[i + 1] = true; stack[sp++] = i + 1 }
                if (y > 0 && !seen[i - w] && mask[i - w] != -1) { seen[i - w] = true; stack[sp++] = i - w }
                if (y < h - 1 && !seen[i + w] && mask[i + w] != -1) { seen[i + w] = true; stack[sp++] = i + w }
            }
            list.add(buf.copyOf(n))
        }
        return list
    }

    /**
     * The patches of the centred lines: each line grows from a tall letter near the middle, sideways to
     * patches less than [GAP] letter heights away on its row, then takes the dots and marks above and below.
     */
    private fun centred(all: List<IntArray>, argb: IntArray): List<IntArray> {
        if (all.isEmpty()) return all
        class B(val p: IntArray) { var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            init { for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y } }
            val hh get() = y1 - y0 + 1; val cy get() = (y0 + y1) / 2 }
        val bs = all.map { B(it) }
        val heights = bs.map { it.hh }.sorted()
        val tall = heights[(heights.size * 9 / 10).coerceAtMost(heights.size - 1)].coerceAtLeast(6)
        val cx = w / 2
        val used = BooleanArray(bs.size)
        val keep = ArrayList<IntArray>()
        while (true) {
            // a seed: a tall letter crossing the middle (± a letter height), not yet in a line
            var seed = -1
            for ((k, b) in bs.withIndex()) if (!used[k] && b.hh * 10 >= tall * 5 && (seed < 0 || b.hh > bs[seed].hh)) seed = k
            if (seed < 0) break
            val row0 = bs[seed].cy - tall * 6 / 10; val row1 = bs[seed].cy + tall * 6 / 10
            var l = bs[seed].x0; var r = bs[seed].x1
            val line = arrayListOf(seed); used[seed] = true
            var grew = true
            while (grew) {
                grew = false
                for ((k, b) in bs.withIndex()) {
                    if (used[k] || b.cy < row0 || b.cy > row1) continue
                    if (b.x1 >= l - tall * GAP10 / 10 && b.x0 <= r + tall * GAP10 / 10) { used[k] = true; line.add(k); l = minOf(l, b.x0); r = maxOf(r, b.x1); grew = true }
                }
            }
            // dots, hamzas and marks just above or below the line, within its width
            for ((k, b) in bs.withIndex()) {
                if (used[k]) continue
                if (b.x1 >= l && b.x0 <= r && b.y1 >= row0 - tall * 7 / 10 && b.y0 <= row1 + tall * 7 / 10 && b.hh * 10 < tall * 6) { used[k] = true; line.add(k) }
            }
            // a line of letters: two patches at least («نعم» is a word and its dot), or one long enough (a sock
            // or a desk leg is one short patch); what the scene still lends, its reading leaves out
            val width = r - l + 1
            if (line.size < 2 && width < tall * 2) continue
            // one line of letters has one colour: what differs much from the line's own is the scene
            val cols = line.map { k -> val p = bs[k].p; var r = 0L; var g = 0L; var b = 0L
                for (i in p) { r += (argb[i] shr 16) and 255; g += (argb[i] shr 8) and 255; b += argb[i] and 255 }
                intArrayOf((r / p.size).toInt(), (g / p.size).toInt(), (b / p.size).toInt(), p.size) }
            fun med(c: Int): Int { val sorted = cols.sortedBy { it[c] }; val half = cols.sumOf { it[3] } / 2; var acc = 0
                for (x in sorted) { acc += x[3]; if (acc >= half) return x[c] }; return sorted.last()[c] }
            val mr = med(0); val mg = med(1); val mb = med(2)
            for ((j, k) in line.withIndex()) if (Math.abs(cols[j][0] - mr) + Math.abs(cols[j][1] - mg) + Math.abs(cols[j][2] - mb) <= LINE_COLOUR) keep.add(bs[k].p)
        }
        return keep
    }

    private var cur: Shot? = null          // the open line's letters
    private var curStart = 0L
    private var curEnd = 0L
    private var best: Shot? = null
    private var bestScore = -1
    private var lost = 0
    private var lostAt = 0L

    private var cand: Shot? = null         // letters that may begin a line
    private var candKept: Shot? = null     // ...those of them every frame since showed (what moved is the scene)
    private var candCount = 0

    private var held: Line? = null         // a closed line that may still come back within the bridge
    private var heldShot: Shot? = null

    private val out = ArrayList<Line>()

    /** One frame: [mask] from [ClassicViews.letters] (null when it found none). Returns the lines finished so far. */
    fun push(us: Long, argb: IntArray, mask: IntArray?): List<Line> {
        val f = if (mask != null) Shot(us, argb, mask).takeIf { it.ink >= MIN_INK } else null
        val c = cur
        var change = false
        if (c != null) {
            val kept = if (f != null) c.keptIn(f) else IntArray(c.bands.size + 1)
            val keptAll = kept[c.bands.size]
            // a whole line of a two-line subtitle gone counts as the subtitle gone: a band of its own, of
            // several patches and a good part of the ink, lost (what the scene lent it is not a line of its own)
            val lineGone = c.bands.size > 1 && c.bands.indices.any {
                c.bands[it][2] >= maxOf(MIN_INK, c.ink / 4) && c.bands[it][3] >= 3 && kept[it] * 10 < c.bands[it][2] * 4
            }
            var stays = keptAll * 10 >= c.ink * KEEP10 && !lineGone
            if (!stays && !lineGone && f != null && keptAll >= MIN_INK) {
                // part of what it took for letters left with the scene (a scene cut behind the line) and nothing
                // new came: the letters that stayed are the line
                val explained = f.keptIn(c)[f.bands.size]
                if ((f.ink - explained) * 4 <= keptAll) { cur = c.keptShot(f); stays = true }
            }
            val cc = cur!!
            if (stays && f != null) {
                lost = 0
                curEnd = us
                // letters of this frame its line does not explain: a line added beside it (if they stay)
                val explained = f.keptIn(cc)[f.bands.size]
                val extra = f.ink - explained
                if (extra >= MIN_INK && extra * 4 >= cc.ink) change = true
                else {
                    cand = null; candKept = null; candCount = 0
                    val score = keptAll - extra / 2
                    if (score > bestScore) { best = f; bestScore = score }
                }
            } else {
                if (lost == 0) lostAt = us
                lost++
                if (lost >= END_RUN) close(lostAt)
            }
        }
        // letters that may begin a line: the same, pixel for pixel, for CONFIRM frames
        if (f != null && (cur == null || change || lost > 0)) {
            val k = cand
            if (k != null && sameShot(k, f)) {
                candCount++
                candKept = (candKept ?: k).keptShot(f)
                if (candCount + 1 >= CONFIRM) begin(k, candKept!!.takeIf { it.ink >= MIN_INK } ?: k)
            } else { cand = f; candKept = null; candCount = 0 }
        } else if (f == null) { cand = null; candKept = null; candCount = 0 }
        flushHeld(us)
        return drain()
    }

    fun finish(us: Long): List<Line> {
        if (cur != null) close(if (lost > 0) lostAt else us)
        held?.let { out.add(it) }; held = null; heldShot = null
        return drain()
    }

    private fun drain(): List<Line> { val r = ArrayList(out); out.clear(); return r }

    private fun begin(k: Shot, anchor: Shot) {
        val start = k.us
        if (cur != null) close(start)
        cand = null; candKept = null; candCount = 0
        // the same letters back within the bridge: the line that left, again
        val hl = held; val hs = heldShot
        if (hl != null && hs != null && start - hl.endUs <= bridgeUs && sameShot(hs, k)) {
            held = null; heldShot = null
            cur = hs; curStart = hl.startUs; curEnd = k.us
            best = hs; bestScore = hl.ink; lost = 0
            return
        }
        cur = anchor; curStart = start; curEnd = k.us; best = k; bestScore = anchor.ink; lost = 0
    }

    private fun close(endUs: Long) {
        val c = cur ?: return
        val b = best ?: c
        held?.let { out.add(it) }
        held = Line(curStart, maxOf(endUs, curStart + 1), b.argb, b.ink); heldShot = c
        cur = null; best = null; bestScore = -1; lost = 0
    }

    private fun flushHeld(us: Long) {
        val hl = held ?: return
        if (us - hl.endUs > bridgeUs) { out.add(hl); held = null; heldShot = null }
    }

    /** The same letters on both, nothing much else: each keeps most of the other's. */
    private fun sameShot(a: Shot, b: Shot): Boolean {
        val ab = a.keptIn(b)[a.bands.size]; val ba = b.keptIn(a)[b.bands.size]
        return ab * 10 >= a.ink * SAME10 && ba * 10 >= b.ink * SAME10
    }

    private fun same(p: Int, q: Int): Boolean =
        Math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) + Math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) +
            Math.abs((p and 255) - (q and 255)) <= SAME_COLOUR

    companion object {
        const val MIN_INK = 150
        const val KEEP10 = 6       // a line goes on while 60 % of its letters stay
        const val SAME10 = 8       // two frames of one beginning line share 80 % of their letters
        const val CONFIRM = 3      // frames of the same letters that begin a line
        const val END_RUN = 2      // frames without them that end it
        const val SAME_COLOUR = 60
        const val GAP10 = 13       // letters of one line are less than 1.3 letter heights apart
        const val LINE_COLOUR = 90 // a patch this far (r+g+b) from its line's colour is the scene's
    }
}
