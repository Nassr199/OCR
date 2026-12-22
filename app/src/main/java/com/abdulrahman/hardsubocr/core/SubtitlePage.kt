package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: the subtitle as a printed page — its letters alone, black on white, with smooth edges, enlarged — for a reader
 * of text (Google Lens, Google Vision) to read instead of a frame of a film.
 *
 * The letters are taken from the enlarged picture (at its own size the dots of «ت» and «ي» are two or three pixels and
 * fall away) by what the letters engine learned of the line: the colour it is drawn in, its height, its rows. Everything
 * else is left out, and a letter's edge keeps the share of its colour each pixel has, so it is as smooth as it was drawn.
 *
 * Measured with Google Lens on every line of two episodes, their text checked by eye: of 498 lines of Lucky Star 330 were
 * read letter for letter from the frame, 465 from the page; of 290 of the second, 281 and 288.
 */
object SubtitlePage {
    /**
     * A page: its pixels ([w]×[h]), the height of the line's tallest letter, and its patches' boxes (x0, y0, x1, y1 and
     * how many pixels), all in its own pixels.
     */
    class Page(val argb: IntArray, val w: Int, val h: Int, val tall: Int, val patches: List<IntArray>)

    /** How much a [w]×[h] picture is enlarged: to twice its size, or as far as a reader takes it. */
    fun scale(w: Int, h: Int, most: Int = LensProtocol.MAX_DIMENSION): Float = minOf(MOST, most.toFloat() / maxOf(w, h, 1))

    /** [p] at [scale] of its size, and [inks] with it. */
    fun scaled(p: Pixels, scale: Float): Pixels {
        val ow = maxOf(1, Math.round(p.w * scale)); val oh = maxOf(1, Math.round(p.h * scale))
        return if (ow == p.w && oh == p.h) p else Pixels(enlarge(p.argb, p.w, p.h, ow, oh), ow, oh)
    }
    fun scaled(inks: List<IntArray>, scale: Float): List<IntArray> =
        inks.map { q -> IntArray(q.size) { if (it < 3) q[it] else Math.round(q[it] * scale) } }

    /**
     * How the subtitle of a picture alone is drawn, with nothing learned of its video (a folder of pictures): its lines of
     * text by themselves ([LetterTrack.inksIn]). Empty when nothing in it looks like one.
     */
    fun inksIn(p: Pixels): List<IntArray> {
        if (p.w < 32 || p.h < 32) return emptyList()
        val mask = ClassicViews.engineLetters(p.argb, p.w, p.h) ?: return emptyList()
        return LetterTrack(p.w, p.h).inksIn(p.argb, mask)
    }

    /** The two views one above the other, a white band of [GAP] between them: one request reads both. */
    fun stack(page: Page, picture: Pixels): Pixels {
        val w = picture.w; val h = page.h + GAP + picture.h
        val out = IntArray(w * h) { -1 }
        System.arraycopy(page.argb, 0, out, 0, w * page.h)
        System.arraycopy(picture.argb, 0, out, w * (page.h + GAP), w * picture.h)
        return Pixels(out, w, h)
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
        val mask = ClassicViews.engineLetters(argb, w, h) ?: return null
        val of = IntArray(w * h) { -1 }       // whose ink a pixel is, or -1
        val patches = ArrayList<IntArray>()
        var ink = 0
        class Taken(val p: IntArray, val t: IntArray, val k: Int)
        val taken = ArrayList<Taken>()
        for (p in LetterTrack.components(mask, w, h)) {
            val t = LetterTrack.traitsOf(p, argb, w)
            val y0 = t[7]; val y1 = t[9]
            var best = -1; var bd = Int.MAX_VALUE
            for ((k, q) in inks.withIndex()) {
                val tall = q[3]
                if (y1 + 1 < q[5] - tall / 2 || y0 > q[7] + tall / 2 || (y1 - y0 + 1) * 2 > tall * 3) continue
                val d = maxOf(Math.abs(t[0] - q[0]), Math.abs(t[1] - q[1]), Math.abs(t[2] - q[2]))
                // a letter is as its line; a small mark is mostly edge
                val most = if (p.size * 5 >= tall * tall) 22 else if (p.size * 20 >= tall * tall) 34 else 60
                if (d <= most && d < bd) { bd = d; best = k }
            }
            if (best >= 0) taken.add(Taken(p, t, best))
        }
        // a letter is drawn flat; a stroke of the scene in the same colour (a light on hair, a chopstick) is not: its
        // luminance spreads far more than the line's own letters'
        for (k in inks.indices) {
            val own = taken.filter { it.k == k }; val t2 = inks[k][3] * inks[k][3]
            val flat = own.filter { it.p.size * 5 >= t2 }.map { it.t[3] }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
            val most = maxOf(FLAT, flat * 22 / 10)
            for (x in own) {
                if (x.p.size * 12 >= t2 && x.t[3] > most) continue
                for (i in x.p) of[i] = k
                patches.add(intArrayOf(x.t[6], x.t[7], x.t[8], x.t[9], x.p.size)); ink += x.p.size
            }
        }
        if (patches.isEmpty()) return null
        val tall = inks.maxOf { it[3] }
        if (ink * 10 < tall * tall) return null
        // the letters' edge: a pixel around them, and the outline: the darker part of what lies right around that
        val near = IntArray(w * h) { -1 }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (of[i] >= 0) continue
            for (dy in -1..1) for (dx in -1..1) {
                val a = x + dx; val b = y + dy
                if (a < 0 || b < 0 || a >= w || b >= h) continue
                val k = of[b * w + a]; if (k >= 0) near[i] = k
            }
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
        return Page(out, w, h, tall, patches)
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

    private const val MOST = 2f
    const val GAP = 40
    private const val FLAT = 150   // a letter's luminance spreads this much (tenths), or twice as much as its line's, or less
}
