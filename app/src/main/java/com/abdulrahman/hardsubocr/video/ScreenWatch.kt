package com.abdulrahman.hardsubocr.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Pixels
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.core.ScreenList
import com.abdulrahman.hardsubocr.core.ScreenTexts
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 3.0.60: a text of the picture itself: when it is there, the part of the picture it stands on, and what it is best read from (upright, its letters light), with how it is drawn there. */
class ScreenText(
    val startUs: Long, val endUs: Long,
    val picture: Pixels, val x: Int, val y: Int, val frameW: Int, val frameH: Int,
    val read: Pixels, val inks: List<IntArray>
)

/**
 * 3.0.60: the texts of the picture itself ([ScreenTexts]), looked for while a film is scanned for its dialogue, beside it: the
 * whole picture is copied six times a second only, and of the frames between them the light of a part of the pixels. What is
 * found is read by the app's own reader on a thread that gives way to the scan; what is not Arabic goes no further.
 */
internal class ScreenWatch(
    private val frameW: Int, private val frameH: Int, private val left: Int, private val top: Int, frameUs: Long,
    /** The dialogue's areas on the picture. */
    areas: List<Dialogue>,
    private val workers: ExecutorService,
    private val check: ScreenCheck
) {
    private val step = if (frameW <= 1280) 1 else (frameW + 1279) / 1280
    private val w = frameW / step; private val h = frameH / step
    private val thin = if (w * h > 500_000) 2 else 1
    private val texts = ScreenTexts(w, h, frameUs, areas.map { a -> a.rect.let { r -> ScreenTexts.Area(intArrayOf((r.left - left) / step, (r.top - top) / step, (r.right - left) / step - 1, (r.bottom - top) / step - 1),
        { a.rows()?.let { y -> intArrayOf((y[0] - top) / step, (y[1] - top) / step) } }, a.drawn) } }, thin)

    /** An area of the dialogue: how its lines are drawn, once known; and the rows of the picture they stand on (3.0.61), where the area is higher than they need. */
    class Dialogue(val rect: Rect, val drawn: () -> List<IntArray>?, val rows: () -> IntArray?)

    /** A frame as it was taken: the light kept of it, and, of one to be looked at, its look and its picture. */
    class Taken(val us: Long, val light: ByteArray, val look: Future<ScreenTexts.Look>?, internal val whole: RoiFrame?)

    private var n = 0
    private var row = ByteArray(0)
    // the frame looked at last: its light, its look and its picture. A picture that has not changed since is not looked at again
    private var last: Taken? = null

    /** On the thread that decodes: takes what is needed of [img]. */
    fun take(img: Picture, us: Long): Taken {
        val light = light(img)
        if (n++ % texts.every != 0) return Taken(us, light, null, null)
        last?.let { l -> if (still(l.light, light)) return Taken(us, light, l.look, l.whole) }
        val f = RoiFrame(frameW, frameH); f.fill(img, Rect(left, top, left + frameW, top + frameH)); f.ptsUs = us
        return Taken(us, light, workers.submit<ScreenTexts.Look> { texts.look(argb(f)) }, f).also { last = it }
    }

    /** Every so many pixels of the picture's light. */
    private fun light(img: Picture): ByteArray {
        val by = step * thin; val a = w / thin; val b = h / thin; val out = ByteArray(a * b)
        val pl = img.planes[0]; val buf = pl.buffer.duplicate(); val ps = pl.pixelStride; val hi = if (img.format == 0x36) 1 else 0
        val need = ((a - 1) * by) * ps + 1 + hi; if (row.size < need) row = ByteArray(need)
        for (y in 0 until b) {
            val start = (top + y * by) * pl.rowStride + left * ps; if (start >= buf.limit()) break
            val len = minOf(need, buf.limit() - start); buf.position(start); buf.get(row, 0, len)
            var k = hi; val o = y * a; for (x in 0 until a) { if (k < len) out[o + x] = row[k]; k += by * ps }
        }
        return out
    }

    /** Whether nothing on the picture changed but the noise of its coding. */
    private fun still(a: ByteArray, b: ByteArray): Boolean {
        val most = a.size / 5000; var n = 0
        for (i in a.indices) { val d = (a[i].toInt() and 255) - (b[i].toInt() and 255); if (d > 12 || d < -12) if (++n > most) return false }
        return true
    }

    /** The picture of [f] at the size it is looked at: a pixel the mean of those it stands for. */
    private fun argb(f: RoiFrame): IntArray {
        if (step == 1) return f.toArgb(1)
        val y = ByteArray(w * h); val u = ByteArray(maxOf(1, w / 2) * maxOf(1, h / 2)); val v = ByteArray(u.size)
        fun mean(from: ByteArray, fw: Int, fh: Int, to: ByteArray, tw: Int, th: Int) { for (b in 0 until th) for (a in 0 until tw) {
            var s = 0; var k = 0; for (j in b * step until minOf(fh, b * step + step)) for (i in a * step until minOf(fw, a * step + step)) { s += from[j * fw + i].toInt() and 255; k++ }; to[b * tw + a] = (s / maxOf(1, k)).toByte() } }
        mean(f.y, f.w, f.h, y, w, h); mean(f.u, maxOf(1, f.w / 2), maxOf(1, f.h / 2), u, maxOf(1, w / 2), maxOf(1, h / 2)); mean(f.v, maxOf(1, f.w / 2), maxOf(1, f.h / 2), v, maxOf(1, w / 2), maxOf(1, h / 2))
        return com.abdulrahman.hardsubocr.core.YuvArgb.argb(y, u, v, w, h, 1)
    }

    // the pictures of the texts, whole, as JPEGs: a text's own part is cut out of it once it is over; frames that gave one, by their time
    private var shotOf = -1L; private var shot: Future<ByteArray>? = null

    /** On the thread that follows the lines: the frames in their order. */
    fun push(t: Taken) {
        val whole = t.whole
        give(texts.push(t.us, t.light, t.look?.get(), if (whole == null) null else ({
            if (shotOf != whole.ptsUs) { shotOf = whole.ptsUs; shot = workers.submit<ByteArray> { jpeg(whole.toArgb(1), whole.w, whole.h) } }
            shot
        })))
    }

    private val reader = Executors.newSingleThreadExecutor { r -> Thread(r, "texts").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val items = java.util.Collections.synchronizedList(ArrayList<ScreenList.Item>())
    private val looked = AtomicInteger(0); private val waiting = AtomicInteger(0)
    @Volatile private var readNs = 0L

    private fun give(found: List<ScreenTexts.Found>) {
        for (f in found) {
            waiting.incrementAndGet()
            reader.execute {
                val t0 = System.nanoTime()
                try { read(f) } catch (e: Throwable) { DiagLog.w("Texts", "نص على الشاشة لم يُفحص: $e") } finally { waiting.decrementAndGet(); looked.incrementAndGet(); readNs += System.nanoTime() - t0 }
            }
        }
    }

    private fun read(f: ScreenTexts.Found) {
        val bytes = (f.shot as? Future<*>)?.get() as? ByteArray ?: return
        if (read(f, bytes)) return
        // not as a whole: its parts, and the lines of each, by themselves
        for (q in f.apart().ifEmpty { f.lines(w) }) if (!read(q, bytes)) for (r in q.lines(w)) read(r, bytes)
    }

    /** Whether it is Arabic; then it is kept. */
    private fun read(f: ScreenTexts.Found, bytes: ByteArray): Boolean {
        // its part of the picture, and as much around it as its letters are tall
        val m = maxOf(12, f.texts.maxOf { it.tall })
        val r = Rect(maxOf(0, (f.box[0] - m) * step), maxOf(0, (f.box[1] - m) * step), minOf(frameW, (f.box[2] + 1 + m) * step), minOf(frameH, (f.box[3] + 1 + m) * step))
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }) ?: return false
        val part = try { Pixels(IntArray(r.width() * r.height()).also { b.getPixels(it, 0, r.width(), r.left, r.top, r.width(), r.height()) }, r.width(), r.height()) } finally { b.recycle() }
        val ready = ScreenCheck.ready(part, r.left, r.top, step.toFloat(), f, w) ?: return false
        val said = check.said(ready) ?: return false
        if (!said.arabic) return false
        val letters = f.texts.flatMap { t -> t.cells.map { p -> intArrayOf(p.minOf { it % w }, p.minOf { it / w }, p.maxOf { it % w }, p.maxOf { it / w }) } }
        items.add(ScreenList.Item(f.startUs, f.endUs, f.beforeUs, f.lastUs, f.box, letters, f.dark, said.text,
            ScreenText(0, 0, part, r.left, r.top, frameW, frameH, ready.picture, ready.inks)))
        return true
    }

    /** 3.0.61: whether the texts in [boxes] ([rowsOf]) are all followed here too, at some time from [fromUs] to [toUs]. On the thread that follows the lines. */
    fun has(boxes: List<IntArray>, fromUs: Long, toUs: Long) = boxes.isNotEmpty() && boxes.all { texts.has(it, fromUs, toUs) }

    /** How many texts still wait to be read. */
    val waits get() = waiting.get()

    /** The film is over: its texts, once the last of them is read; [spoken]: the dialogue's lines (in the picture's pixels: [rowsOf]). */
    fun finish(endUs: Long, spoken: List<ScreenList.Spoken>, isActive: () -> Boolean, onWait: (Int) -> Unit): List<ScreenText> {
        give(texts.finish(endUs)); reader.shutdown()
        while (!reader.awaitTermination(200, TimeUnit.MILLISECONDS)) { if (!isActive()) { reader.shutdownNow(); return emptyList() }; onWait(waiting.get()) }
        return ScreenList.settled(items.toList(), spoken, texts.stood).map { i -> val t = i.of as ScreenText
            // half-way to the frames beside them, as a line's times are
            val from = if (i.beforeUs < i.startUs) (i.beforeUs + i.startUs + 1) / 2 else i.startUs
            ScreenText(from, (i.lastUs + i.endUs + 1) / 2, t.picture, t.x, t.y, t.frameW, t.frameH, t.read, t.inks) }
    }

    /** A line's rows ([com.abdulrahman.hardsubocr.core.LetterTrack.Line.inks]) of an area that is [by] times smaller than its part [r] of the picture, in the pixels of a look. */
    fun rowsOf(inks: List<IntArray>, r: Rect, by: Int): List<IntArray> = inks.map { q -> intArrayOf((q[4] * by + r.left - left) / step, (q[5] * by + r.top - top) / step, (q[6] * by + r.left - left) / step, (q[7] * by + r.top - top) / step) }

    fun report(kept: Int) = "🔎 نصوص الشاشة: فُحص ${looked.get()} موضعًا (%.0f مللي ث للموضع)، منها $kept نصًا عربيًا".format(readNs / 1e6 / looked.get().coerceAtLeast(1))

    fun close() { reader.shutdownNow() }

    private fun jpeg(argb: IntArray, w: Int, h: Int): ByteArray {
        val b = Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
        return try { ByteArrayOutputStream(w * h / 6).use { b.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() } } finally { b.recycle() }
    }
}
