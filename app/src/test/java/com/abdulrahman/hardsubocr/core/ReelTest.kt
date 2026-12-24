package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 3.0.55: the frames kept around a moment: none missing, none twice, none out of its place, and no more decoded than needed. */
class ReelTest {

    /** A film as a decoder gives it: [times] of its frames, a key frame wherever [keys] says. */
    private class Film(val times: LongArray, val keys: (Int) -> Boolean) : Reel.Source<Long> {
        var at = 0
        var given = 0
        var jumps = 0
        var taken = ArrayList<Long>()
        override fun jump(us: Long): Boolean {
            jumps++
            var k = times.indexOfLast { it <= us }.coerceAtLeast(0)
            while (k > 0 && !keys(k)) k--
            at = k
            return k == 0
        }
        override fun next(go: () -> Boolean): Long {
            if (at >= times.size) return Reel.OVER
            if (!go()) return Reel.STOP
            given++
            return times[at++]
        }
        override fun take(): Long = times[at - 1].also { taken += it }
        override fun pass() {}
    }

    private fun film(seconds: Int, gop: Int, seed: Int = 7, startsAt: Long = 0): Film {
        // 24000/1001 frames a second, and a stretch in the middle where the frames are not even
        val r = Random(seed)
        val t = ArrayList<Long>()
        var now = startsAt.toDouble()
        while (now < seconds * 1e6) { t += now.toLong(); now += if (now > seconds * 4e5 && now < seconds * 5e5) r.nextDouble(8_000.0, 120_000.0) else 1_001_000.0 / 24 }
        return Film(t.toLongArray()) { it % gop == 0 }
    }

    private fun Reel<Long>.serve(w: Reel.Wish) = serve { w }

    private fun shownAt(f: Film, us: Long) = f.times.last { it <= us }

    private fun check(reel: Reel<Long>, f: Film, from: Long, to: Long) {
        val l = reel.shots
        assertEquals("in order, none twice", l.map { it.us }.distinct().sorted(), l.map { it.us })
        for (s in l) assertEquals("its own picture", s.us, s.picture)
        val want = f.times.filter { it in from..to }
        val have = l.map { it.us }.toSet()
        assertEquals("nothing missing", emptyList<Long>(), want.filter { it !in have })
        for (us in want.first()..to step 7_777) {
            assertEquals(shownAt(f, us), reel.at(us)?.us)
            val k = f.times.indexOfLast { it <= us }
            if (k + 1 < f.times.size && f.times[k + 1] <= to) assertEquals(f.times[k + 1], reel.beside(us, true)?.us)
            if (k > 0 && f.times[k - 1] >= from) assertEquals(f.times[k - 1], reel.beside(us, false)?.us)
        }
    }

    @Test fun every_frame_around_a_moment_the_moment_first() {
        val f = film(60, 120)
        val reel = Reel(f, 400) {}
        val w = Reel.Wish(20_300_000, 17_000_000, 23_000_000)
        reel.serve { w }
        check(reel, f, 17_000_000, 23_000_000)
        // the frame at the moment is there before any of what comes after the key frame's stretch before it was gone back for
        val key = f.times.filterIndexed { k, t -> k % 120 == 0 && t <= 20_300_000 }.last()
        assertEquals("from the key frame before the moment", key, f.taken.first { it >= key })
        assertEquals("two ways back at most: one for the moment, one for what is before its key frame", 2, f.jumps)
        // decoded: from the key frame to the end of what is wanted, and the stretch before — nothing twice
        assertTrue("${f.given} frames decoded", f.given <= f.times.count { it in key..23_000_000 } + 1 + 121)
        val before = f.given
        reel.serve { w }
        assertEquals("all of it is here: nothing more is decoded", before, f.given)
    }

    @Test fun moving_on_goes_on_from_where_the_decoder_stands() {
        val f = film(60, 240)
        val reel = Reel(f, 400) {}
        reel.serve(Reel.Wish(11_000_000, 10_100_000, 13_000_000))
        val jumps = f.jumps
        val given = f.given
        reel.serve(Reel.Wish(13_500_000, 12_500_000, 15_000_000))
        assertEquals("no way back", jumps, f.jumps)
        val more = f.given - given
        assertTrue("only what was missing: $more", more <= f.times.count { it in 13_000_001..15_000_000 } + 1)
        check(reel, f, 10_100_000, 15_000_000)
    }

    @Test fun the_beginning_and_the_end_of_the_video() {
        // a picture that begins 83 ms into the video: seen from the very beginning
        val f = film(12, 48, startsAt = 83_000)
        val reel = Reel(f, 400) {}
        reel.serve(Reel.Wish(0, 0, 2_000_000))
        assertEquals(83_000L, reel.at(0)?.us)
        assertNull("nothing before the first", reel.beside(0, false))
        check(reel, f, 83_000, 2_000_000)
        reel.serve(Reel.Wish(11_900_000, 9_000_000, 20_000_000))
        val end = f.times.last()
        assertEquals(end, reel.at(19_000_000)?.us)
        assertNull("nothing after the last", reel.beside(end, true))
        check(reel, f, 9_000_000, 12_000_000)
        val given = f.given
        reel.serve(Reel.Wish(11_900_000, 9_000_000, 20_000_000))
        assertEquals("the end is known: it is not looked for again", given, f.given)
    }

    @Test fun a_new_wish_is_taken_up_between_two_frames() {
        val f = film(120, 100)
        var wish = Reel.Wish(30_000_000, 28_000_000, 34_000_000)
        val reel = Reel(f, 300) {}
        var asked = 0
        reel.serve {
            // the finger goes elsewhere while the first is being decoded
            if (++asked == 60) wish = Reel.Wish(80_000_000, 78_000_000, 82_000_000)
            wish
        }
        check(reel, f, 78_000_000, 82_000_000)
        assertTrue("the first was left: ${f.given} frames decoded", f.given < 100 + f.times.count { it in 77_000_000..82_000_000 } + 200)
    }

    @Test fun no_more_frames_than_there_is_room_for_and_the_nearest_stay() {
        val f = film(120, 100)
        val reel = Reel(f, 120) {}
        reel.serve(Reel.Wish(30_000_000, 28_000_000, 32_500_000))
        assertTrue(reel.shots.size <= 120)
        check(reel, f, 28_000_000, 32_500_000)
        reel.serve(Reel.Wish(33_000_000, 31_000_000, 35_500_000))
        assertTrue(reel.shots.size <= 120)
        check(reel, f, 31_000_000, 35_500_000)
    }

    @Test fun a_window_larger_than_the_room_ends() {
        val f = film(120, 100)
        val reel = Reel(f, 60) {}
        val w = Reel.Wish(30_000_000, 25_000_000, 35_000_000)
        var asked = 0
        reel.serve { if (++asked > 20_000) null else w }
        assertTrue("it ends by itself: asked $asked times", asked < 20_000)
        assertNotNull(reel.at(30_000_000))
    }

    @Test fun a_finger_going_anywhere_never_finds_a_wrong_frame() {
        val r = Random(3)
        for (gop in listOf(1, 12, 48, 250)) {
            val f = film(90, gop, seed = gop)
            val reel = Reel(f, 260) {}
            var at = 40_000_000L
            repeat(120) {
                at = (at + if (r.nextInt(5) == 0) r.nextLong(-30_000_000, 30_000_000) else r.nextLong(-2_000_000, 2_000_000)).coerceIn(0, 89_000_000)
                val from = (at - 2_600_000).coerceAtLeast(0)
                val to = at + 2_600_000
                val stop = if (r.nextInt(3) == 0) r.nextInt(1, 80) else Int.MAX_VALUE
                var n = 0
                val w = Reel.Wish(at, from, to)
                reel.serve { if (++n > stop) null else w }
                assertTrue(reel.shots.size <= 260)
                // whatever has come is right: a frame is given only where it is the one shown
                for (us in from..to step 33_333) reel.at(us)?.let { assertEquals(shownAt(f, us), it.us) }
                if (stop == Int.MAX_VALUE) check(reel, f, from, minOf(to, f.times.last()))
            }
        }
    }

    @Test fun nearest_when_the_very_one_is_not_here() {
        val f = film(60, 24)
        val reel = Reel(f, 100) {}
        reel.serve(Reel.Wish(10_000_000, 9_500_000, 10_500_000))
        val first = reel.shots.first()
        assertNull(reel.at(5_000_000))
        assertSame(first, reel.nearest(first.us - 300_000, 500_000))
        assertNull(reel.nearest(5_000_000, 500_000))
        assertEquals(shownAt(f, 10_010_000), reel.nearest(10_010_000, 0)?.us)
    }
}
