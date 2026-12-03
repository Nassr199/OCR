package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.13: what Lens's extra looks keep. Readings: the whole picture first, then the extra looks
 * (×2, crops), as LensEngine makes them. A common short word or one two looks read is kept; any
 * other short reading needs the closer look ([ClassicViews.focus]) to read it again.
 */
class ClassicViewsTest {

    private fun verdict(vararg readings: String): ClassicViews.Verdict? {
        val r = readings.toList()
        val i = ClassicViews.vote(r)
        return if (i < 0) null else ClassicViews.verdict(r, i)
    }

    @Test
    fun common_short_words_are_kept_from_one_look() {
        // bench 07_short_3: «حسنًا» over a credit name is read by the enlarged look only (3.0.12 dropped it)
        assertEquals(ClassicViews.Verdict.KEEP, verdict("Sanat Yönetmeni ⏎ Ketay", "tay حسنًا", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("", "حقًا", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("", "", "أمي"))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("لا!", "", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("", "ولا", ""))
        assertTrue(ClassicViews.common(ClassicViews.key("ماذا؟")))
        assertTrue(ClassicViews.common(ClassicViews.key("أنا آسف")))
    }

    @Test
    fun phantom_letters_are_no_common_word() {
        assertFalse(ClassicViews.common("شي"))
        assertFalse(ClassicViews.common("ني"))
        assertFalse(ClassicViews.common(ClassicViews.key("عارة")))
        // one look only: read once more, closer
        assertEquals(ClassicViews.Verdict.CONFIRM, verdict("", "شي", ""))
        assertEquals(ClassicViews.Verdict.CONFIRM, verdict("", "", "عارة"))
        // two letters that are no word stay in doubt even when two looks agree on them
        assertEquals(ClassicViews.Verdict.CONFIRM, verdict("", "ني", "ني"))
    }

    @Test
    fun other_short_readings_two_looks_read_are_kept() {
        assertEquals(ClassicViews.Verdict.KEEP, verdict("سامي", "سامي", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("بي", "أبي", "بي"))
        assertEquals(ClassicViews.Verdict.CONFIRM, verdict("", "سامي", ""))
    }

    @Test
    fun long_readings_need_nothing_more() {
        assertEquals(ClassicViews.Verdict.KEEP, verdict("", "ماذا حدث يا أمي", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("حبيبي، هل أنت بخير؟", "", ""))
        assertEquals(ClassicViews.Verdict.KEEP, verdict("", "وجدته", ""))
    }

    @Test
    fun the_closer_look_confirms_only_what_it_reads_again() {
        assertTrue(ClassicViews.confirms("سامي", "سامي!"))
        assertTrue(ClassicViews.confirms("جدته", "وجدته"))       // the edge letter the first look lost
        assertTrue(ClassicViews.confirms("سامي", "يا سامي"))      // among the words it reads
        assertTrue(ClassicViews.confirms("بي", "أبي"))            // two letters made a longer word
        assertFalse(ClassicViews.confirms("ني", "ني"))            // two letters read again are still no word
        assertFalse(ClassicViews.confirms("عارة", ""))
        assertFalse(ClassicViews.confirms("عارة", "Kara"))
        assertFalse(ClassicViews.confirms("سامي", "مرحبا"))
    }

    @Test
    fun the_closer_look_frames_the_words_with_room() {
        // «وجدته» in a 1230×216 subtitle area: letters 50 px high
        val v = ClassicViews.focus(1230, 216, intArrayOf(560, 150, 680, 200))
        assertNotNull(v)
        v!!
        assertEquals(485, v.x0); assertEquals(755, v.x1)
        assertEquals(113, v.y0); assertEquals(216, v.y1)
        assertEquals(1.28f, v.scale, 0.01f)
    }

    /** A 1230×216 subtitle area: [bg] everywhere, and one outlined stroke per box (fill, 4 px outline). */
    private fun area(bg: Int, fill: Int, outline: Int, strokes: List<IntArray>): IntArray {
        val w = 1230; val h = 216
        val px = IntArray(w * h) { bg }
        for (s in strokes) {
            for (y in s[1] - 4 until s[3] + 4) for (x in s[0] - 4 until s[2] + 4) px[y * w + x] = outline
            for (y in s[1] until s[3]) for (x in s[0] until s[2]) px[y * w + x] = fill
        }
        return px
    }

    @Test
    fun the_last_look_keeps_outlined_letters_only() {
        val skin = 0xFFF7D8C2.toInt(); val pink = 0xFFE2CAC5.toInt(); val brown = 0xFF23120D.toInt()
        // three upright strokes and a joining bar, as letters: pink fill, very dark outline, on a light hand
        val strokes = listOf(intArrayOf(560, 150, 568, 200), intArrayOf(600, 150, 608, 200), intArrayOf(640, 130, 648, 200), intArrayOf(560, 192, 648, 200))
        val iso = ClassicViews.isolate(area(skin, pink, brown, strokes), 1230, 216)
        assertNotNull(iso)
        iso!!
        val black = 0xFF000000.toInt()
        assertEquals(black, iso[170 * 1230 + 564])   // inside a stroke
        assertEquals(black, iso[196 * 1230 + 620])   // inside the bar
        assertEquals(-1, iso[170 * 1230 + 584])      // the hand between two strokes (another colour)
        assertEquals(-1, iso[60 * 1230 + 300])       // the hand far away
        assertEquals(-1, iso[148 * 1230 + 564])      // the outline itself
        // the same hand with no subtitle: nothing to read
        assertEquals(null, ClassicViews.isolate(IntArray(1230 * 216) { skin }, 1230, 216))
    }

    @Test
    fun the_last_look_keeps_only_a_real_word() {
        assertTrue(ClassicViews.rescued("وجدته"))
        assertTrue(ClassicViews.rescued("حقًا؟"))
        assertTrue(ClassicViews.rescued("بصراحه ، بجب عليكي"))
        assertFalse(ClassicViews.rescued("شي"))      // two letters
        assertFalse(ClassicViews.rescued("عارة"))    // four letters, no common word: strokes Lens made into letters
        assertFalse(ClassicViews.rescued("ا ل"))
        assertFalse(ClassicViews.rescued("Yapımcı"))
        assertFalse(ClassicViews.rescued(""))
        assertEquals("بخير قبل ٨ ساعات، كلا", ClassicViews.arabicForms("بخیر قبل ۸ ساعات، کلا"))
        assertEquals(2f, ClassicViews.isolateScale(1230, 216))
        assertEquals(1f, ClassicViews.isolateScale(1920, 1080))
    }

    private fun prefer(normal: String, alone: String) = ClassicViews.preferLetters(normal, alone).first

    @Test
    fun the_letters_alone_win_where_the_scene_misled_lens() {
        // the reports (3.0.13 users): a stroke of the scene read as a letter, «!» read as «ا», a guessed
        // word, a word cut in two — the letters alone read what is written
        assertEquals("رون لديها الكثير من الأصدقاء الذكون", prefer("ارون لديها الكثير من الأصدقاء الذكون", "رون لديها الكثير من الأصدقاء الذكون"))
        assertEquals("اه !عود السنجاب ذلك إنه لطيف", prefer("اه اعود السنجاب ذلك إنه لطيف", "اه !عود السنجاب ذلك إنه لطيف"))
        assertEquals("ايه؟ أهاذا؟", prefer("ايه؟ ألماذا؟", "ايه؟ أهاذا؟"))
        assertEquals("أأيقظك سقوطك القريب من خلال النافذه؟", prefer("ا أيقظك سقوطك القريب من خلال النافذه؟", "أأيقظك سقوطك القريب من خلال النافذه؟"))
        // a short line the picture did not give
        assertEquals("ماذا؟", prefer("", "ماذا؟"))
        // the picture's dialogue dashes stay
        assertEquals("- هل أنت بخير؟\n- نعم", prefer("- اهل أنت بخير؟\n- نعم", "هل أنت بخير؟\nنعم"))
    }

    @Test
    fun the_picture_wins_where_the_letters_alone_lose_something() {
        // dots only (a box subtitle's small dots): the picture
        assertEquals("- هوليا\n- ابتعدي يا جوليزار", prefer("- هوليا\n- ابتعدي يا جوليزار", "هولبا\nابتعدي با جولبزار"))
        assertEquals("أجل، أنا بخير.", prefer("أجل، أنا بخير.", "أجل، أنا بخبر."))
        // a dark coloured name the letters alone cannot see, lines in another order
        assertEquals(
            "وقع سكاب بورست في\n\"فينيكس أريزونا\" قبل ٨ ساعات",
            prefer("وقع سكاب بورست في\n\"فينيكس أريزونا\" قبل ٨ ساعات", "”فينيكس-أريزونا“ قبل ٨ ساعات.\nفي واقع")
        )
        // a word lost
        assertEquals("لا أعرف ماذا سأفعل الآن", prefer("لا أعرف ماذا سأفعل الآن", "لا أعرف سأفعل الآن"))
        // nothing alone, or the same words
        assertEquals("نعم", prefer("نعم", ""))
        assertEquals("نعم!", prefer("نعم!", "نعم"))
        assertEquals("", prefer("", "ا ل"))
    }

    @Test
    fun support_counts_edge_letters_as_the_same_reading() {
        assertEquals(3, ClassicViews.support(listOf("بي", "أبي", "بي"), 1))
        assertEquals(1, ClassicViews.support(listOf("", "شي", ""), 1))
    }
}
