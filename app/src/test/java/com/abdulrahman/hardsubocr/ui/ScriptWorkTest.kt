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
import com.abdulrahman.hardsubocr.core.FindReplace
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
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

    @Test fun `styles of other files`() {
        val a = AssStyle(name = "حوار", size = 48.0); val b = AssStyle(name = "أغنية", italic = true)
        AssStylesFile.parse("\uFEFF$a\r\n$b\r\n").let { assertEquals(listOf("حوار", "أغنية"), it.styles.map { x -> x.name }); assertNull(it.high) }
        AssStylesFile.parse("[Script Info]\nPlayResX: 1280\nPlayResY: 720\n\n[V4+ Styles]\n${AssStyle.FORMAT}\n$a\n$a\n\n[Events]\nFormat: Layer, Start\n").let { assertEquals(1, it.styles.size); assertEquals(720, it.high) }
        assertEquals(0, AssStylesFile.parse("not a script").styles.size)
        assertEquals(AssTag("fs", "20"), AssTag.of("\\fs20"))
        assertEquals(SubEntry(0, 1, "x"), SubEntry(0, 1, "x"))
    }
}
