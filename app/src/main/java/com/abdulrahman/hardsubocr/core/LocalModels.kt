package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

/**
 * 3.0.46: local models — a vision-language model the user brings into the app (two GGUF files: the model and its
 * vision file), read on the phone (llama.cpp, [LlmNative]) or on a server of the user's own (llama-server, LM Studio,
 * Ollama: an OpenAI-compatible /v1/chat/completions).
 *
 * A local model is an AI engine as far as the app is concerned, and follows the AI engines' rules: it reads the
 * original picture (AndroidImagePreparer), its readings get the AI cleaning and merging and the diacritics guard
 * (Settings.profileFor → AiProfile.V26), the cross-check reads each image from two pictures when it is on
 * ([AiConsensus]), and an answer the model did not finish is never written as the subtitle ([AiFinish]). What
 * differs is only what must: its instruction is the model's own when it has one (Nuqta's), the AI engines'
 * otherwise; on the phone one picture is read at a time.
 */

/** Where a local model runs. */
enum class LocalRuntime { DEVICE, SERVER }

/**
 * 3.0.47: where the phone's model computes. AUTO: the NPU (Hexagon) if the phone has one, else the GPU (Adreno,
 * OpenCL), else the CPU — a device that cannot load the model hands it to the next one; after a device ended the
 * model's process, AUTO stays on the CPU until the user asks for that device again.
 */
enum class LocalAccel(val key: String) { AUTO("auto"), CPU("cpu"), GPU("gpu"), NPU("npu") }

/**
 * What the model is told: as the subtitle is written (the default), or the user's own words. 3.0.47: «بلا تشكيل»
 * (BARE) is gone — the subtitle is read as written; a model saved with it reads «كما كُتبت» (an unknown name).
 */
enum class LocalPromptMode { AS_WRITTEN, CUSTOM }

/**
 * The picture's size as the model sees it, in its image tokens (the model's own minimum is ignored: Nuqta's files
 * enlarge everything to about 1 MP). Measured with Nuqta 0.8B on 24 subtitle pictures of real episodes (2026-12-17,
 * 2 x86 cores): FAST (~186–273 tokens) 3.1 s a picture, 10 of 24 read as BALANCED did and most of the rest worse;
 * BALANCED (~414–441) 5.9 s, nothing written on a picture without text; FINE (~1100) 18.1 s, one word better, but a
 * sentence invented on a picture without text — as the model's own 1 MP default did.
 */
enum class LocalDetail(val minTokens: Int, val maxTokens: Int) {
    /** 3.0.47: the model file's own picture size (each family has its own: PaddleOCR-VL, Gemma 4…). */
    AUTO(0, 0),
    FAST(160, 1024),
    BALANCED(400, 1536),
    FINE(1024, 2560)
}

/** One local model: its files (in the app's models folder), what its headers say, and how it is read. */
data class LocalModel(
    val id: String,
    val name: String,
    val modelFile: String,
    val mmprojFile: String,
    val modelBytes: Long,
    val mmprojBytes: Long,
    val arch: String = "",
    val quant: String = "",
    /** SHA-256 of the model file: part of the resume-memory identity (another file, other readings). */
    val sha256: String = "",
    /** A known model ([LocalPresets]): its own instruction and its download. */
    val preset: String? = null,
    val thinks: Boolean = false,
    val promptMode: LocalPromptMode = LocalPromptMode.AS_WRITTEN,
    val customPrompt: String = "",
    /** The picture's size: a known model's measured one, else the model file's own. */
    val detail: LocalDetail = LocalPresets.find(preset)?.detail ?: LocalDetail.AUTO
) {
    val totalBytes: Long get() = modelBytes + mmprojBytes

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id); put("name", name); put("model", modelFile); put("mmproj", mmprojFile)
        put("modelBytes", modelBytes); put("mmprojBytes", mmprojBytes); put("arch", arch); put("quant", quant)
        put("sha256", sha256); preset?.let { put("preset", it) }; put("thinks", thinks)
        put("prompt", promptMode.name); put("custom", customPrompt); put("detail", detail.name)
    }

    companion object {
        fun fromJson(o: JsonObject): LocalModel? = runCatching {
            LocalModel(
                id = o.s("id")!!, name = o.s("name") ?: "?", modelFile = o.s("model")!!, mmprojFile = o.s("mmproj")!!,
                modelBytes = o.l("modelBytes") ?: 0, mmprojBytes = o.l("mmprojBytes") ?: 0,
                arch = o.s("arch").orEmpty(), quant = o.s("quant").orEmpty(), sha256 = o.s("sha256").orEmpty(),
                preset = o.s("preset"), thinks = o.b("thinks") ?: false,
                promptMode = o.s("prompt")?.let { n -> LocalPromptMode.entries.firstOrNull { it.name == n } } ?: LocalPromptMode.AS_WRITTEN,
                customPrompt = o.s("custom").orEmpty(),
                detail = o.s("detail")?.let { n -> LocalDetail.entries.firstOrNull { it.name == n } } ?: LocalPresets.find(o.s("preset"))?.detail ?: LocalDetail.AUTO
            )
        }.getOrNull()

        fun listToJson(list: List<LocalModel>): String = JsonArray(list.map { it.toJson() }).toString()

        fun listFromJson(text: String?): List<LocalModel> {
            if (text.isNullOrBlank()) return emptyList()
            val arr = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyList()
            return arr.mapNotNull { (it as? JsonObject)?.let(::fromJson) }
        }
    }
}

private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.l(k: String): Long? = (this[k] as? JsonPrimitive)?.content?.toLongOrNull()
private fun JsonObject.b(k: String): Boolean? = (this[k] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

/** Models the app knows: their files (at a fixed revision, so the hashes hold), sizes, hashes and instructions. */
object LocalPresets {
    class File(val name: String, val url: String, val bytes: Long, val sha256: String)

    class Preset(
        val id: String,
        val name: String,
        val note: String,
        val licence: String,
        val model: File,
        val mmproj: File,
        val asWritten: String,
        val english: String,
        /** Its instruction is a task name, not words about the text (PaddleOCR-VL: «OCR:»). */
        val taskPrompt: Boolean = false,
        /** The picture size measured best for it (the model file's own when not measured). */
        val detail: LocalDetail = LocalDetail.AUTO
    ) {
        val totalBytes: Long get() = model.bytes + mmproj.bytes
    }

    private const val NUQTA_REPO = "https://huggingface.co/SalahALHaismawi/Nuqta-Arabic-OCR-0.8B-GGUF/resolve/65f1372ac46f891145b453606af0659fd87e5913/"

    /**
     * Nuqta-Arabic-OCR 0.8B (Salah AlHaismawi, Mohamed Saleh Tulib, Ahmed ElSayed Mohamed Ibrahim; Apache-2.0):
     * Qwen3.5-0.8B trained for Arabic OCR; keeps the tashkeel printed on the page. Its own instructions, word for word.
     */
    val NUQTA_08B = Preset(
        id = "nuqta-0.8b-q4km",
        name = "Nuqta-Arabic-OCR 0.8B",
        note = "نموذج مفتوح للتعرّف على النص العربي، يحفظ التشكيل المطبوع",
        licence = "Apache-2.0",
        model = File("nuqta-ocr-0.8b-Q4_K_M.gguf", NUQTA_REPO + "nuqta-ocr-0.8b-Q4_K_M.gguf", 559_595_520L, "e68f6da1531330fa499e30f4b8d240936299ee6e1e2865dd01aa8ec482960f07"),
        mmproj = File("nuqta-ocr-0.8b-mmproj-f16.gguf", NUQTA_REPO + "nuqta-ocr-0.8b-mmproj-f16.gguf", 204_986_688L, "ca24aaf3a572147676411ba661f754eeadb66aa1daf8d133dc001e556370ed41"),
        asWritten = "Transcribe the Arabic text in this image exactly as written. Include only the diacritics (tashkeel) that are visible in the image.",
        english = "Transcribe the text in this image exactly as written.",
        // measured on 24 subtitle pictures of real episodes (2026-12-17): the model's own 1 MP invented text on
        // pictures without any; about 400 tokens did not, and read as well
        detail = LocalDetail.BALANCED
    )

    private const val PADDLE_REPO = "https://huggingface.co/PaddlePaddle/PaddleOCR-VL-1.8-GGUF/resolve/160d75aebaf1c56c6bd3b8b195e14d2a2b9b52a2/"

    /**
     * 3.0.47: PaddleOCR-VL 1.8 (PaddlePaddle / Baidu, Apache-2.0; December 2026): the 0.9B recognition model of the
     * PaddleOCR-VL pipeline, in GGUF by its authors. Its instruction is a task name — «OCR:» for text — and it reads
     * pictures at its own size.
     */
    val PADDLE_18 = Preset(
        id = "paddleocr-vl-1.8",
        name = "PaddleOCR-VL 1.8",
        note = "نموذج Baidu للتعرّف على النص في 109 لغات",
        licence = "Apache-2.0",
        model = File("PaddleOCR-VL-1.8-GGUF.gguf", PADDLE_REPO + "PaddleOCR-VL-1.8-GGUF.gguf", 935_768_736L, "01583c92c074f87c87b6b79f40097848fdc79c752eb312dd77dfed4af61414ac"),
        mmproj = File("PaddleOCR-VL-1.8-GGUF-mmproj.gguf", PADDLE_REPO + "PaddleOCR-VL-1.8-GGUF-mmproj.gguf", 881_770_560L, "7562bdda11508e21e988791409a01b2e65a7e7dd97d8ecd5baec475ec76ab567"),
        asWritten = "OCR:",
        english = "OCR:",
        taskPrompt = true,
        detail = LocalDetail.AUTO
    )

    val ALL = listOf(NUQTA_08B, PADDLE_18)

    fun find(id: String?): Preset? = ALL.firstOrNull { it.id == id }
}

/** The instruction a local model is given for [lang]. */
fun localPrompt(m: LocalModel, lang: SubLang): String {
    val preset = LocalPresets.find(m.preset)
    return when (m.promptMode) {
        LocalPromptMode.CUSTOM -> m.customPrompt.trim().ifEmpty { localPrompt(m.copy(promptMode = LocalPromptMode.AS_WRITTEN), lang) }
        LocalPromptMode.AS_WRITTEN -> when {
            lang == SubLang.ENGLISH -> preset?.english ?: Prompts.ENGLISH_PROMPT
            preset != null -> preset.asWritten
            // a model the app does not know: the AI engines' own subtitle instruction (v2.6)
            else -> Prompts.SUBTITLE_PROMPT
        }
    }
}

/** One answer of a local model. [finish]: "stop", "length", "repetition" or "cancelled". */
class LocalAnswer(
    val text: String,
    val finish: String,
    val promptTokens: Int = 0,
    val outTokens: Int = 0,
    val imageTokens: Int = 0,
    val encodeMs: Int = 0,
    val genMs: Int = 0,
    /** 3.0.48, the phone's model: of [encodeMs], the vision encoder and the language model on the picture's tokens. */
    val visionMs: Int = 0,
    val imageDecodeMs: Int = 0
)

/** Reads one picture with one instruction: on the phone or on a server. */
interface LocalRunner {
    /** Where, for the log: "على الجوال", or the server's address. */
    val where: String
    /** Pictures read at once: 1 on the phone (one model, one reading), the AI engines' number on a server. */
    val parallel: Int
    suspend fun read(image: PreparedImage, prompt: String, maxTokens: Int): LocalAnswer
}

/**
 * The phone's own model, in its own process (llm/LlmClient → llm/LlmService, ":llm"): loads a model, reads a
 * picture, stops a reading. A model that crashes there, or that the system kills for its memory, ends that process
 * only: the host then fails the reading with the reason (OcrError.Fatal), and the app goes on.
 */
interface LocalModelHost {
    /** Loads [config] unless it is what is loaded; the device used ("HTP0", "GPUOpenCL", "CPU (…)") or an error. */
    suspend fun load(config: LlmNative.Config): Result<String>
    suspend fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<LlmNative.Answer>
    /** Stops a reading in progress at its next step. */
    fun cancel()
}

/**
 * On the phone: the model is loaded at the first reading (and again only if its files or settings change), one
 * reading at a time. A stopped job stops the reading at its next step (the picture's encoding included).
 */
class LocalDeviceRunner(
    private val config: LlmNative.Config,
    private val host: LocalModelHost
) : LocalRunner {
    override val where = "على الجوال"
    override val parallel = 1

    /** The device the model runs on, once loaded (for the log and «تجربة النموذج»). */
    @Volatile var device: String = ""
        private set

    /**
     * 3.0.50: why the NPU or the GPU gave up and the model went on on the CPU, or null. A device that loads the model
     * but cannot read with it (3.0.49 on Hexagon v85: "ggml-hex: fastrpc_mmap failed" at every picture) no longer
     * fails the whole job: the picture is read again on the CPU, and the rest of the job stays there.
     */
    @Volatile var fellBack: String? = null
        private set
    @Volatile private var active: LlmNative.Config = config

    override suspend fun read(image: PreparedImage, prompt: String, maxTokens: Int): LocalAnswer = GATE.withLock {
        // the wait for the model is a coroutine's (a stopped job stops waiting at once); the reading itself is
        // stopped through the engine's own flag, and the gate is held until the engine has let go of the model
        coroutineScope {
            suspend fun once(cfg: LlmNative.Config): Result<LlmNative.Answer> {
                val work = async(Dispatchers.IO) {
                    device = host.load(cfg).getOrElse { throw it as? OcrError ?: OcrError.Fatal("تعذّر تحميل النموذج المحلي: ${it.message}") }
                    ensureActive()
                    // a thinking block is closed before the answer when the model's template has one (the engine checks)
                    host.read(image.bytes, prompt, maxTokens, thinkOff = true)
                }
                return try {
                    work.await()
                } catch (e: CancellationException) {
                    host.cancel()
                    throw e
                }
            }
            var r = once(active)
            val err = r.exceptionOrNull()
            if (err != null && err !is CancellationException && active.device != "cpu" && !device.startsWith("CPU") && isDeviceError(err.message)) {
                val was = if (device.startsWith("HTP")) "المعالج العصبي" else "المعالج الرسومي"
                fellBack = "$was: ${err.message?.take(160)}"
                DiagLog.w("ai", "${image.name}: $was could not read (${err.message}); the model goes on on the CPU for the rest of the job")
                active = active.copy(device = "cpu")
                r = once(active)
            }
            val a = r.getOrElse { throw it as? OcrError ?: OcrError.Failed("النموذج المحلي لم يقرأ الصورة: ${it.message}") }
            val finish = when (a.finish) {
                LlmNative.FINISH_STOP -> "stop"
                LlmNative.FINISH_LENGTH -> "length"
                LlmNative.FINISH_LOOP -> "repetition"
                else -> "cancelled"
            }
            LocalAnswer(a.text, finish, a.promptTokens, a.outTokens, a.imageTokens, a.encodeMs, a.genMs, a.visionMs, a.imageDecodeMs)
        }
    }

    companion object {
        /** One reading of the phone's model at a time, across jobs and the model test. */
        private val GATE = Mutex()

        /** An error that comes from the NPU's or the GPU's backend (not from the model or the picture). */
        fun isDeviceError(message: String?): Boolean {
            val m = message?.lowercase() ?: return false
            return listOf("ggml-hex", "fastrpc", "htp", "hexagon", "opencl", "ggml_opencl", "vulkan", "cl_out_of", "dsp").any { it in m }
        }
    }
}

/**
 * On a server of the user's (llama-server, LM Studio, Ollama…): OpenAI's chat completions with the picture as a data
 * URL, greedy decoding, thinking off (llama-server's chat_template_kwargs; others ignore it, and a thinking block in
 * the answer is removed anyway).
 */
class LocalServerRunner(
    private val http: HttpTransport,
    baseUrl: String,
    private val model: String,
    private val apiKey: String,
    override val parallel: Int
) : LocalRunner {
    private val url: String = chatUrl(baseUrl)
    override val where: String = baseUrl.trim()

    fun buildBody(image: PreparedImage, prompt: String, maxTokens: Int): String = buildJsonObject {
        put("model", model.ifBlank { "local" })
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    // the picture first, then the instruction: the order the phone's engine uses
                    addJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") { put("url", "data:${image.mime};base64," + Base64.getEncoder().encodeToString(image.bytes)) }
                    }
                    addJsonObject { put("type", "text"); put("text", prompt) }
                }
            }
        }
        put("temperature", 0)
        put("top_p", 1)
        put("max_tokens", maxTokens)
        put("stream", false)
        putJsonObject("chat_template_kwargs") { put("enable_thinking", false) }
    }.toString()

    override suspend fun read(image: PreparedImage, prompt: String, maxTokens: Int): LocalAnswer {
        val headers = if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer ${apiKey.trim()}") else emptyMap()
        val resp = http.execute(
            HttpRequest(
                url = url, headers = headers, body = buildBody(image, prompt, maxTokens).toByteArray(Charsets.UTF_8),
                contentType = "application/json; charset=utf-8", timeoutMs = 300_000
            )
        )
        val root = runCatching { Json.parseToJsonElement(resp.text) as? JsonObject }.getOrNull()
        if (resp.code == 200 && root != null && root["error"] == null) {
            val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            val msg = choice?.get("message") as? JsonObject
            val content: JsonElement? = msg?.get("content")
            val text = (content as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: (content as? JsonArray)?.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.content }?.joinToString("")
                ?: ""
            val finish = (choice?.get("finish_reason") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "stop"
            val u = root["usage"] as? JsonObject
            return LocalAnswer(
                text, if (finish == "stop" || finish == "eos") "stop" else finish,
                (u?.get("prompt_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                (u?.get("completion_tokens") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
            )
        }
        val err = (root?.get("error") as? JsonObject)?.let { (it["message"] as? JsonPrimitive)?.content }
            ?: (root?.get("error") as? JsonPrimitive)?.content
            ?: resp.text.replace(Regex("\\s+"), " ").take(200)
        throw when {
            resp.code == 401 || resp.code == 403 -> OcrError.Fatal("الخادم المحلي رفض الطلب (${resp.code}): $err")
            resp.code == 404 -> OcrError.Fatal("الخادم لا يعرف هذا العنوان أو النموذج (404): $err")
            resp.code == 400 -> OcrError.Failed("الخادم المحلي رفض الصورة: $err")
            resp.code == 429 -> OcrError.Retryable("الخادم المحلي مشغول (429)", rateLimited = true)
            else -> OcrError.Retryable("الخادم المحلي أعاد ${resp.code}: $err")
        }
    }

    companion object {
        /** http://host:port, …/v1 or the full …/chat/completions → the chat completions URL. */
        fun chatUrl(base: String): String {
            val b = base.trim().trimEnd('/')
            return when {
                b.endsWith("/chat/completions") -> b
                b.endsWith("/v1") -> "$b/chat/completions"
                else -> "$b/v1/chat/completions"
            }
        }
    }
}

/**
 * The local engine: one model and where it runs. The answer is taken only when the model finished it; an answer cut
 * by the length limit or a repetition is asked once more and, cut again, the image is reported as failed (the AI
 * engines' rule, [AiFinish]) — never a piece written as the subtitle.
 */
class LocalEngine(
    private val runner: LocalRunner,
    private val model: LocalModel,
    private val lang: SubLang,
    val usage: AiUsage = AiUsage(),
    /** The answer's room: a subtitle is a few dozen tokens; two lines with tashkeel well under 200. */
    private val maxTokens: Int = 512
) : OcrEngine {
    override val kind = EngineKind.LOCAL
    private val prompt = localPrompt(model, lang)

    /**
     * Resume memory: the model's file (its hash; a server's model: its name), the instruction, the picture's size, the
     * subtitle language and the reading version — a reading made any other way is not taken again.
     */
    override val cacheId: String =
        "local:" + (model.sha256.take(16).ifEmpty { model.id + ":" + model.modelBytes }) + ":p" + Integer.toHexString(prompt.hashCode()) +
            ":${model.detail.name.lowercase()}" + (if (lang == SubLang.ARABIC) "" else ":${lang.code}") + ":r$READING_VERSION"

    val parallel: Int get() = runner.parallel

    /** Where the phone's model ran ("HTP0", "GPUOpenCL", "CPU"…), once loaded; "" on a server. */
    val device: String get() = (runner as? LocalDeviceRunner)?.device.orEmpty()

    /** 3.0.50: the NPU or GPU gave up and the model went on on the CPU: which and why, else null. */
    val fellBack: String? get() = (runner as? LocalDeviceRunner)?.fellBack

    /** The last answer (its token counts and times): «تجربة النموذج» shows how long the picture took. */
    @Volatile var last: LocalAnswer? = null
        private set

    /**
     * The last pictures read and their answers. A local model reads greedily: the same picture always gives the
     * same answer, so a picture handed in again (the cross-check's third view is the original when the subtitle
     * could not be framed) is not read a second time.
     */
    private val recent = ArrayDeque<Pair<ByteArray, String>>()

    override suspend fun recognize(image: PreparedImage): String {
        synchronized(recent) { recent.firstOrNull { it.first === image.bytes }?.let { return it.second } }
        val text = guard(image, readWhole(image))
        synchronized(recent) {
            recent.addLast(image.bytes to text)
            while (recent.size > 6) recent.removeFirst()
        }
        return text
    }

    private suspend fun readWhole(image: PreparedImage): String {
        val cuts = ArrayList<String>(2)
        while (true) {
            val a = runner.read(image, prompt, maxTokens)
            if (a.finish == "cancelled") throw CancellationException("stopped")
            last = a
            usage.add(a.promptTokens.toLong(), a.outTokens.toLong(), null)
            DiagLog.i("ai", "${image.name}: محلي ${model.name} (${runner.where}) → ${a.finish} · in ${a.promptTokens}" +
                (if (a.imageTokens > 0) " (picture ${a.imageTokens})" else "") + " · out ${a.outTokens}" +
                (if (a.encodeMs + a.genMs > 0) " · ${a.encodeMs} + ${a.genMs} ms" else ""))
            val text = withoutThinking(a.text)
            if (AiFinish.complete(a.finish)) return text
            AiFinish.note("النموذج المحلي", image.name, a.finish, text)
            cuts.add(a.finish)
            if (cuts.size >= 2) throw AiFinish.failed("النموذج المحلي", cuts, text)
            kotlinx.coroutines.delay(AiFinish.PAUSE_MS)
        }
    }

    /**
     * Arabic subtitles: an answer without a single Arabic letter is not a subtitle. The cleaning keeps any
     * character of the Arabic block, and a small model asked about a picture without text can answer a lone
     * Arabic-Indic digit («١», seen on an empty scene, 2026-12-17) — dropped here, with a line in the log.
     */
    private fun guard(image: PreparedImage, text: String): String {
        if (lang != SubLang.ARABIC || text.isBlank()) return text
        if (text.any { ClassicViews.isArabicLetter(it) }) return text
        DiagLog.i("ai", "${image.name}: محلي — no Arabic letter in «${text.replace("\n", " ⏎ ").take(80)}», not a subtitle")
        return ""
    }

    companion object {
        /** Version of what a local model reads (picture, instruction, settings). Part of the resume-memory key. */
        const val READING_VERSION = 1

        private val THINK = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
        private val FENCE = Regex("^```\\w*\\n?|\\n?```$")

        /** The answer without a thinking block (closed or left open) and without a code fence around it. */
        fun withoutThinking(text: String): String {
            var t = THINK.replace(text, "")
            val open = t.indexOf("<think>")
            if (open >= 0) t = t.substring(0, open)
            t = t.replace("</think>", "")
            return FENCE.replace(t.trim(), "").trim()
        }
    }
}
