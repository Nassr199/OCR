package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.60: where a style's lines stand, and those of the styles older versions of the app made. */
class AssStyleTest {
    private val high = 1080
    private fun fresh() = AssStyle.usual(0.055 * high, high)
    /** As a script made by 3.0.59 has it, its player's lines set a quarter of the picture up. */
    private fun old() = fresh().copy(marginV = 270)

    @Test fun a_script_s_first_style_stands_the_usual_margin_from_every_edge() {
        val s = fresh()
        assertEquals(2, s.alignment)
        assertEquals(65, s.marginV)
        assertEquals(59, s.marginL); assertEquals(59, s.marginR)
        // as far from the top as from the foot
        assertEquals(65, s.at(8, high).marginV)
        assertEquals(8, s.at(8, high).alignment)
    }

    @Test fun a_style_an_older_version_raised_stands_at_the_top_when_put_there() {
        val s = old().at(8, high)
        assertEquals(8, s.alignment)
        assertEquals(65, s.marginV)
        // on its own row it stays where he had it
        assertEquals(270, old().at(1, high).marginV); assertEquals(270, old().at(3, high).marginV)
        // and in a script as high as an old film
        val small = AssStyle.usual(0.055 * 528, 528).copy(marginV = 132)
        assertEquals(29, small.marginL)
        assertEquals(32, small.at(8, 528).marginV)
    }

    @Test fun margins_of_any_other_style_are_its_own() {
        val s = AssStyle(marginL = 40, marginR = 60, marginV = 300)
        for (n in 1..9) assertEquals(300, s.at(n, high).marginV)
        val even = AssStyle(marginL = 10, marginR = 10, marginV = 10)
        for (n in 1..9) assertEquals(10, even.at(n, high).marginV)
        // one he set himself after, however far
        assertEquals(120, fresh().copy(marginV = 120).at(8, high).marginV)
    }

    @Test fun a_line_a_tag_puts_up_stands_there_too_and_goes_back() {
        assertEquals(65, old().marginAt(8, 0, high))
        assertEquals(0, old().marginAt(2, 65, high))
        // what he gave the line stays
        assertEquals(200, old().marginAt(8, 200, high)); assertEquals(200, old().marginAt(2, 200, high))
        // a style as it is made now has nothing to mend
        assertEquals(0, fresh().marginAt(8, 0, high)); assertEquals(65, fresh().marginAt(2, 65, high))
    }

    @Test fun the_middle_row_counts_no_margin_and_brings_back_the_usual_one() {
        val s = old().at(5, high).at(2, high)
        assertEquals(2, s.alignment)
        assertTrue(s.marginV in 60..70)
    }
}
