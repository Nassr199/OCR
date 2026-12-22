package com.abdulrahman.hardsubocr.core

/**
 * 3.0.51: reads the subtitle of a picture with a reader of text (Google Lens, Google Vision: [read], one request).
 *
 * One request shows it the subtitle's page — its letters alone, black on white ([SubtitlePage]) — above the picture they
 * come from, both enlarged. The same letters in both: read. Otherwise a page is read once more, alone, and one reading is
 * chosen.
 *
 * 3.0.52: the letters are told from the scene in two ways that know nothing of each other: by the networks ([eyes]), and by
 * the closed shapes drawn in the line's colours ([SubtitlePage.draw]). The second request shows the other way's page; and
 * what each page shows, letter by letter ([letters]), chooses among the readings and may put a letter of them right.
 */
class PageReader(
    private val views: ImageResampler,
    /** What a request reads its pictures with: how to put the words it gives in order is the reader's own ([LensProtocol.Result.readingText]). */
    private val read: suspend (PreparedImage) -> LensProtocol.Result,
    /** The diagnostic file's tag, and who else is told what each view read. */
    private val tag: String,
    private val looks: ((String) -> Unit)? = null,
    /** 3.0.52: the video's letters: what a page shows is kept there beside its reading, to judge it when all are read. */
    private val letters: VideoLetters? = null,
    private val eyes: LetterEyes? = null
) {
    /**
     * [text]: the reading. [sure]: two views read these letters, or the page did; otherwise it is the picture's alone.
     * [first], [again]: what the page read in the first request, and alone (null: no second one was needed).
     * [picture]: what was read of the picture, where it was shown.
     */
    class Reading(val text: String, val sure: Boolean, val first: String, val again: String?, val picture: LensProtocol.Result?)

    /** A page made of a picture, and the picture it lies over, of the same size; [byEyes]: made by the networks; [colour]: of most of its letters (r, g, b). */
    class Sheet(val page: SubtitlePage.Page, val picture: Pixels, val byEyes: Boolean, val colour: IntArray? = null)

    /** The picture as it came, no larger than a reader takes it: for a closer look at parts of it. */
    var original: PreparedImage? = null
        private set

    /** The picture enlarged, to be read alone, when [recognize] could make no page of it. */
    var enlarged: PreparedImage? = null
        private set

    /** The pages of [own] (its lines' colours known, [inks], or not), the one to read first first; and the picture enlarged. */
    fun sheets(own: Pixels, inks: List<IntArray>): Pair<List<Sheet>, Pixels> {
        // a line of a video comes cut and enlarged ([SubtitlePage.shown]); a picture alone is enlarged here, and stays whole:
        // what is found of its line, with nothing learned before it, may be another text
        var plain = own; var big = own; var of = inks
        if (of.isEmpty()) {
            val f = SubtitlePage.scale(own.w, own.h)
            plain = SubtitlePage.scaled(own, f); big = plain; of = SubtitlePage.inksIn(plain)
            val s = SubtitlePage.enough(own.w, own.h, SubtitlePage.scaled(of, 1 / f))
            if (s > f) { big = SubtitlePage.scaled(own, s); of = SubtitlePage.scaled(of, s / f) }
        }
        val shapes = runCatching { SubtitlePage.draw(big.argb, big.w, big.h, of) }.getOrNull()
            ?.let { Sheet(it, big, false, of.maxByOrNull { q -> (q[6] - q[4]) * q[3] }?.copyOf(3)) }
        val seen = eyes?.let { e ->
            runCatching {
                e.look(own, SubtitlePage.scaled(of, own.h.toFloat() / big.h), inks.isNotEmpty())?.let { q ->
                    val k = q.p.h.toFloat() / own.h
                    e.page(q, inks.map { intArrayOf(Math.round(it[5] * k), Math.round(it[7] * k)) })?.let { Sheet(it, q.p, true, q.inks.maxByOrNull { i -> i.n }?.letters) }
                }
            }.getOrNull()
        }
        return listOfNotNull(seen, shapes) to plain
    }

    /** What one request, or two, read of a page and of the picture under it; [h]: as high as each was, [up]: half the band between them. */
    class Both(val page: LensProtocol.Result, val picture: LensProtocol.Result, val h: Int, val up: Int)

    suspend fun both(s: Sheet, name: String): Both? {
        val page = s.page; val big = s.picture
        // both views in one request when they fit, each in its own otherwise
        if (page.h * 2 + SubtitlePage.GAP > maxOf(LensProtocol.MAX_DIMENSION, page.w)) return Both(
            read(views.jpeg(SubtitlePage.fitted(Pixels(page.argb, page.w, page.h)), 95, "$name [النص]") ?: return null),
            read(views.jpeg(SubtitlePage.fitted(big), 92, name) ?: return null), page.h, 0
        )
        val up = SubtitlePage.GAP / 2     // each part of the request takes half of the band between them
        val st = SubtitlePage.stack(page, big)
        val got = read(views.jpeg(SubtitlePage.fitted(st), 93, "$name [النص والصورة]") ?: return null)
        val mid = (page.h + up).toFloat() / st.h
        return Both(got.part(0f, mid), got.part(mid, 1f), page.h + up, up)
    }

    /** What one request reads of several pictures put one above another ([parts]), each by itself. */
    suspend fun together(parts: List<Pixels>, name: String): List<LensProtocol.Result>? {
        val w = parts.maxOf { it.w }; val h = parts.sumOf { it.h } + SubtitlePage.GAP * (parts.size - 1)
        val all = IntArray(w * h) { -1 }; var y = 0
        for (q in parts) { for (r in 0 until q.h) System.arraycopy(q.argb, r * q.w, all, (y + r) * w, q.w); y += q.h + SubtitlePage.GAP }
        val got = read(views.jpeg(SubtitlePage.fitted(Pixels(all, w, h)), 93, name) ?: return null)
        y = 0
        return parts.map { q -> got.part(y.toFloat() / h, (y + q.h).toFloat() / h, q.w.toFloat() / w).also { y += q.h + SubtitlePage.GAP } }
    }

    /** A page read by itself, without its tashkeel: a mark that is a stroke of the scene makes one letter of another. */
    suspend fun alone(page: SubtitlePage.Page, name: String, size: Float = 1f): String? {
        val p = SubtitlePage.scaled(SubtitlePage.fitted(Pixels(page.bare, page.w, page.h)), size)
        return views.jpeg(p, 95, "$name [النص وحده]")?.let { text(read(it), page, page.h) }
    }

    /** Null when the subtitle's letters cannot be told from the scene ([enlarged] is then the picture to read), or here. */
    suspend fun recognize(image: PreparedImage): Reading? {
        val own = runCatching { views.pixels(image) }.getOrNull() ?: return null
        original = if (maxOf(own.w, own.h) <= LensProtocol.MAX_DIMENSION) image else views.jpeg(SubtitlePage.fitted(own), 92, image.name)
        val (sheets, plain) = sheets(own, image.inks)
        if (sheets.isEmpty()) { enlarged = if (plain === own) original else views.jpeg(SubtitlePage.fitted(plain), 92, image.name); return null }
        val net = sheets.firstOrNull { it.byEyes }; val shapes = sheets.firstOrNull { !it.byEyes }
        val seen = letters?.let { l -> runCatching { l.see(net?.page, shapes?.page) }.getOrNull() }
        colour = image.inks.maxByOrNull { q -> (q[6] - q[4]) * q[3] }?.copyOf(3) ?: sheets[0].colour
        return if (net != null && shapes != null) byTwo(image.name, net, shapes, seen) else byOne(image.name, sheets[0], seen)
    }

    /** What the line's letters are drawn in: lines of one colour are lines of one font ([VideoLetters]). */
    private var colour: IntArray? = null

    /**
     * Both pages in one request, one above the other: made in two ways that know nothing of each other, they seldom show the
     * same wrong letter, and most lines need no more. Where they are read otherwise, the shapes' page is read alone; and
     * where that leaves a doubt, the networks' page above the picture.
     */
    private suspend fun byTwo(name: String, net: Sheet, shapes: Sheet, seen: VideoLetters.Seen?): Reading? {
        val n = net.page; val c = shapes.page
        val pair = together(listOf(Pixels(n.argb, n.w, n.h), Pixels(c.argb, c.w, c.h)), "$name [النص بطريقتين]") ?: return null
        val a = text(pair[0], n, n.h); val b = text(pair[1], c, c.h)
        val looks = arrayListOf(LetterCheck.Look(a, LetterCheck.Look.NET), LetterCheck.Look(b, LetterCheck.Look.SHAPES))
        val rowLeft = PageReading.rowLeft(pair[0].arabicWordBoxes(n.w, n.h), n) || PageReading.rowLeft(pair[1].arabicWordBoxes(c.w, c.h), c)
        if (PageReading.letters(a).isNotEmpty() && PageReading.same(a, b) && !rowLeft) {
            val text = PageReading.whole(b, listOf(a))
            if (seen != null) letters?.add(VideoLetters.Line(name, seen, looks, text, true, colour))
            return Reading(text, true, a, null, null)
        }
        val again = alone(c, name, if (rowLeft) SMALLER else 1f)
        if (again != null) looks.add(LetterCheck.Look(again, LetterCheck.Look.SHAPES))
        var best = choose(looks, seen)
        var picture: LensProtocol.Result? = null; var lost = false
        if (best == null || best.by < DOUBT || rowLeft) {
            val got = both(net, name)
            if (got != null) {
                picture = got.picture
                val p = got.picture.readingText(net.picture.w, got.h)
                looks.add(LetterCheck.Look(text(got.page, n, got.h), LetterCheck.Look.NET)); looks.add(LetterCheck.Look(p, LetterCheck.Look.PICTURE))
                best = choose(looks, seen)
                // a part of the line on neither page: the picture's reading has it
                val words = got.picture.arabicWordBoxes(net.picture.w, got.h).map { intArrayOf(it[0], it[1] - got.up, it[2], it[3] - got.up, it[4]) }
                val k = c.w.toFloat() / net.picture.w
                lost = PageReading.lost(words, n) && PageReading.lost(words.map { q -> IntArray(5) { if (it < 4) Math.round(q[it] * k) else q[it] } }, c) &&
                    PageReading.letters(p).length >= PageReading.letters(best?.look?.text ?: "").length + 3
                if (lost) best = LetterCheck.Choice(looks.last(), 0.0)
            }
        }
        val kept = best?.look ?: LetterCheck.Look("", LetterCheck.Look.PICTURE)
        val chosen = if (c.faint && kept.of == LetterCheck.Look.SHAPES && picture != null) PageReading.mended(kept.text, looks.last().text) else kept.text
        val text = PageReading.whole(chosen, looks.map { it.text })
        tell(name, looks, lost, c.faint, text)
        val sure = kept.of != LetterCheck.Look.PICTURE || looks.any { it.of != LetterCheck.Look.PICTURE && PageReading.same(it.text, text) }
        if (seen != null && !lost && PageReading.letters(text).isNotEmpty()) letters?.add(VideoLetters.Line(name, seen, looks, text, false, colour))
        return Reading(text, sure && PageReading.letters(text).isNotEmpty(), a, again, picture)
    }

    /** One page only: above the picture it comes from; and alone, where the two are not read the same. */
    private suspend fun byOne(name: String, sheet: Sheet, seen: VideoLetters.Seen?): Reading? {
        val page = sheet.page; val of = if (sheet.byEyes) LetterCheck.Look.NET else LetterCheck.Look.SHAPES
        val got = both(sheet, name) ?: return null
        val picturePart = got.picture; val h = got.h
        val a = text(got.page, page, h)
        val b = picturePart.readingText(sheet.picture.w, h)
        // a whole row of the page may stay unread beside another: at another size it is seen
        val rowLeft = PageReading.letters(a).isNotEmpty() && PageReading.rowLeft(got.page.arabicWordBoxes(page.w, h), page)
        if (PageReading.letters(a).isNotEmpty() && !rowLeft && PageReading.same(a, b)) {
            val text = PageReading.whole(a, listOf(b))
            if (seen != null) letters?.add(VideoLetters.Line(name, seen, listOf(LetterCheck.Look(a, of), LetterCheck.Look(b, LetterCheck.Look.PICTURE)), text, true, colour))
            return Reading(text, true, a, null, picturePart)
        }
        val again = alone(page, name, if (rowLeft) SMALLER else 1f)
        val words = picturePart.arabicWordBoxes(sheet.picture.w, h).map { intArrayOf(it[0], it[1] - got.up, it[2], it[3] - got.up, it[4]) }
        val lost = PageReading.lost(words, page)
        val chosen = PageReading.choose(a, b, again, lost)
        val looks = listOfNotNull(LetterCheck.Look(a, of), again?.let { LetterCheck.Look(it, of) }, LetterCheck.Look(b, LetterCheck.Look.PICTURE))
        val kept = PageReading.whole(if (page.faint) PageReading.mended(chosen, b) else chosen, looks.map { it.text })
        tell(name, looks, lost, page.faint, kept)
        val sure = PageReading.letters(kept).isNotEmpty() && (PageReading.same(kept, a) || again != null && PageReading.same(kept, again))
        if (seen != null && !lost && sure) letters?.add(VideoLetters.Line(name, seen, looks, kept, false, colour))
        return Reading(kept, sure, a, again, picturePart)
    }

    /** Without the reader network: what most looks read, the shapes' page first among equals. */
    private fun choose(looks: List<LetterCheck.Look>, seen: VideoLetters.Seen?): LetterCheck.Choice? =
        if (seen != null) letters?.choose(looks, seen) else LetterCheck(0L, "").choose(looks, null)

    private fun tell(name: String, looks: List<LetterCheck.Look>, lost: Boolean, faint: Boolean, kept: String) {
        val names = arrayOf("الصورة", "النص بالشكل", "النص باللون")
        val line = looks.joinToString(" | ") { "${names[it.of]} «${short(it.text)}»" } + (if (lost) " (ناقص)" else "") + (if (faint) " (إطار خافت)" else "") + " → «${short(kept)}»"
        DiagLog.i(tag, "$name views: $line")
        looks.let { this.looks?.invoke(line) }
    }

    fun text(r: LensProtocol.Result, page: SubtitlePage.Page, h: Int): String =
        ClassicViews.arabicForms(SubtitlePage.dashes(SubtitlePage.alefs(r, page, h), page, h).readingText(page.w, h))

    private fun short(t: String) = t.replace("\n", " ⏎ ").take(80)

    companion object {
        private const val SMALLER = 0.75f
        /** The readings' lead (natural logarithm) under which one more look is taken. */
        @JvmField var DOUBT = 10.0
    }
}

/**
 * 3.0.51: one reading of a subtitle from what was read of its page ([SubtitlePage]) and of its picture. The page is the
 * subtitle and nothing else, so its reading stands; the picture's is taken when the page lost a part of the line (letters
 * of another colour, or with no outline to close them in), or read nothing.
 */
object PageReading {
    /** [text] with what another reading of it saw and it has not: a dialogue's dashes, tashkeel. */
    fun whole(text: String, others: List<String>): String = withTashkeel(ClassicShape.restoreDashes(text, others), others)

    /** The letters of [t] alone: no spaces, marks or tashkeel, and the letters readers take for one another as one. */
    fun letters(t: String): String = ClassicViews.plain(ClassicViews.key(ClassicViews.arabicForms(ours(t)))).replace(" ", "")

    /** The lines of [t] that can be the subtitle's: a line with no Arabic letter is another text of the picture, and is not kept ([Cleaner]). */
    fun ours(t: String): String = if ('\n' !in t || !ArabicText.hasArabic(t)) t else t.split('\n').filter { ArabicText.hasArabic(it) }.joinToString("\n")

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
