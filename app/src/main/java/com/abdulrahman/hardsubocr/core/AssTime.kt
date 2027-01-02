package com.abdulrahman.hardsubocr.core

import kotlin.math.ceil

/**
 * 3.0.62: the times of an Advanced Sub Station Alpha script. The format has hundredths of a second, two figures and no more
 * («0:02:12.88»: a player takes a third for tens of them), where SubRip and WebVTT have thousandths. A time comes to its hundredth as in
 * Aegisub (libaegisub/ass/time.h, «operator int»): the nearest one, a half up. From 3.0.59 to 3.0.61 the third figure was cut off: every
 * line came up to 9 thousandths early.
 *
 * What a line is seen on are frames: from the first that is not before its beginning to the last before its end. A time that lies on a
 * frame, or just after one, may have its nearest hundredth beyond it, and the line would come or go a frame late, or early. Where the
 * film is there and its frames are known ([Frames]), or the lines' own times tell them ([Frames.of]), the hundredth on the other side is
 * taken then.
 */
object AssTime {
    /** The nearest hundredth, in ms. */
    fun near(ms: Long): Long = if (ms <= 0) 0 else (ms + 5) / 10 * 10

    /** The hundredth a time is written as: the nearest that has the line on the same frames. */
    fun fit(ms: Long, frames: Frames?): Long {
        val near = near(ms)
        if (frames == null || near == ms || ms <= 0 || frames.keeps(ms, near)) return near
        val other = if (near > ms) near - 10 else near + 10
        return if (frames.keeps(ms, other)) other else near
    }

    /** As the format writes it: h:mm:ss.cc. */
    fun text(ms: Long): String = Assa.appendTimeCode(StringBuilder(11), ms).toString()

    /** When the frames of a film that come evenly are shown, ms: one of them at [at], and one every [step]; [told]: by the lines' own times, to a thousandth. */
    class Frames(val at: Double, val step: Double, private val told: Boolean = false) {
        /**
         * Whether [to], a hundredth, has its first frame where [ms] has it. (A time that was taken from a frame is that frame's own in whole
         * thousandths, cut down or rounded: one within a thousandth after it is meant to be it. And a player that rounds its own time shows
         * the line on a frame half a thousandth before.)
         */
        fun keeps(ms: Long, to: Long): Boolean {
            // (3.0.64: of a film whose frames come unevenly: whatever frame it was, no later than it)
            if (step <= 0) return to <= ms && ms - to < 10
            val f = at + ceil((ms - 1.0 - at) / step - 1e-9) * step
            return to <= f + (if (told) -1.0 else 1e-3) && to - 0.5 > f - step
        }

        companion object {
            /** 3.0.64: those of a film they do not come evenly in. */
            val UNEVEN = Frames(0.0, 0.0)

            /** The frames the times of a subtitle were taken from, with no film there to ask ([LineFrames]). */
            fun of(starts: List<Long>, ends: List<Long>): Frames? = LineFrames.of(starts, ends)
        }
    }
}
