package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.content.Intent
import android.util.Log
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 3.0.55: on a slow emulator something of the system's own may stand over the app the moment it starts, or its screen may be
 * asleep, and then not a frame of the app is drawn, whatever the test does. Waits until the app has the screen and the screen
 * is running; tells what is the matter meanwhile, and asks for it.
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

    fun wait(tag: String, auto: UiAutomation, act: () -> ComponentActivity) {
        repeat(12) { n ->
            var has = false
            inst.runOnMainSync { has = act().hasWindowFocus() }
            val runs = runs()
            if (has && runs) return
            Thread.sleep(1_500)
            if (n < 1) return@repeat
            Log.i(tag, "not in front: focus $has, frames $runs; " + said(auto, "dumpsys window", "mCurrentFocus", "mFocusedApp") + " | " + said(auto, "dumpsys power", "mWakefulness=", "mScreenOffTimeoutSetting") + " | " + said(auto, "dumpsys display", "mScreenState", "mGlobalDisplayState"))
            shell(auto, "input keyevent KEYCODE_WAKEUP"); shell(auto, "wm dismiss-keyguard")
            shell(auto, "am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
            if (!has) inst.runOnMainSync { act().let { a -> a.startActivity(Intent(a, a.javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } }
        }
        Log.i(tag, "never in front")
    }
}
