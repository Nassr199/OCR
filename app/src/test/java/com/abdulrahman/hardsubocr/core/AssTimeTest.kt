package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** 3.0.62: a time of thousandths in a script of hundredths: as near as Aegisub has it, and the line on the frames it was on. */
class AssTimeTest {
    @Test fun the_nearest_hundredth_a_half_up() {
        // (libaegisub: (time + 5) - (time + 5) % 10)
        for (t in 0L..2_000L) assertEquals((t + 5) - (t + 5) % 10, AssTime.near(t))
        assertEquals(0, AssTime.near(-7))
        assertEquals("0:00:03.99", AssTime.text(3_986)); assertEquals("0:02:12.88", AssTime.text(132_882)); assertEquals("0:02:12.89", AssTime.text(132_885))
        assertEquals("1:00:00.00", AssTime.text(3_599_996)); assertEquals("0:00:00.00", AssTime.text(-5)); assertEquals("11:59:59.99", AssTime.text(43_199_994))
        // what is a hundredth already stays what it is
        for (t in 0L..5_000L step 10) { assertEquals(t, AssTime.near(t)); assertEquals(t, AssTime.fit(t, AssTime.Frames(3.7, 41.708))) }
    }

    private val rates = listOf(24_000 / 1001.0, 24.0, 25.0, 30_000 / 1001.0, 30.0, 50.0, 60_000 / 1001.0, 60.0)
    /** When a frame is shown, ms: a time that is whole is not a hair less. */
    private fun at(n: Int, step: Double) = n * step + 1e-6
    /** The first frame a player has a line on from the time [ms] on: those that cut their own time down, and those that round it. */
    private fun first(ms: Long, step: Double, rounds: Boolean): Int { var n = floor(ms / step).toInt() - 2; while (at(n, step).let { if (rounds) it.roundToLong() else it.toLong() } < ms) n++; return n }

    /** The times of a line taken half way between two frames, as Aegisub does (and the engine did from 3.0.51 to 3.0.63): the nearest hundredth is on the same frames, whatever is known of the film. */
    @Test fun half_way_between_frames_it_is_the_nearest() {
        for (r in rates) { val step = 1000 / r; for (n in 1..4_000) { val t = ((n - 0.5) * step).roundToLong(); val c = AssTime.fit(t, AssTime.Frames(0.0, step)); assertEquals(AssTime.near(t), c); for (w in listOf(true, false)) assertEquals(n, first(c, step, w)) } }
    }

    /** A time taken from a frame of the film: never a frame later, whichever way it was made whole, nor one earlier. */
    @Test fun on_a_frame_it_stays_on_that_frame() {
        var late = 0
        for (r in rates) {
            val step = 1000 / r
            for (n in 2..4_000) for (t in listOf(at(n, step).toLong(), at(n, step).roundToLong()).distinct()) {
                if (t % 10 == 0L) continue
                val c = AssTime.fit(t, AssTime.Frames(0.0, step))
                assertTrue(abs(c - t) < 10)
                for (w in listOf(true, false)) assertEquals("$r fps, frame $n, $t to $c", n, first(c, step, w))
                if (first(AssTime.near(t), step, false) != n) late++
            }
        }
        assertTrue("(and the nearest alone would be late for many: $late)", late > 8_000)
    }

    /** Whatever the time, the line comes on the frame it came on. */
    @Test fun any_time_keeps_its_frame() {
        val step = 1001 / 30.0
        var kept = 0; var moved = 0
        for (t in 1_000L..61_000L) {
            val c = AssTime.fit(t, AssTime.Frames(0.0, step))
            // (one just after a frame is that frame's own: not looked at here)
            val after = t - floor(t / step) * step
            if (after < 1.5 || step - after < 1.5) continue
            assertEquals("$t to $c", first(t, step, true), first(c, step, true)); kept++
            if (first(AssTime.near(t), step, true) != first(t, step, true)) moved++
        }
        assertTrue("$kept", kept > 50_000); assertTrue("(the nearest alone moves some: $moved)", moved > 1_000)
    }

    /** With no film there, a subtitle whose times all lie on frames tells which ones; one of any other times tells none. */
    @Test fun the_frames_a_subtitle_tells() {
        val dice = java.util.Random(7)
        for (r in rates) {
            val step = 1000 / r; val at = List(60) { 30L + dice.nextInt(90_000) }
            for (whole in listOf<(Double) -> Long>({ it.toLong() }, { it.roundToLong() })) assertEquals("$r", step, AssTime.Frames.of(at.take(30).map { whole(at(it.toInt(), step)) }, at.drop(30).map { whole(at(it.toInt(), step)) })!!.step, 1e-4)
            // half way between two, and an end a thousandth less, as the extraction wrote them from 3.0.51 to 3.0.63
            assertEquals("$r", null, AssTime.Frames.of(at.take(30).map { ((it - 0.5) * step).roundToLong() }, at.drop(30).map { ((it - 0.5) * step).roundToLong() - 1 }))
        }
        assertEquals(null, AssTime.Frames.of(List(30) { dice.nextInt(5_000_000).toLong() }, List(30) { dice.nextInt(5_000_000).toLong() })); assertEquals(null, AssTime.Frames.of(List(5) { it * 1_000L }, emptyList()))
    }

    /** Lines that follow one another still do, and none overlaps another. */
    @Test fun the_order_of_times_stays() {
        for (f in listOf(null, AssTime.Frames(12.4, 1001 / 24.0), AssTime.Frames(0.0, 1000 / 60.0), AssTime.Frames(12.4, 1001 / 24.0, true), AssTime.Frames.UNEVEN)) { var was = 0L; for (t in 0L..80_000L) { val c = AssTime.fit(t, f); assertTrue("$t", c >= was); was = c } }
    }
}
