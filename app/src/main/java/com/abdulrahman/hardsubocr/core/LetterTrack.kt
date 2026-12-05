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
class LetterTrack(private val w: Int, private val h: Int, private val bridgeUs: Long = 440_000L, private val frameUs: Long = 41_708L) {

    /** Frames of the same letters that begin a line: [CONFIRM_US] of them, [CONFIRM] at least. */
    private val confirmN = maxOf(CONFIRM, Math.round(CONFIRM_US.toDouble() / frameUs.coerceAtLeast(1)).toInt())
    /** Frames without its letters that end a line: [END_US] of them, [END_RUN] at least. */
    private val endN = maxOf(END_RUN, Math.round(END_US.toDouble() / frameUs.coerceAtLeast(1)).toInt())

    /** A finished subtitle: its time, its picture (outside its lines blacked out), its ink and its box. */
    class Line(val startUs: Long, val endUs: Long, val argb: IntArray, val ink: Int, val box: IntArray)

    /** One frame: its pixels and its letter pixels (any letter, for identity). */
    private class Frame(val us: Long, val argb: IntArray, val mask: IntArray)

    /** The letters of one place on the screen (a subtitle of one or more lines, or a sign) as a frame showed them. */
    private inner class Group(val f: Frame, val patches: List<IntArray>) {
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
        fun keptIn(o: Frame, ref: Frame = f): IntArray {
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
        fun kept(o: Frame, ref: Frame = f): List<IntArray> = patches.filter { on(it, ref.argb, o) }
        fun keptInk(o: Frame, ref: Frame = f): Int = patches.sumOf { if (on(it, ref.argb, o)) it.size else 0 }
        fun only(ps: List<IntArray>) = Group(f, ps)
    }

    private inner class Track(var anchor: Group, val startUs: Long, var last: Frame) {
        var endUs = startUs
        var best: Frame = anchor.f
        var bestOthers: List<IntArray> = emptyList()   // the boxes of the other lines its picture shows
        var bestScore = anchor.ink
        var lost = 0
        var lostAt = 0L
        var born = 0L
    }

    private inner class Cand(val first: Group) { var kept = first; var count = 0 }

    /** For checks: what the tracker decided, frame by frame (null in the app). */
    var debug: ((String) -> Unit)? = null
    private fun bx(b: IntArray) = "${b[0]}-${b[2]}x${b[1]}-${b[3]}"

    private val tracks = ArrayList<Track>()
    private val held = ArrayList<Track>()   // closed lines that may still come back, or be one subtitle with another
    private var cands = ArrayList<Cand>()
    private val out = ArrayList<Line>()
    private val placeAt = IntArray(w * h)       // the place of this frame each letter pixel belongs to, or -1
    private val scratch = BooleanArray(w * h)
    private val freeAt = BooleanArray(w * h)    // letters of this frame no open line holds
    private var pushes = 0L

    /** One frame: [mask] from [ClassicViews.letters] (null when it found none). Returns the subtitles finished so far. */
    fun push(us: Long, argb: IntArray, mask: IntArray?): List<Line> {
        pushes++
        val f = if (mask != null) Frame(us, argb, mask) else null
        val places = if (mask != null) placesOf(groupsOf(components(mask).filter { stroke(it) }, argb, mask)) else emptyList()
        val placeBox = places.map { boxOf(it) }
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
                a.bands[it][2] >= maxOf(MIN_INK, a.ink / 4) && a.bands[it][3] >= 3 && kept[it] * 10 < a.bands[it][2] * 4
            }
            var stays = f != null && keptAll * 10 >= a.ink * KEEP10 && !lineGone
            // the letters of this frame in its place, and those of them it does not explain
            val mine = placesUnder(a, places)
            val extra = if (f != null) mine.sumOf { k -> places[k].sumOf { p -> if (on(p, f.argb, a.f, t.last.argb)) 0 else p.size } } else 0
            // new letters where its letters are, in any place: a line in place of it, not the scene leaving it
            val fresh = if (f == null || stays) 0 else places.indices.sumOf { k ->
                val b = placeBox[k]
                if (b[2] < a.box[0] || b[0] > a.box[2] || b[3] < a.box[1] || b[1] > a.box[3]) 0
                else places[k].sumOf { p -> if (on(p, f.argb, a.f, t.last.argb)) 0 else p.size }
            }
            // what stays must still be a line of letters, and a good part of it: a desk's leg left alone when
            // «اعتقد أنها تعطينا نظرة الموت» went was taken for the line for three more seconds
            if (!stays && !lineGone && f != null && keptAll >= maxOf(MIN_INK, a.ink / 4) && maxOf(extra, fresh) * 4 <= keptAll &&
                groupsOf(a.kept(f, t.last), a.f.argb).sumOf { g -> g.patches.sumOf { it.size } } * 2 >= keptAll) {
                // part of what it took for letters left with the scene and nothing new came: the letters that
                // stayed are the line
                t.anchor = a.only(a.kept(f, t.last)); stays = true
                debug?.invoke("$us shrink ${t.startUs} ${a.ink}->${t.anchor.ink} box ${bx(t.anchor.box)}")
                t.bestScore = Int.MIN_VALUE // its picture from now on: the one that shows these letters best
            }
            if (stays && f != null) {
                t.lost = 0; t.endUs = us; t.last = f
                // the letters of its place that lie on its own are its own; any other, beside it, under it or over
                // it, is left to the lines that may begin (3.0.23: a small «ما..» appearing in the place of a larger shape
                // of the scene was its line's for as long as that shape stayed)
                for (q in t.anchor.patches) for (i in q) scratch[i] = true
                for (k in mine) for (p in places[k]) if (covered(p)) taken.add(p)
                for (q in t.anchor.patches) for (i in q) scratch[i] = false
                // its picture: the frame that shows its letters best and least of anything else in its place
                val score = t.anchor.keptInk(f, t.last) - others(t.anchor, mine.flatMap { places[it] }) / 2
                if (score > t.bestScore) {
                    t.best = f; t.bestScore = score
                    t.bestOthers = places.indices.filter { it !in mine }.map { placeBox[it] }
                }
            } else {
                if (t.lost == 0) t.lostAt = us
                t.lost++
                if (t.lost >= endN) { tracks.remove(t); t.endUs = t.lostAt; held.add(t); debug?.invoke("$us end ${t.startUs} at ${t.lostAt} kept $keptAll of ${a.ink} lineGone $lineGone extra $extra") }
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
            val next = ArrayList<Cand>()
            val hold = HashSet<IntArray>()
            for (p in free) for (i in p) freeAt[i] = true
            for (c in cands) {
                // the letters it kept that this frame still shows, free: what left with the scene leaves it
                val still = c.kept.only(c.kept.kept(f))
                if (still.ink < MIN_INK || onMarked(still, freeAt, f) * 10 < still.ink * SAME10) continue
                c.count++
                c.kept = still
                for (q in still.patches) for (i in q) scratch[i] = true
                for (p in free) if (p !in hold && covered(p)) hold.add(p)
                for (q in still.patches) for (i in q) scratch[i] = false
                if (c.count + 1 >= confirmN) {
                    if (groupsOf(still.patches, still.f.argb).sumOf { x -> x.patches.sumOf { it.size } } * 2 >= still.ink) begin(c, f)
                } else next.add(c)
            }
            for (p in free) for (i in p) freeAt[i] = false
            // letters no waiting line holds: a line may begin with them
            for (pl in placesOf(groupsOf(free.filter { it !in hold }, argb, mask!!))) {
                if (pl.sumOf { it.size } >= MIN_INK) { next.add(Cand(Group(f, pl))); debug?.invoke("$us cand ${bx(boxOf(pl))} ink ${pl.sumOf { it.size }}") }
            }
            cands = next
        } else cands = ArrayList()
        flush(us, false)
        return drain()
    }

    fun finish(us: Long): List<Line> {
        for (t in ArrayList(tracks)) { t.endUs = if (t.lost > 0) t.lostAt else us; held.add(t) }
        tracks.clear()
        flush(us, true)
        return drain()
    }

    private fun drain(): List<Line> { val r = out.sortedBy { it.startUs }; out.clear(); return r }

    private fun begin(c: Cand, now: Frame) {
        val anchor = if (c.kept.ink >= MIN_INK) c.kept else c.first
        val start = c.first.f.us
        // two waiting lines that held the same letters: the first to begin is the line
        if (tracks.any { t -> t.born == pushes && onGroup(anchor, t.anchor) * 2 >= anchor.ink }) return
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
                if (start - t.startUs >= confirmN * frameUs - frameUs / 2) { t.endUs = start; held.add(t) }
                debug?.invoke("${now.us} closed ${t.startUs} by new ${start} under $under of ${t.anchor.ink}")
            }
        }
        for (p in anchor.patches) for (i in p) scratch[i] = false
        // the same letters back within the bridge: the line that left, again
        val back = held.lastOrNull { start - it.endUs in 0..bridgeUs && sameGroup(it.anchor, anchor) }
        if (back != null) { held.remove(back); back.lost = 0; back.endUs = now.us; back.last = now; back.born = pushes; tracks.add(back); return }
        debug?.invoke("${now.us} begin $start ink ${anchor.ink} box ${bx(anchor.box)}")
        tracks.add(Track(anchor, start, now).also { it.endUs = now.us; it.best = c.first.f; it.bestScore = anchor.ink; it.born = pushes })
    }

    /** Closed lines past the bridge come out; lines that began and ended together, one above the other, as one. */
    private fun flush(us: Long, all: Boolean) {
        val ready = held.filter { all || us - it.endUs > bridgeUs }
        if (ready.isEmpty()) return
        val batch = held.filter { t -> all || ready.any { Math.abs(t.endUs - it.endUs) <= 2 * frameUs } }.sortedBy { it.startUs }
        held.removeAll(batch.toSet())
        val used = BooleanArray(batch.size)
        for (i in batch.indices) {
            if (used[i]) continue
            used[i] = true
            val group = arrayListOf(batch[i])
            for (j in i + 1 until batch.size) {
                if (used[j]) continue
                val b = batch[j]
                if (group.any { a -> Math.abs(a.startUs - b.startUs) <= 2 * frameUs && Math.abs(a.endUs - b.endUs) <= 2 * frameUs && stacked(a.anchor.box, b.anchor.box) }) {
                    used[j] = true; group.add(b)
                }
            }
            val main = group.maxByOrNull { it.anchor.ink }!!
            val box = intArrayOf(group.minOf { it.anchor.box[0] }, group.minOf { it.anchor.box[1] }, group.maxOf { it.anchor.box[2] }, group.maxOf { it.anchor.box[3] })
            out.add(Line(group.minOf { it.startUs }, group.maxOf { it.endUs }, only(main.best.argb, box, main.bestOthers), group.sumOf { it.anchor.ink }, box))
        }
    }

    /** The picture with everything outside [box] (and a margin for marks beside the line) blacked out. */
    private fun only(argb: IntArray, box: IntArray, others: List<IntArray> = emptyList()): IntArray {
        val lh = box[3] - box[1] + 1
        val x0 = maxOf(0, box[0] - maxOf(24, lh * 2)); val x1 = minOf(w - 1, box[2] + maxOf(24, lh * 2))
        val y0 = maxOf(0, box[1] - maxOf(6, lh * 6 / 10)); val y1 = minOf(h - 1, box[3] + maxOf(6, lh * 6 / 10))
        val o = IntArray(w * h) { 0xFF000000.toInt() }
        for (y in y0..y1) System.arraycopy(argb, y * w + x0, o, y * w + x0, x1 - x0 + 1)
        // 3.0.23: another line in the margin (the line above «في الحقيقة...», followed on its own) is blacked
        // out too, but for what lies in this line's own box: its reading is this line's text only
        for (b in others) for (y in maxOf(y0, b[1] - 2)..minOf(y1, b[3] + 2)) for (x in maxOf(x0, b[0] - 2)..minOf(x1, b[2] + 2)) {
            if (x in box[0]..box[2] && y in box[1]..box[3]) continue
            o[y * w + x] = 0xFF000000.toInt()
        }
        return o
    }

    /** Two lines of text one above the other: they overlap sideways, and less than a line apart. */
    private fun stacked(a: IntArray, b: IntArray): Boolean {
        val ov = minOf(a[2], b[2]) - maxOf(a[0], b[0])
        val narrow = minOf(a[2] - a[0], b[2] - b[0])
        val gap = maxOf(a[1], b[1]) - minOf(a[3], b[3])
        val lh = maxOf(a[3] - a[1], b[3] - b[1])
        return ov * 10 >= narrow * 3 && gap <= lh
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
    private fun on(p: IntArray, col: IntArray, b: Frame, bCol: IntArray = b.argb): Boolean {
        var best = 0
        for (dy in -1..1) for (dx in -1..1) {
            var hit = 0
            for (i in p) {
                val x = i % w + dx; val y = i / w + dy
                if (x < 0 || x >= w || y < 0 || y >= h) continue
                val j = y * w + x
                if (b.mask[j] != -1 && same(col[i], bCol[j])) hit++
            }
            if (hit > best) best = hit
        }
        return best * 10 >= p.size * 8
    }

    /** Whether half of [p]'s pixels or more lie on (±1 px) the pixels marked in [scratch]. */
    private fun covered(p: IntArray): Boolean {
        var on = 0
        for (i in p) { val x = i % w; val y = i / w
            if (scratch[i] || (x > 0 && scratch[i - 1]) || (x < w - 1 && scratch[i + 1]) || (y > 0 && scratch[i - w]) || (y < h - 1 && scratch[i + w])) on++ }
        return on * 2 >= p.size
    }

    /** Ink of [a]'s letters that lie on pixels marked in [marks] (±1 px) in frame [b]'s colour. */
    private fun onMarked(a: Group, marks: BooleanArray, b: Frame): Int {
        var ink = 0
        for (p in a.patches) {
            var best = 0
            for (dy in -1..1) for (dx in -1..1) {
                var hit = 0
                for (i in p) {
                    val x = i % w + dx; val y = i / w + dy
                    if (x < 0 || x >= w || y < 0 || y >= h) continue
                    val j = y * w + x
                    if (marks[j] && same(a.f.argb[i], b.argb[j])) hit++
                }
                if (hit > best) best = hit
            }
            if (best * 10 >= p.size * 8) ink += p.size
        }
        return ink
    }

    /** Ink of [ps] that does not lie on [a]'s letters (±1 px). */
    private fun others(a: Group, ps: List<IntArray>): Int {
        for (p in a.patches) for (i in p) { scratch[i] = true; if (i % w > 0) scratch[i - 1] = true; if (i % w < w - 1) scratch[i + 1] = true
            if (i >= w) scratch[i - w] = true; if (i + w < w * h) scratch[i + w] = true }
        var n = 0
        for (p in ps) { var on = 0; for (i in p) if (scratch[i]) on++; if (on * 2 < p.size) n += p.size }
        for (p in a.patches) for (i in p) { scratch[i] = false; if (i % w > 0) scratch[i - 1] = false; if (i % w < w - 1) scratch[i + 1] = false
            if (i >= w) scratch[i - w] = false; if (i + w < w * h) scratch[i + w] = false }
        return n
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
            if (near && a.boxed == b.boxed && tMax * 2 <= tMin * 3 && aligned &&
                Math.abs(a.r - b.r) + Math.abs(a.g - b.g) + Math.abs(a.b - b.b) <= LINE_COLOUR) parent[root(i)] = root(j)
        }
        return (0 until n).groupBy { root(it) }.values.map { ks -> ks.flatMap { lines[it].patches } }
    }

    /** The same letters on both, nothing much else: each keeps most of the other's. */
    private fun sameGroup(a: Group, b: Group): Boolean =
        onGroup(a, b) * 10 >= a.ink * SAME10 && onGroup(b, a) * 10 >= b.ink * SAME10

    /** Ink of [a]'s letters that lie on [b]'s own letters (±1 px) in [b]'s colour — not on other letters of its frame. */
    private fun onGroup(a: Group, b: Group): Int {
        for (p in b.patches) for (i in p) scratch[i] = true
        var ink = 0
        for (p in a.patches) {
            var best = 0
            for (dy in -1..1) for (dx in -1..1) {
                var hit = 0
                for (i in p) {
                    val x = i % w + dx; val y = i / w + dy
                    if (x < 0 || x >= w || y < 0 || y >= h) continue
                    val j = y * w + x
                    if (scratch[j] && same(a.f.argb[i], b.f.argb[j])) hit++
                }
                if (hit > best) best = hit
            }
            if (best * 10 >= p.size * 8) ink += p.size
        }
        for (p in b.patches) for (i in p) scratch[i] = false
        return ink
    }

    private fun same(p: Int, q: Int): Boolean =
        Math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) + Math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) +
            Math.abs((p and 255) - (q and 255)) <= SAME_COLOUR

    /** The patches this tracker takes for letters of lines of text in one frame (for checks and tests). */
    fun subtitlePatches(argb: IntArray, mask: IntArray): List<IntArray> = groupsOf(components(mask).filter { stroke(it) }, argb).flatMap { it.patches }

    /**
     * A letter is drawn with a pen: thin strokes, thick only where strokes meet (the joint of «عم»), and then
     * long for its thickness. A collar, a desk or a chair back the letters view took for one is a solid
     * shape: thick, and about as long as it is thick.
     */
    private fun stroke(p: IntArray): Boolean {
        val d = depth(p)
        return d <= maxOf(5, h / 36) || (d <= maxOf(8, h / 21) && p.size >= 9 * d * d)
    }

    /** How many 4-neighbour erosions a patch takes to vanish: half its thickest stroke. */
    private fun depth(p: IntArray): Int {
        var x0 = w; var y0 = h; var x1 = 0; var y1 = 0
        for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        val bw = x1 - x0 + 3; val bh = y1 - y0 + 3
        val d = IntArray(bw * bh)
        for (i in p) d[(i / w - y0 + 1) * bw + (i % w - x0 + 1)] = 1 shl 20
        for (y in 1 until bh - 1) for (x in 1 until bw - 1) { val k = y * bw + x; if (d[k] != 0) d[k] = minOf(d[k], d[k - 1] + 1, d[k - bw] + 1) }
        var m = 0
        for (y in bh - 2 downTo 1) for (x in bw - 2 downTo 1) { val k = y * bw + x; if (d[k] != 0) { d[k] = minOf(d[k], d[k + 1] + 1, d[k + bw] + 1); if (d[k] > m) m = d[k] } }
        return m
    }

    private fun components(mask: IntArray): List<IntArray> {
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

    private fun groupsOf(all: List<IntArray>, argb: IntArray, mask: IntArray? = null): List<Txt> {
        if (all.isEmpty()) return emptyList()
        class B(val p: IntArray) { var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
            init { for (i in p) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y } }
            val hh get() = y1 - y0 + 1; val cy get() = (y0 + y1) / 2 }
        val bs = all.map { B(it) }
        // 3.0.23: each line is measured by its own tallest letter, not by the tallest shapes of the frame: legs
        // walking behind «ناعم جدا» were twice its height, and for three frames no letter of it could start a line
        val heights = bs.map { it.hh }.filter { it >= 6 }.sorted()
        val typ = if (heights.isEmpty()) 6 else heights[heights.size / 2]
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
        const val MIN_INK = 150
        const val KEEP10 = 6       // a line goes on while 60 % of its letters stay
        const val SAME10 = 8       // two frames of one beginning line share 80 % of their letters
        const val CONFIRM = 3      // frames of the same letters that begin a line, at least...
        const val CONFIRM_US = 200_000L // ...and 200 ms of them (5 frames at 24 fps, 12 at 60): text that scrolls (an advert) or a
                                        // shape of a moving scene never stays that long; no subtitle is shorter
        const val END_RUN = 2      // frames without them that end it, at least...
        const val END_US = 80_000L // ...and 80 ms of them (5 frames at 60 fps); it still ends at the first of them
        const val SAME_COLOUR = 60
        const val GAP10 = 13       // letters of one line are less than 1.3 letter heights apart
        const val LINE_COLOUR = 90 // a patch this far (r+g+b) from its line's colour is the scene's
    }
}
