package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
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
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.55: the region screen opened in the app itself on a film of two hours, 3840 pixels wide, and a finger drawn along its
 * time: how long the screen's thread is held at a time and by what, and when the film's picture is seen. The same test runs on
 * 3.0.54, whose player was made and spoken to on that thread. (.github/workflows/frames.yml, "[region]"; the figures go to the
 * log under HSREGION.)
 */
@RunWith(AndroidJUnit4::class)
class RegionOpensOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private lateinit var act: ComponentActivity

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun texture(v: View): TextureView? = v as? TextureView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { texture(g.getChildAt(it)) } }

    private fun find(of: (SemanticsNode) -> Boolean): androidx.compose.ui.geometry.Rect? {
        var r: androidx.compose.ui.geometry.Rect? = null
        inst.runOnMainSync { r = root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull(of)?.boundsInWindow }
        return r
    }
    /** What a press on [t] does (the button may stand below the edge of a small screen). */
    private fun button(t: String): (() -> Unit)? {
        var a: (() -> Boolean)? = null
        inst.runOnMainSync {
            a = root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull { n ->
                n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true && n.config.getOrNull(SemanticsActions.OnClick) != null
            }?.config?.getOrNull(SemanticsActions.OnClick)?.action
        }
        return a?.let { { it() } }
    }
    /** The time of the video: the widest thing on the screen that tells how far along something is. */
    private fun time() = find { n -> n.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null && n.boundsInWindow.width > act.window.decorView.width * 0.5f && (n.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.range?.endInclusive ?: 0f) != 0f }
        ?: timeOf54()

    /** 3.0.54's stood at the end of the page, over its buttons, and said nothing of itself. */
    private fun timeOf54(): androidx.compose.ui.geometry.Rect? {
        inst.runOnMainSync {
            root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull { it.config.getOrNull(SemanticsActions.ScrollBy) != null && it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
                ?.config?.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, 9_000f)
        }
        Thread.sleep(1_200)
        val b = find { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("إطار للخلف") == true } ?: return null
        val dp = act.resources.displayMetrics.density
        val y = b.top - 40 * dp
        return androidx.compose.ui.geometry.Rect(28 * dp, y - 10 * dp, act.window.decorView.width - 28 * dp, y + 10 * dp)
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }

    /** Pressed: the moment it was. */
    private fun press(on: () -> Unit): Long {
        val at = SystemClock.elapsedRealtime()
        Handler(Looper.getMainLooper()).post { on() }
        return at
    }

    /** The way back at the head of the page. */
    private fun back() = inst.runOnMainSync {
        root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull { n ->
            n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("رجوع") == true && n.config.getOrNull(SemanticsActions.OnClick) != null
        }?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }

    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 86, it) } } }

    private fun say(l: List<String>) = l.forEach { Log.i(TAG, it) }

    @Test fun opened_on_a_long_film_of_high_resolution() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("region") == "1")
        for (name in listOf("long4k.mp4", "clip_subs.mp4")) {
            val film = File(inst.targetContext.filesDir, name)
            if (!film.exists()) { Log.i(TAG, "no $name"); continue }
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                sc.onActivity { a ->
                    act = a
                    val vm = ViewModelProvider(a)[MainViewModel::class.java]
                    vm.closeSetup()
                    vm.chooseSource(com.abdulrahman.hardsubocr.data.SourceMode.VIDEO)
                    vm.useVideoForTest(Uri.fromFile(film), film.name)
                }
                // a video is chosen, and some seconds later its region is set
                Thread.sleep(8_000)
                repeat(3) { turn ->
                    val button = button("منطقة الترجمة") ?: return@repeat say(listOf("$name turn $turn: no button"))
                    val watch = HeldWatch().apply { start() }
                    Thread.sleep(400)
                    val t0 = press(button)
                    Thread.sleep(6_000)
                    say(HeldWatch.told(String.format(Locale.US, "%-13s opened, turn %d", name, turn), watch.done(t0), t0))
                    drag(name)
                    back()
                    Thread.sleep(3_000)
                }
                look(name)
            }
            Thread.sleep(1_500)
        }
        // what ran is written down by the system now, for the app's baseline profile
        android.os.Process.sendSignal(android.os.Process.myPid(), android.os.Process.SIGNAL_USR1)
        Thread.sleep(5_000)
    }

    /**
     * Opened while its first picture and its strip are still being fetched, at several moments of that: the player's picture
     * comes each time, and every picture of the strip.
     */
    @Test fun opened_as_soon_as_the_film_is_chosen() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("region") == "1")
        val film = File(inst.targetContext.filesDir, "long4k.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var vm: MainViewModel
            fun choose() = vm.useVideoForTest(Uri.fromFile(film), film.name)
            sc.onActivity { a ->
                act = a
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup()
                vm.chooseSource(com.abdulrahman.hardsubocr.data.SourceMode.VIDEO)
                choose()
            }
            Thread.sleep(6_000)
            val told = ArrayList<String>()
            for (wait in longArrayOf(100, 700, 1_500, 2_500, 4_000)) {
                inst.runOnMainSync { choose() }
                Thread.sleep(wait)
                var had = 0
                inst.runOnMainSync { had = vm.filmstrip.count { it != null } }
                val button = button("منطقة الترجمة") ?: throw AssertionError("no button")
                val t0 = press(button)
                var strip = -1L; var player = -1L
                while (SystemClock.elapsedRealtime() - t0 < 30_000 && (strip < 0 || player < 0)) {
                    inst.runOnMainSync {
                        val now = SystemClock.elapsedRealtime() - t0
                        if (strip < 0 && vm.filmstrip.isNotEmpty() && vm.filmstrip.all { it != null }) strip = now
                        if (player < 0 && now > 600) texture(act.window.decorView)?.takeIf { it.isAvailable }?.getBitmap(64, 36)?.let { b ->
                            val dots = IntArray(64 * 36).also { b.getPixels(it, 0, 64, 0, 0, 64, 36) }
                            if (dots.any { Color.red(it) + Color.green(it) + Color.blue(it) > 90 }) player = now
                        }
                    }
                    Thread.sleep(60)
                }
                val line = "long4k.mp4    opened $wait ms after it was chosen, with $had of the strip's pictures: the player's picture after $player ms, the whole strip after $strip ms"
                Log.i(TAG, line)
                if (strip < 0 || player < 0) told += line
                back()
                Thread.sleep(2_500)
            }
            org.junit.Assert.assertTrue(told.joinToString("\n"), told.isEmpty())
        }
    }

    /** A finger along the film's time: from a quarter of it to four fifths, and back to the middle, in three seconds. */
    private fun drag(name: String) {
        val r = time() ?: return say(listOf("$name: no time bar"))
        shot("region_drag_$name.jpg")
        val watch = HeldWatch().apply { start() }
        Thread.sleep(200)
        val t0 = SystemClock.elapsedRealtime()
        val t = SystemClock.uptimeMillis()
        var x = r.left + r.width * 0.25f
        send(MotionEvent.ACTION_DOWN, t, x, r.center.y)
        repeat(125) { x += r.width * 0.55f / 125; send(MotionEvent.ACTION_MOVE, t, x, r.center.y); Thread.sleep(12) }
        repeat(125) { x -= r.width * 0.30f / 125; send(MotionEvent.ACTION_MOVE, t, x, r.center.y); Thread.sleep(12) }
        send(MotionEvent.ACTION_UP, t, x, r.center.y)
        Thread.sleep(1_500)
        say(HeldWatch.told(String.format(Locale.US, "%-13s time dragged   ", name), watch.done(t0), t0))
    }

    /** What is seen as it opens: when the film's picture stands where it will stay, and the screen every now and then. */
    private fun look(name: String) {
        val button = button("منطقة الترجمة") ?: return say(listOf("$name: no button"))
        val t0 = press(button)
        val shots = ArrayList<Pair<Long, Bitmap>>()
        while (SystemClock.elapsedRealtime() - t0 < 9_000) {
            val at = SystemClock.elapsedRealtime() - t0
            val b = auto.takeScreenshot() ?: continue
            // (the emulator's screen is made smaller for the tests: the app has a corner of the picture)
            val d = act.window.decorView
            val whole = b.copy(Bitmap.Config.ARGB_8888, false)
            val c = if (whole.width > d.width) Bitmap.createBitmap(whole, 0, 0, d.width, minOf(d.height, whole.height)) else whole
            shots += at to Bitmap.createScaledBitmap(c, W, c.height * W / c.width, true).also { it.density = Bitmap.DENSITY_NONE }
            Thread.sleep(if (at < 2_500) 30 else 250)
        }
        val place = Rect()
        inst.runOnMainSync { texture(act.window.decorView)?.let { v -> val p = IntArray(2); v.getLocationOnScreen(p); place.set(p[0], p[1], p[0] + v.width, p[1] + v.height) } }
        val z = W.toFloat() / act.window.decorView.width
        val r = Rect((place.left * z).toInt() + 2, (place.top * z).toInt() + 2, (place.right * z).toInt() - 2, (place.bottom * z).toInt() - 2)
        if (r.width() < 20 || shots.isEmpty()) return say(listOf("$name: no picture's place $r"))
        fun far(a: Bitmap, b: Bitmap): Double {
            var s = 0L; var n = 0
            for (y in r.top until minOf(r.bottom, a.height) step 3) for (x in r.left until minOf(r.right, a.width) step 3) {
                val p = a.getPixel(x, y); val q = b.getPixel(x, y)
                s += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q)); n += 3
            }
            return s.toDouble() / maxOf(1, n)
        }
        val last = shots.last().second
        val seen = shots.firstOrNull { far(it.second, last) < 9 }?.first
        Log.i(TAG, String.format(Locale.US, "%-13s the film's picture stands in its place %d ms after the press (%d looks)", name, seen ?: -1, shots.size))
        val some = shots.filterIndexed { k, _ -> k < 11 } + shots.filter { it.first > 2_500 }.filterIndexed { k, _ -> k % 5 == 0 }.take(5)
        val sheet = Bitmap.createBitmap(some.size * (W + 6), last.height, Bitmap.Config.ARGB_8888).also { it.density = Bitmap.DENSITY_NONE }
        val c = Canvas(sheet)
        some.forEachIndexed { k, (_, b) -> c.drawBitmap(b, k * (W + 6f), 0f, null) }
        File(inst.targetContext.filesDir, "region_opens_$name.jpg").outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        Log.i(TAG, "    the sheet's pictures at " + some.joinToString { it.first.toString() })
        back()
        Thread.sleep(2_000)
    }

    private companion object { const val TAG = "HSREGION"; const val W = 200 }
}
