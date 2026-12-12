package com.abdulrahman.hardsubocr.core

import kotlin.math.abs
import kotlin.math.floor

/**
 * 3.0.36: Subtitle Edit's synchronization (Subtitle Edit 5: ui/Features/Sync, source of 2026-12-07),
 * as pure functions over the editor's lines, each named after what it follows:
 *
 * - [adjust]: «Adjust all times» — show earlier / later by a time, on all lines, the selected lines,
 *   or the selected lines and forward (MainViewModel.Adjust; every line keeps its duration);
 * - [changeSpeed]: «Change speed (percent)» — ChangeSpeedViewModel, from the times as they were when
 *   the tool opened, so changing the percent and applying again does not compound;
 * - [changeFrameRate]: «Change frame rate» — ChangeFrameRateViewModel.ChangeFrameRate (23.976, 29.97
 *   and 59.94 as their exact NTSC rates; a line no longer meeting the next is cut to it);
 * - [pointSync]: «Point sync» — PointSyncer: one point shifts every line, two or more stretch the lines
 *   between each pair of points to the times set at the video;
 * - [visualSync]: «Visual sync» — VisualSyncViewModel.Sync and ApplySync: a line near the start and one
 *   near the end, each at the video's place where it is really said.
 *
 * Times are whole milliseconds, rounded half away from zero (TimeSpanExtensions.FromMillisecondsWholeMilliseconds).
 */
object SyncTools {
    enum class Scope { ALL, SELECTED, SELECTED_AND_FORWARD }

    /** SubtitleFormat.GetFrameForCalculation: 23.976, 29.97 and 59.94 as 24000/1001, 30000/1001, 60000/1001. */
    fun frameForCalculation(frameRate: Double): Double = when {
        abs(frameRate - 23.976) < 0.001 -> 24000.0 / 1001.0
        abs(frameRate - 29.97) < 0.001 -> 30000.0 / 1001.0
        abs(frameRate - 59.94) < 0.001 -> 60000.0 / 1001.0
        else -> frameRate
    }

    /** ChangeFrameRateViewModel.StandardFrameRates. */
    val STANDARD_FRAME_RATES = listOf(23.976, 24.0, 25.0, 29.97, 30.0, 50.0, 59.94, 60.0)

    /** Math.Round(ms, MidpointRounding.AwayFromZero). */
    internal fun whole(ms: Double): Long = if (ms >= 0) floor(ms + 0.5).toLong() else -floor(-ms + 0.5).toLong()

    /** SubtitleLineViewModel.Adjust: start × factor + adjust, and the duration × factor (rounded each on its own). */
    internal fun adjustLine(e: SubEntry, factor: Double, adjustSeconds: Double): SubEntry {
        val newStart = whole(e.startMs * factor + adjustSeconds * 1000.0)
        val newDuration = whole((e.endMs - e.startMs) * factor)
        return e.copy(startMs = newStart, endMs = newStart + newDuration)
    }

    /** The lines a [scope] takes, from the selected lines ([selected], indexes in order). */
    private fun indices(size: Int, scope: Scope, selected: List<Int>): List<Int> = when {
        scope == Scope.SELECTED -> selected.filter { it in 0 until size }
        scope == Scope.SELECTED_AND_FORWARD -> selected.filter { it in 0 until size }.minOrNull()?.let { (it until size).toList() } ?: emptyList()
        else -> (0 until size).toList()
    }

    /** MainViewModel.Adjust («Show earlier» is a negative [deltaMs]): each line moved, keeping its duration. */
    fun adjust(list: List<SubEntry>, deltaMs: Long, scope: Scope, selected: List<Int>): List<SubEntry> {
        if (deltaMs == 0L) return list
        val take = indices(list.size, scope, selected).toHashSet()
        return list.mapIndexed { i, e -> if (i in take) e.copy(startMs = e.startMs + deltaMs, endMs = e.endMs + deltaMs) else e }
    }

    /**
     * ChangeSpeedViewModel.ApplyToSubtitles: the times as they were when the tool opened ([original]),
     * × 100 / [speedPercent]; the lines out of [scope] keep the times they have now ([current]).
     */
    fun changeSpeed(original: List<SubEntry>, current: List<SubEntry>, speedPercent: Double, scope: Scope, selected: List<Int>): List<SubEntry> {
        if (speedPercent <= 0) return current
        val factor = 100.0 / speedPercent
        val take = indices(current.size, scope, selected).toHashSet()
        return current.mapIndexed { i, e ->
            val o = original.getOrNull(i)
            if (i in take && o != null) e.copy(startMs = whole(o.startMs * factor), endMs = whole(o.endMs * factor)) else e
        }
    }

    /** ChangeFrameRateViewModel.ChangeFrameRate. */
    fun changeFrameRate(list: List<SubEntry>, fromFrameRate: Double, toFrameRate: Double): List<SubEntry> {
        val ratio = frameForCalculation(fromFrameRate) / frameForCalculation(toFrameRate)
        val out = ArrayList<SubEntry>(list.size)
        var previousOriginalEndMs = 0L
        for ((k, line) in list.withIndex()) {
            val newStart = whole(line.startMs * ratio)
            val newDuration = whole((line.endMs - line.startMs) * ratio)
            val e = line.copy(startMs = newStart, endMs = newStart + newDuration)
            if (k > 0) {
                val previous = out[k - 1]
                if (previousOriginalEndMs <= line.startMs && previous.endMs > e.startMs) out[k - 1] = previous.copy(endMs = e.startMs)
            }
            out.add(e)
            previousOriginalEndMs = line.endMs
        }
        return out
    }

    /** A point of [pointSync]: the line [index] starts at [videoMs] on the video. */
    data class SyncPoint(val index: Int, val videoMs: Long)

    /** PointSyncer.PointSync. */
    fun pointSync(subtitles: List<SubEntry>, pointsIn: List<SyncPoint>): List<SubEntry> {
        val result = subtitles.toMutableList()
        val points = pointsIn.filter { it.index in subtitles.indices }
        if (points.isEmpty()) return result
        if (points.size == 1) {
            // AdjustViaShowEarlierLater: the whole subtitle moved by one offset
            val diff = points[0].videoMs - subtitles[points[0].index].startMs
            return result.map { it.copy(startMs = it.startMs + diff, endMs = it.endMs + diff) }
        }
        val sorted = points.sortedBy { it.index }
        var endIndex = -1
        var minIndex = 0
        for (i in sorted.indices) {
            if (i == 0) {
                endIndex = sorted[i].index
            } else {
                val startIndex = endIndex
                endIndex = sorted[i].index
                val maxIndex = if (i == sorted.size - 1) subtitles.size else sorted[i].index
                sync(subtitles, result, startIndex, endIndex, minIndex, maxIndex, sorted[i - 1].videoMs / 1000.0, sorted[i].videoMs / 1000.0)
                minIndex = endIndex
            }
        }
        return result
    }

    /** PointSyncer.Sync. */
    private fun sync(original: List<SubEntry>, subtitles: MutableList<SubEntry>, startIndex: Int, endIndex: Int, minIndex: Int, maxIndex: Int, startPos: Double, endPos: Double) {
        if (endPos > startPos) {
            val subStart = original[startIndex].startMs / 1000.0
            val subEnd = original[endIndex].startMs / 1000.0
            val subDiff = subEnd - subStart
            val realDiff = endPos - startPos
            val factor = if (abs(subDiff) < 0.001) 1.0 else realDiff / subDiff
            val adjust = startPos - subStart * factor
            var i = minIndex
            while (i < subtitles.size && i <= maxIndex) {
                subtitles[i] = adjustLine(original[i], factor, adjust)
                i++
            }
            // rounding start and duration on their own can land an end 1 ms past the next start: clipped back
            i = minIndex
            while (i + 1 < subtitles.size && i + 1 <= maxIndex) {
                val current = subtitles[i]
                val next = subtitles[i + 1]
                if (original[i].endMs <= original[i + 1].startMs && current.endMs > next.startMs) subtitles[i] = current.copy(endMs = next.startMs)
                i++
            }
        }
    }

    /** What [visualSync] found: the speed factor and the offset in seconds, or why it could not. */
    class Visual(val factor: Double, val adjustSeconds: Double, val lines: List<SubEntry>)

    /**
     * VisualSyncViewModel.Sync: the line [startIndex] is said at [startVideoMs] and [endIndex] at
     * [endVideoMs]; null when the end scene does not come after the start (StartSceneMustComeBeforeEndScene).
     */
    fun visualSync(list: List<SubEntry>, startIndex: Int, startVideoMs: Long, endIndex: Int, endVideoMs: Long): Visual? {
        if (startIndex !in list.indices || endIndex !in list.indices) return null
        val startPos = startVideoMs / 1000.0
        val endPos = endVideoMs / 1000.0
        val subStart = list[startIndex].startMs / 1000.0
        val subEnd = list[endIndex].startMs / 1000.0
        if (!(endPos > startPos && subEnd > subStart)) return null
        val factor = (endPos - startPos) / (subEnd - subStart)
        val adjust = startPos - subStart * factor
        return Visual(factor, adjust, applySync(list, factor, adjust))
    }

    /** VisualSyncViewModel.ApplySync: every line adjusted, then an end past the next start set 1 ms before it. */
    fun applySync(list: List<SubEntry>, factor: Double, adjustSeconds: Double): List<SubEntry> {
        if (abs(factor) < 0.000001) return list
        val out = list.map { adjustLine(it, factor, adjustSeconds) }.toMutableList()
        for (i in 0 until out.size - 1) {
            val current = out[i]
            val next = out[i + 1]
            if (current.endMs > next.startMs) {
                val newEnd = next.startMs - 1
                if (newEnd < current.startMs) continue
                out[i] = current.copy(endMs = newEnd)
            }
        }
        return out
    }

    /** VisualSyncViewModel.SetAdjustInfo: «*1.001, +2.500», or nothing for no change. */
    fun adjustInfo(factor: Double, adjustSeconds: Double): String =
        if (abs(adjustSeconds) > 0.001 || abs(1 - factor) > 0.001)
            String.format(java.util.Locale.ROOT, "*%.3f, %s%.3f", factor, if (adjustSeconds < 0) "-" else "+", abs(adjustSeconds))
        else ""

    /** Lines that would start before the video's beginning (shown as a warning; Subtitle Edit allows them). */
    fun beforeZero(list: List<SubEntry>): Int = list.count { it.startMs < 0 }
}
