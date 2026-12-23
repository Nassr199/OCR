package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.sync.withPermit

/**
 * 3.0.51: reads the subtitle of a picture with a reader of text (Google Lens, Google Vision).
 *
 * It is shown the subtitle's page — its letters alone, black on white ([SubtitlePage]).
 *
 * 3.0.52: the letters are told from the scene in two ways that know nothing of each other: by the networks ([eyes]), and by
 * the closed shapes drawn in the line's colours ([SubtitlePage.draw]). Each page is read by itself, with other lines' pages of
 * the same kind in one request ([Sheaf]); what both read is kept. Where they differ each is looked at once more, and the
 * picture too; and what the pages show, letter by letter ([LetterCheck]), chooses among the looks.
 */
class PageReader(
    private val views: ImageResampler,
    private val sheaf: Sheaf,
    /** The diagnostic file's tag, and who else is told what each view read. */
    private val tag: String,
    private val looks: ((String) -> Unit)? = null,
    /** 3.0.52: the video's letters: what a page shows is kept there beside its reading, to judge it when all are read. */
    private val letters: VideoLetters? = null,
    private val eyes: LetterEyes? = null
) {
    /**
     * [text]: the reading. [sure]: a page was read so; otherwise it is the picture's alone. [first], [again]: what the first
     * page read, and what was kept after more looks (null: none were needed). [picture]: what was read of the picture, where
     * it was shown. [confidence]: the reader's own, of the first look (0: it gives none).
     */
    class Reading(val text: String, val sure: Boolean, val first: String, val again: String?, val picture: LensProtocol.Result?, val confidence: Double)

    /** A page made of a picture, and the picture it lies over, of the same size; [byEyes]: made by the networks; [colour]: of most of its letters (r, g, b). */
    class Sheet(val page: SubtitlePage.Page, val picture: Pixels, val byEyes: Boolean, val colour: IntArray? = null)

    /** The picture as it came, no larger than a reader takes it: for a closer look at parts of it. */
    var original: PreparedImage? = null
        private set

    /** The picture enlarged, to be read alone, when [recognize] could make no page of it. */
    var enlarged: PreparedImage? = null
        private set

    /**
     * What is asked of a line, held while its answers come: its pages, cut to their letters; the rows of the picture around
     * them, and from which of how many; how much larger each is than the picture that came; what the reader network saw; the
     * colour of its letters; and whether the video's engine [found] a line there, or it is a picture nobody knows.
     */
    private class Made(val net: SubtitlePage.Page?, val shapes: SubtitlePage.Page?, val netBy: Float, val shapesBy: Float, val picture: Pixels, val pictureBy: Float, val pictureFrom: Int, val pictureOf: Int, val seen: VideoLetters.Seen?, val colour: IntArray?, val found: Boolean)

    private fun made(image: PreparedImage): Made? {
        val own = runCatching { views.pixels(image) }.getOrNull() ?: return null
        original = if (maxOf(own.w, own.h) <= LensProtocol.MAX_DIMENSION) image else views.jpeg(SubtitlePage.fitted(own), 92, image.name)
        val (sheets, plain) = sheets(own, image.inks, eyes)
        if (sheets.isEmpty()) { enlarged = if (plain === own) original else views.jpeg(SubtitlePage.fitted(plain), 92, image.name); return null }
        val net = sheets.firstOrNull { it.byEyes }; val shapes = sheets.firstOrNull { !it.byEyes }
        val seen = letters?.let { l -> runCatching { l.see(net?.page, shapes?.page) }.getOrNull() }
        // the rows of the picture the pages' letters stand on, and as much again around them
        val big = plain; val by = big.w.toFloat() / own.w
        val rows = sheets.flatMap { s -> val k = big.h.toFloat() / s.page.h; s.page.patches.filter { it[4] * 20 >= s.page.tall * s.page.tall }.map { intArrayOf((it[1] * k).toInt(), (it[3] * k).toInt()) } }
        val m = sheets.maxOf { it.page.tall * big.h / it.page.h }
        val y0 = maxOf(0, (rows.minOfOrNull { it[0] } ?: 0) - m); val y1 = minOf(big.h, (rows.maxOfOrNull { it[1] } ?: big.h) + 1 + m)
        val part = if (y0 == 0 && y1 == big.h) big else Pixels(big.argb.copyOfRange(y0 * big.w, y1 * big.w), big.w, y1 - y0)
        val colour = image.inks.maxByOrNull { q -> (q[6] - q[4]) * q[3] }?.copyOf(3) ?: sheets[0].colour
        return Made(net?.page?.cropped(AROUND), shapes?.page?.cropped(AROUND), net?.let { it.page.w.toFloat() / own.w } ?: 1f, shapes?.let { it.page.w.toFloat() / own.w } ?: 1f, part, by, y0, big.h, seen, colour, image.inks.isNotEmpty())
    }

    /** Null when the subtitle's letters cannot be told from the scene ([enlarged] is then the picture to read), or here. */
    suspend fun recognize(image: PreparedImage): Reading? = sheaf.line { sheaf.making.withPermit { made(image) }?.let { read(it, image.name) } }

    private suspend fun read(m: Made, name: String): Reading {
        val n = m.net; val c = m.shapes
        val all = ArrayList<LetterCheck.Look>(); var picture: LensProtocol.Result? = null; var confidence = 0.0; var rowLeft = false
        /** Looks at pages and at the picture, each by itself, and what was read of each. */
        suspend fun look(of: List<Int>, alone: Set<Int> = emptySet()) {
            val strips = of.map { k -> Sheaf.Strip(SubtitlePage.fitted(when (k) {
                Sheaf.NET -> Pixels(n!!.argb, n.w, n.h); Sheaf.NET_BARE -> Pixels(n!!.bare, n.w, n.h)
                Sheaf.SHAPES -> Pixels(c!!.argb, c.w, c.h); Sheaf.SHAPES_BARE -> Pixels(c!!.bare, c.w, c.h)
                else -> m.picture
            }), k, k in alone) }
            for ((k, r) in of.zip(sheaf.read(strips, name))) {
                if (all.isEmpty()) confidence = r.confidence
                if (k == Sheaf.PICTURE) { picture = r; all.add(LetterCheck.Look(r.readingText(m.picture.w, m.picture.h), LetterCheck.Look.PICTURE)); continue }
                val net = k == Sheaf.NET || k == Sheaf.NET_BARE; val page = if (net) n!! else c!!
                all.add(LetterCheck.Look(text(r, page, page.h), if (net) LetterCheck.Look.NET else LetterCheck.Look.SHAPES))
                if (PageReading.rowLeft(r.arabicWordBoxes(page.w, page.h), page)) rowLeft = true
            }
        }
        val two = n != null && c != null
        look(if (two) listOf(Sheaf.SHAPES_BARE, Sheaf.NET) else listOf(if (n != null) Sheaf.NET else Sheaf.SHAPES, Sheaf.PICTURE))
        val first = all[0].text; val speech = m.seen?.let { letters?.speech(it) }
        val same = PageReading.letters(first).isNotEmpty() && PageReading.same(first, all[1].text) && !rowLeft
        var lost = false; val faint = c?.faint == true
        if (!same) {
            // each page once more, its tashkeel on it or not, and the picture; a page of which nothing was read, by itself
            fun unread(of: Int) = all.none { it.of == of && PageReading.letters(it.text).isNotEmpty() }
            val more = ArrayList<Int>(); val alone = HashSet<Int>()
            if (c != null) { val k = if (two) Sheaf.SHAPES else Sheaf.SHAPES_BARE; if (unread(LetterCheck.Look.SHAPES)) alone.add(k); if (k in alone || c.bare !== c.argb) more.add(k) }
            if (n != null) { if (unread(LetterCheck.Look.NET)) alone.add(Sheaf.NET_BARE); if (Sheaf.NET_BARE in alone || n.bare !== n.argb) more.add(Sheaf.NET_BARE) }
            if (two) more.add(Sheaf.PICTURE)
            if (more.isNotEmpty()) look(more, alone)
            picture?.let { p ->
                // where the picture has words the pages drew nothing of
                fun on(page: SubtitlePage.Page, by: Float) = p.arabicWordBoxes(m.picture.w, m.picture.h).map { q ->
                    fun x(v: Int) = Math.round(v / m.pictureBy * by) - page.x0
                    fun y(v: Int) = Math.round((v + m.pictureFrom) / m.pictureBy * by) - page.y0
                    intArrayOf(x(q[0]), y(q[1]), x(q[2]), y(q[3]), q[4])
                }
                lost = (n == null || PageReading.lost(on(n, m.netBy), n)) && (c == null || PageReading.lost(on(c, m.shapesBy), c))
            }
        }
        val got = if (speech != null) letters!!.check.let { if (same) it.choose(all, speech)?.let { q -> LetterCheck.Agreed(q.look.text, q.look, emptyList()) } else it.agreed(all, speech) }
            else NO_CHECK.choose(all, null)?.let { LetterCheck.Agreed(it.look.text, it.look, emptyList()) }
        val ofPicture = all.lastOrNull { it.of == LetterCheck.Look.PICTURE }?.text
        val less = lost && ofPicture != null && PageReading.letters(ofPicture).length >= PageReading.letters(got?.text ?: "").length + 3
        val chosen = when {
            less -> ofPicture!!
            got == null -> ofPicture ?: ""
            faint && got.from.of == LetterCheck.Look.SHAPES && ofPicture != null -> PageReading.mended(got.text, ofPicture)
            else -> got.text
        }
        val text = if (!m.found && !same && PageReading.stroke(chosen, all) { speech?.shown(letters!!.check.lettersOf(chosen)) ?: 0.0 }) "" else PageReading.whole(chosen, all.map { it.text })
        if (!same) tell(name, all, less, faint, text)
        val any = PageReading.letters(text).isNotEmpty()
        if (m.seen != null && any && !less) letters?.add(VideoLetters.Line(name, m.seen, all, text, same, m.colour))
        val sure = any && !less && all.any { it.of != LetterCheck.Look.PICTURE && PageReading.same(it.text, text) }
        val whole = picture?.within(m.pictureFrom.toFloat() / m.pictureOf, (m.pictureFrom + m.picture.h).toFloat() / m.pictureOf)
        return Reading(text, sure, first, if (same) null else chosen, whole, confidence)
    }

    private fun tell(name: String, looks: List<LetterCheck.Look>, lost: Boolean, faint: Boolean, kept: String) {
        val names = arrayOf("الصورة", "النص بالشكل", "النص باللون")
        val line = looks.joinToString(" | ") { "${names[it.of]} «${short(it.text)}»" } + (if (lost) " (ناقص)" else "") + (if (faint) " (إطار خافت)" else "") + " → «${short(kept)}»"
        DiagLog.i(tag, "$name views: $line")
        this.looks?.invoke(line)
    }

    fun text(r: LensProtocol.Result, page: SubtitlePage.Page, h: Int): String =
        ClassicViews.arabicForms(SubtitlePage.cries(SubtitlePage.dashes(SubtitlePage.alefs(r, page, h), page, h), page, h).readingText(page.w, h))

    private fun short(t: String) = t.replace("\n", " ⏎ ").take(80)

    companion object {
        private val NO_CHECK = LetterCheck(0L, "")
        /** How much of its page is kept around a line, in the height of its letters. */
        private const val AROUND = 0.75f

        /** The pages of [own] (its lines' colours known, [inks], or not), the networks' first; and the picture enlarged. */
        fun sheets(own: Pixels, inks: List<IntArray>, eyes: LetterEyes?): Pair<List<Sheet>, Pixels> {
            // a line of a video comes cut and enlarged ([SubtitlePage.shown]); a picture alone is enlarged here, and stays whole:
            // what is found of its line, with nothing learned before it, may be another text
            var plain = own; var big = own; var of = inks
            if (of.isEmpty()) {
                val f = SubtitlePage.scale(own.w, own.h)
                plain = SubtitlePage.scaled(own, f); big = plain; of = SubtitlePage.inksIn(plain)
                val s = SubtitlePage.enough(own.w, own.h, SubtitlePage.scaled(of, 1 / f))
                if (s > f) { big = SubtitlePage.scaled(own, s); of = SubtitlePage.scaled(of, s / f) }
            }
            fun drawn(inks: List<IntArray>): Sheet? = runCatching { SubtitlePage.draw(big.argb, big.w, big.h, inks) }.getOrNull()
                ?.let { Sheet(it, big, false, inks.maxByOrNull { q -> (q[6] - q[4]) * q[3] }?.copyOf(3)) }
            var shapes = drawn(of)
            var colours: List<IntArray> = emptyList()
            val seen = eyes?.let { e ->
                runCatching {
                    e.look(own, SubtitlePage.scaled(of, own.h.toFloat() / big.h), inks.isNotEmpty())?.let { q ->
                        val k = q.p.h.toFloat() / own.h; colours = q.drawn
                        e.page(q, inks.map { intArrayOf(Math.round(it[5] * k), Math.round(it[7] * k)) })?.let { Sheet(it, q.p, true, q.inks.maxByOrNull { i -> i.n }?.letters) }
                    }
                }.getOrNull()
            }
            // letters the networks see and the closed shapes' page has not — a word in another colour —: drawn again in the colours the networks found
            if (seen != null && (shapes?.let { PageReading.lacks(it.page, seen.page) } != false))
                drawn(SubtitlePage.scaled(colours, big.h.toFloat() / own.h))?.let { again -> if (shapes == null || !PageReading.lacks(again.page, seen.page)) shapes = again }
            return listOfNotNull(seen, shapes) to plain
        }
    }
}

/**
 * 3.0.51: one reading of a subtitle from what was read of its page ([SubtitlePage]) and of its picture. The page is the
 * subtitle and nothing else, so its reading stands; the picture's is taken when the page lost a part of the line (letters
 * of another colour, or with no outline to close them in), or read nothing.
 */
object PageReading {
    /** [text] with what another reading of it saw and it has not: a dialogue's dashes, tashkeel, a stop after a word. */
    fun whole(text: String, others: List<String>): String = withStops(withTashkeel(ClassicShape.restoreDashes(text, others), others), others)

    /** The letters of [t] alone: no spaces, marks or tashkeel, and the letters readers take for one another as one. */
    fun letters(t: String): String = ClassicViews.plain(ClassicViews.key(ClassicViews.arabicForms(ours(t)))).replace(" ", "")

    /** The lines of [t] that can be the subtitle's: a line with no Arabic letter is another text of the picture, and is not kept ([Cleaner]). */
    fun ours(t: String): String = if ('\n' !in t || !ArabicText.hasArabic(t)) t else t.split('\n').filter { ArabicText.hasArabic(it) }.joinToString("\n")

    /** Two readings of the same words. */
    fun same(a: String, b: String): Boolean = letters(a) == letters(b)

    /**
     * [text] is what a reader makes of a stroke of the scene («ات», «ان»), not a subtitle: two letters at the most, which of
     * all [looks] one page alone had — the other page and the picture none —, and no common word, or one that its page does
     * not show ([shown], [LetterCheck.Speech.shown]).
     */
    fun stroke(text: String, looks: List<LetterCheck.Look>, shown: () -> Double): Boolean =
        letters(text).length in 1..2 && looks.filter { letters(it.text).isNotEmpty() }.distinctBy { it.of }.size == 1 &&
            (!ClassicViews.common(ClassicViews.key(ours(text))) || shown() < -2.5)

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
     * A row of the [page] was left out of its reading ([words], as in [lost]): it has a word — letters joined, as wide as
     * the tallest is high or more — and no word was read there.
     */
    fun rowLeft(words: List<IntArray>, page: SubtitlePage.Page): Boolean {
        val tall = page.tall
        val letters = page.patches.filter { it[4] * 20 >= tall * tall }
        return SubtitlePage.rowsOf(letters).any { r ->
            words.none { (it[1] + it[3]) / 2 in r[0]..r[1] } && letters.any { p ->
                val high = p[3] - p[1] + 1
                p[1] >= r[0] && p[3] <= r[1] && p[2] - p[0] + 1 >= tall && high * 10 in tall * 4..tall * 12 && p[4] * 4 >= tall * tall
            }
        }
    }

    /**
     * The reading kept: [page], or [again] (the page read a second time, alone) where the two views differed; [picture]
     * when the page read nothing or [lost] a part of the subtitle, or read only an end of the one word the picture has.
     */
    fun choose(page: String, picture: String, again: String?, lost: Boolean): String {
        val a = letters(page); val c = letters(again ?: "")
        val best = if (c.isEmpty() || c.length * 5 < a.length * 4) page else again!!
        val k = letters(best); val b = letters(picture)
        return if (k.isEmpty() || lost && b.length >= a.length + 3 || b.length > k.length && k.length <= 4 && k in b) picture else best
    }

    /**
     * Whether [other], a page of the same line made in another way (of another size, perhaps), drew nothing where [page] has
     * letters: shapes as high as its letters are, a word's or a part of one's, more than a bar.
     */
    fun lacks(other: SubtitlePage.Page, page: SubtitlePage.Page): Boolean {
        val tall = page.tall; val kx = other.w.toFloat() / page.w; val ky = other.h.toFloat() / page.h
        var missing = 0
        for (p in page.patches) {
            val high = p[3] - p[1] + 1
            if (p[4] * 20 < tall * tall || high * 10 !in tall * 3..tall * 22) continue
            var ink = 0
            for (y in maxOf(0, (p[1] * ky).toInt() - 1)..minOf(other.h - 1, (p[3] * ky).toInt() + 1)) for (x in maxOf(0, (p[0] * kx).toInt() - 1)..minOf(other.w - 1, (p[2] * kx).toInt() + 1))
                if ((other.argb[y * other.w + x] and 255) < 128) ink++
            if (ink * 5 < p[4] * kx * ky) missing += p[4]
        }
        return missing * 5 >= tall * tall
    }

    /** The letters that differ by their dots or their hamza alone, fewest first (a bare «ف» is read as «م»). */
    private val dotted = listOf("ىبتث", "ىبيث", "ىنت", "ىني", "حج", "حخ", "دذ", "رز", "سش", "صض", "طظ", "عغ", "مفق", "وفق", "اأ", "اإ", "اآ", "هة", "كگ")

    /** [y] is [x] with a dot, dots or a hamza more. */
    private fun more(x: Char, y: Char): Boolean = dotted.any { g -> val i = g.indexOf(x); val j = g.indexOf(y); i in 0 until j }

    /**
     * [page], read of letters whose outline is faint ([SubtitlePage.Page.faint]): such a page may have lost a letter or a
     * dot, and never has one too many. Where the [picture]'s reading has the same words with letters more, or with dots
     * more on them, those are taken from it; every letter the page has stays.
     */
    fun mended(page: String, picture: String): String {
        val a = Regex("\\S+").findAll(page).toList(); val b = Regex("\\S+").findAll(picture).toList()
        if (a.isEmpty() || b.isEmpty()) return page
        fun bare(w: String) = w.filter { it.isLetter() }
        val pairs = shared(a.map { bare(it.value) }, b.map { bare(it.value) }) + (a.size to b.size)
        val out = StringBuilder(); var at = 0; var i = 0; var j = 0
        for ((n, m) in pairs) {
            if (n > i && m > j) {
                val x = a.subList(i, n).joinToString("") { bare(it.value) }; val from = b[j].range.first; val until = b[m - 1].range.last + 1
                val y = picture.substring(from, until)
                filled(x, y)?.let { out.append(page, at, a[i].range.first).append(it); at = a[n - 1].range.last + 1 }
            }
            i = n + 1; j = m + 1
        }
        return out.append(page, at, page.length).toString()
    }

    /** [y] with the letters [x] where the two differ, when [x] has none that [y] has not, and is it but for a few or their dots; or null. */
    private fun filled(x: String, y: String): String? {
        val at = y.indices.filter { y[it].isLetter() }; val z = String(CharArray(at.size) { y[at[it]] })
        if (x.length > z.length || (z.length - x.length) * 5 > z.length * 2) return null
        // the cheapest way to lay x along z leaving letters of z out: the same letter 0, one with fewer dots 1, another 3
        val far = 1_000_000
        val c = Array(x.length + 1) { IntArray(z.length + 1) { far } }
        for (k in 0..z.length) c[x.length][k] = 0
        for (i in x.indices.reversed()) for (k in z.indices.reversed()) {
            val s = if (x[i] == z[k]) 0 else if (more(x[i], z[k])) 1 else 3
            c[i][k] = minOf(c[i + 1][k + 1] + s, c[i][k + 1])
        }
        if (c[0][0] > maxOf(3, x.length)) return null
        val out = StringBuilder(y); var i = 0; var k = 0; var gained = z.length > x.length
        while (i < x.length && k < z.length) {
            val s = if (x[i] == z[k]) 0 else if (more(x[i], z[k])) 1 else 3
            if (c[i][k] == c[i + 1][k + 1] + s) { if (s == 3) out.setCharAt(at[k], x[i]) else if (s == 1) gained = true; i++; k++ } else k++
        }
        return if (gained) out.toString() else null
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

    private const val STOPS = ".,،!؟?:؛…"
    private val WORD = Regex("\\S+")

    /**
     * [best] with the stops another of the readings of the same line has after a word and it has not: one look passes over a
     * comma, or a mark of exclamation at a line's end, that another sees. (Those before a word are not taken: a line's
     * first dots are as often a stroke of the scene.)
     */
    fun withStops(best: String, others: List<String>): String {
        fun letters(w: String) = w.filter { it.isLetterOrDigit() }
        /** The words of a reading, each with the stops after it, those that stand by themselves among them; and where it ends. */
        class W(val key: String, var stops: String, val end: Int)
        fun words(t: String): List<W> {
            val out = ArrayList<W>()
            for (l in WORD.findAll(t)) {
                val v = l.value; val key = letters(v)
                if (key.isEmpty()) { if (v.all { it in STOPS }) out.lastOrNull()?.let { it.stops += v }; continue }
                out.add(W(key, v.takeLastWhile { it in STOPS }, l.range.last + 1))
            }
            return out
        }
        val mine = words(best)
        if (mine.isEmpty()) return best
        val more = arrayOfNulls<String>(mine.size)
        for (o in others) {
            if (o.none { it in STOPS }) continue
            val theirs = words(o); val same = shared(mine.map { it.key }, theirs.map { it.key })
            for ((n, at) in same.withIndex()) {
                // the word after it is the same too, or there is none: dots are also what a reader makes of a word it could not read
                val (i, j) = at; val next = same.getOrNull(n + 1)
                if (if (next == null) i != mine.size - 1 || j != theirs.size - 1 else next.first != i + 1 || next.second != j + 1) continue
                val t = theirs[j].stops
                // (a full stop inside a line is seldom one: a spot of the scene)
                if (t.length < 3 && t.all { it == '.' } && best.substring(mine[i].end).trimStart(' ').let { it.isNotEmpty() && it[0] != '\n' }) continue
                if (mine[i].stops.isEmpty() && t.length > (more[i]?.length ?: 0) && best.getOrNull(mine[i].end - 1)?.let { it.isLetterOrDigit() || mark(it) } == true) more[i] = t
            }
        }
        if (more.all { it == null }) return best
        val out = StringBuilder(best)
        for (i in mine.indices.reversed()) more[i]?.let { out.insert(mine[i].end, it) }
        return out.toString()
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
