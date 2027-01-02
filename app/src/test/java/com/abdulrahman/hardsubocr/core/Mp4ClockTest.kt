package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The first picture's time in an MP4, from boxes made here byte by byte. */
class Mp4ClockTest {
    private fun n(v: Long, bytes: Int = 4) = ByteArray(bytes) { (v shr (8 * (bytes - 1 - it))).toByte() }
    private fun cat(vararg p: ByteArray) = ByteArrayOutputStream().also { o -> p.forEach { o.write(it) } }.toByteArray()
    private fun box(type: String, vararg inside: ByteArray): ByteArray { val b = cat(*inside); return cat(n(8L + b.size), type.toByteArray(Charsets.ISO_8859_1), b) }

    /** Media header of [scale] ticks a second, its dates in eight bytes each when [wide]. */
    private fun header(type: String, scale: Long, wide: Boolean) = if (wide) box(type, n(1L shl 24), n(0, 8), n(0, 8), n(scale), n(0, 8), n(0)) else box(type, n(0), n(0), n(0), n(scale), n(0), n(0))

    /** An edit list: length (in the film's ticks) and start (in the track's; -1 for nothing shown) of each edit. */
    private fun edits(wide: Boolean, vararg e: LongArray) = box("edts", box("elst", n(if (wide) 1L shl 24 else 0), n(e.size.toLong()),
        *e.map { if (wide) cat(n(it[0], 8), n(it[1], 8), n(65536)) else cat(n(it[0]), n(it[1]), n(65536)) }.toTypedArray()))

    private fun track(kind: String, scale: Long, stamp: Long?, edits: ByteArray?, wide: Boolean = false, pictures: Long = 100) = box("trak", box("tkhd", ByteArray(84)),
        *listOfNotNull(edits).toTypedArray(),
        box("mdia", header("mdhd", scale, wide), box("hdlr", n(0), n(0), kind.toByteArray(), ByteArray(12), byteArrayOf(0)),
            box("minf", box("vmhd", ByteArray(12)), box("stbl", box("stsd", ByteArray(40)),
                if (pictures > 0) box("stts", n(0), n(1), n(pictures), n(1001)) else box("stts", n(0), n(0)),
                *listOfNotNull(stamp?.let { box("ctts", n(0), n(2), n(1), n(it), n(1), n(it + 4004)) }).toTypedArray()))))

    private fun film(vararg tracks: ByteArray, wide: Boolean = false) = box("moov", header("mvhd", 1000, wide), *tracks)
    private val kind = box("ftyp", "isom".toByteArray(), n(512))
    private fun first(vararg parts: ByteArray): Mp4Clock.First? {
        val f = cat(*parts)
        return Mp4Clock.first(f.size.toLong()) { at, k -> f.copyOfRange(minOf(at, f.size.toLong()).toInt(), minOf(at + k, f.size.toLong()).toInt()) }
    }

    @Test
    fun the_edit_list_takes_back_what_the_frames_are_reordered_by() {
        val sound = track("soun", 48000, null, edits(false, longArrayOf(1000, 1024)))
        for (wide in listOf(false, true)) {
            val f = first(kind, film(sound, track("vide", 24000, 2002, edits(wide, longArrayOf(1000, 2002)), wide), wide = wide), box("mdat", ByteArray(64)))!!
            assertEquals(83417, f.stampUs); assertEquals(83417, f.cutUs); assertEquals(0, f.shownUs)
            assertEquals("Android 8 and 9 give the stamp", 83416, Mp4Clock.late(f, 83416))
            assertEquals("later ones follow the list", 0, Mp4Clock.late(f, 0))
            assertEquals("no way a reader can go wrong", 0, Mp4Clock.late(f, 41708))
        }
    }

    @Test
    fun a_file_that_says_nothing_is_left_alone() {
        val plain = first(kind, film(track("vide", 24000, 2002, null)))!!
        assertEquals(83417, plain.shownUs); assertEquals(0, Mp4Clock.late(plain, 83417))
        assertEquals(0, first(kind, film(track("vide", 24000, null, null)))!!.shownUs)
        assertEquals("nothing known", 0, Mp4Clock.late(null, 83417))
        assertNull("no picture in it", first(kind, film(track("soun", 48000, null, null))))
        assertNull("its times are in its fragments", first(kind, film(track("vide", 24000, 2002, null, pictures = 0))))
        assertNull("Matroska", first(cat(n(0x1A45DFA3), ByteArray(200))))
        assertNull(first(ByteArray(0)))
        val whole = cat(kind, film(track("vide", 24000, 2002, edits(false, longArrayOf(1000, 2002)))))
        for (cut in listOf(whole.size - 1, whole.size / 2, 40, 9)) assertNull("cut at $cut", first(whole.copyOf(cut)))
    }

    @Test
    fun the_film_may_come_after_the_pictures_and_in_a_large_box() {
        val large = cat(n(1), "mdat".toByteArray(), n(16L + 500, 8), ByteArray(500))
        val f = first(kind, box("free"), large, film(track("vide", 16000, 667, edits(false, longArrayOf(1000, 667)))))!!
        assertEquals(41688, f.stampUs); assertEquals(41687, Mp4Clock.late(f, 41687))
        // the last box may run to the end of the file
        val open = film(track("vide", 16000, 667, edits(false, longArrayOf(1000, 667)))).also { for (i in 0..3) it[i] = 0 }
        assertEquals(0, first(kind, open)!!.shownUs)
    }

    @Test
    fun a_picture_that_waits_and_one_before_the_beginning() {
        // half a second of nothing, then the pictures
        val waits = first(kind, film(track("vide", 24000, 2002, edits(false, longArrayOf(500, -1), longArrayOf(1000, 2002)))))!!
        assertEquals(500_000, waits.shownUs)
        assertEquals("the stamp as it stands", 83417L - 500_000, Mp4Clock.late(waits, 83417))
        assertEquals("the list without its wait", -500_000, Mp4Clock.late(waits, 0))
        // cut between two key frames: the pictures from the first of them on are there, and shown from 2 s on
        val cut = first(kind, film(track("vide", 24000, 2002, edits(false, longArrayOf(1000, 48000 + 2002)))))!!
        assertEquals(-2_000_000, cut.shownUs)
        assertEquals(83417L + 2_000_000, Mp4Clock.late(cut, 83417))
        assertEquals("a reader that stops at 0", 2_000_000, Mp4Clock.late(cut, 0))
        assertEquals(0, Mp4Clock.late(cut, -2_000_000))
    }
}
