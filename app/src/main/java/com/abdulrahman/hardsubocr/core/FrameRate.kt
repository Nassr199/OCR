package com.abdulrahman.hardsubocr.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 3.0.56: how many frames a second a video has, from the times of its frames themselves. What a file says of it may be of
 * another making: the phone's reader takes the figure for a film in pieces (a fragmented MP4, as sites give them) from a default
 * that each piece then sets otherwise, and says 120 of a film of 25. The engine counts frames by it, too: a line is one once its
 * letters have stood for a fifth of a second, five frames of such a film and twenty-four by that word, close to a second.
 */
object FrameRate {
    /** [steady]: a frame comes every [us] (one left out now and then allowed); else [fps] is the mean of what was looked at. */
    class Found(val fps: Double, val steady: Boolean) { val us: Double get() = 1_000_000 / fps }

    /** What films are made at. */
    private val USUAL = doubleArrayOf(
        12_000 / 1001.0, 12.0, 15_000 / 1001.0, 15.0, 24_000 / 1001.0, 24.0, 25.0, 30_000 / 1001.0, 30.0, 48_000 / 1001.0, 48.0, 50.0,
        60_000 / 1001.0, 60.0, 90.0, 100.0, 120_000 / 1001.0, 120.0, 144.0, 240.0
    )

    /** [windows]: the times (µs) of frames that follow one another in the file, in whatever order they lie in it; one stretch or more. */
    fun of(windows: List<LongArray>): Found? {
        val gaps = ArrayList<Long>()
        for (w in windows) {
            val t = w.sorted()
            // at either end of a stretch some frames of the same moment are outside it (a frame is stored after those it leans on)
            val cut = if (t.size >= 48) 8 else if (t.size >= 16) 3 else 0
            for (k in cut until t.size - 1 - cut) { val g = t[k + 1] - t[k]; if (g > 500) gaps += g }
        }
        if (gaps.size < 6) return null
        val mid = gaps.sorted()[gaps.size / 2].toDouble()
        // the length of a frame, told by all of them: a frame left out makes one gap of two
        var steps = 0L
        var time = 0L
        var even = 0
        for (g in gaps) {
            val n = (g / mid).roundToInt().coerceAtLeast(1)
            if (abs(g - n * mid) <= maxOf(1_600.0, mid * 0.06)) { steps += n; time += g; if (n == 1) even++ }
        }
        if (steps == 0L || even < gaps.size * 0.85) {
            val all = gaps.sum()
            return if (all <= 0) null else Found(gaps.size * 1_000_000.0 / all, false)
        }
        return Found(usual(steps * 1_000_000.0 / time), true)
    }

    /**
     * 3.0.58: the rate a film was made at, whose encoder left out every frame that was as good as the one before it (WMV, RealVideo,
     * some AVI: of a drawn film, half of them): its frames come after one, two, or twenty of its steps. It is what the file says, or
     * else the slowest usual rate, that each gap is a whole number of steps of. Some of them must be a single one, but where the file
     * says a rate that films have: the frames of a film shown for two and three fields in turn, and those of an AVI of 120 that holds
     * one of 24, are never one step apart. Where there is none such, what most of its frames are apart, not [Found.steady]. Null: too
     * few to tell.
     */
    fun beat(windows: List<LongArray>, said: Double): Found? {
        val gaps = ArrayList<Long>()
        for (w in windows) { val t = w.sorted(); for (k in 0 until t.size - 1) { val g = t[k + 1] - t[k]; if (g > 500) gaps += g } }
        if (gaps.size < 6) return null
        for (most in doubleArrayOf(0.985, 0.93)) for (f in listOf(said).filter { it in 5.0..241.0 } + USUAL.toList()) {
            val step = 1_000_000 / f
            var fits = 0
            var ones = 0
            var steps = 0L
            var time = 0L
            for (g in gaps) {
                val n = (g / step).roundToInt()
                if (n < 1) continue
                val off = abs(g - n * step)
                // (a file that counts in thousandths of a second is one of them off at either end)
                if (off <= 1_100 + step * 0.0012 * n) { fits++; if (n == 1) ones++ }
                // (one that counts in six-hundredths has a frame in forty longer than the others, and all of them together their length)
                if (n <= 60 && off <= maxOf(1_100.0, step * 0.1)) { steps += n; time += g }
            }
            if (fits < gaps.size * most || (f != said || f > 30.5) && ones < maxOf(2.0, gaps.size * 0.02)) continue
            return Found(usual(steps * 1_000_000.0 / time), true)
        }
        val mid = gaps.sorted()[gaps.size / 2]
        val near = gaps.filter { it <= mid * 2 }
        return Found(near.size * 1_000_000.0 / near.sum(), false)
    }

    private fun usual(fps: Double): Double { val near = USUAL.minBy { abs(it - fps) }; return if (abs(near - fps) <= fps * 0.0012) near else fps }

    /**
     * The figure to go by: the file's own ([said]) where the frames bear it out, else what they show. (A file that says 24 of a
     * film of 23.976 is right enough to count by, and its lines come out as they always did.)
     */
    fun countBy(said: Double, found: Found?): Double = when {
        found == null -> said
        said > 1 && abs(said - found.fps) <= found.fps * 0.045 -> said
        else -> found.fps
    }

    /** «23.976», «25», «59.94»; of a film whose frames do not come evenly, one figure after the point. */
    fun text(fps: Double, steady: Boolean = true): String =
        if (!steady) String.format(Locale.US, "%.1f", fps).removeSuffix(".0")
        else String.format(Locale.US, "%.3f", fps).trimEnd('0').trimEnd('.').let { if (abs(fps - 30_000 / 1001.0) < 0.002) "29.97" else if (abs(fps - 60_000 / 1001.0) < 0.002) "59.94" else it }
}
