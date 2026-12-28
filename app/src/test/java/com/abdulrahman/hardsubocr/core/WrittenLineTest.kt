package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WrittenLineTest {
    private fun of(raw: String) = WrittenLine.of(raw, WrittenLine.Signs())

    @Test fun `what is before the first letter is apart, and the rest one sign each`() {
        val l = of("{\\an8}{\\fad(200,200)}كلمة {\\i1}أخرى{\\i0} هنا")
        assertEquals("{\\an8}{\\fad(200,200)}", l.lead)
        assertEquals("كلمة ".length + 1 + "أخرى".length + 1 + " هنا".length, l.text.length)
        assertEquals("{\\i1}", l.braces(l.text[5])); assertEquals("{\\i0}", l.braces(l.text[10]))
        assertEquals("{\\an8}{\\fad(200,200)}كلمة {\\i1}أخرى{\\i0} هنا", l.raw)
        assertEquals(listOf(5, 10), l.signsAt())
    }

    @Test fun `every line comes back as it was`() {
        for (raw in listOf("", "بلا وسوم", "{\\i1}", "{}أ{}", "{ملاحظة}نص", "a{\\k20}b{\\k30}{\\c&HFF&}c", "{\\pos(1,2)", "a}b{c", "أول\nثانٍ{\\r}", "{\\t(0,500,\\frz30)}x{\\p1}m 0 0{\\p0}")) {
            assertEquals(raw, of(raw).raw)
            // (as TagLine sees it too)
            assertEquals(TagLine.parse(raw).toString(), of(raw).raw)
        }
    }

    @Test fun `one sign for all the braces of a place`() {
        val l = of("a{\\b1}{\\i1}b")
        assertEquals(3, l.text.length); assertEquals("{\\b1}{\\i1}", l.braces(l.text[1]))
    }

    @Test fun `typed braces become a sign as they are shut, and not before`() {
        val l = of("كلمة أخرى")
        val open = l.typed("كلمة {\\i1أخرى")
        assertEquals("كلمة {\\i1أخرى", open.text)
        val shut = open.typed("كلمة {\\i1}أخرى")
        assertEquals(1, shut.signsAt().size); assertEquals("كلمة {\\i1}أخرى", shut.raw)
        // where the cursor stood after the brace it stands after the sign
        assertEquals(6, shut.fromRaw("كلمة {\\i1}".length))
        // at the beginning of the line they go with what is there already
        assertEquals("{\\an8}{\\b1}", of("{\\an8}نص").typed("{\\b1}نص").lead)
    }

    @Test fun `a brace that is open is not shut by a sign after it`() {
        val l = of("a b {\\i1}c")
        val t = l.typed("a {b " + l.text.substring(4))
        assertEquals("a {b ", t.text.substring(0, 5)); assertEquals(listOf(5), t.signsAt())
        assertEquals("a {b {\\i1}c", t.raw)
    }

    @Test fun `a sign that is deleted takes its tag with it`() {
        val l = of("a{\\i1}b{\\i0}c")
        assertEquals("ab{\\i0}c", l.typed(l.text.removeRange(1, 2)).raw)
    }

    @Test fun `places there and back`() {
        val l = of("{\\an8}a{\\i1}bc{\\i0}d")
        assertEquals(listOf(6, 7, 12, 13, 14, 19, 20), (0..l.text.length).map(l::toRaw))
        for (k in 0..l.text.length) assertEquals(k, l.fromRaw(l.toRaw(k)))
        assertEquals(1, l.fromRaw(9))
        assertEquals(listOf(0, 1, 1, 2, 3, 3, 4), (0..l.text.length).map(l::letters))
        assertEquals(2, l.place(1, after = true)); assertEquals(1, l.place(1, after = false))
        assertEquals(5, l.place(3, after = true)); assertEquals(4, l.place(3, after = false))
        assertEquals(l.text.length, l.place(99, after = true)); assertEquals(0, l.place(0, after = false))
    }

    @Test fun `signs of the text's own are left alone`() {
        val l = of("\uE000x{\\i1}y")
        assertNull(l.braces('\uE000')); assertEquals("\uE000x{\\i1}y", l.raw); assertEquals(1, l.signsAt().size)
    }

    @Test fun `a format without tags keeps its text`() {
        val l = WrittenLine.of("{\\an8}نص <i>مائل</i>", null)
        assertEquals("{\\an8}نص <i>مائل</i>", l.text); assertEquals("", l.lead); assertEquals(l.text, l.raw)
    }

    @Test fun `thousands of tags in one line's writing`() {
        val s = WrittenLine.Signs()
        for (k in 0..20_000) { val raw = "a{\\fs$k}b"; assertEquals(raw, WrittenLine.of(raw, s).raw) }
        assertTrue(true)
    }
}
