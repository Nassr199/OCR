package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.18: a short line cut by the detector, its gap read by another engine, is one entry. */
class ArbiterChainTest {
    private val f = 41_708L

    @Test
    fun the_gap_another_engine_read_as_the_same_line_does_not_break_it() {
        // 2.1: «ماذا ؟» in two pieces (the second proven to continue the first), nothing in the 3 frames between
        val base = listOf(Arbiter.Piece(0, 4 * f, "ماذا ؟"), Arbiter.Piece(7 * f, 11 * f, "ماذا ؟", continues = true))
        // 2.2 saw it through the gap and read it
        val alts = listOf(listOf(Arbiter.Piece(3 * f, 8 * f, "ماذا ؟")), emptyList<Arbiter.Piece>())
        val lines = Arbiter.resolve(base, alts, f, 3)
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].startUs); assertEquals(11 * f, lines[0].endUs)
    }

    @Test
    fun without_the_proof_the_pieces_stay_as_the_reading_decided() {
        val base = listOf(Arbiter.Piece(0, 4 * f, "ماذا ؟"), Arbiter.Piece(7 * f, 11 * f, "ماذا ؟"))
        val alts = listOf(listOf(Arbiter.Piece(3 * f, 8 * f, "ماذا ؟")), emptyList<Arbiter.Piece>())
        // no proof that the line never left: the arbiter keeps the pieces as the reading decided them
        assertTrue(Arbiter.resolve(base, alts, f, 3).size > 1)
    }
}
