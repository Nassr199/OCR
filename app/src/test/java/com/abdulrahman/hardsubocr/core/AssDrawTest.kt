package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.ByteBuffer

/** libass through the app's own bridge (native/ass), with the desktop's libass; passed over where the library is not built. */
class AssDrawTest {
    private fun of(vararg lines: String, style: AssStyle = AssStyle(size = 60.0)) =
        AssHead.fresh("x", 1280, 720, style).toString() + "\n" + lines.joinToString("\n") { "Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,$it" } + "\n"

    private fun <T> drawn(w: Int = 640, h: Int = 360, f: AssDraw.() -> T): T {
        assumeTrue(AssDraw.usable)
        return AssDraw.open("sans-serif")!!.use { it.size(w, h, 1280, 720); it.f() }
    }

    @Test fun `a line is there in its time, and is not drawn again while nothing changes`() = drawn {
        assertTrue(script(of("Hello")))
        assertEquals(AssDraw.NOTHING, frame(500))
        assertEquals(AssDraw.OTHER, frame(1000))
        // at the bottom, in the middle, white with a black border
        assertTrue(top > 240 && top + height <= 360 && left < 320 && left + width > 320)
        script(of("Hello"), alone = true)
        where(1000)!!.let { assertTrue(kotlin.math.abs((it[0] + it[2]) / 2 - 320) <= 1 && it[3] <= 355 && it[0] >= left && it[2] <= left + width) }
        script(null, alone = true); assertEquals(AssDraw.OTHER, frame(1000))
        val b = ByteBuffer.allocateDirect(room); assertTrue(take(b))
        var white = 0; var black = 0
        for (i in 0 until room step 4) {
            val a = b.get(i + 3).toInt() and 0xFF; val r = b.get(i).toInt() and 0xFF
            assertTrue(r <= a)
            if (a == 255 && r == 255) white++; if (a == 255 && r == 0) black++
        }
        assertTrue("$white $black", white > 40 && black > 40)
        assertEquals(AssDraw.SAME, frame(1500))
        assertEquals(AssDraw.NOTHING, frame(3000))
        assertNotNull(fonts().firstOrNull { it.first == "Arial" })
    }

    @Test fun `tags move it, colour it and make it fade`() = drawn {
        script(of("{\\pos(320,180)\\1c&H0000FF&\\3a&HFF&\\4a&HFF&}Hi"))
        assertEquals(AssDraw.OTHER, frame(1500))
        script(of("{\\pos(320,180)}Hi"), alone = true)
        where(1500)!!.let { assertTrue(kotlin.math.abs((it[0] + it[2]) / 2 - 160) <= 1 && it[3] in 80..90) }
        script(null, alone = true); frame(1500)
        val b = ByteBuffer.allocateDirect(room); take(b)
        var red = 0
        for (i in 0 until room step 4) { if ((b.get(i).toInt() and 0xFF) == 255) red++; assertEquals(0, b.get(i + 1).toInt() and 0xFF) }
        assertTrue(red > 30)
        script(of("{\\fad(1000,0)}Hi"))
        frame(1100); val c = ByteBuffer.allocateDirect(room); take(c)
        assertTrue((0 until room step 4).maxOf { c.get(it + 3).toInt() and 0xFF } in 10..60)
    }

    @Test fun `where a line is, alone and among others`() = drawn {
        script(of("أولى", "ثانية", "ثالثة"))
        script(of("ثانية"), alone = true)
        val middle = where(1500)!!
        script(of("أولى"), alone = true); val low = where(1500)!!
        script(of("ثالثة"), alone = true); val high = where(1500)!!
        // the first at the bottom, those after it over it
        assertTrue(low[1] > middle[1] && middle[1] > high[1])
        assertTrue(low[3] <= 360 && high[1] > 0)
        assertNull(where(500))
        script(null, alone = true); assertNull(where(1500))
    }

    @Test fun `a style is what the script says of it`() = drawn {
        script(of("نص", style = AssStyle(size = 60.0))); frame(1500); val small = height
        script(of("نص", style = AssStyle(size = 120.0))); frame(1500)
        assertTrue(height > small * 3 / 2)
        script(of("نص", style = AssStyle(size = 60.0, alignment = 7, marginL = 100, marginV = 100))); frame(1500)
        assertTrue(left in 40..60 && top in 45..75)
    }

    @Test fun `a script of the old measure is read too`() = drawn {
        val old = Assa.toText(null, null, listOf(SubEntry(1000, 3000, "سطر")), "x")
        assertTrue(script(old)); assertEquals(AssDraw.OTHER, frame(1500)); assertNotEquals(0, width)
        assertEquals(listOf("Arial" to "/a/b.ttf, 0, B"), AssDraw.said("fontselect: Using default font family: (Arial, 400, 0) -> /a/b.ttf, 0, B"))
        assertEquals(listOf("A (x)" to "f, 0, B"), AssDraw.said("fontselect: (A (x), 700, 0) -> f, 0, B\nother"))
    }

    /** Where the red letters are, across. */
    private fun AssDraw.red(line: String): Int {
        script(of(line)); frame(1500)
        val b = ByteBuffer.allocateDirect(room); take(b)
        var n = 0L; var x = 0L
        for (i in 0 until room step 4) { val r = b.get(i).toInt() and 0xFF; val g = b.get(i + 1).toInt() and 0xFF; if (r > 200 && g < 60) { n++; x += left + i / 4 % width } }
        return (x / n.coerceAtLeast(1)).toInt()
    }
    @Test fun `the pieces of an Arabic line are laid out from the left, but for a line read by its own letters`() = drawn {
        val first = "{\\c&H0000FF&}هل رأيت{\\c} إلى أين ذهب؟"
        assertTrue("${red(first)}", red(first) < 320)
        assertTrue("${red("{\\fe-1}$first")}", red("{\\fe-1}$first") > 320)
    }

    @Test fun `a line is on every frame it was on in the film, and on no other`() = drawn {
        // the frames of a film of 23.976, told to the millisecond
        fun ms(n: Long) = Math.round(n * 1001.0 / 24)
        fun cut(n: Long) = n * 1001 / 24
        fun half(n: Long) = Math.round((n - 0.5) * 1001.0 / 24)
        // the lines' times on the frames themselves, as the engine tells them and as other programs do; and half way between two of them,
        // an end a thousandth less, as the engine did from 3.0.51 to 3.0.63
        for (at in listOf(::cut, ::ms, ::half)) {
            val lines = (0L..47L).map { n -> SubEntry(at(17_800 + n), at(17_831 + n) - if (at == ::half) 1 else 0, "نص") }
            val own = AssTime.Frames.of(lines.map { it.startMs }, lines.map { it.endMs }); assertEquals(at != ::half, own != null)
            for ((n, e) in lines.withIndex()) {
                val a = 17_800L + n; val b = a + 31
                assertTrue(script(SubFormats.toText(SubDoc(SubFormat.ASSA, AssHead.fresh("x", 1280, 720, AssStyle()).toString(), null, listOf(e.copy(startMs = AssTime.fit(e.startMs, own), endMs = AssTime.fit(e.endMs, own)))), "")))
                assertEquals(AssDraw.NOTHING, frame(ms(a - 1))); assertNotEquals(AssDraw.NOTHING, frame(ms(a)))
                assertNotEquals(AssDraw.NOTHING, frame(ms(b - 1))); assertEquals(AssDraw.NOTHING, frame(ms(b)))
            }
        }
    }

    @Test fun `an Arabic word cut into syllables keeps its letters joined, in a line read by its own letters`() = drawn {
        fun picture(line: String): Pair<List<Int>, Long> { script(of(line)); frame(500); frame(2900); val b = ByteBuffer.allocateDirect(room); take(b); return listOf(left, top, width, height) to (0 until room).sumOf { (b.get(it).toInt() and 0xFF).toLong() } }
        val whole = picture("{\\fe-1}يا ساسكي"); val cut = picture("{\\fe-1\\k10}يا {\\k10}سا{\\k10}سكي")
        assertEquals(whole.first, cut.first); assertEquals(1.0, cut.second.toDouble() / whole.second, 0.002)
        // and what is sung is of the first colour, what is not yet of the second
        fun red(at: Long): Int { script(of("{\\fe-1\\2c&H0000FF&\\bord0\\shad0\\k100}ساسكي {\\k50}هنا", style = AssStyle(size = 150.0, bold = true))); frame(500); frame(at); val b = ByteBuffer.allocateDirect(room); take(b); return (0 until room step 4).count { (b.get(it).toInt() and 0xFF) > 200 && (b.get(it + 1).toInt() and 0xFF) < 60 } }
        assertTrue(red(1_500) > 60); assertEquals(0, red(2_600))
    }
}
