package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: one reading of a subtitle from what was read of its page ([SubtitlePage]) and of its picture. The page is the
 * subtitle and nothing else, so its reading stands; the picture's is taken when the page lost a part of the line (letters
 * of another colour, or with no outline to close them in), or read nothing.
 */
object PageReading {
    /** The letters of [t] alone: no spaces, marks or tashkeel, and the letters readers take for one another as one. */
    fun letters(t: String): String = ClassicViews.plain(ClassicViews.key(ClassicViews.arabicForms(t))).replace(" ", "")

    /** Two readings of the same words. */
    fun same(a: String, b: String): Boolean = letters(a) == letters(b)

    /**
     * The page lost a part of the subtitle: among the words read of the picture ([words]: x0, y0, x1, y1 of its box and how
     * many letters it has), some — three letters at the least — lie where the page drew nothing ([SubtitlePage.Page.patches]):
     * on its own rows, or right over or under them. A letter or two there is what a reader makes of a stroke of the scene.
     */
    fun lost(words: List<IntArray>, page: SubtitlePage.Page): Boolean {
        val tall = page.tall
        val letters = page.patches.filter { it[4] * 20 >= tall * tall }
        if (letters.isEmpty()) return words.isNotEmpty()
        val rows = SubtitlePage.rowsOf(letters)
        val by = tall / 4
        var other = 0
        for (w in words) {
            val mid = (w[1] + w[3]) / 2
            val row = rows.firstOrNull { mid >= it[0] && mid <= it[1] }
            if (row == null) {
                // another line of it: over or under the page's own words
                val far = 2 * maxOf(tall, w[3] - w[1])
                if (rows.any { mid >= it[0] - far && mid <= it[1] + far } && letters.minOf { it[0] } <= w[2] && letters.maxOf { it[2] } >= w[0]) other += w[4]
                continue
            }
            val here = letters.filter { it[3] >= row[0] && it[1] <= row[1] }
            // far from the line's own words is another text: a logo on the same row
            if (here.none { it[0] - 2 * tall <= w[2] && it[2] + 2 * tall >= w[0] }) continue
            var bare = 0
            for (x in w[0]..w[2]) if (here.none { x >= it[0] - by && x <= it[2] + by }) bare++
            if (bare * 10 >= (w[2] - w[0] + 1) * 6) other += w[4] else if (bare * 2 >= tall * 3) return true
        }
        return other >= 3
    }

    /**
     * The reading kept: [page], or [again] (the page read a second time, alone) where the two views differed; [picture]
     * when the page read nothing or [lost] a part of the subtitle, or read only an end of the one word the picture has.
     */
    fun choose(page: String, picture: String, again: String?, lost: Boolean): String {
        val a = letters(page); val c = letters(again ?: "")
        val best = if (c.isEmpty() || c.length * 5 < a.length * 4) page else again!!
        val k = letters(best); val b = letters(picture)
        return if (k.isEmpty() || b.length > k.length && (lost || k.length <= 4 && k in b)) picture else best
    }

    private fun mark(c: Char) = c in '\u064B'..'\u0652'

    /**
     * [best] with the tashkeel another of the readings of the same line has and it has not: a mark is a stroke or two, and
     * one look sees it where another does not. Only on a word the two read with the same letters, in the same place among
     * the words they share, that has none in [best].
     */
    fun withTashkeel(best: String, others: List<String>): String {
        fun bare(w: String) = w.filter { it.isLetter() }
        val words = Regex("\\S+").findAll(best).toList()
        if (words.isEmpty()) return best
        val now = Array(words.size) { words[it].value }
        for (o in others) {
            if (o.none { mark(it) }) continue
            val theirs = o.split(Regex("\\s+")).filter { it.isNotEmpty() }
            for ((i, j) in shared(now.map { bare(it) }, theirs.map { bare(it) })) {
                if (now[i].none { mark(it) } && theirs[j].any { mark(it) }) now[i] = marked(now[i], theirs[j])
            }
        }
        val out = StringBuilder(); var at = 0
        for ((i, m) in words.withIndex()) { out.append(best, at, m.range.first).append(now[i]); at = m.range.last + 1 }
        return out.append(best, at, best.length).toString()
    }

    /** The letters of [word] with the marks that follow each in [from] (the same letters). */
    private fun marked(word: String, from: String): String {
        val out = StringBuilder(); var j = 0
        for (c in word) {
            out.append(c)
            if (!c.isLetter()) continue
            while (j < from.length && !from[j].isLetter()) j++
            j++
            while (j < from.length && mark(from[j])) out.append(from[j++])
        }
        return out.toString()
    }

    /** The words two readings share, in order: the longest common run of them (pairs of places). */
    private fun shared(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
        val n = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed())
            n[i][j] = if (a[i].isNotEmpty() && a[i] == b[j]) n[i + 1][j + 1] + 1 else maxOf(n[i + 1][j], n[i][j + 1])
        val out = ArrayList<Pair<Int, Int>>(); var i = 0; var j = 0
        while (i < a.size && j < b.size) {
            if (a[i].isNotEmpty() && a[i] == b[j]) { out.add(i to j); i++; j++ } else if (n[i + 1][j] >= n[i][j + 1]) i++ else j++
        }
        return out
    }
}
