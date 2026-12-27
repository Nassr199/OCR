package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.TimeHand
import com.abdulrahman.hardsubocr.video.FrameReel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.56: the time of the editor's film under a real finger on a real Android (.github/workflows/frames.yml, "[player]"): a way
 * over the whole film, with halts in it; held still, a few seconds frame by frame, on the bar and on the picture; and the grip at
 * the side of a long list. [looks]: the same at a phone's full size, photographed for a person to look at.
 */
@RunWith(AndroidJUnit4::class)
class EditorTimeOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private val act: ComponentActivity get() {
        var a: ComponentActivity? = null
        repeat(20) {
            inst.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? ComponentActivity }
            if (a != null) return a!!
            Thread.sleep(500)
        }
        throw AssertionError("no activity")
    }

    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun <T> node(of: (SemanticsNode) -> Boolean, take: (SemanticsNode) -> T): T? {
        val a = act
        var r: T? = null
        inst.runOnMainSync { r = root(a.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull(of)?.let(take) }
        return r
    }
    private fun says(n: SemanticsNode, t: String) = n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(t) == true
    private fun place(t: String): Rect? = node({ says(it, t) }) { it.boundsInWindow }
    private fun press(t: String): Boolean {
        val a = node({ says(it, t) && it.config.getOrNull(SemanticsActions.OnClick) != null }) { it.config.getOrNull(SemanticsActions.OnClick)?.action }
        if (a == null) { say("not there: $t"); return false }
        inst.runOnMainSync { a() }
        return true
    }
    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(15) }; return false }
    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, "player_look_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    private lateinit var vm: MainViewModel
    private val hand: TimeHand get() = vm.editorHandForTest!!

    /** The editor with [film] in it and [lines] over it. */
    private fun open(film: File, lines: List<SubEntry>, small: Boolean = false) {
        val a = act
        inst.runOnMainSync {
            vm = ViewModelProvider(a)[MainViewModel::class.java]
            vm.closeSetup(); vm.setBackgroundCardForTest(true)
            vm.editor.previewForTest("الحلقة 12", lines, emptyList(), null)
        }
        val there = wait(60_000) {
            (node({ says(it, "إغلاق") || says(it, "الكل ${lines.size}") }) { true } == true).also { if (!it) { press("التحرير"); Thread.sleep(3_000) } }
        }
        if (!there) {
            shot("lost")
            var all = ""
            inst.runOnMainSync { all = root(a.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.mapNotNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }.toString() }
            say("the editor is not there: ${all.take(900)}")
        }
        // (without the bar's glass, now that its tab has been chosen: the emulator draws it in software)
        inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = small; vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4") }
        assertTrue("the editor is not there", there)
        assertTrue("the film did not open", wait(60_000) { vm.editor.playheadMs != null })
        Thread.sleep(4_000)
    }

    private val said = listOf("لا تتوقف الآن، الطريق ما زال طويلًا", "هل رأيت إلى أين ذهب؟", "كنا نظن أن الشتاء لن ينتهي\nلكن الربيع جاء في موعده", "سأعود قبل أن تغيب الشمس", "شكرًا لك… لن أنسى هذا أبدًا", "ما الذي تبحثين عنه هنا؟", "اتبعيني، وابقي قريبة من الجدار")
    private fun lines(n: Int, step: Long) = List(n) { k -> val s = 900L + k * step; SubEntry(s, s + step * 7 / 10, said[k % said.size]) }

    /** Where on the screen the bar has the film's [at] (0…1): on its line, at the foot of the time's place. */
    private fun bar(): Rect = place("الوقت في الفيديو") ?: throw AssertionError("no bar")
    /** Where on the screen the film is now, on its line. (3.0.57: the clock and the film's length stand beside the line, in the same place.) */
    private fun here(): Float { var x = 0f; inst.runOnMainSync { x = hand.x() }; return bar().left + x }
    /** How the hand has the line laid out: from where in the time's place, and how long. */
    private fun line(): String {
        fun f(n: String) = TimeHand::class.java.getDeclaredField(n).run { isAccessible = true; getFloat(hand) }
        var t = ""
        inst.runOnMainSync { t = String.format(Locale.US, "%.2f s, x %.1f; the line from %.1f, %.1f long; the film %.3f s", hand.now / 1e6, hand.x(), f("wholeAt"), f("wholeWide"), hand.length / 1e6) }
        return t
    }

    @Test fun under_a_finger() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(3_000)
            open(film, lines(600, 2_600), small = true)
            val d = act.resources.displayMetrics.density
            val b = bar()
            val y = b.bottom - 12 * d
            val length = hand.length / 1e6
            say(String.format(Locale.US, "the film is %.2f s, a frame of it %d us; its place %.0f x %.0f px", length, hand.frame, b.width, b.height))
            for (to in longArrayOf(0, hand.length / 2, hand.length, 12_000_000)) { inst.runOnMainSync { hand.goTo(to) }; wait(6_000) { !hand.busy }; Thread.sleep(1_200); say("at " + line()) }

            // 1) on its way over the whole film, with a halt longer than any long press, twelve times
            var opened = 0
            for (k in 0 until 12) {
                val t = SystemClock.uptimeMillis()
                var x = here()
                send(MotionEvent.ACTION_DOWN, t, x, y)
                var any = false
                fun go(steps: Int, by: Float) = repeat(steps) { x += by * d; send(MotionEvent.ACTION_MOVE, t, x, y); Thread.sleep(8); any = any || hand.fine }
                go(5, 4f)
                val halt = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - halt < 200 + k * 90) { Thread.sleep(8); any = any || hand.fine }
                go(12, 5f)
                // (a finger that rests is still told of: with nothing after its last way Android leaves it where it would have been 8 ms on)
                val far = SystemClock.uptimeMillis(); var j = 0
                while (SystemClock.uptimeMillis() - far < 500) { send(MotionEvent.ACTION_MOVE, t, x + (if (j++ % 2 == 0) 0.4f else 0f), y); Thread.sleep(8); any = any || hand.fine }
                repeat(4) { send(MotionEvent.ACTION_MOVE, t, x, y); Thread.sleep(16) }; Thread.sleep(80)
                val at = hand.now
                val stands = here()
                if (k == 0) say("under the finger " + line())
                send(MotionEvent.ACTION_UP, t, x, y)
                wait(6_000) { !hand.busy }
                if (any) opened++
                if (k == 0) say(String.format(Locale.US, "over the whole film: 80 dp on from 12 s, let go at %.2f s, the playhead at %.1f px and the finger at %.1f; the player then at %.2f", at / 1e6, stands, x, hand.now / 1e6))
                assertEquals("the playhead under the finger", x, stands, 1.5f * d)
                assertEquals("the player there", at / 1e6, hand.now / 1e6, 0.06)
                inst.runOnMainSync { hand.goTo(12_000_000) }; Thread.sleep(700)
            }
            say("taken for a long press on the way: $opened of 12")
            assertEquals(0, opened)

            // 2) held where it is: the few seconds, frame by frame
            var x = here()
            val at0 = hand.now
            var t = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, t, x, y)
            assertTrue("held, it opens", wait(8_000) { hand.fine })
            val openAfter = SystemClock.uptimeMillis() - t
            assertTrue("a frame of it from memory", wait(20_000) { hand.covering })
            val firstAfter = SystemClock.uptimeMillis() - t
            wait(20_000) { (hand.frames as FrameReel).size > hand.span / hand.frame }
            val allAfter = SystemClock.uptimeMillis() - t
            assertEquals("the time did not change", at0.toDouble(), hand.now.toDouble(), hand.frame.toDouble())
            say("held: open after $openAfter ms, its first frame here after $firstAfter ms, all of the ${"%.1f".format(Locale.US, hand.span / 1e6)} s (${(hand.frames as FrameReel).size} frames) after $allAfter ms")
            val seen = ArrayList<Long>()
            fun note() { inst.runOnMainSync { val s = hand.shown; if (seen.lastOrNull() != s) seen += s } }
            val watch = HeldWatch().apply { start() }
            val w0 = SystemClock.elapsedRealtime()
            repeat(90) { x += 1.2f * d; send(MotionEvent.ACTION_MOVE, t, x, y); Thread.sleep(16); note() }
            repeat(90) { x -= 1.2f * d; send(MotionEvent.ACTION_MOVE, t, x, y); Thread.sleep(16); note() }
            HeldWatch.told("frame by frame", watch.done(w0), w0).forEach(::say)
            val gaps = seen.zipWithNext { p, q -> abs(q - p) }
            say("frame by frame: ${seen.size} frames shown, the longest step between two ${(gaps.maxOrNull() ?: 0) / 1000} ms (a frame is ${hand.frame / 1000})")
            shot("bar_open_small")
            val stood = hand.shown
            send(MotionEvent.ACTION_UP, t, x, y)
            assertTrue("it closes by itself", wait(8_000) { !hand.fine })
            assertTrue("the player has it", wait(8_000) { !hand.busy })
            assertEquals("the player stands on that frame", stood / 1e6, hand.now / 1e6, 0.012)

            // 3) held on the picture itself
            val pic = b.top - 60 * d
            val px = act.window.decorView.width / 2f
            val before = hand.now
            t = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, t, px, pic)
            assertTrue("held on the picture, it opens", wait(8_000) { hand.fine })
            assertEquals("where the film was", before / 1e6, hand.now / 1e6, 0.05)
            wait(15_000) { hand.covering }
            repeat(20) { k -> send(MotionEvent.ACTION_MOVE, t, px + (k + 1) * 2.5f * d, pic); Thread.sleep(16) }
            Thread.sleep(300)
            say(String.format(Locale.US, "held on the picture: 50 dp of the finger went %.3f s on", (hand.now - before) / 1e6))
            assertEquals("a frame for every 5 dp", 10.0, (hand.now - before).toDouble() / hand.frame, 1.6)
            send(MotionEvent.ACTION_UP, t, px + 50 * d, pic)
            wait(8_000) { !hand.fine && !hand.busy }

            // 4) a tap plays, and what was held for the frames is let go meanwhile
            t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, t, px, pic); Thread.sleep(60); send(MotionEvent.ACTION_UP, t, px, pic)
            val was = hand.now
            assertTrue("a tap on the picture plays", wait(6_000) { hand.now > was + 400_000 })
            assertTrue("the frames are let go while it plays", wait(8_000) { (hand.frames as FrameReel).size == 0 })
            t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, t, px, pic); Thread.sleep(60); send(MotionEvent.ACTION_UP, t, px, pic)
            Thread.sleep(1_500)
            val s1 = hand.now; Thread.sleep(700)
            assertEquals("and another stops it", s1, hand.now)

            // 5) the grip at the list's side: six hundred lines in one movement
            val g = place("شريط التنقل السريع") ?: throw AssertionError("no grip")
            val watch2 = HeldWatch().apply { start() }
            val w1 = SystemClock.elapsedRealtime()
            t = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, t, g.center.x, g.center.y); Thread.sleep(80)
            shot("grip_small")
            repeat(60) { k -> send(MotionEvent.ACTION_MOVE, t, g.center.x, g.center.y + (k + 1) * 10 * d); Thread.sleep(16) }
            Thread.sleep(600); shot("grip_small_end")
            send(MotionEvent.ACTION_UP, t, g.center.x, g.center.y + 600 * d)
            HeldWatch.told("the list by its grip", watch2.done(w1), w1).forEach(::say)
            assertTrue("at the last line", node({ says(it, "600") }) { true } == true)
            say("✓ done")
        }
    }

    private fun turn(way: Int) { val a = act; inst.runOnMainSync { a.requestedOrientation = way }; Thread.sleep(8_000) }

    @Test fun looks() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("pictures") == "1")
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4_000)
            open(film, lines(21, 2_800))
            for (side in listOf("", "_side")) {
                if (side.isNotEmpty()) turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                inst.runOnMainSync { hand.goTo(18_400_000) }; Thread.sleep(4_000); shot("film$side")
                val d = act.resources.displayMetrics.density
                fun held(name: String, x: Float, y: Float) {
                    val t = SystemClock.uptimeMillis()
                    send(MotionEvent.ACTION_DOWN, t, x, y)
                    wait(8_000) { hand.fine }; wait(25_000) { (hand.frames as? FrameReel)?.let { it.size > hand.span / hand.frame } == true }
                    repeat(30) { k -> send(MotionEvent.ACTION_MOVE, t, x + (k + 1) * 1.8f * d, y); Thread.sleep(20) }
                    Thread.sleep(2_500); shot("$name$side")
                    send(MotionEvent.ACTION_UP, t, x + 54 * d, y); Thread.sleep(5_000)
                }
                bar().let { b -> held("film_open", here(), b.bottom - 12 * d) }
                inst.runOnMainSync { vm.editor.selected = 6 }; Thread.sleep(4_000); shot("film_line$side")
                inst.runOnMainSync { vm.editor.selected = null; vm.editor.fullscreen = true }; Thread.sleep(9_000); shot("film_whole$side")
                bar().let { b -> held("film_whole_open", b.left + b.width * 0.42f, b.bottom - 12 * d) }
                inst.runOnMainSync { vm.editor.fullscreen = false }; Thread.sleep(7_000); shot("film_after$side")
            }
            // a long subtitle, and the grip at its side
            turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            inst.runOnMainSync { vm.editor.previewForTest("الحلقة 12", lines(1_240, 2_300), emptyList(), null) }; Thread.sleep(3_000)
            val g = place("شريط التنقل السريع")
            if (g != null) {
                val t = SystemClock.uptimeMillis(); val d = act.resources.displayMetrics.density
                send(MotionEvent.ACTION_DOWN, t, g.center.x, g.center.y); Thread.sleep(100)
                repeat(40) { k -> send(MotionEvent.ACTION_MOVE, t, g.center.x, g.center.y + (k + 1) * 6 * d); Thread.sleep(16) }
                Thread.sleep(1_800); shot("list_grip")
                send(MotionEvent.ACTION_UP, t, g.center.x, g.center.y + 240 * d)
            } else say("no grip")
            say("✓ photographed")
        }
    }
}
