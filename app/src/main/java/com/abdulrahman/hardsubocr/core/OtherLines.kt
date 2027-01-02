package com.abdulrahman.hardsubocr.core

import java.util.concurrent.Future

/**
 * 3.0.63: the lines of an area that are drawn in other colours than the engine finds ([FilmColours.Told.others]): a song's, another
 * person's. Each of those colours has a tracker of its own ([LetterTrack]), which is shown the film as they show it ([ColourView]) while
 * its lines may come; so their times are told as the dialogue's are. What the app's reader does not read plainly, in Arabic, is no line
 * of them.
 *
 * They meet the area's own lines once the film is over ([finish]). While these colours are followed, those wait too ([holds]). The
 * dialogue's stay as they are, and what stood on the screen with one of them for most of its time is on its picture already. A picture
 * of any other text the engine gave there — a song's words in the film's own language, a few letters of a line it does not see whole —
 * gives way to the line found by these colours.
 *
 * All of it on the thread that follows the lines, but for [Lane.sees].
 */
class OtherLines(
    colours: List<FilmColours.Other>,
    /** The colour of the dialogue's letters, if it is known. */
    private val own: IntArray?,
    private val w: Int,
    private val tracker: () -> LetterTrack,
    /** Has the app's reader look at a line's picture ([ScreenCheck.said]). */
    private val ask: (LetterTrack.Line) -> Future<ScreenCheck.Said?>
) {
    /** One of the colours, and when it is looked for. */
    class Lane internal constructor(val view: ColourView, val spans: List<LongArray>) {
        internal var track: LetterTrack? = null
        /** Whether a frame shown at [us] is looked at by these colours. */
        fun sees(us: Long): Boolean = spans.any { us >= it[0] && us < it[1] }
    }
    val lanes = colours.map { Lane(it.view, it.spans) }

    /** A line that waits, its pictures put away. [strange]: found by one of these colours, and yet its letters are the dialogue's. */
    private inner class Kept(line: LetterTrack.Line, val said: Future<ScreenCheck.Said?>, val strange: Boolean = false) {
        private val argb = Packed.of(line.argb, w); private val blend = line.blend?.let { Packed.of(it, w) }; private val came = line.came?.let { Packed.of(it, w) }
        val line = line.with(if (argb == null) line.argb else IntArray(0), if (blend == null) line.blend else null, if (came == null) line.came else null)
        fun whole() = line.with(argb?.open() ?: line.argb, blend?.open() ?: line.blend, came?.open() ?: line.came)
    }
    private val found = ArrayList<Kept>(); private val waiting = ArrayList<Kept>()

    /** The next frame: [seen], what [lane] shows of it and what the engine finds there, or null: it does not look then; [came]: the frame as it came; [cameLum]: its luminance. */
    fun push(lane: Lane, us: Long, seen: IntArray?, mask: IntArray?, prep: LetterTrack.Prep?, came: IntArray?, cameLum: ByteArray? = null) {
        if (seen == null) { lane.track?.let { t -> lane.track = null; take(lane, t.finish(us)) }; return }
        take(lane, (lane.track ?: tracker().also { it.light = ColourView.LIGHT.toInt(); lane.track = it }).push(us, seen, mask, prep, came, cameLum))
    }
    private fun take(lane: Lane, lines: List<LetterTrack.Line>) { for (l in lines) if (l.inks.isNotEmpty()) found.add(Kept(l, ask(l), strange(l, lane))) }

    internal fun takeForTest(lane: Lane, lines: List<LetterTrack.Line>) = take(lane, lines)

    /** Whether the letters of [l], as the film shows them, are rather in the dialogue's colour than in that of [lane]: a line of the dialogue, some of whose letters these colours show too. */
    private fun strange(l: LetterTrack.Line, lane: Lane): Boolean {
        val c = own ?: return false; val came = l.came ?: return false; val n = IntArray(256 * 3); var all = 0
        for (row in l.letters) for (p in row) for (i in p) { val q = came[i]; n[(q shr 16) and 255]++; n[256 + ((q shr 8) and 255)]++; n[512 + (q and 255)]++; all++ }
        if (all == 0) return false
        val middle = IntArray(3) { k -> var sum = 0; var v = 0; while (v < 255) { sum += n[k * 256 + v]; if (sum * 2 >= all) break; v++ }; v }
        return far(middle, c) < far(middle, lane.view.letters)
    }

    /** The area's own next line. Whether it waits here, other colours being followed at its time. */
    fun holds(l: LetterTrack.Line): Boolean {
        if (lanes.none { a -> a.spans.any { l.startUs < it[1] && l.endUs > it[0] } }) return false
        waiting.add(Kept(l, ask(l))); return true
    }

    /** The film is over at [endUs]: the lines that waited, and those of the other colours, in the order they begin. */
    fun finish(endUs: Long): List<LetterTrack.Line> {
        for (a in lanes) a.track?.let { t -> a.track = null; take(a, t.finish(endUs)) }
        fun arabic(k: Kept) = runCatching { k.said.get() }.getOrNull()?.arabic == true
        fun times(l: List<Kept>) = l.map { longArrayOf(it.line.startUs, it.line.endUs) }
        // the dialogue's: in its look, no nearer to one of these colours than to its own, and Arabic by its own letters
        val mine = waiting.filter { k -> k.line.own && k.line.inks.none { other(it) } && arabic(k) }
        val (spoken, rest) = waiting.partition { k -> k in mine && k.said.get()?.whole == false }
        // (a few letters of a line of the dialogue, shown by another line's colours, are none beside that line itself)
        val seen = found.filter { arabic(it) && !(it.strange && covered(time(it), times(mine))) }
        // (what the area's own way followed for clearly longer than these colours did is that line, where it says the same as all that they have at its time)
        val lines = seen + rest.filter { q -> arabic(q) && seen.filter { covered(time(it), listOf(time(q))) }.let { l -> l.isNotEmpty() && l.all { alike(text(it), text(q)) } && q.line.endUs - q.line.startUs >= l.sumOf { it.line.endUs - it.line.startUs } + LONGER_US } }
        val kept = whole(chosen(times(lines), times(spoken)).map { lines[it] })
        // a picture of nothing plain beside a line, as it comes or goes, is that line's
        fun beside(q: Kept) = !q.line.own && !arabic(q) && kept.any { k -> k.startUs - q.line.endUs in 0..STEP_US || q.line.startUs - k.endUs in 0..STEP_US }
        return (spoken.map { it.whole() } + kept + rest.filter { q -> !covered(time(q), kept.map { longArrayOf(it.startUs, it.endUs) }) && !beside(q) }.map { it.whole() }).sortedBy { it.startUs }
    }

    private fun time(k: Kept) = longArrayOf(k.line.startUs, k.line.endUs)
    private fun text(k: Kept) = runCatching { k.said.get() }.getOrNull()?.text ?: ""

    /**
     * [kept] with the parts of one line as one: a line that comes slowly, or that a cut of the scene behind it broke, says the same on. Its picture
     * is the longest part's. 3.0.64: or what is seen of one is a part of the other, letters and words, where it was: a line that fades shows fewer of
     * its letters from frame to frame, and the song of an episode had four of its lines in two and three parts for it.
     */
    private fun whole(kept: List<Kept>): List<LetterTrack.Line> {
        val out = ArrayList<LetterTrack.Line>(); val l = kept.sortedBy { it.line.startUs }; var i = 0
        while (i < l.size) {
            var j = i; while (j + 1 < l.size && l[j + 1].line.startUs - l[j].line.endUs in -STEP_US..STEP_US && (i..j).any { alike(text(l[it]), text(l[j + 1])) || partOf(l[it].line, text(l[it]), l[j + 1].line, text(l[j + 1]), w) }) j++
            val best = (i..j).maxByOrNull { l[it].line.endUs - l[it].line.startUs }!!
            out += l[best].whole().let { if (i == j) it else it.lasting(l[i].line, l[j].line) }; i = j + 1
        }
        return out
    }

    /** Whether [ink] ([LetterTrack.Line.inks]) is rather one of these colours than the dialogue's. */
    private fun other(ink: IntArray): Boolean {
        val dialogue = own?.let { far(ink, it) } ?: (SAME * SAME)
        return lanes.any { a -> a.view.found.any { far(ink, it) < dialogue } }
    }

    companion object {
        private const val SAME = 75
        private fun far(a: IntArray, b: IntArray): Int { var d = 0; for (k in 0..2) d += (a[k] - b[k]) * (a[k] - b[k]); return d }

        /** So near one another two pictures of a line are one after the other: a few frames that show it badly lie between them. */
        private const val STEP_US = 160_000L
        private const val LONGER_US = 300_000L
        /** A line comes, or goes, in no more than this; and a part of it has so much ink at least, pixels. */
        private const val FADE_US = 500_000L
        private const val LEAST_INK = 40

        /**
         * 3.0.64: whether what is seen of one line is a part of the other, or as good as all of it: the letters of the one with fewer of them lie on the
         * other's (a point more or less, as the film's coding has them), and what was read of it is a stretch of the other's words, or nearly. The
         * letters alone do not tell: of two short words in thick letters, one after the other in one place, nine tenths of the ink may do so; nor do the
         * words, of a few pale letters. Of a part that is there for long all of its ink counts: a line that goes on with other words is another line.
         */
        internal fun partOf(a: LetterTrack.Line, said: String, b: LetterTrack.Line, heard: String, w: Int): Boolean {
            fun ink(l: LetterTrack.Line) = l.letters.sumOf { row -> row.sumOf { it.size } }
            val (few, many) = if (ink(a) <= ink(b)) a to b else b to a
            val n = ink(few); if (n < LEAST_INK || few.endUs - few.startUs > FADE_US && n * 3 < ink(many) * 2) return false
            val on = HashSet<Int>(ink(many) * 4)
            for (row in many.letters) for (p in row) for (i in p) for (d in -1..1) { on.add(i + d); on.add(i + d - w); on.add(i + d + w) }
            var there = 0; for (row in few.letters) for (p in row) for (i in p) if (i in on) there++
            val share = there.toDouble() / n; val off = stretch(said, heard)
            return share >= 0.85 && off <= 0.34 || share >= 0.97 && off <= 0.5
        }

        /** How far the shorter of two readings is from a stretch of the longer one: edits for each of its letters. */
        internal fun stretch(a: String, b: String): Double {
            fun bare(s: String) = s.filter { it.isLetterOrDigit() }
            val (x, y) = bare(a).let { p -> bare(b).let { q -> if (p.length <= q.length) p to q else q to p } }
            if (x.length < 3) return if (x.isNotEmpty() && x in y) 0.5 else 1.0
            var d = IntArray(y.length + 1)
            for (i in 1..x.length) { val n = IntArray(y.length + 1); n[0] = i; for (j in 1..y.length) n[j] = minOf(d[j] + 1, n[j - 1] + 1, d[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1); d = n }
            return d.min().toDouble() / x.length
        }

        /** Whether two readings are of the same words: at least three of four of their letters. */
        internal fun alike(a: String, b: String): Boolean {
            val x = a.filter { it.isLetterOrDigit() }; val y = b.filter { it.isLetterOrDigit() }; if (minOf(x.length, y.length) < 3) return x == y && x.isNotEmpty()
            var d = IntArray(y.length + 1) { it }
            for (i in 1..x.length) { val n = IntArray(y.length + 1); n[0] = i; for (j in 1..y.length) n[j] = minOf(d[j] + 1, n[j - 1] + 1, d[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1); d = n }
            return d[y.length] * 4 <= maxOf(x.length, y.length)
        }

        /** Which of the lines [found] (their beginnings and ends) are lines by themselves: none that the [spoken] ones, or a longer one of its own kind, cover for the most part. */
        internal fun chosen(found: List<LongArray>, spoken: List<LongArray>): List<Int> {
            val out = ArrayList<Int>()
            for (k in found.indices.sortedByDescending { found[it][1] - found[it][0] }) if (!covered(found[k], spoken) && !covered(found[k], out.map { found[it] })) out.add(k)
            return out.sorted()
        }

        /** Whether the lines [by] are there for half of the time of [a] or more. */
        internal fun covered(a: LongArray, by: List<LongArray>): Boolean {
            var at = a[0]; var sum = 0L
            for (b in by.sortedBy { it[0] }) { val from = maxOf(at, b[0]); val to = minOf(a[1], b[1]); if (to > from) { sum += to - from; at = to } }
            return sum * 2 >= a[1] - a[0]
        }
    }
}
