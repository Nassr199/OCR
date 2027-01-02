package com.abdulrahman.hardsubocr.video

import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.core.YuvArgb
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * 3.0.60: the letters of each frame ([ClassicViews.engineLetters]) by the way chosen ([Processing]): Rust or Kotlin on the
 * processor's cores, or Vulkan on the graphics processor. The way chosen does all of the work, whatever its speed; with
 * [Processing.AUTO] the first frames are done by every way there is, and the fastest on this phone goes on alone.
 *
 * The Kotlin code is the reference: the first [SURE] frames of another way, and one in so many after, are compared with it
 * pixel by pixel, and at the first difference — or where a way is not there on this phone — the next best one takes over, and
 * the log says so. Thread-safe: every worker asks for its own frame.
 */
class FrameStage(private val choice: Processing, private val workers: Int, private val onLog: (String) -> Unit) {
    /** A frame's picture and its letters (null: none). */
    class Letters(val argb: IntArray, val mask: IntArray?)

    @Volatile private var gpu: VulkanClassifier? = null
    /** The way at work; null while the first frames are done by all of them. */
    @Volatile var way: Processing? = null
        private set
    private val lock = Any()
    private val told = AtomicInteger(0)         // frames compared so far
    private val asked = AtomicInteger(0)
    private class Clock { val ns = AtomicLong(0); val n = AtomicInteger(0); fun add(t: Long) { ns.addAndGet(t); n.incrementAndGet() }; val ms get() = ns.get() / 1e6 / n.get().coerceAtLeast(1) }
    private val spent = Processing.entries.associateWith { Clock() }   // the frames each way did for the scan
    // the first frames, by every way: how long each took (the graphics processor: itself, and what the cores make of its result)
    private val rust = Clock(); private val kotlin = Clock(); private val card = Clock(); private val after = Clock()
    private val rustThere = RustLetters.usable

    init {
        if (choice == Processing.AUTO || choice == Processing.GPU) {
            gpu = VulkanClassifier.create { why -> onLog("🖥 المعالج الرسومي غير متاح: $why") }
            gpu?.let { g ->
                if (g.isSoftware) { onLog("🖥 لا يقدّم هذا الجهاز معالجًا رسوميًا حقيقيًا عبر Vulkan (${g.device})"); g.close(); gpu = null }
                else onLog("🖥 Vulkan: ${g.summary}")
            }
        }
        way = when (choice) {
            Processing.AUTO -> if (gpu == null && !rustThere) Processing.KOTLIN else null
            Processing.GPU -> if (gpu != null) Processing.GPU else fallback()
            Processing.RUST -> if (rustThere) Processing.RUST else { onLog("🦀 مكتبة Rust غير متاحة على هذا الجهاز"); Processing.KOTLIN }
            Processing.KOTLIN -> Processing.KOTLIN
        }
        onLog("⚙ المعالجة: ${choice.title}" + when { way == null -> " — تُقاس الطرق على أول $SURE إطارًا"; way != choice && choice != Processing.AUTO -> " — غير متاحة هنا، فالعمل بـ ${way!!.title}"; else -> "" })
    }

    private fun fallback() = if (rustThere) Processing.RUST else Processing.KOTLIN

    /** The letters of [fr]; [step]: every so many of its pixels. */
    fun letters(fr: RoiFrame, step: Int): Letters {
        val now = way ?: return all(fr, step)
        val t0 = System.nanoTime()
        val r = by(now, fr, step)
        if (r == null) {
            // a frame wider than a card's picture is done by the processor, the others go on as chosen
            if (now == Processing.GPU && step > 1) return by(fallback(), fr, step) ?: kotlin(fr, step)
            replace(now, "تعذّر العمل بـ ${now.title}" + (if (now == Processing.GPU) " (${runCatching { VulkanNative.nativeError() }.getOrDefault("?")})" else ""))
            return letters(fr, step)
        }
        spent.getValue(now).add(System.nanoTime() - t0)
        if (now != Processing.KOTLIN && (told.get() < SURE || asked.incrementAndGet() % (if (now == Processing.GPU) 256 else 32) == 0)) {
            val ref = kotlin(fr, step)
            if (!same(ref, r)) { replace(now, "أعطى ${now.title} نتيجة مختلفة عن الطريقة الأساسية في إطار (${differs(fr, ref, r)})"); return ref }
            if (told.incrementAndGet() == SURE) onLog("✓ ${now.title}: الحروف مطابقة للطريقة الأساسية بكسلًا بكسل في $SURE إطارًا")
        }
        return r
    }

    /** One of the first frames, by every way there is; once there are enough of them the fastest goes on. */
    private fun all(fr: RoiFrame, step: Int): Letters {
        val k = told.get()
        fun <T> timed(c: Clock, run: () -> T): T { val t = System.nanoTime(); val r = run(); if (k >= WARM) c.add(System.nanoTime() - t); return r }
        val ref = timed(kotlin) { kotlin(fr, step) }
        if (rustThere && !rustOut) { val r = timed(rust) { by(Processing.RUST, fr, step) }; if (r == null || !same(ref, r)) { rustOut = true; onLog("🦀 نتيجة Rust على هذا الجهاز مختلفة، فلا تُستعمل") } }
        gpu?.let { g -> if (step == 1) {
            val r = runCatching { g.letters(fr.y, fr.u, fr.v, fr.w, fr.h, fr.side) }.getOrNull()
            val mask = r?.let { q -> timed(after) { ClassicViews.lettersFromRoots(q.roots, fr.w, fr.h, fr.side) } }
            if (r != null && k >= WARM) card.add(r.nanos)
            if (r == null || !same(ref, Letters(r.argb, mask))) synchronized(lock) { if (gpu != null) { gpu = null; g.close(); onLog("🖥 نتيجة المعالج الرسومي على هذا الجهاز مختلفة، فلا يُستعمل") } }
        } }
        if (told.incrementAndGet() >= SURE) synchronized(lock) { if (way == null) choose() }
        return ref
    }
    @Volatile private var rustOut = false

    /** Frames a second: the graphics processor takes one frame at a time and the cores finish its frames together; on the processor every core does a whole frame. */
    private fun choose() {
        fun fps(ms: Double) = 1000.0 / ms.coerceAtLeast(0.001)
        val speeds = LinkedHashMap<Processing, Double>()
        if (rustThere && !rustOut && rust.n.get() > 0) speeds[Processing.RUST] = workers * fps(rust.ms)
        if (gpu != null && card.n.get() > 0) speeds[Processing.GPU] = minOf(fps(card.ms), workers * fps(after.ms))
        speeds[Processing.KOTLIN] = workers * fps(kotlin.ms)
        way = speeds.maxByOrNull { it.value }!!.key
        onLog("⚙ قيست الطرق على أول $SURE إطارًا، والنتيجة نفسها: " + speeds.entries.joinToString("، ") { "${it.key.title} %.0f إطار/ث".format(it.value) } + " — يُكمل بـ ${way!!.title}")
        if (way != Processing.GPU) synchronized(lock) { gpu?.close(); gpu = null }
    }

    private fun replace(from: Processing, why: String) = synchronized(lock) {
        if (way != from) return@synchronized
        if (from == Processing.GPU) { gpu?.close(); gpu = null }
        if (from == Processing.RUST) rustOut = true
        way = if (from == Processing.GPU && !rustOut) fallback() else Processing.KOTLIN
        told.set(0)
        onLog("⚠ $why — يُكمل بـ ${way!!.title}")
    }

    private fun by(w: Processing, fr: RoiFrame, step: Int): Letters? = when (w) {
        Processing.GPU -> if (step > 1) null else runCatching { gpu?.letters(fr.y, fr.u, fr.v, fr.w, fr.h, fr.side) }.getOrNull()?.let { Letters(it.argb, ClassicViews.lettersFromRoots(it.roots, fr.w, fr.h, fr.side)) }
        Processing.RUST -> RustLetters.letters(fr.y, fr.u, fr.v, fr.w, fr.h, step, fr.side / step)?.let { Letters(it.argb, it.letters) }
        else -> kotlin(fr, step)
    }

    private fun kotlin(fr: RoiFrame, step: Int): Letters {
        val a = YuvArgb.argb(fr.y, fr.u, fr.v, fr.w, fr.h, step)
        return Letters(a, ClassicViews.engineLetters(a, maxOf(1, fr.w / step), maxOf(1, fr.h / step), fr.side / step))
    }

    private fun same(a: Letters, b: Letters) = a.argb.contentEquals(b.argb) && (a.mask === b.mask || a.mask != null && b.mask != null && a.mask.contentEquals(b.mask))

    private fun differs(fr: RoiFrame, a: Letters, b: Letters): String {
        var px = 0; for (i in 0 until minOf(a.argb.size, b.argb.size)) if (a.argb[i] != b.argb[i]) px++
        return "%s: %d بكسل في الصورة، والحروف %d بكسل مقابل %d".format(Timestamps.srt(fr.ptsUs / 1000), px, a.mask?.count { it != -1 } ?: 0, b.mask?.count { it != -1 } ?: 0)
    }

    /** What did the work, for the log at the end. */
    fun report(): String {
        val used = spent.filter { it.value.n.get() > 0 }
        return "⚙ الحروف: " + (if (used.isEmpty()) "في الإطارات الأولى وحدها" else used.entries.joinToString("، ") { "${it.key.title} %.2f مللي ث للصورة في %d صورة".format(it.value.ms, it.value.n.get()) }) + " (على $workers أنوية معًا)"
    }

    fun close() = synchronized(lock) { gpu?.close(); gpu = null }

    companion object {
        /** So many frames are compared at first; the first few of them, while the code is still being made ready, are not timed. */
        const val SURE = 30
        private const val WARM = 6
    }
}
