package com.abdulrahman.hardsubocr.ui

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * 3.0.56: at rest nothing is composed or drawn: whatever goes on turning on a page, shown or not, draws the whole window with it,
 * frame after frame, for as long as the app is open. (The rule of the other tests stops endless movements by itself, and would not
 * tell: here the app stands in a window as on a phone, by the phone's own clock.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-night-xxhdpi")
class RestTest {
    private var tab by mutableStateOf(Tab.EXTRACT)
    private lateinit var vm: MainViewModel
    private val looper get() = shadowOf(android.os.Looper.getMainLooper())

    private fun pass(ms: Long) { var t = 0L; while (t < ms) { looper.idleFor(Duration.ofMillis(16)); t += 16 } }

    /** How many of the screen's frames in three seconds something waits for. */
    @OptIn(androidx.compose.runtime.InternalComposeApi::class)
    private fun awake(): Int = (0 until 188).count { looper.idleFor(Duration.ofMillis(16)); Recomposer.runningRecomposers.value.any { it.hasPendingWork } }

    /** Who writes what, for a second of rest: the places in the code, and how often. */
    private fun who(): List<String> {
        val seen = HashMap<String, Int>()
        val h = androidx.compose.runtime.snapshots.Snapshot.registerGlobalWriteObserver { st ->
            val t = Thread.currentThread().stackTrace.drop(3)
            val own = t.filter { it.className.startsWith("com.abdulrahman") && !it.className.contains("RestTest") }.take(3).ifEmpty { t.filter { !it.className.startsWith("java") }.take(14) }
            val k = st.javaClass.simpleName + " " + own.joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber }
            seen[k] = (seen[k] ?: 0) + 1
        }
        val a = androidx.compose.runtime.snapshots.Snapshot.registerApplyObserver { changed, _ -> changed.forEach { val k = "applied " + it.toString().take(140); seen[k] = (seen[k] ?: 0) + 1 } }
        repeat(60) { looper.idleFor(Duration.ofMillis(16)) }
        h.dispose(); a.dispose()
        val info = Recomposer.runningRecomposers.value.firstOrNull { it.hasPendingWork } ?: return listOf("nobody")
        fun field(o: Any, name: String): Any? = generateSequence<Class<*>>(o.javaClass) { it.superclass }.firstNotNullOfOrNull { c -> c.declaredFields.firstOrNull { it.name == name } }?.let { it.isAccessible = true; it.get(o) }
        val r = field(info, "this$0")!!
        val clock = field(r, "broadcastFrameClock")!!
        fun size(o: Any?) = o?.let { x -> runCatching { x.javaClass.getMethod("getSize").invoke(x) }.getOrElse { (x as? Collection<*>)?.size } }
        val st = listOf(
            listOf("snapshotInvalidations", "concurrentCompositionsOutstanding", "compositionsAwaitingApply", "compositionValuesAwaitingInsert", "compositionValuesRemoved", "compositionsRemoved", "failedCompositions", "workContinuation", "frameClockPaused", "changeCount").joinToString { it + " = " + field(r, it).toString().take(500) },
            "invalid compositions ${size(field(r, "compositionInvalidations"))}", "waits for frames ${clock.javaClass.getMethod("getHasAwaiters").invoke(clock)}",
            "awaiters " + ((field(clock, "awaiters") as? List<*>)?.map { a ->
                val run = field(a!!, "onFrame"); "${run?.javaClass?.name} ${run?.let { q -> q.javaClass.declaredFields.joinToString { f -> f.isAccessible = true; f.name + "=" + (runCatching { f.get(q)?.toString() }.getOrNull() ?: "").take(160) } }}"
            }),
            "state " + (field(r, "_state") as kotlinx.coroutines.flow.StateFlow<*>).value + ", recomposers " + Recomposer.runningRecomposers.value.map { q -> "${(field(field(q, "this$0")!!, "_state") as kotlinx.coroutines.flow.StateFlow<*>).value} ${q.hasPendingWork}" }
        )
        return seen.entries.sortedByDescending { it.value }.take(12).map { "${it.value} x ${it.key}" } + st
    }

    private fun app(use: () -> Unit) {
        JobManager.preview(JobState.Idle)
        val c = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            c.get().setContent {
                AppTheme {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        vm = viewModel()
                        androidx.compose.runtime.remember(vm) { vm.setBackgroundCardForTest(true); vm.closeSetup(); true }
                        Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {})
                    }
                }
            }
            pass(9_000)
            use()
        } finally { c.pause().stop().destroy() }
    }

    private val lines = List(60) { k -> val s = 900L + k * 2_600; SubEntry(s, s + 1_800, "سطر ${k + 1}") }

    /** (One test: the clock of the screen's frames is the first one's of a JVM.) */
    @Test fun nothing_goes_on_by_itself() {
        MpvPlayer.pretended = { it.pretend(length = 740.0, shape = 16f / 9f, at = 0.0, plays = false) }
        try {
            app {
                val said = ArrayList<String>()
                fun at(t: Tab, name: String) { tab = t; pass(24_000); said += "$name ${awake()}"; if (!said.last().endsWith(" 0")) who().forEach { println("WHO $name: $it") } }
                at(Tab.EXTRACT, "extract"); at(Tab.PROCESS, "process"); at(Tab.EDITOR, "editor"); at(Tab.SETTINGS, "settings"); at(Tab.EXTRACT, "extract again")
                vm.editor.previewForTest("الحلقة 12", lines, emptyList(), null)
                vm.editor.linkVideo(Uri.parse("content://sample/film.mp4"), "الحلقة 12.mp4")
                at(Tab.EXTRACT, "extract, a film in the editor"); at(Tab.EDITOR, "the film"); at(Tab.SETTINGS, "settings, a film in the editor")
                vm.editor.selected = 3
                at(Tab.EDITOR, "a line open"); at(Tab.EXTRACT, "extract, a line open")
                println("REST $said")
                assertEquals(emptyList<String>(), said.filter { !it.endsWith(" 0") })
            }
        } finally { MpvPlayer.pretended = null }
    }
}
