package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.21: the subtitle followed by its own letters. Synthetic frames only (no picture of a release here): light
 * letter strokes in a dark outline, over scenes that change behind them.
 */
class LetterTrackTest {
    private val w = 640
    private val h = 108
    private val f = 41_708L

    /** A scene: a grey gradient, or bands of another grey, or a scene of light shapes in dark lines. */
    private fun scene(kind: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        val g = when (kind) {
            0 -> 60 + x * 60 / w
            1 -> if ((y / 9) % 2 == 0) 95 else 75
            else -> if ((x / 37 + y / 23) % 2 == 0) 100 else 55
        }
        (0xFF shl 24) or (g shl 16) or (g shl 8) or g
    }

    /** Letters: tall and short strokes of [fill] in a 2-pixel dark outline, starting at [x0], line at [y0]. */
    private fun write(px: IntArray, x0: Int, y0: Int, strokes: List<Int>, fill: Int = 0xFFE8D8D8.toInt()) {
        var x = x0
        for (hgt in strokes) {
            for (y in y0 - hgt - 2 until y0 + 2) for (xx in x - 2 until x + 6) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = 0xFF101010.toInt()
            for (y in y0 - hgt until y0) for (xx in x until x + 4) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = fill
            x += 12
        }
    }

    private val lineA = listOf(30, 14, 30, 14, 14, 30, 14, 22, 30, 14)
    private val lineB = listOf(14, 30, 30, 14, 22, 14, 30, 30)

    private fun frame(kind: Int, text: List<Int>?, x0: Int = 260): IntArray = scene(kind).also { if (text != null) write(it, x0, 90, text) }

    private fun run(frames: List<IntArray>): List<LetterTrack.Line> {
        val t = LetterTrack(w, h)
        val out = ArrayList<LetterTrack.Line>()
        for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.letters(px, w, h, byColour = false)?.mask)
        out += t.finish(frames.size * f)
        return out
    }

    /** 3.0.22: the GPU's stage (here its CPU twin) and [ClassicViews.lettersFromRoots] give [ClassicViews.letters]' own mask. */
    @Test
    fun letters_from_the_gpu_stage_are_the_letters() {
        val rnd = java.util.Random(7)
        var compared = 0
        for (k in 0 until 12) {
            val px = when (k % 3) {
                0 -> frame(k % 3, if (k % 2 == 0) lineA else lineB, 120 + k * 17)
                1 -> scene(2).also { write(it, 40, 60, lineA); write(it, 300, 100, lineB, 0xFFF0E060.toInt()) }
                else -> IntArray(w * h) { val g = 30 + rnd.nextInt(200); (0xFF shl 24) or (g shl 16) or ((g * 7 / 8) shl 8) or (g / 2) }
            }
            val want = ClassicViews.letters(px, w, h, byColour = false)?.mask
            val got = ClassicViews.lettersFromRoots(ClassicViews.letterRoots(px, w, h), w, h)
            assertEquals("frame $k", want == null, got == null)
            if (want != null) { assertTrue("frame $k", want.contentEquals(got!!)); compared++ }
        }
        assertTrue(compared >= 8)
    }

    @Test
    fun one_line_over_a_scene_cut_is_one_line() {
        // 12 frames over one scene, 12 over another: the same letters
        val frames = List(12) { frame(0, lineA) } + List(12) { frame(2, lineA) }
        val lines = run(frames)
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].startUs)
        assertEquals(24 * f, lines[0].endUs)
    }

    @Test
    fun another_line_begins_where_the_first_ends() {
        val frames = List(4) { frame(1, null) } + List(10) { frame(0, lineA) } + List(10) { frame(0, lineB, 300) } + List(4) { frame(0, null) }
        val lines = run(frames)
        assertEquals(2, lines.size)
        assertEquals(4 * f, lines[0].startUs); assertEquals(14 * f, lines[0].endUs)
        assertEquals(14 * f, lines[1].startUs); assertEquals(24 * f, lines[1].endUs)
    }

    @Test
    fun letters_shown_for_fewer_frames_than_a_line_needs_are_no_line_and_a_flash_does_not_cut_one() {
        assertTrue(run(List(3) { frame(0, null) } + List(LetterTrack.CONFIRM - 1) { frame(0, lineA) } + List(3) { frame(0, null) }).isEmpty())
        // one white-out frame in the middle of a line: still one line
        val flash = List(8) { frame(0, lineA) } + listOf(IntArray(w * h) { -1 }) + List(8) { frame(0, lineA) }
        assertEquals(1, run(flash).size)
    }
}
