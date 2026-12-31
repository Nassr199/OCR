package com.abdulrahman.hardsubocr.job

import android.content.Context
import com.abdulrahman.hardsubocr.core.AiProfile
import com.abdulrahman.hardsubocr.core.AiUsage
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.core.GeminiEngine
import com.abdulrahman.hardsubocr.core.ItemOutcome
import com.abdulrahman.hardsubocr.core.LensEngine
import com.abdulrahman.hardsubocr.core.OcrEngine
import com.abdulrahman.hardsubocr.core.OcrError
import com.abdulrahman.hardsubocr.core.OcrItem
import com.abdulrahman.hardsubocr.core.OcrPipeline
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.core.OpenRouterEngine
import com.abdulrahman.hardsubocr.core.VisionEngine
import com.abdulrahman.hardsubocr.core.VisionReport
import com.abdulrahman.hardsubocr.core.LensProtocol
import com.abdulrahman.hardsubocr.core.LetterEyes
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.ReadsPages
import com.abdulrahman.hardsubocr.core.SeenStore
import com.abdulrahman.hardsubocr.core.Sheaf
import com.abdulrahman.hardsubocr.core.VideoLetters
import com.abdulrahman.hardsubocr.core.Unread
import com.abdulrahman.hardsubocr.core.isClassicOcr
import com.abdulrahman.hardsubocr.core.PipelineListener
import com.abdulrahman.hardsubocr.core.RetryPolicy
import com.abdulrahman.hardsubocr.core.Srt
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.core.describeError
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.stackTraceOf
import com.abdulrahman.hardsubocr.data.FileOcrCache
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.img.AndroidImageCropper
import com.abdulrahman.hardsubocr.img.AndroidImagePreparer
import com.abdulrahman.hardsubocr.img.AndroidResampler
import com.abdulrahman.hardsubocr.net.Net
import com.abdulrahman.hardsubocr.ui.Words
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import com.abdulrahman.hardsubocr.video.SubImage
import com.abdulrahman.hardsubocr.video.ScreenText
import com.abdulrahman.hardsubocr.core.Extraction
import com.abdulrahman.hardsubocr.core.Numbered
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.core.ScreenList
import com.abdulrahman.hardsubocr.data.Extractions
import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.LineChains
import com.abdulrahman.hardsubocr.core.FrameComposite
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.data.Wanted
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.abdulrahman.hardsubocr.core.Pixels
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.SavedPicture
import com.abdulrahman.hardsubocr.core.SubtitlePage
import com.abdulrahman.hardsubocr.core.ReadingWay
import com.abdulrahman.hardsubocr.core.Regions
import java.io.File
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicInteger

private const val LOG_KEEP = 400

class JobRunner(
    private val context: Context,
    private val req: JobRequest,
    private val publish: (JobState) -> Unit
) {
    private val startedAt = System.currentTimeMillis()
    private val log = ConcurrentLinkedDeque<LogLine>()
    private val logIds = java.util.concurrent.atomic.AtomicLong(0)
    /** 3.0.52: the subtitle's letters are told from the scene first ([ReadingWay.LETTERS], Arabic); otherwise a picture is read as it is, once. */
    private val byLetters = req.reading == ReadingWay.LETTERS && req.lang == SubLang.ARABIC
    /** 3.0.51: Google Lens and Vision read Arabic by the subtitle's page ([PageReader]), which sizes its pictures itself. */
    private val byPage = req.engine.isClassicOcr && byLetters
    /** 3.0.52: «عزل النص» for an AI engine: it sees the letters alone too, beside the picture. */
    private val aiLetters = byLetters && !req.engine.isClassicOcr
    private val imagePreparer by lazy { AndroidImagePreparer(enhance = req.enhance, cropBand = true, own = byPage, letters = aiLetters, eyes = if (aiLetters) eyes() else null, check = if (aiLetters) LetterNets.check else null) }
    private val videoPreparer by lazy { AndroidImagePreparer(enhance = req.enhance, cropBand = false, own = byPage, letters = aiLetters, eyes = if (aiLetters) eyes() else null, check = if (aiLetters) LetterNets.check else null) }

    // live unit state for the progress ticker
    @Volatile private var pipeline: OcrPipeline? = null
    @Volatile private var unitTitle = ""
    @Volatile private var unitIndex = 0
    @Volatile private var unitCount = 1
    @Volatile private var unitTotal = 0
    @Volatile private var unitStartedAt = System.currentTimeMillis()
    @Volatile private var decodeFraction: Float? = null
    @Volatile private var videoFrames = 0
    @Volatile private var videoStartedAt = 0L
    @Volatile private var videoEndedAt = 0L
    @Volatile private var lastPhaseKind = ""
    @Volatile private var phase = ""
        set(v) {
            field = v
            // logged when the kind of work changes, not on every percentage update
            val kind = v.filter { !it.isDigit() && it != '%' && it != '.' }.substringBefore('•').trim()
            if (kind != lastPhaseKind) {
                lastPhaseKind = kind
                DiagLog.i("Job", "المرحلة: $v")
            }
        }
    private val discoveredSegments = AtomicInteger(0)
    /** Video «استخراج كامل»: 1 = extracting the images, 2 = reading them; 0 = not a staged job. */
    @Volatile private var stage = 0

    private fun addLog(line: String) {
        log.addFirst(LogLine(logIds.incrementAndGet(), line))
        while (log.size > LOG_KEEP) log.pollLast()
        DiagLog.i("Job", line)
    }

    /** What this job does, without the keys (first block of the job in the diagnostic log). */
    private fun describeRequest(): String = buildString {
        append("المحرك: ").append(req.engine)
        when (req.engine) {
            EngineKind.GEMINI -> append(" • ").append(req.geminiModel).append(" • تفكير ").append(req.thinking)
                .append(" • دقة الصورة ").append(if (req.mediaHigh) "عالية" else "افتراضية")
            EngineKind.OPENROUTER -> append(" • ").append(req.openRouterModel).append(" • تفكير ").append(req.thinking)
                .append(" • دقة الصورة ").append(if (req.mediaHigh) "عالية" else "افتراضية")
            EngineKind.LENS -> append(" • منطقة ").append(req.lensRegion)
            EngineKind.VISION -> append(" • نموذج ").append(VisionEngine.NEWEST)
            EngineKind.LOCAL -> req.localModel.let { m ->
                append(" • ").append(m?.name ?: "—").append(" (").append(m?.arch).append(' ').append(m?.quant).append(')')
                    .append(" • ").append(if (req.localRuntime == LocalRuntime.DEVICE) "على الجوال" else "خادم ${req.localServerUrl}")
                    .append(" • صورة ").append(m?.detail).append(" • تعليمات ").append(m?.promptMode)
            }
        }
        append(" • لغة ").append(req.lang).append(" • النص الناتج ").append(req.profile?.title ?: "—").append('\n')
        append("المصدر: ").append(
            when (val s = req.source) {
                is Source.Image -> "صورة ${s.name}"
                is Source.Folder -> "مجلد ${s.folder.name}"
                is Source.Multi -> "${s.folders.size} مجلدات"
                is Source.Video -> "فيديو ${s.name} • منطقة ${s.roi.normalized()}" + s.more.joinToString("") { " + ${it.normalized()}" }
            }
        ).append('\n')
        append("الطلبات المتزامنة ").append(req.workers).append(" • المحاولات ").append(req.retries)
            .append(" • تنظيف ").append(req.cleanMode).append(" • دمج ").append(req.mergeMode)
            .append(" • الصورة ").append(if (byLetters) "عزل النص" else "كما هي").append(" • استئناف ").append(req.resume)
        if (req.source is Source.Video) {
            append('\n').append("الفيديو: ").append(req.videoMode).append(" • المعالجة ").append(req.processing.title)
                .append(" • أطول انقطاع ").append(req.bridgeMs).append(" مللي ث")
            if (req.darkLines) append(" • الأسطر الداكنة")
            when (req.wanted) { Wanted.TEXTS -> append(" • نصوص الشاشة وحدها"); Wanted.BOTH -> append(" • الحوار ونصوص الشاشة"); Wanted.DIALOGUE -> Unit }
            if (req.deleteImagesAfter) append(" • حذف الصور بعد SRT")
        }
    }

    /** 3.0.52: what tells the letters from the scene, for the engines that read by them (assets/nets, loaded once). */
    private var toldSlow = false
    private fun eyes(): LetterEyes? {
        if (!byLetters) return null
        LetterNets.load { name -> runCatching { context.assets.open("nets/$name").use { it.readBytes() } }.getOrNull() }
        if (LetterNets.slow && !toldSlow) { toldSlow = true; addLog("ℹ شبكات عزل النص بطيئة على معالج هذا الجهاز، فيُعزل النص بلون السطر وحده") }
        return LetterNets.eyes
    }

    private fun buildEngine(): OcrEngine = when (req.engine) {
        EngineKind.LENS -> LensEngine(Net.transport, req.lang.code, req.lensRegion, views = if (byPage) AndroidResampler else null, eyes = eyes(), requests = req.workers)
        // Gemini and OpenRouter: the same request recipe, style and thinking level (AiRecipe)
        EngineKind.GEMINI -> GeminiEngine(
            Net.transport, req.geminiKey, req.geminiModel, req.thinking, req.profile ?: AiProfile.V26, req.mediaHigh, req.lang,
            usage = aiUsage
        )
        EngineKind.OPENROUTER -> OpenRouterEngine(
            Net.transport, req.openRouterKey, req.openRouterModel, req.thinking, req.profile ?: AiProfile.V26, req.mediaHigh, req.lang,
            usage = aiUsage
        )
        EngineKind.VISION -> VisionEngine(
            Net.transport, req.visionKey, req.lang.code,
            // 3.0.63: one way for all. Measured again: the newest model reads what the usual one and «latest» do not (they are the same but for a stop), and
            // it reads the same whichever of Google's two kinds of request it is asked by (this one gives a confidence for each word)
            document = true,
            model = VisionEngine.NEWEST,
            // «الصورة الأصلية»: one request, the picture as it is
            cropper = if (byPage || req.lang != SubLang.ARABIC) AndroidImageCropper else null,
            trace = { visionTraces.add(it) },
            views = if (byPage) AndroidResampler else null,
            eyes = eyes(),
            requests = req.workers
        ).also { visionEngine = it }
        // 3.0.46: a model the user brought in, on the phone or on their server (LocalJob)
        EngineKind.LOCAL -> LocalJob.engine(
            context, Net.transport, req.localModel, req.localRuntime, req.localServerUrl, req.localServerModel, req.localServerKey,
            req.workers, req.lang, aiUsage
        )
    }

    /** The phone's model goes back to the phone's memory when the job no longer reads with it. */
    private fun releaseLocal() {
        if (req.engine == EngineKind.LOCAL && req.localRuntime == LocalRuntime.DEVICE) com.abdulrahman.hardsubocr.llm.LlmClient.releaseAll(context)
    }

    @Volatile private var visionEngine: VisionEngine? = null

    /** Tokens (and OpenRouter's cost) of the AI engines, summed over the job. */
    private val aiUsage = AiUsage()
    /** AI cross-check over the whole job: images whose two readings agreed / that a third reading decided. */
    private val crossAgreed = java.util.concurrent.atomic.AtomicInteger()
    private val crossDecided = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Image enhancement is part of what an AI engine reads; it enters the resume-memory key only when
     * it differs from the profile's own choice, so the keys of existing Gemini/OpenRouter memories stay
     * exactly as they were. Lens/Vision never get enhanced images (their key has CLASSIC_OCR_VERSION).
     */
    private val keySuffix: String =
        (if (!req.engine.isClassicOcr && req.enhance != (req.profile?.enhanceImages ?: false)) "|enh=${req.enhance}" else "") +
            (if (!req.engine.isClassicOcr && byLetters) "|letters2" else "")

    /** Before reading: say plainly how many readings come back from the resume memory. */
    private fun announceMemory(cache: FileOcrCache?, p: OcrPipeline) {
        val n = cache?.count(p.cachePrefix) ?: 0
        if (n > 0) addLog("♻ ذاكرة الاستئناف: قُرئت ${Words.pictures(n)} في تشغيل سابق لم يكتمل بنفس المحرك والإعدادات — تُكمل المهمة من حيث توقفت ولا تُقرأ من جديد")
    }

    /**
     * Lens/Vision job that read every image: its readings leave the resume memory, so running the
     * same folder/video again reads it afresh (memory is for interrupted jobs). Gemini/OpenRouter
     * keep theirs (they cost per image).
     */
    private fun forgetFinished(cache: FileOcrCache?, p: OcrPipeline) {
        if (cache == null || !req.engine.isClassicOcr || p.failures.isNotEmpty()) return
        val n = runCatching { cache.forget(p.cachePrefix) }.getOrDefault(0)
        if (n > 0) DiagLog.i("Cache", "اكتملت قراءة ${req.engine}: حُذفت $n قراءة من ذاكرة الاستئناف (التشغيل التالي يقرأ من جديد)")
    }

    private fun newPipeline(
        engine: OcrEngine,
        cache: FileOcrCache?,
        preparer: AndroidImagePreparer = imagePreparer
    ): OcrPipeline = OcrPipeline(
        engine = engine,
        preparer = preparer,
        cleanMode = req.cleanMode,
        stripDiacritics = req.stripDiacritics,
        // several lines to a request ([Sheaf]): more lines at work than requests under way
        concurrency = if ((engine as? ReadsPages)?.byPages == true) maxOf(req.workers, Sheaf.LINES) else req.workers,
        retry = RetryPolicy(maxRetries = req.retries),
        cache = cache,
        keySuffix = keySuffix,
        crossCheck = !req.engine.isClassicOcr && req.aiCrossCheck,
        listener = object : PipelineListener {
            override fun onItem(item: OcrItem, outcome: ItemOutcome) {
                when (outcome) {
                    is ItemOutcome.Text -> addLog((if (outcome.cached) "♻ " else "✓ ") + item.name.take(28) + "  ←  " + outcome.text.replace('\n', ' ').take(60))
                    is ItemOutcome.Empty -> addLog("○ " + item.name.take(28) + "  —  لا توجد ترجمة")
                    is ItemOutcome.Failed -> addLog("✖ " + item.name.take(28) + "  —  " + outcome.message.take(80))
                }
            }

            override fun onCrossAgreed(item: OcrItem) {
                crossAgreed.incrementAndGet()
            }

            override fun onCrossCheck(item: OcrItem, texts: List<String>, chosen: String) {
                crossDecided.incrementAndGet()
                addLog(
                    "⚖ " + item.name.take(28) + "  —  اختلفت القراءتان، وحسمت الثالثة: «" + chosen.replace('\n', ' ').take(60) + "»" +
                        texts.filter { it != chosen }.joinToString("") { "  ·  «" + it.replace('\n', ' ').take(40) + "»" }
                )
                DiagLog.i("ai", "cross-check ${item.name}: " + texts.joinToString(" | ") { it.replace('\n', '⏎') } + " → " + chosen.replace('\n', '⏎'))
            }

            override fun onRetry(item: OcrItem, attempt: Int, delayMs: Long, reason: String) {
                addLog("↻ إعادة ($attempt) بعد ${"%.1f".format(java.util.Locale.US, delayMs / 1000.0)} ث — ${reason.take(80)}")
            }

            override fun onLimit(limit: Int, workers: Int) {
                addLog(
                    if (limit < workers) "⇣ الخدمة مزدحمة: تُرسل الآن ${Words.pictures(limit)} في الوقت نفسه بدل $workers، ويعود العدد تدريجيًا"
                    else "⇡ عادت الطلبات المتزامنة إلى $workers"
                )
            }

            override fun onReread(item: OcrItem) {
                addLog("↻ ${item.name}: لم يُعِد النموذج نصًا، تُقرأ الصورة مرة أخرى")
            }

            override fun onSecondPass(count: Int) {
                addLog("↻ تُعاد قراءة ما لم يُقرأ في المرور الأول: ${Words.pictures(count)}")
            }
        }
    )

    private fun snapshot(): Progress {
        val p = pipeline
        val st = p?.stats
        val done = st?.processed?.get() ?: 0
        val total = maxOf(unitTotal, discoveredSegments.get(), done)
        val elapsed = (System.currentTimeMillis() - unitStartedAt) / 1000.0
        val speed = if (elapsed > 0.5) done / elapsed else 0.0
        val dec = decodeFraction
        val ocrFraction = if (total > 0) done.toFloat() / total else 0f
        val unitFraction = if (dec != null) (dec * 0.6f + (if (dec >= 1f) ocrFraction else ocrFraction * dec) * 0.4f) else ocrFraction
        val overall = ((unitIndex + unitFraction.coerceIn(0f, 1f)) / unitCount.coerceAtLeast(1))
        val remaining = total - done
        val eta = if (dec != null && dec < 1f) {
            // still analysing: the remaining frames at the current analysis speed
            val vEl = (System.currentTimeMillis() - videoStartedAt) / 1000.0
            if (dec > 0.02f && vEl > 3) vEl * (1 - dec) / dec else Double.NaN
        } else if (speed > 0) remaining / speed else Double.NaN
        val vSec = ((if (videoEndedAt > 0) videoEndedAt else System.currentTimeMillis()) - videoStartedAt) / 1000.0
        return Progress(
            title = unitTitle, phase = phase, fraction = overall, done = done, total = total,
            ok = st?.ok?.get() ?: 0, empty = st?.empty?.get() ?: 0, failed = st?.failed?.get() ?: 0,
            cached = st?.cached?.get() ?: 0, retries = st?.retries?.get() ?: 0,
            speed = speed, etaSec = eta, unitIndex = unitIndex, unitCount = unitCount,
            decodeFraction = dec, log = log.take(LOG_KEEP),
            elapsedSec = (System.currentTimeMillis() - startedAt) / 1000.0,
            frames = videoFrames,
            framesPerSec = if (dec != null && videoStartedAt > 0 && vSec > 0.5) videoFrames / vSec else 0.0,
            subtitlesFound = discoveredSegments.get(),
            stage = stage
        )
    }

    private fun partialOutput(name: String, folder: FolderRef?, error: String?): JobOutput? {
        val p = pipeline ?: return null
        val merged = withRegions(regionsAt, List(maxOf(1, regionsAt.size)) { n -> n to
            if (regionsAt.getOrNull(n) == Regions.SCREEN) cards(p, n) else if (n == 0) p.mergedResult(req.mergeMode, req.stabilize) else p.merged(p.entriesTagged("r:$n|"), req.mergeMode, req.stabilize) })
        if (merged.isEmpty() && error == null) return null
        return JobOutput(
            name = name, uri = null, entries = merged, savedIn = null, folderForSave = home ?: folder,
            failures = p.failures.toList(), partial = true, error = error
        )
    }

    /**
     * 3.0.51: the groups of lines read in this unit, each merged among its own, the first being the untagged items' (none: not
     * known): the regions of the video; 3.0.60: the same again for their dark lines; and the texts of the picture itself.
     */
    @Volatile private var regionsAt: List<Regions.Span> = emptyList()
    /** 3.0.60: where each text of the picture stands on it (its top, its right edge), by its tag. */
    private val placeOf = java.util.concurrent.ConcurrentHashMap<String, IntArray>()
    /** 3.0.60: the folder this unit's files go to, where it has one of its own ([Extraction]). */
    @Volatile private var home: FolderRef? = null

    /** 3.0.61: the lines of this unit written with a dash ([Unread]). */
    @Volatile private var dashes = 0
    /** Which group a picture is of: by its tag, the first group's having none. */
    private fun groupOf(x: OcrItem): Int = x.tag?.removePrefix("r:")?.substringBefore('|')?.toIntOrNull() ?: 0

    /** Whether the pictures Google Lens or Vision read no text in are to be told of ([Unread]). */
    private val marks = req.markUnread && req.engine.isClassicOcr
    private fun timesOf(e: Collection<SubEntry>) = e.map { Unread.Time(it.startMs, it.endMs) }

    /**
     * 3.0.61: a group's [lines], merged, and where the user chose so, a dash at the times of each of its pictures that gave no text:
     * nothing was read in it ([none]), or no Arabic word ([dropped]). [read]: those that did.
     */
    private fun dashed(lines: List<SubEntry>, read: List<Unread.Time>, none: List<OcrItem>, dropped: List<SubEntry>): List<SubEntry> {
        if (!marks) return lines
        val gone = timesOf(dropped)
        return Unread.filled(lines, none.map { Unread.Time(it.startMs, it.endMs) } + gone, read.filter { r -> gone.none { it.startMs == r.startMs && it.endMs == r.endMs } })
            .also { dashes += it.size - lines.size }
    }

    /** 3.0.60: the texts of the picture ([ScreenTexts]), group [n]: a card's, there together, as one. */
    private fun cards(p: OcrPipeline, n: Int): List<SubEntry> {
        fun at(tag: String?, e: SubEntry) = ScreenList.Read(e, placeOf[tag]?.get(0) ?: 0, placeOf[tag]?.get(1) ?: 0)
        val read = p.taggedBy("r:$n|"); val kept = read.map { it.second }.toMutableList(); dropShapes(kept)
        val texts = read.filter { (_, e) -> kept.any { it === e } }.map { (tag, e) -> at(tag, e) }
        if (!marks) return ScreenList.cards(texts)
        // 3.0.61: (a card's text that was not read keeps its place among the others)
        val none = read.filter { (_, e) -> kept.none { it === e } }.map { (tag, e) -> at(tag, SubEntry(e.startMs, e.endMs, Unread.MARK)) } +
            p.unread.filter { groupOf(it) == n }.map { at(it.tag, SubEntry(it.startMs, it.endMs, Unread.MARK)) }
        dashes += none.size
        return ScreenList.cards(texts + none)
    }

    /** 3.0.51: the lines of the regions [read] (which of [all], and its lines, merged among their own) in one subtitle; those of the picture's top with their mark. */
    private fun withRegions(all: List<Regions.Span>, read: List<Pair<Int, List<SubEntry>>>): List<SubEntry> {
        if (all.isEmpty()) return read.firstOrNull()?.second.orEmpty()
        // 3.0.61: the picture's own texts have a mark of their own: the one of the top is for the lines of a region set there
        val lines = read.sortedBy { it.first }.map { (n, e) -> Regions.Lines(e, when {
            all.getOrNull(n) == Regions.SCREEN -> if (req.textsInMiddle) Regions.MIDDLE else ""
            req.topAtTop && Regions.atTop(all, n) -> Regions.TOP
            else -> ""
        }) }
        fun of(mark: String) = lines.sumOf { if (it.mark == mark) it.entries.size else 0 }
        if (of(Regions.TOP) > 0) addLog("⬆ ${Words.lines(of(Regions.TOP))} من المنطقة العليا كُتبت بالرمز \u2066${Regions.TOP}\u2069 لتظهر في أعلى الشاشة")
        if (of(Regions.MIDDLE) > 0) addLog("🔤 ${Words.count(of(Regions.MIDDLE), "نص واحد", "نصان", "نصوص", "نصًا", "نص")} على الشاشة: كُتب الرمز \u2066${Regions.MIDDLE}\u2069 معها لتظهر في وسط الشاشة")
        return Regions.together(lines)
    }

    suspend fun run() {
        DiagLog.section("بدء مهمة")
        DiagLog.i("Job", describeRequest())
        val engine = try {
            buildEngine()
        } catch (e: OcrError.Fatal) {
            DiagLog.w("Job", "لم تبدأ: ${e.message}")
            publish(JobState.Error(e.message ?: "إعدادات غير مكتملة", emptyList()))
            return
        }
        val units: List<Source> = when (val s = req.source) {
            is Source.Multi -> s.folders.map { Source.Folder(it) }
            else -> listOf(s)
        }
        unitCount = units.size
        val outputs = ArrayList<JobOutput>()

        try { coroutineScope {
            val ticker = launch {
                var lastHealth = System.currentTimeMillis()
                while (isActive) {
                    val snap = snapshot()
                    publish(JobState.Running(snap))
                    val now = System.currentTimeMillis()
                    if (now - lastHealth >= 30_000) {
                        // every 30 s: where the job is and how much memory it uses (finds hangs and OOMs)
                        lastHealth = now
                        val rt = Runtime.getRuntime()
                        DiagLog.i(
                            "Health",
                            "${(snap.fraction * 100).toInt()}% • ${snap.done}/${snap.total} • ✓${snap.ok} ○${snap.empty} ✖${snap.failed} ↻${snap.retries}" +
                                (if (snap.decodeFraction != null) " • إطارات ${snap.frames} (${"%.1f".format(java.util.Locale.US, snap.framesPerSec)}/ث)" else "") +
                                " • ذاكرة ${(rt.totalMemory() - rt.freeMemory()) / 1048576}/${rt.maxMemory() / 1048576} MB"
                        )
                    }
                    delay(300)
                }
            }
            try {
                for ((i, unit) in units.withIndex()) {
                    unitIndex = i
                    pipeline = null
                    decodeFraction = null
                    stage = 0
                    home = null
                    try {
                        outputs.add(runUnit(unit, engine))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OcrError.Fatal) {
                        throw e
                    } catch (e: Throwable) {
                        val name = unitName(unit)
                        val why = if (generateSequence(e) { it.cause }.any { it is OutOfMemoryError }) "ذاكرة التطبيق على هذا الجوال لا تكفي لمنطقة بهذا الحجم. صغّر منطقة الترجمة إلى أسطر الحوار ثم أعد المحاولة"
                            else if (e is IllegalStateException || e is java.io.IOException) (e.message ?: describeError(e)) else describeError(e)
                        addLog("✖ $name — $why")
                        DiagLog.e("Job", "فشل «$name»", e)
                        val out = partialOutput(name, outputFolderFor(unit), why)
                            ?: JobOutput(name, null, emptyList(), null, outputFolderFor(unit), error = why)
                        outputs.add(out)
                        if (units.size == 1) {
                            ticker.cancel()
                            publish(JobState.Error(why, outputs, stackTraceOf(e)))
                            return@coroutineScope
                        }
                    }
                }
                ticker.cancel()
                val n = outputs.count { it.uri != null }
                val totalEntries = outputs.sumOf { it.entries.size }
                endLog("اكتملت", outputs)
                publish(
                    JobState.Done(
                        outputs, stopped = false, elapsedSec = (System.currentTimeMillis() - startedAt) / 1000.0,
                        summary = when {
                            outputs.any { it.imagesSaved > 0 } && outputs.all { it.entries.isEmpty() } ->
                                "تم حفظ " + Words.count(outputs.sumOf { it.imagesSaved }, "صورة ترجمة واحدة", "صورتي ترجمة", "صور ترجمة", "صورة ترجمة", "صورة ترجمة")
                            units.size > 1 -> "تم إنشاء " + Words.count(n, "ملف SRT واحد", "ملفي SRT", "ملفات SRT", "ملف SRT", "ملف SRT")
                            else -> "تم إنشاء " + Words.count(totalEntries, "مقطع ترجمة واحد", "مقطعي ترجمة", "مقاطع ترجمة", "مقطع ترجمة", "مقطع ترجمة")
                        }
                    )
                )
            } catch (e: CancellationException) {
                ticker.cancel()
                val unit = units.getOrNull(unitIndex)
                if (unit != null) partialOutput(unitName(unit), outputFolderFor(unit), null)?.let { outputs.add(it) }
                endLog("أوقفها المستخدم", outputs)
                publish(
                    JobState.Done(
                        outputs, stopped = true, elapsedSec = (System.currentTimeMillis() - startedAt) / 1000.0,
                        summary = "تم إيقاف الاستخراج"
                    )
                )
                throw e
            } catch (e: OcrError.Fatal) {
                ticker.cancel()
                val unit = units.getOrNull(unitIndex)
                if (unit != null) partialOutput(unitName(unit), outputFolderFor(unit), e.message)?.let { outputs.add(it) }
                DiagLog.e("Job", "توقفت بخطأ دائم: ${e.message}")
                endLog("توقفت بخطأ", outputs)
                publish(JobState.Error(e.message ?: "خطأ", outputs))
            }
        } } finally {
            releaseLocal()
            letters?.close(); letters = null
            (engine as? ReadsPages)?.let { runCatching { it.close() } }
        }
    }

    private fun endLog(how: String, outputs: List<JobOutput>) {
        aiUsage.summary()?.let {
            addLog("🧮 ${when (req.engine) { EngineKind.OPENROUTER -> "OpenRouter"; EngineKind.LOCAL -> "محلي"; else -> "Gemini" }}: $it")
        }
        if (crossAgreed.get() + crossDecided.get() > 0) {
            addLog("⚖ التحقق المزدوج: اتفقت القراءتان في ${Words.ofPictures(crossAgreed.get())}، وحسمت قراءة ثالثة ${Words.ofPictures(crossDecided.get())}")
        }
        val st = pipeline?.stats
        if (st != null && st.reread.get() > 0) {
            addLog("↻ أعاد النموذج إجابة فارغة في ${Words.ofPictures(st.reread.get())} فأُعيدت القراءة، وظهرت ترجمة في ${st.rereadFound.get()} منها")
        }
        if (st != null && st.secondPass.get() > 0) {
            addLog("↻ المرور الثاني: قُرئ ${st.secondPassOk.get()} من ${st.secondPass.get()} لم تُقرأ في المرور الأول")
        }
        DiagLog.i(
            "Job",
            "$how بعد ${Timestamps.human((System.currentTimeMillis() - startedAt) / 1000.0)} • " +
                "${outputs.sumOf { it.entries.size }} سطر • ✓${st?.ok?.get() ?: 0} ○${st?.empty?.get() ?: 0} ✖${st?.failed?.get() ?: 0}" +
                " • من الذاكرة ${st?.cached?.get() ?: 0} • إعادات ${st?.retries?.get() ?: 0}"
        )
        for (o in outputs) {
            o.error?.let { DiagLog.w("Job", "${o.name}: $it") }
            for ((n, err) in o.failures.take(50)) DiagLog.w("Job", "صورة فشلت: $n — $err")
        }
        DiagLog.flush()
    }

    private fun unitName(u: Source): String = when (u) {
        is Source.Image -> u.name.substringBeforeLast('.')
        is Source.Folder -> u.folder.name
        is Source.Video -> u.name.substringBeforeLast('.')
        is Source.Multi -> "multi"
    }

    private fun outputFolderFor(u: Source): FolderRef? = req.output ?: (u as? Source.Folder)?.folder

    private fun save(folder: FolderRef?, baseName: String, entries: List<SubEntry>): Pair<android.net.Uri?, String?> {
        if (folder == null) return null to null
        if (dashes > 0) addLog("○ صور لم يقرأ ${readerName()} نصها: $dashes — كُتب مكانها «${Unread.MARK}» بالتوقيت نفسه، لتكملها في المحرر")
        // 3.0.60: beside an extraction's pictures nothing is written over: a second reading of them has the engine's name
        val own = folder.docId == home?.docId
        val name = if (own) Extraction.srtName(baseName, readerName(), Saf.listChildren(context, folder).map { it.name }) else "$baseName.srt"
        val uri = Saf.writeFile(context, folder, name, Saf.SRT_MIME, Srt.bytes(entries, req.bom, req.crlf, req.rtlMode), !own && req.overwrite)
        writeVisionReport(folder, baseName)
        return uri to folder.name
    }

    /** Google Vision: what Vision read for every image of this unit, next to the SRT. */
    private val visionTraces = java.util.concurrent.ConcurrentLinkedQueue<VisionEngine.Trace>()

    /** 3.0.52: the requests Google Vision answered for this unit (its bill counts them): several lines share one. */
    @Volatile private var visionBefore = 0
    private fun visionRequests(): Int = (visionEngine?.answered?.get() ?: 0) - visionBefore

    private fun writeVisionReport(folder: FolderRef, baseName: String) {
        if (req.engine != EngineKind.VISION || visionTraces.isEmpty()) return
        addLog("📨 أُرسل إلى Google Vision ${Words.count(visionRequests(), "طلب واحد", "طلبان", "طلبات", "طلبًا", "طلب")} لقراءة ${Words.ofPictures(visionTraces.size)}")
        val text = VisionReport.build(
            baseName, true, req.lang.code, visionTraces.toList(),
            pipeline?.stats?.cached?.get() ?: 0,
            visionEngine?.modelNote() ?: VisionEngine.NEWEST,
            requests = visionRequests()
        )
        val ok = runCatching {
            Saf.writeFile(context, folder, "${baseName}_vision.txt", "text/plain", text.toByteArray(Charsets.UTF_8), true)
        }.isSuccess
        if (ok) addLog("📄 تقرير Vision بجانب الترجمة: ${baseName}_vision.txt (${Words.pictures(visionTraces.size)})")
    }

    /** 3.0.52: what the pages of the unit being read showed of its letters ([VideoLetters]). */
    private var letters: VideoLetters? = null

    private fun beginUnit(title: String, total: Int, p: OcrPipeline, engine: OcrEngine) {
        visionTraces.clear()
        visionBefore = visionEngine?.answered?.get() ?: 0
        letters?.close()
        letters = if (!byPage) null else LetterNets.video(runCatching { SeenStore(File(File(context.cacheDir, "letters").apply { mkdirs() }, "${System.nanoTime()}.bin")) }.getOrNull())
        (engine as? ReadsPages)?.letters = letters
        unitTitle = title
        unitTotal = total
        unitStartedAt = System.currentTimeMillis()
        discoveredSegments.set(0)
        regionsAt = emptyList(); placeOf.clear(); dashes = 0
        pipeline = p
    }

    /** 3.0.52: all lines are read: each is set against what its letters look like in the others, and put right where its page speaks against it. */
    private suspend fun checkLetters(p: OcrPipeline) {
        val v = letters ?: return
        try {
            if (v.size == 0) return
            phase = "مراجعة الحروف"
            val from = System.currentTimeMillis()
            // each region's letters by themselves: another font
            val of = if (regionsAt.size > 1) { n: String -> Timestamps.parseVsfPlace(n)?.middle?.toString() ?: "" } else { _: String -> "" }
            val r = withContext(Dispatchers.Default) { v.revised(groupOf = of) }
            val n = p.revise(r.associate { it.key to it.text })
            for (q in r) DiagLog.i("letters", "${q.key}: «${q.was.replace("\n", " ⏎ ")}» → «${q.text.replace("\n", " ⏎ ")}»")
            DiagLog.i("letters", "راجعت ${v.size} سطرًا في ${System.currentTimeMillis() - from} ms")
            if (n > 0) addLog("✎ صُحّحت حروف ${Words.ofLines(n)} بمقارنتها بشكلها في بقية الأسطر")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            DiagLog.e("letters", "مراجعة الحروف", e)
        } finally {
            v.close(); letters = null
        }
    }

    private suspend fun runUnit(unit: Source, engine: OcrEngine): JobOutput = when (unit) {
        is Source.Image -> runImage(unit, engine)
        is Source.Folder -> runFolder(unit.folder, engine)
        is Source.Video -> runVideo(unit, engine)
        is Source.Multi -> error("unreachable")
    }

    private suspend fun runImage(u: Source.Image, engine: OcrEngine): JobOutput {
        phase = "قراءة الصورة"
        val ts = Timestamps.parseVsfName(u.name)
        val p = newPipeline(engine, null)
        beginUnit(u.name, 1, p, engine)
        val ch = Channel<OcrItem>(1)
        var origin: SavedPicture.Origin? = null
        ch.trySend(OcrItem("image|${u.uri}", u.name, ts?.first ?: 0L, ts?.second ?: 2000L) { Saf.readBytes(context, u.uri).also { origin = SavedPicture.origin(it) } })
        ch.close()
        p.run(ch)
        letters?.close(); letters = null
        p.failures.firstOrNull()?.let { throw IllegalStateException(it.second) }
        // 3.0.52: a picture of the video's top is a line of its top here too
        val all = origin?.regions?.takeIf { it.isNotEmpty() }
        val entries = p.mergedResult(req.mergeMode, req.stabilize).let {
            if (ts == null) it else withRegions(all ?: listOfNotNull(Timestamps.parseVsfPlace(u.name)), listOf((if (all == null) 0 else origin!!.region.coerceIn(all.indices)) to it))
        }
        val base = unitName(u)
        if (ts == null) {
            // Like the Windows build this mode needs a time code for SRT — here we still show the text.
            return JobOutput(
                name = base, uri = null, entries = entries, savedIn = null, folderForSave = req.output,
                plainText = entries.joinToString("\n") { it.text }.ifEmpty { "لم يتم العثور على ترجمة عربية في الصورة." }
            )
        }
        val (uri, savedIn) = withContext(Dispatchers.IO) { save(req.output, base, entries) }
        return JobOutput(base, uri, entries, savedIn, req.output)
    }

    private suspend fun runFolder(folder: FolderRef, engine: OcrEngine): JobOutput {
        phase = "جاري فحص المجلد"
        unitTitle = folder.name
        // 3.0.60: the pictures of an extraction of the app's: read with the texts of the picture beside them, into their own folder
        val chosen = withContext(Dispatchers.IO) { Extractions.inside(context, folder) }; val from = chosen.known
        val ofTexts = chosen.lines == null; val texts = chosen.texts.takeIf { !ofTexts }; val main = chosen.lines ?: chosen.texts ?: folder
        val images = withContext(Dispatchers.IO) { Saf.listImages(context, main) }
        val more = if (texts == null) emptyList() else withContext(Dispatchers.IO) { runCatching { Saf.listImages(context, texts) }.getOrDefault(emptyList()) }
        if (images.isEmpty() && more.isEmpty()) throw IllegalStateException("لا توجد صور في المجلد: ${folder.name}")
        home = chosen.home
        var noTs = 0
        // 3.0.51: pictures of several regions of one video («حفظ الصور فقط» with more than one): each says in its name
        // where it was; the lowest is the subtitles' own, the others are read and merged each among its own. More places
        // than that are not regions (VideoSubFinder's TXTImages: every line cut to its own size): read as always
        val places = if (ofTexts) emptyList() else images.mapNotNull { Timestamps.parseVsfPlace(it.name) }.distinct().sortedByDescending { it.middle }
        val at = if (places.size in 1..Regions.MAX) places else emptyList()
        // 3.0.52: what the job that saved the pictures knew of them ([SavedPicture.Origin]), taken as each is read
        val known = java.util.concurrent.ConcurrentHashMap<String, SavedPicture.Origin>()
        val items = ArrayList<OcrItem>(images.size + more.size)
        // which of its groups each picture was read in: by its tag and its beginning
        val nameOf = HashMap<String, String>()
        val stands = HashMap<String, IntArray>()
        val groups = maxOf(1, at.size); val screen = if (ofTexts) 0 else groups
        for ((d, isText) in images.map { it to ofTexts } + more.map { it to true }) {
            val ts = Timestamps.parseVsfName(d.name)
            if (ts == null) {
                noTs++; continue
            }
            val uri = d.uri
            val n = if (isText) screen else if (at.isEmpty()) 0 else at.indexOf(Timestamps.parseVsfPlace(d.name)).coerceAtLeast(0)
            val tag = if (isText) "r:$n|${ts.first}-${ts.second}|${d.name}" else if (n > 0) "r:$n|${ts.first}-${ts.second}" else null
            if (isText) Timestamps.parseVsfBox(d.name)?.let { b -> stands[tag!!] = intArrayOf(b[1], b[0] + b[2]) } else nameOf["$n|${ts.first}"] = d.name
            items.add(OcrItem("${main.docId}/${d.name}/${d.size}", d.name, ts.first, ts.second, tag) {
                Saf.readBytes(context, uri).also { b -> SavedPicture.origin(b)?.let { known[d.name] = it } }
            })
        }
        if (items.isEmpty()) {
            throw IllegalStateException(
                "صور «${folder.name}» بلا توقيت في الاسم. يجب أن تحمل الأسماء التوقيت مثل 0_00_10_000__0_00_12_000.png (صيغة VideoSubFinder)"
            )
        }
        if (noTs > 0) addLog("○ تم تجاهل ${Words.ofPictures(noTs)} بلا توقيت في الاسم")
        val cache = if (req.resume) withContext(Dispatchers.IO) {
            FileOcrCache.open(context, "folder|${main.treeUri}|${main.docId}")
        } else null
        try {
            val p = newPipeline(engine, cache)
            beginUnit(folder.name, items.size, p, engine)
            placeOf.putAll(stands)
            regionsAt = if (ofTexts) listOf(Regions.SCREEN) else if (more.isEmpty()) at else at.ifEmpty { listOf(Regions.Span(0f, 1f)) } + Regions.SCREEN
            if (at.size > 1) addLog("🗂 صور ${at.size} مناطق من الفيديو: تُقرأ كل منطقة وتُدمج وحدها")
            if (more.isNotEmpty()) addLog("🔎 مع ${Words.ofPictures(more.size)} لنصوص الشاشة من الاستخراج نفسه")
            announceMemory(cache, p)
            phase = "قراءة الصور (${items.size})"
            val ch = Channel<OcrItem>(Channel.UNLIMITED)
            for (item in items) ch.trySend(item)
            ch.close()
            p.run(ch)
            checkLetters(p)
            phase = "دمج وحفظ"
            // those whose reading came from the resume memory were not opened: their heads say it
            if (p.stats.cached.get() > 0) withContext(Dispatchers.IO) {
                for (d in images) if (!known.containsKey(d.name) && Timestamps.parseVsfName(d.name) != null) runCatching { SavedPicture.origin(Saf.readHead(context, d.uri, SavedPicture.HEAD))?.let { known[d.name] = it } }
            }
            // 3.0.52: from here on the folder's lines go the way its video's go. 3.0.60: by the groups its video had, where the
            // pictures tell them (a folder may have those of one region only): light lines and dark ones of one place are two
            val all = if (ofTexts) null else known.values.firstOrNull { it.regions.isNotEmpty() }?.regions
            val read = HashMap<Int, MutableList<SubEntry>>(); val own = HashMap<Int, MutableList<SavedPicture.Origin>>()
            for (n in 0 until groups) if (!ofTexts) for (e in if (n == 0) p.results.toList() else p.entriesTagged("r:$n|")) {
                val o = nameOf["$n|${e.startMs}"]?.let { known[it] }
                val g = if (all == null) n else (o?.region ?: if (at.isEmpty()) 0 else Regions.nearest(all, at[n])).coerceIn(all.indices)
                read.getOrPut(g) { ArrayList() }.add(e)
            }
            // 3.0.61: the pictures nothing was read in, each of its group too
            val gaps = HashMap<Int, MutableList<OcrItem>>()
            if (!ofTexts) for (x in p.unread) { val n = groupOf(x); if (n == screen) continue
                gaps.getOrPut(if (all == null) n else (known[x.name]?.region ?: if (at.isEmpty()) 0 else Regions.nearest(all, at[n])).coerceIn(all.indices)) { ArrayList() }.add(x) }
            for (g in gaps.keys) if (marks) read.getOrPut(g) { ArrayList() }
            val ofLines = nameOf.values.toHashSet()
            for ((name, o) in known) if (name in ofLines) own.getOrPut(if (all == null) 0 else o.region.coerceIn(all.indices)) { ArrayList() }.add(o)
            val lines = read.toSortedMap().map { (g, l) ->
                val pictures = own[g].orEmpty(); val were = timesOf(l); var dropped = emptyList<SubEntry>()
                if (pictures.isNotEmpty()) {
                    runCatching { oneLineThroughPieces(l, pictures) }.onFailure { DiagLog.e("Job", "السطر عبر قطعه: " + stackTraceOf(it)) }
                    dropped = dropShapes(l, pictures.filter { it.byLetters }.map { it.startUs / 1000 }.toHashSet())
                }
                g to dashed(p.merged(l.toList(), req.mergeMode, req.stabilize), were, gaps[g].orEmpty(), dropped)
            }
            // where each group stands; the texts of the picture after them all
            val spans = (if (ofTexts) emptyList() else all ?: at).filter { it != Regions.SCREEN }
            val entries = if (ofTexts || more.isNotEmpty()) withRegions(spans.ifEmpty { listOf(Regions.Span(0f, 1f)) } + Regions.SCREEN, lines + (maxOf(1, spans.size) to cards(p, screen)))
                else withRegions(spans, lines)
            val target = home ?: req.output ?: folder; val base = if (home != null) chosen.name ?: folder.name else folder.name
            val (uri, savedIn) = withContext(Dispatchers.IO) { save(target, base, entries) }
            if (uri != null) { forgetFinished(cache, p); if (from != null) withContext(Dispatchers.IO) { Extractions.put(context, from.copy(readers = from.readers + readerName())) } }
            return JobOutput(base, uri, entries, savedIn, target, p.failures.toList(), noTs, unread = dashes, images = listOfNotNull(main.takeIf { !ofTexts }, texts.takeIf { more.isNotEmpty() }).takeIf { uri != null && chosen.home != null }.orEmpty(), imageCount = if (chosen.home != null) items.size else 0)
        } finally {
            cache?.close()
        }
    }

    /** The engine by its name alone, for a file's. */
    private fun readerName(): String = when (req.engine) {
        EngineKind.LENS -> "Google Lens"; EngineKind.VISION -> "Google Vision"; EngineKind.GEMINI -> "Gemini"; EngineKind.OPENROUTER -> "OpenRouter"
        EngineKind.LOCAL -> req.localModel?.name ?: "Local"
    }

    /** The engine as the user chose it, for the stage lines and the log. */
    private fun engineLabel(): String = when (req.engine) {
        EngineKind.LENS -> "Google Lens"
        EngineKind.VISION -> "Google Vision"
        EngineKind.GEMINI -> "Gemini (${req.geminiModel})"
        EngineKind.OPENROUTER -> "OpenRouter (${req.openRouterModel.ifBlank { OpenRouterEngine.DEFAULT_MODEL }})"
        EngineKind.LOCAL -> "محلي (${req.localModel?.name ?: "—"})"
    }

    /**
     * Video «استخراج كامل»: one real reading before the long image stage, the same way stage 2 reads,
     * so a wrong key or model, no credit or no network stops the job now and not after every image is
     * out. A line of Arabic text is drawn and read. Only what stops every reading stops the job (a
     * fatal error, or no answer 3 times); an empty or odd reading of the sample is fine.
     */
    private suspend fun checkEngine(engine: OcrEngine) {
        val name = engineLabel()
        phase = "التحقق من $name قبل البدء"
        addLog("🔌 التحقق من $name قبل استخراج الصور…")
        val img = withContext(Dispatchers.Default) { sampleLine() }
        // a model on the phone loads its files at its first reading: it gets longer than a service's answer
        val waitSec = if (req.engine == EngineKind.LOCAL) 180 else 60
        var why: String? = null
        for (attempt in 1..3) {
            why = try {
                if (withTimeoutOrNull(waitSec * 1000L) { engine.recognize(img) } != null) null else "لا رد خلال $waitSec ثانية"
            } catch (e: CancellationException) {
                throw e
            } catch (e: OcrError.Fatal) {
                throw OcrError.Fatal(cannotRead(name, e.message ?: "خطأ"))
            } catch (e: OcrError.Retryable) {
                e.message ?: "خطأ مؤقت"
            } catch (e: java.io.IOException) {
                e.message ?: describeError(e)
            } catch (e: Exception) {
                // the engine answered, only this sample image was not read: it reads
                DiagLog.w("Job", "فحص المحرك: ${e.message ?: describeError(e)}")
                null
            }
            if (why == null) break
            if (attempt < 3) delay(2000L * attempt)
        }
        why?.let { throw OcrError.Fatal(cannotRead(name, it)) }
        // the phone's model is not kept in memory while the images are extracted: it loads again for stage 2
        releaseLocal()
        addLog("✓ $name جاهز — المرحلة 1: استخراج صور الترجمة كلها، ثم المرحلة 2: قراءتها تلقائيًا")
    }

    /**
     * 3.0.15: one line through the pieces it was cut into ([LineChains]): a piece is linked to the one before when its letters
     * stayed on screen ([SavedPicture.Link]), and the reading most of its time agrees on stands for them all, in place of
     * theirs. 3.0.52: [pictures] are the scan's, or those a folder of them carries.
     */
    private fun oneLineThroughPieces(results: MutableCollection<SubEntry>, pictures: List<SavedPicture.Origin>) {
        val shown = pictures.sortedBy { it.startUs }
        if (shown.size < 2) return
        val order = shown.map { longArrayOf(it.startUs, it.endUs) }
        val at = HashMap<Long, Int>()
        for ((i, t) in order.withIndex()) at[t[0]] = i
        val read = HashMap<Long, SubEntry>()
        for (e in results) read[e.startMs] = e
        val pieces = order.mapIndexed { i, t ->
            // the picture before it, and (3.0.19) earlier ones across a short hole, whose letters stayed on screen into it
            val before = if (i > 0) shown[i].links.firstOrNull { it.startUs == order[i - 1][0] } else null
            val back = shown[i].links.mapNotNull { b -> at[b.startUs]?.let { m -> if (i - m >= 2) LineChains.Back(i - m, b.twin) else null } }
            LineChains.Piece(t[0], t[1], read[t[0] / 1000]?.text, before != null, before?.twin == true, back)
        }
        val lines = LineChains.lines(pieces)
        if (lines.isEmpty()) return
        for (l in lines) {
            DiagLog.i(
                "Video", "سطر واحد عبر ${l.to - l.from + 1} قطع ${Timestamps.srt(order[l.from][0] / 1000)} → ${Timestamps.srt(order[l.to][1] / 1000)}: " +
                    l.readings.joinToString(" | ") { "«${it.replace("\n", " ⏎ ")}»" } + " → «${l.text.replace("\n", " ⏎ ")}»"
            )
            val starts = (l.from..l.to).map { order[it][0] / 1000 }.toHashSet()
            val rest = results.filter { it.startMs !in starts }
            results.clear()
            results.addAll(rest)
            val sMs = order[l.from][0] / 1000
            results.add(SubEntry(sMs, maxOf(sMs, order[l.to][1] / 1000 - 1), l.text))
        }
        val pieceCount = lines.sumOf { it.to - it.from + 1 }
        addLog("🔗 جُمع ${Words.lines(lines.size)} من ${Words.count(pieceCount, "قطعة واحدة", "قطعتين", "قطع", "قطعة", "قطعة")}: بقيت حروف كل سطر على الشاشة بين قطعه، وقراءته هي التي اتفق عليها أغلب وقته")
    }

    /**
     * 3.0.21: the letters engine takes any outlined text in the area for a line (a logo, a credit, a phone's keys): for
     * Arabic subtitles a reading without one Arabic letter is not a subtitle; 3.0.23: nor one of a single letter — it also
     * takes a word of one shape («لا», «لم»), and a ring or a hook of the scene read as «ه» or «ا» is that; the shortest
     * subtitle word has two («لا»). [of]: the lines it found, by their beginning (null: all of [read]).
     */
    private fun dropShapes(read: MutableCollection<SubEntry>, of: Set<Long>? = null): List<SubEntry> {
        if (req.lang != SubLang.ARABIC) return emptyList()
        val out = read.filter { e -> (of == null || e.startMs in of) && e.text.count { it in '\u0621'..'\u064A' || it in '\u066E'..'\u06D3' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFC' } < 2 }
        if (out.isEmpty()) return out
        read.removeAll(out.toSet())
        DiagLog.i("Video", "🔤 حُذفت ${out.size} قراءة بلا حرفين عربيين (شعار أو اسم أو شكل من المشهد): " + out.take(8).joinToString(" | ") { it.text.replace('\n', '⏎') })
        return out
    }

    private fun cannotRead(name: String, why: String) =
        "تعذر بدء القراءة بـ $name: $why\nلم يبدأ استخراج الصور، حتى لا تُستخرج كلها ثم تتوقف القراءة. " +
            "أصلح السبب (الاتصال، المفتاح، الرصيد، النموذج) ثم أعد المحاولة، أو اختر «حفظ الصور فقط» لحفظ الصور الآن وقراءتها لاحقًا."

    /** A subtitle-like line (white Arabic text on black) for [checkEngine]. */
    private fun sampleLine(): PreparedImage {
        val w = 640
        val h = 120
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            b.eraseColor(android.graphics.Color.BLACK)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 64f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            android.graphics.Canvas(b).drawText("مرحبًا بكم", w / 2f, h / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
            val jpeg = ByteArrayOutputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
            return PreparedImage(jpeg, "image/jpeg", w, h, "فحص المحرك")
        } finally {
            b.recycle()
        }
    }

    private suspend fun runVideo(u: Source.Video, engine: OcrEngine): JobOutput {
        unitTitle = u.name
        val imagesOnly = req.videoMode == VideoMode.FRAMES_ONLY
        if (imagesOnly && req.output == null) throw IllegalStateException("اختر مجلد الحفظ لحفظ صور الترجمة")
        // «استخراج كامل»: the engine reads once before the long image stage starts
        if (!imagesOnly) checkEngine(engine)
        phase = "تحليل الفيديو"
        val base = unitName(u); val fileBase = Numbered.fit(base)
        // 3.0.61: the dialogue, the texts of the picture itself, or both
        val dialogue = req.wanted.dialogue
        val info = withContext(Dispatchers.IO) { VideoProbe.probe(context, u.uri) }
        val frameDir = File(context.cacheDir, "video-frames/${System.currentTimeMillis()}").apply { mkdirs() }
        // 3.0.60: the extraction's own folder: its subtitle, its pictures, the texts of the picture and its report. Where the film
        // was extracted before, the next number after it: nothing of an earlier one is touched
        val own = if (req.output != null) withContext(Dispatchers.IO) { runCatching { Saf.newFolder(context, req.output, fileBase) }.onFailure { DiagLog.w("Job", "تعذر إنشاء مجلد الاستخراج: $it") }.getOrNull() } else null
        home = own
        val pictures = if (own != null && dialogue) withContext(Dispatchers.IO) { runCatching { Saf.subFolder(context, own, "$fileBase${Extraction.PICTURES}") }.getOrNull() } else null
        if (imagesOnly && (if (dialogue) pictures else own) == null) throw IllegalStateException("تعذر إنشاء مجلد الصور في: ${req.output?.name}")
        var textPictures: FolderRef? = null
        val rois = listOf(u.roi.normalized()) + u.more.map { it.normalized() }
        // what is looked for: the lines of each region, 3.0.60: its dark lines, and the texts of the picture itself: each its own group
        val spans = rois.map { it.span() }; val groups = spans + (if (req.darkLines) spans else emptyList()); val screen = groups.size
        // (3.0.61: the app's reader tells an Arabic text from a foreign one or a shape: of the texts of the picture, and of what is in the area and is no line)
        val reader = screenCheck(); val sight = reader.takeIf { req.wanted.texts }
        if (!dialogue && sight == null) throw IllegalStateException("نصوص الشاشة " + (if (req.lang != SubLang.ARABIC) "للعربية فقط" else "تحتاج إلى قارئ التطبيق، وهو غير متاح على هذا الجهاز"))
        val recipe = Extractions.recipe(rois, req.darkLines, if (sight != null) req.wanted else Wanted.DIALOGUE, req.lang)
        val cache = if (req.resume && !imagesOnly) withContext(Dispatchers.IO) { FileOcrCache.open(context, "video7|${u.uri}|$recipe") } else null
        val maxCrop = if (req.engine.isClassicOcr) LensProtocol.MAX_DIMENSION else 3072
        val saved = AtomicInteger(0); val savedTexts = AtomicInteger(0); val saveErrors = AtomicInteger(0)
        var scan: VideoScanner.Result? = null
        // 3.0.14: a line's picture (start, end, its letters once needed)
        class Picture(val startUs: Long, val endUs: Long, val image: SubImage) {
            // (3.0.61: without the logos beside it and, in a high area, what else is written on the picture: their letters stay while lines change)
            val light by lazy { Regions.filled(image.light, image.width, image.fills) }
            val letters by lazy {
                val s = ClassicViews.sizeIn(image.width, image.height, minOf(image.frameW, image.frameH) * image.width / maxOf(1, image.roiW))
                ClassicViews.letters(light, image.width, image.height, tallest = s.tallest, band = s.band)?.mask
            }
        }
        class Pieces {
            // 3.0.19: the pictures a later one may still link to — those that ended less than the hole before it
            val recent = ArrayDeque<Picture>()
            // 3.0.63: ...and those of the lines that come when the film is over
            val late = ArrayDeque<Picture>()
            // 3.0.15: every picture, in the order they came — the line through them (LineChains)
            val all = java.util.Collections.synchronizedList(ArrayList<SavedPicture.Origin>())
            fun list(): List<SavedPicture.Origin> = synchronized(all) { all.toList() }
        }
        // 3.0.51: each group's pictures on their own: a line of one is never the line of another
        val pieces = List(groups.size) { Pieces() }
        // the longest hole one line may have between two of its pieces: the time the engine gives a line to come back after a flash
        val holeUs = req.bridgeMs * 1000L
        val sent = AtomicInteger(0)
        // 3.0.51: a line of Arabic is read from its frames laid over one another, enlarged before the JPEG (thin coloured
        // letters keep their colour), made beside the scan by two threads. The picture that is saved stays the line's
        // clearest frame; 3.0.52: it carries the other one with it ([SavedPicture]), so that its folder reads as its video
        val blended = req.lang == SubLang.ARABIC
        val drawing = java.util.concurrent.Executors.newFixedThreadPool(2) { r -> Thread(r, "blend").apply { isDaemon = true } }
        val drawRoom = java.util.concurrent.Semaphore(8)
        var finished = false
        try {
            val p = newPipeline(engine, cache, videoPreparer)
            beginUnit(u.name, 0, p, engine)
            regionsAt = groups + (if (sight != null) listOf(Regions.SCREEN) else emptyList())
            announceMemory(cache, p)
            decodeFraction = 0f
            videoFrames = 0
            videoStartedAt = System.currentTimeMillis()
            videoEndedAt = 0L
            DiagLog.i("Video", "${info.label} • ${info.mime} • ${info.width}x${info.height} • ${info.frameRate} fps • دوران ${info.rotation}")
            if (own != null) addLog("📁 مجلد هذا الاستخراج: ${req.output?.name}/${own.name}")
            val ch = Channel<OcrItem>(Channel.UNLIMITED)
            if (!imagesOnly) {
                stage = 1
                phase = "المرحلة 1 من 2 · استخراج الصور"
            }

            fun jpegOf(px: Pixels): ByteArray {
                val b = Bitmap.createBitmap(px.argb, px.w, px.h, Bitmap.Config.ARGB_8888)
                return try { ByteArrayOutputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() } } finally { b.recycle() }
            }

            /**
             * A picture on its way: into its folder, with all that is known of it, and to the engine. [read]: what it is best read
             * from, and [inks], how its letters are drawn there; null: [plain], the picture as it is without the logos beside it.
             */
            fun deliver(name: String, tag: String?, key: String, startMs: Long, endMs: Long, picture: Pixels, origin: SavedPicture.Origin, folder: FolderRef?, count: AtomicInteger, read: Pixels?, inks: List<IntArray>, plain: () -> Pixels) {
                val jpeg = jpegOf(picture)
                val file = if (imagesOnly) null else File(frameDir, name)
                fun keep(bytes: ByteArray) {
                    if (folder == null) return
                    if (runCatching { Saf.createFile(context, folder, name, "image/jpeg", bytes) }.isSuccess) count.incrementAndGet() else saveErrors.incrementAndGet()
                }
                var ready: java.util.concurrent.Future<*>? = null; var shown: List<IntArray> = emptyList()
                if (read != null) {
                    val cut = SubtitlePage.shown(read.w, read.h, inks); val colours = SubtitlePage.cut(inks, cut)
                    if (byPage) shown = colours
                    drawRoom.acquire()
                    ready = drawing.submit {
                        try {
                            val made = AndroidResampler.jpeg(SubtitlePage.cut(read, cut), 95, name).bytes
                            val both = SavedPicture.with(jpeg, SavedPicture.Reading(made, colours), origin)
                            // Lens and Vision read the one made to be read; an AI engine the picture, with its letters beside it
                            if (byLetters) file?.writeBytes(if (byPage) made else both)
                            keep(both)
                        } finally {
                            drawRoom.release()
                        }
                    }
                } else keep(SavedPicture.with(jpeg, null, origin))
                discoveredSegments.incrementAndGet()
                if (file != null) {
                    if (read == null || !byLetters) file.writeBytes(plain().let { q ->
                        if (q === picture && q.w <= maxCrop) jpeg else {
                            // OCR input: Lens / Vision get <= 1500 px
                            val b = Bitmap.createBitmap(q.argb, q.w, q.h, Bitmap.Config.ARGB_8888); val sc = AndroidImagePreparer.scaleToFit(b, maxCrop)
                            try { ByteArrayOutputStream().use { sc.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() } } finally { if (sc !== b) sc.recycle(); b.recycle() }
                        }
                    })
                    sent.incrementAndGet()
                    ch.trySend(OcrItem(key, name, startMs, maxOf(startMs, endMs - 1), tag, shown) { ready?.get(); file.readBytes() })
                }
            }

            fun line(startUs: Long, endUs: Long, img: SubImage, group: Int) {
                val startMs = startUs / 1000; val endMs = endUs / 1000
                val of = pieces[group]
                val name = FrameComposite.vsfFileName(startMs, endMs, img.roiX, img.roiY, img.roiW, img.roiH, img.frameW, img.frameH, "jpeg")
                // only pictures that ended soon before this one (a cut or a few lost frames, not a new line): the one before it,
                // and (3.0.19) any earlier one in that hole — a scene cut can leave a blurred piece between two that show the same letters
                val links = ArrayList<SavedPicture.Link>()
                // (3.0.61: a line away from the subtitles' rows is a piece of none of them, though their letters are on its picture)
                val recent = if (img.late) of.late else of.recent
                if (!img.away) runCatching {
                    val now = Picture(startUs, endUs, img)
                    for (prev in recent.reversed()) {
                        if (startUs - prev.endUs > holeUs) break
                        if (prev.image.width != img.width || prev.image.height != img.height) continue
                        if (!ClassicViews.stillOnScreen(prev.light, prev.letters, now.light, now.letters, img.width, img.height)) continue
                        links.add(SavedPicture.Link(prev.startUs, ClassicViews.sameLetters(prev.light, prev.letters, now.light, now.letters, img.width, img.height)))
                    }
                    recent.addLast(now)
                    while (recent.size > 1 && startUs - recent.first().endUs > holeUs) recent.removeFirst()
                }
                // 3.0.52: what the steps after the reading need of it, kept, and saved with its picture: a folder is read as its video is
                val origin = SavedPicture.Origin(true, group, regionsAt, startUs, endUs, links, img.keep, img.fills)
                of.all.add(origin)
                val picture = Pixels(img.argb, img.width, img.height); val tag = if (group > 0) "r:$group|$startMs-$endMs" else null
                deliver(name, tag, tag ?: "$startMs-$endMs", startMs, endMs, picture, origin, pictures, saved,
                    if (blended) Pixels(img.read ?: img.argb, img.width, img.height) else null, img.inks) { if (img.keep == null && img.fills.isEmpty()) picture else Pixels(img.plain, img.width, img.height) }
                val where = (if (rois.size > 1) "المنطقة ${group % rois.size + 1}" else "") + (if (group >= rois.size) (if (rois.size > 1) "، سطر داكن" else "سطر داكن") else "")
                addLog("🖼 ${Timestamps.srt(startMs)} → ${Timestamps.srt(endMs)}" + (if (where.isEmpty()) "" else "  ($where)"))
            }

            // 3.0.60: a text of the picture itself: its own part of it is saved, in a folder beside the lines'
            fun screenText(t: ScreenText) {
                val startMs = t.startUs / 1000; val endMs = t.endUs / 1000
                val name = FrameComposite.vsfFileName(startMs, endMs, t.x, t.y, t.picture.w, t.picture.h, t.frameW, t.frameH, "jpeg")
                if (own != null && textPictures == null) textPictures = runCatching { Saf.subFolder(context, own, "$fileBase${Extraction.TEXTS}") }.getOrNull()
                val tag = "r:$screen|$startMs-$endMs|$name"; placeOf[tag] = intArrayOf(t.y, t.x + t.picture.w)
                deliver(name, tag, tag, startMs, endMs, t.picture, SavedPicture.Origin(true, screen, regionsAt, t.startUs, t.endUs), textPictures, savedTexts,
                    if (blended) t.read else null, t.inks) { t.picture }
                addLog("🖼 ${Timestamps.srt(startMs)} → ${Timestamps.srt(endMs)}  (نص على الشاشة)")
            }

            coroutineScope {
                // stage 2 (reading) starts only when stage 1 has put out every image
                val jobScope = this
                var ocr: Job? = null
                try {
                    withContext(Dispatchers.Default) {
                        val r = VideoScanner(
                            context, u.uri, info, rois, req.bridgeMs, req.processing,
                            onLog = { line -> addLog(line) },
                            onProgress = { f, frames, subs ->
                                decodeFraction = f
                                videoFrames = frames
                                phase = (if (imagesOnly) "تحليل الفيديو" else "المرحلة 1 من 2 · استخراج الصور") +
                                    (if (f >= 1f && sight != null) " · فحص نصوص الشاشة" else " ${(f * 100).toInt()}%") + " • $frames إطار" + (if (dialogue) " • $subs ترجمة" else "")
                            },
                            onLine = ::line,
                            dark = req.darkLines,
                            blend = blended,
                            dialogue = dialogue,
                            texts = sight != null,
                            reader = reader,
                            onText = ::screenText,
                            colours = colourLook(),
                            onLook = { f -> phase = (if (imagesOnly) "" else "المرحلة 1 من 2 · ") + "ألوان الترجمة ${(f * 100).toInt()}%" }
                        ).run(isActive = { isActive })
                        scan = r
                        drawing.shutdown(); runCatching { drawing.awaitTermination(2, java.util.concurrent.TimeUnit.MINUTES) }
                        for (q in pieces) { q.recent.clear(); q.late.clear() }
                        videoEndedAt = System.currentTimeMillis()
                        val found = listOfNotNull(
                            if (dialogue) Words.count(r.lines, "ترجمة واحدة", "ترجمتان", "ترجمات", "ترجمة", "ترجمة") else null,
                            if (r.texts > 0) "${Words.count(r.texts, "نص واحد", "نصان", "نصوص", "نصًا", "نص")} على الشاشة" else if (!dialogue) "لا نصوص على الشاشة" else null
                        )
                        addLog("🎬 تم تحليل ${Words.count(r.frames, "إطار واحد", "إطارين", "إطارات", "إطارًا", "إطار")} — " + found.joinToString("، و"))
                        // from here on its pictures can be read again, by any engine, without another scan
                        if (isActive && own != null && saved.get() + savedTexts.get() > 0) withContext(Dispatchers.IO) {
                            Extractions.put(context, Extraction(
                                Extractions.film(context, u.uri, u.name, info.durationUs), base, recipe, own.serialize(), pictures?.serialize(), textPictures?.serialize(),
                                saved.get(), savedTexts.get(), emptyList(), System.currentTimeMillis()))
                        }
                        if (!imagesOnly && isActive) {
                            // stage 2: every image is out; now the chosen engine reads them
                            decodeFraction = 1f
                            stage = 2
                            unitStartedAt = System.currentTimeMillis() // reading speed and time left count from here
                            phase = "المرحلة 2 من 2 · قراءة النصوص بـ ${engineLabel()}"
                            addLog("📖 اكتملت الصور (${Words.pictures(sent.get())}) — تبدأ قراءة النصوص بـ ${engineLabel()}")
                            ocr = jobScope.launch { p.run(ch) }
                        }
                    }
                } finally {
                    ch.close()
                }
                decodeFraction = 1f
                ocr?.let {
                    phase = "المرحلة 2 من 2 · قراءة النصوص بـ ${engineLabel()}"
                    it.join()
                    checkLetters(p)
                }
            }
            val r = scan
            val all = saved.get() + savedTexts.get()
            val where = own?.let { "${req.output?.name}/${it.name}" }
            // what was looked for and what was found, beside the pictures
            if (own != null && r != null) withContext(Dispatchers.IO) {
                val text = buildString {
                    append(u.name).append('\n').append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())).append('\n')
                    append(info.label).append(" • ").append(info.width).append('×').append(info.height).append('\n')
                    append(describeRequest()).append('\n').append(r.report)
                    append("== صور الأسطر: ").append(saved.get()).append(" • صور نصوص الشاشة: ").append(savedTexts.get()).append('\n')
                }
                runCatching { Saf.writeFile(context, own, "${fileBase}_report.txt", "text/plain", text.toByteArray(Charsets.UTF_8), true) }
            }
            if (imagesOnly) {
                finished = all > 0
                val folder = pictures ?: textPictures ?: return JobOutput(base, null, emptyList(), null, req.output, info = NO_TEXTS)
                return JobOutput(
                    folder.name, null, emptyList(), where, own,
                    info = "تم حفظ ${Words.count(all, "صورة ترجمة واحدة", "صورتي ترجمة", "صور ترجمة", "صورة ترجمة", "صورة ترجمة")} في: $where" +
                        (if (savedTexts.get() > 0 && dialogue) "\nمنها ${Words.count(savedTexts.get(), "صورة واحدة", "صورتان", "صور", "صورة", "صورة")} لنصوص الشاشة" else "") +
                        (if (saveErrors.get() > 0) "\nتعذر حفظ ${Words.ofPictures(saveErrors.get())}" else "") +
                        "\nلاستخراج النص لاحقًا: اختر «مجلد صور» وحدد مجلد الصور داخله.",
                    imagesSaved = all, savedImages = folder
                )
            }
            if (!dialogue && all == 0) return JobOutput(base, null, emptyList(), null, req.output, info = NO_TEXTS)
            phase = "دمج وحفظ"
            val read = (if (dialogue) groups.indices.toList() else emptyList()).map { n ->
                val lines: MutableCollection<SubEntry> = if (n == 0) p.results else p.entriesTagged("r:$n|").toMutableList<SubEntry>()
                val were = timesOf(lines)
                runCatching { oneLineThroughPieces(lines, pieces[n].list()) }.onFailure { DiagLog.e("Video", "السطر عبر قطعه (المجموعة ${n + 1}): " + stackTraceOf(it)) }
                // what the engine found that is no line ([dropShapes])
                val dropped = dropShapes(lines)
                n to dashed(p.merged(lines.toList(), req.mergeMode, req.stabilize), were, p.unread.filter { groupOf(it) == n }, dropped)
            } + (if (sight != null) listOf(screen to cards(p, screen)) else emptyList())
            val entries = withRegions(regionsAt, read)
            if (read.size > 1) addLog("🗂 " + read.joinToString("، ") { (n, l) ->
                (if (n == screen) "نصوص الشاشة" else (if (rois.size > 1) "المنطقة ${n % rois.size + 1}" else "الترجمة") + (if (n >= rois.size) " (الداكنة)" else "")) + ": ${Words.lines(l.size)}"
            })
            // 3.0.61: the texts by themselves are in a file named for them: the dialogue's is another
            val (uri, savedIn) = withContext(Dispatchers.IO) { save(own ?: req.output, if (dialogue) fileBase else "$fileBase${Extraction.TEXTS}", entries) }
            if (uri != null) {
                forgetFinished(cache, p); finished = true
                if (own != null) withContext(Dispatchers.IO) { Extractions.of(context, own)?.let { Extractions.put(context, it.copy(readers = it.readers + readerName())) } }
            }
            // 3.0.13: «حذف صور الترجمة بعد حفظ ملف SRT» — only once the file is saved and every image
            // was read; an image that could not be read keeps them all, to read again («مجلد صور»)
            val folders = listOfNotNull(pictures, textPictures)
            var info2 = where?.let { "الملف وصور الترجمة في: \u2068$it\u2069 (${Words.pictures(all)})" }
            if (req.deleteImagesAfter && folders.isNotEmpty() && where != null && uri != null) {
                // (3.0.61: a line with a dash is written by its picture)
                val failed = maxOf(p.failures.size, dashes)
                val note = when {
                    failed > 0 -> "لم تُحذف صور الترجمة: ${Words.pictures(failed)} بلا قراءة، فبقيت كلها لإعادة قراءتها في: $where"
                    withContext(Dispatchers.IO) { folders.all { Saf.deleteFolder(context, it) }.also { if (it) Extractions.withoutPictures(context, folders[0]) } } ->
                        "حُذفت صور الترجمة (${Words.pictures(all)}) بعد حفظ ملف SRT"
                    else -> "تعذر حذف صور الترجمة من: $where"
                }
                info2 = note
                addLog("🗑 $note")
                DiagLog.i("Video", note)
            }
            val gone = info2?.startsWith("حُذفت") == true
            return JobOutput(
                base, uri, entries, savedIn?.let { where ?: it }, own ?: req.output, p.failures.toList(),
                unread = dashes,
                info = info2,
                images = if (gone || uri == null) emptyList() else folders,
                imageCount = all,
                imagesDeleted = gone
            )
        } catch (e: OcrError.Fatal) {
            // stage 2 stopped (key, credit, model): every image of stage 1 is saved — say where
            val where = own?.let { "${req.output?.name}/${it.name}" }
            if (stage == 2 && where != null && saved.get() + savedTexts.get() > 0) {
                throw OcrError.Fatal(
                    (e.message ?: "توقفت القراءة") + "\nصور الترجمة كلها محفوظة (${Words.pictures(saved.get() + savedTexts.get())}) في: $where" +
                        "\nلإكمال القراءة لاحقًا: اختر «مجلد صور» وحدد مجلد الصور داخله."
                )
            }
            throw e
        } finally {
            cache?.close()
            // a job that is stopped still puts out the few pictures it has in hand
            drawing.shutdown(); runCatching { drawing.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS) }; drawing.shutdownNow()
            frameDir.deleteRecursively()
            // a folder nothing was put in is not left behind
            if (!finished && own != null && saved.get() + savedTexts.get() == 0) { runCatching { if (pictures == null || Saf.listChildren(context, pictures).isEmpty()) Saf.deleteFolder(context, own) }; home = null }
        }
    }

    /** 3.0.60: what tells which texts of the picture are Arabic; null, and said so, where the app's reader is not there. */
    private suspend fun screenCheck(): ScreenCheck? = withContext(Dispatchers.IO) {
        LetterNets.load { name -> runCatching { context.assets.open("nets/$name").use { it.readBytes() } }.getOrNull() }
        val check = if (req.lang == SubLang.ARABIC) LetterNets.check else null
        if (check == null && req.wanted.texts) addLog("🔎 نصوص الشاشة: " + (if (req.lang != SubLang.ARABIC) "للعربية فقط" else "تحتاج إلى قارئ التطبيق، وهو " + (if (LetterNets.slow) "بطيء على هذا الجهاز" else "غير متاح على هذا الجهاز")) + "، فلن يُبحث عنها")
        check?.let { ScreenCheck(it, LetterNets.eyes) }
    }

    /** 3.0.63: what tells the colours a film's subtitles are drawn in; null where the networks are not there ([screenCheck] has loaded them). */
    private fun colourLook(): ((Int, Int) -> com.abdulrahman.hardsubocr.core.ColourLook)? {
        val eyes = if (req.lang == SubLang.ARABIC) LetterNets.eyes else null; val check = LetterNets.check
        return if (eyes == null || check == null) null else { w, h -> com.abdulrahman.hardsubocr.core.ColourLook(eyes, check, w, h) }
    }

    private companion object {
        const val NO_TEXTS = "لا نص عربيًا على الشاشة في هذا الفيديو غير أسطر الحوار."
    }
}
