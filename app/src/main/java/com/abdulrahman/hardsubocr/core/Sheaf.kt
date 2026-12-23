package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** What a reader of text reads in each of the [Sheaf]'s strips of a picture: bands of it, each by itself. */
fun interface StripReader {
    /** [bands]: y0, y1 and the width of each, in the picture's pixels. */
    suspend fun read(image: PreparedImage, bands: List<IntArray>): List<LensProtocol.Result>
}

/**
 * 3.0.52: several lines of a video in one request.
 *
 * A reader of text takes a picture of up to 1500 pixels a side, and a line's page is a strip of it: six or eight stand one
 * under another, and each is read as it is by itself (798 lines of two episodes: 768 read right alone, 767 together). So a
 * line can be looked at in two or three ways, and asks for less than half of what one way took.
 *
 * The two pages of a line are never in one request: side by side, the one is read with the help of the other, and the same
 * mistake is made of both. Strips of one kind ([Strip.of]) go together, each of another line.
 *
 * A request is sent when it is full, or when every line at work waits for an answer: no line is held for one that is not
 * coming. [requests]: how many are under way at once.
 */
class Sheaf(private val views: ImageResampler, private val reader: StripReader, requests: Int) : java.io.Closeable {
    /** [alone]: in a request of its own: a word or two that a reader passed over among other lines, and reads by itself. */
    class Strip(val p: Pixels, val of: Int, val alone: Boolean = false)
    private class Waiting(val strip: Strip, val name: String) { val got = CompletableDeferred<LensProtocol.Result>() }

    private val open = LinkedHashMap<Int, ArrayList<Waiting>>()
    /** Lines at work, and not waiting for an answer: their strips are still to come. */
    private var busy = 0
    private val room = Semaphore(requests.coerceAtLeast(1))
    /** A request's picture is some ten megabytes until it is a JPEG: two at a time. */
    private val drawing = Semaphore(2)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Making a line's pages takes a processor core for a while, and tens of megabytes: a few at a time. */
    val making = Semaphore((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))
    /** How many requests were sent, for how many strips. */
    val sent = java.util.concurrent.atomic.AtomicInteger(); val strips = java.util.concurrent.atomic.AtomicInteger()

    /** A line at work, from its picture to its reading: what it [read]s goes with other lines'. */
    suspend fun <T> line(work: suspend () -> T): T {
        synchronized(this) { busy++ }
        try { return work() } finally { rest() }
    }

    private fun rest() { val now = synchronized(this) { busy--; if (busy > 0) emptyList() else all() }; now.forEach { send(it) } }
    private fun all(): List<List<Waiting>> = open.values.filter { it.isNotEmpty() }.map { it.toList() }.also { open.clear() }

    /** What is read of the line's [strips], each by itself. Only inside [line]. */
    suspend fun read(strips: List<Strip>, name: String): List<LensProtocol.Result> {
        val mine = strips.map { Waiting(it, name) }; val full = ArrayList<List<Waiting>>()
        synchronized(this) {
            for (w in mine) {
                if (w.strip.alone) { full.add(listOf(w)); continue }
                val q = open.getOrPut(w.strip.of) { ArrayList() }
                if (q.size >= MOST || q.isNotEmpty() && q.sumOf { it.strip.p.h + SubtitlePage.GAP } + w.strip.p.h > LensProtocol.MAX_DIMENSION) { full.add(q.toList()); q.clear() }
                q.add(w)
            }
        }
        full.forEach { send(it) }
        rest()
        try {
            // a line that takes long to come does not hold the others for ever
            if (withTimeoutOrNull(WAIT_MS) { mine.forEach { it.got.join() } } == null)
                synchronized(this) { open.values.filter { q -> q.any { it in mine } }.map { q -> q.toList().also { q.clear() } } }.forEach { send(it) }
            return mine.map { it.got.await() }
        } finally {
            synchronized(this) { busy++ }
        }
    }

    private fun send(them: List<Waiting>) {
        scope.launch {
            try {
                val (image, bands) = drawing.withPermit { drawn(them) }
                val got = room.withPermit { reader.read(image, bands) }
                sent.incrementAndGet(); strips.addAndGet(them.size)
                them.forEachIndexed { i, q -> q.got.complete(got[i]) }
            } catch (e: Throwable) {
                // (one request cut short is not the job stopped: the lines that wait for it are not cancelled by it)
                val why = if (e is kotlinx.coroutines.CancellationException) java.io.IOException("انقطع الطلب", e) else e
                them.forEach { it.got.completeExceptionally(why) }
            }
        }
    }

    /** The strips one under another, a white band between them, as the picture of a request; and where each is in it (y0, y1, its width). */
    private fun drawn(them: List<Waiting>): Pair<PreparedImage, List<IntArray>> {
        val w = them.maxOf { it.strip.p.w }; val h = them.sumOf { it.strip.p.h } + SubtitlePage.GAP * (them.size - 1)
        val all = IntArray(w * h) { -1 }; var y = 0
        val bands = them.map { q ->
            val p = q.strip.p
            for (r in 0 until p.h) System.arraycopy(p.argb, r * p.w, all, (y + r) * w, p.w)
            intArrayOf(y, y + p.h, p.w).also { y += p.h + SubtitlePage.GAP }
        }
        val made = SubtitlePage.fitted(Pixels(all, w, h)); val k = made.h.toFloat() / h
        val name = them.first().name + (if (them.size > 1) " (+${them.size - 1})" else "") + KINDS[them.first().strip.of]
        return (views.jpeg(made, 95, name) ?: throw OcrError.Failed("تعذر رسم الصورة")) to bands.map { b -> IntArray(3) { Math.round(b[it] * k) } }
    }

    override fun close() { scope.cancel() }

    companion object {
        private const val MOST = 8
        /** On a phone that takes seconds over a line's pages, a request waits for as many lines as on a fast one: the others are made meanwhile. */
        private const val WAIT_MS = 8_000L
        // the kinds of strips: the networks' page and the closed shapes', each with its tashkeel and without it, and the picture; and either page with letters that lean put upright
        const val NET = 0; const val NET_BARE = 1; const val SHAPES = 2; const val SHAPES_BARE = 3; const val PICTURE = 4; const val NET_UPRIGHT = 5; const val SHAPES_UPRIGHT = 6
        private val KINDS = arrayOf(" [النص بالشكل]", " [النص بالشكل، بلا تشكيل]", " [النص باللون]", " [النص باللون، بلا تشكيل]", " [الصورة]", " [النص بالشكل، بعد تعديل ميله]", " [النص باللون، بعد تعديل ميله]")

        /** Lines at work at once: enough to fill requests while others are answered, and no more than the app's memory takes (some ten megabytes a line). */
        val LINES: Int get() = (Runtime.getRuntime().maxMemory() / (12L shl 20)).toInt().coerceIn(6, 24)
    }
}
