package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.LogLine
import com.abdulrahman.hardsubocr.job.Progress
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 3.0.55: what the app's movements cost the screen's thread on a real Android, in a build that is not for debugging
 * (.github/workflows/frames.yml): every frame of each movement as FrameMetrics tells it — input, animation (recomposition
 * is there), layout, drawing recorded. Touches are real ones, their places read from Compose itself: nothing here turns
 * accessibility on, whose own work would be counted. The figures go to the log under HSFRAMES; nothing is asserted.
 */
@RunWith(AndroidJUnit4::class)
class FramesOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private lateinit var act: ComponentActivity
    private var tab by mutableStateOf(Tab.EXTRACT)

    private fun main(run: () -> Unit) = inst.runOnMainSync(run)

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }

    /** Where [text] is on the screen: the lowest place that reads it. */
    private fun at(text: String): Pair<Float, Float>? {
        var p: Pair<Float, Float>? = null
        main {
            p = root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.filter { n ->
                n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(text) == true
            }?.map { it.boundsInWindow.center }?.maxByOrNull { it.y }?.let { it.x to it.y }
        }
        return p
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }

    private fun tap(text: String): Boolean {
        val (x, y) = at(text) ?: return false.also { Log.i(TAG, "not on the screen: $text") }
        val t = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, t, x, y); Thread.sleep(40); send(MotionEvent.ACTION_UP, t, x, y)
        return true
    }

    /** A finger's flick over the middle of the screen: up ([up]) or down. */
    private fun flick(up: Boolean) {
        val d = act.window.decorView
        val x = d.width / 2f
        val a = d.height * (if (up) 0.72f else 0.34f)
        val b = d.height * (if (up) 0.34f else 0.72f)
        val t = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, t, x, a)
        val n = 22
        for (k in 1..n) { send(MotionEvent.ACTION_MOVE, t, x, a + (b - a) * k / n); Thread.sleep(8) }
        send(MotionEvent.ACTION_UP, t, x, b)
    }

    /** A touch at the foot of the page: whatever is open over it shuts. */
    private fun flickBeside() {
        val d = act.window.decorView
        val t = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, t, d.width * 0.5f, d.height * 0.8f); Thread.sleep(40); send(MotionEvent.ACTION_UP, t, d.width * 0.5f, d.height * 0.8f)
    }

    private val frames = ConcurrentLinkedQueue<LongArray>()

    private fun measured(name: String, turns: Int, settle: Long, run: (Int) -> Unit) {
        frames.clear()
        repeat(turns) { k -> run(k); Thread.sleep(settle) }
        val l = frames.toList()
        val whole = l.map { it[4] / 1e6 }.sorted()
        for (f in l) { f[4] = 0; f[5] = 0; f[6] = 0 }
        val ui = l.map { it.sum() / 1e6 }.sorted()
        if (ui.isEmpty()) { Log.i(TAG, "$name: no frames"); return }
        fun q(p: Double) = ui[((ui.size - 1) * p).toInt()]
        val worst = l.maxBy { it.sum() }
        Log.i(TAG, String.format(Locale.US, "%-26s frames %4d | middle %5.1f  p90 %5.1f  p99 %5.1f  worst %5.1f (input %.1f anim %.1f layout %.1f draw %.1f) | over 8.3 ms %3d  over 16.7 ms %3d | each turn %6.1f ms, %4.1f frames, whole ones (drawing too) middle %5.1f p90 %5.1f",
            name, ui.size, q(0.5), q(0.9), q(0.99), ui.last(), worst[0] / 1e6, worst[1] / 1e6, worst[2] / 1e6, worst[3] / 1e6, ui.count { it > 8.3 }, ui.count { it > 16.7 }, ui.sum() / turns, ui.size.toDouble() / turns, whole[(whole.size - 1) / 2], whole[((whole.size - 1) * 0.9).toInt()]))
    }

    /** One movement alone, from the touch: when its first frame was on the screen, the longest the screen stood still, its frames. */
    private fun way(name: String, run: () -> Unit) {
        frames.clear()
        val t0 = SystemClock.uptimeMillis()
        run()
        Thread.sleep(1_400)
        val l = frames.toList()
        val ends = l.map { (it[5] + it[4]) / 1e6 - t0 }.sorted()
        if (ends.isEmpty()) { Log.i(TAG, "$name: no frames"); return }
        val gap = ends.zipWithNext { a, b -> b - a }.maxOrNull() ?: 0.0
        Log.i(TAG, String.format(Locale.US, "%-38s first on the screen after %4.0f ms, longest between two %4.0f ms, %3d frames | the first five, by the app %s, by the drawing thread %s",
            name, ends.first(), gap, l.size, l.take(5).joinToString(" ") { "%.0f".format(Locale.US, (it[0] + it[1] + it[2] + it[3]) / 1e6) }, l.take(5).joinToString(" ") { "%.0f".format(Locale.US, it[6] / 1e6) }))
    }

    private val talk = List(500) { k ->
        val s = 2_000L + k * 3_400L
        SubEntry(s, s + 1_600 + k % 7 * 150, if (k % 3 == 0) "- هل أنت بخير؟\n- نعم، أنا بخير" else "هذا سطر من الترجمة رقمه ${k + 1}")
    }

    private fun running(k: Int) = JobState.Running(
        Progress(
            title = "الحلقة 12", phase = "المرحلة 2 من 2 · قراءة النصوص بـ Google Lens", fraction = 0.4f + k / 900f,
            done = 300 + k, total = 996, ok = 290 + k, empty = 7, failed = 1, cached = 0, retries = 2,
            speed = 9.4, etaSec = 72.0, unitIndex = 0, unitCount = 1, decodeFraction = 1f,
            log = List(120) { n -> LogLine(10_000L + k - n, "✓ 0_12_04_310__0_12_06_120  ←  هذا سطر من الترجمة رقمه ${k - n}") },
            elapsedSec = 60.0 + k / 5.0, frames = 64410, framesPerSec = 238.0, subtitlesFound = 996, stage = 2
        )
    )

    /** The first touches after a start, for the system's own trace of what the drawing thread does (tools/hunt.sh). */
    @Test fun firstTouches() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("first") == "1")
        ActivityScenario.launch(ComponentActivity::class.java).use {
            lateinit var vm: MainViewModel
            InFront.put(TAG, auto) { a ->
                act = a
                a.enableEdgeToEdge()
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.setBackgroundCardForTest(true)
                a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
            }
            Ahead.isDone(TAG)
            fun mark(t: String) = main { android.os.Trace.beginSection("HSMARK $t"); android.os.Trace.endSection() }
            for (n in 1..2) for (t in listOf(Tab.SETTINGS, Tab.PROCESS, Tab.EDITOR, Tab.EXTRACT)) { mark("time $n: $t"); main { tab = t }; Thread.sleep(1_500) }
            main { tab = Tab.SETTINGS }; Thread.sleep(1_500)
            for (n in 1..2) for (p in listOf("المظهر", "الفيديو")) { mark("time $n: ${if (p == "المظهر") "appearance" else "video"}"); tap(p); Thread.sleep(1_500); mark("back"); tap("رجوع"); Thread.sleep(1_200) }
            mark("time 1: flick"); flick(true); Thread.sleep(1_500); mark("time 1: flick down"); flick(false); Thread.sleep(1_500)
            mark("time 2: flick"); flick(true); Thread.sleep(1_500); mark("time 2: flick down"); flick(false); Thread.sleep(1_500)
            mark("end")
        }
    }

    /** 3.0.56: the engine's card opened by a hand that did not wait: a moment after the app is on the screen. */
    @Test fun theEngineCardAtOnce() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("frames") == "1")
        for (after in longArrayOf(600, 1_500, 3_000)) ActivityScenario.launch(ComponentActivity::class.java).use {
            InFront.put(TAG, auto) { act = it }
            frames.clear()
            val thread = HandlerThread("frames").apply { start() }
            val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
                frames += longArrayOf(
                    m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION), m.getMetric(FrameMetrics.ANIMATION_DURATION),
                    m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION), m.getMetric(FrameMetrics.DRAW_DURATION), m.getMetric(FrameMetrics.TOTAL_DURATION),
                    m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)
                )
            }
            main {
                act.enableEdgeToEdge()
                val vm = ViewModelProvider(act)[MainViewModel::class.java]
                tab = Tab.EXTRACT
                act.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
                act.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
            }
            val t = SystemClock.uptimeMillis()
            while (at("محرك القراءة") == null && SystemClock.uptimeMillis() - t < 30_000) Thread.sleep(20)
            // the app's first picture is on the screen (this machine takes seconds for it): a hand comes after that
            while (frames.size < 2 && SystemClock.uptimeMillis() - t < 60_000) Thread.sleep(10)
            Log.i(TAG, "the first picture ${SystemClock.uptimeMillis() - t} ms after the start")
            Thread.sleep(after)
            way("$after ms after the start: the engine card") { tap("محرك القراءة") }
            way("    and closed") { tap("محرك القراءة") }
            main { act.window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
        }
    }

    @Test fun everyMovement() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("frames") == "1")
        ActivityScenario.launch(ComponentActivity::class.java).use {
            lateinit var vm: MainViewModel
            InFront.put(TAG, auto) { a ->
                act = a
                a.enableEdgeToEdge()
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.setBackgroundCardForTest(true)
                a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
            }
            Thread.sleep(5_000)
            val thread = HandlerThread("frames").apply { start() }
            val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
                frames += longArrayOf(
                    m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION), m.getMetric(FrameMetrics.ANIMATION_DURATION),
                    m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION), m.getMetric(FrameMetrics.DRAW_DURATION), m.getMetric(FrameMetrics.TOTAL_DURATION),
                    m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)
                )
            }
            main { act.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
            fun go(name: String, turns: Int, settle: Long = 650, run: (Int) -> Unit) = measured(name, turns, settle, run)

            // each tab, and each page of the settings, for the first time and then again
            Ahead.isDone(TAG)
            // 3.0.56: each card of the extraction page, before anything else has been touched, and then again
            for (n in 1..3) for (c in listOf("محرك القراءة" to "engine", "المصدر" to "source", "مكان حفظ الترجمات" to "place")) way("time $n: the ${c.second} card") { tap(c.first) }
            for (n in 1..2) for (t in listOf(Tab.SETTINGS, Tab.PROCESS, Tab.EDITOR, Tab.EXTRACT)) way("time $n: $t") { main { tab = t } }
            main { tab = Tab.SETTINGS }; Thread.sleep(1_500)
            for (n in 1..2) for (p in listOf("المظهر", "القراءة والأداء", "الفيديو", "دمج المقاطع", "ملف الترجمة")) { way("time $n: $p") { tap(p) }; tap("رجوع"); Thread.sleep(1_200) }
            main { tab = Tab.EXTRACT }; Thread.sleep(1_200)
            // the first time each thing is shown, as after an update
            go("first: settings", 1, 1_200) { main { tab = Tab.SETTINGS } }
            go("first: process", 1, 1_200) { main { tab = Tab.PROCESS } }
            go("first: editor", 1, 1_200) { main { tab = Tab.EDITOR } }
            main { vm.editor.previewForTest("الحلقة 12", talk, emptyList(), null) }
            Thread.sleep(1_500)

            go("tabs: editor <-> extract", 16) { k -> main { tab = if (k % 2 == 0) Tab.EXTRACT else Tab.EDITOR } }
            go("tabs: settings <-> extract", 16) { k -> main { tab = if (k % 2 == 0) Tab.SETTINGS else Tab.EXTRACT } }
            go("tabs: process <-> extract", 16) { k -> main { tab = if (k % 2 == 0) Tab.PROCESS else Tab.EXTRACT } }
            main { tab = Tab.SETTINGS }; Thread.sleep(900)
            go("a settings page", 12, 750) { k -> if (k % 2 == 0) tap("الفيديو") else tap("رجوع") }
            go("settings flicked", 8, 900) { k -> flick(k % 2 == 0) }
            main { tab = Tab.EXTRACT }; Thread.sleep(900)
            go("extraction card", 12, 700) { tap("محرك القراءة") }
            // (with its cards closed the page is shorter than the screen, and nothing moves)
            if (at("Cloud Vision API") == null) { tap("محرك القراءة"); Thread.sleep(1_500) }
            Log.i(TAG, "the card is open: ${at("Cloud Vision API") != null}")
            go("extraction flicked", 8, 900) { k -> flick(k % 2 == 0) }
            main { tab = Tab.EDITOR }; Thread.sleep(900)
            go("editor list flicked", 10, 1_100) { k -> flick(k % 4 < 2) }
            go("a line opened and closed", 12, 700) { k -> main { vm.editor.selected = if (k % 2 == 0) 3 + k else null } }
            main { vm.editor.selected = null }; Thread.sleep(700)
            main { vm.editor.selected = 5 }; Thread.sleep(900)
            go("from line to line", 12, 700) { tap("السطر التالي") }
            main { vm.editor.selected = null }; Thread.sleep(700)
            go("the tools", 12, 1_200) { k -> if (k % 2 == 0) tap("الأدوات") else flickBeside() }
            Thread.sleep(600)
            go("the sync page", 10, 900) { k -> if (k % 2 == 0) main { vm.syncOnOpen = true } else tap("رجوع") }
            Thread.sleep(600)
            main { tab = Tab.PROCESS; JobManager.preview(running(0)) }; Thread.sleep(1_200)
            go("a job's progress, 5 a second", 40, 200) { k -> main { JobManager.preview(running(k + 1)) } }
            main { JobManager.preview(JobState.Idle) }
            main { act.window.removeOnFrameMetricsAvailableListener(listener) }
            thread.quitSafely()
            // what ran is written down by the system now, for the app's baseline profile
            android.os.Process.sendSignal(android.os.Process.myPid(), android.os.Process.SIGNAL_USR1)
            Thread.sleep(6_000)
        }
    }

    private companion object { const val TAG = "HSFRAMES" }
}
