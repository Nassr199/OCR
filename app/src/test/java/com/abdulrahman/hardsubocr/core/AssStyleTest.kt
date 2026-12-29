package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.0.60: where a style's lines stand, and those of the styles older versions of the app made. */
class AssStyleTest {
    private val high = 1080
    private fun fresh() = AssStyle.usual(0.055 * high, high)
    /** The player's lines were set a quarter of the picture up, over the film's own. */
    private fun old() = AssStyle.usual(0.055 * high, high, 270)

    @Test fun a_script_s_first_style_stands_the_usual_margin_from_every_edge() {
        val s = fresh()
        assertEquals(2, s.alignment)
        assertEquals(65, s.marginV)
        assertEquals(59, s.marginL); assertEquals(59, s.marginR)
        // as far from the top as from the foot
        assertEquals(65, s.at(8, high).marginV)
        assertEquals(8, s.at(8, high).alignment)
    }

    @Test fun lines_the_player_has_high_up_stand_at_the_top_when_put_there() {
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

    @Test fun back_on_its_row_a_style_stands_where_it_did() {
        val was = old()
        for (way in listOf(listOf(8), listOf(5), listOf(5, 8), listOf(8, 7, 4))) {
            var s = was; for (n in way) s = s.at(n, high, was)
            assertEquals(65, s.marginV)
            assertEquals(was, s.at(2, high, was))
        }
        // but not where a margin was set by hand meanwhile
        assertEquals(90, was.at(8, high, was).copy(marginV = 90).at(2, high, was).marginV)
        // and what it was before is not known when its page is opened anew
        assertEquals(65, old().at(8, high).at(2, high).marginV)
    }
}
