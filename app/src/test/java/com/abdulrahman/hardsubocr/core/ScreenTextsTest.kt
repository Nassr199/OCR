package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.60: the texts of the picture itself ([ScreenTexts], [ScreenCheck], [ScreenList]). Synthetic pictures only: strokes for letters. */
class ScreenTextsTest {
    private val w = 480
    private val h = 270
    private val f = 41_708L

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    /** A scene that moves: soft bands, neither light nor dark. */
    private fun scene(n: Int): IntArray = IntArray(w * h) { i -> val x = i % w; val y = i / w; val g = 110 + ((x + n * 3) / 40 % 2) * 12 + (y / 50 % 2) * 8; rgb(g, g, g - 6) }
    private val tall = listOf(26, 12, 26, 18, 26, 12, 20, 26)
    /** Strokes [colour] with their foot at [y0], and round them a border of [border] (null: none). */
    private fun write(px: IntArray, x0: Int, y0: Int, strokes: List<Int>, colour: Int, border: Int? = null) {
        var x = x0
        for (t in strokes) {
            if (border != null) for (y in y0 - t - 2 until y0 + 2) for (a in x - 2 until x + 6) if (y in 0 until h && a in 0 until w) px[y * w + a] = border
            for (y in y0 - t until y0) for (a in x until x + 4) if (y in 0 until h && a in 0 until w) px[y * w + a] = colour
            x += 11
        }
    }
    private val white = rgb(240, 238, 236); private val black = rgb(14, 14, 16)

    /** The texts found in [frames] pictures, each made by [at]. */
    private fun run(frames: Int, areas: List<ScreenTexts.Area> = emptyList(), frameUs: Long = f, thin: Int = 1, into: ((ScreenTexts) -> Unit)? = null, at: (Int) -> IntArray): List<ScreenTexts.Found> {
        val t = ScreenTexts(w, h, frameUs, areas, thin); val out = ArrayList<ScreenTexts.Found>()
        for (n in 0 until frames) {
            val px = at(n); val lum = ScreenTexts.thinned(LetterTrack.lumOf(px, w, h, ByteArray(w * h)), w, h, thin)
            out += t.push(n * frameUs, lum, if (n % t.every == 0) t.look(px) else null) { px }
        }
        out += t.finish(frames * frameUs); into?.invoke(t)
        return out
    }
    private fun times(l: List<ScreenTexts.Found>) = l.map { it.startUs / f to it.endUs / f }
    /** Without the dark shapes the outlines of light letters make: the same text once more, as the reader's words tell at the end ([ScreenList]). */
    private fun light(l: List<ScreenTexts.Found>) = l.filter { !it.dark }

    /** A card in the middle: from the first frame that shows it to the first that does not, though a look comes only every fourth. */
    @Test
    fun a_card_is_there_from_its_first_frame_to_its_last() {
        for (thin in 1..2) {
            val got = light(run(120, thin = thin) { n -> scene(n).also { if (n in 21 until 83) write(it, 180, 140, tall, white, black) } })
            assertEquals("every $thin", listOf(21L to 83L), times(got))
            val b = got.single().box
            assertEquals(listOf(180, 114, 180 + 7 * 11 + 3, 139), b.toList())
            assertFalse(got.single().dark)
            assertEquals(20 * f, got.single().beforeUs); assertEquals(82 * f, got.single().lastUs)
        }
    }

    /** Letters with no outline, light on a mid-grey picture and dark on a light sign, are seen as well. */
    @Test
    fun letters_without_an_outline_light_or_dark_are_seen() {
        val light = run(90) { n -> scene(n).also { if (n in 10 until 70) write(it, 180, 140, tall, white) } }
        assertEquals(listOf(10L to 70L), times(light)); assertFalse(light.single().dark)
        val sign = run(90) { n -> scene(n).also { px -> for (y in 90 until 160) for (x in 150 until 300) px[y * w + x] = rgb(214, 208, 190); if (n in 10 until 70) write(px, 180, 140, tall, rgb(60, 30, 30)) } }
        assertEquals(listOf(10L to 70L), times(sign)); assertTrue(sign.single().dark)
        assertTrue(sign.single().texts[0].colour.zip(listOf(60, 30, 30)).all { (a, b) -> Math.abs(a - b) <= 3 })
    }

    /** What runs across the picture, and what shows for a third of a second, are none. */
    @Test
    fun neither_a_ticker_nor_a_flash_is_a_text() {
        assertEquals(emptyList<Any>(), times(run(100) { n -> scene(0).also { write(it, 470 - 4 * n, 250, tall + tall, white, black) } }))
        assertEquals(emptyList<Any>(), times(run(60) { n -> scene(n).also { if (n in 20 until 28) write(it, 180, 140, tall, white, black) } }))
    }

    /** What stands for more than a minute is a logo: none, and its place is told. */
    @Test
    fun a_logo_is_none_and_its_place_is_known() {
        var stood = emptyList<IntArray>()
        val got = light(run(700, frameUs = 100_000L, into = { stood = it.stood }) { n -> scene(n).also { px -> write(px, 20, 40, tall, white, black); if (n in 200 until 240) write(px, 180, 140, tall, white, black) } })
        assertEquals(listOf(20_000_000L to 24_000_000L), got.map { it.startUs to it.endUs })
        assertTrue(stood.any { it.toList() == listOf(20, 14, 20 + 7 * 11 + 3, 39) }); assertTrue(stood.all { it[2] < 120 && it[3] < 60 })
    }

    /** Two rows of a card in one colour are one text; a sign in another colour beside them is its own. */
    @Test
    fun a_card_of_two_rows_is_one_and_another_colour_is_another() {
        val got = light(run(90) { n -> scene(n).also { if (n in 10 until 70) { write(it, 160, 120, tall, white, black); write(it, 171, 156, tall.drop(2), white, black); write(it, 290, 140, tall, rgb(240, 200, 60), black) } } })
        assertEquals(2, got.size)
        assertTrue(got.all { it.startUs == 10 * f && it.endUs == 70 * f })
        assertEquals(1, got.count { it.box.toList() == listOf(160, 94, 160 + 7 * 11 + 3, 155) })
    }

    /** One that fades in is there from the frame its letters can be told in, and kept as it is once it is whole. */
    @Test
    fun a_text_that_fades_in_is_kept_whole() {
        val got = light(run(110) { n -> scene(0).also { px ->
            if (n in 20 until 90) { val a = minOf(1f, (n - 19) / 10f); val was = px.copyOf(); write(px, 180, 140, tall, white, black)
                for (i in px.indices) if (px[i] != was[i]) {
                    fun m(s: Int) = (((was[i] shr s) and 255) * (1 - a) + ((px[i] shr s) and 255) * a).toInt() shl s
                    px[i] = (0xFF shl 24) or m(16) or m(8) or m(0)
                }
            }
        } })
        assertEquals(1, got.size)
        assertTrue("from ${got[0].startUs / f}", got[0].startUs / f in 20..27); assertEquals(90L, got[0].endUs / f)
        assertEquals(tall.size, got[0].texts.sumOf { it.cells.size })
    }

    /** 3.0.61: a card that fades in over a still picture, and out, is there from the first frame with a trace of it (a twentieth of it) to the last; one that comes at once, on its frame. */
    @Test
    fun a_card_that_fades_is_there_from_its_first_trace() {
        for (thin in 1..2) {
            val got = run(150, thin = thin) { n ->
                val was = scene(0); val px = was.copyOf().also { write(it, 180, 140, tall, white, black) }
                // 20 frames in, 12 out: 4 % of it at frame 30
                val a = when { n < 30 -> 0.0; n < 50 -> 0.04 + 0.96 * (n - 30) / 20; n < 100 -> 1.0; n < 112 -> 1.0 - (n - 99) / 13.0; else -> 0.0 }
                fun mixed(x: Int, y: Int, s: Int): Int = Math.round(((x shr s) and 255) * (1 - a) + ((y shr s) and 255) * a).toInt() shl s
                IntArray(px.size) { i -> (0xFF shl 24) or mixed(was[i], px[i], 16) or mixed(was[i], px[i], 8) or mixed(was[i], px[i], 0) }
            }
            val t = light(got).single(); assertEquals("every $thin", 30L to 112L, t.startUs / f to t.endUs / f); assertEquals(29 * f, t.beforeUs); assertEquals(111 * f, t.lastUs)
        }
    }

    /** 3.0.61: the same over a scene that moves, cut to another while the card fades out: followed part by part to within a frame or two of its last trace; and what goes at once goes at once. */
    @Test
    fun a_card_that_fades_over_a_moving_scene_is_followed_through_a_cut() {
        fun moving(n: Int): IntArray = IntArray(w * h) { i -> val x = i % w; val y = i / w
            val g = if (n < 104) 100 + (34 * Math.sin((x + 3 * n) / 13.0) + 26 * Math.cos((y - n) / 9.0 + x / 31.0)).toInt() else 90 + (40 * Math.sin((x - 2 * n) / 7.0 + y / 17.0)).toInt(); rgb(g, g, g) }
        for (thin in 1..2) for (fades in listOf(true, false)) {
            val got = run(160, thin = thin) { n ->
                val was = moving(n); val px = was.copyOf().also { write(it, 140, 120, tall + tall, rgb(176, 176, 176), rgb(24, 24, 24)); write(it, 146, 160, (tall + tall).reversed(), rgb(176, 176, 176), rgb(24, 24, 24)) }
                val a = when { !fades -> if (n in 30 until 100) 1.0 else 0.0; n < 30 -> 0.0; n < 50 -> 0.04 + 0.96 * (n - 30) / 20; n < 98 -> 1.0; n < 114 -> 1.0 - (n - 97) / 17.0; else -> 0.0 }
                fun mixed(x: Int, y: Int): Int = Math.round((x and 255) * (1 - a) + (y and 255) * a).toInt()
                IntArray(px.size) { i -> val g = mixed(was[i], px[i]); rgb(g, g, g) }
            }
            val t = light(got).maxByOrNull { it.endUs - it.startUs }!!; val from = t.startUs / f; val to = t.endUs / f
            if (fades) { assertTrue("every $thin: from $from", from in 30..32); assertTrue("every $thin: to $to", to in 112..114) } else assertEquals("every $thin", 30L to 100L, from to to)
            assertEquals((from - 1) * f, t.beforeUs); assertEquals((to - 1) * f, t.lastUs)
        }
    }

    /** 3.0.61: a word right over the strokes of another writing, taken with them for one text, is read by itself: its line is told from the other's, its dots with it. */
    @Test
    fun a_word_on_another_writing_is_a_line_of_its_own() {
        fun cell(x0: Int, y0: Int, x1: Int, y1: Int) = IntArray((x1 - x0 + 1) * (y1 - y0 + 1)) { k -> (y0 + k / (x1 - x0 + 1)) * w + x0 + k % (x1 - x0 + 1) }
        // «يتبع»: a body and its dots, over and under it; つづく: three strokes and two dots, one stroke reaching up to the word's foot
        val word = listOf(cell(200, 60, 270, 104), cell(232, 50, 246, 56), cell(220, 108, 226, 114), cell(252, 108, 266, 114))
        val other = listOf(cell(150, 122, 216, 170), cell(222, 140, 250, 166), cell(228, 126, 234, 132), cell(238, 126, 244, 132), cell(276, 100, 318, 190))
        fun found(c: List<IntArray>): ScreenTexts.Found { val b = intArrayOf(c.minOf { p -> p.minOf { it % w } }, c.minOf { p -> p.minOf { it / w } }, c.maxOf { p -> p.maxOf { it % w } }, c.maxOf { p -> p.maxOf { it / w } })
            return ScreenTexts.Found(5, 9, 4, 8, listOf(ScreenTexts.Text(c, b, intArrayOf(0, 0, 0), c.maxOf { p -> p.maxOf { it / w } - p.minOf { it / w } + 1 }, true)), b, null, 6) }
        val lines = found(word + other).lines(w).sortedBy { it.box[1] }
        assertEquals(listOf(listOf(200, 50, 270, 114), listOf(150, 100, 318, 190)), lines.map { it.box.toList() })
        assertEquals(listOf(4, 5), lines.map { it.texts.single().cells.size }); assertEquals(45, lines[0].texts[0].tall)
        assertTrue(lines.all { it.dark && it.startUs == 5L && it.endUs == 9L && it.beforeUs == 4L && it.lastUs == 8L })
        // a text of one line has none, nor has one of several parts: they are told apart as they are
        assertTrue(found(word).lines(w).isEmpty()); assertTrue(found(listOf(cell(10, 10, 20, 40), cell(26, 24, 40, 40), cell(46, 12, 50, 40))).lines(w).isEmpty())
    }

    /** In an area whose lines have an engine of their own, a text drawn as they are is one of them; a title drawn otherwise is not. */
    @Test
    fun the_dialogues_own_lines_are_left_to_its_engine() {
        val area = ScreenTexts.Area(intArrayOf(0, 180, w - 1, h - 1)) { listOf(intArrayOf(240, 238, 236, 26, 0)) }
        fun pictures(n: Int) = scene(n).also { if (n in 10 until 70) { write(it, 200, 250, tall, white, black); write(it, 60, 230, tall, rgb(230, 90, 60), black) } }
        val all = run(90, listOf(area), at = ::pictures); val got = light(all)
        assertEquals(1, got.size)
        assertTrue(got[0].box[0] == 60); assertTrue(all.all { it.box[0] in 58..60 })
        // not known yet how its lines are drawn: both are given, and the lines tell them apart at the end
        assertEquals(2, light(run(90, listOf(ScreenTexts.Area(area.box) { null }), at = ::pictures)).size)
    }

    /** The angle a title leans by is told from its letters, and one that does not lean has none. */
    @Test
    fun the_lean_of_a_title_is_told() {
        fun cells(deg: Double): List<IntArray> {
            val s = Math.sin(Math.toRadians(deg)); val c = Math.cos(Math.toRadians(deg)); val out = ArrayList<IntArray>()
            for ((k, t) in (tall + tall + tall).withIndex()) { val p = HashSet<Int>(); for (y in -t * 2..0) for (x in 0..7) { val u = (k * 11 - 130 + x / 2.0); val v = y / 2.0; val a = Math.round(240 + u * c - v * s).toInt(); val b = Math.round(135 + u * s + v * c).toInt(); if (a in 0 until w && b in 0 until h) p.add(b * w + a) }; out.add(p.toIntArray()) }
            return out
        }
        for (d in listOf(-25.0, -11.0, 0.0, 11.0, 25.0)) assertEquals(d, ScreenCheck.lean(cells(d), w), 1.6)
    }

    // ------------------------------------------------------------------ what remains at the end

    private fun item(fromMs: Long, toMs: Long, text: String, box: List<Int> = listOf(100, 100, 300, 130), dark: Boolean = false): ScreenList.Item {
        val b = box.toIntArray(); val n = 8; val each = (b[2] - b[0]) / n
        return ScreenList.Item(fromMs * 1000, toMs * 1000, fromMs * 1000, toMs * 1000, b, List(n) { intArrayOf(b[0] + it * each, b[1], b[0] + it * each + each - 3, b[3]) }, dark, text)
    }
    private fun rest(all: List<ScreenList.Item>, spoken: List<ScreenList.Spoken> = emptyList(), stood: List<IntArray> = emptyList()) = ScreenList.settled(all, spoken, stood).map { it.text }

    @Test
    fun a_line_of_the_dialogue_is_not_given_twice() {
        val line = ScreenList.Spoken(10_000_000, 12_000_000, listOf(intArrayOf(90, 98, 310, 132)))
        assertEquals(listOf("يتبع"), rest(listOf(item(10_010, 11_990, "كيف حالك اليوم"), item(20_000, 24_000, "يتبع")), listOf(line)))
        // elsewhere at the same time, or there at another time: another text
        assertEquals(2, rest(listOf(item(10_010, 11_990, "الحلقة العاشرة", listOf(100, 20, 300, 50)), item(13_000, 15_000, "رجل بلا تردد")), listOf(line)).size)
    }

    @Test
    fun one_text_seen_as_light_and_as_dark_is_one() {
        val got = ScreenList.settled(listOf(item(5_000, 9_000, "الحلقة العاشرة"), item(4_900, 8_900, "الحلقة العاشر", dark = true)))
        assertEquals(listOf("الحلقة العاشرة"), got.map { it.text })
        assertEquals(4_900_000L to 9_000_000L, got[0].startUs to got[0].endUs)
    }

    /** One lost for a moment and found again in its place is one text, from its first frame to its last; another in its place is another. */
    @Test
    fun a_text_found_again_is_the_same_one() {
        val got = ScreenList.settled(listOf(item(6_479, 9_854, "الحلقة العاشرة"), item(9_270, 10_729, "الحلقة العاشره"), item(10_800, 12_000, "الحلقة العاشرة")))
        assertEquals(listOf(6_479_000L to 12_000_000L), got.map { it.startUs to it.endUs })
        assertEquals(listOf("الحلقة العاشرة", "يتبع"), rest(listOf(item(6_479, 9_854, "الحلقة العاشرة"), item(9_854, 12_000, "يتبع"))))
        assertEquals(listOf("يتبع", "يتبع"), rest(listOf(item(6_479, 9_854, "يتبع"), item(12_000, 14_000, "يتبع"))))
    }

    @Test
    fun a_name_that_comes_back_all_through_the_film_is_a_logo() {
        val logo = listOf(10, 20, 90, 44)
        val all = listOf(item(10_000, 14_000, "أنمي عرب", logo), item(200_000, 204_000, "أنمي عرب", logo), item(420_000, 424_000, "أنمي غرب", logo), item(600_000, 603_000, "أنمي عرب", listOf(200, 200, 300, 230)), item(60_000, 64_000, "الحلقة الثانية"))
        assertEquals(listOf("الحلقة الثانية"), rest(all))
        // twice, or thrice in a minute: a text
        assertEquals(2, rest(all.take(2)).size)
        // where a logo stood for minutes nothing is given of it
        assertEquals(listOf("الحلقة الثانية"), rest(listOf(all[0], all[4]), stood = listOf(intArrayOf(8, 18, 92, 46))))
    }

    @Test
    fun the_texts_of_a_card_are_one_line_of_the_subtitle() {
        fun read(from: Long, to: Long, text: String, top: Int, right: Int) = ScreenList.Read(SubEntry(from, to, text), top, right)
        val got = ScreenList.cards(listOf(read(136_700, 141_340, "مؤامرة موتسو", 200, 400), read(136_570, 141_475, "الحلقة العاشرة", 120, 380), read(1_271_900, 1_279_880, "يتبع", 90, 300)))
        assertEquals(listOf("الحلقة العاشرة\nمؤامرة موتسو", "يتبع"), got.map { it.text })
        assertEquals(136_570L to 141_475L, got[0].startMs to got[0].endMs)
        // there at another time: its own
        assertEquals(2, ScreenList.cards(listOf(read(1_000, 3_000, "أ", 0, 9), read(1_000, 4_000, "ب", 0, 9))).size)
    }

    /** What the reader sees is Arabic by its letters: bars in a row, two letters it is not sure of, or foreign ones are none. */
    @Test
    fun what_is_arabic_and_what_is_not() {
        fun said(text: String, score: Double, foreign: Int = 0) = ScreenCheck.Said(text, text.count { it.isLetter() } + foreign, foreign, score).arabic
        assertTrue(said("يتبع", -0.05)); assertTrue(said("الحلقة العاشرة", -0.4))
        assertFalse(said("اااااا", -0.05)); assertFalse(said("هههه", -0.05)); assertFalse(said("لا", -0.3)); assertTrue(said("لا", -0.05))
        assertFalse(said("هاأا ه", -0.53)); assertTrue(said("أنا اق", -0.02)); assertTrue(said("ماما", -0.2))
        assertFalse(said("الحلقة العاشرة", -0.9)); assertFalse(said("مرحبا", -0.1, foreign = 4)); assertFalse(said("07", -0.01))
    }
}
