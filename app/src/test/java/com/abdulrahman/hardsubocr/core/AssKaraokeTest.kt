package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The syllables of a line and their times. */
class AssKaraokeTest {
    private fun line(raw: String) = TagLine.parse(raw)
    private fun parts(raw: String) = AssKaraoke.parts(line(raw)).map { it.at to it.cs }

    @Test fun `syllables as they are written`() {
        assertEquals(listOf(0 to 20, 2 to 30), parts("{\\k20}كا{\\k30}را"))
        assertEquals("k", AssKaraoke.kind(line("{\\k20}كا{\\k30}را")))
        assertEquals("kf", AssKaraoke.kind(line("{\\K20}كا"))); assertEquals("ko", AssKaraoke.kind(line("{\\an8}{\\ko20}كا")))
        assertNull(AssKaraoke.kind(line("{\\an8}كا"))); assertEquals(emptyList<Any>(), parts("كا"))
        // a silence before the first; one without a number lasts a second; a time of its own
        assertEquals(listOf(0 to 50, 0 to 20), parts("{\\k50}{\\k20}كا")); assertEquals(listOf(0 to 50, 0 to 20), parts("{\\k50\\k20}كا"))
        assertEquals(listOf(0 to 100), parts("{\\kf}كا"))
        assertEquals(listOf(0 to 20, 2 to 30, 2 to 10), parts("{\\k20}كا{\\kt50\\k10}را"))
    }

    @Test fun `written again, and taken out`() {
        val l = line("{\\an8}كم {\\i1}مرة{\\i0} قلت")
        val p = AssKaraoke.even(l.plain, AssKaraoke.words(l.plain), 160)
        assertEquals(listOf(0, 3, 7), p.map { it.at }); assertEquals(160, p.sumOf { it.cs }); assertEquals(listOf(40, 60, 60), p.map { it.cs })
        val w = AssKaraoke.written(l, "kf", p)
        assertEquals("{\\an8\\kf40}كم {\\i1\\kf60}مرة{\\i0} {\\kf60}قلت", w.toString())
        assertEquals(p, AssKaraoke.parts(w))
        assertEquals("{\\an8}كم {\\i1}مرة{\\i0} قلت", AssKaraoke.written(w, null, p).toString())
        assertEquals("{\\an8\\k40}كم {\\i1\\k60}مرة{\\i0} {\\k60}قلت", AssKaraoke.written(w, "k", p).toString())
    }

    @Test fun `words among line breaks, marks and spaces`() {
        assertEquals(listOf(0, 5, 9), AssKaraoke.words("«قل» لي،\nمتى"))
        assertEquals(listOf(2), AssKaraoke.words("  قل"))
        assertEquals(emptyList<Int>(), AssKaraoke.words(" "))
        assertEquals(1, AssKaraoke.even("♪ ♪", listOf(0), 50).size)
    }

    @Test fun `cut, joined and timed`() {
        val p = AssKaraoke.even("ساسكي هنا", listOf(0, 6), 80)
        assertEquals(listOf(50, 30), p.map { it.cs })
        val c = AssKaraoke.cut("ساسكي هنا", p, 2)
        assertEquals(listOf(0 to 20, 2 to 30, 6 to 30), c.map { it.at to it.cs })
        assertEquals(p, AssKaraoke.join(c, 1)); assertEquals(c, AssKaraoke.join(c, 0)); assertEquals(c, AssKaraoke.cut("ساسكي هنا", c, 6))
        assertEquals(listOf(0, 20, 50, 80), AssKaraoke.times(c))
        assertEquals(listOf(25, 25, 40), AssKaraoke.timed(c, listOf(0, 25, 50, 90)).map { it.cs })
    }
}
