package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.content.Intent
import android.util.Log
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.io.FileInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 3.0.55: a test's own screen on an emulator that has only just started. The system may make the activity again then (its colours
 * come late), without what the test put in it; something of its own may stand over the app; its screen may be asleep: and not a
 * frame of the app is drawn, whatever the test does. Puts the content in every activity that comes until one stays, and waits
 * until it has the screen and the screen runs; tells what is the matter meanwhile, and asks for it.
 */
object InFront {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun shell(auto: UiAutomation, c: String): String =
        auto.executeShellCommand(c).use { FileInputStream(it.fileDescriptor).bufferedReader().readText() }
    private fun said(auto: UiAutomation, c: String, vararg of: String) = shell(auto, c).lines().filter { l -> of.any { it in l } }.joinToString(" ") { it.trim() }.take(600)

    /** The screen's frames come. */
    private fun runs(): Boolean {
        val l = CountDownLatch(3)
        inst.runOnMainSync {
            val c = object : Choreographer.FrameCallback { override fun doFrame(t: Long) { l.countDown(); if (l.count > 0) Choreographer.getInstance().postFrameCallback(this) } }
            Choreographer.getInstance().postFrameCallback(c)
        }
        return l.await(5, TimeUnit.SECONDS)
    }

    fun put(tag: String, auto: UiAutomation, content: (ComponentActivity) -> Unit) {
        var mine: ComponentActivity? = null
        var since = 0
        repeat(60) { n ->
            var now: ComponentActivity? = null
            var focus = false
            inst.runOnMainSync {
                now = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull() as? ComponentActivity
                if (now != null && now !== mine) {
                    if (mine != null) Log.i(tag, "the activity was made again: its content too")
                    mine = now; since = n
                    content(now!!)
                }
                focus = now?.hasWindowFocus() == true
            }
            val runs = runs()
            if (now != null && focus && runs && n - since >= 6) return
            Thread.sleep(1_000)
            if (n - since < 8 || n % 5 != 0) return@repeat
            Log.i(tag, "not in front: activity ${now != null}, focus $focus, frames $runs; " + said(auto, "dumpsys window", "mCurrentFocus", "mFocusedApp") + " | " + said(auto, "dumpsys power", "mWakefulness="))
            shell(auto, "input keyevent KEYCODE_WAKEUP"); shell(auto, "wm dismiss-keyguard")
            shell(auto, "am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
            mine?.let { a -> if (!focus) inst.runOnMainSync { a.startActivity(Intent(a, a.javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } }
        }
        Log.i(tag, "never in front")
    }
}
