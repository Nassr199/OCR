package com.abdulrahman.hardsubocr.core

/**
 * 3.0.53: what a line says, by everything that is known of it.
 *
 * A reader of text (Google Lens, Google Vision) knows the language, and where a letter is not clear it writes a word it knows:
 * «تتوقف» for «نتوقف», «اله» for «ااه». The app has a reader of its own ([RustNet]). It sees the line three times over in one
 * look — the picture in its own colours, and the two pages made of its letters —, so what one of them lost is there in the
 * others; it was taught with words that are none as much as with words, and goes by the shapes; and it gets used to the letters
 * of the work at hand ([VideoLetters]).
 *
 * None of them is the judge. A reading is a witness that errs now and then, in ways that are known: it takes a letter for one
 * that differs by its dots more easily than for another, and seldom leaves a word out. So each text a line may have is weighed
 * ([decide]): how well the shapes show it; how well it explains what was read of the line, all that one reader read of it being
 * one witness, looked at from several sides; and, lightly, how likely it is in a subtitle ([Language]). The texts weighed are
 * those that were read, by either reader, and those put together of them, place by place.
 */
class LetterCheck(private val reader: Long, letters: String = RustNet.letters(reader), private val language: Language? = null) {
    private val classes = letters.length + 1
    private val classOf = HashMap<Char, Int>().also { m -> letters.forEachIndexed { i, c -> m[c] = i + 1 } }
    private val charOf = CharArray(classes) { if (it == 0) ' ' else letters[it - 1] }
    /** Spaces and stops: they are not weighed. */
    private val quiet = BooleanArray(classes) { it > 0 && !charOf[it].isLetterOrDigit() }
    /** Figures and foreign letters: they run the other way. */
    private val runsBack = BooleanArray(classes) { charOf[it].isDigit() || charOf[it] == 'L' }
    /** The letter each is but for its dots, hamza or madda. */
    private val bare = IntArray(classes) { k -> if (k == 0) 0 else classOf[BARE.firstOrNull { charOf[k] in it }?.get(0) ?: charOf[k]] ?: k }

    /** The class of all foreign letters. */
    private val latin = classOf['L'] ?: -1
    /** «ى» and «ي»: many fonts draw the one like the other, or a letter's two dots into its bowl, and a small one shows neither. */
    private val bareYa = classOf['ى'] ?: 0; private val ya = classOf['ي'] ?: 0

    val usable: Boolean get() = reader != 0L && classes > 1

    /** Whether the letters [a] and [b] are the same, «ى» and «ي» taken for one. */
    fun alike(a: IntArray, b: IntArray): Boolean = a.size == b.size && a.indices.all { a[it] == b[it] || (a[it] == ya || a[it] == bareYa) && (b[it] == ya || b[it] == bareYa) }

    /** A line's rows — of its [picture], and of either page of it or both —, cut out to be looked at (to be kept while it is in question); null: no row of text. */
    fun rows(picture: Pixels, net: SubtitlePage.Page?, shapes: SubtitlePage.Page?): ByteArray? {
        val first = net ?: shapes ?: return null
        return if (usable) RustNet.rows(picture, net, shapes, first.tall.toFloat()) else null
    }

    /**
     * What the network sees of a line's [rows] at the [look]th of its [LOOKS] looks — the first is the one it reads best by
     * itself, the others are taken where Google reads something else —, in a form of its own (to be kept until the work's
     * letters are known); null: no row of the subtitle's.
     */
    fun see(rows: ByteArray, look: Int = 0): ByteArray? = if (usable) RustNet.see(reader, rows, look) else null

    /** What the network's places say of a line, in all the looks it took at it: by the network as it is, and by what it learned of the work ([top]), if it did. */
    fun speech(seen: List<ByteArray>, top: Long = 0L): Speech? = heard(seen, 0L).takeIf { it.isNotEmpty() }?.let { Speech(it, if (top == 0L) emptyList() else heard(seen, top)) }

    private fun heard(seen: List<ByteArray>, top: Long): List<Heard> = seen.mapNotNull { v ->
        val rows = RustNet.places(v); val q = RustNet.speak(reader, top, v)
        if (q == null || rows.isEmpty() || rows.sum() * classes != q.size) null else Heard(DoubleArray(q.size) { q[it].toDouble() }, rows)
    }

    /**
     * What the app's reader makes of a line. It looks at it once, or three times over, its letters upright and leaning: what it
     * takes for another letter at one look it seldom does at all of them. [learned]: the same looks, by what it learned of the
     * work's letters.
     */
    inner class Speech internal constructor(private val looks: List<Heard>, private val learned: List<Heard> = emptyList()) {
        private val known = HashMap<List<Int>, Double>()

        /** How likely it is that the shapes are the letters [y] (natural logarithm), over all the looks; the mean of what it says as it is and as it learned. */
        fun score(y: IntArray): Double = known.getOrPut(y.asList()) { if (learned.isEmpty()) over(looks, y) else (over(looks, y) + over(learned, y)) / 2 }

        private fun over(l: List<Heard>, y: IntArray): Double { val v = l.map { it.likely(y) }; val m = v.max(); return m + Math.log(v.sumOf { Math.exp(it - m) } / v.size) }

        /** How many foreign letters the reader sees on the line's rows, those rows aside that have nothing else. */
        val foreign: Int by lazy { heard.firstOrNull()?.let { t -> lettersOf(t).count { it == latin } } ?: 0 }

        /** 3.0.61: how many foreign letters it sees on the rows that are nothing but foreign ones: a credit's, a site's name. */
        val strange: Int get() = looks[0].strange

        /** The same without the word of the rows that have foreign letters on them: any letters of the text may stand there. */
        fun butForeign(): Speech { val o = looks[0].foreign(); return Speech(looks.map { it.but(o) }, learned.map { it.but(o) }) }

        /** Whether the rows show the subtitle and nothing else. */
        val pure: Boolean get() = looks[0].pure

        /** Which row is the subtitle's, or the longest of it: the one with the most letters, foreign ones aside. */
        val main: Int get() = looks[0].main

        /** What the reader itself reads there, the likeliest first: each look's best reading, and its next best ones. */
        val heard: List<String> by lazy {
            if (looks.size == 1 && learned.isEmpty()) looks[0].heard
            else (looks + learned).flatMap { it.heard }.distinctBy { lettersOf(it).asList() }.sortedByDescending { score(lettersOf(it)) }.take(READINGS * looks.size)
        }
    }

    /** The places of a line at one look, right to left, row after row ([rows]: how many each has): every class's probability at each. */
    inner class Heard internal constructor(private val p: DoubleArray, private val rows: IntArray, private val open: BooleanArray? = null) {
        /** The rows with three foreign letters and more. */
        internal fun foreign(): BooleanArray { var from = 0; return BooleanArray(rows.size) { k -> lettersOf(greedy(from, rows[k])).count { it == latin }.also { from += rows[k] } >= 3 } }
        /** The same places, with nothing said by the rows that are [open]. */
        internal fun but(open: BooleanArray) = Heard(p, rows, open)

        /** Spaces and stops as nothing, and no probability of nothing at all. */
        private val folded = DoubleArray(p.size).also { o ->
            for (at in p.indices step classes) {
                var none = p[at]
                for (c in 1 until classes) if (quiet[c]) none += p[at + c] else o[at + c] = p[at + c].coerceAtLeast(FLOOR)
                // foreign letters may be the scene's, or the names of its credits: they are seen, and need not be in the text
                if (latin > 0) none += p[at + latin]
                o[at] = none.coerceAtLeast(FLOOR)
                // which of the two it is, the reader says no more than lightly
                if (ya != 0 && bareYa != 0) { val m = maxOf(o[at + ya], o[at + bareYa]) * LIGHTLY; o[at + ya] = maxOf(o[at + ya], m); o[at + bareYa] = maxOf(o[at + bareYa], m) }
            }
        }

        /**
         * How likely it is that the shapes are the letters [y] (natural logarithm): every way of laying them along the places.
         * A row may be another text of the picture: it is passed over, at a price that is the same for all ([OTHER_ROW]).
         */
        fun likely(y: IntArray): Double {
            val s = 2 * y.size + 1; var a = DoubleArray(s); var b = DoubleArray(s); var sum = 0.0; var from = 0
            a[0] = 1.0
            for ((k, n) in rows.withIndex()) {
                // a row that says nothing: any of the letters may stand on it, or none
                if (open != null && open[k]) { for (i in 2 until s step 2) a[i] = maxOf(a[i], a[i - 2]); from += n; continue }
                val before = a.copyOf(); val sumBefore = sum
                for (t in from until from + n) {
                    val at = t * classes; val none = folded[at]; var z = 0.0
                    for (i in 0 until s) {
                        var v = a[i]; if (i > 0) v += a[i - 1]
                        b[i] = if (i and 1 == 0) v * none else {
                            val c = y[i shr 1]
                            if (i > 2 && y[(i shr 1) - 1] != c) v += a[i - 2]
                            v * folded[at + c]
                        }
                        z += b[i]
                    }
                    if (z <= 0.0) { z = 1e-300; b.fill(0.0) }
                    sum += Math.log(z); for (i in 0 until s) b[i] /= z
                    val x = a; a = b; b = x
                }
                // the row read, or passed over; and no letter goes on from one row to the next
                val m = maxOf(sum, sumBefore + OTHER_ROW); val u = Math.exp(sum - m); val v = Math.exp(sumBefore + OTHER_ROW - m)
                for (i in 0 until s) a[i] = a[i] * u + before[i] * v
                var i = s - 2; while (i > 0) { a[i + 1] += a[i]; a[i] = 0.0; i -= 2 }
                sum = m; from += n
            }
            val end = a[s - 1]
            return if (end <= 0.0) IMPOSSIBLE else sum + Math.log(end)
        }

        /**
         * What the network itself reads there, the likeliest first: each row's best reading, and one after another its next best
         * ones in its place. A row that has no Arabic letter is left out, and so is one of foreign letters for the most part.
         */
        val heard: List<String> by lazy {
            var from = 0; val best = ArrayList<List<String>>()
            for ((k, n) in rows.withIndex()) {
                val shown = greedy(from, n)
                if (open?.get(k) != true && ArabicText.hasArabic(shown) && !foreign(shown)) best.add((listOf(shown) + others(from, n).map { respaced(shown, it) }).distinctBy { lettersOf(it).asList() })
                from += n
            }
            val first = best.map { it[0] }; val out = ArrayList<String>()
            if (first.isNotEmpty()) out.add(first.joinToString("\n"))
            for ((k, r) in best.withIndex()) for (x in r.drop(1)) out.add(first.mapIndexed { i, q -> if (i == k) x else q }.joinToString("\n"))
            out
        }

        /** A row of foreign letters — the credits a subtitle lies over — is no part of the subtitle: three or more, and twice as many as all others. */
        private fun foreign(shown: String): Boolean { val y = lettersOf(shown); val n = y.count { it == latin }; return n >= 3 && n >= 2 * (y.size - n) }

        /** The foreign letters of the rows left out for them ([foreign]). */
        val strange: Int by lazy { var from = 0; rows.sumOf { n -> greedy(from, n).let { t -> from += n; if (foreign(t)) lettersOf(t).count { it == latin } else 0 } } }

        /** Whether every row is the subtitle's own: such a line can teach. */
        val pure: Boolean by lazy { var from = 0; rows.all { n -> greedy(from, n).let { from += n; ArabicText.hasArabic(it) && !foreign(it) } } }

        val main: Int by lazy { var from = 0; val n = rows.map { n -> greedy(from, n).let { t -> from += n; if (foreign(t)) 0 else lettersOf(t).count { it != latin } } }; n.indexOf(n.max()) }

        /** The class each place of a row speaks for most, spaces and stops among them, as a text. */
        private fun greedy(from: Int, n: Int): String {
            val y = ArrayList<Int>(); var last = 0
            for (t in from until from + n) {
                val at = t * classes; var k = 0; for (c in 1 until classes) if (p[at + c] > p[at + k]) k = c
                if (k != 0 && k != last) y.add(k)
                last = k
            }
            return textOf(y)
        }

        /** The letters a row speaks for most: the best few ways of reading it, by a search that keeps [WIDTH] of them at each place. */
        private fun others(from: Int, n: Int): List<IntArray> {
            class Way(val before: Way?, val c: Int, val length: Int) { var none = 0.0; var on = 0.0; var none2 = 0.0; var on2 = 0.0; val next = HashMap<Int, Way>(); val sum get() = none + on }
            val root = Way(null, 0, 0).also { it.none = 1.0 }; var live = listOf(root)
            for (t in from until from + n) {
                val at = t * classes; val touched = LinkedHashSet<Way>()
                for (w in live) {
                    val all = w.none + w.on
                    touched.add(w); w.none2 += all * folded[at]; if (w.length > 0) w.on2 += w.on * folded[at + w.c]
                    for (c in 1 until classes) if (folded[at + c] > LEAST_SHARE) {
                        val x = w.next.getOrPut(c) { Way(w, c, w.length + 1) }
                        touched.add(x); x.on2 += (if (c == w.c && w.length > 0) w.none else all) * folded[at + c]
                    }
                }
                val z = touched.sumOf { it.none2 + it.on2 }.takeIf { it > 0 } ?: return emptyList()
                for (w in touched) { w.none = w.none2 / z; w.on = w.on2 / z; w.none2 = 0.0; w.on2 = 0.0 }
                val kept = touched.sortedByDescending { it.sum }.take(WIDTH)
                // what is let go of begins from nothing when it is come to again
                if (kept.size < touched.size) for (w in touched) if (w !in kept) { w.none = 0.0; w.on = 0.0 }
                live = kept
            }
            return live.sortedByDescending { it.sum }.take(READINGS).map { w -> val y = IntArray(w.length); var q: Way? = w; while (q != null && q.length > 0) { y[q.length - 1] = q.c; q = q.before }; y }
        }
    }

    /** What the places of a line speak for, given as they are ([rows]: how many places each row has), one look or several. */
    internal fun speechOf(p: DoubleArray, vararg rows: Int) = Speech(listOf(Heard(p, rows)))
    internal fun speechOf(vararg looks: Pair<DoubleArray, IntArray>) = Speech(looks.map { Heard(it.first, it.second) })

    /** A row's classes, as they are seen from the right, as the text they are: numbers and foreign words run the other way. */
    private fun textOf(y: List<Int>): String {
        val t = String(CharArray(y.size) { charOf[y[it]] }); fun apart(c: Char) = c.isDigit() || c == 'L'
        val out = StringBuilder(); var i = 0
        while (i < t.length) {
            if (!apart(t[i])) { out.append(t[i++]); continue }
            var j = i + 1; while (j < t.length && (apart(t[j]) || t[j] in JOINS && j + 1 < t.length && apart(t[j + 1]))) j++
            out.append(t.substring(i, j).reversed()); i = j
        }
        return out.toString().replace(Regex(" +"), " ").trim()
    }

    /** [text] with the letters [y] in place of its own, its spaces and stops where they were. */
    private fun respaced(text: String, y: IntArray): String {
        val plain = textOf(y.asList()); val theirs = marksOf(plain); var now = text
        val mine = lettersOf(text)
        for (b in apart(mine, y).asReversed()) if ((b[0] until b[1]).none { runsBack[mine[it]] } && (b[2] until b[3]).none { runsBack[y[it]] }) now = put(now, marksOf(now).filter { !quiet[it[0]] }, b, plain, theirs)
        return now
    }

    /** [text] with the letters of [other] wherever the two differ, except in figures and foreign words. */
    private fun onto(text: String, other: String): String {
        val theirs = marksOf(other).filter { !quiet[it[0]] }; var now = text
        for (b in between(text, marksOf(text).filter { !quiet[it[0]] }, other, theirs).asReversed()) now = put(now, marksOf(now).filter { !quiet[it[0]] }, b, other, theirs)
        return now
    }

    /**
     * Where the texts [a] and [b] differ, letters for letters ([apart]), figures and foreign words left out. Letters that one of
     * them has more may stand in one of several places («هوليا ابتعدي» and «ابتعدي»: «هوليا», or «هولي» and an «ا» after it):
     * the one where they are whole words.
     */
    private fun between(a: String, mine: List<IntArray>, b: String, theirs: List<IntArray>): List<IntArray> {
        val x = IntArray(mine.size) { mine[it][0] }; val y = IntArray(theirs.size) { theirs[it][0] }
        // (figures and foreign words run the other way: their marks do not follow one another in the text)
        fun begins(t: String, m: List<IntArray>, i: Int) = i == 0 || i < m.size && (m[i - 1][1] + 1 until m[i][1]).any { t[it].isWhitespace() }
        val all = apart(x, y)
        for ((n, q) in all.withIndex()) {
            val one = q[0] == q[1]; if (one == (q[2] == q[3])) continue
            // the longer one's letters and marks; how far the stretch can be moved, as far as the next ones
            val z = if (one) y else x; val from = if (one) q[2] else q[0]; val until = if (one) q[3] else q[1]
            val back = from - (all.getOrNull(n - 1)?.let { if (one) it[3] else it[1] } ?: 0); val on = (all.getOrNull(n + 1)?.let { if (one) it[2] else it[0] } ?: z.size) - until
            fun whole(k: Int): Int { val t = if (one) b else a; val m = if (one) theirs else mine; return (if (begins(t, m, from + k)) 1 else 0) + (if (until + k == m.size || begins(t, m, until + k)) 1 else 0) }
            var best = 0; var by = whole(0)
            var k = 0; while (k < on && z[from + k] == z[until + k]) { k++; if (whole(k) > by) { by = whole(k); best = k } }
            k = 0; while (k < back && z[until - 1 - k] == z[from - 1 - k]) { k++; if (whole(-k) > by) { by = whole(-k); best = -k } }
            for (i in q.indices) q[i] += best
        }
        return all.filter { q -> (q[0] until q[1]).none { runsBack[x[it]] } && (q[2] until q[3]).none { runsBack[y[it]] } }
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
            while (j < text.length && (apart(text[j]) || text[j] in JOINS && j + 1 < text.length && apart(text[j + 1]))) j++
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
        val start = if (from == 0) theirs[from][1] else ends(other, theirs[from - 1][1]); val stop = if (until == theirs.size) ends(other, theirs[until - 1][1]) else theirs[until][1]
        // beside a number or a foreign word, which runs the other way: no place for it
        if (at > next || start > theirs[from][1] || ends(other, theirs[until - 1][1]) > stop) return text
        val gap = text.substring(at, next)
        val before = other.substring(start, theirs[from][1])
        val after = other.substring(ends(other, theirs[until - 1][1]), stop)
        val open = before.any { it.isWhitespace() }; val close = after.any { it.isWhitespace() }
        val put = when {
            gap.isBlank() -> if (gap.isEmpty() || open || close) before + inner + after else inner + gap
            // stops of its own stay: after the word the letters end, or before the one they begin
            !open && from > 0 -> inner + gap
            else -> gap + (if (gap.last().isWhitespace() || !open) "" else " ") + inner + (if (close) " " else "")
        }
        return text.substring(0, at) + put + text.substring(next)
    }

    /**
     * How unlikely it is that a look at the letters [a] reads [b]: a letter taken for one that differs by its dots alone, for
     * another, letters left out or added (the first of them costs the most), on the cheapest way from the one to the other.
     */
    internal fun distance(a: IntArray, b: IntArray): Double {
        val w = b.size + 1
        // the cheapest way here that ends with a letter for a letter, with one left out, with one added
        var m0 = DoubleArray(w) { if (it == 0) 0.0 else FAR }; var x0 = DoubleArray(w) { FAR }; var y0 = DoubleArray(w) { if (it == 0) FAR else GAP + MORE * (it - 1) }
        for (i in 1..a.size) {
            val m = DoubleArray(w) { FAR }; val x = DoubleArray(w) { FAR }; val y = DoubleArray(w) { FAR }
            for (j in 0 until w) {
                if (j > 0) {
                    m[j] = minOf(m0[j - 1], x0[j - 1], y0[j - 1]) + one(a[i - 1], b[j - 1])
                    y[j] = minOf(minOf(m[j - 1], x[j - 1]) + GAP, y[j - 1] + MORE)
                }
                x[j] = minOf(minOf(m0[j], y0[j]) + GAP, x0[j] + MORE)
            }
            m0 = m; x0 = x; y0 = y
        }
        return minOf(m0[w - 1], x0[w - 1], y0[w - 1])
    }

    /** What one look at a line read: its [text], and [of] what (the kinds of [Sheaf]). */
    class Look(val text: String, val of: Int)

    /** The [text] kept, and by how much more speaks for it than for the next one with other letters ([by]). */
    class Verdict(val text: String, val by: Double)

    /** A text a line may have, with its letters and all that speaks for it: the [shape] of its letters, what was [read], the language ([said]). */
    private inner class Candidate(val text: String, val y: IntArray, val key: List<Int>) { val ours = arabic(y); var shape = 0.0; var read = 0.0; var said = 0.0 }

    /** The letters [y] but for the foreign ones: those of a film's credits stand on the subtitle's rows, and are read or not; they decide nothing. */
    private fun arabic(y: IntArray): IntArray = if (y.none { it == latin }) y else y.filter { it != latin }.toIntArray()

    /** The text the line most likely has, by what was read of it ([looks]) and what the app's own reader has [seen]. Null: neither has a letter. */
    fun decide(looks: List<Look>, seen: Speech?): Verdict? {
        val read = looks.map { it to lettersOf(it.text) }.filter { it.second.isNotEmpty() }
        // a subtitle over the names of a film's credits: where they stand on one row, what the app's reader makes of it is no measure
        val speech = seen?.let { s -> val f = s.foreign; if (f < 3 || read.isEmpty() || f <= 2 * read.maxOf { r -> r.second.count { it == latin } }) s else s.butForeign() }
        val known = read.map { it.first to arabic(it.second) }.filter { it.second.isNotEmpty() }
        val texts = LinkedHashMap<List<Int>, Candidate>(); var clearest = Double.NEGATIVE_INFINITY; val were = read.mapTo(HashSet()) { it.second.asList() }
        fun of(text: String): Candidate? { val y = lettersOf(text); val k = y.asList(); return if (y.isEmpty() || k in texts) null else Candidate(text, y, k).also { texts[k] = it } }
        /** What the app's reader sees of this text, beside what it sees of the clearest of those that were read. A text may be quite wrong somewhere, too: beyond [MOST_SHAPES] more counts for little. */
        fun shown(c: Candidate): Double { val d = c.shape - clearest; val m = Math.abs(d); return Math.signum(d) * BY_SHAPES * (if (m <= MOST_SHAPES) m else MOST_SHAPES + (m - MOST_SHAPES) * BEYOND) }
        // the language is asked of the letters: every text with the spaces and stops of one of them
        val frame = read.maxByOrNull { WORTH[it.first.of] }?.first?.text
        fun framed(c: Candidate): String = frame?.let { onto(it, c.text) }?.takeIf { lettersOf(it).contentEquals(c.y) } ?: c.text
        fun sum(c: Candidate) = shown(c) + c.read + c.said
        fun weigh(new: List<Candidate>) {
            for (c in new) { c.shape = speech?.score(c.ours) ?: 0.0; if (c.key in were || were.isEmpty()) clearest = maxOf(clearest, c.shape); c.read = explained(c, known) }
            // the language is asked of those that are in question alone
            val most = texts.values.maxOf { shown(it) + it.read }
            val asked = new.filter { shown(it) + it.read > most - IN_QUESTION }
            val said = language?.likely(asked.map { framed(it) })
            for (c in new) c.said = -FAR
            asked.forEachIndexed { i, c -> c.said = if (said == null) 0.0 else BY_LANGUAGE * (said[i] + USUAL * c.y.size) }
        }
        // what the app's reader read, laid over the look nearest to it: the spaces and stops, the figures and foreign words are that one's
        val ours = speech?.heard.orEmpty().map { t -> val y = lettersOf(t); read.minByOrNull { distance(y, it.second) }?.let { onto(it.first.text, t) } ?: t.replace(Regex("L+"), "").trim() }
        val first = (read.sortedByDescending { WORTH[it.first.of] }.map { it.first.text } + ours).mapNotNull { of(it) }
        if (first.isEmpty()) return null
        weigh(first)
        var best = texts.values.maxByOrNull { sum(it) }!!
        for (round in 1..ROUNDS) {
            // the best one with what stands in another in place of its own, one place at a time
            val new = ArrayList<Candidate>(); val marks = marksOf(best.text).filter { !quiet[it[0]] }
            for (o in texts.values.sortedByDescending { sum(it) }.take(TOGETHER)) if (o !== best) {
                val theirs = marksOf(o.text).filter { !quiet[it[0]] }
                for (b in between(best.text, marks, o.text, theirs)) of(put(best.text, marks, b, o.text, theirs))?.let { new.add(it) }
            }
            if (new.isEmpty()) break
            weigh(new)
            val now = texts.values.maxByOrNull { sum(it) }!!
            if (now === best) break
            best = now
        }
        return Verdict(numbered(best.text, looks), sum(best) - (texts.values.filter { it !== best }.maxOfOrNull { sum(it) } ?: (sum(best) - 99)))
    }

    /**
     * [text] with its numbers as the [looks] have them (3.0.63). The app's reader knows letters, and of figures little: between
     * «١٢» and «١٣» it is no judge; and a page may show the first figure of a number apart («٦٩ ١»). The networks' page, the closed
     * shapes' page and the picture have a say each: other figures, as many as there are in the text, need two of them; a number
     * is whole when as many have it so. No figure is added or left out here.
     */
    internal fun numbered(text: String, looks: List<Look>): String {
        val mine = numbersOf(text); if (mine.isEmpty()) return text
        val said = looks.groupBy { SOURCE[it.of] }.values.map { g -> g.sortedByDescending { WORTH[it.of] }.map { numbersOf(it.text) }.filter { it.size == mine.size } }.filter { it.isNotEmpty() }
        val out = StringBuilder(text)
        for (k in mine.indices.reversed()) {
            val m = mine[k]
            fun of(figures: String) = said.count { it[0][k].figures == figures }
            val by = said.map { it[0][k].figures }.filter { it.length == m.figures.length }.maxByOrNull { of(it) }
            val figures = if (by != null && of(by) >= 2 && of(by) > of(m.figures)) by else m.figures
            val whole = said.count { s -> s.any { it[k].figures == figures && it[k].whole } }; val apart = said.count { s -> s.none { it[k].figures == figures && it[k].whole } && s.any { it[k].figures == figures } }
            if (figures == m.figures && (m.whole || whole == 0 || whole < apart)) continue
            val shown = said.flatMap { s -> s.map { it[k] } }.filter { it.figures == figures }.let { l -> l.firstOrNull { it.whole } ?: l.first() }
            out.replace(m.at.first, m.at.last + 1, shown.text)
        }
        return out.toString()
    }

    /** A number of a text: where it stands, its [figures] as they run from the left, and whether they are written [whole] or with a space among them. */
    private class Number(val at: IntRange, val text: String) {
        val whole = ' ' !in text
        val figures = text.split(' ').asReversed().joinToString("") { p -> String(CharArray(p.length) { p[it] }.filter { it.isDigit() }.map { '0' + Character.digit(it, 10) }.toCharArray()) }
    }

    private fun numbersOf(text: String): List<Number> = NUMBER.findAll(text).map { Number(it.range, it.value) }.toList()

    /** Whether [a] and [b] have the same numbers. */
    internal fun sameNumbers(a: String, b: String): Boolean = numbersOf(a).map { it.figures } == numbersOf(b).map { it.figures }

    /**
     * How well a text explains what was [read] of the line, each word of it by itself: how likely each look's reading of it is, by
     * what the look is worth. One look has this word right and another that one. All looks are one reader's: that three of them
     * read the same is not three times as much said.
     */
    private fun explained(c: Candidate, read: List<Pair<Look, IntArray>>): Double {
        if (read.isEmpty()) return 0.0
        val of = wordsOf(c.text); val n = (of.lastOrNull() ?: -1) + 1
        val all = read.sumOf { WORTH[it.first.of] }; val v = DoubleArray(2 * n + 1)
        for ((l, x) in read) { val d = costs(c.ours, of, n, x); for (i in v.indices) v[i] += WORTH[l.of] * Math.exp(-minOf(d[i], MOST) / EASE) }
        return EASE * v.sumOf { Math.log(it / all) }
    }

    /** Which word of [text] each of its letters, foreign ones aside, stands in. */
    private fun wordsOf(text: String): IntArray {
        val m = marksOf(text).filter { !quiet[it[0]] }; val o = ArrayList<Int>(m.size); var w = 0
        for ((i, q) in m.withIndex()) {
            if (i > 0 && (minOf(m[i - 1][1], q[1]) until maxOf(m[i - 1][1], q[1])).any { text[it].isWhitespace() }) w++
            if (q[0] != latin) o.add(w)
        }
        val from = o.firstOrNull() ?: 0; return IntArray(o.size) { o[it] - from }
    }

    /**
     * The [distance] from the letters [a] to [b], by the words of [a] ([of]: which word each letter is in; [n]: how many there
     * are): what each word costs, and after them the places before, between and after the words, where letters were added.
     */
    private fun costs(a: IntArray, of: IntArray, n: Int, b: IntArray): DoubleArray {
        val out = DoubleArray(2 * n + 1); val h = a.size + 1; val w = b.size + 1
        // the cheapest way to each place that ends with a letter for a letter, with one left out, with one added
        val m = Array(h) { DoubleArray(w) { FAR } }; val x = Array(h) { DoubleArray(w) { FAR } }; val y = Array(h) { DoubleArray(w) { FAR } }
        m[0][0] = 0.0; for (j in 1 until w) y[0][j] = GAP + MORE * (j - 1)
        for (i in 1 until h) for (j in 0 until w) {
            if (j > 0) { m[i][j] = minOf(m[i - 1][j - 1], x[i - 1][j - 1], y[i - 1][j - 1]) + one(a[i - 1], b[j - 1]); y[i][j] = minOf(minOf(m[i][j - 1], x[i][j - 1]) + GAP, y[i][j - 1] + MORE) }
            x[i][j] = minOf(minOf(m[i - 1][j], y[i - 1][j]) + GAP, x[i - 1][j] + MORE)
        }
        // letters added within a word are that word's
        fun place(i: Int) = if (i in 1 until a.size && of[i - 1] == of[i]) of[i] else n + (if (i < a.size) of[i] else n)
        var i = h - 1; var j = w - 1; fun best() = if (m[i][j] <= x[i][j] && m[i][j] <= y[i][j]) 0 else if (x[i][j] <= y[i][j]) 1 else 2
        var way = best()
        while (i > 0 || j > 0) when (way) {
            0 -> { out[of[i - 1]] += one(a[i - 1], b[j - 1]); i--; j--; way = best() }
            1 -> { val more = x[i - 1][j] + MORE < minOf(m[i - 1][j], y[i - 1][j]) + GAP; out[of[i - 1]] += if (more) MORE else GAP; i--; if (!more) way = if (m[i][j] <= y[i][j]) 0 else 2 }
            else -> { val more = y[i][j - 1] + MORE < minOf(m[i][j - 1], x[i][j - 1]) + GAP; out[place(i)] += if (more) MORE else GAP; j--; if (!more) way = if (m[i][j] <= x[i][j]) 0 else 1 }
        }
        return out
    }

    /** What it costs that the letter [a] is read as [b]. */
    private fun one(a: Int, b: Int) = if (a == b) 0.0 else if (bare[a] == bare[b]) DOT else OTHER

    companion object {
        /** How many looks the app's reader takes at a line in doubt, its letters leant otherwise at each (native/rust: reader.rs). */
        const val LOOKS = 3
        /** What a row costs that is taken for another text of the picture (natural logarithm). */
        @JvmField var OTHER_ROW = -9.0
        /** What the shapes' word is worth, and the language's, beside that of what was read; and from where on what the shapes say against a text counts for little. */
        @JvmField var BY_SHAPES = 0.65; @JvmField var BY_LANGUAGE = 0.15; @JvmField var MOST_SHAPES = 10.0; @JvmField var BEYOND = 0.15
        /** What a letter costs on the average in a subtitle, by the language network: so that a longer text is not the less likely for its length. */
        @JvmField var USUAL = 2.0
        /**
         * What each kind of look is worth ([Sheaf]): the networks' page, without its tashkeel; the closed shapes' page, without its
         * tashkeel; the picture; either page with its letters put upright. A stroke of the scene that touches a letter, or lies
         * where its dot would be, is on the networks' page more often than on the other.
         */
        @JvmField var WORTH = doubleArrayOf(0.4, 0.25, 0.6, 1.0, 0.5, 0.36, 0.9)
        /** Whose each kind of look is ([Sheaf]): the networks' page, the closed shapes' page, the picture. */
        private val SOURCE = intArrayOf(0, 0, 1, 1, 2, 0, 1)
        private val NUMBER = Regex("[0-9٠-٩۰-۹]+(?:[ .,:/،٫٬]?[0-9٠-٩۰-۹]+)*")
        /** What a look's error costs ([distance]): a dot or a hamza, another letter, letters left out or added and each more of them; the most a look says against a text; and how easily one look is enough. */
        @JvmField var DOT = 2.4; @JvmField var OTHER = 4.6; @JvmField var GAP = 3.6; @JvmField var MORE = 1.0; @JvmField var MOST = 16.0; @JvmField var EASE = 1.6
        private const val IN_QUESTION = 9.0; private const val TOGETHER = 9; private const val ROUNDS = 5
        private const val WIDTH = 10; private const val READINGS = 3; private const val LEAST_SHARE = 1.2e-4
        private val BARE = arrayOf("ىيئبتثن", "حجخ", "دذ", "رز", "سش", "صض", "طظ", "عغ", "فق", "اأإآ", "هة", "وؤ")
        /** What is left of «ى» where the reader sees «ي», and the other way. */
        private const val LIGHTLY = 0.135
        private const val FLOOR = 6e-6; private const val IMPOSSIBLE = -1e6; private const val FAR = 1e6
        private fun tashkeel(c: Char) = c in '\u064B'..'\u0652'
        /** What stands between the figures of one number, or of several written as one («٥٥,٨٧،٨٨»): all of it runs from the left. */
        private const val JOINS = ".,:/،٫٬"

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
 * Which letters follow which in subtitles (native/rust/src/language.rs): a small network asked how likely a text is. Hamza, «ة»
 * and «ى» are left to what is drawn: subtitles are written with them and without.
 */
class Language(private val net: Long) {
    val usable: Boolean get() = net != 0L

    /** How likely each of the [texts] is (natural logarithm). */
    fun likely(texts: List<String>): DoubleArray = RustNet.likely(net, texts.map { classesOf(it) })?.let { p -> DoubleArray(p.size) { p[it].toDouble() } } ?: DoubleArray(texts.size)

    companion object {
        /** The letters it knows, as tools/letters/words3.py numbers them, from 1 on; 0: where a line begins and ends. */
        private const val LETTERS = "ابتثجحخدذرزسشصضطظعغفقكلمنهويءؤئ 0L.،؟!-\""
        private val OF = HashMap<Char, Int>().also { m ->
            LETTERS.forEachIndexed { i, c -> m[c] = i + 1 }
            for ((c, q) in listOf("أإآ" to 'ا', "ى" to 'ي', "ة" to 'ه', "0123456789٠١٢٣٤٥٦٧٨٩%" to '0', "….:*" to '.', "،,؛" to '،', "؟?" to '؟', "-~/" to '-', "\"«»()" to '"')) for (x in c) m[x] = m[q]!!
        }

        /** [text] as the network takes it: a run of dots, of figures (a number's commas and points among them), of foreign letters is one. */
        internal fun classesOf(text: String): ByteArray {
            val out = java.io.ByteArrayOutputStream(); var last = -1; val t = PageReading.ours(text)
            for ((i, c) in t.withIndex()) {
                if (c in ".,،٫٬:/" && i > 0 && t[i - 1].isDigit() && t.getOrNull(i + 1)?.isDigit() == true) continue
                val d = if (c == '\n') ' ' else if (c in 'a'..'z' || c in 'A'..'Z') 'L' else c
                val k = OF[d] ?: continue
                if (k == last && LETTERS[k - 1] in "0L. -!") continue
                out.write(k); last = k
            }
            return out.toByteArray()
        }
    }
}

/**
 * The letters of one work. Its lines are read one by one; what the network saw of each is kept here with its readings. When
 * all are read, the network's last step is learned further from them — a font's «المبارز», its «ـهـ», are the same in every
 * line —, and each line that was in question is weighed again by it: by two halves, each judged by the other, so that no
 * mistake in a reading can speak for itself.
 */
class VideoLetters(private val reader: Long, internal val check: LetterCheck = LetterCheck(reader), private val store: SeenStore? = null) : java.io.Closeable {
    /**
     * A line read: what the network has [seen] of it, at one look or more, what each of Google's looks at it read, the [text] kept so far; [sure]: nothing else
     * came near it, and it can teach; [settled]: all that was read and seen of it is that; [pure]: its rows show nothing else;
     * [colour]: its letters' (r, g, b).
     */
    class Line(val key: String, val seen: List<ByteArray>, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val settled: Boolean, val pure: Boolean = true, val colour: IntArray? = null)

    /** A line as it is kept: what was seen of it, look by look, here or in the [store] ([at]: where). */
    private class Kept(val seen: List<ByteArray>?, val at: List<LongArray>?, val key: String, val looks: List<LetterCheck.Look>, val text: String, val sure: Boolean, val settled: Boolean, val pure: Boolean, val colour: IntArray?)
    private val lines = java.util.Collections.synchronizedMap(LinkedHashMap<String, Kept>())
    val size: Int get() = lines.size

    fun add(line: Line) {
        val at = store?.let { s -> runCatching { line.seen.map { s.put(it) } }.getOrNull() }
        lines[line.key] = Kept(if (at == null) line.seen else null, at, line.key, line.looks, line.text, line.sure, line.settled, line.pure, line.colour)
    }

    private fun seenOf(k: Kept): List<ByteArray>? = k.seen ?: runCatching { k.at?.map { store!!.get(it) } }.getOrNull()

    /** A line's reading now, and what it was. */
    class Revised(val key: String, val text: String, val was: String)

    /**
     * The lines for which clearly more speaks now for another text than for the one kept, with that text. Lines drawn in another colour — a
     * song — or of another group ([groupOf]: a further region of the video) are of another font, and learned by themselves.
     */
    fun revised(groupOf: (String) -> String = { "" }): List<Revised> =
        synchronized(lines) { lines.values.toList() }.groupBy { groupOf(it.key) }.values.flatMap { g ->
            val of = byColour(g.map { it.colour }); g.indices.groupBy { of[it] }.values.flatMap { q -> revised(q.map { g[it] }) }
        }

    private fun revised(all: List<Kept>): List<Revised> {
        val teach = all.indices.filter { all[it].sure && all[it].pure }
        val tops = LongArray(2)
        if (teach.size >= ENOUGH) for (h in 0..1) {
            val part = teach.filterIndexed { i, _ -> i % 2 != h }.let { p -> if (p.size <= MOST) p else List(MOST) { p[it * p.size / MOST] } }
            val seen = ArrayList<ByteArray>(); val letters = ArrayList<ShortArray>()
            for (i in part) { val y = check.classesOf(all[i].text); if (y.isNotEmpty()) seenOf(all[i])?.firstOrNull()?.let { seen.add(it); letters.add(y) } }
            tops[h] = RustNet.learn(reader, seen.toTypedArray(), letters.toTypedArray(), STEPS, BATCH, RATE, KEEP)
        }
        try {
            val half = HashMap<Int, Int>(); teach.forEachIndexed { i, n -> half[n] = i % 2 }
            return all.indices.filter { !all[it].settled && all[it].pure }.mapNotNull { n ->
                // taught by the half it is not in; a line that taught nothing by either
                val l = all[n]; val top = tops[half[n] ?: 0]; if (top == 0L) return@mapNotNull null
                val s = seenOf(l)?.let { check.speech(it, top) } ?: return@mapNotNull null
                val j = check.decide(l.looks, s) ?: return@mapNotNull null
                // what was read is not given up for a text that is hardly the better one
                // (nor is a number that was read: the reader learns the work's letters, and of its figures hardly any)
                if (j.by < CLEARLY || check.lettersOf(j.text).contentEquals(check.lettersOf(l.text)) || !check.sameNumbers(j.text, l.text)) null else Revised(l.key, PageReading.whole(j.text, l.looks.map { it.text }), l.text)
            }
        } finally {
            tops.forEach { RustNet.forget(it) }
        }
    }

    override fun close() { store?.close() }

    companion object {
        const val ENOUGH = 16; const val MOST = 200
        const val STEPS = 60; const val BATCH = 32; const val RATE = 3e-3f; const val KEEP = 1e-2f
        /** By how much more must speak for another text than for all others, the one kept so far among them (as [LetterCheck.Verdict.by]). */
        private const val CLEARLY = 1.0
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
