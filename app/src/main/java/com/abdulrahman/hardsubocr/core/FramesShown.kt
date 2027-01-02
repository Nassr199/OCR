package com.abdulrahman.hardsubocr.core

/**
 * 3.0.64: which frame of the film the picture that has just come to the view is. mpv tells a frame's place as it takes the frame up ([told]), and
 * shows it later: a whole frame later as a rule, two of a fast film, never more than [AHEAD]. What follows the film at that word, the subtitle
 * over it above all, came before the picture it belongs to: 34 ms on a phone, in a film of 24 frames a second. The view says when a new
 * picture is there to be drawn ([came]), and the place goes on then: what is over the film is drawn in the very turn of the screen the picture is.
 *
 * mpv shows the frames in the order it took them up. Now and then it leaves one out, when the phone was busy, or shows one again, or its word
 * is lost: then the count is out by one, and so the count is watched. How many frames have been taken up and not been shown yet follows
 * from how long a frame lasts.
 *
 * No place to go to: NaN.
 */
class FramesShown {
    private val places = ArrayDeque<Double>()
    private val at = ArrayDeque<Long>()
    private var last = Double.NaN
    private var gapNs = 0.0
    private var more = 0
    private var fewer = 0
    /** When a picture came that no word was there for; 0: none. */
    private var alone = 0L
    /** The last picture had its word before it. */
    private var met = false
    /** No picture comes: there is no view, or it is not seen. The places are gone by alone then. */
    private var blind = true

    /** The film stands, or goes on from another place. */
    fun breaks() { places.clear(); at.clear(); last = Double.NaN; gapNs = 0.0; more = 0; fewer = 0; alone = 0L; met = false }
    /** The view has gone. */
    fun gone() { breaks(); blind = true }

    /** mpv has taken up the frame at [place], at [now] of the phone's clock (ns), of a film [speed] times as fast. The place the film is at, if no picture tells it. */
    fun told(place: Double, now: Long, speed: Double): Double {
        val gap = (place - last) / (if (speed > 0.0) speed else 1.0) * 1e9
        last = place
        if (gap > 0 && gap < 600e6) gapNs = gap
        if (blind) return place
        // (its picture was sooner than the word of it)
        if (alone != 0L && now - alone < gapNs * 0.6) { alone = 0L; return place }
        alone = 0L
        places.addLast(place); at.addLast(now)
        if (places.size <= MOST) return Double.NaN
        breaks(); blind = true
        return place
    }

    /** A new picture is there, at [now]: the place of its frame. */
    fun came(now: Long): Double {
        blind = false
        if (places.isEmpty()) { alone = if (met) now else 0L; met = false; return Double.NaN }
        // the next one was taken up so long ago that it is its turn: this one was left out. (A frame is taken up at most 50 ms before it is to be
        // shown, and not before the last but one has been: between the two cases, half-way)
        val fast = 2 * gapNs < AHEAD
        while (places.size > 1 && gapNs > 0 && now - at[1] > if (fast) gapNs * 1.6 + 2e6 else maxOf(AHEAD / 2, AHEAD - gapNs + 12e6)) leave()
        // of a fast film the next one is always taken up as this one is being drawn, and no other: two more or none for a while, and the count is out
        if (gapNs > 0 && fast) {
            val left = places.size - 1
            more = if (left > 1) more + 1 else 0; fewer = if (left < 1) fewer + 1 else 0
            if (more >= FOR) { more = 0; leave() } else if (fewer >= FOR) { fewer = 0; return Double.NaN }
        }
        met = true; at.removeFirst()
        return places.removeFirst()
    }
    private fun leave() { places.removeFirst(); at.removeFirst() }

    /** No word and no picture for a while: the place the film is at. */
    fun rest(): Double { val p = places.lastOrNull() ?: return Double.NaN; places.clear(); at.clear(); return p }

    companion object {
        /** mpv's «video-timing-offset»: a frame is taken up no sooner than this before it is to be shown. */
        private const val AHEAD = 50e6
        private const val FOR = 4
        private const val MOST = 6
    }
}
