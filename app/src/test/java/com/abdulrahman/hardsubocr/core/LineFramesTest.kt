package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.roundToLong

/** 3.0.64: a subtitle's own times tell the frames they were taken from, whatever the film's rate, and none where they were not. */
class LineFramesTest {
    private class Lines(val starts: List<Long>, val ends: List<Long>, val frames: List<Pair<Int, Int>>)

    /** [n] lines of a film of one frame every [step] ms, the first of them at [first]: when each is seen first, and no more. */
    private fun lines(n: Int, step: Double, first: Double, dice: Random, less: Int = 0, half: Boolean = false, whole: (Double) -> Long = { it.toLong() }): Lines {
        var k = dice.nextInt(900)
        val f = List(n) { val a = k + 1 + if (dice.nextInt(3) == 0) 0 else dice.nextInt((8_000 / step).toInt()); val b = a + (300 / step).toInt() + dice.nextInt((4_000 / step).toInt()); k = b; a to b }
        fun at(x: Int) = first + (x - if (half) 0.5 else 0.0) * step + 1e-6
        return Lines(f.map { whole(at(it.first)) }, f.map { whole(at(it.second)) - less }, f)
    }

    /** The film's frames are where they are said to be, all through it. */
    private fun right(what: String, l: Lines, step: Double, first: Double) {
        val f = AssTime.Frames.of(l.starts, l.ends)
        assertNotNull(what, f); f!!
        for ((a, b) in l.frames) for (x in listOf(a, b)) {
            val t = first + x * step; val off = (t - f.at) - Math.rint((t - f.at) / f.step) * f.step
            assertTrue("$what: $off ms off at $t, one every ${f.step} from ${f.at}", abs(off) < 1.3)
        }
        // and a line written in hundredths is on the very frames it was on
        for ((k, e) in l.frames.withIndex()) for ((t, x) in listOf(l.starts[k] to e.first, l.ends[k] to e.second)) {
            val c = AssTime.fit(t, f); val at = first + x * step + 1e-6
            // (one rounded up to a hundredth is that hundredth already)
            assertTrue("$what: $t to $c, its frame at $at", (c <= at || c == t && t - at < 0.51) && c > at - step + 1e-3)
        }
    }

    @Test fun the_films_people_have() {
        val dice = Random(3)
        for (fps in listOf(24_000 / 1001.0, 23.976, 23.98, 24.0, 25.0, 29.97, 30_000 / 1001.0, 30.0, 18.0, 12.5, 15.0, 50.0, 60_000 / 1001.0, 60.0)) for (n in listOf(6, 40, 400, 1500)) {
            val step = 1000 / fps
            for (first in listOf(0.0, 21.0, 83.4, 5.3)) { right("$fps fps, $n lines, from $first", lines(n, step, first, dice), step, first) }
            right("$fps fps, $n lines, rounded", lines(n, step, 0.0, dice) { it.roundToLong() }, step, 0.0)
            right("$fps fps, $n lines, an end a thousandth less", lines(n, step, 0.0, dice, less = 1), step, 0.0)
        }
    }

    @Test fun a_film_of_any_rate() {
        val dice = Random(11)
        repeat(300) { val step = 17.0 + dice.nextDouble() * 80; val first = dice.nextDouble() * 200; val n = 60 + dice.nextInt(900); right("one every $step from $first, $n lines", lines(n, step, first, dice), step, first) }
    }

    @Test fun some_lines_set_by_hand_change_nothing_for_the_others() {
        val dice = Random(5)
        for (fps in listOf(23.98, 24_000 / 1001.0, 25.0, 19.37)) repeat(20) {
            val step = 1000 / fps; val l = lines(300, step, 0.0, dice)
            val s = l.starts.toMutableList(); val e = l.ends.toMutableList()
            repeat(20) { val k = dice.nextInt(300); s[k] += dice.nextInt(200) - 100L; e[dice.nextInt(300)] += dice.nextInt(200) - 100L }
            val f = AssTime.Frames.of(s, e); assertNotNull("$fps", f)
            for ((k, x) in l.frames.withIndex()) if (s[k] == l.starts[k]) { val c = AssTime.fit(s[k], f); val at = x.first * step + 1e-6; assertTrue("$fps: ${s[k]} to $c, its frame at $at", c <= at && c > at - step) }
        }
    }

    @Test fun other_times_tell_none() {
        val dice = Random(9)
        // set by ear
        repeat(200) { var t = 0L; val s = ArrayList<Long>(); val e = ArrayList<Long>(); repeat(20 + dice.nextInt(600)) { t += dice.nextInt(3000); s += t; t += 400 + dice.nextInt(4000); e += t }; assertNull(AssTime.Frames.of(s, e)) }
        // of a film whose frames come unevenly
        repeat(50) { var t = 0.0; val s = ArrayList<Long>(); val e = ArrayList<Long>(); fun on(n: Int) = repeat(n) { t += if (dice.nextInt(4) == 0) 16.683 + dice.nextDouble() * 40 else 33.367 }
            repeat(400) { on(1 + dice.nextInt(60)); s += t.toLong(); on(10 + dice.nextInt(80)); e += t.toLong() }
            assertNull(AssTime.Frames.of(s, e)) }
        // the app's own of 3.0.51 to 3.0.63, half-way between two frames
        for (fps in listOf(24_000 / 1001.0, 25.0, 30.0, 60.0, 18.0)) repeat(10) { val l = lines(300, 1000 / fps, 0.0, dice, less = 1, half = true); assertNull("$fps", AssTime.Frames.of(l.starts, l.ends)) }
        assertEquals(null, AssTime.Frames.of(List(5) { it * 1_000L }, List(5) { it * 1_000L + 500 }))
    }
}
