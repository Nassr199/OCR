package com.abdulrahman.hardsubocr.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import com.abdulrahman.hardsubocr.core.MkvFilm.HEAD
import com.abdulrahman.hardsubocr.core.MkvFilm.cluster
import com.abdulrahman.hardsubocr.core.MkvFilm.file
import com.abdulrahman.hardsubocr.core.MkvFilm.film
import com.abdulrahman.hardsubocr.core.MkvFilm.line
import com.abdulrahman.hardsubocr.core.MkvFilm.num
import com.abdulrahman.hardsubocr.core.MkvFilm.part
import com.abdulrahman.hardsubocr.core.MkvFilm.picture
import com.abdulrahman.hardsubocr.core.MkvFilm.text
import com.abdulrahman.hardsubocr.core.MkvFilm.track
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.data.Settings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 3.0.62: the subtitles inside a film, opened in the editor as a file of their own would be. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FilmSubsTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var s: Settings
    private lateinit var ed: SubtitleEditor
    private lateinit var fonts: FontShelf
    private lateinit var subs: FilmSubs
    private val told = java.util.concurrent.CopyOnWriteArrayList<String>()

    @Before fun start() {
        s = Settings(ctx)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        ed = SubtitleEditor(ctx, scope, s); fonts = FontShelf(ctx); subs = FilmSubs(ctx, scope, ed, fonts) { told.add(it) }
        ed.onFilm = subs::openIn
    }
    private fun until(what: () -> Boolean) { val end = System.currentTimeMillis() + 8_000; while (!what() && System.currentTimeMillis() < end) Thread.sleep(10); assertTrue("in time; said: $told", what()) }
    private fun put(name: String, b: ByteArray): Uri = Uri.fromFile(File(File.createTempFile("film", "").let { it.delete(); it.mkdirs(); it }, name).apply { writeBytes(b) })
    private val picture = track(1, "V_MPEG4/ISO/AVC", type = 1)
    private val ass = track(2, "S_TEXT/ASS", part(0x63A2, HEAD.toByteArray()), text(0x22B59C, "ara"))
    private val srt = track(3, "S_TEXT/UTF8", text(0x22B59C, "eng"), text(0x536E, "Full"), num(0x88, 0))
    private val said = listOf(
        cluster(0, picture(0), line(2, 1_000, 2_000, "0,0,حوار,,0,0,0,,هل رأيت إلى أين ذهب؟"), line(3, 1_004, 2_000, "Did you see where he went?")),
        cluster(5_000, picture(0), line(2, 1_000, 2_000, "1,0,لافتة,,0,0,0,,المدينة"), line(3, 1_006, 2_000, "Yes."))
    )
    private fun font(): ByteArray? = File("/usr/share/fonts").walkTopDown().firstOrNull { it.name == "DejaVuSans.ttf" || it.extension == "ttf" }?.readBytes()

    @Test fun `chosen, it is there with its styles and its film, and is saved to a file of its own`() {
        val ttf = font()
        val at = put("الحلقة 01.mkv", film(listOf(picture, ass, srt, track(4, "S_HDMV/PGS")), said, counts = mapOf(2 to 2, 3 to 2), files = if (ttf == null) ByteArray(0) else part(0x1941A469, file("a.ttf", "font/ttf", ttf))))
        ed.openVideoOnly(at); subs.look(ed.video)
        until { subs.all.size == 3 && subs.all[1].sample != null }
        val (a, b, c) = subs.all
        assertEquals(listOf("ASS", "SRT", "PGS"), subs.all.map { it.sign }); assertEquals("العربية", a.name); assertEquals("الإنجليزية • \u2068Full\u2069", b.name)
        assertEquals("سطران • افتراضية", a.note); assertEquals("سطران", b.note); assertTrue(c.note, c.note.startsWith("صور، لا تُفتح نصًا")); assertEquals("Did you see where he went?", b.sample); assertEquals(2, subs.written.size)

        subs.want(c); assertTrue(ed.cues.isEmpty())
        subs.want(a); until { ed.filmTrack == 2 && told.isNotEmpty() }; assertEquals(3, ed.cues.size)
        assertEquals(SubFormat.ASSA, ed.format); assertEquals("الحلقة 01.ass", ed.fileName); assertNull(ed.uri); assertFalse(ed.dirty); assertEquals(at, ed.video); assertEquals(2, ed.filmTrack)
        assertEquals(listOf("حوار", "لافتة"), ed.styles.map { it.name }); assertEquals(1280 to 720, ed.playRes); assertEquals(listOf("حوار", "حوار", "لافتة"), ed.cues.map { ed.styleName(it.e) })
        assertTrue(told.last(), told.last().startsWith("فُتحت الترجمة المضمّنة: العربية"))
        // there is no file to write over: a new one is asked for, and from then on it is that one
        assertFalse(ed.save({ _, _ -> }, {}))
        val out = File.createTempFile("out", ".ass"); ed.saveAs(Uri.fromFile(out), { _, _ -> }, {}); assertTrue("Dialogue: 0,0:00:06.00,0:00:08.00,لافتة,,0,0,0,,المدينة" in out.readText())
        // the font that came with it, given to who draws once the script is written in it
        if (ttf != null) {
            until { fonts.film.size == 1 }
            val f = fonts.film[0]; assertEquals(FontShelf.From.FILM, f.from); assertEquals(f, fonts.find(f.name)); assertTrue(ttf.contentEquals(f.bytes()))
            assertEquals(0, fonts.own().size); val v = fonts.version; fonts.needs(setOf(f.name)); assertTrue(fonts.version > v); assertEquals(1, fonts.own().size)
            assertEquals("a.ttf", fonts.toAttach(f.name).single().first); assertEquals(ttf.size.toLong(), fonts.weight(f.name))
        }
        // another one: with changes that are not saved, it is asked about
        ed.setText(0, "كلام آخر"); subs.want(b); assertEquals(b, subs.asked); assertEquals("كلام آخر", ed.cues[0].e.text)
        subs.take(b); until { ed.filmTrack == 3 }; assertNull(subs.asked); assertEquals(listOf(1_004L to 3_004L, 6_006L to 8_006L), ed.cues.map { it.e.startMs to it.e.endMs }); assertEquals("الحلقة 01.srt", ed.fileName)
        // no film, nothing of it
        ed.unlinkVideo(); subs.look(ed.video); assertTrue(subs.all.isEmpty()); assertTrue(fonts.film.isEmpty())
    }

    @Test fun `a film chosen where a subtitle's file is asked for`() = runBlocking {
        // one in it: opened at once, and worked on as the start page has it
        s.editorAss = true
        val one = put("فيلم.mkv", film(listOf(picture, srt), said)); ed.openFile(one) { told.add(it) }
        until { ed.filmTrack != null }; assertEquals(2, ed.cues.size); assertEquals(SubFormat.ASSA, ed.format); assertEquals(one, ed.video); assertEquals(1_000L, ed.cues[0].e.startMs); assertFalse(subs.choosing)
        // several, over a subtitle that is open: which one? and not that film after all
        val more = put("آخر.mkv", film(listOf(picture, ass, srt), said)); ed.openFile(more) { told.add(it) }
        until { subs.choosing }; assertEquals(one, ed.video); assertEquals(2, subs.all.size)
        subs.leave(); until { subs.film == one }; assertFalse(subs.choosing); assertEquals(one, ed.video)
        ed.openFile(more) { told.add(it) }; until { subs.choosing }; subs.want(subs.all[0]); until { ed.video == more && ed.filmTrack != null && told.size == 2 }; assertEquals(3, ed.cues.size); assertFalse(subs.choosing)
        // none that can be opened: it is said, and all stays
        told.clear(); ed.openFile(put("صور.mkv", film(listOf(picture, track(2, "S_HDMV/PGS")), said))) { told.add(it) }
        until { told.isNotEmpty() }; assertTrue(told[0], "صور" in told[0]); until { subs.film == more }; assertEquals(3, ed.cues.size)
        // with nothing open, several are chosen from over the film
        ed.close(); subs.look(null); ed.openFile(more) { told.add(it) }; until { ed.open && ed.video == more }; assertTrue(ed.cues.isEmpty()); assertFalse(subs.choosing); assertEquals(2, subs.all.size)
    }

    @Test fun `what is a film`() {
        assertTrue(FilmSubs.isFilm(film(listOf(picture), emptyList()).copyOf(16)))
        assertTrue(FilmSubs.isFilm(byteArrayOf(0, 0, 0, 32) + "ftypisom0000".toByteArray())); assertTrue(FilmSubs.isFilm("RIFF0000AVI LIST".toByteArray()))
        for (t in listOf("1\n00:00:01,000 --> 0", "[Script Info]\nTit", "WEBVTT\n\n00:00:01", "", "RIFF")) assertFalse(FilmSubs.isFilm(t.toByteArray()))
    }
}
