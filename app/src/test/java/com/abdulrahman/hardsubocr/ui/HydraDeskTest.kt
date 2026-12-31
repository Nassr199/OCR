package com.abdulrahman.hardsubocr.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.snapshots.Snapshot
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssPoint
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.Hydra
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.data.Settings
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

/** 3.0.63: HYDRA in the tags' panel: what is chosen, what is seen of it before it is done, and what it leaves in the file. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HydraDeskTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var ed: SubtitleEditor
    private lateinit var hands: LineHands
    private lateinit var desk: HydraDesk
    private val srt = "1\n00:00:01,000 --> 00:00:03,000\nهل رأيت إلى أين ذهب؟\n\n2\n00:00:04,000 --> 00:00:05,500\nنعم\n\n3\n00:00:05,000 --> 00:00:07,000\nلا أعرف\n".toByteArray()

    @Before fun start() {
        val s = Settings(ctx); s.editorAss = true
        ed = SubtitleEditor(ctx, CoroutineScope(Dispatchers.Unconfined), s); ed.openBytesForTest("فيلم.srt", srt); ed.filmIs(1920 to 1080); ed.selected = 0
        hands = LineHands(ed); desk = HydraDesk(hands); now()
    }
    private fun now() = Snapshot.sendApplyNotifications()
    private fun text(i: Int = 0) = ed.cues[i].e.text
    private fun lay(vararg t: String) { hands.laid = t.flatMap { AssTag.list(it) }; now() }
    private fun make() { now(); desk.makeForTest(null); now() }

    @Test fun `what the tools of the line set here goes into no line`() {
        val was = text()
        hands.tray.number(AssProp.BLUR, 3.0, held = true); hands.tray.color(0, AssColor.of(0xFF, 0x20, 0x10), held = false); now()
        assertEquals(was, text()); assertFalse(ed.canUndo); assertEquals("\\blur3\\c&H1020FF&", hands.laid.joinToString(""))
        assertEquals(3.0, hands.tray.over(AssProp.BLUR)!!, 0.0); assertEquals(0.0, hands.tray.rest(AssProp.BLUR), 0.0); assertEquals(0.0, hands.over(AssProp.BLUR)!!, 0.0)
        hands.tray.asStyle(listOf(AssProp.BLUR)); now(); assertEquals("\\c&H1020FF&", hands.laid.joinToString(""))
    }

    @Test fun `it is seen first, done with a touch, and undone with one step`() {
        val was = text(); lay("\\blur3\\bord6"); desk.way = HydraWay.TAGS; make()
        assertEquals("{\\blur3\\bord6}$was", ed.trial!!.values.single().single().text); assertEquals(was, text()); assertFalse(desk.isDone)
        assertNotNull(desk.grant()); now()
        assertEquals("{\\blur3\\bord6}$was", text()); assertNull(ed.trial); assertTrue("nothing of it is left to do", desk.isDone); assertEquals(0, ed.selected)
        ed.undo(); now(); assertEquals(was, text()); assertFalse("...until it is undone", desk.isDone); assertFalse(ed.canUndo)
        ed.redo(); now(); assertTrue(desk.isDone); lay("\\blur4\\bord6"); assertFalse("...or something else is wished for", desk.isDone)
    }

    @Test fun `letters of an Arabic line that change one by one stay in their order`() {
        lay("\\1c&H0000FF&"); desk.way = HydraWay.GRADIENT; make(); desk.grant()
        val l = TagLine.parse(text()); assertEquals("هل رأيت إلى أين ذهب؟", l.plain); assertEquals(20, l.count("c")); assertEquals("-1", l.last("fe")?.arg(0))
        // a gradient over it again leaves one colour to a letter
        lay("\\1c&HFF0000&"); make(); desk.grant(); assertEquals(20, TagLine.parse(text()).count("c")); assertEquals(1, TagLine.parse(text()).count("fe"))
    }

    @Test fun `a line cut into stripes is many, all of them picked, and one again with one step`() {
        ed.setText(0, "{\\clip(600,900,1300,1000)}هل رأيت؟"); lay("\\1c&H0000FF&"); desk.way = HydraWay.GRADIENT; desk.ask = desk.ask.copy(gradient = Hydra.Gradient.VERTICAL, stripe = 10.0); make()
        assertEquals(10, ed.trial!!.values.single().size); desk.grant(); now()
        assertEquals(12, ed.cues.size); assertTrue(ed.marking); assertEquals((0..9).toList(), hands.lines); assertTrue(ed.cues.take(10).all { it.e.startMs == 1_000L && "\\pos(" in it.e.text })
        assertEquals(12, ed.cues.map { it.id }.toSet().size)
        ed.undo(); now(); assertEquals(3, ed.cues.size); assertEquals("{\\clip(600,900,1300,1000)}هل رأيت؟", text())
    }

    @Test fun `depth, three parts, and lines that lie over others`() {
        ed.setText(0, "{\\shad4}هل"); desk.way = HydraWay.SPECIAL; desk.special = Hydra.Special.DEPTH; make(); desk.grant(); now()
        assertEquals(listOf(3, 2, 1, 0), ed.cues.take(4).map { it.e.info!!.layer }); ed.undo(); ed.endMarking(); ed.selected = 0
        desk.special = Hydra.Special.THREE; desk.first = 250.0; desk.last = 500.0; make(); desk.grant(); now()
        assertEquals(listOf(1_000L to 1_250L, 1_250L to 2_500L, 2_500L to 3_000L), ed.cues.take(3).map { it.e.startMs to it.e.endMs }); ed.undo(); ed.endMarking(); ed.selected = 0
        desk.special = Hydra.Special.OVERLAPS; make(); assertEquals(listOf(2), desk.made!!.picked); desk.grant(); now(); assertEquals(listOf(2), hands.lines); assertTrue(ed.marking)
    }

    @Test fun `a stroke on the film turns the shadow`() {
        ed.setText(0, "{\\shad5}هل"); desk.way = HydraWay.SPECIAL; desk.special = Hydra.Special.SHADOW_FROM_CLIP; make()
        assertTrue(desk.made!!.by.isEmpty()); assertNotNull("it says what it waits for", desk.made!!.why)
        hands.drawn = listOf(AssPoint(500.0, 500.0), AssPoint(400.0, 600.0)); make(); desk.grant(); now()
        assertEquals("{\\xshad-5\\yshad5}هل", text()); assertTrue(hands.drawn.isEmpty())
        // two of them tell how much larger it becomes
        ed.setText(0, "هل"); desk.special = Hydra.Special.SIZE_FROM_CLIP; hands.drawn = listOf(AssPoint(0.0, 0.0), AssPoint(100.0, 0.0)); make(); assertNotNull(desk.made!!.why)
        hands.drawn = hands.drawn + listOf(AssPoint(0.0, 0.0), AssPoint(150.0, 0.0)); make(); desk.grant(); assertEquals("{\\t(\\fscx150\\fscy150)}هل", text())
    }

    @Test fun `several lines, those of one style among them`() {
        val own = ed.styles[0]; ed.restyle(listOf(own, own.copy(name = "لافتة"))); ed.assign(listOf(1), "لافتة"); ed.markOnly(listOf(0, 1, 2)); lay("\\bord1"); desk.way = HydraWay.TAGS
        desk.ask = desk.ask.copy(add = 2.0); make(); assertEquals(3, desk.made!!.changed); assertEquals(listOf("\\bord1", "\\bord3", "\\bord5"), ed.trial!!.values.map { TagLine.parse(it[0].text).first("bord").toString() })
        desk.ask = desk.ask.copy(only = Hydra.Only(style = "لافتة")); make(); assertEquals(1, desk.made!!.changed); desk.grant(); assertEquals("{\\bord1}نعم", text(1)); assertEquals("هل رأيت إلى أين ذهب؟", text(0))
        desk.ask = desk.ask.copy(only = Hydra.Only(layer = 9)); make(); assertTrue(desk.made!!.by.isEmpty()); assertNotNull(desk.made!!.why)
        // (the open line alone is meant, whatever was asked of the others)
        ed.endMarking(); ed.selected = 2; now(); make(); assertEquals(1, desk.made!!.changed)
    }

    @Test fun `with nothing chosen there is nothing to do, and shut it leaves the film as it is`() {
        desk.way = HydraWay.TAGS; make(); assertTrue(desk.made!!.by.isEmpty()); assertNull(ed.trial)
        lay("\\bord9"); make(); assertNotNull(ed.trial); desk.rests(); assertNull(ed.trial); assertFalse(ed.dirty && ed.canUndo)
        for (w in HydraWay.entries) for (s in listOf<Hydra.Special?>(null) + Hydra.Special.entries) { desk.way = w; desk.special = s; make() }
    }

    /** Every function has its words, and each its own; none of them is told twice. */
    @Test fun `all of its functions are there`() {
        val all = HydraWords.SPECIAL.flatMap { it.second }; assertEquals(Hydra.Special.entries.toSet(), all.toSet()); assertEquals(all.size, all.toSet().size)
        assertEquals(all.size, all.map { HydraWords.say(it).title }.toSet().size); assertEquals(Hydra.Place.entries.size, Hydra.Place.entries.map { HydraWords.place(it).title }.toSet().size)
    }
}
