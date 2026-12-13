package com.abdulrahman.hardsubocr.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.0.39: the main button does what the tab shown is for, and nothing where the tab has nothing to do. */
class BarActionTest {
    @Test
    fun extraction_starts_or_stops() {
        assertEquals(BarAction.START, barActionFor(Tab.EXTRACT, running = false, editorOpen = false, dirty = false))
        assertEquals(BarAction.STOP, barActionFor(Tab.EXTRACT, running = true, editorOpen = true, dirty = true))
    }

    @Test
    fun processing_stops_a_running_job_and_has_nothing_else() {
        assertEquals(BarAction.STOP, barActionFor(Tab.PROCESS, running = true, editorOpen = false, dirty = false))
        assertEquals(BarAction.NONE, barActionFor(Tab.PROCESS, running = false, editorOpen = true, dirty = true))
    }

    @Test
    fun the_editor_opens_saves_or_says_saved_whatever_runs() {
        assertEquals(BarAction.OPEN, barActionFor(Tab.EDITOR, running = false, editorOpen = false, dirty = false))
        assertEquals(BarAction.SAVE, barActionFor(Tab.EDITOR, running = false, editorOpen = true, dirty = true))
        assertEquals(BarAction.SAVED, barActionFor(Tab.EDITOR, running = false, editorOpen = true, dirty = false))
        // a job running in the background leaves the editor its own button
        assertEquals(BarAction.SAVE, barActionFor(Tab.EDITOR, running = true, editorOpen = true, dirty = true))
        assertEquals(BarAction.OPEN, barActionFor(Tab.EDITOR, running = true, editorOpen = false, dirty = false))
    }

    @Test
    fun settings_have_no_button_but_a_jobs_stop() {
        assertEquals(BarAction.NONE, barActionFor(Tab.SETTINGS, running = false, editorOpen = true, dirty = true))
        assertEquals(BarAction.STOP, barActionFor(Tab.SETTINGS, running = true, editorOpen = false, dirty = false))
    }

    @Test
    fun kit_springs_settle_where_they_are_sent() {
        val s = KitSpring()
        var t = 0f
        while (s.step(1f, Springs.Press.first, Springs.Press.second, 1f / 60f) && t < 5f) t += 1f / 60f
        assertEquals(1f, s.x, 0f)
        assertEquals(0f, s.v, 0f)
        // the press spring goes a little past its end on the way (ζ 0.6), as the kit's does
        val o = KitSpring()
        var peak = 0f
        repeat(120) { o.step(1f, Springs.Press.first, Springs.Press.second, 1f / 60f); peak = maxOf(peak, o.x) }
        assert(peak > 1.05f) { "peak $peak" }
        // a critically damped one never does
        val c = KitSpring()
        var top = 0f
        repeat(120) { c.step(1f, Springs.Drag.first, Springs.Drag.second, 1f / 60f); top = maxOf(top, c.x) }
        assert(top <= 1.0001f) { "top $top" }
    }
}
