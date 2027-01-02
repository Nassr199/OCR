package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.64: when two pieces that follow one another are one line seen twice, as it comes slowly or goes, and when they are two lines ([OtherLines]). */
class PartOfALineTest {
    private val w = 600
    /** A letter: a block [high] tall, at ([x], [y]). */
    private fun letter(x: Int, y: Int, wide: Int = 9, high: Int = 20) = IntArray(wide * high) { k -> (y + k / wide) * w + x + k % wide }
    private fun line(from: Long, to: Long, vararg letters: IntArray) = LetterTrack.Line(from * 1000, to * 1000, IntArray(0), letters.sumOf { it.size }, intArrayOf(0, 0, w, 60), letters = listOf(letters.toList()))
    private val all = Array(14) { letter(40 + it * 34, 12) }
    private fun part(a: LetterTrack.Line, said: String, b: LetterTrack.Line, heard: String): Boolean {
        val one = OtherLines.partOf(a, said, b, heard, w); assertEquals("whichever is named first", one, OtherLines.partOf(b, heard, a, said, w)); return one
    }

    @Test fun `a line that goes is there with fewer and fewer of its letters`() {
        val whole = line(70_390, 77_160, *all)
        assertTrue(part(whole, "في كل مرة أراك فيها", line(77_160, 77_440, *all.take(6).toTypedArray()), "في كل مرة"))
        // a point to the side, as the film's coding has it, and a letter misread
        assertTrue(part(whole, "في كل مرة أراك فيها", line(77_160, 77_440, *Array(7) { letter(41 + it * 34, 13) }), "في كل مره"))
        // as good as all of it, for as long as one likes: a cut of the scene behind it has broken it
        assertTrue(part(whole, "في كل مرة أراك فيها", line(77_160, 81_000, *all.take(13).toTypedArray()), "في كل مرة أراك فيه"))
    }

    @Test fun `another line in its place is another line`() {
        // two words of an ending song, one after the other in one place: thick letters, nine tenths of them on one another
        assertFalse(part(line(1_320_100, 1_320_830, *Array(4) { letter(200 + it * 24, 12, 20) }), "حبي", line(1_320_830, 1_321_610, *Array(4) { letter(202 + it * 24, 12, 20) }), "أنت"))
        // the same words elsewhere on the picture
        assertFalse(part(line(1_000, 3_000, *all), "في كل مرة أراك فيها", line(3_000, 3_300, *Array(6) { letter(40 + it * 34, 36) }), "في كل مرة"))
        // a line that stays while others are written beside it: its words are a stretch of theirs, its letters lie on theirs, and it was there by itself
        assertFalse(part(line(1_401_500, 1_405_110, *all.take(5).toTypedArray()), "غبية أحب كل", line(1_405_110, 1_408_110, *all), "غبية أحب كل النساء السطحيات"))
        // next to nothing is no part of anything
        assertFalse(part(line(1_000, 3_000, *all), "في كل مرة أراك فيها", line(3_000, 3_080, letter(40, 12, 3, 6)), "في"))
    }

    @Test fun `a stretch of a line's words`() {
        assertEquals(0.0, OtherLines.stretch("في كل مرة أراك فيها", "مرة أراك!"), 0.0); assertEquals(0.0, OtherLines.stretch("«نعم…»", "نعم"), 0.0)
        assertEquals(0.25, OtherLines.stretch("في كل مرة أراك", "مرأة أراك").coerceAtMost(0.25), 0.25); assertTrue(OtherLines.stretch("حبي", "أنت") > 0.6); assertEquals(0.5, OtherLines.stretch("لا أعرف", "لا"), 0.0); assertEquals(1.0, OtherLines.stretch("نعم", "لا"), 0.0); assertEquals(1.0, OtherLines.stretch("نعم", ""), 0.0)
    }
}
