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
    /** A piece: its time, what was read (blank: nothing), and whether it is linked to the piece before. */
    class Piece(val startUs: Long, val endUs: Long, val text: String?, val linked: Boolean)

    /** One line: pieces [from]..[to] (inclusive, at least two), and the reading they agree on. */
    class Line(val from: Int, val to: Int, val text: String, val readings: List<String>)

    fun lines(pieces: List<Piece>): List<Line> {
        val out = ArrayList<Line>()
        var k = 0
        while (k < pieces.size) {
            if (pieces[k].text.isNullOrBlank()) { k++; continue }
            val members = arrayListOf(k)
            var last = k
            var j = k + 1
            while (j < pieces.size && pieces[j].linked) {
                val t = pieces[j].text
                if (t.isNullOrBlank()) { j++; continue } // kept only if a reading of the same line follows
                if (members.none { alike(pieces[it].text!!, t) }) break
                members.add(j); last = j; j++
            }
            if (last > k) out.add(Line(k, last, agreed(pieces, members), members.map { pieces[it].text!! }))
            k = last + 1
        }
        return out
    }

    /**
     * A misread of the same sentence: as many lines, and the letters 80 % alike (punctuation and tashkeel
     * aside). A line added above or below («ايه ؟ أهاذا ؟» over «ماذا ؟») is another subtitle.
     */
    fun alike(a: String, b: String): Boolean {
        if (a.trim().lines().count { it.isNotBlank() } != b.trim().lines().count { it.isNotBlank() }) return false
        val ka = Merge.matchKey(a); val kb = Merge.matchKey(b)
        return ka.isNotEmpty() && kb.isNotEmpty() && (ka == kb || SequenceMatcher.ratio(ka, kb) >= 0.8)
    }

    /** The reading most of the line's time agrees on (by letters), as the longest piece wrote it. */
    private fun agreed(pieces: List<Piece>, members: List<Int>): String {
        val time = HashMap<String, Long>()
        for (m in members) {
            val key = Merge.matchKey(pieces[m].text!!)
            time[key] = (time[key] ?: 0L) + (pieces[m].endUs - pieces[m].startUs).coerceAtLeast(1)
        }
        val best = time.maxByOrNull { it.value }!!.key
        return members.filter { Merge.matchKey(pieces[it].text!!) == best }
            .maxByOrNull { pieces[it].endUs - pieces[it].startUs }!!.let { pieces[it].text!! }
    }
}
