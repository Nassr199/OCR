package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** 3.0.64: mpv's core and its output, as they hand one another the frames (vo.c, player/video.c): which place the player has as each picture comes to the view. */
class FramesShownTest {
    private class Said(val at: Double, val frame: Int, val picture: Boolean)

    /** What else happens: now and then the phone is [busy] so many ms with a picture; a word is [lost]; a picture is shown [again]; one in five is up to so many ms late ([slow]); a word in thirty is so ([tardy]). */
    private fun film(n: Int, gap: Double, dice: Random, busy: Double = 0.0, lost: Double = 0.0, again: Double = 0.0, slow: Double = 0.0, tardy: Double = 0.0): List<Said> {
        val out = ArrayList<Said>(); fun due(k: Int) = 100 + k * gap
        var t = 90.0; var next = 1; var queued = -1; var cur = -1; var until = 0.0; var wakes = true; var timer = Double.MAX_VALUE; var sound = 95.0
        while (next <= n || queued >= 0 || cur >= 0) {
            t += 0.25
            if (t >= sound) { wakes = true; sound = t + 15 + dice.nextDouble() * 30 }
            // the output: a frame is drawn, waited for, shown
            if (cur >= 0 && t >= until) { out += Said(t + 0.1 + dice.nextDouble() * 0.2, cur, true); if (dice.nextDouble() < again) out += Said(t + 0.9, cur, true); cur = -1; wakes = true }
            if (cur < 0 && t >= timer) { timer = Double.MAX_VALUE; wakes = true }
            if (cur < 0 && queued >= 0) { val k = queued; queued = -1; wakes = true; if (due(k) + gap >= t) { cur = k; until = maxOf(due(k), t + 1.5 + dice.nextDouble() * 2 + if (busy > 0 && dice.nextInt(25) == 0) dice.nextDouble() * busy else 0.0) + if (slow > 0 && dice.nextInt(5) == 0) dice.nextDouble() * slow else 0.0 } }
            // the core: one frame waits at most, and none sooner than 50 ms before it is to be shown
            if (wakes) { wakes = false; if (queued < 0 && next <= n) { if (due(next) - 50 <= t) { queued = next; if (dice.nextDouble() >= lost) out += Said(t + 0.4 + dice.nextDouble() + if (tardy > 0 && dice.nextInt(30) == 0) dice.nextDouble() * tardy else 0.0, next, false); next++ } else timer = due(next) - 50 } }
        }
        return out.sortedBy { it.at }
    }

    /** For how many of the pictures the place was not theirs, and how many such stood together at most. */
    private fun wrong(said: List<Said>, fps: Double, speed: Double): Pair<Double, Int> {
        val f = FramesShown(); f.came(0); var place = 0; var bad = 0; var row = 0; var most = 0; var all = 0
        for (s in said) {
            if (!s.picture) { val p = f.told(s.frame / fps, (s.at * 1e6).toLong(), speed); if (!p.isNaN()) place = Math.round(p * fps).toInt(); continue }
            val p = f.came((s.at * 1e6).toLong()); if (!p.isNaN()) place = Math.round(p * fps).toInt()
            all++; if (place != s.frame) { bad++; row++; most = maxOf(most, row) } else row = 0
        }
        return bad.toDouble() / all to most
    }
    private val rates = listOf(12.5, 18.0, 24_000 / 1001.0, 25.0, 30.0, 48.0, 50.0, 60.0)

    @Test fun each_picture_is_its_frame() {
        for (fps in rates) for (speed in listOf(0.5, 1.0, 1.25, 1.5, 2.0)) { if (fps * speed > 80) continue; val (bad, _) = wrong(film(2_000, 1000 / fps / speed, Random(3)), fps, speed); assertEquals("$fps fps at $speed", 0.0, bad, 0.0) }
    }

    /** A frame left out, a word lost, a picture shown twice: the next ones are right again, soon. */
    @Test fun what_goes_wrong_is_soon_put_right() {
        val said = StringBuilder()
        for (fps in rates) for (speed in listOf(1.0, 1.5)) for ((what, f) in listOf<Pair<String, (Random) -> List<Said>>>(
            "a busy phone" to { r -> film(4_000, 1000 / fps / speed, r, busy = 70.0) }, "words lost" to { r -> film(4_000, 1000 / fps / speed, r, lost = 0.01) }, "pictures again" to { r -> film(4_000, 1000 / fps / speed, r, again = 0.005) },
            "late pictures" to { r -> film(4_000, 1000 / fps / speed, r, slow = 12.0) }, "late words" to { r -> film(4_000, 1000 / fps / speed, r, tardy = 60.0) })) {
            if (fps * speed > 76) continue
            val (bad, most) = wrong(f(Random(7)), fps, speed); said.append("%.1f×%.1f %s: %.1f%%, %d together; ".format(java.util.Locale.US, fps, speed, what, bad * 100, most))
            assertTrue("$fps fps at $speed, $what: $bad wrong, $most together", bad < 0.17 && most <= 24)
        }
        println(said)
    }

    @Test fun with_no_view_the_place_goes_on_alone() {
        val f = FramesShown()
        assertEquals(1.0, f.told(1.0, 0, 1.0), 0.0); assertEquals(1.04, f.told(1.04, 40_000_000, 1.0), 0.0)
        assertTrue(f.came(50_000_000).isNaN()); assertTrue(f.told(1.08, 80_000_000, 1.0).isNaN()); assertEquals(1.08, f.came(120_000_000), 0.0)
        // it is not seen any more
        val p = (1..8).map { f.told(1.08 + it * 0.04, 120_000_000L + it * 40_000_000L, 1.0) }; assertEquals(1.08 + 0.04 * 8, p.last(), 1e-9); assertTrue(p[3].isNaN())
        f.came(500_000_000); f.told(2.0, 510_000_000, 1.0); assertEquals(2.0, f.rest(), 0.0); assertTrue(f.rest().isNaN())
    }
}
