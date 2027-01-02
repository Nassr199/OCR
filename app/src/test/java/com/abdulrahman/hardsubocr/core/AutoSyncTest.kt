package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** 3.0.54: what the app gives the sync engine and makes of its answer; and the engine itself where its library is (CI builds it for the JVM). */
class AutoSyncTest {
    private fun numbers(trust: Int, rate: Double, parts: List<IntArray>, partner: IntArray, times: IntArray, exact: IntArray): IntArray {
        val b = rate.toBits()
        return intArrayOf(trust, (b shr 32).toInt(), b.toInt(), partner.size, partner.count { it >= 0 }, 0, 12, 0, parts.size) + parts.flatMap { it.toList() }.toIntArray() + partner + times + exact
    }

    @Test fun reads_what_the_engine_says() {
        val v = numbers(2, 1.0427094, listOf(intArrayOf(0, 2, -1500, 2, 2, 0), intArrayOf(2, 3, 61_000, 1, 0, 0)), intArrayOf(4, 5, -1), intArrayOf(10, 20, 30, 40, 50, 60), intArrayOf(11, 21, 31, 41, 50, 60))
        val r = AutoSync.read(v, 3, false)!!
        assertEquals(AutoSync.Trust.SURE, r.trust)
        assertEquals(1.0427094, r.rate, 1e-12)
        assertEquals(listOf(-1500L, 61_000L), r.parts.map { it.shiftMs })
        assertEquals(1, r.alone)
        val list = List(3) { SubEntry(0, 1, "x$it") }
        assertEquals(listOf(10L to 20L, 30L to 40L, 50L to 60L), r.applied(list, false).map { it.startMs to it.endMs })
        assertEquals(listOf(11L to 21L, 31L to 41L, 50L to 60L), r.applied(list, true).map { it.startMs to it.endMs })
        assertEquals(listOf("x0", "x1", "x2"), r.applied(list, true).map { it.text })
        // another number of lines: nothing is changed
        assertEquals(list + list, r.applied(list + list, true))
        assertNull(AutoSync.read(v, 4, false))
        assertNull(AutoSync.read(v.copyOf(20), 3, false))
        assertNull(AutoSync.read(null, 3, false))
    }

    @Test fun lines_go_as_bytes_and_comments_without_their_text() {
        val l = AutoSync.lines(listOf(SubEntry(5, 9, "أهلًا"), SubEntry(-3, 4, "note", CueInfo(isComment = true)), SubEntry(10, 20, "ok")))
        assertEquals(listOf(5, -3, 10), l.starts.toList())
        assertEquals("أهلًا".toByteArray().size, l.lengths[0]); assertEquals(0, l.lengths[1]); assertEquals(2, l.lengths[2])
        assertEquals("أهلًاok", String(l.texts, Charsets.UTF_8))
    }

    @Test fun names_the_frame_rates() {
        assertEquals(25.0 to 23.976, AutoSync.frameRates(25.0 / 23.976))
        assertEquals(23.976 to 25.0, AutoSync.frameRates(23.976 / 25.0))
        assertEquals(24.0 to 23.976, AutoSync.frameRates(24.0 / 23.976))
        assertEquals(24.0 to 25.0, AutoSync.frameRates(0.96))
        assertNull(AutoSync.frameRates(1.0)); assertNull(AutoSync.frameRates(1.0312))
        assertTrue(AutoSync.sameSpeed(1.00001)); assertFalse(AutoSync.sameSpeed(1.0001))
        assertEquals(104.27, AutoSync.percent(25.0 / 23.976), 1e-9)
    }

    @Test fun a_films_tracks() {
        val t = Film.parse("0\tsound\taac\teng\tStereo\t2\td\n2\twritten\tass\tund\tSigns & Songs\t0\tfh\n3\tpictures\thdmv_pgs_subtitle\tara\t\t0\t\nnonsense\n".toByteArray())
        assertEquals(listOf(Film.Kind.SOUND, Film.Kind.WRITTEN, Film.Kind.PICTURES), t.map { it.kind })
        assertEquals("", t[1].language); assertTrue(t[1].forced && t[1].hearing && !t[1].default); assertEquals("Signs & Songs", t[1].title)
        assertEquals(2, t[0].channels)
    }

    // ------------------------------------------------------------------ the engine, where its library is

    private class Work(seed: Int) {
        val r = Random(seed)
        val said = ArrayList<SubEntry>().apply {
            var t = 20_000L
            repeat(360) {
                t += if (r.nextInt(12) == 0) 5_000L + r.nextInt(20_000) else 90L + r.nextInt(1_500)
                val n = 6 + r.nextInt(60)
                val long = 700L + n * 45L + r.nextInt(400)
                add(SubEntry(t, t + long, "a".repeat(n) + if (r.nextInt(5) == 0) "?" else ""))
                t += long
            }
        }
        fun told(by: (Long) -> Long) = said.map { e -> SubEntry(by(e.startMs), by(e.endMs), "ب".repeat((e.text.length * (0.8 + 0.4 * r.nextDouble())).toInt().coerceAtLeast(1)) + if (e.text.endsWith("?")) "؟" else "") }
    }

    @Test fun puts_a_subtitle_in_step() {
        assumeTrue("the native library is not here", RustSync.usable)
        val w = Work(5)
        val t = w.told { it - 14_250 }
        val r = AutoSync.sync(w.said, t, RustSync.Told())
        assertNotNull(r); r!!
        assertEquals(AutoSync.Trust.SURE, r.trust)
        assertTrue(AutoSync.sameSpeed(r.rate))
        assertTrue(r.applied(t, false).zip(w.said).all { (a, b) -> abs(a.startMs - b.startMs) < 60 })
        assertTrue(r.applied(t, true).zip(w.said).count { (a, b) -> a.startMs == b.startMs && a.endMs == b.endMs } > 340)
        assertTrue(AutoSync.share(r) > 95)
        // told to stop before it begins
        assertNull(AutoSync.sync(w.said, t, RustSync.Told().apply { stop() }))
        // another work
        assertTrue(AutoSync.sync(Work(9).said, t, RustSync.Told()).let { it == null || it.trust == AutoSync.Trust.NOTHING })
    }

    @Test fun puts_a_subtitle_in_step_with_speech() {
        assumeTrue("the native library is not here", RustSync.usable)
        val w = Work(8)
        val said = ByteArray(((w.said.last().endMs + 30_000) / 32).toInt()) { (3 + w.r.nextInt(12)).toByte() }
        for (e in w.said) for (k in ((e.startMs + 60) / 32).toInt()..((e.endMs - 200) / 32).toInt()) said[k] = (215 + w.r.nextInt(40)).toByte()
        val t = w.told { (it * 23.976 / 25.0).toLong() - 8_000 }
        val r = AutoSync.syncSound(said, t, RustSync.Told())!!
        assertEquals(AutoSync.Trust.SURE, r.trust)
        assertEquals(25.0 to 23.976, AutoSync.frameRates(r.rate))
        assertTrue(r.applied(t, false).zip(w.said).count { (a, b) -> abs(a.startMs - b.startMs) < 300 } > 350)
    }
}
