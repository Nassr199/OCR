package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 3.0.60: dark letters followed beside the light ones ([LetterTrack.other]): letters and their outline are two colours of one
 * drawing, and each of the two trackers sees one of them. Which is the line, and which its edge. Synthetic frames only.
 */
class DarkLettersTest {
    private val w = 640
    private val h = 108
    private val f = 41_708L
    private val white = 0xFFF0ECE8.toInt()
    private val black = 0xFF121014.toInt()

    /** A scene between the two: neither as light as the light letters nor as dark as the dark ones. */
    private fun scene(kind: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        val g = when (kind) { 0 -> 105 + x * 40 / w; 1 -> if ((y / 9) % 2 == 0) 140 else 120; else -> if ((x / 37 + y / 23) % 2 == 0) 145 else 110 }
        (0xFF shl 24) or (g shl 16) or (g shl 8) or g
    }

    /** Letters on row [y0], centred, each its own: a stroke of some height, or one with a loop; [edge] points of outline around them, in the loop too. */
    private fun write(px: IntArray, k: Int, fill: Int, outline: Int, edge: Int, y0: Int = 90) {
        val n = 6 + k * 5 % 9
        val kinds = List(n) { intArrayOf(30, 0, 22, 14, 0, 30)[(it * (k % 3 + 1) + k) % 6] }
        var x = 320 - kinds.map { if (it == 0) 21 else 13 }.sum() / 2
        val ink = BooleanArray(w * h)
        for (high in kinds) {
            if (high > 0) { for (y in y0 - high until y0) for (xx in x until x + 4) ink[y * w + xx] = true; x += 13 }
            else { for (y in y0 - 15 until y0) for (xx in x until x + 13) if (y !in y0 - 11 until y0 - 4 || xx !in x + 4 until x + 9) ink[y * w + xx] = true; x += 21 }
        }
        for (y in 0 until h) for (xx in 0 until w) if (ink[y * w + xx]) for (dy in -edge..edge) for (dx in -edge..edge) if (y + dy in 0 until h && xx + dx in 0 until w && !ink[(y + dy) * w + xx + dx]) px[(y + dy) * w + xx + dx] = outline
        for (i in ink.indices) if (ink[i]) px[i] = fill
    }

    private class Film(val frames: List<IntArray>, val light: List<Pair<Long, Long>>, val dark: List<Pair<Long, Long>>)
    /** [lines] lines of 30 frames, 8 without between; line k dark where [dark] says so. */
    private fun film(lines: Int, edge: Int, dark: (Int) -> Boolean): Film {
        val out = ArrayList<IntArray>(); val l = ArrayList<Pair<Long, Long>>(); val d = ArrayList<Pair<Long, Long>>()
        fun add(k: Int?) { out.add(scene((out.size / 90) % 3).also { px -> if (k != null) { if (dark(k)) write(px, k, black, white, edge) else write(px, k, white, black, edge) } }) }
        repeat(10) { add(null) }
        for (k in 0 until lines) { val s = out.size; repeat(30) { add(k) }; (if (dark(k)) d else l).add(s * f to out.size * f); repeat(8) { add(null) } }
        return Film(out, l, d)
    }

    private fun check(film: Film) {
        val a = LetterTrack(w, h, 440_000L, f); val b = LetterTrack(w, h, 440_000L, f).also { it.dark = true }
        a.other = b; b.other = a
        val light = ArrayList<LetterTrack.Line>(); val dark = ArrayList<LetterTrack.Line>()
        for ((n, px) in film.frames.withIndex()) {
            light += a.push(n * f, px, ClassicViews.engineLetters(px, w, h))
            val neg = Negative.of(px); dark += b.push(n * f, neg, ClassicViews.engineLetters(neg, w, h))
        }
        light += a.finish(film.frames.size * f); dark += b.finish(film.frames.size * f)
        assertEquals("light", film.light, light.map { it.startUs to it.endUs })
        assertEquals("dark", film.dark, dark.map { it.startUs to it.endUs })
    }

    @Test fun dark_letters_in_a_light_outline() { for (edge in 1..3) check(film(14, edge) { true }) }
    @Test fun light_letters_in_a_dark_outline() { for (edge in 1..3) check(film(14, edge) { false }) }

    /** A second speaker's lines are dark, the first one's light: each comes once, as what it is. */
    @Test fun a_film_with_both() { for (edge in 1..3) check(film(24, edge) { it % 3 == 2 }) }

    /** Dark lines come only after many light ones, and light ones after many dark. */
    @Test fun one_kind_long_after_the_other() {
        check(film(24, 2) { it >= 16 })
        check(film(24, 2) { it < 16 })
    }
}
