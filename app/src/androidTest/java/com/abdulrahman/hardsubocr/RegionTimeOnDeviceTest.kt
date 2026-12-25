package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.RoiScreen
import com.abdulrahman.hardsubocr.ui.TimeHand
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import com.abdulrahman.hardsubocr.video.FramePreview
import com.abdulrahman.hardsubocr.video.FrameReel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.55: the frames about a moment (video/FrameReel.kt) and the hand on the region screen's time, on a real Android with its
 * decoders: no frame missing, each with its own picture, and the player standing on the very frame the finger left.
 */
@RunWith(AndroidJUnit4::class)
class RegionTimeOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private val files get() = inst.targetContext.filesDir

    private fun grey(b: Bitmap, w: Int = 96, h: Int = 54): IntArray {
        val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), w * 2, h * 2, true).let { Bitmap.createScaledBitmap(it, w, h, true) }
        val p = IntArray(w * h).also { s.getPixels(it, 0, w, 0, 0, w, h) }
        return IntArray(p.size) { (((p[it] shr 16) and 255) * 299 + ((p[it] shr 8) and 255) * 587 + (p[it] and 255) * 114) / 1000 }
    }
    private fun colours(b: Bitmap): FloatArray {
        val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 32, 18, true)
        val f = FloatArray(3)
        for (y in 0 until 18) for (x in 0 until 32) { val p = s.getPixel(x, y); f[0] += (p shr 16 and 255) / 576f; f[1] += (p shr 8 and 255) / 576f; f[2] += (p and 255) / 576f }
        return f
    }
    private fun far(a: IntArray, b: IntArray): Double = a.indices.sumOf { abs(a[it] - b[it]) }.toDouble() / a.size

    @Test fun no_frame_missing_and_each_its_own() {
        for (name in listOf("clip_subs.mp4", "clip_late.mp4", "clip_open.mkv", "clip_uneven.mp4")) {
            val film = File(files, name)
            val told = File(files, "$name.times")
            if (!film.exists() || !told.exists()) { Log.i(TAG, "no $name"); continue }
            // what ffprobe says of the file: every frame's time, as players show it
            val times = told.readLines().mapNotNull { it.trim().trimEnd(',').toDoubleOrNull() }.map { Math.round(it * 1e6) }.filter { it >= 0 }.sorted()
            val reel = FrameReel(inst.targetContext, Uri.fromFile(film), 260, 480)
            try {
                val end = times.last()
                var worst = 0.0
                var alike = 0
                for (at in listOf(end / 2, end / 2 + 700_000, 300_000L, end - 200_000)) {
                    val from = (at - 1_300_000).coerceAtLeast(0)
                    val to = at + 1_300_000
                    val want = times.filter { it in from + 2_000..to - 2_000 }
                    val t0 = SystemClock.elapsedRealtime()
                    var first = -1L
                    inst.runOnMainSync { reel.want(at, from, to) }
                    while (SystemClock.elapsedRealtime() - t0 < 60_000) {
                        if (first < 0 && reel.at(at + 1_000) != null) first = SystemClock.elapsedRealtime() - t0
                        val have = reel.shots.map { it.us }
                        if (want.all { w -> have.any { abs(it - w) <= 1_500 } }) break
                        assertEquals("$name", null, reel.failed)
                        Thread.sleep(5)
                    }
                    val all = SystemClock.elapsedRealtime() - t0
                    val have = reel.shots
                    val missing = want.filter { w -> have.none { abs(it.us - w) <= 1_500 } }
                    assertEquals("$name at $at: missing", emptyList<Long>(), missing)
                    val more = have.filter { h -> h.us in from + 2_000..to - 2_000 && times.none { abs(it - h.us) <= 1_500 } }.map { it.us }
                    assertEquals("$name at $at: frames the file does not have", emptyList<Long>(), more)
                    assertEquals("in order", have.map { it.us }.sorted(), have.map { it.us })
                    // each picture is the one the app's own reader gives for that time, not its neighbour's
                    for (k in have.indices.filter { it % 11 == 5 && it + 1 < have.size && have[it].us in from..to }) {
                        val g = grey(FramePreview.grab(inst.targetContext, Uri.fromFile(film), have[k].us)!!)
                        val d = (k - 1..k + 1).map { far(g, grey(have[it].picture.asAndroidBitmap())) }
                        worst = maxOf(worst, d[1])
                        if (abs(d[0] - d[1]) < 0.12 && abs(d[2] - d[1]) < 0.12) alike++
                        else assertTrue("$name: the frame at ${have[k].us} has another's picture: $d", d[1] <= d[0] + 0.05 && d[1] <= d[2] + 0.05)
                    }
                    Log.i(TAG, String.format(Locale.US, "%-15s at %6.2f s: the frame itself after %4d ms, all %3d after %4d ms", name, at / 1e6, first, want.size, all))
                }
                Log.i(TAG, String.format(Locale.US, "%-15s %d frames decoded in %d ms: %.0f a second; its pictures differ from the reader's by %.1f of 255 at most (%d stood still)", name, reel.decoded, reel.busy / 1_000_000, reel.decoded * 1e9 / reel.busy, worst, alike))
            } finally {
                inst.runOnMainSync { reel.close() }
            }
        }
    }

    // ------------------------------------------------------------------ a finger on the screen

    private lateinit var act: ComponentActivity
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun texture(v: View): TextureView? = v as? TextureView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { texture(g.getChildAt(it)) } }

    private fun strip(): androidx.compose.ui.geometry.Rect {
        var r = androidx.compose.ui.geometry.Rect.Zero
        inst.runOnMainSync {
            root(act.window.decorView)!!.semanticsOwner.getAllSemanticsNodes(true).firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("الوقت في الفيديو") == true }?.let { r = it.boundsInWindow }
        }
        return r
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }

    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> File(files, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    /** What is under the playhead at every frame of the screen. */
    private class Seen(val ms: Long, val now: Long, val shown: Long, val here: Boolean, val fine: Boolean)

    @Test fun the_finger_goes_frame_by_frame_and_the_player_stands_where_it_left() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("region") == "1")
        for (name in listOf("clip_subs.mp4", "long4k.mp4")) {
            val film = File(files, name)
            if (!film.exists()) { Log.i(TAG, "no $name"); continue }
            ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
                lateinit var vm: MainViewModel
                sc.onActivity { a ->
                    act = a
                    a.enableEdgeToEdge()
                    vm = ViewModelProvider(a)[MainViewModel::class.java]
                    vm.useVideoForTest(Uri.fromFile(film), name)
                    a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { RoiScreen(vm, onBack = {}) } } }
                }
                val t0 = SystemClock.elapsedRealtime()
                while (vm.preview == null && SystemClock.elapsedRealtime() - t0 < 40_000) Thread.sleep(50)
                Thread.sleep(6_000)
                shot("region_time_rest_$name.png")
                val hand: TimeHand = vm.handForTest!!
                val r = strip()
                assertTrue("the strip is on the screen: $r", r.width > 100)
                val seen = ArrayList<Seen>()
                var on = true
                inst.runOnMainSync {
                    Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                        override fun doFrame(t: Long) {
                            seen += Seen(SystemClock.uptimeMillis(), hand.now, hand.shown, hand.frames?.at(hand.now + 1_000) != null, hand.fine)
                            if (on) Choreographer.getInstance().postFrameCallback(this)
                        }
                    })
                }
                fun mark() = SystemClock.uptimeMillis()
                val watch = HeldWatch().apply { start() }
                val since = SystemClock.elapsedRealtime()
                // held still on the playhead; the strip opens; on slowly by 40 %, back by 25 %
                val y = r.center.y
                var x = r.left + r.width * (hand.now.toFloat() / hand.length)
                val down = mark()
                send(MotionEvent.ACTION_DOWN, down, x, y)
                Thread.sleep(1_500)
                shot("region_time_open_$name.png")
                val go = mark()
                repeat(120) { x += r.width * 0.40f / 120; send(MotionEvent.ACTION_MOVE, down, x, y); Thread.sleep(12) }
                val turn = mark()
                shot("region_time_moved_$name.png")
                repeat(75) { x -= r.width * 0.25f / 75; send(MotionEvent.ACTION_MOVE, down, x, y); Thread.sleep(12) }
                val stop = mark()
                // every word of the finger has come to the hand
                var stood = -1L
                do { stood = hand.shown; Thread.sleep(1_800) } while (hand.shown != stood)
                send(MotionEvent.ACTION_UP, down, x, y)
                val up = mark()
                val p = SystemClock.elapsedRealtime()
                while ((hand.busy || hand.covering) && SystemClock.elapsedRealtime() - p < 30_000) Thread.sleep(10)
                val settled = SystemClock.elapsedRealtime() - p
                HeldWatch.told("$name the finger's time", watch.done(since), since).forEach { Log.i(TAG, it) }
                Thread.sleep(500)
                on = false
                Thread.sleep(100)
                val moving = seen.filter { it.ms in go..stop }
                val order = moving.map { it.shown }.fold(ArrayList<Long>()) { l, v -> if (l.lastOrNull() != v) l += v; l }
                val step = hand.frame
                val jumps = order.zipWithNext().count { (a, b) -> abs(a - b) > step * 3 / 2 }
                Log.i(TAG, String.format(Locale.US, "%-14s opened %d ms after the touch | moving: %d frames of the screen, the film's frame was there in %d of them; %d frames of the film passed, %d times by more than one | let go: the player on it after %d ms",
                    name, (seen.firstOrNull { it.fine && it.ms >= down }?.ms ?: 0) - down, moving.size, moving.count { it.here }, order.size, jumps, settled))
                assertTrue("the finger reached the strip (a window of the emulator's over the app?)", seen.any { it.fine } && order.size > 5)
                // the player's own picture is that very frame
                var own: Bitmap? = null
                inst.runOnMainSync { own = texture(act.window.decorView)?.getBitmap(480, 270) }
                val l = hand.frames!!.shots
                val k = l.indexOfFirst { abs(it.us - stood) < 1_500 }
                assertTrue("the frame let go on is there still", k > 0 && k + 1 < l.size)
                assertTrue("the clock stands on it: ${hand.shown} for $stood", abs(hand.shown - stood) <= step / 2)
                val o = own
                if (o != null) {
                    val g = grey(o)
                    val d = (k - 1..k + 1).map { far(g, grey(l[it].picture.asAndroidBitmap())) }
                    val ca = colours(o); val cb = colours(l[k].picture.asAndroidBitmap())
                    Log.i(TAG, String.format(Locale.US, "%-14s the player's picture from the reel's: %.2f of 255 (the frame before %.2f, after %.2f); mean colours %.0f %.0f %.0f and %.0f %.0f %.0f", name, d[1], d[0], d[2], ca[0], ca[1], ca[2], cb[0], cb[1], cb[2]))
                    assertTrue("$name: the player's colours are not the reel's", (0..2).all { abs(ca[it] - cb[it]) < 3 })
                    if (abs(d[0] - d[1]) > 0.15 || abs(d[2] - d[1]) > 0.15) assertTrue("$name: the player shows another frame: $d", d[1] <= d[0] && d[1] <= d[2])
                    File(files, "region_time_player_$name.png").outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    File(files, "region_time_reel_$name.png").outputStream().use { l[k].picture.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                shot("region_time_after_$name.png")
            }
            Thread.sleep(1_000)
        }
    }

    private companion object { const val TAG = "HSREGION" }
}
