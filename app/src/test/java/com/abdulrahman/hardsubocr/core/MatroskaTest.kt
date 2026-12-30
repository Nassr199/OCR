package com.abdulrahman.hardsubocr.core

import com.abdulrahman.hardsubocr.core.MkvFilm.HEAD
import com.abdulrahman.hardsubocr.core.MkvFilm.cluster
import com.abdulrahman.hardsubocr.core.MkvFilm.file
import com.abdulrahman.hardsubocr.core.MkvFilm.film
import com.abdulrahman.hardsubocr.core.MkvFilm.line
import com.abdulrahman.hardsubocr.core.MkvFilm.num
import com.abdulrahman.hardsubocr.core.MkvFilm.packed
import com.abdulrahman.hardsubocr.core.MkvFilm.part
import com.abdulrahman.hardsubocr.core.MkvFilm.picture
import com.abdulrahman.hardsubocr.core.MkvFilm.text
import com.abdulrahman.hardsubocr.core.MkvFilm.track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.62: the subtitles inside a film (.mkv), of films written here part by part as the format has them. */
class MatroskaTest {
    private class Held(private val b: ByteArray) : Bytes {
        override val size = b.size.toLong(); var all = 0L
        override fun read(at: Long, to: ByteArray, from: Int, n: Int): Int { val k = minOf(n.toLong(), size - at).toInt(); if (k <= 0) return -1; System.arraycopy(b, at.toInt(), to, from, k); all += k; return k }
    }
    private fun open(b: ByteArray) = Matroska.open(Held(b))!!
    private fun Matroska.doc(k: Int = 0): SubDoc = tracks[k].let { subtitle(it, lines(it)!!)!! }
    private fun SubDoc.said() = entries.map { Triple(it.startMs, it.endMs, it.text) }

    // ---------------------------------------------------------------- what comes out

    @Test fun `an ASS track is its script again`() {
        // (in a film the lines lie by their times; in the script they were in another order)
        val m = open(film(
            listOf(film, track(3, "S_TEXT/ASS", part(0x63A2, HEAD.toByteArray()), text(0x22B59C, "ara"), text(0x536E, "كاملة"), num(0x88, 0), num(0x55AA, 1))),
            listOf(cluster(0, picture(0), line(3, 1_004, 2_001, "2,1,لافتة,,0,0,0,,{\\an8}المدينة")), cluster(2_000, picture(0), line(3, 500, 1_250, "0,0,حوار,أحمد,0,0,12,,هل رأيت\\Nإلى أين, ذهب؟"), line(3, 3_005, 995, "1,0,حوار,,0,0,0,,نعم")))
        ))
        val t = m.tracks.single()
        assertTrue(m.hasPicture); assertEquals(SubFormat.ASSA, t.format); assertEquals("ara", t.language); assertEquals("كاملة", t.title); assertFalse(t.default); assertTrue(t.forced); assertNull(t.count)
        val d = m.doc()
        assertEquals(SubFormat.ASSA, d.format)
        assertEquals(listOf(Triple(2_500L, 3_750L, "هل رأيت\nإلى أين, ذهب؟"), Triple(3_000L, 4_000L, "ملاحظة"), Triple(5_005L, 6_000L, "نعم"), Triple(1_004L, 3_005L, "{\\an8}المدينة")), d.said())
        assertEquals(listOf(false, true, false, false), d.entries.map { it.info!!.isComment }); assertEquals("لافتة", d.entries[3].info!!.extra); assertEquals(1, d.entries[3].info!!.layer); assertEquals("أحمد", d.entries[0].info!!.actor); assertEquals("12", d.entries[0].info!!.marginV)
        AssHead.parse(d.header!!).let { h -> assertEquals(1280 to 720, h.playRes); assertEquals(listOf("حوار", "لافتة"), h.styles.map { it.name }) }
        // written as a file and read again, the same lines
        val again = SubFormats.load(SubFormats.toText(d, "x"), "x.ass")
        assertEquals(d.entries.map { it.copy(startMs = AssTime.near(it.startMs), endMs = AssTime.near(it.endMs)) }, again.entries)
    }

    @Test fun `an older script comes as a new one`() {
        val old = "[Script Info]\nScriptType: v4.00\nPlayResX: 640\nPlayResY: 480\n\n[V4 Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, TertiaryColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, AlphaLevel, Encoding\nStyle: Old,Arial,28,16777215,65535,255,8388608,-1,0,1,2,1,6,20,30,15,0,178\n\n[Events]\nFormat: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
        val d = open(film(listOf(film, track(2, "S_TEXT/SSA", part(0x63A2, old.toByteArray()))), listOf(cluster(0, line(2, 1_000, 1_000, "0,0,Old,,0,0,0,,Yes"))))).doc()
        val h = AssHead.parse(d.header!!)
        assertEquals(640 to 480, h.playRes); assertTrue("ScriptType: v4.00+" in d.header!!); assertFalse("[V4 Styles]" in d.header!!)
        h.styles.single().let { s -> assertEquals("Old", s.name); assertEquals(8, s.alignment); assertEquals(0x800000, s.outline); assertTrue(s.bold) }
        assertEquals("Old", d.entries.single().info!!.extra); assertEquals("Yes", d.entries.single().text)
    }

    private fun encoding(vararg x: ByteArray) = part(0x6D80, part(0x6240, num(0x5031, 0), num(0x5032, 1), num(0x5033, 0), part(0x5034, *x)))

    @Test fun `SubRip, packed or not, and lines without a length`() {
        val m = open(film(
            listOf(film, track(2, "S_TEXT/UTF8", encoding(num(0x4254, 0))), track(3, "S_TEXT/UTF8", encoding(num(0x4254, 3), part(0x4255, "<i>".toByteArray()))), track(4, "S_TEXT/UTF8")),
            listOf(cluster(0, line(2, 1_000, 2_000, packed("سطر أول\r\nوثان".toByteArray())), line(3, 1_000, 500, "مائل</i>"), line(4, 1_000, null, "Yes"), line(4, 1_400, null, "A longer one, that takes its time to be read"), line(4, 9_000, null, "ok")))
        ))
        assertEquals(listOf(Triple(1_000L, 3_000L, "سطر أول\nوثان")), m.doc(0).said()); assertEquals("<i>مائل</i>", m.doc(1).said().single().third)
        assertEquals(listOf(1_000L to 1_400L, 1_400L to 1_400L + 35 * 1000 / 15, 9_000L to 10_000L), m.doc(2).said().map { it.first to it.second })
        // kept by a key: not to be read, and said so
        val shut = open(film(listOf(film, track(2, "S_TEXT/UTF8", part(0x6D80, part(0x6240, num(0x5033, 1))))), listOf(cluster(0)))); assertNull(shut.tracks.single().format); assertFalse(shut.tracks.single().pictures)
    }

    @Test fun `WebVTT with the places of its cues`() {
        val more = part(0x75A1, part(0xA6, num(0xEE, 1), text(0xA5, "line:20% align:start\ncue 7")))
        val m = open(film(listOf(film, track(2, "S_TEXT/WEBVTT", part(0x63A2, "WEBVTT\n\nSTYLE\n::cue { color: red }".toByteArray())), track(3, "D_WEBVTT/SUBTITLES")), listOf(cluster(0, line(2, 1_000, 2_000, "<b>Yes</b>".toByteArray(), more), line(3, 1_000, 2_000, "id\nline:20%\nYes\nNo")))))
        val d = m.doc(0)
        assertEquals(SubFormat.WEBVTT, d.format); assertTrue("::cue" in d.header!!); assertTrue(SubFormats.toText(d, "x").contains("00:00:01.000 --> 00:00:03.000 line:20% align:start\n<b>Yes</b>"))
        assertTrue(m.doc(1).entries.single().text.endsWith("Yes\nNo")); assertFalse("id" in m.doc(1).entries.single().text)
    }

    /** 200 clusters of a picture and a line. */
    private fun many() = List(200) { k -> cluster(k * 4_000L, picture(0, 60_000), line(2, 1_000, 2_000, "الكلام رقم $k من الفيلم"), picture(3_000, 60_000)) }
    private val one = listOf(film, track(2, "S_TEXT/UTF8"))
    private val lines = List(200) { k -> Triple(k * 4_000L + 1_000, k * 4_000L + 3_000, "الكلام رقم $k من الفيلم") }

    @Test fun `by the index a long film is read in a moment, and only where it can be trusted`() {
        val good = Held(film(one, many(), index = true, counts = mapOf(2 to 200))); val m = Matroska.open(good)!!
        assertEquals(200, m.tracks[0].count); assertTrue(m.indexed(m.tracks[0])); assertEquals("الكلام رقم 4 من الفيلم", m.samples()[2]); assertEquals(lines, m.doc().said())
        assertTrue("${good.all} of ${good.size}", good.all < good.size / 8)
        // no index; an index that lacks a line by the file's own count; one that says a wrong place; one of an unknown program, that tells no count
        for (b in listOf(film(one, many()), film(one, many(), index = true, counts = mapOf(2 to 201)), film(one, many(), index = true, counts = mapOf(2 to 200), broken = 150), film(one, many(), index = true))) assertEquals(lines, open(b).doc().said())
        assertFalse(open(film(one, many(), index = true, counts = mapOf(2 to 201))).let { it.indexed(it.tracks[0]) }); assertFalse(open(film(one, many(), index = true)).let { it.indexed(it.tracks[0]) })
        // of a program that has them all in it, and the film agrees
        assertTrue(open(film(one, many(), index = true, writer = "mkvmerge v60")).let { it.indexed(it.tracks[0]) })
        assertEquals("الكلام رقم 0 من الفيلم", open(film(one, many())).samples()[2])
    }

    @Test fun `of many languages each is trusted by itself, at one look for all`() {
        // thirty of them, in a film whose program tells no counts; one of them lacks some of its lines in the index
        val all = 2..31
        val film = film(listOf(MkvFilm.film) + all.map { MkvFilm.track(it, "S_TEXT/UTF8") }, List(60) { c -> MkvFilm.cluster(c * 5_000L, *(listOf(MkvFilm.picture(0)) + all.map { MkvFilm.line(it, 100 + it, 900, "اللغة $it الكلام ${c + 1}") } + MkvFilm.picture(2_000)).toTypedArray()) }, index = true, writer = "mkvmerge v60", without = 9)
        val held = Held(film); val m = Matroska.open(held)!!; val head = held.all
        for (t in m.tracks) assertEquals("${t.number}", t.number != 9, m.indexed(t))
        assertTrue("${held.all - head} of ${held.size}", held.all - head < held.size / 3); val once = held.all
        for (t in m.tracks) m.indexed(t)
        assertEquals("nothing is read again", once, held.all)
        for (t in listOf(m.tracks[0], m.tracks[7], m.tracks[29])) assertEquals(60, m.lines(t)!!.size)
    }

    @Test fun `given up on the way`() {
        val m = open(film(one, many())); var n = 0
        assertNull(m.lines(m.tracks[0]) { ++n < 20 }); assertEquals(20, n)
        assertEquals(200, m.lines(m.tracks[0]) { true }!!.size)
    }

    @Test fun `streamed, broken, or cut short`() {
        // clusters that do not say how long they are, in a film that does not either
        val open = many().map { c -> c.copyOfRange(0, 4) + byteArrayOf(1) + ByteArray(7) { -1 } + c.copyOfRange(12, c.size) }
        val live = film(one, many(), open = true); val from = live.size - many().sumOf { it.size }
        assertEquals(lines, open(live.copyOf(from) + open.fold(ByteArray(0)) { a, x -> a + x }).doc().said())
        // a stretch of noise: what is after it is there
        val b = film(one, many()); val at = from + many().take(50).sumOf { it.size }
        for (k in at until at + 200_000) b[k] = (k * 7919 shr 3).toByte()
        open(b).doc().said().let { l -> assertEquals(lines.take(50), l.take(50)); assertEquals(lines.takeLast(140), l.takeLast(140)) }
        // half of it
        val half = film(one, many()).let { it.copyOf(it.size / 2) }
        open(half).doc().said().let { l -> assertTrue("${l.size}", l.size in 95..100); assertEquals(lines.take(l.size), l) }
        assertNull(Matroska.open(Held(ByteArray(5_000) { it.toByte() }))); assertNull(Matroska.open(Held(film(one, many()).copyOf(60)))); assertNull(Matroska.open(Held(ByteArray(0))))
    }

    @Test fun `what begins late counts from where the player does, and subtitles alone as they are`() {
        val m = open(film(one, listOf(cluster(600_000, picture(0), line(2, 1_000, 2_000, "نعم"))), index = true, counts = mapOf(2 to 1)))
        assertEquals(1_000L, m.doc().said().single().first)
        val alone = open(film(listOf(track(2, "S_TEXT/UTF8")), listOf(cluster(600_000, line(2, 1_000, 2_000, "نعم"))))); assertFalse(alone.hasPicture)
        assertEquals(601_000L, alone.doc().said().single().first)
    }

    @Test fun `its fonts, and what is no text`() {
        val font = ByteArray(300_000) { (it xor 5).toByte() }
        val m = open(film(listOf(film, track(2, "S_HDMV/PGS"), track(3, "S_KATE")), listOf(cluster(0)), files = part(0x1941A469, file("a.ttf", "application/x-truetype-font", font), file("cover.jpg", "image/jpeg", ByteArray(9)))))
        assertEquals(listOf(true, false), m.attached.map { it.isFont }); assertTrue(font.contentEquals(m.bytes(m.attached[0])))
        assertTrue(m.tracks[0].pictures); assertNull(m.tracks[0].format); assertFalse(m.tracks[1].pictures); assertNull(m.tracks[1].format); assertNull(m.subtitle(m.tracks[0], emptyList()))
        assertTrue(Matroska.isOne(film(one, emptyList()).copyOf(4))); assertFalse(Matroska.isOne("1\n00:00".toByteArray())); assertNotNull(m)
    }
}
