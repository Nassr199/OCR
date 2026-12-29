package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.61: the lines and their times are the same whatever area of the picture is chosen: their own rows, the lower half, all
 * of it, or its middle columns alone. Synthetic frames: a scene with large light shapes in dark lines, some of them moving,
 * and light letters in a dark outline at the bottom, long lines and words of a letter or two with their dots.
 */
class AreaSizeTest {
    private val fw = 720; private val fh = 400; private val f = 41_708L

    private fun box(px: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, c: Int) { for (y in maxOf(0, y0)..minOf(fh - 1, y1)) for (x in maxOf(0, x0)..minOf(fw - 1, x1)) px[y * fw + x] = c }

    /** The scene of frame [n]: a ground of two greys, and over the lines' rows white shapes up to 52 pixels high in dark lines, two of which walk. */
    private fun scene(n: Int): IntArray {
        val px = IntArray(fw * fh) { i -> val g = if ((i / fw / 40) % 2 == 0) 96 else 84; (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
        fun shape(x: Int, y: Int, w: Int, h: Int) { box(px, x - 2, y - 2, x + w + 2, y + h + 2, 0xFF181818.toInt()); box(px, x, y, x + w, y + h, 0xFFEFEFEF.toInt()) }
        shape(90 + n % 60, 214, 16, 52); shape(560 - n % 45, 222, 20, 44); shape(330, 150, 14, 46); shape(420, 60, 24, 40); shape(200, 226, 12, 40)
        return px
    }

    /** Letters [strokes] high, four pixels wide, in the middle of the picture, on row [foot]; [dots]: that many small ones after them. */
    private fun write(px: IntArray, strokes: List<Int>, dots: Int = 0, foot: Int = 376) {
        var x = fw / 2 - (strokes.size * 12 + dots * 6) / 2
        for (k in 0 until dots) { box(px, x - 2, foot - 5, x + 3, foot + 2, 0xFF101010.toInt()); box(px, x, foot - 3, x + 1, foot, 0xFFF0F0F0.toInt()); x += 6 }
        for (h in strokes) { box(px, x - 2, foot - h - 2, x + 5, foot + 2, 0xFF101010.toInt()); box(px, x, foot - h, x + 3, foot, 0xFFF0F0F0.toInt()); x += 12 }
    }

    private val long = listOf(listOf(30, 14, 30, 14, 14, 30, 14, 22, 30, 14, 14, 30), listOf(14, 30, 30, 14, 22, 14, 30, 30, 14), listOf(30, 14, 14, 30, 22, 14, 30, 14, 14, 30, 14))
    private class Said(val from: Int, val to: Int, val strokes: List<Int>, val dots: Int)
    private val script: List<Said> = buildList {
        var at = 6
        for (k in 0 until 18) { val n = 18 + k % 5; add(Said(at, at + n, if (k % 4 == 3) listOf(19) else long[k % 3], if (k % 4 == 3) 3 else 0)); at += n + (if (k % 5 == 0) 0 else 5) }
    }
    private val frames = script.last().to + 8
    private val film: List<IntArray> by lazy { List(frames) { n -> scene(n).also { px -> script.firstOrNull { n in it.from until it.to }?.let { write(px, it.strokes, it.dots) } } } }

    /** The first and the last frame of every line of the area [x0, y0, x1, y1] of the film; [known]: whether it is told the size of the film's picture. */
    private fun lines(x0: Int, y0: Int, x1: Int, y1: Int, known: Boolean = true): List<Pair<Int, Int>> = all(x0, y0, x1, y1, known).filter { it.own }.map(::frames)
    private fun frames(l: LetterTrack.Line) = (l.startUs / f).toInt() to (l.endUs / f).toInt()
    private fun all(x0: Int, y0: Int, x1: Int, y1: Int, known: Boolean = true, film: List<IntArray> = this.film): List<LetterTrack.Line> {
        val w = x1 - x0; val h = y1 - y0; val side = if (known) minOf(fw, fh) else 0
        val t = LetterTrack(w, h, 440_000L, f, side); val out = ArrayList<LetterTrack.Line>()
        for ((n, px) in film.withIndex()) {
            val a = IntArray(w * h) { px[(y0 + it / w) * fw + x0 + it % w] }
            out += t.push(n * f, a, ClassicViews.engineLetters(a, w, h, side))
        }
        out += t.finish(film.size * f)
        return out.sortedBy { it.startUs }
    }

    private val real get() = script.map { it.from to it.to }

    @Test fun its_own_rows() = assertEquals(real, lines(0, 280, fw, fh))
    @Test fun the_lower_half() = assertEquals(real, lines(0, 200, fw, fh))
    @Test fun two_thirds_of_it() = assertEquals(real, lines(0, 140, fw, fh))
    @Test fun the_whole_picture() = assertEquals(real, lines(0, 0, fw, fh))
    @Test fun the_middle_columns() = assertEquals(real, lines(200, 270, 520, fh))
    @Test fun the_middle_columns_of_the_lower_half() = assertEquals(real, lines(180, 200, 540, fh))

    /** Words at the top of the picture, drawn as the subtitles are, come and go while those are on it (a song's): neither cuts the other, and each has times of its own. */
    @Test fun words_at_the_top_cut_no_line_at_the_bottom() {
        val song = List(9) { k -> Said(70 + k * 34, 70 + k * 34 + 27, long[(k + 1) % 3], 0) }
        val with = film.mapIndexed { n, px -> song.firstOrNull { n in it.from until it.to }?.let { s -> px.copyOf().also { write(it, s.strokes, foot = 44) } } ?: px }
        val got = all(0, 0, fw, fh, film = with)
        assertEquals(real, got.filter { it.own }.map(::frames))
        assertEquals(song.map { it.from to it.to }, got.filter { it.away }.map(::frames))
        assertTrue(got.none { it.own && it.away }); assertTrue(got.filter { it.away }.all { l -> l.inks.all { it[7] < 60 } && l.letters.isNotEmpty() })
        // each is read by its own rows: none of the other's letters are on them
        for (l in got) { val r = l.rows!!; assertTrue(l.inks.all { it[5] - 4 >= r[0] && it[7] + 4 <= r[1] || r[0] == 0 && it[7] + 4 <= r[1] })
            if (l.away) assertTrue("${r[1]}", r[1] < 200) else { assertTrue("${r[0]}", r[0] in 200..300); assertTrue(r[1] - r[0] + 1 >= 124) } }
        assertTrue(all(0, 280, fw, fh, film = with).all { it.rows == null })
        // in the area of their own rows there is nothing of them
        assertTrue(all(0, 280, fw, fh, film = with).none { it.away })
    }

    /**
     * A film's first lines, before anything is known of how they are drawn, with a site's name beside them from the first frame on and
     * shapes that come and go in the picture over them all the time: neither is a part of a line, nor cuts one.
     */
    @Test fun the_first_lines_are_whole_whatever_goes_on_over_them() {
        // (as large as a film's pictures are: twice each way; made as they are looked at)
        val w = 2 * fw; val h = 2 * fh; val last = script[7].to
        for (y0 in listOf(2 * 280, 0)) {
            val high = h - y0; val t = LetterTrack(w, high, 440_000L, f, h); val out = ArrayList<LetterTrack.Line>()
            for (n in 0 until last + 8) { val px = if (n < last) busy(n) else scene(n); val a = IntArray(w * high) { i -> px[((y0 + i / w) / 2) * fw + i % w / 2] }; out += t.push(n * f, a, ClassicViews.engineLetters(a, w, high, h)) }
            out += t.finish((last + 8) * f)
            assertEquals("from row $y0", real.take(8), out.filter { l -> l.inks.any { it[7] + y0 > 680 && it[6] > 400 } }.map(::frames).sortedBy { it.first })
        }
    }
    private fun busy(n: Int): IntArray = film[n].copyOf().also { p ->
        for (k in 0 until 6) { box(p, 28 + k * 12, 354, 35 + k * 12, 374, 0xFF101010.toInt()); box(p, 30 + k * 12, 356 + (k % 3) * 4, 33 + k * 12, 372, 0xFFF0F0F0.toInt()) }
        for (o in 0 until 3) { val t = n + o * 3; val x = 120 + (t / 9 * 97 + o * 210) % 420; val y = 20 + (t / 9 * 53 + o * 60) % 170
            for (k in 0 until 5) { val high = 8 + (t / 9 + k * 7) % 19; box(p, x + k * 13 - 2, y - 2, x + k * 13 + 5 + k % 2 * 3, y + high + 2, 0xFF181818.toInt()); box(p, x + k * 13, y, x + k * 13 + 3 + k % 2 * 3, y + high, 0xFFC0B8A0.toInt() + k * 0x090909) } }
    }

    /** Without it, as until 3.0.60, lines are lost where the area is not the usual one: the test above is no empty one. */
    @Test fun an_area_that_does_not_know_the_picture_loses_some() {
        assertNotEquals(real, lines(0, 200, fw, fh, known = false)); assertNotEquals(real, lines(200, 270, 520, fh, known = false))
    }

    /** An area no higher than a subtitle's usual one is looked at as it always was. */
    @Test fun a_usual_area_is_as_it_was() {
        for ((w, h, side) in listOf(Triple(720, 120, 400), Triple(960, 196, 720), Triple(704, 144, 528), Triple(1280, 220, 720), Triple(704, 152, 528), Triple(1844, 302, 1080))) {
            val a = ClassicViews.sizeIn(w, h, side); val b = ClassicViews.sizeIn(w, h, 0)
            assertEquals("$w×$h of $side", b.tallest to b.band, a.tallest to a.band)
        }
        assertTrue(ClassicViews.sizeIn(960, 364, 720).let { it.band == 223 && it.tallest == 100 })
    }

    /** The graphics processor's stage (here its twin) and the rest of the work make the very letters of the one stage, in areas of any size. */
    @Test fun the_two_stages_are_the_one() {
        var some = 0
        for (n in listOf(10, 60, 130, 200)) for ((y0, side) in listOf(280 to 400, 200 to 400, 100 to 400, 0 to 400, 200 to 0, 200 to 230)) {
            val h = fh - y0; val a = IntArray(fw * h) { film[n][y0 * fw + it] }
            val one = ClassicViews.engineLetters(a, fw, h, side); val two = ClassicViews.lettersFromRoots(ClassicViews.letterRoots(a, fw, h, side), fw, h, side)
            assertEquals("$n $y0 $side", one == null, two == null); if (one != null) { some++; assertTrue("$n $y0 $side", one.contentEquals(two!!)) }
        }
        assertTrue(some > 12)
    }
}
