package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs

/** 3.0.64: a player told as mpv tells: each frame as it is taken up, when the one before it has been shown, and no sooner than 50 ms before it is to be shown itself. */
class PictureClockTest {
    private class Word(val place: Double, val told: Double, val shown: Double)

    /** [n] frames of a film of [fps] from the [first] on, [speed] times as fast; [busy]: how late a frame can be taken up, now and then. */
    private fun film(n: Int, fps: Double, speed: Double, dice: Random, busy: Double = 0.0, first: Int = 100, drift: Double = 0.0): List<Word> {
        var before = 1000.0; val zero = before
        return List(n) { k ->
            val place = (first + k + 1) / fps
            val due = zero + (place - first / fps) / speed * (1 + drift)
            val told = maxOf(before + 0.0003 + dice.nextDouble() * 0.0008, due - PictureClock.AHEAD) + if (busy > 0 && dice.nextInt(6) == 0) dice.nextDouble() * busy else 0.0
            val shown = maxOf(due, told + 0.004)
            before = shown
            Word(place, told, shown)
        }
    }

    @Test fun a_frame_is_shown_when_it_is() {
        val dice = Random(4)
        for (fps in listOf(12.5, 18.0, 24_000 / 1001.0, 25.0, 30.0, 50.0, 60.0)) for (speed in listOf(0.5, 1.0, 1.5, 2.0)) {
            if (fps * speed > 90) continue
            val c = PictureClock(); c.stands(100 / fps)
            val off = film(600, fps, speed, dice).map { c.shownAt(it.place, it.told, speed) - it.shown }
            assertTrue("$fps fps at $speed: ${off.min()} to ${off.max()}", off.all { abs(it) < 0.0025 })
        }
    }

    /** A frame taken up late is shown when it was to be, and the next ones are not put off by it. */
    @Test fun a_busy_phone_moves_nothing() {
        val dice = Random(8); val c = PictureClock(); c.stands(100 / 24.0)
        val words = film(900, 24.0, 1.0, dice, busy = 0.025)
        val off = words.map { c.shownAt(it.place, it.told, 1.0) - it.shown }
        assertTrue("${off.min()} to ${off.max()}", off.drop(6).all { abs(it) < 0.0045 })
        // (what the word alone would be out by)
        assertTrue(words.map { it.shown - it.told }.average() > 0.035)
    }

    /** The sound's clock is not the phone's: a film a thousandth slower is followed. */
    @Test fun the_sounds_own_pace_is_followed() {
        for (d in listOf(0.001, -0.001)) { val c = PictureClock(); c.stands(100 / 24.0); val off = film(5_000, 24.0, 1.0, Random(2), drift = d).map { c.shownAt(it.place, it.told, 1.0) - it.shown }; assertTrue("${off.min()} to ${off.max()}", off.all { abs(it) < 0.0025 }) }
    }

    @Test fun after_a_break_a_frame_is_shown_at_once() {
        val c = PictureClock()
        assertEquals(7.0, c.shownAt(12.0, 7.0, 1.0), 0.0)
        assertEquals(7.05 + 0.04, c.shownAt(12.04, 7.05, 1.0), 1e-9)
        c.breaks(); assertEquals(9.0, c.shownAt(12.08, 9.0, 1.0), 0.0)
        // back, or far on: another place
        assertEquals(9.1, c.shownAt(3.0, 9.1, 1.0), 0.0); assertEquals(9.2, c.shownAt(40.0, 9.2, 1.0), 0.0)
    }
}
