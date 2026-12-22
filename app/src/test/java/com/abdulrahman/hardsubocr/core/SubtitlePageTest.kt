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
        val s = SubtitlePage.stack(p, big)
        assertEquals(240 + SubtitlePage.GAP + 240, s.h)
        assertEquals(-1, s.argb[(240 + SubtitlePage.GAP / 2) * s.w + 700])
        assertEquals(big.argb[5000], s.argb[(240 + SubtitlePage.GAP) * s.w + 5000])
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
    fun the_page_stands_unless_it_lost_a_part() {
        assertTrue(PageReading.same("مهلاً، ليس", "مهلا ليس"))
        assertFalse(PageReading.same("تقون", "تخون"))
        // read again, alone, where the two differed
        assertEquals("كيف تخون", PageReading.choose("كيف قون", "كيف قرن", "كيف تخون", lost = false))
        assertEquals("a second look that read half of it", "كيف تخون", PageReading.choose("كيف تخون", "كيف قرن", "كيف", lost = false))
        // the picture: when the page read nothing, lost a part, or an end of the only word
        assertEquals("همم...", PageReading.choose("", "همم...", "", lost = false))
        assertEquals("وقع سكاب بورست في", PageReading.choose("وقع في", "وقع سكاب بورست في", "وقع في", lost = true))
        assertEquals("يرقة..؟", PageReading.choose("قة...؟", "يرقة..؟", "قة...؟", lost = false))
        // a letter or two more than the page's first reading are no part of the line
        assertEquals("لا، أنا لا أخلط شيء", PageReading.choose("لا، أنا لا أخلط شيء", "الا و أنا لا أخلط شيء", "لا، أنا لا أخلط شيء", lost = true))
        assertEquals("إلى مواقعكم!", PageReading.choose("مواقعكم", "إلى مواقعكم!", "ا مواقعكم", lost = true))
        // the picture read more, and the page has its place full: its reading stands
        assertEquals("الإجازة السابقة", PageReading.choose("الإجازة السابقة", "الجبارة كان الإجازة السابقة", "الإجازة السابقة", lost = false))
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

    /** A reader that answers by the name of what it is shown; the pictures are never encoded. */
    private inner class Reader(val px: IntArray, val answers: Map<String, LensProtocol.Result>) {
        val asked = ArrayList<String>()
        val widths = ArrayList<Int>()
        val views = object : ImageResampler {
            override fun view(image: PreparedImage, x0: Int, y0: Int, x1: Int, y1: Int, scale: Float): PreparedImage? = null
            override fun pixels(image: PreparedImage) = Pixels(px, w, h)
            override fun jpeg(p: Pixels, quality: Int, name: String) = PreparedImage(ByteArray(0), "image/jpeg", p.w, p.h, name)
        }
        fun read(inks: List<IntArray> = listOf(ink())): PageReader.Reading? = kotlinx.coroutines.runBlocking {
            PageReader(views, { asked.add(it.name.substringAfter('[').substringBefore(']')); widths.add(it.width); answers.getValue(asked.last()) }, "test")
                .recognize(PreparedImage(ByteArray(0), "image/jpeg", w, h, "x", inks))
        }
    }

    /** What is read of the two views in one request: the page at the top, the picture under the white band. */
    private fun both(page: String, picture: String): LensProtocol.Result {
        val all = 240f * 2 + SubtitlePage.GAP
        fun l(t: String, y0: Float) = LensProtocol.Line(t, LensProtocol.Box(0.46f, (y0 + 170) / all, 0.27f, 66 / all, 0f),
            listOf(LensProtocol.Word(t, "", LensProtocol.Box(0.46f, (y0 + 170) / all, 0.27f, 66 / all, 0f))))
        return answer(*listOfNotNull(if (page.isEmpty()) null else l(page, 0f), if (picture.isEmpty()) null else l(picture, 240f + SubtitlePage.GAP)).toTypedArray())
    }
    private fun alone(t: String) = answer(lineOf(word(t, 240, 66, 430, 100)))

    @Test
    fun two_views_that_agree_are_one_request() {
        val px = ground(); line(px)
        val r = Reader(px, mapOf("النص والصورة" to both("شكرا لك", "شكراً لك")))
        val got = r.read()!!
        assertEquals("شكراً لك", got.text); assertTrue(got.sure); assertNull(got.again)
        assertEquals(listOf("النص والصورة"), r.asked)
    }

    @Test
    fun views_that_differ_are_settled_by_the_page_alone() {
        val px = ground(); line(px)
        val r = Reader(px, mapOf("النص والصورة" to both("كيف قون", "كيف قرن"), "النص وحده" to alone("كيف تخون")))
        val got = r.read()!!
        assertEquals("كيف تخون", got.text); assertTrue(got.sure)
        assertEquals(listOf("النص والصورة", "النص وحده"), r.asked)
        // a page nobody reads: the picture's word, and it is not sure
        val r2 = Reader(px, mapOf("النص والصورة" to both("", "همم"), "النص وحده" to answer()))
        val got2 = r2.read()!!
        assertEquals("همم", got2.text); assertFalse(got2.sure)
    }

    /** Both views agree, and neither read the page's second row: the page is asked about again, at another size. */
    @Test
    fun a_row_nobody_read_is_asked_about_again() {
        val px = ground(); line(px, foot = 50)
        // a joined word on the row below
        val parts = listOf(intArrayOf(300, 70, 305, 99), intArrayOf(340, 70, 345, 99), intArrayOf(300, 94, 345, 99))
        for (p in parts) fill(px, p[0] - 2, p[1] - 2, p[2] + 2, p[3] + 2, dark)
        for (p in parts) fill(px, p[0], p[1], p[2], p[3], white)
        fun row(t: String, y0: Int, y1: Int) = lineOf(word(t, 240, y0, 430, y1))
        val all = 240 * 2 + SubtitlePage.GAP
        fun seen(y: Int) = LensProtocol.Box(0.46f, (y + 72f) / all, 0.27f, 66f / all, 0f)
        val first = answer(*listOf(0, 240 + SubtitlePage.GAP).map { y -> LensProtocol.Line("هل تسمعني", seen(y), listOf(LensProtocol.Word("هل تسمعني", "", seen(y)))) }.toTypedArray())
        val r = Reader(px, mapOf("النص والصورة" to first, "النص وحده" to answer(row("هل تسمعني", 20, 52), row("همم", 68, 100))))
        val got = r.read(listOf(ink(y0 = 21, y1 = 50), ink(y0 = 70, y1 = 99)))!!
        assertEquals("هل تسمعني\nهمم", got.text)
        assertEquals(listOf("النص والصورة", "النص وحده"), r.asked)
        assertEquals(listOf(1440, 1080), r.widths)
    }

    @Test
    fun a_picture_with_no_letters_to_tell_has_no_page() {
        val r = Reader(ground(), emptyMap())
        val reader = PageReader(r.views, { error("not asked") }, "test")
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
}
