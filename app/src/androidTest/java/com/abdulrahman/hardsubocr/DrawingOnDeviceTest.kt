package com.abdulrahman.hardsubocr

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.PerfProbe
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.Aura
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * 3.0.55: what a page costs the graphics chip: each page, still, drawn whole over and over for some seconds, with this or that
 * of it left out. On the emulator, which draws in software, the figures are for comparing one with another only
 * (.github/workflows/frames.yml; to the log under HSFRAMES, nothing is asserted).
 */
@RunWith(AndroidJUnit4::class)
class DrawingOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var tab by mutableStateOf(Tab.EXTRACT)
    private var over by mutableStateOf(false)
    private var nudge by mutableFloatStateOf(0f)
    private var drawn = 0

    private fun main(run: () -> Unit) = inst.runOnMainSync(run)

    private fun cost(name: String) {
        Thread.sleep(1_500)
        main { drawn = 0; over = true }
        Thread.sleep(1_500)
        var a = 0; main { a = drawn }
        val t = System.nanoTime()
        Thread.sleep(3_500)
        var b = 0; main { b = drawn }
        val ms = (System.nanoTime() - t) / 1e6
        main { over = false }
        Log.i("HSFRAMES", String.format(Locale.US, "drawn whole: %-34s %6.1f ms a frame", name, ms / maxOf(1, b - a)))
    }

    @Test fun theEditorsList() {
        val told = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(told.getString("soft") != null)
        PerfProbe.soft = told.getString("soft")!!.toInt()
        val auto = inst.getUiAutomation(android.app.UiAutomation.FLAG_DONT_USE_ACCESSIBILITY)
        fun flick(up: Boolean) {
            val t = android.os.SystemClock.uptimeMillis()
            fun send(a: Int, y: Float) { val e = android.view.MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), a, 270f, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }; auto.injectInputEvent(e, false); e.recycle() }
            val a = if (up) 864f else 408f; val b = if (up) 408f else 864f
            send(0, a); for (k in 1..22) { send(2, a + (b - a) * k / 22); Thread.sleep(8) }; send(1, b)
        }
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            sc.onActivity { a ->
                a.enableEdgeToEdge()
                val vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.setBackgroundCardForTest(true)
                tab = Tab.EDITOR
                a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
                vm.editor.previewForTest("الحلقة 12", List(200) { k -> SubEntry(2_000L + k * 3_400L, 3_600L + k * 3_400L, "هذا سطر من الترجمة رقمه ${k + 1}") }, emptyList(), null)
            }
            Thread.sleep(7_000)
            Log.i("HSFRAMES", "the editor's list is up")
            repeat(8) { k -> flick(k % 4 < 2); Thread.sleep(2_000); Log.i("HSFRAMES", "flicked ${k + 1} times") }
        }
    }

    @Test fun aWholePage() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("frames") == "1")
        val aura = Appearance.aura
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            lateinit var vm: MainViewModel
            sc.onActivity { a ->
                a.enableEdgeToEdge()
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.setBackgroundCardForTest(true)
                a.setContent {
                    AppTheme {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            LaunchedEffect(over) { while (over) withFrameNanos { nudge = if (nudge == 0f) 0.01f else 0f; drawn++ } }
                            Box(Modifier.fillMaxSize().graphicsLayer { translationX = nudge }) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) }
                        }
                    }
                }
            }
            Thread.sleep(6_000)
            main {
                vm.editor.previewForTest("الحلقة 12", List(200) { k -> SubEntry(2_000L + k * 3_400L, 3_600L + k * 3_400L, "هذا سطر من الترجمة رقمه ${k + 1}") }, emptyList(), null)
            }
            try {
                for (t in Tab.entries) {
                    main { tab = t }
                    cost("$t")
                    main { PerfProbe.noGlass = true }; cost("$t, no bar"); main { PerfProbe.noGlass = false }
                }
                main { tab = Tab.EXTRACT }
                main { PerfProbe.noTabs = true }; cost("EXTRACT, the bar without its tabs"); main { PerfProbe.noTabs = false }
                main { PerfProbe.noAction = true }; cost("EXTRACT, without the main button"); main { PerfProbe.noAction = false }
                main { Appearance.aura = Aura.NONE }; cost("EXTRACT, no glow")
                main { PerfProbe.noGlass = true }; cost("EXTRACT, no glow and no bar")
                main { tab = Tab.SETTINGS }; cost("SETTINGS, no glow and no bar")
            } finally { main { PerfProbe.noGlass = false; PerfProbe.noTabs = false; PerfProbe.noAction = false; Appearance.aura = aura } }
        }
    }
}
