package com.abdulrahman.hardsubocr.core

import com.abdulrahman.hardsubocr.core.LetterCheck.Look
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.53: what a line says, by what was read of it and by what the app's own reader sees of its letters ([LetterCheck]). */
class LetterCheckTest {
    private val alphabet = "ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي0123456789 .,،؟!L"
    private val check = LetterCheck(1L, alphabet)
    private fun ids(t: String) = IntArray(t.length) { alphabet.indexOf(t[it]) + 1 }

    /** What the reader sees of [text]: for each letter one place, and three of nothing beside it; [doubt]: a letter and what it may be too, with what share. */
    private fun places(text: String, vararg doubt: Triple<Int, Char, Double>): DoubleArray {
        val c = alphabet.length + 1; val n = text.length * 4 + 2; val p = DoubleArray(n * c) { 1e-7 }
        for (t in 0 until n) p[t * c] = 1.0
        for (i in text.indices) {
            val at = (i * 4 + 2) * c; val other = doubt.firstOrNull { it.first == i }
            p[at] = 1e-4; p[at + alphabet.indexOf(text[i]) + 1] = 1 - (other?.third ?: 0.0)
            if (other != null) p[at + alphabet.indexOf(other.second) + 1] = other.third
        }
        return p
    }
    private fun seen(vararg rows: String): LetterCheck.Speech = rows.map { places(it) }.let { r ->
        check.speechOf(r.reduce { a, b -> a + b }, *IntArray(rows.size) { rows[it].length * 4 + 2 })
    }
    private fun doubtful(text: String, vararg doubt: Triple<Int, Char, Double>) = check.speechOf(places(text, *doubt), text.length * 4 + 2)
    private fun net(t: String) = Look(t, Sheaf.NET)
    private fun shapes(t: String) = Look(t, Sheaf.SHAPES_BARE)
    private fun picture(t: String) = Look(t, Sheaf.PICTURE)
    private fun decided(looks: List<Look>, speech: LetterCheck.Speech?) = check.decide(looks, speech)!!.text

    @Test fun letters_are_taken_as_they_are_seen() {
        assertArrayEquals(ids("هلتأتي123"), check.lettersOf("هل تأتي؟ 321"))
        assertArrayEquals(ids("حسناهيا"), check.lettersOf("حسنًا,\nهيّا!"))
        assertEquals("في 05.2 LL", check.show(check.classesOf(" في  2.50 ok").map { it.toInt() }.toIntArray()))
        // a line with no Arabic letter is another text of the picture
        assertArrayEquals(ids("نعم"), check.lettersOf("نعم\nGOLD 12"))
    }

    // ------------------------------------------------------------------ what the app's reader sees

    @Test fun the_reader_says_what_it_sees() {
        assertEquals("أم النحيف", seen("أم النحيف").heard.first())
        // two rows, and numbers from the left
        assertEquals("نعم\nلدي 25", seen("نعم", "لدي 52").heard.first())
        // the next best reading beside the best, in the same place
        val s = doubtful("كنت أمزح", Triple(7, 'ج', 0.4))
        assertEquals("كنت أمزح", s.heard[0]); assertTrue("كنت أمزج" in s.heard)
        // a row without an Arabic letter is no part of the line
        assertEquals("نعم", seen("LLL", "نعم").heard.first())
    }

    @Test fun shapes_speak_for_the_letters_they_are() {
        val s = seen("أمالنحيفهو")
        assertTrue(s.score(ids("أمالنحيفهو")) > s.score(ids("أمالنكيفهو")) + 10)
        assertTrue(s.score(ids("أمالنحيفهو")) > -1)
        // a row that is another text of the picture is passed over, at the same price for all
        val two = seen("نعم", "سوق الخضار")
        assertEquals(LetterCheck.OTHER_ROW, two.score(ids("نعم")), 0.1)
        // foreign letters are seen, and cost nothing
        assertEquals(0.0, seen("نعم", "LLLL").score(ids("نعم")), 0.1)
        // a letter twice needs nothing between
        assertTrue(seen("اااه").score(ids("اااه")) > seen("اااه").score(ids("ااه")) + 5)
    }

    // ------------------------------------------------------------------ the decision

    @Test fun the_reading_the_shapes_show_is_kept() {
        val looks = listOf(net("أم النكيف، هو"), shapes("أم النحيف، هو"), picture("أم النكيف، هو"))
        assertEquals("أم النحيف، هو", decided(looks, seen("أم النحيف، هو")))
        // without the reader: the reading most of the looks have, by what they are worth
        assertEquals("أم النكيف، هو", decided(listOf(net("أم النحيف، هو"), shapes("أم النكيف، هو"), picture("أم النكيف، هو")), null))
        assertNull(check.decide(listOf(net(""), picture("...")), null))
        // nothing was read by the looks: what the reader sees is all there is
        assertEquals("همم", decided(listOf(net(""), picture("")), seen("همم")))
    }

    /** The user's own example: a right reading is not given up for another that one more look brought. */
    @Test fun a_right_reading_is_not_replaced_by_a_wrong_one() {
        val right = "لنتوقف عن العبث ولنبدأ!"
        for (looks in listOf(
            listOf(shapes(right), net("لتتوقف عن العبث ولنبدأ!"), picture("لتتوقف عن العبث ولنبدأ!")),
            listOf(net(right), shapes("لتتوقف عن العبث ولنبدأ!"), picture("لتتوقف عن العيث ولنبدا!"))
        )) assertEquals(right, decided(looks, seen("لنتوقف عن العبث ولنبدأ!")))
    }

    @Test fun each_place_goes_by_its_own_letters() {
        // each look is wrong somewhere, and right where the other is wrong
        assertEquals("ها هو النحيف قادم", decided(listOf(net("ها هو النكيف قادم"), shapes("ها هو النحيف قارم")), seen("ها هو النحيف قادم")))
        // letters left out, and letters that are not there, with the spaces of the look they come from
        assertEquals("أن آتي لهذه الأماكن", decided(listOf(net("أن آتي هذه الأماكن"), shapes("ان آتي لهذه الأماكن")), seen("أن آتي لهذه الأماكن")))
        assertEquals("تعنين بكيف؟", decided(listOf(net("تعنين الأكيف؟"), picture("تعنين بكيف؟")), seen("تعنين بكيف؟")))
        assertEquals("قلت لك لا تفعل", decided(listOf(net("قلت لا تفعل"), shapes("قلث لك لا تفعل")), seen("قلت لك لا تفعل")))
    }

    @Test fun a_dot_the_shapes_have_is_kept_though_nobody_read_it() {
        assertEquals("لأمر محرج", decided(listOf(net("لأمر محرح"), shapes("لأمر محرح"), picture("لأمر محرح")), seen("لأمر محرج")))
    }

    /** «هوليا» in a box, a name of the credits on either side of it: the app's reader sees all of the row, and is no judge of a part of it. */
    @Test fun letters_of_the_credits_do_not_speak_against_a_subtitle() {
        val looks = listOf(net("Selin\n- هوليا\n- ابتعدي يا جوليزار"), shapes("- هوليا\n- ابتعدي يا جوليزار"), picture("Selin\n- هوليا\nابتعدي يا جوليزار"))
        assertEquals("هوليا\nابتعدي يا جوليزار", decided(looks, seen("LLLLتلL- هولياLLLLصنا", "- ابتعدي يا جوليزار")).replace("- ", "").removePrefix("Selin\n"))
        // the credits' row for itself: the name in the box goes and comes whole
        assertEquals("هوليا\nابتعدي يا جوليزار", decided(looks, seen("LLLLLL هوليا LLLLLLL", "- ابتعدي يا جوليزار")).replace("- ", "").removePrefix("Selin\n"))
        assertEquals("ابتعدي يا جوليزار", seen("LLLLLL هوليا LLLLLLL", "ابتعدي يا جوليزار").heard.first())
        assertFalse(seen("LLLLLL هوليا LLLLLLL", "ابتعدي يا جوليزار").pure); assertTrue(seen("ابتعدي يا جوليزار").pure)
        // a foreign word of the subtitle itself is read by both
        assertEquals("شاهد Lucky الآن", decided(listOf(net("شاهد Lucky الان"), shapes("شاهد Lucky الان")), seen("شاهد LLLLL الآن")))
    }

    /** Fonts draw «ي» like «ى», or its dots into its bowl: which of the two it is, what Google read says. */
    @Test fun the_two_forms_of_ya_go_by_what_was_read() {
        assertEquals("إسمحي لي", decided(listOf(shapes("إسمحي لي"), net("إسمحي لي"), picture("إسمحي لي")), seen("إسمحى لى")))
        assertTrue(check.alike(ids("إسمحيلي"), ids("إسمحىلى"))); assertFalse(check.alike(ids("علي"), ids("عله"))); assertFalse(check.alike(ids("علي"), ids("علين")))
        // where the looks are divided, what the shapes show
        assertEquals("حتى لو", decided(listOf(shapes("حتى لو"), net("حتي لو")), seen("حتى لو")))
    }

    @Test fun figures_and_foreign_words_keep_their_places() {
        // several numbers with commas between run from the left together, whichever comma it is: a comma taken for a «٠» is one figure too many
        assertArrayEquals(check.lettersOf("من فوق ٥٥,٨٧,٨٨"), check.lettersOf("من فوق ٥٥,٨٧،٨٨"))
        assertEquals("من فوق ٥٥,٨٧،٨٨", decided(listOf(shapes("من فوق ٥٥,٨٧،٨٨"), net("من فوق ٥٥,٨٧،٨٨"), picture("من فوق ٥٥,٨٧٠٨٨")), seen("من فوق ٨٨،٧٨,٥٥")))
        val looks = listOf(net("طربقاً 12 طويلاً"), shapes("طريقا 12 طويلا"))
        val got = decided(looks, seen("طريقا 21 طويلا"))
        assertArrayEquals(ids("طريقا21طويلا"), check.lettersOf(got))
        // the other look's tashkeel goes on the words both read
        assertEquals("طريقا 12 طويلاً", PageReading.whole("طريقا 12 طويلا", looks.map { it.text }))
        assertEquals("شاهد TV الآن", decided(listOf(net("شاهد TV الان"), shapes("شاهد TV الآن")), seen("شاهد LL الآن")))
    }

    @Test fun how_far_a_reading_is_from_a_text() {
        fun d(a: String, b: String) = check.distance(ids(a), ids(b))
        assertEquals(0.0, d("نعم", "نعم"), 0.0)
        assertEquals(LetterCheck.DOT, d("محرج", "محرح"), 1e-9)
        assertEquals(LetterCheck.OTHER, d("النكيف", "النحيف"), 1e-9)
        assertEquals("a word left out costs less than its letters one by one", LetterCheck.GAP + 2 * LetterCheck.MORE, d("هوعنبوني", "هوبوني".let { "هوبوني" }).let { it + LetterCheck.MORE }, 1e-9)
        assertEquals(d("هذه", "لهذه"), d("لهذه", "هذه"), 1e-9)
    }

    /** Three looks of one reader that read the same are not three times as much said. */
    @Test fun looks_of_one_reader_are_one_witness() {
        val one = check.decide(listOf(net("نعم أنت")), null)!!; val three = check.decide(listOf(net("نعم أنت"), shapes("نعم أنت"), picture("نعم أنت")), null)!!
        assertEquals(one.text, three.text)
        val s = seen("نعم أنث")
        assertEquals(check.decide(listOf(net("نعم أنت")), s)!!.text, check.decide(listOf(net("نعم أنت"), shapes("نعم أنت"), picture("نعم أنت")), s)!!.text)
    }

    // ------------------------------------------------------------------ where readings differ

    @Test fun where_two_readings_differ() {
        fun parts(a: String, b: String) = LetterCheck.apart(ids(a), ids(b)).map { a.substring(it[0], it[1]) to b.substring(it[2], it[3]) }
        assertEquals(listOf("ك" to "ح"), parts("النكيف", "النحيف"))
        assertEquals(listOf("" to "ل"), parts("هذه", "لهذه"))
        assertEquals(emptyList<Pair<String, String>>(), parts("نعم", "نعم"))
        assertEquals(listOf("ق" to "ن", "م" to ""), parts("قائمم", "نائم"))
    }

    // ------------------------------------------------------------------ the language, and the work's letters

    /** Hamza, «ة» and «ى» are left to what is drawn; tashkeel is no letter; a run of dots or figures is one. */
    @Test fun a_text_as_the_language_takes_it() {
        assertArrayEquals(Language.classesOf("اهلا بك الى مدرسه"), Language.classesOf("أهلًا بك إلى مدرسة"))
        assertArrayEquals(Language.classesOf("نعم 1."), Language.classesOf("نعم 2025..."))
        assertArrayEquals(Language.classesOf("من فوق 1"), Language.classesOf("من فوق ٥٥,٨٧،٨٨"))
        assertArrayEquals(Language.classesOf("نعم لا"), Language.classesOf("نعم\nلا"))
        assertFalse(Language.classesOf("نعم").contentEquals(Language.classesOf("نغم")))
    }

    @Test fun lines_of_one_colour_are_learned_together() {
        val c = listOf(intArrayOf(240, 240, 240), null, intArrayOf(230, 120, 140), intArrayOf(235, 238, 241), intArrayOf(222, 131, 150))
        assertEquals(listOf(0, -1, 1, 0, 1), VideoLetters.byColour(c).toList())
    }

    // ------------------------------------------------------------------ numbers (3.0.63)

    @Test fun figures_are_as_most_of_the_pages_and_the_picture_have_them() {
        val one = "الوقت الأقصى هو ١٢ دقيقة"; val other = "الوقت الأقصى هو ١٣ دقيقة"
        assertEquals("two pages against the picture", one, check.numbered(other, listOf(net(one), shapes(one), picture(other))))
        assertEquals("one page against two", other, check.numbered(other, listOf(net(one), shapes(other), picture(other))))
        assertEquals("a page read twice is one page", other, check.numbered(other, listOf(shapes(one), Look(one, Sheaf.SHAPES), picture(other))))
    }

    @Test fun a_number_that_came_apart_is_whole_again() {
        val whole = "بعد تخطي ١٦٩ سنتيمتر"; val apart = "بعد تخطي ٦٩ ١ سنتيمتر"
        assertEquals(whole, check.numbered(apart, listOf(shapes(apart), net(whole), picture(whole))))
        // two numbers beside one another are two
        val two = "من ٣ ٥ دقائق"; assertEquals(two, check.numbered(two, listOf(shapes(two), net(two), picture(two))))
    }

    @Test fun no_figure_is_added_or_left_out() {
        val t = "وضعتها إلى ١٦٤ سنتيمتر"; val less = "وضعتها إلى ٦٤ سنتيمتر"; val none = "وضعتها إلى سنتيمتر"
        assertEquals(t, check.numbered(t, listOf(shapes(less), net(less), picture(t))))
        assertEquals(less, check.numbered(less, listOf(shapes(t), net(t), picture(less))))
        assertEquals(none, check.numbered(none, listOf(shapes(t), net(t))))
        assertTrue(check.sameNumbers("علامة ١٦٤", "العلامة ١٦٤")); assertTrue(check.sameNumbers("٦٩ ١", "١٦٩")); assertFalse(check.sameNumbers("علامة الـ ١٦٤", "علامة الك"))
    }
}
