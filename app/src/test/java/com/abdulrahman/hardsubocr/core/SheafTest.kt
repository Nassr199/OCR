package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 3.0.52: several lines of a video in one request ([Sheaf]): each gets what was read of its own strip, and none is held up. */
class SheafTest {
    /** A reader that says of each strip its first pixel, which is its line's number; the pictures are never encoded. */
    private class Reader(val slow: Long = 0, val fails: (Int) -> Boolean = { false }) {
        val pictures = java.util.concurrent.ConcurrentHashMap<String, Pixels>()
        val requests = java.util.Collections.synchronizedList(ArrayList<List<Int>>())
        val names = java.util.Collections.synchronizedList(ArrayList<String>())
        val views = object : ImageResampler {
            override fun view(image: PreparedImage, x0: Int, y0: Int, x1: Int, y1: Int, scale: Float): PreparedImage? = null
            override fun jpeg(p: Pixels, quality: Int, name: String): PreparedImage {
                val key = "$name#${pictures.size}#${System.nanoTime()}"; pictures[key] = p
                return PreparedImage(ByteArray(0), "image/jpeg", p.w, p.h, key)
            }
        }
        val sheaf = Sheaf(views, { image, bands ->
            val p = pictures.getValue(image.name); val n = bands.map { p.argb[(it[0] + 1) * p.w + 1] and 0xFFFFFF }
            requests.add(n); names.add(image.name.substringBefore('#')); if (slow > 0) delay(slow)
            if (fails(n[0])) throw java.io.IOException("no answer")
            n.map { LensProtocol.Result(listOf(LensProtocol.Paragraph(listOf(LensProtocol.Line("$it", null, emptyList())), null)), "ar", null) }
        }, 4)
        suspend fun line(k: Int, kind: Int = Sheaf.NET, h: Int = 100): String = sheaf.read(listOf(strip(k, kind, h)), "l$k").single().lines.single().text
        fun strip(k: Int, kind: Int, h: Int = 100) = Sheaf.Strip(Pixels(IntArray(300 * h) { 0xFF000000.toInt() or k }, 300, h), kind)
    }

    /** (A line makes its pages first: meanwhile the others come.) */
    @Test fun lines_share_requests_and_each_gets_its_own() {
        val r = Reader(slow = 20)
        val got = runBlocking { (1..20).map { k -> async(Dispatchers.Default) { r.sheaf.line { delay(30); r.line(k) } } }.awaitAll() }
        assertEquals((1..20).map { "$it" }, got)
        assertEquals((1..20).toList(), r.requests.flatten().sorted())
        assertTrue("${r.requests.size} requests", r.requests.size < 20)
        assertTrue(r.requests.all { it.size <= 8 })
        assertEquals(20, r.sheaf.strips.get()); assertEquals(r.requests.size, r.sheaf.sent.get())
    }

    /** One line alone, and the last ones of a video, are not held for others that are not coming. */
    @Test fun a_line_alone_is_read_at_once() {
        val r = Reader(); val t = System.nanoTime()
        assertEquals("7", runBlocking { r.sheaf.line { r.line(7) } })
        assertTrue((System.nanoTime() - t) / 1_000_000 < 1_500)
        assertEquals("l7 [النص بالشكل]", r.names.single())
    }

    /** The two pages of a line are in two requests, each with other lines' pages of its kind. */
    @Test fun two_pages_of_a_line_are_never_in_one_request() {
        val r = Reader(slow = 10)
        runBlocking {
            (1..12).map { k -> async(Dispatchers.Default) { r.sheaf.line {
                delay(30); val two = r.sheaf.read(listOf(r.strip(k, Sheaf.SHAPES_BARE), r.strip(k, Sheaf.NET)), "l$k").map { it.lines.single().text }
                assertEquals(listOf("$k", "$k"), two)
            } } }.awaitAll()
        }
        for (q in r.requests) assertEquals("$q", q.size, q.toSet().size)
        assertEquals(24, r.requests.sumOf { it.size })
    }

    @Test fun a_request_is_no_higher_than_a_reader_takes_it() {
        val r = Reader(slow = 10)
        runBlocking { (1..9).map { k -> async(Dispatchers.Default) { r.sheaf.line { delay(30); r.line(k, h = 600) } } }.awaitAll() }
        assertTrue(r.requests.toString(), r.requests.all { it.size <= 2 })
        assertTrue(r.pictures.values.all { it.h <= LensProtocol.MAX_DIMENSION && it.w <= LensProtocol.MAX_DIMENSION })
    }

    /** A request that fails fails for its own lines, which ask again; the others are read. */
    @Test fun a_request_that_fails_is_its_lines_own() {
        var once = true
        val r = Reader(fails = { it == 3 && once.also { _ -> once = false } })
        val got = runBlocking {
            (1..6).map { k -> async(Dispatchers.Default) {
                var text: String? = null
                for (t in 0..2) try { text = r.sheaf.line { delay(20); r.line(k) }; break } catch (e: java.io.IOException) { delay(5) }
                text
            } }.awaitAll()
        }
        assertEquals((1..6).map { "$it" }, got)
    }

    @Test fun a_line_that_stops_leaves_the_rest_to_go_on() {
        val r = Reader()
        runBlocking {
            val bad = async(Dispatchers.Default) { runCatching { r.sheaf.line { delay(30); error("no page") } }.isFailure }
            val good = async(Dispatchers.Default) { r.sheaf.line { r.line(5) } }
            assertEquals("5", good.await()); assertTrue(bad.await())
        }
        r.sheaf.close()
        try { runBlocking { kotlinx.coroutines.withTimeout(400) { r.sheaf.line { r.line(6) } } }; fail("closed") } catch (e: kotlinx.coroutines.TimeoutCancellationException) { }
    }
}
