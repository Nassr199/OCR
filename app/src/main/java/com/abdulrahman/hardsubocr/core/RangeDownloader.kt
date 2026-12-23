package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/** One answer to an HTTP GET with a byte range: its status, its Content-Range, its body. */
interface RangeBody : Closeable {
    /** 206 for a range, 200 when the server sent the whole file. */
    val status: Int
    /** "bytes 0-0/935768736", or null. */
    val contentRange: String?
    /** The body's length, -1 when not given. */
    val contentLength: Long
    /** Reads into [buf]: the count, -1 at the end. */
    fun read(buf: ByteArray): Int
}

/** Opens [url] for the bytes [from] to [to] (inclusive; -1: to the end). Network errors are IOExceptions. */
fun interface RangeSource {
    fun open(url: String, from: Long, to: Long): RangeBody
}

/**
 * 3.0.48: a model file downloaded over several connections at once, each asking for its own part of the file.
 *
 * Android's download manager reads a file over one connection, and a single connection to Hugging Face's CDN is
 * capped well below a fast line: measured from the workspace on PaddleOCR-VL's file, one connection gave 20–27 MB/s,
 * four at once 83 MB/s, eight about 128 MB/s. How fast the system's one connection goes also depends on the phone's
 * own download manager, so two phones on the same Wi-Fi got very different speeds.
 *
 * The file is cut into [chunkBytes] pieces that the workers take in turn (a slow connection holds one piece, not a
 * quarter of the file). Each piece is written at its place in the file. 3.0.49: it starts with [connections] workers
 * and, every [probeMs], adds two more while the speed still grows by a tenth, up to [maxConnections]: as many
 * connections as the line and the server give speed for, and no more. Which pieces are complete is kept next
 * to the file ([partsFile]), so a download stopped by the network, by the system or by the app going away continues
 * where it stopped. A server that does not answer ranges gets one ordinary download.
 */
class RangeDownloader(
    private val source: RangeSource,
    private val connections: Int = 6,
    private val chunkBytes: Long = 8L shl 20,
    private val retries: Int = 8,
    private val retryPauseMs: Long = 1_500,
    private val maxConnections: Int = 16,
    private val probeMs: Long = 2_000
) {
    /** Bytes written so far, the file's size (-1 until known), and the connections open now, read by the display. */
    class Progress {
        val done = AtomicLong(0)
        @Volatile var total: Long = -1
        val connections = java.util.concurrent.atomic.AtomicInteger(0)
    }

    class Failed(message: String) : IOException(message)

    /** The answers being read now: [abort] closes them, so a stop does not wait for a blocked read. */
    private val open = java.util.concurrent.ConcurrentHashMap.newKeySet<RangeBody>()
    @Volatile private var aborted = false

    /** Stops at once: every connection is closed (the download's coroutine is cancelled by its owner). */
    fun abort() {
        aborted = true
        for (b in open.toList()) runCatching { b.close() }
    }

    /** Opens a range and keeps it in [open]; a busy server (429, 5xx) is an IOException, so it is asked again. */
    private fun openRange(url: String, from: Long, to: Long): RangeBody {
        if (aborted) throw kotlinx.coroutines.CancellationException("stopped")
        val b = source.open(url, from, to)
        if (b.status == 429 || b.status in 500..599) { runCatching { b.close() }; throw IOException(statusText(b.status)) }
        open.add(b)
        if (aborted) { open.remove(b); runCatching { b.close() }; throw kotlinx.coroutines.CancellationException("stopped") }
        return b
    }

    private fun closeRange(b: RangeBody) { open.remove(b); runCatching { b.close() } }

    /** Where the complete pieces of [dest] are listed while it downloads. */
    fun partsFile(dest: File) = File(dest.path + ".parts")

    suspend fun download(url: String, dest: File, progress: Progress = Progress()) = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val probe = retrying("الطلب الأول") { openRange(url, 0, 0) }
        val total: Long
        val ranged: Boolean
        try {
            total = when (probe.status) {
                206 -> rangeTotal(probe.contentRange) ?: -1
                200 -> probe.contentLength
                else -> throw Failed(statusText(probe.status))
            }
            ranged = probe.status == 206 && total > 0
        } finally {
            closeRange(probe)
        }
        progress.total = total
        if (!ranged) { single(url, dest, progress); return@withContext }

        val parts = partsFile(dest)
        val count = ((total + chunkBytes - 1) / chunkBytes).toInt()
        val done = readParts(parts, total, count, dest)
        if (done == null) {
            // a new download: the file at its full size, every piece to fetch
            dest.delete()
            RandomAccessFile(dest, "rw").use { it.setLength(total) }
            writeParts(parts, total, emptySet())
        }
        val complete = java.util.Collections.synchronizedSet(HashSet(done ?: emptySet()))
        progress.done.set(complete.sumOf { pieceSize(it, total) })
        val queue = ConcurrentLinkedQueue((0 until count).filter { it !in complete })
        RandomAccessFile(dest, "rw").use { raf ->
            val channel = raf.channel
            coroutineScope {
                val workers = java.util.concurrent.atomic.AtomicInteger(0)
                fun spawn() {
                    workers.incrementAndGet()
                    progress.connections.incrementAndGet()
                    launch {
                        try {
                            val buf = ByteArray(256 shl 10)
                            while (true) {
                                val i = queue.poll() ?: break
                                fetch(url, i, total, channel, buf, progress)
                                complete.add(i)
                                synchronized(complete) { writeParts(parts, total, HashSet(complete)) }
                            }
                        } finally {
                            workers.decrementAndGet()
                            progress.connections.decrementAndGet()
                        }
                    }
                }
                repeat(minOf(connections, queue.size)) { spawn() }
                // more connections while they still bring speed
                launch {
                    var best = 0.0
                    var lastDone = progress.done.get()
                    var lastAt = System.nanoTime()
                    while (queue.isNotEmpty() && workers.get() in 1 until maxConnections) {
                        delay(probeMs)
                        val now = System.nanoTime()
                        val done = progress.done.get()
                        val rate = (done - lastDone) / ((now - lastAt) / 1e9).coerceAtLeast(1e-3)
                        lastDone = done; lastAt = now
                        if (rate <= best * 1.10) break
                        best = rate
                        repeat(minOf(2, maxConnections - workers.get(), queue.size)) { spawn() }
                    }
                }
            }
        }
        parts.delete()
    }

    private fun pieceSize(i: Int, total: Long): Long = minOf(total, (i + 1) * chunkBytes) - i * chunkBytes

    /** One piece, written at its place; a dropped connection continues from the last byte written. */
    private suspend fun fetch(url: String, i: Int, total: Long, channel: java.nio.channels.FileChannel, buf: ByteArray, progress: Progress) {
        val end = minOf(total, (i + 1) * chunkBytes) - 1
        var pos = i * chunkBytes
        var failures = 0
        while (pos <= end) {
            coroutineContext.ensureActive()
            try {
                val body = openRange(url, pos, end)
                try {
                    if (body.status != 206) throw Failed(if (body.status == 200) "الخادم لا يقبل التنزيل بالأجزاء" else statusText(body.status))
                    val start = rangeStart(body.contentRange)
                    if (start != pos) throw IOException("the server sent bytes from $start, $pos was asked")
                    while (pos <= end) {
                        coroutineContext.ensureActive()
                        val n = body.read(buf)
                        if (n < 0) break
                        val keep = minOf(n.toLong(), end - pos + 1).toInt()
                        val bb = ByteBuffer.wrap(buf, 0, keep)
                        var at = pos
                        while (bb.hasRemaining()) at += channel.write(bb, at)
                        pos += keep
                        progress.done.addAndGet(keep.toLong())
                        failures = 0
                    }
                } finally {
                    closeRange(body)
                }
                if (pos <= end) throw IOException("the connection ended early")
            } catch (e: Failed) {
                throw e
            } catch (e: IOException) {
                if (++failures > retries) throw Failed("انقطع الاتصال أثناء التنزيل (${e.message})")
                delay(retryPauseMs * failures)
            }
        }
    }

    /** A server without ranges: one connection, from the start. */
    private suspend fun single(url: String, dest: File, progress: Progress) {
        var failures = 0
        while (true) {
            coroutineContext.ensureActive()
            progress.done.set(0)
            try {
                val body = openRange(url, 0, -1)
                try {
                    if (body.status != 200 && body.status != 206) throw Failed(statusText(body.status))
                    if (progress.total <= 0) progress.total = body.contentLength
                    dest.outputStream().buffered(1 shl 20).use { out ->
                        val buf = ByteArray(256 shl 10)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = body.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            progress.done.addAndGet(n.toLong())
                        }
                    }
                } finally {
                    closeRange(body)
                }
                if (progress.total > 0 && dest.length() != progress.total) throw IOException("the connection ended early")
                return
            } catch (e: Failed) {
                throw e
            } catch (e: IOException) {
                if (++failures > retries) throw Failed("انقطع الاتصال أثناء التنزيل (${e.message})")
                delay(retryPauseMs * failures)
            }
        }
    }

    private suspend fun <T> retrying(what: String, block: () -> T): T {
        var failures = 0
        while (true) {
            coroutineContext.ensureActive()
            try {
                return block()
            } catch (e: IOException) {
                if (++failures > retries) throw Failed("تعذّر الاتصال بالخادم: $what (${e.message})")
                delay(retryPauseMs * failures)
            }
        }
    }

    /** The pieces already complete, or null when there is nothing to continue (another size, a missing file). */
    private fun readParts(parts: File, total: Long, count: Int, dest: File): Set<Int>? {
        if (!parts.isFile || !dest.isFile || dest.length() != total) return null
        val lines = runCatching { parts.readLines() }.getOrNull() ?: return null
        if (lines.size < 3 || lines[0] != "v1" || lines[1] != "$total $chunkBytes") return null
        return lines[2].split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0 until count }.toSet()
    }

    private fun writeParts(parts: File, total: Long, done: Set<Int>) {
        val tmp = File(parts.path + ".tmp")
        tmp.writeText("v1\n$total $chunkBytes\n${done.sorted().joinToString(",")}\n")
        if (!tmp.renameTo(parts)) { parts.delete(); tmp.renameTo(parts) }
    }

    companion object {
        /** The bytes of [dest] already complete, read from its parts file (a paused download); null without one. */
        fun doneOnDisk(dest: File): Long? {
            val parts = File(dest.path + ".parts")
            val lines = runCatching { parts.readLines() }.getOrNull() ?: return null
            if (lines.size < 3 || lines[0] != "v1") return null
            val (total, chunk) = lines[1].split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 } ?: return null
            return lines[2].split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                .sumOf { i -> (minOf(total, (i + 1) * chunk) - i * chunk).coerceAtLeast(0) }
        }

        /** "bytes 0-0/935768736" → 935768736. */
        fun rangeTotal(contentRange: String?): Long? = contentRange?.substringAfterLast('/', "")?.trim()?.toLongOrNull()

        /** "bytes 1024-2047/4096" → 1024. */
        fun rangeStart(contentRange: String?): Long? =
            contentRange?.trim()?.removePrefix("bytes")?.trim()?.substringBefore('-')?.trim()?.toLongOrNull()

        fun statusText(code: Int): String = when (code) {
            401, 403 -> "الخادم رفض الطلب ($code): الرابط يحتاج إذنًا أو انتهت صلاحيته"
            404 -> "الملف غير موجود على الخادم (404)"
            416 -> "الخادم رفض الجزء المطلوب (416)"
            429 -> "الخادم مزدحم (429) — أعد المحاولة بعد قليل"
            else -> "الخادم أعاد $code"
        }
    }
}
