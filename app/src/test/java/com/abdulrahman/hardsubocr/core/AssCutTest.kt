package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A script's line cut in two, joined to the next, broken and worded anew: what it looks like stays with its words. */
class AssCutTest {
    private val s = AssStyle()
    private val alt = AssStyle(name = "Alt", italic = true, size = 60.0)
    private val by: (String) -> AssStyle? = { listOf(s, alt).firstOrNull { x -> x.name == it } }
    private fun e(text: String, from: Long = 1_000, to: Long = 3_000) = SubEntry(from, to, text)
    private fun split(text: String, at: Int? = null, to: Long = 3_000) = AssCut.split(e(text, to = to), at, s, by)!!
    private fun texts(p: Pair<SubEntry, SubEntry>) = p.first.text to p.second.text

    @Test fun `without tags as any subtitle`() {
        for (t in listOf("أنا طبيب هناك طعنة", "سطر أول\nوسطر ثان", "كلمة")) for (at in listOf(null, 4)) {
            val was = SubEdit.split(listOf(e(t)), 0, at)
            val now = AssCut.split(e(t), at, s, by)
            if (was.size == 1) assertNull(now) else assertEquals(was, now!!.toList())
        }
    }

    @Test fun `what is said of the whole line is said of both, and an open tag goes on`() {
        assertEquals("{\\an8\\q2}أول الكلام" to "{\\an8\\q2}آخره", texts(split("{\\an8\\q2}أول الكلام آخره", 10)))
        assertEquals("{\\pos(100,200)}أول {\\i1\\c&HFF&}مائل" to "{\\pos(100,200)\\c&H0000FF&\\i1}وهذا{\\i0} لا", texts(split("{\\pos(100,200)}أول {\\i1\\c&HFF&}مائل وهذا{\\i0} لا", 8)).let { (a, b) -> a to b.replace("\\i1\\c&H0000FF&", "\\c&H0000FF&\\i1") })
        // what was over before the cut is not said again
        assertEquals("أول {\\i1}مائل{\\i0} هنا" to "وهناك", texts(split("أول {\\i1}مائل{\\i0} هنا وهناك", 12)))
        // it appears once, and goes once
        assertEquals("{\\fad(200,0)}أول" to "{\\fad(0,300)}ثان", texts(split("{\\fad(200,300)}أول ثان", 3)))
    }

    @Test fun `what goes on in it goes on as it did`() {
        val (a, b) = split("{\\move(0,0,200,100)\\t(\\fs96)}أربع حروف", 4)
        assertEquals(2_000L, a.endMs); assertEquals(2_000L, b.startMs)
        assertEquals("{\\move(0,0,200,100,0,2000)\\t(0,2000,\\fs96)}أربع", a.text)
        assertEquals("{\\move(0,0,200,100,-1000,1000)\\t(-1000,1000,\\fs96)}حروف", b.text)
        // over before it: as it ended
        assertEquals("{\\pos(200,100)\\fs96}حروف", split("{\\move(0,0,200,100,0,500)\\t(100,900,\\fs96)}أربع حروف", 4).second.text)
    }

    @Test fun `a sung line is cut where a syllable begins, in its letters and in its time`() {
        val (a, b) = split("{\\k20}يا {\\k60}ليل {\\k40}يا {\\k80}عين", 7)
        assertEquals("{\\k20}يا {\\k60}ليل", a.text); assertEquals("{\\k40}يا {\\k80}عين", b.text); assertEquals(1_800L, b.startMs)
        val c = split("{\\kf200}ساسكي", 2)
        assertEquals("{\\kf80}سا" to "{\\kf120}سكي", texts(c)); assertEquals(1_800L, c.second.startMs)
    }

    @Test fun `two made one`() {
        fun join(a: SubEntry, b: SubEntry, sb: AssStyle = s) = AssCut.merge(a, b, s, sb, by).text
        assertEquals("أول\nثان", join(e("أول"), e("ثان", 3_000, 4_000)))
        assertEquals("{\\an8\\i1}أول\n{\\r}ثان", join(e("{\\an8\\i1}أول"), e("{\\an8}ثان", 3_000, 4_000)))
        assertEquals("أول\n{\\rAlt\\b1}ثان", join(e("أول"), e("{\\b1}ثان", 3_000, 4_000), alt))
        assertEquals("{\\fad(200,300)}أول\nثان", join(e("{\\fad(200,100)}أول"), e("{\\fad(50,300)}ثان", 3_000, 4_000)))
        // what was sung then is sung then: a silence is what is between them
        assertEquals("{\\k50}يا\n{\\k150\\k30}ليل", join(e("{\\k50}يا"), e("{\\k30}ليل", 3_000, 4_000)))
        assertEquals("{\\t(0,2000,\\fs90)}أول\n{\\r\\t(2000,3000,\\fs90)}ثان", join(e("{\\t(\\fs90)}أول"), e("{\\t(\\fs90)}ثان", 3_000, 4_000)))
        assertEquals("{\\i1}أول", join(e("{\\i1}أول"), e("{\\b1}أول", 3_000, 4_000)))
    }

    @Test fun `broken in the words, never in a tag`() {
        val long = "{\\fnTimes New Roman\\pos(1,2)}هذا سطر طويل من الكلام {\\i1}فيه كلمات مائلة{\\i0} كثيرة لا يتسع لها سطر واحد"
        val two = AssCut.broken(long) { SubEdit.autoBreak(it) }
        assertEquals(1, two.count { it == '\n' }); assertTrue(two.startsWith("{\\fnTimes New Roman\\pos(1,2)}هذا")); assertTrue("{\\i1}فيه" in two && "مائلة{\\i0}" in two)
        assertEquals(long, AssCut.broken(two) { SubEdit.unbreak(it) })
        assertEquals("{\\p1}m 0 0 l 10 0", AssCut.broken("{\\p1}m 0 0 l 10 0") { it.replace(' ', '\n') })
    }

    @Test fun `worded anew, the tags stay with their letters`() {
        fun now(raw: String, words: String) = TagLine.parse(raw).reworded(words).toString()
        assertEquals("{\\an8}قال {\\i1}ساسوكي{\\i0} نعم", now("{\\an8}قال {\\i1}ساسكي{\\i0} نعم", "قال ساسوكي نعم"))
        assertEquals("{\\i1}أحمد{\\i0} وعلي", now("{\\i1}زيد{\\i0} وعلي", "أحمد وعلي"))
        assertEquals("{\\an8}آخر", now("{\\an8}أول", "آخر"))
        assertEquals("a {\\i1}b{\\i0} x {\\b1}c{\\b0} x", now("a {\\i1}b{\\i0} y {\\b1}c{\\b0} y", "a b x c x"))
        assertEquals("نص", now("نص كامل", "نص"))
    }

    /** What libass draws of the two halves is what it drew of the whole, but for the letters that are in the other. */
    @Test fun `drawn, the line stands where it stood`() {
        org.junit.Assume.assumeTrue(AssDraw.usable)
        AssDraw.open("sans-serif")!!.use { d ->
            d.size(640, 360, 1280, 720)
            fun top(l: List<SubEntry>, ms: Long): Pair<Int, Int> { d.script(AssHead.fresh("x", 1280, 720, s).toString() + "\n" + l.joinToString("\n") { "Dialogue: 0,${Assa.appendTimeCode(StringBuilder(), it.startMs)},${Assa.appendTimeCode(StringBuilder(), it.endMs)},Default,,0,0,0,,${it.text}" } + "\n"); d.frame(0); d.frame(ms); return d.top to d.height }
            val whole = e("{\\an7\\move(100,100,100,500)}HHHH HHHH")
            val two = AssCut.split(whole, 4, s, by)!!.toList()
            for (ms in listOf(1_100L, 1_900L, 2_100L, 2_900L)) assertEquals("$ms", top(listOf(whole), ms), top(two, ms))
        }
    }
}
