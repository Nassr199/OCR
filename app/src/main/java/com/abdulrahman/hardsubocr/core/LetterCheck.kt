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
    inner class Speech internal constructor(private val pages: List<OfPage>, private val two: Boolean) {
        private val by: DoubleArray get() = if (two) doubleArrayOf(OF_NET, OF_SHAPES) else DoubleArray(pages.size) { 1 / Math.sqrt(pages.size.toDouble()) }

        fun score(y: IntArray): Double { val by = by; var v = 0.0; for ((i, p) in pages.withIndex()) if (by[i] > 0) v += by[i] * p.score(y); return v }

        /** What the network itself reads on each page. */
        val heard: List<IntArray> get() = pages.map { it.heard }

        /**
         * What each page's word is worth on a line whose readings are [ys]: one that explains none of them — a page of leaves and
         * windows, or half a line — says nothing of them.
         */
        internal fun worth(ys: List<IntArray>): DoubleArray = DoubleArray(pages.size) { i ->
            val p = pages[i]; var best = p.score(p.heard); var n = p.heard.size
            for (y in ys) { val s = p.score(y); if (s > best) { best = s; n = y.size } }
            ((POOR + best / (n + 2)) / (POOR - GOOD)).coerceIn(0.0, 1.0) * by[i]
        }

        /** By how much every page that is worth anything speaks for [z] more than for [y], at the least. */
        internal fun each(z: IntArray, y: IntArray, worth: DoubleArray): Double = pages.indices.filter { worth[it] > 0 }.minOfOrNull { pages[it].score(z) - pages[it].score(y) } ?: 0.0

        /** By how much the pages speak for [z] more than for [y], each up to [MOST]. */
        internal fun more(z: IntArray, y: IntArray, worth: DoubleArray): Double {
            var v = 0.0
            for ((i, p) in pages.withIndex()) if (worth[i] > 0) v += worth[i] * (p.score(z) - p.score(y)).coerceIn(-MOST, MOST)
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

    /** What a line's two pages speak for: the one the networks made and the one of closed shapes (either may be missing). */
    fun speech(net: ByteArray?, shapes: ByteArray?, top: Long = 0L): Speech? {
        val a = net?.let { ofPage(it, top) }; val b = shapes?.let { ofPage(it, top) }
        return if (a != null && b != null) Speech(listOf(a, b), true) else (a ?: b)?.let { Speech(listOf(it), false) }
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

    /** A change made to a reading: the letters that stood there, those the page shows, and by how much more it speaks for them. */
    class Change(val from: String, val to: String, val by: Double)
    class Judged(val text: String, val changes: List<Change>, val from: Look? = null)

    /**
     * [text] with the letters the page speaks for more than for its own: those another look of the same reader gave ([others]),
     * where the page is [ofOthers] or more for them, and those the network reads itself, where it is [own] or more.
     */
    fun judged(text: String, others: List<String>, speech: Speech, ofOthers: Double, own: Double): Judged {
        var now = text; var base = Double.NaN; val changes = ArrayList<Change>()
        fun by(theirs: IntArray, need: Double) {
            val marks = marksOf(now).filter { !quiet[it[0]] }
            val y = IntArray(marks.size) { marks[it][0] }
            if (y.isEmpty() || theirs.isEmpty() || y.contentEquals(theirs)) return
            if (base.isNaN()) base = speech.score(y)
            var letters = y; var written = now
            for (b in apart(y, theirs).asReversed()) {
                val new = theirs.copyOfRange(b[2], b[3])
                if (new.any { !charOf[it].isLetter() || charOf[it] == 'L' } || (b[0] until b[1]).any { !charOf[y[it]].isLetter() || charOf[y[it]] == 'L' }) continue
                val z = letters.copyOfRange(0, b[0]) + new + letters.copyOfRange(b[1], letters.size)
                val s = speech.score(z)
                if (s - base < need) continue
                changes.add(Change(show(y.copyOfRange(b[0], b[1])), show(new), s - base))
                written = put(written, marks, b, show(new)); letters = z; base = s
            }
            now = written
        }
        for (o in others) by(lettersOf(o), ofOthers)
        for (h in speech.heard) by(h, own)
        return Judged(now, changes)
    }

    /** [text] with [new] in place of its letters [b] (from, until) of [marks]: tashkeel of a letter that goes, goes with it. */
    private fun put(text: String, marks: List<IntArray>, b: IntArray, new: String): String {
        if (b[0] == b[1]) {
            // letters it did not have: before the next letter of their word, or after the one before them
            val next = marks.getOrNull(b[0])?.get(1); val last = marks.getOrNull(b[0] - 1)?.get(1)
            val at = if (next != null && (last == null || text.substring(last + 1, next).any { it.isWhitespace() || !it.isLetterOrDigit() && !tashkeel(it) })) next
                else { var i = (last ?: -1) + 1; while (i < text.length && tashkeel(text[i])) i++; i }
            return text.substring(0, at) + new + text.substring(at)
        }
        val out = StringBuilder(text)
        for (k in b[1] - 1 downTo b[0]) {
            val i = marks[k][1]; var end = i + 1
            val keep = if (b[1] - b[0] == new.length) new.substring(k - b[0], k - b[0] + 1) else if (k == b[0]) new else ""
            if (keep.isEmpty()) while (end < out.length && tashkeel(out[end])) end++
            out.replace(i, end, keep)
        }
        return out.toString().replace(Regex(" {2,}"), " ")
    }

    /** The reading of [looks] the pages speak for most, and by how much more than for the next one with other letters. */
    class Choice(val look: Look, val by: Double)

    /**
     * One of a line's [looks]: by what its pages show of each, how many looks read the same letters, and which page they were
     * read of. Null: none of them has a letter.
     */
    fun choose(looks: List<Look>, speech: Speech?): Choice? {
        val by = LinkedHashMap<String, MutableList<Look>>()
        for (l in looks) { val k = PageReading.letters(l.text); if (k.isNotEmpty()) by.getOrPut(k) { ArrayList() }.add(l) }
        if (by.isEmpty()) return null
        val g = by.values.toList(); val ys = g.map { lettersOf(it[0].text) }
        val worth = speech?.worth(ys)
        val s = g.mapIndexed { i, l -> (if (speech == null) 0.0 else speech.more(ys[i], ys[0], worth!!)) + SAME_AGAIN * l.size + (if (l.any { it.of == Look.SHAPES }) SHAPES_FIRST else 0.0) }
        val k = s.indices.maxByOrNull { s[it] }!!
        return Choice(g[k].maxByOrNull { it.of }!!, s[k] - (s.indices.filter { it != k }.maxOfOrNull { s[it] } ?: (s[k] - 99)))
    }

    /**
     * The [looks] at a line put together: the one its pages speak for most ([choose]); and in it, wherever another look read
     * other letters, those, where the pages and the looks together speak for them. [own]: how much the pages have to speak for
     * letters no look read, for the network's own word to be taken. Null: no look has a letter.
     */
    fun agreed(looks: List<Look>, speech: Speech, own: Double): Judged? {
        val first = choose(looks, speech)?.look ?: return null
        val all = looks.map { lettersOf(it.text) }; val worth = speech.worth(all)
        var now = first.text; val changes = ArrayList<Change>()
        fun by(theirs: IntArray, least: Double, voted: Boolean) {
            val marks = marksOf(now).filter { !quiet[it[0]] }
            val y = IntArray(marks.size) { marks[it][0] }
            if (y.isEmpty() || theirs.isEmpty() || y.contentEquals(theirs)) return
            var letters = y; var written = now
            for (b in apart(y, theirs).asReversed()) {
                val new = theirs.copyOfRange(b[2], b[3])
                if (new.any { !charOf[it].isLetter() || charOf[it] == 'L' } || (b[0] until b[1]).any { !charOf[y[it]].isLetter() || charOf[y[it]] == 'L' }) continue
                val z = letters.copyOfRange(0, b[0]) + new + letters.copyOfRange(b[1], letters.size)
                val gain = speech.more(z, letters, worth) + if (!voted) 0.0 else SAME_AGAIN * all.sumOf { stands(it, y, b, new) }
                if (gain < least || !voted && speech.each(z, letters, worth) < EACH) continue
                changes.add(Change(show(y.copyOfRange(b[0], b[1])), show(new), gain))
                written = put(written, marks, b, show(new)); letters = z
            }
            now = written
        }
        for (o in all.distinctBy { it.toList() }) by(o, LEAST, true)
        for (h in speech.heard) by(h, own, false)
        return Judged(now, changes, first)
    }

    /** Where a look read [l], what it has at the place [b] of [y]: 1 the letters [new], -1 those of [y], 0 others. */
    private fun stands(l: IntArray, y: IntArray, b: IntArray, new: IntArray): Int {
        for (d in apart(y, l)) if (d[0] <= b[1] && d[1] >= b[0]) return if (d[0] == b[0] && d[1] == b[1] && l.copyOfRange(d[2], d[3]).contentEquals(new)) 1 else 0
        return -1
    }

    /** What one look at a line read: its [text], and [of] what. */
    class Look(val text: String, val of: Int) { companion object { const val PICTURE = 0; const val NET = 1; const val SHAPES = 2 } }

    companion object {
        /** What each page's word counts for, when there are two; [SAME_AGAIN]: every look that read the same; [SHAPES_FIRST]: one of them read the closed shapes. */
        @JvmField var OF_NET = 0.5; @JvmField var OF_SHAPES = 0.7; @JvmField var SAME_AGAIN = 4.0; @JvmField var SHAPES_FIRST = 3.0
        /** A page that explains its best reading this well a letter (natural logarithm) is worth all of its share, or none of it; [MOST]: the most it has against a reading. */
        @JvmField var GOOD = 0.5; @JvmField var POOR = 3.0; @JvmField var MOST = 40.0
        /** Letters another look read are taken in place of a reading's own when that much, or more, speaks for them. */
        @JvmField var LEAST = 2.0
        /** Letters no look read: every page has to speak for them this much. */
        @JvmField var EACH = 4.0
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
class VideoLetters(reader: Long, private val check: LetterCheck = LetterCheck(reader), private val store: SeenStore? = null) : java.io.Closeable {
    private val reader = reader

    /** What the network saw of a line's pages: the one the networks made, and the one of closed shapes. */
    class Seen(val net: ByteArray?, val shapes: ByteArray?)

    /**
     * A line read: its pages as they were [seen], what each look at it read, the [text] kept so far; [sure]: two of its pages
     * read it so, and it can teach; [colour]: its letters' (r, g, b).
     */
    class Line(val key: String, val seen: Seen, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val colour: IntArray? = null)

    /** A line as it is kept: what was seen of it here, or in the [store] ([net], [shapes]: where). */
    private class Kept(val line: Line?, val key: String, val net: LongArray?, val shapes: LongArray?, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val colour: IntArray?)
    private val lines = java.util.Collections.synchronizedMap(LinkedHashMap<String, Kept>())
    val size: Int get() = lines.size

    fun see(net: SubtitlePage.Page?, shapes: SubtitlePage.Page?): Seen = Seen(net?.let { check.see(it) }, shapes?.let { check.see(it) })

    /** Which of the [looks] at a line its pages speak for, by the network as it is: while the video is being read. */
    fun choose(looks: List<LetterCheck.Look>, seen: Seen): LetterCheck.Choice? = check.choose(looks, check.speech(seen.net, seen.shapes))

    fun add(line: Line) {
        val at = store?.let { s -> runCatching { line.seen.net?.let { s.put(it) } to line.seen.shapes?.let { s.put(it) } }.getOrNull() }
        lines[line.key] = Kept(if (at == null) line else null, line.key, at?.first, at?.second, line.looks, line.text, line.sure, line.colour)
    }

    private fun seenOf(k: Kept): Seen = k.line?.seen ?: runCatching { Seen(k.net?.let { store!!.get(it) }, k.shapes?.let { store!!.get(it) }) }.getOrDefault(Seen(null, null))

    class Revised(val key: String, val text: String, val changes: List<LetterCheck.Change>)

    /**
     * The lines whose pages speak for another reading than was kept, with that reading. Lines drawn in another colour — a
     * song — or of another group ([groupOf]: a further region of the video) are of another font, and learned by themselves.
     */
    fun revised(own: Double = OWN, ownUntaught: Double = OWN_UNTAUGHT, groupOf: (String) -> String = { "" }): List<Revised> =
        synchronized(lines) { lines.values.toList() }.groupBy { groupOf(it.key) }.values.flatMap { g ->
            val of = byColour(g.map { it.colour }); g.indices.groupBy { of[it] }.values.flatMap { q -> revised(q.map { g[it] }, own, ownUntaught) }
        }

    private fun revised(all: List<Kept>, own: Double, ownUntaught: Double): List<Revised> {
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
                val s = seenOf(l).let { check.speech(it.net, it.shapes, top) } ?: return@mapIndexedNotNull null
                val j = check.agreed(l.looks, s, if (top == 0L) ownUntaught else own) ?: return@mapIndexedNotNull null
                if (PageReading.same(j.text, l.text)) return@mapIndexedNotNull null
                val changes = (if (j.from != null && !PageReading.same(j.from.text, l.text)) listOf(LetterCheck.Change(l.text, j.from.text, 0.0)) else emptyList()) + j.changes
                Revised(l.key, PageReading.whole(j.text, l.looks.map { it.text }), changes)
            }
        } finally {
            tops.forEach { RustNet.forget(it) }
        }
    }

    override fun close() { store?.close() }

    companion object {
        const val ENOUGH = 40; const val MOST = 200
        const val STEPS = 60; const val BATCH = 32; const val RATE = 3e-3f; const val KEEP = 2e-3f
        const val OWN = 10.0; const val OWN_UNTAUGHT = 16.0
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
