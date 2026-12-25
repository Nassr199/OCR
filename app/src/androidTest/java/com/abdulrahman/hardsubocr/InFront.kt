package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.content.Intent
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream

/**
 * 3.0.55: on a slow emulator something of the system's own may stand over the app the moment it starts, and then not a frame of
 * it is drawn, whatever the test does. Waits until the app has the screen; tells what has it meanwhile, and asks for it.
 */
object InFront {
    private fun shell(auto: UiAutomation, c: String): String =
        auto.executeShellCommand(c).use { FileInputStream(it.fileDescriptor).bufferedReader().readText() }

    fun wait(tag: String, auto: UiAutomation, act: () -> ComponentActivity) {
        val inst = InstrumentationRegistry.getInstrumentation()
        repeat(12) { n ->
            var has = false
            inst.runOnMainSync { has = act().hasWindowFocus() }
            if (has) return
            Thread.sleep(1_500)
            if (n < 2) return@repeat
            Log.i(tag, "not in front: " + shell(auto, "dumpsys window").lines().filter { "mCurrentFocus" in it || "mFocusedApp" in it }.joinToString(" ") { it.trim() })
            shell(auto, "am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
            inst.runOnMainSync { act().let { a -> a.startActivity(Intent(a, a.javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } }
        }
        Log.i(tag, "never in front")
    }
}
