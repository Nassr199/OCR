package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.Extraction
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.data.Extractions
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.data.Wanted
import com.abdulrahman.hardsubocr.job.JobOutput
import com.abdulrahman.hardsubocr.job.JobRequest
import com.abdulrahman.hardsubocr.job.JobRunner
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.Source
import com.abdulrahman.hardsubocr.video.ScreenText
import com.abdulrahman.hardsubocr.video.SpeedTest
import com.abdulrahman.hardsubocr.video.SubImage
import com.abdulrahman.hardsubocr.video.VideoInfo
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

/**
 * 3.0.60 on Android itself, over a film of real pictures (Tears of Steel, CC BY 3.0) with this project's own lines burnt in by
 * libass (bench/rust/screen.ass, dark.ass): the lines of the bottom with a translator's logo beside them all along; the texts
 * of the picture itself; the same lines dark; every way of processing; and the folders of the extractions.
 */
@RunWith(AndroidJUnit4::class)
class ScreenTextsOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private fun file(name: String) = File(ctx.filesDir, name)

    private class Said(val from: Long, val to: Long, val style: String, val text: String)
    private class Line(val from: Long, val to: Long, val image: SubImage)
    private class Scan(val light: List<Line>, val dark: List<Line>, val texts: List<ScreenText>, val log: List<String>, val ms: Long, val frames: Int)

    private fun script(name: String): List<Said> {
        fun ms(t: String) = t.trim().split(':').let { (h, m, s) -> h.toLong() * 3_600_000 + m.toLong() * 60_000 + Math.round(s.toDouble() * 1000) }
        return file(name).readLines().filter { it.startsWith("Dialogue:") }.map { it.substringAfter(':').split(',', limit = 10) }
            .map { Said(ms(it[1]), ms(it[2]), it[3], it[9].replace(Regex("\\{[^}]*\\}"), "").replace("\\N", "\n")) }
    }

    private val check: ScreenCheck by lazy {
        LetterNets.load { n -> runCatching { ctx.assets.open("nets/$n").use { it.readBytes() } }.getOrNull() }
        ScreenCheck(LetterNets.video(null)!!.check)
    }

    private fun scan(name: String, info: VideoInfo, way: Processing, dark: Boolean, texts: Boolean, area: RoiRect = RoiRect.DEFAULT, dialogue: Boolean = true): Scan {
        val light = ArrayList<Line>(); val dim = ArrayList<Line>(); val found = ArrayList<ScreenText>(); val log = ArrayList<String>()
        val t0 = System.nanoTime()
        val r = VideoScanner(
            ctx, Uri.fromFile(file(name)), info, listOf(area), 440L, way,
            onLog = { synchronized(log) { log.add(it) } }, onProgress = { _, _, _ -> },
            onLine = { a, b, img, n -> synchronized(light) { (if (n == 0) light else dim).add(Line(a / 1000, b / 1000, img)) } },
            dark = dark, blend = true, dialogue = dialogue, texts = texts, reader = check, onText = { synchronized(found) { found.add(it) } }
        ).run { true }
        return Scan(light, dim, found, log, (System.nanoTime() - t0) / 1_000_000, r.frames)
    }

    private fun near(info: VideoInfo) = info.frameUs / 2000 + 2

    private fun missing(real: List<Said>, got: List<Pair<Long, Long>>, near: Long) = real.filter { r -> got.none { Math.abs(it.first - r.from) <= near && Math.abs(it.second - r.to) <= near } }

    @Test
    fun the_lines_are_the_same_whatever_is_looked_for_beside_them() {
        Assume.assumeTrue(file("clip_screen.mp4").exists())
        val info = VideoProbe.probe(ctx, Uri.fromFile(file("clip_screen.mp4"))); val near = near(info)
        val all = script("screen.ass"); val real = all.filter { it.style == "Bottom" }
        val signs = all.filter { it.style in listOf("Card", "CardUnder", "Sign", "Lean", "Note", "Next") }.sortedBy { it.from }
        val plain = scan("clip_screen.mp4", info, Processing.RUST, dark = false, texts = false)
        say("clip_screen: ${info.label}, ${plain.frames} frames in ${plain.ms} ms: ${plain.light.size} lines of ${real.size}")
        plain.log.forEach { say("  $it") }
        assertEquals("lines not there, or at other times", emptyList<String>(), missing(real, plain.light.map { it.from to it.to }, near).map { "${it.from} ${it.text}" })
        assertEquals(real.size, plain.light.size)
        // the logo beside them is known by the end, and out of what is read
        assertTrue("the logo is not known: ${plain.light.last().image.fills.size}", plain.light.last().image.fills.isNotEmpty())

        val full = scan("clip_screen.mp4", info, Processing.RUST, dark = true, texts = true)
        say("with dark lines and the picture's texts: ${full.ms} ms, ${full.light.size} light, ${full.dark.size} dark, ${full.texts.size} texts")
        full.log.filter { it.startsWith("⏱") || it.startsWith("🔎") || it.startsWith("⚙") || it.startsWith("🔤") }.forEach { say("  $it") }
        assertEquals("light lines", plain.light.size, full.light.size)
        for ((a, b) in plain.light.zip(full.light)) {
            assertEquals("times", a.from to a.to, b.from to b.to)
            assertTrue("the picture of ${a.from}", a.image.argb.contentEquals(b.image.argb)); assertTrue("what ${a.from} is read from", a.image.read.contentEquals(b.image.read))
        }
        assertEquals("dark lines where there is none", emptyList<Pair<Long, Long>>(), full.dark.map { it.from to it.to })
        for ((k, t) in full.texts.withIndex()) {
            say("  text ${t.startUs / 1000}–${t.endUs / 1000} at ${t.x},${t.y} ${t.picture.w}×${t.picture.h}")
            val b = Bitmap.createBitmap(t.read.argb, t.read.w, t.read.h, Bitmap.Config.ARGB_8888)
            file("player_text_%02d.png".format(k)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle()
        }
        assertEquals("texts not there, or at other times", emptyList<String>(), missing(signs, full.texts.map { it.startUs / 1000 to it.endUs / 1000 }, near).map { "${it.from} ${it.text}" })
        assertEquals("texts", signs.size, full.texts.size)

        // every way of processing: the same lines
        for (way in listOf(Processing.KOTLIN, Processing.GPU, Processing.AUTO)) {
            val s = scan("clip_screen.mp4", info, way, dark = false, texts = false)
            say("${way.id}: ${s.ms} ms, ${s.light.size} lines"); s.log.filter { "⚙" in it || "🖥" in it || "🦀" in it || "✓" in it }.forEach { say("  $it") }
            assertEquals(way.id, plain.light.map { it.from to it.to }, s.light.map { it.from to it.to })
            assertTrue("${way.id}: pictures", plain.light.zip(s.light).all { (a, b) -> a.image.argb.contentEquals(b.image.argb) })
        }
        for (r in SpeedTest.run()) say("speed ${r.way.id}: %.0f fps %s".format(Locale.US, r.fps, r.why.orEmpty()))

        // 3.0.61: the picture's texts as a task of their own: the same ones, and no line of the dialogue
        val alone = scan("clip_screen.mp4", info, Processing.RUST, dark = false, texts = true, dialogue = false)
        say("the picture's texts alone: ${alone.ms} ms, ${alone.texts.size} texts, ${alone.light.size} lines"); alone.log.filter { "🔤" in it || "🔎" in it }.forEach { say("  $it") }
        assertEquals("lines where none are wanted", 0, alone.light.size)
        assertEquals("the texts", full.texts.map { it.startUs to it.endUs }, alone.texts.map { it.startUs to it.endUs })
    }

    /** 3.0.61: the dialogue is the same whatever area is chosen, by every way of processing: the lines' own rows, the lower half of the picture, all of it. */
    @Test
    fun the_lines_are_the_same_in_an_area_of_any_size() {
        Assume.assumeTrue(file("clip_screen.mp4").exists())
        val info = VideoProbe.probe(ctx, Uri.fromFile(file("clip_screen.mp4"))); val near = near(info)
        val all = script("screen.ass"); val real = all.filter { it.style == "Bottom" }; val latin = all.filter { it.style == "Latin" }
        val usual = scan("clip_screen.mp4", info, Processing.RUST, dark = false, texts = false).light.map { it.from to it.to }
        assertEquals(real.size, usual.size)
        for ((name, area) in listOf("the lower half" to RoiRect(0f, 0.45f, 1f, 1f), "the whole picture" to RoiRect(0f, 0f, 1f, 1f), "the middle columns" to RoiRect(0.18f, 0.66f, 0.82f, 1f))) {
            var first: Scan? = null
            for (way in listOf(Processing.RUST, Processing.KOTLIN, Processing.GPU)) {
                if (first != null && name == "the whole picture") continue   // (slow on the emulator)
                val s = scan("clip_screen.mp4", info, way, dark = false, texts = false, area = area); val got = s.light.map { it.from to it.to }
                say("$name, ${way.id}: ${got.size} pictures in ${s.ms} ms"); s.log.filter { "🧹" in it || "⚠" in it }.forEach { say("  $it") }
                assertEquals("$name, ${way.id}: lines not there, or at other times", emptyList<String>(), missing(real, got, near).map { "${it.from} ${it.text}" })
                assertEquals("$name, ${way.id}: not to the millisecond", emptyList<Pair<Long, Long>>(), usual.filter { it !in got })
                assertEquals("$name, ${way.id}: a foreign credit among the lines", emptyList<Pair<Long, Long>>(), got.filter { g -> g !in usual && latin.any { Math.abs(it.from - g.first) <= near } })
                (got - usual.toSet()).forEach { say("  also ${it.first}–${it.second}") }
                first?.let { f -> assertEquals("$name: ${way.id}", f.light.map { it.from to it.to }, got); assertTrue("$name, ${way.id}: pictures", f.light.zip(s.light).all { (a, b) -> a.image.argb.contentEquals(b.image.argb) }) } ?: run { first = s }
            }
        }
    }

    @Test
    fun dark_lines_are_found_as_light_ones_are() {
        Assume.assumeTrue(file("clip_dark.mp4").exists())
        val info = VideoProbe.probe(ctx, Uri.fromFile(file("clip_dark.mp4"))); val real = script("dark.ass")
        val s = scan("clip_dark.mp4", info, Processing.RUST, dark = true, texts = false)
        say("clip_dark: ${s.dark.size} dark lines of ${real.size}, ${s.light.size} light, in ${s.ms} ms")
        assertEquals("lines not there, or at other times", emptyList<String>(), missing(real, s.dark.map { it.from to it.to }, near(info)).map { "${it.from} ${it.text}" })
        assertEquals(real.size, s.dark.size); assertEquals("light ones", emptyList<Pair<Long, Long>>(), s.light.map { it.from to it.to })
        assertTrue(s.dark.all { it.image.dark && it.image.read != null })
    }

    private fun job(source: Source, mode: VideoMode, output: FolderRef?, wanted: Wanted = Wanted.BOTH): JobState {
        val s = (ctx.applicationContext as App).settings; val e = EngineKind.LENS
        val req = JobRequest(
            source = source, output = output, engine = e, geminiKey = "", openRouterKey = "", visionKey = "",
            geminiModel = "", openRouterModel = "", thinking = s.thinking, workers = s.workersFor(e), retries = s.retries,
            cleanMode = s.cleanModeFor(e), mergeMode = s.mergeModeFor(e), stripDiacritics = s.stripDiacritics, bom = s.bom, crlf = s.crlf, overwrite = s.overwrite,
            resume = false, lensLanguage = s.lensLanguage, lensRegion = s.lensRegion, bridgeMs = s.bridgeMs, videoMode = mode,
            processing = Processing.AUTO, darkLines = false, wanted = wanted, lang = s.subLang, profile = s.profileFor(e),
            enhance = s.enhanceFor(e), reading = s.readingFor(e), mediaHigh = true, stabilize = s.stabilizeFor(e)
        )
        var state: JobState = JobState.Idle; val log = ArrayList<String>(); val t = System.currentTimeMillis()
        runBlocking { JobRunner(ctx, req) { st -> state = st; if (st is JobState.Running) synchronized(log) { log.clear(); log.addAll(st.progress.log.map { it.text }) } }.run() }
        say("--- ${source.javaClass.simpleName} $mode: ${state.javaClass.simpleName} in ${System.currentTimeMillis() - t} ms")
        synchronized(log) { log.asReversed().filter { it.take(2).trim() in listOf("📁", "🔎", "⬆", "🗂", "✎", "🎬") }.forEach { say("  $it") } }
        (state as? JobState.Error)?.let { say(it.message); it.details?.let { d -> say(d) } }
        return state
    }

    private fun tree(f: FolderRef, name: String = f.name): List<String> = Saf.listChildren(ctx, f).sortedBy { it.name }.flatMap { d ->
        if (d.isDir) { val g = FolderRef(f.treeUri, d.docId, d.name); val inside = Saf.listChildren(ctx, g); if (inside.any { it.isDir }) tree(g, "$name/${d.name}") else listOf("$name/${d.name}: ${inside.size}") } else listOf("$name/${d.name}")
    }

    /** Each extraction has a folder of its own, and none is touched by the next; its pictures are read again, by themselves or all of a season at once. */
    @Test
    fun an_extraction_has_a_folder_of_its_own() {
        Assume.assumeTrue(file("clip_screen.mp4").exists())
        val key = ctx.contentResolver.call(Uri.parse("content://com.abdulrahman.hardsubocr.test.folders.key"), "grant", ctx.packageName, null)!!
        val top = Saf.folderFromTree(ctx, Uri.parse(key.getString("tree")))
        val out = Saf.newFolder(ctx, top, "season")
        val film = Source.Video(Uri.fromFile(file("clip_screen.mp4")), "EP 10.mp4", RoiRect.DEFAULT)
        val first = (job(film, VideoMode.FRAMES_ONLY, out) as JobState.Done).outputs.single()
        val before = tree(out); before.forEach { say("  $it") }
        assertEquals(listOf("EP 10"), Saf.listChildren(ctx, out).map { it.name })
        assertEquals(listOf("season/EP 10/EP 10_RGBImages: 24", "season/EP 10/EP 10_ScreenTexts: 6", "season/EP 10/EP 10_report.txt").sorted(), before.sorted())
        assertEquals(30, first.imagesSaved)
        // it is known by what made its pictures
        val info = VideoProbe.probe(ctx, film.uri); val id = Extractions.film(ctx, film.uri, film.name, info.durationUs); val lang = (ctx.applicationContext as App).settings.subLang
        val known = Extractions.ready(ctx, id, Extractions.recipe(listOf(RoiRect.DEFAULT), false, Wanted.BOTH, lang))
        assertNotNull("the extraction is not remembered", known); assertEquals(24 to 6, known!!.lines to known.textCount)
        assertEquals("with other settings there is none", null, Extractions.ready(ctx, id, Extractions.recipe(listOf(RoiRect.DEFAULT), true, Wanted.BOTH, lang)))
        assertEquals("for the texts alone there is none", null, Extractions.ready(ctx, id, Extractions.recipe(listOf(RoiRect.DEFAULT), false, Wanted.TEXTS, lang)))

        // once more: a folder of its own, the first as it was
        val bytes = Saf.listImages(ctx, FolderRef.parse(known.pictures)!!).sumOf { it.size }
        job(film, VideoMode.FRAMES_ONLY, out, Wanted.DIALOGUE)
        assertEquals(listOf("EP 10", "EP 10 (2)"), Saf.listChildren(ctx, out).map { it.name }.sorted())
        assertEquals(before, tree(out).filter { it.startsWith("season/EP 10/") }); assertEquals(bytes, Saf.listImages(ctx, FolderRef.parse(known.pictures)!!).sumOf { it.size })
        val season = Extractions.foldersIn(ctx, out); say("  a season: ${season.map { "${it.first.name} ${it.second}" }}")
        assertEquals(listOf("EP 10" to 30, "EP 10 (2)" to 24), season.map { it.first.name to it.second })

        // 3.0.61: the texts of the picture alone: their own folder, and none for lines
        val alone = (job(film, VideoMode.FRAMES_ONLY, out, Wanted.TEXTS) as JobState.Done).outputs.single()
        assertEquals(6, alone.imagesSaved)
        assertEquals(listOf("season/EP 10 (3)/EP 10_ScreenTexts: 6", "season/EP 10 (3)/EP 10_report.txt"), tree(out).filter { it.startsWith("season/EP 10 (3)/") }.sorted())
        Saf.deleteFolder(ctx, Saf.listChildren(ctx, out).first { it.name == "EP 10 (3)" }.let { FolderRef(out.treeUri, it.docId, it.name) })

        // read, by its pictures' folder and by its own: its file is put beside them, and a second reading beside the first
        val read = job(Source.Folder(FolderRef.parse(known.pictures)!!), VideoMode.FRAMES_AND_TEXT, null)
        if (read !is JobState.Done || read.outputs.single().entries.isEmpty()) { say("(Google Lens did not answer from this machine: the readings are not checked)"); return }
        val a: JobOutput = read.outputs.single()
        for (e in a.entries) say("  ${e.startMs}–${e.endMs}  «${e.text.replace("\n", " ⏎ ")}»")
        val b = (job(Source.Folder(season[0].first), VideoMode.FRAMES_AND_TEXT, null) as JobState.Done).outputs.single()
        val names = Saf.listChildren(ctx, FolderRef.parse(known.folder)!!).map { it.name }.sorted(); say("  $names")
        assertTrue("EP 10.srt" in names && "EP 10 - Google Lens.srt" in names)
        assertEquals(a.entries.map { it.startMs to it.endMs }, b.entries.map { it.startMs to it.endMs })
        // 24 lines, and the six texts as five: the card's two are one; all of these with their own mark, and none with that of a region at the top
        assertEquals(29, a.entries.size); assertEquals(5, a.entries.count { it.text.startsWith(Regions.MIDDLE) }); assertEquals(0, a.entries.count { Regions.isTop(it.text) })
        assertEquals(2, Extractions.of(ctx, FolderRef.parse(known.folder)!!)!!.readers.size)
        assertTrue(Extraction.PICTURES in a.images[0].name && Extraction.TEXTS in a.images[1].name)
    }
}
