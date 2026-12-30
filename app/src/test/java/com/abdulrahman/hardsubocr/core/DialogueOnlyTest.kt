package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.61: what the areas give and is no line of an Arabic film's dialogue is left out ([DialogueOnly]). */
class DialogueOnlyTest {
    private fun line(at: Int, own: Boolean) = LetterTrack.Line(at * 1000L, at * 1000L + 900, IntArray(0), 0, IntArray(4), own = own)
    private fun arabic(t: String) = ScreenCheck.Said(t, t.count { it.isLetter() }, 0, -0.02)
    private fun latin(n: Int) = ScreenCheck.Said("", 0, 0, -99.0, n)
    private val nothing = ScreenCheck.Said("", 0, 0, -99.0, 0)

    /** The film's pictures as (own, what the reader says of it): the numbers of those given, in the order they come. */
    private fun run(vararg film: Pair<Boolean, ScreenCheck.Said?>): Pair<List<Int>, DialogueOnly<Int>> {
        val d = DialogueOnly<Int> { k, _ -> java.util.concurrent.CompletableFuture.completedFuture(film[k].second) }; val out = ArrayList<Int>()
        for ((k, x) in film.withIndex()) out += d.push(k, line(k, x.first)).map { it.of }
        out += d.finish().map { it.of }
        return out to d
    }

    @Test fun credits_and_shapes_are_no_dialogue() {
        val (given, d) = run(false to latin(24), true to arabic("تقول الأسطورة"), true to arabic("هناك رجال"), false to latin(5), false to nothing, true to nothing, true to arabic("نعم"))
        // a line of the subtitles' own look stays, whatever is read in it
        assertEquals(listOf(1, 2, 5, 6), given)
        assertEquals(listOf(0L, 3000L, 4000L), d.left.map { it[0] })
    }

    /** A sign of the scene drawn as the lines are, but at one side of the picture («クリスマスイヴ» of a drama): left out where no Arabic word is seen in it, and never for being hard to read. */
    @Test fun a_foreign_sign_at_one_side_is_no_line() {
        val said = listOf(arabic("لا بأس"), latin(9), nothing, ScreenCheck.Said("رجل بلا", 6, 0, -9.0), arabic("هيا بنا"), latin(9))
        val d = DialogueOnly<Int> { k, _ -> java.util.concurrent.CompletableFuture.completedFuture(said[k]) }; val out = ArrayList<Int>()
        for (k in said.indices) out += d.push(k, LetterTrack.Line(k * 1000L, k * 1000L + 900, IntArray(0), 0, IntArray(4), own = true, aside = k in 1..3)).map { it.of }
        out += d.finish().map { it.of }
        assertEquals(listOf(0, 3, 4, 5), out.sorted()); assertEquals(listOf(1000L, 2000L), d.left.map { it[0] })
    }

    /** Where a line of the subtitles would stand, a short word in another colour that is hard to make out («ريو») stays; elsewhere it is a shape, and nothing at all is one anywhere. */
    @Test fun a_short_word_where_the_lines_stand_stays() {
        val dim = ScreenCheck.Said("ريو", 3, 0, -3.0); val said = listOf(arabic("لا بأس"), arabic("هيا بنا"), dim, dim, nothing, latin(7), ScreenCheck.Said("ه", 1, 0, -0.1))
        val d = DialogueOnly<Int> { k, _ -> java.util.concurrent.CompletableFuture.completedFuture(said[k]) }; val out = ArrayList<Int>()
        for (k in said.indices) out += d.push(k, LetterTrack.Line(k * 1000L, k * 1000L + 900, IntArray(0), 0, IntArray(4), own = k < 2, placed = k >= 3)).map { it.of }
        out += d.finish().map { it.of }
        assertEquals(listOf(0, 1, 3), out.sorted())
    }

    @Test fun arabic_in_another_hand_stays_and_so_does_what_is_not_sure() {
        val dim = ScreenCheck.Said("رجل بلا", 6, 0, -1.4); val both = ScreenCheck.Said("أبي LLL", 6, 3, -0.4, 0)
        assertTrue(!dim.none && !dim.arabic)
        val (given, _) = run(true to arabic("لا بأس"), true to arabic("هيا بنا"), false to arabic("أمسكت بك"), false to dim, false to null, false to both)
        assertEquals(listOf(0, 1, 2, 3, 4), given)
    }

    @Test fun a_film_in_another_language_keeps_them_all() {
        val (given, d) = run(true to latin(20), false to latin(12), true to latin(18), true to latin(9), false to nothing)
        assertEquals(listOf(0, 1, 2, 3, 4), given.sorted()); assertTrue(d.left.isEmpty())
    }

    @Test fun a_few_lines_whose_look_is_not_known_are_told_by_their_letters() {
        val (given, _) = run(false to latin(30), false to arabic("من هناك؟"), false to arabic("أطفئ الضوء"), false to latin(14))
        assertEquals(listOf(1, 2), given)
    }

    /** The reader is slow: the lines come at once, in their order, and what it is asked about when it has told; no more than a few pictures wait for it. */
    @Test fun the_dialogue_waits_for_no_reader() {
        val asked = HashMap<Int, java.util.concurrent.CompletableFuture<ScreenCheck.Said?>>()
        val d = DialogueOnly<Int> { k, _ -> java.util.concurrent.CompletableFuture<ScreenCheck.Said?>().also { asked[k] = it } }
        fun push(k: Int, own: Boolean) = d.push(k, line(k, own)).map { it.of }
        assertEquals(listOf(0), push(0, true)); assertEquals(emptyList<Int>(), push(1, false)); assertEquals(listOf(2), push(2, true)); assertEquals(emptyList<Int>(), push(3, false))
        asked[0]!!.complete(arabic("لا")); asked[1]!!.complete(latin(20)); asked[2]!!.complete(arabic("نعم")); asked[3]!!.complete(arabic("أمسكت بك"))
        assertEquals(listOf(4, 3), push(4, true)); assertEquals(listOf(1000L), d.left.map { it[0] })
        // a sign that the picture's texts have is theirs
        val e = DialogueOnly<Int>(elsewhere = { k, _ -> k == 1 }) { _, _ -> java.util.concurrent.CompletableFuture.completedFuture(arabic("يتبع")) }
        assertEquals(listOf(0, 2), (0..2).flatMap { k -> e.push(k, line(k, k == 0)).map { it.of } } + e.finish().map { it.of })
    }

    /** Those that wait for the film's language do so in little room, as they were; and not without end: a film whose first words are far in, after many names. */
    @Test fun those_that_wait_come_back_as_they_were() {
        val r = java.util.Random(5); val px = List(40) { IntArray(64 * 20) { (0xFF shl 24) or r.nextInt(1 shl 24) } }; val laid = IntArray(64 * 20) { -it.and(255) or (0xFF shl 24) }
        val d = DialogueOnly<Int>(wide = { 64 }) { k, _ -> java.util.concurrent.CompletableFuture.completedFuture(if (k < 38) latin(9) else nothing) }
        fun of(k: Int, own: Boolean) = LetterTrack.Line(k * 1000L, k * 1000L + 900, px[k], 7, intArrayOf(1, 2, 3, 4), blend = if (k % 2 == 0) laid else null, own = own)
        val out = (0 until 40).flatMap { k -> d.push(k, of(k, false)) }
        assertEquals((0 until 16).toList(), out.map { it.of })
        val all = out + d.finish(); assertEquals((0 until 40).toList(), all.map { it.of })
        for (g in all) { assertTrue(g.line.argb.contentEquals(px[g.of])); assertTrue(if (g.of % 2 == 0) g.line.blend!!.contentEquals(laid) else g.line.blend == null); assertEquals(g.of * 1000L, g.line.startUs); assertEquals(7, g.line.ink) }
    }

    @Test fun only_a_few_pictures_are_read() {
        val (_, d) = run(*Array(300) { true to arabic("سطر $it") })
        assertEquals(2, d.reads)
    }

    @Test fun what_is_no_text() {
        // as measured on films: credits, a shape, a site's name, a page of credits with some Arabic seen in it
        for (s in listOf(latin(19), latin(5), nothing, ScreenCheck.Said("،٨LL3", 4, 2, -0.21), ScreenCheck.Said("4 م", 2, 0, -3.51), ScreenCheck.Said("LLLLL ععتل", 30, 19, -0.66), ScreenCheck.Said("اعاج !LLهL-مLL همسمهنا LLLLي", 23, 9, -0.71), ScreenCheck.Said("اااهوو أاادوو ه ه ي", 15, 0, -2.99))) assertTrue(s.text, s.none)
        for (s in listOf(arabic("لا"), arabic("أمسكوا بي"), ScreenCheck.Said("الترجمة مقدمة لكم من فريق موقع LLLL2LL", 37, 6, -0.01), ScreenCheck.Said("هه", 2, 0, -0.5), ScreenCheck.Said("١٩٤٥", 4, 0, -0.02))) assertTrue(s.text, !s.none)
    }
}
