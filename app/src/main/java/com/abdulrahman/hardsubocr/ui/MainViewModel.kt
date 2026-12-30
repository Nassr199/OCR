package com.abdulrahman.hardsubocr.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.abdulrahman.hardsubocr.App
import com.abdulrahman.hardsubocr.core.AiProfile
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.GeminiEngine
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.data.Wanted
import com.abdulrahman.hardsubocr.core.OpenRouterEngine
import com.abdulrahman.hardsubocr.core.ReadingWay
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.Srt
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.ThinkingLevel
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.VisionEngine
import com.abdulrahman.hardsubocr.core.isClassicOcr
import com.abdulrahman.hardsubocr.data.Choice
import com.abdulrahman.hardsubocr.data.EnhanceChoice
import com.abdulrahman.hardsubocr.data.FileOcrCache
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.SourceMode
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.JobOutput
import com.abdulrahman.hardsubocr.job.JobRequest
import com.abdulrahman.hardsubocr.job.JobState
import com.abdulrahman.hardsubocr.job.Source
import com.abdulrahman.hardsubocr.net.Net
import com.abdulrahman.hardsubocr.video.FramePreview
import com.abdulrahman.hardsubocr.video.FrameReel
import com.abdulrahman.hardsubocr.video.VideoInfo
import com.abdulrahman.hardsubocr.video.VideoProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PickedFile(val uri: Uri, val name: String)
data class MultiRow(val folder: FolderRef, val images: Int)
data class FolderChoice(val folder: FolderRef, val images: Int, val checked: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<App>()
    val s = (app as App).settings

    val job: StateFlow<JobState> = JobManager.state

    /** The log of the last job, kept after it ends: the processing tab shows it under the result. */
    /** Gemini/OpenRouter: «التحقق المزدوج». */
    var aiCrossCheck by mutableStateOf(s.aiCrossCheck)
        private set

    fun chooseAiCrossCheck(on: Boolean) {
        aiCrossCheck = on; s.aiCrossCheck = on
    }

    var lastLog by mutableStateOf<List<com.abdulrahman.hardsubocr.job.LogLine>>(emptyList())
        internal set

    init {
        viewModelScope.launch { job.collect { if (it is JobState.Running) lastLog = it.progress.log } }
    }

    // ------------------------------------------------------------------ engine
    var engine by mutableStateOf(s.engine)
        private set

    /** 3.0.46: the «محلي» engine — local models (LocalModelsUi). */
    val local = LocalModelsUi(app, s, viewModelScope) { message = it }
    var geminiKey by mutableStateOf(s.geminiKey)
    var openRouterKey by mutableStateOf(s.openRouterKey)
    var visionKey by mutableStateOf(s.visionKey)
    var visionDocument by mutableStateOf(s.visionDocument)
        private set

    /** 3.0.52: what the engine is given to read ([ReadingWay]): one choice for Lens and Vision, one for Gemini and OpenRouter. */
    var readingClassic by mutableStateOf(s.readingClassic)
        private set
    var readingAi by mutableStateOf(s.readingAi)
        private set

    fun chooseReading(classic: Boolean, way: ReadingWay) {
        if (classic) { readingClassic = way; s.readingClassic = way } else { readingAi = way; s.readingAi = way }
    }

    fun chooseVisionDocument(v: Boolean) {
        visionDocument = v; s.visionDocument = v
    }

    var visionModel by mutableStateOf(s.visionModel)
        private set

    fun chooseVisionModel(v: String) {
        visionModel = v; s.visionModel = v
    }
    var geminiModel by mutableStateOf(s.geminiModel)
    var openRouterModel by mutableStateOf(s.openRouterModel)
    var thinking by mutableStateOf(s.thinking)
        private set
    /** Reading style of Gemini and OpenRouter (one setting for both). */
    var lastErrorReport by mutableStateOf(s.lastErrorReport)
        private set

    /** 3.0.60: how fast each way of processing the frames is on this phone (null: not tried). */
    var speeds by mutableStateOf<List<com.abdulrahman.hardsubocr.video.SpeedTest.Result>?>(null)
        internal set
    var tryingSpeeds by mutableStateOf(false)
        private set

    fun trySpeeds() {
        if (tryingSpeeds) return
        if (JobManager.isRunning) { message = "أوقف الاستخراج أولًا: يشغل المعالج الآن"; return }
        tryingSpeeds = true
        viewModelScope.launch {
            val r = withContext(Dispatchers.Default) { runCatching { com.abdulrahman.hardsubocr.video.SpeedTest.run() }.onFailure { DiagLog.e("Video", "قياس السرعة", it) }.getOrNull() }
            if (r == null) message = "تعذر قياس السرعة" else {
                speeds = r
                DiagLog.i("Video", "سرعة الطرق: " + r.joinToString(" • ") { "${it.way.title}: " + (if (it.fps > 0) "%.0f إطار/ث".format(it.fps) else it.why.orEmpty()) })
            }
            tryingSpeeds = false
        }
    }
    var fetchedGemini by mutableStateOf<List<String>>(emptyList())
        private set
    var fetchedOpenRouter by mutableStateOf<List<String>>(emptyList())
        private set
    var loadingModels by mutableStateOf(false)
        private set

    // ------------------------------------------------------------------ source / output
    var sourceMode by mutableStateOf(s.sourceMode)
        private set
    var image by mutableStateOf(parseFile(s.lastImage))
        private set
    var folder by mutableStateOf(FolderRef.parse(s.lastFolder))
        private set
    var folderImages by mutableStateOf<Int?>(null)
        private set
    val multi = mutableStateListOf<MultiRow>()
    var video by mutableStateOf(parseFile(s.lastVideo))
        private set
    var videoInfo by mutableStateOf<VideoInfo?>(null)
        private set
    var output by mutableStateOf(FolderRef.parse(s.outputFolder))
        private set
    /** The regions read, in their order: the subtitles' own and (3.0.51) any beside it, such as a second speaker's at the top. */
    var regions by mutableStateOf(listOf(s.roi) + s.moreRois)
        private set
    /** The one being set on the region screen. */
    var regionAt by mutableStateOf(0)
        private set
    val roi: RoiRect get() = regions[regionAt.coerceIn(regions.indices)]
    var textsInMiddle by mutableStateOf(s.textsInMiddle)
        private set
    var markUnread by mutableStateOf(s.markUnread)
        private set
    var topAtTop by mutableStateOf(s.topAtTop)
        private set

    // multi-folder picker dialog
    var folderDialog by mutableStateOf<List<FolderChoice>?>(null)
        private set
    var folderDialogLoading by mutableStateOf(false)
        private set

    // ------------------------------------------------------------------ video preview / ROI
    var previewTimeUs by mutableStateOf(0L)
        private set
    var preview by mutableStateOf<Bitmap?>(null)
        private set
    var previewLoading by mutableStateOf(false)
        private set
    /** 3.0.60: what the engine sees in the frame shown: the letters in the region being set, and the texts of the picture itself. */
    internal var sight by mutableStateOf<FrameSight?>(null)
        private set
    var showSight by mutableStateOf(true)
    /** 3.0.60: dark lines are looked for too. */
    var darkLines by mutableStateOf(s.darkLines)
        private set
    /** 3.0.61: the dialogue, the texts of the picture itself, or both; those texts are for Arabic only. */
    private var wantedNow by mutableStateOf(s.wanted)
    val wanted: Wanted get() = if (subLang == SubLang.ARABIC) wantedNow else Wanted.DIALOGUE
    var subLang by mutableStateOf(s.subLang)
        private set
    var videoMode by mutableStateOf(s.videoMode)
        private set
    private var previewJob: Job? = null

    /** The region screen's timeline strip: one small frame per slot across the video (null while loading). */
    var filmstrip by mutableStateOf<List<Bitmap?>>(emptyList())
        private set
    private var filmJob: Job? = null
    private var filmKey: String? = null
    private var sightJob: Job? = null

    // ------------------------------------------------------------------ messages & editor
    var message by mutableStateOf<String?>(null)
    /** 3.0.26: the subtitle editor (its own tab). */
    val editor = SubtitleEditor(app, viewModelScope, s)
    /** 3.0.59: the fonts a script can be drawn in, and what is done to the look of its lines. */
    val fonts = com.abdulrahman.hardsubocr.data.FontShelf(app)
    /** Styles kept from one file to the next, and small pictures of what a style looks like. */
    val styleShelf by lazy { com.abdulrahman.hardsubocr.data.StyleShelf(app, s) }
    internal val samples = AssPictures(fonts)
    /** Counts the changes of what a style is previewed on (kept in the settings). */
    var stylePreview by androidx.compose.runtime.mutableIntStateOf(0)
    internal val hands = LineHands(editor)
    internal val tags = TagPanel(hands)
    internal val stylePicker = StylePicker()
    /** What a subtitle is worked on as: with styles and tags, or without. */
    var editorAss by mutableStateOf(s.editorAss)
        private set
    fun chooseEditorAss(on: Boolean) { editorAss = on; s.editorAss = on }
    fun addFont(uri: android.net.Uri) {
        viewModelScope.launch {
            val names = withContext(Dispatchers.IO) { fonts.add(uri) }
            message = if (names == null) "هذا الملف ليس خطًا يمكن استخدامه" else "أُضيف الخط ${names.joinToString("، ") { Words.apart(it) }}"
        }
    }
    /** The font [name], added to the app from a file, put into the script open now, or taken out of it: other players find it there. */
    fun attachFont(name: String, on: Boolean) {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { if (!on) emptyList() else fonts.toAttach(name).map { (n, b) -> com.abdulrahman.hardsubocr.core.AssFonts.named(n) to b } }
            if (on && files.isEmpty()) return@launch
            editor.attach(files) { n, data -> files.any { it.first == n } || !on && com.abdulrahman.hardsubocr.core.FontNames.of(data).any { it.called(name) } }
        }
    }
    /** The colours used last in the styles and the tags, the newest first; as a script has them. */
    var usedColors by mutableStateOf(s.assColors.split(' ').mapNotNull { it.toIntOrNull(16) ?: it.toLongOrNull(16)?.toInt() })
        private set
    fun colorUsed(c: Int) {
        if (usedColors.firstOrNull() == c) return
        usedColors = (listOf(c) + usedColors.filter { it != c }).take(16)
        s.assColors = usedColors.joinToString(" ") { "%08X".format(java.util.Locale.ROOT, it) }
    }
    /** 3.0.54: the automatic synchronization of the subtitle in the editor. */
    val autoSync = AutoSyncModel(app, viewModelScope, editor) { message = it }
    /** 3.0.62: the subtitles inside the film in the editor. */
    val filmSubs = FilmSubs(app, viewModelScope, editor, fonts) { message = it }.also { editor.onFilm = it::openIn }
    /** The next subtitle opened goes to that page at once (the card on the editor's start page). */
    var syncOnOpen by mutableStateOf(false)

    // settings-screen mirror (forces recomposition on change)
    var settingsVersion by mutableStateOf(0)
        private set
    fun bumpSettings() { settingsVersion++ }

    // 3.0.45: the guided setup (SetupFlow.kt): how videos are processed, how pieces are merged, what becomes of
    // the subtitle images. Opens by itself once (the first start, and the first start after updating to 3.0.45),
    // and again from Settings whenever asked.
    var setupOpen by mutableStateOf(!s.setupDone)
        private set
    /** Bumped when the setup saves its choices: the settings pages read them anew. */
    var setupVersion by mutableStateOf(0)
        private set
    fun openSetup() { setupOpen = true }
    /** Closed, saved or not («لاحقًا» saves nothing): it does not open by itself again. */
    fun closeSetup() { s.setupDone = true; setupOpen = false }
    /** The setup's choices, saved as the settings pages save them. Each job reads them when it starts. */
    fun applySetup(processing: com.abdulrahman.hardsubocr.core.Processing, merge: Choice, images: com.abdulrahman.hardsubocr.data.ImagesAfter) {
        s.processing = processing
        s.mergeChoice = merge
        chooseImagesAfter(images)
        setupVersion++
    }

    init {
        s.lastMulti?.split('\u001E')?.mapNotNull { FolderRef.parse(it) }?.forEach { multi.add(MultiRow(it, -1)) }
        folder?.let { refreshFolderCount(it) }
        video?.let { loadVideoInfo(it.uri, after = 1_800) }
    }

    private fun parseFile(s: String?): PickedFile? {
        if (s.isNullOrBlank()) return null
        val p = s.split('\u001F')
        return if (p.size >= 2) PickedFile(Uri.parse(p[0]), p[1]) else null
    }

    private fun PickedFile.ser() = uri.toString() + "\u001F" + name

    // ================================================================== engine actions
    fun chooseEngine(e: EngineKind) {
        engine = e; s.engine = e
    }

    fun saveKeys() {
        s.geminiKey = geminiKey
        s.openRouterKey = openRouterKey
        s.visionKey = visionKey
        s.geminiModel = geminiModel
        s.openRouterModel = openRouterModel
        keyVersion++
        message = "✓ تم حفظ المفتاح على هذا الجهاز (مشفّر)"
    }

    /** Bumped when a key is saved or deleted (the key panels show the saved state). */
    var keyVersion by mutableStateOf(0)
        private set

    fun keyOf(e: EngineKind): String = when (e) {
        EngineKind.GEMINI -> geminiKey
        EngineKind.OPENROUTER -> openRouterKey
        EngineKind.VISION -> visionKey
        EngineKind.LENS, EngineKind.LOCAL -> ""
    }

    fun setKey(e: EngineKind, v: String) {
        when (e) {
            EngineKind.GEMINI -> geminiKey = v
            EngineKind.OPENROUTER -> openRouterKey = v
            EngineKind.VISION -> visionKey = v
            EngineKind.LENS, EngineKind.LOCAL -> Unit
        }
        if (keyTest?.engine == e) keyTest = null
    }

    fun savedKey(e: EngineKind): String = when (e) {
        EngineKind.GEMINI -> s.geminiKey
        EngineKind.OPENROUTER -> s.openRouterKey
        EngineKind.VISION -> s.visionKey
        EngineKind.LENS, EngineKind.LOCAL -> ""
    }

    fun deleteKey(e: EngineKind) {
        setKey(e, "")
        when (e) {
            EngineKind.GEMINI -> { s.geminiKey = ""; fetchedGemini = emptyList() }
            EngineKind.OPENROUTER -> s.openRouterKey = ""
            EngineKind.VISION -> s.visionKey = ""
            EngineKind.LENS, EngineKind.LOCAL -> Unit
        }
        keyTest = null
        keyVersion++
        message = "تم حذف المفتاح من هذا الجهاز"
    }

    class KeyTest(val engine: EngineKind, val ok: Boolean, val text: String)

    /** Result of «اختبار المفتاح» for the selected engine (null = not tested). */
    var keyTest by mutableStateOf<KeyTest?>(null)
        private set
    var keyTesting by mutableStateOf(false)
        private set

    /**
     * One real request with the key: Gemini lists its models, OpenRouter tells what the key is (paid,
     * limit, usage) and whether the chosen model exists, Vision reads a tiny blank image.
     */
    fun testKey() {
        val e = engine
        val key = keyOf(e).trim()
        if (keyTesting || key.isEmpty()) return
        keyTesting = true
        keyTest = null
        viewModelScope.launch {
            keyTest = try {
                when (e) {
                    EngineKind.GEMINI -> {
                        val models = GeminiEngine.listModels(Net.transport, key)
                        fetchedGemini = models
                        val missing = GeminiEngine.SUGGESTED_MODELS.filter { it !in models }
                        KeyTest(
                            e, true, "✓ المفتاح يعمل — النماذج التي تقرأ الصور في حسابك: ${models.size}" +
                                (if (models.isNotEmpty() && geminiModel !in models) "\n⚠️ النموذج المختار «$geminiModel» غير متاح لهذا المفتاح" else "") +
                                (if (models.isNotEmpty() && missing.isNotEmpty() && missing.size < GeminiEngine.SUGGESTED_MODELS.size)
                                    "\nغير متاح لحسابك الآن: " + missing.joinToString("، ") else "")
                        )
                    }
                    EngineKind.OPENROUTER -> {
                        val info = OpenRouterEngine.keyInfo(Net.transport, key)
                        val models = runCatching { OpenRouterEngine.listModels(Net.transport) }.getOrDefault(emptyList())
                        if (models.isNotEmpty()) fetchedOpenRouter = models
                        val chosen = openRouterModel.trim().ifBlank { OpenRouterEngine.DEFAULT_MODEL }
                        KeyTest(e, true, openRouterKeyText(info) +
                            (if (models.isNotEmpty() && chosen !in models) "\n⚠️ النموذج المختار «$chosen» غير موجود في OpenRouter الآن، أو لا يقرأ الصور" else ""))
                    }
                    EngineKind.VISION -> {
                        val png = withContext(Dispatchers.Default) {
                            val b = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
                            try { com.abdulrahman.hardsubocr.img.AndroidImagePreparer.toPng(b) } finally { b.recycle() }
                        }
                        VisionEngine(Net.transport, key, subLang.code).recognize(PreparedImage(png, "image/png", 64, 32))
                        KeyTest(e, true, "✓ المفتاح يعمل — Cloud Vision API مفعّلة لهذا المشروع")
                    }
                    else -> KeyTest(e, false, "")
                }
            } catch (x: Exception) {
                KeyTest(e, false, "✖ " + (x.message ?: x.javaClass.simpleName))
            } finally {
                keyTesting = false
            }
        }
    }

    /** «اختبار المفتاح» of OpenRouter in plain words (GET /api/v1/key). */
    private fun openRouterKeyText(k: OpenRouterEngine.Companion.KeyInfo): String = buildString {
        append("✓ المفتاح يعمل")
        when (k.freeTier) {
            false -> append(" • حساب مدفوع (اشتريت رصيدًا من قبل)")
            true -> append(" • حساب مجاني: لم يُشترَ رصيد بعد، والنماذج المدفوعة تحتاج رصيدًا")
            null -> Unit
        }
        if (k.limit == null) append("\nلا حد إنفاق على هذا المفتاح")
        else append("\nحد هذا المفتاح ").append(money(k.limit)).append(" — المتبقي ").append(k.remaining?.let { money(it) } ?: "؟")
        k.usage?.let { append(" • استهلاكه حتى الآن ").append(money(it)) }
    }

    private fun money(v: Double) = "%.2f$".format(java.util.Locale.US, v)

    fun chooseModel(id: String) {
        if (engine == EngineKind.OPENROUTER) {
            openRouterModel = id; s.openRouterModel = id
        } else {
            geminiModel = id; s.geminiModel = id
        }
    }

    /** Models the account offers beyond the curated list (after «جلب»/«اختبار»). */
    fun extraModels(): List<String> = when (engine) {
        EngineKind.GEMINI -> fetchedGemini.filter { it !in GeminiEngine.SUGGESTED_MODELS }
        EngineKind.OPENROUTER -> fetchedOpenRouter.filter { it !in OpenRouterEngine.SUGGESTED_MODELS }
        else -> emptyList()
    }

    fun chooseThinking(t: ThinkingLevel) {
        thinking = t; s.thinking = t
    }

    fun modelSuggestions(): List<String> = when (engine) {
        EngineKind.GEMINI -> (GeminiEngine.SUGGESTED_MODELS + fetchedGemini).distinct()
        EngineKind.OPENROUTER -> (OpenRouterEngine.SUGGESTED_MODELS + fetchedOpenRouter).distinct()
        EngineKind.LENS, EngineKind.VISION, EngineKind.LOCAL -> emptyList()
    }

    fun dismissErrorReport() {
        lastErrorReport = null; s.lastErrorReport = null
    }

    fun fetchModels() {
        if (loadingModels) return
        loadingModels = true
        viewModelScope.launch {
            try {
                when (engine) {
                    EngineKind.GEMINI -> {
                        if (geminiKey.isBlank()) {
                            message = "أدخل مفتاح Gemini أولاً"; return@launch
                        }
                        fetchedGemini = GeminiEngine.listModels(Net.transport, geminiKey.trim())
                        message = "✓ حُدّثت قائمة النماذج (${fetchedGemini.size})"
                    }
                    EngineKind.OPENROUTER -> {
                        fetchedOpenRouter = OpenRouterEngine.listModels(Net.transport)
                        message = "✓ حُدّثت قائمة النماذج التي تقرأ الصور (${fetchedOpenRouter.size})"
                    }
                    EngineKind.LENS, EngineKind.VISION, EngineKind.LOCAL -> Unit
                }
            } catch (e: Exception) {
                message = "تعذّر تحديث قائمة النماذج: ${e.message}"
            } finally {
                loadingModels = false
            }
        }
    }

    // ================================================================== source actions
    fun chooseSource(m: SourceMode) {
        sourceMode = m; s.sourceMode = m
        // the video remembered from the last time is the source now
        if (m == SourceMode.VIDEO && preview == null) video?.let { if (videoInfo != null) getReady(it.uri, 400) }
    }

    fun onImagePicked(uri: Uri?) {
        uri ?: return
        Saf.persist(ctx, uri, false)
        val f = PickedFile(uri, Saf.displayName(ctx, uri))
        image = f; s.lastImage = f.ser()
    }

    fun onFolderPicked(uri: Uri?) {
        uri ?: return
        Saf.persist(ctx, uri, true)
        val f = Saf.folderFromTree(ctx, uri)
        folder = f; s.lastFolder = f.serialize()
        refreshFolderCount(f)
    }

    /** 3.0.52: the pictures a job has just saved («حفظ الصور فقط») are the next source, to be read with the engine chosen. */
    fun readSavedImages(index: Int) {
        val f = outputs().getOrNull(index)?.savedImages ?: return
        folder = f; s.lastFolder = f.serialize()
        refreshFolderCount(f)
        chooseSource(SourceMode.FOLDER)
    }

    private fun refreshFolderCount(f: FolderRef) {
        folderImages = null
        viewModelScope.launch {
            folderImages = withContext(Dispatchers.IO) {
                runCatching { com.abdulrahman.hardsubocr.data.Extractions.pictures(ctx, f) }.getOrNull()
            }
        }
    }

    fun onOutputPicked(uri: Uri?) {
        uri ?: return
        Saf.persist(ctx, uri, true)
        val f = Saf.folderFromTree(ctx, uri)
        output = f; s.outputFolder = f.serialize()
    }

    fun clearOutput() {
        output = null; s.outputFolder = null
    }

    fun onMultiParentPicked(uri: Uri?) {
        uri ?: return
        Saf.persist(ctx, uri, true)
        val parent = Saf.folderFromTree(ctx, uri)
        folderDialogLoading = true
        folderDialog = emptyList()
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { com.abdulrahman.hardsubocr.data.Extractions.foldersIn(ctx, parent) }.getOrDefault(emptyList()) }
            folderDialogLoading = false
            if (found.isEmpty()) {
                folderDialog = null
                message = "لم يتم العثور على مجلدات تحتوي على صور داخل «${parent.name}»"
            } else {
                val already = multi.map { it.folder.docId }.toSet()
                folderDialog = found.map { (f, n) -> FolderChoice(f, n, false) }.filter { it.folder.docId !in already }
                    .ifEmpty { found.map { (f, n) -> FolderChoice(f, n, false) } }
            }
        }
    }

    fun toggleFolderChoice(index: Int) {
        val d = folderDialog ?: return
        folderDialog = d.mapIndexed { i, c -> if (i == index) c.copy(checked = !c.checked) else c }
    }

    fun setAllFolderChoices(value: Boolean) {
        folderDialog = folderDialog?.map { it.copy(checked = value) }
    }

    fun confirmFolderChoices() {
        val chosen = folderDialog?.filter { it.checked } ?: emptyList()
        if (chosen.isEmpty()) {
            message = "حدد مجلدًا واحدًا على الأقل."; return
        }
        for (c in chosen) if (multi.none { it.folder.docId == c.folder.docId && it.folder.treeUri == c.folder.treeUri }) {
            multi.add(MultiRow(c.folder, c.images))
        }
        folderDialog = null
        persistMulti()
    }

    fun dismissFolderDialog() {
        folderDialog = null
    }

    fun removeMulti(row: MultiRow) {
        multi.remove(row); persistMulti()
    }

    fun clearMulti() {
        multi.clear(); persistMulti()
    }

    private fun persistMulti() {
        s.lastMulti = multi.joinToString("\u001E") { it.folder.serialize() }.ifEmpty { null }
    }

    fun onVideoPicked(uri: Uri?) {
        uri ?: return
        Saf.persist(ctx, uri, false)
        val f = PickedFile(uri, Saf.displayName(ctx, uri))
        video = f; s.lastVideo = f.ser()
        forgetFrames()
        loadVideoInfo(uri)
    }

    /** Another video: nothing of the one before is shown for it. */
    private fun forgetFrames() {
        readyJob?.cancel(); previewJob?.cancel(); filmJob?.cancel(); stopFetching()
        preview = null; sight = null; previewLoading = false; previewTimeUs = 0L
        filmKey = null; filmstrip = emptyList()
    }

    private fun loadVideoInfo(uri: Uri, after: Long = 250) {
        videoInfo = null
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { runCatching { VideoProbe.probe(ctx, uri) }.onFailure { DiagLog.w("Video", "تعذر فتح الفيديو: ${it.message ?: it.javaClass.simpleName}") }.getOrNull() }
            // another one was chosen meanwhile
            if (video?.uri != uri) return@launch
            videoInfo = info
            if (info == null) message = "تعذر فتح الفيديو: الملف تالف أو صيغته غير مدعومة"
            else {
                if (previewTimeUs == 0L) previewTimeUs = (info.durationUs / 3).coerceAtLeast(0)
                getReady(uri, after)
            }
        }
    }

    private var readyJob: Job? = null

    /**
     * 3.0.55: what the region screen opens with, made ready while the video is only chosen: its first picture, the player's
     * libraries read, the pictures of its time strip. Quietly: on its own, after the screen is up, and not while a job has the
     * phone's decoder.
     */
    private fun getReady(uri: Uri, after: Long) {
        readyJob?.cancel()
        readyJob = viewModelScope.launch {
            delay(after)
            if (sourceMode != SourceMode.VIDEO || job.value is JobState.Running) return@launch
            MpvPlayer.warm()
            if (preview == null) {
                val t = previewTimeUs
                val b = withContext(Dispatchers.Default) { runCatching { FramePreview.grab(ctx, uri, t) }.getOrNull() }
                // (and on its way to the graphics chip already: the first frame of the screen has nothing to carry over)
                if (b != null && preview == null && previewTimeUs == t && video?.uri == uri) { b.prepareToDraw(); preview = b; lookAgain() }
            }
            if (video?.uri != uri || onRegion || job.value is JobState.Running || filmstrip.any { it != null }) return@launch
            FrameReel(ctx, uri, 1, 288).let { fetching = it; loadFilmstrip(STRIP, it) }
        }
    }
    /** The decoder the strip's pictures are fetched with before the region screen is opened; let go when they are here, or when it is. */
    private var fetching: FrameReel? = null
    private fun stopFetching() { fetching?.close(); fetching = null }

    private var onRegion = false
    /**
     * The region screen comes ([here]) or goes. Its player is to have the phone's decoder first: where there is one alone for a
     * picture of this size, a player that finds it taken decodes on the processor. What the strip still misses is fetched on
     * the screen, once the player's picture is there.
     */
    fun regionShown(here: Boolean) { onRegion = here; if (here) stopFetching() }
    override fun onCleared() { stopFetching(); samples.close(); super.onCleared() }

    // ================================================================== ROI screen
    /** Tests only: the frames around a moment, where there is no decoder to give them. */
    @androidx.annotation.VisibleForTesting
    internal var framesForTest: NearFrames? = null
    /** Tests only: the hand on the region screen's time. */
    @androidx.annotation.VisibleForTesting
    internal var handForTest: TimeHand? = null
    /** And the one on the time of the editor's film. */
    @androidx.annotation.VisibleForTesting
    internal var editorHandForTest: TimeHand? = null

    fun loadPreview(timeUs: Long) {
        val v = video ?: return
        val dur = videoInfo?.durationUs ?: 0L
        val t = if (dur > 0) timeUs.coerceIn(0, (dur - 200_000).coerceAtLeast(0)) else timeUs.coerceAtLeast(0)
        previewTimeUs = t
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(120) // debounce slider moves
            previewLoading = true
            val bmp = withContext(Dispatchers.Default) {
                runCatching { FramePreview.grab(ctx, v.uri, t) }.getOrNull()
            }
            previewLoading = false
            if (bmp == null) {
                message = "تعذر عرض الإطار"; return@launch
            }
            preview = bmp
            lookAgain()
        }
    }

    /**
     * Fills the time strip with [count] pictures spread over the video, one after another (the strip shows each as it comes).
     * Display only. 3.0.55: from [reel], the decoder the region screen has open for the frames around a moment, going from one
     * key frame to the next; where it cannot, each from a decoder opened for it, as before. Called again, only what is missing.
     */
    fun loadFilmstrip(count: Int, reel: FrameReel?) {
        val v = video ?: return
        val dur = videoInfo?.durationUs ?: return
        if (count <= 0 || dur <= 0) return
        // the screen has its own decoder open now, and it fetches what is still missing
        if (reel !== fetching) stopFetching()
        val key = "${v.uri}|$count|$dur"
        if (key != filmKey) { filmKey = key; filmstrip = List(count) { null } }
        filmJob?.cancel()
        val missing = filmstrip.indices.filter { filmstrip[it] == null }
        if (missing.isEmpty()) { if (reel === fetching) stopFetching(); return }
        fun at(i: Int) = (dur * (i + 0.5) / count).toLong()
        fun got(i: Int, b: Bitmap?) { if (key == filmKey) filmstrip = filmstrip.toMutableList().also { it[i] = b } }
        if (reel != null && reel.failed == null) reel.strip(LongArray(missing.size) { at(missing[it]) }, 200, { k, b -> got(missing[k], b) }) { if (reel === fetching) stopFetching() }
        else filmJob = viewModelScope.launch {
            for (i in missing) got(i, withContext(Dispatchers.Default) { runCatching { FramePreview.thumb(ctx, v.uri, at(i)) }.getOrNull() })
        }
    }

    /** Device tests only (3.0.29): a video file as the source, without the system's picker. */
    @androidx.annotation.VisibleForTesting
    internal fun useVideoForTest(uri: Uri, name: String) {
        video = PickedFile(uri, name)
        forgetFrames()
        loadVideoInfo(uri)
    }

    /** Tests only: a film chosen, and what its file says of it (no video file in a test). */
    @androidx.annotation.VisibleForTesting
    internal fun showFilmForTest(name: String, info: VideoInfo) {
        sourceMode = SourceMode.VIDEO
        video = PickedFile(Uri.EMPTY, name)
        videoInfo = info
    }

    /** Tests only: the region screen with a given frame, video and strip (no video file in a test). */
    @androidx.annotation.VisibleForTesting
    internal fun showPreviewForTest(frame: Bitmap, info: VideoInfo, strip: List<Bitmap?>, atUs: Long) {
        videoInfo = info
        previewTimeUs = atUs
        preview = frame
        filmstrip = strip
        lookAgain()
    }

    fun setRoi(r: RoiRect, persist: Boolean) {
        regions = regions.toMutableList().also { it[regionAt.coerceIn(it.indices)] = r }
        if (persist) keepRegions()
    }

    private fun keepRegions() {
        s.roi = regions[0].normalized()
        s.moreRois = regions.drop(1).map { it.normalized() }
        lookAgain()
    }

    fun selectRegion(n: Int) {
        if (n !in regions.indices || n == regionAt) return
        regionAt = n
        lookAgain()
    }

    /** 3.0.51: one more region, where the picture is still free (the top first), and it is the one being set. */
    fun addRegion() {
        if (regions.size >= Regions.MAX) return
        val at = Regions.place(regions.map { it.normalized().span() })
        regions = regions + RoiRect(RoiRect.DEFAULT.left, at.top, RoiRect.DEFAULT.right, at.bottom)
        regionAt = regions.lastIndex
        keepRegions()
    }

    fun removeRegion(n: Int) {
        if (regions.size < 2 || n !in regions.indices) return
        regions = regions.filterIndexed { k, _ -> k != n }
        regionAt = regionAt.coerceIn(regions.indices)
        keepRegions()
    }

    fun chooseTopAtTop(on: Boolean) {
        topAtTop = on; s.topAtTop = on
    }

    fun chooseTextsInMiddle(on: Boolean) { textsInMiddle = on; s.textsInMiddle = on }
    fun chooseMarkUnread(on: Boolean) { markUnread = on; s.markUnread = on }

    fun chooseLang(l: SubLang) {
        subLang = l; s.subLang = l; lookAgain()
    }

    fun chooseVideoMode(m: VideoMode) {
        videoMode = m; s.videoMode = m
    }

    var imagesAfter by mutableStateOf(s.imagesAfter)
        private set

    fun chooseImagesAfter(v: com.abdulrahman.hardsubocr.data.ImagesAfter) {
        imagesAfter = v; s.imagesAfter = v
    }

    /** Outputs whose images are being deleted from the result card (their index). */
    val deletingImages = androidx.compose.runtime.mutableStateListOf<Int>()

    /** The result card's «حذف الصور»: the job's image folders, then the output says so. */
    fun deleteImages(index: Int) {
        val st = job.value
        val out = (st as? JobState.Done)?.outputs?.getOrNull(index) ?: (st as? JobState.Error)?.outputs?.getOrNull(index) ?: return
        if (out.images.isEmpty() || index in deletingImages) return
        deletingImages.add(index)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { out.images.all { Saf.deleteFolder(ctx, it) }.also { if (it) com.abdulrahman.hardsubocr.data.Extractions.withoutPictures(ctx, out.images[0]) } }
            deletingImages.remove(index)
            if (ok) {
                DiagLog.i("Video", "حُذفت صور الترجمة (${out.imageCount} صورة) من نتيجة «${out.name}»")
                JobManager.replaceOutput(index, out.copy(images = emptyList(), imagesDeleted = true, info = "حُذفت صور الترجمة (${Words.pictures(out.imageCount)})"))
            } else message = "تعذر حذف صور الترجمة"
        }
    }

    fun chooseDarkLines(on: Boolean) { darkLines = on; s.darkLines = on; lookAgain() }
    fun chooseWanted(w: Wanted) { wantedNow = w; s.wanted = w; lookAgain() }

    /** 3.0.60: the frame shown as the engine sees it ([FrameSight]); the texts of the picture a moment later: the app's reader tells which are Arabic. */
    private fun lookAgain() {
        val bmp = preview ?: return
        val r = roi.normalized(); val dark = darkLines; val texts = wanted.texts
        sightJob?.cancel()
        sightJob = viewModelScope.launch {
            val seen = withContext(Dispatchers.Default) { runCatching { FrameSight.of(bmp, r, dark) }.getOrNull() } ?: return@launch
            val before = sight?.takeIf { it.of === bmp && texts }?.texts.orEmpty()
            sight = seen.with(before)
            if (!texts) return@launch
            delay(350)   // the hand may still be moving
            val found = withContext(Dispatchers.Default) { runCatching { FrameSight.texts(ctx, bmp) }.getOrDefault(emptyList()) }
            sight = seen.with(found)
        }
    }

    // ================================================================== start / stop
    fun canStart(): String? {
        if (JobManager.isRunning) return "يوجد استخراج قيد التشغيل"
        val imagesOnly = sourceMode == SourceMode.VIDEO && videoMode == VideoMode.FRAMES_ONLY
        if (!imagesOnly) when (engine) {
            EngineKind.GEMINI -> if (geminiKey.isBlank()) return "أدخل مفتاح Gemini أولاً"
            EngineKind.OPENROUTER -> if (openRouterKey.isBlank()) return "أدخل مفتاح OpenRouter أولاً"
            EngineKind.VISION -> if (visionKey.isBlank()) return "أدخل مفتاح Google Cloud Vision أولاً"
            EngineKind.LOCAL -> local.notReady()?.let { return it }
            EngineKind.LENS -> Unit
        }
        return when (sourceMode) {
            SourceMode.IMAGE -> if (image == null) "اختر صورة أولاً." else null
            SourceMode.FOLDER -> if (folder == null) "اختر مجلد صور أولاً." else null
            SourceMode.MULTI -> if (multi.isEmpty()) "أضف مجلدًا واحدًا على الأقل." else null
            SourceMode.VIDEO -> when {
                video == null -> "اختر فيديو أولاً."
                output == null -> if (imagesOnly) "اختر مجلد الحفظ أولاً — فيه تُحفظ صور الترجمة." else "اختر مجلد حفظ الترجمات أولاً."
                else -> null
            }
        }
    }

    /**
     * 3.0.60: what there is of the film chosen from before: the folder its next extraction goes to ([folder]), and the last
     * extraction that looked for the very same things in it, whose pictures are still there ([saved]): they can be read as
     * they are, without going through the film again.
     */
    class Before(val folder: String?, val saved: com.abdulrahman.hardsubocr.core.Extraction?)
    var before by mutableStateOf<Before?>(null)
        internal set
    private var beforeJob: Job? = null

    fun lookBefore() {
        beforeJob?.cancel()
        if (beforeForTest) return
        val v = video; val info = videoInfo; val out = output
        if (sourceMode != SourceMode.VIDEO || v == null || info == null) { before = null; return }
        val recipe = com.abdulrahman.hardsubocr.data.Extractions.recipe(regions, darkLines, wanted, subLang)
        beforeJob = viewModelScope.launch {
            before = withContext(Dispatchers.IO) {
                val name = com.abdulrahman.hardsubocr.core.Numbered.fit(v.name.substringBeforeLast('.'))
                Before(
                    if (out == null) null else runCatching { com.abdulrahman.hardsubocr.core.Numbered.next(name, Saf.listChildren(ctx, out).map { it.name }) }.getOrNull(),
                    runCatching { com.abdulrahman.hardsubocr.data.Extractions.run { ready(ctx, film(ctx, v.uri, v.name, info.durationUs), recipe) } }.getOrNull()
                )
            }
        }
    }

    /** The pictures of that extraction, read by the engine chosen: its subtitle is put beside them. */
    fun readBefore() { FolderRef.parse(before?.saved?.let { it.pictures ?: it.texts })?.let { start(Source.Folder(it)) } }

    /** [from]: what is read, where it is another thing than the source chosen. */
    fun start(from: Source? = null) {
        canStart()?.let { message = it; return }
        stopFetching()
        // remember what was typed even if the user did not press «حفظ»
        s.geminiModel = geminiModel; s.openRouterModel = openRouterModel
        if (geminiKey.isNotBlank()) s.geminiKey = geminiKey
        if (openRouterKey.isNotBlank()) s.openRouterKey = openRouterKey
        if (visionKey.isNotBlank()) s.visionKey = visionKey

        val src: Source = from ?: when (sourceMode) {
            SourceMode.IMAGE -> image!!.let { Source.Image(it.uri, it.name) }
            SourceMode.FOLDER -> Source.Folder(folder!!)
            SourceMode.MULTI -> Source.Multi(multi.map { it.folder })
            SourceMode.VIDEO -> video!!.let { Source.Video(it.uri, it.name, regions[0].normalized(), regions.drop(1).map { m -> m.normalized() }) }
        }
        val e = engine
        val req = JobRequest(
            source = src,
            output = output,
            engine = e,
            geminiKey = geminiKey.trim(),
            openRouterKey = openRouterKey.trim(),
            visionKey = visionKey.trim(),
            visionDocument = visionDocument,
            visionModel = visionModel,
            geminiModel = geminiModel.trim(),
            openRouterModel = openRouterModel.trim(),
            thinking = thinking,
            workers = s.workersFor(e),
            retries = s.retries,
            cleanMode = s.cleanModeFor(e),
            mergeMode = s.mergeModeFor(e),
            stripDiacritics = s.stripDiacritics,
            bom = s.bom,
            crlf = s.crlf,
            overwrite = s.overwrite,
            rtlMode = s.rtlMode,
            resume = s.resume,
            lensLanguage = s.lensLanguage,
            lensRegion = s.lensRegion,
            bridgeMs = s.bridgeMs,
            videoMode = s.videoMode,
            topAtTop = topAtTop,
            textsInMiddle = textsInMiddle,
            markUnread = markUnread && e.isClassicOcr,
            processing = s.processing,
            darkLines = s.darkLines,
            wanted = wanted,
            deleteImagesAfter = s.imagesAfter == com.abdulrahman.hardsubocr.data.ImagesAfter.DELETE,
            lang = s.subLang,
            profile = s.profileFor(e),
            enhance = s.enhanceFor(e),
            reading = s.readingFor(e),
            mediaHigh = true,
            stabilize = s.stabilizeFor(e),
            // a local model has its own cross-check switch (off by default: LocalModels.kt)
            aiCrossCheck = if (e == EngineKind.LOCAL) local.crossCheck else aiCrossCheck,
            localModel = if (e == EngineKind.LOCAL) local.effective else null,
            localRuntime = local.runtime,
            localServerUrl = local.serverUrl.trim(),
            localServerModel = local.serverModel.trim(),
            localServerKey = if (e == EngineKind.LOCAL) local.serverKey.trim() else ""
        )
        JobManager.start(ctx, req)
    }

    fun stop() = JobManager.stop()

    fun dismissResult() = JobManager.dismiss()

    // ================================================================== results
    fun outputs(): List<JobOutput> = when (val st = job.value) {
        is JobState.Done -> st.outputs
        is JobState.Error -> st.outputs
        else -> emptyList()
    }

    /** A job's result in the editor. */
    fun openInEditor(index: Int) {
        val o = outputs().getOrNull(index) ?: return
        syncOnOpen = false
        editor.openResult(index, o)
        // 3.0.28: a result read from a video opens with that video in the player
        if (sourceMode == SourceMode.VIDEO) video?.let { editor.linkVideo(it.uri, it.name) }
    }

    /** The editor wrote its file: a result it came from is kept in step, and it is said. */
    fun editorSaved(uri: Uri, entries: List<SubEntry>) {
        val i = editor.jobIndex
        val o = i?.let { outputs().getOrNull(it) }
        // (a result is a SubRip file: written in another format from here, it is another file)
        if (i != null && o != null && editor.format == com.abdulrahman.hardsubocr.core.SubFormat.SUBRIP) JobManager.replaceOutput(i, o.copy(uri = uri, entries = entries, partial = false))
        message = "✓ تم حفظ ${Words.file(editor.fileName)}"
    }

    /** Saves the editor's file; false when a «save as» is needed. */
    fun saveEditor(): Boolean =
        editor.save(onSaved = { u, e -> editorSaved(u, e) }, onError = { message = it })

    private fun srtBytes(entries: List<SubEntry>) = Srt.bytes(entries, s.bom, s.crlf, s.rtlMode)

    /** Saves [index] (edited entries if the editor is open on it). Returns false when a "save as" is needed. */
    fun saveOutput(index: Int): Boolean {
        val o = outputs().getOrNull(index) ?: return true
        val entries = o.entries
        val bytes = srtBytes(entries)
        return try {
            val uri = when {
                o.uri != null && Saf.overwrite(ctx, o.uri, bytes) -> o.uri
                o.folderForSave != null -> Saf.writeFile(ctx, o.folderForSave, "${o.name}.srt", Saf.SRT_MIME, bytes, true)
                output != null -> Saf.writeFile(ctx, output!!, "${o.name}.srt", Saf.SRT_MIME, bytes, true)
                else -> return false
            }
            JobManager.replaceOutput(
                index, o.copy(uri = uri, entries = entries, partial = false, savedIn = o.folderForSave?.name ?: output?.name)
            )
            message = "✓ تم حفظ ${o.name}.srt"
            true
        } catch (e: Exception) {
            message = "تعذر الحفظ: ${e.message}"
            true
        }
    }

    fun saveOutputAs(index: Int, target: Uri?) {
        target ?: return
        val o = outputs().getOrNull(index) ?: return
        val entries = o.entries
        if (Saf.overwrite(ctx, target, srtBytes(entries))) {
            JobManager.replaceOutput(index, o.copy(uri = target, entries = entries, partial = false))
            message = "✓ تم الحفظ"
        } else message = "تعذر الحفظ في الملف المختار"
    }

    // ================================================================== settings helpers
    fun clearResumeCache() {
        val n = FileOcrCache.clearAll(ctx)
        message = if (n == 0) "ذاكرة الاستئناف فارغة" else "تم مسح ذاكرة الاستئناف (${Words.count(n, "ملف واحد", "ملفان", "ملفات", "ملفًا", "ملف")})"
        bumpSettings()
    }

    fun cacheSizeLabel(): String {
        val n = FileOcrCache.fileCount(ctx)
        return sizeLabel(FileOcrCache.sizeBytes(ctx)) + if (n > 0) " • " + Words.count(n, "مهمة واحدة", "مهمتان", "مهام", "مهمة", "مهمة") else ""
    }

    private fun sizeLabel(b: Long): String =
        if (b < 1024 * 1024) "${(b + 1023) / 1024} KB" else "%.1f MB".format(java.util.Locale.US, b / 1048576.0)

    // ================================================================== working with the screen off
    /** 3.0.14: the last job the phone froze or put to sleep with the screen off (BackgroundWatch). */
    var backgroundStall by mutableStateOf(com.abdulrahman.hardsubocr.job.BackgroundWatch.Report.decode(s.backgroundStall))
        private set

    /** The extraction tab comes back: what the service noted while the app was away. */
    fun refreshBackground() {
        backgroundStall = com.abdulrahman.hardsubocr.job.BackgroundWatch.Report.decode(s.backgroundStall)
        backgroundCardOff = s.backgroundCardOff
    }

    /** The extraction tab's card about the screen off: shown until it is put away or all is set. */
    var backgroundCardOff by mutableStateOf(s.backgroundCardOff)
        private set

    fun hideBackgroundCard() {
        backgroundCardOff = true; s.backgroundCardOff = true
        backgroundStall = null; s.backgroundStall = ""
    }

    /** Tests only: the first-run card shown or not, whatever an earlier test left in the settings. */
    /** A folder of pictures chosen, for the pictures of a ready extraction tab (not saved in the settings). */
    @androidx.annotation.VisibleForTesting
    internal fun setFolderForTest(f: FolderRef, images: Int) {
        sourceMode = SourceMode.FOLDER
        folder = f
        folderImages = images
    }

    @androidx.annotation.VisibleForTesting
    internal fun setFilmForTest(film: PickedFile, info: VideoInfo, out: FolderRef, was: Before?) {
        sourceMode = SourceMode.VIDEO
        video = film; videoInfo = info; output = out
        before = was
        beforeForTest = true
    }
    private var beforeForTest = false

    @androidx.annotation.VisibleForTesting
    internal fun setBackgroundCardForTest(off: Boolean) {
        backgroundCardOff = off; s.backgroundCardOff = off
    }

    // ================================================================== diagnostic log
    var diagnostics by mutableStateOf(s.diagnostics)
        private set

    fun setDiagnosticsOn(on: Boolean) {
        diagnostics = on; s.diagnostics = on
        DiagLog.enabled = on
        if (on) DiagLog.section("تفعيل السجل")
    }

    fun diagSizeLabel(): String = sizeLabel(DiagLog.sizeBytes())

    fun diagFileName(): String =
        "HardSubOCR_diagnostics_" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date()) + ".txt"

    private fun diagBytes(): ByteArray = DiagLog.export(ctx.deviceInfo())

    /** «حفظ»: writes the log where the user chose (Storage Access Framework). */
    fun saveDiagnostics(target: Uri?) {
        target ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { Saf.overwrite(ctx, target, diagBytes()) }.getOrDefault(false) }
            message = if (ok) "✓ تم حفظ ملف التشخيص" else "تعذر حفظ ملف التشخيص"
        }
    }

    /** «مشاركة»: a copy in the app's cache, shared through a content:// link. */
    fun shareDiagnostics(context: android.content.Context) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(ctx.cacheDir, "export").apply { mkdirs() }
                    val f = java.io.File(dir, diagFileName())
                    f.writeBytes(diagBytes())
                    androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                }.getOrNull()
            }
            if (uri == null) {
                message = "تعذر تجهيز ملف التشخيص"; return@launch
            }
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, "HardSub OCR — ملف التشخيص")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(android.content.Intent.createChooser(i, "إرسال ملف التشخيص")) }
                .onFailure { message = "لا يوجد تطبيق للمشاركة" }
        }
    }

    fun clearDiagnostics() {
        DiagLog.clear()
        message = "تم مسح سجل التشخيص"
        bumpSettings()
    }

    fun mergeLabel(c: Choice): String = when (c) {
        Choice.AUTO -> "تلقائي (حسب المحرك)"
        Choice.PRO -> "دمج التكرار"
        Choice.STRICT_OR_PRECISE -> "دمج الانقسام فقط"
        Choice.NONE -> "بلا دمج"
    }

}
