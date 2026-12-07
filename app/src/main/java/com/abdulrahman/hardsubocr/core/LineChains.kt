package com.abdulrahman.hardsubocr.core

/**
 * 3.0.15: one subtitle line through the pieces the detector cut it into, whatever the engine.
 *
 * A subtitle is drawn with the same pixels on every frame; the scene behind it moves. When the next
 * piece's letters stayed on screen pixel for pixel ([ClassicViews.stillOnScreen]) — or the detector
 * itself proved the text never left — the two pieces show one line, and the readings Lens gave them
 * are readings of that one line: «لماذا ملابسك وسخه جدا؟» on two pieces and «… جدان» on the one between
 * them (a shoe's shine above the «؟») is one line, read right on most of its time.
 *
 * So linked pieces whose readings are alike (letters 80 % the same: a misread, not another sentence) are
 * one line, from the first piece's start to the last one's end, with the reading most of its time
 * agrees on. A piece Lens read nothing from, between two such pieces, is part of the line. Readings
 * that differ more (a second line added above, «ايه ؟ أهاذا ؟» over «ماذا ؟») stay apart.
 */
object LineChains {
    /**
     * A piece: its time, what was read (blank: nothing), whether it is linked to the piece before, and
     * (3.0.18) whether the two show the same letters and nothing else beside them ([ClassicViews.sameLetters]).
     */
    class Piece(val startUs: Long, val endUs: Long, val text: String?, val linked: Boolean, val twin: Boolean = false)

    /** One line: pieces [from]..[to] (inclusive, at least two), and the reading they agree on. */
    class Line(val from: Int, val to: Int, val text: String, val readings: List<String>)

    fun lines(pieces: List<Piece>): List<Line> {
        val out = ArrayList<Line>()
        var k = 0
        var free = 0 // pieces before this index belong to no line yet
        while (k < pieces.size) {
            if (pieces[k].text.isNullOrBlank()) { k++; continue }
            val members = arrayListOf(k)
            var last = k
            var j = k + 1
            while (j < pieces.size && pieces[j].linked) {
                val t = pieces[j].text
                if (t.isNullOrBlank()) { j++; continue } // kept only if a reading of the same line follows
                if (members.none { alike(pieces[it].text!!, t, pieces[j].twin) }) break
                members.add(j); last = j; j++
            }
            // 3.0.18: a piece Lens read nothing from at the line's start or end (short words: often),
            // showing the same letters and nothing beside them, is the line too
            var first = k
            while (first - 1 >= free && pieces[first].twin && pieces[first - 1].text.isNullOrBlank()) first--
            while (last + 1 < pieces.size && pieces[last + 1].twin && pieces[last + 1].text.isNullOrBlank()) last++
            if (last > first) out.add(Line(first, last, agreed(pieces, members), members.map { pieces[it].text!! }))
            k = last + 1
            free = k
        }
        return out
    }

    /**
     * A misread of the same sentence: as many lines, and the letters 80 % alike (punctuation and tashkeel
     * aside). A line added above or below («ايه ؟ أهاذا ؟» over «ماذا ؟») is another subtitle.
     */
    fun alike(a: String, b: String, twin: Boolean = false): Boolean {
        if (a.trim().lines().count { it.isNotBlank() } != b.trim().lines().count { it.isNotBlank() }) return false
        val ka = key(a); val kb = key(b)
        if (ka.isEmpty() || kb.isEmpty()) return false
        if (ka == kb) return true
        // 3.0.18: a short word changes a lot with one letter («أخي» / «اخي» are one key already): a letter
        // Lens dropped («ماذ» for «ماذا») is a misread of it; a letter read as another («هنا» / «هذا») may
        // be another word — so only when the pictures show the same letters and nothing beside them
        if (minOf(ka.length, kb.length) <= 6) {
            if (Math.abs(ka.length - kb.length) == 1) return editDistance(ka, kb) == 1
            return twin && ka.length == kb.length && editDistance(ka, kb) == 1
        }
        return SequenceMatcher.ratio(ka, kb) >= 0.8
    }

    /** The letters, with the forms Lens mixes up made one (أ إ آ → ا, ى → ي, ة → ه, ؤ → و, ئ → ي). */
    private fun key(t: String): String = Merge.matchKey(t).map {
        when (it) { 'أ', 'إ', 'آ', 'ٱ' -> 'ا'; 'ى', 'ئ' -> 'ي'; 'ة' -> 'ه'; 'ؤ' -> 'و'; else -> it }
    }.joinToString("")

    private fun editDistance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    /** The reading most of the line's time agrees on (by letters), as the longest piece wrote it. */
    private fun agreed(pieces: List<Piece>, members: List<Int>): String {
        val time = HashMap<String, Long>()
        for (m in members) {
            val key = key(pieces[m].text!!)
            time[key] = (time[key] ?: 0L) + (pieces[m].endUs - pieces[m].startUs).coerceAtLeast(1)
        }
        val best = time.maxByOrNull { it.value }!!.key
        return members.filter { key(pieces[it].text!!) == best }
            .maxByOrNull { pieces[it].endUs - pieces[it].startUs }!!.let { pieces[it].text!! }
    }
}
