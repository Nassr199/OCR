package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: the texts that stand on the picture itself — a card with the episode's title, what a sign says, a note at the top,
 * «يتبع» —, wherever they are. They are looked for apart from the dialogue: its engine ([LetterTrack]) does not know of them,
 * and its lines and their times are the same with them as without.
 *
 * A picture is looked at six times a second ([look], on any thread): the letter shapes on it that are near each other and
 * drawn in one colour with one pen, light ones and dark ones, whether they have an outline or not, level or leaning. From one
 * look to the next a text is followed by its own letters, and in every frame between them by the pattern they and the pixels
 * right around them make ([push]): it is there from the first frame that shows this pattern to the last. What runs across the
 * picture, what stays a moment only and what stands for a minute (a logo) is none. Whether it is Arabic the app's reader tells
 * ([ScreenCheck]); what the dialogue's engine gave already, and a logo that comes and goes, are left out at the end ([ScreenList]).
 */
class ScreenTexts(
    private val w: Int, private val h: Int, private val frameUs: Long,
    /** The dialogue's areas. */
    private val areas: List<Area> = emptyList(),
    /** Every so many pixels, across and down, of the luminance kept of every frame. */
    private val thin: Int = 1
) {
    /** A text on one picture: its letters' pixels, its box, their colour as it is on the picture, the tallest's height, and whether they are darker than what is around them. */
    class Text(val cells: List<IntArray>, val box: IntArray, val colour: IntArray, val tall: Int, val dark: Boolean) { val ink = cells.sumOf { it.size } }

    /** An area whose lines have an engine of their own (x0, y0, x1, y1), and how they are drawn once it knows ([LetterTrack.drawn]: r, g, b as on the picture, the tallest's height, 1 when dark), or null: a text in it that is drawn so is one of them. */
    class Area(val box: IntArray,
        /** 3.0.61: the rows its lines end on, the first and the last, where it is higher than they need ([LetterTrack.rows]); null: any. */
        val rows: () -> IntArray? = { null },
        val drawn: () -> List<IntArray>?)

    /** What a look at a picture found. */
    class Look(val texts: List<Text>)

    /** A text from its first frame to its last: its times as [LetterTrack.Line] gives a line's. */
    class Found(
        val startUs: Long, val endUs: Long, val beforeUs: Long, val lastUs: Long,
        /** Its parts: several where it leans, or its words stand apart. */
        val texts: List<Text>, val box: IntArray,
        /** The picture kept of it, as [push] was given it. */
        val shot: Any?, val shotUs: Long
    ) {
        val dark get() = texts[0].dark
        /** Its parts each by itself: a word may stand close to a title of the film's own, in the same colour. */
        fun apart(): List<Found> = if (texts.size < 2) emptyList() else texts.map { of(it) }
        private fun of(t: Text) = Found(startUs, endUs, beforeUs, lastUs, listOf(t), t.box, shot, shotUs)

        /**
         * 3.0.61: the lines of a text each by itself: a word may stand right over, or under, another writing's, in the same colour and
         * among its strokes («يتبع» on the つづく it translates). Its large letters are of one line where they stand on the same rows, two
         * fifths of the lower one's height at least; a small one, or a dot, is of the line of what is nearest to it. [w]: the look's columns.
         */
        fun lines(w: Int): List<Found> {
            val t = texts.singleOrNull() ?: return emptyList()
            val b = t.cells.map { p -> intArrayOf(p.minOf { it % w }, p.minOf { it / w }, p.maxOf { it % w }, p.maxOf { it / w }) }
            fun high(k: Int) = b[k][3] - b[k][1] + 1
            val big = b.indices.filter { high(it) * 10 >= t.tall * 4 || maxOf(high(it), b[it][2] - b[it][0] + 1) * 10 >= t.tall * 6 }
            val line = IntArray(b.size) { it }
            fun root(k: Int): Int { var r = k; while (line[r] != r) r = line[r]; return r }
            for (i in big) for (j in big) if (i < j && (minOf(b[i][3], b[j][3]) - maxOf(b[i][1], b[j][1]) + 1) * 5 >= minOf(high(i), high(j)) * 2) line[root(i)] = root(j)
            if (big.map { root(it) }.distinct().size < 2) return emptyList()
            fun far(i: Int, j: Int): Int { val x = maxOf(b[i][0], b[j][0]) - minOf(b[i][2], b[j][2]); val y = maxOf(b[i][1], b[j][1]) - minOf(b[i][3], b[j][3]); return maxOf(0, x) * maxOf(0, x) + maxOf(0, y) * maxOf(0, y) }
            // the small ones, the nearest to what has a line already first
            val on = big.toMutableList(); val rest = b.indices.filter { it !in big }.toMutableList()
            while (rest.isNotEmpty()) {
                val (k, to) = rest.map { r -> r to on.minByOrNull { far(r, it) }!! }.minByOrNull { (r, o) -> far(r, o) }!!
                line[k] = root(to); on.add(k); rest.remove(k)
            }
            return b.indices.groupBy { root(it) }.values.map { ks -> of(Text(ks.map { t.cells[it] }, intArrayOf(ks.minOf { b[it][0] }, ks.minOf { b[it][1] }, ks.maxOf { b[it][2] }, ks.maxOf { b[it][3] }), t.colour, ks.maxOf { high(it) }, t.dark)) }
        }
    }

    /** The frames between two looks. */
    val every = Math.round(LOOK_US.toDouble() / frameUs.coerceAtLeast(1)).toInt().coerceAtLeast(1)
    private val endN = maxOf(2, Math.round(80_000.0 / frameUs.coerceAtLeast(1)).toInt())
    private val ringN = maxOf(8, Math.round(RING_US.toDouble() / frameUs.coerceAtLeast(1)).toInt())
    private val tw = maxOf(1, w / thin); private val th = maxOf(1, h / thin)

    private inner class T(var text: Text, val seenUs: Long) {
        var at = IntArray(0); var ref = IntArray(0); var mean = 0.0; var spread = 0.0
        var fromUs = seenUs; var beforeUs = seenUs
        var lastUs = seenUs; var goneUs = 0L; var lost = 0
        var looks = 1; var shot: Any? = null; var shotUs = 0L; var shotSpread = 0.0
        /** 3.0.61: the frames before the one it was first seen plainly in, the nearest first: the light of the pixels about it ([about]: x0, y0, x1, y1 among those kept), and their times. */
        var past: List<ByteArray> = emptyList(); var pastUs = LongArray(0); var about = IntArray(4)
        /** How far each of [at] is from its letters (0: on one), and how far from what is around them their light is. */
        var off = ByteArray(0); var apart = 0.0
        fun mark(l: ByteArray) {
            ref = IntArray(at.size) { l[at[it]].toInt() and 255 }
            mean = ref.average(); spread = ref.sumOf { (it - mean) * (it - mean) }
            val sum = LongArray(3); val n = IntArray(3); for (k in ref.indices) { sum[off[k].toInt()] += ref[k].toLong(); n[off[k].toInt()]++ }
            fun mean(k: Int) = sum[k].toDouble() / maxOf(1, n[k])
            apart = if (n[0] == 0) 0.0 else (1..2).maxOf { if (n[it] == 0) 0.0 else Math.abs(mean(0) - mean(it)) }
        }
    }

    private val ringUs = ArrayDeque<Long>(); private val ring = ArrayDeque<ByteArray>()
    private val open = ArrayList<T>(); private val done = ArrayList<T>()
    /** Where something stood too long to be a text ([MOST_US]): the logos, for [ScreenList]. */
    val stood = ArrayList<IntArray>()
    // which of a look's texts each pixel is a letter's of: of the light ones, and of the dark ones
    private val light = IntArray(w * h); private val dim = IntArray(w * h)
    private fun mapOf(t: Text) = if (t.dark) dim else light
    /** For checks. */
    var debug: ((String) -> Unit)? = null

    /**
     * One frame, in order: its luminance, every [thin] pixels ([thinned]); a [look] at it, every so many frames ([every]), with
     * what gives its picture ([shot]: asked for once a text is sure). Returns the texts that are over.
     */
    fun push(us: Long, lum: ByteArray, look: Look? = null, shot: (() -> Any?)? = null): List<Found> {
        ringUs.addLast(us); ring.addLast(lum)
        while (ring.size > ringN) { ringUs.removeFirst(); ring.removeFirst() }
        for (t in ArrayList(open)) {
            if (there(t, lum)) { t.lastUs = us; t.lost = 0; t.goneUs = 0L }
            else { if (t.lost++ == 0) t.goneUs = us; if (us - t.goneUs > BRIDGE_US && t.lost >= endN && !wanes(t, us)) close(t) }
        }
        if (look != null) seen(us, lum, look, shot)
        return if (look == null) emptyList() else ready(us)
    }

    /** The end of the film: whatever is still there. */
    fun finish(endUs: Long): List<Found> {
        for (t in ArrayList(open)) { if (t.lost == 0) t.goneUs = maxOf(endUs, t.lastUs); close(t) }
        return ready(Long.MAX_VALUE)
    }

    /**
     * 3.0.61: a text that fades in, or out, is there from the first frame that shows a trace of it to the last: until 3.0.60 it
     * was from where a sixth of it could be seen, three frames late on the card of an episode's title.
     */
    private fun faded(t: T) {
        if (t.past.size > 4) {
            val a = t.about; val aw = a[2] - a[0] + 1
            val on = t.at.indices.filter { k -> val x = t.at[k] % tw; val y = t.at[k] / tw; x in a[0]..a[2] && y in a[1]..a[3] }
            val v = t.past.map { l -> IntArray(on.size) { k -> val i = t.at[on[k]]; l[(i / tw - a[1]) * aw + i % tw - a[0]].toInt() and 255 } }; val ref = IntArray(on.size) { t.ref[on[it]] }
            val e = maxOf(trace(v, ref), trail(v, ref, IntArray(on.size) { t.at[on[it]] }, t.text.tall))
            if (e > 0) { t.fromUs = t.pastUs[e]; t.beforeUs = if (e + 1 < t.pastUs.size) t.pastUs[e + 1] else t.fromUs }
        }
        t.past = emptyList()
        if (t.lost > 0) {
            // from the last frame that showed it plainly on
            val v = since(t)
            if (v.isNotEmpty()) {
                val from = ring.size - v.size; val e = maxOf(trace(v, t.ref), trail(v, t.ref, t.at, t.text.tall))
                if (e > 0 && from + e + 1 < ring.size) { t.lastUs = ringUs.elementAt(from + e); t.goneUs = ringUs.elementAt(from + e + 1) }
            }
        }
    }
    /** The light at [t]'s pixels from the last frame that showed it plainly on; empty: that one is not kept any more. */
    private fun since(t: T): List<IntArray> {
        val from = ringUs.indexOfFirst { it >= t.lastUs }
        if (from < 0 || ringUs.elementAt(from) != t.lastUs) return emptyList()
        return (from until ring.size).map { r -> val l = ring.elementAt(r); IntArray(t.at.size) { l[t.at[it]].toInt() and 255 } }
    }
    /** Whether [t], not seen plainly any more, is still fading out: it is over when that is. */
    private fun wanes(t: T, us: Long) = t.looks >= LOOKS && us - t.goneUs < WANE_US && since(t).let { v -> v.size >= 3 && trail(v, t.ref, t.at, t.text.tall) == ON }

    /**
     * How many frames further than the first of [v], which shows the text plainly, a trace of it is seen: each frame's light at the
     * text's pixels, one after another away from it. Against the last of them, which have nothing of it, what each has more must
     * be so much of the text's own pattern ([ref]) and nothing else: where the scene moves, or was another, it is not told. None
     * where the first shows most of the text already: it came at once.
     */
    private fun trace(v: List<IntArray>, ref: IntArray): Int {
        val n = ref.size; if (n < 60) return 0
        fun flat(d: DoubleArray): DoubleArray { val m = d.average(); for (k in d.indices) d[k] -= m; return d }
        for (last in v.size downTo 6) {
            val ground = DoubleArray(n) { k -> (v[last - 1][k] + v[last - 2][k] + v[last - 3][k]) / 3.0 }
            val r = flat(DoubleArray(n) { ref[it] - ground[it] }); val rr = r.sumOf { it * it }; if (rr < 100.0 * n) continue
            val share = DoubleArray(last - 3); val like = DoubleArray(last - 3); var still = true
            for (j in share.indices) {
                val d = flat(DoubleArray(n) { v[j][it] - ground[it] }); var c = 0.0; var dd = 0.0; for (k in 0 until n) { c += d[k] * r[k]; dd += d[k] * d[k] }
                share[j] = c / rr; like[j] = if (dd > 0) c / Math.sqrt(dd * rr) else 0.0
                if (dd - c * c / rr > STILL * STILL * n) { still = false; break }
            }
            if (!still) continue
            if (share[0] > MOST_OF_IT) return 0
            var e = 0; while (e + 1 < share.size && share[e + 1] >= TRACE && like[e + 1] >= 0.65) e++
            return e
        }
        return 0
    }

    /**
     * The same where the scene moves, or is cut, behind the fading text («مؤامرة موتسو», seen for seven more frames over the next
     * scene): letter by letter. Of each small part of the text ([at]: its pixels, as high as [tall] about), each frame says how much of
     * its pattern is there; a text fades as one, so the middle of what they say is how much of it is left, and nearly all of them say
     * some, while the scene agrees with a few of the parts at the most. It goes on from frame to frame as long as it wanes: what stays
     * as it is belongs to the scene. None where the text goes, or comes, at once; [ON] where the last frames kept still have some.
     */
    private fun trail(v: List<IntArray>, ref: IntArray, at: IntArray, tall: Int): Int {
        val size = maxOf(8, tall * 8 / 10 / thin)
        val parts = at.indices.groupBy { k -> at[k] / tw / size * 100_000 + at[k] % tw / size }.values.filter { it.size >= 12 }.mapNotNull { ks ->
            val m = ks.sumOf { ref[it] } / ks.size.toDouble(); val r = DoubleArray(ks.size) { ref[ks[it]] - m }; val rr = r.sumOf { it * it }
            if (rr < 100.0 * ks.size) null else Triple(ks, r, rr) }
        if (parts.size < 8 || v.size < 3) return 0
        /** How much of the text a frame has: the middle of its parts, and the lower quarter. */
        fun left(l: IntArray): Pair<Double, Double> {
            val s = parts.map { (ks, r, rr) -> val m = ks.sumOf { l[it] } / ks.size.toDouble(); var c = 0.0; for (k in ks.indices) c += (l[ks[k]] - m) * r[k]; c / rr }.sorted()
            return s[s.size / 2] to s[s.size / 4]
        }
        val a = left(v[0]).first; val b = left(v[1]).first
        if (a > PLAIN_YET || b < a * 0.5) return 0
        val seen = arrayListOf(a); var e = 0
        while (e + 1 < v.size) {
            val (mid, low) = left(v[e + 1])
            if (mid < TRAIL || low < TRAIL / 3 || mid > seen.last() * 1.15 + 0.02) break
            if (seen.size >= 3 && mid > seen[seen.size - 3] * 0.8) return maxOf(0, e - 2)
            seen.add(mid); e++
        }
        if (e + 4 >= v.size) return ON
        // and the faintest of it, where the last frames kept, which have nothing of it, say how little that may be
        val rest = (v.size - 3 until v.size).map { left(v[it]).first }; val none = rest.average(); val least = maxOf(TRACE - 0.01, 4 * rest.maxOf { Math.abs(it - none) })
        while (e + 4 < v.size) { val mid = left(v[e + 1]).first; if (mid - none < least || mid > seen.last()) break; seen.add(mid); e++ }
        return e
    }

    /** 3.0.61: whether a text is followed that stands where [box] does, or did, at some time from [fromUs] to [toUs]. */
    fun has(box: IntArray, fromUs: Long, toUs: Long): Boolean {
        fun on(b: IntArray, a: Long, z: Long) = a < toUs && z > fromUs && within(b, box) || a < toUs && z > fromUs && within(box, b)
        return open.any { it.looks >= LOOKS && on(it.text.box, it.fromUs, Long.MAX_VALUE) } || gone.any { on(it.second, it.first[0], it.first[1]) }
    }
    /** When and where the texts were that are over. */
    private val gone = ArrayDeque<Pair<LongArray, IntArray>>()

    private fun close(t: T) {
        open.remove(t); faded(t)
        if (t.looks >= LOOKS && t.lastUs - t.fromUs >= LEAST_US && t.apart >= APART) { done.add(t); gone.addLast(longArrayOf(t.fromUs, t.goneUs) to t.text.box); while (gone.size > 60) gone.removeFirst() }
        debug?.invoke("closed ${t.fromUs} ${t.goneUs} looks ${t.looks} apart ${t.apart.toInt()} box ${t.text.box.joinToString(",")}")
    }

    /** Whether the pattern of [t]'s letters and the pixels around them is in the picture [l]. */
    private fun there(t: T, l: ByteArray): Boolean {
        val at = t.at; val n = at.size; if (n == 0 || t.spread < 1.0) return false
        var m = 0L; for (i in at) m += l[i].toInt() and 255
        val mean = m.toDouble() / n; var v = 0.0; var c = 0.0; val ref = t.ref
        for (k in 0 until n) { val d = (l[at[k]].toInt() and 255) - mean; v += d * d; c += d * (ref[k] - t.mean) }
        return v >= 1.0 && c >= SAME * Math.sqrt(v * t.spread) && c >= t.spread / 6
    }

    private fun seen(us: Long, lum: ByteArray, look: Look, shot: (() -> Any?)?) {
        for ((k, x) in look.texts.withIndex()) { val m = mapOf(x); for (p in x.cells) for (i in p) m[i] = k + 1 }
        val held = BooleanArray(look.texts.size)
        for (t in ArrayList(open)) {
            if (t.lost > 0) continue
            // the letters of it this look shows, and which texts of the look they are
            val under = HashMap<Int, Int>(); var on = 0; val map = mapOf(t.text)
            for (p in t.text.cells) for (i in p) if (map[i] != 0) { on++; under.merge(map[i] - 1, 1, Int::plus) }
            val mine = under.filter { (k, n) -> n * 2 >= minOf(look.texts[k].ink, t.text.ink) }.keys
            // several texts that were taken for one while they came in: each on its own from here, and there since it was
            val young = t.looks <= YOUNG
            if (young && mine.size >= 2 && mine.sumOf { look.texts[it].ink } * 100 >= t.text.ink * 104) { open.remove(t); for (k in mine) if (!held[k]) { held[k] = true; start(us, look.texts[k], lum, t) }; continue }
            for (k in mine) held[k] = true
            if (on * 10 < t.text.ink * 6) continue
            t.looks++
            // more of it is seen now: letters that came after the first, or that were too faint
            val best = under.maxByOrNull { it.value }!!.key; val x = look.texts[best]
            if (x !== t.text && x.ink * 100 >= t.text.ink * (if (young) 104 else 112) && under[best]!! * 10 >= t.text.ink * 7) {
                val twin = open.firstOrNull { it !== t && it.text === x }
                if (twin != null) { if (t.fromUs < twin.fromUs) { twin.fromUs = t.fromUs; twin.beforeUs = t.beforeUs }; twin.looks = maxOf(twin.looks, t.looks); open.remove(t); continue }
                t.text = x; aim(t); t.mark(lum); t.shotSpread = 0.0
            } else if (young) { val now = spread(t, lum); if (now > t.spread * 1.2) t.mark(lum) }
            if (t.looks >= LOOKS && (t.shot == null || t.spread > t.shotSpread * 1.4)) { t.shot = shot?.invoke(); t.shotUs = us; t.shotSpread = t.spread }
        }
        // the dialogue's own lines, and the dark shapes their outlines make about them, are none
        val said = look.texts.filter { spoken(it) }
        for ((k, x) in look.texts.withIndex()) if (!held[k] && said.none { it === x || within(x.box, it.box) }) start(us, x, lum, null)
        for (x in look.texts) { val m = mapOf(x); for (p in x.cells) for (i in p) m[i] = 0 }
    }

    /** [x] is there from the first frame, of those kept, that shows it; [of]: the text it was taken for a part of. */
    private fun start(us: Long, x: Text, lum: ByteArray, of: T?) {
        val t = T(x, us); aim(t); t.mark(lum); if (t.spread < 1.0) return
        var j = ring.size - 2; var first = ring.size - 1
        while (j >= 0 && there(t, ring.elementAt(j))) { first = j; j-- }
        t.fromUs = ringUs.elementAt(first); t.beforeUs = if (first > 0) ringUs.elementAt(first - 1) else t.fromUs
        // what may show a trace of it before that: it may be fading in
        val m = maxOf(2, x.tall / 2); val a = intArrayOf(maxOf(0, (x.box[0] - m) / thin), maxOf(0, (x.box[1] - m) / thin), minOf(tw - 1, (x.box[2] + m) / thin), minOf(th - 1, (x.box[3] + m) / thin))
        if (first > 0 && (a[2] - a[0] + 1) * (a[3] - a[1] + 1) <= PAST_AT && open.count { it.past.isNotEmpty() } < PAST_MOST) {
            val n = minOf(first + 1, PAST); val aw = a[2] - a[0] + 1
            t.about = a; t.pastUs = LongArray(n) { ringUs.elementAt(first - it) }
            t.past = List(n) { k -> val l = ring.elementAt(first - k); ByteArray(aw * (a[3] - a[1] + 1)) { l[(a[1] + it / aw) * tw + a[0] + it % aw] } }
        }
        if (of != null) { t.looks = of.looks; if (first == 0 && of.fromUs < t.fromUs) { t.fromUs = of.fromUs; t.beforeUs = of.beforeUs; t.past = of.past; t.pastUs = of.pastUs; t.about = of.about } }
        open.add(t)
    }

    private fun spread(t: T, l: ByteArray): Double { var m = 0L; for (i in t.at) m += l[i].toInt() and 255; val mean = m.toDouble() / t.at.size; return t.at.sumOf { val d = (l[it].toInt() and 255) - mean; d * d } }

    /** The pixels [t] is known by: its letters' and those up to two away from them, of the ones kept of every frame. */
    private fun aim(t: T) {
        val all = HashMap<Int, Int>()
        for (p in t.text.cells) for (i in p) { val x = i % w; val y = i / w
            for (dy in -2..2) for (dx in -2..2) { val a = x + dx; val b = y + dy; if (a < 0 || b < 0 || a >= tw * thin || b >= th * thin || a % thin != 0 || b % thin != 0) continue
                all.merge(b / thin * tw + a / thin, maxOf(Math.abs(dx), Math.abs(dy)), ::minOf) } }
        val list = all.keys.toIntArray(); list.sort()
        val step = (list.size + MOST_AT - 1) / MOST_AT
        t.at = if (step <= 1) list else IntArray(list.size / step) { list[it * step] }
        t.off = ByteArray(t.at.size) { all[t.at[it]]!!.toByte() }
    }

    /**
     * The texts that are over: the pieces of each — its parts, side by side at the same time, and where it moves slowly with
     * the scene, one place after the other — put together once no piece still on the picture can be another of it.
     */
    private fun ready(us: Long): List<Found> {
        if (done.isEmpty()) return emptyList()
        val out = ArrayList<Found>()
        for (d in ArrayList(done)) {
            if (d !in done) continue
            val set = arrayListOf(d); var k = 0
            while (k < set.size) { val a = set[k++]; for (b in done) if (b !in set && linked(a, b)) set.add(b) }
            val end = set.maxOf { it.goneUs }
            if (us != Long.MAX_VALUE && (us - end <= WAIT_US || open.any { o -> set.any { linked(it, o) } })) continue
            done.removeAll(set.toSet())
            val s = set.minByOrNull { it.fromUs }!!; val e = set.maxByOrNull { it.goneUs }!!
            if (e.lastUs - s.fromUs > MOST_US) { stood.add(boxOf(set.map { it.text.box })); continue }
            // its picture: where its letters show best, and the parts of it that stand there then
            val best = set.maxByOrNull { it.shotSpread }!!
            if (best.shot == null) continue
            fun then(t: T) = t === best || t.fromUs <= best.shotUs && t.goneUs > best.shotUs
            val parts = set.filter { then(it) && (it === best || partOf(it.text, best.text) || set.any { o -> o !== it && then(o) && partOf(o.text, it.text) }) }
            out.add(Found(s.fromUs, e.goneUs, s.beforeUs, e.lastUs, parts.map { it.text }, boxOf(parts.map { it.text.box }), best.shot, best.shotUs))
        }
        return out
    }

    private fun linked(a: T, b: T): Boolean {
        if (Math.abs(a.fromUs - b.fromUs) <= TOGETHER_US && (Math.abs(a.goneUs - b.goneUs) <= TOGETHER_US || b.goneUs == 0L) && partOf(a.text, b.text)) return true
        val (p, q) = if (a.fromUs <= b.fromUs) a to b else b to a
        return p.goneUs > 0 && q.fromUs - p.goneUs in -MOVED_US..BRIDGE_US && moved(p.text, q.text)
    }

    /** Whether two texts of the same time are one: of one colour and of like size, close to each other. */
    private fun partOf(a: Text, b: Text): Boolean {
        if (!alike(a, b)) return false
        val t = maxOf(a.tall, b.tall); return minOf(a.tall, b.tall) * 5 >= t * 2 && beside(a.box, b.box, t)
    }

    private fun alike(a: Text, b: Text) = a.dark == b.dark && (0..2).all { Math.abs(a.colour[it] - b.colour[it]) <= 40 }

    /** Whether [b] is [a] a little further on: the same shapes, all of them moved by as much. */
    private fun moved(a: Text, b: Text): Boolean {
        val wa = a.box[2] - a.box[0] + 1; val wb = b.box[2] - b.box[0] + 1; val ha = a.box[3] - a.box[1] + 1; val hb = b.box[3] - b.box[1] + 1
        if (!alike(a, b) || Math.abs(wa - wb) > maxOf(6, wa / 8) || Math.abs(ha - hb) > maxOf(6, ha / 8)) return false
        val far = maxOf(12, a.tall / 2)
        val ways = listOf(intArrayOf(b.box[0] - a.box[0], b.box[1] - a.box[1]), intArrayOf(b.box[2] - a.box[2], b.box[3] - a.box[3])).filter { Math.abs(it[0]) <= far && Math.abs(it[1]) <= far }
        if (ways.isEmpty()) return false
        val on = HashSet<Int>(); for (p in a.cells) on.addAll(p.asList())
        return ways.any { d -> var hit = 0; for (p in b.cells) for (i in p) { val x = i % w - d[0]; val y = i / w - d[1]; if (x in 0 until w && y in 0 until h && y * w + x in on) hit++ }; hit * 10 >= minOf(a.ink, b.ink) * 6 }
    }

    /** Whether [t] is one of the dialogue's own lines, or a part of one: in its area, and drawn as its lines are. */
    private fun spoken(t: Text): Boolean = areas.any { a ->
        within(t.box, a.box) && a.rows().let { r -> r == null || t.box[3] in r[0]..r[1] } && a.drawn()?.any { d ->
            (d[4] == 1) == t.dark && (0..2).all { Math.abs(d[it] - t.colour[it]) <= 36 } && t.tall * 10 in d[3] * 5..d[3] * 15
        } == true
    }

    private class Room(w: Int, h: Int) { val lum = ByteArray(w * h); val dark = BooleanArray(w * h); val around = Array(4) { ByteArray(w * h) } }
    private val rooms = java.util.concurrent.ConcurrentLinkedDeque<Room>()

    /** The texts of a picture. On any thread. */
    fun look(argb: IntArray): Look {
        val r = rooms.pollFirst() ?: Room(w, h)
        try {
            val all = ArrayList<Text>()
            for (dark in listOf(false, true)) {
                val px = if (dark) Negative.of(argb) else argb
                LetterTrack.lumOf(px, w, h, r.lum)
                for (t in textsOf(shapes(r.lum, r.dark, r.around, w, h, h * TALLEST / 100), px, w)) {
                    all.add(Text(t.cells, t.box, if (dark) IntArray(3) { 255 - t.colour[it] } else t.colour, t.tall, dark))
                }
            }
            return Look(all)
        } finally { rooms.addLast(r) }
    }

    companion object {
        const val LOOK_US = 170_000L       // a look at the picture so often
        const val LOOKS = 3                // ...and a text is one once so many have shown it
        const val YOUNG = 16               // for so many it may still be coming in: its letters are taken anew when more of them are seen
        const val LEAST_US = 600_000L      // it stays this long, at least...
        const val MOST_US = 60_000_000L    // ...and this long at most: what stands longer is a logo
        const val RING_US = 1_200_000L     // how far back its first frame is looked for
        const val BRIDGE_US = 200_000L     // it is still there when it comes back so soon (a flash)
        const val TOGETHER_US = 210_000L   // what comes and goes so near to each other is there together (one that fades in shows its larger part first)
        const val MOVED_US = 500_000L      // one that moves is seen in its next place so long before it is lost in the last
        const val WAIT_US = 900_000L       // ...and is sure there so long after
        const val SAME = 0.8               // how like its own its pattern is, where it is there
        const val MOST_AT = 3000           // so many of its pixels are looked at, at most
        const val PAST = 26                // so many frames before a text are kept, the pixels about it alone...
        const val PAST_AT = 60_000         // ...so many of them at most...
        const val PAST_MOST = 40           // ...and for so many texts at a time
        const val STILL = 5.0              // what a frame has beside so much of a text's pattern is no more than this on the whole, where the scene stands
        const val TRACE = 0.03             // so much of a text is a trace of it
        const val MOST_OF_IT = 0.6         // ...and one whose first plain frame has more than this came at once
        const val TRAIL = 0.06             // so much of it is one where the scene moves...
        const val PLAIN_YET = 0.92         // ...from a frame on that has less than this
        const val WANE_US = 700_000L       // a text that fades out is followed so long beyond the last frame that shows it plainly
        private const val ON = -1
        const val APART = 60.0             // the light of its letters is this far from that of what is around them
        const val DARK = 90                // what is no lighter is outside of any letter...
        const val RIM = 56                 // ...and so may be what is this much darker than what is beside it
        const val TALLEST = 30             // the tallest letter, in hundredths of the picture's height

        const val FLAT = 160               // a letter's own pixels spread this much at most (tenths of a step of 256)...
        const val FLAT_THIN = 240          // ...and one drawn so thin that every pixel of it is an edge, this much
        const val NEAR = 30                // the letters of a text are this near to each other in each of their colours...
        const val ONE = 10                 // ...and this near to the text's own, on the whole (thin ones: half as much again)
        const val EVEN = 90                // ...their own pixels spreading this much on the whole (tenths)
        const val EVEN_THIN = 220
        const val SMALL = 18               // letters less tall than this are small
        const val PEN = 22                 // half the thickness of their strokes, in hundredths of the tallest's height, at most

        /** A shape that may be a letter: its pixels, how it is drawn ([LetterTrack.traitsOf]) and which text it is of. */
        private class Shape(val p: IntArray, val t: IntArray) {
            var up = -1
            val pen get() = t[4]; val x0 get() = t[6]; val y0 get() = t[7]; val x1 get() = t[8]; val y1 get() = t[9]; val high = t[9] - t[7] + 1
            /** So thin, or so small, that hardly a pixel of it is not an edge. */
            val thin get() = pen <= 1 || pen == 2 && high < SMALL
        }

        /**
         * The texts among [shapes]: letters near each other, drawn in one colour and with one pen — whatever their rows: a
         * title may lean —, each with the dots and marks beside it. A larger writing they stand in, or shapes of the scene
         * about them, are drawn with another.
         */
        fun textsOf(shapes: List<IntArray>, px: IntArray, w: Int): List<Text> {
            val all = shapes.map { Shape(it, LetterTrack.traitsOf(it, px, w)) }.filter { it.t[3] <= if (it.thin) FLAT_THIN else FLAT }.sortedBy { it.x0 }
            val n = all.size; for (k in 0 until n) all[k].up = k
            fun root(a: Int): Int { var r = a; while (all[r].up != r) { all[r].up = all[all[r].up].up; r = all[r].up }; return r }
            val widest = all.maxOfOrNull { it.high } ?: 0
            for (i in 0 until n) {
                val a = all[i]
                for (j in i + 1 until n) {
                    val b = all[j]
                    if (b.x0 > a.x1 + widest) { if (all.subList(j, n).none { it.x0 <= a.x1 + widest }) break; continue }
                    val reach = maxOf(a.high, b.high) * 9 / 10
                    if (b.x0 - a.x1 > reach || b.y0 - a.y1 > reach || a.y0 - b.y1 > reach) continue
                    val p = maxOf(a.pen, b.pen); val q = minOf(a.pen, b.pen)
                    if (p - q > 1 && p * 10 > q * 19) continue
                    if (Math.abs(a.t[0] - b.t[0]) > NEAR || Math.abs(a.t[1] - b.t[1]) > NEAR || Math.abs(a.t[2] - b.t[2]) > NEAR) continue
                    val r1 = root(i); val r2 = root(j); if (r1 != r2) all[maxOf(r1, r2)].up = minOf(r1, r2)
                }
            }
            // the words of a line, and its lines: as far apart as their letters are tall
            val sets = (0 until n).groupBy { root(it) }.values.map { ks -> Block(ks.map { all[it] }) }.filter { it.tall >= WORD_TALL * 2 / 3 }.toMutableList()
            var i = 0
            while (i < sets.size) {
                val j = (i + 1 until sets.size).firstOrNull { sets[i].with(sets[it]) }
                if (j == null) i++ else { sets[i] = Block(sets[i].of + sets[j].of); sets.removeAt(j); i = 0 }
            }
            return sets.filter { it.text }.map { b -> Text(b.of.map { it.p }, b.box, b.colour, b.tall, false) }
        }

        /** Letters taken together: how they are drawn, all in all. */
        private class Block(val of: List<Shape>) {
            val ink = of.sumOf { it.t[5].toLong() }; val tall = of.maxOf { it.high }
            val box = intArrayOf(of.minOf { it.x0 }, of.minOf { it.y0 }, of.maxOf { it.x1 }, of.maxOf { it.y1 })
            val colour = IntArray(3) { c -> (of.sumOf { it.t[c].toLong() * it.t[5] } / ink).toInt() }
            private fun mean(v: (Shape) -> Int) = of.sumOf { v(it).toLong() * it.t[5] }.toDouble() / ink
            val pen = mean { it.pen }
            /** Drawn as text is: in one colour, flat, with a pen thin for its height; of two shapes or more (a word and its dot), longer than it is tall. */
            val text get() = tall >= WORD_TALL && of.size >= 2 && (maxOf(box[2] - box[0], box[3] - box[1]) + 1) * 10 >= tall * 11 && pen * 100 <= tall * PEN &&
                // a line of thin letters, several of them, may be less even: they are all edge
                (of.size >= 4 && of.all { it.thin }).let { thin -> mean { it.t[3] } <= (if (thin) EVEN_THIN else EVEN) && mean { q -> (0..2).maxOf { Math.abs(q.t[it] - colour[it]) } } * 2 <= ONE * (if (thin) 3 else 2) }
            fun with(b: Block): Boolean {
                val t = maxOf(tall, b.tall); if (minOf(tall, b.tall) * 5 < t * 2) return false
                if (!beside(box, b.box, t)) return false
                val p = maxOf(pen, b.pen); val q = minOf(pen, b.pen)
                return (p - q <= 1 || p <= q * 1.6) && (0..2).all { Math.abs(colour[it] - b.colour[it]) <= NEAR }
            }
        }

        const val WORD_TALL = 12           // the tallest letter of a text, at least

        /** Whether what is in [a] and in [b], letters as tall as [t], may be one text: as near as that to each other; and on one row, a word further. */
        private fun beside(a: IntArray, b: IntArray, t: Int): Boolean {
            val x = maxOf(a[0], b[0]) - minOf(a[2], b[2]); val y = maxOf(a[1], b[1]) - minOf(a[3], b[3])
            return y <= t && x <= (if (-y * 2 >= minOf(a[3] - a[1], b[3] - b[1])) t * 8 / 5 else t)
        }

        /** Whether box [a] lies in [b], half of it or more. */
        fun within(a: IntArray, b: IntArray): Boolean {
            val x = minOf(a[2], b[2]) - maxOf(a[0], b[0]) + 1; val y = minOf(a[3], b[3]) - maxOf(a[1], b[1]) + 1
            return x > 0 && y > 0 && x.toLong() * y * 2 >= (a[2] - a[0] + 1).toLong() * (a[3] - a[1] + 1)
        }

        fun boxOf(b: List<IntArray>) = intArrayOf(b.minOf { it[0] }, b.minOf { it[1] }, b.maxOf { it[2] }, b.maxOf { it[3] })

        /** [lum] every [thin] pixels, across and down. */
        fun thinned(lum: ByteArray, w: Int, h: Int, thin: Int): ByteArray {
            if (thin == 1) return lum
            val a = maxOf(1, w / thin); val b = maxOf(1, h / thin); val o = ByteArray(a * b)
            for (y in 0 until b) for (x in 0 until a) o[y * a + x] = lum[y * thin * w + x * thin]
            return o
        }

        /**
         * What is outside of light letters: what is dark, and, beside a letter with no outline of its own, what is nearer to the
         * darkest than to the lightest within two pixels of it, where the two are [RIM] or more apart.
         */
        private fun outside(lum: ByteArray, dark: BooleanArray, around: Array<ByteArray>, w: Int, h: Int) {
            val (hi, lo, top, low) = around
            for (y in 0 until h) { val o = y * w
                for (x in 0 until w) {
                    var m = lum[o + x].toInt() and 255; var n = m
                    if (x > 0) { val v = lum[o + x - 1].toInt() and 255; if (v > m) m = v; if (v < n) n = v }
                    if (x > 1) { val v = lum[o + x - 2].toInt() and 255; if (v > m) m = v; if (v < n) n = v }
                    if (x < w - 1) { val v = lum[o + x + 1].toInt() and 255; if (v > m) m = v; if (v < n) n = v }
                    if (x < w - 2) { val v = lum[o + x + 2].toInt() and 255; if (v > m) m = v; if (v < n) n = v }
                    hi[o + x] = m.toByte(); lo[o + x] = n.toByte()
                } }
            for (y in 0 until h) { val o = y * w
                val a = if (y > 1) o - 2 * w else o; val b = if (y > 0) o - w else o; val c = if (y < h - 1) o + w else o; val d = if (y < h - 2) o + 2 * w else o
                for (x in 0 until w) {
                    val v = lum[o + x].toInt() and 255
                    if (v <= DARK) { dark[o + x] = true; continue }
                    val m = maxOf(maxOf(hi[o + x].toInt() and 255, hi[a + x].toInt() and 255, hi[b + x].toInt() and 255), hi[c + x].toInt() and 255, hi[d + x].toInt() and 255)
                    if (m - v < RIM) { dark[o + x] = false; continue }
                    val n = minOf(minOf(lo[o + x].toInt() and 255, lo[a + x].toInt() and 255, lo[b + x].toInt() and 255), lo[c + x].toInt() and 255, lo[d + x].toInt() and 255)
                    dark[o + x] = 2 * v < m + n
                } }
        }

        /** The light shapes of [lum] that may be letters, each as its pixels: closed in all round ([outside]); neither a speck nor too large. */
        fun shapes(lum: ByteArray, dark: BooleanArray, around: Array<ByteArray>, w: Int, h: Int, tallest: Int): List<IntArray> {
            outside(lum, dark, around, w, h)
            // the runs of each row that are not dark, joined to those above them
            var x0 = IntArray(4096); var x1 = IntArray(4096); var yy = IntArray(4096); var up = IntArray(4096); var n = 0
            fun root(a: Int): Int { var r = a; while (up[r] != r) { up[r] = up[up[r]]; r = up[r] }; return r }
            var from = 0; var to = 0
            for (y in 0 until h) {
                val o = y * w; val start = n; var x = 0; var p = from
                while (x < w) {
                    if (dark[o + x]) { x++; continue }
                    val a = x
                    while (x < w && !dark[o + x]) x++
                    if (n == x0.size) { val s = n * 2; x0 = x0.copyOf(s); x1 = x1.copyOf(s); yy = yy.copyOf(s); up = up.copyOf(s) }
                    x0[n] = a; x1[n] = x - 1; yy[n] = y; up[n] = n
                    while (p < to && x1[p] < a) p++
                    var q = p
                    while (q < to && x0[q] <= x - 1) { val r1 = root(n); val r2 = root(q); if (r1 != r2) { if (r1 < r2) up[r2] = r1 else up[r1] = r2 }; q++ }
                    n++
                }
                from = start; to = n
            }
            val size = IntArray(n); val top = IntArray(n) { Int.MAX_VALUE }; val bot = IntArray(n) { -1 }; val sum = LongArray(n); val edge = BooleanArray(n)
            for (k in 0 until n) { val r = root(k); up[k] = r; size[r] += x1[k] - x0[k] + 1; top[r] = minOf(top[r], yy[k]); bot[r] = maxOf(bot[r], yy[k])
                for (i in yy[k] * w + x0[k]..yy[k] * w + x1[k]) sum[r] += (lum[i].toInt() and 255).toLong()
                if (x0[k] == 0 || x1[k] == w - 1 || yy[k] == 0 || yy[k] == h - 1) edge[r] = true }
            val slot = IntArray(n) { -1 }; val list = ArrayList<IntArray>(); val fill = ArrayList<Int>()
            for (k in 0 until n) if (up[k] == k && !edge[k] && size[k] >= 8 && size[k] <= 4 * tallest * tallest && bot[k] - top[k] < tallest && sum[k] / size[k] >= 110) { slot[k] = list.size; list.add(IntArray(size[k])); fill.add(0) }
            val at = fill.toIntArray()
            for (k in 0 until n) { val s = slot[up[k]]; if (s < 0) continue; val p = list[s]; for (i in yy[k] * w + x0[k]..yy[k] * w + x1[k]) p[at[s]++] = i }
            return list
        }
    }
}
