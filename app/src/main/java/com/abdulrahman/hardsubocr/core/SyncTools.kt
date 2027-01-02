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

    /** A point of [pointSync]: the line [index] starts at [videoMs] on the video (or target timecode / other subtitle). */
    data class SyncPoint(val index: Int, val videoMs: Long)

    /** Diagnostic info for one consecutive segment of [pointSync] (matching PointSyncer.Sync). */
    data class PointSegment(
        val fromIndex: Int,
        val toIndex: Int,
        val startPosMs: Long,
        val endPosMs: Long,
        val factor: Double,
        val adjustSeconds: Double,
        val valid: Boolean
    )

    /** Computes per-segment speed factor and offset for [pointsIn], and flags invalid non-increasing target times. */
    fun pointSyncSegments(subtitles: List<SubEntry>, pointsIn: List<SyncPoint>): List<PointSegment> {
        val sorted = pointsIn.filter { it.index in subtitles.indices }.sortedBy { it.index }
        if (sorted.size < 2) return emptyList()
        val out = ArrayList<PointSegment>(sorted.size - 1)
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1]
            val b = sorted[i]
            val startPos = a.videoMs / 1000.0
            val endPos = b.videoMs / 1000.0
            val subStart = subtitles[a.index].startMs / 1000.0
            val subEnd = subtitles[b.index].startMs / 1000.0
            val subDiff = subEnd - subStart
            val valid = endPos > startPos && subDiff >= 0.001
            val factor = if (valid) (endPos - startPos) / subDiff else 1.0
            val adjust = if (valid) startPos - subStart * factor else 0.0
            out.add(PointSegment(a.index, b.index, a.videoMs, b.videoMs, factor, adjust, valid))
        }
        return out
    }

    /** True when [pointsIn] has at least one valid point and every consecutive pair is strictly increasing in target time and source start time. */
    fun isPointSyncValid(subtitles: List<SubEntry>, pointsIn: List<SyncPoint>): Boolean {
        val valid = pointsIn.filter { it.index in subtitles.indices }
        if (valid.isEmpty()) return false
        if (valid.size == 1) return true
        return pointSyncSegments(subtitles, valid).all { it.valid }
    }

    /**
     * Parses a Subtitle Edit timecode into non-negative milliseconds.
     * Accepts `HH:MM:SS,mmm`, `HH:MM:SS.mmm`, `MM:SS,mmm`, `HH:MM:SS`, `MM:SS`, or decimal seconds (`83.450`).
     */
    fun parseTimecode(raw: String): Long? {
        val s = raw.trim().replace('،', ',').replace('٫', '.')
        if (s.isEmpty() || s.startsWith("-")) return null
        val parts = s.split(':')
        if (parts.size == 1) {
            val sec = s.replace(',', '.').toDoubleOrNull() ?: return null
            return if (sec >= 0 && !sec.isNaN() && !sec.isInfinite()) whole(sec * 1000.0) else null
        }
        if (parts.size !in 2..3) return null
        val secPart = parts.last().replace(',', '.')
        val sec = secPart.toDoubleOrNull() ?: return null
        if (sec < 0 || sec >= 60.0 || sec.isNaN() || sec.isInfinite()) return null
        val min = parts[parts.size - 2].toLongOrNull() ?: return null
        if (min < 0 || (parts.size == 3 && min >= 60)) return null
        val hrs = if (parts.size == 3) parts[0].toLongOrNull() ?: return null else 0L
        if (hrs < 0) return null
        return hrs * 3_600_000L + min * 60_000L + whole(sec * 1000.0)
    }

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

    /** Returns the indices affected by [scope] and [selected], in ascending order. */
    fun targetIndices(size: Int, scope: Scope, selected: List<Int>): List<Int> = indices(size, scope, selected)

    // ========================================================================= Adjust Duration (SE v5.5.0-rc6)

    enum class DurationMode { SECONDS, PERCENT, FIXED, RECALCULATE }

    /** An end time leaving [minGapMs] before [nextStartMs] and still at least 1 ms after [startMs] (AdjustDurationViewModel.ClampEndTime). */
    private fun clampEndTime(startMs: Long, nextStartMs: Long, minGapMs: Long): Long {
        val capped = nextStartMs - minGapMs
        return if (capped <= startMs) startMs + 1 else capped
    }

    /**
     * AdjustDurationViewModel.DoAdjustViaSeconds: adds [deltaMs] to duration (positive or negative),
     * keeping at least 100 ms duration, capping before next line when extending, while allowing negative
     * adjustments to shrink existing overlaps.
     */
    fun adjustDurationSeconds(
        list: List<SubEntry>,
        deltaMs: Long,
        scope: Scope = Scope.ALL,
        selected: List<Int> = emptyList(),
        minGapMs: Long = SubEdit.MIN_GAP_MS
    ): List<SubEntry> {
        if (deltaMs == 0L || list.isEmpty()) return list
        val take = indices(list.size, scope, selected).toHashSet()
        return list.mapIndexed { i, cue ->
            if (i !in take) return@mapIndexed cue
            val next = list.getOrNull(i + 1)
            var newEnd = cue.endMs + deltaMs
            val minEnd = cue.startMs + 100L
            if (deltaMs < 0 && newEnd < minEnd) newEnd = minEnd
            val finalEnd = when {
                next == null || newEnd <= next.startMs -> newEnd
                else -> {
                    val capped = next.startMs - minGapMs.coerceAtLeast(10L)
                    when {
                        capped > cue.endMs -> capped
                        newEnd < cue.endMs -> newEnd
                        else -> cue.endMs
                    }
                }
            }
            cue.copy(endMs = finalEnd.coerceAtLeast(cue.startMs + 1))
        }
    }

    /** AdjustDurationViewModel.DoAdjustViaPercent: scales cue durations by [percent] %, capped before next cue. */
    fun adjustDurationPercent(
        list: List<SubEntry>,
        percent: Double,
        scope: Scope = Scope.ALL,
        selected: List<Int> = emptyList(),
        minGapMs: Long = SubEdit.MIN_GAP_MS
    ): List<SubEntry> {
        if (percent <= 0.0 || list.isEmpty()) return list
        val take = indices(list.size, scope, selected).toHashSet()
        return list.mapIndexed { i, cue ->
            if (i !in take) return@mapIndexed cue
            val next = list.getOrNull(i + 1)
            val newDur = whole((cue.endMs - cue.startMs) * (percent / 100.0)).coerceAtLeast(100L)
            val newEnd = cue.startMs + newDur
            val finalEnd = if (next != null && newEnd > next.startMs) clampEndTime(cue.startMs, next.startMs, minGapMs) else newEnd
            cue.copy(endMs = finalEnd)
        }
    }

    /** AdjustDurationViewModel.DoAdjustViaFixed: sets every target cue to [fixedMs], capped before next cue. */
    fun adjustDurationFixed(
        list: List<SubEntry>,
        fixedMs: Long,
        scope: Scope = Scope.ALL,
        selected: List<Int> = emptyList(),
        minGapMs: Long = SubEdit.MIN_GAP_MS
    ): List<SubEntry> {
        if (fixedMs <= 0L || list.isEmpty()) return list
        val take = indices(list.size, scope, selected).toHashSet()
        return list.mapIndexed { i, cue ->
            if (i !in take) return@mapIndexed cue
            val next = list.getOrNull(i + 1)
            val newEnd = cue.startMs + fixedMs
            val finalEnd = if (next != null && newEnd > next.startMs) clampEndTime(cue.startMs, next.startMs, minGapMs) else newEnd
            cue.copy(endMs = finalEnd)
        }
    }

    /**
     * AdjustDurationViewModel.DoAdjustViaRecalculate: computes optimal display duration from visible
     * character count and [optimalCps] / [maxCps] (rounded up to whole ms per SE #14418), keeping
     * [minGapMs] before the next cue and honoring [extendOnly].
     */
    fun adjustDurationRecalculate(
        list: List<SubEntry>,
        optimalCps: Double = SubEdit.OPTIMAL_CPS,
        maxCps: Double = SubEdit.MAX_CPS,
        extendOnly: Boolean = false,
        scope: Scope = Scope.ALL,
        selected: List<Int> = emptyList(),
        minGapMs: Long = SubEdit.MIN_GAP_MS,
        minDisplayMs: Long = SubEdit.MIN_DISPLAY_MS
    ): List<SubEntry> {
        if (optimalCps <= 1.0 || maxCps <= 1.0 || list.isEmpty()) return list
        val take = indices(list.size, scope, selected).toHashSet()
        return list.mapIndexed { i, cue ->
            if (i !in take) return@mapIndexed cue
            val chars = SubEdit.visibleCharCount(cue.text).toDouble()
            val optMs = kotlin.math.ceil(chars * 1000.0 / optimalCps).toLong().coerceAtLeast(minDisplayMs)
            val maxMs = kotlin.math.ceil(chars * 1000.0 / maxCps).toLong().coerceAtLeast(minDisplayMs)
            val next = list.getOrNull(i + 1)
            val maxEnd = if (next != null) next.startMs - minGapMs else Long.MAX_VALUE
            val proposed = cue.startMs + optMs
            val fallback = cue.startMs + maxMs
            var finalEnd = when {
                proposed <= maxEnd -> proposed
                fallback <= maxEnd -> fallback
                next != null -> clampEndTime(cue.startMs, next.startMs, minGapMs)
                else -> proposed
            }
            if (extendOnly && finalEnd < cue.endMs) finalEnd = cue.endMs
            cue.copy(endMs = finalEnd)
        }
    }
}
