package com.abdulrahman.hardsubocr

import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.56: at rest the app draws nothing (.github/workflows/frames.yml, "[player]"): with nothing open, and with a film in the
 * editor, its tab shown or not. A window drawn anew sixty times a second for nothing to be seen is a phone's battery. Where one
 * is drawn, it tells what has it drawn.
 */
@RunWith(AndroidJUnit4::class)
class RestOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }

    private fun press(a: ComponentActivity, t: String): Boolean {
        var done = false
        inst.runOnMainSync {
            root(a.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)
                ?.lastOrNull { n -> (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == t } == true) && n.config.getOrNull(SemanticsActions.OnClick) != null }
                ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.let { it(); done = true }
        }
        return done
    }

    /** How often the window is drawn in [ms]. */
    private fun drawn(a: ComponentActivity, ms: Long): Int {
        var n = 0
        val l = ViewTreeObserver.OnDrawListener { n++ }
        inst.runOnMainSync { a.window.decorView.viewTreeObserver.addOnDrawListener(l) }
        Thread.sleep(ms)
        inst.runOnMainSync { a.window.decorView.viewTreeObserver.removeOnDrawListener(l) }
        return n
    }

    private fun short(e: StackTraceElement) = e.className.substringAfterLast('.') + "." + e.methodName + ":" + e.lineNumber

    /** What the screen's thread runs from one frame to the next, and what is written: what has the window drawn. */
    private fun who(ms: Long = 3_000): List<String> {
        val runs = HashMap<String, Int>()
        val writes = HashMap<String, Int>()
        var h: androidx.compose.runtime.snapshots.ObserverHandle? = null
        inst.runOnMainSync {
            h = Snapshot.registerGlobalWriteObserver { st ->
                val t = Thread.currentThread().stackTrace
                val own = t.filter { it.className.startsWith("com.abdulrahman") && !it.className.contains("OnDeviceTest") }.take(4).ifEmpty { t.drop(4).take(12) }
                val k = own.joinToString(" < ") { short(it) }
                synchronized(writes) { writes[k] = (writes[k] ?: 0) + 1 }
                st.hashCode()
            }
        }
        val main = Looper.getMainLooper().thread
        val until = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < until) {
            val s = main.stackTrace
            if (s.none { it.methodName == "nativePollOnce" }) {
                // from the turn of the thread upwards: what it was called for
                val at = s.indexOfLast { it.methodName == "doCallbacks" || it.methodName == "dispatchMessage" }
                val up = s.take(maxOf(at, 0)).takeLast(9).reversed()
                val k = up.joinToString(" > ") { short(it) }
                runs[k] = (runs[k] ?: 0) + 1
            }
            Thread.sleep(1)
        }
        inst.runOnMainSync { h?.dispose() }
        return runs.entries.sortedByDescending { it.value }.take(14).map { "    runs ${it.value} x ${it.key}" } +
            synchronized(writes) { writes.entries.sortedByDescending { it.value }.take(8).map { "    writes ${it.value} x ${it.key}" } }
    }

    @Test fun at_rest_nothing_is_drawn() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var a: ComponentActivity
            sc.onActivity { a = it }
            lateinit var vm: MainViewModel
            Thread.sleep(3_000)
            inst.runOnMainSync {
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.closeSetup(); vm.setBackgroundCardForTest(true)
            }
            val said = ArrayList<String>()
            fun rests(name: String, after: Long) {
                Thread.sleep(after)
                val n = drawn(a, 4_000)
                said += "$name: $n"
                say("at rest, $name: drawn $n times in 4 s")
                if (n > 4) who().forEach(::say)
            }
            rests("nothing open", 22_000)
            inst.runOnMainSync {
                vm.editor.previewForTest("الحلقة 12", List(60) { k -> val s = 900L + k * 2_600; SubEntry(s, s + 1_800, "سطر ${k + 1}") }, emptyList(), null)
                vm.editor.linkVideo(Uri.fromFile(film), "الحلقة 12.mp4")
            }
            rests("a film in the editor, its tab not shown", 20_000)
            say("to the editor: " + press(a, "التحرير"))
            rests("the film stands in the editor", 24_000)
            // 3.0.59: a script, its line open, drawn over the film by the app; its tools, and what a finger takes hold of on the film
            inst.runOnMainSync {
                vm.editor.convertTo(SubFormat.ASSA)
                vm.editor.setText(3, "{\\pos(960,700)\\fad(200,300)\\fe-1}سطر {\\c&H4DC9FF&}من{\\c} الترجمة"); vm.editor.selected = 3
            }
            rests("a line of a script open over the film", 16_000)
            say("its tags: " + press(a, "الوسوم"))
            rests("the tags open", 16_000)
            say("its place: " + press(a, "الموضع"))
            rests("the hands on the film", 14_000)
            inst.runOnMainSync { vm.tags.shut() }
            rests("the tags shut", 10_000)
            inst.runOnMainSync { vm.editor.selected = null }
            say("to the settings: " + press(a, "الإعدادات"))
            rests("the settings, a film in the editor", 12_000)
            // the file shut on its own page, its film with it: that goes as it is, and nothing of it is left
            say("to the editor again: " + press(a, "التحرير")); Thread.sleep(8_000)
            inst.runOnMainSync { vm.editor.close() }
            rests("the file shut", 12_000)
            inst.runOnMainSync { assertTrue("nothing of it is left", !vm.editor.open && vm.editor.cues.isEmpty() && vm.editor.video == null && vm.editor.head == null && vm.editor.playheadMs == null) }
            assertEquals("its player is gone", 0, Thread.getAllStackTraces().keys.count { it.name.contains("mpv", true) })
            assertEquals("drawn at rest", emptyList<String>(), said.filter { it.substringAfterLast(' ').toInt() > 4 })
            say("✓ at rest")
        }
    }
}
