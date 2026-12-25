package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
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
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.56: thin black lines over a small film in the editor, a point wide, where it is enlarged by 127 to 80 (seen once on the
 * emulator, .github/workflows/mpv-check.yml): on which machine, and with which of the player's settings, they are drawn. It
 * stands on what 3.0.55 has too, so that the two are looked at by the same eye.
 */
@RunWith(AndroidJUnit4::class)
class GridOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto by lazy { inst.getUiAutomation(android.app.UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private lateinit var act: ComponentActivity
    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun press(t: String) {
        inst.runOnMainSync {
            root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)
                ?.lastOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true && n.config.getOrNull(SemanticsActions.OnClick) != null }
                ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
        }
    }

    /** How many rows and columns of the film are black alone, between others that are not. */
    private fun lines(b: Bitmap): Pair<Int, Int> {
        val w = b.width; val h = b.height
        val x0 = w / 20; val x1 = w - w / 20; val y0 = (h * 0.185f).toInt(); val y1 = (h * 0.405f).toInt()
        val p = IntArray(w * h); b.getPixels(p, 0, w, 0, 0, w, h)
        fun dark(x: Int, y: Int) = p[y * w + x].let { (it shr 16 and 255) < 8 && (it shr 8 and 255) < 8 && (it and 255) < 8 }
        val rows = FloatArray(y1 - y0) { j -> (x0 until x1).count { dark(it, y0 + j) }.toFloat() / (x1 - x0) }
        val cols = FloatArray(x1 - x0) { i -> (y0 until y1).count { dark(x0 + i, it) }.toFloat() / (y1 - y0) }
        fun thin(v: FloatArray) = (3 until v.size - 3).count { v[it] > 0.55f && v[it - 3] < 0.3f && v[it + 3] < 0.3f }
        return thin(rows) to thin(cols)
    }

    private fun look(name: String) {
        val b = auto.takeScreenshot() ?: return
        val s = b.copy(Bitmap.Config.ARGB_8888, false)
        val (r, c) = lines(s)
        say("$name: $r black rows and $c black columns over the film (${s.width}x${s.height})")
        File(inst.targetContext.filesDir, "player_look_grid_${name.replace(' ', '_')}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun black_lines() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        val film = File(inst.targetContext.filesDir, "clip.mp4")
        Assume.assumeTrue(film.exists())
        // (a setting only the newer version has: the film's view without a layer of its own)
        val probe = Class.forName("com.abdulrahman.hardsubocr.ui.PerfProbe")
        val it0 = probe.getField("INSTANCE").get(null)
        val plain = runCatching { probe.getMethod("setPlainFilm", Boolean::class.javaPrimitiveType) }.getOrNull()
        for (way in if (plain == null) listOf("as published", "as published again") else listOf("a layer of its own", "without the layer")) {
            plain?.invoke(it0, way == "without the layer")
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                sc.onActivity { act = it }
                Thread.sleep(3_000)
                lateinit var vm: MainViewModel
                inst.runOnMainSync {
                    vm = ViewModelProvider(act)[MainViewModel::class.java]
                    vm.closeSetup(); vm.setBackgroundCardForTest(true)
                    vm.editor.previewForTest("clip", List(4) { k -> val s = 200L + k * 2_400; SubEntry(s, s + 2_000, "سطر ${k + 1}") }, emptyList(), null)
                }
                Thread.sleep(3_000); press("التحرير"); Thread.sleep(3_000)
                inst.runOnMainSync { vm.editor.linkVideo(Uri.fromFile(film), "clip.mp4") }
                val t = SystemClock.uptimeMillis()
                while (vm.editor.playheadMs == null && SystemClock.uptimeMillis() - t < 30_000) Thread.sleep(50)
                Thread.sleep(5_000); look("$way opened")
                inst.runOnMainSync { vm.editor.selected = 2 }; Thread.sleep(6_000); look("$way at a line")
                inst.runOnMainSync { vm.editor.selected = null }; Thread.sleep(4_000); look("$way closed again")
            }
        }
        say("✓ looked at")
    }
}
