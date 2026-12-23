package com.abdulrahman.hardsubocr.core

/**
 * 3.0.52: a subtitle's letters told from the scene behind them, whatever colours they are drawn in.
 *
 * Two looks, by two small networks that run on the phone ([RustNet]):
 *
 * 1. The first looks at the picture as it is, small, and says where letters are and where their outline is. From that come the
 *    line's colours ([Ink]): of its letters and of their outline — one pair for a line, or one for each of its words that is
 *    drawn in another colour.
 * 2. The second looks at the picture by each of those pairs ([seenBy]): how far each pixel is on the way from the outline's
 *    colour to the letters', and how far off that way. Every subtitle is then the same picture, white letters in a black
 *    outline, and what is left to tell is shapes: a stroke of the scene in the letters' own colour is no letter.
 *
 * Neither is given a colour, a font or a language's words; both were taught with pictures made for it (tools/letters).
 */
class LetterEyes(private val finder: Long, private val closer: Long) {
    /** The colours a part of the line is drawn in: its letters' and their outline's (r, g, b), how many pixels are drawn so, and where the first look saw them. */
    class Ink(val letters: IntArray, val outline: IntArray, val n: Int, internal val on: BooleanArray = BooleanArray(0), internal val box: IntArray = IntArray(4))

    /**
     * What was seen: [shares] in a picture [p] of the line; its [inks]; the height of its tallest letters in that picture.
     * [drawn]: the same colours as [PreparedImage.inks] has them, in the pixels of the picture that came.
     */
    class Seen(val p: Pixels, val shares: RustNet.Shares, val inks: List<Ink>, val tall: Int, val drawn: List<IntArray> = emptyList())

    val usable: Boolean get() = finder != 0L && closer != 0L

    /**
     * The letters of [own], a picture as it came, enlarged or made smaller as the second look needs it. Null: no letters.
     *
     * [hints]: how its lines may be drawn — colour, height, box, as [PreparedImage.inks], in [own]'s pixels. [known]: the video
     * engine followed the line and they are its own; otherwise they are what closed shapes say of the one picture, and count
     * where the first look bears them out, or sees nothing.
     */
    fun look(own: Pixels, hints: List<IntArray> = emptyList(), known: Boolean = false): Seen? {
        if (!usable || own.w < 32 || own.h < 16) return null
        // the first look: at a width at which a subtitle's letters are 12 to 31 pixels high
        val told = if (known) hints.maxOfOrNull { it[3] } ?: 0 else 0
        var f = if (told > 0) (FIND_WANT / told).coerceIn(LEAST, MOST) else minOf(1f, FIND_W.toFloat() / own.w)
        var small = resized(own, f); var first = RustNet.shares(finder, small.argb, small.w, small.h) ?: return null
        var got = inksOf(small, first, SubtitlePage.scaled(hints, f), known)
        if (!known && got.tall in 1 until FIND_MIN && f < MOST) {
            val g = minOf(MOST, f * FIND_WANT / got.tall)
            val again = resized(own, g); val s = RustNet.shares(finder, again.argb, again.w, again.h)
            val h = s?.let { inksOf(again, it, SubtitlePage.scaled(hints, g), known) }
            if (h != null && h.inks.isNotEmpty()) { f = g; small = again; first = s; got = h }
        }
        if (got.inks.isEmpty()) return null
        // the second, at the size it was taught with
        val tall = if (got.told > 0) got.told / f else maxOf(got.tall / f, tallOf(own, got, f, small.w, small.h))
        if (tall < 4f) return null
        val scale = (WANT / tall).coerceIn(LEAST, MOST).let { s -> minOf(s, Math.sqrt(MOST_PIXELS / (own.w.toDouble() * own.h)).toFloat()) }
        val big = resized(own, scale)
        val sum = RustNet.Shares(ByteArray(big.w * big.h), ByteArray(big.w * big.h), ByteArray(big.w * big.h), big.w, big.h); var any = false
        for (ink in got.inks.take(MOST_INKS)) {
            val s = RustNet.shares(closer, seenBy(big.argb, ink), big.w, big.h) ?: continue
            any = true; most(sum.letters, s.letters); most(sum.marks, s.marks); most(sum.outline, s.outline)
        }
        return if (!any) null else Seen(big, sum, got.inks, Math.round(tall * scale), got.inks.take(MOST_INKS).map { i ->
            intArrayOf(i.letters[0], i.letters[1], i.letters[2], Math.round(tall), Math.round(i.box[0] / f), Math.round(i.box[1] / f), Math.round(i.box[2] / f), Math.round(i.box[3] / f))
        })
    }

    /**
     * How high the tallest letters of [own] are. The first look may see a thin letter in pieces, and a piece says nothing of
     * its letter's height; but the pieces say what colour it is drawn in, and the shapes of that colour they lie on are whole.
     */
    private fun tallOf(own: Pixels, found: Found, f: Float, sw: Int, sh: Int): Float {
        val w = own.w; val h = own.h; val high = IntArray(h + 1); var ink = 0
        for (g in found.inks) {
            val on = seenBy(own.argb, g)
            val mask = IntArray(w * h) { val c = on[it]; if (((c shr 16) and 255) >= HALF && Math.abs(((c shr 8) and 255) - 128) < ASIDE && Math.abs((c and 255) - 128) < ASIDE) 0xFF000000.toInt() else -1 }
            for (q in LetterTrack.components(mask, w, h)) {
                if (q.size < 6) continue
                var y0 = h; var y1 = 0; var x0 = w; var x1 = 0; var hit = 0
                for (i in q) { val y = i / w; val x = i % w; if (y < y0) y0 = y; if (y > y1) y1 = y; if (x < x0) x0 = x; if (x > x1) x1 = x
                    val sx = (x * f).toInt(); val sy = (y * f).toInt(); if (sx < sw && sy < sh && g.on[sy * sw + sx]) hit++ }
                // a shape of the scene in the letters' colour: hardly any of it was taken for letters; or filled, and larger than letters are
                if (hit * 5 < q.size || (y1 - y0 + 1) * 2 > h && q.size * 2 > (y1 - y0 + 1) * (x1 - x0 + 1)) continue
                high[y1 - y0 + 1] += q.size; ink += q.size
            }
        }
        var left = ink / 4; for (t in h downTo 1) { if (high[t] == 0) continue; left -= high[t]; if (left <= 0) return t.toFloat() }
        return 0f
    }

    private fun most(a: ByteArray, b: ByteArray) { for (i in a.indices) if ((b[i].toInt() and 255) > (a[i].toInt() and 255)) a[i] = b[i] }

    /** [tall]: the tallest of the letters found; [told]: of those a hint tells of, where it was taken. */
    private class Found(val inks: List<Ink>, val tall: Int, val told: Int = 0)

    /** The colours the letters found in [p] are drawn in, the most used first (those [known] before all), and the height of the tallest of them. */
    private fun inksOf(p: Pixels, s: RustNet.Shares, hints: List<IntArray>, known: Boolean): Found {
        val w = p.w; val h = p.h; val n = w * h
        val t = IntArray(n) { minOf(255, (s.letters[it].toInt() and 255) + (s.marks[it].toInt() and 255)) }
        class Part(val p: IntArray, val high: Int, val c: IntArray)
        val parts = ArrayList<Part>()
        for (q in LetterTrack.components(IntArray(n) { if (t[it] > 140) 0xFF000000.toInt() else -1 }, w, h)) {
            if (q.size < 12) continue
            var sum = 0L; var y0 = h; var y1 = 0; val at = IntArray(256)
            for (i in q) { sum += t[i]; at[t[i]]++; val y = i / w; if (y < y0) y0 = y; if (y > y1) y1 = y }
            if (sum < 165L * q.size) continue
            // its surest pixels: the upper part of them, or all that are sure enough
            var k = 255; var up = 0; while (k > 0 && up + at[k] < q.size * 4 / 10) { up += at[k]; k-- }
            val least = minOf(235, k); val own = q.filter { t[it] >= least }
            if (own.size < 8) continue
            parts.add(Part(q, y1 - y0 + 1, middle(p.argb, own)))
        }
        if (parts.isEmpty() && hints.isEmpty()) return Found(emptyList(), 0)
        var left = parts.sumOf { it.p.size } / 4; var tall = 0
        for (q in parts.sortedByDescending { it.high }) { tall = q.high; left -= q.p.size; if (left <= 0) break }
        class Group(val c: IntArray, val hint: Boolean = false) { val of = ArrayList<Part>(); val n get() = of.sumOf { it.p.size } }
        val groups = ArrayList<Group>()
        for (q in parts.sortedByDescending { it.p.size }) {
            if (q.p.size * 20 < tall * tall) continue          // dots and marks are drawn as their letters
            val g = groups.firstOrNull { g -> (0..2).all { Math.abs(g.c[it] - q.c[it]) < SAME } } ?: Group(q.c).also { groups.add(it) }
            g.of.add(q)
        }
        var told = 0
        for (q in hints) {
            if (groups.any { g -> (0..2).all { Math.abs(g.c[it] - q[it]) < SAME } && g.n * 3 >= tall * tall }) { told = maxOf(told, q[3]); continue }
            // drawn in a colour the first look found nothing in: where its pixels are, and how much of them that look took for letters
            val at = ArrayList<Int>(); var sum = 0L
            for (y in maxOf(0, q[5] - 1)..minOf(h - 1, q[7] + 1)) for (x in maxOf(0, q[4] - 1)..minOf(w - 1, q[6] + 1)) {
                val c = p.argb[y * w + x]
                if (Math.abs(((c shr 16) and 255) - q[0]) < NEAR && Math.abs(((c shr 8) and 255) - q[1]) < NEAR && Math.abs((c and 255) - q[2]) < NEAR) { at.add(y * w + x); sum += t[y * w + x] }
            }
            if (at.size < 12 || !known && parts.isNotEmpty() && sum < BORNE_OUT * at.size) continue
            told = maxOf(told, q[3])
            groups.add(Group(intArrayOf(q[0], q[1], q[2]), true).also { it.of.add(Part(at.toIntArray(), q[3], it.c)) })
        }
        // a line the video engine followed: its own colours, and what stands on its rows in another
        val rows = if (known) hints.map { intArrayOf(it[5], it[7]) } else emptyList()
        val inks = ArrayList<Ink>()
        for (g in groups.sortedByDescending { if (it.hint && known) Int.MAX_VALUE else it.n }) {
            if (!g.hint && g.n * 3 < tall * tall) continue
            if (rows.isNotEmpty() && !g.hint && g.of.sumOf { q -> q.p.count { i -> rows.any { r -> i / w in r[0]..r[1] } } } * 2 < g.n) continue
            val mine = ByteArray(n); for (q in g.of) for (i in q.p) mine[i] = 1
            val sure = g.of.flatMap { q -> q.p.filter { t[it] > 215 } }.ifEmpty { g.of.flatMap { it.p.toList() } }
            val near = around(mine, w, h, 4)
            var ring = (0 until n).filter { near[it] && (s.outline[it].toInt() and 255) > 150 }
            if (ring.size < 40) ring = (0 until n).filter { near[it] && t[it] < 40 }
            if (ring.size < 10) continue
            val a = if (g.hint) g.c else middle(p.argb, sure); val b = middle(p.argb, ring)
            if ((0..2).sumOf { (a[it] - b[it]) * (a[it] - b[it]) } < 24 * 24) continue
            val at = g.of.flatMap { it.p.asList() }
            inks.add(Ink(a, b, g.n, around(mine, w, h, 1), intArrayOf(at.minOf { it % w }, at.minOf { it / w }, at.maxOf { it % w }, at.maxOf { it / w })))
        }
        return Found(inks, tall, told)
    }

    /**
     * The page of what was [seen]: its letters black on white, their edges as soft as they were seen. A subtitle is one row of
     * letters or a few of like height; what else was taken for letters — a stroke far from them, what was hardly seen — is
     * left out. [lines]: where the video engine knows its lines are (y0, y1 in the seen picture's pixels): nothing beyond them.
     */
    fun page(seen: Seen, lines: List<IntArray> = emptyList()): SubtitlePage.Page? {
        val s = seen.shares; val w = s.w; val h = s.h; val n = w * h; val tall = seen.tall
        if (tall < 8) return null
        val t = IntArray(n) { minOf(255, (s.letters[it].toInt() and 255) + (s.marks[it].toInt() and 255)) }
        class Part(val p: IntArray, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val mark: Boolean) { val high get() = y1 - y0 + 1; val n get() = p.size }
        val parts = ArrayList<Part>()
        for (q in LetterTrack.components(IntArray(n) { if (t[it] >= SURE_PIXEL) 0xFF000000.toInt() else -1 }, w, h)) {
            if (q.size < 6) continue
            var x0 = w; var y0 = h; var x1 = 0; var y1 = 0; var sum = 0L; var marks = 0L
            for (i in q) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; sum += t[i]; marks += s.marks[i].toInt() and 255 }
            if (sum >= SURE_PART.toLong() * q.size) parts.add(Part(q, x0, y0, x1, y1, marks * 100 > sum * 85))
        }
        val big = parts.filter { !it.mark && it.high * 10 >= tall * 3 && it.n * 20 >= tall * tall && it.high * 10 <= tall * 24 }
        class Row(var y0: Int, var y1: Int) { val of = ArrayList<Part>(); val ink get() = of.sumOf { it.n } }
        val rows = ArrayList<Row>()
        for (q in big.sortedByDescending { it.n }) {
            val r = rows.maxByOrNull { minOf(it.y1, q.y1) - maxOf(it.y0, q.y0) }
            if (r != null && (minOf(r.y1, q.y1) - maxOf(r.y0, q.y0) + 1) * 2 >= minOf(q.high, r.y1 - r.y0 + 1)) {
                r.of.add(q); r.y0 = minOf(r.y0, maxOf(q.y0, r.y0 - tall / 4)); r.y1 = maxOf(r.y1, minOf(q.y1, r.y1 + tall / 4))
            } else rows.add(Row(q.y0, q.y1).also { it.of.add(q) })
        }
        val best = rows.maxOfOrNull { it.ink } ?: return null
        val kept = rows.filter { r -> if (lines.isEmpty()) r.ink * 12 >= best || r.ink >= tall * tall else lines.any { q -> (minOf(r.y1, q[1] + tall / 3) - maxOf(r.y0, q[0] - tall / 3)) * 2 >= r.y1 - r.y0 } }
        if (kept.isEmpty()) return null
        val letters = kept.flatMap { it.of }; val on = LinkedHashSet<Part>(letters)
        for (q in parts) if (q !in on && q.high * 10 <= tall * 12 &&
            letters.any { b -> q.x0 <= b.x1 + tall && q.x1 >= b.x0 - tall && q.y0 <= b.y1 + tall / 2 && q.y1 >= b.y0 - tall / 2 }) on.add(q)
        val of = ByteArray(n); val patches = ArrayList<IntArray>(); var ink = 0; var marks = false     // 1: a letter, 2: tashkeel
        for (q in on) { for (i in q.p) of[i] = if (q.mark) 2 else 1; patches.add(intArrayOf(q.x0, q.y0, q.x1, q.y1, q.n)); ink += q.n }
        if (ink * 10 < tall * tall) return null
        val out = IntArray(n) { -1 }; val bare = IntArray(n) { -1 }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; if (t[i] <= PAPER) continue
            var k = of[i].toInt()
            if (k == 0) for (dy in -1..1) for (dx in -1..1) { val u = x + dx; val v = y + dy; if (u in 0 until w && v in 0 until h) { val c = of[v * w + u].toInt(); if (c == 1 || c == 2 && k == 0) k = c } }
            if (k == 0) continue
            val v = Math.round(255 * (1 - (t[i] - PAPER) / (INK - PAPER).toFloat()).coerceIn(0f, 1f))
            val c = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            out[i] = c; if (k == 2) marks = true else bare[i] = c
        }
        return SubtitlePage.Page(out, w, h, tall, patches, if (marks) bare else out)
    }

    /** The middle value of each colour among the pixels [at]. */
    private fun middle(argb: IntArray, at: List<Int>): IntArray = IntArray(3) { k ->
        val hist = IntArray(256); for (i in at) hist[(argb[i] shr (16 - 8 * k)) and 255]++
        var v = 0; var n = 0; while (v < 255 && n + hist[v] <= at.size / 2) { n += hist[v]; v++ }
        v
    }

    /** Every pixel no more than [r] columns and rows from one that is [on]. */
    private fun around(on: ByteArray, w: Int, h: Int, r: Int): BooleanArray {
        val row = BooleanArray(w * h); val out = BooleanArray(w * h)
        for (y in 0 until h) { var last = -1000; for (x in 0 until w) { if (on[y * w + x] != 0.toByte()) last = x; if (x - last <= r) row[y * w + x] = true }
            last = 100000; for (x in w - 1 downTo 0) { if (on[y * w + x] != 0.toByte()) last = x; if (last - x <= r) row[y * w + x] = true } }
        for (x in 0 until w) { var last = -1000; for (y in 0 until h) { if (row[y * w + x]) last = y; if (y - last <= r) out[y * w + x] = true }
            last = 100000; for (y in h - 1 downTo 0) { if (row[y * w + x]) last = y; if (last - y <= r) out[y * w + x] = true } }
        return out
    }

    companion object {
        @JvmField var FIND_W = 720       // the first look's width, for a picture as wide as its video
        @JvmField var FIND_MIN = 11      // letters lower than this are looked for again, this high
        @JvmField var FIND_WANT = 20f
        @JvmField var WANT = 50f         // the second look's letters
        private const val LEAST = 0.4f; private const val MOST = 3f
        private const val MOST_PIXELS = 1_200_000.0
        private const val MOST_INKS = 4
        private const val SAME = 30          // two shapes' colours this near are one
        private const val NEAR = 40; private const val BORNE_OUT = 60    // a hint's pixels: this near its colour, this much of a letter in the mean
        private const val HALF = 128; private const val ASIDE = 40     // half the way from outline to letters, and this near that way: a letter's colour
        // a page's shapes: pixels this much letters, shapes this much in the mean; and the shares drawn white and black
        private const val SURE_PIXEL = 150; private const val SURE_PART = 185
        private const val PAPER = 90; private const val INK = 215

        /** [p] at [f] of its size: enlarged as [SubtitlePage.enlarge], or each pixel the mean of what it covers. */
        internal fun resized(p: Pixels, f: Float): Pixels = when {
            f > 1f -> SubtitlePage.scaled(p, f)
            f < 1f -> SubtitlePage.fitted(p, Math.round(maxOf(p.w, p.h) * f))
            else -> p
        }

        /**
         * A picture by a line's own two colours: red, how far each pixel is on the way from the outline (85) to the letters
         * (170); green and blue, how far off that way (128: not at all), to either side.
         */
        internal fun seenBy(argb: IntArray, ink: Ink): IntArray {
            val d = DoubleArray(3) { (ink.letters[it] - ink.outline[it]).toDouble() }; val n = maxOf(1e-3, Math.sqrt(d.sumOf { it * it }))
            val u = DoubleArray(3) { d[it] / n }
            val a = if (Math.abs(u[0]) < 0.6) doubleArrayOf(1.0, 0.0, 0.0) else doubleArrayOf(0.0, 1.0, 0.0)
            val dot = (0..2).sumOf { a[it] * u[it] }; val v = DoubleArray(3) { a[it] - u[it] * dot }; val m = Math.sqrt(v.sumOf { it * it }); for (i in 0..2) v[i] /= m
            val w = doubleArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
            // each colour's share of each of the three, from a table
            fun table(k: DoubleArray, by: Double) = Array(3) { c -> FloatArray(256) { ((it - ink.outline[c]) * k[c] * by).toFloat() } }
            val x = table(u, 85.0 / n); val y = table(v, 1.0); val z = table(w, 1.0)
            fun clip(q: Float) = if (q < 0f) 0 else if (q > 255f) 255 else (q + 0.5f).toInt()
            return IntArray(argb.size) { i ->
                val c = argb[i]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                (0xFF shl 24) or (clip(x[0][r] + x[1][g] + x[2][b] + 85f) shl 16) or (clip(y[0][r] + y[1][g] + y[2][b] + 128f) shl 8) or clip(z[0][r] + z[1][g] + z[2][b] + 128f)
            }
        }
    }
}
