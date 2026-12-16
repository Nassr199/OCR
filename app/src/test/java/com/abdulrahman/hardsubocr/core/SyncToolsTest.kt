package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 3.0.36: the synchronization of Subtitle Edit, on the editor's lines ([SyncTools]). */
class SyncToolsTest {
    private val three = listOf(SubEntry(1000, 2000, "a"), SubEntry(3000, 4000, "b"), SubEntry(5000, 6500, "c"))

    @Test
    fun adjust_moves_lines_keeping_their_duration_by_scope() {
        assertEquals(listOf(1500L, 3500L, 5500L), SyncTools.adjust(three, 500, SyncTools.Scope.ALL, emptyList()).map { it.startMs })
        assertEquals(listOf(1000L, 2900L, 5000L), SyncTools.adjust(three, -100, SyncTools.Scope.SELECTED, listOf(1)).map { it.startMs })
        val fwd = SyncTools.adjust(three, 250, SyncTools.Scope.SELECTED_AND_FORWARD, listOf(1))
        assertEquals(listOf(1000L, 3250L, 5250L), fwd.map { it.startMs })
        assertEquals(listOf(1000L, 1000L, 1500L), fwd.map { it.endMs - it.startMs })
    }

    @Test
    fun change_speed_scales_from_the_original_times_without_compounding() {
        val once = SyncTools.changeSpeed(three, three, 200.0, SyncTools.Scope.ALL, emptyList())
        assertEquals(listOf(500L, 1500L, 2500L), once.map { it.startMs })
        // applied again with another percent: from the times the tool opened with
        val again = SyncTools.changeSpeed(three, once, 50.0, SyncTools.Scope.ALL, emptyList())
        assertEquals(listOf(2000L, 6000L, 10000L), again.map { it.startMs })
        // the drop-frame value 99.9001 % (Subtitle Edit's «to drop frame»): 1000 × 100 / 99.9001 = 1001.0
        assertEquals(1001L, SyncTools.changeSpeed(three, three, 99.9001, SyncTools.Scope.ALL, emptyList())[0].startMs)
    }

    @Test
    fun change_frame_rate_uses_exact_ntsc_rates_and_keeps_joins() {
        // 25 → 23.976: × 25 / (24000/1001) = × 1.04270833…
        val out = SyncTools.changeFrameRate(listOf(SubEntry(0, 1000, "a"), SubEntry(1000, 2000, "b")), 25.0, 23.976)
        assertEquals(0L, out[0].startMs)
        assertEquals(1043L, out[0].endMs)
        assertEquals(1043L, out[1].startMs)
        assertEquals(2086L, out[1].endMs)
    }

    @Test
    fun one_sync_point_shifts_everything() {
        val out = SyncTools.pointSync(three, listOf(SyncTools.SyncPoint(1, 3700)))
        assertEquals(listOf(1700L, 3700L, 5700L), out.map { it.startMs })
    }

    @Test
    fun two_sync_points_stretch_the_lines_between_and_after() {
        // line 0 is said at 2 s and line 2 at 10 s: factor (10-2)/(5-1) = 2, offset 2 - 1×2 = 0
        val out = SyncTools.pointSync(three, listOf(SyncTools.SyncPoint(0, 2000), SyncTools.SyncPoint(2, 10000)))
        assertEquals(listOf(2000L, 6000L, 10000L), out.map { it.startMs })
        assertEquals(listOf(4000L, 8000L, 13000L), out.map { it.endMs })
    }

    @Test
    fun visual_sync_needs_the_end_scene_after_the_start() {
        assertNull(SyncTools.visualSync(three, 2, 9000, 0, 2000))
        val v = SyncTools.visualSync(three, 0, 2000, 2, 10000)!!
        assertEquals(2.0, v.factor, 1e-9)
        assertEquals(0.0, v.adjustSeconds, 1e-9)
        assertEquals("*2.000, +0.000", SyncTools.adjustInfo(2.0, 0.0))
        assertEquals("", SyncTools.adjustInfo(1.0, 0.0))
    }

    @Test
    fun rounding_is_half_away_from_zero() {
        assertEquals(3L, SyncTools.whole(2.5))
        assertEquals(-3L, SyncTools.whole(-2.5))
        assertEquals(2L, SyncTools.whole(2.4999))
    }

    @Test
    fun parse_timecode_supports_subtitle_edit_formats_and_rejects_invalid() {
        assertEquals(83_450L, SyncTools.parseTimecode("00:01:23,450"))
        assertEquals(83_450L, SyncTools.parseTimecode("00:01:23.450"))
        assertEquals(83_450L, SyncTools.parseTimecode("01:23,450"))
        assertEquals(83_000L, SyncTools.parseTimecode("01:23"))
        assertEquals(3_661_500L, SyncTools.parseTimecode("01:01:01.5"))
        assertEquals(83_450L, SyncTools.parseTimecode("83.45"))
        assertEquals(83_450L, SyncTools.parseTimecode("00:01:23،450"))
        assertNull(SyncTools.parseTimecode(""))
        assertNull(SyncTools.parseTimecode("-00:00:01,000"))
        assertNull(SyncTools.parseTimecode("00:01:60,000"))
        assertNull(SyncTools.parseTimecode("00:65:10,000"))
        assertNull(SyncTools.parseTimecode("not-a-time"))
    }

    @Test
    fun point_sync_segments_and_validation_catch_non_monotonic_targets() {
        val validPts = listOf(SyncTools.SyncPoint(0, 2000), SyncTools.SyncPoint(2, 10000))
        org.junit.Assert.assertTrue(SyncTools.isPointSyncValid(three, validPts))
        val segs = SyncTools.pointSyncSegments(three, validPts)
        assertEquals(1, segs.size)
        assertEquals(2.0, segs[0].factor, 1e-9)
        assertEquals(0.0, segs[0].adjustSeconds, 1e-9)
        org.junit.Assert.assertTrue(segs[0].valid)

        // Second point target <= first point target: invalid in Subtitle Edit PointSyncer
        val badTarget = listOf(SyncTools.SyncPoint(0, 5000), SyncTools.SyncPoint(2, 4000))
        org.junit.Assert.assertFalse(SyncTools.isPointSyncValid(three, badTarget))
        org.junit.Assert.assertFalse(SyncTools.pointSyncSegments(three, badTarget)[0].valid)

        // Single point is always valid (shifts all lines)
        org.junit.Assert.assertTrue(SyncTools.isPointSyncValid(three, listOf(SyncTools.SyncPoint(1, 500))))
        // Empty points list is invalid
        org.junit.Assert.assertFalse(SyncTools.isPointSyncValid(three, emptyList()))
    }

    @Test
    fun three_sync_points_apply_piecewise_segments() {
        val five = listOf(
            SubEntry(1000, 1500, "1"),
            SubEntry(2000, 2500, "2"),
            SubEntry(3000, 3500, "3"),
            SubEntry(5000, 5500, "4"),
            SubEntry(7000, 7500, "5")
        )
        // Segment 1 (0..2): 1s->2s, 3s->6s (factor 2.0, adjust 0)
        // Segment 2 (2..4): 3s->6s, 7s->8s (factor 0.5, adjust +4.5s)
        val pts = listOf(
            SyncTools.SyncPoint(0, 2000),
            SyncTools.SyncPoint(2, 6000),
            SyncTools.SyncPoint(4, 8000)
        )
        val out = SyncTools.pointSync(five, pts)
        assertEquals(listOf(2000L, 4000L, 6000L, 7000L, 8000L), out.map { it.startMs })
        val segs = SyncTools.pointSyncSegments(five, pts)
        assertEquals(2, segs.size)
        assertEquals(2.0, segs[0].factor, 1e-9)
        assertEquals(0.5, segs[1].factor, 1e-9)
    }

    @Test
    fun adjust_duration_modes_match_subtitle_edit() {
        val list = listOf(
            SubEntry(1000, 2000, "مرحبًا بكم جميعًا هنا"),
            SubEntry(2500, 4000, "سطر قصير")
        )
        // Seconds +800ms caps cue 0 cleanly before cue 1 (2500 - 24 = 2476)
        val plus = SyncTools.adjustDurationSeconds(list, 800L)
        assertEquals(2476L, plus[0].endMs)
        assertEquals(4800L, plus[1].endMs)

        // Negative seconds clamps at min 100ms duration
        val minus = SyncTools.adjustDurationSeconds(list, -5000L)
        assertEquals(1100L, minus[0].endMs)
        assertEquals(2600L, minus[1].endMs)

        // Percent 200% caps before next start with minGap
        val pct = SyncTools.adjustDurationPercent(list, 200.0)
        assertEquals(2476L, pct[0].endMs)
        assertEquals(5500L, pct[1].endMs)

        // Fixed 3000ms caps cue 0 before cue 1, sets cue 1 to 3000ms
        val fixed = SyncTools.adjustDurationFixed(list, 3000L)
        assertEquals(2476L, fixed[0].endMs)
        assertEquals(5500L, fixed[1].endMs)

        // Recalculate CPS (21 visible chars / 15 CPS = 1400ms -> 2400ms <= 2476ms)
        val recalc = SyncTools.adjustDurationRecalculate(list, optimalCps = 15.0, maxCps = 25.0, extendOnly = false)
        assertEquals(2400L, recalc[0].endMs)
        assertEquals(3500L, recalc[1].endMs) // 8 chars -> min display 1000ms

        // extendOnly never shrinks cue 1 from 1500ms down to 1000ms
        val extOnly = SyncTools.adjustDurationRecalculate(list, optimalCps = 15.0, maxCps = 25.0, extendOnly = true)
        assertEquals(2400L, extOnly[0].endMs)
        assertEquals(4000L, extOnly[1].endMs)
    }
}
