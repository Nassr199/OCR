package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: a text found on the picture ([ScreenTexts.Found]) made ready to be read — upright, where it leans, and its letters
 * light on dark, where they are dark — and whether it is Arabic. The titles and names of a film's own language, its credits
 * and the shapes of its scene that look like letters are not: the app's reader ([LetterCheck]) finds no Arabic letters in them.
 */
class ScreenCheck(
    private val check: LetterCheck,
    /** 3.0.63: the networks that find letters in whatever colours, where they are here: the second look at a line's picture ([look]). */
    private val eyes: LetterEyes? = null
) {
    /** [picture]: upright, the letters light; [inks]: how each part of it is drawn there ([LetterTrack.Line.inks]); [page]: its letters alone, black on white; [lean]: what it leaned by, in degrees. */
    class Ready(val picture: Pixels, val inks: List<IntArray>, val page: SubtitlePage.Page, val lean: Double)

    /** What the reader makes of it. */
    class Said(
        val text: String, val letters: Int, val foreign: Int, val score: Double,
        /** 3.0.61: the letters of the rows that are nothing but foreign ones; they are not in [text]. */
        val strange: Int = 0,
        /** 3.0.63: read of the whole row, not of the line's own letters, of which the engine holds few. */
        val whole: Boolean = false
    ) {
        /** Arabic: letters it sees plainly, the fewer of them the plainer, and hardly any foreign ones; bars and rings in a row (ااااا، ههه) are none. */
        val arabic: Boolean get() {
            val own = text.filter { ClassicViews.isArabicLetter(it) }
            if (own.length < 2 || foreign * 5 > letters || own.length * 2 < letters) return false
            fun many(t: List<Char>): Boolean { val most = t.groupingBy { it }.eachCount().values.max(); return t.size >= 4 && most * 2 > t.size || t.size == 3 && most == 3 }
            if (many(own.toList())) return false
            // (an alef with its hamza is a bar too: «هاأا ه» was a part of a Japanese name, «أنا اقـ» is seen plainly)
            if (many(own.map { when (it) { 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ة' -> 'ه'; else -> it } })) return score >= -0.12
            return score >= when (own.length) { 2 -> -0.12; 3 -> -0.25; else -> PLAIN }
        }

        /** 3.0.61: hardly a letter or a figure is seen: the shortest word has two. */
        val empty: Boolean get() = text.count { ClassicViews.isArabicLetter(it) || it.isDigit() } < 2

        /** 3.0.61: foreign letters for the most part. */
        val strangers: Boolean get() = foreign + strange >= maxOf(3, text.count { ClassicViews.isArabicLetter(it) || it.isDigit() })

        /** 3.0.61: no Arabic text, plainly: foreign letters for the most part, or no letters worth the name; the fewer it sees, the plainer they must be. */
        val none: Boolean get() {
            val arabic = text.count { ClassicViews.isArabicLetter(it) }; val own = arabic + text.count { it.isDigit() }; val others = foreign + strange
            return when {
                strangers -> true
                // (1190 lines of four films: not one with foreign letters in it but a site's name, which is seen plainly)
                foreign * 5 > letters && score < MIXED -> true
                arabic == 0 -> others > 0 || own == 0 || score < FEW
                own < 2 -> true
                own < 4 -> score < DIM
                else -> score < FAINT
            }
        }
    }

    fun said(r: Ready): Said? {
        val rows = check.rows(r.picture, null, r.page) ?: return null
        val seen = check.see(rows) ?: return null
        val speech = check.speech(listOf(seen)) ?: return null
        val text = speech.heard.firstOrNull() ?: ""
        val y = check.lettersOf(text)
        return Said(text, y.size, speech.foreign, if (y.isEmpty()) -99.0 else speech.score(y) / y.size, speech.strange)
    }

    /**
     * 3.0.61: what the reader makes of the text on a picture of the dialogue's area ([argb], its letters light; [letters], each
     * text's: [LetterTrack.Line.letters]); null: it could not look at it.
     */
    fun said(argb: IntArray, w: Int, h: Int, letters: List<List<IntArray>>): Said? {
        val texts = letters.filter { it.isNotEmpty() }.map { c -> textOf(c, w) }
        if (texts.isEmpty()) return Said("", 0, 0, -99.0)
        return ready(Pixels(argb, w, h), 0, 0, 1f, foundOf(texts), w)?.let { said(it) }
    }

    /**
     * 3.0.63: what the reader makes of a line of an area [w]×[h]; and where that is no Arabic text, of what the networks see on its rows, whole: the
     * engine may hold no more than a letter or two of it («لاااا!» before fair hair). Of the rows there, the one read best.
     */
    fun said(l: LetterTrack.Line, w: Int, h: Int): Said? {
        val first = said(l.argb, w, h, l.letters); if (first?.arabic == true || eyes == null) return first
        val own = Pixels(l.came ?: l.argb, w, h); val f = eyes.first(own) ?: return first
        return eyes.texts(f, FEW_LETTERS).filter { t -> t.box[1] <= l.box[3] + t.tall / 2 && t.box[3] >= l.box[1] - t.tall / 2 }.mapNotNull { t -> eyes.read(own, t, check) }
            .filter { it.arabic || !it.empty && it.foreign == 0 && it.score >= SURE }.maxByOrNull { it.score }?.let { Said(it.text, it.letters, it.foreign, it.score, it.strange, true) } ?: first
    }

    companion object {
        /** A text of its letters' pixels, on a picture [w] wide. */
        private fun textOf(cells: List<IntArray>, w: Int): ScreenTexts.Text {
            val b = intArrayOf(cells.minOf { p -> p.minOf { it % w } }, cells.minOf { p -> p.minOf { it / w } }, cells.maxOf { p -> p.maxOf { it % w } }, cells.maxOf { p -> p.maxOf { it / w } })
            return ScreenTexts.Text(cells, b, intArrayOf(255, 255, 255), cells.maxOf { p -> p.maxOf { it / w } - p.minOf { it / w } + 1 }, false)
        }
        private fun foundOf(t: List<ScreenTexts.Text>) = ScreenTexts.Found(0, 0, 0, 0, t, intArrayOf(t.minOf { it.box[0] }, t.minOf { it.box[1] }, t.maxOf { it.box[2] }, t.maxOf { it.box[3] }), null, 0)

        private const val PLAIN = -0.6
        // letters seen no better than this are a shape's: figures alone, two or three letters, more of them
        private const val FEW = -0.3; private const val DIM = -1.0; private const val FAINT = -2.0
        private const val MIXED = -0.5     // ...or this, where a fifth of them are foreign
        private const val FEW_LETTERS = 0.3f   // a word of two letters is looked for too ([LetterEyes.texts])
        private const val SURE = -0.12     // letters seen as plainly as this are letters, one of them repeated or not
        private const val TALL = 56f       // how high its letters are made to be looked at
        private const val LEANS = 3.5      // less than so many degrees is upright

        /**
         * [shot]: the picture, or the part of it from [x0], [y0] on, [by] times as large as the one the text was found on.
         */
        fun ready(shot: Pixels, x0: Int, y0: Int, by: Float, f: ScreenTexts.Found, w: Int): Ready? {
            val lean = lean(f.texts.flatMap { it.cells }, w).let { if (Math.abs(it) < LEANS) 0.0 else it }
            val sin = Math.sin(Math.toRadians(lean)); val cos = Math.cos(Math.toRadians(lean))
            // where a letter's pixel stands once upright, in pixels of the look; the scale of what comes out
            fun ux(x: Double, y: Double) = x * cos + y * sin
            fun uy(x: Double, y: Double) = y * cos - x * sin
            val boxes = f.texts.map { t -> t.cells.map { p -> var a = 1e9; var b = 1e9; var c = -1e9; var d = -1e9
                for (i in p) { val x = (i % w).toDouble(); val y = (i / w).toDouble(); val u = ux(x, y); val v = uy(x, y); if (u < a) a = u; if (u > c) c = u; if (v < b) b = v; if (v > d) d = v }
                doubleArrayOf(a, b, c, d) } }
            val talls = boxes.map { q -> q.maxOf { it[3] - it[1] + 1 } }; val tall = talls.max()
            val margin = maxOf(6.0, tall * 0.8)
            val left = boxes.minOf { q -> q.minOf { it[0] } } - margin; val top = boxes.minOf { q -> q.minOf { it[1] } } - margin
            val right = boxes.maxOf { q -> q.maxOf { it[2] } } + margin; val bottom = boxes.maxOf { q -> q.maxOf { it[3] } } + margin
            var s = (TALL / talls.min()).coerceIn(0.5, 3.0)
            s = minOf(s, 2400 / (right - left), 1600 / (bottom - top))
            val ow = Math.ceil((right - left) * s).toInt(); val oh = Math.ceil((bottom - top) * s).toInt(); if (ow < 8 || oh < 8) return null
            // its letters, by the part of it they are of
            val of = HashMap<Int, Int>(); for ((k, t) in f.texts.withIndex()) for (p in t.cells) for (i in p) of[i] = k
            val px = IntArray(ow * oh); val near = IntArray(ow * oh) { -1 }; val on = BooleanArray(ow * oh)
            val flip = if (f.dark) 0xFFFFFF else 0
            for (y in 0 until oh) for (x in 0 until ow) {
                val u = left + (x + 0.5) / s - 0.5; val v = top + (y + 0.5) / s - 0.5
                val lx = u * cos - v * sin; val ly = u * sin + v * cos
                val cx = Math.round(lx).toInt(); val cy = Math.round(ly).toInt()
                if (cx in 0 until w && cy >= 0) {
                    of[cy * w + cx]?.let { near[y * ow + x] = it; on[y * ow + x] = true }
                    if (near[y * ow + x] < 0) for (dy in -1..1) for (dx in -1..1) if (cx + dx in 0 until w && cy + dy >= 0) of[(cy + dy) * w + cx + dx]?.let { near[y * ow + x] = it }
                }
                // the picture there, between its pixels
                val a = ((lx + 0.5) * by - 0.5 - x0).coerceIn(0.0, shot.w - 1.0); val b = ((ly + 0.5) * by - 0.5 - y0).coerceIn(0.0, shot.h - 1.0)
                val i = a.toInt(); val j = b.toInt(); val fx = a - i; val fy = b - j; val i1 = minOf(shot.w - 1, i + 1); val j1 = minOf(shot.h - 1, j + 1)
                val p = shot.argb[j * shot.w + i]; val q = shot.argb[j * shot.w + i1]; val r = shot.argb[j1 * shot.w + i]; val t = shot.argb[j1 * shot.w + i1]
                var c = 0xFF shl 24
                for (k in 0..2) { val m = 16 - 8 * k
                    val z = (((p shr m) and 255) * (1 - fx) + ((q shr m) and 255) * fx) * (1 - fy) + (((r shr m) and 255) * (1 - fx) + ((t shr m) and 255) * fx) * fy
                    c = c or (Math.round(z).toInt() shl m) }
                px[y * ow + x] = c xor flip
            }
            // each part's colour, and that of what is right around it: how much of a letter each pixel is
            val n = f.texts.size; val ink = Array(n) { LongArray(4) }; val out = Array(n) { LongArray(4) }
            for (i in px.indices) { val k = near[i]; if (k < 0) continue; val a = if (on[i]) ink[k] else out[k]; val c = px[i]; a[0] += ((c shr 16) and 255).toLong(); a[1] += ((c shr 8) and 255).toLong(); a[2] += (c and 255).toLong(); a[3]++ }
            for (a in ink + out) for (c in 0..2) a[c] /= maxOf(1, a[3])
            val page = IntArray(ow * oh) { i -> val k = near[i]; if (k < 0) -1 else { val a = ink[k]; val b = out[k]; var num = 0L; var den = 0L
                for (c in 0..2) { val v = (px[i] shr (16 - 8 * c)) and 255; num += (v - b[c]) * (a[c] - b[c]); den += (a[c] - b[c]) * (a[c] - b[c]) }
                val v = Math.round(255 * (1 - (num.toFloat() / maxOf(den, 1)).coerceIn(if (on[i]) 0.5f else 0f, 1f)))
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v } }
            fun at(v: Double, from: Double) = Math.round((v - from) * s).toInt()
            val patches = f.texts.indices.flatMap { k -> boxes[k].mapIndexed { m, b -> intArrayOf(at(b[0], left), at(b[1], top), at(b[2] + 1, left) - 1, at(b[3] + 1, top) - 1, Math.round(f.texts[k].cells[m].size * s * s).toInt()) } }
            val inks = f.texts.indices.map { k -> val q = boxes[k]
                intArrayOf(ink[k][0].toInt(), ink[k][1].toInt(), ink[k][2].toInt(), Math.round(talls[k] * s).toInt(),
                    at(q.minOf { it[0] }, left), at(q.minOf { it[1] }, top), at(q.maxOf { it[2] } + 1, left) - 1, at(q.maxOf { it[3] } + 1, top) - 1) }
            return Ready(Pixels(px, ow, oh), inks, SubtitlePage.Page(page, ow, oh, Math.round(tall * s).toInt(), patches), lean)
        }

        /** The angle a text's lines go down by to the right (degrees): the one at which its [cells] fall most into rows. */
        internal fun lean(cells: List<IntArray>, w: Int): Double {
            val n = cells.sumOf { it.size }; if (n < 30) return 0.0
            val step = maxOf(1, n / 6000); val xs = IntArray(n / step + 1); val ys = IntArray(n / step + 1); var k = 0; var c = 0
            for (p in cells) for (i in p) if (c++ % step == 0 && k < xs.size) { xs[k] = i % w; ys[k] = i / w; k++ }
            val x0 = xs.take(k).min(); val y0 = ys.take(k).min(); val far = 2 * (xs.take(k).max() - x0 + ys.take(k).max() - y0) + 4; val rows = IntArray(far)
            fun sharp(deg: Double): Double {
                val s = Math.sin(Math.toRadians(deg)); val t = Math.cos(Math.toRadians(deg)); rows.fill(0)
                for (q in 0 until k) { val v = ((ys[q] - y0) * t - (xs[q] - x0) * s + far / 2).toInt(); if (v in 0 until far) rows[v]++ }
                return rows.sumOf { it.toDouble() * it }
            }
            val flat = sharp(0.0); var best = 0.0; var most = flat
            var d = -45.0; while (d <= 45.0) { val v = sharp(d); if (v > most) { most = v; best = d }; d += 2.5 }
            var e = best - 2.0; val to = best + 2.0; while (e <= to) { val v = sharp(e); if (v > most) { most = v; best = e }; e += 0.5 }
            return if (most < flat * 1.12) 0.0 else best
        }
    }
}
