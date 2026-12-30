package com.abdulrahman.hardsubocr.ui

import android.graphics.RenderNode
import android.net.Uri
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 3.0.55: what each frame of the app's movements costs the screen's thread: composition, layout and the recording of the
 * drawing, frame by frame, on the JVM. The numbers are this machine's, not a phone's: they are for finding the heavy frames
 * and for comparing one version with another (frames -Dhsocr.frames=1; nothing is asserted, and it does not run otherwise).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-night-xxhdpi")
class FrameCosts {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private class Cost(val compose: Double, val layout: Double, val draw: Double) { val all get() = compose + layout + draw }

    private val node = RenderNode("frames")
    private val out = StringBuilder()

    private fun frame(v: View): Cost {
        val t0 = System.nanoTime()
        rule.mainClock.advanceTimeByFrame()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val t1 = System.nanoTime()
        if (v.isLayoutRequested) {
            v.measure(View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, v.width, v.height)
        }
        val t2 = System.nanoTime()
        node.setPosition(0, 0, v.width, v.height)
        val c = node.beginRecording(v.width, v.height)
        try { v.draw(c) } finally { node.endRecording() }
        val t3 = System.nanoTime()
        return Cost((t1 - t0) / 1e6, (t2 - t1) / 1e6, (t3 - t2) / 1e6)
    }

    /** Runs [there] and [back] by turns until the JVM has compiled them, then tells the frames of the last turns. */
    private fun way(name: String, frames: Int = 36, turns: Int = 9, back: () -> Unit, there: () -> Unit) {
        val v = rule.activity.window.decorView
        val go = ArrayList<List<Cost>>(); val ret = ArrayList<List<Cost>>()
        repeat(turns) {
            rule.runOnUiThread { there() }; go += List(frames) { frame(v) }
            rule.runOnUiThread { back() }; ret += List(frames) { frame(v) }
        }
        say(name, go); say("$name (back)", ret)
    }

    private fun say(name: String, all: List<List<Cost>>) {
        val first = all.first()
        val last = all.takeLast(4)
        // the middle of the last turns, frame by frame
        val mid = List(first.size) { k -> last.map { it[k] }.sortedBy { it.all }[last.size / 2] }
        val worst = mid.withIndex().maxBy { it.value.all }
        val w = worst.value
        val f = first.withIndex().maxBy { it.value.all }
        out.append(String.format(java.util.Locale.US, "%-34s first time: worst %6.1f (frame %2d: compose %5.1f layout %5.1f draw %5.1f), all %7.1f | warm: worst %5.1f (frame %2d: compose %5.1f layout %4.1f draw %5.1f), second %5.1f, frames over 4 ms %2d, all %6.1f ms\n",
            name, f.value.all, f.index, f.value.compose, f.value.layout, f.value.draw, first.sumOf { it.all }, w.all, worst.index, w.compose, w.layout, w.draw,
            mid.map { it.all }.sortedDescending()[1], mid.count { it.all > 4 }, mid.sumOf { it.all }))
        File("build/frames.txt").appendText(out.toString()); out.clear()
    }

    private val talk = List(400) { k ->
        val s = 2_000L + k * 3_400L
        SubEntry(s, s + 1_600 + k % 7 * 150, if (k % 3 == 0) "- هل أنت بخير يا هوليا؟\n- نعم، أنا بخير" else "هذا سطر من الترجمة رقم ${k + 1}")
    }

    private fun open(use: (MainViewModel, (Tab) -> Unit) -> Unit) {
        Assume.assumeTrue(System.getProperty("hsocr.frames") == "1")
        JobManager.preview(JobState.Idle)
        var tab by mutableStateOf(Tab.EXTRACT)
        lateinit var vm: MainViewModel
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    vm = viewModel()
                    androidx.compose.runtime.remember(vm) { vm.setBackgroundCardForTest(true); true }
                    Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {})
                }
            }
        }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(3_000); rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        use(vm) { tab = it }
    }

    private fun lines(vm: MainViewModel, pictures: Boolean) {
        val pics = if (!pictures) emptyList() else talk.mapIndexed { k, e ->
            val uri = Uri.parse("content://sample/f/$k")
            PictureLoader.fixed[uri] = androidx.compose.ui.graphics.ImageBitmap(627, 107)
            EditorPic(e.startMs, e.endMs, uri, "p$k")
        }
        rule.runOnUiThread { vm.editor.previewForTest("الحلقة 12", talk, pics, null) }
    }

    private fun scroll(by: Float) = rule.onAllNodes(hasScrollToNodeAction()).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, by) }

    /** 3.0.56: a film plays over a subtitle of two thousand lines in the editor: what each frame of it costs. */
    @Test fun film() {
        lateinit var p: MpvPlayer
        MpvPlayer.pretended = { it.pretend(length = 7_740.0, shape = 16f / 9f, at = 600.0, plays = true).also { q -> p = q } }
        try {
            open { vm, go ->
                val long = List(2_000) { k -> val s = 1_000L + k * 3_850L; SubEntry(s, s + 1_700 + k % 7 * 150, if (k % 3 == 0) "- هل أنت بخير يا هوليا؟\n- نعم، أنا بخير" else "هذا سطر من الترجمة رقم ${k + 1}") }
                rule.runOnUiThread { vm.editor.previewForTest("الحلقة 12", long, emptyList(), null); vm.editor.linkVideo(Uri.parse("content://sample/film.mp4"), "الحلقة 12.mp4"); go(Tab.EDITOR) }
                settle()
                val v = rule.activity.window.decorView
                var at = 600.0
                fun plays(n: Int) = List(n) { rule.runOnUiThread { at += 1 / 60.0; p.pretendAt(at) }; frame(v) }
                plays(900)
                val c = plays(1_200)
                fun mid(l: List<Double>) = l.sorted()[l.size / 2]
                File("build/frames.txt").appendText(String.format(java.util.Locale.US, "a film plays, 2000 lines: a frame costs %.2f ms (compose %.2f, layout %.2f, draw %.2f); p95 %.2f, longest %.2f\n",
                    mid(c.map { it.all }), mid(c.map { it.compose }), mid(c.map { it.layout }), mid(c.map { it.draw }), c.map { it.all }.sorted()[c.size * 95 / 100], c.maxOf { it.all }))
            }
        } finally { MpvPlayer.pretended = null }
    }

    /** One change over and over, for a profiler to watch: -Pframes=1 -Pjfr=/tmp/x.jfr. */
    @Test fun over() = open { vm, go ->
        lines(vm, pictures = true)
        val to = Tab.valueOf(System.getProperty("hsocr.over") ?: "SETTINGS")
        way("over", turns = 60, back = { go(Tab.EXTRACT) }) { go(to) }
    }

    /** A line opened and closed over and over, and the next one after it, for a profiler. */
    @Test fun line() = open { vm, go ->
        lines(vm, pictures = true)
        rule.runOnUiThread { go(Tab.EDITOR) }; settle()
        way("a line opened", frames = 30, turns = 40, back = { vm.editor.selected = null }) { vm.editor.selected = 2 }
        rule.runOnUiThread { vm.editor.selected = 2 }; repeat(30) { frame(rule.activity.window.decorView) }
        way("next line", frames = 30, turns = 40, back = { vm.editor.selected = 2 }) { vm.editor.selected = 3 }
    }

    private fun settle() = repeat(90) { frame(rule.activity.window.decorView) }
    private fun click(text: String) { rule.onAllNodesWithText(text).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
    private fun clickMark(d: String) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(d) and androidx.compose.ui.test.hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick) }

    /** Like [way], for steps that are touches (made on this thread). */
    private fun touched(name: String, frames: Int = 40, turns: Int = 9, back: () -> Unit, there: () -> Unit) {
        val v = rule.activity.window.decorView
        val go = ArrayList<List<Cost>>(); val ret = ArrayList<List<Cost>>()
        repeat(turns) { there(); go += List(frames) { frame(v) }; back(); ret += List(frames) { frame(v) } }
        say(name, go); say("$name (back)", ret)
    }

    @Test fun pages() = open { vm, go ->
        rule.runOnUiThread { go(Tab.SETTINGS) }; settle()
        touched("a settings page", back = { clickMark("رجوع") }) { click("الفيديو") }
    }

    /** The region screen over the tabs, opened by its button and left, with a video's frames in memory. */
    @Test fun region() {
        Assume.assumeTrue(System.getProperty("hsocr.frames") == "1")
        JobManager.preview(JobState.Idle)
        lateinit var vm: MainViewModel
        rule.setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    vm = viewModel()
                    androidx.compose.runtime.remember(vm) {
                        vm.setBackgroundCardForTest(true); vm.closeSetup(); vm.framesForTest = SceneFrames(); true
                    }
                    AppRoot(vm)
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread {
            vm.chooseSource(com.abdulrahman.hardsubocr.data.SourceMode.VIDEO)
            vm.useVideoForTest(Uri.parse("content://sample/film.mkv"), "film.mkv")
            vm.showPreviewForTest(sampleFrame(1280, 720), com.abdulrahman.hardsubocr.video.VideoInfo(7_200_000_000L, 3840, 2160, 0, 23.976f, "video/hevc"), List(8) { sampleFrame(356, 200, it * 12) }, 755_340_000L)
        }
        rule.mainClock.advanceTimeBy(3_000); rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        settle()
        touched("the region screen", back = { clickMark("رجوع") }) { click("منطقة الترجمة") }
    }

    @Test fun cards() = open { vm, go ->
        settle()
        touched("the engine's card", back = { click("محرك القراءة") }) { click("محرك القراءة") }
    }

    @Test fun sheet() = open { vm, go ->
        lines(vm, pictures = false)
        rule.runOnUiThread { go(Tab.EDITOR) }; settle()
        touched("the tools", back = { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }) { clickMark("الأدوات") }
        touched("the sync page", back = { clickMark("رجوع") }) { rule.runOnUiThread { vm.syncOnOpen = true } }
    }

    /** A job's tick over and over, for a profiler. */
    @Test fun tick() = ticks(700, 4)
    @Test fun progress() = ticks(40, 12)

    private fun ticks(n: Int, frames: Int) = open { vm, go ->
        fun at(k: Int) = JobState.Running(com.abdulrahman.hardsubocr.job.Progress(
            title = "الحلقة 12", phase = "المرحلة 2 من 2 · قراءة النصوص بـ Google Lens", fraction = 0.4f + k / 2000f, done = 300 + k, total = 996, ok = 290 + k, empty = 7, failed = 1,
            cached = 0, retries = 2, speed = 9.4, etaSec = 72.0, unitIndex = 0, unitCount = 1, decodeFraction = 1f,
            log = List(120) { n -> com.abdulrahman.hardsubocr.job.LogLine(10_000L + k - n, "✓ 0_12_04_310__0_12_06_120  ←  هذا سطر من الترجمة رقمه ${k - n}") },
            elapsedSec = 60.0 + k / 5.0, frames = 64410, framesPerSec = 238.0, subtitlesFound = 996, stage = 2))
        rule.runOnUiThread { JobManager.preview(at(0)); go(Tab.PROCESS) }; settle()
        val v = rule.activity.window.decorView
        var k = 0
        val all = List(n) { rule.runOnUiThread { JobManager.preview(at(++k)) }; List(frames) { frame(v) } }
        say("a job's progress", all)
        rule.runOnUiThread { JobManager.preview(JobState.Idle) }
    }

    @Test fun tabs() = open { vm, go ->
        lines(vm, pictures = true)
        way("extract -> settings", back = { go(Tab.EXTRACT) }) { go(Tab.SETTINGS) }
        way("extract -> process", back = { go(Tab.EXTRACT) }) { go(Tab.PROCESS) }
        way("extract -> editor (400 lines)", back = { go(Tab.EXTRACT) }) { go(Tab.EDITOR) }
    }

    /** 3.0.57: the editor's tools out of their dots, one of the small ones, and back. */
    @Test fun tools() = open { vm, go ->
        lines(vm, pictures = true)
        rule.runOnUiThread { go(Tab.EDITOR) }; settle()
        touched("the tools opened", back = { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }) { clickMark("الأدوات") }
        clickMark("الأدوات"); settle()
        touched("a small tool", back = { clickMark("رجوع") }) { click("إزاحة التوقيت") }
    }

    /** 3.0.62: the list of fonts out of its row and back into it: among the tools of the tags, and on a style's page; another font chosen on the way. */
    @Test fun fonts() = open { vm, go ->
        com.abdulrahman.hardsubocr.data.FontShelf.phones = File(System.getenv("HSOCR_PHONE_FONTS") ?: "/usr/share/fonts").walkTopDown().filter { it.isDirectory }.map { it.path }.toList()
        lines(vm, pictures = false)
        rule.runOnUiThread { vm.editor.filmIs(1920 to 1080); vm.editor.convertTo(com.abdulrahman.hardsubocr.core.SubFormat.ASSA); go(Tab.EDITOR); vm.editor.selected = 2 }; settle()
        fun rests() { repeat(12) { Thread.sleep(60); repeat(6) { frame(rule.activity.window.decorView) } } }
        fun row() { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("الخط:", substring = true) and androidx.compose.ui.test.hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick) }
        fun back() { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("رجوع") and androidx.compose.ui.test.hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick) }
        var some = listOf("AlArabiya", "Arial")
        var k = 0
        fun choose() {
            val n = some[k++ % some.size]
            val all = rule.onAllNodesWithText("\u2068$n\u2069")
            if (all.fetchSemanticsNodes().isEmpty()) println("HSF no $n among " + rule.onAllNodes(androidx.compose.ui.test.hasText("\u2068", substring = true)).fetchSemanticsNodes().map { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text) })
            all.onLast().performSemanticsAction(SemanticsActions.OnClick); rests()
        }
        clickMark("الوسوم"); rests(); rule.onAllNodesWithText("الخط").onLast().performSemanticsAction(SemanticsActions.OnClick); rests()
        touched("the fonts among the tags", back = ::back) { row() }
        touched("the same, one chosen", back = { choose(); back() }) { row() }
        rule.runOnUiThread { vm.tags.shut(); vm.editor.selected = null }; rests()
        clickMark("الأدوات"); rests(); rule.onAllNodesWithText("الأنماط").onLast().performSemanticsAction(SemanticsActions.OnClick); rests()
        rule.onAllNodesWithText("\u2068Default\u2069").onLast().performSemanticsAction(SemanticsActions.OnClick); rests()
        some = listOf("AlArabiya", "AlBattar")
        touched("the fonts on a style's page", back = ::back) { row() }
        touched("the same, one chosen", back = { choose(); back() }) { row() }
    }

    @Test fun editor() = open { vm, go ->
        lines(vm, pictures = true)
        rule.runOnUiThread { go(Tab.EDITOR) }; settle()
        val v = rule.activity.window.decorView
        // a finger's drag over the list: 48 px a frame
        val turns = List(8) { t -> List(40) { rule.runOnUiThread { }; scroll(if (t % 2 == 0) 48f else -48f); frame(v) } }
        say("editor list scrolled", turns)
        way("a line opened", back = { vm.editor.selected = null }) { vm.editor.selected = 2 }
        way("next line", back = { vm.editor.selected = 2 }) { vm.editor.selected = 3 }
    }
}
