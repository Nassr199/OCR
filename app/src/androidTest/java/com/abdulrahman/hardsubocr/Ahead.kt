package com.abdulrahman.hardsubocr

import android.os.SystemClock
import android.util.Log

/** 3.0.55: what the app draws ahead while it is quiet (WarmEffects.kt): on the emulator, whose frames are long, that takes far longer than on a phone. */
object Ahead {
    /** Waits until all of it is drawn. */
    fun isDone(tag: String) {
        Thread.sleep(6_000)
        val t = SystemClock.uptimeMillis()
        while (left() > 0 && SystemClock.uptimeMillis() - t < 150_000) Thread.sleep(200)
        Log.i(tag, "drawn ahead: ${left()} left after ${(SystemClock.uptimeMillis() - t) / 1000 + 6} s")
        Thread.sleep(1_000)
    }

    /** (3.0.54 has nothing of the kind, and is measured by these tests too.) */
    private fun left(): Int = runCatching { Class.forName("com.abdulrahman.hardsubocr.ui.Quiet").let { q -> q.getMethod("getLeft").invoke(q.getField("INSTANCE").get(null)) as Int } }.getOrDefault(0)
}
