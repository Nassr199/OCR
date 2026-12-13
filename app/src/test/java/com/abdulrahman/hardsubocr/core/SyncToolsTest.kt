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
}
