package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: the subtitle as a printed page — its letters alone, black on white, with smooth edges, enlarged — for a reader
 * of text (Google Lens, Google Vision) to read instead of a frame of a film.
 *
 * The letters are taken from the enlarged picture (at its own size the dots of «ت» and «ي» are two or three pixels and
 * fall away) by what the letters engine learned of the line: the colour it is drawn in, its height, its rows. Everything
 * else is left out, and a letter's edge keeps the share of its colour each pixel has, so it is as smooth as it was drawn.
 *
 * What it is worth is measured in [PageReader].
 */
object SubtitlePage {
    /**
     * A page: its pixels ([w]×[h]), the height of the line's tallest letter, and its patches' boxes (x0, y0, x1, y1 and
     * how many pixels), all in its own pixels. [bare]: the same without the tashkeel (as it is, when it has none).
     * [faint]: the letters' outline is faint or broken in places, so a letter or a dot of them may be missing.
     */
    class Page(
        val argb: IntArray, val w: Int, val h: Int, val tall: Int, val patches: List<IntArray>, val bare: IntArray = argb, val faint: Boolean = false,
        /** 3.0.52: where in the whole page this part of it begins ([cropped]). */
        val x0: Int = 0, val y0: Int = 0
    ) {
        /** The part of the page its letters stand on, and [by] of its letters' height around them. */
        fun cropped(by: Float = 1f): Page {
            if (patches.isEmpty()) return this
            val m = Math.round(tall * by)
            val l = maxOf(0, patches.minOf { it[0] } - m); val t = maxOf(0, patches.minOf { it[1] } - m)
            val r = minOf(w, patches.maxOf { it[2] } + 1 + m); val b = minOf(h, patches.maxOf { it[3] } + 1 + m)
            val cw = r - l; val ch = b - t
            if (cw <= 0 || ch <= 0 || cw == w && ch == h) return this
            fun part(from: IntArray) = IntArray(cw * ch).also { o -> for (y in 0 until ch) System.arraycopy(from, (t + y) * w + l, o, y * cw, cw) }
            val all = part(argb)
            return Page(all, cw, ch, tall, patches.map { intArrayOf(it[0] - l, it[1] - t, it[2] - l, it[3] - t, it[4]) }, if (bare === argb) all else part(bare), faint, x0 + l, y0 + t)
        }
    }

    /** How much a [w]×[h] picture is enlarged: to twice its size, or as far as a reader takes it. */
    fun scale(w: Int, h: Int, most: Int = LensProtocol.MAX_DIMENSION): Float =
        minOf(MOST, most.toFloat() / maxOf(w, h, 1)).let { if (it in 1f..LITTLE) 1f else it }

    /** [p] at [scale] of its size, and [inks] with it. */
    fun scaled(p: Pixels, scale: Float): Pixels {
        val ow = maxOf(1, Math.round(p.w * scale)); val oh = maxOf(1, Math.round(p.h * scale))
        return if (ow == p.w && oh == p.h) p else Pixels(enlarge(p.argb, p.w, p.h, ow, oh), ow, oh)
    }
    fun scaled(inks: List<IntArray>, scale: Float): List<IntArray> =
        inks.map { q -> IntArray(q.size) { if (it < 3) q[it] else Math.round(q[it] * scale) } }

    /** What a reader is shown of a picture: its columns [x0] until [x1] and rows [y0] until [y1], [scale] times as large. */
    class Cut(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val scale: Float)

    /**
     * How much a [w]×[h] picture is enlarged for the letters of its line ([inks]) to be told from the scene: as [scale]
     * says, or, where they stand lower than [SMALL] so, until they do not. A line of a film at 720p or 1080p has dots of two
     * or three pixels: at that size they run together, or fall away. The page may then be larger than a reader takes it;
     * made smaller after ([fitted]), its dots stay.
     */
    fun enough(w: Int, h: Int, inks: List<IntArray>, pixels: Int = MOST_PIXELS): Float {
        val usual = scale(w, h)
        val want = SMALL / (inks.minOfOrNull { it[3] } ?: return usual).coerceAtLeast(1)
        return maxOf(usual, minOf(want, MOST_SMALL, Math.sqrt(pixels.toDouble() / w / h).toFloat()))
    }

    /**
     * How a line of a video is shown, its letters known ([inks]): its picture whole, or, where that has to be [enough] larger
     * than a reader takes it, cut to what it does take — or to the line, where that is wider. A line is centred: it is cut
     * as far to the one side of the middle as to the other, with room for the marks at its ends and a row over and under it.
     */
    fun shown(w: Int, h: Int, inks: List<IntArray>): Cut {
        val s = enough(w, h, inks, Int.MAX_VALUE)
        if (inks.isEmpty() || s <= scale(w, h)) return Cut(0, 0, w, h, s)
        val by = 3 * inks.maxOf { it[3] }
        val half = maxOf(
            inks.maxOf { maxOf(Math.abs(2 * it[4] - w), Math.abs(2 * it[6] - w)) } / 2 + by,
            (LensProtocol.MAX_DIMENSION / s / 2).toInt()
        )
        return Cut(maxOf(0, w / 2 - half), maxOf(0, inks.minOf { it[5] } - by), minOf(w, w / 2 + half), minOf(h, inks.maxOf { it[7] } + 1 + by), s)
    }

    /** [p] cut and enlarged as [c] says, and [inks] with it. */
    fun cut(p: Pixels, c: Cut): Pixels {
        val w = c.x1 - c.x0; val h = c.y1 - c.y0
        val part = if (w == p.w && h == p.h) p else Pixels(IntArray(w * h) { p.argb[(it / w + c.y0) * p.w + c.x0 + it % w] }, w, h)
        return scaled(part, c.scale)
    }
    fun cut(inks: List<IntArray>, c: Cut): List<IntArray> =
        scaled(inks.map { q -> q.copyOf().also { it[4] -= c.x0; it[6] -= c.x0; it[5] -= c.y0; it[7] -= c.y0 } }, c.scale)

    /** [p] as large as a reader takes it: made smaller, each pixel the mean of what it covers, when it is larger. */
    fun fitted(p: Pixels, most: Int = LensProtocol.MAX_DIMENSION): Pixels {
        val f = most.toDouble() / maxOf(p.w, p.h)
        if (f >= 1.0) return p
        val ow = maxOf(1, Math.round(p.w * f).toInt()); val oh = maxOf(1, Math.round(p.h * f).toInt())
        /** For each of [m] places among [n]: the first it covers, and the share (of 4096) of each from there on. */
        fun spans(n: Int, m: Int) = Array(m) { o ->
            val a = o.toDouble() * n / m; val b = (o + 1).toDouble() * n / m
            val i = a.toInt(); val j = minOf(n, Math.ceil(b - 1e-9).toInt())
            IntArray(j - i + 1).also { s ->
                s[0] = i; var left = 4096
                for (k in i until j) { val v = Math.round((minOf(b, k + 1.0) - maxOf(a, k.toDouble())) / (b - a) * 4096).toInt(); s[k - i + 1] = v; left -= v }
                s[(j - i + 1) / 2] += left
            }
        }
        val xs = spans(p.w, ow); val ys = spans(p.h, oh)
        val row = IntArray(ow * p.h * 3)
        for (y in 0 until p.h) for (x in 0 until ow) {
            val s = xs[x]; var r = 0; var g = 0; var b = 0
            for (k in 1 until s.size) { val c = p.argb[y * p.w + s[0] + k - 1]; r += ((c shr 16) and 255) * s[k]; g += ((c shr 8) and 255) * s[k]; b += (c and 255) * s[k] }
            val o = (y * ow + x) * 3; row[o] = r; row[o + 1] = g; row[o + 2] = b
        }
        return Pixels(IntArray(ow * oh) { i ->
            val s = ys[i / ow]; val at = i % ow; var c = 0xFF
            for (q in 0 until 3) {
                var v = 0L
                for (k in 1 until s.size) v += row[((s[0] + k - 1) * ow + at) * 3 + q].toLong() * s[k]
                c = (c shl 8) or clip(((v + (1L shl 23)) shr 24).toInt())
            }
            c
        }, ow, oh)
    }

    /**
     * How the subtitle of a picture alone is drawn, with nothing learned of its video (a folder of pictures): its lines of
     * text by themselves ([LetterTrack.inksIn]). Empty when nothing in it looks like one.
     */
    fun inksIn(p: Pixels): List<IntArray> {
        if (p.w < 32 || p.h < 32) return emptyList()
        val mask = lettersOf(p.argb, p.w, p.h) ?: return emptyList()
        return LetterTrack(p.w, p.h).inksIn(p.argb, mask)
    }

    /** The rows (y0, y1) a page's [letters] (patches) stand in. */
    fun rowsOf(letters: List<IntArray>): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (b in letters.sortedBy { it[1] }) {
            val last = out.lastOrNull()
            if (last != null && b[1] <= last[1]) last[1] = maxOf(last[1], b[3]) else out.add(intArrayOf(b[1], b[3]))
        }
        return out
    }

    /** 3.0.63: the page [a] with what [b], a page of some of its rows — from [top] on, as wide —, has drawn. */
    fun joined(a: Page, b: Page, top: Int): Page {
        fun with(x: IntArray, y: IntArray) = x.copyOf().also { o ->
            for (v in maxOf(0, -top) until minOf(b.h, a.h - top)) for (u in 0 until minOf(a.w, b.w)) { val i = (v + top) * a.w + u; val c = y[v * b.w + u]; if ((c and 255) < (o[i] and 255)) o[i] = c }
        }
        val all = with(a.argb, b.argb)
        return Page(all, a.w, a.h, a.tall, a.patches + b.patches.map { intArrayOf(it[0], it[1] + top, it[2], it[3] + top, it[4]) }, if (a.bare === a.argb && b.bare === b.argb) all else with(a.bare, b.bare), a.faint)
    }

    /** The page [p] at [f] of its size. */
    fun sized(p: Page, f: Float): Page {
        if (f == 1f) return p
        val all = LetterEyes.resized(Pixels(p.argb, p.w, p.h), f)
        return Page(all.argb, all.w, all.h, maxOf(1, Math.round(p.tall * f)), p.patches.map { q -> IntArray(5) { if (it < 4) Math.round(q[it] * f) else Math.round(q[it] * f * f) } },
            if (p.bare === p.argb) all.argb else LetterEyes.resized(Pixels(p.bare, p.w, p.h), f).argb, p.faint)
    }

    /** The two views one above the other, a white band of [GAP] between them: one request reads both. */
    fun stack(page: Page, picture: Pixels): Pixels {
        val w = picture.w; val h = page.h + GAP + picture.h
        val out = IntArray(w * h) { -1 }
        System.arraycopy(page.argb, 0, out, 0, w * page.h)
        System.arraycopy(picture.argb, 0, out, w * (page.h + GAP), w * picture.h)
        return Pixels(out, w, h)
    }

    /**
     * Every closed light shape of a picture, as the letters engine sees them ([ClassicViews.engineLetters]), on any row.
     * [tall]: the line's tallest letter, for a line cut out of its picture ([cut]): that is neither a wide area nor a frame.
     */
    internal fun lettersOf(argb: IntArray, w: Int, h: Int, reach: Int = 1, tall: Int = 0): IntArray? {
        val usual = ClassicViews.tallestIn(w, h)
        return ClassicViews.letters(
            argb, w, h, byColour = false, outline = ClassicViews.LETTERS_OUTLINE, valley = ClassicViews.LETTERS_VALLEY, reach = reach, anyRow = true,
            tallest = if (w >= 3 * h) usual else maxOf(usual, tall * 22 / 10)
        )?.mask
    }

    // ------------------------------------------------------------------ the enlarged picture

    /** [argb] drawn at [ow]×[oh], smooth (cubic, as OpenCV's INTER_CUBIC). */
    fun enlarge(argb: IntArray, w: Int, h: Int, ow: Int, oh: Int): IntArray {
        if (ow == w && oh == h) return argb
        fun taps(n: Int, m: Int): Pair<IntArray, IntArray> {
            val at = IntArray(m * 4); val by = IntArray(m * 4)
            val a = -0.75f
            for (o in 0 until m) {
                val s = (o + 0.5f) * n / m - 0.5f
                val i = Math.floor(s.toDouble()).toInt(); val t = s - i
                val w0 = ((a * (t + 1) - 5 * a) * (t + 1) + 8 * a) * (t + 1) - 4 * a
                val w1 = ((a + 2) * t - (a + 3)) * t * t + 1
                val u = 1 - t
                val w2 = ((a + 2) * u - (a + 3)) * u * u + 1
                val k = intArrayOf(Math.round(w0 * 2048), Math.round(w1 * 2048), Math.round(w2 * 2048), 0)
                k[3] = 2048 - k[0] - k[1] - k[2]
                for (q in 0 until 4) { at[o * 4 + q] = (i - 1 + q).coerceIn(0, n - 1); by[o * 4 + q] = k[q] }
            }
            return at to by
        }
        val (xa, xb) = taps(w, ow)
        val (ya, yb) = taps(h, oh)
        val r = IntArray(ow * h); val g = IntArray(ow * h); val b = IntArray(ow * h)
        for (y in 0 until h) {
            val row = y * w; val o = y * ow
            for (x in 0 until ow) {
                var rr = 0; var gg = 0; var bb = 0
                for (q in x * 4 until x * 4 + 4) {
                    val c = argb[row + xa[q]]; val k = xb[q]
                    rr += ((c shr 16) and 255) * k; gg += ((c shr 8) and 255) * k; bb += (c and 255) * k
                }
                r[o + x] = rr; g[o + x] = gg; b[o + x] = bb
            }
        }
        val out = IntArray(ow * oh)
        val half = 1 shl 21
        for (y in 0 until oh) {
            val i0 = ya[y * 4] * ow; val i1 = ya[y * 4 + 1] * ow; val i2 = ya[y * 4 + 2] * ow; val i3 = ya[y * 4 + 3] * ow
            val k0 = yb[y * 4]; val k1 = yb[y * 4 + 1]; val k2 = yb[y * 4 + 2]; val k3 = yb[y * 4 + 3]
            val o = y * ow
            for (x in 0 until ow) {
                val rr = (r[i0 + x] * k0 + r[i1 + x] * k1 + r[i2 + x] * k2 + r[i3 + x] * k3 + half) shr 22
                val gg = (g[i0 + x] * k0 + g[i1 + x] * k1 + g[i2 + x] * k2 + g[i3 + x] * k3 + half) shr 22
                val bb = (b[i0 + x] * k0 + b[i1 + x] * k1 + b[i2 + x] * k2 + b[i3 + x] * k3 + half) shr 22
                out[o + x] = (0xFF shl 24) or (clip(rr) shl 16) or (clip(gg) shl 8) or clip(bb)
            }
        }
        return out
    }

    private fun clip(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v

    // ------------------------------------------------------------------ the page

    /**
     * The page of [argb] ([w]×[h], enlarged already): the letters drawn as one of [inks] — r, g, b, the height of the
     * line's tallest letter and its box, in these pixels ([LetterTrack.Line.inks], enlarged alike). Null when there are none.
     */
    fun draw(argb: IntArray, w: Int, h: Int, inks: List<IntArray>): Page? {
        if (inks.isEmpty()) return null
        return drawn(argb, w, h, joined(inks))
    }

    /** [inks] with those of one row (a line of which the engine saw two ends, and not its middle) made one. */
    private fun joined(inks: List<IntArray>): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (q in inks) {
            val o = out.firstOrNull { o ->
                (0..2).all { Math.abs(o[it] - q[it]) <= 24 } && minOf(o[3], q[3]) * 10 >= maxOf(o[3], q[3]) * 7 &&
                    (minOf(o[7], q[7]) - maxOf(o[5], q[5])) * 10 >= (minOf(o[7] - o[5], q[7] - q[5])) * 6
            }
            if (o == null) out.add(q.copyOf())
            else { o[3] = maxOf(o[3], q[3]); o[4] = minOf(o[4], q[4]); o[5] = minOf(o[5], q[5]); o[6] = maxOf(o[6], q[6]); o[7] = maxOf(o[7], q[7]) }
        }
        return out
    }

    private fun drawn(argb: IntArray, w: Int, h: Int, inks: List<IntArray>): Page? {
        class Piece(val p: IntArray, val t: IntArray, val k: Int, val found: Boolean = false)
        val most = inks.maxOf { it[3] }
        fun big(x: Piece) = x.p.size * 5 >= inks[x.k][3] * inks[x.k][3]
        /** The ink patch [p] is drawn in, or -1: its rows, its height and its colour say. [soft]: thin letters ([SOFT]). */
        fun inkOf(p: IntArray, t: IntArray, soft: Boolean, anyHeight: Boolean = false): Int {
            val y0 = t[7]; val y1 = t[9]
            var best = -1; var bd = Int.MAX_VALUE
            for ((k, q) in inks.withIndex()) {
                val tall = q[3]
                if (y1 + 1 < q[5] - tall / 2 || y0 > q[7] + tall / 2 || (!anyHeight && (y1 - y0 + 1) * 10 > tall * 22)) continue
                val d = maxOf(Math.abs(t[0] - q[0]), Math.abs(t[1] - q[1]), Math.abs(t[2] - q[2]))
                // a letter is as its line; a small mark is mostly edge
                val most = if (p.size * 5 >= tall * tall) 22 else if (p.size * 20 >= tall * tall) 34 else 60
                if ((d <= most || soft && shaded(t, q)) && d < bd) { bd = d; best = k }
            }
            return best
        }
        fun letter(x: Piece) = x.k >= 0 && x.p.size * 20 >= inks[x.k][3] * inks[x.k][3]
        /** Every shape seen across outlines [reach] times as wide, with its traits. */
        class Shapes(val reach: Int) {
            val mask = lettersOf(argb, w, h, reach, most) ?: IntArray(w * h) { -1 }
            val all = LetterTrack.components(mask, w, h).map { it to LetterTrack.traitsOf(it, argb, w) }
        }
        /** What is seen of the lines among them: their letters, what stands too high for one, the rest. */
        class Look(s: Shapes, soft: Boolean) {
            val reach = s.reach
            val mask = s.mask
            val taken = ArrayList<Piece>()
            val left = ArrayList<Piece>()
            val small = ArrayList<Piece>()
            init {
                for ((p, t) in s.all) {
                    val k = inkOf(p, t, soft)
                    if (k >= 0) { taken.add(Piece(p, t, k)); continue }
                    val o = inkOf(p, t, soft, anyHeight = true)
                    if (o >= 0) left.add(Piece(p, t, o)) else small.add(Piece(p, t, -1))
                }
            }
            /** How much the large letters' brightness spreads (in tenths), the middle one of them; 0 with fewer than [n]. */
            fun spread(n: Int): Int = taken.filter { big(it) }.map { it.t[3] }.sorted().let { if (it.size < n) 0 else it[it.size / 2] }
            val bare: Int = inks.indices.sumOf { k -> holesOf(taken.filter { it.k == k }.map { it.t }, inks[k]).sumOf { it[1] - it[0] + 1 } }
        }
        // the enlarged picture as it is first; when it shows well less of the lines than a look across wider outlines (thin
        // letters, their outline faint on one side), the narrowest that shows them
        val wide = inks.sumOf { maxOf(0, it[6] - it[4] + 1) }
        val first = Shapes(1)
        var look = Look(first, soft = false)
        val soft = if (look.spread(3) > 0) look.spread(3) >= SOFT else Look(first, soft = true).spread(1) >= SOFT
        if (soft) look = Look(first, soft = true)
        if (look.bare * 100 > wide * 12) {
            val all = listOf(look, Look(Shapes(2), soft), Look(Shapes(3), soft))
            val least = all.minOf { it.bare }
            look = all.first { (it.bare - least) * 100 <= wide * 8 }
            // a letter's dots are thinner than a wide outline: they are seen across the narrow ones
            for (narrow in all) if (narrow.reach < look.reach) {
                val on = BooleanArray(w * h); for (x in look.taken) for (i in x.p) on[i] = true
                fun new(x: Piece) = !letter(x) && x.p.none { on[it] }
                look.taken.addAll(narrow.taken.filter { d -> new(d) && look.taken.any { it.k == d.k && letter(it) && it.t[8] >= d.t[6] && it.t[6] <= d.t[8] } })
                look.small.addAll(narrow.small.filter { x -> x.p.none { on[it] } })
            }
        }
        val mask = look.mask; val taken = look.taken; val left = look.left; val small = look.small
        // the scene's own white (a shirt, a wall) run into a letter: what is thicker than the line's pen is cut away
        for (k in inks.indices) {
            val pen = taken.filter { it.k == k && big(it) }.map { it.t[4] }.sorted().let { if (it.size < 3) 0 else it[it.size / 2] }
            if (pen == 0) continue
            for (x in taken.filter { it.k == k } + left.filter { it.k == k }) {
                if (x.t[4] * 10 <= pen * 17 || x.t[4] < pen + 3) { if (x in left) left.remove(x); continue }
                taken.remove(x); left.remove(x)
                for (c in thinParts(x.p, x.t, w, h, (pen * 13 + 9) / 10)) {
                    if (c.size * 20 < inks[k][3] * inks[k][3]) continue
                    val t = LetterTrack.traitsOf(c, argb, w)
                    if (inkOf(c, t, soft) == k) taken.add(Piece(c, t, k))
                }
            }
        }
        val of = IntArray(w * h) { -1 }       // which piece a pixel is of, then whose ink; or -1
        for ((n, x) in taken.withIndex()) for (i in x.p) of[i] = n
        // a letter whose outline is too faint to close it here leaves a hole in its line: it is looked for again there
        // across a wider outline, as the engine saw it at the picture's own size, and wider still where that shows none
        for (reach in look.reach + 1..3) {
            val holes = inks.indices.map { k -> holesOf(taken.filter { it.k == k }.map { it.t }, inks[k]) }
            if (holes.all { it.isEmpty() }) break
            val further = lettersOf(argb, w, h, reach, most) ?: continue
            val more = ArrayList<Piece>()
            for (p in LetterTrack.components(further, w, h)) {
                if (p.any { of[it] >= 0 }) continue
                val t = LetterTrack.traitsOf(p, argb, w)
                val k = inkOf(p, t, soft); if (k < 0) continue
                val q = inks[k]; val by = q[3] / 6
                if (t[7] < q[5] - q[3] / 8 || t[9] > q[7] + q[3] / 8 || holes[k].none { t[6] >= it[0] - by && t[8] <= it[1] + by }) continue
                more.add(Piece(p, t, k, found = true))
            }
            // the letters, and the dots that are over or under one of them
            val seen = (taken + more).filter { letter(it) }
            for (x in more) if (letter(x) || seen.any { it.k == x.k && x.t[8] >= it.t[6] && x.t[6] <= it.t[8] }) {
                for (i in x.p) of[i] = taken.size
                taken.add(x)
            }
        }
        // a stroke of the scene in the letters' colour (a stripe of a dress, a light on hair) has something else around it:
        // the line's outline runs along a letter's whole edge
        val patches = ArrayList<IntArray>()
        var ink = 0
        var mark: BooleanArray? = null       // the pixels of the tashkeel
        var faint = false
        for (k in inks.indices) {
            val own = taken.indices.filter { taken[it].k == k }; val t2 = inks[k][3] * inks[k][3]
            val bigs = own.filter { big(taken[it]) }
            val dark = ringDark(argb, w, h, mask, of, bigs.map { taken[it].p })
            val along = HashMap<Int, IntArray>()
            if (dark != null) for (n in own) if (taken[n].p.size * 20 >= t2) along[n] = alongOutline(argb, w, h, of, taken[n].p, n, dark)
            fun usually(s: Int) = bigs.filter { !taken[it].found }.map { along[it]?.get(s) ?: 0 }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
            val usual = usually(0); val usualNear = usually(1)
            val thin = look.reach > 1 || bigs.isNotEmpty() && usual < 95
            if (thin) faint = true
            // dots of two or three pixels of the video come short of their line's colour: in a line of such dots a darker one,
            // or a hamza close upon its letter, is no less a part of it
            val on = own.map { taken[it] }.filter { big(it) || letter(it) && tallEnough(it.t, inks[k]) }.map { it.p }
            fun dot(x: Piece) = dark != null && isDot(x.t, inks[k], dark, on, w)
            val shades = (own.map { taken[it] }.filter { !big(it) } + small).filter { dot(it) }.map { shadeOf(it.t, inks[k], dark!!) }.sorted()
            val pale = shades.size >= 2 && shades[shades.size / 2] < PALE
            for (n in own) {
                val x = taken[n]
                val a = along[n]
                val spared = pale && a != null && a[0] >= 50 && !big(x) && dot(x)
                if (a != null && !spared && (usual >= 95 && a[0] < ALONG && a[1] < NEARLY || x.found && (a[0] < minOf(88, usual - 12) || a[1] < minOf(95, usualNear - 14)))) { for (i in x.p) of[i] = -1; continue }
                patches.add(intArrayOf(x.t[6], x.t[7], x.t[8], x.t[9], x.p.size)); ink += x.p.size
            }
            // the tashkeel: strokes so thin that they are half the outline's colour, right over or under a letter; then the
            // second stroke of a tanween, over or under the first
            if (dark != null) {
                val kept = own.filter { of[taken[it].p[0]] == it }.map { taken[it].t }
                val letters = kept.filter { it[5] * 5 >= t2 || it[5] * 20 >= t2 && tallEnough(it, inks[k]) }
                val marks = ArrayList<IntArray>()
                if (pale) for (x in small) if (of[x.p[0]] < 0 && dot(x)) {
                    for (i in x.p) of[i] = taken.size
                    taken.add(Piece(x.p, x.t, k)); patches.add(intArrayOf(x.t[6], x.t[7], x.t[8], x.t[9], x.p.size)); ink += x.p.size
                }
                for (round in 0..1) for (x in small) {
                    if (of[x.p[0]] >= 0 || !isMark(x.t, inks[k], dark, if (round == 0) letters else marks, if (round == 0) 45 else 17, kept)) continue
                    // a dot of a thin letter is as faint, and round: it is no tashkeel
                    val dot = thin && x.p.size * 100 >= (x.t[8] - x.t[6] + 1) * (x.t[9] - x.t[7] + 1) * 58
                    val m = if (dot) null else mark ?: BooleanArray(w * h).also { mark = it }
                    for (i in x.p) { of[i] = taken.size; m?.set(i, true) }
                    taken.add(Piece(x.p, x.t, k)); marks.add(x.t)
                    patches.add(intArrayOf(x.t[6], x.t[7], x.t[8], x.t[9], x.p.size)); ink += x.p.size
                }
            }
        }
        for (i in of.indices) if (of[i] >= 0) of[i] = taken[of[i]].k
        if (patches.isEmpty()) return null
        val tall = inks.maxOf { it[3] }
        if (ink * 10 < tall * tall) return null
        // the letters' edge: a pixel around them, and the outline: the darker part of what lies right around that
        val near = IntArray(w * h) { -1 }
        val m = mark
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (of[i] >= 0) continue
            var letter = false
            for (dy in -1..1) for (dx in -1..1) {
                val a = x + dx; val b = y + dy
                if (a < 0 || b < 0 || a >= w || b >= h) continue
                val j = b * w + a; val k = of[j]; if (k >= 0) { near[i] = k; if (m == null || !m[j]) letter = true }
            }
            if (m != null && near[i] >= 0 && !letter) m[i] = true
        }
        val dark = Array(inks.size) { IntArray(3) }
        for (k in inks.indices) dark[k] = outlineOf(argb, w, h, of, near, k)
        val out = IntArray(w * h) { -1 }
        for (i in 0 until w * h) {
            val k = if (of[i] >= 0) of[i] else near[i]
            if (k < 0) continue
            val c = argb[i]; val q = inks[k]; val d = dark[k]
            var num = 0; var den = 0
            for (s in 0 until 3) {
                val v = (c shr (16 - 8 * s)) and 255
                num += (v - d[s]) * (q[s] - d[s]); den += (q[s] - d[s]) * (q[s] - d[s])
            }
            val share = ((num.toFloat() / maxOf(den, 1) - 0.08f) / 0.80f).coerceIn(0f, 1f)
            val v = Math.round(255 * (1 - share))
            out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Page(out, w, h, tall, patches, if (m == null) out else IntArray(w * h) { if (m[it]) -1 else out[it] }, faint)
    }

    /**
     * Whether a patch (its traits [t]) is of the colour [ink] in a darker shade: a stroke thinner than two pixels of the
     * video never comes to its line's colour, only near it, on the way from its dark outline.
     */
    private fun shaded(t: IntArray, ink: IntArray): Boolean {
        var num = 0; var den = 0
        for (s in 0 until 3) { num += t[s] * ink[s]; den += ink[s] * ink[s] }
        return den > 0 && num * 100L >= den * 72L && num <= den && (0 until 3).all { Math.abs(t[it] - (ink[it].toLong() * num / den).toInt()) <= 14 }
    }

    /**
     * The holes in a line ([ink]: its box): stretches of its width, wider than most spaces, with none of its letters among
     * its patches ([ts]) in them, nor dots in a row at its foot («…»).
     */
    private fun holesOf(ts: List<IntArray>, ink: IntArray): List<IntArray> {
        val x0 = ink[4]; val x1 = ink[6]; val tall = ink[3]; if (x1 <= x0) return emptyList()
        val on = BooleanArray(x1 - x0 + 1)
        fun cover(a: Int, b: Int) { for (x in maxOf(x0, a)..minOf(x1, b)) on[x - x0] = true }
        val (letters, small) = ts.partition { it[5] * 20 >= tall * tall }
        for (b in letters) cover(b[6], b[8])
        val low = small.filter { (it[7] + it[9]) / 2 >= ink[5] + (ink[7] - ink[5]) * 55 / 100 }.sortedBy { it[6] }
        for ((a, b) in low.zipWithNext()) if (Math.abs(a[7] + a[9] - b[7] - b[9]) <= tall / 4 && b[6] - a[8] <= tall / 2) cover(a[6], b[8])
        val out = ArrayList<IntArray>(); var from = -1
        for (x in 0..on.size) {
            if (x < on.size && !on[x]) { if (from < 0) from = x } else if (from >= 0) { if ((x - from) * 10 >= tall * 6) out.add(intArrayOf(x0 + from, x0 + x - 1)); from = -1 }
        }
        return out
    }

    /** Patch [p] (its traits [t]) without what is thicker than a pen of [most]: the parts left, each by itself. */
    private fun thinParts(p: IntArray, t: IntArray, w: Int, h: Int, most: Int): List<IntArray> {
        val x0 = t[6]; val y0 = t[7]; val bw = t[8] - x0 + 3; val bh = t[9] - y0 + 3
        val d = IntArray(bw * bh)
        for (i in p) d[(i / w - y0 + 1) * bw + (i % w - x0 + 1)] = FAR
        fun spread() {
            for (y in 1 until bh - 1) for (x in 1 until bw - 1) { val k = y * bw + x; if (d[k] != 0) d[k] = minOf(d[k], d[k - 1] + 1, d[k - bw] + 1) }
            for (y in bh - 2 downTo 1) for (x in bw - 2 downTo 1) { val k = y * bw + x; if (d[k] != 0) d[k] = minOf(d[k], d[k + 1] + 1, d[k + bw] + 1) }
        }
        spread()
        // from the thick core back out, as far as it is thick and two pixels more
        val e = IntArray(bw * bh) { if (d[it] > most) 0 else FAR }
        for (y in 1 until bh - 1) for (x in 1 until bw - 1) { val k = y * bw + x; e[k] = minOf(e[k], e[k - 1] + 1, e[k - bw] + 1) }
        for (y in bh - 2 downTo 1) for (x in bw - 2 downTo 1) { val k = y * bw + x; e[k] = minOf(e[k], e[k + 1] + 1, e[k + bw] + 1) }
        val keep = IntArray(bw * bh) { if (d[it] > 0 && e[it] > most + 2) 0xFF000000.toInt() else -1 }
        return LetterTrack.components(keep, bw, bh).map { c -> IntArray(c.size) { (c[it] / bw + y0 - 1) * w + (c[it] % bw + x0 - 1) } }
    }

    /**
     * A mark of tashkeel (its traits [t]) of a line drawn in [ink] with the outline [dark]: small, over or under one of its
     * [letters] (no further than [near] percent of the tallest's height) with nothing else of the line ([all]) beyond it —
     * what lies between a letter and its dots is the scene — and of a colour between the two: its strokes are thinner than
     * a pixel of the video is wide.
     */
    private fun isMark(t: IntArray, ink: IntArray, dark: IntArray, letters: List<IntArray>, near: Int, all: List<IntArray>): Boolean {
        val tall = ink[3]; val mw = t[8] - t[6] + 1; val mh = t[9] - t[7] + 1
        if (mh * 100 > tall * 35 || mw * 10 > tall * 6 || t[5] * 120 < tall * tall) return false
        if (shadeOf(t, ink, dark) < 50) return false
        val mid = (t[6] + t[8]) / 2
        val over = all.none { it[6] <= mid && it[8] >= mid && it[7] < t[7] }
        val under = all.none { it[6] <= mid && it[8] >= mid && it[9] > t[9] }
        return letters.any { b ->
            mid >= b[6] - tall / 8 && mid <= b[8] + tall / 8 &&
                (over && t[9] < b[7] + tall / 8 && (b[7] - t[9]) * 100 <= tall * near || under && t[7] > b[9] - tall / 8 && (t[7] - b[9]) * 100 <= tall * near)
        }
    }

    /** Whether a patch (its traits [t]) stands as high as a letter of the line [ink] does — an alef is thin, but tall. */
    private fun tallEnough(t: IntArray, ink: IntArray) = (t[9] - t[7] + 1) * 10 >= ink[3] * 4

    /**
     * A dot, a pair of them run together or a hamza (its traits [t]) of a line drawn in [ink] with the outline [dark]: round —
     * no stroke —, most of the way from the one colour to the other (the tashkeel and what the scene has there are mostly
     * darker), and right over or under one of its [letters] (their pixels, [w] to a row).
     */
    private fun isDot(t: IntArray, ink: IntArray, dark: IntArray, letters: List<IntArray>, w: Int): Boolean {
        val tall = ink[3]; val mw = t[8] - t[6] + 1; val mh = t[9] - t[7] + 1
        if (mh * 100 > tall * 45 || mw * 10 > tall * 6 || t[5] * 200 < tall * tall || t[5] * 100 < mw * mh * 55 || shadeOf(t, ink, dark) < 70) return false
        return letters.any { p ->
            var up = Int.MAX_VALUE; var down = -1     // the letter's rows over and under it, in its own columns
            for (i in p) { val x = i % w; if (x >= t[6] - 1 && x <= t[8] + 1) { val y = i / w; if (y < up) up = y; if (y > down) down = y } }
            down >= 0 && (up > t[9] && (up - t[9]) * 100 <= tall * 45 || down < t[7] && (t[7] - down) * 100 <= tall * 45)
        }
    }

    /** How far a patch's colour (its traits [t]) is on the way from the outline [dark] to the [ink], in percent; -1 off that way. */
    private fun shadeOf(t: IntArray, ink: IntArray, dark: IntArray): Int {
        var num = 0; var den = 0
        for (s in 0 until 3) { num += (t[s] - dark[s]) * (ink[s] - dark[s]); den += (ink[s] - dark[s]) * (ink[s] - dark[s]) }
        if (den == 0 || (0 until 3).any { Math.abs(t[it] - dark[it] - (ink[it] - dark[it]).toLong() * num / den) > 14 }) return -1
        return Math.floorDiv(num * 100L, den.toLong()).toInt()
    }

    /** The outline of a line's big [letters]: the mean of the darker 30 % of what lies within three pixels of them. */
    private fun ringDark(argb: IntArray, w: Int, h: Int, mask: IntArray, of: IntArray, letters: List<IntArray>): IntArray? {
        val seen = BooleanArray(w * h); val at = ArrayList<Int>()
        for (p in letters) for (v in p) {
            val vx = v % w; val vy = v / w
            for (y in maxOf(0, vy - 3)..minOf(h - 1, vy + 3)) for (x in maxOf(0, vx - 3)..minOf(w - 1, vx + 3)) {
                val u = y * w + x
                if (seen[u] || of[u] >= 0 || mask[u] != -1) continue
                seen[u] = true; at.add(u)
            }
        }
        if (at.isEmpty()) return null
        val hist = IntArray(766); for (i in at) hist[sum(argb[i])]++
        var most = 0; var n = 0
        while (most < 765 && n + hist[most] < at.size * 3 / 10) { n += hist[most]; most++ }
        var r = 0L; var g = 0L; var b = 0L; var m = 0
        for (i in at) { val c = argb[i]; if (sum(c) > most) continue; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; m++ }
        return intArrayOf((r / m).toInt(), (g / m).toInt(), (b / m).toInt())
    }

    /** How much of patch [n]'s edge (percent) has the outline [dark] within three pixels: as it is, and nearly so. */
    private fun alongOutline(argb: IntArray, w: Int, h: Int, of: IntArray, p: IntArray, n: Int, dark: IntArray): IntArray {
        var edge = 0; var near = 0; var nearly = 0
        for (v in p) {
            val vx = v % w; val vy = v / w
            if (vx > 0 && of[v - 1] == n && vx < w - 1 && of[v + 1] == n && vy > 0 && of[v - w] == n && vy < h - 1 && of[v + w] == n) continue
            edge++
            var d = 999
            for (y in maxOf(0, vy - 3)..minOf(h - 1, vy + 3)) for (x in maxOf(0, vx - 3)..minOf(w - 1, vx + 3)) {
                val u = y * w + x; if (of[u] == n) continue
                val c = argb[u]
                val e = maxOf(Math.abs(((c shr 16) and 255) - dark[0]), Math.abs(((c shr 8) and 255) - dark[1]), Math.abs((c and 255) - dark[2]))
                if (e < d) d = e
            }
            if (d <= 30) near++; if (d <= 45) nearly++
        }
        return intArrayOf(near * 100 / maxOf(1, edge), nearly * 100 / maxOf(1, edge))
    }

    /** The colour of ink [k]'s outline: the mean of the darker 40 % of the pixels one and two away from its letters. */
    private fun outlineOf(argb: IntArray, w: Int, h: Int, of: IntArray, near: IntArray, k: Int): IntArray {
        val hist = IntArray(766)
        val at = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (of[i] >= 0) continue
            var hit = near[i] == k
            if (!hit && near[i] < 0) {
                for (dy in -1..1) for (dx in -1..1) {
                    val a = x + dx; val b = y + dy
                    if (a in 0 until w && b in 0 until h && near[b * w + a] == k) hit = true
                }
            }
            if (!hit) continue
            at.add(i); hist[sum(argb[i])]++
        }
        if (at.isEmpty()) return intArrayOf(0, 0, 0)
        var most = 0; var n = 0
        while (most < 765 && n + hist[most] < at.size * 4 / 10) { n += hist[most]; most++ }
        var r = 0L; var g = 0L; var b = 0L; var m = 0
        for (i in at) { val c = argb[i]; if (sum(c) > most) continue; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; m++ }
        return intArrayOf((r / m).toInt(), (g / m).toInt(), (b / m).toInt())
    }
    private fun sum(c: Int) = ((c shr 16) and 255) + ((c shr 8) and 255) + (c and 255)

    // ------------------------------------------------------------------ «آ» and «أ»

    /**
     * «آ» and «أ» by the mark over them. A reader knows «أكلها» better than «آكلها» and writes the one for the other; on
     * the page the two marks cannot be mistaken: a madda is about twice as wide as it is high, or more, a hamza narrower
     * than it is high (531 of the one and 25 of the other measured in two episodes: 0.7 to 0.9, and 1.9 to 4).
     * [r]: what was read of [p], as fractions of a view [viewH] high with the page at its top. Only an alef that begins a word, or comes after its «و» or
     * «ف», drawn apart from every other letter and with one clear mark right over it, is changed.
     */
    fun alefs(r: LensProtocol.Result, p: Page, viewH: Int = p.h): LensProtocol.Result {
        val t = p.tall
        val bars = p.patches.filter { b -> val bh = b[3] - b[1] + 1; bh * 2 >= t && (b[2] - b[0] + 1) * 100 <= bh * 62 }
        if (bars.isEmpty()) return r
        val small = p.patches.filter { b -> (b[3] - b[1] + 1) * 100 <= t * 35 && (b[2] - b[0] + 1) * 10 <= t * 7 && b[4] >= 4 }
        /** 1: a madda over [b], -1: a hamza, 0: neither or not sure. */
        fun markOver(b: IntArray): Int {
            val mid = (b[0] + b[2]) / 2f
            val over = small.filter { m ->
                val c = (m[0] + m[2]) / 2f
                m[3] <= b[1] + t * 12 / 100 && m[3] >= b[1] - t * 22 / 100 && c >= mid - t * 35 / 100f && c <= b[2] + t * 25 / 100f
            }
            val m = over.singleOrNull() ?: return 0
            val mw = m[2] - m[0] + 1; val mh = m[3] - m[1] + 1
            return if (mw * 10 >= mh * 16) 1 else if (mw * 10 <= mh * 12) -1 else 0
        }
        var changed = false
        fun fixed(x: LensProtocol.Word): LensProtocol.Word {
            val b = x.box ?: return x
            val at = x.text.indexOfFirst { ClassicViews.isArabicLetter(it) }
            if (at < 0) return x
            val k = if (x.text[at] in "وف" && x.text.getOrNull(at + 1)?.let { it in "أآ" } == true) at + 1 else at
            val c = x.text[k]
            if (c != 'أ' && c != 'آ') return x
            val x0 = (b.cx - b.w / 2) * p.w; val x1 = (b.cx + b.w / 2) * p.w
            val y0 = (b.cy - b.h / 2) * viewH; val y1 = (b.cy + b.h / 2) * viewH
            val bar = bars.filter { q ->
                val mx = (q[0] + q[2]) / 2f; val my = (q[1] + q[3]) / 2f
                mx >= x0 - 4 && mx <= x1 + 4 && my >= y0 - t * 0.3f && my <= y1 + t * 0.1f
            }.maxByOrNull { it[0] + it[2] } ?: return x
            // the word's first letter: at its right end
            if ((bar[0] + bar[2]) / 2f < x1 - t * (if (k > at) 1.05f else 0.45f)) return x
            val now = when (markOver(bar)) { 1 -> 'آ'; -1 -> 'أ'; else -> return x }
            if (now == c) return x
            changed = true
            return x.copy(text = x.text.substring(0, k) + now + x.text.substring(k + 1))
        }
        val ps = r.paragraphs.map { pg ->
            pg.copy(lines = pg.lines.map { l ->
                val ws = l.words.map { fixed(it) }
                if (ws.indices.all { ws[it] === l.words[it] }) l
                else l.copy(text = ws.joinToString("") { it.text + it.sep }.trim(), words = ws)
            })
        }
        return if (changed) r.copy(paragraphs = ps) else r
    }

    // ------------------------------------------------------------------ dialogue dashes

    /**
     * A dialogue in which only some of the lines were read with their dash: the others get theirs where the page has one
     * drawn — at the right end of the line a short bar by itself, half-way up its letters. [r]: what was read of [p], as
     * fractions of a view [viewH] high with the page at its top.
     */
    fun dashes(r: LensProtocol.Result, p: Page, viewH: Int = p.h): LensProtocol.Result {
        val all = r.paragraphs.flatMap { it.lines }
        if (!ClassicShape.dashMissing(all.joinToString("\n") { it.text })) return r
        val dash = all.first { ClassicShape.startsWithDash(it.text) }.text.trim().first()
        val t = p.tall
        fun drawn(l: LensProtocol.Line): Boolean {
            val b = l.box ?: return false
            val right = (b.cx + b.w / 2) * p.w; val y0 = (b.cy - b.h / 2) * viewH; val y1 = (b.cy + b.h / 2) * viewH
            val row = p.patches.filter { val c = (it[1] + it[3]) / 2f; c >= y0 && c <= y1 && it[4] >= 8 && it[0] <= right + 2 * t }
            val d = row.maxByOrNull { it[2] } ?: return false
            val next = row.filter { it !== d }.maxOfOrNull { it[2] } ?: return false
            val dw = d[2] - d[0] + 1; val dh = d[3] - d[1] + 1; val c = (d[1] + d[3]) / 2f
            // read already, as a line of its own beside this one
            if (all.any { o -> ClassicShape.startsWithDash(o.text) && o.box?.let { q -> Math.abs(q.cy * viewH - c) <= t / 2f && (q.cx + q.w / 2) * p.w >= d[0] && (q.cx - q.w / 2) * p.w <= d[2] } == true }) return false
            return dw * 10 >= dh * 16 && dh * 100 <= t * 30 && dw * 100 >= t * 15 && dw * 100 <= t * 90 && (d[0] - next) * 100 >= t * 6 &&
                d[2] >= right - 1.2f * t && d[0] <= right + 1.2f * t && c >= y0 + (y1 - y0) * 0.25f && c <= y0 + (y1 - y0) * 0.8f
        }
        return r.copy(paragraphs = r.paragraphs.map { pg ->
            pg.copy(lines = pg.lines.map { l ->
                if (ClassicViews.arabicLetters(l.text) < 2 || ClassicShape.startsWithDash(l.text) || !drawn(l)) l
                else l.copy(text = "$dash ${l.text.trim()}", words = l.words.mapIndexed { i, w -> if (i == 0) w.copy(text = "$dash ${w.text}") else w })
            })
        })
    }

    // ------------------------------------------------------------------ «!» at a line's end

    /**
     * A line whose reading ends without the mark of exclamation its page has drawn: past its last word, by itself, a bar as
     * high as a letter with a dot right under it. No letter is drawn so, and a reader passes over one in ten of them.
     * [r]: what was read of [p], as fractions of a view [viewH] high with the page at its top.
     */
    fun cries(r: LensProtocol.Result, p: Page, viewH: Int = p.h): LensProtocol.Result {
        val t = p.tall
        fun drawn(l: LensProtocol.Line): Boolean {
            val b = l.box ?: return false
            val left = (b.cx - b.w / 2) * p.w; val y0 = (b.cy - b.h / 2) * viewH; val y1 = (b.cy + b.h / 2) * viewH
            val row = p.patches.filter { it[3] >= y0 - t * 0.2f && it[1] <= y1 + t * 0.35f && it[4] >= 4 }
            val bar = row.filter { (it[3] - it[1] + 1) * 100 >= t * 40 }.minByOrNull { it[0] } ?: return false
            val bw = bar[2] - bar[0] + 1; val bh = bar[3] - bar[1] + 1; val mid = (bar[0] + bar[2]) / 2f
            if (bw * 100 > bh * 55 || bar[2] < left - 1.6f * t || bar[0] > left + 0.45f * t) return false
            // (a slanted one leans: its dot is under its foot)
            val dots = row.filter { d -> val dw = d[2] - d[0] + 1; val dh = d[3] - d[1] + 1; val c = (d[0] + d[2]) / 2f
                d !== bar && d[1] > bar[3] - t * 0.05f && d[1] - bar[3] <= t * 0.3f && dh * 100 <= t * 32 && dw * 100 <= t * 40 && dw * 10 in dh * 5..dh * 22 && c >= bar[0] - bw && c <= mid + bw * 0.8f }
            val dot = dots.singleOrNull() ?: return false
            // nothing else past the line's last word
            return row.none { it !== bar && it !== dot && it[2] < bar[0] && it[2] >= bar[0] - 2 * t }
        }
        var changed = false
        val out = r.paragraphs.map { pg ->
            pg.copy(lines = pg.lines.map { l ->
                val end = l.text.trimEnd()
                if (ClassicViews.arabicLetters(l.text) < 2 || end.takeLast(3).any { it in "!؟?" } || !drawn(l)) l
                else { changed = true; l.copy(text = "$end!", words = l.words.mapIndexed { i, w -> if (i == l.words.size - 1) w.copy(text = w.text.trimEnd() + "!") else w }) }
            })
        }
        return if (changed) r.copy(paragraphs = out) else r
    }

    private const val MOST = 2f
    private const val SMALL = 40f        // letters stand this high at least, enlarged this much at most
    private const val MOST_SMALL = 3f
    private const val MOST_PIXELS = 1_600_000   // a whole frame is enlarged no further than a phone's memory allows
    // the brightness of letters this spread out (tenths) is that of thin strokes, mostly edge: 137 to 231 in a line of them,
    // 5 to 130 in others
    private const val SOFT = 135
    private const val PALE = 88          // ...and the shade of its dots (percent of the way to the line's colour) that of tiny ones
    private const val LITTLE = 1.15f   // a picture nearly as large as it can be is left as it is: enlarging blurs it for nothing
    const val GAP = 40
    private const val FAR = 1 shl 20
    // how much of a letter's edge has the line's outline beside it, in percent, as it is and nearly so: of 10 028 patches of
    // letter size and colour in two episodes 9 706 had it along 92 % or more; the 99 under both of these were nearly all
    // strokes of the scene (a dress's stripes, 20 to 80)
    private const val ALONG = 80
    private const val NEARLY = 88
}
