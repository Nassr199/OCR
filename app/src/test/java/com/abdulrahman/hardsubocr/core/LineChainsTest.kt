package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LineChainsTest {
    private fun p(s: Long, e: Long, t: String?, linked: Boolean = true) = LineChains.Piece(s * 1000, e * 1000, t, linked)

    /** The second report: one line cut in four where a girl walked behind it, one piece misread «؟» as «ن». */
    @Test
    fun a_line_cut_where_the_scene_moved_is_one_line_with_the_reading_most_of_its_time_agrees_on() {
        val q = "لماذا ملابسك وسخه جدا؟"
        val lines = LineChains.lines(
            listOf(
                p(215_048, 215_172, q, linked = false), p(215_173, 215_422, q), p(215_506, 215_703, "لماذا ملابسك وسخه جدان"),
                p(215_715, 217_466, q), p(218_500, 219_000, "شيء آخر", linked = false)
            )
        )
        assertEquals(1, lines.size)
        assertEquals(0, lines[0].from); assertEquals(3, lines[0].to)
        assertEquals(q, lines[0].text)
    }

    @Test
    fun a_piece_read_as_nothing_between_two_of_its_pieces_is_the_line() {
        val lines = LineChains.lines(listOf(p(0, 150, "ماذا ؟", linked = false), p(170, 300, ""), p(310, 500, "ماذا؟")))
        assertEquals(1, lines.size); assertEquals(0, lines[0].from); assertEquals(2, lines[0].to)
        // at the end, with nothing read after it, it is not
        assertEquals(0, LineChains.lines(listOf(p(0, 150, "ماذا ؟", linked = false), p(170, 300, ""))).size)
    }

    /** «ماذا ؟», then «ايه ؟ أهاذا ؟» added above it, then alone: three subtitles, never one. */
    @Test
    fun a_line_added_above_is_another_subtitle() {
        val lines = LineChains.lines(
            listOf(p(680_805, 680_970, "ماذا ؟", linked = false), p(680_989, 681_137, "ماذا ؟"), p(681_138, 681_262, "ايه ؟ أهاذا ؟\nماذا ؟"), p(681_347, 681_596, "ايه ؟ أهاذا ؟"))
        )
        assertEquals(1, lines.size)
        assertEquals(0, lines[0].from); assertEquals(1, lines[0].to)
    }

    @Test
    fun pieces_with_no_proof_between_them_stay_apart() {
        assertEquals(0, LineChains.lines(listOf(p(0, 150, "نعم", linked = false), p(160, 300, "نعم", linked = false))).size)
        // another sentence on the same place is not a misread
        assertEquals(0, LineChains.lines(listOf(p(0, 150, "هل أنت بخير؟", linked = false), p(160, 300, "أنا بخير، شكرًا"))).size)
    }
}
