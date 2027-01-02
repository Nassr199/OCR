package com.abdulrahman.hardsubocr.core

import kotlin.math.abs
import kotlin.math.round

/**
 * 3.0.64: the frames the times of a subtitle were taken from, with no film there to ask. Times that are frames' own lie at one place of a
 * beat, to the thousandth: cut down or rounded, and an end as VideoSubFinder writes it, a thousandth less. Found for a film of any rate that
 * is kept throughout (24000/1001, 23.98, 18 …), wherever its first frame is, and where a few lines have been set by hand since.
 *
 * None are told by times that were set by ear, by those of a film whose frames come unevenly, nor by those of the app's own extraction from
 * 3.0.51 to 3.0.63, half-way between two frames and an end a thousandth less: these need nothing but the nearest hundredth.
 */
object LineFrames {
    /** So many lines of a long film tell as much as all of them. */
    private const val MOST = 240
    /** The rates films have, the slowest first: whole ones, the same a thousandth slower, and as some files round them. */
    private val USUAL = ((10..60).flatMap { listOf(1000.0 / it, 1001.0 / it) } + listOf(12.5, 14.985, 23.97, 23.976, 23.98, 29.97, 59.94).map { 1000 / it })
        .sortedDescending().toDoubleArray()

    fun of(starts: List<Long>, ends: List<Long>): AssTime.Frames? {
        if (starts.size + ends.size < 12 || ends.size > starts.size) return null
        val some = if (starts.size <= MOST) starts.indices.toList() else List(MOST) { (it.toLong() * starts.size / MOST).toInt() }
        val from = LongArray(some.size) { starts[some[it]] }.also { it.sort() }
        val till = some.mapNotNull { ends.getOrNull(it) }.toLongArray()
        // (of two that are all but one — 24000/1001 and 23.976 — the one more of them are on; of one and its double, the slower)
        var best: On? = null
        for (step in USUAL) on(step, from, till)?.let { if (it.most > (best?.most ?: 0) + from.size / 100) best = it }
        return (best ?: any(starts)?.let { on(it, from, till) })?.frames
    }

    /** [most]: how many lines begin on them; [frames] null: they are half-way between two. */
    private class On(val frames: AssTime.Frames?, val most: Int)

    /** Whether the times are frames' of one every [step]. */
    private fun on(step: Double, from: LongArray, till: LongArray): On? {
        val (last, most) = place(step, from) ?: return null
        var on = 0; var ends = 0.0; var starts = 0.0
        for (e in till) { val d = off(e - last, step); if (d > -2.02 && d < 1.01) { on++; ends += d } }
        for (b in from) { val d = off(b - last, step); if (d > -1.02 && d < 0.01) starts += d }
        if (on < till.size - till.size / 5 || most + on < 12) return null
        val at = last.mod(step)
        // (the film's first frame at its very beginning: when they are shown is known to the last figure)
        if (at < 0.51 || at > step - 1.0) return On(AssTime.Frames(0.0, step, true), most)
        return On(if (on > 0 && ends / on < starts / most - 0.5 && abs(at - step / 2) < 1.6) null else AssTime.Frames(at, step, true), most)
    }

    private fun off(d: Double, step: Double) = d - round(d / step) * step

    /** The thousandth of the beat that most of [from] are in, its end, and how many are in it; null: fewer than four of five. */
    private fun place(step: Double, from: LongArray): Pair<Double, Int>? {
        val n = from.size
        val off = DoubleArray(n) { from[it].toDouble().mod(step) }.also { it.sort() }
        // (its end is beside its beginning)
        fun at(k: Int) = if (k < n) off[k] else off[k - n] + step
        var most = 0; var last = 0.0; var b = 0
        for (a in 0 until n) {
            if (b < a) b = a
            while (b + 1 < a + n && at(b + 1) - off[a] <= 1.01) b++
            if (b - a + 1 > most) { most = b - a + 1; last = at(b) }
        }
        return if (most < n - n / 5) null else last to most
    }

    /**
     * The length of a frame, ms, of any rate: the one lines a few seconds apart are all a whole number of, then closer and closer by
     * those further apart, up to the film's length. Null: none.
     */
    private fun any(starts: List<Long>): Double? {
        val t = starts.distinct().sorted()
        if (t.size < 24) return null
        // neighbours, the nearest first: each is off by less than a thousandth
        val near = t.zipWithNext { a, b -> b - a }.filter { it in 200L..6_000L }.sorted().take(60)
        if (near.size < 16) return null
        val longest = near.last().toDouble(); val bad = near.size / 5
        var step = 0.0; var from = 110.0; val by = 1 - 0.12 / longest
        var s = 110.0
        while (s > 16.0) {
            var out = 0
            for (d in near) if (abs(off(d.toDouble(), s)) > 1.06 && ++out > bad) break
            if (out <= bad) { if (step == 0.0) from = s; step = s } else if (step > 0) break
            s *= by
        }
        if (step == 0.0) return null
        var known = (from + step) / 2; var wrong = (from - step) / 2 + known * 1.1 / longest
        // further and further apart: as far as the number of frames between two lines is still sure
        while (true) {
            val far = 0.3 * known * known / wrong
            val said = ArrayList<Double>()
            var b = 0
            for (a in t.indices) { while (b + 1 < t.size && t[b + 1] - t[a] <= far) b++; val d = (t[b] - t[a]).toDouble(); if (d > far / 2) said += d / round(d / known) }
            if (said.size < 8) break
            said.sort(); known = said[said.size / 2]
            val now = known * 1.2 / (far / 2)
            if (now >= wrong * 0.9) break
            wrong = now
            if (far > t.last() - t.first()) break
        }
        // and of what is left the one that has the most of them together
        val all = if (t.size <= MOST) t.toLongArray() else LongArray(MOST) { t[(it.toLong() * t.size / MOST).toInt()] }
        var best = 0; var first = known; var last = known
        for (k in -60..60) { val x = known + k * wrong / 60; val n = place(x, all)?.second ?: 0; if (n > best) { best = n; first = x; last = x } else if (n == best && n > 0) last = x }
        return if (best == 0) null else (first + last) / 2
    }
}
