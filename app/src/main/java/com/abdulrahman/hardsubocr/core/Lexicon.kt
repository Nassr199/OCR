package com.abdulrahman.hardsubocr.core

/**
 * 3.0.52: which words Arabic subtitles are written with: 0 one that hardly ever is, 1 a rare one, 2 a common one. It only
 * weighs readings of the same picture against one another — «محرج» and «محرح» —: no word of a line is ever taken from it.
 */
fun interface Lexicon {
    fun level(word: String): Int

    companion object {
        private val BETWEEN = Regex("[^\\p{L}\\p{M}]+")

        /** How strange [text] is: its letters in words hardly ever written, in words of four letters; a rare word's count half. */
        fun strange(text: String, words: Lexicon): Double {
            var n = 0.0
            for (w in PageReading.ours(text).split(BETWEEN)) {
                val k = w.filter { ClassicViews.isArabicLetter(it) }
                if (k.isNotEmpty()) n += k.length * (2 - words.level(k)) / 2.0
            }
            return n / 4
        }
    }
}

/**
 * The app's words (assets/nets/words.bin, tools/letters/words.py): two Bloom filters, of the words counted 20 times or more
 * in a large open collection of subtitles, and of those counted 500 times or more. A filter says whether a word is in its
 * list; one in a hundred that is not is taken for one that is. No word can be read out of it.
 */
class WordFilter(private val b: ByteArray) : Lexicon {
    private class Part(val at: Int, val bits: Long, val hashes: Int)
    private val parts: List<Part>

    init {
        fun u8(i: Int) = b[i].toInt() and 255
        require(b.size > 6 && b[0] == 'H'.code.toByte() && b[1] == 'S'.code.toByte() && b[2] == 'W'.code.toByte() && b[3] == 'L'.code.toByte() && u8(4) == 1)
        var at = 6
        parts = List(u8(5)) {
            val bits = (u8(at).toLong() shl 24) or (u8(at + 1).toLong() shl 16) or (u8(at + 2).toLong() shl 8) or u8(at + 3).toLong()
            val p = Part(at + 5, bits, u8(at + 4)); at = p.at + (bits / 8).toInt()
            require(bits > 0 && at <= b.size); p
        }
    }

    override fun level(word: String): Int {
        var h = -0x340d631b7bdddcdbL                    // FNV-1a, 64 bits, and its halves mixed
        for (c in word) h = (h xor c.code.toLong()) * 0x100000001B3L
        h = h xor (h ushr 32); h *= -0x2917014799a6026dL; h = h xor (h ushr 32)
        val x = h and 0xFFFFFFFFL; val y = (h ushr 32) or 1
        return parts.count { p -> (0 until p.hashes).all { i -> val k = (x + i * y) % p.bits; (b[p.at + (k shr 3).toInt()].toInt() shr (k and 7).toInt()) and 1 == 1 } }
    }
}
