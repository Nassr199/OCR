package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.63: a second line of the subtitle in other colours, beside the one the video's engine knows ([PageReader.beside]), and how its page is laid with the rest. */
class RowsBesideTest {
    private val w = 720; private val tall = 24
    /** Letters' (r, g, b), their height, and the box they stand in. */
    private fun row(x0: Int, y0: Int, x1: Int, y1: Int) = intArrayOf(250, 250, 250, tall, x0, y0, x1, y1)
    private val known = listOf(row(220, 60, 500, 90))
    private fun beside(q: IntArray) = PageReader.beside(q, known, tall, w)

    @Test fun a_line_over_or_under_it_in_the_middle_is_one_of_the_subtitle() {
        assertTrue(beside(row(150, 104, 570, 134))); assertTrue(beside(row(300, 18, 420, 46)))
        assertTrue("from the same edge", beside(row(400, 104, 503, 134)))
    }

    @Test fun a_sites_name_in_the_corner_is_not() {
        assertFalse(beside(row(14, 104, 96, 120))); assertFalse(beside(row(610, 20, 700, 40)))
    }

    @Test fun nor_is_what_stands_on_its_own_rows_or_far_from_it() {
        assertFalse("beside it on its rows", beside(row(520, 62, 640, 92))); assertFalse("too far down", beside(row(220, 140, 500, 170)))
    }

    private fun page(w: Int, h: Int, vararg ink: IntArray, tall: Int = 10): SubtitlePage.Page {
        val p = IntArray(w * h) { -1 }; for (q in ink) for (y in q[1]..q[3]) for (x in q[0]..q[2]) p[y * w + x] = 0xFF000000.toInt()
        return SubtitlePage.Page(p, w, h, tall, ink.map { intArrayOf(it[0], it[1], it[2], it[3], (it[2] - it[0] + 1) * (it[3] - it[1] + 1)) }, p, false)
    }
    private fun black(p: SubtitlePage.Page) = p.argb.count { it != -1 }

    @Test fun a_row_drawn_by_itself_comes_onto_the_page() {
        val a = page(60, 40, intArrayOf(5, 5, 20, 12)); val b = page(60, 12, intArrayOf(10, 2, 40, 9))
        val all = SubtitlePage.joined(a, b, 25)
        assertEquals(60 to 40, all.w to all.h); assertEquals(black(a) + black(b), black(all))
        assertEquals(0xFF000000.toInt(), all.argb[(25 + 5) * 60 + 30]); assertEquals(listOf(10, 27, 40, 34), all.patches.last().take(4))
        assertTrue("one array where both had one", all.bare === all.argb)
        // what stands over the page's edge is left out, and the page stays as it is
        assertEquals(black(a) + 31 * 3, black(SubtitlePage.joined(a, b, 35)))
    }

    @Test fun a_page_at_another_size_has_its_letters_there() {
        val a = page(60, 40, intArrayOf(10, 10, 29, 19)); val b = SubtitlePage.sized(a, 2f)
        assertEquals(120 to 80, b.w to b.h); assertEquals(20, b.tall); assertEquals(listOf(20, 20, 58, 38, 800), b.patches.single().toList())
        assertTrue((b.argb[30 * 120 + 40] and 255) < 40 && (b.argb[70 * 120 + 100] and 255) > 250); assertTrue(SubtitlePage.sized(a, 1f) === a)
    }
}
