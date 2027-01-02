package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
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
import com.abdulrahman.hardsubocr.ui.MainActivity
import com.abdulrahman.hardsubocr.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.56: a finger on the country's field of the Google Lens page, on a real Android with its keyboard: the mark under the cursor
 * stands in a window of its own over the app's, and is to go with the keyboard, with the page and with the tab.
 */
@RunWith(AndroidJUnit4::class)
class CursorOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private lateinit var act: ComponentActivity
    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun <T> node(of: (SemanticsNode) -> Boolean, take: (SemanticsNode) -> T): T? {
        var r: T? = null
        inst.runOnMainSync { r = root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull(of)?.let(take) }
        return r
    }
    private fun press(t: String) {
        val a = node({ n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true && n.config.getOrNull(SemanticsActions.OnClick) != null }) { it.config.getOrNull(SemanticsActions.OnClick)?.action }
        if (a == null) say("not there: $t") else inst.runOnMainSync { a() }
        Thread.sleep(2_500)
    }
    private fun shot(name: String) { auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, "player_look_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    /** The app's windows: its own, and any that stands over it. */
    private fun windows(): Int { var n = 0; inst.runOnMainSync { n = WindowInspector.getGlobalWindowViews().size }; return n }
    private fun keyboard(): Boolean { var k = false; inst.runOnMainSync { k = act.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true }; return k }
    private fun told(name: String): Int { val n = windows(); say("$name: the app has $n window(s), the keyboard is ${if (keyboard()) "there" else "away"}"); shot("cursor_" + name.replace(' ', '_')); return n }

    private fun writing(name: String) {
        press("الإعدادات"); press("Google Lens")
        val at = node({ it.config.getOrNull(SemanticsActions.SetText) != null }) { it.boundsInWindow.center } ?: throw AssertionError("no field")
        val t = SystemClock.uptimeMillis()
        for (a in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            auto.injectInputEvent(e, true); e.recycle(); Thread.sleep(60)
        }
        Thread.sleep(3_000)
        told(name)
    }

    @Test fun the_mark_goes_with_what_it_is_for() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        auto.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1").close()
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            sc.onActivity { act = it }
            Thread.sleep(3_000)
            inst.runOnMainSync { ViewModelProvider(act)[MainViewModel::class.java].let { it.closeSetup(); it.setBackgroundCardForTest(true) } }
            Thread.sleep(4_000)
            writing("written in")
            // the phone's back: the keyboard first, then the page
            inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(2_500)
            val away = told("the keyboard put away")
            inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); Thread.sleep(2_500)
            val left = told("the page left")
            writing("written in again")
            inst.runOnMainSync { node0("الاستخراج") }; Thread.sleep(2_500)
            val other = told("another tab")
            assertEquals("windows left over the app: with the keyboard away, the page left, another tab", listOf(1, 1, 1), listOf(away, left, other))
            say("✓ nothing left over it")
        }
    }

    /** (On the screen's thread already.) */
    private fun node0(t: String) {
        root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)
            ?.lastOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == t } == true && n.config.getOrNull(SemanticsActions.OnClick) != null }
            ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
    }
}
