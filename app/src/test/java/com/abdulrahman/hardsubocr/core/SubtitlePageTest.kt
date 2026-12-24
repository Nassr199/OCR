package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.51: the subtitle's page ([SubtitlePage]) and what is made of the readings of it ([PageReader], [PageReading]).
 * Drawn frames only (no picture of a release here): strokes in a dark outline over a scene.
 */
class SubtitlePageTest {
    private val w = 720
    private val h = 120
    private val white = rgb(240, 240, 240)
    private val dark = rgb(48, 48, 48)

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun ground(c: Int = rgb(150, 150, 200)) = IntArray(w * h) { c }

    private fun fill(px: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        for (y in maxOf(0, y0)..minOf(h - 1, y1)) for (x in maxOf(0, x0)..minOf(w - 1, x1)) px[y * w + x] = c
    }

    /** A stroke of [c] from ([x0], [y0]) to ([x1], [y1]) in an outline of [edge] two pixels wide. */
    private fun stroke(px: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, c: Int = white, edge: Int = dark) {
        fill(px, x0 - 2, y0 - 2, x1 + 2, y1 + 2, edge); fill(px, x0, y0, x1, y1, c)
    }

    /** Eight letters thirty pixels high, six wide, from x 240 on, their foot on row 99. */
    private fun line(px: IntArray, c: Int = white, foot: Int = 99) { for (k in 0 until 8) stroke(px, 240 + 26 * k, foot - 29, 245 + 26 * k, foot, c) }
    private fun ink(c: Int = white, y0: Int = 70, y1: Int = 99) =
        intArrayOf((c shr 16) and 255, (c shr 8) and 255, c and 255, 30, 240, y0, 245 + 26 * 7, y1)

    private fun page(px: IntArray, vararg inks: IntArray) = SubtitlePage.draw(px, w, h, inks.toList())
    private fun black(p: SubtitlePage.Page, x: Int, y: Int, of: IntArray = p.argb) = (of[y * w + x] and 255) < 60
    private fun blank(p: SubtitlePage.Page, x: Int, y: Int, of: IntArray = p.argb) = (of[y * w + x] and 255) == 255

    @Test
    fun a_page_is_the_letters_and_nothing_of_the_scene() {
        val px = ground()
        // the scene: a dress's stripe, as white and as thick as a letter, between dark red lines
        fill(px, 480, 60, 620, 119, rgb(200, 60, 60)); stroke(px, 500, 66, 505, 96, white, rgb(150, 30, 30))
        // ...and a white wall, far wider than a letter, closed in by the outline's own colour
        stroke(px, 60, 50, 140, 110)
        line(px)
        val p = page(px, ink())!!
        for (k in 0 until 8) assertTrue("letter $k", black(p, 242 + 26 * k, 85))
        assertTrue("the stripe", blank(p, 502, 80))
        assertTrue("the wall", blank(p, 100, 80))
        assertTrue("the scene", blank(p, 20, 20))
        assertEquals(8, p.patches.size)
        assertEquals(30, p.tall)
        // with no tashkeel the page without it is the page
        assertTrue(p.bare === p.argb)
    }

    /** The scene's own white run into a letter through a break in its outline is cut from it. */
    @Test
    fun what_is_thicker_than_the_pen_is_cut_from_a_letter() {
        val px = ground(); line(px)
        // a white shape under the fourth letter, its outline broken where they meet
        stroke(px, 300, 102, 348, 117); fill(px, 319, 98, 322, 103, white)
        val p = page(px, ink())!!
        for (k in 0 until 8) assertTrue("letter $k", black(p, 242 + 26 * k, 85))
        assertTrue("the shape", blank(p, 310, 112) && blank(p, 340, 112))
    }

    @Test
    fun a_coloured_line_has_a_page_and_another_colour_is_left_out() {
        val pink = rgb(232, 137, 147)
        val px = ground(rgb(90, 160, 120)); line(px, pink)
        stroke(px, 470, 70, 475, 99, white)
        val p = page(px, ink(pink))!!
        assertTrue(black(p, 242, 85)); assertTrue(blank(p, 472, 85))
        assertNull("no ink, no page", page(px))
        assertNull("no letters of that colour", page(px, ink(rgb(20, 220, 220))))
    }

    /** A mark thinner than the video's pixels is neither the letters' colour nor the outline's: on the page, and not on its bare twin. */
    @Test
    fun tashkeel_is_on_the_page_and_not_on_the_bare_one() {
        val px = ground(); line(px)
        stroke(px, 262, 58, 273, 60, rgb(166, 166, 166))
        // the same grey away from every letter is the scene
        stroke(px, 262, 20, 273, 22, rgb(166, 166, 166))
        val p = page(px, ink())!!
        assertFalse("the mark", blank(p, 267, 59))
        assertTrue("bare", blank(p, 267, 59, p.bare))
        assertTrue("letters on both", black(p, 268, 85) && black(p, 268, 85, p.bare))
        assertTrue("the scene's", blank(p, 267, 21))
    }

    /** Two rows of a subtitle, each an ink of its own. */
    @Test
    fun two_rows_are_on_one_page() {
        val px = ground(); line(px, foot = 49); line(px, foot = 99)
        val p = page(px, ink(y0 = 20, y1 = 49), ink())!!
        assertTrue(black(p, 242, 35) && black(p, 242, 85))
        assertEquals(listOf(listOf(20, 49), listOf(70, 99)), SubtitlePage.rowsOf(p.patches).map { it.toList() })
    }

    /** A line of which two ends are known and not the middle is one line: what lies between them is looked for. */
    @Test
    fun a_lines_two_ends_are_one_line() {
        val px = ground(); line(px)
        val left = ink().also { it[6] = 271 }; val right = ink().also { it[4] = 396 }
        val p = page(px, left, right)!!
        for (k in 0 until 8) assertTrue("letter $k", black(p, 242 + 26 * k, 85))
        assertEquals(8, p.patches.size)
    }

    // ------------------------------------------------------------------ small and thin letters

    /** A line of letters fourteen pixels high (a film's at 720p): every second one has two dots over it, a pixel apart. */
    private fun small(px: IntArray, wide: Int) {
        fun s(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) { for (y in y0..y1) for (x in x0..x1) px[y * wide + x] = c }
        for (k in 0 until 10) { val x = wide / 2 - 80 + 16 * k
            s(x - 4, 55, x + 6, 81, dark); s(x, 66, x + 2, 79, white)
            if (k % 2 == 0) { s(x - 1, 59, x, 60, white); s(x + 2, 59, x + 3, 60, white) } }
    }

    @Test
    fun small_letters_are_enlarged_until_their_dots_are_apart() {
        // as large as usual where that is enough; larger for small letters; a whole frame no further than memory allows
        assertEquals(2f, SubtitlePage.enough(720, 120, listOf(ink())), 0f)
        val at720 = intArrayOf(240, 240, 240, 14, 540, 66, 692, 79)
        assertEquals(40f / 14, SubtitlePage.enough(1228, 120, listOf(at720)), 0.001f)
        assertEquals(0.8784f, SubtitlePage.enough(1920, 1080, listOf(at720)), 0.001f)
        assertEquals("nothing known of a line", SubtitlePage.scale(1228, 120), SubtitlePage.enough(1228, 120, emptyList()), 0f)

        val px = IntArray(1228 * 120) { rgb(150, 150, 200) }; small(px, 1228)
        fun patches(s: Float): Int { val b = SubtitlePage.scaled(Pixels(px, 1228, 120), s); return SubtitlePage.draw(b.argb, b.w, b.h, SubtitlePage.scaled(listOf(at720), s))!!.patches.size }
        assertEquals("ten letters and their ten dots", 20, patches(SubtitlePage.enough(1228, 120, listOf(at720))))
        assertTrue("at the size a reader takes it", patches(SubtitlePage.scale(1228, 120)) < 20)
    }

    /** A line of a video is cut about its middle to what a reader takes, or to its own ends and room for the marks there. */
    @Test
    fun a_small_line_is_cut_about_its_middle() {
        val line = intArrayOf(240, 240, 240, 30, 700, 200, 1140, 230)
        val c = SubtitlePage.shown(1844, 302, listOf(line))
        assertEquals(40f / 30, c.scale, 0.001f)
        assertEquals(1844, c.x0 + c.x1)
        assertEquals(1500f, (c.x1 - c.x0) * c.scale, 3f)
        assertEquals(listOf(110, 302), listOf(c.y0, c.y1))
        // longer than a reader takes it: its ends stay, and what comes after makes it smaller
        val long = SubtitlePage.shown(1844, 302, listOf(line.copyOf().also { it[4] = 200; it[6] = 1650 }))
        assertEquals(listOf(104, 1740), listOf(long.x0, long.x1))
        val at = SubtitlePage.cut(listOf(line), c).single()
        assertEquals(listOf(240, 240, 240, 40, Math.round((700 - c.x0) * c.scale), 120, Math.round((1140 - c.x0) * c.scale), 160), at.toList())
        val px = IntArray(1844 * 302); px[215 * 1844 + 900] = white
        assertEquals(white, SubtitlePage.cut(Pixels(px, 1844, 302), SubtitlePage.Cut(700, 200, 1140, 231, 1f)).let { it.argb[15 * it.w + 200] })
        // letters large enough already: the picture whole
        assertEquals(listOf(0, 0, 720, 120), SubtitlePage.shown(720, 120, listOf(ink())).let { listOf(it.x0, it.y0, it.x1, it.y1) })
    }

    /** Made smaller, a picture keeps its mean: a dot becomes a grey one, and is not lost between two pixels. */
    @Test
    fun a_picture_made_to_fit_keeps_its_dots() {
        val p = Pixels(IntArray(2100 * 300) { -1 }, 2100, 300)
        for (k in 0 until 50) for (y in 100..102) for (x in 0..2) p.argb[y * 2100 + 20 + 41 * k + x] = 0xFF000000.toInt()
        val f = SubtitlePage.fitted(p)
        assertEquals(listOf(1500, 214), listOf(f.w, f.h))
        fun ink(q: Pixels) = q.argb.sumOf { (255 - (it and 255)).toLong() }.toDouble()
        assertEquals(ink(p) * f.w * f.h / (p.w * p.h), ink(f), ink(f) * 0.02)
        for (k in 0 until 50) { val x = (20 + 41 * k) * 1500 / 2100; assertTrue("dot $k", (70..74).any { y -> (x..x + 2).any { (f.argb[y * 1500 + it] and 255) < 90 } }) }
        assertTrue(SubtitlePage.fitted(Pixels(ground(), w, h)).argb.size == w * h)
    }

    /** Strokes thinner than two pixels never come to their line's colour: in a line of them they are its letters, in another a shape of the scene. */
    @Test
    fun thin_letters_are_darker_than_their_line() {
        val across = intArrayOf(150, 186, 226, 186, 150)
        fun bar(px: IntArray, x: Int) { stroke(px, x, 70, x + 4, 99); for (y in 70..99) for (e in 0..4) px[y * w + x + e] = rgb(across[e], across[e], across[e]) }
        // an alef, then two strokes joined at their foot, four times
        val px = ground()
        for (k in 0 until 4) {
            val x = 240 + 52 * k
            fill(px, x + 18, 93, x + 42, 101, dark); bar(px, x); bar(px, x + 20); bar(px, x + 36)
            for (y in 95..99) for (i in x + 22..x + 38) { val v = maxOf(px[y * w + i] and 255, across[y - 95]); px[y * w + i] = rgb(v, v, v) }
        }
        val p = page(px, ink())!!
        for (k in 0 until 4) for (at in intArrayOf(2, 22, 38)) assertTrue("stroke at ${240 + 52 * k + at}", (p.argb[80 * w + 240 + 52 * k + at] and 255) < 110)
        val flat = ground(); line(flat); bar(flat, 500)
        assertTrue("beside flat letters", blank(page(flat, ink())!!, 502, 85))
    }

    /** Dots of two or three pixels of the video are darker than their line: among such dots a darker one is a dot too; beside bright ones it is no letter's. */
    @Test
    fun tiny_dots_are_as_dark_as_their_neighbours() {
        val black = rgb(16, 16, 16)
        fun read(others: Int, one: Int): SubtitlePage.Page {
            val px = ground()
            for (k in 0 until 8) stroke(px, 240 + 26 * k, 70, 245 + 26 * k, 99, white, black)
            for (k in 1..3) (if (k == 2) one else others).let { stroke(px, 241 + 26 * k, 105, 244 + 26 * k, 108, rgb(it, it, it), black) }
            return page(px, ink())!!
        }
        fun dot(p: SubtitlePage.Page, k: Int) = !blank(p, 242 + 26 * k, 106, p.bare)
        val dim = read(others = 200, one = 176)
        for (k in 1..3) assertTrue("dot $k", dot(dim, k))
        val bright = read(others = 240, one = 176)
        assertTrue("the bright ones", dot(bright, 1) && dot(bright, 3))
        assertTrue("a dark one beside them", !dot(bright, 2))
        // what is half as light as the line is no dot of any line
        assertTrue("the scene's", !dot(read(others = 200, one = 140), 2))
    }

    /** With nothing learned of its video, a picture's own line of text gives its ink. */
    @Test
    fun a_picture_alone_gives_its_ink() {
        val px = ground(); line(px)
        val q = SubtitlePage.inksIn(Pixels(px, w, h)).single()
        assertTrue(q.take(3).all { it in 235..245 })
        assertEquals(listOf(240, 70, 427, 99), q.drop(4))
        assertTrue(SubtitlePage.inksIn(Pixels(ground(), w, h)).isEmpty())
    }

    @Test
    fun a_picture_is_enlarged_as_far_as_a_reader_takes_it() {
        assertEquals(2f, SubtitlePage.scale(720, 120), 0f)
        assertEquals(1.5625f, SubtitlePage.scale(960, 196), 0f)
        // nearly as large as it can be: left as it is; larger: brought down
        assertEquals(1f, SubtitlePage.scale(1440, 240), 0f)
        assertEquals(0.78125f, SubtitlePage.scale(1920, 300), 0f)
        val px = ground(); line(px)
        val big = SubtitlePage.scaled(Pixels(px, w, h), 2f)
        assertEquals(1440 to 240, big.w to big.h)
        assertEquals(rgb(150, 150, 200), big.argb[10 * 1440 + 10])
        assertEquals(white, big.argb[170 * 1440 + 485])
        // a letter's page from the enlarged picture, its ink enlarged with it
        val p = SubtitlePage.draw(big.argb, big.w, big.h, SubtitlePage.scaled(listOf(ink()), 2f))!!
        assertEquals(60, p.tall); assertEquals(8, p.patches.size)
        // what is sent is the part its letters stand on, and as much white around them as asked for
        val c = p.cropped(0.5f)
        val l = p.patches.minOf { it[0] }; val r = p.patches.maxOf { it[2] }; val t = p.patches.minOf { it[1] }; val f = p.patches.maxOf { it[3] }
        assertEquals(listOf(l - 30, t - 30), listOf(c.x0, c.y0)); assertEquals(listOf(r - l + 61, f - t + 61), listOf(c.w, c.h))
        for (y in 0 until c.h step 7) for (x in 0 until c.w step 5) assertEquals(p.argb[(y + c.y0) * p.w + x + c.x0], c.argb[y * c.w + x])
        assertEquals(30, c.patches.minOf { it[0] }); assertTrue(c.bare === c.argb)
    }

    // ------------------------------------------------------------------ marks by their shape

    private fun word(t: String, x0: Int, y0: Int, x1: Int, y1: Int) =
        LensProtocol.Word(t, " ", LensProtocol.Box((x0 + x1) / 2f / w, (y0 + y1) / 2f / h, (x1 - x0).toFloat() / w, (y1 - y0).toFloat() / h, 0f))
    private fun lineOf(vararg ws: LensProtocol.Word): LensProtocol.Line {
        val b = ws.map { it.box!! }
        val x0 = b.minOf { it.cx - it.w / 2 }; val x1 = b.maxOf { it.cx + it.w / 2 }; val y0 = b.minOf { it.cy - it.h / 2 }; val y1 = b.maxOf { it.cy + it.h / 2 }
        return LensProtocol.Line(ws.joinToString(" ") { it.text }, LensProtocol.Box((x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0, 0f), ws.toList())
    }
    private fun answer(vararg ls: LensProtocol.Line) = LensProtocol.Result(ls.map { LensProtocol.Paragraph(listOf(it), it.box) }, "ar", null)
    private fun pageOf(vararg patches: IntArray) = SubtitlePage.Page(IntArray(w * h) { -1 }, w, h, 40, patches.toList())

    @Test
    fun a_wide_mark_over_an_alef_is_a_madda_and_a_narrow_one_a_hamza() {
        val alef = intArrayOf(500, 50, 508, 88, 300); val rest = intArrayOf(420, 60, 490, 95, 900)
        val madda = intArrayOf(494, 40, 514, 46, 90); val hamza = intArrayOf(500, 34, 508, 46, 70)
        fun read(t: String, mark: IntArray) = SubtitlePage.alefs(answer(lineOf(word(t, 418, 34, 512, 96))), pageOf(alef, rest, mark)).lines.single().text
        assertEquals("آكلها", read("أكلها", madda))
        assertEquals("أكلها", read("آكلها", hamza))
        assertEquals("أكلها", read("أكلها", hamza))
        // no mark seen, or a word that does not begin with one: as read
        assertEquals("أكلها", SubtitlePage.alefs(answer(lineOf(word("أكلها", 418, 34, 512, 96))), pageOf(alef, rest)).lines.single().text)
        assertEquals("سأكلها", read("سأكلها", madda))
    }

    @Test
    fun a_line_gets_the_dialogue_dash_its_page_has_drawn() {
        val a = listOf(intArrayOf(300, 10, 400, 48, 1500), intArrayOf(412, 30, 424, 34, 60))
        val b = listOf(intArrayOf(280, 70, 400, 108, 1800), intArrayOf(412, 90, 424, 94, 60))
        val first = lineOf(word("-", 410, 10, 426, 48), word("هوليا", 300, 10, 402, 48)); val second = lineOf(word("ابتعدي", 280, 70, 402, 108))
        fun read(p: SubtitlePage.Page, vararg l: LensProtocol.Line) = SubtitlePage.dashes(answer(*l), p).lines.map { it.text }
        assertEquals(listOf("- هوليا", "- ابتعدي"), read(pageOf(*(a + b).toTypedArray()), first, second))
        assertEquals("none drawn", listOf("- هوليا", "ابتعدي"), read(pageOf(*(a + b.take(1)).toTypedArray()), first, second))
        assertEquals("no line has one", listOf("هوليا", "ابتعدي"), read(pageOf(*(a + b).toTypedArray()), lineOf(word("هوليا", 300, 10, 402, 48)), second))
        // read already, as a line of its own
        val alone = lineOf(word("-", 410, 86, 426, 98))
        assertEquals(listOf("- هوليا", "ابتعدي", "-"), read(pageOf(*(a + b).toTypedArray()), first, second, alone))
    }

    // ------------------------------------------------------------------ the choice between readings

    @Test
    fun the_same_words_and_the_lines_that_are_the_subtitles() {
        assertTrue(PageReading.same("مهلاً، ليس", "مهلا ليس"))
        assertFalse(PageReading.same("تقون", "تخون"))
        // a line with no Arabic letter is a sign of the picture
        assertEquals("مهلاً\nليس الآن", PageReading.ours("SALE 50\nمهلاً\nليس الآن"))
        assertTrue(PageReading.same("مهلاً\n2020", "مهلا"))
        assertEquals("OK", PageReading.ours("OK"))
    }

    /** A page that drew nothing where the other has a word: a word in another colour; a dot or a bar there is nothing. */
    @Test
    fun a_page_lacks_what_the_other_has() {
        /** A page with those boxes full of ink, [by] times as large as the picture. */
        fun inked(vararg b: IntArray, by: Float = 1f): SubtitlePage.Page {
            val pw = (w * by).toInt(); val ph = (h * by).toInt(); val px = IntArray(pw * ph) { -1 }
            val at = b.map { q -> IntArray(4) { (q[it] * by).toInt() } }
            for (q in at) for (y in q[1]..q[3]) for (x in q[0]..q[2]) px[y * pw + x] = 0xFF000000.toInt()
            return SubtitlePage.Page(px, pw, ph, (39 * by).toInt(), at.map { it + ((it[2] - it[0] + 1) * (it[3] - it[1] + 1)) })
        }
        val a = intArrayOf(300, 60, 380, 98); val b = intArrayOf(390, 60, 470, 98); val c = intArrayOf(500, 60, 580, 98)
        assertTrue(PageReading.lacks(inked(a, b), inked(a, b, c))); assertFalse(PageReading.lacks(inked(a, b, c), inked(a, b))); assertFalse(PageReading.lacks(inked(a, b, c), inked(a, b, c)))
        assertFalse("a bar and a dot", PageReading.lacks(inked(a, b), inked(a, b, intArrayOf(500, 60, 505, 98), intArrayOf(520, 50, 526, 56))))
        // of another size
        assertTrue(PageReading.lacks(inked(a, b, by = 0.5f), inked(a, b, c))); assertFalse(PageReading.lacks(inked(a, b, by = 0.5f), inked(a, b)))
    }

    @Test
    fun a_part_is_lost_where_the_picture_has_a_word_and_the_page_no_ink() {
        val p = pageOf(intArrayOf(300, 60, 380, 98, 1500), intArrayOf(390, 60, 470, 98, 1500))
        fun lost(vararg ws: IntArray) = PageReading.lost(ws.toList(), p)
        val a = intArrayOf(298, 58, 382, 100, 4); val b = intArrayOf(388, 58, 472, 100, 4)
        assertFalse(lost(a, b))
        assertTrue("a word beside them", lost(a, b, intArrayOf(485, 58, 560, 100, 4)))
        assertFalse("a stroke read as two letters", lost(a, b, intArrayOf(485, 58, 510, 100, 2)))
        assertFalse("a logo far away on their row", lost(a, b, intArrayOf(620, 58, 700, 100, 5)))
        assertTrue("another row of theirs", lost(a, b, intArrayOf(320, 8, 450, 46, 6)))
        assertFalse("text at the side", lost(a, b, intArrayOf(20, 8, 150, 46, 6)))
        assertTrue("a page with no letters", PageReading.lost(listOf(a), pageOf()))
    }

    @Test
    fun a_row_with_a_word_and_nothing_read_there_was_left_out() {
        val first = intArrayOf(300, 10, 420, 48, 1500); val word = intArrayOf(320, 70, 380, 100, 900)
        val read = intArrayOf(298, 8, 422, 50, 5); val below = intArrayOf(318, 68, 382, 102, 3)
        assertTrue(PageReading.rowLeft(listOf(read), pageOf(first, word)))
        assertFalse(PageReading.rowLeft(listOf(read, below), pageOf(first, word)))
        assertFalse("one row", PageReading.rowLeft(listOf(read), pageOf(first)))
        // strokes of the scene: too low, too narrow or too thin for a word
        for (s in listOf(intArrayOf(320, 70, 380, 80, 500), intArrayOf(320, 70, 340, 108, 700), intArrayOf(320, 70, 400, 110, 350)))
            assertFalse(s.toList().toString(), PageReading.rowLeft(listOf(read), pageOf(first, s)))
    }

    @Test
    fun tashkeel_comes_from_whichever_look_saw_it() {
        assertEquals("لن أنسى أبداً ذلك.", PageReading.withTashkeel("لن أنسى أبدا ذلك.", listOf("لن أنسى أبداً، ذلك")))
        assertEquals("its own stays", "شكراً لكِ", PageReading.withTashkeel("شكراً لك", listOf("شكرًا لكِ")))
        assertEquals("another word gives none", "كان دافئا", PageReading.withTashkeel("كان دافئا", listOf("كان دائماً")))
        assertEquals("مرارا\nوتكراراً", PageReading.withTashkeel("مرارا\nوتكرارا", listOf("وتكراراً")))
    }

    /** One look passes over a stop that another sees: it is taken over, after the word it stood by. */
    @Test
    fun a_stop_comes_from_whichever_look_saw_it() {
        fun s(t: String, vararg o: String) = PageReading.withStops(t, o.toList())
        assertEquals("إلى مواقعكم!", s("إلى مواقعكم", "إلى مواقعكم !"))
        assertEquals("ماذا؟ أليست هذه مييوكي-سان؟", s("ماذا؟ أليست هذه مييوكي-سان", "ماذا؟ أليست هذه مييوكي-سان؟"))
        assertEquals("الحلقة القادمة: الجهد والنتيجة", s("الحلقة القادمة الجهد والنتيجة", "الحلقة القادمة الجهد والنتيجة", "الحلقة القادمة: الجهد والنتيجة"))
        assertEquals("its own stays", "مهلاً. هيا", s("مهلاً. هيا", "مهلاً! هيا"))
        assertEquals("after its tashkeel", "حسناً, انه نفس\nالتصرف...", s("حسناً انه نفس\nالتصرف", ".. حسناً, انه نفس التصرف ..."))
        assertEquals("another word gives none", "كيف تخون", s("كيف تخون", "كيف قون!"))
        assertEquals("a spot of the scene", "هو عن بوني, شو؟", s("هو عن بوني, شو؟", "هو عن. بوني, شو؟"))
        assertEquals("لنبدأ.\nهيا.", s("لنبدأ\nهيا", "لنبدأ.\nهيا."))
        assertEquals("dots in place of a word", "من النادر أن نجتمع أربعتنا", s("من النادر أن نجتمع أربعتنا", "من النادر أن ... أربعتنا", "من النادر أن..."))
        assertEquals("نعم", s("نعم", "نعم")); assertEquals("", s("", "!"))
    }

    /** A bar as high as a letter with a dot under it, past the last word, is a mark of exclamation; an alef there is not. */
    @Test
    fun an_exclamation_mark_is_known_by_its_shape() {
        val word = intArrayOf(300, 50, 500, 88, 3000); val bar = intArrayOf(282, 50, 287, 76, 140); val dot = intArrayOf(282, 81, 287, 86, 30)
        fun read(t: String, vararg p: IntArray) = SubtitlePage.cries(answer(lineOf(word(t, 298, 48, 502, 90))), pageOf(*p)).lines.single().text
        assertEquals("مواقعكم!", read("مواقعكم", word, bar, dot))
        assertEquals("مواقعكم!", read("مواقعكم!", word, bar, dot)); assertEquals("مواقعكم؟", read("مواقعكم؟", word, bar, dot))
        assertEquals("no dot", "مواقعكم", read("مواقعكم", word, bar))
        assertEquals("a dot of the row below", "مواقعكم", read("مواقعكم", word, bar, intArrayOf(282, 98, 287, 103, 30)))
        assertEquals("more of the line past it", "مواقعكم", read("مواقعكم", word, bar, dot, intArrayOf(240, 50, 270, 88, 500)))
        assertEquals("inside the word", "مواقعكم", read("مواقعكم", intArrayOf(340, 50, 500, 88, 2600), intArrayOf(330, 50, 335, 76, 140), intArrayOf(330, 81, 335, 86, 30), intArrayOf(300, 60, 322, 88, 400)))
    }

    /** Letters whose outline is faint may lose one, or a dot: the page's reading gets it from the picture's, and nothing else. */
    @Test
    fun a_faint_page_gets_its_lost_letters_from_the_picture() {
        fun m(page: String, picture: String) = PageReading.mended(page, picture)
        assertEquals("a letter", "الياكينيكا هو اللحم المشوي", m("الياكينيكا هو للحم المشوي", "الباكينيكا هو اللحم المشوي"))
        assertEquals("a dot", "يتكون من فول الصويا", m("يتكون من مول الصويا", "يتكون من فول الصويا"))
        assertEquals("letters between two words", "ياكيتوري هو الدجاج المشوي", m("ياكيتوري هوا جاج المشوي", "ياكيتوري هو الدجاج المشوي"))
        // the page's own letters stay where the picture has others, or fewer
        assertEquals("كيف تفوز", m("كيف تفوز", "كيف قرن"))
        assertEquals("لقد أتيت", m("لقد أتيت", "لد أتيت"))
        assertEquals("شينسيكي", m("شينسيكي", "شبنسبكي"))
        assertEquals("another text altogether", "نعم", m("نعم", "ترجمة أخرى طويلة"))
        assertEquals("", m("", "نعم"))
    }

    // ------------------------------------------------------------------ a whole reading

    /** A reader that answers by what each strip is ([Sheaf]): the page by the letters' colour, with its tashkeel or without it, and the picture; nothing is encoded. */
    private inner class Reader(val px: IntArray, val answers: Map<String, LensProtocol.Result>) {
        val asked: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
        val views = object : ImageResampler {
            override fun view(image: PreparedImage, x0: Int, y0: Int, x1: Int, y1: Int, scale: Float): PreparedImage? = null
            override fun pixels(image: PreparedImage) = Pixels(px, w, h)
            override fun jpeg(p: Pixels, quality: Int, name: String) = PreparedImage(ByteArray(0), "image/jpeg", p.w, p.h, name)
        }
        fun read(inks: List<IntArray> = listOf(ink())): PageReader.Reading? = kotlinx.coroutines.runBlocking {
            val sheaf = Sheaf(views, { image, bands -> val of = image.name.substringAfter('[').substringBefore(']'); asked.add(of); bands.map { answers.getValue(of) } }, 2)
            PageReader(views, sheaf, "test").recognize(PreparedImage(ByteArray(0), "image/jpeg", w, h, "x", inks))
        }
    }
    private val PAGE = "النص باللون"; private val BARE = "النص باللون، بلا تشكيل"; private val PICTURE = "الصورة"

    /** What is read of a strip: [t], over its middle. */
    private fun shown(vararg t: String): LensProtocol.Result = answer(*t.mapIndexed { i, x -> val k = h / t.size; lineOf(word(x, 80, k * i + k * 3 / 10, 640, k * i + k * 7 / 10)) }.toTypedArray())

    @Test
    fun two_looks_that_agree_are_enough() {
        val px = ground(); line(px)
        val r = Reader(px, mapOf(BARE to shown("شكرا لك"), PICTURE to shown("شكراً لك")))
        val got = r.read()!!
        assertEquals("شكراً لك", got.text); assertTrue(got.sure); assertTrue(got.witnesses.isEmpty())
        assertEquals(setOf(BARE, PICTURE), r.asked.toSet()); assertEquals(2, r.asked.size)
    }

    @Test
    fun looks_that_differ_are_followed_by_another() {
        val px = ground(); line(px)
        stroke(px, 262, 58, 273, 60, rgb(166, 166, 166))      // a mark: the page has a bare twin
        val r = Reader(px, mapOf(PAGE to shown("كيف قون"), PICTURE to shown("كيف قرن"), BARE to shown("كيف قون")))
        val got = r.read()!!
        assertEquals("كيف قون", got.text); assertTrue(got.sure)
        assertEquals("all that was read of it is told", 3, got.witnesses.size); assertTrue(("الصورة" to "كيف قرن") in got.witnesses)
        assertEquals(listOf(PAGE, PICTURE, BARE).sorted(), r.asked.sorted())
        // a page nobody reads: the picture's word, and it is not sure
        val got2 = Reader(px, mapOf(PAGE to answer(), PICTURE to shown("همم"), BARE to answer())).read()!!
        assertEquals("همم", got2.text); assertFalse(got2.sure)
    }

    /** Both looks agree, and neither read the page's second row: the page is asked about again. */
    @Test
    fun a_row_nobody_read_is_asked_about_again() {
        val px = ground(); line(px, foot = 50)
        // a joined word on the row below, and a mark
        val parts = listOf(intArrayOf(300, 70, 305, 99), intArrayOf(340, 70, 345, 99), intArrayOf(300, 94, 345, 99))
        for (p in parts) fill(px, p[0] - 2, p[1] - 2, p[2] + 2, p[3] + 2, dark)
        for (p in parts) fill(px, p[0], p[1], p[2], p[3], white)
        stroke(px, 262, 10, 273, 12, rgb(166, 166, 166))
        val first = answer(lineOf(word("هل تسمعني", 80, 20, 640, 50)))
        val r = Reader(px, mapOf(PAGE to first, PICTURE to first, BARE to shown("هل تسمعني", "همم")))
        val got = r.read(listOf(ink(y0 = 21, y1 = 50), ink(y0 = 70, y1 = 99)))!!
        assertTrue(BARE in r.asked)
        assertEquals("هل تسمعني", got.text.lines().first())
    }

    @Test
    fun a_picture_with_no_letters_to_tell_has_no_page() {
        val r = Reader(ground(), emptyMap())
        val reader = PageReader(r.views, Sheaf(r.views, { _, _ -> error("not asked") }, 2), "test")
        val got = kotlinx.coroutines.runBlocking { reader.recognize(PreparedImage(ByteArray(0), "image/jpeg", w, h, "x")) }
        assertNull(got)
        assertNotNull("it is read enlarged", reader.enlarged)
        assertEquals(1440, reader.enlarged!!.width)
    }

    // ------------------------------------------------------------------ Google Vision's answers in the same form

    @Test
    fun a_vision_answer_reads_as_lens_does() {
        val ws = listOf(
            VisionLayout.Word("بخير", 100, 60, 180, 100, 0.98f, 0), VisionLayout.Word("؟", 84, 60, 98, 100, 0.98f, 0),
            VisionLayout.Word("أنت", 200, 60, 260, 100, 0.98f, 0), VisionLayout.Word("هل", 280, 60, 330, 100, 0.98f, 0)
        )
        val r = VisionLayout.asResult(ws, w, h)
        assertEquals("هل أنت بخير؟", r.readingText(w, h))
        assertEquals(VisionLayout.rebuild(ws), r.readingText(w, h))
        assertEquals(listOf("هل", "أنت", "بخير", "؟"), r.lines.single().words.map { it.text })
        assertEquals(listOf(280, 60, 330, 100, 2), r.arabicWordBoxes(w, h).first().toList())
        assertTrue(VisionLayout.asResult(emptyList(), w, h).lines.isEmpty())
    }

    /** 3.0.52: two letters one page alone showed, and no word, are a stroke of the scene; a short word is a subtitle. */
    @Test fun strokes_of_the_scene_are_no_subtitle() {
        fun looks(shapes: String, net: String, picture: String) = listOf(LetterCheck.Look(shapes, Sheaf.SHAPES), LetterCheck.Look(net, Sheaf.NET), LetterCheck.Look(picture, Sheaf.PICTURE))
        fun stroke(t: String, l: List<LetterCheck.Look>, shown: Double = -0.3) = PageReading.stroke(t, l) { shown }
        assertTrue(stroke("ات", looks("ات", "", "")))
        assertTrue("foreign text beside it", stroke("دا\nTV TOKYO", looks("دا\nTV TOKYO", "TV TOKYO", "TV TOKYO")))
        assertFalse("two pages have it", stroke("ات", looks("ات", "ات", "")))
        assertFalse("the picture has it", stroke("ات", looks("ات", "", "ات")))
        for (w in listOf("لا", "هل؟", "اه...", "قف!", "خذي", "امم..", "نعم")) assertFalse(w, stroke(w, looks(w, "", "")))
        assertTrue("a word its page does not show", stroke("ان", looks("ان", "", ""), -3.4))
        assertFalse(stroke("نعم", looks("نعم", "", ""), -3.4))
        assertFalse(stroke("", looks("", "", "")))
    }

    /** The mark a line ends with is as the app's own reader sees it, one for another; other stops are left as they were read. */
    @Test
    fun the_mark_a_line_ends_with() {
        assertEquals("حسنا, لنبدأ!", PageReading.ended("حسنا, لنبدأ:", "حسنا, لنبدأ!"))
        assertEquals("نعم!", PageReading.ended("نعم؟", "نعم !"))
        assertEquals("لماذا؟", PageReading.ended("لماذا.", "لماذا؟"))
        // the same mark, several of them, dots, none, or no word of the reader's: as it was read
        for ((t, seen) in listOf("لماذا؟" to "لماذا؟", "لماذا?" to "لماذا؟", "لا!!" to "لا؟", "لا..." to "لا!", "لا" to "لا!", "لا؟" to "لا", "لا؟" to "لا؛", "لا؟" to null, "!" to "؟", "" to "لا!"))
            assertEquals(t, PageReading.ended(t, seen))
    }
}
