package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit

/**
 * 3.0.51: reads the subtitle of a picture with a reader of text (Google Lens, Google Vision).
 *
 * It is shown the subtitle's page — its letters alone, black on white ([SubtitlePage]).
 *
 * 3.0.52: the letters are told from the scene in two ways that know nothing of each other: by the networks ([eyes]), and by
 * the closed shapes drawn in the line's colours ([SubtitlePage.draw]).
 *
 * 3.0.53: the app reads the line too, with a network of its own that sees the picture and both pages at once ([LetterCheck]).
 * The reader of text is shown both pages, with other lines' pages of the same kind in one request ([Sheaf]); where it reads
 * on both what the app's own reader sees, that is the line. Otherwise it is shown the picture and each page once more — with
 * its letters put upright, if they lean —, the app's reader looks at the line twice more, and the text for which all of it
 * speaks most is kept: one that was read, or one put together of what was.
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
     * [text]: the reading. [sure]: a page was read so; otherwise it is the picture's alone. [witnesses]: all that was read of
     * the line, where the first look was not enough: by whom or of what, and the text. [picture]: what was read of the
     * picture, where it was shown. [confidence]: the reader's own, of the first look (0: it gives none). [alone]: what the
     * app's reader sees plainly where no look read a letter ([text] is empty then): kept when nothing else reads the picture.
     */
    class Reading(val text: String, val sure: Boolean, val witnesses: List<Pair<String, String>>, val picture: LensProtocol.Result?, val confidence: Double, val alone: String = "")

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
     * them, and from which of how many; how much larger each is than the picture that came; its rows, cut out for the app's reader; the
     * colour of its letters; whether the closed shapes' page has nothing where the networks' has letters; whether the
     * video's engine [found] a line there, or it is a picture nobody knows; and how [tall] its letters are in that picture.
     */
    private class Made(val net: SubtitlePage.Page?, val shapes: SubtitlePage.Page?, val netBy: Float, val shapesBy: Float, val picture: Pixels, val pictureBy: Float, val pictureFrom: Int, val pictureOf: Int, val rows: ByteArray?, val colour: IntArray?, val shapesLack: Boolean, val found: Boolean, val tall: Int)

    private fun made(image: PreparedImage): Made? {
        val own = runCatching { views.pixels(image) }.getOrNull() ?: return null
        original = if (maxOf(own.w, own.h) <= LensProtocol.MAX_DIMENSION) image else views.jpeg(SubtitlePage.fitted(own), 92, image.name)
        val (sheets, plain) = sheets(own, image.inks, eyes, letters?.check)
        if (sheets.isEmpty()) { enlarged = if (plain === own) original else views.jpeg(SubtitlePage.fitted(plain), 92, image.name); return null }
        val net = sheets.firstOrNull { it.byEyes }; val shapes = sheets.firstOrNull { !it.byEyes }
        val cut = letters?.let { l -> runCatching { l.check.rows((net ?: shapes)!!.picture, net?.page, shapes?.page) }.getOrNull() }
        // the rows of the picture the pages' letters stand on, and as much again around them
        val big = plain; val by = big.w.toFloat() / own.w
        val rows = sheets.flatMap { s -> val k = big.h.toFloat() / s.page.h; s.page.patches.filter { it[4] * 20 >= s.page.tall * s.page.tall }.map { intArrayOf((it[1] * k).toInt(), (it[3] * k).toInt()) } }
        val m = sheets.maxOf { it.page.tall * big.h / it.page.h }
        val y0 = maxOf(0, (rows.minOfOrNull { it[0] } ?: 0) - m); val y1 = minOf(big.h, (rows.maxOfOrNull { it[1] } ?: big.h) + 1 + m)
        val part = if (y0 == 0 && y1 == big.h) big else Pixels(big.argb.copyOfRange(y0 * big.w, y1 * big.w), big.w, y1 - y0)
        val colour = image.inks.maxByOrNull { q -> (q[6] - q[4]) * q[3] }?.copyOf(3) ?: sheets[0].colour
        return Made(net?.page?.cropped(AROUND), shapes?.page?.cropped(AROUND), net?.let { it.page.w.toFloat() / own.w } ?: 1f, shapes?.let { it.page.w.toFloat() / own.w } ?: 1f, part, by, y0, big.h, cut, colour, net != null && shapes != null && PageReading.lacks(shapes.page, net.page), image.inks.isNotEmpty(), m)
    }

    /** Null when the subtitle's letters cannot be told from the scene ([enlarged] is then the picture to read), or here. */
    suspend fun recognize(image: PreparedImage): Reading? = sheaf.line { sheaf.making.withPermit { made(image) }?.let { read(it, image.name) } }

    private suspend fun read(m: Made, name: String): Reading {
        val n = m.net; val c = m.shapes
        val all = ArrayList<LetterCheck.Look>(); var picture: LensProtocol.Result? = null; var confidence = 0.0; var rowLeft = false
        // how far the subtitle's letters lean, asked for when the line is in doubt
        var lean = 0f
        /** Looks at pages and at the picture, each by itself, and what was read of each. */
        suspend fun look(of: List<Int>, alone: Set<Int> = emptySet()) {
            val strips = of.map { k -> Sheaf.Strip(SubtitlePage.fitted(when (k) {
                Sheaf.NET -> Pixels(n!!.argb, n.w, n.h); Sheaf.NET_BARE -> Pixels(n!!.bare, n.w, n.h)
                Sheaf.SHAPES -> Pixels(c!!.argb, c.w, c.h); Sheaf.SHAPES_BARE -> Pixels(c!!.bare, c.w, c.h)
                Sheaf.NET_UPRIGHT -> upright(Pixels(n!!.argb, n.w, n.h), lean); Sheaf.SHAPES_UPRIGHT -> upright(Pixels(c!!.bare, c.w, c.h), lean)
                else -> m.picture
            }), k, k in alone) }
            for ((k, r) in of.zip(sheaf.read(strips, name))) {
                if (all.isEmpty()) confidence = r.confidence
                if (k == Sheaf.PICTURE) { picture = r; all.add(LetterCheck.Look(r.readingText(m.picture.w, m.picture.h), k)); continue }
                if (k == Sheaf.NET_UPRIGHT || k == Sheaf.SHAPES_UPRIGHT) { all.add(LetterCheck.Look(ClassicViews.arabicForms(r.readingText(strips[of.indexOf(k)].p.w, strips[of.indexOf(k)].p.h)), k)); continue }
                val page = if (k == Sheaf.NET || k == Sheaf.NET_BARE) n!! else c!!
                all.add(LetterCheck.Look(text(r, page, page.h), k))
                if (PageReading.rowLeft(r.arabicWordBoxes(page.w, page.h), page)) rowLeft = true
            }
        }
        val check = letters?.check ?: NO_CHECK; val eye = ArrayList<ByteArray>()
        /** The app's own looks at the line's rows, beside Google's. */
        suspend fun own(of: IntRange): List<ByteArray> = if (m.rows == null) emptyList() else sheaf.making.withPermit { of.mapNotNull { k -> runCatching { check.see(m.rows, k) }.getOrNull() } }
        val two = n != null && c != null
        // the clearer page: the closed shapes' keeps a letter's edges, and the networks' keeps a word in another colour
        val clear = if (c != null && !m.shapesLack || n == null) Sheaf.SHAPES_BARE else Sheaf.NET
        coroutineScope {
            val its = async { own(0..0) }
            look(listOf(clear, if (!two) Sheaf.PICTURE else if (clear == Sheaf.NET) Sheaf.SHAPES_BARE else Sheaf.NET))
            eye.addAll(its.await())
        }
        var speech = check.speech(eye)
        val first = all[0].text; val seen = speech?.heard?.firstOrNull()?.let { check.lettersOf(it) }
        // settled: both pages read as the app's reader sees the line, «ى» or «ي» as each other; without it, as each other; of one page alone the picture may be read worse
        val same = PageReading.letters(first).isNotEmpty() && !rowLeft &&
            (if (seen != null) all.all { !two && it.of == Sheaf.PICTURE || check.lettersOf(it.text).let { y -> check.alike(seen, y) && y.contentEquals(check.lettersOf(first)) } } else PageReading.same(first, all[1].text) && PageReading.figures(first) == PageReading.figures(all[1].text))
        var lost = false
        if (!same) {
            // the picture, and each page once more: its letters put upright, if they lean, or its tashkeel on it or not; a page of which nothing was read, by itself
            lean = m.rows?.let { r -> RustNet.leans(r).getOrNull(speech?.main ?: 0) } ?: 0f
            val asked = all.map { it.of }.toSet(); val alone = HashSet<Int>(); val leans = Math.abs(lean) >= LEANS
            fun unread(vararg of: Int) = all.any { it.of in of } && all.none { it.of in of && PageReading.letters(it.text).isNotEmpty() }
            val more = LinkedHashSet<Int>()
            if (c != null) { more.add(Sheaf.SHAPES_BARE); if (leans) more.add(Sheaf.SHAPES_UPRIGHT) else if (c.bare !== c.argb) more.add(Sheaf.SHAPES); if (unread(Sheaf.SHAPES_BARE)) { more.add(Sheaf.SHAPES); alone.add(Sheaf.SHAPES) } }
            if (n != null) { more.add(Sheaf.NET); if (leans) more.add(Sheaf.NET_UPRIGHT) else if (n.bare !== n.argb) more.add(Sheaf.NET_BARE); if (unread(Sheaf.NET)) { more.add(Sheaf.NET_BARE); alone.add(Sheaf.NET_BARE) } }
            more.add(Sheaf.PICTURE); more.removeAll(asked)
            coroutineScope {
                val its = async { if (eye.isEmpty()) emptyList() else own(1 until LetterCheck.LOOKS) }
                if (more.isNotEmpty()) look(more.toList(), alone)
                eye.addAll(its.await())
            }
            speech = check.speech(eye)
            picture?.let { p ->
                // where the picture has words the pages drew nothing of
                val boxes = p.arabicWordBoxes(m.picture.w, m.picture.h)
                fun on(page: SubtitlePage.Page, by: Float, of: List<IntArray> = boxes) = of.map { q ->
                    fun x(v: Int) = Math.round(v / m.pictureBy * by) - page.x0
                    fun y(v: Int) = Math.round((v + m.pictureFrom) / m.pictureBy * by) - page.y0
                    intArrayOf(x(q[0]), y(q[1]), x(q[2]), y(q[3]), q[4])
                }
                lost = (n == null || PageReading.lost(on(n, m.netBy), n)) && (c == null || PageReading.lost(on(c, m.shapesBy), c))
                // 3.0.63: a reader makes words of a scene now and then: they are there where the first look sees letters
                if (lost) eyes?.let { e -> sheaf.making.withPermit { runCatching { e.first(m.picture, listOf(intArrayOf(0, 0, 0, m.tall))) }.getOrNull() } }?.let { f ->
                    val seen = boxes.filter { q -> eyes.lettered(f, q) >= LETTERED }
                    lost = (n == null || PageReading.lost(on(n, m.netBy, seen), n)) && (c == null || PageReading.lost(on(c, m.shapesBy, seen), c))
                }
            }
        }
        val got = if (same) LetterCheck.Verdict(first, SURE) else try { check.decide(all, speech) } catch (e: RuntimeException) { DiagLog.e(tag, "$name decide", e); LetterCheck.Verdict(first, 0.0) }
        val ofPicture = all.lastOrNull { it.of == Sheaf.PICTURE }?.text
        val less = lost && ofPicture != null && PageReading.letters(ofPicture).length >= PageReading.letters(got?.text ?: "").length + 3
        val chosen = when {
            less -> ofPicture!!
            // without the network's word: a page whose letters' outline is faint may have lost a dot, and never has one too many
            speech == null && c?.faint == true && got != null && ofPicture != null && all.any { (it.of == Sheaf.SHAPES || it.of == Sheaf.SHAPES_BARE) && it.text == got.text } -> PageReading.mended(got.text, ofPicture)
            else -> got?.text ?: ""
        }
        if (all.none { PageReading.letters(it.text).isNotEmpty() }) {
            // no look read a letter: the picture as it is may be read yet; and if not, what the app's reader sees, if it is plain
            val y = check.lettersOf(chosen); val plain = m.found && y.size >= 2 && speech != null && speech.score(y) / y.size > PLAIN
            val said = witnesses(all, speech); if (y.isNotEmpty()) tell(name, said, false, "")
            return Reading("", false, said, picture?.within(m.pictureFrom.toFloat() / m.pictureOf, (m.pictureFrom + m.picture.h).toFloat() / m.pictureOf), 0.0, if (plain) chosen else "")
        }
        // (the app's reader is here and sees no letter at all: the page does not show it)
        fun shown(): Double = if (letters == null) 0.0 else speech?.takeIf { it.heard.isNotEmpty() }?.let { s -> check.lettersOf(chosen).let { s.score(it) / (it.size + 2) } } ?: -9.0
        val text = if (!m.found && !same && PageReading.stroke(chosen, all, ::shown)) "" else PageReading.ended(PageReading.whole(chosen, all.map { it.text }), speech?.heard?.firstOrNull())
        val said = if (same) emptyList() else witnesses(all, speech)
        if (!same) tell(name, said, less, text)
        val any = PageReading.letters(text).isNotEmpty()
        if (eye.isNotEmpty() && any && !less) letters?.add(VideoLetters.Line(name, eye, all, text, got!!.by >= SURE, same, speech?.pure == true, m.colour))
        val sure = any && !less && (speech != null || all.any { it.of != Sheaf.PICTURE && PageReading.same(it.text, text) })
        val whole = picture?.within(m.pictureFrom.toFloat() / m.pictureOf, (m.pictureFrom + m.picture.h).toFloat() / m.pictureOf)
        return Reading(text, sure, said, whole, confidence)
    }

    /** All that was read of a line: by whom or of what, and the text. */
    private fun witnesses(looks: List<LetterCheck.Look>, speech: LetterCheck.Speech?): List<Pair<String, String>> =
        looks.map { SOURCES[it.of] to it.text } + listOfNotNull(speech?.let { "قارئ التطبيق" to (it.heard.firstOrNull() ?: "") })

    private fun tell(name: String, said: List<Pair<String, String>>, lost: Boolean, kept: String) {
        val line = said.joinToString(" | ") { (of, t) -> "$of «${short(t)}»" } + (if (lost) " (ناقص)" else "") + " → «${short(kept)}»"
        DiagLog.i(tag, "$name views: $line")
        this.looks?.invoke(line)
    }

    fun text(r: LensProtocol.Result, page: SubtitlePage.Page, h: Int): String =
        ClassicViews.arabicForms(SubtitlePage.cries(SubtitlePage.dashes(SubtitlePage.alefs(r, page, h), page, h), page, h).readingText(page.w, h))

    private fun short(t: String) = t.replace("\n", " ⏎ ").take(80)

    companion object {
        /** Letters that lean by less than this part of their height are upright. */
        private const val LEANS = 0.08f

        /** A page whose letters lean to the right at the top by [lean] of their height, put upright: its rows of pixels moved along, those over the middle to the left. */
        internal fun upright(p: Pixels, lean: Float): Pixels {
            val more = (Math.abs(lean) * p.h / 2).toInt() + 1; val w = p.w + 2 * more; val o = IntArray(w * p.h) { -1 }
            for (y in 0 until p.h) {
                val from = (p.h / 2 - y) * lean - more; val i0 = Math.floor(from.toDouble()).toInt(); val f = from - i0
                fun at(x: Int) = if (x in 0 until p.w) p.argb[y * p.w + x] and 255 else 255
                for (x in 0 until w) { val a = at(x + i0); val b = at(x + i0 + 1); if (a != 255 || b != 255) { val v = (a * (1 - f) + b * f + 0.5f).toInt(); o[y * w + x] = (255 shl 24) or (v shl 16) or (v shl 8) or v } }
            }
            return Pixels(o, w, p.h)
        }

        /** What each kind of look is of ([Sheaf]), as the log and the report name it. */
        private val SOURCES = arrayOf("النص بالشكل", "النص بالشكل بلا تشكيل", "النص باللون", "النص باللون بلا تشكيل", "الصورة", "النص بالشكل بعد تعديل ميله", "النص باللون بعد تعديل ميله")
        private val NO_CHECK = LetterCheck(0L, "ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىيپچڤگ0123456789٠١٢٣٤٥٦٧٨٩ .,،؛:؟!-\"()«»…~*/%L")
        /** The app's reader sees a text plainly: a letter of it costs no more than this (natural logarithm). */
        private const val PLAIN = -0.3
        /** A word that is there: this much of its box is letters to the first look ([LetterEyes.lettered]). */
        private const val LETTERED = 0.06f
        /** Nothing else comes near a text for which this much more speaks. */
        private const val SURE = 1.5
        /** How much of its page is kept around a line, in the height of its letters. */
        private const val AROUND = 0.75f

        /** The pages of [own] (its lines' colours known, [inks], or not), the networks' first; and the picture enlarged. [check]: the app's own reader, where it is here ([others]). */
        fun sheets(own: Pixels, inks: List<IntArray>, eyes: LetterEyes?, check: LetterCheck? = null): Pair<List<Sheet>, Pixels> {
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
            val first = if (inks.isEmpty()) null else eyes?.let { e -> runCatching { e.first(own, inks) }.getOrNull() }
            val seen = eyes?.let { e ->
                runCatching {
                    e.look(own, SubtitlePage.scaled(of, own.h.toFloat() / big.h), inks.isNotEmpty(), first)?.let { q ->
                        val k = q.p.h.toFloat() / own.h; colours = q.drawn
                        e.page(q, inks.map { intArrayOf(Math.round(it[5] * k), Math.round(it[7] * k)) })?.let { Sheet(it, q.p, true, q.inks.maxByOrNull { i -> i.n }?.letters) }
                    }
                }.getOrNull()
            }
            // letters the networks see and the closed shapes' page has not — a word in another colour —: drawn again in the colours the networks found
            if (seen != null && (shapes?.let { PageReading.lacks(it.page, seen.page) } != false))
                drawn(SubtitlePage.scaled(colours, big.h.toFloat() / own.h))?.let { again -> if (shapes == null || !PageReading.lacks(again.page, seen.page)) shapes = again }
            val all = if (eyes == null || check?.usable != true || seen == null && shapes == null) null else runCatching {
                // (a picture nobody knows is looked at again where its two pages differ alone)
                val tall = inks.maxOfOrNull { it[3] } ?: colours.maxOfOrNull { it[3] } ?: 0; val c = shapes
                val f = first ?: if (tall > 0 && seen != null && c != null && PageReading.lacks(c.page, seen.page)) eyes.first(own, colours) else null
                f?.let { others(own, inks, tall, eyes, it, check, seen, c) }
            }.getOrNull()
            return (all ?: listOfNotNull(seen, shapes)) to plain
        }

        /**
         * 3.0.63: the pages of a line ([net], [shapes]) with the subtitle's other lines on them. What another person says at the same time
         * is often drawn in another colour, or in another outline, and the video's engine knows it by its own line alone ([inks]): a row of
         * letters right over that line or right under it, about as large as its letters are, and set as it is — in the middle, or from
         * the same edge. (What stands elsewhere, a site's name in the corner, is none.) And a row that is on the networks' page, drawn
         * in an outline the closed shapes are not seen by. Each is looked at by itself, by its own two colours, and is the subtitle's
         * when the app's own reader reads it plainly, in Arabic. Null: there are none, and the pages stay as they are.
         */
        private fun others(own: Pixels, inks: List<IntArray>, tall: Int, eyes: LetterEyes, first: LetterEyes.First, check: LetterCheck, net: Sheet?, shapes: Sheet?): List<Sheet>? {
            val rows = eyes.rows(first, tall); if (rows.isEmpty()) return null
            val more = if (inks.isEmpty()) emptyList() else rows.filter { beside(it, inks, tall, own.w) }
            val bare = if (net == null || shapes == null) emptyList() else rows.filter { q -> q !in more && inkOn(net.page, q, own.w).let { n -> n * 10 >= tall * tall * 6 && inkOn(shapes.page, q, own.w) * 5 < n } }
            if (more.isEmpty() && bare.isEmpty()) return null
            val by = net?.let { it.picture.w.toFloat() / own.w } ?: eyes.scaleOf(own, tall.toFloat()); val big = net?.picture ?: LetterEyes.resized(own, by)
            var n = net?.page; var s = shapes?.page; var any = false; val k = shapes?.let { it.picture.w.toFloat() / own.w } ?: 1f
            for (q in more + bare) {
                val r = eyes.alone(q, first, big, by) ?: continue; val part = r.seen.p
                val page = eyes.page(r.seen, listOf(intArrayOf(Math.round(q[5] * by) - r.top, Math.round(q[7] * by) - r.top))) ?: continue
                // its closed shapes: letters and outline in shades of grey, whatever they are drawn in
                val from = shapes?.picture ?: own; val top = Math.round(r.top / by * k); val end = minOf(from.h, Math.round((r.top + part.h) / by * k)); if (end - top < 16) continue
                val grey = LetterEyes.grey(Pixels(from.argb.copyOfRange(top * from.w, end * from.w), from.w, end - top), r.ink)
                val at = SubtitlePage.scaled(listOf(q), k)[0]
                val closed = SubtitlePage.draw(grey.argb, grey.w, grey.h, listOf(intArrayOf(255, 255, 255, at[3], at[4], at[5] - top, at[6], at[7] - top)))?.takeIf { !PageReading.lacks(it, page) }
                val cut = check.rows(part, page, closed) ?: continue; val speech = check.speech(listOfNotNull(check.see(cut))) ?: continue
                val y = speech.heard.firstOrNull()?.let { check.lettersOf(it) } ?: continue
                if (y.size < 2 || speech.foreign > 0 || speech.strange > 0 || speech.score(y) / y.size < PLAIN) continue
                if (q in more) n = n?.let { SubtitlePage.joined(it, page, r.top) }
                s = s?.let { SubtitlePage.joined(it, closed ?: SubtitlePage.sized(page, k / by), top) }; any = true
            }
            return if (!any) null else listOfNotNull(n?.let { Sheet(it, net!!.picture, true, net.colour) }, s?.let { Sheet(it, shapes!!.picture, false, shapes.colour) })
        }

        /** Whether the row [q] stands beside the line the video's engine knows ([inks], its letters [tall] high) as another line of the subtitle does, in a picture [w] wide. */
        internal fun beside(q: IntArray, inks: List<IntArray>, tall: Int, w: Int): Boolean {
            if (inks.any { m -> (minOf(m[7], q[7]) - maxOf(m[5], q[5]) + 1) * 2 >= q[7] - q[5] + 1 }) return false
            if (inks.minOf { m -> maxOf(q[5] - m[7], m[5] - q[7]) } * 10 > tall * 18) return false
            val left = inks.minOf { it[4] }; val right = inks.maxOf { it[6] }
            // from the middle, the line's or the picture's; and from the edge
            val off = minOf(Math.abs(q[4] + q[6] - left - right), Math.abs(q[4] + q[6] + 1 - w)) / 2f; val edge = minOf(Math.abs(q[4] - left), Math.abs(q[6] - right))
            return off <= maxOf(1.5f * tall, w * 0.06f) || edge * 2 <= tall
        }

        /** How much is drawn on the rows of [q] on a page, in the pixels of the picture that came, [w] wide. */
        private fun inkOn(p: SubtitlePage.Page, q: IntArray, w: Int): Float {
            val k = p.w.toFloat() / w; var n = 0
            for (y in maxOf(0, Math.round(q[5] * k))..minOf(p.h - 1, Math.round(q[7] * k))) for (x in 0 until p.w) if ((p.argb[y * p.w + x] and 255) < 128) n++
            return n / (k * k)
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

    /** The figures of [t], in the order they are written. */
    fun figures(t: String): String = ours(t).filter { it.isDigit() }.map { Character.getNumericValue(it) }.joinToString("")

    /** Two readings of the same words. */
    fun same(a: String, b: String): Boolean = letters(a) == letters(b)

    /**
     * [text] is what a reader makes of a stroke of the scene («ات», «ان»), not a subtitle: two letters at the most, which its
     * rows do not show ([shown]: a letter's share of what the app's reader says of it), read of the pages alone and not of the
     * picture; or no common word, which one of the three alone had, in whatever way it was looked at.
     */
    fun stroke(text: String, looks: List<LetterCheck.Look>, shown: () -> Double): Boolean {
        if (letters(text).length !in 1..2) return false
        val of = looks.filter { letters(it.text).isNotEmpty() }.map { if (it.of == Sheaf.PICTURE) 2 else if (it.of == Sheaf.NET || it.of == Sheaf.NET_BARE || it.of == Sheaf.NET_UPRIGHT) 0 else 1 }.toSet()
        return of.size == 1 && !ClassicViews.common(ClassicViews.key(ours(text))) || (of.size == 1 || 2 !in of) && shown() < -2.0
    }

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

    /**
     * [text] with the mark its line ends with as the app's reader has [seen] it: a reader of text now and then writes «:» or
     * «؟» for «!», and «.» for «؟». Only one such mark for another: what the app's reader makes of other stops is no measure.
     */
    fun ended(text: String, seen: String?): String {
        fun last(t: String): Int { val i = t.indexOfLast { !it.isWhitespace() }; return if (i > 0 && t[i] in "!؟?:." && t[i - 1] !in STOPS) i else -1 }
        val i = last(text); val j = last(seen ?: ""); if (i < 0 || j < 0) return text
        val c = if (seen!![j] == '?') '؟' else seen[j]
        return if ((c == '!' || c == '؟') && c != text[i] && !(c == '؟' && text[i] == '?')) text.substring(0, i) + c + text.substring(i + 1) else text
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
