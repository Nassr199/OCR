package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: one reading of a subtitle from what was read of its page ([SubtitlePage]) and of its picture. The page is the
 * subtitle and nothing else, so its reading stands; the picture's tells when the page lost a part of the line (letters of
 * another colour, or with no outline to close them in).
 *
 * Google Lens on 498 lines of Lucky Star and 290 of another episode (their text checked by eye), letter for letter: the
 * picture alone, as 3.0.50 read it, 330 and 281; so, 466 and 289, in 1.2 and 1.0 requests a line.
 */
object PageReading {
    /** The letters of [t] alone: no spaces, marks or tashkeel, and the letters readers take for one another as one. */
    fun letters(t: String): String = ClassicViews.plain(ClassicViews.key(ClassicViews.arabicForms(t))).replace(" ", "")

    /** Two readings of the same words. */
    fun same(a: String, b: String): Boolean = letters(a) == letters(b)

    /** [a] has [tenths] tenths of the letters of [b], in their order. */
    fun covers(a: String, b: String, tenths: Int): Boolean {
        val x = letters(a); val y = letters(b)
        if (y.isEmpty()) return true
        var row = IntArray(y.length + 1)
        for (c in x) {
            val next = IntArray(y.length + 1)
            for (j in 1..y.length) next[j] = if (c == y[j - 1]) row[j - 1] + 1 else maxOf(row[j], next[j - 1])
            row = next
        }
        return row[y.length] * 10 >= y.length * tenths
    }

    /** The page lost a part of the line: the picture's reading is well longer, and holds what the page has not. */
    fun partOnly(page: String, picture: String): Boolean =
        letters(picture).length * 10 >= letters(page).length * 13 && !covers(page, picture, 6)

    /**
     * The reading kept: [page], or [again] (the page read a second time, alone) where the two views differed; [picture]
     * when the page read nothing or only a part.
     */
    fun choose(page: String, picture: String, again: String?): String {
        val best = when {
            again == null || letters(again).isEmpty() -> page
            letters(page).isEmpty() || letters(again).length >= letters(page).length || covers(again, page, 8) -> again
            else -> page
        }
        if (letters(best).isEmpty()) return picture
        return if (partOnly(best, picture)) picture else best
    }
}
