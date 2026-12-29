package com.abdulrahman.hardsubocr.video

import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.core.YuvArgb
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * 3.0.60: how fast each way of computing a frame's letters ([Processing]) is on this phone, on the very work a scan does — the
 * letters of a subtitle area 1280 × 200, by as many threads as a scan has — and whether it gives what the Kotlin code gives.
 */
object SpeedTest {
    /** [fps]: frames a second; 0: the way is not there on this phone, or its result differs ([why]). */
    class Result(val way: Processing, val fps: Double, val why: String? = null)

    private const val W = 1280; private const val H = 200; private const val FRAMES = 48

    /** Of every way but [Processing.AUTO]. A few seconds: not on the main thread. */
    fun run(): List<Result> {
        val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 7)
        val frames = List(4) { RoiFrame(W, H).also { f -> fill(f, 12345L + it) } }
        val ref = frames.map { kotlin(it) }
        val pool = Executors.newFixedThreadPool(threads)
        try {
            fun timed(way: Processing, one: (RoiFrame) -> FrameStage.Letters?): Result {
                val first = frames.map { f -> runCatching { one(f) }.getOrNull() }
                if (first.any { it == null }) return Result(way, 0.0, "تعذّر تشغيلها على هذا الجوال")
                if (first.indices.any { k -> !first[k]!!.argb.contentEquals(ref[k].argb) || !(first[k]!!.mask contentEquals ref[k].mask) }) return Result(way, 0.0, "أعطت نتيجة مختلفة على هذا الجوال")
                fun round(): Double { val t = System.nanoTime(); pool.invokeAll(List(FRAMES) { k -> Callable { one(frames[k % frames.size]) } }).forEach { it.get() }; return FRAMES * 1e9 / (System.nanoTime() - t) }
                round()
                return Result(way, maxOf(round(), round()))
            }
            val out = ArrayList<Result>()
            out += if (RustLetters.usable) timed(Processing.RUST) { f -> RustLetters.letters(f.y, f.u, f.v, f.w, f.h, 1)?.let { FrameStage.Letters(it.argb, it.letters) } } else Result(Processing.RUST, 0.0, "غير متاحة على هذا الجوال")
            var why = "غير متاح على هذا الجوال"
            val gpu = VulkanClassifier.create { why = it }
            out += when {
                gpu == null -> Result(Processing.GPU, 0.0, why)
                gpu.isSoftware -> { gpu.close(); Result(Processing.GPU, 0.0, "لا يقدّم هذا الجوال معالجًا رسوميًا حقيقيًا عبر Vulkan") }
                else -> try { timed(Processing.GPU) { f -> gpu.letters(f.y, f.u, f.v, f.w, f.h).let { FrameStage.Letters(it.argb, ClassicViews.lettersFromRoots(it.roots, f.w, f.h)) } } } finally { gpu.close() }
            }
            out += timed(Processing.KOTLIN) { kotlin(it) }
            return out
        } finally { pool.shutdownNow() }
    }

    private fun kotlin(f: RoiFrame): FrameStage.Letters { val a = YuvArgb.argb(f.y, f.u, f.v, f.w, f.h, 1); return FrameStage.Letters(a, ClassicViews.engineLetters(a, f.w, f.h)) }

    /** A busy scene with a line of bright strokes in dark outlines over it, as a frame of a film with its subtitle is. */
    private fun fill(f: RoiFrame, seed: Long) {
        var r = seed
        fun next(): Int { r = (r * 1103515245L + 12345L) and 0xFFFFFFFFL; return ((r shr 8) and 0xFFFFFF).toInt() }
        for (y in 0 until H) for (x in 0 until W) f.y[y * W + x] = (70 + ((x / 23 + y / 17) * 37) % 110 + next() % 6).toByte()
        java.util.Arrays.fill(f.u, 118.toByte()); java.util.Arrays.fill(f.v, 134.toByte())
        repeat(150) { k ->
            val x = 60 + next() % (W - 120); val y = 90 + next() % 60; val len = 6 + next() % 26; val down = k % 3 == 0
            for (t in -3..len + 3) for (q in -5..5) {
                val a = if (down) x + q else x + t; val b = if (down) y + t else y + q
                if (a !in 0 until W || b !in 0 until H) continue
                val i = b * W + a
                if (q in -2..2 && t in 0..len) f.y[i] = 233.toByte() else if ((f.y[i].toInt() and 255) != 233) f.y[i] = 18
            }
        }
    }
}
