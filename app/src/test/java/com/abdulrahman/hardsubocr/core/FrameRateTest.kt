package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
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
}
