package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.PageReading
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.SavedPicture
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.data.Extractions
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.img.AndroidImagePreparer
import com.abdulrahman.hardsubocr.job.JobRequest
import com.abdulrahman.hardsubocr.job.JobRunner
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.Source
import com.abdulrahman.hardsubocr.video.SubImage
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
        // (3.0.64) a time in the file is that of the first frame with the line, or without it: the first one not before the script's own time, less what a whole thousandth cuts off
        val frame = info.frameUs / 1000 + 2
        fun on(written: Long, real: Long) = written - real in -1..frame

        // 1) the scanner
        class Seg(val startMs: Long, val endMs: Long, val image: SubImage, val top: Boolean)
        val segs = ArrayList<Seg>()
        val t0 = System.currentTimeMillis()
        val log = ArrayList<String>()
        VideoScanner(
            ctx, uri, info, listOf(bottom, top), s.bridgeMs, Processing.RUST,
            onLog = { synchronized(log) { log.add(it) } }, onProgress = { _, _, _ -> },
            onLine = { a, b, img, n -> synchronized(segs) { segs.add(Seg(a / 1000, b / 1000, img, n == 1)) } }, blend = true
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
            assertTrue("start of «${one(r.text)}»: ${g.startMs}, not ${r.startMs}", on(g.startMs, r.startMs))
            assertTrue("end of «${one(r.text)}»: ${g.endMs}, not ${r.endMs}", on(g.endMs, r.endMs))
        }

        // 2) the whole job with Google Lens
        val done = job(Source.Video(uri, "regions.mp4", bottom, listOf(top)), s.videoMode, null, "the job with Google Lens") ?: return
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
            assertTrue("start of «${one(x.text)}»", on(x.startMs, r.startMs))
            assertTrue("the channel's name in «${one(x.text)}»", "قناتي" !in x.text)
        }
        note("✓ done")
    }

    /** A job as the app starts it, with Google Lens; null when it did not end, and why is written down. */
    private fun job(source: Source, mode: VideoMode, output: FolderRef?, name: String): JobState.Done? {
        val s = (ctx.applicationContext as App).settings; val e = EngineKind.LENS
        val req = JobRequest(
            source = source, output = output, engine = e, geminiKey = "", openRouterKey = "", visionKey = "",
            geminiModel = "", openRouterModel = "", thinking = s.thinking, workers = s.workersFor(e), retries = s.retries,
            cleanMode = s.cleanModeFor(e), mergeMode = s.mergeModeFor(e), stripDiacritics = s.stripDiacritics, bom = s.bom, crlf = s.crlf, overwrite = s.overwrite,
            resume = false, lensLanguage = s.lensLanguage, lensRegion = s.lensRegion, bridgeMs = s.bridgeMs,
            videoMode = mode, processing = Processing.RUST, lang = s.subLang, profile = s.profileFor(e),
            enhance = s.enhanceFor(e), reading = s.readingFor(e), mediaHigh = true, stabilize = s.stabilizeFor(e)
        )
        var state: JobState = JobState.Idle
        val t = System.currentTimeMillis()
        val log = ArrayList<String>()
        runBlocking { JobRunner(ctx, req) { st -> state = st; if (st is JobState.Running) synchronized(log) { log.clear(); log.addAll(st.progress.log.map { it.text }) } }.run() }
        note("--- $name: ${state.javaClass.simpleName} in ${System.currentTimeMillis() - t} ms")
        synchronized(log) { log.asReversed().filter { it.startsWith("⬆") || it.startsWith("🗂") || it.startsWith("✎") || it.startsWith("🔗") }.forEach { note("  $it") } }
        (state as? JobState.Error)?.let { note(it.message); it.details?.let { d -> note(d) } }
        return state as? JobState.Done ?: run { note("(Google Lens did not answer from this machine: the readings are not checked)"); null }
    }

    /**
     * 3.0.52: the two ways the app has with a video — its pictures saved first, and their folder read later; or read at once —
     * give one file: the same lines, times and marks of the top. Then the folder with the top region's pictures alone.
     */
    @Test
    fun a_folder_of_its_pictures_reads_as_the_video() {
        reportName = "folder.txt"
        val clip = File(ctx.filesDir, "clip_regions.mp4")
        if (!clip.exists()) { note("no clip_regions.mp4: skipped"); return }
        val uri = Uri.fromFile(clip)
        val bottom = RoiRect.DEFAULT
        val top = Regions.place(listOf(bottom.span())).let { RoiRect(bottom.left, it.top, bottom.right, it.bottom) }
        val video = Source.Video(uri, "regions.mp4", bottom, listOf(top))
        val key = ctx.contentResolver.call(Uri.parse("content://com.abdulrahman.hardsubocr.test.folders.key"), "grant", ctx.packageName, null)!!
        val out = Saf.folderFromTree(ctx, Uri.parse(key.getString("tree")))

        val direct = job(video, VideoMode.FRAMES_AND_TEXT, null, "read at once")?.outputs?.single() ?: return
        val saved = job(video, VideoMode.FRAMES_ONLY, out, "its pictures saved")!!.outputs.single()
        // (3.0.60: in the extraction's own folder)
        val home = Extractions.foldersIn(ctx, out).map { it.first }.single { it.name == "regions" }
        val folder = Extractions.inside(ctx, home).lines!!
        val pictures = Saf.listImages(ctx, folder)
        note("${saved.imagesSaved} pictures in ${folder.name}: ${pictures.sumOf { it.size } / 1024} KB")
        assertEquals(saved.imagesSaved, pictures.size)
        for (p in pictures) {
            val o = SavedPicture.origin(Saf.readHead(ctx, p.uri, SavedPicture.HEAD))!!
            note("  ${p.name}: region ${o.region} of ${o.regions.size}, ${o.startUs}–${o.endUs}, links ${o.links.map { "${it.startUs}${if (it.twin) "=" else ""}" }}, columns ${o.keep ?: "all"}")
            // an engine that reads the picture as it is gets a further region's without the logo beside its line
            if (o.keep != null) {
                val sent = AndroidImagePreparer().prepare(Saf.readBytes(ctx, p.uri), p.name, EngineKind.GEMINI)
                val b = android.graphics.BitmapFactory.decodeByteArray(sent.bytes, 0, sent.bytes.size)
                val c = b.getPixel(b.width - 3, b.height / 2)
                assertTrue("the side of ${p.name}: ${Integer.toHexString(c)}", listOf(16, 8, 0).all { Math.abs((c shr it and 255) - 128) < 12 })
                b.recycle()
            }
        }
        val later = job(Source.Folder(folder), VideoMode.FRAMES_AND_TEXT, out, "its folder read later")!!.outputs.single()

        fun show(l: List<SubEntry>) = l.forEach { note("  ${it.startMs}–${it.endMs}  «${one(it.text)}»") }
        note("--- the lines of the video"); show(direct.entries)
        val same = direct.entries == later.entries
        note(if (same) "--- the folder gave the same file" else "--- the folder's lines"); if (!same) show(later.entries)
        assertEquals("times", direct.entries.map { it.startMs to it.endMs }, later.entries.map { it.startMs to it.endMs })
        assertEquals("marks of the top", direct.entries.map { Regions.isTop(it.text) }, later.entries.map { Regions.isTop(it.text) })
        assertTrue("no line of the top", direct.entries.any { Regions.isTop(it.text) })
        val other = direct.entries.zip(later.entries).count { (a, b) -> !PageReading.same(a.text.removePrefix(Regions.TOP), b.text.removePrefix(Regions.TOP)) }
        note("$other of ${direct.entries.size} lines read with other letters")
        assertTrue("$other lines read otherwise", other <= 1)

        // the pictures of the top alone: each still says that there was a region below
        for (p in pictures) if (SavedPicture.origin(Saf.readHead(ctx, p.uri, SavedPicture.HEAD))!!.region == 0) android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, p.uri)
        val tops = job(Source.Folder(folder), VideoMode.FRAMES_AND_TEXT, out, "the top's pictures alone")!!.outputs.single()
        show(tops.entries)
        assertEquals(direct.entries.filter { Regions.isTop(it.text) }.map { it.startMs }, tops.entries.map { it.startMs })
        assertTrue(tops.entries.all { Regions.isTop(it.text) })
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
            ctx, uri, info, listOf(RoiRect.DEFAULT), (ctx.applicationContext as App).settings.bridgeMs, Processing.RUST,
            onLog = { note("  $it") }, onProgress = { _, _, _ -> }, onLine = { a, b, _, _ -> synchronized(starts) { starts.add(longArrayOf(a / 1000, b / 1000)) } }
        ).run { true }
        starts.sortBy { it[0] }
        val frame = info.frameUs / 1000 + 2
        for (g in starts) note("${g[0]}–${g[1]}  (start %+d ms)".format(g[0] - 700 - (real.minByOrNull { Math.abs(it.startMs + 700 - g[0]) }?.startMs ?: 0)))
        assertTrue("${starts.size} lines of ${real.size}", starts.size >= real.size)
        for (r in real) assertTrue("start of «${one(r.text)}»", starts.any { it[0] - 700 - r.startMs in -1..frame })
        note("✓ done")
    }
}
