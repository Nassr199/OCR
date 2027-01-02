package com.abdulrahman.hardsubocr.core

/**
 * 3.0.64: which frame of the film the picture that has just come to the view is. mpv tells a frame's place as it takes the frame up ([told]), and
 * shows it later: some 50 ms at most, so a whole frame or two. What follows the film at that word, the subtitle over it above all, came before the
 * picture it belongs to: 34 ms on a phone, in a film of 24 frames a second. The view says when a new picture is there to be drawn ([came]), and the
 * place goes on then: what is over the film is drawn in the very turn of the screen the picture is.
 *
 * It is a matter of counting, not of time: a busy phone shows a frame ninety milliseconds after the word of it, or leaves it out. mpv shows the
 * frames in the order it took them up, and says how many it has left out ([leftOut]): those told and not left out are those shown, one for one. Where
 * the count is out all the same (a picture drawn twice, a word lost), what waits at each picture tells: one frame of a fast film, none of a slow one.
 *
 * No place to go to: NaN.
 */
class FramesShown {
    private val places = ArrayDeque<Double>()
    private val at = ArrayDeque<Long>()
    private var last = Double.NaN
    private var gapNs = 0.0
    /** So many pictures, one after the other, with more waiting behind them than there can be, and with fewer. */
    private var over = 0
    private var under = 0
    /** How many mpv has left out so far, by its own count; and how many of them are still among those that wait. */
    private var out = 0L
    private var owed = 0
    /** No picture comes: there is no view, or it is not seen. The places are gone by alone then. */
    private var blind = true

    /** The film stands, or goes on from another place. */
    fun breaks() { places.clear(); at.clear(); last = Double.NaN; gapNs = 0.0; over = 0; under = 0; owed = 0 }
    /** The view has gone. */
    fun gone() { breaks(); blind = true }

    /** mpv has taken up the frame at [place], at [now] of the phone's clock (ns), of a film [speed] times as fast. The place the film is at, if no picture tells it. */
    fun told(place: Double, now: Long, speed: Double): Double {
        val gap = (place - last) / (if (speed > 0.0) speed else 1.0) * 1e9
        last = place
        if (gap > 0 && gap < 600e6) gapNs = gap
        places.addLast(place); at.addLast(now)
        if (blind) { while (places.size > 2) leave(); return place }
        pays()
        if (places.size <= MOST) return Double.NaN
        // (nothing has come for so long: nobody sees it)
        breaks(); last = place; blind = true
        return place
    }

    /** mpv's own count of the frames it did not show ([count]); it begins anew with every place it goes to. */
    fun leftOut(count: Long) {
        val more = if (count >= out) count - out else count
        out = count
        if (!blind && more > 0) { owed = (owed + more).coerceAtMost(MOST.toLong()).toInt(); pays() }
    }
    /** (the newest one is not among them: it was taken up after) */
    private fun pays() { while (owed > 0 && places.size > 1) { leave(); owed-- } }

    /** A new picture is there, at [now]: the place of its frame. */
    fun came(now: Long): Double {
        if (blind) {
            // the first one after a while: which of those told is it? The next one is taken up no sooner than 50 ms before it is to be shown
            blind = false
            while (places.size > 1 && gapNs > 0 && now - at[1] > maxOf(gapNs * 1.6 + 2e6, 30e6)) leave()
        }
        if (places.isEmpty()) return Double.NaN
        if (gapNs > 0) {
            // (a word of the last moment may have come before the picture or after it)
            var waits = 0; for (k in 1 until at.size) if (now - at[k] > EVEN) waits++
            over = if (waits > if (gapNs < AHEAD) 1 else 0) over + 1 else 0
            under = if (waits < if (gapNs * 2 < AHEAD) 1 else 0) under + 1 else 0
            if (over >= FOR) { over = 0; leave() } else if (under >= FOR) { under = 0; return Double.NaN }
        }
        at.removeFirst()
        return places.removeFirst()
    }
    private fun leave() { places.removeFirst(); at.removeFirst() }

    /** No word and no picture for a while: the place the film is at. (What still waits is counted on: its pictures may be on their way.) */
    fun rest(): Double = places.lastOrNull() ?: Double.NaN

    companion object {
        /** mpv's «video-timing-offset»: a frame is taken up no sooner than this before it is to be shown. */
        private const val AHEAD = 50e6
        private const val EVEN = 3_000_000L
        private const val FOR = 12
        private const val MOST = 8
    }
}
