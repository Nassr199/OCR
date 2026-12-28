package com.abdulrahman.hardsubocr.core

import java.io.File
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The fonts inside a script: put in, taken out, and read there by libass. */
class AssFontsTest {
    private val none: (String, ByteArray) -> Boolean = { _, _ -> false }

    @Test fun `what is put in is read again to the last byte`() {
        val r = Random(5)
        for (n in (1..200) + listOf(4_096, 65_537)) {
            val data = ByteArray(n).also(r::nextBytes)
            val f = AssFonts.with(null, listOf("a_0.ttf" to data), none)!!
            assertTrue(f.lines().drop(2).all { it.length <= 80 }); assertTrue(f.startsWith("[Fonts]\nfontname: a_0.ttf\n"))
            val i = AssFonts.read(f).single()
            assertEquals("a_0.ttf", i.name); assertArrayEquals("$n", data, i.data)
        }
    }

    @Test fun `a line of a font that looks like a section's name is a line of the font`() {
        val data = byteArrayOf(0xE8.toByte(), 0, 0x3C)
        val f = AssFonts.with("[Graphics]\nfilename: x.png\n!!!!", listOf("a.otf" to data), none)!!
        assertTrue(f, f.endsWith("\nfontname: a.otf\n[!!]")); assertArrayEquals(data, AssFonts.read(f).single().data)
        val g = AssFonts.with(f, listOf("b.otf" to data), none)
        assertEquals(listOf("a.otf", "b.otf"), AssFonts.read(g).map { it.name }); assertArrayEquals(data, AssFonts.read(g)[0].data)
        assertEquals("[Graphics]\nfilename: x.png\n!!!!", AssFonts.with(g, emptyList()) { _, _ -> true })
    }

    @Test fun `one more, one anew, one less, and the rest as it is`() {
        val r = Random(6)
        fun font() = ByteArray(300).also(r::nextBytes)
        val a = font(); val b = font(); val c = font()
        val was = "[Graphics]\nfilename: x.png\n!!!!\n\n[Aegisub Extradata]\nData: 1,a,b"
        val one = AssFonts.with(was, listOf("a.ttf" to a), none)
        val two = AssFonts.with(one, listOf("b.ttf" to b), none)
        assertEquals(listOf("a.ttf", "b.ttf"), AssFonts.read(two).map { it.name }); assertTrue(two!!.startsWith(was))
        val anew = AssFonts.with(two, listOf("a.ttf" to c)) { n, _ -> n == "a.ttf" }
        assertEquals(listOf("b.ttf", "a.ttf"), AssFonts.read(anew).map { it.name }); assertArrayEquals(c, AssFonts.read(anew)[1].data)
        assertEquals(was, AssFonts.with(two, emptyList()) { _, _ -> true })
        assertEquals(two, AssFonts.with(two, emptyList(), none))
        assertNull(AssFonts.with(null, emptyList(), none)); assertNull(AssFonts.with(AssFonts.with(null, listOf("a.ttf" to a), none), emptyList()) { _, _ -> true })
        // what is after the fonts stays after them
        val after = AssFonts.with("[Fonts]\nfontname: a.ttf\n${AssFonts.write("", a).substringAfter('\n').trim()}\n\n$was", listOf("b.ttf" to b), none)!!
        assertEquals(listOf("a.ttf", "b.ttf"), AssFonts.read(after).map { it.name }); assertTrue(after.endsWith(was))
        assertEquals("Thmanyah_Sans_0.ttf", AssFonts.named("Thmanyah Sans.ttf")); assertEquals("a.otf", AssFonts.named("a.otf"))
    }

    @Test fun `a script keeps them as it is saved and opened`() {
        val data = ByteArray(5_000).also(Random(7)::nextBytes)
        val doc = SubDoc(SubFormat.ASSA, AssHead.fresh("x", 1280, 720, AssStyle()).toString(), AssFonts.with(null, listOf("a_0.ttf" to data), none), listOf(SubEntry(0, 1_000, "نص")))
        val text = SubFormats.toText(doc, "")
        val again = SubFormats.load(text, "x.ass")
        assertArrayEquals(data, AssFonts.read(again.footer).single().data)
        assertEquals(text, SubFormats.toText(again, "")); assertEquals("نص", again.entries.single().text)
    }

    /** A font of a name that no phone has, only in the script. */
    @Test fun `libass finds it there`() {
        assumeTrue(AssDraw.usable)
        val all = listOf(System.getenv("HSOCR_PHONE_FONTS"), "/tmp/phone", "/usr/share/fonts").filterNotNull().flatMap { File(it).walkTopDown().toList() }
        val (name, other) = if (all.any { it.name == "Roboto-Regular.ttf" }) "Roboto" to "Rabato" else "DejaVu" to "DejaXu"
        val file = all.firstOrNull { it.name == "Roboto-Regular.ttf" } ?: all.firstOrNull { it.name == "DejaVuSans.ttf" }
        assumeTrue(file != null)
        val data = file!!.readBytes()
        val from = name.toByteArray(Charsets.UTF_16BE); val to = other.toByteArray(Charsets.UTF_16BE)
        var k = 0; while (k <= data.size - from.size) { if (from.indices.all { data[k + it] == from[it] }) { to.copyInto(data, k); k += from.size } else k++ }
        val family = FontNames.of(data).single().family
        assertTrue(family, family.startsWith(other))
        // (each a player of its own: what a name was found to be once is kept)
        fun drawn(footer: String?): String = AssDraw.open("sans-serif")!!.use { d ->
            d.size(640, 360, 1280, 720)
            d.script(SubFormats.toText(SubDoc(SubFormat.ASSA, AssHead.fresh("x", 1280, 720, AssStyle(font = family, size = 60.0)).toString(), footer, listOf(SubEntry(0, 1_000, "Hamburg"))), ""))
            d.frame(500)
            d.fonts().filter { it.first == family }.joinToString { it.second }
        }
        assertTrue(drawn(null).let { it.isNotEmpty() && other !in it })
        val with = drawn(AssFonts.with(null, listOf("${other}_0.ttf" to data), none))
        assertTrue(with, other in with)
    }
}
