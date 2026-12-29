package com.abdulrahman.hardsubocr

import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.FilmKind
import com.abdulrahman.hardsubocr.video.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.58: which films are read through FFmpeg, by the first bytes of their files and the head of their picture; and what these are called. */
class FilmKindTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }
    private fun text(s: String) = ByteArray(s.length) { s[it].code.toByte() }

    @Test
    fun files_android_has_no_reader_for() {
        assertTrue("AVI", FilmKind.foreign(text("RIFF\u00F0\u0012\u0034\u0005AVI LIST")))
        assertTrue("WMV", FilmKind.foreign(bytes(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11, 0xA6, 0xD9)))
        assertTrue("RMVB", FilmKind.foreign(text(".RMF\u0000\u0000\u0000\u0012")))
        assertTrue("FLV", FilmKind.foreign(bytes(0x46, 0x4C, 0x56, 1, 5, 0, 0, 0, 9)))
        assertTrue("OGM", FilmKind.foreign(text("OggS\u0000\u0002")))
    }

    @Test
    fun files_the_phone_reads() {
        assertFalse("MP4", FilmKind.foreign(text("\u0000\u0000\u0000\u0020ftypisom")))
        assertFalse("MKV", FilmKind.foreign(bytes(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42, 0x86, 0x81)))
        assertFalse("WAV is no AVI", FilmKind.foreign(text("RIFF\u0010\u0000\u0000\u0000WAVEfmt ")))
        assertFalse("cut short", FilmKind.foreign(text("RIFF")))
        assertFalse("empty", FilmKind.foreign(ByteArray(0)))
    }

    @Test
    fun ten_bit_h264_is_beyond_a_phone() {
        val hi10 = bytes(0, 0, 0, 1, 0x67, 110, 0, 0x33, 0xAC)
        val high = bytes(0, 0, 0, 1, 0x67, 100, 0, 0x28, 0xAC)
        assertEquals(110, FilmKind.profile(hi10)); assertEquals(100, FilmKind.profile(high))
        assertTrue(FilmKind.beyond(FilmKind.profile(hi10))); assertFalse(FilmKind.beyond(FilmKind.profile(high)))
        assertEquals("another part before it", 122, FilmKind.profile(bytes(0, 0, 0, 1, 9, 0x10, 0, 0, 1, 0x27, 122, 0, 1)))
        assertEquals(0, FilmKind.profile(bytes(0, 0, 0, 1))); assertEquals(0, FilmKind.profile(ByteArray(0)))
        for (p in listOf(66, 77, 88, 100, 0)) assertFalse("$p", FilmKind.beyond(p))
    }

    @Test
    fun names_people_know() {
        for ((codec, four, name) in listOf(
            Triple("mpeg4", "XVID", "XviD"), Triple("mpeg4", "xvid", "XviD"), Triple("mpeg4", "DIVX", "DivX"), Triple("mpeg4", "DX50", "DivX 5"), Triple("mpeg4", "FMP4", "MPEG-4"), Triple("mpeg4", "", "MPEG-4"),
            Triple("msmpeg4v3", "DIV3", "DivX 3"), Triple("msmpeg4v3", "MP43", "MS-MPEG-4 V3"), Triple("wmv3", "WMV3", "WMV 9"), Triple("vc1", "WVC1", "VC-1"), Triple("rv40", "RV40", "RealVideo 9"),
            Triple("h264", "H264", "H.264"), Triple("mpeg2video", "", "MPEG-2"), Triple("theora", "", "Theora"), Triple("flv1", "", "Sorenson Spark"), Triple("vp6f", "", "VP6"), Triple("zmbv", "ZMBV", "ZMBV")
        )) assertEquals(name, FilmKind.name(codec, four))
    }

    @Test
    fun what_the_file_says() {
        val f = Film.facts("mpeg4\tXVID\t640\t480\t24000\t1001\t15\t8\t2\t0\tavi".toByteArray())!!
        assertEquals("mpeg4", f.codec); assertEquals("XVID", f.letters); assertEquals(640, f.width); assertEquals(480, f.height)
        assertEquals(23.976, f.fps, 0.001); assertEquals(8, f.bits); assertEquals(0, f.rotation); assertEquals("avi", f.container)
        assertEquals("no rate said", 0.0, Film.facts("h264\t\t640\t480\t0\t0\t110\t10\t1\t90\tmatroska,webm".toByteArray())!!.fps, 0.0)
        assertNull(Film.facts(null)); assertNull(Film.facts(ByteArray(0)))
    }

    @Test
    fun room_for_a_frame() {
        assertEquals(640 * 480 * 3 / 2, Film.room(640, 480))
        assertEquals("a side of an odd number", 5 * 3 + 2 * 3 * 2, Film.room(5, 3))
    }

    @Test
    fun the_card_says_the_name() {
        assertEquals("XviD", VideoInfo(0, 640, 480, 0, 23.976f, "ffmpeg/mpeg4", called = "XviD").codec)
        assertEquals("H.264 10-bit", VideoInfo(0, 1280, 720, 0, 23.976f, "ffmpeg/h264", deep = true, called = "H.264").codec)
        assertEquals("H.264", VideoInfo(0, 1280, 720, 0, 23.976f, "video/avc").codec)
    }
}
