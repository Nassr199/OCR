package com.abdulrahman.hardsubocr

import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Asks the screen's thread for a word every 2 ms: how long each word took to come; of that, how long the thread was working,
 * how long it waited for a processor (the emulator decodes films on the same few), and where it stood meanwhile.
 */
internal class HeldWatch : Thread("held-watch") {
    class Held(val at: Long, val ms: Long, val worked: Long, val queued: Long, val where: List<String>) {
        /** Of it, what was not a wait for the drawing thread (the emulator draws in software) nor for a processor. */
        val own: Long get() {
            val drawing = if (where.isEmpty()) 0.0 else where.count { it.startsWith("HardwareRenderer.nSyncAndDrawFrame") }.toDouble() / where.size
            return (ms * (1 - drawing) - queued).toLong().coerceAtLeast(worked.coerceAtMost(ms))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val screen = Looper.getMainLooper().thread
    private val on = AtomicBoolean(true)
    private val held = ArrayList<Held>()
    private val stat = File("/proc/self/task/${Process.myPid()}/schedstat")

    private fun cpu(): LongArray = runCatching { stat.readText().trim().split(' ').map { it.toLong() / 1_000_000 }.toLongArray() }.getOrDefault(longArrayOf(0, 0, 0))

    override fun run() {
        priority = MAX_PRIORITY
        while (on.get()) {
            val t = SystemClock.elapsedRealtimeNanos()
            val c = cpu()
            val said = CountDownLatch(1)
            main.postAtFrontOfQueue { said.countDown() }
            val where = ArrayList<String>()
            while (!said.await(12, TimeUnit.MILLISECONDS)) where += place(screen.stackTrace)
            val ms = (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000
            if (ms >= 8) { val d = cpu(); held += Held(t / 1_000_000, ms, d[0] - c[0], d[1] - c[1], where) }
            sleep(2)
        }
    }

    private fun short(e: StackTraceElement) = e.className.substringAfterLast('.') + "." + e.methodName + ":" + e.lineNumber

    private fun place(s: Array<StackTraceElement>): String {
        val own = s.filter { it.className.startsWith("com.abdulrahman") && !it.className.contains("OnDeviceTest") }.take(3)
        val at = s.firstOrNull { !it.className.startsWith("java.") && !it.className.startsWith("jdk.") } ?: s.firstOrNull() ?: return "?"
        return short(at) + (if (own.isEmpty()) " < " + s.drop(1).filter { it.className.startsWith("android") }.take(3).joinToString(" < ") { short(it) } else " < " + own.joinToString(" < ") { short(it) })
    }

    fun done(from: Long, to: Long = Long.MAX_VALUE): List<Held> { on.set(false); join(); return held.filter { it.at in from..to } }

    companion object {
        /** The figures in one line, and the longest ones with what the thread was at. */
        fun told(name: String, l: List<Held>, from: Long): List<String> {
            val out = ArrayList<String>()
            out += String.format(Locale.US, "%s | by the app itself: longest %4d ms, in all %5d ms over 16 ms", name, l.maxOfOrNull { it.own } ?: 0, l.filter { it.own > 16 }.sumOf { it.own })
            out += String.format(Locale.US, "%s | held longest %4d ms, in all %5d ms over 16 ms (%d times, %d over 50 ms); in the first second %4d ms at most",
                name, l.maxOfOrNull { it.ms } ?: 0, l.filter { it.ms > 16 }.sumOf { it.ms }, l.count { it.ms > 16 }, l.count { it.ms > 50 }, l.filter { it.at < from + 1_000 }.maxOfOrNull { it.ms } ?: 0)
            for (h in (l.sortedByDescending { it.own }.take(3) + l.sortedByDescending { it.ms }.take(3)).distinct()) {
                out += String.format(Locale.US, "    %4d ms at %5d (working %d, waiting for a processor %d)", h.ms, h.at - from, h.worked, h.queued)
                h.where.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).forEach { out += "        ${it.value} x ${it.key}" }
            }
            return out
        }
    }
}
