package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterCheckTest {
    private val alphabet = "ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي0123456789 .,،؟!L"
    private val check = LetterCheck(1L, alphabet)
    private fun ids(t: String) = IntArray(t.length) { alphabet.indexOf(t[it]) + 1 }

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

    @Test fun letters_are_taken_as_they_are_seen() {
        assertArrayEquals(ids("هلتأتي123"), check.lettersOf("هل تأتي؟ 321"))
        assertArrayEquals(ids("حسناهيا"), check.lettersOf("حسنًا,\nهيّا!"))
        assertEquals("في 05.2 LL", check.show(check.classesOf(" في  2.50 ok").map { it.toInt() }.toIntArray()))
    }

    @Test fun a_reading_is_put_right_where_the_page_speaks_for_another_letter() {
        val s = page("النحيف")
        val r = check.judged("أم النكيف, هو", emptyList(), page("أمالنحيفهو"), 4.0, 8.0)
        assertEquals("أم النحيف, هو", r.text); assertEquals("ك", r.changes.single().from); assertEquals("ح", r.changes.single().to)
        assertTrue(s.score(ids("النحيف")) > s.score(ids("النكيف")) + 10)
        // letters left out, and letters that are not there
        assertEquals("أن آتي لهذه الأماكن", check.judged("أن آتي هذه الأماكن", emptyList(), page("أنآتيلهذهالأماكن"), 4.0, 8.0).text)
        assertEquals("خذي", check.judged("ماخذي", emptyList(), page("خذي"), 4.0, 8.0).text)
        assertEquals("تعنين بكيف؟", check.judged("تعنين الأكيف؟", emptyList(), page("تعنينبكيف"), 4.0, 8.0).text)
    }

    @Test fun a_right_reading_stays() {
        val t = "نعم، هذا صحيحٌ يا آنستي!"
        assertEquals(t, check.judged(t, listOf("نعم هذا صحيح با آنستي"), page("نعمهذاصحيحياآنستي"), 4.0, 8.0).text)
        // the page is not sure enough of another letter to go against what was read, and sure enough when another look read it too
        val p = page("نائم", Triple(0, 'ق', 0.12))
        assertEquals("قائم", check.judged("قائم", emptyList(), p, 1.5, 8.0).text)
        assertEquals("نائم", check.judged("قائم", listOf("نائم"), p, 1.5, 8.0).text)
    }

    @Test fun tashkeel_and_numbers_stay_in_their_places() {
        assertEquals("طريقاً 12 طويلاً", check.judged("طربقاً 12 طويلاً", emptyList(), page("طريقا21طويلا"), 4.0, 8.0).text)
        assertEquals("حقًا", check.judged("حفًا", emptyList(), page("حقا"), 4.0, 8.0).text)
    }

    @Test fun where_two_readings_differ() {
        fun parts(a: String, b: String) = LetterCheck.apart(ids(a), ids(b)).map { a.substring(it[0], it[1]) to b.substring(it[2], it[3]) }
        assertEquals(listOf("ك" to "ح"), parts("النكيف", "النحيف"))
        assertEquals(listOf("" to "ل"), parts("هذه", "لهذه"))
        assertEquals(emptyList<Pair<String, String>>(), parts("نعم", "نعم"))
        assertEquals(listOf("ق" to "ن", "م" to ""), parts("قائمم", "نائم"))
    }
}
