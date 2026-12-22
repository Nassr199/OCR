package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.PageReading
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.job.JobRequest
import com.abdulrahman.hardsubocr.job.JobRunner
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.Source
import com.abdulrahman.hardsubocr.video.SubImage
import com.abdulrahman.hardsubocr.video.VideoEngine
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.51: a video with two regions on Android itself (the x86_64 emulator of workflow "mpv check"): a real clip with the
 * lines of bench/rust/regions.ass burnt in by libass — one character's at the bottom, a second one's at the top while the
 * first talks, and a channel's name beside them that comes and goes.
 *  1. the scanner: every line of each region, from the frame it appears on to the first without it, and nothing else;
 *  2. the whole job with Google Lens, as the app starts it: both regions in one list, the top one's with {\an8}, what each
 *     line was read as (written down; the texts are Lens's and are looked at, not asserted).
 * Everything goes to files/regions.txt, the pictures lines are read from to files/dev_R*.png.
 */
@RunWith(AndroidJUnit4::class)
class RegionsOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val report = StringBuilder()
    private var reportName = "regions.txt"

    private fun note(s: String) {
        report.append(s).append('\n')
        File(ctx.filesDir, reportName).writeText(report.toString())
    }

    private class Line(val startMs: Long, val endMs: Long, val top: Boolean, val text: String)

    /** The lines of the .ass file that begin before the clip's end (the channel's name is none of them). */
    private fun lines(ass: File, untilMs: Long): List<Line> {
        fun ms(t: String) = t.split(':').let { (h, m, s) -> h.toLong() * 3_600_000 + m.toLong() * 60_000 + Math.round(s.toDouble() * 1000) }
        return ass.readLines().filter { it.startsWith("Dialogue:") }.map { it.substringAfter(':').split(',', limit = 10) }
            .filter { it[3] != "Logo" }.map { Line(ms(it[1].trim()), ms(it[2].trim()), it[3] == "Top", it[9].replace("\\N", "\n")) }
            .filter { it.startMs < untilMs }.sortedWith(compareBy({ it.startMs }, { it.top }))
    }

    private fun one(s: String) = s.replace("\n", " ⏎ ")

    @Test
    fun two_regions_and_a_logo() {
        val clip = File(ctx.filesDir, "clip_regions.mp4"); val ass = File(ctx.filesDir, "regions.ass")
        if (!clip.exists() || !ass.exists()) { note("no clip_regions.mp4: skipped"); return }
        val uri = Uri.fromFile(clip)
        val info = VideoProbe.probe(ctx, uri)
        note("clip: ${info.label}, Android ${android.os.Build.VERSION.RELEASE}")
        val real = lines(ass, info.durationUs / 1000 - 200)
        // the regions the app has with «إضافة منطقة» pressed once
        val bottom = RoiRect.DEFAULT
        val top = Regions.place(listOf(bottom.span())).let { RoiRect(bottom.left, it.top, bottom.right, it.bottom) }
        assertTrue("the second region is not at the top", Regions.atTop(listOf(bottom.span(), top.span()), 1))
        val s = (ctx.applicationContext as App).settings
        // a time in the file is half-way between a line's first frame and the one before it: no further than half a frame from the real one
        val near = info.frameUs / 2000 + 2

        // 1) the scanner
        class Seg(val startMs: Long, val endMs: Long, val image: SubImage, val top: Boolean)
        val segs = ArrayList<Seg>()
        val t0 = System.currentTimeMillis()
        val log = ArrayList<String>()
        VideoScanner(
            ctx, uri, info, bottom, s.scanParams(), 1, false, VideoEngine.LETTERS, false, useRust = true, readText = true,
            onLog = { synchronized(log) { log.add(it) } }, onProgress = { _, _, _ -> },
            onSegment = { a, b, img, tag -> synchronized(segs) { segs.add(Seg(a / 1000, b / 1000, img, tag == "r:1")) } },
            more = listOf(top), blend = true
        ).run { true }
        note("--- scan: ${segs.size} lines in ${System.currentTimeMillis() - t0} ms, ${real.size} expected")
        log.forEach { note("  $it") }
        segs.sortWith(compareBy({ it.startMs }, { it.top }))
        for ((k, g) in segs.withIndex()) {
            val r = real.filter { it.top == g.top }.minByOrNull { Math.abs(it.startMs - g.startMs) }
            note("%s  %d–%d  (start %+d ms, end %+d ms)  «%s»".format(if (g.top) "top   " else "bottom", g.startMs, g.endMs, g.startMs - (r?.startMs ?: 0), g.endMs - (r?.endMs ?: 0), one(r?.text ?: "")))
            val b = Bitmap.createBitmap(g.image.read ?: g.image.argb, g.image.width, g.image.height, Bitmap.Config.ARGB_8888)
            File(ctx.filesDir, "dev_R%02d.png".format(k)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            b.recycle()
        }
        assertEquals("number of lines", real.size, segs.size)
        for ((g, r) in segs.zip(real)) {
            assertEquals("region of «${one(r.text)}»", r.top, g.top)
            assertTrue("start of «${one(r.text)}»: ${g.startMs}, not ${r.startMs}", Math.abs(g.startMs - r.startMs) <= near)
            assertTrue("end of «${one(r.text)}»: ${g.endMs}, not ${r.endMs}", Math.abs(g.endMs - r.endMs) <= near)
        }

        // 2) the whole job with Google Lens
        val e = EngineKind.LENS
        val req = JobRequest(
            source = Source.Video(uri, "regions.mp4", bottom, listOf(top)), output = null, engine = e, geminiKey = "", openRouterKey = "", visionKey = "",
            geminiModel = "", openRouterModel = "", thinking = s.thinking, workers = s.workersFor(e), retries = s.retries,
            cleanMode = s.cleanModeFor(e), mergeMode = s.mergeModeFor(e), stripDiacritics = s.stripDiacritics, bom = s.bom, crlf = s.crlf, overwrite = s.overwrite,
            resume = false, lensLanguage = s.lensLanguage, lensRegion = s.lensRegion, scan = s.scanParams(), analyzeEvery = 1,
            videoMode = s.videoMode, videoEngine = VideoEngine.LETTERS, gpu = false, saveClean = false, lang = s.subLang, profile = s.profileFor(e),
            enhance = s.enhanceFor(e), mediaHigh = true, stabilize = s.stabilizeFor(e)
        )
        var state: JobState = JobState.Idle
        val t1 = System.currentTimeMillis()
        runBlocking { JobRunner(ctx, req) { state = it }.run() }
        note("--- the job with Google Lens: ${state.javaClass.simpleName} in ${System.currentTimeMillis() - t1} ms")
        (state as? JobState.Error)?.let { note(it.message); it.details?.let { d -> note(d) } }
        val done = state as? JobState.Done ?: run { note("(Google Lens did not answer from this machine: the readings are not checked)"); return }
        val out: List<SubEntry> = done.outputs.single().entries
        done.outputs.single().failures.forEach { note("failed: ${it.first}: ${it.second}") }
        var right = 0
        for (x in out) {
            val isTop = x.text.startsWith(Regions.TOP)
            val r = real.filter { it.top == isTop }.minByOrNull { Math.abs(it.startMs - x.startMs) }
            val same = r != null && PageReading.same(r.text, x.text.removePrefix(Regions.TOP)); if (same) right++
            note("${if (same) "✓" else "✗"} ${x.startMs}–${x.endMs}  «${one(x.text)}»${if (same) "" else "   expected «${one(r?.text ?: "")}»"}")
        }
        note("$right of ${real.size} lines read letter for letter")
        assertEquals("number of lines in the file", real.size, out.size)
        for ((x, r) in out.zip(real)) {
            assertEquals("{\\an8} of «${one(r.text)}»", r.top, x.text.startsWith(Regions.TOP))
            assertTrue("start of «${one(x.text)}»", Math.abs(x.startMs - r.startMs) <= near)
            assertTrue("the channel's name in «${one(x.text)}»", "قناتي" !in x.text)
        }
        note("✓ done")
    }

    /** The same clip, its picture beginning 0.7 s after its sound (files/late.txt): players show the lines that much later, and so are they timed. */
    @Test
    fun a_picture_that_begins_after_its_sound() {
        reportName = "late.txt"
        val clip = File(ctx.filesDir, "clip_late.mp4"); val ass = File(ctx.filesDir, "regions.ass")
        if (!clip.exists() || !ass.exists()) { note("no clip_late.mp4: skipped"); return }
        val uri = Uri.fromFile(clip); val info = VideoProbe.probe(ctx, uri)
        note("clip: ${info.label}, Android ${android.os.Build.VERSION.RELEASE}")
        val real = lines(ass, info.durationUs / 1000 - 900).filter { !it.top }
        val starts = ArrayList<LongArray>()
        VideoScanner(
            ctx, uri, info, RoiRect.DEFAULT, (ctx.applicationContext as App).settings.scanParams(), 1, false, VideoEngine.LETTERS, false, useRust = true, readText = true,
            onLog = { note("  $it") }, onProgress = { _, _, _ -> }, onSegment = { a, b, _, _ -> synchronized(starts) { starts.add(longArrayOf(a / 1000, b / 1000)) } }
        ).run { true }
        starts.sortBy { it[0] }
        val near = info.frameUs / 2000 + 2
        for (g in starts) note("${g[0]}–${g[1]}  (start %+d ms)".format(g[0] - 700 - (real.minByOrNull { Math.abs(it.startMs + 700 - g[0]) }?.startMs ?: 0)))
        assertTrue("${starts.size} lines of ${real.size}", starts.size >= real.size)
        for (r in real) assertTrue("start of «${one(r.text)}»", starts.any { Math.abs(it[0] - 700 - r.startMs) <= near })
        note("✓ done")
    }
}
