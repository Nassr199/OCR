package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abdulrahman.hardsubocr.core.AiConsensus
import com.abdulrahman.hardsubocr.core.AiUsage
import com.abdulrahman.hardsubocr.core.HfRepo
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalAnswer
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.LocalAccel
import com.abdulrahman.hardsubocr.core.LocalDetail
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalPresets
import com.abdulrahman.hardsubocr.core.LocalPromptMode
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.data.LocalModelStore
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.job.JobManager
import com.abdulrahman.hardsubocr.job.LocalJob
import com.abdulrahman.hardsubocr.net.Net
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * 3.0.46: the state of the «محلي» engine panel — the models brought in, the one chosen, where it runs, a model
 * coming in (copied from the phone or downloading) and the model test. Kept apart from MainViewModel; the panel
 * reads it through vm.local.
 */
class LocalModelsUi(
    private val context: Context,
    private val s: Settings,
    private val scope: CoroutineScope,
    private val say: (String) -> Unit
) {
    val store = LocalModelStore(context)

    var models by mutableStateOf(s.localModels)
        private set
    var selectedId by mutableStateOf(s.localModelId)
        private set
    var runtime by mutableStateOf(if (LlmNative.available) s.localRuntime else LocalRuntime.SERVER)
        private set
    var serverUrl by mutableStateOf(s.localServerUrl)
        private set
    var serverModel by mutableStateOf(s.localServerModel)
        private set
    var serverKey by mutableStateOf(s.localServerKey)
        private set
    var crossCheck by mutableStateOf(s.localCrossCheck)
        private set
    var accel by mutableStateOf(s.localAccel)
        private set
    var accelFailed by mutableStateOf(s.localAccelFailed)
        private set
    var serverPreset by mutableStateOf(s.localServerPreset)
        private set
    var serverPrompt by mutableStateOf(s.localServerPrompt)
        private set
    var serverCustom by mutableStateOf(s.localServerCustom)
        private set

    /** Copying or checking a model: what is being done and how far (0..1), or null. */
    var work by mutableStateOf<String?>(null)
        private set
    var workFraction by mutableStateOf(0f)
        private set
    private var workJob: Job? = null

    /** One file of a pair, picked alone: the panel asks for the other one. */
    var pending by mutableStateOf<LocalModelStore.Picked?>(null)
        private set

    var download by mutableStateOf(LocalModelStore.Download.parse(s.localDownload))
        private set
    var downloadDone by mutableStateOf(0L)
        private set
    var downloadTotal by mutableStateOf(0L)
        private set
    /** 3.0.49: paused by the user; the speed (MB/s) and connections open while it runs. */
    var downloadPaused by mutableStateOf(download?.paused == true)
        private set
    var downloadSpeed by mutableStateOf(0.0)
        private set
    var downloadConnections by mutableStateOf(0)
        private set
    private var poll: Job? = null

    // ------------------------------------------------------------------ 3.0.49: a model from a Hugging Face repository

    var hfLoading by mutableStateOf(false)
        private set
    var hfListing by mutableStateOf<HfRepo.Listing?>(null)
        private set
    var hfError by mutableStateOf<String?>(null)
        private set
    var hfModel by mutableStateOf<HfRepo.Entry?>(null)
    var hfVision by mutableStateOf<HfRepo.Entry?>(null)
    private var hfJob: Job? = null

    /** Reads the repository's file list ([HfRepo]): the model files to choose from and the vision file, or why not. */
    fun hfLookup(input: String) {
        val parsed = HfRepo.parse(input)
        hfListing = null; hfModel = null; hfVision = null
        if (parsed == null) { hfError = "اكتب اسم المستودع مثل unsloth/Qwen3-VL-8B-Instruct-GGUF أو الصق رابطه من Hugging Face"; return }
        val (repo, rev) = parsed
        hfError = null
        hfLoading = true
        hfJob?.cancel()
        hfJob = scope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    val req = okhttp3.Request.Builder().url(HfRepo.treeUrl(repo, rev)).header("Accept", "application/json").build()
                    Net.client.newCall(req).execute().use { r ->
                        when (r.code) {
                            200 -> r.body?.string().orEmpty()
                            401, 403, 404 -> throw IllegalStateException("لم يُعثر على المستودع «$repo»، أو أنه خاص أو مقيّد بإذن على Hugging Face")
                            else -> throw IllegalStateException("ردّ Hugging Face بالرمز ${r.code}")
                        }
                    }
                }
                val l = HfRepo.listing(repo, rev, HfRepo.entries(json))
                val problem = HfRepo.problem(l)
                hfListing = l
                hfError = problem
                if (problem == null) {
                    hfModel = HfRepo.defaultModel(l, HfRepo.pastedFile(input))
                    hfVision = l.vision.firstOrNull()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                hfError = e.message
            } catch (e: Exception) {
                hfError = "تعذّر الاتصال بـ Hugging Face: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                hfLoading = false
            }
        }
    }

    fun hfReset() { hfJob?.cancel(); hfLoading = false; hfListing = null; hfError = null; hfModel = null; hfVision = null }

    /** Downloads the chosen model file and vision file, each checked against the SHA-256 Hugging Face lists. */
    fun hfDownload(): String? {
        val l = hfListing ?: return "ابحث عن المستودع أولاً"
        val m = hfModel ?: return "اختر ملف النموذج"
        val v = hfVision ?: return "لا يوجد ملف رؤية"
        val fa = LocalModelStore.safeName(m.name, "model.gguf")
        var fb = LocalModelStore.safeName(v.name, "mmproj.gguf")
        if (fb == fa) fb = "mmproj-$fb"
        val id = "h-" + LocalModelStore.hex(java.security.MessageDigest.getInstance("SHA-256").digest("${l.repo}@${l.revision}:${m.path}+${v.path}".toByteArray())).take(12)
        val name = l.repo.substringAfter('/').removeSuffix("-GGUF").removeSuffix("-gguf") + (m.quant.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")
        startDownload(id, name, null, listOf(HfRepo.fileUrl(l.repo, l.revision, m.path), HfRepo.fileUrl(l.repo, l.revision, v.path)),
            listOf(fa, fb), listOf(m.sha256, v.sha256), listOf(m.size, v.size))
        hfReset()
        return null
    }

    /** The model test's result; 3.0.48: [details] is the technical report (copyable) for the phone's model. */
    class Test(val ok: Boolean, val text: String, val details: String = "")

    var test by mutableStateOf<Test?>(null)
        private set
    var testing by mutableStateOf(false)
        private set

    init {
        // models whose files are gone (cleared storage) leave the list
        val present = models.filter { store.filesOf(it) != null }
        if (present.size != models.size) save(present)
        // a paused download stays paused across app restarts (its progress read from its pieces on disk)
        if (download != null) watchDownload()
    }

    val selected: LocalModel? get() = models.firstOrNull { it.id == selectedId }

    /**
     * The model a job reads with: on the phone the one chosen among those brought in; on a server, the model the
     * server holds, described by its name there and what kind it is (a known model's instructions, or the AI
     * engines' instruction for any other) — its files are not needed on the phone.
     */
    val effective: LocalModel?
        get() = when (runtime) {
            LocalRuntime.DEVICE -> selected
            LocalRuntime.SERVER -> {
                val p = LocalPresets.find(serverPreset)
                LocalModel(
                    id = "server:" + serverModel.trim().ifEmpty { p?.id ?: "model" },
                    name = serverModel.trim().ifEmpty { p?.name ?: "نموذج الخادم" },
                    modelFile = "", mmprojFile = "", modelBytes = 0, mmprojBytes = 0,
                    preset = p?.id, promptMode = serverPrompt, customPrompt = serverCustom
                )
            }
        }

    /** Ready to read: a model chosen, and where it runs set up. */
    val ready: Boolean get() = notReady() == null

    /** Why it cannot start yet, in words, or null. */
    fun notReady(): String? = when (runtime) {
        LocalRuntime.DEVICE -> when {
            !LlmNative.available -> "تشغيل النماذج على الجوال يحتاج معالجًا 64 بت (ARM64) — اختر «على خادم»"
            selected == null -> "أضِف نموذجًا محليًا أولاً من قسم «محلي»"
            else -> null
        }
        LocalRuntime.SERVER -> if (serverUrl.isBlank()) "أدخل عنوان الخادم أولاً في قسم «محلي»" else null
    }

    private fun save(list: List<LocalModel>) {
        models = list
        s.localModels = list
        if (list.none { it.id == selectedId }) choose(list.firstOrNull()?.id ?: "")
    }

    private fun update(m: LocalModel) = save(models.map { if (it.id == m.id) m else it })

    fun choose(id: String) {
        selectedId = id; s.localModelId = id
        test = null
    }

    fun chooseRuntime(r: LocalRuntime) {
        if (r == LocalRuntime.DEVICE && !LlmNative.available) return
        runtime = r; s.localRuntime = r
        test = null
    }

    fun changeServerUrl(v: String) { serverUrl = v; s.localServerUrl = v; test = null }
    fun changeServerModel(v: String) { serverModel = v; s.localServerModel = v; test = null }
    fun changeServerKey(v: String) { serverKey = v; s.localServerKey = v; test = null }
    fun chooseCrossCheck(on: Boolean) { crossCheck = on; s.localCrossCheck = on }

    /** Where the phone's model computes; choosing a device again forgets that it failed once. */
    fun chooseAccel(a: LocalAccel) {
        accel = a; s.localAccel = a
        accelFailed = false; s.localAccelFailed = false
        test = null
    }

    /** The device's name in words. */
    fun deviceName(device: String): String {
        val base = device.substringBefore(" (")
        val name = when {
            base.startsWith("HTP") -> "المعالج العصبي (Hexagon)"
            base.startsWith("GPU") || base.contains("OpenCL", true) || base.contains("Vulkan", true) -> "المعالج الرسومي"
            base == "CPU" -> "المعالج المركزي"
            else -> base
        }
        val why = device.substringAfter(" (", "").removeSuffix(")")
        return if (why.isEmpty()) name else "$name (تعذّر المطلوب: $why)"
    }

    fun chooseDetail(d: LocalDetail) { selected?.let { update(it.copy(detail = d)) }; test = null }

    fun chooseServerPreset(id: String) { serverPreset = id; s.localServerPreset = id; test = null }

    /** The instruction's form: of the model chosen on the phone, or of the server's model. */
    val promptMode: LocalPromptMode get() = if (runtime == LocalRuntime.SERVER) serverPrompt else selected?.promptMode ?: LocalPromptMode.AS_WRITTEN
    val customPrompt: String get() = if (runtime == LocalRuntime.SERVER) serverCustom else selected?.customPrompt.orEmpty()

    fun choosePrompt(p: LocalPromptMode) {
        if (runtime == LocalRuntime.SERVER) { serverPrompt = p; s.localServerPrompt = p } else selected?.let { update(it.copy(promptMode = p)) }
        test = null
    }

    fun setCustomPrompt(t: String) {
        if (runtime == LocalRuntime.SERVER) { serverCustom = t; s.localServerCustom = t } else selected?.let { update(it.copy(customPrompt = t)) }
        test = null
    }

    fun delete(m: LocalModel) {
        if (JobManager.isRunning && s.engine == com.abdulrahman.hardsubocr.core.EngineKind.LOCAL) { say("أوقف الاستخراج أولاً"); return }
        com.abdulrahman.hardsubocr.llm.LlmClient.releaseAll(context)
        store.delete(m)
        save(models.filter { it.id != m.id })
        say("حُذف «${m.name}» من الجوال")
    }

    // ------------------------------------------------------------------ from the phone

    /** Files picked on the phone: their headers decide which is the model and which the vision file. */
    fun importPicked(uris: List<Uri>) {
        if (uris.isEmpty() || work != null) return
        workJob = scope.launch {
            work = "فحص الملفات…"; workFraction = 0f
            try {
                val picked = uris.take(3).map { store.inspect(it) }
                val bad = picked.firstOrNull { it.header == null }
                if (bad != null) { say("«${bad.name}»: ${bad.error ?: "ليس ملف GGUF"}"); return@launch }
                val all = picked + listOfNotNull(pending)
                val model = all.firstOrNull { !it.header!!.isVisionProjector }
                val mmproj = all.firstOrNull { it.header!!.isVisionProjector }
                when {
                    model != null && mmproj != null -> {
                        pending = null
                        work = "نسخ «${model.name}»…"
                        val m = store.importPair(model, mmproj) { workFraction = it }
                        save(models.filter { it.id != m.id } + m)
                        choose(m.id)
                        say("✓ أُضيف «${m.name}» — جرّبه بزر «تجربة النموذج»")
                    }
                    model != null -> { pending = model; say("هذا ملف النموذج. اختر الآن ملف الرؤية الخاص به (mmproj)") }
                    else -> { pending = mmproj; say("هذا ملف الرؤية (mmproj). اختر الآن ملف النموذج نفسه") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("تعذّرت إضافة النموذج: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                work = null
            }
        }
    }

    fun dropPending() { pending = null }

    fun cancelWork() { workJob?.cancel() }

    // ------------------------------------------------------------------ downloads

    fun downloadPreset(p: LocalPresets.Preset) {
        startDownload(p.id, p.name, p.id, listOf(p.model.url, p.mmproj.url), listOf(p.model.name, p.mmproj.name), listOf(p.model.sha256, p.mmproj.sha256), listOf(p.model.bytes, p.mmproj.bytes))
    }

    /** Two links: the model file and its vision file (Hugging Face page links are turned into the files' links). */
    fun downloadLinks(modelUrl: String, mmprojUrl: String): String? {
        val a = LocalModelStore.fileLink(modelUrl)
        val b = LocalModelStore.fileLink(mmprojUrl)
        if (!a.startsWith("https://") || !b.startsWith("https://")) return "الرابطان يبدآن بـ https://"
        if (a == b) return "الرابطان متطابقان: يلزم ملف النموذج وملف الرؤية"
        val fa = LocalModelStore.safeName(Uri.parse(a).lastPathSegment ?: "", "model.gguf")
        var fb = LocalModelStore.safeName(Uri.parse(b).lastPathSegment ?: "", "mmproj.gguf")
        if (fb == fa) fb = "mmproj-$fb"
        val id = "u-" + LocalModelStore.hex(java.security.MessageDigest.getInstance("SHA-256").digest((a + "\n" + b).toByteArray())).take(12)
        startDownload(id, fa.removeSuffix(".gguf"), null, listOf(a, b), listOf(fa, fb), listOf("", ""), listOf(0L, 0L))
        return null
    }

    private fun startDownload(id: String, name: String, preset: String?, urls: List<String>, files: List<String>, sha: List<String>, sizes: List<Long>) {
        if (download != null) { say("يوجد تنزيل جارٍ"); return }
        try {
            val d = store.startDownload(id, name, preset, urls, files, sha, sizes)
            download = d; s.localDownload = d.ser()
            downloadDone = 0; downloadTotal = sizes.sum(); downloadPaused = false; downloadSpeed = 0.0; downloadConnections = 0
            watchDownload()
        } catch (e: Exception) {
            say("تعذّر بدء التنزيل: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun cancelDownload() {
        val d = download ?: return
        poll?.cancel()
        store.cancel(d)
        download = null; s.localDownload = null
        downloadPaused = false
        say("أُلغي التنزيل")
    }

    /** 3.0.49: stops the download and keeps what it has; [resumeDownload] continues from there. */
    fun pauseDownload() {
        val d = download ?: return
        if (!d.inApp || downloadPaused) return
        store.pause(d)
        downloadPaused = true
        downloadSpeed = 0.0; downloadConnections = 0
        downloadDone = runCatching { store.doneOnDisk(d) }.getOrDefault(downloadDone)
        watchDownload()
    }

    fun resumeDownload() {
        val d = download ?: return
        if (!downloadPaused) return
        store.resume(d)
        downloadPaused = false
        watchDownload()
    }

    private fun watchDownload() {
        poll?.cancel()
        poll = scope.launch {
            var lastDone = -1L
            var lastAt = 0L
            while (isActive) {
                val d = download ?: break
                val st = withContext(Dispatchers.IO) { runCatching { store.state(d) }.getOrNull() }
                if (st != null && st.cancelled) {
                    // cancelled from the notification
                    download = null
                    downloadPaused = false
                    say("أُلغي التنزيل")
                    break
                }
                if (st != null && st.paused) {
                    lastDone = -1L
                    downloadPaused = true
                    downloadSpeed = 0.0; downloadConnections = 0
                    downloadDone = st.done
                    if (st.total > 0) downloadTotal = st.total
                    delay(1500)
                    continue
                }
                if (st != null && downloadPaused) downloadPaused = false   // resumed from the notification
                if (st != null) {
                    val now = System.currentTimeMillis()
                    if (lastDone >= 0 && now > lastAt && st.done >= lastDone) {
                        val inst = (st.done - lastDone) / 1048576.0 / ((now - lastAt) / 1000.0)
                        downloadSpeed = if (downloadSpeed <= 0.0) inst else downloadSpeed * 0.7 + inst * 0.3
                    }
                    lastDone = st.done; lastAt = now
                    downloadConnections = st.connections
                    downloadDone = st.done
                    if (st.total > 0) downloadTotal = st.total
                    if (st.failed != null) {
                        store.cancel(d)
                        download = null; s.localDownload = null
                        say("توقف التنزيل: ${st.failed}")
                        break
                    }
                    if (st.finished) {
                        work = "التحقق من الملفين…"; workFraction = 0f
                        try {
                            val m = store.finishDownload(d) { workFraction = it }
                            save(models.filter { it.id != m.id } + m)
                            choose(m.id)
                            say("✓ اكتمل تنزيل «${m.name}» وتحقق من سلامته — جرّبه بزر «تجربة النموذج»")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            say("تعذّر تجهيز النموذج: ${e.message ?: e.javaClass.simpleName}")
                        } finally {
                            work = null
                            download = null; s.localDownload = null
                        }
                        break
                    }
                }
                delay(700)
            }
        }
    }

    // ------------------------------------------------------------------ the model test

    /** Reads a line the app draws, the way a job reads, and says what it read and how long it took. */
    fun runTest() {
        if (testing) return
        notReady()?.let { test = Test(false, it); return }
        if (JobManager.isRunning) { test = Test(false, "أوقف الاستخراج أولاً"); return }
        val m = effective ?: return
        testing = true
        test = null
        scope.launch {
            val t0 = System.currentTimeMillis()
            try {
                val engine = LocalJob.engine(context, Net.transport, m, runtime, serverUrl, serverModel, serverKey, 1, s.subLang, AiUsage())
                val img = withContext(Dispatchers.Default) { LocalJob.sample() }
                val onPhone = runtime == LocalRuntime.DEVICE
                // 3.0.48: on the phone the first reading also loads the model and prepares the device (the GPU builds its
                // programs the first time): the speed is the second reading's, timed stage by stage
                val first = withTimeout(300_000) { engine.recognize(img) }
                val firstSec = (System.currentTimeMillis() - t0) / 1000.0
                val warm = engine.last
                // a copy of the picture: the engine answers the same picture object from its memory without reading
                // it (3.0.48 showed the first reading twice), and the second reading must really run
                val again = PreparedImage(img.bytes.copyOf(), img.mime, img.width, img.height, img.name)
                val text = if (onPhone) withTimeout(300_000) { engine.recognize(again) } else first
                val a = engine.last
                var timing: String
                val details: String
                if (onPhone && a != null && a.encodeMs + a.genMs > 0) {
                    val readSec = (a.encodeMs + a.genMs) / 1000.0
                    val where = engine.device.takeIf { it.isNotEmpty() }?.let { " على ${deviceName(it)}" }.orEmpty()
                    timing = "زمن القراءة ${fmt(readSec)} ث$where" +
                        "\nترميز الصورة ${fmt(a.visionMs / 1000.0)} ث · قراءة رموزها ${fmt(a.imageDecodeMs / 1000.0)} ث · الكتابة ${fmt(a.genMs / 1000.0)} ث (${a.outTokens} رمز)" +
                        "\nأول قراءة مع تحميل النموذج وتهيئته ${fmt(firstSec)} ث، وتحدث مرة واحدة في كل مهمة"
                    engine.fellBack?.let { timing += "\n⚠️ تعذّرت القراءة على ${it.substringBefore(':')}، فعمل النموذج على المعالج المركزي" }
                    details = testReport(engine.device, a, warm, firstSec) + (engine.fellBack?.let { "\nfallback to CPU — $it" } ?: "")
                } else {
                    timing = "${fmt(firstSec)} ث"
                    details = ""
                }
                val same = AiConsensus.key(text) == AiConsensus.key(LocalJob.SAMPLE_TEXT)
                test = when {
                    text.isBlank() -> Test(false, "⚠️ يعمل النموذج لكنه لم يقرأ نصًا في صورة التجربة «${LocalJob.SAMPLE_TEXT}»\n$timing", details)
                    text.trim() == LocalJob.SAMPLE_TEXT -> Test(true, "✓ قرأ «$text» كما كُتبت\n$timing", details)
                    // the same letters; the tashkeel or the spacing differ (as the cross-check compares readings)
                    same -> Test(true, "✓ قرأ «$text»: الحروف صحيحة والتشكيل مختلف عن «${LocalJob.SAMPLE_TEXT}»\n$timing", details)
                    else -> Test(false, "⚠️ قرأ «${text.replace('\n', ' ').take(80)}» والمكتوب «${LocalJob.SAMPLE_TEXT}»\n$timing", details)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                test = Test(false, "✖ " + (e.message ?: e.javaClass.simpleName))
                accelFailed = s.localAccelFailed
            } finally {
                testing = false
                if (runtime == LocalRuntime.DEVICE && !JobManager.isRunning) com.abdulrahman.hardsubocr.llm.LlmClient.releaseAll(context)
            }
        }
    }

    private fun fmt(v: Double) = "%.1f".format(java.util.Locale.US, v)

    /** 3.0.48: the model test's technical report: the device, the threads, each stage's time, and llama.cpp's load report. */
    private fun testReport(device: String, a: LocalAnswer, warm: LocalAnswer?, firstSec: Double): String = buildString {
        appendLine("HardSub OCR ${com.abdulrahman.hardsubocr.BuildConfig.VERSION_NAME} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
        appendLine("SoC: ${if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else android.os.Build.HARDWARE}")
        appendLine("model: ${effective?.name.orEmpty()} · accelerator: ${accel.key} · device: $device · threads: ${LocalModelStore.threads()}")
        appendLine("reading 2: encode ${a.encodeMs} ms (vision ${a.visionMs} · picture tokens ${a.imageDecodeMs}) · write ${a.genMs} ms · tokens: picture ${a.imageTokens}, prompt ${a.promptTokens}, answer ${a.outTokens}")
        if (warm != null) appendLine("reading 1: encode ${warm.encodeMs} ms (vision ${warm.visionMs} · picture tokens ${warm.imageDecodeMs}) · write ${warm.genMs} ms · with load ${"%.2f".format(java.util.Locale.US, firstSec)} s")
        val notes = com.abdulrahman.hardsubocr.llm.LlmClient.loadNotes.trim()
        if (notes.isNotEmpty()) { appendLine("— llama.cpp —"); append(notes) }
    }

    /** The app's screenshots on the JVM only: the panel's states without files, downloads or a model. */
    internal fun preview(
        models: List<LocalModel> = emptyList(), selected: String = "", runtime: LocalRuntime = LocalRuntime.DEVICE,
        download: LocalModelStore.Download? = null, done: Long = 0, total: Long = 0, test: Test? = null,
        accel: LocalAccel = LocalAccel.AUTO, accelFailed: Boolean = false,
        paused: Boolean = false, speed: Double = 0.0, connections: Int = 0, hf: HfRepo.Listing? = null
    ) {
        poll?.cancel()
        this.downloadPaused = paused
        this.downloadSpeed = speed
        this.downloadConnections = connections
        this.hfListing = hf
        this.hfError = hf?.let { HfRepo.problem(it) }
        this.hfModel = hf?.let { HfRepo.defaultModel(it, null) }
        this.hfVision = hf?.vision?.firstOrNull()
        this.accel = accel
        this.accelFailed = accelFailed
        this.models = models
        this.selectedId = selected
        this.runtime = runtime
        this.download = download
        this.downloadDone = done
        this.downloadTotal = total
        this.pending = null
        this.work = null
        this.test = test
    }
}
