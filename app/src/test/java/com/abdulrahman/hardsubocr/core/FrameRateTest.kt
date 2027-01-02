package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class FrameRateTest {
    /** [n] frames from [from] on; [ms]: times written in whole milliseconds, as Matroska has them. */
    private fun film(fps: Double, n: Int = 160, from: Int = 0, ms: Boolean = false) =
        LongArray(n) { k -> val t = (from + k) * 1_000_000 / fps; if (ms) Math.round(t / 1000) * 1000 else Math.round(t) }

    /** As they lie in a file: a frame that others lean on comes before them. */
    private fun stored(t: LongArray): LongArray {
        val o = ArrayList<Long>()
        o += t[0]
        var k = 1
        while (k < t.size) { val end = minOf(k + 3, t.size - 1); o += t[end]; for (j in k until end) o += t[j]; k = end + 1 }
        return o.toLongArray()
    }

    @Test fun theUsualRatesHoweverTheTimesAreWritten() {
        for (fps in listOf(24_000 / 1001.0, 24.0, 25.0, 30_000 / 1001.0, 30.0, 50.0, 60_000 / 1001.0, 60.0, 120.0)) for (ms in listOf(false, true)) {
            for (n in listOf(96, 160)) {
                val f = FrameRate.of(listOf(stored(film(fps, n, 0, ms)), stored(film(fps, 96, 40_000, ms))))!!
                assertTrue("$fps ms=$ms", f.steady)
                assertEquals("$fps ms=$ms n=$n", fps, f.fps, 0.0001)
            }
        }
    }

    @Test fun aFilmThatSaysAHundredAndTwentyAndIsNot() {
        val f = FrameRate.of(listOf(stored(film(25.0)), stored(film(25.0, 96, 60_000))))
        assertEquals(25.0, f!!.fps, 0.0001)
        assertEquals(25.0, FrameRate.countBy(120.0, f), 0.0001)
        assertEquals("25", FrameRate.text(f.fps, f.steady))
    }

    @Test fun aFileThatIsRightEnoughIsCountedByAsBefore() {
        val f = FrameRate.of(listOf(stored(film(24_000 / 1001.0))))
        assertEquals(24.0, FrameRate.countBy(24.0, f), 0.0)
        assertEquals("23.976", FrameRate.text(f!!.fps))
        assertEquals(30.0, FrameRate.countBy(30.0, FrameRate.of(listOf(film(30_000 / 1001.0)))), 0.0)
        // nothing to be read of the frames: the file's word stands
        assertEquals(25.0, FrameRate.countBy(25.0, null), 0.0)
        // a file that says nothing
        assertEquals(25.0, FrameRate.countBy(0.0, FrameRate.of(listOf(film(25.0)))), 0.0001)
        assertEquals("29.97", FrameRate.text(30_000 / 1001.0)); assertEquals("59.94", FrameRate.text(60_000 / 1001.0)); assertEquals("24", FrameRate.text(24.0))
    }

    @Test fun someFramesLeftOut() {
        val r = Random(4)
        val t = film(24_000 / 1001.0, 220).filter { r.nextInt(20) != 0 }.toLongArray()
        val f = FrameRate.of(listOf(t))!!
        assertTrue(f.steady)
        assertEquals(24_000 / 1001.0, f.fps, 0.0001)
        // a film of 23.976 inside a file of 119.88 places to the second: a frame every fifth of them
        assertEquals("23.976", FrameRate.text(FrameRate.of(listOf(LongArray(150) { it * 5L * 1_001_000 / 120 }))!!.fps))
    }

    @Test fun framesThatDoNotComeEvenly() {
        val r = Random(9)
        var at = 0L
        val t = LongArray(200) { at += 16_000 + r.nextInt(50_000); at }
        val f = FrameRate.of(listOf(t))!!
        assertFalse(f.steady)
        val mean = 199 * 1e6 / (t.last() - t.first())
        assertTrue("${f.fps} of $mean", abs(f.fps - mean) < 1.2)
        assertTrue(FrameRate.text(f.fps, false).length <= 4)
    }

    @Test fun tooFewToTell() {
        assertNull(FrameRate.of(listOf(longArrayOf(0, 40_000, 80_000))))
        assertNull(FrameRate.of(emptyList()))
        // (two fields of one picture at one time count once)
        assertEquals(25.0, FrameRate.of(listOf(film(25.0).flatMap { listOf(it, it) }.toLongArray()))!!.fps, 0.0001)
    }

    // 3.0.58: films whose still frames were left out

    /** Frames of [fps], of which those stay that [stays] says, their times cut to thousandths of a second as WMV and RealVideo have them ([ms]). */
    private fun left(fps: Double, n: Int, ms: Boolean, stays: (Int) -> Boolean) =
        LongArray(n) { it.toLong() }.filter { stays(it.toInt()) }.map { (it * 1_000_000 / fps).let { us -> if (ms) (us / 1000).toLong() * 1000 else us.toLong() } }.toLongArray()

    @Test
    fun a_film_whose_still_frames_were_left_out_has_the_rate_it_was_made_at() {
        val r = java.util.Random(3)
        for (fps in listOf(24_000 / 1001.0, 25.0, 30_000 / 1001.0, 15.0)) for (ms in listOf(false, true)) {
            var hold = 0
            val t = left(fps, 700, ms) { if (hold == 0) { hold = r.nextInt(5); true } else { hold--; false } }
            for (said in listOf(fps, 0.0, 1000.0, 23.0)) {
                val f = FrameRate.beat(listOf(t), said)
                assertNotNull("$fps, said $said, in thousandths: $ms", f)
                assertEquals("$fps, said $said, in thousandths: $ms", fps, f!!.fps, 0.01)
            }
        }
    }

    @Test
    fun a_film_with_all_its_frames_keeps_its_rate() {
        for (fps in listOf(24_000 / 1001.0, 24.0, 25.0, 30.0, 60_000 / 1001.0)) assertEquals(fps, FrameRate.beat(listOf(left(fps, 200, false) { true }), 0.0)!!.fps, 0.001)
        // an AVI of 600 «frames» a second, most of them nothing, holds one of 23.976: each frame twenty-five of them, and one in forty twenty-six
        val sixths = LongArray(200) { Math.round(it * 1_001_000 / 24_000.0 * 0.6) * 1_000_000 / 600 }
        for (said in listOf(600.0, 0.0, 24_000 / 1001.0)) assertEquals("in six-hundredths, said $said", 24_000 / 1001.0, FrameRate.beat(listOf(sixths), said)!!.fps, 0.001)
        assertEquals("a rate no film is made at, but the file says it", 10.0, FrameRate.beat(listOf(left(10.0, 100, true) { true }), 10.0)!!.fps, 0.01)
    }

    @Test
    fun a_film_of_no_even_rate_has_what_most_of_its_frames_are_apart() {
        val r = java.util.Random(5); var at = 0L
        val f = FrameRate.beat(listOf(LongArray(200) { at += if (it % 20 == 0) 900_000 else 20_000 + r.nextInt(50_000); at }), 30.0)!!
        assertFalse(f.steady); assertEquals(22.2, f.fps, 2.0)
        assertNull("too few to tell", FrameRate.beat(listOf(longArrayOf(0, 41_708, 83_417)), 23.976))
    }

    @Test
    fun a_film_whose_frames_are_never_one_step_apart_is_not_of_that_rate() {
        // a film of 24 on a disc of 29.97: each frame for two fields, then three
        var at = 0.0
        val fields = LongArray(200) { at += (if (it % 2 == 0) 2 else 3) * 1_001_000 / 60.0; at.toLong() }
        for (said in listOf(30_000 / 1001.0, 60_000 / 1001.0, 24_000 / 1001.0)) FrameRate.beat(listOf(fields), said)!!.let { assertFalse(it.steady); assertEquals(23.976, it.fps, 0.1) }
        // but a film drawn on threes, in a file that says 30 of it and holds a third of its frames
        FrameRate.beat(listOf(LongArray(200) { it * 100_000L }), 30.0)!!.let { assertTrue(it.steady); assertEquals(30.0, it.fps, 0.001) }
        // an AVI of 119.88 that holds one of 23.976, and one that holds that and one of 29.97
        val tick = 1_001_000 / 120.0
        FrameRate.beat(listOf(LongArray(200) { (it * 5 * tick).toLong() }), 120_000 / 1001.0)!!.let { assertTrue(it.steady); assertEquals(23.976, it.fps, 0.001) }
        FrameRate.beat(listOf(LongArray(200) { (it * 5 * tick).toLong() }, LongArray(200) { (it * 4 * tick).toLong() }), 120_000 / 1001.0)!!.let { assertFalse(it.steady); assertEquals(26.6, it.fps, 0.5) }
    }
}
