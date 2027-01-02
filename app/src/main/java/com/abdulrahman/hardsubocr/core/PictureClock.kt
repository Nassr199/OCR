package com.abdulrahman.hardsubocr.core

/**
 * 3.0.64: when the frame a player tells of is on the screen. mpv tells a frame's place as it takes the frame up, and it takes one up as soon
 * as the one before it has been shown: a whole frame ahead, or [AHEAD] of a film of less than twenty a second. What follows the film at that
 * word — the subtitle over it, above all — came before the picture it belongs to: 34 ms on a phone, in a film of 24 a second.
 *
 * A film's frames are shown evenly, by its sound. The word of one may come late, when the phone was busy, and never early: of the last few the
 * one that came soonest says where the film's time lies on the clock.
 *
 * Seconds all: a place in the film, and [told] and what comes back on one clock of the phone's.
 */
class PictureClock {
    private val by = DoubleArray(12)
    private var n = 0
    private var last = Double.NaN

    /** The film goes on from another place: the next frame is shown as soon as it is there. */
    fun breaks() { n = 0; last = Double.NaN }
    /** It stands at [place]: gone on from there, the next frame is shown when its time has come. */
    fun stands(place: Double) { n = 0; last = place }

    /** When the frame at [place] is shown, of which the word came at [told]; the film runs [speed] times as fast as it is long. */
    fun shownAt(place: Double, told: Double, speed: Double): Double {
        val s = if (speed > 0.0) speed else 1.0
        val after = (place - last) / s
        last = place
        if (!(after > 0.0 && after < 0.6)) { n = 0; return told }
        by[n % by.size] = told + minOf(AHEAD, after) - place / s
        n++
        var soonest = by[0]
        for (k in 1 until minOf(n, by.size)) if (by[k] < soonest) soonest = by[k]
        return (soonest + place / s).coerceIn(told, told + AHEAD)
    }

    companion object {
        /** mpv's «video-timing-offset»: a frame is taken up no sooner than this before it is to be shown. */
        const val AHEAD = 0.050
    }
}
