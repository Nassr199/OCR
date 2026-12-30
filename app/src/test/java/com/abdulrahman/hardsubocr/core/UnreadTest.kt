package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.61: a picture a classic engine read nothing in keeps its time in the file ([Unread]). */
class UnreadTest {
    private fun e(a: Long, b: Long, t: String) = SubEntry(a, b, t)
    private val lines = listOf(e(1000, 2999, "السطر الأول"), e(3000, 4999, "السطر الثاني"), e(9000, 9999, "السطر الثالث"))

    @Test fun a_picture_nothing_was_read_in_is_a_dash_at_its_own_times() {
        val r = Unread.filled(lines, listOf(Unread.Time(5000, 6999), Unread.Time(7000, 8000)))
        assertEquals(lines.take(2) + e(5000, 6999, "-") + e(7000, 8000, "-") + lines[2], r)
        assertEquals("nothing is missing: nothing is changed", lines, Unread.filled(lines, emptyList()))
    }

    /** A line cut in pieces and read in one of them stands for all its time; no dash takes the place of a line that was read, or lies over it. */
    @Test fun where_a_line_was_read_there_is_none() {
        assertEquals(lines, Unread.filled(lines, listOf(Unread.Time(1000, 1500), Unread.Time(3800, 4999), Unread.Time(9000, 9999))))
        // each picture has a line of its own, two that were there at the same time too
        assertEquals(listOf(e(0, 999, "-")) + lines + e(9999, 11000, "-") + e(10040, 11000, "-"), Unread.filled(lines, listOf(Unread.Time(0, 999), Unread.Time(9999, 11000), Unread.Time(10040, 11000))))
    }

    /** A text over the line, or a sign beside it, that was not read, while the line was: the line does not stand for it. One of the line's own pieces is the line's. */
    @Test fun another_text_there_at_the_same_time_is_told_of() {
        val read = lines.map { Unread.Time(it.startMs, it.endMs) }
        assertEquals(listOf(e(900, 3100, "-")) + lines, Unread.filled(lines, listOf(Unread.Time(900, 3100)), read))
        val pieces = listOf(Unread.Time(1000, 1800), Unread.Time(2200, 2999)) + read.drop(1)
        assertEquals(lines, Unread.filled(lines, listOf(Unread.Time(1800, 2200)), pieces))
    }

    /** The texts of a card, one of them not read: it keeps its place in the card. */
    @Test fun a_text_of_a_card_keeps_its_place() {
        val card = ScreenList.cards(listOf(ScreenList.Read(e(6500, 10700, "الفصل الأول"), 200, 700), ScreenList.Read(e(6520, 10700, "-"), 340, 600), ScreenList.Read(e(20000, 21000, "-"), 340, 600)))
        assertEquals(listOf(e(6500, 10700, "الفصل الأول\n-"), e(20000, 21000, "-")), card.map { SubEntry(it.startMs, it.endMs, it.text) })
        assertTrue(card.all { Unread.isMark(it.text) }); assertFalse(Unread.isMark("- لا\n- نعم"))
    }

    /** The merging of the lines leaves them as they are: each has its own picture. */
    @Test fun they_are_not_merged_with_one_another() {
        val r = Unread.filled(listOf(e(0, 999, "نص")), listOf(Unread.Time(1000, 1999), Unread.Time(2000, 2999)))
        assertEquals(r, Merge.mergeSplits(r)); assertEquals(3, r.size)
    }

    /** In the editor it is a line with no text, wherever it is written to show. */
    @Test fun the_editor_knows_it() {
        assertTrue(Unread.isMark("-")); assertTrue(Unread.isMark("{\\an8}-")); assertTrue(Unread.isMark(" {\\an5}- "))
        assertFalse(Unread.isMark("- نعم")); assertFalse(Unread.isMark("")); assertFalse(Unread.isMark("--"))
        val l = Regions.together(listOf(Regions.Lines(listOf(e(0, 900, "نص"), e(1000, 1900, "-"))), Regions.Lines(listOf(e(1000, 1900, "-")), Regions.TOP)))
        assertEquals(listOf("نص", "-", "{\\an8}-"), l.map { it.text })
        assertEquals(listOf(false, true, true), l.indices.map { SubEdit.Flag.EMPTY in SubEdit.flags(l, it) })
    }
}
