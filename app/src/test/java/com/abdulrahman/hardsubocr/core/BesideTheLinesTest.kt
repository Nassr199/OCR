package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.60: what stands on the picture beside the subtitle's lines ([Standing]), and dark lines on a light ground
 * ([LetterTrack.other]). Synthetic frames only, as in [LetterTrackTest].
 */
class BesideTheLinesTest {
    private val w = 640
    private val h = 108
    private val f = 41_708L
    private val fill = 0xFFE8D8D8.toInt()

    private fun scene(kind: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        val g = when (kind) { 0 -> 60 + x * 60 / w; 1 -> if ((y / 9) % 2 == 0) 95 else 75; else -> if ((x / 37 + y / 23) % 2 == 0) 100 else 55 }
        (0xFF shl 24) or (g shl 16) or (g shl 8) or g
    }

    private fun write(px: IntArray, x0: Int, y0: Int, strokes: List<Int>, fill: Int = this.fill, outline: Int = 0xFF101010.toInt()) {
        var x = x0
        for (hgt in strokes) {
            for (y in y0 - hgt - 2 until y0 + 2) for (xx in x - 2 until x + 6) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = outline
            for (y in y0 - hgt until y0) for (xx in x until x + 4) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = fill
            x += 12
        }
    }

    private fun strokes(n: Int, k: Int) = List(n) { intArrayOf(30, 14, 22, 14, 30)[(it * (k % 3 + 1) + k) % 5] }
    /** Line [k]: a number of letters of its own, centred. */
    private fun say(px: IntArray, k: Int, y0: Int = 90) { val n = 6 + k * 5 % 12; write(px, 320 - (n * 12 - 8) / 2, y0, strokes(n, k)) }

    /** [lines] lines of 30 frames, 8 without between, after [before] without any: the film's frames, and when each line is there. */
    private fun film(lines: Int, before: Int, extra: (IntArray, Int) -> Unit = { _, _ -> }): Pair<List<IntArray>, List<Pair<Long, Long>>> {
        val out = ArrayList<IntArray>(); val at = ArrayList<Pair<Long, Long>>()
        fun add(k: Int?) { val n = out.size; out.add(scene((n / 90) % 3).also { px -> extra(px, n); if (k != null) say(px, k) }) }
        repeat(before) { add(null) }
        for (k in 0 until lines) { val s = out.size; repeat(30) { add(k) }; at.add(s * f to out.size * f); repeat(8) { add(null) } }
        return out to at
    }

    private fun run(frames: List<IntArray>): List<LetterTrack.Line> {
        val t = LetterTrack(w, h, 440_000L, f); val out = ArrayList<LetterTrack.Line>()
        for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.engineLetters(px, w, h))
        return out + t.finish(frames.size * f)
    }

    /** The light lines and the dark ones of the same frames, as a scan that looks for both gives them. */
    private fun both(frames: List<IntArray>): Pair<List<LetterTrack.Line>, List<LetterTrack.Line>> {
        val a = LetterTrack(w, h, 440_000L, f); val b = LetterTrack(w, h, 440_000L, f).also { it.dark = true }
        a.other = b; b.other = a
        val light = ArrayList<LetterTrack.Line>(); val dark = ArrayList<LetterTrack.Line>()
        for ((n, px) in frames.withIndex()) {
            light += a.push(n * f, px, ClassicViews.engineLetters(px, w, h))
            val neg = Negative.of(px); dark += b.push(n * f, neg, ClassicViews.engineLetters(neg, w, h))
        }
        light += a.finish(frames.size * f); dark += b.finish(frames.size * f)
        return light to dark
    }

    private fun times(l: List<LetterTrack.Line>) = l.map { it.startUs to it.endUs }

    /**
     * A translator's logo in the subtitle's own colour at the far left of its rows, there before the first word: it was the
     * first line, and all that came on its rows a part of it (a drama's first two minutes: one line instead of 26).
     */
    @Test
    fun a_logo_on_the_lines_rows_neither_hides_nor_joins_them() {
        val (frames, at) = film(20, 60) { px, _ -> write(px, 24, 92, listOf(26, 26, 18, 26, 18, 26)) }
        val lines = run(frames)
        assertEquals(at, times(lines))
        // it is known by the end, and told with the lines, so that it is not read with them
        val b = lines.last().marks.single()
        assertTrue(b.joinToString(), b[0] in 22..26 && b[2] in 84..92)
    }

    /** The same logo, coming with the third line and going with the twelfth: the lines are the same. */
    @Test
    fun a_logo_that_comes_later_cuts_no_line() {
        val (frames, at) = film(20, 10) { px, n -> if (n in 100 until 470) write(px, 24, 92, listOf(26, 26, 18, 26, 18, 26)) }
        assertEquals(at, times(run(frames)))
    }

    /** One line that stays long while nothing else is said is a line, and no logo. */
    @Test
    fun a_long_line_is_no_logo() {
        val (some, at) = film(8, 10)
        val from = some.size
        val frames = some + List(600) { scene(it / 90 % 3).also { px -> say(px, 3) } } + List(10) { scene(0) }
        assertEquals(at + listOf(from * f to (from + 600) * f), times(run(frames)))
    }

    /** Light lines come out the same whether dark ones are looked for or not, and their outline is none. */
    @Test
    fun looking_for_dark_lines_changes_no_light_one() {
        val (frames, at) = film(12, 10)
        val alone = run(frames); val (light, dark) = both(frames)
        assertEquals(at, times(alone))
        assertEquals(times(alone), times(light))
        for ((a, b) in alone.zip(light)) assertTrue(a.argb.contentEquals(b.argb))
        assertEquals(emptyList<Pair<Long, Long>>(), times(dark))
    }

    /** Dark lines on a light ground come from the dark tracker with the very times a light one gives, and none from the light. */
    @Test
    fun dark_lines_are_followed_as_light_ones_are() {
        val (frames, at) = film(12, 10)
        val (light, dark) = both(frames.map { Negative.of(it) })
        assertEquals(at, times(dark))
        assertEquals(emptyList<Pair<Long, Long>>(), times(light))
    }

    /** What the lines are drawn as is told as it is on the picture: the texts of the picture are judged by it. */
    @Test
    fun the_look_of_the_lines_is_told_as_it_is_on_the_picture() {
        fun drawn(frames: List<IntArray>, dark: Boolean): IntArray {
            val t = LetterTrack(w, h, 440_000L, f).also { it.dark = dark }
            for ((n, px) in frames.withIndex()) { val q = if (dark) Negative.of(px) else px; t.push(n * f, q, ClassicViews.engineLetters(q, w, h)) }
            return t.drawn()!!.single()
        }
        val (frames, _) = film(12, 10)
        assertEquals(listOf(0xE8, 0xD8, 0xD8, 30, 0), drawn(frames, false).toList())
        assertEquals(listOf(0xFF - 0xE8, 0xFF - 0xD8, 0xFF - 0xD8, 30, 1), drawn(frames.map { Negative.of(it) }, true).toList())
    }

    /** A negative's planes make a negative's picture: the engine is shown what an eye would see. */
    @Test
    fun a_negative_of_the_planes_is_a_negative_of_the_picture() {
        val rnd = java.util.Random(5); val a = 64; val b = 32
        // colours a film has: light 16 to 235, colour near the middle
        val y = ByteArray(a * b) { (16 + rnd.nextInt(220)).toByte() }; val u = ByteArray(a * b / 4) { (118 + rnd.nextInt(20)).toByte() }; val v = ByteArray(a * b / 4) { (118 + rnd.nextInt(20)).toByte() }
        val ny = ByteArray(y.size); val nu = ByteArray(u.size); val nv = ByteArray(v.size)
        Negative.light(y, ny); Negative.colour(u, nu); Negative.colour(v, nv)
        val p = Negative.of(YuvArgb.argb(y, u, v, a, b, 1)); val q = YuvArgb.argb(ny, nu, nv, a, b, 1)
        for (i in p.indices) for (s in listOf(0, 8, 16)) { val d = ((p[i] shr s) and 255) - ((q[i] shr s) and 255); assertTrue("$i: $d", d in -2..2) }
        // and back again
        val back = ByteArray(y.size); Negative.light(ny, back); assertTrue(back.contentEquals(y))
    }
}
