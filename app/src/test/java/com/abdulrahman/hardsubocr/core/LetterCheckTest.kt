package com.abdulrahman.hardsubocr.core

import com.abdulrahman.hardsubocr.core.LetterCheck.Look
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0.52: the choice between what was read of a line, by what its page shows ([LetterCheck]) and by which words there are ([Lexicon]). */
class LetterCheckTest {
    private val alphabet = "ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي0123456789 .,،؟!L"
    private val check = LetterCheck(1L, alphabet)
    private fun ids(t: String) = IntArray(t.length) { alphabet.indexOf(t[it]) + 1 }

    @After fun words() { LetterCheck.words = null }

    /** A page that shows [text]: three places for a letter and one of nothing after it; [doubt]: a letter and what it may be too, with what share. */
    private fun page(text: String, vararg doubt: Triple<Int, Char, Double>): LetterCheck.Speech {
        val c = alphabet.length + 1; val n = text.length * 4 + 2; val p = DoubleArray(n * c) { 1e-4 }
        for (t in 0 until n) p[t * c] = 1.0
        for (i in text.indices) for (k in 1..3) {
            val at = (i * 4 + k) * c; p[at] = 1e-3
            val other = doubt.firstOrNull { it.first == i }
            p[at + alphabet.indexOf(text[i]) + 1] = 1 - (other?.third ?: 0.0)
            if (other != null) p[at + alphabet.indexOf(other.second) + 1] = other.third
        }
        return check.speechOf(p, n)
    }
    private fun net(t: String) = Look(t, Look.NET)
    private fun shapes(t: String) = Look(t, Look.SHAPES)
    private fun picture(t: String) = Look(t, Look.PICTURE)

    @Test fun letters_are_taken_as_they_are_seen() {
        assertArrayEquals(ids("هلتأتي123"), check.lettersOf("هل تأتي؟ 321"))
        assertArrayEquals(ids("حسناهيا"), check.lettersOf("حسنًا,\nهيّا!"))
        assertEquals("في 05.2 LL", check.show(check.classesOf(" في  2.50 ok").map { it.toInt() }.toIntArray()))
        // a line with no Arabic letter is another text of the picture
        assertArrayEquals(ids("نعم"), check.lettersOf("نعم\nGOLD 12"))
    }

    @Test fun the_reading_its_page_shows_is_chosen() {
        val s = page("أمالنحيفهو")
        assertTrue(s.score(ids("أمالنحيفهو")) > s.score(ids("أمالنكيفهو")) + 10)
        val looks = listOf(net("أم النكيف، هو"), shapes("أم النحيف، هو"), picture("أم النكيف، هو"))
        assertEquals("أم النحيف، هو", check.choose(looks, s)!!.look.text)
        // a page that says nothing of it: the reading most looks have
        assertEquals("أم النكيف، هو", check.choose(looks, null)!!.look.text)
        assertNull(check.choose(listOf(net(""), picture("...")), s))
    }

    /** «أبي» in a box over a film's credits: the networks' page cut it off, and showed its last letter well. */
    @Test fun what_is_left_of_a_word_does_not_stand_for_it() {
        val looks = listOf(shapes("ineş أبي"), net("Gökhan\nـى"), picture("Gökhan Yılmaz"))
        val s = page("ى")
        assertEquals("ineş أبي", check.choose(looks, s)!!.look.text)
        assertEquals("ineş أبي", check.agreed(looks, s)!!.text)
        // two letters of its three, by their shapes: the page lost the third, and does not speak against it
        val part = listOf(shapes("ineş أبي"), net("fineş\nني"), picture("Gökhan Yılmaz"))
        assertEquals("ineş أبي", check.choose(part, page("ني"))!!.look.text)
        assertEquals("ineş أبي", check.agreed(part, page("ني"))!!.text)
        // of a longer line the page's word stands
        assertEquals("هل أنت ذهبت الآن", check.choose(listOf(shapes("هل أنت ذاهبت الآن"), net("هل أنت ذهبت الآن")), page("هلأنتذهبتالآن"))!!.look.text)
        // where nothing more was read, it is all there is
        assertEquals("ـى", check.choose(listOf(net("ـى"), picture("")), s)!!.look.text)
    }

    @Test fun each_place_goes_by_its_own_letters() {
        // each look is wrong somewhere, and right where the other is wrong
        val r = check.agreed(listOf(net("ها هو النكيف قادم"), shapes("ها هو النحيف قارم")), page("هاهوالنحيفقادم"))!!
        assertEquals("ها هو النحيف قادم", r.text)
        // letters left out, and letters that are not there, with the spaces of the look they come from
        assertEquals("أن آتي لهذه الأماكن", check.agreed(listOf(net("أن آتي هذه الأماكن"), shapes("ان آتي لهذه الأماكن")), page("أنآتيلهذهالأماكن"))!!.text)
        assertEquals("تعنين بكيف؟", check.agreed(listOf(net("تعنين الأكيف؟"), picture("تعنين بكيف؟")), page("تعنينبكيف"))!!.text)
        assertEquals("قلت لك لا تفعل", check.agreed(listOf(net("قلت لا تفعل"), shapes("قلث لك لا تفعل")), page("قلتلكلاتفعل"))!!.text)
    }

    /** What the network alone sees is not taken: a letter no reader read is not in the line. */
    /** «هو عن بوني»: read «هو من» by one look, «هو عن . ني» by another, and left out by the picture's alone. */
    @Test fun a_word_is_left_out_by_those_who_saw_none() {
        val y = ids("هوعنبونيشو"); val word = intArrayOf(0, 4, 0, 0); val none = IntArray(0)
        assertEquals(1, check.stands(ids("بونيشو"), y, word, none))
        assertEquals(-1, check.stands(y, y, word, none))
        assertEquals(-1, check.stands(ids("هومنبونيشو"), y, word, none))
        assertEquals(-1, check.stands(ids("هوعننيشو"), y, word, none))
        assertEquals("one letter of it speaks for neither", 0, check.stands(ids("هبونيشو"), y, word, none))
        // one letter for another is no word
        val z = ids("نعم"); assertEquals(1, check.stands(ids("عم"), z, intArrayOf(0, 1, 0, 0), none)); assertEquals(0, check.stands(ids("لعم"), z, intArrayOf(0, 1, 0, 0), none))
    }

    @Test fun letters_nobody_read_are_not_taken() {
        val r = check.agreed(listOf(net("أدعوها"), shapes("أدعوها")), page("ألعوها"))!!
        assertEquals("أدعوها", r.text); assertTrue(r.changes.isEmpty())
    }

    @Test fun tashkeel_and_numbers_stay_in_their_places() {
        val looks = listOf(net("طربقاً 12 طويلاً"), shapes("طريقا 12 طويلا"))
        // the look with the right letters, and the other's tashkeel on the word both read
        assertEquals("طريقا 12 طويلاً", PageReading.whole(check.agreed(looks, page("طريقا21طويلا"))!!.text, looks.map { it.text }))
        assertEquals("طريقاً 12 طويلاً", check.agreed(listOf(net("طربقاً 12 طويلاً"), picture("طريق 12 طويل")), page("طريقا21طويلا"))!!.text)
        assertEquals("حقًا يا صديقي", check.agreed(listOf(net("حفًا يا صديقي"), picture("حقا يا صدبقي")), page("حقاياصديقي"))!!.text)
    }

    /** A page that lost letters says nothing against a reading that has them; one that shows them speaks for it. */
    @Test fun a_page_that_lacks_letters_does_not_speak_against_them() {
        val ys = listOf(ids("ملزمولننخسر"), ids("ولننخسر")); val s = page("ولننخسر")
        assertTrue("letters of its own shape, and not known to lack any", s.more(ys[0], ys[1], s.worth(ys)) >= -5.0)
        assertTrue(page("ملزمولننخسر").let { it.more(ys[0], ys[1], it.worth(ys)) } > 5)
    }

    /** A dot is lost from a page more often than one is added to it: a page without it speaks a little against it, one that has it speaks for it in full. */
    @Test fun a_dot_that_is_not_there_counts_little() {
        val bare = ids("لأمرمحرح"); val dotted = ids("لأمرمحرج"); val ys = listOf(bare, dotted)
        assertEquals(6.0, page("لأمرمحرح").let { it.more(bare, dotted, it.worth(ys)) }, 0.01)
        assertTrue(page("لأمرمحرج").let { it.more(dotted, bare, it.worth(ys)) } > 12)
        // the other page and the picture read it so, and it is a word
        val looks = listOf(shapes("لأمر محرج"), net("لأمر محرح"), picture("لأمر محرج"))
        LetterCheck.words = Lexicon { if (it in setOf("لأمر", "محرج")) 2 else 0 }
        assertEquals("لأمر محرج", check.agreed(looks, page("لأمرمحرح"))!!.text)
        // where nobody read it with a dot, or its page alone shows none and the looks are divided, it stays as it is
        LetterCheck.words = null
        assertEquals("لأمر محرح", check.agreed(listOf(shapes("لأمر محرح"), net("لأمر محرج")), page("لأمرمحرح"))!!.text)
    }

    // ------------------------------------------------------------------ words

    @Test fun a_word_nobody_writes_yields_to_one_that_is() {
        val real = setOf("هذا", "محرج", "جدا", "أمزج", "أمزح")
        // the page cannot tell the two apart
        val s = page("هذامحرججدا", Triple(6, 'ح', 0.5))
        val looks = listOf(net("هذا محرح جداً"), shapes("هذا محرج جداً"))
        LetterCheck.words = Lexicon { if (it in real) 2 else 0 }
        assertEquals("هذا محرج جداً", check.choose(looks, s)!!.look.text)
        assertEquals("هذا محرج جداً", check.agreed(looks.reversed(), s)!!.text)
        // both are words: their page decides
        assertEquals("كنت أمزج", check.choose(listOf(net("كنت أمزح"), shapes("كنت أمزج")), page("كنتأمزج"))!!.look.text)
        // a name nobody writes, clear on its page, stays
        assertEquals("هذا كوناتا", check.choose(listOf(net("هذا كوناتا"), picture("هذا جدا")), page("هذاكوناتا"))!!.look.text)
    }

    @Test fun how_strange_a_line_is() {
        val words = Lexicon { when (it) { "هذا" -> 2; "منعزل" -> 1; else -> 0 } }
        assertEquals(0.0, Lexicon.strange("هذا هٰذا!", Lexicon { 2 }), 0.0)
        assertEquals(5 / 8.0 + 6 / 4.0, Lexicon.strange("هذا منعزل منعزال\nNEWS", words), 1e-9)
        // tashkeel is no end of a word
        assertEquals(0.0, Lexicon.strange("هَذَا", words), 0.0)
    }

    /** The app's own words: written by tools/letters/words.py, read by [WordFilter]. */
    @Test fun the_apps_words() {
        val w = WordFilter(File("src/main/assets/nets/words.bin").readBytes())
        for (t in listOf("هذا", "الأفضل", "نعم", "لماذا", "مرحبا")) assertEquals(t, 2, w.level(t))
        for (t in listOf("محرج", "الحلوى", "منعزل", "النحيف")) assertTrue(t, w.level(t) > 0)
        for (t in listOf("محرح", "الأنضل", "لذاء", "تنوز", "النكيف")) assertEquals(t, 0, w.level(t))
    }

    // ------------------------------------------------------------------ where readings differ

    @Test fun where_two_readings_differ() {
        fun parts(a: String, b: String) = LetterCheck.apart(ids(a), ids(b)).map { a.substring(it[0], it[1]) to b.substring(it[2], it[3]) }
        assertEquals(listOf("ك" to "ح"), parts("النكيف", "النحيف"))
        assertEquals(listOf("" to "ل"), parts("هذه", "لهذه"))
        assertEquals(emptyList<Pair<String, String>>(), parts("نعم", "نعم"))
        assertEquals(listOf("ق" to "ن", "م" to ""), parts("قائمم", "نائم"))
    }

    @Test fun lines_of_one_colour_are_learned_together() {
        val c = listOf(intArrayOf(240, 240, 240), null, intArrayOf(230, 120, 140), intArrayOf(235, 238, 241), intArrayOf(222, 131, 150))
        assertEquals(listOf(0, -1, 1, 0, 1), VideoLetters.byColour(c).toList())
    }
}
