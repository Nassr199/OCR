package com.abdulrahman.hardsubocr.core

/**
 * 3.0.56: which lines of a subtitle are on the screen at a moment, and which come before and after it. Asked for every frame of a
 * film that plays: the whole list was gone through each time, twice, two thousand lines of it for a long film. Made once for a
 * list, it finds them by halving; lines may overlap, and stand in the file in any order.
 */
class CueIndex(entries: List<SubEntry>) {
    /** The lines in the order they begin, and where each stands in the file. */
    private val order: IntArray = entries.indices.sortedWith(compareBy<Int> { entries[it].startMs }.thenBy { it }).toIntArray()
    private val starts = LongArray(order.size) { entries[order[it]].startMs }
    private val ends = LongArray(order.size) { entries[order[it]].endMs }
    /** The latest end of all that begin up to here: before the first that reaches a moment, none does. */
    private val reach = LongArray(order.size).also { r -> var m = Long.MIN_VALUE; for (k in r.indices) { m = maxOf(m, ends[k]); r[k] = m } }

    /** How many begin at [ms] or before. */
    private fun begun(ms: Long): Int {
        var a = 0
        var b = starts.size
        while (a < b) { val m = (a + b) ushr 1; if (starts[m] <= ms) a = m + 1 else b = m }
        return a
    }

    /** The lines on the screen at [ms], as they stand in the file. */
    fun at(ms: Long): List<Int> {
        var k = begun(ms) - 1
        if (k < 0 || reach[k] <= ms) return emptyList()
        val out = ArrayList<Int>(2)
        while (k >= 0 && reach[k] > ms) { if (ends[k] > ms) out += order[k]; k-- }
        if (out.size > 1) out.sort()
        return out
    }

    /** The first of them in the file. */
    fun one(ms: Long): Int? {
        var k = begun(ms) - 1
        var best = -1
        while (k >= 0 && reach[k] > ms) { if (ends[k] > ms && (best < 0 || order[k] < best)) best = order[k]; k-- }
        return best.takeIf { it >= 0 }
    }

    /** The one that begins next after [ms]; the last that begins before it. */
    fun after(ms: Long): Int? = begun(ms).let { if (it < order.size) order[it] else null }
    fun before(ms: Long): Int? = begun(ms - 1).let { if (it > 0) order[it - 1] else null }

    /** The lines that are on the screen at any time from [from] to [to], in the order they begin. */
    fun within(from: Long, to: Long): List<Int> {
        var k = begun(to) - 1
        val out = ArrayList<Int>(4)
        while (k >= 0 && reach[k] > from) { if (ends[k] > from) out += order[k]; k-- }
        out.reverse()
        return out
    }
}
