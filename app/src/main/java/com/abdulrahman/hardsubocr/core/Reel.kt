package com.abdulrahman.hardsubocr.core

import kotlin.math.abs

/**
 * 3.0.55: the frames kept in memory around a moment of a video (video/FrameReel.kt gives them from the phone's decoder):
 * which of them is shown at a time, which is beside it, what is still to be decoded for what is wanted and in which order, and
 * which goes when there are too many.
 *
 * A frame is on the screen from its time to the next one's. That next time is known only once the next frame has come out of
 * the decoder, so two frames beside one another in the list are neighbours in the video only where the first one's end is the
 * second one's time: a gap is never passed over as if nothing were missing in it.
 */
class Reel<P>(private val source: Source<P>, private val most: Int, private val changed: () -> Unit) {

    /** A decoder as the reel sees it: it goes on from where it stands, or starts again from a key frame. */
    interface Source<P> {
        /** To the key frame at or before [us]; true when that is the beginning of the video. */
        fun jump(us: Long): Boolean
        /** The time of the next frame; [STOP] when [go] says so before there is one; [OVER] after the video's last. */
        fun next(go: () -> Boolean): Long
        /** The frame [next] told of: its picture taken, or the frame passed over. */
        fun take(): P
        fun pass()
    }

    class Shot<P>(val us: Long, val first: Boolean, val picture: P) {
        /** The time of the frame after it: [OPEN] while that has not been seen, [END] when there is none. */
        @Volatile var until: Long = OPEN; internal set
        /** The time of the frame before it: [OPEN] while that has not been seen. */
        internal var prior: Long = OPEN
    }

    /** The frames from [from] to [to] are wanted; those from [at] on come first. */
    class Wish(val at: Long, val from: Long, val to: Long) {
        fun covers(w: Wish) = w.from >= from && w.to <= to && abs(w.at - at) < 250_000
    }

    /** In order of time; replaced whole by each frame that comes, so it is read from any thread as it stands. */
    @Volatile var shots: List<Shot<P>> = emptyList(); private set

    // ------------------------------------------------------------------ what is here

    /** The index of the last frame at or before [us]; -1 if there is none. */
    private fun before(l: List<Shot<P>>, us: Long): Int {
        var a = 0
        var b = l.size
        while (a < b) { val m = (a + b) ushr 1; if (l[m].us <= us) a = m + 1 else b = m }
        return a - 1
    }

    private fun indexAt(l: List<Shot<P>>, us: Long): Int {
        val k = before(l, us)
        // the video's first frame is what is seen from its very beginning, whatever its own time
        if (k < 0) return if (l.isNotEmpty() && l[0].first) 0 else -1
        return if (l[k].us == us || us < l[k].until) k else -1
    }

    /** The frame shown at [us], if it is here. */
    fun at(us: Long): Shot<P>? = shots.let { l -> l.getOrNull(indexAt(l, us)) }

    /** The frame shown at [us], or the one nearest to it that is here, at most [within] away. */
    fun nearest(us: Long, within: Long): Shot<P>? {
        val l = shots
        l.getOrNull(indexAt(l, us))?.let { return it }
        val k = before(l, us)
        val a = l.getOrNull(k)
        val b = l.getOrNull(k + 1)
        val best = if (a == null) b else if (b == null || us - a.us <= b.us - us) a else b
        return best?.takeIf { abs(it.us - us) <= within }
    }

    /** The frame after the one shown at [us], or the one before it, when nothing is missing between the two. */
    fun beside(us: Long, forward: Boolean): Shot<P>? {
        val l = shots
        val k = indexAt(l, us)
        if (k < 0) return null
        return if (forward) l.getOrNull(k + 1)?.takeIf { l[k].until == it.us } else l.getOrNull(k - 1)?.takeIf { it.until == l[k].us }
    }

    fun clear() { shots = emptyList(); stopped() }

    // ------------------------------------------------------------------ what is still to come

    /** From the key frame before [jumpTo] (-1: on from where the decoder stands), keeping what is from [keepFrom] to [keepTo]. */
    internal class Job(val jumpTo: Long, val keepFrom: Long, val keepTo: Long)

    /** The time of the frame the decoder gave last, -1 when it cannot go on from one; and that frame, if it is here. */
    private var head = -1L
    private var last: Shot<P>? = null
    private var atStart = false

    /** The decoder no longer stands where it stood (closed, or used for something else). */
    fun stopped() { head = -1; last = null }

    /**
     * First the frame at the moment itself, then on from it to the end of what is wanted (the decoder is on its way there),
     * then what is before it, a stretch between two key frames at a time. Null: all of it is here.
     */
    internal fun job(w: Wish): Job? {
        val l = shots
        val i = indexAt(l, w.at)
        if (i < 0) {
            val goOn = head >= 0 && head < w.at && w.at - head <= WALK_US
            return Job(if (goOn) -1 else w.at, w.from, w.to)
        }
        var b = i
        while (b + 1 < l.size && l[b].until == l[b + 1].us) b++
        val end = l[b].until
        if (if (end == OPEN) l[b].us < w.to else end <= w.to) return Job(if (head == l[b].us) -1 else l[b].us, l[b].us, w.to)
        var a = i
        while (a > 0 && l[a - 1].until == l[a].us) a--
        if (!l[a].first && l[a].us > w.from && l[a].prior !in 0 until w.from) return Job(l[a].us - 1, w.from, l[a].us)
        return null
    }

    /**
     * Decodes what is missing of what is wanted, frame by frame, until all of it is here, [wish] gives none any more, or nothing
     * more can be had, or held. [wish] is asked before every frame, and is the same object for as long as it is the same wish:
     * a new one is taken up at once, from where the decoder stands.
     */
    fun serve(wish: () -> Wish?) {
        while (true) {
            val w = wish() ?: return
            val j = job(w) ?: return
            if (!run(w, j) { wish() === w } && wish() === w) return
        }
    }

    /** False: it brought nothing new, and would not if it were done again. */
    private fun run(w: Wish, j: Job, go: () -> Boolean): Boolean {
        var news = false
        fun endOf(s: Shot<P>?, us: Long) { if (s != null && s.until == OPEN) { s.until = us; news = true; changed() } }
        if (j.jumpTo >= 0) { stopped(); atStart = source.jump(j.jumpTo) }
        while (true) {
            val us = source.next(go)
            if (us == STOP) return news
            if (us == OVER) { endOf(last, END); stopped(); return news }
            endOf(last, us)
            val here = at(us)?.takeIf { it.us == us }
            // the one after the last wanted is kept too: it is out already, and what is asked for next goes on from it
            if (here != null || us < j.keepFrom) {
                source.pass()
                last = here
                if (here != null && head >= 0 && here.prior == OPEN) { here.prior = head; news = true }
            }
            else {
                val s = Shot(us, head < 0 && atStart, source.take())
                s.prior = head
                last = s
                val room = put(s, w)
                news = true
                changed()
                // what is wanted is more than there is room for: those nearest to the moment are here
                if (!room) { stopped(); return false }
            }
            head = us
            if (us >= j.keepTo) return news
        }
    }

    /** [s] in its place; above [most] frames, the one furthest from the moment goes. False: that was one of those wanted. */
    private fun put(s: Shot<P>, w: Wish): Boolean {
        val l = shots
        val k = before(l, s.us) + 1
        val n = ArrayList<Shot<P>>(l.size + 1)
        n.addAll(l.subList(0, k)); n.add(s); n.addAll(l.subList(k, l.size))
        val gone = if (n.size > most) n.removeAt(if (w.at - n[0].us > n[n.size - 1].us - w.at) 0 else n.size - 1) else null
        shots = n
        return gone == null || gone.us !in w.from..w.to
    }

    companion object {
        const val OPEN = -1L
        const val END = Long.MAX_VALUE
        const val STOP = -2L
        const val OVER = -3L
        /** Further than this ahead of the decoder, the key frame before it is taken to be the shorter way. */
        private const val WALK_US = 3_000_000L
    }
}
