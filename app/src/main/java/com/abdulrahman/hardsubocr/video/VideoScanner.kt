package com.abdulrahman.hardsubocr.video

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.abdulrahman.hardsubocr.core.LetterTrack
import com.abdulrahman.hardsubocr.core.Negative
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.core.ScreenList
import com.abdulrahman.hardsubocr.data.RoiRect
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicReference

/** One line's picture: its area whole, and where it came from (for VideoSubFinder-style names). */
class SubImage(
    val argb: IntArray,
    val width: Int,
    val height: Int,
    val roiX: Int,
    val roiY: Int,
    val roiW: Int,
    val roiH: Int,
    val frameW: Int,
    val frameH: Int,
    /**
     * 3.0.51: the picture to read the line from, when it is another than [argb]: its frames laid over one another
     * ([LetterTrack.Line.blend]), without the logos that stand beside it. 3.0.60: of a [dark] line its negative, where its letters are light.
     */
    val read: IntArray? = null,
    /** 3.0.51: how its lines are drawn ([LetterTrack.Line.inks]), in the pixels and colours of the picture it is read from. */
    val inks: List<IntArray> = emptyList(),
    /** 3.0.52: the columns of [argb] that are the line's, for an engine that reads the picture as it is: a further region's without the logos at its sides ([Regions.span]); null: all. */
    val keep: IntRange? = null,
    /** 3.0.60: its letters are dark. */
    val dark: Boolean = false,
    /** 3.0.60: where the logos the engine found stand beside it ([Regions.fills] of [LetterTrack.Line.marks]). */
    val fills: List<IntArray> = emptyList()
) {
    /** [argb] for an engine that reads the picture as it is: grey beyond [keep], and without the logos. */
    val plain: IntArray get() = Regions.cleared(Regions.filled(argb, width, fills), width, keep)
    /** The picture on which its letters are the light ones. */
    val light: IntArray get() = if (dark) Negative.of(argb) else argb
}

/**
 * Decodes the whole film once, every frame of it, and follows the lines of each of its areas by their letters
 * ([LetterTrack]): one picture for each line, from the first frame that shows its letters to the first that does not.
 *
 * The thread that calls it decodes, and copies the areas out of each frame; the letters of each are computed on the phone's
 * cores or its graphics processor ([FrameStage], as chosen), several frames at a time; and one thread takes the frames in
 * their order and follows the lines. 3.0.60: the pieces of 2.x that looked for text by its edges are gone from here: dark
 * lines, the last thing they were kept for, are followed by this very engine ([dark]).
 */
class VideoScanner(
    private val context: Context,
    private val uri: Uri,
    private val info: VideoInfo,
    /** The areas of the picture whose lines are followed, each on its own (3.0.51): the subtitles' first. */
    private val rois: List<RoiRect>,
    /** The longest hole a line may have and still be itself. */
    private val bridgeMs: Long,
    private val processing: Processing,
    private val onLog: (String) -> Unit,
    private val onProgress: (fraction: Float, analysedFrames: Int, subtitles: Int) -> Unit,
    /** A line, and which area's it is; the dark lines of area n come as those of area n + the number of areas. */
    private val onLine: (startUs: Long, endUs: Long, image: SubImage, area: Int) -> Unit,
    /** 3.0.60: dark lines on a light ground are looked for as well ([LetterTrack.other]). */
    private val dark: Boolean = false,
    /** 3.0.51: lines come with their frames laid over one another ([SubImage.read]). */
    private val blend: Boolean = false,
    /** 3.0.60: the texts of the picture itself are looked for too; this tells which of them are Arabic. */
    private val texts: ScreenCheck? = null,
    /** Called with each of them, in the order they begin, once the film is over. */
    private val onText: (ScreenText) -> Unit = {}
) {
    class Result(val frames: Int, val lines: Int, val texts: Int, val report: String)

    /** An area, with trackers of its own, so the text of one (a second character's, at the top) never cuts a line of another. */
    private inner class Area(val n: Int, val rect: Rect) {
        val step = stepOf(rect.width())
        val w = maxOf(1, rect.width() / step); val h = maxOf(1, rect.height() / step)
        /** The columns its lines are followed by ([Regions.middle]): all of them for the first area. */
        val middle = if (n == 0) null else rois[n].normalized().let { Regions.middle(it.left, it.right, w) }
        private fun tracker() = LetterTrack(w, h, bridgeMs * 1000L, info.frameUs.coerceAtLeast(1)).also { it.blendOn = blend; it.fewLines = n > 0 }
        val light = tracker()
        val negative = if (dark) tracker().also { it.dark = true; it.other = light; light.other = it } else null
        var lines = 0; var darkLines = 0
        val names = HashSet<Long>()
        val frames = ConcurrentLinkedDeque<RoiFrame>(); val negatives = ConcurrentLinkedDeque<RoiFrame>()
    }

    private class Letters(val argb: IntArray, val mask: IntArray?, val prep: LetterTrack.Prep)

    fun run(isActive: () -> Boolean): Result {
        val workers = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 7)
        val stage = FrameStage(processing, workers, onLog)
        val pool = Executors.newFixedThreadPool(workers) { r -> Thread(r, "letters").apply { isDaemon = true } }
        val tracker = Executors.newSingleThreadExecutor { r -> Thread(r, "tracker").apply { isDaemon = true } }
        // so many frames are on their way at once
        val slots = Semaphore(workers + 2)
        val failed = AtomicReference<Throwable?>(null)
        var areas: List<Area> = emptyList(); var watch: ScreenWatch? = null
        var frameW = 0; var frameH = 0
        var frames = 0; var lines = 0; var offsetUs = -1L; var lastUs = 0L; var toldAt = 0L
        val duration = info.durationUs.coerceAtLeast(1)
        // a fingerprint of the lines found (their times): two scans of a film that gave the same lines have the same
        val print = java.util.zip.CRC32()
        // where the time goes: copying, waiting for the letters, following, saving, waiting for a slot
        var copyNs = 0L; var waitNs = 0L; var trackNs = 0L; var saveNs = 0L; var slotNs = 0L
        val spoken = ArrayList<ScreenList.Spoken>()

        /**
         * A line: 3.0.51: its times are half-way between its first and last frames and the ones beside them, as Aegisub writes
         * them: on a frame's own time a rounded clock may already be past it or not there yet.
         */
        fun give(a: Area, l: LetterTrack.Line, isDark: Boolean) {
            val r = a.rect; lines++; if (isDark) a.darkLines++ else a.lines++
            watch?.let { spoken.add(ScreenList.Spoken(l.startUs, l.endUs, it.rowsOf(l.inks, r, a.step))) }
            val from = if (l.beforeUs < l.startUs) (l.beforeUs + l.startUs + 1) / 2 else l.startUs
            // two places can hold lines of the same time (a sign and a subtitle): each its own picture, so each its own name
            // (the name is the time) — the second a millisecond longer
            var to = (l.lastUs + l.endUs + 1) / 2
            while (!a.names.add((from / 1000) * 100_000_000L + to / 1000)) to += 1000
            for (v in longArrayOf(l.startUs, l.endUs)) for (b in 0 until 8) print.update((v shr (8 * b)).toInt() and 255)
            val s0 = System.nanoTime()
            // it is read without what stands beside it: the logos the engine found, and those at the sides of a further region
            val keep = a.middle?.let { m -> Regions.span(l.argb, a.w, l.inks, m) }
            val fills = Regions.fills(a.w, a.h, l.marks, l.inks)
            var read = Regions.filled(l.blend ?: l.argb, a.w, fills)
            a.middle?.let { m -> read = if (l.blend == null) Regions.cleared(read, a.w, keep) else Regions.cleared(read, a.w, l.inks, m) }
            onLine(from, to, SubImage(
                if (isDark) Negative.of(l.argb) else l.argb, a.w, a.h, r.left, r.top, r.width(), r.height(), frameW, frameH,
                read.takeIf { isDark || it !== l.argb }, l.inks, keep, isDark, fills
            ), if (isDark) rois.size + a.n else a.n)
            saveNs += System.nanoTime() - s0
        }

        fun lettersOf(a: Area, fr: RoiFrame): Letters {
            val l = stage.letters(fr, a.step)
            val mask = if (a.middle == null) l.mask else Regions.only(l.mask, a.w, a.middle)
            return Letters(l.argb, mask, LetterTrack.prepare(l.argb, mask, a.w, a.h))
        }

        var report = ""; var kept = 0
        val startedAt = System.nanoTime()
        try {
            VideoDecoder(context, uri).apply {
                onCodec = { name, sw ->
                    val vendor = when {
                        name.startsWith("c2.qti") || name.startsWith("OMX.qcom") -> " — Qualcomm"
                        name.startsWith("c2.mtk") || name.startsWith("OMX.MTK") -> " — MediaTek"
                        name.startsWith("c2.exynos") || name.startsWith("OMX.Exynos") -> " — Samsung"
                        else -> ""
                    }
                    onLog(if (sw) "🎞 فك الترميز برمجيًا: $name" else "🎞 فك الترميز بالعتاد: $name$vendor")
                }
                onLate = { us -> onLog("⏱ قارئ الفيديو في هذا الجوال ${if (us > 0) "يؤخّر" else "يقدّم"} أوقات هذا الملف ${Math.round(Math.abs(us) / 1000.0)} مللي ثانية عمّا تعرضه المشغّلات، وصُحّحت") }
            }.decode(
                isActive = isActive,
                want = { _ -> true },
                onFrame = { pts, img ->
                    // a file that does not begin at 0 is counted from its beginning; a picture that begins after its sound is not
                    if (offsetUs < 0) offsetUs = (if (pts > 500_000) VideoClock.beginsUs(context, uri, pts) else 0L).let { if (it > 500_000) it else 0L }
                    val t = (pts - offsetUs).coerceAtLeast(0)
                    lastUs = maxOf(lastUs, t)
                    if (areas.isEmpty()) {
                        val c = img.cropRect; frameW = c.width(); frameH = c.height()
                        areas = rois.mapIndexed { n, roi -> Area(n, Yuv.roiPixels(img, roi)) }
                        texts?.let { check ->
                            val drawn = areas.flatMap { a -> listOfNotNull<Pair<Rect, () -> List<IntArray>?>>(a.rect to { a.light.drawn() }, a.negative?.let { d -> a.rect to { d.drawn() } }) }
                            watch = ScreenWatch(frameW, frameH, c.left, c.top, info.frameUs.coerceAtLeast(1), drawn, pool, check)
                        }
                    }
                    val s0 = System.nanoTime()
                    slots.acquire()
                    slotNs += System.nanoTime() - s0
                    failed.get()?.let { throw it }
                    val c0 = System.nanoTime()
                    val work = areas.map { a ->
                        val fr = a.frames.pollFirst() ?: RoiFrame(a.rect.width(), a.rect.height())
                        fr.fill(img, a.rect); fr.ptsUs = t
                        val dim = if (a.negative == null) null else a.negatives.pollFirst() ?: RoiFrame(fr.w, fr.h)
                        Triple(fr to dim, pool.submit<Letters> { lettersOf(a, fr) }, dim?.let { d -> pool.submit<Letters> { d.negativeOf(fr); lettersOf(a, d) } })
                    }
                    val taken = watch?.take(img, t)
                    copyNs += System.nanoTime() - c0
                    frames++
                    val now = frames
                    tracker.execute {
                        try {
                            // waited for even when the scan stops: the frames' buffers are the workers' until then
                            val w0 = System.nanoTime()
                            val done = work.map { (_, light, dim) -> light.get() to dim?.get() }
                            val p0 = System.nanoTime(); waitNs += p0 - w0
                            if (failed.get() == null && isActive()) {
                                for ((k, a) in areas.withIndex()) {
                                    val (l, d) = done[k]
                                    for (x in a.light.push(t, l.argb, l.mask, l.prep)) give(a, x, false)
                                    if (d != null) for (x in a.negative!!.push(t, d.argb, d.mask, d.prep)) give(a, x, true)
                                }
                                if (taken != null) watch!!.push(taken)
                                val at = System.currentTimeMillis()
                                if (at - toldAt > 250) { toldAt = at; onProgress((t.toFloat() / duration).coerceIn(0f, 1f), now, lines) }
                                trackNs += System.nanoTime() - p0
                            }
                        } catch (e: Throwable) {
                            failed.compareAndSet(null, e)
                        } finally {
                            for ((k, w) in work.withIndex()) { areas[k].frames.addLast(w.first.first); w.first.second?.let { areas[k].negatives.addLast(it) } }
                            slots.release()
                        }
                    }
                    isActive()
                }
            )
            // the frames still on their way, taken in order (or let go once the scan is stopped)
            tracker.submit(Runnable { }).get()
            failed.get()?.let { throw it }
            if (isActive()) {
                val endUs = lastUs + info.frameUs
                for (a in areas) { for (l in a.light.finish(endUs)) give(a, l, false); a.negative?.let { t -> for (l in t.finish(endUs)) give(a, l, true) } }
                val secs = (System.nanoTime() - startedAt) / 1e9
                onLog("⏱ حُلّل %d إطارًا في %.0f ثانية — %.0f إطار/ث (فك الترميز والتحليل معًا)".format(frames, secs, frames / secs.coerceAtLeast(0.001)))
                val each = areas.joinToString("، ") { a -> (if (areas.size > 1) "المنطقة ${a.n + 1}: " else "") + a.lines + (if (dark) " فاتحة و${a.darkLines} داكنة" else "") }
                onLog("🔤 المحرك: $lines سطر — صورة واحدة لكل سطر، من أول إطار ظهرت فيه حروفه إلى أول إطار غابت عنه" + (if (areas.size > 1 || dark) " ($each)" else ""))
                onLog("🔏 بصمة الأسطر: %08X — %d سطرًا (فحصان للفيديو نفسه أعطيا الأسطر نفسها إذا تساوت البصمتان)".format(print.value, lines))
                val did = stage.report(); onLog(did); report = "== $did\n"
                if (frames > 0) {
                    val pipe = "⏱ لكل إطار: خيط فك الترميز نسخ %.2f وانتظر المتتبّع %.2f، والمتتبّع على خيطه %.2f وانتظر الحروف %.2f مللي ث؛ منها حفظ %d صورة %.1f ثانية".format(
                        copyNs / 1e6 / frames, slotNs / 1e6 / frames, trackNs / 1e6 / frames, waitNs / 1e6 / frames, lines, saveNs / 1e9)
                    onLog(pipe); report += "== $pipe\n"
                }
                watch?.let { w ->
                    val found = w.finish(endUs, spoken, isActive) { onProgress(1f, frames, lines) }
                    for (x in found) onText(x)
                    kept = found.size
                    val told = w.report(kept); onLog(told); report += "== $told\n"
                }
                report += "== $lines سطر\n"
                onProgress(1f, frames, lines)
            }
        } finally {
            tracker.shutdownNow(); pool.shutdownNow(); watch?.close(); stage.close()
        }
        return Result(frames, lines, kept, report)
    }

    private companion object {
        /** An area [w] pixels wide is read every so many pixels: pictures up to 1920 wide. */
        fun stepOf(w: Int): Int = maxOf(1, (w + 1919) / 1920)
    }
}
