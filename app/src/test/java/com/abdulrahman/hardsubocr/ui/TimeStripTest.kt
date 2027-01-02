package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.Reel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** 3.0.55: a finger on the video's time: the whole of it, and, held still, one frame after another. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-night-xxhdpi")
class TimeStripTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** A film of two hours at 24000/1001 frames a second, a key frame every 250; its frames come at once. */
    private class Film : NearFrames, Reel.Source<ImageBitmap> {
        val length = 7_200_000_000L
        private val picture = ImageBitmap(16, 9)
        private var k = 0L
        var decoded = 0
        fun us(n: Long) = n * 1_001_000 / 24
        fun number(us: Long) = (us * 24 + 1_000_999) / 1_001_000
        private val reel = Reel(this, 260) {}
        override val failed: String? = null
        override val shots get() = reel.shots
        override fun at(us: Long) = reel.at(us)
        override fun nearest(us: Long, within: Long) = reel.nearest(us, within)
        override fun beside(us: Long, forward: Boolean) = reel.beside(us, forward)
        override fun want(at: Long, from: Long, to: Long) { val w = Reel.Wish(at, maxOf(0, from), minOf(to, length)); reel.serve { w } }
        override fun rest() {}
        override fun jump(us: Long): Boolean { k = us * 24 / 1_001_000 / 250 * 250; return k == 0L }
        override fun next(go: () -> Boolean): Long = if (!go()) Reel.STOP else if (us(k) >= length) Reel.OVER else { decoded++; us(k++) }
        override fun take() = picture
        override fun pass() {}
    }

    private lateinit var hand: TimeHand
    private lateinit var film: Film
    private var stands = 2_400_000_000L
    private val asked = ArrayList<Long>()
    private val strip: SemanticsNodeInteraction get() = rule.onNode(hasContentDescription("الوقت في الفيديو"))
    private val wide = 380f

    private fun show(length: Long = 7_200_000_000L) {
        film = Film()
        rule.setContent {
            val scope = rememberCoroutineScope()
            hand = remember { TimeHand(scope, null, film, stands = { stands }, still = { asked += it }, felt = {}).also { it.length = length; it.frame = 41_708 } }
            CompositionLocalProvider(LocalViewConfiguration provides phone) { Box(Modifier.width(wide.dp)) { TimeStrip(hand, List<Bitmap?>(8) { null }) } }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    /** A phone's own measures (the ones the tests' Android tells are others). */
    private val phone = object : ViewConfiguration {
        override val longPressTimeoutMillis = 400L
        override val doubleTapTimeoutMillis = 300L
        override val doubleTapMinTimeMillis = 40L
        override val touchSlop = 24f
    }

    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame() }
    private fun down(at: Float) = strip.performTouchInput { down(Offset(width * at, height / 2f)) }
    private fun by(dp: Float) = strip.performTouchInput { moveBy(Offset(dp.dp.toPx(), 0f)) }
    private fun up() = strip.performTouchInput { up() }

    @Test fun a_finger_goes_over_the_whole_video() {
        show()
        down(0.75f); frames(2)
        assertTrue(hand.held)
        assertEquals("the playhead comes to the finger", 5_400.0, hand.now / 1e6, 15.0)
        // moving, it is never taken to be still
        for (k in 1..40) { by(-4f); frames(1) }
        assertFalse(hand.fine)
        assertEquals("160 dp back", 5_400.0 - 160 / wide * 7_200, hand.now / 1e6, 25.0)
        assertTrue("the frame under it is asked for as it goes: ${asked.size}", asked.size >= 37)
        val last = hand.now
        up(); frames(2)
        assertEquals("let go, that very moment", last, asked.last())
        assertFalse(hand.held)
    }

    /** The pictures come faster than one of them takes to appear: each appears all the same (3.0.55's first strips had dark places). */
    @Test fun pictures_that_come_close_together_are_all_seen() {
        film = Film()
        val white = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
        var pictures by mutableStateOf(List<Bitmap?>(8) { null })
        rule.setContent {
            val scope = rememberCoroutineScope()
            hand = remember { TimeHand(scope, null, film, stands = { 0L }, still = {}, felt = {}).also { it.length = 7_200_000_000L; it.frame = 41_708 } }
            Box(Modifier.width(wide.dp)) { TimeStrip(hand, pictures) }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        for (k in 0 until 8) {
            rule.runOnUiThread { pictures = pictures.toMutableList().also { it[k] = white }; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
            frames(3)
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val window = rule.activity.window.decorView
        val image = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { window.draw(android.graphics.Canvas(image)) }
        val at = strip.fetchSemanticsNode().boundsInWindow
        val light = List(8) { k -> image.getPixel((at.left + at.width * (2 * k + 1) / 16).toInt(), at.center.y.toInt()) and 255 }
        assertTrue("every place of the strip has its picture: $light", light.all { it > 240 })
    }

    @Test fun taken_where_it_is_the_playhead_does_not_jump() {
        show()
        down(1 / 3f + 0.03f); frames(3)
        assertEquals("the time stays", 2_400_000_000L, hand.now)
        up(); frames(2)
        assertEquals("nothing was asked for", emptyList<Long>(), asked)
        assertFalse(hand.busy)
    }

    /** 3.0.56: a quick way to a far place, with a halt in it: it was taken for a long press, and the strip opened under it. */
    @Test fun a_finger_on_its_way_may_stop_and_go_on() {
        show()
        down(1 / 3f); frames(1)
        for (k in 1..4) { by(18f); frames(1) }
        assertTrue(hand.held)
        // it stops, longer than any long press, and goes on
        frames(60)
        assertFalse("still on its way over the whole video", hand.fine)
        val halt = hand.now
        assertEquals("72 dp on", 2_400.0 + 72 / wide * 7_200, halt / 1e6, 1.0)
        for (k in 1..5) { by(16f); frames(1) }
        assertFalse(hand.fine)
        assertEquals("80 dp more", halt / 1e6 + 80 / wide * 7_200, hand.now / 1e6, 1.0)
        // and slowly, and back
        for (k in 1..30) { by(-1f); frames(4) }
        assertFalse(hand.fine)
        up(); frames(2)
        assertEquals(hand.now, asked.last())
    }

    /** The first moments of a slow way: the finger is not still, it has not come far yet. */
    @Test fun a_finger_that_sets_off_just_in_time_does_not_open_it() {
        show()
        down(1 / 3f); frames(18)
        by(12f); frames(1)
        assertFalse(hand.fine)
        frames(60)
        assertFalse(hand.fine)
        assertEquals("12 dp on", 2_400.0 + 12 / wide * 7_200, hand.now / 1e6, 1.0)
        up()
    }

    /** The screen's thread was busy: the time is up before what the finger did is told. */
    @Test fun a_way_told_late_is_a_way() {
        show()
        down(1 / 3f)
        rule.mainClock.advanceTimeBy(380, ignoreFrameDuration = true)
        assertFalse("not yet", hand.fine)
        by(30f); frames(60)
        assertFalse(hand.fine)
        assertEquals("30 dp on", 2_400.0 + 30 / wide * 7_200, hand.now / 1e6, 1.0)
        up()
    }

    /** A finger is never quite still: that much is no way, and moves nothing. */
    @Test fun a_finger_that_trembles_stays() {
        show()
        down(1 / 3f); frames(2)
        for (k in 1..5) { by(if (k % 2 == 0) 3f else -3f); frames(2); assertEquals("the time stays", 2_400_000_000L, hand.now) }
        assertFalse(hand.fine)
        frames(24)
        assertTrue("held for as long as a long press takes", hand.fine)
        assertEquals("the time did not change", 2_400_000_000L, hand.now)
        up()
    }

    /** Seen as it sets off, the playhead comes after the finger and does not jump to it. */
    @Test fun setting_off_it_does_not_jump() {
        show()
        down(1 / 3f); frames(2)
        val at = hand.x()
        by(24f)
        assertEquals("where it was", at, hand.x(), 2f)
        frames(30)
        assertEquals("then under the finger", at + 24 * rule.activity.resources.displayMetrics.density, hand.x(), 2f)
        up()
    }

    @Test fun held_still_the_strip_opens_and_goes_frame_by_frame() {
        show()
        down(1 / 3f); frames(22)
        assertFalse("held 0.35 s: not yet", hand.fine)
        frames(26)
        assertTrue("held 0.75 s: open", hand.fine)
        assertEquals(1f, hand.open.value, 0.03f)
        assertEquals("the time did not change", 2_400_000_000L, hand.now)
        assertTrue("about three seconds of it: ${hand.span / 1e6}", hand.span in 2_500_000..4_000_000)
        // a finger's slow way on and back: every frame in turn, none left out, none out of order
        val seen = ArrayList<Long>()
        fun note() { val n = film.number(hand.shown); if (seen.lastOrNull() != n) seen += n }
        note()
        for (k in 1..60) { by(1.6f); frames(1); note() }
        val far = seen.last()
        assertEquals("96 dp on: 19 frames", 19.0, (far - seen.first()).toDouble(), 1.5)
        for (k in 1..30) { by(-1.6f); frames(1); note() }
        assertTrue("one after another: $seen", seen.zipWithNext().all { (a, b) -> abs(a - b) == 1L })
        assertTrue("and back", seen.last() < far)
        // the picture is that frame's
        assertTrue(hand.covering)
        assertEquals(film.us(film.number(hand.shown)), hand.shown)
    }

    @Test fun let_go_it_stands_on_a_frame_and_closes_by_itself() {
        show()
        down(1 / 3f); frames(40)
        for (k in 1..20) { by(2f); frames(1) }
        frames(10)
        val before = hand.shown
        up(); frames(3)
        assertEquals("the frame it stood on", before, hand.shown)
        assertEquals("asked for, to the microsecond", before, asked.last())
        assertTrue("open a moment more, for a finger that comes again", hand.fine)
        // a second touch meanwhile goes on in the open strip at once
        down(0.5f); frames(2)
        assertTrue(hand.fine)
        assertTrue("within the seconds shown", abs(hand.now - before) < hand.span)
        up(); frames(120)
        assertFalse("then the whole video again", hand.fine)
        assertEquals(0f, hand.open.value, 0.02f)
    }

    @Test fun a_lifting_finger_does_not_push_the_frame_away() {
        show()
        down(1 / 3f); frames(40)
        by(20f); frames(30)
        val stood = hand.shown
        // the tip rolls a frame on as it leaves
        by(5.5f)
        assertTrue(hand.shown != stood)
        up(); frames(2)
        assertEquals(stood, hand.shown)
    }

    // ---------------------------------------------------------------- 3.0.59: deeper than the frames

    private fun up(dp: Float, steps: Int = 8) = repeat(steps) { strip.performTouchInput { moveBy(Offset(0f, -(dp / steps).dp.toPx())) }; frames(1) }
    private fun goesDeep() = rule.runOnUiThread { hand.deepens = true }

    @Test fun a_finger_that_rises_goes_deeper_and_comes_back() {
        show(); goesDeep()
        down(1 / 3f); frames(48)
        assertTrue(hand.fine); assertEquals(0, hand.depth)
        val t = hand.now; val x = hand.x(); val long = hand.span
        // a little up means nothing
        up(18f); assertEquals(0, hand.depth)
        up(16f); assertEquals("a hundredth", 1, hand.depth)
        frames(40)
        assertEquals("380 dp, a hundredth for each 5", 760_000.0, hand.span.toDouble(), 10_000.0)
        up(46f); assertEquals("a thousandth", 2, hand.depth)
        // the playhead stays where it is on the strip all the way, and so does the time
        for (k in 1..40) { frames(1); assertEquals(x, hand.x(), 3f); assertEquals(t, hand.now) }
        assertEquals(76_000.0, hand.span.toDouble(), 1_000.0)
        // a step is a thousandth: 60 dp are twelve of them
        for (k in 1..30) { by(2f); frames(1) }
        assertEquals(12_000.0, (hand.shown - t).toDouble(), 1_001.0)
        assertEquals("told to the thousandth", 0L, hand.shown % 1_000)
        // the picture is the frame that is seen then
        assertTrue(hand.covering)
        // and down again, to the frames
        up(-20f); assertEquals(1, hand.depth)
        up(-60f); assertEquals(0, hand.depth)
        frames(40)
        assertEquals(long.toDouble(), hand.span.toDouble(), 2_000.0)
        assertEquals("on a frame again", film.us(film.number(hand.shown)), hand.shown)
    }

    @Test fun let_go_between_two_frames_it_stays_there() {
        show(); goesDeep()
        down(1 / 3f); frames(48)
        up(80f, 16); frames(50)
        for (k in 1..25) { by(2f); frames(1) }
        frames(20)
        val at = hand.shown
        assertTrue("between two frames", film.us(film.number(at)) != at)
        up(); frames(4)
        assertEquals(at, hand.shown)
        val seen = film.us(film.number(at) - 1)
        assertEquals("the player is shown the frame that is seen then", seen, asked.last())
        hand.landed(); frames(200)
        assertFalse(hand.fine); assertEquals("and it is there still", at, hand.shown); assertEquals(0, hand.depth)
        // touched and let go without a move, too
        down((at.toDouble() / hand.length).toFloat()); frames(48); assertTrue(hand.fine); up(); frames(4); assertEquals(at, hand.shown)
        frames(200)
        // a step goes to the next frame
        rule.runOnUiThread { hand.step(true) }; frames(2)
        assertEquals(film.us(film.number(at)), hand.shown)
        rule.runOnUiThread { hand.landed() }; assertFalse(hand.busy)
    }

    @Test fun at_hundredths_the_edge_of_a_line_is_a_step_too() {
        show(); goesDeep()
        val edge = 2_400_123_000L
        rule.runOnUiThread { hand.edge = { us, by -> edge.takeIf { abs(us - it) <= by } } }
        down(1 / 3f); frames(48)
        up(40f); frames(40)
        val seen = ArrayList<Long>()
        for (k in 1..90) { by(1f); frames(1); if (seen.lastOrNull() != hand.shown) seen += hand.shown }
        assertTrue("$seen", edge in seen)
        assertTrue("$seen", seen.all { it == edge || it % 10_000 == 0L })
        up()
    }

    @Test fun where_nothing_is_deeper_a_finger_may_rise() {
        show()
        down(1 / 3f); frames(48)
        up(120f); assertEquals(0, hand.depth)
        by(20f); frames(2); assertEquals(film.us(film.number(hand.shown)), hand.shown)
        up()
    }

    @Test fun at_its_end_the_open_strip_goes_on() {
        show()
        down(1 / 3f); frames(40)
        val from = hand.from
        for (k in 1..50) { by(5f); frames(1) }
        frames(90)
        assertTrue("the video went on under the finger: ${(hand.from - from) / 1e6} s", hand.from - from > 1_500_000)
        assertTrue("its frames are there", hand.frames!!.at(hand.now) != null)
        val there = hand.now
        // turned back, it stops going on
        for (k in 1..30) { by(-5f); frames(1) }
        val stop = hand.from
        frames(30)
        assertEquals(stop, hand.from)
        assertTrue(hand.now < there)
    }

    @Test fun near_the_beginning_and_the_end_of_the_video() {
        stands = 1_000_000L
        show()
        down(0.001f); frames(40)
        assertTrue(hand.fine)
        assertTrue("with room for the finger before it: ${hand.from}", hand.from in 400_000..700_000)
        for (k in 1..60) { by(-3f); frames(1) }
        frames(40)
        assertEquals("to its very beginning", 0L, hand.from)
        assertEquals("not before it", 0L, hand.now)
        by(10f); frames(1)
        assertTrue("turned back, it moves at once", hand.now > 0)
        up(); frames(150)
        down(0.999f); frames(40)
        for (k in 1..80) { by(4f); frames(1) }
        frames(60)
        assertEquals("not past its end", film.length, hand.now)
    }

    /** 3.0.56: a phone that has no second decoder to give: the strip opens all the same, and the player goes along. */
    @Test fun without_frames_the_player_goes_along() {
        film = Film()
        rule.setContent {
            val scope = rememberCoroutineScope()
            hand = remember { TimeHand(scope, null, null, stands = { stands }, still = { asked += it }, felt = {}).also { it.length = 7_200_000_000L; it.frame = 41_708 } }
            CompositionLocalProvider(LocalViewConfiguration provides phone) { Box(Modifier.width(wide.dp)) { TimeStrip(hand, List<Bitmap?>(8) { null }) } }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        down(1 / 3f); frames(50)
        assertTrue(hand.fine)
        asked.clear()
        for (k in 1..30) { by(1.6f); frames(1) }
        assertTrue("a frame for every 5 dp of 48: ${asked.size}", asked.size in 9..10)
        assertTrue("one after another", asked.zipWithNext().all { (a, b) -> b - a == 41_708L })
        up(); frames(2)
        assertEquals("and stands where it was left", hand.now, asked.last())
    }

    @Test fun steps_of_one_frame_come_out_of_memory() {
        show()
        rule.runOnIdle { film.want(stands, stands - 1_000_000, stands + 1_000_000) }
        val n = film.number(film.at(stands)!!.us)
        rule.runOnUiThread { hand.step(true) }; frames(1)
        assertEquals(n + 1, film.number(hand.shown))
        rule.runOnUiThread { hand.step(true); hand.step(true) }; frames(1)
        assertEquals(n + 3, film.number(hand.shown))
        rule.runOnUiThread { repeat(5) { hand.step(false) } }; frames(1)
        assertEquals(n - 2, film.number(hand.shown))
        assertEquals("the last of them asked for", hand.shown, asked.last())
    }

    @Test fun a_short_video_opens_to_half_of_it() {
        stands = 1_500_000L
        show(length = 4_000_000L)
        down(1.5f / 4f); frames(40)
        assertTrue(hand.fine)
        assertEquals(2_000_000L, hand.span)
        assertTrue(hand.from >= 0 && hand.from + hand.span <= 4_000_000L)
    }
}
