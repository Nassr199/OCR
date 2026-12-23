package com.abdulrahman.hardsubocr.core

/**
 * 3.0.52: a reading of a subtitle set against the letters its page shows.
 *
 * A reader of text knows the language, and where a letter is not clear it writes the word it knows: «النكيف» for «النحيف»,
 * «هذه» for «لهذه». The reader network ([RustNet]) knows none: it was taught with words that are none as much as with words,
 * so it goes by the shapes. It is no better a reader; but of two readings of the same line it can tell which one the shapes
 * are, and by how much ([Speech.score]).
 *
 * It also gets used to the letters of the video at hand ([VideoLetters]): the same font, hundreds of lines of it.
 */
class LetterCheck(private val reader: Long, letters: String = RustNet.letters(reader)) {
    private val classes = letters.length + 1
    private val classOf = HashMap<Char, Int>().also { m -> letters.forEachIndexed { i, c -> m[c] = i + 1 } }
    private val charOf = CharArray(classes) { if (it == 0) ' ' else letters[it - 1] }
    /** Spaces and stops: they are not weighed. */
    private val quiet = BooleanArray(classes) { it > 0 && !charOf[it].isLetterOrDigit() }

    val usable: Boolean get() = reader != 0L && classes > 1

    /** What the network sees on a page, in a form of its own (to be kept until the video's letters are known); null: no text. */
    fun see(page: SubtitlePage.Page): ByteArray? =
        if (!usable) null else RustNet.see(reader, ByteArray(page.w * page.h) { (page.argb[it] and 255).toByte() }, page.w, page.h)

    /** What the pages of a line speak for: each page's own ([OfPage]), for its share ([by]). A stroke of the scene on one page is seldom on another made in another way. */
    inner class Speech internal constructor(private val pages: List<OfPage>, private val two: Boolean, private val lacks: BooleanArray = BooleanArray(pages.size)) {
        private val by: DoubleArray get() = if (two) doubleArrayOf(OF_NET, OF_SHAPES) else DoubleArray(pages.size) { 1 / Math.sqrt(pages.size.toDouble()) }

        fun score(y: IntArray): Double { val by = by; var v = 0.0; for ((i, p) in pages.withIndex()) if (by[i] > 0) v += by[i] * p.score(y); return v }

        /** What the network itself reads on each page. */
        val heard: List<IntArray> get() = pages.map { it.heard }

        /** How well the letters [y] are shown by the page that shows them best (natural logarithm, a letter's share). */
        fun shown(y: IntArray): Double = pages.maxOf { it.score(y) / (y.size + 2) }

        /**
         * What each page's word is worth on a line whose readings are [ys]: one that explains none of them — a page of leaves and
         * windows, or half a line — says nothing of them.
         */
        internal fun worth(ys: List<IntArray>): DoubleArray = DoubleArray(pages.size) { i ->
            val p = pages[i]; var best = p.score(p.heard); var n = p.heard.size
            for (y in ys) { val s = p.score(y); if (s > best) { best = s; n = y.size } }
            ((POOR + best / (n + 2)) / (POOR - GOOD)).coerceIn(0.0, 1.0) * by[i]
        }

        /**
         * By how much the pages speak for [z] more than for [y], each up to [MOST]. A page can lose letters it should show, and
         * seldom shows some that are not there: what it says only by not showing letters of a shape no scene has counts up to
         * [LOST] — and nothing, when it is known to lack some that the other page has, or when what it shows is a part of a
         * short line («ني» of «أبي»). So with dots: that it shows «محرح», where another reading is «محرج», counts up to [DOT].
         */
        internal fun more(z: IntArray, y: IntArray, worth: DoubleArray): Double {
            val letters = z.size - y.size; val shapes = shapely(z) - shapely(y); var v = 0.0
            val part = partOf(z, y); val dots = if (part == 0) marked(z, y) else 0
            for ((i, p) in pages.withIndex()) if (worth[i] > 0) {
                val by = if (part != 0) part else if (dots != 0) dots else if (lacks[i]) letters else shapes
                val little = if (dots != 0) DOT else if (part != 0 || lacks[i]) 0.0 else LOST
                v += worth[i] * (p.score(z) - p.score(y)).coerceIn(if (by > 0) -little else -MOST, if (by < 0) little else MOST)
            }
            return v
        }
    }

    /** What the places of a page speak for, right to left: each class's probability ([n] places), spaces and stops taken as nothing. */
    internal inner class OfPage(private val p: DoubleArray, private val n: Int) {
        private val known = HashMap<List<Int>, Double>()

        /** How likely it is that the page shows the letters [y] (natural logarithm): every way of laying them along its places. */
        fun score(y: IntArray): Double = known.getOrPut(y.asList()) { likely(y) }

        private fun likely(y: IntArray): Double {
            val s = 2 * y.size + 1
            if (y.isEmpty()) { var v = 0.0; for (t in 0 until n) v += Math.log(p[t * classes].coerceAtLeast(FLOOR)); return v }
            var a = DoubleArray(s); var b = DoubleArray(s); var sum = 0.0
            a[0] = p[0]; a[1] = p[y[0]]
            for (t in 0 until n) {
                if (t > 0) {
                    val at = t * classes; val none = p[at]
                    for (i in 0 until s) {
                        var v = a[i]; if (i > 0) v += a[i - 1]
                        b[i] = if (i and 1 == 0) v * none else {
                            val c = y[i shr 1]
                            if (i > 2 && y[(i shr 1) - 1] != c) v += a[i - 2]
                            v * p[at + c]
                        }
                    }
                    val x = a; a = b; b = x
                }
                var z = 0.0; for (v in a) z += v
                if (z <= 0.0) return IMPOSSIBLE
                sum += Math.log(z); for (i in 0 until s) a[i] /= z
            }
            val end = a[s - 1] + a[s - 2]
            return if (end <= 0.0) IMPOSSIBLE else sum + Math.log(end)
        }

        /** What the network itself reads there: the letter each place speaks for most. */
        val heard: IntArray by lazy {
            val out = ArrayList<Int>(); var before = 0
            for (t in 0 until n) {
                var k = 0; for (c in 1 until classes) if (p[t * classes + c] > p[t * classes + k]) k = c
                if (k != 0 && k != before) out.add(k)
                before = k
            }
            out.toIntArray()
        }
    }

    /** What a line's pages speak for ([seen] of each), by what was learned of the video ([top]) or by the network as it is (0). */
    fun speech(seen: List<ByteArray>, top: Long = 0L): Speech? =
        // two pages of one picture are not two witnesses, and more than one
        seen.mapNotNull { ofPage(it, top) }.let { p -> if (p.isEmpty()) null else Speech(p, false) }

    /**
     * What a line's two pages speak for: the one the networks made and the one of closed shapes (either may be missing).
     * [netLacks], [shapesLack]: that page drew nothing where the other has letters ([PageReading.lacks]).
     */
    fun speech(net: ByteArray?, shapes: ByteArray?, top: Long = 0L, netLacks: Boolean = false, shapesLack: Boolean = false): Speech? {
        val a = net?.let { ofPage(it, top) }; val b = shapes?.let { ofPage(it, top) }
        return if (a != null && b != null) Speech(listOf(a, b), true, booleanArrayOf(netLacks, shapesLack)) else (a ?: b)?.let { Speech(listOf(it), false) }
    }

    private fun ofPage(seen: ByteArray, top: Long): OfPage? {
        val q = RustNet.speak(reader, top, seen) ?: return null
        val n = q.size / classes; if (n == 0) return null
        return OfPage(folded(DoubleArray(q.size) { q[it].toDouble() }, n), n)
    }

    /** What one page speaks for, given as it is: every class's probability at each of its [n] places. */
    internal fun speechOf(p: DoubleArray, n: Int) = Speech(listOf(OfPage(folded(p, n), n)), false)

    /** Spaces and stops as nothing, and no probability of nothing at all. */
    private fun folded(q: DoubleArray, n: Int): DoubleArray {
        val p = DoubleArray(q.size)
        for (t in 0 until n) {
            val at = t * classes; var none = q[at]
            for (c in 1 until classes) if (quiet[c]) none += q[at + c] else p[at + c] = q[at + c].coerceAtLeast(FLOOR)
            p[at] = none.coerceAtLeast(FLOOR)
        }
        return p
    }

    /** The places of a text that are seen: each with its class and where it stands in the text, in the order they are seen from the right. */
    private fun marksOf(text: String): List<IntArray> {
        val out = ArrayList<IntArray>(); var i = 0
        fun apart(c: Char) = c in '0'..'9' || c in '\u0660'..'\u0669' || c in 'a'..'z' || c in 'A'..'Z'
        val several = '\n' in text && ArabicText.hasArabic(text)
        while (i < text.length) {
            // a line with no Arabic letter is another text of the picture ([PageReading.ours])
            if (several && (i == 0 || text[i - 1] == '\n')) { val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }; if (!ArabicText.hasArabic(text.substring(i, end))) { i = end + 1; continue } }
            val c = text[i]
            if (!apart(c)) { classOf[if (c == '\n') ' ' else c]?.let { out.add(intArrayOf(it, i)) }; i++; continue }
            // numbers and foreign words run the other way
            var j = i + 1
            while (j < text.length && (apart(text[j]) || text[j] in ".,:/" && j + 1 < text.length && apart(text[j + 1]))) j++
            for (k in j - 1 downTo i) classOf[if (text[k] in 'a'..'z' || text[k] in 'A'..'Z') 'L' else text[k]]?.let { out.add(intArrayOf(it, k)) }
            i = j
        }
        return out
    }

    /** The letters of [text], as they are seen from the right. */
    fun lettersOf(text: String): IntArray = marksOf(text).filter { !quiet[it[0]] }.map { it[0] }.toIntArray()

    /** All of [text] that a page shows — letters, spaces, stops —, to learn from. */
    fun classesOf(text: String): ShortArray {
        val m = marksOf(text.trim()); val out = ArrayList<Short>()
        for (q in m) if (!(charOf[q[0]] == ' ' && out.lastOrNull()?.let { charOf[it.toInt()] == ' ' } != false)) out.add(q[0].toShort())
        return out.toShortArray()
    }

    fun show(y: IntArray): String = String(CharArray(y.size) { charOf[y[it]] })

    /** A change made to a reading: the letters that stood there, those another look read, and by how much more speaks for them. */
    class Change(val from: String, val to: String, val by: Double)

    /** A line's reading put together of its looks: its [text], what was [changed] in the look it started [from]. */
    class Agreed(val text: String, val from: Look, val changes: List<Change>)

    /** Where the letter at [i] of [text] ends: its tashkeel goes with it. */
    private fun ends(text: String, i: Int): Int { var e = i + 1; while (e < text.length && tashkeel(text[e])) e++; return e }

    /**
     * [text] with other letters in place of its [marks] [b] (from, until): those of the reading [other], its [theirs] from b(2)
     * until b(3), with the spaces and stops they have there. Tashkeel of a letter that goes, goes with it.
     */
    private fun put(text: String, marks: List<IntArray>, b: IntArray, other: String, theirs: List<IntArray>): String {
        val from = b[2]; val until = b[3]
        val new = String(CharArray(until - from) { other[theirs[from + it][1]] })
        if (b[1] - b[0] == new.length) return StringBuilder(text).also { o -> for (k in b[0] until b[1]) o.setCharAt(marks[k][1], new[k - b[0]]) }.toString()
        val inner = if (new.isEmpty()) "" else other.substring(theirs[from][1], ends(other, theirs[until - 1][1]))
        if (b[0] < b[1]) {
            // one word for another; a word that goes leaves one space, not two
            val a = text.substring(0, marks[b[0]][1]); val z = text.substring(ends(text, marks[b[1] - 1][1]))
            return if (inner.isEmpty() && (a.isEmpty() || a.last().isWhitespace()) && z.firstOrNull()?.isWhitespace() == true) a + z.substring(1) else a + inner + z
        }
        val at = if (b[0] == 0) 0 else ends(text, marks[b[0] - 1][1]); val next = marks.getOrNull(b[0])?.get(1) ?: text.length
        val gap = text.substring(at, next)
        val before = if (from == 0) "" else other.substring(ends(other, theirs[from - 1][1]), theirs[from][1])
        val after = if (until == theirs.size) "" else other.substring(ends(other, theirs[until - 1][1]), theirs[until][1])
        val open = before.any { it.isWhitespace() }; val close = after.any { it.isWhitespace() }
        val put = when {
            gap.isBlank() -> if (gap.isEmpty() || open || close) before + inner + after else inner + gap
            // stops of its own stay: after the word the letters end, or before the one they begin
            !open && from > 0 -> inner + gap
            else -> gap + (if (gap.last().isWhitespace() || !open) "" else " ") + inner + (if (close) " " else "")
        }
        return text.substring(0, at) + put + text.substring(next)
    }

    /** The reading of [looks] the pages speak for most, and by how much more than for the next one with other letters. */
    class Choice(val look: Look, val by: Double)

    /**
     * One of a line's [looks]: by what its pages show of each, how many looks read the same letters, and which page they were
     * read of. Null: none of them has a letter.
     */
    fun choose(looks: List<Look>, speech: Speech?): Choice? {
        // the same letters to the hamza and the dots; readings that differ in those alone back one another by half
        val by = LinkedHashMap<List<Int>, MutableList<Look>>()
        // one letter is no subtitle — the shortest word has two —: what is left of a word cut off on one page is not weighed against it
        val least = if (looks.any { PageReading.letters(it.text).length > 1 }) 2 else 1
        for (l in looks) if (PageReading.letters(l.text).length >= least) by.getOrPut(exact(l.text)) { ArrayList() }.add(l)
        if (by.isEmpty()) return null
        val g = by.values.toList(); val ys = g.map { lettersOf(it[0].text) }; val like = g.map { PageReading.letters(it[0].text) }
        val worth = speech?.worth(ys)
        val s = g.indices.map { i ->
            (if (speech == null) 0.0 else speech.more(ys[i], ys[0], worth!!)) - STRANGE * strange(g[i][0].text) + backed(g[i]) + ALIKE * g.indices.sumOf { if (it != i && like[it] == like[i]) backed(g[it]) else 0.0 }
        }
        val k = s.indices.maxByOrNull { s[it] }!!
        return Choice(g[k].maxByOrNull { it.of }!!, s[k] - (s.indices.filter { like[it] != like[k] }.maxOfOrNull { s[it] } ?: (s[k] - 99)))
    }

    /** The letters of [text] as they are, their hamza and dots with them: its classes, or without the network its own letters. */
    internal fun exact(text: String): List<Int> = if (classes > 1) lettersOf(text).asList() else ClassicViews.key(PageReading.ours(text)).filter { it.isLetter() }.map { it.code }

    /**
     * The [looks] at a line put together: the one its pages speak for most ([choose]); and in it, wherever another look read
     * other letters, those, where the pages and the looks together speak for them. Null: no look has a letter.
     */
    fun agreed(looks: List<Look>, speech: Speech): Agreed? {
        val first = choose(looks, speech)?.look ?: return null
        val all = looks.map { lettersOf(it.text) }; val worth = speech.worth(all)
        var now = first.text; val changes = ArrayList<Change>()
        for ((o, theirs) in looks.zip(all).distinctBy { it.second.toList() }) {
            val marks = marksOf(now).filter { !quiet[it[0]] }
            val y = IntArray(marks.size) { marks[it][0] }
            if (y.isEmpty() || theirs.isEmpty() || theirs.size < 2 && y.size > 1 || y.contentEquals(theirs)) continue
            val at = marksOf(o.text).filter { !quiet[it[0]] }
            var letters = y; var written = now
            for (b in apart(y, theirs).asReversed()) {
                val new = theirs.copyOfRange(b[2], b[3])
                if (new.any { !charOf[it].isLetter() || charOf[it] == 'L' } || (b[0] until b[1]).any { !charOf[y[it]].isLetter() || charOf[y[it]] == 'L' }) continue
                val z = letters.copyOfRange(0, b[0]) + new + letters.copyOfRange(b[1], letters.size)
                val with = looks.indices.groupBy { stands(all[it], y, b, new) }; val next = put(written, marks, b, o.text, at)
                val gain = speech.more(z, letters, worth) - STRANGE * (strange(next) - strange(written)) + backed(with[1].orEmpty().map { looks[it] }) - backed(with[-1].orEmpty().map { looks[it] })
                if (gain < LEAST) continue
                changes.add(Change(show(y.copyOfRange(b[0], b[1])), show(new), gain))
                written = next; letters = z
            }
            now = written
        }
        return Agreed(now, first, changes)
    }

    private fun strange(text: String): Double = words?.let { Lexicon.strange(text, it) } ?: 0.0

    /**
     * Of two readings of a short line, the one is the other with letters lost: 1, [z] is the whole, -1, [y] is; 0: neither.
     * (Foreign words beside it — the names of a film's makers in the same colour — are another text.)
     */
    private fun partOf(z: IntArray, y: IntArray): Int {
        val a = z.filter { charOf[it] != 'L' }.toIntArray(); val b = y.filter { charOf[it] != 'L' }.toIntArray()
        return if (a.size == b.size || maxOf(a.size, b.size) > SHORT) 0 else if (a.size > b.size) (if (within(b, a)) 1 else 0) else if (within(a, b)) -1 else 0
    }

    /** How many dots, hamzas and maddas [z] has more than [y], where the two are the same letters but for those; 0: they are not. */
    private fun marked(z: IntArray, y: IntArray): Int {
        if (z.size != y.size) return 0
        var more = 0; var less = 0
        for (i in z.indices) if (z[i] != y[i]) {
            if (bare(charOf[z[i]]) != bare(charOf[y[i]])) return 0
            val m = marksOn(charOf[z[i]]) - marksOn(charOf[y[i]]); if (m > 0) more += m else less -= m
        }
        return if (less == 0) more else if (more == 0) -less else 0
    }

    private fun marksOn(c: Char): Int = when (c) { in "ثش" -> 3; in "تقةي" -> 2; in "بجخذزضظغفنئؤأإآ" -> 1; else -> 0 }

    /** The letters [a], but for their dots, are some of [b]'s, in their order. */
    private fun within(a: IntArray, b: IntArray): Boolean {
        var j = 0
        for (c in a) { while (j < b.size && bare(charOf[b[j]]) != bare(charOf[c])) j++; if (j == b.size) return false; j++ }
        return true
    }

    /** The first of the letters that are [c] but for their dots, hamza or madda. */
    private fun bare(c: Char): Char = BARE.firstOrNull { c in it }?.get(0) ?: c

    /** How many of the letters [y] no stroke of a scene looks like: all but a bar, a hook and a drop. */
    private fun shapely(y: IntArray): Int = y.count { charOf[it] !in "اأإآلردذزوءىه" }

    /**
     * How much the [looks] that read the same letters say for them: each thing that was looked at — a page, the other, the
     * picture — by itself, and a little for every other look at the same one.
     */
    private fun backed(looks: List<Look>): Double = looks.groupBy { it.of }.entries.sumOf { (of, l) -> (when (of) { Look.NET -> BY_NET; Look.SHAPES -> BY_SHAPES; else -> BY_PICTURE }) + AGAIN * (l.size - 1) }

    /**
     * Where a look read [l], what it has at the place [b] of [y]: 1 the letters [new], -1 those of [y], 0 others. Where a
     * word would be left out, a look that has another there speaks for a word all the same.
     */
    internal fun stands(l: IntArray, y: IntArray, b: IntArray, new: IntArray): Int {
        val differ = apart(y, l).filter { it[0] <= b[1] && it[1] >= b[0] }; val d = differ.firstOrNull() ?: return -1
        if (d[0] == b[0] && d[1] == b[1] && l.copyOfRange(d[2], d[3]).contentEquals(new)) return 1
        if (new.isNotEmpty() || b[1] - b[0] < 3) return 0
        val none = differ.sumOf { q -> val over = minOf(q[1], b[1]) - maxOf(q[0], b[0]); if (over > 0) maxOf(0, over - (q[3] - q[2])) else 0 }
        return if (none * 2 <= b[1] - b[0]) -1 else 0
    }

    /** What one look at a line read: its [text], and [of] what. */
    class Look(val text: String, val of: Int) { companion object { const val PICTURE = 0; const val NET = 1; const val SHAPES = 2 } }

    companion object {
        /** What each page's word counts for, when there are two. */
        @JvmField var OF_NET = 1.0; @JvmField var OF_SHAPES = 0.7
        /** What a reading of each page, and of the picture, says for it; and every further look at the same one ([AGAIN]). */
        @JvmField var BY_NET = 4.0; @JvmField var BY_SHAPES = 6.0; @JvmField var BY_PICTURE = 3.0; @JvmField var AGAIN = 1.0
        /** A page that explains its best reading this well a letter (natural logarithm) is worth all of its share, or none of it; [MOST]: the most it has against a reading. */
        @JvmField var GOOD = 0.5; @JvmField var POOR = 3.0; @JvmField var MOST = 40.0
        /** Letters another look read are taken in place of a reading's own when that much, or more, speaks for them. */
        @JvmField var LEAST = 1.0
        /** What a strange word of four letters says against a reading ([Lexicon]). */
        @JvmField var STRANGE = 5.0
        /** The app's words ([LetterNets]); null: none, and no word is strange. */
        @Volatile var words: Lexicon? = null
        /** How much a look that differs by a hamza or by dots alone backs a reading, next to one that is the same. */
        @JvmField var ALIKE = 0.25
        @JvmField var LOST = 4.0; @JvmField var DOT = 6.0
        /** A line of this many letters at the most is short: a word or two. */
        @JvmField var SHORT = 6
        private val BARE = arrayOf("ىيئبتثن", "حجخ", "دذ", "رز", "سش", "صض", "طظ", "عغ", "فق", "اأإآ", "هة", "وؤ")
        private const val FLOOR = 1e-7
        private fun tashkeel(c: Char) = c in '\u064B'..'\u0652'
        private const val IMPOSSIBLE = -1e6

        /** Where two readings differ: stretches of the one (from, until) that stand for stretches of the other, the shortest way from one to the other. */
        internal fun apart(a: IntArray, b: IntArray): List<IntArray> {
            val c = Array(a.size + 1) { IntArray(b.size + 1) }
            for (i in a.size downTo 0) for (j in b.size downTo 0) c[i][j] = when {
                i == a.size -> b.size - j
                j == b.size -> a.size - i
                else -> minOf(c[i + 1][j + 1] + (if (a[i] == b[j]) 0 else 1), c[i + 1][j] + 1, c[i][j + 1] + 1)
            }
            val out = ArrayList<IntArray>(); var i = 0; var j = 0; var from: IntArray? = null
            while (i < a.size || j < b.size) {
                if (i < a.size && j < b.size && a[i] == b[j] && c[i][j] == c[i + 1][j + 1]) {
                    from?.let { out.add(intArrayOf(it[0], i, it[1], j)) }; from = null; i++; j++; continue
                }
                if (from == null) from = intArrayOf(i, j)
                when {
                    i < a.size && j < b.size && c[i][j] == c[i + 1][j + 1] + 1 -> { i++; j++ }
                    i < a.size && c[i][j] == c[i + 1][j] + 1 -> i++
                    else -> j++
                }
            }
            from?.let { out.add(intArrayOf(it[0], i, it[1], j)) }
            return out
        }
    }
}

/**
 * 3.0.52: the letters of one video. Its lines are read one by one; what the network saw of each is kept here with its
 * readings. When all are read, the network's last step is learned anew from them — a font's «المبارز», its «ـهـ», are the same
 * in every line — and each line's reading is chosen again, and its letters weighed, by what the others taught: by two halves,
 * each judged by the other, so that no mistake in a reading can speak for itself.
 */
class VideoLetters(reader: Long, internal val check: LetterCheck = LetterCheck(reader), private val store: SeenStore? = null) : java.io.Closeable {
    private val reader = reader

    /** What the network saw of a line's pages: the one the networks made, and the one of closed shapes; and whether either [lacks][PageReading.lacks] letters of the other. */
    class Seen(val net: ByteArray?, val shapes: ByteArray?, val netLacks: Boolean = false, val shapesLack: Boolean = false)

    /**
     * A line read: its pages as they were [seen], what each look at it read, the [text] kept so far; [sure]: two of its pages
     * read it so, and it can teach; [colour]: its letters' (r, g, b).
     */
    class Line(val key: String, val seen: Seen, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val colour: IntArray? = null)

    /** A line as it is kept: what was seen of it here, or in the [store] ([net], [shapes]: where). */
    private class Kept(val line: Line?, val key: String, val net: LongArray?, val shapes: LongArray?, val netLacks: Boolean, val shapesLack: Boolean, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val colour: IntArray?)
    private val lines = java.util.Collections.synchronizedMap(LinkedHashMap<String, Kept>())
    val size: Int get() = lines.size

    fun see(net: SubtitlePage.Page?, shapes: SubtitlePage.Page?): Seen {
        val two = net != null && shapes != null
        return Seen(net?.let { check.see(it) }, shapes?.let { check.see(it) }, two && PageReading.lacks(net!!, shapes!!), two && PageReading.lacks(shapes!!, net!!))
    }

    /** What a line's pages speak for, by the network as it is: while the video is being read. */
    fun speech(seen: Seen, top: Long = 0L): LetterCheck.Speech? = check.speech(seen.net, seen.shapes, top, seen.netLacks, seen.shapesLack)

    fun add(line: Line) {
        val at = store?.let { s -> runCatching { line.seen.net?.let { s.put(it) } to line.seen.shapes?.let { s.put(it) } }.getOrNull() }
        lines[line.key] = Kept(if (at == null) line else null, line.key, at?.first, at?.second, line.seen.netLacks, line.seen.shapesLack, line.looks, line.text, line.sure, line.colour)
    }

    private fun seenOf(k: Kept): Seen = k.line?.seen ?: runCatching { Seen(k.net?.let { store!!.get(it) }, k.shapes?.let { store!!.get(it) }, k.netLacks, k.shapesLack) }.getOrDefault(Seen(null, null))

    /** A line's reading now, and what it was. */
    class Revised(val key: String, val text: String, val was: String)

    /**
     * The lines whose pages speak for another reading than was kept, with that reading. Lines drawn in another colour — a
     * song — or of another group ([groupOf]: a further region of the video) are of another font, and learned by themselves.
     */
    fun revised(groupOf: (String) -> String = { "" }): List<Revised> =
        synchronized(lines) { lines.values.toList() }.groupBy { groupOf(it.key) }.values.flatMap { g ->
            val of = byColour(g.map { it.colour }); g.indices.groupBy { of[it] }.values.flatMap { q -> revised(q.map { g[it] }) }
        }

    private fun revised(all: List<Kept>): List<Revised> {
        val teach = all.indices.filter { all[it].sure }
        val tops = LongArray(2)
        if (teach.size >= ENOUGH) for (h in 0..1) {
            val part = teach.filterIndexed { i, _ -> i % 2 != h }.let { p -> if (p.size <= MOST) p else List(MOST) { p[it * p.size / MOST] } }
            val seen = ArrayList<ByteArray>(); val letters = ArrayList<ShortArray>()
            for (i in part) { val y = check.classesOf(all[i].text); if (y.isNotEmpty()) seenOf(all[i]).let { q -> listOfNotNull(q.net, q.shapes) }.forEach { seen.add(it); letters.add(y) } }
            tops[h] = RustNet.learn(reader, seen.toTypedArray(), letters.toTypedArray(), STEPS, BATCH, RATE, KEEP)
        }
        try {
            val half = HashMap<Int, Int>(); teach.forEachIndexed { i, n -> half[n] = i % 2 }
            return all.mapIndexedNotNull { n, l ->
                // taught by the half it is not in; a line that taught nothing by either
                val top = tops[half[n] ?: 0]
                val s = speech(seenOf(l), top) ?: return@mapIndexedNotNull null
                val j = check.agreed(l.looks, s) ?: return@mapIndexedNotNull null
                if (check.exact(j.text) == check.exact(l.text)) null else Revised(l.key, PageReading.whole(j.text, l.looks.map { it.text }), l.text)
            }
        } finally {
            tops.forEach { RustNet.forget(it) }
        }
    }

    override fun close() { store?.close() }

    companion object {
        const val ENOUGH = 40; const val MOST = 200
        const val STEPS = 60; const val BATCH = 32; const val RATE = 3e-3f; const val KEEP = 2e-3f
        private const val SAME_COLOUR = 40

        /** Which of the [colours] are one: a number for each, those near one another the same. */
        fun byColour(colours: List<IntArray?>): IntArray {
            val seen = ArrayList<IntArray>()
            return IntArray(colours.size) { i ->
                val c = colours[i] ?: return@IntArray -1
                val k = seen.indexOfFirst { q -> (0..2).all { Math.abs(q[it] - c[it]) < SAME_COLOUR } }
                if (k >= 0) k else { seen.add(c); seen.size - 1 }
            }
        }
    }
}
