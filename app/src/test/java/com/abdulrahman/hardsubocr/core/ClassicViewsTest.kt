package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.12: Lens's extra looks keep rescuing the short subtitles it misses at first, but a short
 * reading only one look made — letters out of a texture or of Turkish text — is no longer a subtitle.
 * Readings: the whole picture first, then the extra looks (×2, crops), as LensEngine makes them.
 */
class ClassicViewsTest {

    private fun kept(vararg readings: String): String {
        val r = readings.toList()
        val i = ClassicViews.vote(r)
        val firstHadArabic = ClassicViews.arabicLetters(ClassicViews.key(r[0])) > 0
        return if (i >= 0 && ClassicViews.confirmed(r, i, firstHadArabic)) r[i] else ""
    }

    @Test
    fun phantom_short_readings_are_dropped() {
        assertEquals("", kept("", "شي", ""))           // one look, two letters, no Arabic in the picture
        assertEquals("", kept("", "ني", "ني"))         // two letters on a picture with no Arabic at all
        assertEquals("", kept("", "", "عارة"))         // Turkish text read as Arabic by one look only
        assertEquals("", kept("Kara Sevda", "عارة", "")) // foreign text in the picture, one look
        assertEquals("", kept("عارة", "", ""))         // the whole picture alone, no look backs it
    }

    @Test
    fun real_short_subtitles_are_still_rescued() {
        assertEquals("حسنًا", kept("", "حسنًا", "حسنا"))  // missed at first, two looks agree
        assertEquals("أبي", kept("بي", "أبي", "بي"))     // clipped at first, the edge letter restored
        assertEquals("لا", kept("لا", "لا", ""))        // read at first and backed by ×2
        assertEquals("ماذا؟", kept("ماذا؟", "", "ماذا")) // punctuation aside, the same words
    }

    @Test
    fun long_readings_need_no_second_look() {
        assertEquals("ماذا حدث يا أمي", kept("", "ماذا حدث يا أمي", ""))
        assertEquals("حبيبي، هل أنت بخير؟", kept("حبيبي، هل أنت بخير؟", "", ""))
    }

    @Test
    fun support_counts_edge_letters_as_the_same_reading() {
        assertEquals(3, ClassicViews.support(listOf("بي", "أبي", "بي"), 1))
        assertEquals(1, ClassicViews.support(listOf("", "شي", ""), 1))
        assertTrue(ClassicViews.confirmed(listOf("أمي", "أمي"), 0, true))
        assertFalse(ClassicViews.confirmed(listOf("", "ني", "ني"), 1, false))
    }
}
