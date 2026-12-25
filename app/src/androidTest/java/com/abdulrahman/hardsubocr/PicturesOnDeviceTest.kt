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
import com.abdulrahman.hardsubocr.data.SourceMode
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.55: the app itself photographed on a real Android at a phone's full size, the phone's own bars on it: the region screen
 * with a film in it, at rest and frame by frame under a finger, and the settings scrolled, upright and on their side. For a
 * person to look at (.github/workflows/frames.yml, "[region]"); it runs on 3.0.54 too. Nothing is asserted.
 */
@RunWith(AndroidJUnit4::class)
class PicturesOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private val act: ComponentActivity get() {
        var a: ComponentActivity? = null
        inst.runOnMainSync { a = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? ComponentActivity }
        return a!!
    }

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun <T> node(of: (SemanticsNode) -> Boolean, take: (SemanticsNode) -> T): T? {
        val a = act
        var r: T? = null
        inst.runOnMainSync { r = root(a.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull(of)?.let(take) }
        return r
    }
    private fun says(n: SemanticsNode, t: String) = n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(t) == true
    private fun press(t: String): Boolean {
        val a = node({ says(it, t) && it.config.getOrNull(SemanticsActions.OnClick) != null }) { it.config.getOrNull(SemanticsActions.OnClick)?.action }
        if (a == null) { Log.i("HSREGION", "not there: $t"); return false }
        inst.runOnMainSync { a() }
        return true
    }

    /** To a tab, known by a word on it: where the bar is folded, the first touch only opens it. */
    private fun tab(t: String, has: String) {
        repeat(3) { if (node({ says(it, has) }) { true } != true) { press(t); Thread.sleep(2_500) } }
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }
    /** The page pulled up by [part] of the screen's height, slowly: it stays where it was let go. */
    private fun pull(part: Float, at: Float = 0.5f) {
        val m = act.resources.displayMetrics
        val h = act.window.decorView.height.toFloat(); val x = act.window.decorView.width * at
        val t = SystemClock.uptimeMillis(); val a = h * 0.8f; val b = a - h * part
        send(MotionEvent.ACTION_DOWN, t, x, a)
        for (k in 1..60) { send(MotionEvent.ACTION_MOVE, t, x, a + (b - a) * k / 60); Thread.sleep(12) }
        Thread.sleep(400); send(MotionEvent.ACTION_UP, t, x, b)
        Thread.sleep(2_000); m.density
    }

    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, "region_pic_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    private fun turn(way: Int) { val a = act; inst.runOnMainSync { a.requestedOrientation = way }; Thread.sleep(9_000) }

    @Test fun pictures() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("pictures") == "1")
        val film = File(inst.targetContext.filesDir, "clip_subs.mp4")
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(3_000)
            val a = act
            inst.runOnMainSync {
                val vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true); vm.chooseSource(SourceMode.VIDEO)
                vm.useVideoForTest(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            Thread.sleep(4_000)
            inst.runOnMainSync { ViewModelProvider(a)[MainViewModel::class.java].loadPreview(9_000_000) }
            Thread.sleep(7_000)
            for (side in listOf("", "_side")) {
                if (side.isNotEmpty()) turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                shot("extract$side")
                pull(0.4f, 0.75f); shot("extract_scrolled$side")
                tab("الإعدادات", "المظهر"); shot("settings$side")
                pull(0.4f, 0.75f); shot("settings_scrolled$side")
                if (press("الفيديو")) { Thread.sleep(2_500); shot("settings_page$side"); pull(0.3f, 0.35f); shot("settings_page_scrolled$side"); press("رجوع"); Thread.sleep(1_500) }
                tab("الاستخراج", "المصدر")
                if (press("منطقة الترجمة") || press("المصدر") && run { Thread.sleep(2_000); press("منطقة الترجمة") }) {
                    Thread.sleep(11_000); shot("region$side")
                    val strip = node({ says(it, "الوقت في الفيديو") && it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null }) { it.boundsInWindow } ?: Rect.Zero
                    if (strip.width > 100) {
                        val t = SystemClock.uptimeMillis()
                        var x = strip.left + strip.width * 9f / 40f
                        send(MotionEvent.ACTION_DOWN, t, x, strip.center.y)
                        Thread.sleep(6_000)
                        repeat(80) { x += strip.width * 0.22f / 80; send(MotionEvent.ACTION_MOVE, t, x, strip.center.y); Thread.sleep(14) }
                        Thread.sleep(4_000); shot("region_fine$side")
                        send(MotionEvent.ACTION_UP, t, x, strip.center.y); Thread.sleep(6_000)
                    } else { pull(0.5f, 0.3f); shot("region_time$side") }
                    press("رجوع"); Thread.sleep(3_000)
                }
            }
        }
    }
}
