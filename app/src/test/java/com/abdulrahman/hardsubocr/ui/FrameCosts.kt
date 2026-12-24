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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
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
        out.append(String.format(java.util.Locale.US, "%-34s first time: worst %6.1f, all %7.1f | warm: worst %5.1f (frame %2d: compose %5.1f layout %4.1f draw %5.1f), second %5.1f, frames over 4 ms %2d, all %6.1f ms\n",
            name, first.maxOf { it.all }, first.sumOf { it.all }, w.all, worst.index, w.compose, w.layout, w.draw,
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

    /** One change over and over, for a profiler to watch: -Pframes=1 -Pjfr=/tmp/x.jfr. */
    @Test fun over() = open { vm, go ->
        lines(vm, pictures = true)
        val to = Tab.valueOf(System.getProperty("hsocr.over") ?: "SETTINGS")
        way("over", turns = 60, back = { go(Tab.EXTRACT) }) { go(to) }
    }

    @Test fun tabs() = open { vm, go ->
        lines(vm, pictures = true)
        way("extract -> settings", back = { go(Tab.EXTRACT) }) { go(Tab.SETTINGS) }
        way("extract -> process", back = { go(Tab.EXTRACT) }) { go(Tab.PROCESS) }
        way("extract -> editor (400 lines)", back = { go(Tab.EXTRACT) }) { go(Tab.EDITOR) }
    }

    @Test fun editor() = open { vm, go ->
        lines(vm, pictures = true)
        rule.runOnUiThread { go(Tab.EDITOR) }; rule.mainClock.advanceTimeBy(1_500)
        val v = rule.activity.window.decorView
        // a finger's drag over the list: 48 px a frame
        val turns = List(8) { t -> List(40) { rule.runOnUiThread { }; scroll(if (t % 2 == 0) 48f else -48f); frame(v) } }
        say("editor list scrolled", turns)
        way("a line opened", back = { vm.editor.selected = null }) { vm.editor.selected = 2 }
        way("next line", back = { vm.editor.selected = 2 }) { vm.editor.selected = 3 }
    }
}
