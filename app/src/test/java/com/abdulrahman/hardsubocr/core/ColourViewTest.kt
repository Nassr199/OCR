package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture

/** 3.0.63: lines drawn in other colours than light letters in a dark outline: [ColourView], [FilmColours], [OtherLines]. Synthetic frames only. */
class ColourViewTest {
    private val w = 640; private val h = 108; private val f = 55_556L
    private val magenta = 0xFFB52B7C.toInt(); private val yellow = 0xFFE8D040.toInt()

    private fun scene(kind: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        when (kind) { 0 -> if ((x / 40 + y / 25) % 2 == 0) 0xFF3A8F5A.toInt() else 0xFFC76BB0.toInt(); 1 -> 0xFF101418.toInt(); else -> if ((y / 14) % 2 == 0) 0xFF4A86D8.toInt() else 0xFFE9EEF2.toInt() }
    }
    private fun write(px: IntArray, x0: Int, y0: Int, strokes: List<Int>, fill: Int, outline: Int) {
        var x = x0
        for (hgt in strokes) {
            for (y in y0 - hgt - 2 until y0 + 2) for (xx in x - 2 until x + 6) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = outline
            for (y in y0 - hgt until y0) for (xx in x until x + 4) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = fill
            x += 12
        }
    }
    private fun strokes(n: Int, k: Int) = List(n) { intArrayOf(30, 14, 22, 14, 30)[(it * (k % 3 + 1) + k) % 5] }
    private fun say(px: IntArray, k: Int, fill: Int, outline: Int, y0: Int = 90) { val n = 6 + k * 5 % 12; write(px, 320 - (n * 12 - 8) / 2, y0, strokes(n, k), fill, outline) }

    /** A picture as a film has it: its light pixel by pixel, its colour for every four. */
    private class Planes(val y: ByteArray, val u: ByteArray, val v: ByteArray)
    private fun planes(px: IntArray): Planes {
        val y = ByteArray(w * h); val u = ByteArray(w / 2 * (h / 2)); val v = ByteArray(u.size)
        for (i in px.indices) { val c = px[i]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255; y[i] = (16 + (0.257 * r + 0.504 * g + 0.098 * b)).toInt().toByte() }
        for (j in 0 until h / 2) for (i in 0 until w / 2) { var r = 0; var g = 0; var b = 0; for (d in 0..3) { val c = px[(2 * j + d / 2) * w + 2 * i + d % 2]; r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255 }
            u[j * (w / 2) + i] = (128 + (-0.148 * r - 0.291 * g + 0.439 * b) / 4).toInt().toByte(); v[j * (w / 2) + i] = (128 + (0.439 * r - 0.368 * g - 0.071 * b) / 4).toInt().toByte() }
        return Planes(y, u, v)
    }
    private fun three(c: Int) = intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255)

    @Test fun `letters are white and their outline black, whatever they are drawn in`() {
        val px = scene(1).also { say(it, 2, magenta, yellow) }; val p = planes(px); val view = ColourView(three(magenta), three(yellow)); val light = ByteArray(w * h); view.light(p.y, p.u, p.v, w, h, light)
        val seen = view.picture(light, w, h); val n = 6 + 2 * 5 % 12; val x0 = 320 - (n * 12 - 8) / 2
        // the middle of the first letter, the outline at its side, the ground
        assertTrue((light[85 * w + x0 + 2].toInt() and 255) > 200); assertTrue((light[85 * w + x0 - 2].toInt() and 255) < 60)
        assertTrue((seen[85 * w + x0 + 2] and 255) > 200)
        val grey = ByteArray(w * h) { light[it] }; val mask = ClassicViews.engineLetters(YuvArgb.argb(grey, ByteArray(p.u.size) { -128 }, ByteArray(p.v.size) { -128 }, w, h, 1), w, h)
        assertNotNull(mask); for (k in 0 until n) assertTrue("letter $k", mask!![(90 - 6) * w + x0 + k * 12 + 2] != -1)
    }

    /** A song of six lines in magenta on yellow, on a scene that changes; the frames, and when each line is there. */
    private fun song(): Pair<List<IntArray>, List<Pair<Long, Long>>> {
        val out = ArrayList<IntArray>(); val at = ArrayList<Pair<Long, Long>>()
        repeat(12) { out.add(scene(0)) }
        for (k in 0 until 6) { val s = out.size; repeat(24) { out.add(scene((out.size / 40) % 3).also { px -> say(px, k, magenta, yellow) }) }; at.add(s * f to out.size * f); repeat(7) { out.add(scene((out.size / 40) % 3)) } }
        return out to at
    }
    private fun said(arabic: Boolean, whole: Boolean = false) = CompletableFuture.completedFuture<ScreenCheck.Said?>(if (arabic) ScreenCheck.Said("سأصبح كالريح", 11, 0, -0.01, 0, whole) else ScreenCheck.Said("", 0, 0, -99.0, 9))

    @Test fun `a song in its own colours is followed to the frame, and comes with the film's picture`() {
        val (frames, at) = song(); val view = ColourView(three(magenta), three(yellow))
        val others = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(0, Long.MAX_VALUE)))), null, w, { LetterTrack(w, h, 440_000L, f) }) { said(true) }
        for ((n, px) in frames.withIndex()) {
            val p = planes(px); val light = ByteArray(w * h); view.light(p.y, p.u, p.v, w, h, light); val grey = YuvArgb.argb(light, ByteArray(p.u.size) { -128 }, ByteArray(p.v.size) { -128 }, w, h, 1)
            others.push(others.lanes[0], n * f, view.picture(light, w, h), ClassicViews.engineLetters(grey, w, h), null, px)
        }
        val found = others.finish(frames.size * f)
        assertEquals(at, found.map { it.startUs to it.endUs })
        for (l in found) { val shown = frames[(l.shotUs / f).toInt()]; assertArrayEquals(shown, l.came); assertTrue(l.inks.all { it[0] > 200 }) }
    }

    /**
     * 3.0.64: a line that comes and goes slowly is no longer of its own colours while a good part of it is still to be seen: it begins with the first
     * frame that shows it and ends with the first that does not, and not when its colours do. So too beside a text that stands there all along.
     */
    @Test fun `a song that fades is there as long as it is seen`() {
        val blue = 0xFF20BCE0.toInt(); val deep = 0xFF1864A0.toInt(); val view = ColourView(three(blue), three(deep)); val rise = listOf(0.08, 0.28, 0.46, 0.64, 0.82)
        fun mixed(a: IntArray, b: IntArray, q: Double) = IntArray(a.size) { i -> var c = 0xFF; for (d in listOf(16, 8, 0)) c = (c shl 8) or (((a[i] shr d) and 255) * (1 - q) + ((b[i] shr d) and 255) * q).toInt(); c }
        for (stands in listOf(false, true)) {
            fun ground(n: Int) = IntArray(w * h) { i -> if ((i % w + n) / 90 % 2 == 0) 0xFFF6F2EE.toInt() else 0xFFEFE6EA.toInt() }.also { if (stands && n in 20 until 150) write(it, 60, 40, strokes(9, 4), blue, deep) }
            val frames = ArrayList<IntArray>(); val at = ArrayList<Pair<Long, Long>>()
            fun next(k: Int?, q: Double) { val g = ground(frames.size); frames += if (k == null) g else mixed(g, g.clone().also { say(it, k, blue, deep) }, q) }
            repeat(40) { next(null, 0.0) }
            for (k in 1..3) { for (q in rise) next(k, q); val s = frames.size - 4; repeat(22) { next(k, 1.0) }; for (q in rise.reversed()) next(k, q); at += s * f to (frames.size - 1) * f; repeat(12) { next(null, 0.0) } }
            // (each line has words of its own, and so has what stands there)
            val words = listOf("فصل أول", "سأصبح كالريح", "أريدك أن تلمس قلبي", "متهور قليلا جدا")
            val others = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(0, Long.MAX_VALUE)))), null, w, { LetterTrack(w, h, 440_000L, f) }) { l ->
                val k = if (l.letters.none { r -> r.any { p -> p.any { it / w > 60 } } }) 0 else 1 + at.indexOfFirst { l.shotUs in it.first until it.second }; val t = words[k]
                CompletableFuture.completedFuture(ScreenCheck.Said(t, t.length, 0, -0.01, 0, false))
            }
            for ((n, px) in frames.withIndex()) {
                val p = planes(px); val light = ByteArray(w * h); view.light(p.y, p.u, p.v, w, h, light); val grey = YuvArgb.argb(light, ByteArray(p.u.size) { -128 }, ByteArray(p.v.size) { -128 }, w, h, 1)
                others.push(others.lanes[0], n * f, view.picture(light, w, h), ClassicViews.engineLetters(grey, w, h), null, px)
            }
            // (the stretches in which the line itself is there: in the middle, under what stands at the side)
            val found = others.finish(frames.size * f).filter { l -> l.letters.any { r -> r.any { p -> p.any { it / w > 60 } } } }
            assertEquals("$stands", at, found.map { it.startUs to it.endUs })
        }
    }

    private fun row(s: Int, c: Int, o: Int, x0: Int, x1: Int, found: Double, seen: Double, text: String?, y0: Int = 90) = FilmColours.Row(s * 1_000_000L, three(c), three(o), 20, intArrayOf(x0, y0, x1, y0 + 24), found.toFloat(), seen.toFloat(), text)
    private val white = 0xFFFAFAFA.toInt(); private val black = 0xFF101010.toInt(); private val pink = 0xFFEEC8DC.toInt(); private val brown = 0xFF6C4C48.toInt()

    @Test fun `a film whose lines are found is gone through as always`() {
        val rows = List(40) { k -> row(20 + 9 * k, white, black, 320 - 60 - k * 3, 319 + 60 + k * 3, 0.97, 1.0, null) } + row(700, 0xFF1C2040.toInt(), white, 200, 440, 0.0, 0.9, null)
        assertTrue(FilmColours.told(rows, w).nothing)
    }

    @Test fun `the dialogue's own colours, when some of its lines are found in part`() {
        val rows = List(40) { k -> val bad = k % 8 == 3; row(20 + 9 * k, pink, brown, 320 - 60 - k * 3, 319 + 60 + k * 3, if (bad) 0.4 else 0.98, 1.0, if (bad) "ذلك يشبهك كثيرا" else null) }
        val t = FilmColours.told(rows, w); assertNotNull(t.dialogue); assertTrue(t.others.isEmpty()); assertArrayEquals(intArrayOf(240, 200, 220), t.dialogue!!.letters)
        assertTrue("one line of forty is no reason", FilmColours.told(rows.mapIndexed { i, r -> if (i == 3 || !r.short) r else FilmColours.Row(r.us, r.letters, r.outline, r.tall, r.box, 1f, 1f) }, w).nothing)
    }

    @Test fun `a song's colours, for the time around it`() {
        val rows = List(40) { k -> row(200 + 9 * k, white, black, 320 - 60 - k * 3, 319 + 60 + k * 3, 0.99, 1.0, null) } + List(5) { k -> row(40 + 12 * k, magenta, yellow, 320 - 90 - 9 * k, 319 + 90 + 9 * k, 0.1, 0.96, "سأصبح كالريح") }
        val t = FilmColours.told(rows, w); assertNull(t.dialogue); assertEquals(1, t.others.size); assertEquals(listOf(0L, 148L), t.others[0].spans.single().map { it / 1_000_000 })
    }

    @Test fun `a song in letters darker than their outline, whose outline the engine finds`() {
        val lines = List(40) { k -> row(200 + 9 * k, white, black, 320 - 60 - k * 3, 319 + 60 + k * 3, 0.99, 1.0, null) }; val words = listOf("سأصبح كالريح", "أريدك أن تلمس قلبي", "متهور قليلا", "بعض الأيام")
        fun song(said: List<String>) = said.mapIndexed { k, t -> row(20 + 12 * k, magenta, yellow, 320 - 90 - 9 * k, 319 + 90 + 9 * k, 1.0, 1.0, t) }
        val t = FilmColours.told(lines + song(words), w); assertNull(t.dialogue); assertEquals(1, t.others.size); assertEquals(listOf(0L, 116L), t.others[0].spans.single().map { it / 1_000_000 })
        assertTrue("a sign of the scene", FilmColours.told(lines + song(List(4) { words[0] }), w).nothing); assertTrue(FilmColours.told(lines + song(words.take(2)), w).nothing)
        // the dialogue in such letters is followed as it always was
        assertTrue(FilmColours.told(List(40) { k -> row(20 + 9 * k, magenta, yellow, 320 - 60 - k * 3, 319 + 60 + k * 3, 1.0, 1.0, words[k % 4]) }, w).nothing)
    }

    @Test fun `lines of one width do not stand in one place`() {
        // a short clip: four of the dialogue's lines are as wide as the song's
        val lines = List(12) { k -> row(5 + 6 * k, white, black, 320 - 60 - k % 3, 319 + 60 + k % 3, 0.99, 1.0, null) }
        val song = listOf("سأصبح كالريح", "متهور قليلا", "بعض الأيام").mapIndexed { k, t -> row(80 + 6 * k, magenta, yellow, 320 - 60 - k, 319 + 60 + k, 0.2, 1.0, t) }
        assertEquals(1, FilmColours.told(lines + song, w).others.size)
    }

    @Test fun `the outline of a song's line gives way to the line`() {
        val view = ColourView(three(magenta), three(yellow)); assertEquals(2, view.found.size); assertEquals(1, ColourView(three(white), three(black)).found.size)
        val px = IntArray(w * h) { 0xFF202020.toInt() }
        fun line(a: Long, b: Long, c: Int) = LetterTrack.Line(a, b, px, 100, intArrayOf(200, 60, 440, 90), inks = listOf(three(c) + intArrayOf(30, 200, 60, 440, 90)), own = true)
        fun lines(outline: LetterTrack.Line, whole: LetterTrack.Line): List<Pair<Long, Long>> {
            val o = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(0, 90_000_000)))), three(white), w, { LetterTrack(w, h, 440_000L, f) }) { said(true) }
            o.takeForTest(o.lanes[0], listOf(whole)); assertTrue(o.holds(outline)); return o.finish(90_000_000).map { it.startUs to it.endUs }
        }
        // the scene behind became as light as the outline; and where the scene is as dark as the letters, the outline alone stays
        assertEquals(listOf(5_000_000L to 9_000_000L), lines(line(5_000_000, 7_600_000, yellow), line(5_000_000, 9_000_000, magenta)))
        assertEquals(listOf(5_000_000L to 9_000_000L), lines(line(5_000_000, 9_000_000, yellow), line(5_000_000, 7_000_000, magenta)))
        // a line of the dialogue at that time stays
        assertEquals(listOf(5_000_000L to 7_600_000L), lines(line(5_000_000, 7_600_000, white), line(5_000_000, 8_000_000, magenta)))
    }

    @Test fun `neither a site's name in the corner, nor what stands in one place, nor foreign words`() {
        val lines = List(20) { k -> row(200 + 20 * k, white, black, 320 - 60 - k * 5, 319 + 60 + k * 5, 0.99, 1.0, null) }
        val corner = List(60) { k -> row(10 + 10 * k, white, 0xFF808A90.toInt(), 14, 76, if (k % 9 == 0) 0.3 else 0.9, 1.0, if (k % 9 == 0) "أسيا تو أونلاين" else null, 78) }
        val middle = List(30) { k -> row(5 + 15 * k, 0xFF30A0E0.toInt(), 0xFFFFFFFF.toInt(), 280, 360, 0.0, 1.0, "أفلام", 20) }
        val foreign = List(6) { k -> row(50 + 9 * k, magenta, yellow, 320 - 90 - 9 * k, 319 + 90 + 9 * k, 0.1, 0.96, null) }
        assertTrue(FilmColours.told(lines + corner + middle + foreign, w).nothing)
    }

    @Test fun `a line found by its colours gives way to one that is there already, and takes the place of a part of it`() {
        fun t(a: Int, b: Int) = longArrayOf(a * 1000L, b * 1000L)
        assertEquals(listOf(0, 2), OtherLines.chosen(listOf(t(0, 100), t(200, 300), t(400, 500)), listOf(t(190, 310))))
        assertEquals("the longer of two on one place", listOf(1), OtherLines.chosen(listOf(t(0, 40), t(0, 100)), emptyList()))
        assertEquals(listOf(0), OtherLines.chosen(listOf(t(0, 100)), listOf(t(60, 200))))
    }

    @Test fun `while a song's colours are followed the area's lines wait, and only the dialogue's stay beside it`() {
        val view = ColourView(three(magenta), three(yellow)); val px = IntArray(w * h) { 0xFF202020.toInt() }
        fun line(a: Long, b: Long, own: Boolean, c: Int) = LetterTrack.Line(a, b, px, 100, intArrayOf(200, 60, 440, 90), inks = listOf(three(c) + intArrayOf(30, 200, 60, 440, 90)), own = own)
        val answers = HashMap<Long, Boolean>()
        val o = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(1_000_000, 9_000_000)))), three(white), w, { LetterTrack(w, h, 440_000L, f) }) { l -> said(answers[l.startUs] == true) }
        assertTrue("before the song", !o.holds(line(0, 900_000, true, white)))
        answers[2_000_000] = true; answers[4_000_000] = false; answers[6_000_000] = true
        assertTrue(o.holds(line(2_000_000, 3_000_000, true, white))); assertTrue(o.holds(line(4_000_000, 5_000_000, false, white))); assertTrue(o.holds(line(6_000_000, 7_000_000, true, 0xFFA04080.toInt())))
        // (nothing was found by its colours: all of them are given after all)
        assertEquals(listOf(2_000_000L, 4_000_000L, 6_000_000L), o.finish(10_000_000).map { it.startUs })
    }

    @Test fun `on rows the dialogue's colours show nothing of, the letters are the usual way's`() {
        fun mask(vararg r: IntArray) = IntArray(w * h) { -1 }.also { m -> for (q in r) for (y in q[1]..q[3]) for (x in q[0]..q[2]) m[y * w + x] = 0xFF000000.toInt() }
        val word = intArrayOf(300, 80, 340, 100); val dot = intArrayOf(310, 74, 313, 77); val shape = intArrayOf(20, 10, 60, 30); val line = intArrayOf(100, 80, 500, 100)
        // a word it does not see, its dot with it; a shape of the scene on other rows stays
        assertArrayEquals(mask(shape, word, dot), ColourView.rows(mask(shape), mask(word, dot), w))
        // rows it sees a line on are its own, whatever part of that line the usual way has
        val seen = mask(line); assertTrue(ColourView.rows(seen, mask(word, dot), w) === seen)
        assertTrue(ColourView.rows(null, seen, w) === seen); assertTrue(ColourView.rows(seen, null, w) === seen); assertNull(ColourView.rows(null, null, w))
    }

    @Test fun `a line of the dialogue shown by a song's colours is no line of the song`() {
        val view = ColourView(three(magenta), three(yellow)); val pink = 0xFFF0C8DC.toInt()
        // a line in the dialogue's pink, seen by the song's colours in two pieces; and the dialogue's own tracker, which had a letter of it
        val shown = IntArray(w * h) { 0xFF303030.toInt() }.also { say(it, 1, pink, 0xFF6C4C48.toInt()) }; val at = (60 until 90).flatMap { y -> (300..303).map { x -> y * w + x } }.toIntArray()
        for (i in at) shown[i] = pink
        fun piece(a: Long, b: Long) = LetterTrack.Line(a, b, IntArray(w * h) { -1 }, 100, intArrayOf(280, 60, 360, 90), inks = listOf(three(white) + intArrayOf(30, 280, 60, 360, 90)), letters = listOf(listOf(at)), came = shown)
        val own = LetterTrack.Line(2_000_000, 5_000_000, shown, 40, intArrayOf(300, 60, 303, 90), inks = listOf(three(pink) + intArrayOf(30, 300, 60, 303, 90)), letters = listOf(listOf(at)))
        fun lines(c: Int): List<Pair<Long, Long>> {
            val o = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(0, 9_000_000)))), three(c), w, { LetterTrack(w, h, 440_000L, f) }) { said(true, whole = true) }
            o.takeForTest(o.lanes[0], listOf(piece(2_000_000, 4_300_000), piece(4_600_000, 5_000_000))); assertTrue(o.holds(own)); return o.finish(9_000_000).map { it.startUs to it.endUs }
        }
        assertEquals(listOf(2_000_000L to 5_000_000L), lines(pink))
    }

    @Test fun `parts of one lyric are one line, and a picture of its coming is none`() {
        val view = ColourView(three(magenta), three(yellow)); val px = IntArray(w * h) { 0xFF202020.toInt() }; val said = HashMap<Long, String>()
        fun line(a: Double, b: Double, text: String, own: Boolean = false): LetterTrack.Line { said[(a * 1e6).toLong()] = text; return LetterTrack.Line((a * 1e6).toLong(), (b * 1e6).toLong(), px, 100, intArrayOf(200, 60, 440, 90), inks = listOf(three(magenta) + intArrayOf(30, 200, 60, 440, 90)), own = own) }
        val o = OtherLines(listOf(FilmColours.Other(view, listOf(longArrayOf(0, 90_000_000)))), three(white), w, { LetterTrack(w, h, 440_000L, f) }) { l -> val t = said[l.startUs]!!; CompletableFuture.completedFuture(ScreenCheck.Said(t, t.count { it.isLetter() }, 0, if (t.length < 4) -6.0 else -0.05)) }
        o.takeForTest(o.lanes[0], listOf(line(10.0, 15.0, "أريدك أن تلمس قلبي"), line(15.0, 15.1, "أريرك أنه تلمس قلي"), line(15.1, 15.4, "أريدل أن تلمس قلبي"), line(15.6, 20.0, "إذا باستطاعتي الوصول إلى الهدف"),
            line(20.0, 24.0, "سآخذ طريقا طويلا نحوه"), line(42.5, 47.0, "مظهر حياتك ينظر للأعلى"), line(61.2, 63.0, "غبية أحب كل النساء")))
        // the area's own way: a few letters as a line comes; the last line for longer than its colours show it; and another by a hair
        for (l in listOf(line(42.05, 42.4, "ار"), line(60.0, 63.3, "غبية احب كل النساء"), line(19.9, 24.05, "سآخذ طريقا طويلا نحوه"))) assertTrue(o.holds(l))
        assertEquals(listOf(10.0 to 15.4, 15.6 to 20.0, 20.0 to 24.0, 42.5 to 47.0, 60.0 to 63.3), o.finish(90_000_000).map { it.startUs / 1e6 to it.endUs / 1e6 })
        assertTrue(OtherLines.alike("نعم، لكن", "نعم لكن...")); assertTrue(!OtherLines.alike("نعم", "لا")); assertTrue(!OtherLines.alike("سأصبح كالريح", "سأقول وداعا"))
    }
}
