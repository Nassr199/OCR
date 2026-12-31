package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.ColourLook
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.PageReading
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.job.JobRequest
import com.abdulrahman.hardsubocr.job.JobRunner
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.Source
import com.abdulrahman.hardsubocr.video.SubImage
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3.0.63: subtitles in colours the letters engine alone finds in part or not at all, on Android itself: a real clip with the lines of
 * bench/rust/colours.ass burnt in by libass in a small picture: pink letters in a thin brown outline, a song in magenta, and once a
 * second line in another colour under the first.
 *  1. the engine without the look at the colours, and with it: how many of the lines each has, from their first frame to their last;
 *  2. the whole job with Google Lens: what each line was read as (written down).
 * Everything goes to files/colours.txt, some pictures to files/dev_C*.png.
 */
@RunWith(AndroidJUnit4::class)
class ColoursOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val report = StringBuilder()
    private fun note(s: String) { report.append(s).append('\n'); File(ctx.filesDir, "colours.txt").writeText(report.toString()) }
    private class Line(val startMs: Long, val endMs: Long, val song: Boolean, val text: String)
    private fun lines(ass: File): List<Line> {
        fun ms(t: String) = t.split(':').let { (h, m, s) -> h.toLong() * 3_600_000 + m.toLong() * 60_000 + Math.round(s.toDouble() * 1000) }
        return ass.readLines().filter { it.startsWith("Dialogue:") }.map { it.substringAfter(':').split(',', limit = 10) }.map { Line(ms(it[1].trim()), ms(it[2].trim()), it[3] == "Song", it[9].replace(Regex("\\{[^}]*\\}"), "").replace("\\N", "\n")) }
    }
    private fun one(s: String) = s.replace("\n", " ⏎ ")

    @Test
    fun lines_in_colours_of_their_own() {
        val clip = File(ctx.filesDir, "clip_colours.mp4"); val ass = File(ctx.filesDir, "colours.ass")
        if (!clip.exists() || !ass.exists()) { note("no clip_colours.mp4: skipped"); return }
        val uri = Uri.fromFile(clip); val info = VideoProbe.probe(ctx, uri); val real = lines(ass); val s = (ctx.applicationContext as App).settings
        note("clip: ${info.label}, Android ${android.os.Build.VERSION.RELEASE}, ${Runtime.getRuntime().availableProcessors()} cores")
        LetterNets.load { name -> runCatching { ctx.assets.open("nets/$name").use { it.readBytes() } }.getOrNull() }
        val eyes = LetterNets.eyes; val check = LetterNets.check; note("networks: ${eyes != null}, ${check != null}, slow ${LetterNets.slow}")
        assertTrue("the app's networks are here", eyes != null && check != null)
        val near = info.frameUs / 1000 + 4
        class Seg(val startMs: Long, val endMs: Long, val image: SubImage)
        fun scan(name: String, look: Boolean): List<Seg> {
            val segs = ArrayList<Seg>(); val log = ArrayList<String>(); val t0 = System.currentTimeMillis(); var looks = 0f
            VideoScanner(ctx, uri, info, listOf(RoiRect.DEFAULT), s.bridgeMs, Processing.RUST, onLog = { synchronized(log) { log.add(it) } }, onProgress = { _, _, _ -> },
                onLine = { a, b, img, _ -> synchronized(segs) { segs.add(Seg(a / 1000, b / 1000, img)) } }, blend = true, reader = ScreenCheck(check!!, eyes),
                colours = if (look) { w, h -> ColourLook(eyes!!, check, w, h) } else null, onLook = { looks = it }).run { true }
            note("--- $name: ${segs.size} lines in ${System.currentTimeMillis() - t0} ms, ${real.size} expected; looked at $looks"); log.forEach { note("  $it") }
            return segs.sortedBy { it.startMs }
        }
        fun has(l: List<Seg>, r: Line) = l.any { Math.abs(it.startMs - r.startMs) <= near && Math.abs(it.endMs - r.endMs) <= near }
        val was = scan("without the colours", false); val now = scan("by the colours", true)
        note("whole, from the first frame to the last: ${real.count { has(was, it) }} and ${real.count { has(now, it) }} of ${real.size}")
        for (r in real) note("${if (has(was, r)) "✓" else "✗"} ${if (has(now, r)) "✓" else "✗"}  ${r.startMs}–${r.endMs} ${if (r.song) "song " else ""}«${one(r.text)}»")
        for ((k, g) in now.withIndex()) {
            if (real.none { Math.abs(it.startMs - g.startMs) <= near && Math.abs(it.endMs - g.endMs) <= near }) note("other: ${g.startMs}–${g.endMs}")
            if (k % 4 == 0 || k > now.size - 3) { val b = Bitmap.createBitmap(g.image.read ?: g.image.argb, g.image.width, g.image.height, Bitmap.Config.ARGB_8888); File(ctx.filesDir, "dev_C%02d.png".format(k)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
        }

        // the whole job, as the app starts it
        val e = EngineKind.LENS
        val req = JobRequest(
            source = Source.Video(uri, "colours.mp4", RoiRect.DEFAULT, emptyList()), output = null, engine = e, geminiKey = "", openRouterKey = "", visionKey = "",
            geminiModel = "", openRouterModel = "", thinking = s.thinking, workers = s.workersFor(e), retries = s.retries,
            cleanMode = s.cleanModeFor(e), mergeMode = s.mergeModeFor(e), stripDiacritics = s.stripDiacritics, bom = s.bom, crlf = s.crlf, overwrite = s.overwrite,
            resume = false, lensLanguage = s.lensLanguage, lensRegion = s.lensRegion, bridgeMs = s.bridgeMs,
            videoMode = s.videoMode, processing = Processing.RUST, lang = s.subLang, profile = s.profileFor(e),
            enhance = s.enhanceFor(e), reading = s.readingFor(e), mediaHigh = true, stabilize = s.stabilizeFor(e)
        )
        var state: JobState = JobState.Idle; val log = ArrayList<String>(); val t = System.currentTimeMillis()
        runBlocking { JobRunner(ctx, req) { st -> state = st; if (st is JobState.Running) synchronized(log) { log.clear(); log.addAll(st.progress.log.map { it.text }) } }.run() }
        note("--- the job with Google Lens: ${state.javaClass.simpleName} in ${System.currentTimeMillis() - t} ms"); synchronized(log) { log.asReversed().forEach { note("  $it") } }
        (state as? JobState.Done)?.let { d ->
            val out = d.outputs.single().entries; var right = 0
            for (r in real) { val x = out.minByOrNull { Math.abs(it.startMs - r.startMs) }; val same = x != null && PageReading.same(r.text, x.text); if (same) right++; else note("✗ ${r.startMs}  «${one(r.text)}»   «${one(x?.text ?: "")}»") }
            note("$right of ${real.size} lines read letter for letter")
        } ?: note("(Google Lens did not answer from this machine)")

        for (r in real) assertTrue("«${one(r.text)}» at ${r.startMs}", has(now, r))
        assertEquals("number of lines", real.size, now.size)
        note("✓ done")
    }
}
