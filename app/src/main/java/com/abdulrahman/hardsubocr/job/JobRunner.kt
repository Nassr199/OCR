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
import com.abdulrahman.hardsubocr.video.VideoEngine
import com.abdulrahman.hardsubocr.core.Arbiter
import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.LineChains
import com.abdulrahman.hardsubocr.core.FrameComposite
import com.abdulrahman.hardsubocr.data.VideoMode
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
    private val imagePreparer by lazy { AndroidImagePreparer(enhance = req.enhance, cropBand = true, own = byPage, letters = aiLetters, eyes = if (aiLetters) eyes() else null) }
    private val videoPreparer by lazy { AndroidImagePreparer(enhance = req.enhance, cropBand = false, own = byPage, letters = aiLetters, eyes = if (aiLetters) eyes() else null) }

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
            EngineKind.VISION -> append(if (req.visionDocument) " • DOCUMENT_TEXT_DETECTION" else " • TEXT_DETECTION")
                .append(" • نموذج ").append(req.visionModel.ifEmpty { "builtin/stable" })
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
            append('\n').append("الفيديو: ").append(req.videoEngine).append(" • ").append(req.videoMode)
                .append(" • كل ").append(req.analyzeEvery).append(" إطار • Vulkan ").append(req.gpu).append(" • Rust ").append(req.rust)
                .append(" • ").append(req.scan)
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
            document = req.visionDocument,
            model = req.visionModel,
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
            (if (!req.engine.isClassicOcr && byLetters) "|letters" else "")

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
        // stopped before the engines were matched: keep 2.1's lines read so far
        p.promoteTagged("b:")
        val merged = withRegions(regionsAt, List(maxOf(1, regionsAt.size)) { n -> n to if (n == 0) p.mergedResult(req.mergeMode, req.stabilize) else p.merged(p.entriesTagged("r:$n|"), req.mergeMode, req.stabilize) })
        if (merged.isEmpty() && error == null) return null
        return JobOutput(
            name = name, uri = null, entries = merged, savedIn = null, folderForSave = folder,
            failures = p.failures.toList(), partial = true, error = error
        )
    }

    /** 3.0.51: the regions read in this unit, the first being the untagged items' own (none: not known). */
    @Volatile private var regionsAt: List<Regions.Span> = emptyList()

    /** 3.0.51: the lines of the regions [read] (which of [all], and its lines, merged among their own) in one subtitle; those of the picture's top with their mark. */
    private fun withRegions(all: List<Regions.Span>, read: List<Pair<Int, List<SubEntry>>>): List<SubEntry> {
        if (all.isEmpty()) return read.firstOrNull()?.second.orEmpty()
        val lines = read.sortedBy { it.first }.map { (n, e) -> Regions.Lines(e, req.topAtTop && Regions.atTop(all, n)) }
        val top = lines.sumOf { if (it.top) it.entries.size else 0 }
        if (top > 0) addLog("⬆ أسطر المنطقة العليا ($top) كُتبت بالرمز \u2066${Regions.TOP}\u2069 لتظهر في أعلى الشاشة")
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
                    try {
                        outputs.add(runUnit(unit, engine))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OcrError.Fatal) {
                        throw e
                    } catch (e: Throwable) {
                        val name = unitName(unit)
                        val why = if (e is IllegalStateException || e is java.io.IOException) (e.message ?: describeError(e)) else describeError(e)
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
        val name = "$baseName.srt"
        val uri = Saf.writeFile(context, folder, name, Saf.SRT_MIME, Srt.bytes(entries, req.bom, req.crlf, req.rtlMode), req.overwrite)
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
            baseName, req.visionDocument, req.lang.code, visionTraces.toList(),
            pipeline?.stats?.cached?.get() ?: 0,
            visionEngine?.modelNote() ?: req.visionModel.ifEmpty { "builtin/stable" },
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
        regionsAt = emptyList()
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
        val images = withContext(Dispatchers.IO) { Saf.listImages(context, folder) }
        if (images.isEmpty()) throw IllegalStateException("لا توجد صور في المجلد: ${folder.name}")
        var noTs = 0
        // 3.0.51: pictures of several regions of one video («حفظ الصور فقط» with more than one): each says in its name
        // where it was; the lowest is the subtitles' own, the others are read and merged each among its own. More places
        // than that are not regions (VideoSubFinder's TXTImages: every line cut to its own size): read as always
        val places = images.mapNotNull { Timestamps.parseVsfPlace(it.name) }.distinct().sortedByDescending { it.middle }
        val at = if (places.size in 1..Regions.MAX) places else emptyList()
        // 3.0.52: what the job that saved the pictures knew of them ([SavedPicture.Origin]), taken as each is read
        val known = java.util.concurrent.ConcurrentHashMap<String, SavedPicture.Origin>()
        val items = ArrayList<OcrItem>(images.size)
        for (d in images) {
            val ts = Timestamps.parseVsfName(d.name)
            if (ts == null) {
                noTs++; continue
            }
            val uri = d.uri
            val region = if (at.isEmpty()) 0 else at.indexOf(Timestamps.parseVsfPlace(d.name)).coerceAtLeast(0)
            val tag = if (region > 0) "r:$region|${ts.first}-${ts.second}" else null
            items.add(OcrItem("${folder.docId}/${d.name}/${d.size}", d.name, ts.first, ts.second, tag) {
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
            FileOcrCache.open(context, "folder|${folder.treeUri}|${folder.docId}")
        } else null
        try {
            val p = newPipeline(engine, cache)
            beginUnit(folder.name, items.size, p, engine)
            regionsAt = at
            if (at.size > 1) addLog("🗂 صور ${at.size} مناطق من الفيديو: تُقرأ كل منطقة وتُدمج وحدها")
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
            // 3.0.52: from here on the folder's lines go the way its video's go
            val regionOf = images.associate { d -> d.name to if (at.isEmpty()) 0 else at.indexOf(Timestamps.parseVsfPlace(d.name)).coerceAtLeast(0) }
            val read = List(maxOf(1, at.size)) { n ->
                val own = known.filterKeys { regionOf[it] == n }.values.toList()
                val lines: MutableCollection<SubEntry> = if (n == 0) p.results else p.entriesTagged("r:$n|").toMutableList<SubEntry>()
                if (own.isNotEmpty()) {
                    runCatching { oneLineThroughPieces(p, lines, emptyList(), VideoEngine.LETTERS, own) }.onFailure { DiagLog.e("Job", "السطر عبر قطعه: " + stackTraceOf(it)) }
                    dropShapes(lines, own.filter { it.byLetters }.map { it.startUs / 1000 }.toHashSet())
                }
                own.firstOrNull { it.regions.isNotEmpty() } to p.merged(lines.toList(), req.mergeMode, req.stabilize)
            }
            // the video's own regions, where a picture tells them: a folder may have the pictures of one of them only
            val all = read.firstNotNullOfOrNull { it.first }?.regions
            val entries = if (all == null) withRegions(at, read.mapIndexed { n, (_, e) -> n to e })
                else withRegions(all, read.mapIndexed { n, (o, e) -> (o?.region ?: if (at.isEmpty()) 0 else Regions.nearest(all, at[n])).coerceIn(all.indices) to e })
            val target = req.output ?: folder
            val (uri, savedIn) = withContext(Dispatchers.IO) { save(target, folder.name, entries) }
            if (uri != null) forgetFinished(cache, p)
            return JobOutput(folder.name, uri, entries, savedIn, target, p.failures.toList(), noTs)
        } finally {
            cache?.close()
        }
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
     * 3.0.15: one line through the pieces the detector cut it into ([LineChains]), for every engine. A piece
     * is linked to the one before when its letters stayed on screen ([SavedPicture.Link]) or the detector proved its
     * text never left. With ENSEMBLE / 2.1 the agreed reading goes to each piece and the joins of [Arbiter]
     * make them one line; with the other engines the line replaces its pieces here. 3.0.52: [pictures] are the scan's, or
     * those a folder of them carries.
     */
    private fun oneLineThroughPieces(p: OcrPipeline, results: MutableCollection<SubEntry>, base: List<LongArray>, engine: VideoEngine, pictures: List<SavedPicture.Origin>) {
        val shown = pictures.sortedBy { it.startUs }
        if (shown.size < 2) return
        val order = shown.map { longArrayOf(it.startUs, it.endUs) }
        val at = HashMap<Long, Int>()
        for ((i, t) in order.withIndex()) at[t[0]] = i
        val baseAt = HashMap<Long, Int>()
        for ((n, b) in base.withIndex()) baseAt[b[0]] = n
        val tagged = engine == VideoEngine.ENSEMBLE
        val read = HashMap<Long, SubEntry>()
        if (!tagged) for (e in results) read[e.startMs] = e
        fun textOf(t: LongArray): String? =
            if (tagged) baseAt[t[0]]?.let { p.tagged["b:$it"] } else read[t[0] / 1000]?.text
        val pieces = order.mapIndexed { i, t ->
            val proven = baseAt[t[0]]?.let { base[it].getOrNull(2) == 1L } == true
            // the picture before it, and (3.0.19) earlier ones across a short hole, whose letters stayed on screen into it
            val before = if (i > 0) shown[i].links.firstOrNull { it.startUs == order[i - 1][0] } else null
            val back = shown[i].links.mapNotNull { b -> at[b.startUs]?.let { m -> if (i - m >= 2) LineChains.Back(i - m, b.twin) else null } }
            LineChains.Piece(t[0], t[1], textOf(t), i > 0 && (before != null || proven), before?.twin == true, back)
        }
        val lines = LineChains.lines(pieces)
        if (lines.isEmpty()) return
        for (l in lines) {
            DiagLog.i(
                "Video", "سطر واحد عبر ${l.to - l.from + 1} قطع ${Timestamps.srt(order[l.from][0] / 1000)} → ${Timestamps.srt(order[l.to][1] / 1000)}: " +
                    l.readings.joinToString(" | ") { "«${it.replace("\n", " ⏎ ")}»" } + " → «${l.text.replace("\n", " ⏎ ")}»"
            )
            if (tagged) {
                for (i in l.from..l.to) {
                    val n = baseAt[order[i][0]] ?: continue
                    p.tagged["b:$n"] = l.text
                    if (i > l.from) base[n].let { if (it.size >= 3) it[2] = 1L }
                }
            } else {
                val starts = (l.from..l.to).map { order[it][0] / 1000 }.toHashSet()
                val rest = results.filter { it.startMs !in starts }
                results.clear()
                results.addAll(rest)
                val sMs = order[l.from][0] / 1000
                results.add(SubEntry(sMs, maxOf(sMs, order[l.to][1] / 1000 - 1), l.text))
                // 2.1 alone joins again below by the same proof: its pieces carry it
                if (engine == VideoEngine.V21) for (i in l.from + 1..l.to) baseAt[order[i][0]]?.let { n -> base[n].let { if (it.size >= 3) it[2] = 1L } }
            }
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
    private fun dropShapes(read: MutableCollection<SubEntry>, of: Set<Long>? = null) {
        if (req.lang != SubLang.ARABIC) return
        val out = read.filter { e -> (of == null || e.startMs in of) && e.text.count { it in '\u0621'..'\u064A' || it in '\u066E'..'\u06D3' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFC' } < 2 }
        if (out.isEmpty()) return
        read.removeAll(out.toSet())
        DiagLog.i("Video", "🔤 حُذفت ${out.size} قراءة بلا حرفين عربيين (شعار أو اسم أو شكل من المشهد): " + out.take(8).joinToString(" | ") { it.text.replace('\n', '⏎') })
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
        // «استخراج كامل»: the engine reads once before the long image stage starts
        if (!imagesOnly) checkEngine(engine)
        phase = "تحليل الفيديو"
        val base = unitName(u)
        val info = withContext(Dispatchers.IO) { VideoProbe.probe(context, u.uri) }
        val frameDir = File(context.cacheDir, "video-frames/${System.currentTimeMillis()}").apply { mkdirs() }
        // Images are saved first, VideoSubFinder style: <name>_RGBImages (+ <name>_TXTImages).
        val rgbFolder = if (req.output != null) withContext(Dispatchers.IO) {
            runCatching { Saf.freshSubFolder(context, req.output, "${base}_RGBImages") }.getOrNull()
        } else null
        val txtFolder = if (req.output != null && req.saveClean) withContext(Dispatchers.IO) {
            runCatching { Saf.freshSubFolder(context, req.output, "${base}_TXTImages") }.getOrNull()
        } else null
        if (imagesOnly && rgbFolder == null) throw IllegalStateException("اختر مجلد الحفظ لحفظ صور الترجمة")
        val roi = u.roi.normalized()
        // 3.0.51: further regions, each on its own (its pieces, its reading, its merging): the letters engine's only
        val more = if (req.videoEngine == VideoEngine.LETTERS) u.more.map { it.normalized() } else emptyList()
        val sourceId = "video6|${u.uri}|${roi}${more.joinToString("") { "+$it" }}|${req.scan}|${req.analyzeEvery}|${req.videoEngine}"
        val cache = if (req.resume && !imagesOnly) withContext(Dispatchers.IO) { FileOcrCache.open(context, sourceId) } else null
        val maxCrop = if (req.engine.isClassicOcr) LensProtocol.MAX_DIMENSION else 3072
        val saved = AtomicInteger(0)
        val saveErrors = AtomicInteger(0)
        var scan: VideoScanner.Result? = null
        var evidenceReport = ""
        // evidence images (ENSEMBLE): kept until the arbiter has decided which become lines
        class AltImg(val file: File, val roiX: Int, val roiY: Int, val roiW: Int, val roiH: Int, val frameW: Int, val frameH: Int)
        val altImgs = java.util.concurrent.ConcurrentHashMap<String, AltImg>()
        // 3.0.14: a subtitle image (start, end, its letters once needed)
        class Picture(val startUs: Long, val endUs: Long, val image: SubImage) {
            val letters by lazy { ClassicViews.letters(image.argb, image.width, image.height)?.mask }
        }
        class Pieces {
            // 3.0.19: the pictures a later piece may still link to — those that ended less than the hole before it
            val recent = ArrayDeque<Picture>()
            // 3.0.15: every subtitle piece, in the order they came — the line through them (LineChains)
            val all = java.util.Collections.synchronizedList(ArrayList<SavedPicture.Origin>())
            fun list(): List<SavedPicture.Origin> = synchronized(all) { all.toList() }
        }
        // 3.0.51: each region's pieces on their own: a line of one is never the line of another
        val regions = List(1 + more.size) { Pieces() }
        // the longest hole one line may have between two of its pieces: the detector's own bridge (the
        // time it gives a line to come back after a flash), longer when only every n-th frame is looked at
        val holeUs = req.scan.bridgeMs * 1000L * req.analyzeEvery.coerceAtLeast(1)
        val sent = AtomicInteger(0)
        // 3.0.51: a line of Arabic is read from its frames laid over one another, enlarged before the JPEG (thin coloured
        // letters keep their colour), made beside the scan by two threads. The picture that is saved stays the line's
        // clearest frame; 3.0.52: it carries the other one with it ([SavedPicture]), so that its folder reads as its video
        val blended = req.lang == SubLang.ARABIC && req.videoEngine == VideoEngine.LETTERS
        val drawing = if (blended) java.util.concurrent.Executors.newFixedThreadPool(2) { r -> Thread(r, "blend").apply { isDaemon = true } } else null
        val drawRoom = java.util.concurrent.Semaphore(8)
        var scanner: VideoScanner? = null
        try {
            val p = newPipeline(engine, cache, videoPreparer)
            beginUnit(u.name, 0, p, engine)
            regionsAt = (listOf(roi) + more).map { it.span() }
            announceMemory(cache, p)
            decodeFraction = 0f
            videoFrames = 0
            videoStartedAt = System.currentTimeMillis()
            videoEndedAt = 0L
            DiagLog.i("Video", "${info.label} • ${info.mime} • ${info.width}x${info.height} • ${info.frameRate} fps • دوران ${info.rotation}")
            val ch = Channel<OcrItem>(Channel.UNLIMITED)
            if (!imagesOnly) {
                stage = 1
                phase = "المرحلة 1 من 2 · استخراج الصور"
            }
            coroutineScope {
                // stage 2 (reading) starts only when stage 1 has put out every image
                val jobScope = this
                var ocr: Job? = null
                try {
                    withContext(Dispatchers.Default) {
                        val sc = VideoScanner(
                            context, u.uri, info, roi, req.scan, req.analyzeEvery, req.saveClean, req.videoEngine, req.gpu,
                            useRust = req.rust,
                            readText = !imagesOnly,
                            onLog = { line -> addLog(line) },
                            onProgress = { f, frames, subs ->
                                decodeFraction = f
                                videoFrames = frames
                                phase = (if (imagesOnly) "تحليل الفيديو" else "المرحلة 1 من 2 · استخراج الصور") +
                                    " ${(f * 100).toInt()}% • $frames إطار • $subs ترجمة"
                            },
                            onSegment = { segStartUs, segEndUs, img, tag ->
                                val startMs = segStartUs / 1000
                                val endMs = segEndUs / 1000
                                // "a:…" = another engine's subtitle, read only as evidence (not saved as is)
                                val isAlt = tag?.startsWith("a:") == true
                                // 3.0.51: "r:<n>" = a further region of the picture
                                val region = if (tag?.startsWith("r:") == true) tag.substring(2).toInt() else 0
                                val of = regions[region]
                                val name = FrameComposite.vsfFileName(
                                    startMs, endMs, img.roiX, img.roiY, img.roiW, img.roiH, img.frameW, img.frameH, "jpeg"
                                )
                                val bmp = Bitmap.createBitmap(img.argb, img.width, img.height, Bitmap.Config.ARGB_8888)
                                val jpeg = try {
                                    ByteArrayOutputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() }
                                } finally {
                                    bmp.recycle()
                                }
                                val fileName = if (isAlt) "دليل_" + tag!!.substring(2).replace(':', '_') + "_" + name else name
                                val file = if (imagesOnly) null else File(frameDir, fileName)
                                // only pieces that ended soon before this one (a cut or a few lost frames, not a new line):
                                // the one before it, and (3.0.19) any earlier one in that hole — a scene cut can leave a
                                // blurred piece between two pieces that show the same letters
                                val links = ArrayList<SavedPicture.Link>()
                                if (!isAlt && req.videoEngine != VideoEngine.GLYPHS) runCatching {
                                    val now = Picture(segStartUs, segEndUs, img)
                                    for (prev in of.recent.reversed()) {
                                        if (segStartUs - prev.endUs > holeUs) break
                                        if (prev.image.width != img.width || prev.image.height != img.height) continue
                                        if (!ClassicViews.stillOnScreen(prev.image.argb, prev.letters, img.argb, now.letters, img.width, img.height)) continue
                                        links.add(SavedPicture.Link(prev.startUs, ClassicViews.sameLetters(prev.image.argb, prev.letters, img.argb, now.letters, img.width, img.height)))
                                    }
                                    of.recent.addLast(now)
                                    while (of.recent.size > 1 && segStartUs - of.recent.first().endUs > holeUs) of.recent.removeFirst()
                                }
                                // 3.0.52: what the steps after the reading need of it, kept, and saved with its picture: a folder is read as its video is
                                val origin = SavedPicture.Origin(req.videoEngine == VideoEngine.LETTERS, region, regionsAt, segStartUs, segEndUs, links, img.keep)
                                if (!isAlt) of.all.add(origin)
                                fun keep(bytes: ByteArray) {
                                    if (rgbFolder == null || isAlt) return
                                    if (runCatching { Saf.createFile(context, rgbFolder, name, "image/jpeg", bytes) }.isSuccess) saved.incrementAndGet()
                                    else saveErrors.incrementAndGet()
                                }
                                var ready: java.util.concurrent.Future<*>? = null
                                var inks: List<IntArray> = emptyList()
                                if (drawing != null) {
                                    val cut = SubtitlePage.shown(img.width, img.height, img.inks)
                                    val colours = SubtitlePage.cut(img.inks, cut)
                                    val px = Pixels(img.read ?: img.argb, img.width, img.height)
                                    if (byPage) inks = colours
                                    drawRoom.acquire()
                                    ready = drawing.submit {
                                        try {
                                            val made = AndroidResampler.jpeg(SubtitlePage.cut(px, cut), 95, fileName).bytes
                                            val both = SavedPicture.with(jpeg, SavedPicture.Reading(made, colours), origin)
                                            // Lens and Vision read the one made to be read; an AI engine the picture, with its letters beside it
                                            if (byLetters) file?.writeBytes(if (byPage) made else both)
                                            keep(both)
                                        } finally {
                                            drawRoom.release()
                                        }
                                    }
                                } else keep(SavedPicture.with(jpeg, null, origin))
                                if (isAlt && rgbFolder != null) {
                                    val full = File(frameDir, "full_" + tag!!.replace(':', '_') + ".jpeg")
                                    if (runCatching { full.writeBytes(jpeg) }.isSuccess) {
                                        altImgs[tag] = AltImg(full, img.roiX, img.roiY, img.roiW, img.roiH, img.frameW, img.frameH)
                                    }
                                }
                                if (txtFolder != null && img.clean != null && !isAlt) {
                                    val cb = Bitmap.createBitmap(img.clean, img.width, img.height, Bitmap.Config.ARGB_8888)
                                    val png = try {
                                        AndroidImagePreparer.toPng(cb)
                                    } finally {
                                        cb.recycle()
                                    }
                                    runCatching { Saf.createFile(context, txtFolder, name.substringBeforeLast('.') + ".png", "image/png", png) }
                                }
                                discoveredSegments.incrementAndGet()
                                if (file != null) {
                                    val key = if (isAlt || region > 0) "$tag|$startMs-$endMs" else "$startMs-$endMs"
                                    if (drawing == null || !byLetters) file.writeBytes(if (img.width > maxCrop || img.keep != null) {
                                        // OCR input: Lens / Vision get <= 1500 px
                                        val b = Bitmap.createBitmap(img.plain, img.width, img.height, Bitmap.Config.ARGB_8888)
                                        val sc = AndroidImagePreparer.scaleToFit(b, maxCrop)
                                        try {
                                            ByteArrayOutputStream().use { sc.compress(Bitmap.CompressFormat.JPEG, 95, it); it.toByteArray() }
                                        } finally {
                                            if (sc !== b) sc.recycle(); b.recycle()
                                        }
                                    } else jpeg)
                                    sent.incrementAndGet()
                                    ch.trySend(OcrItem(key, fileName, startMs, maxOf(startMs, endMs - 1), if (region > 0) key else tag, inks) {
                                        ready?.get()
                                        file.readBytes()
                                    })
                                }
                                if (!isAlt) addLog("🖼 ${Timestamps.srt(startMs)} → ${Timestamps.srt(endMs)}" + (if (region > 0) "  (المنطقة ${region + 1})" else ""))
                            },
                            more = more,
                            blend = blended
                        )
                        scanner = sc
                        val r = sc.run(isActive = { isActive })
                        scan = r
                        drawing?.let { it.shutdown(); runCatching { it.awaitTermination(2, java.util.concurrent.TimeUnit.MINUTES) } }
                        for (q in regions) q.recent.clear()
                        // 3.0.14: a line the detector cut where the scene moved behind it: the next piece starts
                        // at once and its letters stayed on screen pixel for pixel — the proof the detector gives
                        // when it sees the text never left; the joins below still need both pieces to read the same
                        var stayed = 0
                        val linked = regions[0].list().associate { it.startUs to it.links }
                        for (n in 1 until r.base.size) {
                            val a = r.base[n - 1]; val b = r.base[n]
                            if (b.size < 3 || b[2] == 1L || b[0] - a[1] > holeUs || linked[b[0]].orEmpty().none { it.startUs == a[0] }) continue
                            b[2] = 1L
                            stayed++
                        }
                        if (stayed > 0) DiagLog.i("Video", "$stayed قطعة بقيت حروفها على الشاشة من القطعة قبلها (تُوصل إن قُرئتا نفس السطر)")
                        videoEndedAt = System.currentTimeMillis()
                        addLog("🎬 تم تحليل ${Words.count(r.analysed, "إطار واحد", "إطارين", "إطارات", "إطارًا", "إطار")} — ${Words.count(r.segments, "ترجمة واحدة", "ترجمتان", "ترجمات", "ترجمة", "ترجمة")}")
                        if (!imagesOnly && isActive) {
                            // stage 2: every image is out; now the chosen engine reads them
                            decodeFraction = 1f
                            stage = 2
                            unitStartedAt = System.currentTimeMillis() // reading speed and time left count from here
                            phase = "المرحلة 2 من 2 · قراءة النصوص بـ ${engineLabel()}"
                            addLog("📖 اكتملت الصور (${Words.pictures(sent.get())}) — تبدأ قراءة النصوص بـ ${engineLabel()}")
                            ocr = jobScope.launch { p.run(ch) }
                        }
                        val reader = ocr
                        if (reader != null && req.videoEngine == VideoEngine.ENSEMBLE && isActive) {
                            // 2.1's images are read first; then the other engines' images are read only
                            // where they disagree with 2.1 or where 2.1's image read nothing
                            phase = "المرحلة 2 من 2 · قراءة صور الترجمة"
                            while (isActive && reader.isActive && p.stats.processed.get() < sent.get()) delay(150)
                            val basePieces = r.base.mapIndexed { n, b -> Arbiter.Piece(b[0], b[1], p.tagged["b:$n"]) }
                            val altRaw = r.alts.map { l -> l.map { a -> Arbiter.Piece(a[0], a[1], null) } }
                            val need = Arbiter.needed(basePieces, altRaw, r.frameUs, r.minFrames)
                            phase = "المرحلة 2 من 2 · إعادة قراءة الأسطر المختلف عليها"
                            evidenceReport = sc.emitEvidence(need) { isActive }
                            addLog("🔎 ${need.sumOf { it.size }} صورة إضافية من طريقتي الكشف الأخريين للتحقق من الأسطر المختلف عليها")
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
            // ENSEMBLE: the text read decides (2.1 kept unless what the other engines read proves it wrong)
            var report = (scan?.report ?: "") + evidenceReport
            val sc = scan
            // (the letters engine knows each line itself: its lines are not joined again)
            if (!imagesOnly && sc != null && req.videoEngine != VideoEngine.GLYPHS) runCatching {
                oneLineThroughPieces(p, p.results, sc.base, req.videoEngine, regions[0].list())
            }.onFailure { DiagLog.e("Video", "السطر عبر قطعه: " + stackTraceOf(it)) }
            // 3.0.51: the further regions' lines, read and joined each among its own
            val moreRead = more.indices.map { k ->
                val read = p.entriesTagged("r:${k + 1}|").toMutableList<SubEntry>()
                if (!imagesOnly && sc != null) runCatching { oneLineThroughPieces(p, read, emptyList(), req.videoEngine, regions[k + 1].list()) }
                    .onFailure { DiagLog.e("Video", "السطر عبر قطعه (المنطقة ${k + 2}): " + stackTraceOf(it)) }
                read
            }
            if (!imagesOnly && sc != null && req.videoEngine == VideoEngine.ENSEMBLE) {
                phase = "مطابقة المحركات بالقراءة"
                // with the detector's proof that a line never left the screen between two of its pieces
                val basePieces = sc.base.mapIndexed { n, b -> Arbiter.Piece(b[0], b[1], p.tagged["b:$n"], b.getOrNull(2) == 1L) }
                val altPieces = sc.alts.mapIndexed { e, l -> l.mapIndexed { i, a -> Arbiter.Piece(a[0], a[1], p.tagged["a:$e:$i"]) } }
                val lines = Arbiter.resolve(basePieces, altPieces, sc.frameUs, sc.minFrames, holeUs)
                for (l in lines) {
                    val sMs = l.startUs / 1000
                    p.results.add(SubEntry(sMs, maxOf(sMs, l.endUs / 1000 - 1), l.text))
                }
                val changed = lines.filter { it.note != "2.1" }
                val rep = StringBuilder(report)
                rep.append("== النتيجة بعد القراءة: ").append(lines.size).append(" سطر، منها ").append(changed.size).append(" تغيّر بدليل القراءة\n")
                for (l in changed) {
                    rep.append(Timestamps.srt(l.startUs / 1000)).append(" --> ").append(Timestamps.srt(l.endUs / 1000))
                        .append("   ").append(l.note).append(": ").append(l.text.replace('\n', ' ')).append('\n')
                }
                report = rep.toString()
                val added = changed.count { it.engine >= 0 }
                if (changed.isNotEmpty()) addLog("🧠 صحّحت القراءة ${Words.ofLines(changed.size)} (منها $added فاتت الكشف الأساسي)")
                // images of the lines that came from the other engines, next to 2.1's
                if (rgbFolder != null) withContext(Dispatchers.IO) {
                    for (l in lines) {
                        if (l.engine < 0) continue
                        val a = altImgs["a:${l.engine}:${l.ref}"] ?: continue
                        val nm = FrameComposite.vsfFileName(l.startUs / 1000, l.endUs / 1000, a.roiX, a.roiY, a.roiW, a.roiH, a.frameW, a.frameH, "jpeg")
                        if (runCatching { Saf.createFile(context, rgbFolder, nm, "image/jpeg", a.file.readBytes()) }.isSuccess) saved.incrementAndGet()
                    }
                }
            }
            // 2.1 alone: pieces of one line that the detector cut, proven unbroken and read the same, are one line
            if (!imagesOnly && sc != null && req.videoEngine == VideoEngine.V21 && sc.base.any { it.getOrNull(2) == 1L }) {
                val read = HashMap<Long, SubEntry>()
                for (e in p.results) read[e.startMs] = e
                val pieces = sc.base.map { b -> Arbiter.Piece(b[0], b[1], read[b[0] / 1000]?.text, b.getOrNull(2) == 1L) }
                val joined = Arbiter.joinUnbroken(pieces)
                if (joined.size < pieces.size) {
                    val used = sc.base.map { it[0] / 1000 }.toHashSet()
                    val rest = p.results.filter { it.startMs !in used }
                    p.results.clear()
                    p.results.addAll(rest)
                    for (j in joined) {
                        val t = j.text ?: continue
                        val sMs = j.startUs / 1000
                        p.results.add(SubEntry(sMs, maxOf(sMs, j.endUs / 1000 - 1), t))
                    }
                    addLog("🔗 ${pieces.size - joined.size} قطعة وُصلت بسطرها: النص لم يغادر الشاشة بينها وقُرئ نفسه")
                }
            }
            // per-engine report next to the SRT: what each detector found and what the reading changed
            if (req.output != null && report.isNotBlank()) withContext(Dispatchers.IO) {
                runCatching {
                    Saf.writeFile(context, req.output, "${base}_engines.txt", "text/plain", report.toByteArray(Charsets.UTF_8), true)
                }
            }
            val where = rgbFolder?.let { "${req.output?.name}/${it.name}" }
            if (imagesOnly) {
                return JobOutput(
                    rgbFolder!!.name, null, emptyList(), where, req.output,
                    info = "تم حفظ ${Words.count(saved.get(), "صورة ترجمة واحدة", "صورتي ترجمة", "صور ترجمة", "صورة ترجمة", "صورة ترجمة")} في: $where" +
                        (if (txtFolder != null) "\nونسخ منظفة في: ${req.output?.name}/${txtFolder.name}" else "") +
                        (if (saveErrors.get() > 0) "\nتعذر حفظ ${Words.ofPictures(saveErrors.get())}" else "") +
                        "\nلاستخراج النص لاحقًا: اختر «مجلد صور» وحدد هذا المجلد.",
                    imagesSaved = saved.get(), savedImages = rgbFolder
                )
            }
            // what the letters engine found that is no line ([dropShapes])
            if (req.videoEngine == VideoEngine.LETTERS) for (read in listOf<MutableCollection<SubEntry>>(p.results) + moreRead) dropShapes(read)
            phase = "دمج وحفظ"
            val main = p.mergedResult(req.mergeMode, req.stabilize)
            val entries = withRegions(regionsAt, listOf(0 to main) + moreRead.mapIndexed { k, r -> k + 1 to p.merged(r, req.mergeMode, req.stabilize) })
            if (more.isNotEmpty()) addLog("🗂 المنطقة 1: ${Words.lines(main.size)}" + moreRead.indices.joinToString("") { k -> "، المنطقة ${k + 2}: ${Words.lines(moreRead[k].size)}" })
            val (uri, savedIn) = withContext(Dispatchers.IO) { save(req.output, base, entries) }
            if (uri != null) forgetFinished(cache, p)
            // 3.0.13: «حذف صور الترجمة بعد حفظ ملف SRT» — only once the file is saved and every image
            // was read; an image that could not be read keeps them all, to read again («مجلد صور»)
            var info = where?.let { "صور الترجمة محفوظة في: \u2068$it\u2069 (${Words.pictures(saved.get())})" }
            if (req.deleteImagesAfter && rgbFolder != null && where != null && uri != null) {
                val failed = p.failures.size
                val note = when {
                    failed > 0 -> "لم تُحذف صور الترجمة: ${Words.pictures(failed)} بلا قراءة، فبقيت كلها لإعادة قراءتها في: $where"
                    withContext(Dispatchers.IO) { listOfNotNull(rgbFolder, txtFolder).all { Saf.deleteFolder(context, it) } } ->
                        "حُذفت صور الترجمة (${Words.pictures(saved.get())}) بعد حفظ ملف SRT"
                    else -> "تعذر حذف صور الترجمة من: $where"
                }
                info = note
                addLog("🗑 $note")
                DiagLog.i("Video", note)
            }
            val gone = info?.startsWith("حُذفت") == true
            return JobOutput(
                base, uri, entries, savedIn, req.output, p.failures.toList(),
                info = info,
                images = if (gone || uri == null) emptyList() else listOfNotNull(rgbFolder, txtFolder),
                imageCount = saved.get(),
                imagesDeleted = gone
            )
        } catch (e: OcrError.Fatal) {
            // stage 2 stopped (key, credit, model): every image of stage 1 is saved — say where
            val where = rgbFolder?.let { "${req.output?.name}/${it.name}" }
            if (stage == 2 && where != null && saved.get() > 0) {
                throw OcrError.Fatal(
                    (e.message ?: "توقفت القراءة") + "\nصور الترجمة كلها محفوظة (${Words.pictures(saved.get())}) في: $where" +
                        "\nلإكمال القراءة لاحقًا: اختر «مجلد صور» وحدد هذا المجلد."
                )
            }
            throw e
        } finally {
            cache?.close()
            scanner?.close()
            // a job that is stopped still puts out the few pictures it has in hand
            drawing?.let { it.shutdown(); runCatching { it.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS) }; it.shutdownNow() }
            frameDir.deleteRecursively()
        }
    }

}
