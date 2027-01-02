package com.abdulrahman.hardsubocr.core

/**
 * 3.0.63: how a film's subtitles are drawn, told from some of its frames before it is gone through. The letters engine finds light
 * letters in a dark outline; a song in magenta with a yellow outline, or pink letters in a thin brown one, it finds in part or not at
 * all. The first of the app's networks finds letters in whatever colours ([LetterEyes.texts]). So on each of those frames what the
 * engine finds is set beside what the network sees ([ColourLook]); and where it falls short of Arabic lines, the film is followed by
 * their own two colours as well ([ColourView]): all of it, when they are the dialogue's, or the time around them, when they are others'.
 *
 * Where the engine finds them all, as it does in most films, nothing is added, and the lines are what they always were.
 */
object FilmColours {
    /**
     * A row of letters on one of the frames: when, how it is drawn, how high its letters are and its box; how much of them the engine
     * [found], and how much by their own colours ([seen]); [text]: what the app's reader reads there, plainly and in Arabic — asked only where the engine falls short.
     */
    class Row(val us: Long, val letters: IntArray, val outline: IntArray, val tall: Int, val box: IntArray, val found: Float, val seen: Float, val text: String? = null) {
        val short get() = found < SHORT && seen >= found + MORE
        /**
         * Letters darker than their outline, which these colours do show: what the engine finds there is the outline, light in a dark scene,
         * and it is there no more where the scene is as light.
         */
        val inLight get() = ColourView.inLight(letters, outline) && seen >= SHORT
    }

    /** Colours to follow a film by, over the times [spans] (from, until), in order. */
    class Other(val view: ColourView, val spans: List<LongArray>)
    /** [dialogue]: the dialogue's own colours, where it needs them (null: it does not); [others]: those of other lines; [letters]: the colour of the dialogue's letters, if it was seen. */
    class Told(val dialogue: ColourView?, val others: List<Other>, val letters: IntArray? = null) { val nothing get() = dialogue == null && others.isEmpty() }

    private class Look(first: Row) { val of = arrayListOf(first); val letters = first.letters; val outline = first.outline
        fun takes(r: Row) = near(letters, r.letters, SAME) && near(outline, r.outline, LIKE)
        fun middle(k: (Row) -> IntArray) = IntArray(3) { c -> of.map { k(it)[c] }.sorted().let { it[it.size / 2] } }
        /** Its Arabic lines the engine falls short of. */
        val short get() = of.filter { it.short && it.text != null } }
    private fun near(a: IntArray, b: IntArray, by: Int) = (0..2).all { Math.abs(a[it] - b[it]) < by }

    /** What the [rows] of the frames looked at, of an area [w] pixels wide, tell of the film. */
    fun told(rows: List<Row>, w: Int): Told {
        // what stands in one place while the film goes on is a logo, a site's name
        val near = maxOf(3, w / 200)
        fun there(a: Row, b: Row) = Math.abs(a.box[1] - b.box[1]) <= near && Math.abs(a.box[3] - b.box[3]) <= near && (Math.abs(a.box[0] - b.box[0]) <= near && Math.abs(a.box[2] - b.box[2]) <= 3 * near || Math.abs(a.box[2] - b.box[2]) <= near && Math.abs(a.box[0] - b.box[0]) <= 3 * near)
        // (lines of the same width are set in the same place too: they are drawn otherwise, or say something else)
        fun one(a: Row, b: Row) = there(a, b) && near(a.letters, b.letters, LIKE) && (a.text == null || b.text == null || OtherLines.alike(a.text, b.text))
        val moving = rows.filter { r -> val same = rows.filter { one(r, it) }; same.size < STAND || same.maxOf { it.us } - same.minOf { it.us } < STANDS_US || same.size * STANDS_US < same.maxOf { it.us } - same.minOf { it.us } }
        // (a subtitle's rows are set in the middle, or, all of them, from one edge; what else is written on a picture stands anywhere)
        fun middle(r: Row) = Math.abs(r.box[0] + r.box[2] + 1 - w) <= 2 * maxOf(1.5f * r.tall, w * 0.06f)
        val centred = moving.count { middle(it) } * 10 >= moving.size * 4
        val looks = ArrayList<Look>()
        for (r in moving) if (!centred || middle(r)) { val l = looks.firstOrNull { it.takes(r) }; if (l != null) l.of.add(r) else looks.add(Look(r)) }
        val main = looks.maxByOrNull { it.of.size } ?: return Told(null, emptyList())
        fun view(l: Look) = ColourView(l.middle { it.letters }, l.middle { it.outline })
        val dialogue = if (main.of.size >= MAIN && main.short.size >= 2 && main.short.size * 100 >= main.of.size * 3) view(main) else null
        val others = looks.filter { it !== main || main.of.size < MAIN }.mapNotNull { l ->
            // (a song's, told by several of its lines; a sign of the scene says the same all along)
            val s = l.short + l.of.filter { it.inLight && !it.short && it.text != null }.takeIf { a -> a.map { it.text }.distinct().size >= SONG }.orEmpty()
            if (s.isEmpty() || s.size == 1 && letters(s[0].text!!) < ALONE) return@mapNotNull null
            val spans = ArrayList<LongArray>()
            for (r in s.sortedBy { it.us }) { val a = maxOf(0L, r.us - AROUND_US); val b = r.us + AROUND_US; val last = spans.lastOrNull(); if (last != null && a <= last[1]) last[1] = b else spans.add(longArrayOf(a, b)) }
            s.size to Other(view(l), spans)
        }.sortedByDescending { it.first }.take(MOST).map { it.second }
        return Told(dialogue, others, if (main.of.size >= MAIN) main.middle { it.letters } else null)
    }
    private fun letters(t: String) = t.count { ClassicViews.isArabicLetter(it) }

    /** How often a film [durationUs] long is looked at: a short one so often that its lines can be told from the rest of it. */
    fun every(durationUs: Long): Long = maxOf(1_000_000L, minOf(EVERY_US, durationUs / LEAST), durationUs / FRAMES)

    private const val SHORT = 0.85f; private const val MORE = 0.1f         // the engine falls short of a row: less of its letters than this, and so much more of them by its own colours
    private const val SAME = 45; private const val LIKE = 75               // two rows drawn alike: their letters' colours this near, their outlines'
    private const val MAIN = 8                                             // the dialogue's look: so many rows of it at least
    private const val SONG = 3                                             // lines of a song in letters darker than their outline: so many that say something else
    private const val ALONE = 5                                            // a line seen once is one with so many letters
    private const val MOST = 4                                             // no more colours than these beside the dialogue's
    private const val AROUND_US = 60_000_000L
    private const val STAND = 4; private const val STANDS_US = 45_000_000L // a logo: seen in one place so many times, so far apart, and once in that time at least
    private const val EVERY_US = 8_000_000L; private const val FRAMES = 180; private const val LEAST = 24
}

/** 3.0.63: looks at a film's frames for [FilmColours]: of one area, [w]×[h], by the networks. Any thread. */
class ColourLook(private val eyes: LetterEyes, private val check: LetterCheck, private val w: Int, private val h: Int) {
    /** The rows of letters of the frame [argb] shown at [us]; [mask]: what the engine finds in it (-1: no letter); [by]: what it finds in it seen by other colours. */
    fun rows(us: Long, argb: IntArray, mask: IntArray?, by: (ColourView) -> IntArray?): List<FilmColours.Row> {
        val own = Pixels(argb, w, h); val first = eyes.first(own) ?: return emptyList()
        return eyes.texts(first).map { t ->
            val found = part(t, first, mask); val view = ColourView(t.letters, t.outline); val seen = if (found >= PLENTY) 1f else part(t, first, by(view))
            val r = FilmColours.Row(us, t.letters, t.outline, t.tall, t.box, found, seen)
            if (!r.short && !r.inLight) r else FilmColours.Row(us, t.letters, t.outline, t.tall, t.box, found, seen, read(own, t))
        }
    }

    /** How much of the letters the first look sees in a row is on [mask], or right beside it. */
    private fun part(t: LetterEyes.Text, first: LetterEyes.First, mask: IntArray?): Float {
        if (mask == null) return 0f
        var n = 0; var hit = 0; val s = first.p
        for (y in maxOf(0, t.box[1])..minOf(h - 1, t.box[3])) for (x in maxOf(0, t.box[0])..minOf(w - 1, t.box[2])) {
            if (!t.on[minOf(s.h - 1, (y * first.by).toInt()) * s.w + minOf(s.w - 1, (x * first.by).toInt())]) continue
            n++; var on = false
            for (dy in -1..1) for (dx in -1..1) { val a = x + dx; val b = y + dy; if (a in 0 until w && b in 0 until h && mask[b * w + a] != -1) on = true }
            if (on) hit++
        }
        return if (n == 0) 0f else hit.toFloat() / n
    }

    /** What the app's reader reads in a row, by itself: Arabic, plainly; or null. */
    private fun read(own: Pixels, t: LetterEyes.Text): String? = eyes.read(own, t, check)?.takeIf { it.arabic && it.foreign == 0 && it.strange == 0 && it.score > PLAIN }?.text

    private companion object { const val PLENTY = 0.95f; const val PLAIN = -0.35 }
}
