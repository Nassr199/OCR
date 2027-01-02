package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.64: a line whose syllables fill from the right: what its file has, and what whoever works on it sees. */
class FillFromRightTest {
    private val half = "\\frx180\\fry180\\frz180"

    /** What is told to players is read again as it was seen, and written again as it was told. */
    @Test fun there_and_back() {
        for ((seen, told) in listOf(
            "{\\kf20}يا {\\kf30}ساسكي" to "{$half\\kf20}يا {\\kf30}ساسكي",
            "يا {\\K30}ساسكي" to "{$half}يا {\\K30}ساسكي",
            "{ملاحظة}{\\fe-1\\kf20\\frz15.5\\frx-20\\fry7}يا" to "{ملاحظة}{$half\\fe-1\\kf20\\frz195.5\\frx200\\fry187}يا",
            "{\\kf20\\t(0,500,1.5,\\frz-30\\fscx120)}يا{\\r\\kf20\\frz0} ساسكي" to "{$half\\kf20\\t(0,500,1.5,\\frz150\\fscx120)}يا{\\r$half\\kf20\\frz180} ساسكي"
        )) {
            val l = TagLine.parse(seen); assertFalse(l.fillsFromRight); assertTrue(l.fills)
            val r = l.filled(true); assertEquals(told, r.toString())
            val again = TagLine.parse(told); assertTrue(told, again.fillsFromRight); assertEquals(told, again.toString()); assertEquals(seen, again.filled(false).toString())
            // and its angles are those that are seen
            assertEquals(l.look(0, AssStyle())[AssProp.TURN_Z], again.look(0, AssStyle())[AssProp.TURN_Z], 1e-9); assertEquals(l.look(0, AssStyle())[AssProp.TURN_X], again.look(0, AssStyle())[AssProp.TURN_X], 1e-9)
        }
    }

    /** A tool that turns the line, colours a word, cuts it or takes its karaoke away. */
    @Test fun the_tools_work_on_what_is_seen() {
        val l = TagLine.parse("{$half\\fe-1\\kf20}يا {\\kf30}ساسكي")
        assertEquals("{$half\\fe-1\\kf20\\frz190}يا {\\kf30}ساسكي", l.whole(AssTag("frz", "10")).toString())
        assertEquals("{\\fe-1}يا ساسكي", AssKaraoke.written(l, null, emptyList()).toString())
        assertEquals("{\\fe-1\\k20}يا {\\k30}ساسكي", AssKaraoke.written(l, "k", AssKaraoke.parts(l)).toString())
        assertEquals("{$half\\kf30}ساسكي", l.part(3, l.plain.length).toString())
        assertEquals("يا ساسكي", l.plain)
        // turned by its style: the two turns together
        assertEquals("{$half\\kf20\\frz186}يا", AssLine.filled(TagLine.parse("{\\kf20}يا"), true, AssStyle(angle = 6.0)).toString())
    }

    /** Nobody's line is taken for one of these: turned so for another end, or with no syllable that fills. */
    @Test fun other_lines_stay_as_they_are() {
        for (t in listOf("{$half\\k20}يا", "{\\fe-1$half\\kf20}يا", "{\\frx180\\fry180\\frz170\\kf20}يا", "{$half\\kf20\\frz+15}يا", "{$half\\kf20\\frz 190}يا")) { val l = TagLine.parse(t); assertEquals(t, l.toString()); assertFalse(t, l.fillsFromRight) }
    }

    /** HYDRA's gradient across begins where the line does. */
    @Test fun a_gradient_across_begins_where_the_line_does() {
        fun of(text: String, ask: Hydra.Ask) = Hydra({ AssStyle() }, 1280, 720).gradient(listOf(SubEntry(0, 1000, text)), ask).lines.map { it.e.text }
        val ask = Hydra.Ask(Hydra.Tags(values = mapOf("bord" to 4.0)), gradient = Hydra.Gradient.HORIZONTAL, stripe = 100.0)
        fun clips(l: List<String>) = l.map { Regex("clip\\((\\d+),0,(\\d+)").find(it)!!.groupValues.drop(1).map(String::toInt) to Regex("bord([\\d.]+)").find(it)!!.groupValues[1].toDouble() }
        val latin = clips(of("{\\pos(1,1)\\clip(0,0,400,100)\\bord0}Hello", ask)); val arabic = clips(of("{\\pos(1,1)\\clip(0,0,400,100)\\bord0}مرحبا", ask))
        assertEquals(listOf(0, 100), latin[0].first); assertEquals(listOf(300, 400), arabic[0].first); assertEquals(listOf(0, 100), arabic[3].first)
        for (l in listOf(latin, arabic)) { assertEquals(0.0, l[0].second, 0.0); assertEquals(4.0, l[3].second, 0.0) }
        assertEquals(latin.map { it.first }, clips(of("{\\pos(1,1)\\clip(0,0,400,100)\\bord0}مرحبا", ask.copy(fromRight = false))).map { it.first })
    }
}
