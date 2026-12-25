package com.abdulrahman.hardsubocr.ui

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * 3.0.56: at rest nothing is composed, laid out or drawn: whatever goes on by itself on a page, shown or not, draws the whole
 * window with it, frame after frame, for as long as the app is open. (The rule of the other tests stops endless movements by
 * itself, and would not tell: here the app stands in a window as on a phone, a frame of the screen every 16 ms.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-port-night-210dpi")
class RestTest {
    private var tab by mutableStateOf(Tab.EXTRACT)
    private lateinit var vm: MainViewModel
    private lateinit var act: ComponentActivity
    private lateinit var composer: Recomposer
    private val frames = BroadcastFrameClock()
    private val looper get() = shadowOf(Looper.getMainLooper())
    private val paper = android.graphics.RenderNode("rest")
    private var ms = 0L

    /** The screen's next frame, laid out and drawn as a window is where there is something to; whether there was. */
    private fun frame(): Boolean {
        looper.idleFor(Duration.ofMillis(16)); ms += 16
        Snapshot.sendApplyNotifications()
        val v = act.window.decorView
        val any = v.isLayoutRequested || v.isDirty || frames.hasAwaiters || composer.hasPendingWork
        frames.sendFrame(ms * 1_000_000)
        looper.idle()
        if (v.isLayoutRequested) {
            v.measure(View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, v.width, v.height)
        }
        if (any) {
            paper.setPosition(0, 0, v.width, v.height)
            val c = paper.beginRecording(v.width, v.height)
            try { v.draw(c) } finally { paper.endRecording() }
        }
        return any
    }

    private fun pass(ms: Long) = repeat((ms / 16).toInt()) { frame() }

    /** How many of the screen's frames in a second there is something to draw for. */
    private fun awake(): Int = (0 until 62).count { frame() }

    /** What is written meanwhile, for whoever has to find what goes on. */
    private fun written(): String {
        val seen = LinkedHashMap<String, Int>()
        val h = Snapshot.registerApplyObserver { changed, _ -> changed.forEach { val k = it.toString().take(160); seen[k] = (seen[k] ?: 0) + 1 } }
        repeat(12) { frame() }
        h.dispose()
        return seen.entries.take(6).joinToString { "${it.value} x ${it.key}" }
    }

    private fun app(whole: Boolean = false, use: () -> Unit) {
        JobManager.preview(JobState.Idle)
        // (its own frames, and its waits by the test's clock: the app's own are those of the first window of a JVM)
        val turns = Handler(Looper.getMainLooper()).asCoroutineDispatcher()
        composer = Recomposer(turns + frames)
        val scope = CoroutineScope(turns + frames)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { composer.runRecomposeAndApplyChanges() }
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        act = c.get()
        try {
            act.setContentView(ComposeView(act).apply {
                setParentCompositionContext(composer)
                setContent {
                    AppTheme {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            vm = viewModel()
                            androidx.compose.runtime.remember(vm) { vm.setBackgroundCardForTest(true); vm.closeSetup(); if (whole) vm.framesForTest = SceneFrames(); true }
                            if (whole) AppRoot(vm) else Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {})
                        }
                    }
                }
            })
            pass(3_000)
            use()
        } finally { c.pause().stop().destroy(); composer.cancel(); scope.cancel() }
    }

    private val lines = List(60) { k -> val s = 900L + k * 2_600; SubEntry(s, s + 1_800, "سطر ${k + 1}") }

    @Test fun nothing_goes_on_by_itself() {
        lateinit var p: MpvPlayer
        // (a film's shape is known a moment after it is asked for, and few films are of the shape taken until then)
        MpvPlayer.pretended = { it.pretend(length = 740.0, shape = 0f, at = 0.0, plays = false).also { q -> p = q } }
        try {
            app {
                val said = ArrayList<String>()
                fun at(t: Tab, name: String, after: Long = 4_000) { tab = t; pass(after); val n = awake(); if (n > 0) said += "$name: $n frames (${written()})" }
                at(Tab.EXTRACT, "extract"); at(Tab.PROCESS, "process"); at(Tab.EDITOR, "editor"); at(Tab.SETTINGS, "settings"); at(Tab.EXTRACT, "extract again")
                vm.editor.previewForTest("الحلقة 12", lines, emptyList(), null)
                vm.editor.linkVideo(Uri.parse("content://sample/film.mp4"), "الحلقة 12.mp4")
                pass(500); p.pretend(length = 740.0, shape = 1280f / 534, at = 0.0)
                // (a hint stands on the film for seven seconds)
                at(Tab.EXTRACT, "extract, a film in the editor"); at(Tab.EDITOR, "the film", 12_000); at(Tab.SETTINGS, "settings, a film in the editor")
                vm.editor.selected = 3; tab = Tab.EDITOR; pass(500); p.pretend(length = 740.0, shape = 1280f / 534, at = 8.7)
                at(Tab.EDITOR, "a line open"); at(Tab.EXTRACT, "extract, a line open")
                // the film is long on its way to a place: a ring turns over it, and that is seen here…
                vm.editor.selected = null
                at(Tab.EDITOR, "closed again")
                p.seek(60.0); pass(1_500)
                val turning = awake()
                // …but not once nobody sees it
                at(Tab.EXTRACT, "extract, the film on its way")
                assertTrue("a ring that turns is told of: $turning", turning > 50)
                assertEquals("something goes on at rest", emptyList<String>(), said)
            }
        } finally { MpvPlayer.pretended = null }
    }

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun click(name: String) {
        val n = root(act.window.decorView)!!.semanticsOwner.getAllSemanticsNodes(true).last { n ->
            n.config.getOrNull(SemanticsActions.OnClick) != null && (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true)
        }
        n.config[SemanticsActions.OnClick].action!!()
    }

    @Test fun nor_with_the_region_screen_open() {
        lateinit var p: MpvPlayer
        MpvPlayer.pretended = { it.pretend(length = 7_200.0, shape = 0f, at = 755.34, plays = false).also { q -> p = q } }
        try {
            app(whole = true) {
                val said = ArrayList<String>()
                fun rests(name: String, after: Long = 5_000) { pass(after); val n = awake(); if (n > 0) said += "$name: $n frames (${written()})" }
                vm.chooseSource(com.abdulrahman.hardsubocr.data.SourceMode.VIDEO)
                vm.useVideoForTest(Uri.parse("content://sample/film.mkv"), "film.mkv")
                vm.showPreviewForTest(sampleFrame(1280, 534), com.abdulrahman.hardsubocr.video.VideoInfo(7_200_000_000L, 1920, 800, 0, 23.976f, "video/hevc"), List(8) { sampleFrame(356, 148, it * 12) }, 755_340_000L)
                rests("a film chosen")
                click("منطقة الترجمة"); pass(1_500); p.pretend(length = 7_200.0, shape = 1920f / 800, at = 755.34)
                rests("the region screen", 9_000)
                click("رجوع")
                rests("back from it")
                assertEquals("something goes on at rest", emptyList<String>(), said)
            }
        } finally { MpvPlayer.pretended = null }
    }
}
