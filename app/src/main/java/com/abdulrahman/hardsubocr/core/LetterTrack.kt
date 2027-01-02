package com.abdulrahman.hardsubocr.core

/**
 * 3.0.21: the subtitle followed by its own letters, frame by frame; 3.0.23: each place on the screen on its own.
 *
 * The edge detector (2.1) judges a subtitle by an edge mask in which, on an anime episode, about half the
 * pixels are the drawing behind it: whenever the drawing moved, half its mask "left" and half "came", and it
 * cut a new piece — 1737 pieces on a 24-minute episode, 859 of them with no subtitle letters at all.
 *
 * Here nothing but letters decides: light shapes inside a dark outline or box ([ClassicViews.letters]), drawn
 * with a pen (thin, thick only where strokes meet), in lines of text of one colour, each measured by its own
 * tallest letter. Lines of one colour, one font size and one alignment less than a line apart, both in a box or
 * both not, are one place (the lines of a subtitle). Every line holds only its own letters, so a credit fading
 * beside a subtitle, legs walking behind it or a shape of the scene in its place no longer cut it, hide it or
 * delay it (a live-action series: «أبي» in its black box under fading Turkish credits came out in six pieces):
 * - letters no open line holds wait as a line may: it goes on while most of what it kept is still on screen,
 *   in place and in colour, keeping only what every frame showed; after [CONFIRM_US] (200 ms: 5 frames at
 *   24 fps, 12 at 60 — text that scrolls, or a shape of a moving scene, never stays that long) it begins, at
 *   the first of those frames;
 * - a line goes on while most of its letters are on screen, in place (±1 px) and in colour (a fade drifts
 *   slowly, so the colour is the last frame's), whatever the scene does; what it took for letters and left
 *   with the scene, with nothing new where it was, falls out of it, as long as a line of letters is left;
 * - it ends at the first of [END_US] (80 ms) without them, or without a line of a two-line subtitle; the same
 *   letters back within [bridgeUs] are the same line; a line added beside it or under it is a line of its own.
 * Each line comes out once, from the frame that shows its letters best and least of anything else, with
 * everything outside its place and every other line blacked out: what is read is that line only.
 */
class LetterTrack(
    private val w: Int, private val h: Int, private val bridgeUs: Long = 440_000L, private val frameUs: Long = 41_708L,
    /** 3.0.61: the shorter side of the film's picture, in the area's pixels ([ClassicViews.sizeIn]); 0: not known. */
    side: Int = 0
) {
    /** How high the area is by which a letter's strokes are judged ([stroke]). */
    private val usual = ClassicViews.sizeIn(w, h, side).band

    /** Frames of the same letters that begin a line: [CONFIRM_US] of them, [CONFIRM] at least. */
    private val confirmN = maxOf(CONFIRM, Math.round(CONFIRM_US.toDouble() / frameUs.coerceAtLeast(1)).toInt())
    /** Frames without its letters that end a line: [END_US] of them, [END_RUN] at least. */
    private val endN = maxOf(END_RUN, Math.round(END_US.toDouble() / frameUs.coerceAtLeast(1)).toInt())

    /**
     * 3.0.24: what comes out: a stretch of time in which the same lines are on screen, and its picture — the
     * whole area, as chosen (nothing cut or blacked out in it). Stretches never overlap; [box] covers its lines.
     */
    class Line(
        /** The first frame that shows it, and the first after it that does not. */
        val startUs: Long, val endUs: Long, val argb: IntArray, val ink: Int, val box: IntArray,
        /** 3.0.51: the frame its picture is. */
        val shotUs: Long = startUs,
        /** 3.0.51: the frame before [startUs] and the last that shows it: what lies between them and it is not known. */
        val beforeUs: Long = startUs, val lastUs: Long = endUs,
        /** 3.0.51: its frames laid over one another ([Blend]), to be read; null when not asked for ([blendOn]) or too few. */
        val blend: IntArray? = null,
        /** 3.0.51: how each of its lines is drawn: its letters' colour (r, g, b), the height of its tallest and its box. */
        val inks: List<IntArray> = emptyList(),
        /** 3.0.60: the boxes of what stands on the picture beside its lines ([Standing]): a logo, to be left out of what is read. */
        val marks: List<IntArray> = emptyList(),
        /** 3.0.61: whether a line of the subtitles' own look is on it, on their rows. If not, it is other text — a credit, a site's name, a sign —, a shape taken for text, or that look is not known. */
        val own: Boolean = true,
        /** 3.0.61: ...and that line stands at one side of the picture, beside where all the others are aligned: a sign in white letters may be drawn just so. */
        val aside: Boolean = false,
        /** 3.0.61: no line of that look, or it is not known yet, but text that stands where the subtitles' lines do, aligned as they are: it may well be one, in another colour. */
        val placed: Boolean = false,
        /** 3.0.61: a line of that look away from the subtitles' rows, in an area higher than their usual one: a second speaker's, a song's. It comes by itself, and its time may be another line's too. */
        val away: Boolean = false,
        /** 3.0.61: the letters of each text on its picture (pixels of the area), for who can read them. */
        val letters: List<List<IntArray>> = emptyList(),
        /**
         * 3.0.61: in an area higher than the subtitles' usual one, the rows that are this line's to be read by, the first and the last: as many as
         * are usual, where they are; for text away from them, its own and those right over and under it. Other text on the picture is not of it. Null: all.
         */
        val rows: IntArray? = null,
        /** 3.0.63: where the film is followed as another view shows it ([ColourView]), and [argb] is of that: the frame as it came. */
        val came: IntArray? = null
    ) {
        /** The same line with its pictures as they are given: while it waits they may be put away ([DialogueOnly]). */
        internal fun with(argb: IntArray, blend: IntArray?, came: IntArray? = null) =
            Line(startUs, endUs, argb, ink, box, shotUs, beforeUs, lastUs, blend, inks, marks, own, aside, placed, away, letters, rows, came)
        /** 3.0.63: the same line, there from where [from] begins until [to] ends: they are it too ([OtherLines]). */
        internal fun lasting(from: Line, to: Line) = Line(from.startUs, to.endUs, argb, ink, box, shotUs, from.beforeUs, to.lastUs, blend, inks, marks, own, aside, placed, away, letters, rows, came)
    }

    /** 3.0.51: whether lines come with their frames laid over one another ([Line.blend]). */
    var blendOn = false

    /** 3.0.64: it follows one colour's lines, in the film as that colour shows it ([ColourView.picture]): their letters are of this light, all of them; -1: no such thing is known. */
    var light = -1
    /** How much of the ink of letters of [traits] is of that light and even, in tenths. */
    private fun ofLight(traits: List<IntArray>): Int { var all = 0; var of = 0; for (x in traits) { all += x[T_INK]; if (Math.abs(x[0] - light) <= LOOK_NEAR && x[T_STD] <= TEXT_FLAT) of += x[T_INK] }; return of * 10 / maxOf(1, all) }

    /**
     * 3.0.51: a further region of the video: a second character's few lines, and the scene behind them all the time. Until
     * the look of its lines is known, only what is text by itself ([textItself]) is a line there.
     */
    var fewLines = false

    /**
     * 3.0.60: with dark lines looked for as well, an area has two trackers, each shown every frame in its turn: this one's
     * light letters, or ([dark]) the dark ones, which are the light ones of the picture's negative ([Negative]). Each follows
     * its own and learns its own look; what is only the edge of the [other]'s letters — the dark outline of light ones, the
     * light outline of dark ones, the scene seen through a letter's loop — is no line of either ([edge]). A film has its lines
     * in the one or in the other: where one tracker is sure of its lines' look, the other gives only what is plainly a line
     * beside them ([few]) — so light lines come out the same whether dark ones are looked for or not.
     */
    var other: LetterTrack? = null
    var dark = false
    /** How its lines are drawn, once that is known beyond doubt (null: not yet): r, g, b as they are on the picture, the height of the tallest letters, 1 when [dark]. */
    fun drawn(): List<IntArray>? = looks.filter { it.sure && !it.fades }.takeIf { it.isNotEmpty() }?.map { l -> if (dark) intArrayOf(255 - l.r, 255 - l.g, 255 - l.b, l.tall, 1) else intArrayOf(l.r, l.g, l.b, l.tall, 0) }
    /** Whether the look of its lines is known beyond doubt. */
    private val sure get() = looks.any { it.sure }

    /**
     * 3.0.51: the frames of a stretch laid over one another, a frame every [BLEND_US]: its letters stay as they are, and
     * cleaner (the video's coding noise evens out), while the scene that moves behind them fades into an even ground.
     */
    private inner class Blend {
        private var rb = IntArray(w * h)   // the sums of red and of blue, 16 bits each: 255 frames at most
        private var gg = IntArray(w * h)
        private var mean: IntArray? = null // ...or, once [seal]ed, what they come to
        private var away: Packed? = null   // ...or that, put away
        var n = 0

        fun add(argb: IntArray) {
            if (n >= 255) return
            open()
            val a = rb; val b = gg
            for (i in 0 until w * h) { val c = argb[i]; a[i] += c and 0xFF00FF; b[i] += (c ushr 8) and 0xFF }
            n++
        }

        /** Takes the frames of [o] in as well. */
        fun take(o: Blend) {
            if (o === this || o.n == 0) return
            if (n + o.n > 255) return
            open(); o.open()
            for (i in 0 until w * h) { rb[i] += o.rb[i]; gg[i] += o.gg[i] }
            n += o.n
        }

        /** The mean alone is kept (half the memory), while the stretch waits to be judged. */
        fun seal() {
            if (mean == null && away == null && n > 0) { mean = picture(); rb = NONE; gg = NONE }
            if (large) mean?.let { m -> Packed.of(m, w)?.let { away = it; mean = null } }
        }

        private fun open() {
            val m = mean ?: away?.open() ?: return
            rb = IntArray(w * h) { (m[it] and 0xFF00FF) * n }; gg = IntArray(w * h) { ((m[it] ushr 8) and 0xFF) * n }
            mean = null; away = null
        }

        fun picture(): IntArray {
            mean?.let { return it }
            away?.let { return it.open() }
            val k = n.coerceAtLeast(1); val half = k / 2
            return IntArray(w * h) { i ->
                val c = rb[i]
                (0xFF shl 24) or ((((c ushr 16) + half) / k) shl 16) or (((gg[i] + half) / k) shl 8) or (((c and 0xFFFF) + half) / k)
            }
        }
    }
    /** 3.0.61: whether the area is so large that its pictures are put away while they wait ([Packed]). */
    private val large = isLarge(w, h)

    /** The picture of a stretch: a frame, as it was followed; and (3.0.63) as it came, where that is another ([Line.came]). */
    private inner class Shot(private var raw: IntArray?, private var own: IntArray? = null) {
        private var away: Packed? = null; private var ownAway: Packed? = null
        val argb: IntArray get() = raw ?: away!!.open().also { raw = it; away = null }
        val came: IntArray? get() = own ?: ownAway?.open()?.also { own = it; ownAway = null }
        fun putAway() { raw?.let { r -> Packed.of(r, w)?.let { away = it; raw = null } }; own?.let { r -> Packed.of(r, w)?.let { ownAway = it; own = null } } }
    }
    private val blendN = Math.round(BLEND_US.toDouble() / frameUs.coerceAtLeast(1)).toInt().coerceAtLeast(1)
    private var sinceBlend = 0

    /** One frame: its pixels and its letter pixels (any letter, for identity). */
    private class Frame(val us: Long, val argb: IntArray, mask: IntArray, made: LongArray? = null) {
        /** Only while it is the frame looked at ([over]). */
        var mask = mask; private set
        /** 3.0.61: where it has letters, a bit a pixel: what a line keeps of the frame it began in ([Group.keepLetters]). */
        val bits: LongArray by lazy(LazyThreadSafetyMode.NONE) { made ?: bitsOf(this.mask) }
        /** Another frame is looked at now: of its letters nothing but [bits] is asked any more. */
        fun over() { bits; mask = NONE }
        /** Its time alone. */
        fun bare() = Frame(us, NONE, NONE)
    }

    /** The letters of one place on the screen (a subtitle of one or more lines, or a sign) as a frame showed them. */
    private inner class Group(f: Frame, val patches: List<IntArray>) {
        var f = f; private set
        // 3.0.61: once a line is followed by them: its letters' colours, patch by patch, and where that frame had letters
        private var own: List<IntArray>? = null
        private var bits: LongArray? = null

        /**
         * 3.0.61: the frame these letters were seen in is let go, and what is asked of it later kept: a line may be on screen for long,
         * and the many shapes of a large area begin in as many frames, each of the area's size.
         */
        fun keepLetters(): Group {
            if (own == null && patches.isNotEmpty()) { own = patches.map { p -> IntArray(p.size) { f.argb[p[it]] } }; bits = f.bits; f = f.bare() }
            return this
        }
        /** Its letters' colours in their places: its frame's, or once that is let go, [paint] with them put in: until another's are. */
        fun argb(): IntArray {
            val c = own ?: return f.argb
            for ((k, p) in patches.withIndex()) { val q = c[k]; for (j in p.indices) paint[p[j]] = q[j] }
            return paint
        }
        /** The colours of its patch [k], pixel by pixel. */
        fun colours(k: Int): IntArray = own?.get(k) ?: patches[k].let { p -> IntArray(p.size) { f.argb[p[it]] } }
        /** Whether patch [p], in the colours [col], lies on letters of its frame ([on]), seen now in the colours [now]. */
        fun explains(p: IntArray, col: IntArray, now: IntArray): Boolean = bits?.let { on(p, col, it, now) } ?: on(p, col, f, now)
        val ink = patches.sumOf { it.size }
        val box: IntArray = boxOf(patches)
        val bands: List<IntArray> // y0, y1, ink, patches: its lines of text
        init {
            val rows = IntArray(h)
            for (p in patches) for (i in p) rows[i / w]++
            val b = ArrayList<IntArray>()
            var y = 0
            while (y < h) {
                if (rows[y] == 0) { y++; continue }
                var e = y; var sum = 0; var gap = 0; var k = y
                while (k < h && gap <= 3) { if (rows[k] > 0) { e = k; gap = 0 } else gap++; sum += rows[k]; k++ }
                val n = patches.count { p -> val py = p[0] / w; py >= y && py <= e }
                b.add(intArrayOf(y, e, sum, n)); y = e + 1
            }
            bands = b
        }
        /** Ink of its letters that [o] still shows in place and in the colour [ref] showed them, per band, then in all. */
        fun keptIn(o: Frame, ref: Frame): IntArray {
            val per = IntArray(bands.size + 1)
            for (p in patches) {
                if (!on(p, ref.argb, o)) continue
                per[bands.size] += p.size
                val y = p[0] / w
                val bi = bands.indexOfFirst { y >= it[0] && y <= it[1] }
                if (bi >= 0) per[bi] += p.size
            }
            return per
        }
        fun kept(o: Frame, ref: Frame): List<IntArray> = patches.filter { on(it, ref.argb, o) }
        /** Some of its patches. */
        fun only(ps: List<IntArray>): Group {
            val g = Group(f, ps); val c = own ?: return g
            val at = java.util.IdentityHashMap<IntArray, IntArray>(patches.size * 2); for ((k, p) in patches.withIndex()) at[p] = c[k]
            g.own = ps.map { at[it]!! }; g.bits = bits
            return g
        }
    }

    private inner class Track(var anchor: Group, val startUs: Long, var last: Frame) {
        var endUs = startUs
        var lost = 0
        var lostAt = 0L
        var born = 0L
        var ramp = FloatArray(0)   // contrast of its letters in the frames before it began, share of its own
        var fade = false           // it did not come at once: faded in (a credit) or was there already (letters regrouped)
        var faded = false          // it faded in
        var kind = 0               // how it came: 0 at once, 1 there already, 2 faded in ([fadedIn])
        var inner = false          // inside the box of a line on screen when it began
        var off = false            // away from the subtitles' alignment: not a subtitle line
        var shown = true           // may make a picture when alone: on the alignment, or a part of a line (below)
        var learned = false
        // 3.0.35: where it was last seen, its letters' inner pixels then the outline right around them ([still]
        // of them inner), and their luminance there ([present])
        var still: IntArray? = null
        var stillN = 0
        var stillLum: IntArray? = null
        var stillCame: IntArray? = null   // ...and as the film itself has them, where another view is followed
        var row: IntArray? = null  // 3.0.35: the line it began in ([lineOf]), for [subtitleLike]
        // 3.0.51: what is kept of it once its frames are let go: its box, its ink and its letters' traits ([traitsOf])
        var box = anchor.box
        var ink = anchor.ink
        var tall = 0
        var traits: List<IntArray> = emptyList()
        var rowBox = anchor.box    // the row it began in ([rowOf])
        var look: Look? = null     // whose letters they are ([ownLook]), as of [lookAt]
        var lookAt = -1
        var state = NEW            // what it is to the picture ([judge])
        var toTeach = false        // tells of the look once judged
        var dueUs = 0L             // when its traits are taken again: it was still fading in when it began
        var fromUs = startUs       // the first frame its letters' own pixels show it in ([shownFrom])
        val own get() = look != null
        var cells: List<IntArray>? = null   // 3.0.60: its letters' pixels, once its frames are let go
        val letters: List<IntArray> get() = cells ?: anchor.patches
        var told = false           // 3.0.60: that it came and went ([Standing.passed])
        var again = false          // ...and, being beside the lines, whether it did before ([Standing.again])
        var edge = false           // 3.0.60: the edge of the other tracker's letters ([edge]), as of which frame, and for good
        var edgeAt = 0L
        var edgeKnown = false
        var full = anchor.patches  // ...told by the most that was seen of its letters
    }

    /** A frame waiting for its lines to be known: they are once no line can begin or end before it any more. */
    private class Rec(val us: Long, val argb: IntArray, val score: Int, val all: Int, val came: IntArray?)

    /** A stretch on its way out: kept a while so the same lines back after a gap make one stretch. */
    private inner class Seg(var startUs: Long, var endUs: Long, var set: List<Track>, var shot: Shot, var score: Int, var shotUs: Long = startUs) {
        /** 3.0.51: its frames laid over one another. */
        var blend: Blend? = null
        /** 3.0.61: where no line of the subtitles' own is on it ([judge]): all the text there. */
        var text: List<Track> = emptyList()
        /** 3.0.61: of the lines away from the subtitles' rows ([Lane]). */
        var away = false
        /** The same time and picture with some of its lines; its frames laid over one another stay with those on the subtitles' rows. */
        fun of(some: List<Track>, off: Boolean) = Seg(startUs, endUs, some, shot, score, shotUs).also { it.blend = if (off) null else blend; it.text = text; it.away = off }

        /** The better picture of the two is this stretch's, and the frames of both are laid over one another. */
        fun join(o: Seg) {
            if (o.score > score) { shot = o.shot; score = o.score; shotUs = o.shotUs }
            val a = blend; val b = o.blend
            if (a == null) blend = b else if (b != null) a.take(b)
            text = text + o.text.filter { x -> text.none { it === x } }
        }
    }

    private inner class Cand(val first: Group) { var kept = first; var count = 0; var last = first.f }

    /** For checks: whether lines away from the subtitles' alignment are the scene (on in the app). */
    var axisOn = true

    /**
     * 3.0.25: the subtitles' alignment, learned as the video goes: each line that came at once and stayed
     * [AXIS_MIN_US] or more gives its left edge, centre and right edge (x0, x1, its line's height, its tallest
     * letter). A subtitle's
     * lines share one of them to a few pixels (a fansub centres them: 425 of 681 such lines of a Lucky Star episode
     * within 6 px of one centre, the rest of the scene anywhere across the 720 px); the scene's shapes do not.
     */
    private val axisSeen = ArrayList<IntArray>()
    private var axisMode = -1   // 0 flush left, 1 centred (x0 + x1), 2 flush right; -1 not known yet
    private var axisAt = 0
    private var axisTol = 0
    private var axisTall = 0    // the subtitles' tallest letters (median)
    private fun axisOf(mode: Int, x0: Int, x1: Int) = when (mode) { 0 -> x0; 1 -> x0 + x1; else -> x1 }

    private fun learn(t: Track) {
        if (edge(t)) return
        // 3.0.60: a line that came and went, for what stands beside it: text of the subtitles' own look, once that is known
        if (looksOn && !t.told && !t.inner && t.kind != 1 && t.endUs - t.startUs >= PASS_US && t.traits.size >= 4 && t.box[2] - t.box[0] + 1 >= 2 * t.tall && (!anyLook || ownLook(t) != null)) {
            t.told = true; standing.passed(t.letters)
        }
        if (looksOn && t.state != STANDS && standing.any && standing.within(t.box)) { t.state = STANDS; t.shown = false }
        if (t.state == STANDS) return
        // text beside the lines, over now, that was there before and before that: a logo that comes and goes
        if (looksOn && !t.again && t.endUs - t.startUs >= AXIS_MIN_US && t.traits.size >= 3 && aside(t.box, t.tall)) {
            t.again = true
            if (standing.again(t.letters)) { standing.take(t.letters, aside = true, all = true); debug?.invoke("${t.endUs} again and again ${bx(t.box)}"); cleared(t.endUs) }
            if (t.state == STANDS) return
        }
        if (t.learned || t.inner || t.endUs - t.startUs < AXIS_MIN_US) return
        if (t.kind == 2) { t.learned = true; teach(t) }   // lines that fade in teach a look of their own, not the alignment
        if (t.kind != 0) return
        t.learned = true
        if (looks.none { it.sure }) teach(t) else t.toTeach = true
        val b = t.anchor.box
        val lineH = t.anchor.bands.maxByOrNull { it[2] }?.let { it[1] - it[0] + 1 } ?: (b[3] - b[1] + 1)
        axisSeen.add(intArrayOf(b[0], b[2], lineH, tallOf(t.anchor), b[1], b[3]))
        if (axisSeen.size > AXIS_KEEP) axisSeen.removeAt(0)
        axisMode = -1
        if (axisSeen.size < AXIS_MIN) return
        val hs = axisSeen.map { it[2] }.sorted()
        val tol = maxOf(3, hs[hs.size / 2] / 5)
        var bestN = 0; var bestMode = -1; var bestAt = 0; var bestTall = 0
        for (mode in 0..2) {
            val tl = if (mode == 1) 2 * tol else tol
            for (sm in axisSeen) {
                val v = axisOf(mode, sm[0], sm[1])
                var n = 0; var sum = 0L
                for (o in axisSeen) { val u = axisOf(mode, o[0], o[1]); if (Math.abs(u - v) <= tl) { n++; sum += u } }
                if (n > bestN) {
                    bestN = n; bestMode = mode; bestAt = (sum / n).toInt()
                    val talls = axisSeen.filter { o -> Math.abs(axisOf(mode, o[0], o[1]) - v) <= tl }.map { it[3] }.sorted()
                    bestTall = talls[talls.size / 2]
                }
            }
        }
        // the alignment of a good part of them; the scene's shapes spread over the whole width
        if (bestN >= AXIS_MIN && bestN * 4 >= axisSeen.size) { axisMode = bestMode; axisAt = bestAt; axisTol = tol; axisTall = bestTall }
        debug?.invoke("axis $axisMode at $axisAt tol $axisTol tall $axisTall of $bestN/${axisSeen.size}")
    }

    /**
     * Whether a line in [box] lies off the subtitles' alignment (false while it is not known). A line seen only in
     * part (white letters over a white shirt lose their outline at 720×400: «"تقليبه» of «"تقليبه مراراً؟"») is
     * near it still: its middle within a quarter of its width, or (centred subtitles) the centre under it with
     * letters of the subtitles' size.
     */
    private fun offAxis(box: IntArray, tall: Int): Boolean {
        if (!axisOn || axisMode < 0) return false
        val tl = maxOf(2 * axisTol, (box[2] - box[0] + 1) / 4)
        if (Math.abs(axisOf(axisMode, box[0], box[2]) - axisAt) <= (if (axisMode == 1) 2 * tl else tl)) return false
        return !(axisMode == 1 && box[0] - axisTol <= axisAt / 2 && box[2] + axisTol >= axisAt / 2 && textSized(tall))
    }

    /** Letters of the subtitles' size: the tallest within 30 % of theirs. */
    private fun textSized(tall: Int) = axisTall > 0 && tall * 10 >= axisTall * 7 && tall * 10 <= axisTall * 13

    /**
     * 3.0.51: how the subtitles are drawn — the colour of their letters, how flat it is, how thick the pen, how tall the
     * letters, and where their lines are aligned — learned as the video goes from the lines that came at once and stayed.
     * One style draws every line the same (15 189 letters of a Lucky Star episode: 99 % within 9 of 255 of their style's
     * colour, 95 % spread 3.3 or less, none thicker than 4 px), while the scene's light shapes come in any colour, shaded,
     * thick or thin: of 7 624 of them that passed for letters, 217 are drawn like the subtitles. Until 3.0.51 such a shape
     * — a collar, a sock, a desk — taken for a line cut the subtitle on screen in two, or made a picture of its own.
     * A video may have several looks: dialogue, song, a second speaker; and lines that fade in are looks of their own
     * ([fades]): a series' credits may be drawn just like its subtitles, in the same white, but fade in.
     */
    private inner class Look(val fades: Boolean) {
        var r = 0; var g = 0; var b = 0
        val seen = ArrayList<IntArray>()     // r, g, b, tallest letter, x0, x1, y1 of the lines that taught it
        private val bigStd = ArrayList<Int>(); private val midStd = ArrayList<Int>(); private val pens = ArrayList<Int>(); private val highs = ArrayList<Int>()
        var total = 0
        var tall = 0                          // its tallest letters
        var high = 0                          // a common letter of it («نجت», a line of low letters only, is a third of the tallest)
        private var flatBig = 0; private var flatMid = 0; private var pen = 0
        val flat get() = flatBig
        var mode = 1; var at = 0; var tol = 0 // its lines' own alignment: edge or centre, as [axisOf]
        private var foot0 = 0; private var foot1 = 0   // where its lines end, lowest row: from, to
        val foot get() = foot1
        var known = false
        private var aligned = 0       // lines on their alignment among the last ones
        val sure get() = known && aligned >= LOOK_SURE
        /** 3.0.60: so many of its lines are aligned that where the other tracker of the area has seen no line at all, the area's lines are these. */
        val told get() = known && aligned >= LOOK_TOLD

        fun away(c: IntArray) = maxOf(Math.abs(r - c[0]), Math.abs(g - c[1]), Math.abs(b - c[2]))

        fun teach(c: IntArray, tallest: Int, box: IntArray, letters: List<IntArray>) {
            total++
            seen.add(intArrayOf(c[0], c[1], c[2], tallest, box[0], box[2], box[3])); if (seen.size > LOOK_KEEP) seen.removeAt(0)
            tall = seen.map { it[3] }.sorted().let { it[(it.size - 1) * 9 / 10] }
            for (t in letters) {
                val n = t[T_INK]
                if (n * 20 < tall * tall) continue
                (if (n * 5 >= tall * tall) bigStd else midStd).add(t[T_STD])
                pens.add(t[T_PEN]); highs.add(t[T_Y1] - t[T_Y0] + 1)
            }
            measure()
        }

        /**
         * 3.0.63: takes in [o], whose colour has come to be this one's. In a film whose letters are tinged by the scene around them a
         * line begins a look of its own now and then, and the letters of one line would go to the one and to the other.
         */
        fun takeIn(o: Look) {
            total += o.total; seen.addAll(0, o.seen)
            for ((l, more) in listOf(bigStd to o.bigStd, midStd to o.midStd, pens to o.pens, highs to o.highs)) l.addAll(0, more)
            measure()
        }

        /** All that is told by the lines that taught it. */
        private fun measure() {
            while (seen.size > LOOK_KEEP) seen.removeAt(0)
            fun mid(k: Int): Int { val v = seen.map { it[k] }.sorted(); return v[v.size / 2] }
            r = mid(0); g = mid(1); b = mid(2)
            tall = seen.map { it[3] }.sorted().let { it[(it.size - 1) * 9 / 10] }
            for (l in listOf(bigStd, midStd, pens, highs)) while (l.size > LOOK_LETTERS) l.removeAt(0)
            fun at(l: List<Int>, per: Int) = if (l.isEmpty()) 0 else l.sorted()[(l.size - 1) * per / 100]
            flatBig = at(bigStd, 80).let { maxOf(it * 16 / 10, it + 25) }
            flatMid = maxOf(at(midStd, 80).let { maxOf(it * 18 / 10, it + 40) }, flatBig)
            pen = at(pens, 95) + 1
            high = at(highs, 50)
            val feet = seen.map { it[6] }.sorted()
            foot0 = feet[(feet.size - 1) / 10]; foot1 = feet[(feet.size - 1) * 9 / 10]
            // its lines share one edge or one centre, to a few pixels; a colour of the scene comes anywhere, or in one place (a
            // desk of a shot that comes back: the same box again tells nothing new), and credits in the subtitles' colour
            // stand in columns of their own
            val lines = ArrayList<IntArray>()
            for (l in seen) if (lines.none { Math.abs(it[4] - l[4]) <= 4 && Math.abs(it[5] - l[5]) <= 4 }) lines.add(l)
            val near = maxOf(3, tall / 6)
            aligned = 0
            for (m in intArrayOf(1, 2, 0)) {
                val lim = if (m == 1) 2 * near else near
                val v = lines.map { axisOf(m, it[4], it[5]) }.sorted()
                for (c0 in v) {
                    val on = v.filter { Math.abs(it - c0) <= lim }
                    if (on.size <= aligned) continue
                    aligned = on.size; mode = m; at = on[on.size / 2]
                    val d = on.map { Math.abs(it - at) }.sorted()
                    tol = maxOf(if (m == 1) 6 else 3, d[(d.size - 1) * 8 / 10] * 3 / 2)
                }
            }
            known = (aligned >= LOOK_MIN && aligned * 10 >= lines.size * 6 || aligned > LOOK_MIN && aligned * 10 >= lines.size * 3) && total * 20 >= taught
        }

        /** Whether a patch with these [traitsOf] is drawn as its letters are. */
        fun drew(t: IntArray): Boolean {
            val n = t[T_INK]; val d = away(t)
            if ((t[T_Y1] - t[T_Y0] + 1) * 100 > tall * 145 || t[T_PEN] > pen) return false
            return when {
                n * 5 >= tall * tall -> d <= LOOK_NEAR && t[T_STD] <= flatBig
                n * 20 >= tall * tall -> d <= LOOK_NEAR * 16 / 10 && t[T_STD] <= flatMid
                else -> d <= LOOK_NEAR * 23 / 10   // a dot is mostly edge
            }
        }

        /**
         * Whether a line in [b] is on its lines' alignment, to half a letter: its last dots («ما ...») or a mark at its end
         * («حسناً») may be too small to be seen as letters.
         */
        fun holds(b: IntArray) = Math.abs(axisOf(mode, b[0], b[2]) - at) <= maxOf(tol, (if (mode == 1) tall else tall / 2) * 9 / 10)
        /** ...to a letter and a half: a word whose many dots («لا ......») are not seen. */
        fun about(b: IntArray) = Math.abs(axisOf(mode, b[0], b[2]) - at) <= tall * (if (mode == 1) 3 else 2)
        /** Whether the middle its lines are centred on is inside [b]. */
        fun across(b: IntArray) = mode == 1 && 2 * b[0] <= at && at <= 2 * b[2]
        /** Whether a line in [b] ends on the rows its lines end on. */
        fun foots(b: IntArray) = b[3] >= foot0 - tall / 2 && b[3] <= foot1 + tall / 2
        /** 3.0.60: whether [b] lies beside its lines' alignment altogether: neither near it, nor over the middle they are centred on. */
        fun beside(b: IntArray) = known && Math.abs(axisOf(mode, b[0], b[2]) - at) > maxOf(2 * tol, (b[2] - b[0] + 1) / (if (mode == 1) 2 else 4)) && !across(b)
        /** 3.0.60: whether [b] lies under the rows of its lines: none of them ends there. */
        fun under(b: IntArray) = known && b[3] > foot1 + tall / 2 && b[1] > foot0 - tall / 2
        /** 3.0.61: the rows on which its lines end, the third of a subtitle of three among them, in an area usually [high] rows high: the first and the last. */
        fun rows(high: Int) = intArrayOf(foot1 + tall / 2 - high * 3 / 4, foot1 + tall)
        /** Whether [b] ends on one of them: by where it ends, for it may have taken something over it from the scene. */
        fun near(b: IntArray, high: Int) = rows(high).let { b[3] in it[0]..it[1] }
        /** ...exactly, as nearly all its lines are. */
        fun exact(b: IntArray) = Math.abs(axisOf(mode, b[0], b[2]) - at) <= tol
        override fun toString() = "$r,$g,$b tall $tall high $high flat $flatBig/$flatMid pen $pen axis $mode at $at tol $tol of ${seen.size}/$total${if (known) " known" else ""}"
    }
    private val looks = ArrayList<Look>()
    private var taught = 0
    private var looksAt = 0       // counts what was learned: [Track.lookAt]
    private var anyLook = false
    /** Ink that makes a line: 150 px, or less where the subtitles' letters are small (a tenth of their height squared). */
    private var minInk = MIN_INK
    /** For checks: whether the subtitles' look is learned (on in the app). */
    var looksOn = true

    /** This frame's patches' traits, by patch. */
    private val traitsNow = java.util.IdentityHashMap<IntArray, IntArray>()
    private fun traits(p: IntArray, argb: IntArray) = traitsNow[p] ?: traitsOf(p, argb, w)

    /** The look patch [p] is drawn in, or null. */
    private fun lookOf(t: IntArray): Look? {
        var best: Look? = null; var bd = Int.MAX_VALUE
        for (l in looks) if (l.known && l.drew(t)) { val d = l.away(t); if (d < bd) { bd = d; best = l } }
        return best
    }

    /** The look most of a line's ink is drawn in, and that comes as it came, or null. */
    private fun ownLook(t: Track): Look? {
        if (t.lookAt == looksAt) return t.look
        t.lookAt = looksAt; t.look = lookOf(t.traits, t.tall, t.faded)
        return t.look
    }

    /** The look most of the ink of letters of [traits] is drawn in, the tallest of them [tall], or null. */
    private fun lookOf(traits: List<IntArray>, tall: Int, faded: Boolean): Look? {
        if (!anyLook) return null
        // its letters decide, not its dots: a dot is too small to tell one white from another, and a line that is mostly dots
        // is of smaller letters than the look's (a cast's names above a song, in the dialogue's white)
        var whole = 0; var all = 0
        val ink = HashMap<Look, Int>()
        for (x in traits) {
            all += x[T_INK]
            // a line that came at once may be of a look whose lines fade in (it came with a cut); one that faded in is never of
            // a look whose lines come at once: it is a credit
            val l = looks.filter { it.known && (it.fades || !faded) && it.drew(x) }.minWithOrNull(compareBy({ it.fades != fading }, { it.away(x) }))
            if (l != null && x[T_INK] * 20 >= l.tall * l.tall) ink[l] = (ink[l] ?: 0) + x[T_INK]
        }
        val smallest = looks.filter { it.known }.minOf { it.tall }
        for (x in traits) if (x[T_INK] * 20 >= smallest * smallest) whole += x[T_INK]
        var look: Look? = null
        for ((l, n) in ink) if (n > (ink[look] ?: 0) && n * 10 >= whole * 6 && n * 2 >= all && tall * 2 >= l.high) look = l
        return look
    }

    /**
     * Whether the subtitles are the lines that fade in (four in five lines of the looks known do), not those that come at
     * once: a series' credits, fading in over its first minutes, are more than its first subtitles.
     */
    private var fading = false

    /** How even the colour of the letters of [t] is, in the middle; null: too few of them to tell of a look. */
    private fun flatOf(t: Track): Int? {
        if (t.traits.size < 4 || t.box[2] - t.box[0] + 1 < 2 * t.tall) return null
        val big = t.traits.filter { it[T_INK] * 20 >= t.tall * t.tall }; if (big.isEmpty()) return null
        return big.sortedBy { it[T_STD] }.let { l -> val half = l.sumOf { it[T_INK] } / 2; var a = 0; l.first { a += it[T_INK]; a >= half }[T_STD] }
    }

    /** What a line that is over tells of the subtitles' look. */
    private fun teach(t: Track) {
        if (!looksOn) return
        val b = t.box
        val flat = flatOf(t) ?: return
        if (flat > LOOK_FLAT) return
        val c = colourOf(t.traits)
        val big = t.traits.filter { it[T_INK] * 20 >= t.tall * t.tall }
        if (!t.faded) taught++
        val l = looks.filter { it.fades == t.faded && it.away(c) <= LOOK_SAME }.minByOrNull { it.away(c) } ?: Look(t.faded).also { looks.add(it) }
        l.teach(c, t.tall, b, big)
        while (true) {
            val (a, o) = looks.firstNotNullOfOrNull { a -> looks.firstOrNull { o -> o !== a && o.fades == a.fades && o.total <= a.total && a.away(intArrayOf(o.r, o.g, o.b)) <= LOOK_SAME }?.let { a to it } } ?: break
            debug?.invoke("look $o is $a"); looks.remove(o); a.takeIn(o)
        }
        looksAt++
        anyLook = looks.any { it.known }
        minInk = if (anyLook) minOf(MIN_INK, maxOf(40, looks.filter { it.known }.minOf { it.tall * it.tall / 10 })) else MIN_INK
        fading = looks.any { it.fades && it.sure } &&
            looks.sumOf { if (it.known && it.fades) it.total else 0 } > 4 * looks.sumOf { if (it.known && !it.fades) it.total else 0 }
        debug?.invoke("look ${looks.find { it === l } ?: looks.minByOrNull { it.away(c) }}")
    }

    /** The colour of a line: the middle one of its patches, each counted by its ink. */
    private fun colourOf(ts: List<IntArray>): IntArray {
        val half = ts.sumOf { it[T_INK] } / 2
        return IntArray(3) { k -> var a = 0; ts.sortedBy { it[k] }.first { a += it[T_INK]; a >= half }[k] }
    }

    /**
     * The places of text among [ps]: once the subtitles' looks are known, the letters of each apart from every other
     * shape, so that no line mixes a subtitle's letters with the scene's.
     */
    private fun linesOf(ps: List<IntArray>, argb: IntArray, mask: IntArray?): List<List<IntArray>> {
        if (!anyLook) return placesOf(groupsOf(ps, argb, mask))
        val by = HashMap<Look, ArrayList<IntArray>>(); val rest = ArrayList<IntArray>()
        for (p in ps) { val l = lookOf(traits(p, argb)); if (l != null) by.getOrPut(l) { ArrayList() }.add(p) else rest.add(p) }
        val out = ArrayList<List<IntArray>>()
        for (l in looks) by[l]?.let { out += placesOf(groupsOf(it, argb, mask, l.high)) }
        out += placesOf(groupsOf(rest, argb, mask))
        return out
    }

    /**
     * 3.0.51: how the subtitle of one picture alone is drawn, with nothing learned before it: [Line.inks] of its lines of
     * text — several letters of one colour, drawn flat, in a row; or, with none, a word in the middle of the picture. Text
     * centred as subtitles are stands before text beside it (the names of a cast); a row right over or under it, drawn as
     * it is, is its other line, whatever of the scene its box takes in.
     */
    fun inksIn(argb: IntArray, mask: IntArray): List<IntArray> {
        val all = components(mask)
        val found = linesOf(all.filter { stroke(it) }, argb, mask).map { ps ->
            val ts = ps.map { traitsOf(it, argb, w) }
            val tall = ts.maxOf { it[T_Y1] - it[T_Y0] + 1 }
            Drawn(ts, tall, intArrayOf(ts.minOf { it[T_X0] }, ts.minOf { it[T_Y0] }, ts.maxOf { it[T_X1] }, ts.maxOf { it[T_Y1] }))
        }
        val text = found.filter { it.text }
        val mine = text.filter { it.centred }.ifEmpty { text }
        val lines = ArrayList(mine.ifEmpty { listOfNotNull(found.filter { it.word }.maxByOrNull { it.n }) })
        fun with(a: IntArray, b: IntArray): Boolean {
            val tall = maxOf(a[3], b[3])
            return maxOf(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2])) <= 2 * LOOK_NEAR && minOf(a[3], b[3]) * 10 >= tall * 6 &&
                a[4] <= b[6] && b[4] <= a[6] && maxOf(a[5], b[5]) - minOf(a[7], b[7]) <= tall * 3 / 2
        }
        for (x in found) if (x !in lines && x.drawn && lines.any { with(it.ink, x.ink) }) lines.add(x)
        return lines.map { it.ink }
    }

    /**
     * What the letters of a line (their traits, the tallest's height, its box) say by themselves. [text]: several of one
     * colour, drawn flat, in a row; [word]: a bright one, drawn flat, in the middle ([centred]); [drawn]: more flat than not.
     */
    private inner class Drawn(ts: List<IntArray>, tall: Int, box: IntArray) {
        private val c = colourOf(ts)
        private val big = ts.filter { it[T_INK] * 20 >= tall * tall }
        private fun even(most: Int) = big.filter { it[T_STD] <= most && maxOf(Math.abs(it[0] - c[0]), Math.abs(it[1] - c[1]), Math.abs(it[2] - c[2])) <= 2 * LOOK_NEAR }
        private val wide = box[2] - box[0] + 1
        private val flat = even(LOOK_FLAT)
        val ink = c + intArrayOf(tall) + box
        val n = ts.sumOf { it[T_INK] }
        val centred = Math.abs(box[0] + box[2] - w) <= 2 * maxOf(tall, w / 40)
        val text = flat.size >= 5 && wide >= 3 * tall || even(TEXT_THIN).size >= 12 && wide >= 6 * tall
        val word = centred && maxOf(c[0], c[1], c[2]) >= 120 && wide * 2 >= box[3] - box[1] + 1 && flat.sumOf { it[T_INK] } * 10 >= n * 7
        val drawn = flat.sumOf { it[T_INK] } * 2 >= n
    }

    /** The height of a group's tallest letter. */
    private fun tallOf(g: Group): Int {
        var best = 0
        for (p in g.patches) { var y0 = h; var y1 = -1; for (i in p) { val y = i / w; if (y < y0) y0 = y; if (y > y1) y1 = y }; best = maxOf(best, y1 - y0 + 1) }
        return best
    }

    /** For checks: what the tracker decided, frame by frame (null in the app). */
    var debug: ((String) -> Unit)? = null
    private fun bx(b: IntArray) = "${b[0]}-${b[2]}x${b[1]}-${b[3]}"

    /** The last frames' luminance, for how a line came in ([rampOf]). */
    private val lumUs = ArrayDeque<Long>()
    private val lumRing = ArrayDeque<ByteArray>()
    /**
     * 3.0.64: where another view of the film is followed ([ColourView]), the luminance of the same frames as they came. Letters that fade
     * are no longer of their own colours while there is a good part of them on the screen: that view lost them a third of a second early,
     * and found them as late.
     */
    private val cameRing = ArrayDeque<ByteArray>()
    private val ringN = maxOf(8, Math.round((CONFIRM_US + RAMP_US + 100_000L).toDouble() / frameUs.coerceAtLeast(1)).toInt())

    private val pending = ArrayDeque<Rec>()
    private val lagN = confirmN + endN + 2
    private val known = ArrayList<Track>()     // every line that began, until no frame waiting can be in it
    private var cur: Seg? = null                 // the stretch being built

    /** Stands for "only lines that faded in" in a stretch's set. */
    private val fadedMark by lazy { Track(Group(Frame(0, IntArray(0), IntArray(0)), emptyList()), 0, Frame(0, IntArray(0), IntArray(0))) }

    private val tracks = ArrayList<Track>()
    private val held = ArrayList<Track>()   // closed lines that may still come back, or be one subtitle with another
    private var cands = ArrayList<Cand>()
    private val out = ArrayList<Line>()
    private val placeAt = IntArray(w * h)       // the place of this frame each letter pixel belongs to, or -1
    private val scratch = BooleanArray(w * h)
    private val freeAt = BooleanArray(w * h)    // letters of this frame no open line holds
    private var pushes = 0L
    /** The time of every frame pushed, in order. */
    private var times = LongArray(4096)
    private var timesN = 0
    /** The frame before [us] (a frame's time, or the end), or [us] itself when there is none. */
    private fun before(us: Long): Long {
        val k = java.util.Arrays.binarySearch(times, 0, timesN, us).let { if (it < 0) -it - 1 else it }
        return if (k > 0) times[k - 1] else us
    }

    /**
     * 3.0.34: what [push] takes of a frame on its own — its luminance and the patches of its letters — made
     * beforehand by the very same code ([prepare]) on the scanner's workers, all at once, instead of here, in
     * order, on one thread. The lines come out the same either way.
     */
    class Prep(val lum: ByteArray, val comps: List<IntArray>?, val traits: List<IntArray>? = null, internal val bits: LongArray? = null)

    /**
     * One frame: [mask] from [ClassicViews.letters] (null when it found none); [prep]: [prepare] of the same
     * frame (null: made here). [came]: the frame as it came, where [argb] is what another view shows of it; [cameLum]: its luminance, where
     * it is there already. Returns the subtitles finished so far.
     */
    fun push(us: Long, argb: IntArray, mask: IntArray?, prep: Prep? = null, came: IntArray? = null, cameLum: ByteArray? = null): List<Line> {
        pushes++
        if (timesN == times.size) times = times.copyOf(timesN * 2)
        times[timesN++] = us
        val lum: ByteArray
        if (prep != null && prep.lum.size == w * h) {
            if (lumRing.size >= ringN) { lumUs.removeFirst(); lumRing.removeFirst() }
            lum = prep.lum
        } else {
            // the oldest luminance buffer is reused once the ring is full
            lum = if (lumRing.size >= ringN) { lumUs.removeFirst(); lumRing.removeFirst() } else ByteArray(w * h)
            lumOf(argb, w, h, lum)
        }
        lumUs.addLast(us); lumRing.addLast(lum)
        if (came != null) { if (cameRing.size >= ringN) cameRing.removeFirst(); cameRing.addLast(cameLum ?: lumOf(came, w, h, ByteArray(w * h))) }
        var score = 0; var scoreAll = 0
        val f = if (mask != null) Frame(us, argb, mask, prep?.bits) else null
        traitsNow.clear()
        val places = if (mask != null) {
            val all = prep?.comps ?: components(mask)
            val tr = prep?.traits?.takeIf { prep.comps != null && it.size == all.size } ?: all.map { traitsOf(it, argb, w) }
            for ((k, p) in all.withIndex()) traitsNow[p] = tr[k]
            val drawn = all.filter { stroke(it, traitsNow[it]!![T_PEN]) }
            if (looksOn && pushes % standing.every == 0L) standing.see(drawn)
            linesOf(if (standing.any) standing.without(drawn, { p -> traitsNow[p]!!.let { intArrayOf(it[T_X0], it[T_Y0], it[T_X1], it[T_Y1]) } }) { p -> lookOf(traitsNow[p]!!) != null } else drawn, argb, mask)
        } else { if (looksOn && pushes % standing.every == 0L) standing.see(emptyList()); emptyList() }
        val placeBox = places.map { boxOf(it) }
        nowBoxes = null; nowMask = null
        java.util.Arrays.fill(placeAt, -1)
        for ((k, pl) in places.withIndex()) for (p in pl) for (i in p) placeAt[i] = k
        val taken = ArrayList<IntArray>()   // letters the open lines hold this frame
        // 1) the open lines, each in its own place: its letters still there, in place and in colour?
        for (t in ArrayList(tracks)) {
            val a = t.anchor
            val kept = if (f != null) a.keptIn(f, t.last) else IntArray(a.bands.size + 1)
            val keptAll = kept[a.bands.size]
            // a whole line of a two-line subtitle gone counts as the subtitle gone: a band of its own, of
            // several patches and a good part of the ink, lost (what the scene lent it is not a line of its own)
            val lineGone = a.bands.size > 1 && a.bands.indices.any {
                a.bands[it][2] >= maxOf(minInk, a.ink / 4) && a.bands[it][3] >= 3 && kept[it] * 10 < a.bands[it][2] * 4
            }
            var stays = f != null && keptAll * 10 >= a.ink * KEEP10 && !lineGone
            // the letters of this frame in its place, and those of them it does not explain
            val mine = placesUnder(a, places)
            val extra = if (f != null) mine.sumOf { k -> places[k].sumOf { p -> if (a.explains(p, f.argb, t.last.argb)) 0 else p.size } } else 0
            // new letters where its letters are, in any place: a line in place of it, not the scene leaving it
            val fresh = if (f == null || stays) 0 else places.indices.sumOf { k ->
                val b = placeBox[k]
                if (b[2] < a.box[0] || b[0] > a.box[2] || b[3] < a.box[1] || b[1] > a.box[3]) 0
                else places[k].sumOf { p -> if (a.explains(p, f.argb, t.last.argb)) 0 else p.size }
            }
            // what stays must still be a line of letters, and a good part of it: a desk's leg left alone when
            // «اعتقد أنها تعطينا نظرة الموت» went was taken for the line for three more seconds
            if (!stays && !lineGone && f != null && keptAll >= maxOf(minInk, a.ink / 4) && maxOf(extra, fresh) * 4 <= keptAll &&
                groupsOf(a.kept(f, t.last), a.argb()).sumOf { g -> g.patches.sumOf { it.size } } * 2 >= keptAll) {
                // part of what it took for letters left with the scene and nothing new came: the letters that
                // stayed are the line
                t.anchor = a.only(a.kept(f, t.last)); stays = true
                t.box = t.anchor.box; t.ink = t.anchor.ink
                debug?.invoke("$us shrink ${t.startUs} ${a.ink}->${t.anchor.ink} box ${bx(t.anchor.box)}")
            }
            if (stays && f != null) {
                t.still = null
                t.lost = 0; t.endUs = us; t.last = f
                if (t.dueUs in 1..us) { t.dueUs = 0; t.traits = t.anchor.patches.map { traitsOf(it, argb, w) }; t.lookAt = -1; ownLook(t) }
                // the letters of its place that lie on its own are its own; any other, beside it, under it or over
                // it, is left to the lines that may begin (3.0.23: a small «ما..» appearing in the place of a larger shape
                // of the scene was its line's for as long as that shape stayed)
                for (q in t.anchor.patches) for (i in q) scratch[i] = true
                for (k in mine) for (p in places[k]) if (covered(p)) taken.add(p)
                for (q in t.anchor.patches) for (i in q) scratch[i] = false
                if (!t.fade || t.own) score += keptAll
                scoreAll += keptAll
            } else if (subtitleLike(t) && (!lineGone && present(t, lum) || looksOn && fadingOut(t, lum)) || looksOn && t.kind == 2 && t.traits.size >= 4 && fadingOut(t, lum)) {
                // 3.0.35: not seen, yet its letters' own pixels — inside them and the outline right around them — are
                // as they were where it was last seen: still on screen; the scene behind took part of their outline
                // (Lucky Star: pink «أنا ماليّ» over a scene cut, «الاستنتاج» over a moving dress). It ends when they change.
                t.lost = 0; t.endUs = us
                debug?.invoke("$us unseen ${t.startUs}")
            } else {
                if (t.lost == 0) t.lostAt = us
                t.lost++
                if (t.lost >= endN) { tracks.remove(t); t.endUs = t.lostAt; held.add(t); learn(t); t.last = t.last.bare(); debug?.invoke("$us end ${t.startUs} at ${t.lostAt} kept $keptAll of ${a.ink} lineGone $lineGone extra $extra") }
            }
        }
        // 2) letters no open line holds: lines that may begin. A waiting line goes on while most of the letters
        // it kept are still there (others may come and go around it: legs walking behind a subtitle); those it
        // keeps are the ones every frame since showed; it begins when it has waited [CONFIRM_US] and they are
        // still a line. Letters no waiting line holds start one of their own.
        if (f != null) {
            for (p in taken) for (i in p) scratch[i] = true
            val free = places.flatten().filter { !scratch[it[0]] }
            for (p in taken) for (i in p) scratch[i] = false
            nowFree = free; nowArgb = argb; nowMask = mask
            val next = ArrayList<Cand>()
            val hold = HashSet<IntArray>()
            for (p in free) for (i in p) freeAt[i] = true
            for (c in cands) {
                // the letters it kept that this frame still shows, free: what left with the scene leaves it
                // (3.0.51: in the colour the last frame showed them in, or brighter: they may still be fading in)
                var still = c.kept.only(c.kept.patches.filter { on(it, c.last.argb, f, rising = looksOn) })
                if (still.ink < minInk) continue
                if (onMarked(still, freeAt, f, c.last) * 10 < still.ink * SAME10) {
                    // 3.0.61: what it took of the scene in the subtitles' colour (a white sleeve over «أنا مذيعتكم») is there still, and
                    // no letter any more: the letters go on without it, and the line begins where they did
                    val own = if (!anyLook) null else still.only(still.patches.filter { p -> lookOf(traitsOf(p, still.f.argb, w)) != null && onMarked(still.only(listOf(p)), freeAt, f, c.last) > 0 })
                    if (own == null || own.ink < minInk || own.ink * 2 < still.ink || own.patches.size < 4) continue
                    debug?.invoke("$us goes on ${c.first.f.us} ${still.ink}->${own.ink} box ${bx(own.box)}")
                    still = own
                }
                c.count++
                c.kept = still; c.last = f
                for (q in still.patches) for (i in q) scratch[i] = true
                for (p in free) if (p !in hold && covered(p)) hold.add(p)
                for (q in still.patches) for (i in q) scratch[i] = false
                if (c.count + 1 >= confirmN) {
                    if (groupsOf(still.patches, still.f.argb).sumOf { x -> x.patches.sumOf { it.size } } * 2 >= still.ink) begin(c, f)
                } else next.add(c)
            }
            for (p in free) for (i in p) freeAt[i] = false
            // letters no waiting line holds: a line may begin with them
            for (pl in linesOf(free.filter { it !in hold }, argb, mask!!)) {
                if (pl.sumOf { it.size } >= minInk) { next.add(Cand(Group(f, pl))); debug?.invoke("$us cand ${bx(boxOf(pl))} ink ${pl.sumOf { it.size }}") }
            }
            cands = next
        } else cands = ArrayList()
        if (looksOn && pushes % standing.every == 0L) findStanding(places, us)
        if (large) f?.over()
        pending.addLast(Rec(us, argb, score, scoreAll, came))
        while (pending.size > lagN) settle(pending.removeFirst(), false)
        held.removeAll { us - it.endUs > bridgeUs }
        return drain()
    }

    /** 3.0.60: what stands on the picture through the lines ([Standing]): no line of the subtitle, and never a part of one. */
    private val standing = Standing(w, h, frameUs)

    /** Whether text in [box] lies off the subtitles' alignment or under their rows, as far as those are known: by the lines' own look, or the axis; not known: false. */
    private fun aside(box: IntArray, tall: Int): Boolean {
        val l = looks.filter { it.known }.maxByOrNull { it.total }
        return if (l != null) l.beside(box) || l.under(box) else offAxis(box, tall)
    }

    /** The places of text of this frame that turn out to stand: their letters are left out from here on, and the lines they were taken for are none. */
    private fun findStanding(places: List<List<IntArray>>, us: Long) {
        var found = false
        for (pl in places) {
            if (pl.sumOf { it.size } * 2 < minInk) continue
            val b = boxOf(pl)
            val beside = aside(b, pl.maxOf { p -> traitsNow[p]?.let { it[T_Y1] - it[T_Y0] + 1 } ?: 0 })
            if (standing.stands(pl, beside)) { standing.take(pl, beside); found = true; debug?.invoke("$us stands ${bx(b)} ink ${pl.sumOf { it.size }}${if (beside) " beside" else ""}") }
        }
        if (found) cleared(us)
    }

    /** What stands is known: no line is of it any more, and what it told of the subtitles' alignment is forgotten. */
    private fun cleared(us: Long) {
        for (t in ArrayList(tracks)) if (standing.covers(t.letters) >= COVERED) {
            tracks.remove(t); if (t.lost > 0) t.endUs = t.lostAt
            t.last = t.last.bare()
            t.state = STANDS; t.shown = false
            debug?.invoke("$us stands as ${t.startUs} box ${bx(t.box)}")
        }
        for (t in held) if (standing.covers(t.letters) >= COVERED) { t.state = STANDS; t.shown = false }
        held.removeAll { it.state == STANDS }
        cands.removeAll { standing.covers(it.kept.patches) >= COVERED }
        if (axisSeen.removeAll { standing.within(intArrayOf(it[0], it[4], it[1], it[5])) }) axisMode = -1
    }

    /** Whether [t] is what stands, or a part of it. */
    private fun stood(t: Track): Boolean {
        if (t.state != STANDS && standing.any && t !== fadedMark && standing.covers(t.letters) >= COVERED) t.state = STANDS
        return t.state == STANDS
    }

    /**
     * 3.0.60: whether stretch [s] shows text that may turn out to stand: text that is still there now that the stretch is
     * over, or that came by itself, off the subtitles' alignment, not long ago. It waits to be judged until that is known.
     */
    private fun unsure(s: Seg): Boolean {
        val now = curEnd
        if (now - s.endUs > WAIT_US) return false
        return s.set.any { t ->
            if (t === fadedMark || stood(t) || t.traits.size < 3 || edge(t)) return@any false
            val l = ownLook(t)
            if (l == null && !textAlone(t)) return@any learning(t)
            t in tracks || now - t.startUs < WAIT_ASIDE_US && (l == null || !l.holds(t.box) && !l.holds(t.rowBox) && l.beside(t.box))
        }
    }

    /**
     * 3.0.63: whether [t] is drawn in a look that is being learned, or that it is the first to tell of ([teach]): a song's first line, in
     * colours of its own, is told by the next ones to be a line as they are, and waits for them.
     */
    private fun learning(t: Track): Boolean {
        if (!looksOn || dark || t.kind != 0 || main()?.let { it.holds(t.box) || it.holds(t.rowBox) } != true) return false
        if (t.toTeach) return flatOf(t).let { it != null && it <= LOOK_FLAT }
        val all = t.traits.sumOf { it[T_INK] }
        return looks.any { l -> !l.known && l.fades == t.faded && t.traits.sumOf { if (l.drew(it)) it[T_INK] else 0 } * 10 >= all * 6 }
    }

    /**
     * 3.0.60: of two trackers of one area ([other]), whether what this one follows as [t] is the edge of what the other
     * follows. Letters and their outline lie one around the other: what goes close around letters is their outline; what is small
     * inside a letter is the scene in its loop ([rings]). And no line is written over another: what
     * lies in the place of a larger line of a look the other tracker is sure of is a piece of that line's outline. (Letters drawn
     * as their tracker is sure its lines are, are not seen through the loops of what is drawn like none of the other's lines: that
     * is their own outline, run together with the scene around it.)
     */
    private fun edge(t: Track): Boolean {
        val o = other ?: return false
        if (t.edge || t.edgeKnown) return t.edge
        if (t.edgeAt > 0 && pushes - t.edgeAt < confirmN) return false
        t.edgeAt = pushes
        val b = t.box; val mine = fullOf(t); val look = ownLook(t)
        for (x in LinkedHashSet(o.known).also { it.addAll(o.tracks); it.addAll(o.held) }) {
            val q = x.box
            if (x.edge || q[0] > b[2] || q[2] < b[0] || q[1] > b[3] || q[3] < b[1]) continue
            // there together, for most of the time of the one that is the other's edge
            val both = minOf(x.endUs, t.endUs) - maxOf(x.startUs, t.startUs)
            val here = both * 2 >= t.endUs - t.startUs; val there = both * 2 >= x.endUs - x.startUs
            if (!here && !there) continue
            // the letters of each that are the outline of the other's, and those that are seen through a loop of the other's
            val its = o.fullOf(x); val theirs = o.ownLook(x)
            var they = false
            if (its.isNotEmpty()) {
                val around = inside(its, mine); val within = inside(mine, its)
                val mineOut = rings(mine, its, around.of); val itsOut = rings(its, mine, within.of)
                /** How much of [own] is the edge of the other's, in hundredths: its outline, or what is seen through its [loops]. */
                fun share(own: List<IntArray>, out: Rings, of: IntArray, loops: Boolean): Int {
                    var a = 0L; var l = 0L; var all = 0L
                    for ((k, p) in own.withIndex()) { all += p.size; if (out.outline[k]) a += p.size; if (of[k] >= 0 && loops) l += p.size }
                    return if (all == 0L) 0 else (maxOf(a, l) * 100 / all).toInt()
                }
                val i = if (here) share(mine, mineOut, within.of, itsOut.loops && (look?.sure != true || theirs != null)) else 0
                val u = if (there) share(its, itsOut, around.of, mineOut.loops && (theirs?.sure != true || look != null)) else 0
                debug?.invoke("   edge? ${t.startUs} ${bx(t.box)} of ${x.startUs} ${bx(x.box)}: $i against $u")
                if (i >= 50 && i > u) { t.edge = true; break }
                they = u >= 50
            }
            // (what is the edge of these is no line they could be a piece of)
            if (they) continue
            val over = maxOf(0, minOf(b[2], q[2]) - maxOf(b[0], q[0]) + 1).toLong() * maxOf(0, minOf(b[3], q[3]) - maxOf(b[1], q[1]) + 1)
            if ((x.ink > t.ink || !sure) && x.kind != 1 && theirs?.sure == true && here &&
                over * 4 >= minOf((b[2] - b[0] + 1L) * (b[3] - b[1] + 1), (q[2] - q[0] + 1L) * (q[3] - q[1] + 1))) { t.edge = true; break }
        }
        if (t !in tracks && pushes - t.edgeAt == 0L && t.endUs < before(before(times[timesN - 1]))) t.edgeKnown = true
        return t.edge
    }

    /** What letters that go around others are to those: which of them their [outline]; or letters with [loops], through which they are seen. Neither: the ground they stand on. */
    private class Rings(val outline: BooleanArray, val loops: Boolean)

    /**
     * What [rings] are to the letters [inner] ([of]: which of the rings goes around each). What is seen through a letter's loop is a
     * third of its height at most, however many letters with loops a word has; letters are not much less high than their outline is,
     * all in all, and half of that or more lies right beside them. (How much ink either has tells nothing: the outline of thin
     * letters has four times theirs.)
     */
    private fun rings(rings: List<IntArray>, inner: List<IntArray>, of: IntArray): Rings {
        val out = BooleanArray(rings.size)
        val own = HashMap<Int, ArrayList<IntArray>>()
        for ((n, p) in inner.withIndex()) if (of[n] >= 0) own.getOrPut(of[n]) { ArrayList() }.add(p)
        if (own.isEmpty()) return Rings(out, false)
        fun high(p: IntArray) = p.maxOf { it / w } - p.minOf { it / w } + 1
        // (a piece of the scene may hang on one of them: not by the highest of all)
        val highs = own.keys.map { high(rings[it]) }.sorted()
        if (own.values.maxOf { l -> l.maxOf(::high) } * 100 < highs[(highs.size - 1) * 3 / 4] * 45) return Rings(out, true)
        for ((k, l) in own) out[k] = beside(rings[k], l) * 2 >= rings[k].size
        return Rings(out, false)
    }

    /** How many of [ring]'s pixels lie right beside the letters [inner]. */
    private fun beside(ring: IntArray, inner: List<IntArray>): Int {
        val b = boxOf(inner); var tallest = 0
        for (p in inner) { val q = boxOf(listOf(p)); tallest = maxOf(tallest, q[3] - q[1] + 1) }
        val near = maxOf(4, tallest / 4)
        val x0 = maxOf(0, b[0] - near); val y0 = maxOf(0, b[1] - near); val bw = minOf(w - 1, b[2] + near) - x0 + 1; val bh = minOf(h - 1, b[3] + near) - y0 + 1
        // how far each pixel is from the nearest of theirs, up to there
        val d = IntArray(bw * bh) { near + 1 }
        for (p in inner) for (i in p) d[(i / w - y0) * bw + i % w - x0] = 0
        fun take(k: Int, x: Int, y: Int, dx: Int, dy: Int) { val a = x + dx; val c = y + dy; if (a in 0 until bw && c in 0 until bh) { val v = d[c * bw + a] + 1; if (v < d[k]) d[k] = v } }
        for (y in 0 until bh) for (x in 0 until bw) { val k = y * bw + x; take(k, x, y, -1, 0); take(k, x, y, 0, -1); take(k, x, y, -1, -1); take(k, x, y, 1, -1) }
        for (y in bh - 1 downTo 0) for (x in bw - 1 downTo 0) { val k = y * bw + x; take(k, x, y, 1, 0); take(k, x, y, 0, 1); take(k, x, y, 1, 1); take(k, x, y, -1, 1) }
        return ring.count { i -> val x = i % w - x0; val y = i / w - y0; x in 0 until bw && y in 0 until bh && d[y * bw + x] <= near }
    }

    /** The letters of [t] as the frame showed them that showed most of them. */
    private fun fullOf(t: Track): List<IntArray> {
        if (t.letters !== t.full && t.letters.sumOf { it.size } > t.full.sumOf { it.size }) t.full = t.letters
        return t.full
    }

    /** Which of [b]'s letters goes around each of [a]'s ([of], or -1), and the ink of [a]'s letters each of [b]'s goes around. */
    private class Inside(val of: IntArray, val ink: IntArray)

    /** A letter goes around another when three quarters of the pixels right around that are its own. */
    private fun inside(a: List<IntArray>, b: List<IntArray>): Inside {
        val r = Inside(IntArray(a.size) { -1 }, IntArray(b.size))
        for ((k, p) in b.withIndex()) for (i in p) freeOf[i] = k + 1
        val hits = HashMap<Int, Int>(); val ring = ArrayList<Int>()
        for ((k, p) in a.withIndex()) {
            hits.clear(); ring.clear()
            for (i in p) ringAt[i] = true
            for (i in p) { val x = i % w; val y = i / w
                for (d in 0 until 4) {
                    val j = when (d) { 0 -> if (x > 0) i - 1 else -1; 1 -> if (x < w - 1) i + 1 else -1; 2 -> if (y > 0) i - w else -1; else -> if (y < h - 1) i + w else -1 }
                    if (j < 0 || ringAt[j]) continue
                    ringAt[j] = true; ring.add(j); val o = freeOf[j]; if (o > 0) hits[o] = (hits[o] ?: 0) + 1
                }
            }
            for (i in p) ringAt[i] = false
            for (j in ring) ringAt[j] = false
            val most = hits.maxByOrNull { it.value } ?: continue
            if (most.value * 4 >= ring.size * 3) { r.of[k] = most.key - 1; r.ink[most.key - 1] += p.size }
        }
        for (p in b) for (i in p) freeOf[i] = 0
        return r
    }
    private val freeOf by lazy { IntArray(w * h) }

    /**
     * 3.0.60: of two trackers of one area, what the one that is not sure of its lines' look shows ([lines]: those of a look it
     * knows; [set]: all it follows then): the lines of a known look aligned as the other's are, or text by itself, come at
     * once, that stands where the other's lines do, as large as they are.
     */
    private fun few(set: List<Track>, lines: List<Track>, last: Boolean): List<Track> {
        val theirs = theirs()
        if (lines.isNotEmpty()) { val l = lines[0].look!!; if (theirs == null || l.mode == theirs.mode && Math.abs(l.at - theirs.at) <= maxOf(l.tol + theirs.tol, theirs.tall)) return lines }
        if (theirs == null && !last) return emptyList()
        return set.filter { t ->
            val d = if (t.kind != 0 || t.endUs - t.startUs < AXIS_MIN_US || t.traits.isEmpty()) null else Drawn(t.traits, t.tall, t.box)
            d != null && (if (theirs != null) (d.text || d.word && theirs.foots(t.box)) && (theirs.holds(t.box) || theirs.holds(t.rowBox)) && t.tall * 10 >= theirs.tall * 7 && t.tall * 10 <= theirs.tall * 13
                else (d.text || d.word) && Math.abs(t.box[0] + t.box[2] - w) <= t.tall)
        }
    }

    /** The other tracker's look, where that one is known to be the area's: beyond doubt, or, to the light one while it has none itself, plainly. */
    private fun theirs() = other?.looks?.filter { it.sure || it.told && !dark && !anyLook }?.maxByOrNull { it.total }

    fun finish(us: Long): List<Line> {
        for (t in ArrayList(tracks)) { t.endUs = if (t.lost > 0) t.lostAt else us; held.add(t) }
        tracks.clear()
        while (pending.isNotEmpty()) settle(pending.removeFirst(), false)
        curEnd = us
        settle(null, true)
        return drain()
    }

    /**
     * A frame whose lines are now known: the lines on screen in it (begun at or before it, not ended). Another set than
     * the last frame's ends a stretch there and begins the next. 3.0.51: what each line is — a subtitle's, or a shape of
     * the scene — is judged after ([judge]), once the subtitles' look is known: the first lines of a video wait for it.
     */
    private fun settle(r: Rec?, last: Boolean) {
        val on = if (r == null) emptyList() else known.filter { t -> t.shown && t.startUs <= r.us && (t in tracks || r.us < t.endUs) }
        val c = cur
        if (c != null && (last || !sameSet(c.set, on))) {
            c.endUs = r?.us ?: curEnd
            val before = waiting.lastOrNull()
            share(before, c)
            if (before != null && before.blend !== c.blend) before.blend?.seal()
            // (all that wait but this one: two in a row may have had one picture till now)
            if (large) for (s in waiting) { if (s.shot !== c.shot) s.shot.putAway(); if (s.blend !== c.blend) s.blend?.seal() }
            waiting.addLast(c); cur = null
        }
        if (r == null) { judgeWaiting(true); flushOut(true); return }
        curEnd = r.us
        if (on.isNotEmpty()) {
            val now = cur
            val sc = if (on.any { !it.fade || it.own }) r.score else r.all
            if (now == null) cur = Seg(r.us, r.us, on, Shot(r.argb, r.came), sc)
            else if (sc > now.score) { now.shot = Shot(r.argb, r.came); now.score = sc; now.shotUs = r.us }
            if (blendOn && ++sinceBlend >= blendN) { sinceBlend = 0; cur!!.let { x -> (x.blend ?: Blend().also { x.blend = it }).add(r.argb) } }
        }
        known.removeAll { t -> (t !in tracks && t.endUs < r.us - bridgeUs && held.none { it === t }).also { if (it) letGo(t) } }
        judgeWaiting(false)
        flushOut(false)
    }
    private var curEnd = 0L

    /** A line over for good: its frames are let go; what is kept of it is enough to judge it. */
    private fun letGo(t: Track) {
        // once the look is sure only what was judged a line, or other text, tells more of it
        if (t.toTeach && t.state != PART && t.state != STANDS) teach(t)
        t.toTeach = false
        if (looksOn && t.cells == null) t.cells = t.anchor.patches
        t.anchor = noGroup; t.last = noFrame; t.still = null; t.stillLum = null; t.stillCame = null
    }
    private val noFrame = Frame(0, IntArray(0), IntArray(0))
    private val noGroup = Group(noFrame, emptyList())

    /** Stretches whose lines are not judged yet: those of the first lines of a video, until the subtitles' look is known. */
    private val waiting = ArrayDeque<Seg>()

    /**
     * 3.0.61: the way out of the stretches: joined with those that go on with them, then kept a little ([ship]). In an area
     * higher than a subtitle's usual one there are two: the lines on the subtitles' rows, and those away from them (a song's
     * words at the top of the picture), each with stretches of their own: what comes and goes up there cuts no line below.
     */
    private inner class Lane { var joined: Seg? = null; val outbox = ArrayList<Seg>() }
    private val lanes = if (usual < h) listOf(Lane(), Lane()) else listOf(Lane())
    /** The look most of the subtitles' lines are of. */
    private fun main(): Look? = looks.filter { it.known && it.fades == fading }.maxByOrNull { it.total }
    /** The rows on which the subtitles' lines end (the first and the last), in an area higher than their usual one, once they are known; null: any. */
    fun rows(): IntArray? = if (usual < h) main()?.takeIf { it.sure }?.rows(usual) else null
    /** Whether what is in [b] ends on them; while they are not known: on the lowest rows of the area, as many as are usual. */
    private fun onRows(b: IntArray) = main()?.near(b, usual) ?: (b[3] >= h - usual)
    /** The rows of a high area by which text in [b], its letters [tall] at most, is to be read ([Line.rows]). */
    private fun rowsAround(b: IntArray, tall: Int): IntArray {
        val m = main()
        if (onRows(b)) { val end = minOf(h - 1, if (m == null) h - 1 else maxOf(b[3], m.foot) + tall); return intArrayOf(maxOf(0, minOf(b[1] - tall, end - usual + 1)), end) }
        // (a line has another right over or under it at the most: two and a half letters' height; the subtitles' rows are not its)
        val below = m?.rows(usual)?.get(0) ?: (h - usual)
        return intArrayOf(maxOf(0, b[1] - tall * 5 / 2), minOf(h - 1, b[3] + tall * 5 / 2).let { if (b[3] < below) minOf(it, maxOf(b[3] + tall / 2, below - 1)) else it })
    }

    /** Two stretches in a row with the same text on screen (shapes of the scene alone changed) keep one picture, the better. */
    private fun share(a: Seg?, b: Seg) {
        if (a == null || !looksOn || a.endUs != b.startUs) return
        // (over the lines' rows, while these are not known, only what is text by itself: every shape of the scene up there would keep a picture)
        fun text(s: Seg) = s.set.filter { it.traits.size >= 4 && it.box[2] - it.box[0] + 1 >= 2 * it.tall && (usual >= h || anyLook || onRows(it.box) || textItself(it)) }
        val x = text(a)
        if (x.isEmpty() || !sameSet(x, text(b))) return
        val best = if (b.score > a.score) b else a
        a.shot = best.shot; b.shot = best.shot; a.shotUs = best.shotUs; b.shotUs = best.shotUs
        val p = a.blend; val q = b.blend
        if (p == null) a.blend = q else { if (q != null) p.take(q); b.blend = p }
    }
    /** Pictures the waiting stretches hold. */
    private fun held(): Int { var n = 0; var last: Shot? = null; for (s in waiting) { if (s.shot !== last) n++; last = s.shot }; return n }

    private fun judgeWaiting(all: Boolean) {
        while (waiting.isNotEmpty() && (all || held() > WAIT_MAX || waiting.size > WAIT_ALL || (if (dark) sure || other?.sure == true else anyLook || other?.sure == true) && !unsure(waiting.first()))) {
            val s = waiting.removeFirst()
            if (lanes.size > 1 && !anyLook) {
                // before the lines' look is known, what is over their rows is judged by itself, and is a line where it is text by itself:
                // the rows below are judged as an area of the usual height is
                val (low, high) = s.set.partition { onRows(it.box) }
                for ((lane, part) in listOf(low, high.filter { textItself(it) }).withIndex()) goOn(lanes[lane], s.of(part, lane == 1).also { it.set = judge(it, all) })
                continue
            }
            s.set = judge(s, all)
            if (lanes.size == 1) { goOn(lanes[0], s); continue }
            val off = s.set.filter { it.state == LINE && !onRows(it.box) }
            goOn(lanes[0], if (off.isEmpty()) s else s.of(s.set.filter { t -> off.none { it === t } }, false))
            goOn(lanes[1], s.of(off, true))
        }
        if (all) for (l in lanes) { l.joined?.let { ship(l, it) }; l.joined = null }
    }

    /** The stretch [s] after the last of its [lane]: the same lines go on, or another set of them. */
    private fun goOn(lane: Lane, s: Seg) {
        val j = lane.joined
        if (j != null && j.endUs == s.startUs && sameSet(j.set, s.set)) {
            j.endUs = s.endUs
            j.join(s)
            return
        }
        if (j != null) ship(lane, j)
        lane.joined = if (s.set.isEmpty()) null else s
    }

    /**
     * The lines that make stretch [s] what it is: another set of them is another picture.
     * Before the subtitles' look is known, those that came at once decide; a time with only lines that did not (credits
     * fading in and out, letters regrouped, a line left alone when the other of its subtitle went) is one stretch however
     * they change — 3.0.25: unless none of them may make a picture ([Track.shown]): shapes of the scene only, no stretch.
     * 3.0.51: once it is known, the lines drawn in it decide, and nothing else cuts them; other text makes a picture when
     * no such line is on screen.
     */
    private fun judge(s: Seg, last: Boolean): List<Track> {
        val set = if (looksOn && (standing.any || other != null)) s.set.filter { !stood(it) && !edge(it) } else s.set
        if (set.isEmpty()) return set
        val doubt = other != null && !sure && (dark || theirs() != null)
        debug?.invoke("judge ${s.startUs}-${s.endUs} doubt $doubt " + s.set.joinToString(" ") { t -> "[${t.startUs} ${bx(t.box)} state ${t.state} edge ${t.edge} look ${ownLook(t)?.let { "${it.r},${it.g},${it.b}${if (it.sure) " sure" else if (it.known) " known" else ""}" }}]" })
        if (!anyLook && doubt) return few(set, emptyList(), last).also { s.text = it }
        if (!anyLook) {
            s.text = if (fewLines) set.filter { textItself(it) } else set
            return if (fewLines) alone(s.text) else set.filter { !it.fade }.ifEmpty { listOf(fadedMark) }
        }
        val lines = ArrayList<Track>()
        // those that come as the subtitles do first: a credit that faded in never stands in the way of one that came at once
        fun aside(t: Track) = (ownLook(t)?.fades ?: t.faded) != fading
        // (and of those, lines of a look that is sure)
        for (t in set.sortedWith(compareBy({ aside(it) }, { ownLook(it)?.sure != true }, { it.startUs }, { -it.ink }))) {
            if (t.state == NEW) t.state = stateOf(t, lines)
            if (t.state == LINE) lines.add(t)
        }
        if (doubt) return few(set, lines.filter { aside(it) == aside(lines[0]) }, last).also { s.text = it }
        if (lines.isNotEmpty()) return lines.filter { aside(it) == aside(lines[0]) }
        if (dark) return emptyList()
        s.text = set.filter { textAlone(it) }
        return alone(s.text)
    }

    /** What a stretch with [text] in it, and no line of the subtitles' own, is: the text that came at once, or a time with other text. */
    private fun alone(text: List<Track>) = text.filter { !it.fade }.ifEmpty { if (text.isEmpty()) emptyList() else listOf(fadedMark) }

    /** A line that shows it is text with nothing learned before it: letters of one colour, drawn flat, in a row; or a word in the middle. */
    private fun textItself(t: Track): Boolean = t.traits.isNotEmpty() && Drawn(t.traits, t.tall, t.box).let { it.text || it.word }

    /**
     * What a line that comes while [lines] are on screen is: a line of its own, or no line: letters of another look
     * (OTHER), a part of a line there (PART; on its rows: a subtitle is never drawn over another) or a shape of the scene
     * in the subtitles' colour — beside their alignment, or away from the lines there; ALONE: one that came by itself, off
     * the alignment: a picture while no line is on screen, and never cuts one.
     */
    private fun stateOf(t: Track, lines: List<Track>): Int {
        val l = ownLook(t)
        val there = lines.filter { o -> o in tracks || o.endUs - t.startUs >= OVER_US }
        // on its rows, or letters that were there already: nothing that came now
        if (there.any { o -> rowsOver(t.box, o.box) } || t.kind == 1 && there.isNotEmpty()) return PART
        // text of another look, or of one seen in a few lines only, goes with a line of the subtitles' own, and never cuts it
        if (l == null || !l.sure && there.any { it.look?.sure == true }) return OTHER
        val centred = l.holds(t.box) || l.holds(t.rowBox)
        val letters = t.traits.count { it[T_INK] * 20 >= l.tall * l.tall }
        if (dark && letters == 0) return PART   // specks: the loops of light letters, a scene's
        // (3.0.60: [Track.off] was told when it began, and the first lines' alignment may not have been known then)
        if (there.isEmpty()) return if (centred || letters >= 3 && !t.off && !l.beside(t.box)) LINE else ALONE
        // several letters in a row, or a word or two with their dots, are text; a letter or two are a line only where the
        // subtitle's other line would be
        if (letters >= 5 || t.traits.size >= 4 && t.box[2] - t.box[0] + 1 >= 2 * l.tall) return if (centred || !t.off) LINE else PART
        val near = there.minOf { o -> maxOf(t.box[1] - o.box[3], o.box[1] - t.box[3]) }
        return if ((l.exact(t.box) || l.exact(t.rowBox)) && (near * 10 <= l.tall * 12 || l.foots(t.box))) LINE else PART
    }

    /** Boxes on the same rows: a third of the lower one's height or more. */
    private fun rowsOver(a: IntArray, b: IntArray) = (minOf(a[3], b[3]) - maxOf(a[1], b[1]) + 1) * 3 >= minOf(a[3] - a[1], b[3] - b[1]) + 1

    /**
     * A line that is none of the subtitles' own, with none of them on screen: whether it makes a picture. Several letters
     * of one colour in a row are text, whatever their look (the more of them, the less even they need be: thin small
     * letters are mostly edge). A letter or two may be a short line in a new colour, or a shape of the scene: they are a
     * line when of the subtitles' size, bright, drawn flat and come at once — and, once their look is sure, where a
     * subtitle would be: on its alignment and its rows.
     */
    private fun textAlone(t: Track): Boolean {
        val l = looks.filter { it.known }.maxByOrNull { it.total } ?: return true
        val big = t.traits.filter { it[T_INK] * 20 >= t.tall * t.tall }
        // it came over a line there: whatever it is, it is no text of its own
        if (t.state == PART && !t.own) return false
        val wide = t.box[2] - t.box[0] + 1; val high = t.box[3] - t.box[1] + 1
        // of the subtitles' look, off their alignment: a whole line of text; or, on their rows and come at once, a word near
        // it or the letters seen of a line whose others the scene behind hides (a light one: «انتظر قليلًا» in yellow on it)
        if (t.state == ALONE) return !l.sure || big.size >= 5 && wide >= 3 * t.tall ||
            t.kind == 0 && t.tall * 10 >= l.high * 7 && l.foots(t.box) &&
            (l.about(t.box) || big.size >= 3 && wide * 2 >= 5 * l.tall || big.size >= 2 && wide >= 3 * l.tall && l.across(t.box))
        val c = colourOf(t.traits)
        fun even(most: Int) = big.filter { it[T_STD] <= most && maxOf(Math.abs(it[0] - c[0]), Math.abs(it[1] - c[1]), Math.abs(it[2] - c[2])) <= 2 * LOOK_NEAR }
        if (t.tall * 100 > l.tall * 145 || t.tall * 2 < l.high) return false
        if (even(maxOf(TEXT_FLAT, 2 * l.flat)).size >= 5 && wide >= 3 * t.tall || even(TEXT_THIN).size >= 12 && wide >= 6 * t.tall) return true
        return !t.fade && t.state != PART && t.tall * 10 >= l.high * 7 && wide * 2 >= high && maxOf(c[0], c[1], c[2]) * 3 >= maxOf(l.r, l.g, l.b) * 2 &&
            even(maxOf(TEXT_FLAT, l.flat)).sumOf { it[T_INK] } * 10 >= t.ink * 7 && (!l.sure || (l.holds(t.box) || l.holds(t.rowBox)) && l.foots(t.box))
    }

    private fun sameSet(a: List<Track>, b: List<Track>) = a.size == b.size && a.all { x -> b.any { it === x } }

    /**
     * A stretch done: the same lines again after a gap shorter than the bridge (a flash, letters lost a moment)
     * make one stretch with the one before; a stretch of a frame or two whose lines are all in the one before or
     * after (the second line of a subtitle a frame late) joins it.
     */
    private fun ship(lane: Lane, s: Seg) {
        val outbox = lane.outbox
        // 3.0.25: a moment with only lines that did not come at once (a shape of the scene there already, left
        // when a subtitle went) is no picture: 2 to 10 frames of the scene between two subtitles of Lucky Star
        // (3.0.51: nor any moment of other text or shapes alone)
        if ((s.set.size == 1 && s.set[0] === fadedMark || anyLook && s.set.none { it.state == LINE || it.state == NEW }) && s.endUs - s.startUs < BG_MIN_US) return
        val prev = outbox.lastOrNull()
        // 3.0.51: its letters' own pixels were there before they were seen as letters ([shownFrom])
        val from = s.set.maxOf { it.fromUs }
        if (s.set[0] !== fadedMark && from < s.startUs && s.set.maxOf { it.startUs } == s.startUs) {
            // 3.0.64: what was there before it, in another place, and goes on beside it was there without it till then only
            if (prev != null && prev.endUs == s.startUs && from > prev.startUs && prev.set.all { x -> x === fadedMark || x.endUs > s.startUs &&
                    s.set.none { n -> n.startUs == s.startUs && n.box[0] <= x.box[2] && x.box[0] <= n.box[2] && n.box[1] <= x.box[3] && x.box[1] <= n.box[3] } }) prev.endUs = from
            s.startUs = maxOf(from, prev?.endUs ?: 0L)
        }
        if (prev != null && sameSet(prev.set, s.set) && s.startUs - prev.endUs <= bridgeUs) {
            prev.endUs = s.endUs
            prev.join(s)
            return
        }
        if (prev != null && prev.endUs == s.startUs) {
            if (s.endUs - s.startUs < SNAP_US && s.set.all { x -> prev.set.any { it === x } }) { prev.endUs = s.endUs; return }
            // 3.0.51: or one whose lines hold these: two subtitles on screen together for a moment, the next begins where it comes
            if (prev.endUs - prev.startUs < SNAP_US && (prev.set.all { x -> s.set.any { it === x } } || looksOn && s.set.all { x -> prev.set.any { it === x } })) {
                outbox.removeAt(outbox.size - 1); s.startUs = prev.startUs
            }
        }
        outbox.add(s)
    }

    /** Stretches that can no longer join the next come out. */
    private fun flushOut(all: Boolean) = lanes.forEach { flushOut(it.outbox, all) }

    private fun flushOut(outbox: ArrayList<Seg>, all: Boolean) {
        val keep = if (all) 0 else 1
        while (outbox.size > keep) {
            val s = outbox.removeAt(0)
            // 3.0.51: no line is on screen for less than [CONFIRM_US]: a frame or two that joined neither side is none
            if (looksOn && s.endUs - s.startUs < SNAP_US) continue
            val real = s.set.filter { it !== fadedMark }
            val box = if (real.isEmpty()) intArrayOf(0, 0, w - 1, h - 1) else
                intArrayOf(real.minOf { it.box[0] }, real.minOf { it.box[1] }, real.maxOf { it.box[2] }, real.maxOf { it.box[3] })
            val end = maxOf(s.endUs, s.startUs + 1)
            out.add(Line(s.startUs, end, s.shot.argb, s.score, box, s.shotUs, before(s.startUs), maxOf(before(end), s.startUs),
                s.blend?.takeIf { it.n >= BLEND_MIN }?.picture(),
                real.filter { it.traits.isNotEmpty() }.map { t -> colourOf(t.traits) + intArrayOf(t.tall) + t.box },
                if (real.isEmpty()) emptyList() else standing.here().map { it.box },
                s.set.any { it.state == LINE } && !s.away,
                s.set.any { it.state == LINE } && s.set.none { t -> t.state == LINE && t.look?.beside(t.box) != true },
                s.set.none { it.state == LINE } && !s.away && real.ifEmpty { s.text }.any { placed(it) }, s.away,
                (if (s.set.any { it.state == LINE }) real else s.text.filter { t -> t.startUs <= s.shotUs && (t in tracks || s.shotUs < t.endUs) }).map { it.letters },
                if (usual >= h || real.isEmpty()) null else rowsAround(box, real.maxOf { it.tall }), s.shot.came))
        }
    }

    /** Whether [t], whatever look it is drawn in, stands where a line of the subtitles would: by their look, or while that is not known in the middle, on the lowest rows. */
    private fun placed(t: Track): Boolean = main()?.let { m -> (m.holds(t.box) || m.holds(t.rowBox)) && m.foots(t.box) } ?: (Math.abs(t.box[0] + t.box[2] - w) <= maxOf(2 * t.tall, w / 20) && onRows(t.box))

    private fun drain(): List<Line> { val r = out.sortedBy { it.startUs }; out.clear(); return r }

    private fun begin(c: Cand, now: Frame) {
        var anchor = if (c.kept.ink >= minInk) c.kept else c.first
        val start = c.first.f.us
        // 3.0.51: letters first seen while the line was fading in: their colour is the one they have now
        if (looksOn && anchor.f !== now && !anchor.patches.all { p -> on(p, anchor.f.argb, now) }) anchor = Group(now, anchor.patches)
        // letters most of which an open line already holds are part of it, not a line of their own (3.0.23 made
        // «حدث؟» a line beside «ماذا حدث؟»); two waiting lines that held the same letters: the first is the line
        if (tracks.any { t -> onGroup(anchor, t.anchor) * 2 >= anchor.ink }) return
        // a line whose letters lie under this one's ends where it begins: a new line in place of it, or added to it
        for (p in anchor.patches) for (i in p) scratch[i] = true
        for (t in ArrayList(tracks)) {
            if (t.born == pushes) continue
            var under = 0
            for (p in t.anchor.patches) for (i in p) if (scratch[i]) under++
            if (under * 2 >= t.anchor.ink) {
                tracks.remove(t)
                // one that began less than a line's confirmation before it was the same letters read another way
                // (the place they were in changed while both waited): no line of its own
                if (start - t.startUs >= confirmN * frameUs - frameUs / 2) { t.endUs = start; held.add(t); learn(t) }
                t.last = t.last.bare()
                debug?.invoke("${now.us} closed ${t.startUs} by new ${start} under $under of ${t.anchor.ink}")
            }
        }
        for (p in anchor.patches) for (i in p) scratch[i] = false
        // the same letters back within the bridge: the line that left, again
        val back = held.lastOrNull { start - it.endUs in 0..bridgeUs && sameGroup(it.anchor, anchor) }
        if (back != null) { held.remove(back); back.lost = 0; back.endUs = now.us; back.last = now; back.born = pushes; tracks.add(back); return }
        // 3.0.51: letters of a line first seen a frame or two before these (it is fading in, or the first frame after a cut is
        // blurred): one line, all of it
        if (looksOn) {
            val mate = tracks.firstOrNull { o -> o.born != 0L && start - o.startUs in 0..JOIN_US && o.kind != 1 && oneLine(o, anchor, now) }
            // (3.0.64: a line in the subtitles' look, or in the one colour followed here, stays what it is: shapes of a scene that changed just as it came
            // are not its letters)
            val more = if (mate == null) emptyList() else anchor.patches.map { traitsOf(it, now.argb, w) }
            if (mate != null && (ownLook(mate) != null && lookOf(mate.traits + more, maxOf(mate.tall, tallOf(anchor)), mate.faded) == null || light >= 0 && ofLight(mate.traits) >= 9 && ofLight(more) < 7)) debug?.invoke("${now.us} kept apart ${mate.startUs} from $start box ${bx(anchor.box)}")
            else if (mate != null) {
                mate.anchor = Group(now, mate.anchor.kept(now, mate.last) + anchor.patches).keepLetters(); mate.last = now; mate.endUs = now.us; mate.lost = 0
                mate.box = mate.anchor.box; mate.ink = mate.anchor.ink; mate.tall = tallOf(mate.anchor); mate.rowBox = rowOf(mate.anchor)
                mate.traits = mate.anchor.patches.map { traitsOf(it, now.argb, w) }; mate.lookAt = -1; ownLook(mate)
                if (!mate.faded) { mate.off = offAxis(mate.box, mate.tall) && offAxis(mate.rowBox, mate.tall); mate.fade = mate.inner || mate.off; mate.shown = !mate.off || textSized(mate.tall) || mate.own }
                debug?.invoke("${now.us} joined ${mate.startUs} by $start box ${bx(mate.box)}")
                return
            }
        }
        val t = Track(anchor, start, now).also { it.endUs = now.us; it.born = pushes }
        t.tall = tallOf(anchor)
        // its letters' traits as the frame that began it shows them: the first one after a cut may be blurred
        t.traits = anchor.patches.map { traitsOf(it, now.argb, w) }
        t.ramp = rampOf(anchor, start)
        // letters inside the box of a line on screen are that line's, grouped anew (after a scene cut «هنا» of
        // «هناك» and «مباشر ع» of «المباشر على» came out as lines of their own), not a line that came
        val kind = fadedIn(t.ramp)
        // 3.0.35: letters there already, where a line that came at once left a moment ago while its own letters
        // stayed on screen, are that line again, seen as other shapes: the scene behind took part of its outline
        // (Lucky Star's pink «أنا ماليّ» over a scene cut came out in two pictures with a hole between them, and
        // «الاستنتاج» over a moving dress ended half a second early). Its letters' own pixels never left, so it
        // never ended: it goes on with these shapes. A new subtitle in its place changes those pixels.
        if (kind == 1) {
            val again = held.lastOrNull { o -> subtitleLike(o) && start - o.endUs <= bridgeUs && samePlace(o.anchor, anchor) && stayed(o) }
            if (again != null) {
                held.remove(again); again.anchor = anchor.keepLetters(); again.box = anchor.box; again.ink = anchor.ink; again.lost = 0; again.endUs = now.us; again.last = now; again.born = pushes
                tracks.add(again)
                debug?.invoke("${now.us} again ${again.startUs} as $start ink ${anchor.ink} box ${bx(anchor.box)}")
                return
            }
        }
        // letters there already are what they were: those of a credit that faded in, regrouped, are a credit
        t.faded = kind == 2 || (kind == 1 && (tracks + held).any { o -> o !== t && o.faded && onGroup(anchor, o.anchor) * 2 >= anchor.ink })
        t.kind = kind
        t.inner = tracks.any { o -> o !== t && (!o.fade || o.own) && inside(anchor.box, o.anchor.box) }
        // 3.0.25: one away from the subtitles' alignment (judged alone and with the new letters on its row: off only
        // when both are) is no subtitle line: it does not cut one (a hand and a striped sleeve moving above «أنا
        // آكلها حسب الطبقات…» of a Lucky Star episode cut it in nine)
        val tall = t.tall
        t.rowBox = rowOf(anchor)
        t.off = !t.inner && offAxis(anchor.box, tall) && offAxis(t.rowBox, tall)
        // alone it makes a picture when on the alignment; off it, only a line that came at once with letters of
        // the subtitles' size (a part of one whose rest the scene hid) — a shape of the scene there already, or a
        // credit fading in at the side, does not
        t.shown = !t.off || (kind == 0 && textSized(tall))
        t.fade = t.faded || kind == 1 || t.inner || t.off
        if (kind == 2) t.dueUs = now.us + 100_000L
        ownLook(t)
        if (t.own && !t.shown) t.shown = true
        // (3.0.63: letters there already that came within the frames kept came then: a short word whose outline the film's coding hid for a frame or two)
        val shown = shownFrom(anchor, start)
        if (kind != 1 || shown > lumUs.first()) t.fromUs = shown
        if (!t.fade && t.shown) t.row = lineOf(t)
        debug?.invoke("${now.us} begin $start ink ${anchor.ink} box ${bx(anchor.box)} fade ${t.fade} off ${t.off}${if (t.shown) "" else "H"} ramp " + t.ramp.joinToString(" ") { "%.2f".format(it) })
        tracks.add(t); known.add(t)
        anchor.keepLetters()
    }

    /** Whether [a], just begun, and line [o] are one place of text of one colour (and one look, once looks are known). */
    private fun oneLine(o: Track, a: Group, now: Frame): Boolean {
        val b = a.box; val c = o.box; val m = maxOf(o.tall, tallOf(a))
        if (b[0] > c[2] + 4 * m || c[0] > b[2] + 4 * m || b[1] > c[3] + m || c[1] > b[3] + m) return false
        val mine = o.anchor.kept(now, o.last)
        if (mine.isEmpty()) return false
        if (anyLook) { val x = a.patches.map { traitsOf(it, now.argb, w) }.maxByOrNull { it[T_INK] }?.let { lookOf(it) }; if (x !== o.look) return false }
        val all = placesOf(groupsOf(mine + a.patches, now.argb, now.mask, o.look?.high ?: 0))
        return all.any { pl -> pl.any { p -> mine.any { it === p } } && pl.sumOf { p -> if (a.patches.any { it === p }) p.size else 0 } * 10 >= a.ink * 7 }
    }

    /**
     * 3.0.51: the first frame that shows these letters: from [start], the first in which they were seen as letters, back
     * through the luminance kept, while their pixels and the outline right around them are drawn as they are now — the
     * same pattern (correlation of 0.8 or more), at a sixth of its contrast or more. The first frame after a scene cut may be too
     * blurred to be read as letters, and a line may fade in; either way it is on screen from there.
     */
    private fun shownFrom(a: Group, start: Long): Long {
        val k = lumUs.indexOf(start)
        if (k < 1) return start
        for (p in a.patches) for (i in p) scratch[i] = true
        val at = ArrayList<Int>(a.ink * 2)
        for (p in a.patches) for (i in p) {
            at.add(i)
            val x = i % w; val y = i / w
            for (dy in -2..2) for (dx in -2..2) { val xx = x + dx; val yy = y + dy
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                val j = yy * w + xx
                if (!scratch[j] && !ringAt[j]) { ringAt[j] = true; at.add(j) } }
        }
        for (p in a.patches) for (i in p) scratch[i] = false
        for (i in at) ringAt[i] = false
        if (cameRing.size != lumRing.size) return shownIn(lumRing, at, k, start)
        // (each of its rows for itself, and the last to come: letters of another line that stand over it all along say nothing of when it came)
        val rows = a.bands.filter { it[2] * 4 >= a.ink }.map { b -> at.filter { it / w in b[0] - 2..b[1] + 2 } }.ifEmpty { listOf(at) }
        val seen = rows.maxOf { shownIn(lumRing, it, k, start) }; val came = rows.maxOf { shownIn(cameRing, it, k, start) }
        // (what was there all the while did not come)
        return if (came > lumUs.first()) minOf(seen, came) else seen
    }
    /** ...in [ring]: the frames followed, or the same as they came; [at]: the letters' pixels and their outline's; [k]: where [start] is in it. */
    private fun shownIn(ring: ArrayDeque<ByteArray>, at: List<Int>, k: Int, start: Long): Long {
        val ref = ring.last()
        val n = at.size
        var mr = 0.0; for (i in at) mr += ref[i].toInt() and 255; mr /= n
        var vr = 0.0; for (i in at) { val d = (ref[i].toInt() and 255) - mr; vr += d * d }
        if (vr < 1.0) return start
        var from = start
        for (j in k - 1 downTo 0) {
            val l = ring.elementAt(j)
            var m = 0.0; for (i in at) m += l[i].toInt() and 255; m /= n
            var v = 0.0; var c = 0.0
            for (i in at) { val d = (l[i].toInt() and 255) - m; v += d * d; c += d * ((ref[i].toInt() and 255) - mr) }
            debug?.invoke("shown ${lumUs[j]} alike %.2f share %.2f${if (ring === cameRing) " as it came" else ""}".format(c / Math.sqrt(maxOf(1.0, v * vr)), c / vr))
            if (v < 1.0 || c < 0.8 * Math.sqrt(v * vr) || c < vr / 6) break
            from = lumUs[j]
        }
        return from
    }

    private val ringAt = BooleanArray(w * h)
    private var nowBoxes: List<IntArray>? = null   // this frame's lines of letters no open line holds (lazily): box, tall, r, g, b
    private var nowFree: List<IntArray> = emptyList()
    private var nowArgb = IntArray(0)
    private var nowMask: IntArray? = null

    /**
     * The row [g] lies in: it and every line of this frame's letters no open line holds on its rows (half of the
     * lower one's height or more), of its colour and font size, joined — the words of a new line the scene parted,
     * judged as the line they are; a line on screen is not joined (a shape of the scene beside it is judged alone),
     * nor a shape of another colour or size.
     */
    private fun rowOf(g: Group): IntArray {
        val b = g.box
        val r = b.copyOf()
        val boxes = nowBoxes ?: (if (nowMask == null) emptyList() else groupsOf(nowFree, nowArgb, nowMask).map { t ->
            intArrayOf(t.box[0], t.box[1], t.box[2], t.box[3], t.th, t.r, t.g, t.b) }).also { nowBoxes = it }
        val tall = tallOf(g)
        var cr = 0L; var cg = 0L; var cb = 0L; var cn = 0
        val px = g.argb()
        for (p in g.patches) for (i in p) { val c = px[i]; cr += (c shr 16) and 255; cg += (c shr 8) and 255; cb += c and 255; cn++ }
        cn = maxOf(1, cn)
        for (o in boxes) {
            val rows = minOf(b[3], o[3]) - maxOf(b[1], o[1]) + 1
            if (rows * 2 < minOf(b[3] - b[1], o[3] - o[1]) + 1) continue
            if (maxOf(tall, o[4]) * 2 > minOf(tall, o[4]) * 3) continue
            if (Math.abs(o[5] - (cr / cn).toInt()) + Math.abs(o[6] - (cg / cn).toInt()) + Math.abs(o[7] - (cb / cn).toInt()) > LINE_COLOUR) continue
            r[0] = minOf(r[0], o[0]); r[2] = maxOf(r[2], o[2])
        }
        return r
    }

    /**
     * 3.0.35: a line that may go on unseen ([present]) or be found again ([stayed]): one that came at once, and
     * (once the subtitles' alignment is known) on it — its own centre or edge there, or its line's when it began
     * ([lineOf]: a word of a line that came a frame after the rest, «قم» of Lucky Star's «قم بالأفضل»), not only
     * crossing it — with letters of their size; not a shape of the scene that came at once (the edges of desks
     * above an A-Channel subtitle, 87 px off its centre, came back as a picture of their own between two subtitles).
     */
    private fun subtitleLike(t: Track): Boolean {
        t.look?.let { l -> return l.holds(t.box) || l.holds(t.rowBox) }
        if (t.fade || t.off || !t.shown) return false
        if (!axisOn || axisMode < 0) return true
        return (onAxis(t.anchor.box) || t.row?.let { onAxis(it) } == true) && textSized(tallOf(t.anchor))
    }

    /**
     * 3.0.35: the line [t] began in: its row ([rowOf]) and the lines on screen on its rows (half of the lower
     * one's height or more), of its colour and font size — a word that came a frame after the rest of its line.
     */
    private fun lineOf(t: Track): IntArray {
        val g = t.anchor
        val r = rowOf(g)
        val b = g.box
        val tall = tallOf(g)
        val c = colourOf(g)
        for (o in tracks) {
            if (o === t || o.fade || !o.shown) continue
            val ob = o.anchor.box
            val rows = minOf(b[3], ob[3]) - maxOf(b[1], ob[1]) + 1
            if (rows * 2 < minOf(b[3] - b[1], ob[3] - ob[1]) + 1) continue
            val ot = tallOf(o.anchor)
            if (maxOf(tall, ot) * 2 > minOf(tall, ot) * 3) continue
            val oc = colourOf(o.anchor)
            if (Math.abs(oc[0] - c[0]) + Math.abs(oc[1] - c[1]) + Math.abs(oc[2] - c[2]) > LINE_COLOUR) continue
            r[0] = minOf(r[0], ob[0]); r[2] = maxOf(r[2], ob[2])
        }
        return r
    }

    /** A box whose own centre (or edge) lies on the subtitles' alignment, to the tolerance of [offAxis]. */
    private fun onAxis(b: IntArray): Boolean {
        val tl = maxOf(2 * axisTol, (b[2] - b[0] + 1) / 4)
        return Math.abs(axisOf(axisMode, b[0], b[2]) - axisAt) <= (if (axisMode == 1) 2 * tl else tl)
    }

    /**
     * 3.0.35: two groups of letters in one place: their boxes share half of each or more (not a word of a line
     * that stands for the whole of it), and their letters are of one colour (within [LINE_COLOUR]).
     */
    private fun samePlace(a: Group, b: Group): Boolean {
        val ix = minOf(a.box[2], b.box[2]) - maxOf(a.box[0], b.box[0]) + 1
        val iy = minOf(a.box[3], b.box[3]) - maxOf(a.box[1], b.box[1]) + 1
        if (ix <= 0 || iy <= 0) return false
        val area = { g: Group -> (g.box[2] - g.box[0] + 1).toLong() * (g.box[3] - g.box[1] + 1) }
        if (ix.toLong() * iy * 2 < maxOf(area(a), area(b))) return false
        val ca = colourOf(a); val cb = colourOf(b)
        return Math.abs(ca[0] - cb[0]) + Math.abs(ca[1] - cb[1]) + Math.abs(ca[2] - cb[2]) <= LINE_COLOUR
    }

    private fun colourOf(g: Group): IntArray {
        var r = 0L; var gg = 0L; var b = 0L; var n = 0
        val px = g.argb()
        for (p in g.patches) for (i in p) { val c = px[i]; r += (c shr 16) and 255; gg += (c shr 8) and 255; b += c and 255; n++ }
        n = maxOf(1, n)
        return intArrayOf((r / n).toInt(), (gg / n).toInt(), (b / n).toInt())
    }

    /**
     * 3.0.35: a line that ended whose letters never left: the luminance of its letters' inner pixels (all four
     * neighbours letters too, so nothing of the scene around them) moved 15 of 255 or less, on average, in every
     * frame since its last one, as [rampOf] measures letters there already. False when those frames are no longer
     * kept, or the letters have no inner pixels.
     */
    private fun stayed(t: Track): Boolean {
        val a = t.anchor
        val k0 = lumUs.indexOfLast { it < t.endUs }
        if (k0 < 0) return false
        for (p in a.patches) for (i in p) scratch[i] = true
        val core = ArrayList<Int>()
        for (p in a.patches) for (i in p) { val x = i % w; val y = i / w
            if (x > 0 && x < w - 1 && y > 0 && y < h - 1 && scratch[i - 1] && scratch[i + 1] && scratch[i - w] && scratch[i + w]) core.add(i) }
        for (p in a.patches) for (i in p) scratch[i] = false
        if (core.isEmpty()) return false
        val base = lumRing.elementAt(k0)
        for (j in k0 + 1 until lumRing.size) {
            val l = lumRing.elementAt(j)
            var m = 0L
            for (i in core) m += Math.abs((l[i].toInt() and 255) - (base[i].toInt() and 255))
            if (m > 15L * core.size) return false
        }
        return true
    }

    /**
     * 3.0.35: line [t], not seen in this frame ([lum]), still on screen: the luminance of its letters' inner pixels
     * (all four neighbours letters too) and, apart, of the pixels right around them (their outline) moved 10 of
     * 255 or less on average from the last frame that showed it. A new line in its place, the line gone or fading
     * out changes them; the scene behind it does not.
     */
    private fun present(t: Track, lum: ByteArray): Boolean {
        if (!seenLast(t)) return false
        val idx = t.still!!; val ref = t.stillLum!!; val n = t.stillN
        var dc = 0L; var de = 0L
        for (q in 0 until n) dc += Math.abs((lum[idx[q]].toInt() and 255) - ref[q])
        for (q in n until idx.size) de += Math.abs((lum[idx[q]].toInt() and 255) - ref[q])
        return dc <= 10L * n && de <= 10L * (idx.size - n)
    }

    /** The pixels of [t] as the last frame that showed it had them ([Track.still]); false when that frame is not kept any more, or it is too small. */
    private fun seenLast(t: Track): Boolean {
        if (t.still != null) return true
        val k = lumUs.indexOf(t.last.us)
        if (k < 0) return false
        val base = lumRing.elementAt(k)
        val a = t.anchor
        for (p in a.patches) for (i in p) scratch[i] = true
        val core = ArrayList<Int>(); val edge = ArrayList<Int>()
        for (p in a.patches) for (i in p) {
            val x = i % w; val y = i / w
            if (x > 0 && x < w - 1 && y > 0 && y < h - 1 && scratch[i - 1] && scratch[i + 1] && scratch[i - w] && scratch[i + w]) core.add(i)
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                val j = yy * w + xx
                if (!scratch[j] && !ringAt[j]) { ringAt[j] = true; edge.add(j) }
            }
        }
        for (p in a.patches) for (i in p) scratch[i] = false
        for (j in edge) ringAt[j] = false
        if (core.size < 10 || edge.size < 10) return false
        val idx = IntArray(core.size + edge.size)
        for ((n, i) in core.withIndex()) idx[n] = i
        for ((n, j) in edge.withIndex()) idx[core.size + n] = j
        t.still = idx; t.stillN = core.size
        t.stillLum = IntArray(idx.size) { base[idx[it]].toInt() and 255 }
        if (cameRing.size == lumRing.size) cameRing.elementAt(k).let { l -> t.stillCame = IntArray(idx.size) { l[idx[it]].toInt() and 255 } }
        return true
    }

    /**
     * 3.0.51: line [t], not seen in this frame ([lum]), fading out: the same pattern (its letters' inner pixels and their
     * outline, a correlation of 0.8 or more) at less of its contrast, a sixth or more.
     */
    private fun fadingOut(t: Track, lum: ByteArray): Boolean {
        if (!seenLast(t)) return false
        val idx = t.still!!
        return fades(idx, t.stillN, t.stillLum!!, lum, false) || t.stillCame?.let { fades(idx, t.stillN, it, cameRing.last(), true) } == true
    }
    /** Whether [l] has, at the first [n] of [idx] and around them, less of the pattern [ref] had. [came]: in the film as it came, where the letters may be darker than what is around them. */
    private fun fades(idx: IntArray, n: Int, ref: IntArray, l: ByteArray, came: Boolean): Boolean {
        val m = idx.size
        var a = 0.0; var b = 0.0
        for (q in 0 until m) { a += l[idx[q]].toInt() and 255; b += ref[q] }
        a /= m; b /= m
        var va = 0.0; var vb = 0.0; var c = 0.0; var core = 0.0; var core0 = 0.0
        for (q in 0 until m) { val x = (l[idx[q]].toInt() and 255) - a; val y = ref[q] - b; va += x * x; vb += y * y; c += x * y; if (q < n) { core += x; core0 += y } }
        if (came && core0 < 0) { core = -core; core0 = -core0 }
        if (va < 1.0 || vb < 1.0 || core0 <= 0.0) return false
        // the letters' pixels above the mean of both, as a share of what they were. (In the film as it came: plainly less than that. What is there
        // as it was, and is no longer seen by its colours, is another text, white on black, that stands beside the line)
        return c >= 0.8 * Math.sqrt(va * vb) && (if (came) core * 10 <= core0 * 9 else core <= core0) && core * 6 >= core0
    }

    /** Box [a] within box [b] (2 px of slack). */
    private fun inside(a: IntArray, b: IntArray) = a[0] >= b[0] - 2 && a[2] <= b[2] + 2 && a[1] >= b[1] - 2 && a[3] <= b[3] + 2

    /**
     * How a line's letters came in: their contrast (their mean luminance minus that of a ring 1 to 2 px around
     * them) in each frame kept before [start], as a share of their contrast at [start], oldest first; and last,
     * how far the luminance of their inner pixels moved over the 3 frames before [start] (the most, mean, 0–255).
     */
    private fun rampOf(a: Group, start: Long): FloatArray {
        val k = lumUs.indexOf(start)
        if (k < 1) return FloatArray(0)
        for (p in a.patches) for (i in p) scratch[i] = true
        val ring = ArrayList<Int>()
        for (p in a.patches) for (i in p) {
            val x = i % w; val y = i / w
            for (dy in -2..2) for (dx in -2..2) {
                val xx = x + dx; val yy = y + dy
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                val j = yy * w + xx
                if (!scratch[j] && !ringAt[j]) { ringAt[j] = true; ring.add(j) }
            }
        }
        for (p in a.patches) for (i in p) scratch[i] = false
        for (j in ring) ringAt[j] = false
        fun con(l: ByteArray): Float {
            var a1 = 0L; var n1 = 0; var a2 = 0L
            for (p in a.patches) for (i in p) { a1 += l[i].toInt() and 255; n1++ }
            for (j in ring) a2 += l[j].toInt() and 255
            return a1.toFloat() / maxOf(1, n1) - a2.toFloat() / maxOf(1, ring.size)
        }
        val now = lumRing.elementAt(k)
        var c0 = con(now)
        if (c0 < 1f) return FloatArray(0)
        // 3.0.51: first seen part-way in (a quarter or more to go): the rise goes on to the frame that shows it whole
        var whole = k
        if (looksOn) { val c1 = con(lumRing.last()); if (c0 < 0.75f * c1) { c0 = c1; while (whole < lumRing.size - 1 && con(lumRing.elementAt(whole)) < 0.95f * c1) whole++ } }
        // the letters' inner pixels (all four neighbours letters too): their own luminance, whatever is around
        for (p in a.patches) for (i in p) scratch[i] = true
        val core = ArrayList<Int>()
        for (p in a.patches) for (i in p) { val x = i % w; val y = i / w
            if (x > 0 && x < w - 1 && y > 0 && y < h - 1 && scratch[i - 1] && scratch[i + 1] && scratch[i - w] && scratch[i + w]) core.add(i) }
        for (p in a.patches) for (i in p) scratch[i] = false
        var moved = 0f
        for (j in 1..minOf(3, k)) {
            val before = lumRing.elementAt(k - j)
            var m = 0L
            for (i in core) m += Math.abs((now[i].toInt() and 255) - (before[i].toInt() and 255))
            moved = maxOf(moved, if (core.isEmpty()) 255f else m.toFloat() / core.size)
        }
        return FloatArray(whole + 1) { if (it < whole) con(lumRing.elementAt(it)) / c0 else moved }
    }

    /**
     * Did not come at once (0: it did; 1: its letters were there already; 2: it faded in):
     * - it faded in: just before it began its contrast was rising, from under half of its own to near all of
     *   it, part-way for [RAMP_MIN_US] or more (a credit fades in over a third of a second; a subtitle comes at
     *   once, or over a fansub's 100 ms fade) — a contrast that stays part-way is another line's letters there;
     * - or its letters were there already, the same pixels whatever the scene did around them (words of a line
     *   on screen, grouped anew after a scene cut: «سكين في» of «أنا طبيب هناك طعنة سكين في بطنها») — another
     *   line in the same place («أنت مسرعة !» where «تورو، فالنأكل» was) is not the same pixels.
     */
    private fun fadedIn(r: FloatArray): Int {
        if (r.size < 2) return 0
        val moved = r[r.size - 1]
        val c = r.copyOf(r.size - 1)
        // the rise just before it began
        var i = c.size - 1
        while (i > 0 && c[i - 1] <= c[i] + 0.05f) i--
        var part = 0
        for (j in i until c.size) if (c[j] >= 0.15f && c[j] <= 0.95f) part++
        if (c[c.size - 1] - c[i] >= 0.5f && part * frameUs >= RAMP_MIN_US) return 2
        // 3.0.25: there already means seen as letters already — their outline around them just before. White
        // letters coming at once over a white wall move its pixels little («أعتقد أن الجزء النحيف هو الرأس هنا»
        // moved 14 of 255) but had no contrast at all before
        return if (moved <= 15f && c[c.size - 1] >= 0.6f) 1 else 0
    }

    private fun boxOf(ps: List<IntArray>): IntArray {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (p in ps) for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        return intArrayOf(x0, y0, x1, y1)
    }

    /**
     * A patch drawn in colours [col] (pixels at its own place) that frame [b] shows in place (±1 px) and in
     * colour, 80 % of its pixels: on [b]'s letters ([mask], by default [b]'s) in [bCol] (by default [b]'s).
     */
    private fun on(p: IntArray, col: IntArray, b: Frame, bCol: IntArray = b.argb, rising: Boolean = false): Boolean {
        var best = 0
        for (dy in -1..1) for (dx in -1..1) {
            var hit = 0
            for (i in p) {
                val x = i % w + dx; val y = i / w + dy
                if (x < 0 || x >= w || y < 0 || y >= h) continue
                val j = y * w + x
                if (b.mask[j] != -1 && (same(col[i], bCol[j]) || rising && brighter(col[i], bCol[j]))) hit++
            }
            if (hit > best) best = hit
        }
        return best * 10 >= p.size * 8
    }

    /** ...of a frame of which where its letters were is kept ([bits], [Frame.bits]), in the colours [now]. */
    private fun on(p: IntArray, col: IntArray, bits: LongArray, now: IntArray): Boolean {
        var best = 0
        for (dy in -1..1) for (dx in -1..1) {
            var hit = 0
            for (i in p) {
                val x = i % w + dx; val y = i / w + dy
                if (x < 0 || x >= w || y < 0 || y >= h) continue
                val j = y * w + x
                if ((bits[j shr 6] ushr (j and 63)) and 1L != 0L && same(col[i], now[j])) hit++
            }
            if (hit > best) best = hit
        }
        return best * 10 >= p.size * 8
    }
    /** Room for the colours of a line's letters, put in their places ([Group.argb]). */
    private val paint by lazy { IntArray(w * h) }

    /** Whether half of [p]'s pixels or more lie on (±1 px) the pixels marked in [scratch]. */
    private fun covered(p: IntArray): Boolean {
        var on = 0
        for (i in p) { val x = i % w; val y = i / w
            if (scratch[i] || (x > 0 && scratch[i - 1]) || (x < w - 1 && scratch[i + 1]) || (y > 0 && scratch[i - w]) || (y < h - 1 && scratch[i + w])) on++ }
        return on * 2 >= p.size
    }

    /** Ink of [a]'s letters that lie on pixels marked in [marks] (±1 px) in frame [b]'s colour. */
    private fun onMarked(a: Group, marks: BooleanArray, b: Frame, ref: Frame): Int {
        var ink = 0
        for (p in a.patches) {
            var best = 0
            for (dy in -1..1) for (dx in -1..1) {
                var hit = 0
                for (i in p) {
                    val x = i % w + dx; val y = i / w + dy
                    if (x < 0 || x >= w || y < 0 || y >= h) continue
                    val j = y * w + x
                    if (marks[j] && (same(ref.argb[i], b.argb[j]) || looksOn && brighter(ref.argb[i], b.argb[j]))) hit++
                }
                if (hit > best) best = hit
            }
            if (best * 10 >= p.size * 8) ink += p.size
        }
        return ink
    }

    /** The places of this frame its letters lie on ([placeAt] filled). */
    private fun placesUnder(a: Group, places: List<List<IntArray>>): List<Int> {
        if (places.isEmpty()) return emptyList()
        val hits = IntArray(places.size)
        for (p in a.patches) for (i in p) { val k = placeAt[i]; if (k >= 0) hits[k]++ }
        return places.indices.filter { hits[it] >= 4 }
    }

    /**
     * Places on the screen: lines of text of one colour less than a line's height apart (the lines of one
     * subtitle, a name under its title) are one place; a credit a column away, or a sign, is another.
     */
    private fun placesOf(lines: List<Txt>): List<List<IntArray>> {
        val n = lines.size
        val parent = IntArray(n) { it }
        fun root(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; return r }
        for (i in 0 until n) for (j in i + 1 until n) {
            val a = lines[i]; val b = lines[j]
            val m = minOf(a.box[3] - a.box[1], b.box[3] - b.box[1]) + 1
            val near = a.box[2] + m >= b.box[0] && b.box[2] + m >= a.box[0] && a.box[3] + m >= b.box[1] && b.box[3] + m >= a.box[1]
            // the lines of one subtitle: one font (tall letters within half of each other) and one alignment
            // (centred, or flush right or left) — a shirt's light patches above «اذا هذه هي تورو ؟» are neither
            val tMax = maxOf(a.th, b.th); val tMin = minOf(a.th, b.th)
            val wMax = maxOf(a.box[2] - a.box[0], b.box[2] - b.box[0])
            val aligned = Math.abs(a.box[0] + a.box[2] - b.box[0] - b.box[2]) <= wMax / 2 ||
                Math.abs(a.box[2] - b.box[2]) <= tMax || Math.abs(a.box[0] - b.box[0]) <= tMax
            // 3.0.25: or words of one line, on the same rows, a few letters apart: where the scene behind hides
            // some of its letters a line falls into pieces («بعدها ..حسناً ، بعدها آكل…» in two, 56 px apart)
            val rows = minOf(a.box[3], b.box[3]) - maxOf(a.box[1], b.box[1]) + 1
            val gap = maxOf(a.box[0], b.box[0]) - minOf(a.box[2], b.box[2])
            val sameRow = rows * 2 >= minOf(a.box[3] - a.box[1], b.box[3] - b.box[1]) + 1 && gap <= 4 * tMax
            if ((near && aligned || sameRow) && a.boxed == b.boxed && tMax * 2 <= tMin * 3 &&
                Math.abs(a.r - b.r) + Math.abs(a.g - b.g) + Math.abs(a.b - b.b) <= LINE_COLOUR) parent[root(i)] = root(j)
        }
        return (0 until n).groupBy { root(it) }.values.map { ks -> ks.flatMap { lines[it].patches } }
    }

    /** The same letters on both, nothing much else: each keeps most of the other's. */
    private fun sameGroup(a: Group, b: Group): Boolean =
        onGroup(a, b) * 10 >= a.ink * SAME10 && onGroup(b, a) * 10 >= b.ink * SAME10

    /** Ink of [a]'s letters that lie on [b]'s own letters (±1 px) in [b]'s colour — not on other letters of its frame. */
    private fun onGroup(a: Group, b: Group): Int {
        // (far from one another: nothing of the one lies on the other)
        if (a.patches.isEmpty() || b.patches.isEmpty() || a.box[0] > b.box[2] + 1 || b.box[0] > a.box[2] + 1 || a.box[1] > b.box[3] + 1 || b.box[1] > a.box[3] + 1) return 0
        val theirs = b.argb()
        for (p in b.patches) for (i in p) scratch[i] = true
        var ink = 0
        for ((k, p) in a.patches.withIndex()) {
            var best = 0; val mine = a.colours(k)
            for (dy in -1..1) for (dx in -1..1) {
                var hit = 0
                for (q in p.indices) {
                    val i = p[q]; val x = i % w + dx; val y = i / w + dy
                    if (x < 0 || x >= w || y < 0 || y >= h) continue
                    val j = y * w + x
                    if (scratch[j] && same(mine[q], theirs[j])) hit++
                }
                if (hit > best) best = hit
            }
            if (best * 10 >= p.size * 8) ink += p.size
        }
        for (p in b.patches) for (i in p) scratch[i] = false
        return ink
    }

    /** 3.0.51: [q] is [p] a step brighter, as a line fading in is from one frame to the next. */
    private fun brighter(p: Int, q: Int): Boolean {
        val r = ((q shr 16) and 255) - ((p shr 16) and 255); val g = ((q shr 8) and 255) - ((p shr 8) and 255); val b = (q and 255) - (p and 255)
        return r in -12..FADE_STEP && g in -12..FADE_STEP && b in -12..FADE_STEP
    }

    private fun same(p: Int, q: Int): Boolean =
        Math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) + Math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) +
            Math.abs((p and 255) - (q and 255)) <= SAME_COLOUR

    /** The patches this tracker takes for letters of lines of text in one frame (for checks and tests). */
    fun subtitlePatches(argb: IntArray, mask: IntArray): List<IntArray> = groupsOf(components(mask).filter { stroke(it) }, argb).flatMap { it.patches }

    /** The places of one frame as boxes x0, y0, x1, y1 (for checks). */
    fun placeBoxes(argb: IntArray, mask: IntArray): List<IntArray> = placesOf(groupsOf(components(mask).filter { stroke(it) }, argb, mask)).map { boxOf(it) }

    /**
     * A letter is drawn with a pen: thin strokes, thick only where strokes meet (the joint of «عم»), and then
     * long for its thickness. A collar, a desk or a chair back the letters view took for one is a solid
     * shape: thick, and about as long as it is thick.
     */
    private fun stroke(p: IntArray, d: Int = penOf(p, w)): Boolean {
        return d <= maxOf(5, usual / 36) || (d <= maxOf(8, usual / 21) && p.size >= 9 * d * d)
    }

    private fun components(mask: IntArray): List<IntArray> = components(mask, w, h)

    /**
     * The lines of text among [all] patches: each grows from its tallest letter sideways to patches less than
     * [GAP10]/10 letter heights away on its row, then takes the dots and marks just above and below it, and
     * keeps the patches of its own colour.
     */
    /** A line of text: its patches, its colour, in a box or not, and the height of its tallest letter. */
    private inner class Txt(val patches: List<IntArray>, val r: Int, val g: Int, val b: Int, val boxed: Boolean, val th: Int) { val box = boxOf(patches) }

    /**
     * A line in a box: what lies 2 to 4 pixels outside its letters (its outline and beyond, letters aside) is
     * all but black. A line in a box and one over the scene are not one subtitle (a live-action series puts
     * its subtitle in a black box under the credits: «ماذا حدث؟» under «Hakan Savran» was cut in two).
     */
    private fun boxed(ps: List<IntArray>, argb: IntArray, mask: IntArray): Boolean {
        val b = boxOf(ps)
        val x0 = maxOf(0, b[0] - 4); val y0 = maxOf(0, b[1] - 4); val x1 = minOf(w - 1, b[2] + 4); val y1 = minOf(h - 1, b[3] + 4)
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        val d = IntArray(bw * bh) { 99 }
        for (p in ps) for (i in p) d[(i / w - y0) * bw + (i % w - x0)] = 0
        for (y in 0 until bh) for (x in 0 until bw) { val k = y * bw + x; var v = d[k]
            if (x > 0) v = minOf(v, d[k - 1] + 1); if (y > 0) v = minOf(v, d[k - bw] + 1)
            if (x > 0 && y > 0) v = minOf(v, d[k - bw - 1] + 1); if (x < bw - 1 && y > 0) v = minOf(v, d[k - bw + 1] + 1); d[k] = v }
        for (y in bh - 1 downTo 0) for (x in bw - 1 downTo 0) { val k = y * bw + x; var v = d[k]
            if (x < bw - 1) v = minOf(v, d[k + 1] + 1); if (y < bh - 1) v = minOf(v, d[k + bw] + 1)
            if (x < bw - 1 && y < bh - 1) v = minOf(v, d[k + bw + 1] + 1); if (x > 0 && y < bh - 1) v = minOf(v, d[k + bw - 1] + 1); d[k] = v }
        var n = 0; var dark = 0
        for (y in 0 until bh) for (x in 0 until bw) {
            val v = d[y * bw + x]; if (v < 2 || v > 4) continue
            val i = (y + y0) * w + x + x0; if (mask[i] != -1) continue
            val c = argb[i]; n++
            if (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255) < 300) dark++
        }
        return n > 0 && dark * 100 >= n * 95
    }

    private fun groupsOf(all: List<IntArray>, argb: IntArray, mask: IntArray? = null, high: Int = 0): List<Txt> {
        if (all.isEmpty()) return emptyList()
        class B(val p: IntArray) { var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            init { for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y } }
            val hh get() = y1 - y0 + 1; val cy get() = (y0 + y1) / 2 }
        val bs = all.map { B(it) }
        // 3.0.23: each line is measured by its own tallest letter, not by the tallest shapes of the frame: legs
        // walking behind «ناعم جدا» were twice its height, and for three frames no letter of it could start a line
        val heights = bs.map { it.hh }.filter { it >= 6 }.sorted()
        // 3.0.51: ...nor by the frame's when the subtitles' own common letter is known ([high])
        val typ = (if (heights.isEmpty()) 6 else heights[heights.size / 2]).let { if (high in 1 until it) high else it }
        val used = BooleanArray(bs.size)
        val keep = ArrayList<Txt>()
        while (true) {
            // a seed: the tallest letter not yet in a line, at least most of a common letter's height
            var seed = -1
            for ((k, b) in bs.withIndex()) if (!used[k] && b.hh * 10 >= typ * 8 && (seed < 0 || b.hh > bs[seed].hh)) seed = k
            if (seed < 0) break
            val tall = bs[seed].hh.coerceAtLeast(6)
            val row0 = bs[seed].cy - tall * 6 / 10; val row1 = bs[seed].cy + tall * 6 / 10
            var l = bs[seed].x0; var r = bs[seed].x1
            val line = arrayListOf(seed); used[seed] = true
            var grew = true
            while (grew) {
                grew = false
                for ((k, b) in bs.withIndex()) {
                    if (used[k] || b.cy < row0 || b.cy > row1) continue
                    if (b.x1 >= l - tall * GAP10 / 10 && b.x0 <= r + tall * GAP10 / 10) { used[k] = true; line.add(k); l = minOf(l, b.x0); r = maxOf(r, b.x1); grew = true }
                }
            }
            // dots, hamzas and marks just above or below the line, within its width
            for ((k, b) in bs.withIndex()) {
                if (used[k]) continue
                if (b.x1 >= l && b.x0 <= r && b.y1 >= row0 - tall * 7 / 10 && b.y0 <= row1 + tall * 7 / 10 && b.hh * 10 < tall * 6) { used[k] = true; line.add(k) }
            }
            // a line of letters: two patches at least («نعم» is a word and its dot), or one long enough, or one
            // as wide as half its height: «لا», «لم», «كل», «هل» are one patch each (3.0.23: «لا» of a live-action
            // series was lost); a desk leg or a pole is a bar. What the scene still lends, its reading leaves out
            val width = r - l + 1
            if (line.size < 2 && width < tall * 2 && width * 2 < bs[seed].hh) continue
            // one line of letters has one colour: what differs much from the line's own is the scene
            val cols = line.map { k -> val p = bs[k].p; var r = 0L; var g = 0L; var b = 0L
                for (i in p) { r += (argb[i] shr 16) and 255; g += (argb[i] shr 8) and 255; b += argb[i] and 255 }
                intArrayOf((r / p.size).toInt(), (g / p.size).toInt(), (b / p.size).toInt(), p.size) }
            fun med(c: Int): Int { val sorted = cols.sortedBy { it[c] }; val half = cols.sumOf { it[3] } / 2; var acc = 0
                for (x in sorted) { acc += x[3]; if (acc >= half) return x[c] }; return sorted.last()[c] }
            val mr = med(0); val mg = med(1); val mb = med(2)
            val ofColour = line.indices.filter { j -> Math.abs(cols[j][0] - mr) + Math.abs(cols[j][1] - mg) + Math.abs(cols[j][2] - mb) <= LINE_COLOUR }
            // 3.0.23: those of another colour may be a line of their own: «ناعم جدا» on a stone wall was grown into
            // the stones' line, left out of it for its colour, and lost
            for ((j, k) in line.withIndex()) if (k != seed && j !in ofColour) used[k] = false
            val group = ofColour.map { bs[line[it]].p }
            if (group.isNotEmpty()) keep.add(Txt(group, mr, mg, mb, mask != null && boxed(group, argb, mask), bs[seed].hh))
        }
        return keep
    }

    companion object {
        /** 3.0.34: [push]'s own work on one frame alone, for the workers (see [Prep]). */
        fun prepare(argb: IntArray, mask: IntArray?, w: Int, h: Int): Prep =
            mask?.let { components(it, w, h) }.let { c -> Prep(lumOf(argb, w, h, ByteArray(w * h)), c, c?.map { traitsOf(it, argb, w) }, if (mask != null && isLarge(w, h)) bitsOf(mask) else null) }

        /** 3.0.61: where a frame has letters, a bit a pixel. */
        private fun bitsOf(m: IntArray): LongArray { val b = LongArray((m.size + 63) shr 6); for (i in m.indices) if (m[i] != -1) b[i shr 6] = b[i shr 6] or (1L shl (i and 63)); return b }
        /** An area so large that its pictures are put away while they wait ([Packed]), and its frames let go early. */
        private fun isLarge(w: Int, h: Int) = w.toLong() * h * WAIT_MAX > WAIT_PIXELS

        // what [traitsOf] tells of a patch
        private const val T_STD = 3; private const val T_PEN = 4; private const val T_INK = 5
        private const val T_X0 = 6; private const val T_Y0 = 7; private const val T_X1 = 8; private const val T_Y1 = 9

        /**
         * 3.0.51: how a patch is drawn: the colour of the brighter half of its pixels (the rest is mostly its edge),
         * how much their luminance spreads (in tenths), its pen ([penOf]), its ink and its box.
         */
        fun traitsOf(p: IntArray, argb: IntArray, w: Int): IntArray {
            val hist = IntArray(256)
            var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1
            for (i in p) { hist[lum1(argb[i])]++
                val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
            var k = 255; var up = 0
            while (k > 0 && up + hist[k] < (p.size + 1) / 2) { up += hist[k]; k-- }
            var r = 0L; var g = 0L; var b = 0L; var m = 0; var l1 = 0L; var l2 = 0L
            for (i in p) { val c = argb[i]; val l = lum1(c); if (l < k) continue
                r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; m++; l1 += l; l2 += l * l }
            val mean = l1.toDouble() / m
            return intArrayOf(Math.round(r.toDouble() / m).toInt(), Math.round(g.toDouble() / m).toInt(), Math.round(b.toDouble() / m).toInt(),
                Math.round(10 * Math.sqrt(maxOf(0.0, l2.toDouble() / m - mean * mean))).toInt(), penOf(p, w, x0, y0, x1, y1), p.size, x0, y0, x1, y1)
        }
        private fun lum1(c: Int) = (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10

        /** How many 4-neighbour erosions a patch takes to vanish: half its thickest stroke. */
        private fun penOf(p: IntArray, w: Int): Int {
            var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = 0; var y1 = 0
            for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
            return penOf(p, w, x0, y0, x1, y1)
        }
        private fun penOf(p: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int): Int {
            val bw = x1 - x0 + 3; val bh = y1 - y0 + 3
            val d = IntArray(bw * bh)
            for (i in p) d[(i / w - y0 + 1) * bw + (i % w - x0 + 1)] = 1 shl 20
            for (y in 1 until bh - 1) for (x in 1 until bw - 1) { val k = y * bw + x; if (d[k] != 0) d[k] = minOf(d[k], d[k - 1] + 1, d[k - bw] + 1) }
            var m = 0
            for (y in bh - 2 downTo 1) for (x in bw - 2 downTo 1) { val k = y * bw + x; if (d[k] != 0) { d[k] = minOf(d[k], d[k + 1] + 1, d[k + bw] + 1); if (d[k] > m) m = d[k] } }
            return m
        }

        /** The luminance [push] keeps of a frame (its ring of the last frames, for how a line came in). */
        fun lumOf(argb: IntArray, w: Int, h: Int, lum: ByteArray): ByteArray {
            for (i in 0 until w * h) { val c = argb[i]; lum[i] = ((((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10).toByte() }
            return lum
        }

        /** The 4-connected patches of a letters mask, in the order [push] has always taken them. */
        fun components(mask: IntArray, w: Int, h: Int): List<IntArray> {
            val seen = BooleanArray(w * h)
            val list = ArrayList<IntArray>()
            val stack = IntArray(w * h)
            val buf = IntArray(w * h)
            for (s in 0 until w * h) {
                if (seen[s] || mask[s] == -1) continue
                var sp = 0; var n = 0
                stack[sp++] = s; seen[s] = true
                while (sp > 0) {
                    val i = stack[--sp]; buf[n++] = i
                    val x = i % w; val y = i / w
                    if (x > 0 && !seen[i - 1] && mask[i - 1] != -1) { seen[i - 1] = true; stack[sp++] = i - 1 }
                    if (x < w - 1 && !seen[i + 1] && mask[i + 1] != -1) { seen[i + 1] = true; stack[sp++] = i + 1 }
                    if (y > 0 && !seen[i - w] && mask[i - w] != -1) { seen[i - w] = true; stack[sp++] = i - w }
                    if (y < h - 1 && !seen[i + w] && mask[i + w] != -1) { seen[i + w] = true; stack[sp++] = i + w }
                }
                list.add(buf.copyOf(n))
            }
            return list
        }

        // 3.0.51: what a line is ([stateOf])
        private const val NEW = 0; private const val LINE = 1; private const val PART = 2; private const val OTHER = 3; private const val ALONE = 4; private const val STANDS = 5
        private const val PASS_US = 400_000L      // 3.0.60: a line that came and went stayed this long, at least
        private const val COVERED = 0.6f          // ...what lies so much on what stands is of it
        private const val WAIT_US = 45_000_000L   // ...a stretch waits this long for its text to go or to be known to stand
        private const val WAIT_ASIDE_US = 20_000_000L // ...and so long for text that came and went off the subtitles' alignment
        const val LOOK_NEAR = 14     // a letter's colour is this near its look's (each of r, g, b, of 255)
        const val LOOK_SAME = 10     // two lines' colours this near are one look
        const val LOOK_FLAT = 140    // a line's letters spread this much (tenths) or less
        const val LOOK_MIN = 3       // lines that make a look known, at least
        const val LOOK_SURE = 8      // ...and sure
        const val LOOK_TOLD = 5      // ...or enough where nothing else is
        const val LOOK_KEEP = 40     // ...among the last this many of it
        const val LOOK_LETTERS = 300 // letters that tell its pen and how flat it is
        const val TEXT_FLAT = 60     // letters of other text spread this much (tenths), or as much as the subtitles' own, or less
        const val TEXT_THIN = 200    // ...or, a dozen of them in a row, this much: thin letters are mostly edge
        const val WAIT_MAX = 24      // pictures that wait for the subtitles' look, at most
        private const val WAIT_PIXELS = 8_000_000L // ...as they are, where they have so many pixels together; of a larger area put away ([Packed])
        const val BLEND_US = 125_000L // a frame of a line in so long is laid over its others...
        const val BLEND_MIN = 3       // ...and so many make a picture of their own
        private val NONE = IntArray(0)
        const val WAIT_ALL = 400     // ...and stretches
        const val JOIN_US = 130_000L // letters of a line first seen this long after the rest of it are the line's
        const val OVER_US = 120_000L // a line that goes this soon after another came is not on screen with it
        const val MIN_INK = 150
        const val AXIS_MIN_US = 600_000L  // a line that stayed this long tells the subtitles' alignment...
        const val AXIS_MIN = 6            // ...known from this many of them...
        const val AXIS_KEEP = 100         // ...among the last this many
        const val KEEP10 = 6       // a line goes on while 60 % of its letters stay
        const val SAME10 = 8       // two frames of one beginning line share 80 % of their letters
        const val RAMP_US = 600_000L      // how far back a line's coming in is looked at
        const val RAMP_MIN_US = 150_000L  // part-way there this long before it began: it faded in
        const val SNAP_US = 100_000L      // a stretch shorter than this joins the one beside it that holds its lines
        const val BG_MIN_US = 300_000L    // a stretch of lines that did not come at once, shorter than this, is none
        const val CONFIRM = 3      // frames of the same letters that begin a line, at least...
        const val CONFIRM_US = 200_000L // ...and 200 ms of them (5 frames at 24 fps, 12 at 60): text that scrolls (an advert) or a
                                        // shape of a moving scene never stays that long; no subtitle is shorter
        const val END_RUN = 2      // frames without them that end it, at least...
        const val END_US = 80_000L // ...and 80 ms of them (5 frames at 60 fps); it still ends at the first of them
        const val SAME_COLOUR = 60
        const val FADE_STEP = 72   // from one frame to the next a line fading in brightens this much at most (each of r, g, b)
        const val GAP10 = 13       // letters of one line are less than 1.3 letter heights apart
        const val LINE_COLOUR = 90 // a patch this far (r+g+b) from its line's colour is the scene's
    }
}
