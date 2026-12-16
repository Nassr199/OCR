package com.abdulrahman.hardsubocr

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.RoiScreen
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.29: the app's screens on a real Android (the CI emulator: its GPU draws the liquid glass, mpv
 * plays a real clip — Big Buck Bunny, Blender Foundation, CC BY 3.0). Pictures for a person to look at:
 * the home under the glass bar; the editor with the video, the subtitle on it, then moved up by a
 * finger and made larger with two; the whole screen; a phone on its side; the region screen on mpv.
 * Touches are real input events, through the same path a finger's take.
 */
@RunWith(AndroidJUnit4::class)
class UiOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val report = StringBuilder()

    // the clip may be a short one (10 s): the lines fit in its first ten seconds
    private val entries = listOf(
        SubEntry(300, 2_400, "كم أصبحت جميلة يا فتاة"),
        SubEntry(2_600, 4_600, "- هل أنت بخير؟\n- نعم، أنا بخير."),
        SubEntry(4_800, 7_200, "أول من يجد جوزة قطن تفتحت"),
        SubEntry(7_400, 9_600, "سيربح مصروفه")
    )

    private fun shot(name: String) {
        Thread.sleep(400)
        var b: Bitmap? = inst.uiAutomation.takeScreenshot()
        if (b == null) {
            Thread.sleep(700)
            b = inst.uiAutomation.takeScreenshot()
        }
        if (b != null) File(inst.targetContext.filesDir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        report.append("shot ").append(name).append(": ").append(b != null).append('\n')
        File(inst.targetContext.filesDir, "ui_result.txt").writeText(report.toString())
    }

    /**
     * 3.0.33: what the screen's thread spent on each frame while [block] runs and a moment after —
     * input, animation (recomposition is there), layout and the recording of the drawing — as Android
     * reports it per frame (FrameMetrics): the work of the app itself, whatever the emulator's slow GPU.
     */
    private fun uiFrames(label: String, block: () -> Unit) {
        val frames = java.util.concurrent.ConcurrentLinkedQueue<LongArray>()
        val worker = android.os.HandlerThread("frames").apply { start() }
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, m, _ ->
            frames += longArrayOf(
                m.getMetric(android.view.FrameMetrics.INPUT_HANDLING_DURATION),
                m.getMetric(android.view.FrameMetrics.ANIMATION_DURATION),
                m.getMetric(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION),
                m.getMetric(android.view.FrameMetrics.DRAW_DURATION)
            )
        }
        val a = current() ?: return
        inst.runOnMainSync { a.window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(worker.looper)) }
        block()
        Thread.sleep(1500)
        inst.runOnMainSync { runCatching { a.window.removeOnFrameMetricsAvailableListener(listener) } }
        worker.quitSafely()
        val list = frames.toList()
        fun ms(n: Long) = String.format(java.util.Locale.US, "%.1f", n / 1e6)
        val ui = list.map { it.sum() }
        val worst = list.maxByOrNull { it.sum() }
        note(
            "ui frames $label: ${list.size} frames, over 8 ms ${ui.count { it > 8_000_000 }}, worst " +
                (worst?.let { "${ms(it.sum())} ms (input ${ms(it[0])}, anim ${ms(it[1])}, layout ${ms(it[2])}, draw ${ms(it[3])})" } ?: "-") +
                ", all ${ms(ui.sum())} ms"
        )
    }

    /** `dumpsys gfxinfo` of the app ([arg]: "reset" to count anew, "" to read). */
    private fun gfx(arg: String): String {
        val pfd = inst.uiAutomation.executeShellCommand("dumpsys gfxinfo ${inst.targetContext.packageName} $arg".trim())
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            var r = false
            inst.runOnMainSync { r = ok() }
            if (r) return true
            Thread.sleep(150)
        }
        return false
    }

    private fun findTexture(v: View): TextureView? {
        if (v is TextureView) return v
        if (v is ViewGroup) for (k in 0 until v.childCount) findTexture(v.getChildAt(k))?.let { return it }
        return null
    }

    /**
     * The activity on screen now. Not ActivityScenario.onActivity after the start: it waits for the main
     * thread to be idle first, and a screen with a video on it need not ever be.
     */
    /**
     * 3.0.45: the activity made anew after a change of the screen's density (the test's activity is recreated; the
     * app's own is not): waits for one other than [before] to be resumed — on the emulator a new activity can take
     * more than the few seconds this test slept, and content set on the old one left the new one blank.
     */
    private fun awaitNew(before: ComponentActivity?, ms: Long = 20_000): ComponentActivity? {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            val a = current()
            if (a != null && a !== before) return a
            Thread.sleep(300)
        }
        note("no new activity in $ms ms")
        return current()
    }

    private fun current(): ComponentActivity? {
        var a: ComponentActivity? = null
        inst.runOnMainSync {
            a = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull() as? ComponentActivity
        }
        return a
    }

    /** Where the video is on the screen: left, top, width, height (px). */
    private fun videoRect(): IntArray? {
        var r: IntArray? = null
        inst.runOnMainSync {
            val act = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull() ?: return@runOnMainSync
            val tv = findTexture(act.window.decorView) ?: return@runOnMainSync
            val loc = IntArray(2)
            tv.getLocationOnScreen(loc)
            r = intArrayOf(loc[0], loc[1], tv.width, tv.height)
        }
        return r
    }

    /** How many times the window drew in [ms] with nothing to do: a still screen should not keep drawing. */
    private fun drawsWhileStill(label: String, ms: Long = 3000) {
        val a = current() ?: return
        var n = 0
        val l = android.view.ViewTreeObserver.OnDrawListener { n++ }
        val f0 = com.abdulrahman.hardsubocr.ui.GlassDebug.springFrames
        val g0 = com.abdulrahman.hardsubocr.ui.GlassDebug.glassDraws
        val e0 = com.abdulrahman.hardsubocr.ui.GlassDebug.effectsMade
        inst.runOnMainSync { a.window.decorView.viewTreeObserver.addOnDrawListener(l) }
        Thread.sleep(ms)
        inst.runOnMainSync { a.window.decorView.viewTreeObserver.removeOnDrawListener(l) }
        note("draws while still ($label, ${ms} ms): $n; glass spring frames ${com.abdulrahman.hardsubocr.ui.GlassDebug.springFrames - f0}, glass drawn ${com.abdulrahman.hardsubocr.ui.GlassDebug.glassDraws - g0}, effects made ${com.abdulrahman.hardsubocr.ui.GlassDebug.effectsMade - e0}")
    }

    /** Frames the app has drawn so far, all its windows (a dialog's too), as `dumpsys gfxinfo` counts them. */
    private fun framesDrawn(): Long {
        val pfd = inst.uiAutomation.executeShellCommand("dumpsys gfxinfo ${inst.targetContext.packageName}")
        val text = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
        return Regex("Total frames rendered: (\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: -1
    }

    private fun note(s: String) {
        report.append(s).append('\n')
        File(inst.targetContext.filesDir, "ui_result.txt").writeText(report.toString())
    }

    private fun touch(action: Int, down: Long, pts: List<Pair<Float, Float>>): MotionEvent {
        val props = Array(pts.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(pts.size) { i -> MotionEvent.PointerCoords().apply { x = pts[i].first; y = pts[i].second; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, pts.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    /**
     * Injected as a finger's events are (not sendPointerSync: it waits for the main thread to be idle,
     * which a screen with a running animation or a video never is).
     */
    private fun send(e: MotionEvent) { inst.uiAutomation.injectInputEvent(e, true); e.recycle() }

    private var lastTapRect = ""

    /** A quick tap (down, up 40 ms later) at the middle of the lowest text on screen that reads [label] (the bar's). */
    private fun tapText(label: String): Boolean {
        val r = android.graphics.Rect()
        // Compose answers no search by text: walk its tree
        val nodes = ArrayList<android.view.accessibility.AccessibilityNodeInfo>()
        val seen = ArrayList<String>()
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60) return
            n.text?.toString()?.let { if (seen.size < 60) seen += it }
            if (n.text?.toString() == label || n.contentDescription?.toString() == label) nodes += n
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(inst.uiAutomation.rootInActiveWindow, 0)
        val node = nodes.maxByOrNull { n -> n.getBoundsInScreen(r); r.centerY() }
            ?: return false.also { lastTapRect = ""; note("no «$label» among: ${seen.joinToString(" | ")}") }
        node.getBoundsInScreen(r)
        lastTapRect = "[${r.left},${r.top}-${r.right},${r.bottom}]"
        val p = r.exactCenterX() to r.exactCenterY()
        val down = SystemClock.uptimeMillis()
        send(touch(MotionEvent.ACTION_DOWN, down, listOf(p)))
        Thread.sleep(40)
        send(touch(MotionEvent.ACTION_UP, down, listOf(p)))
        return true
    }

    /** Whether some text on screen reads [label]. */
    private fun hasText(label: String): Boolean {
        var found = false
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60 || found) return
            if (n.text?.toString() == label || n.contentDescription?.toString() == label) found = true
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(inst.uiAutomation.rootInActiveWindow, 0)
        return found
    }

    /** 3.0.39: waits (up to [ms]) for text reading [label] to come on screen (a sheet slides in at its own pace). */
    private fun waitText(label: String, ms: Long = 12_000): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            if (hasText(label)) return true
            Thread.sleep(300)
        }
        note("«$label» did not come in $ms ms")
        return false
    }

    /** One finger from [from] to [to] in [steps] moves. */
    private fun drag(from: Pair<Float, Float>, to: Pair<Float, Float>, steps: Int = 24) {
        val down = SystemClock.uptimeMillis()
        send(touch(MotionEvent.ACTION_DOWN, down, listOf(from)))
        for (k in 1..steps) {
            val f = k / steps.toFloat()
            send(touch(MotionEvent.ACTION_MOVE, down, listOf(from.first + (to.first - from.first) * f to from.second + (to.second - from.second) * f)))
            Thread.sleep(12)
        }
        send(touch(MotionEvent.ACTION_UP, down, listOf(to)))
    }

    /** Two fingers about ([cx], [cy]) from [d0] apart to [d1] apart, side by side. */
    private fun pinch(cx: Float, cy: Float, d0: Float, d1: Float, steps: Int = 24) {
        val down = SystemClock.uptimeMillis()
        fun pts(d: Float) = listOf(cx - d / 2 to cy, cx + d / 2 to cy)
        send(touch(MotionEvent.ACTION_DOWN, down, pts(d0).take(1)))
        send(touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), down, pts(d0)))
        for (k in 1..steps) {
            send(touch(MotionEvent.ACTION_MOVE, down, pts(d0 + (d1 - d0) * k / steps)))
            Thread.sleep(12)
        }
        send(touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), down, pts(d1)))
        send(touch(MotionEvent.ACTION_UP, down, pts(d1).take(1)))
    }

    @Test
    fun screens() {
        val ctx = inst.targetContext
        val clip = File(ctx.filesDir, "clip.mp4")
        assertTrue("no clip pushed", clip.exists())
        var tab by mutableStateOf(Tab.EXTRACT)
        var roi by mutableStateOf(false)
        // 3.0.45: the guided setup over the shell, at this step (-1: closed)
        var setup by mutableStateOf(-1)
        var vm: MainViewModel? = null
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        val show: (ComponentActivity) -> Unit = { act ->
            val model = ViewModelProvider(act)[MainViewModel::class.java]
            vm = model
            // 3.0.45: edge to edge, as MainActivity draws (the bars over the app, not black bands beside it)
            act.enableEdgeToEdge()
            act.setContent {
                // 3.0.45: the window at the screen's full rate, as MainActivity asks for it
                com.abdulrahman.hardsubocr.ui.ScreenRateEffect()
                AppTheme {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (roi) RoiScreen(model, onBack = {})
                        else Shell(model, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {})
                        if (setup >= 0) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            com.abdulrahman.hardsubocr.ui.SetupFlow(model, onClose = { setup = -1 }, startStep = setup)
                        }
                    }
                }
            }
        }
        try {
            scenario.onActivity(show)
            note("shown")
            Thread.sleep(6000)
            shot("dev_1_home")
            drawsWhileStill("home")
            // 3.0.39: the same with each part of the glass taken away, to see which keeps the screen drawing
            for ((label, set) in listOf<Pair<String, (Boolean) -> Unit>>(
                "no glass" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = b },
                "no tabs" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noTabs = b },
                "no button" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noAction = b }
            )) {
                inst.runOnMainSync { set(true) }
                Thread.sleep(2500)
                drawsWhileStill("home, $label")
                inst.runOnMainSync { set(false) }
                Thread.sleep(1500)
            }
            drawsWhileStill("home again")
            // 3.0.30: quick taps on the bar's tabs choose them (3.0.29 moved only with a swipe)
            for ((label, want) in listOf("المعالجة" to Tab.PROCESS, "الإعدادات" to Tab.SETTINGS, "الاستخراج" to Tab.EXTRACT)) {
                val found = tapText(label)
                Thread.sleep(1500)
                var now: Tab? = null
                inst.runOnMainSync { now = tab }
                note("tap $label: found=$found tab=$now ok=${now == want} at=$lastTapRect")
            }
            // 3.0.30: Vision with no key: the step card's button opens the key dialog; nothing redraws under it
            inst.runOnMainSync { vm!!.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.VISION) }
            Thread.sleep(1500)
            val keyButton = tapText("إدخال المفتاح")
            note("key button found: $keyButton")
            Thread.sleep(1500)
            shot("dev_1b_key_entry")
            val f0 = framesDrawn()
            Thread.sleep(3000)
            note("frames drawn in 3 s with the key entry open (all windows, the field's cursor blinks): ${framesDrawn() - f0}")
            // the keyboard down, the engine back to Lens: the card leaves the key step
            if (keyButton) inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            Thread.sleep(800)
            inst.runOnMainSync { vm!!.chooseEngine(com.abdulrahman.hardsubocr.core.EngineKind.LENS) }
            Thread.sleep(800)
            // 3.0.31: the extraction tab scrolled on: the bar folds (shot), scrolled back: it opens
            run {
                val dm = inst.targetContext.resources.displayMetrics
                val x = dm.widthPixels * 0.5f
                drag(x to dm.heightPixels * 0.70f, x to dm.heightPixels * 0.35f)
                Thread.sleep(1500)
                shot("dev_1c_bar_folded")
                drag(x to dm.heightPixels * 0.35f, x to dm.heightPixels * 0.70f)
                Thread.sleep(1500)
                shot("dev_1d_bar_open_again")
                // a settings page, pulled halfway back by a finger still on it (the page follows the hand)
                inst.runOnMainSync { tab = Tab.SETTINGS }
                Thread.sleep(1200)
                val found = tapText("المظهر")
                if (!found) {
                    // the list's first row, where the settings put it (the tree of the page is read a turn late)
                    val p = dm.widthPixels * 0.5f to dm.heightPixels * 0.29f
                    val d = SystemClock.uptimeMillis()
                    send(touch(MotionEvent.ACTION_DOWN, d, listOf(p)))
                    Thread.sleep(40)
                    send(touch(MotionEvent.ACTION_UP, d, listOf(p)))
                }
                note("appearance found: $found")
                Thread.sleep(1500)
                shot("dev_1e0_page_open")
                Thread.sleep(1500)
                val y = dm.heightPixels * 0.55f
                val from = dm.widthPixels * 0.80f to y
                val to = dm.widthPixels * 0.35f to y
                val down = SystemClock.uptimeMillis()
                send(touch(MotionEvent.ACTION_DOWN, down, listOf(from)))
                for (k in 1..20) {
                    val f = k / 20f
                    send(touch(MotionEvent.ACTION_MOVE, down, listOf(from.first + (to.first - from.first) * f to y)))
                    Thread.sleep(16)
                }
                Thread.sleep(600)
                shot("dev_1e_page_pulled_back")
                send(touch(MotionEvent.ACTION_UP, down, listOf(to)))
                Thread.sleep(1200)
                shot("dev_1f_page_gone")
                // 3.0.39: Appearance's liquid glass card (the bar's glass live over the look's colours)
                if (tapText("المظهر")) {
                    Thread.sleep(2500)
                    repeat(2) {
                        val x = dm.widthPixels * 0.5f
                        val t0 = SystemClock.uptimeMillis()
                        send(touch(MotionEvent.ACTION_DOWN, t0, listOf(x to dm.heightPixels * 0.8f)))
                        for (k in 1..12) {
                            send(touch(MotionEvent.ACTION_MOVE, t0, listOf(x to dm.heightPixels * (0.8f - 0.5f * k / 12f))))
                            Thread.sleep(16)
                        }
                        send(touch(MotionEvent.ACTION_UP, t0, listOf(x to dm.heightPixels * 0.3f)))
                        Thread.sleep(900)
                    }
                    Thread.sleep(1500)
                    shot("dev_1g_appearance_glass")
                    inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    Thread.sleep(1200)
                }
                inst.runOnMainSync { tab = Tab.EXTRACT }
                Thread.sleep(800)
            }
            // 3.0.45 (early: the end of this test is past the step's time on the emulator): the settings list scrolled
            // to its end — it runs on under the navigation bar, edge to edge — then the guided setup, two steps
            inst.runOnMainSync { tab = Tab.SETTINGS }
            Thread.sleep(1500)
            run {
                val dm = inst.targetContext.resources.displayMetrics
                val x = dm.widthPixels * 0.5f
                repeat(3) {
                    drag(x to dm.heightPixels * 0.75f, x to dm.heightPixels * 0.25f)
                    Thread.sleep(700)
                }
                Thread.sleep(1500)
                shot("dev_9a_settings_bottom")
            }
            inst.runOnMainSync { tab = Tab.EXTRACT; setup = 0 }
            waitText("اختبار المعالج الرسومي")
            Thread.sleep(2000)
            shot("dev_9b_setup_processing")
            // the second step opened as it would be after «التالي» (the tree of the screen is read late on the
            // emulator, so the button is not looked for by its text): the setup closed and opened at that step
            inst.runOnMainSync { setup = -1 }
            Thread.sleep(600)
            inst.runOnMainSync { setup = 1 }
            Thread.sleep(3500)
            shot("dev_9c_setup_merge")
            note("setup: shown")
            inst.runOnMainSync { setup = -1 }
            Thread.sleep(800)
            // the editor with the clip linked, a line open at 12 s
            inst.runOnMainSync {
                val m = vm!!
                m.s.playerSubSize = com.abdulrahman.hardsubocr.data.PLAYER_SUB_SIZE
                m.s.playerSubX = 0.5f
                m.s.playerSubY = com.abdulrahman.hardsubocr.data.PLAYER_SUB_Y
                m.editor.previewForTest("clip", entries, emptyList(), null)
                m.editor.linkVideo(Uri.fromFile(clip), "clip.mp4")
                tab = Tab.EDITOR
            }
            val loaded = waitFor(30_000) { vm!!.editor.playheadMs != null }
            note("editor video loaded: $loaded")
            // 3.0.31: back to the editor from another tab with the video in it: how long the screen's thread
            // is held, how long until the picture is there again, and the frames of that second
            for (away in listOf(Tab.SETTINGS, Tab.EXTRACT)) {
                inst.runOnMainSync { tab = away }
                Thread.sleep(1500)
                gfx("reset")
                val made0 = com.abdulrahman.hardsubocr.ui.MpvPlayer.made
                val opened0 = com.abdulrahman.hardsubocr.ui.MpvPlayer.opened
                val t0 = SystemClock.uptimeMillis()
                inst.runOnMainSync { tab = Tab.EDITOR }
                inst.runOnMainSync { }
                val held = SystemClock.uptimeMillis() - t0
                val back = waitFor(30_000) { vm!!.editor.playheadMs != null }
                val ready = SystemClock.uptimeMillis() - t0
                Thread.sleep(1500)
                val stats = gfx("").lines().filter { l ->
                    listOf("Total frames rendered", "Janky frames", "90th percentile", "99th percentile", "Slow UI thread", "Number Frame deadline missed").any { l.trim().startsWith(it) }
                }.take(6).joinToString(" | ") { it.trim() }
                val again = "players made ${com.abdulrahman.hardsubocr.ui.MpvPlayer.made - made0}, videos opened ${com.abdulrahman.hardsubocr.ui.MpvPlayer.opened - opened0}"
                note("editor again from $away: $again; main thread held ${held} ms, picture ready=$back in ${ready} ms; $stats")
            }
            // 3.0.33: the screen's thread frame by frame, to the editor with its video and away from it
            for (away in listOf(Tab.SETTINGS, Tab.EXTRACT)) {
                uiFrames("editor -> $away") { inst.runOnMainSync { tab = away } }
                uiFrames("$away -> editor") { inst.runOnMainSync { tab = Tab.EDITOR } }
            }
            uiFrames("settings -> extract") {
                inst.runOnMainSync { tab = Tab.SETTINGS }
                Thread.sleep(1200)
                inst.runOnMainSync { tab = Tab.EXTRACT }
            }
            // the bar folding and opening (the extraction tab)
            uiFrames("bar folds") { inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.PerfProbe.bar?.fold() } }
            uiFrames("bar opens") { inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.PerfProbe.bar?.open() } }
            // the same changes of tab without the glass (no bar, no recording of the page for it): what the glass costs
            inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = true }
            Thread.sleep(1500)
            uiFrames("no glass: extract -> editor") { inst.runOnMainSync { tab = Tab.EDITOR } }
            uiFrames("no glass: editor -> settings") { inst.runOnMainSync { tab = Tab.SETTINGS } }
            uiFrames("no glass: settings -> extract") { inst.runOnMainSync { tab = Tab.EXTRACT } }
            inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = false }
            Thread.sleep(1500)
            // which piece of the glass costs a change of tab: the tabs, or the button
            for ((label, set) in listOf<Pair<String, (Boolean) -> Unit>>(
                "no tabs" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noTabs = b },
                "no button" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noAction = b }
            )) {
                inst.runOnMainSync { tab = Tab.EDITOR; set(true) }
                Thread.sleep(1500)
                uiFrames("$label: editor -> extract") { inst.runOnMainSync { tab = Tab.EXTRACT } }
                uiFrames("$label: extract -> editor") { inst.runOnMainSync { tab = Tab.EDITOR } }
                inst.runOnMainSync { set(false) }
                Thread.sleep(1500)
            }
            // and with all of it again, twice, to see a first time from the next
            uiFrames("again: editor -> extract") { inst.runOnMainSync { tab = Tab.EXTRACT } }
            uiFrames("again: extract -> editor") { inst.runOnMainSync { tab = Tab.EDITOR } }
            uiFrames("again 2: editor -> extract") { inst.runOnMainSync { tab = Tab.EXTRACT } }
            uiFrames("again 2: extract -> editor") { inst.runOnMainSync { tab = Tab.EDITOR } }
            inst.runOnMainSync { tab = Tab.EDITOR }
            Thread.sleep(1000)
            inst.runOnMainSync { vm!!.editor.selected = 2 }
            waitFor(10_000) { (vm!!.editor.playheadMs ?: 0) in 4_800..7_100 }
            Thread.sleep(1500)
            report.append("playhead: ").append(vm!!.editor.playheadMs).append(" playing line: ").append(vm!!.editor.playing).append('\n')
            shot("dev_2_editor_video")
            // 3.0.39: the paused picture after a seek, with each part of the glass taken away (on the emulator
            // a grid crossed the picture with the glass on): which part, if any, has to do with it
            for ((label, set) in listOf<Pair<String, (Boolean) -> Unit>>(
                "noglass" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = b },
                "notabs" to { b -> com.abdulrahman.hardsubocr.ui.PerfProbe.noTabs = b; com.abdulrahman.hardsubocr.ui.PerfProbe.noAction = b },
                "glass" to { _ -> }
            )) {
                inst.runOnMainSync { set(true); vm!!.editor.selected = 1 }
                waitFor(10_000) { (vm!!.editor.playheadMs ?: 0) in 2_600..4_700 }
                Thread.sleep(2500)
                shot("dev_2s_seek_$label")
                inst.runOnMainSync { set(false); vm!!.editor.selected = 2 }
                waitFor(10_000) { (vm!!.editor.playheadMs ?: 0) in 4_800..7_100 }
                Thread.sleep(1500)
            }
            drawsWhileStill("editor, video paused")

            // 3.0.36: a subtitle longer than the video: lines past its end are said under the bar, not drawn past it
            inst.runOnMainSync { val e = vm!!.editor; e.insertAt(300_000); e.insertAt(600_000); e.insertAt(900_000); e.selected = 2 }
            Thread.sleep(1200)
            shot("dev_2b_editor_lines_after_end")
            inst.runOnMainSync { val e = vm!!.editor; e.undo(); e.undo(); e.undo(); e.selected = 2 }
            Thread.sleep(800)

            // 3.0.42/43: custom live-refracting Liquid Glass playback speed selector (replaces Material DropdownMenu)
            if (tapText("1×")) {
                note("tap 1× at=$lastTapRect")
                if (waitText("1.5×")) {
                    Thread.sleep(700)
                    shot("dev_2c_speed_sheet")
                    tapText("1.5×")
                    if (waitText("1.5×")) {
                        Thread.sleep(500)
                        if (tapText("1.5×") && waitText("سرعة التشغيل")) {
                            tapText("1×")
                            waitText("1×")
                            Thread.sleep(500)
                        }
                    }
                }
            }

            // a finger moves the subtitle up a third of the picture
            val r = videoRect()
            report.append("video rect: ").append(r?.joinToString()).append('\n')
            if (r != null) {
                val (x, y, w, h) = r.toList()
                val y0 = vm!!.s.playerSubY
                val subY = y + h * (com.abdulrahman.hardsubocr.data.PLAYER_SUB_Y - com.abdulrahman.hardsubocr.data.PLAYER_SUB_SIZE * 0.6f)
                drag(x + w / 2f to subY, x + w / 2f to subY - h * 0.33f)
                Thread.sleep(600)
                report.append("drag: y ").append(y0).append(" -> ").append(vm!!.s.playerSubY).append('\n')
                shot("dev_3_subtitle_moved")
                val s0 = vm!!.s.playerSubSize
                pinch(x + w / 2f, y + h * 0.45f, w * 0.2f, w * 0.5f)
                Thread.sleep(600)
                report.append("pinch: size ").append(s0).append(" -> ").append(vm!!.s.playerSubSize).append('\n')
                shot("dev_4_subtitle_larger")
            }

            // the whole screen
            inst.runOnMainSync { vm!!.editor.fullscreen = true }
            Thread.sleep(2500)
            shot("dev_5_fullscreen")
            inst.runOnMainSync { vm!!.editor.fullscreen = false }
            Thread.sleep(1200)

            // 3.0.36/43: no line open; Tools sheet stays open when returning from any tool opened via Tools
            inst.runOnMainSync { vm!!.editor.selected = null }
            Thread.sleep(1000)
            shot("dev_5a_editor_no_line")
            if (tapText("المزيد")) {
                waitText("التحرير"); waitText("تحديد الكل"); Thread.sleep(800)
                shot("dev_5b_editor_menu")
                if (tapText("اتجاه النص")) {
                    waitText("إغلاق"); Thread.sleep(800); shot("dev_5c_editor_direction")
                    tapText("إغلاق")
                    val backToToolsRtl = waitText("تحديد الكل")
                    note("return-to-tools after rtl: $backToToolsRtl")
                    Thread.sleep(700)
                }
                if (tapText("حفظ باسم") || tapText("حفظ في ملف")) {
                    waitText("إلغاء"); Thread.sleep(800); shot("dev_5d_editor_save_as")
                    tapText("إلغاء")
                    val backToToolsSave = waitText("تحديد الكل")
                    note("return-to-tools after saveAs: $backToToolsSave")
                    Thread.sleep(700)
                }
                val madeBeforeSync = com.abdulrahman.hardsubocr.ui.MpvPlayer.made
                val openedBeforeSync = com.abdulrahman.hardsubocr.ui.MpvPlayer.opened
                if (tapText("مزامنة التوقيت")) {
                    waitText("رجوع"); Thread.sleep(1200)
                    shot("dev_5e_editor_sync")
                    tapText("رجوع")
                    val backToToolsSync = waitText("تحديد الكل")
                    note("return-to-tools after sync: $backToToolsSync")
                    Thread.sleep(700)
                }
                if (tapText("مزامنة بالنقاط")) {
                    waitText("عبر ترجمة أخرى"); Thread.sleep(1000)
                    shot("dev_5e2_point_sync")
                    if (tapText("كم أصبحت جميلة يا فتاة")) {
                        waitText("حفظ النقطة"); Thread.sleep(800)
                        shot("dev_5e3_set_sync_point")
                        tapText("إلغاء"); Thread.sleep(600)
                    }
                    tapText("رجوع")
                    val backToToolsPt = waitText("تحديد الكل")
                    note("return-to-tools after pointSync: $backToToolsPt")
                    Thread.sleep(600)
                }
                // Dismiss Tools sheet back to editor
                inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                waitText("المزيد"); Thread.sleep(600)
                note("sync+pointsync mpv reuse: made=${com.abdulrahman.hardsubocr.ui.MpvPlayer.made - madeBeforeSync} opened=${com.abdulrahman.hardsubocr.ui.MpvPlayer.opened - openedBeforeSync} playhead=${vm!!.editor.playheadMs}")
            }
            if (tapText("بحث واستبدال")) { Thread.sleep(1000); shot("dev_5f_editor_find"); tapText("بحث واستبدال"); Thread.sleep(800) }
            waitFor(30_000) { vm!!.editor.playheadMs != null }

            // a phone on its side: the lines beside the video
            note("to landscape")
            current().let { a -> inst.runOnMainSync { a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE } }
            Thread.sleep(3500)
            current()?.let { a -> inst.runOnMainSync { show(a) } }
            waitFor(30_000) { vm!!.editor.playheadMs != null }
            Thread.sleep(2500)
            val landRectNoLine = videoRect()
            note("land video rect (no line): " + landRectNoLine?.joinToString())
            shot("dev_6_editor_land")
            // 3.0.36/42/43: Tools command palette + landscape Save As dialog (bounded width, all 3 formats visible)
            uiFrames("editor tools land open") {
                if (tapText("المزيد")) waitText("تحديد الكل")
            }
            Thread.sleep(600)
            shot("dev_6a_editor_tools_land")
            if (tapText("حفظ باسم") || tapText("حفظ في ملف")) {
                waitText("إلغاء"); Thread.sleep(800)
                shot("dev_6h_save_as_land")
                tapText("إلغاء")
                waitText("تحديد الكل")
                Thread.sleep(600)
            }
            uiFrames("editor tools land close") {
                inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            }
            waitText("المزيد")
            Thread.sleep(800)
            // 3.0.42: opening a line in landscape MUST NOT shrink or resize the video (constant-height LineStrip)
            inst.runOnMainSync { vm!!.editor.selected = 2 }
            Thread.sleep(1800)
            val landRectLineOpen = videoRect()
            note("land video rect (line open): " + landRectLineOpen?.joinToString() + " same=" + landRectNoLine.contentEquals(landRectLineOpen))
            shot("dev_6e_editor_land_line")
            inst.runOnMainSync { vm!!.editor.selected = null }
            waitText("المزيد")
            Thread.sleep(700)
            // 3.0.42/43: Point Sync via Other Subtitle in landscape (verify CTA button full height & return to Tools)
            if (tapText("المزيد") && waitText("مزامنة بالنقاط")) {
                Thread.sleep(400)
                if (tapText("مزامنة بالنقاط") && waitText("عبر ترجمة أخرى")) {
                    Thread.sleep(600)
                    tapText("عبر ترجمة أخرى")
                    waitText("اختيار ملف ترجمة مرجعي")
                    Thread.sleep(700)
                    shot("dev_6f_point_sync_other_land")
                    tapText("رجوع")
                    waitText("تحديد الكل")
                    Thread.sleep(500)
                    inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    waitText("المزيد")
                    Thread.sleep(700)
                }
            }
            // 3.0.33: the other tabs on their side, and on a screen 834 dp wide (a Red Magic 12 Pro on its side)
            inst.runOnMainSync { tab = Tab.EXTRACT }
            Thread.sleep(2000)
            shot("dev_6b_extract_land")
            run {
                val px = inst.targetContext.resources.displayMetrics.widthPixels.coerceAtLeast(inst.targetContext.resources.displayMetrics.heightPixels)
                val dpi = (px * 160f / 834f).toInt()
                val before = current()
                inst.uiAutomation.executeShellCommand("wm density $dpi").close()
                Thread.sleep(1500)
                awaitNew(before)?.let { a -> inst.runOnMainSync { show(a) } }
                Thread.sleep(2500)
                note("834 dp wide: density $dpi for $px px")
                shot("dev_6c_extract_land_834")
                // 3.0.42: standalone SRT in landscape twoPane shows smart EditorOverviewPane (no illogical link-images CTA)
                inst.runOnMainSync {
                    vm!!.editor.unlinkVideo()
                    vm!!.editor.selected = null
                    tab = Tab.EDITOR
                }
                waitText("فتح فيديو للمعاينة")
                Thread.sleep(900)
                shot("dev_6g_editor_overview_land")
                // 3.0.44: standalone SRT in landscape twoPane with cue open: action dock unclipped down to bottom edge
                inst.runOnMainSync { vm!!.editor.selected = 2 }
                waitText("دمج")
                Thread.sleep(800)
                shot("dev_6i_editor_two_pane_line_land")
                inst.runOnMainSync { tab = Tab.SETTINGS }
                Thread.sleep(1500)
                shot("dev_6d_settings_land_834")
                val at834 = current()
                inst.uiAutomation.executeShellCommand("wm density reset").close()
                Thread.sleep(1500)
                awaitNew(at834)?.let { a -> inst.runOnMainSync { show(a) } }
                inst.runOnMainSync {
                    vm!!.editor.linkVideo(Uri.fromFile(clip), "clip.mp4")
                    tab = Tab.EDITOR
                }
                Thread.sleep(2500)
            }

            // the region screen on mpv, upright
            note("to portrait, region")
            current().let { a -> inst.runOnMainSync { a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT } }
            Thread.sleep(3500)
            inst.runOnMainSync { vm!!.useVideoForTest(Uri.fromFile(clip), "clip.mp4"); roi = true }
            current()?.let { a -> inst.runOnMainSync { show(a) } }
            Thread.sleep(7000)
            shot("dev_7_region")
            // 3.0.39: the glass in the dark: black-tinted clear glass over a dark page
            inst.runOnMainSync { roi = false; com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.DARK }
            Thread.sleep(2500)
            inst.runOnMainSync { tab = Tab.EXTRACT }
            Thread.sleep(3000)
            shot("dev_8_dark_home")
            // Real finger held on the selected tab in OLED Night mode (exact scenario of the reported touch-light bug).
            inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.theme.Appearance.black = true }
            Thread.sleep(1800)
            run {
                val r = android.graphics.Rect()
                var targetPoint: Pair<Float, Float>? = null
                repeat(4) {
                    if (targetPoint != null) return@repeat
                    val nodes = ArrayList<android.view.accessibility.AccessibilityNodeInfo>()
                    fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
                        if (n == null || depth > 60) return
                        if (n.text?.toString() == "الاستخراج") nodes += n
                        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
                    }
                    walk(inst.uiAutomation.rootInActiveWindow, 0)
                    val target = nodes.maxByOrNull { n -> n.getBoundsInScreen(r); r.centerY() }
                    if (target != null) {
                        target.getBoundsInScreen(r)
                        targetPoint = r.exactCenterX() to r.exactCenterY()
                    } else {
                        Thread.sleep(400)
                    }
                }
                val dm = inst.targetContext.resources.displayMetrics
                val p = targetPoint ?: (dm.widthPixels * 0.80f to dm.heightPixels - 58f * dm.density)
                note("dark tab press at: ${p.first.toInt()},${p.second.toInt()} foundNode=${targetPoint != null}")
                val downAt = SystemClock.uptimeMillis()
                send(touch(MotionEvent.ACTION_DOWN, downAt, listOf(p)))
                Thread.sleep(320)
                shot("dev_8d_dark_tab_pressed")
                send(touch(MotionEvent.ACTION_UP, downAt, listOf(p)))
                Thread.sleep(1500)
            }
            inst.runOnMainSync {
                com.abdulrahman.hardsubocr.ui.theme.Appearance.black = true
                vm!!.editor.selected = 2
                tab = Tab.EDITOR
            }
            waitText("المزيد")
            Thread.sleep(1200)
            shot("dev_8b_dark_editor")
            // 3.0.42: OLED dark-mode live-refracting Liquid Glass EditorToolsSheet
            if (tapText("المزيد") && waitText("تحديد الكل")) {
                Thread.sleep(900)
                shot("dev_8e_dark_tools")
                inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                Thread.sleep(900)
            }
            inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.theme.Appearance.black = false }
            inst.runOnMainSync { tab = Tab.SETTINGS }
            Thread.sleep(3000)
            shot("dev_8c_dark_settings")
            inst.runOnMainSync { com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM }
        } finally {
            File(ctx.filesDir, "ui_result.txt").writeText(report.toString())
            current().let { a -> inst.runOnMainSync { a?.finish() } }
        }
    }
}
