package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** 3.0.64: mpv's core and its output, as they hand one another the frames (vo.c, player/video.c): which place the player has as each picture comes to the view. */
class FramesShownTest {
    /** [left]: mpv's count of what it left out, told with a word. */
    private class Said(val at: Double, val frame: Int, val picture: Boolean, val left: Boolean = false)

    /** What else happens: now and then the phone is [busy] so many ms with a picture; a word is [lost]; a picture is shown [again]; one in five is up to so many ms late ([slow]); a word in thirty is so ([tardy]). */
    private fun film(n: Int, gap: Double, dice: Random, busy: Double = 0.0, lost: Double = 0.0, again: Double = 0.0, slow: Double = 0.0, tardy: Double = 0.0): List<Said> {
        val out = ArrayList<Said>(); fun due(k: Int) = 100 + k * gap
        var t = 90.0; var next = 1; var queued = -1; var cur = -1; var until = 0.0; var wakes = true; var timer = Double.MAX_VALUE; var sound = 95.0; var left = 0; var said = 0; var spoke = 0.0
        while (next <= n || queued >= 0 || cur >= 0) {
            t += 0.25
            if (t >= sound) { wakes = true; sound = t + 15 + dice.nextDouble() * 30 }
            // the output: a frame is drawn, waited for, shown
            if (cur >= 0 && t >= until) { out += Said(t + 0.1 + dice.nextDouble() * 0.2, cur, true); if (dice.nextDouble() < again) out += Said(t + 0.9, cur, true); cur = -1; wakes = true }
            if (cur < 0 && t >= timer) { timer = Double.MAX_VALUE; wakes = true }
            if (cur < 0 && queued >= 0) { val k = queued; queued = -1; wakes = true; if (due(k) + gap < t) left++ else { cur = k; until = maxOf(due(k), t + 1.5 + dice.nextDouble() * 2 + if (busy > 0 && dice.nextInt(25) == 0) dice.nextDouble() * busy else 0.0) + if (slow > 0 && dice.nextInt(5) == 0) dice.nextDouble() * slow else 0.0 } }
            // the core: one frame waits at most, and none sooner than 50 ms before it is to be shown
            if (wakes) { wakes = false; if (queued < 0 && next <= n) { if (due(next) - 50 <= t) { // (its words come one after the other, as it said them)
                queued = next; val w = maxOf(spoke + 0.05, t + 0.4 + dice.nextDouble() + if (tardy > 0 && dice.nextInt(30) == 0) dice.nextDouble() * tardy else 0.0); spoke = w + 0.02
                if (dice.nextDouble() >= lost) out += Said(w, next, false); if (left != said) { said = left; out += Said(w + 0.01, left, picture = false, left = true) }; next++ } else timer = due(next) - 50 } }
        }
        return out.sortedBy { it.at }
    }

    /** For how many of the pictures the place was not theirs, and how many such stood together at most. */
    private fun wrong(said: List<Said>, fps: Double, speed: Double): Pair<Double, Int> {
        val f = FramesShown(); f.came(0); var place = 0; var bad = 0; var row = 0; var most = 0; var all = 0
        for (s in said) {
            if (s.left) { f.leftOut(s.frame.toLong()); continue }
            if (!s.picture) { val p = f.told(s.frame / fps, (s.at * 1e6).toLong(), speed); if (!p.isNaN()) place = Math.round(p * fps).toInt(); continue }
            val p = f.came((s.at * 1e6).toLong()); if (!p.isNaN()) place = Math.round(p * fps).toInt(); f.drawn((s.at * 1e6).toLong() + 500_000)
            all++; if (place != s.frame) { bad++; row++; most = maxOf(most, row) } else row = 0
        }
        return bad.toDouble() / all to most
    }
    /**
     * On a view, as the eye has it: of the pictures seen, in how many turns of the screen another frame's place was over them, and how many such came
     * together. The phone's one thread hears the words and draws, [work] ms a turn; one turn in [stops] it stands still for up to [still] ms. The view
     * holds one picture: one it has not taken yet is replaced by the next, and nothing says so.
     */
    private fun seen(said: List<Said>, fps: Double, speed: Double, hz: Double, dice: Random, work: Double = 5.0, stops: Int = 0, still: Double = 0.0): Pair<Double, Int> {
        val f = FramesShown(); f.came(0); val words = said.filter { !it.picture }; val pictures = said.filter { it.picture }
        var t = 50 + dice.nextDouble() * 5; var free = 0.0; var w = 0; var p = 0; var waits = false; var newest = 0; var asked = false; var place = 0; var all = 0; var bad = 0; var row = 0; var most = 0
        val box = java.util.PriorityQueue<Pair<Double, Said>>(compareBy { it.first })
        fun flips(until: Double) { while (p < pictures.size && pictures[p].at <= until) { val s = pictures[p++]; if (!waits) box.add(s.at to s); waits = true; newest = s.frame } }
        while (p < pictures.size) {
            val turn = maxOf(t, free) + if (stops > 0 && dice.nextInt(stops) == 0) dice.nextDouble() * still else 0.0
            flips(turn); while (w < words.size && words[w].at <= turn) { box.add(words[w].at to words[w]); w++ }
            while (box.isNotEmpty() && box.peek()!!.first <= turn) {
                val (at, s) = box.poll()!!
                if (s.left) { f.leftOut(s.frame.toLong()); continue }
                val now = maxOf(at, free) + 0.05
                (if (s.picture) { asked = true; f.came((now * 1e6).toLong()) } else f.told(s.frame / fps, (s.at * 1e6).toLong(), speed)).let { if (!it.isNaN()) place = Math.round(it * fps).toInt() }
            }
            val over = place; free = turn + work * (0.6 + dice.nextDouble() * 0.8)
            if (asked) {
                asked = false; f.drawn((free * 1e6).toLong()); flips(free + 1 + dice.nextDouble() * 2); waits = false
                if (turn > 1_000) { all++; if (over != newest) { bad++; row++; most = maxOf(most, row) } else row = 0 }
            }
            t += 1000 / hz; while (t < free) t += 1000 / hz
        }
        return bad.toDouble() / all to most
    }
    private val rates = listOf(12.5, 18.0, 24_000 / 1001.0, 25.0, 30.0, 48.0, 50.0, 60.0)

    @Test fun each_picture_is_its_frame() {
        for (fps in rates) for (speed in listOf(0.5, 1.0, 1.25, 1.5, 2.0)) { if (fps * speed > 80) continue; val (bad, _) = wrong(film(2_000, 1000 / fps / speed, Random(3)), fps, speed); assertEquals("$fps fps at $speed", 0.0, bad, 0.0) }
    }

    /** A busy phone, a word or a picture too late, a frame left out, a word lost, a picture drawn twice: nearly each place is its picture's, and it is right again within a few pictures. */
    @Test fun what_goes_wrong_is_soon_put_right() {
        val said = StringBuilder()
        for (fps in rates) for (speed in listOf(1.0, 1.5)) for ((what, f) in listOf<Pair<String, (Random) -> List<Said>>>(
            "a busy phone" to { r -> film(4_000, 1000 / fps / speed, r, busy = 70.0) }, "a very busy one" to { r -> film(4_000, 1000 / fps / speed, r, busy = 300.0) }, "late pictures" to { r -> film(4_000, 1000 / fps / speed, r, slow = 12.0) },
            "late words" to { r -> film(4_000, 1000 / fps / speed, r, tardy = 15.0) }, "words lost" to { r -> film(4_000, 1000 / fps / speed, r, lost = 0.003) }, "pictures again" to { r -> film(4_000, 1000 / fps / speed, r, again = 0.003) })) {
            if (fps * speed > 76) continue
            val (bad, most) = wrong(f(Random(7)), fps, speed); said.append("%.1f×%.1f %s: %.2f%%, %d together; ".format(java.util.Locale.US, fps, speed, what, bad * 100, most))
            assertTrue("$fps fps at $speed, $what: $bad wrong, $most together", bad < 0.04 && (most <= 4 || most * 1000 / fps / speed < if (what == "a very busy one") 300 else 150))
        }
        println(said)
    }

    /**
     * The line over the film changes in the turn its picture does. On a phone that keeps up: always. On one that stands still now and then, for longer
     * than a frame lasts, the view has a picture nobody was told of: that one turn is behind, and the next picture is right again.
     */
    @Test fun what_is_over_the_film_goes_with_it() {
        val said = StringBuilder()
        for (hz in listOf(120.0, 90.0, 60.0)) for (fps in listOf(18.0, 24_000 / 1001.0, 25.0, 30.0)) for (speed in listOf(1.0, 1.5)) {
            if (hz < 90 && fps * speed > 40) continue
            for ((what, run) in listOf<Pair<String, (Random) -> Pair<Double, Int>>>(
                "a phone" to { r -> seen(film(3_000, 1000 / fps / speed, r), fps, speed, hz, r, 4.0) },
                "its player busy" to { r -> seen(film(3_000, 1000 / fps / speed, r, busy = 70.0), fps, speed, hz, r, 4.0) },
                "the phone busy" to { r -> seen(film(3_000, 1000 / fps / speed, r), fps, speed, hz, r, 5.0, stops = 100, still = 90.0) })) {
                val (bad, most) = run(Random(11)); said.append("%.0f, %.1f×%.1f %s: %.2f%%, %d together; ".format(java.util.Locale.US, hz, fps, speed, what, bad * 100, most))
                if (what == "a phone") assertEquals("$fps fps at $speed on $hz", 0.0, bad, 0.0)
                else assertTrue("$fps fps at $speed on $hz, $what: $bad, $most together", bad < 0.04 && most <= 4)
            }
        }
        println(said)
    }

    /**
     * What a device did (an emulator short of breath: pictures late by ninety milliseconds, seven frames left out within a moment), word by word and
     * picture by picture ([ClockOnDeviceTest], «[player] [clock]»): each place is its picture's, but for a few where it fell over itself. mpv tells
     * what it left out with the word of the next frame, or of the one after that.
     */
    @Test fun as_a_device_had_it() {
        for (name in listOf("18_from_a_stop", "18_half_as_fast_again", "24000_half_as_fast_again", "30_half_as_fast_again", "60_from_a_stop", "60_after_a_place", "60_half_as_fast_again")) {
            val went = javaClass.getResource("/clock/$name.txt")!!.readText().trim().split(" ").map { Regex("(\\d+)([wp])(\\d+)").matchEntire(it)!!.groupValues.let { g -> Triple(g[1].toLong(), g[2] == "p", g[3].toInt()) } }
            val fps = when (name.substringBefore('_')) { "24000" -> 24_000 / 1001.0; else -> name.substringBefore('_').toDouble() }; val speed = if ("fast" in name) 1.5 else 1.0
            val seen = went.filter { it.second }.map { it.third }.toSet(); val out = went.filter { !it.second && it.third !in seen && it.third in seen.min()..seen.max() }.map { it.third }.toSet()
            for (after in 1..2) {
                val f = FramesShown(); f.came(0); var place = -1; val bad = ArrayList<Int>(); var left = 0L
                // (the word of the first picture was said before it was listened to)
                val one = went.first { it.second }.third; if (went.first { !it.second }.third > one) f.told(one / fps, went.first().first * 1_000_000 - 20_000_000, speed)
                for ((ms, picture, n) in went) {
                    val ns = ms * 1_000_000
                    (if (picture) f.came(ns) else f.told(n / fps, ns, speed)).let { if (!it.isNaN()) place = Math.round(it * fps).toInt() }; if (picture) f.drawn(ns + 500_000)
                    if (picture) { if (place != n) bad += n } else out.count { it + after <= n }.toLong().let { if (it > left) { left = it; f.leftOut(it) } }
                }
                var row = 0; val most = went.filter { it.second }.maxOf { if (it.third in bad) ++row else { row = 0; 0 } }
                println("$name, told $after after: ${bad.size} of ${seen.size}, $most together"); assertTrue("$name, told $after after: not those of $bad", bad.size <= seen.size / 10 && most * 1000 / fps / speed < 150)
            }
        }
    }

    @Test fun with_no_view_the_place_goes_on_alone() {
        val f = FramesShown()
        assertEquals(1.0, f.told(1.0, 0, 1.0), 0.0); assertEquals(1.04, f.told(1.04, 40_000_000, 1.0), 0.0)
        // the view is there: of the two it was told of, the picture is the first one's, or the second one's where the first has had its time
        assertEquals(1.0, f.came(50_000_000), 0.0); assertTrue(f.told(1.08, 80_000_000, 1.0).isNaN()); assertEquals(1.04, f.came(90_000_000), 0.0)
        FramesShown().let { g -> g.told(1.0, 0, 1.0); g.told(1.05, 50_000_000, 1.0); assertEquals(1.05, g.came(140_000_000), 0.0) }
        // it is not seen any more
        val p = (1..12).map { f.told(1.08 + it * 0.04, 120_000_000L + it * 40_000_000L, 1.0) }; assertEquals(1.08 + 0.04 * 12, p.last(), 1e-9)
        // (till that is plain it is two behind: those it has surely shown)
        assertTrue(p[0].isNaN()); assertEquals(1.08 + 0.04 * 3, p[4], 1e-9)
        f.breaks(); f.came(620_000_000); f.told(2.0, 630_000_000, 1.0); assertEquals(2.0, f.rest(), 0.0); assertEquals(2.0, f.came(700_000_000), 0.0); assertTrue(f.rest().isNaN())
        // mpv counts anew from every place it goes to: what it left out before that is not owed
        f.breaks(); f.leftOut(7); f.told(3.0, 600_000_000, 1.0); assertEquals(3.0, f.came(640_000_000), 0.0); f.leftOut(0); f.told(3.04, 641_000_000, 1.0); f.told(3.08, 681_000_000, 1.0); f.leftOut(1); assertEquals(3.08, f.came(720_000_000), 0.0)
    }
}
