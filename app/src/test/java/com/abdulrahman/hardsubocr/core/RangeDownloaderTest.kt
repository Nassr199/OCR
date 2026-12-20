package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * 3.0.48: the model downloader over several connections (measured on Hugging Face from the workspace: Nuqta's
 * 560 MB file, SHA-256 matching, 1 connection 14.5 MB/s on its vision file against 46.8 MB/s on 6, stopped and
 * continued intact). Here: a server in memory that answers ranges, drops connections, or ignores ranges.
 */
class RangeDownloaderTest {

    private val data = Random(7).nextBytes(5_000_003)

    /** A server holding [data]: ranges (or the whole file when [ranges] is false); [drop] cuts a body after that many bytes. */
    private inner class Server(val ranges: Boolean = true, val drop: (Int) -> Int? = { null }, val status: Int? = null) : RangeSource {
        val opened = AtomicInteger()
        override fun open(url: String, from: Long, to: Long): RangeBody {
            val n = opened.incrementAndGet()
            val st = status
            if (st != null) return body(st, null, ByteArray(0), null)
            if (!ranges) return body(200, null, data, null)
            val end = if (to < 0) data.size - 1L else minOf(to, data.size - 1L)
            val part = data.copyOfRange(from.toInt(), end.toInt() + 1)
            return body(206, "bytes $from-$end/${data.size}", part, drop(n))
        }

        private fun body(status: Int, range: String?, bytes: ByteArray, cutAfter: Int?) = object : RangeBody {
            var at = 0
            override val status = status
            override val contentRange = range
            override val contentLength = bytes.size.toLong()
            override fun read(buf: ByteArray): Int {
                if (cutAfter != null && at >= cutAfter) throw IOException("connection reset")
                if (at >= bytes.size) return -1
                val n = minOf(buf.size, bytes.size - at, if (cutAfter != null) cutAfter - at else Int.MAX_VALUE)
                System.arraycopy(bytes, at, buf, 0, n)
                at += n
                return n
            }
            override fun close() {}
        }
    }

    private fun tmp(): File = Files.createTempDirectory("dl").toFile().let { File(it, "model.gguf") }

    private fun downloader(s: RangeSource) = RangeDownloader(s, connections = 4, chunkBytes = 300_000, retryPauseMs = 1)

    @Test
    fun rangesGiveTheWholeFile() {
        val f = tmp()
        val p = RangeDownloader.Progress()
        val d = downloader(Server())
        runBlocking { d.download("u", f, p) }
        assertArrayEquals(data, f.readBytes())
        assertEquals(data.size.toLong(), p.done.get())
        assertEquals(data.size.toLong(), p.total)
        assertFalse(d.partsFile(f).exists())
    }

    @Test
    fun droppedConnectionsContinueFromTheLastByte() {
        val f = tmp()
        // every third answer is cut after 70 000 bytes
        val s = Server(drop = { n -> if (n % 3 == 0) 70_000 else null })
        runBlocking { downloader(s).download("u", f) }
        assertArrayEquals(data, f.readBytes())
    }

    @Test
    fun aStoppedDownloadContinuesWithThePiecesItHas() {
        val f = tmp()
        val d = downloader(Server())
        // a first download that gave 5 pieces, as the parts file a stopped download leaves
        runBlocking { d.download("u", f) }
        val parts = d.partsFile(f)
        val good = f.readBytes()
        // spoil the pieces not listed as complete, and list 0..4 as complete
        val spoiled = good.copyOf().also { for (i in 1_500_000 until it.size) it[i] = 0 }
        f.writeBytes(spoiled)
        parts.writeText("v1\n${data.size} 300000\n0,1,2,3,4\n")
        val s = Server()
        runBlocking { downloader(s).download("u", f) }
        assertArrayEquals(data, f.readBytes())
        // the probe and the 12 pieces missing (17 in all, 5 kept)
        assertEquals(1 + 12, s.opened.get())
    }

    @Test
    fun aServerWithoutRangesGetsOneDownload() {
        val f = tmp()
        val p = RangeDownloader.Progress()
        runBlocking { downloader(Server(ranges = false)).download("u", f, p) }
        assertArrayEquals(data, f.readBytes())
        assertEquals(data.size.toLong(), p.done.get())
    }

    @Test
    fun aMissingFileFailsWithItsReason() {
        try {
            runBlocking { downloader(Server(status = 404)).download("u", tmp()) }
            fail("no error")
        } catch (e: RangeDownloader.Failed) {
            assertTrue(e.message!!.contains("404"))
        }
    }

    @Test
    fun contentRangeIsRead() {
        assertEquals(935768736L, RangeDownloader.rangeTotal("bytes 0-0/935768736"))
        assertEquals(1024L, RangeDownloader.rangeStart("bytes 1024-2047/4096"))
    }
}
