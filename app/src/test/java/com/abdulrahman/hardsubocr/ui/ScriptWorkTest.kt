package com.abdulrahman.hardsubocr.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import com.abdulrahman.hardsubocr.core.AssChange
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssKaraoke
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssStylesFile
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.AssTime
import com.abdulrahman.hardsubocr.core.FindReplace
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.data.StyleShelf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 3.0.59: a subtitle worked on as SRT or as ASS, and what the hands on its styles and its tags do to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScriptWorkTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var s: Settings
    private lateinit var ed: SubtitleEditor
    private lateinit var hands: LineHands
    private val srt = "1\n00:00:01,000 --> 00:00:03,000\nهل رأيت إلى أين ذهب؟\n\n2\n00:00:04,000 --> 00:00:05,500\nنعم\n".toByteArray()

    @Before fun start() {
        s = Settings(ctx)
        ed = SubtitleEditor(ctx, CoroutineScope(Dispatchers.Unconfined), s)
        hands = LineHands(ed)
    }
    private fun text(i: Int = 0) = ed.cues[i].e.text
    /** The subtitle as a script, its first line open. */
    private fun script() { s.editorAss = true; ed.openBytesForTest("فيلم.srt", srt); ed.selected = 0; Snapshot.sendApplyNotifications() }

    @Test fun `SRT stays SRT, and has neither styles nor tags`() {
        ed.openBytesForTest("فيلم.srt", srt)
        assertEquals(SubFormat.SUBRIP, ed.format); assertNull(ed.head); assertEquals(emptyList<AssStyle>(), ed.styles)
        ed.filmIs(1920 to 1080); assertNull(ed.head)
        assertEquals("فيلم.srt", ed.fileName)
    }

    @Test fun `worked on as ASS, it takes the film's measure, and is a file of its own`() {
        script()
        assertEquals(SubFormat.ASSA, ed.format); assertEquals("فيلم.ass", ed.fileName); assertFalse(ed.dirty)
        ed.filmIs(1920 to 1080); assertEquals(1920 to 1080, ed.playRes)
        ed.filmIs(1280 to 720); assertEquals(1280 to 720, ed.playRes)
        // changed by hand, it is as it was made
        ed.restyle(listOf(ed.styles[0].copy(size = 90.0))); ed.filmIs(1920 to 1080); assertEquals(1280 to 720, ed.playRes)
        // an ASS file is what it is, whatever the start page says
        val own = SubFormats.toText(ed.docForTest(), "x")
        s.editorAss = false; ed.openBytesForTest("آخر.ass", own.toByteArray()); assertEquals(SubFormat.ASSA, ed.format); assertEquals(90.0, ed.styles[0].size, 0.0)
    }

    @Test fun `changed into another format, it never goes over its file, and goes back with one step`() {
        val f = File.createTempFile("line", ".ass")
        script(); ed.saveAs(Uri.fromFile(f), { _, _ -> }, {})
        val was = f.readText(); assertTrue("[V4+ Styles]" in was)
        ed.convertTo(SubFormat.SUBRIP); assertNull(ed.head)
        assertFalse(ed.save({ _, _ -> }, {})); assertEquals(was, f.readText())
        ed.undo(); assertEquals(SubFormat.ASSA, ed.format); assertNotNull(ed.head)
    }

    /** 3.0.62: a script has hundredths of a second. What the editor shows is what its file has, saved and opened again; the subtitle it came from has its thousandths again. */
    @Test fun `the times of a script are those of its file, and the thousandths are kept for SRT`() {
        val times = listOf(1_004L to 3_005L, 4_126L to 5_499L, 6_000L to 6_004L, 132_882L to 134_567L)
        val file = times.mapIndexed { k, t -> "${k + 1}\n${Timestamps.srt(t.first)} --> ${Timestamps.srt(t.second)}\nسطر ${k + 1}\n" }.joinToString("\n").toByteArray()
        fun now() = ed.cues.map { it.e.startMs to it.e.endMs }
        s.editorAss = true; ed.openBytesForTest("فيلم.srt", file); assertFalse(ed.dirty)
        val seen = listOf(1_000L to 3_010L, 4_130L to 5_500L, 6_000L to 6_010L, 132_880L to 134_570L)
        assertEquals(seen, now()); assertEquals("0:02:12.88", ed.time(ed.cues[3].e.startMs))
        // worked on, saved, opened again
        ed.assign(listOf(0), ed.styles[0].name); ed.setText(1, "{\\i1}سطر{\\i0} 2")
        val f = File.createTempFile("line", ".ass"); ed.saveAs(Uri.fromFile(f), { _, _ -> }, {})
        assertEquals(seen, now())
        assertTrue("Dialogue: 0,0:02:12.88,0:02:14.57," in f.readText())
        val again = SubtitleEditor(ctx, CoroutineScope(Dispatchers.Unconfined), s); again.openBytesForTest("فيلم.ass", f.readBytes())
        assertEquals(seen, again.cues.map { it.e.startMs to it.e.endMs }); assertEquals(f.readText().removePrefix("\uFEFF"), SubFormats.toText(again.docForTest(), "x").removePrefix("\uFEFF"))
        // as SRT it is what it was; and as a script again, what it was there
        ed.convertTo(SubFormat.SUBRIP); assertEquals(times, now()); assertEquals("00:02:12,882", ed.time(ed.cues[3].e.startMs))
        ed.convertTo(SubFormat.ASSA); assertEquals(seen, now())
        // a time changed by hand is that one; the other of its line is what it was
        ed.setTimes(3, 132_900, 134_570); ed.convertTo(SubFormat.SUBRIP); assertEquals(132_900L to 134_567L, now()[3]); assertEquals(times.take(3), now().take(3))
        ed.undo(); ed.undo(); assertEquals(seen, now())
    }

    /** With the film there, a time that lies on one of its frames does not go past it; a script saved already is left as it is in its file. */
    @Test fun `with the film, the lines stay on their frames`() {
        val step = 1001 / 30.0
        val at = listOf(120, 185, 231, 3_987).map { Math.round(it * step) to Math.round((it + 61) * step) }
        val file = at.mapIndexed { k, t -> "${k + 1}\n${Timestamps.srt(t.first)} --> ${Timestamps.srt(t.second)}\nسطر\n" }.joinToString("\n").toByteArray()
        fun frame(ms: Long) = Math.ceil((ms - 0.51) / step - 1e-9).toInt()
        s.editorAss = true; ed.openBytesForTest("فيلم.srt", file)
        ed.framesAre(AssTime.Frames(500 * step, step))
        assertEquals(listOf(120, 185, 231, 3_987).flatMap { listOf(it, it + 61) }, ed.cues.flatMap { listOf(frame(it.e.startMs), frame(it.e.endMs)) })
        assertTrue(ed.cues.all { it.e.startMs % 10 == 0L && it.e.endMs % 10 == 0L }); assertFalse(ed.dirty); assertFalse(ed.canUndo)
        val was = ed.cues.map { it.e.startMs to it.e.endMs }
        val f = File.createTempFile("line", ".ass"); ed.saveAs(Uri.fromFile(f), { _, _ -> }, {})
        ed.framesAre(AssTime.Frames(3.0, 1000 / 24.0)); assertEquals(was, ed.cues.map { it.e.startMs to it.e.endMs }); assertFalse(ed.dirty)
        // taken from the film where it stands: never after that frame
        ed.setStartAt(0, 4_009); assertEquals(4_000L, ed.cues[0].e.startMs); ed.setEndAt(0, 6_006); assertEquals(6_000L, ed.cues[0].e.endMs)
        ed.convertTo(SubFormat.SUBRIP); ed.setStartAt(0, 4_009); assertEquals(4_009L, ed.cues[0].e.startMs)
    }

    /** 3.0.60: the player's lines set up, over the film's own: the script's stand there too, but what is put to the top stands at the top. */
    @Test fun `lines the player has high up, and the top is the top`() {
        s.playerSubY = 0.72f
        val upper = "1\n00:00:01,000 --> 00:00:03,000\nهل رأيت إلى أين ذهب؟\n\n2\n00:00:02,000 --> 00:00:05,500\n{\\an8}انتظراني\n".toByteArray()
        ed.openBytesForTest("فيلم.srt", upper); ed.filmIs(1920 to 1080); ed.convertTo(SubFormat.ASSA)
        fun margin(i: Int) = ed.cues[i].e.info?.marginV?.toIntOrNull() ?: 0
        assertEquals(302, ed.styles[0].marginV)
        assertEquals(0, margin(0)); assertEquals(65, margin(1))
        // by a tag, one step there and one back
        ed.align(listOf(0), 8); assertEquals("{\\an8}هل رأيت إلى أين ذهب؟", text()); assertEquals(65, margin(0))
        ed.align(listOf(0), 2); assertEquals("هل رأيت إلى أين ذهب؟", text()); assertEquals(0, margin(0))
        ed.align(listOf(0), 9); assertEquals(65, margin(0)); ed.undo(); assertEquals("هل رأيت إلى أين ذهب؟", text()); assertEquals(0, margin(0))
        // where the player has them low, nothing of it is needed
        s.playerSubY = 0.95f; ed.openBytesForTest("فيلم.srt", upper); ed.filmIs(1920 to 1080); ed.convertTo(SubFormat.ASSA)
        assertEquals(54, ed.styles[0].marginV); assertEquals(0, margin(1))
    }

    @Test fun `a word made italic and back, its line's words in their order`() {
        script()
        hands.letters = 8..14
        hands.flag(AssProp.ITALIC)
        assertEquals("{\\fe-1}هل رأيت {\\i1}إلى أين{\\i0} ذهب؟", text())
        assertEquals(1.0, hands.over(AssProp.ITALIC)); hands.letters = 0..5; assertEquals(0.0, hands.over(AssProp.ITALIC)); hands.letters = null; assertNull(hands.over(AssProp.ITALIC))
        hands.letters = 8..14; hands.flag(AssProp.ITALIC); assertEquals("هل رأيت إلى أين ذهب؟", text())
        ed.undo(); ed.undo(); assertEquals("هل رأيت إلى أين ذهب؟", text()); assertFalse(ed.canUndo)
    }

    @Test fun `a wheel turned is one step, whatever it passed`() {
        script()
        hands.holds(); for (k in 60..90) hands.number(AssProp.SIZE, k.toDouble(), held = true)
        assertEquals("{\\fs90}هل رأيت إلى أين ذهب؟", text())
        hands.holds(); hands.color(0, AssColor.of(255, 0, 0, 0x40), held = true)
        assertEquals("{\\fs90\\c&H0000FF&\\1a&H40&}هل رأيت إلى أين ذهب؟", text())
        ed.undo(); assertEquals("{\\fs90}هل رأيت إلى أين ذهب؟", text())
        hands.asStyle(listOf(AssProp.SIZE)); assertEquals("هل رأيت إلى أين ذهب؟", text())
    }

    @Test fun `a change is written once it changes something, and its end is set with the same tools`() {
        script()
        hands.startsChange(0)
        hands.holds(); hands.changed(held = true) { it.copy(t1 = 200, t2 = 900) }
        assertEquals("هل رأيت إلى أين ذهب؟", text()); assertFalse(ed.canUndo)
        val end = hands.end
        val size = ed.styles[0].size
        assertEquals(size, end.over(AssProp.SIZE)!!, 0.0)
        end.holds(); end.number(AssProp.SIZE, 120.0, held = true); end.number(AssProp.SIZE, 130.0, held = true)
        assertEquals("{\\t(200,900,\\fs130)}هل رأيت إلى أين ذهب؟", text())
        assertEquals(130.0, end.over(AssProp.SIZE)!!, 0.0); assertEquals(size, hands.over(AssProp.SIZE)!!, 0.0); assertEquals(size, end.rest(AssProp.SIZE), 0.0)
        end.holds(); end.color(0, AssColor.of(255, 0, 0), held = true)
        assertEquals("{\\t(200,900,\\fs130\\c&H0000FF&)}هل رأيت إلى أين ذهب؟", text())
        end.asStyle(listOf(AssProp.SIZE)); end.asStyle(AssProp.COLORS)
        assertEquals("هل رأيت إلى أين ذهب؟", text()); assertEquals(AssChange(200, 900, 1.0, emptyList()), hands.change)
        ed.undo(); assertEquals("{\\t(200,900,\\c&H0000FF&)}هل رأيت إلى أين ذهب؟", text()); hands.unchanged(); assertEquals("هل رأيت إلى أين ذهب؟", text())
    }

    @Test fun `several lines at once, each in its own style`() {
        script()
        ed.restyle(ed.styles + ed.styles[0].copy(name = "أغنية", size = 40.0)); ed.assign(listOf(1), "أغنية")
        ed.startMarking(0); ed.toggleMark(1)
        assertEquals(listOf(0, 1), hands.lines); assertNull(hands.over(AssProp.SIZE))
        hands.holds(); hands.number(AssProp.SIZE, 50.0, held = true)
        assertEquals("{\\fs50}هل رأيت إلى أين ذهب؟", text(0)); assertEquals("{\\fs50}نعم", text(1))
        hands.asStyle(listOf(AssProp.SIZE)); assertEquals("نعم", text(1))
    }

    @Test fun `words are searched and replaced, tags are not`() {
        script()
        ed.setText(0, "{\\fnArial\\i1}هل رأيت {\\i0}إلى أين ذهب؟"); ed.setText(1, "{\\an8}نعم 1")
        assertEquals(listOf("هل رأيت إلى أين ذهب؟", "نعم 1"), ed.words())
        val find = FindReplace()
        assertEquals(0, find.count("Arial", ed.words())); assertEquals(1, find.count("1", ed.words()))
        val all = ed.words().toMutableList(); find.replaceAll("رأيت", "شاهدت", all); ed.setWords(all)
        assertEquals("{\\fnArial\\i1}هل شاهدت {\\i0}إلى أين ذهب؟", text(0))
        ed.showRawTags(true); assertEquals(1, find.count("Arial", ed.words()))
    }

    @Test fun `cut and joined with their looks`() {
        script()
        ed.setText(0, "{\\an8}هل {\\i1}رأيت إلى{\\i0} أين")
        ed.split(0, "{\\an8}هل {\\i1}رأيت".length)
        assertEquals("{\\an8}هل {\\i1}رأيت", text(0)); assertEquals("{\\an8\\i1}إلى{\\i0} أين", text(1))
        ed.mergeNext(0); assertEquals("{\\an8}هل {\\i1}رأيت\n{\\r\\i1}إلى{\\i0} أين", text(0))
        assertEquals("هل رأيت\nإلى أين", TagLine.plain(text(0)))
    }

    @Test fun `karaoke over a line, one step`() {
        script()
        hands.holds(); hands.whole { x, y -> AssKaraoke.written(x, "k", AssKaraoke.even(x.plain, AssKaraoke.words(x.plain), ((y.endMs - y.startMs) / 10).toInt())) }
        assertEquals(200, AssKaraoke.parts(TagLine.parse(text())).sumOf { it.cs }); assertEquals(5, AssKaraoke.parts(TagLine.parse(text())).size)
        ed.undo(); assertEquals("هل رأيت إلى أين ذهب؟", text())
    }

    @Test fun `a storage keeps its styles, as large on another script's picture`() {
        val shelf = StyleShelf(ctx, s)
        val a = AssStyle(name = "حوار", font = "Tahoma", size = 48.0, outlineWidth = 2.0, marginV = 30)
        shelf.keep(a, 720)
        assertEquals(72.0, shelf.styles.single().size, 1e-9); assertEquals(45, shelf.styles.single().marginV)
        assertEquals(48.0, StyleShelf.taken(shelf.styles.single(), 720).size, 1e-9); assertEquals(144.0, StyleShelf.taken(shelf.styles.single(), 2160).size, 1e-9)
        shelf.keep(a.copy(size = 60.0), 720); assertEquals(1, shelf.styles.size); assertEquals(90.0, shelf.styles.single().size, 1e-9)
        assertTrue(shelf.create("Series")); assertEquals("Series", shelf.name); assertEquals(0, shelf.styles.size); assertFalse(shelf.create("Series")); assertFalse(shelf.create(" "))
        shelf.put(listOf(a, a.copy(name = "لافتة")))
        // read by another, as after the app was shut
        val until = System.currentTimeMillis() + 5_000
        var again = StyleShelf(ctx, s)
        while (again.styles.size != 2 && System.currentTimeMillis() < until) { Thread.sleep(20); again = StyleShelf(ctx, s) }
        assertEquals(listOf("حوار", "لافتة"), again.styles.map { it.name }); assertEquals(listOf(StyleShelf.FIRST, "Series"), again.names)
        again.open(StyleShelf.FIRST); assertEquals(90.0, again.styles.single().size, 1e-9)
        again.open("Series"); again.delete("Series"); assertEquals(StyleShelf.FIRST, again.name); assertEquals(listOf(StyleShelf.FIRST), again.names)
    }

    /** 3.0.62: styles out of old work taken into a storage: a script says what picture they were measured on, a storage of Aegisub's does not. */
    @Test fun `taken into a storage from a file, and given out as one`() {
        val shelf = StyleShelf(ctx, s)
        val a = AssStyle(name = "حوار", font = "Tahoma", size = 48.0); val b = AssStyle(name = "أغنية", italic = true, size = 40.0)
        shelf.keep(a, 720)
        // there as it is already, it does not come twice; another of its name in its place, or beside it
        assertEquals(1, shelf.takeIn(listOf(a, b), 720, instead = false, into = null)); assertEquals(listOf("حوار", "أغنية"), shelf.styles.map { it.name })
        val other = a.copy(size = 60.0)
        assertEquals(1, shelf.takeIn(listOf(other), 720, instead = false, into = null)); assertEquals(listOf("حوار", "أغنية", "حوار - نسخة"), shelf.styles.map { it.name })
        assertEquals(0, shelf.takeIn(listOf(other), 720, instead = false, into = null))
        assertEquals(1, shelf.takeIn(listOf(other), 720, instead = true, into = null)); assertEquals(90.0, shelf.styles[0].size, 1e-9); assertEquals(3, shelf.styles.size)
        // a storage of its own, named as its file
        assertEquals("Series", shelf.free("Series")); assertEquals(2, shelf.takeIn(listOf(a, b), 528, instead = false, into = "Series"))
        assertEquals("Series", shelf.name); assertEquals("series (2)", shelf.free("series")); assertEquals("Styles", shelf.free("???"))
        assertEquals(48.0, StyleShelf.taken(shelf.styles[0], 528).size, 1e-9)
        shelf.delete("Series"); shelf.styles.toList().forEach { x -> shelf.put(shelf.styles.filter { it !== x }) }

        // out as Aegisub's own, and as a script of styles alone; and in again, as they were
        val out = listOf(a, b.copy(alignment = 8, marginV = 30, outlineWidth = 1.5))
        val sty = AssStylesFile.sty(out, 720)
        assertEquals(2, sty.lineSequence().count { it.startsWith("Style: ") })
        AssStylesFile.parse("\uFEFF$sty").let { assertEquals(out, it.styles); assertEquals(720, it.high) }
        AssStylesFile.parse("\uFEFF" + AssStylesFile.script("x", out, 1280, 720)).let { assertEquals(out, it.styles); assertEquals(720, it.high) }
        assertFalse("Dialogue" in AssStylesFile.script("x", out, 1280, 720))
    }

    @Test fun `what picture a storage of Aegisub's was measured on`() {
        fun of(vararg sizes: Double) = sizes.mapIndexed { k, z -> AssStyle(name = "$k", size = z) }
        // its numbers go into the open script as they are, where they are of a usual size there
        assertEquals(1080, AssStylesFile.madeFor(of(75.0, 60.0, 80.0), 1080)); assertEquals(528, AssStylesFile.madeFor(of(38.0), 528)); assertEquals(720, AssStylesFile.madeFor(of(48.0, 200.0, 50.0), 720))
        assertEquals(1080, AssStylesFile.madeFor(of(75.0, 60.0, 80.0), 528)); assertEquals(288, AssStylesFile.madeFor(of(20.0), 1080)); assertEquals(480, AssStylesFile.madeFor(of(30.0), 1080))
        assertEquals(1080, AssStylesFile.madeFor(emptyList(), 1080))
    }

    @Test fun `styles of other files`() {
        val a = AssStyle(name = "حوار", size = 48.0); val b = AssStyle(name = "أغنية", italic = true)
        AssStylesFile.parse("\uFEFF$a\r\n$b\r\n").let { assertEquals(listOf("حوار", "أغنية"), it.styles.map { x -> x.name }); assertNull(it.high) }
        AssStylesFile.parse("[Script Info]\nPlayResX: 1280\nPlayResY: 720\n\n[V4+ Styles]\n${AssStyle.FORMAT}\n$a\n$a\n\n[Events]\nFormat: Layer, Start\n").let { assertEquals(1, it.styles.size); assertEquals(720, it.high) }
        assertEquals(0, AssStylesFile.parse("not a script").styles.size)
        // the older format (SSA): its numbers of a colour, its places, its border in the back colour
        val ssa = AssStylesFile.parse("[Script Info]\nScriptType: v4.00\nPlayResY: 480\n\n[V4 Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, TertiaryColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, AlphaLevel, Encoding\nStyle: Old,Arial,28,16777215,65535,255,8388608,-1,0,1,2,1,6,20,30,15,0,178\n")
        ssa.styles.single().let { x -> assertEquals(480, ssa.high); assertEquals("Old", x.name); assertEquals(0xFFFFFF, x.primary); assertEquals(0x800000, x.outline); assertTrue(x.bold); assertEquals(8, x.alignment); assertEquals(15, x.marginV); assertEquals(178, x.encoding) }
        assertEquals(AssTag("fs", "20"), AssTag.of("\\fs20"))
        assertEquals(SubEntry(0, 1, "x"), SubEntry(0, 1, "x"))
    }
}
