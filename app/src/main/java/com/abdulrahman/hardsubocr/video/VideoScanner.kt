package com.abdulrahman.hardsubocr.video

import android.content.Context
import android.graphics.Rect
import android.net.Uri
import com.abdulrahman.hardsubocr.core.ColourLook
import com.abdulrahman.hardsubocr.core.ColourView
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.FilmColours
import com.abdulrahman.hardsubocr.core.LetterTrack
import com.abdulrahman.hardsubocr.core.OtherLines
import com.abdulrahman.hardsubocr.core.Negative
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.DialogueOnly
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
    val fills: List<IntArray> = emptyList(),
    /** 3.0.61: a line away from the subtitles' own rows ([LetterTrack.Line.away]): one of them may be on the picture too, at the same time. */
    val away: Boolean = false,
    /** 3.0.63: a line in other colours than the engine finds: the picture as they show it ([ColourView]), its letters light. */
    val seen: IntArray? = null,
    /** 3.0.63: it comes when the film is over, after lines that begin later ([OtherLines]). */
    val late: Boolean = false
) {
    /** [argb] for an engine that reads the picture as it is: grey beyond [keep], and without the logos. */
    val plain: IntArray get() = Regions.cleared(Regions.filled(argb, width, fills), width, keep)
    /** The picture on which its letters are the light ones. */
    val light: IntArray get() = seen ?: if (dark) Negative.of(argb) else argb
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
    /** 3.0.61: whether the lines are asked for; if not, they are followed all the same, so that none of them is taken for a text of the picture. */
    private val dialogue: Boolean = true,
    /** 3.0.60: whether the texts of the picture itself are looked for too. */
    private val texts: Boolean = false,
    /** Tells which texts are Arabic: of the picture's own, and (3.0.61) of the areas' pictures that show no line of the subtitles' own look. */
    private val reader: ScreenCheck? = null,
    /** Called with each of them, in the order they begin, once the film is over. */
    private val onText: (ScreenText) -> Unit = {},
    /** 3.0.63: what tells the colours the film's subtitles are drawn in, before it is gone through ([FilmColours]); null: they are not asked for. */
    private val colours: ((w: Int, h: Int) -> ColourLook)? = null,
    /** How far that is, 0 to 1. */
    private val onLook: (Float) -> Unit = {}
) {
    class Result(val frames: Int, val lines: Int, val texts: Int, val report: String,
        /** 3.0.61: the times of what was left out of the lines: credits, names of sites, shapes of the scene. */
        val left: List<LongArray> = emptyList())

    /** An area, with trackers of its own, so the text of one (a second character's, at the top) never cuts a line of another. */
    private inner class Area(val n: Int, val rect: Rect,
        /** The shorter side of the whole picture: what a letter of it is measured by, however large the area. */
        val side: Int) {
        val step = stepOf(rect.width())
        val w = maxOf(1, rect.width() / step); val h = maxOf(1, rect.height() / step)
        /** The columns its lines are followed by ([Regions.middle]): all of them for the first area. */
        val middle = if (n == 0) null else rois[n].normalized().let { Regions.middle(it.left, it.right, w) }
        private fun tracker() = LetterTrack(w, h, bridgeMs * 1000L, info.frameUs.coerceAtLeast(1), side / step).also { it.blendOn = blend && dialogue; it.fewLines = n > 0 }
        val light = tracker()
        val negative = if (dark) tracker().also { it.dark = true; it.other = light; light.other = it } else null
        var lines = 0; var darkLines = 0
        val names = HashSet<Long>()
        val frames = ConcurrentLinkedDeque<RoiFrame>(); val negatives = ConcurrentLinkedDeque<RoiFrame>()
        /** 3.0.63: the dialogue's own colours, where the engine needs them to see all of it; and the lines in others. */
        var own: ColourView? = null; var others: OtherLines? = null
        /** Frames as a line's colours show them. */
        val views = ConcurrentLinkedDeque<RoiFrame>()
        fun tellOf(told: FilmColours.Told, ask: (LetterTrack.Line) -> Future<ScreenCheck.Said?>) {
            own = told.dialogue; others = if (told.others.isEmpty()) null else OtherLines(told.others, told.letters, w, { tracker() }, ask)
        }
    }

    private class Letters(val argb: IntArray, val mask: IntArray?, val prep: LetterTrack.Prep)
    /** A frame of an area on its way: its picture, that of its negative, and what is made of each, and of it as other colours show it. */
    private class Work(val frame: RoiFrame, val dim: RoiFrame?, val light: Future<Letters>, val dark: Future<Letters>?, val others: List<Future<Letters>?>)

    /**
     * 3.0.63: some of the film's frames are looked at before it is gone through, for how its subtitles are drawn in each area ([FilmColours]): where the
     * engine finds them whole, which is most often, it goes through the film as it always did. Every other of these frames first: a slow
     * phone looks at the rest only where those tell that some lines are not found whole.
     */
    private fun look(stage: FrameStage, pool: java.util.concurrent.ExecutorService, workers: Int, isActive: () -> Boolean, tell: (String) -> Unit): List<FilmColours.Told> {
        val from = System.nanoTime(); val until = info.durationUs.coerceAtLeast(1); val every = FilmColours.every(until)
        val rows = List(rois.size) { ArrayList<Future<List<FilmColours.Row>>>() }; val wide = IntArray(rois.size); val room = Semaphore(workers + 2); var looks: List<ColourLook> = emptyList()
        var n = 0; val seen = HashSet<Long>()
        fun half(k: Int) = VideoDecoder(context, uri).glance(k * every, until, 2 * every, seen, isActive) { us, img ->
            val side = img.cropRect.let { minOf(it.width(), it.height()) }; val rects = rois.map { Yuv.roiPixels(img, it) }
            if (looks.isEmpty()) looks = rects.mapIndexed { k, r -> val step = stepOf(r.width()); wide[k] = maxOf(1, r.width() / step); colours!!(wide[k], maxOf(1, r.height() / step)) }
            for ((k, r) in rects.withIndex()) {
                val step = stepOf(r.width()); room.acquire(); val fr = RoiFrame(r.width(), r.height(), side); fr.fill(img, r); fr.ptsUs = us
                rows[k].add(pool.submit<List<FilmColours.Row>> { try {
                    val l = stage.letters(fr, step); val d = RoiFrame(fr.w, fr.h, fr.side)
                    // (dark lines have a way of their own, where they are asked for)
                    val mask = if (!dark) l.mask else { d.negativeOf(fr); ColourView.both(l.mask, stage.letters(d, step).mask) }
                    looks[k].rows(us, l.argb, mask) { v -> d.seenBy(fr, v); stage.letters(d, step).mask }
                } finally { room.release() } })
            }
            onLook(((k + us.toFloat() / until) / 2f).coerceIn(0f, 1f))
        }
        n += half(0)
        // (their rows are asked for in the order of their time, whichever half they are of)
        fun all(k: Int) = rows[k].flatMap { it.get() }.sortedBy { it.us }
        // (a row has its words where the engine falls short of it)
        if (isActive() && (rows.indices.any { k -> all(k).any { it.text != null } } || System.nanoTime() - from < HALF_NS)) n += half(1)
        val told = rows.indices.map { k -> FilmColours.told(all(k), wide[k]) }
        if (!isActive()) return emptyList()
        val secs = (System.nanoTime() - from) / 1e9; val own = told.count { it.dialogue != null }; val more = told.sumOf { it.others.size }
        tell("🎨 ألوان الترجمة: فُحصت $n صورة من الفيديو في %.0f ثانية، ".format(secs) + when {
            own == 0 && more == 0 -> "والمتابعة المعتادة ترى أسطرها كاملة"
            else -> listOfNotNull(if (own > 0) "ويُتابع الحوار بلون حروفه ولون حدّها" else null, if (more > 0) (if (own > 0) "و" else "وتُتابع ") + (when (more) { 1 -> "لون آخر"; 2 -> "لونان آخران"; else -> "$more ألوان أخرى" }) + " في وقته" else null).joinToString("، ")
        })
        for ((k, q) in told.withIndex()) if (!q.nothing) DiagLog.i("Video", "ألوان المنطقة ${k + 1}: الحوار ${q.dialogue ?: "كما هو"}؛ غيره " + q.others.joinToString(" ") { o -> "${o.view} " + o.spans.joinToString(",") { "${it[0] / 1_000_000}–${it[1] / 1_000_000}" } })
        return told
    }

    fun run(isActive: () -> Boolean): Result {
        val workers = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 7)
        val stage = FrameStage(processing, workers, onLog)
        val pool = Executors.newFixedThreadPool(workers) { r -> Thread(r, "letters").apply { isDaemon = true } }
        val tracker = Executors.newSingleThreadExecutor { r -> Thread(r, "tracker").apply { isDaemon = true } }
        // so many frames are on their way at once; 3.0.61: fewer of large areas, whose frames take room (some eleven bytes a pixel, with their letters)
        val pixels = rois.sumOf { r -> val q = r.normalized(); val w = (q.right - q.left).toDouble() * info.width; val by = stepOf(w.toInt()); w / by * (q.bottom - q.top) * info.height / by } * (if (dark) 2 else 1)
        val slots = Semaphore((IN_FLIGHT / (11 * pixels).coerceAtLeast(1.0)).toInt().coerceIn(3, workers + 2))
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
        // 3.0.61: what comes on the areas and is no line of the dialogue is left out
        val readNs = java.util.concurrent.atomic.AtomicLong()
        fun boxes(a: Area, l: LetterTrack.Line) = l.letters.filter { it.isNotEmpty() }.map { c -> intArrayOf(0, 0, 0, 0, c.minOf { p -> p.minOf { it % a.w } }, c.minOf { p -> p.minOf { it / a.w } }, c.maxOf { p -> p.maxOf { it % a.w } }, c.maxOf { p -> p.maxOf { it / a.w } }) }
        val only = reader?.takeIf { dialogue }?.let { r -> DialogueOnly<Pair<Area, Boolean>>({ (a, _) -> a.w }, { (a, _), l -> watch?.let { it.has(it.rowsOf(boxes(a, l), a.rect, a.step), l.startUs, l.endUs) } == true }) { (a, _), l ->
            pool.submit<ScreenCheck.Said?> { val t = System.nanoTime(); try { r.said(l, a.w, a.h) } finally { readNs.addAndGet(System.nanoTime() - t) } } } }

        /**
         * A line. 3.0.64: its times are its frames' own: that of the first one it is on, and that of the first one without it. From 3.0.51
         * they lay half-way between each of these and the frame before it, as Aegisub writes a time taken from a frame: no frame is missed
         * by it, but a clock that runs between the frames had every line half a frame before the film's own.
         */
        fun save(a: Area, l: LetterTrack.Line, isDark: Boolean, late: Boolean = false) {
            val r = a.rect
            // (a sign in the area is no line said: where the texts alone are wanted, it is one of them)
            if (dialogue || l.own) watch?.let { spoken.add(ScreenList.Spoken(l.startUs, l.endUs, it.rowsOf(l.inks, r, a.step))) }
            lines++; if (isDark) a.darkLines++ else a.lines++
            if (!dialogue) return
            // two places can hold lines of the same time (a sign and a subtitle): each its own picture, so each its own name
            // (the name is the time) — the second a millisecond longer
            var to = l.endUs
            while (!a.names.add((l.startUs / 1000) * 100_000_000L + to / 1000)) to += 1000
            for (v in longArrayOf(l.startUs, l.endUs)) for (b in 0 until 8) print.update((v shr (8 * b)).toInt() and 255)
            val s0 = System.nanoTime()
            // it is read without what stands beside it: the logos the engine found, and those at the sides of a further region
            val keep = a.middle?.let { m -> Regions.span(l.argb, a.w, l.inks, m) }
            // (3.0.61: nor what else is written on the picture, in an area higher than the lines' own: it is read as the usual one is)
            val fills = Regions.fills(a.w, a.h, l.marks, l.inks) + Regions.beyond(a.w, a.h, l.rows)
            var read = Regions.filled(l.blend ?: l.argb, a.w, fills)
            a.middle?.let { m -> read = if (l.blend == null) Regions.cleared(read, a.w, keep) else Regions.cleared(read, a.w, l.inks, m) }
            onLine(l.startUs, to, SubImage(
                l.came ?: if (isDark) Negative.of(l.argb) else l.argb, a.w, a.h, r.left, r.top, r.width(), r.height(), frameW, frameH,
                read.takeIf { isDark || l.came != null || it !== l.argb }, l.inks, keep, isDark, fills, l.away, if (l.came != null) l.argb else null, late
            ), if (isDark) rois.size + a.n else a.n)
            saveNs += System.nanoTime() - s0
        }
        // (3.0.63: while lines in other colours are followed, those of the area wait to meet them)
        fun settled(a: Area, l: LetterTrack.Line, isDark: Boolean) { if (isDark || a.others?.holds(l) != true) save(a, l, isDark) }
        fun give(a: Area, l: LetterTrack.Line, isDark: Boolean) { if (only == null) settled(a, l, isDark) else for (g in only.push(a to isDark, l)) settled(g.of.first, g.line, g.of.second) }

        /** What the engine finds in [fr] as [view] shows it; [keep]: what is made of that frame before it is let go. */
        fun <T> seenBy(a: Area, fr: RoiFrame, view: ColourView, keep: (RoiFrame, IntArray?) -> T): T {
            val d = a.views.pollFirst() ?: RoiFrame(fr.w, fr.h, fr.side)
            try { d.seenBy(fr, view); return keep(d, stage.letters(d, a.step).mask) } finally { a.views.addLast(d) }
        }
        fun lettersOf(a: Area, fr: RoiFrame, isDark: Boolean = false): Letters {
            val l = stage.letters(fr, a.step); val found = a.own.takeIf { !isDark }?.let { v -> ColourView.rows(seenBy(a, fr, v) { _, m -> m }, l.mask, a.w) } ?: l.mask
            val mask = if (a.middle == null) found else Regions.only(found, a.w, a.middle)
            return Letters(l.argb, mask, LetterTrack.prepare(l.argb, mask, a.w, a.h))
        }
        fun lettersBy(a: Area, fr: RoiFrame, view: ColourView): Letters = seenBy(a, fr, view) { d, m ->
            val argb = view.picture(d.y, d.w, d.h, a.step); val mask = if (a.middle == null) m else Regions.only(m, a.w, a.middle)
            Letters(argb, mask, LetterTrack.prepare(argb, mask, a.w, a.h))
        }

        var report = ""; var kept = 0
        var told: List<FilmColours.Told> = emptyList()
        if (colours != null && dialogue) runCatching { told = look(stage, pool, workers, isActive) { line -> onLog(line); report += "== $line\n" } }
            .onFailure { if (it is InterruptedException) throw it; DiagLog.w("Video", "ألوان الترجمة لم تُفحص: $it") }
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
                        areas = rois.mapIndexed { n, roi -> Area(n, Yuv.roiPixels(img, roi), minOf(frameW, frameH)) }
                        for ((a, q) in areas.zip(told)) a.tellOf(q) { l -> pool.submit<ScreenCheck.Said?> { reader?.said(l, a.w, a.h) } }
                        reader?.takeIf { texts }?.let { check ->
                            fun of(a: Area, t: LetterTrack) = ScreenWatch.Dialogue(a.rect, { t.drawn() }) { t.rows()?.let { y -> intArrayOf(a.rect.top + y[0] * a.step, a.rect.top + y[1] * a.step) } }
                            val drawn = areas.flatMap { a -> listOfNotNull(of(a, a.light), a.negative?.let { of(a, it) }) }
                            watch = ScreenWatch(frameW, frameH, c.left, c.top, info.frameUs.coerceAtLeast(1), drawn, pool, check)
                        }
                    }
                    val s0 = System.nanoTime()
                    slots.acquire()
                    slotNs += System.nanoTime() - s0
                    failed.get()?.let { throw it }
                    val c0 = System.nanoTime()
                    val work = areas.map { a ->
                        val fr = a.frames.pollFirst() ?: RoiFrame(a.rect.width(), a.rect.height(), a.side)
                        fr.fill(img, a.rect); fr.ptsUs = t
                        val dim = if (a.negative == null) null else a.negatives.pollFirst() ?: RoiFrame(fr.w, fr.h, fr.side)
                        Work(fr, dim, pool.submit<Letters> { lettersOf(a, fr) }, dim?.let { d -> pool.submit<Letters> { d.negativeOf(fr); lettersOf(a, d, true) } },
                            a.others?.lanes?.map { q -> if (q.sees(t)) pool.submit<Letters> { lettersBy(a, fr, q.view) } else null }.orEmpty())
                    }
                    val taken = watch?.take(img, t)
                    copyNs += System.nanoTime() - c0
                    frames++
                    val now = frames
                    tracker.execute {
                        try {
                            // waited for even when the scan stops: the frames' buffers are the workers' until then
                            val w0 = System.nanoTime()
                            val done = work.map { q -> Triple(q.light.get(), q.dark?.get(), q.others.map { it?.get() }) }
                            val p0 = System.nanoTime(); waitNs += p0 - w0
                            if (failed.get() == null && isActive()) {
                                for ((k, a) in areas.withIndex()) {
                                    val (l, d, o) = done[k]
                                    for (x in a.light.push(t, l.argb, l.mask, l.prep)) give(a, x, false)
                                    if (d != null) for (x in a.negative!!.push(t, d.argb, d.mask, d.prep)) give(a, x, true)
                                    a.others?.let { s -> for ((q, y) in s.lanes.zip(o)) s.push(q, t, y?.argb, y?.mask, y?.prep, l.argb, l.prep.lum) }
                                }
                                if (taken != null) watch!!.push(taken)
                                val at = System.currentTimeMillis()
                                if (at - toldAt > 250) { toldAt = at; onProgress((t.toFloat() / duration).coerceIn(0f, 1f), now, lines) }
                                trackNs += System.nanoTime() - p0
                            }
                        } catch (e: Throwable) {
                            failed.compareAndSet(null, e)
                        } finally {
                            for ((k, w) in work.withIndex()) { areas[k].frames.addLast(w.frame); w.dim?.let { areas[k].negatives.addLast(it) } }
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
                only?.finish()?.forEach { g -> settled(g.of.first, g.line, g.of.second) }
                for (a in areas) a.others?.finish(endUs)?.forEach { l -> save(a, l, false, late = true) }
                val secs = (System.nanoTime() - startedAt) / 1e9
                onLog("⏱ حُلّل %d إطارًا في %.0f ثانية — %.0f إطار/ث (فك الترميز والتحليل معًا)".format(frames, secs, frames / secs.coerceAtLeast(0.001)))
                val each = areas.joinToString("، ") { a -> (if (areas.size > 1) "المنطقة ${a.n + 1}: " else "") + a.lines + (if (dark) " فاتحة و${a.darkLines} داكنة" else "") }
                if (dialogue) {
                    onLog("🔤 المحرك: $lines سطر — صورة واحدة لكل سطر، من أول إطار ظهرت فيه حروفه إلى أول إطار غابت عنه" + (if (areas.size > 1 || dark) " ($each)" else ""))
                    onLog("🔏 بصمة الأسطر: %08X — %d سطرًا (فحصان للفيديو نفسه أعطيا الأسطر نفسها إذا تساوت البصمتان)".format(print.value, lines))
                } else onLog("🔤 تابع المحرك أسطر الحوار ($lines) ليستبعدها من نصوص الشاشة")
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
                if (dialogue) report += "== $lines سطر\n"
                if (only != null && only.left.isNotEmpty()) {
                    val times = only.left.joinToString("، ") { com.abdulrahman.hardsubocr.core.Timestamps.srt(it[0] / 1000).substringBefore(',') }
                    val told = "🧹 استُبعد من المنطقة ما ليس حوارًا (أسماء أجنبية وشعارات وأشكال من المشهد): ${only.left.size}، عند $times"
                    onLog(told); report += "== $told (قُرئت ${only.reads} صورة للتأكد، %.0f مللي ث للصورة)\n".format(readNs.get() / 1e6 / only.reads.coerceAtLeast(1))
                }
                onProgress(1f, frames, lines)
            }
        } finally {
            tracker.shutdownNow(); pool.shutdownNow(); watch?.close(); stage.close()
        }
        return Result(frames, if (dialogue) lines else 0, kept, report, only?.left.orEmpty())
    }

    private companion object {
        /** How much room the frames on their way may take, in bytes. */
        const val IN_FLIGHT = 100_000_000.0

        /** A look at half of a film's frames that took longer than this is enough where nothing is missing. */
        const val HALF_NS = 20_000_000_000L

        /** An area [w] pixels wide is read every so many pixels: pictures up to 1920 wide. */
        fun stepOf(w: Int): Int = maxOf(1, (w + 1919) / 1920)
    }
}
