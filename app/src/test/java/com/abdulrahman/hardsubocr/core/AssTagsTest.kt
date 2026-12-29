package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tags read as Aegisub and libass read them, and set without a needless one. */
class AssTagsTest {
    private val s = AssStyle()
    private fun line(raw: String) = TagLine.parse(raw)
    private fun names(raw: String) = line(raw).let { l -> l.places.flatMap { k -> l.groups(k).flatMap { g -> g.tags.orEmpty().map { it.name + "|" + it.args.joinToString(";") } } } }

    @Test fun `a line is what it was made of`() {
        for (raw in listOf(
            "", "نص بلا وسوم", "{\\an8}أعلى", "{\\pos(640, 80)\\fad(200,200)}لافتة{\\i1}مائل{\\i0} وبعده", "{تعليق}نص", "{}فارغ", "قوس { لم يُغلق \\i1", "{\\b1}{\\i1}اثنان",
            "{\\t(0,500,1.5,\\fs60\\c&H0000FF&)}يتحول", "{كلام\\i1}قبل الوسم", "{\\foo(1,2)\\i1}غير معروف", "سطر\\hأول\nوثان{\\r}", "{\\p1}m 0 0 l 100 0 100 100{\\p0}", "{\\kf50}كا{\\kf50}را"
        )) assertEquals(raw, line(raw).toString())
        assertEquals("نص مائل وبعده", TagLine.plain("{\\an8}نص {\\i1}مائل{\\i0} وبعده"))
        assertFalse(line("{تعليق}نص").hasTags)
        assertTrue(line("نص{\\i1}").hasTags)
    }

    @Test fun `names, the longer before the shorter`() {
        assertEquals(
            listOf("fscx|120", "fsc|", "fsp|2", "fs|40", "bord|2", "blur|0.6", "be|1", "b|1", "shad|0", "s|1", "alpha|&H80&", "an|8", "a|6", "iclip|1;2;3;4", "i|1", "c|&HFFFFFF&", "clip|m 0 0 l 1 1", "pbo|3", "pos|1;2", "p|1", "kf|20", "kt|5", "ko|3", "k|10", "K|1", "frz|15", "fr|3", "fax|0.1", "r|Alt", "1c|&HFF&", "4a|&H00&"),
            names("{\\fscx120\\fsc\\fsp2\\fs40\\bord2\\blur0.6\\be1\\b1\\shad0\\s1\\alpha&H80&\\an8\\a6\\iclip(1,2,3,4)\\i1\\c&HFFFFFF&\\clip(m 0 0 l 1 1)\\pbo3\\pos(1,2)\\p1\\kf20\\kt5\\ko3\\k10\\K1\\frz15\\fr3\\fax0.1\\rAlt\\1c&HFF&\\4a&H00&}")
        )
        // the first parenthesis that shuts ends a tag, as in libass and VSFilter
        assertEquals(listOf("t|0;100;\\clip(0,0,10,10)", "i|1"), names("{\\t(0,100,\\clip(0,0,10,10))\\i1}"))
        assertEquals("|\\xyz5", names("{\\xyz5}").single())
    }

    @Test fun `what the letters look like`() {
        val l = line("{\\an8\\i1\\c&H0000FF&\\bord3}أ{\\i0\\fs+5}ب{\\r}ج{\\alpha&H80&\\1a&H10&}د{\\b700\\fnTahoma}ه{\\fn0\\b0}و")
        val a = l.look(0, s); val b = l.look(1, s); val c = l.look(2, s); val d = l.look(3, s); val e = l.look(4, s); val f = l.look(5, s)
        assertTrue(a.italic); assertEquals(0x0000FF, a.color(0)); assertEquals(3.0, a[AssProp.BORDER_Y], 0.0)
        assertFalse(b.italic); assertEquals(72.0, b.size, 1e-9)
        assertEquals(48.0, c.size, 0.0); assertEquals(0xFFFFFF, c.color(0)); assertEquals(2.0, c[AssProp.BORDER_X], 0.0)
        assertEquals(0x10FFFFFF, d.color(0)); assertEquals(0x80, AssColor.alpha(d.color(2)))
        assertTrue(e.bold); assertEquals("Tahoma", e.font)
        assertFalse(f.bold); assertEquals("Arial", f.font)
    }

    @Test fun `a style of another name is taken by its tag`() {
        val alt = AssStyle(name = "Alt", font = "Tahoma", size = 30.0, italic = true)
        val l = line("أ{\\rAlt}ب{\\rNone}ج")
        val by: (String) -> AssStyle? = { if (it == "Alt") alt else null }
        assertEquals("Tahoma", l.look(1, s, by).font); assertTrue(l.look(1, s, by).italic)
        assertEquals("Arial", l.look(2, s, by).font)
    }

    private fun italic(raw: String, from: Int, to: Int, on: Boolean, style: AssStyle = s) = line(raw).set(from, to, listOf(AssProp.ITALIC), listOf(TagLine.flag(AssProp.ITALIC, on)), style).toString()

    @Test fun `italic on the whole line and off again leaves nothing behind`() {
        assertEquals("{\\i1}نص كامل", italic("نص كامل", 0, 7, true))
        assertEquals("نص كامل", italic("{\\i1}نص كامل", 0, 7, false))
        assertEquals("{\\an8\\i1}نص", italic("{\\an8}نص", 0, 2, true))
        assertEquals("{\\an8}نص", italic("{\\an8\\i1}نص", 0, 2, false))
        // a style that is italic itself
        assertEquals("{\\i0}نص", italic("نص", 0, 2, false, s.copy(italic = true)))
        assertEquals("نص", italic("{\\i0}نص", 0, 2, true, s.copy(italic = true)))
        // what was said of it in the middle goes
        assertEquals("{\\i1}واحد اثنان ثلاثة", italic("واحد {\\i1}اثنان{\\i0} ثلاثة", 0, 16, true))
    }

    @Test fun `italic on a word, and what comes after stays as it was`() {
        assertEquals("واحد {\\i1}اثنان{\\i0} ثلاثة", italic("واحد اثنان ثلاثة", 5, 10, true))
        assertEquals("واحد اثنان ثلاثة", italic("واحد {\\i1}اثنان{\\i0} ثلاثة", 5, 10, false))
        assertEquals("واحد {\\i1}اثنان", italic("واحد اثنان", 5, 10, true))
        assertEquals("{\\i1}واحد {\\i0}اثنان{\\i1} ثلاثة", italic("{\\i1}واحد اثنان ثلاثة", 5, 10, false))
        // two words beside one another become one
        assertEquals("{\\i1}واحد اثنان{\\i0} ثلاثة", italic("واحد {\\i1}اثنان{\\i0} ثلاثة", 0, 5, true))
        // the tag that comes after is of something else, and stays where it is
        assertEquals("أ{\\i1}ب{\\i0\\c&H0000FF&}ج", italic("أب{\\c&H0000FF&}ج", 1, 2, true))
    }

    @Test fun `a wider tag stays, and is answered`() {
        // \r in the middle takes the line back to its style: what is set of the whole line is said again after it
        assertEquals("{\\i1}أب{\\r\\i1}ج", italic("أب{\\r}ج", 0, 3, true))
        assertEquals("أب{\\r}ج", italic("{\\i1}أب{\\r\\i1}ج", 0, 3, false))
        val only = line("{\\bord2}نص").set(0, 2, listOf(AssProp.BORDER_X), listOf(TagLine.tag("xbord", 5.0)), s.copy(outlineWidth = 1.0)).toString()
        assertEquals("{\\bord2\\xbord5}نص", only)
        assertEquals("{\\bord4}نص", line("{\\xbord1\\ybord2}نص").set(0, 2, AssProp.BORDER, listOf(TagLine.tag("bord", 4.0)), s).toString())
        assertEquals("نص", line("{\\bord4}نص").set(0, 2, AssProp.BORDER, listOf(TagLine.tag("bord", 2.0)), s).toString())
        assertEquals("{\\alpha&H80&\\1a&H00&}نص", line("{\\alpha&H80&}نص").set(0, 2, listOf(AssProp.ALPHA1), listOf(TagLine.alpha(AssProp.ALPHA1, 0)), s).toString())
    }

    @Test fun `a colour, a font and a size of a word`() {
        val l = line("من هنا إلى هناك")
        val red = l.set(3, 6, listOf(AssProp.COLOR1), listOf(TagLine.color(AssProp.COLOR1, AssColor.of(255, 0, 0))), s)
        assertEquals("من {\\c&H0000FF&}هنا{\\c&HFFFFFF&} إلى هناك", red.toString())
        val font = red.set(3, 6, listOf(AssProp.FONT), listOf(AssTag("fn", "Noto Naskh Arabic")), s)
        assertEquals("من {\\c&H0000FF&\\fnNoto Naskh Arabic}هنا{\\fnArial\\c&HFFFFFF&} إلى هناك", font.toString())
        assertEquals("من هنا إلى هناك", font.set(0, 15, listOf(AssProp.FONT), listOf(AssTag("fn", "Arial")), s).set(0, 15, listOf(AssProp.COLOR1), listOf(TagLine.color(AssProp.COLOR1, 0xFFFFFF)), s).toString())
        assertNull(red.over(0, 15, AssProp.COLOR1, s))
        assertEquals(255.0, red.over(3, 6, AssProp.COLOR1, s)!!, 0.0)
        assertNull(font.fontOver(0, 15, s)); assertEquals("Arial", red.fontOver(0, 15, s))
    }

    @Test fun `the place of a line`() {
        val res = 1280 to 720
        val st = s.copy(marginL = 40, marginR = 60, marginV = 30)
        assertEquals(AssPoint(630.0, 690.0), AssLine.anchor(line("نص"), st, null, res))
        assertEquals(AssPoint(40.0, 30.0), AssLine.anchor(line("{\\an7}نص"), st, null, res))
        assertEquals(AssPoint(1220.0, 360.0), AssLine.anchor(line("{\\an6}نص"), st, null, res))
        assertEquals(AssPoint(630.0, 700.0), AssLine.anchor(line("نص"), st, CueInfo(marginV = "20"), res))
        assertEquals(AssPoint(5.0, 6.5), AssLine.anchor(line("{\\pos(5,6.5)}نص"), st, null, res))
        // of two places the first counts
        assertEquals(AssPoint(1.0, 2.0), AssLine.pos(line("{\\pos(1,2)}ن{\\pos(3,4)}ص")))
        assertNull(AssLine.pos(line("{\\move(1,2,3,4)\\pos(5,6)}نص")))
        assertEquals(AssMove(AssPoint(1.0, 2.0), AssPoint(3.0, 4.0), 100, 200), AssLine.move(line("{\\move(1,2,3,4,200,100)}نص")))
        assertEquals("{\\an8\\pos(640,80.5)}نص", AssLine.place(line("{\\an8\\move(1,2,3,4)}نص"), AssPoint(640.0, 80.499999)).toString())
        assertEquals("{\\an8}نص", AssLine.place(line("{\\an8\\pos(1,2)}نص"), null).toString())
        assertEquals("نص", AssLine.place(line("{\\pos(1,2)}نص"), null).toString())
        assertEquals("{\\move(0,0,10,20,0,500)}نص", AssLine.moves(line("{\\pos(0,0)}نص"), AssMove(AssPoint(0.0, 0.0), AssPoint(10.0, 20.0), 0, 500)).toString())
    }

    @Test fun `alignment, fading, clip`() {
        assertEquals("{\\an8}نص", AssLine.aligned(line("نص"), 8, s).toString())
        assertEquals("نص", AssLine.aligned(line("{\\an8}نص"), 2, s).toString())
        assertEquals("{\\an5}نص", AssLine.aligned(line("{\\a6}نص"), 5, s).toString())
        assertEquals(8, AssLine.align(line("{\\a6}نص"), s)); assertEquals(2, AssLine.align(line("{\\an0}نص"), s))
        assertEquals(200 to 300, AssLine.fade(line("{\\fad(200,300)}نص")))
        assertNull(AssLine.fade(line("{\\fade(255,0,255,0,200,800,1000)}نص")))
        assertEquals("{\\fad(150,0)}نص", AssLine.faded(line("نص"), 150, 0).toString())
        assertEquals("نص", AssLine.faded(line("{\\fad(150,0)}نص"), 0, 0).toString())
        assertEquals("{\\iclip(10,20,30,40)}نص", AssLine.clipped(line("{\\clip(0,0,5,5)}نص"), AssClip(30, 40, 10, 20, true)).toString())
        assertEquals("m 0 0 l 100 0 100 100", AssLine.clip(line("{\\clip(m 0 0 l 100 0 100 100)}نص"))!!.drawing)
    }

    @Test fun `what comes to be`() {
        val c = AssLine.changes(line("{\\t(\\fs60)\\t(2,\\bord0)\\t(100,200,\\frz360)\\t(0,500,0.5,\\c&H0000FF&\\blur3)}نص"))
        assertEquals(4, c.size)
        assertEquals(AssChange(0, 0, 1.0, listOf(AssTag("fs", "60"))), c[0]); assertEquals(2.0, c[1].accel, 0.0); assertEquals(100 to 200, c[2].t1 to c[2].t2)
        assertEquals(listOf("c", "blur"), c[3].tags.map { it.name })
        assertEquals("\\t(0,500,0.5,\\c&H0000FF&\\blur3)", AssLine.written(c[3]).toString())
        assertEquals("\\t(\\fs60)", AssLine.written(c[0]).toString())
    }

    @Test fun `a style line and back`() {
        val raw = "Style: لافتة,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,2,1.5,2,10,10,10,1"
        val st = AssStyle.parse(raw)!!
        assertEquals("لافتة", st.name); assertTrue(st.bold); assertEquals(1.5, st.shadowDepth, 0.0); assertEquals(0x80, AssColor.alpha(st.shadow))
        assertEquals(raw, st.toString())
        // the numbers of other programs: a comma's name, a colour as a number, a flag as 1
        val o = AssStyle.parse("Style: A,B,20.50,16777215,65535,0,&H0,1,1,0,0,100,100,0.5,0,3,1,0,8,5,5,5,178")!!
        assertEquals(0xFFFFFF, o.primary); assertEquals(0x00FFFF, o.secondary); assertTrue(o.italic); assertEquals(AssStyle.BOX, o.border); assertEquals(8, o.alignment)
        assertEquals("Style: A,B,20.5,&H00FFFFFF,&H0000FFFF,&H00000000,&H00000000,-1,-1,0,0,100,100,0.5,0,3,1,0,8,5,5,5,178", o.toString())
        assertEquals("33.3333", AssStyle.number(33.33333333)); assertEquals("1920", AssStyle.number(1920.0)); assertEquals("0.6", AssStyle.short(0.6000001)); assertEquals("0", AssStyle.short(-0.0001))
    }

    @Test fun `the head of a script keeps what is not touched`() {
        val head = "[Script Info]\n; تعليق\nTitle: حلقة\nPlayResX: 1280\nPlayResY: 720\n\n[Aegisub Project Garbage]\nVideo File: a.mkv\n\n[V4+ Styles]\n${AssStyle.FORMAT}\n" +
            "Style: Default,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1\nStyle: Sign, Tahoma ,30,&HFFFFFF,&HFF,&H0,&H0,0,0,0,0,100,100,0,0,1,2,2,8,10,10,10,1\n\n[Events]\n${Assa.EVENTS_FORMAT}"
        val h = AssHead.parse(head)
        assertEquals(head, h.toString()); assertEquals(1280 to 720, h.playRes); assertEquals(listOf("Default", "Sign"), h.styles.map { it.name })
        // one style changed: the other keeps its line as it was written, spaces and all
        val next = h.withStyles(listOf(h.styles[0].copy(size = 60.0), h.styles[1]))
        assertEquals(head.replace("Default,Arial,48", "Default,Arial,60"), next.toString())
        assertEquals(head, next.withStyles(h.styles).toString().replace("&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,8", "&HFFFFFF,&HFF,&H0,&H0,0,0,0,0,100,100,0,0,1,2,2,8"))
        val more = h.withStyles(h.styles + AssStyle(name = "New")).withInfo("PlayResX", "1920").withInfo("WrapStyle", "0").withInfo("Title", null)
        assertEquals(1920 to 720, more.playRes); assertNotNull(more.style("new")); assertNull(more.info("title")); assertEquals("0", more.info("WrapStyle"))
        assertEquals(384 to 288, AssHead.usual("x").playRes); assertFalse(AssHead.usual("x").hasPlayRes)
        // fields in another order are read by the script's own «Format:», and written in the usual one when a style is changed
        val odd = AssHead.parse("[V4+ Styles]\nFormat: Name, Fontsize, Fontname, PrimaryColour\nStyle: A, 33, Tahoma, &H0000FF")
        assertEquals("Tahoma", odd.styles[0].font); assertEquals(33.0, odd.styles[0].size, 0.0)
        assertTrue(odd.withStyles(listOf(odd.styles[0].copy(italic = true))).toString().startsWith("[V4+ Styles]\n${AssStyle.FORMAT}\nStyle: A,Tahoma,33,"))
        // a script with no styles at all
        val none = AssHead.parse("[Script Info]\nTitle: x\n\n[Events]\n${Assa.EVENTS_FORMAT}").withStyles(listOf(AssStyle()))
        assertEquals(listOf("Default"), AssHead.parse(none.toString()).styles.map { it.name }); assertTrue(none.toString().indexOf("[V4+ Styles]") < none.toString().indexOf("[Events]"))
        assertEquals("لافتة - نسخة (2)", AssHead.free("لافتة") { it in setOf("لافتة", "لافتة - نسخة") })
    }

    @Test fun `tags that come among the words of an Arabic line leave them in their order`() {
        val style = AssStyle()
        val was = TagLine.parse("هل رأيت إلى أين ذهب؟")
        val now = was.set(8, 16, listOf(AssProp.ITALIC), listOf(TagLine.flag(AssProp.ITALIC, true)), style)
        assertEquals("{\\fe-1}هل رأيت {\\i1}إلى أين {\\i0}ذهب؟", AssLine.inOrder(was, now, style).toString())
        // one whose style has it already, a line from the left, and one with tags that were there before: as they are
        assertEquals(now.toString(), AssLine.inOrder(was, now, style.copy(encoding = -1)).toString())
        val latin = TagLine.parse("one two"); val made = latin.set(4, 7, listOf(AssProp.ITALIC), listOf(TagLine.flag(AssProp.ITALIC, true)), style)
        assertEquals("one {\\i1}two", AssLine.inOrder(latin, made, style).toString())
        val more = now.set(0, 2, listOf(AssProp.BOLD), listOf(TagLine.flag(AssProp.BOLD, true)), style)
        assertEquals(0, AssLine.inOrder(now, more, style).count("fe"))
        // and the last of them taken away, the line is as it was
        val ordered = AssLine.inOrder(was, now, style)
        assertEquals(was.toString(), AssLine.inOrder(ordered, ordered.set(8, 16, listOf(AssProp.ITALIC), listOf(TagLine.flag(AssProp.ITALIC, false)), style), style).toString())
        assertTrue(AssLine.auto(ordered, style)); assertFalse(AssLine.auto(was, style))
    }

    // ---------------------------------------------------------------- {\t}

    private fun change(raw: String, n: Int, from: Int, to: Int, c: AssChange?, style: AssStyle = s) = line(raw).change(n, from, to, c, style).toString()
    private fun to(vararg tags: String, t1: Int = 0, t2: Int = 0, accel: Double = 1.0) = AssChange(t1, t2, accel, tags.map(AssTag::of))

    @Test fun `a change of the whole line, made, changed and taken out`() {
        assertEquals("{\\t(\\fs96)}نص", change("نص", 0, 0, 2, to("\\fs96")))
        assertEquals("{\\an8\\t(0,500,1.5,\\fs96\\c&H0000FF&)}نص", change("{\\an8}نص", 0, 0, 2, to("\\fs96", "\\c&H0000FF&", t2 = 500, accel = 1.5)))
        assertEquals("{\\an8\\t(200,500,\\fs96)\\i1}نص", change("{\\an8\\t(\\fs50)\\i1}نص", 0, 0, 2, to("\\fs96", t1 = 200, t2 = 500)))
        assertEquals("{\\an8\\i1}نص", change("{\\an8\\t(\\fs50)\\i1}نص", 0, 0, 2, null))
        assertEquals("نص", change("{\\t(\\fs50)}نص", 0, 0, 2, to()))
        // the second one, the first as it was
        assertEquals("{\\t(0,200,\\fs96)\\t(200,400,\\fs48)}نص", change("{\\t(0,200,\\fs96)}نص", 1, 0, 2, to("\\fs48", t1 = 200, t2 = 400)))
    }

    @Test fun `a change of some letters ends after them`() {
        val a = change("نص يتغير هنا", 0, 3, 8, to("\\c&H0000FF&", "\\bord6"))
        assertEquals("نص {\\t(\\c&H0000FF&\\bord6)}يتغير{\\bord2\\c&HFFFFFF&}" + " هنا", a)
        // what ends it is not a needless tag, though it says what the style says
        val b = line(a).set(3, 8, listOf(AssProp.ITALIC), listOf(TagLine.flag(AssProp.ITALIC, true)), s).toString()
        assertTrue(b, "\\bord2" in b && "\\c&HFFFFFF&" in b)
        assertTrue(line(a).look(5, s).changes(AssProp.COLOR1)); assertFalse(line(a).look(9, s).changes(AssProp.COLOR1))
        // one tag less in it: what ended that goes as well; and with all of it gone nothing is left
        assertEquals("نص {\\t(\\bord6)}يتغير{\\bord2} هنا", change(a, 0, 3, 8, to("\\bord6")))
        assertEquals("نص يتغير هنا", change(a, 0, 3, 8, null))
        // a change that went on to the end of the line goes on to it
        assertEquals("{\\t(\\fs96)}نص يتغير", change("{\\t(\\fs50)}نص يتغير", 0, 0, 2, to("\\fs96")))
    }

    @Test fun `how high the largest letters come to be`() {
        assertEquals(48.0, AssLine.tallest(line("نص"), s), 0.0); assertEquals(96.0, AssLine.tallest(line("نص{\\fscy200}آخر"), s), 0.0)
        assertEquals(480.0, AssLine.tallest(line("{\\fs96\\t(\\fscx500)}نص"), s), 0.0); assertEquals(60.0, AssLine.tallest(line("{\\fs1\\fscx6000\\fscy6000}نص"), s), 0.0)
        assertEquals(400.0, AssLine.tallest(line("نص{\\t(0,500,\\fs400)}آخر{\\fs10}"), s), 0.0)
    }

    @Test fun `what a line begins with is set before what it is on its way to`() {
        fun size(raw: String, from: Int, to: Int, v: Double) = line(raw).set(from, to, listOf(AssProp.SIZE), listOf(TagLine.tag("fs", v)), s).toString()
        assertEquals("{\\fs60\\t(0,500,\\fs96)}نص", size("{\\t(0,500,\\fs96)}نص", 0, 2, 60.0))
        assertEquals("{\\t(0,500,\\fs96)}نص", size("{\\fs60\\t(0,500,\\fs96)}نص", 0, 2, 48.0))
        assertEquals("{\\an8\\fs60\\t(0,500,\\fs96)\\i1}نص", size("{\\an8\\t(0,500,\\fs96)\\i1}نص", 0, 2, 60.0))
        // some letters of a line that goes elsewhere as a whole: they stay as they are set, the others go on
        assertEquals("{\\t(\\fs96\\bord4)}نص {\\fs60}آخر{\\fs48\\t(\\fs96)} هنا", size("{\\t(\\fs96\\bord4)}نص آخر هنا", 3, 6, 60.0))
        assertEquals("{\\t(\\fs96)\\fs60}نص{\\fs48\\t(\\fs96)} آخر", size("{\\t(\\fs96)}نص آخر", 0, 2, 60.0))
        // without its tags a word goes nowhere, and what is after it goes on
        assertEquals("نص {\\i1}آخر", line("{\\t(\\fs96)\\i1}نص آخر").bareOver(0..1, s).toString().replace("{\\i1\\t(\\fs96)}", "{\\i1}").let { it.replace("نص{\\i1} ", "نص {\\i1}") })
        // a new change of a word, in a line on its way as a whole
        val a = change("{\\t(\\fs96)}نص آخر هنا", 1, 3, 6, to("\\fs30", t1 = 100, t2 = 200))
        assertEquals("{\\t(\\fs96)}نص {\\t(100,200,\\fs30)}آخر{\\fs48\\t(\\fs96)} هنا", a)
    }

    // ---------------------------------------------------------------- whatever is written in a line

    private val alt = AssStyle(name = "Alt", font = "Tahoma", size = 30.0, italic = true, primary = 0x20112233, outlineWidth = 3.0)
    private val by: (String) -> AssStyle? = { if (it == "Alt") alt else null }
    private val written = listOf(
        "\\i1", "\\i0", "\\i", "\\b1", "\\b0", "\\b700", "\\u1", "\\s1", "\\fs40", "\\fs+2", "\\fs", "\\c&H0000FF&", "\\1c&H00FF00&", "\\c", "\\3c&H102030&", "\\alpha&H80&", "\\1a&H10&", "\\3a&HFF&", "\\bord3", "\\xbord1", "\\ybord0",
        "\\bord", "\\shad0", "\\xshad-2", "\\blur2", "\\be1", "\\fscx120", "\\fscy80", "\\fsc", "\\fsp3", "\\frz15", "\\frx10", "\\fax0.1", "\\r", "\\rAlt", "\\fnTahoma", "\\fn", "\\an8", "\\pos(1,2)", "\\k20", "\\xyz",
        "\\t(\\fs60)", "\\t(0,500,\\c&H00FF00&)", "\\t(100,300,1.5,\\bord5\\fscx150)", "\\t(\\alpha&HFF&)", "\\t(200,400,\\xbord3\\1a&H40&)", "\\t(300,900,\\frz90\\fs20)"
    )
    private fun any(r: java.util.Random, most: Int = 5): String {
        val sb = StringBuilder(); val n = 3 + r.nextInt(7)
        for (k in 0..n) {
            if (r.nextInt(3) == 0) repeat(1 + r.nextInt(2)) { sb.append('{'); if (r.nextInt(9) == 0) sb.append("كلام") else repeat(1 + r.nextInt(most)) { sb.append(written[r.nextInt(written.size)]) }; sb.append('}') }
            if (k < n) sb.append("ابتثجحخدذ"[k])
        }
        return sb.toString()
    }
    /** All that a letter is, and is on its way to. */
    private fun all(l: TagLine, k: Int, but: Collection<AssProp> = emptyList()) = l.look(k, s, by).let { x -> AssProp.entries.filter { it !in but }.map { p -> "$p ${if (p == AssProp.FONT) x.font else "%.4f".format(java.util.Locale.US, x[p])} ${x.way(listOf(p)).joinToString("")}" } }

    @Test fun `what is set is set, and nothing else`() {
        val r = java.util.Random(59)
        val tools = listOf(
            listOf(AssProp.ITALIC) to listOf("\\i1"), listOf(AssProp.ITALIC) to listOf("\\i0"), listOf(AssProp.BOLD) to listOf("\\b1"), listOf(AssProp.SIZE) to listOf("\\fs64"), listOf(AssProp.SIZE) to listOf("\\fs48"), listOf(AssProp.COLOR1) to listOf("\\c&HAA00BB&"),
            listOf(AssProp.ALPHA1) to listOf("\\1a&H33&"), listOf(AssProp.COLOR3) to listOf("\\3c&H0A0B0C&"), AssProp.BORDER to listOf("\\bord7"), AssProp.SHADOW to listOf("\\shad1"), listOf(AssProp.BLUR) to listOf("\\blur1"),
            listOf(AssProp.SCALE_X) to listOf("\\fscx90"), listOf(AssProp.SPACING) to listOf("\\fsp1"), listOf(AssProp.TURN_Z) to listOf("\\frz-20"), listOf(AssProp.FONT) to listOf("\\fnTahoma"), listOf(AssProp.BORDER_X) to listOf("\\xbord6")
        )
        repeat(6_000) {
            val raw = any(r); val l = line(raw); val n = l.plain.length
            val a = r.nextInt(n); val b = a + 1 + r.nextInt(n - a)
            val (props, tags) = tools[r.nextInt(tools.size)]
            val said = tags.map(AssTag::of)
            val now = line(l.set(a, b, props, said, s, by).toString())
            val why = "$raw  $a..$b $tags  →  $now"
            assertEquals(why, l.plain, now.plain)
            val wanted = Look(s, by).also { x -> said.forEach(x::take) }
            for (k in 0 until n) {
                if (k !in a until b) assertEquals("$why at $k", all(l, k), all(now, k))
                else {
                    assertEquals("$why at $k", all(l, k, props), all(now, k, props))
                    val x = now.look(k, s, by)
                    for (p in props) if (p == AssProp.FONT) assertEquals("$why at $k", wanted.font, x.font) else assertEquals("$why at $k", wanted[p], x[p], 1e-6)
                }
            }
            // set again, nothing is written
            assertEquals(why, now.toString(), now.set(a, b, props, said, s, by).toString())
            val bare = line(l.bareOver(a until b, s, by).toString())
            for (k in 0 until n) assertEquals("$raw  $a..$b bare  →  $bare at $k", if (k in a until b) all(line(bare.plain), k, listOf(AssProp.ENCODING)) else all(l, k, listOf(AssProp.ENCODING)), all(bare, k, listOf(AssProp.ENCODING)))
        }
    }

    @Test fun `a change is of its letters, and what is after them goes its way`() {
        val r = java.util.Random(60)
        repeat(4_000) {
            val raw = any(r); val l = line(raw); val n = l.plain.length
            val a = r.nextInt(n); val b = a + 1 + r.nextInt(n - a)
            val c = listOf(to("\\fs70", t1 = 10, t2 = 20), to("\\c&H123456&", "\\bord9", t1 = 30, t2 = 90), to("\\1a&H77&", "\\frz45"))[r.nextInt(3)]
            val now = line(l.change(l.changes().size, a, b, c, s, by).toString())
            val props = c.tags.flatMap { AssProp.of(it.name) }
            val why = "$raw  $a..$b ${AssLine.written(c)}  →  $now"
            for (k in 0 until n) if (k !in a until b) assertEquals("$why at $k", all(l, k), all(now, k)) else assertEquals("$why at $k", all(l, k, props), all(now, k, props))
            for (p in props) assertTrue(why, now.look(a, s, by).changes(p))
        }
    }
}
