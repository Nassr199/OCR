package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.GZIPInputStream

/** 3.0.63: [Hydra] beside the original it was brought over from, and where it does what the original only says. */
class HydraTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/hydra/$name")!!

    @Test fun it_makes_of_lines_what_the_original_makes_of_them() {
        val styles = HydraCases.styles(file("styles.json").bufferedReader().readText()); val off = ArrayList<String>(); var n = 0; var same = 0
        GZIPInputStream(file("cases.jsonl.gz")).bufferedReader(Charsets.UTF_8).forEachLine { l ->
            val c = HydraCases.read(l, n++); val d = HydraCases.differs(c, styles)
            if (d == null) same++ else if (!HydraCases.astray(c)) off += "#${c.n} ${c.button} ${c.special ?: c.ask.place} ${c.ask.tags.written()}: $d"
        }
        assertTrue("cases: $n", n >= 500); assertEquals(off.take(4).joinToString("\n"), 0, off.size); assertTrue("the same: $same of $n", same * 100 >= n * 90)
    }

    private val style = AssStyle(size = 40.0)
    private fun hydra(s: AssStyle = style) = Hydra({ s }, 1280, 720)
    private fun line(t: String, from: Long = 0, to: Long = 2000, layer: Int = 0) = SubEntry(from, to, t, CueInfo(layer = layer))
    private fun tags(vararg v: Pair<String, Double>) = Hydra.Tags(values = v.toMap())
    private fun texts(d: Hydra.Done) = d.lines.map { it.e.text }

    @Test fun a_relative_change_is_measured_from_each_line_by_itself() {
        val d = hydra().transform(listOf(line("{\\frz30}ab"), line("{\\frz20}cd"), line("ef")), Hydra.Ask(tags("frz" to 60.0), relative = true))
        assertEquals(listOf("{\\frz30\\t(\\frz90)}ab", "{\\frz20\\t(\\frz80)}cd", "{\\t(\\frz60)}ef"), texts(d)); assertEquals(3, d.changed)
    }

    @Test fun a_line_in_three_parts_has_all_its_time_and_no_more() {
        val d = hydra().special(Hydra.Special.THREE, listOf(line("ab", 1000, 3000)), Hydra.Ask(t1 = 200.0, t2 = 300.0))
        assertEquals(listOf(1000L to 1200L, 1200L to 2700L, 2700L to 3000L), d.lines.map { it.e.startMs to it.e.endMs }); assertEquals(listOf(" pt.1", " pt.2", " pt.3"), d.lines.map { it.e.info!!.effect })
        assertEquals(setOf(Hydra.Why.TOO_LONG), hydra().special(Hydra.Special.THREE, listOf(line("ab", 0, 400)), Hydra.Ask(t1 = 200.0, t2 = 300.0)).whys)
    }

    @Test fun a_gradient_by_line_reaches_the_lines_without_tags() {
        val d = hydra().gradient(listOf(line("ab"), line("cd"), line("{\\bord1}ef")), Hydra.Ask(tags("bord" to 10.0), gradient = Hydra.Gradient.LINES))
        assertEquals(listOf("{\\bord2}ab", "{\\bord6}cd", "{\\bord10}ef"), texts(d))
        val one = hydra().gradient(listOf(line("ab")), Hydra.Ask(tags("bord" to 10.0), gradient = Hydra.Gradient.LINES)); assertEquals(listOf("ab"), texts(one)); assertEquals(setOf(Hydra.Why.ONE_LINE), one.whys)
    }

    @Test fun a_letter_keeps_its_tashkeel_and_a_line_its_comment() {
        val d = hydra().gradient(listOf(line("{\\an8}{note}حُبّ")), Hydra.Ask(tags("blur" to 2.0)))
        assertEquals(listOf("{\\an8\\blur0}{note}حُ{\\blur2}بّ"), texts(d))
        assertEquals(listOf("{\\blur2}حُ{\\blur2}بّ"), texts(hydra().apply(listOf(line("حُبّ")), Hydra.Ask(tags("blur" to 2.0), place = Hydra.Place.EVERY_LETTER))))
        assertEquals(listOf("\u202Bا", "ب", "\u200Dج\u202C"), Hydra.lettersOf("\u202Bاب\u200Dج\u202C").let { listOf(it[0], it[1].trimEnd('\u200D'), "\u200D" + it[2]) })
    }

    @Test fun each_line_has_more_than_the_one_before_wherever_the_tags_go() {
        val two = listOf(line("ab"), line("cd"))
        assertEquals(listOf("{\\bord1}ab", "{\\bord3}cd"), texts(hydra().apply(two, Hydra.Ask(tags("bord" to 1.0), add = 2.0))))
        assertEquals(listOf("{\\bord1}a{\\bord1}b", "{\\bord3}c{\\bord3}d"), texts(hydra().apply(two, Hydra.Ask(tags("bord" to 1.0), add = 2.0, place = Hydra.Place.EVERY_LETTER))))
        assertEquals("none less than nothing", listOf("{\\bord1}ab", "{\\bord0}cd"), texts(hydra().apply(two, Hydra.Ask(tags("bord" to 1.0), add = -2.0))))
    }

    @Test fun a_gradient_across_the_rows_of_a_clip() {
        val d = hydra().gradient(listOf(line("{\\clip(100,100,300,160)\\pos(5,6)}ابت")), Hydra.Ask(Hydra.Tags(colors = mapOf(1 to 0x0000FF)), gradient = Hydra.Gradient.VERTICAL, stripe = 20.0))
        assertEquals(listOf("{\\clip(100,100,300,120)\\pos(5,6)\\c&HFFFFFF&}ابت", "{\\clip(100,120,300,140)\\pos(5,6)\\c&H8080FF&}ابت", "{\\clip(100,140,300,160)\\pos(5,6)\\c&H0000FF&}ابت"), texts(d)); assertEquals(listOf(0, 0, 0), d.lines.map { it.of })
        try { hydra().gradient(listOf(line("ab")), Hydra.Ask(tags("blur" to 2.0), gradient = Hydra.Gradient.VERTICAL)); throw IllegalStateException("no clip") } catch (s: Hydra.Stop) { assertEquals(Hydra.Why.NO_CLIP, s.why); assertEquals(0, s.line) }
    }

    @Test fun depth_is_made_of_the_shadow_layer_by_layer() {
        val d = hydra().special(Hydra.Special.DEPTH, listOf(line("{\\shad3}ab", layer = 2)), Hydra.Ask())
        assertEquals(listOf(4, 3, 2), d.lines.map { it.e.info!!.layer }); assertEquals("{\\xshad1\\yshad1}ab", d.lines[0].e.text)
        assertEquals("a style's own", 2, hydra(style.copy(shadowDepth = 2.0)).special(Hydra.Special.DEPTH, listOf(line("ab")), Hydra.Ask()).lines.size)
        assertEquals(setOf(Hydra.Why.NO_SHADOW), hydra(style.copy(shadowDepth = 0.0)).special(Hydra.Special.DEPTH, listOf(line("ab")), Hydra.Ask()).whys)
    }

    @Test fun only_the_lines_meant() {
        val l = listOf(line("{\\frz3}ab", layer = 1), line("cd", layer = 2)); val a = Hydra.Ask(tags("bord" to 1.0))
        assertEquals(listOf("{\\frz3}ab", "{\\bord1}cd"), texts(hydra().apply(l, a.copy(only = Hydra.Only(layer = 2))))); assertEquals(listOf("{\\frz3\\bord1}ab", "cd"), texts(hydra().apply(l, a.copy(only = Hydra.Only(layer = 2, except = true)))))
        assertEquals(listOf("{\\frz3\\bord1}ab", "cd"), texts(hydra().apply(l, a.copy(only = Hydra.Only(text = "\\frz")))))
    }

    @Test fun fades_flags_and_places() {
        val l = listOf(line("ab"), line("cd"), line("ef"))
        assertEquals(listOf("{\\fad(300,0)}ab", "cd", "{\\fad(0,500)}ef"), texts(hydra().apply(l, Hydra.Ask(Hydra.Tags(fade = 300.0 to 500.0, fadeAll = true)))))
        assertEquals("bold where the style is not, and the other way round", listOf("{\\b1}ab", "{\\b0}ab"), listOf(style, style.copy(bold = true)).map { texts(hydra(it).apply(listOf(line("ab")), Hydra.Ask(Hydra.Tags(flags = setOf('b')))))[0] })
        assertEquals(listOf("{\\an8}ab"), texts(hydra().apply(listOf(line("{\\an2}ab")), Hydra.Ask(Hydra.Tags(align = 8)))))
        val t = listOf(line("one and two")); val b = tags("bord" to 5.0)
        assertEquals("one {\\bord5}and {\\bord}two", texts(hydra().apply(t, Hydra.Ask(b, place = Hydra.Place.SECTION, at = "and")))[0])
        assertEquals("one a{\\bord5}nd two", texts(hydra().apply(t, Hydra.Ask(b, place = Hydra.Place.PATTERN, at = "a*nd")))[0])
        assertEquals("one and tw{\\bord5}o", texts(hydra().apply(t, Hydra.Ask(b, place = Hydra.Place.POSITION, at = "-1")))[0])
        assertEquals(setOf(Hydra.Why.NOT_FOUND), hydra().apply(t, Hydra.Ask(b, place = Hydra.Place.PATTERN, at = "x*")).whys)
    }

    @Test fun lines_that_lie_over_others() {
        val d = hydra().special(Hydra.Special.OVERLAPS, listOf(line("a", 0, 1000), line("b", 500, 1500), line("c", 1000, 2000), line("d", 1900, 2500)), Hydra.Ask())
        assertEquals(listOf(1, 3), d.picked); assertNull(hydra().apply(listOf(line("a")), Hydra.Ask(tags("bord" to 1.0))).picked)
    }

    @Test fun nothing_is_lost_and_no_slip_fills_the_file() {
        // the words are the same after everything, but for what makes a drawing of them
        val l = listOf(line("{\\an8\\t(0,300,\\blur3)}نعم، {\\i1}لكن\\Nماذا{\\i0}؟{ملاحظة} The end"))
        val a = Hydra.Ask(Hydra.Tags(values = mapOf("bord" to 3.0, "frz" to 12.0), colors = mapOf(1 to 0x123456), alphas = mapOf(3 to 0x40), flags = setOf('i')), t2 = 500.0, shift = 400.0)
        for (p in Hydra.Place.entries) for (t in listOf(false, true)) { val x = a.copy(place = p, at = if (p == Hydra.Place.MARK) "نعم، ل*كنماذا؟ The end" else if (p == Hydra.Place.PATTERN) "ل*كن" else if (p == Hydra.Place.SECTION) "لكن" else "3")
            for (e in (if (t) hydra().transform(l, x) else hydra().apply(l, x)).lines) assertEquals("$p $t", "نعم، لكنماذا؟ The end", Hydra.nobrea(e.e.text)) }
        for (g in listOf(Hydra.Gradient.LETTERS, Hydra.Gradient.LINES)) assertEquals("نعم، لكنماذا؟ The end", Hydra.nobrea(hydra().gradient(l + l, a.copy(gradient = g)).lines[0].e.text))
        for (s in Hydra.Special.entries) if (s != Hydra.Special.CLIP_TO_DRAWING) try { for (e in hydra().special(s, l, a.copy(t1 = 100.0)).lines) assertEquals(s.name, "نعم، لكنماذا؟ The end", Hydra.nobrea(e.e.text)) } catch (x: Hydra.Stop) { assertTrue(s.name, x.why == Hydra.Why.NO_CLIP) }
        try { hydra().gradient(listOf(line("{\\clip(0,0,1280,720)}a")), a.copy(gradient = Hydra.Gradient.HORIZONTAL, stripe = 0.01)); throw IllegalStateException("so many") } catch (x: Hydra.Stop) { assertEquals(Hydra.Why.TOO_LONG, x.why) }
    }
}
