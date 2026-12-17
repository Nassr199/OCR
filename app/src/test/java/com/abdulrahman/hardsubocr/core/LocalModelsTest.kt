package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** 3.0.46: local models — the GGUF header, the instructions, the engine's rules and the server's request. */
class LocalModelsTest {

    // ------------------------------------------------------------------ GGUF header

    /** A GGUF header written the way llama.cpp writes one (little-endian), with the keys given. */
    private class GgufWriter {
        private val out = ByteArrayOutputStream()
        private val kv = ByteArrayOutputStream()
        private var keys = 0L

        private fun le(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        private fun ByteArrayOutputStream.u32(v: Int) = write(le(4).putInt(v).array())
        private fun ByteArrayOutputStream.u64(v: Long) = write(le(8).putLong(v).array())
        private fun ByteArrayOutputStream.str(s: String) { val b = s.toByteArray(); u64(b.size.toLong()); write(b) }

        fun string(k: String, v: String) = apply { keys++; kv.str(k); kv.u32(8); kv.str(v) }
        fun u32(k: String, v: Int) = apply { keys++; kv.str(k); kv.u32(4); kv.u32(v) }
        fun bool(k: String, v: Boolean) = apply { keys++; kv.str(k); kv.u32(7); kv.write(if (v) 1 else 0) }
        fun f32(k: String, v: Float) = apply { keys++; kv.str(k); kv.u32(6); kv.write(le(4).putFloat(v).array()) }
        fun strings(k: String, items: List<String>) = apply { keys++; kv.str(k); kv.u32(9); kv.u32(8); kv.u64(items.size.toLong()); items.forEach { kv.str(it) } }
        fun ints(k: String, items: IntArray) = apply { keys++; kv.str(k); kv.u32(9); kv.u32(5); kv.u64(items.size.toLong()); items.forEach { kv.u32(it) } }

        fun bytes(version: Int = 3, tensors: Long = 7): ByteArray {
            out.write("GGUF".toByteArray())
            out.u32(version); out.u64(tensors); out.u64(keys)
            out.write(kv.toByteArray())
            out.write(ByteArray(64)) // where the tensor infos would start
            return out.toByteArray()
        }
    }

    private val template = "{%- for message in messages %}<|im_start|>{{ message.role }}\n{{ message.content }}<|im_end|>{% endfor %}<think>\n\n</think>"

    private fun modelHeader() = GgufWriter()
        .string("general.architecture", "qwen35")
        .string("general.name", "Nuqta OCR 0.8B")
        .string("general.size_label", "0.8B")
        .u32("general.file_type", 15)
        .u32("qwen35.block_count", 26)
        .f32("qwen35.rope.freq_base", 1e7f)
        .strings("tokenizer.ggml.tokens", List(5000) { "tok$it" })
        .ints("tokenizer.ggml.token_type", IntArray(5000) { 1 })
        .string("tokenizer.chat_template", template)
        .bytes()

    private fun visionHeader() = GgufWriter()
        .string("general.architecture", "clip")
        .bool("clip.has_vision_encoder", true)
        .string("clip.projector_type", "qwen3vl_merger")
        .u32("general.file_type", 1)
        .bytes()

    @Test fun readsAModelHeader() {
        val h = Gguf.read(ByteArrayInputStream(modelHeader()))
        assertEquals(3, h.version)
        assertEquals(7L, h.tensorCount)
        assertEquals("qwen35", h.architecture)
        assertEquals("Nuqta OCR 0.8B", h.name)
        assertEquals("0.8B", h.sizeLabel)
        assertEquals("Q4_K_M", h.quantization)
        assertTrue(h.thinks)
        assertFalse(h.isVisionProjector)
        // the vocabulary is stepped over, not kept
        assertFalse(h.values.containsKey("tokenizer.ggml.tokens"))
        assertEquals(26L, (h.values["qwen35.block_count"] as Number).toLong())
    }

    @Test fun readsAVisionHeader() {
        val h = Gguf.read(ByteArrayInputStream(visionHeader()))
        assertTrue(h.isVisionProjector)
        assertEquals("qwen3vl_merger", h.projectorType)
        assertEquals("F16", h.quantization)
        assertFalse(h.thinks)
    }

    @Test fun refusesWhatIsNotAGguf() {
        try { Gguf.read(ByteArrayInputStream("PK\u0003\u0004 not a model".toByteArray())); fail() } catch (e: Gguf.NotGguf) { }
        try { Gguf.read(ByteArrayInputStream(ByteArray(0))); fail() } catch (e: Gguf.NotGguf) { }
        // version 1 (2023) and unknown versions
        val v1 = GgufWriter().string("general.architecture", "llama").bytes(version = 1)
        try { Gguf.read(ByteArrayInputStream(v1)); fail() } catch (e: Gguf.NotGguf) { }
    }

    @Test fun aCutHeaderIsAnError() {
        val whole = modelHeader()
        val cut = whole.copyOf(whole.size / 3)
        try { Gguf.read(ByteArrayInputStream(cut)); fail() } catch (e: IOException) { }
    }

    @Test fun quantNames() {
        assertEquals("Q8_0", Gguf.quantName(7))
        assertEquals("BF16", Gguf.quantName(32))
        assertEquals("ftype 999", Gguf.quantName(999))
    }

    // ------------------------------------------------------------------ instructions

    private val nuqta = LocalModel(
        id = LocalPresets.NUQTA_08B.id, name = "Nuqta", modelFile = "m.gguf", mmprojFile = "p.gguf",
        modelBytes = 1, mmprojBytes = 1, sha256 = LocalPresets.NUQTA_08B.model.sha256, preset = LocalPresets.NUQTA_08B.id
    )
    private val other = LocalModel(id = "m-abc", name = "Other VLM", modelFile = "o.gguf", mmprojFile = "op.gguf", modelBytes = 5, mmprojBytes = 6, sha256 = "abcdef0123456789ff")

    @Test fun aKnownModelGetsItsOwnInstructions() {
        assertEquals(
            "Transcribe the Arabic text in this image exactly as written. Include only the diacritics (tashkeel) that are visible in the image.",
            localPrompt(nuqta, SubLang.ARABIC)
        )
        assertEquals("Transcribe the Arabic text in this image without any diacritics.", localPrompt(nuqta.copy(promptMode = LocalPromptMode.BARE), SubLang.ARABIC))
    }

    @Test fun anotherModelGetsTheAiSectionsInstruction() {
        assertEquals(Prompts.SUBTITLE_PROMPT, localPrompt(other, SubLang.ARABIC))
        assertEquals(Prompts.ENGLISH_PROMPT, localPrompt(other, SubLang.ENGLISH))
        assertTrue(localPrompt(other.copy(promptMode = LocalPromptMode.BARE), SubLang.ARABIC).startsWith(Prompts.SUBTITLE_PROMPT))
    }

    @Test fun anEmptyCustomInstructionFallsBack() {
        assertEquals(localPrompt(nuqta, SubLang.ARABIC), localPrompt(nuqta.copy(promptMode = LocalPromptMode.CUSTOM, customPrompt = "  "), SubLang.ARABIC))
        assertEquals("Read it.", localPrompt(nuqta.copy(promptMode = LocalPromptMode.CUSTOM, customPrompt = " Read it. "), SubLang.ARABIC))
    }

    @Test fun modelsSurviveTheirJson() {
        val list = listOf(nuqta.copy(detail = LocalDetail.FINE, promptMode = LocalPromptMode.CUSTOM, customPrompt = "x\n\"y\""), other)
        assertEquals(list, LocalModel.listFromJson(LocalModel.listToJson(list)))
        assertEquals(emptyList<LocalModel>(), LocalModel.listFromJson("not json"))
        assertEquals(emptyList<LocalModel>(), LocalModel.listFromJson(null))
    }

    // ------------------------------------------------------------------ the engine

    private class FakeRunner(private vararg val answers: LocalAnswer) : LocalRunner {
        override val where = "test"
        override val parallel = 1
        val prompts = ArrayList<String>()
        var calls = 0
        override suspend fun read(image: PreparedImage, prompt: String, maxTokens: Int): LocalAnswer {
            prompts.add(prompt)
            return answers[minOf(calls++, answers.size - 1)]
        }
    }

    private fun img(bytes: ByteArray = byteArrayOf(1, 2, 3)) = PreparedImage(bytes, "image/png", 10, 10, "x.png")

    @Test fun aWholeAnswerIsTaken() = runBlocking {
        val r = FakeRunner(LocalAnswer("<think>\n\n</think>\n\nمرحبًا بكم", "stop", 480, 6))
        val e = LocalEngine(r, nuqta, SubLang.ARABIC)
        assertEquals("مرحبًا بكم", e.recognize(img()))
        assertEquals(EngineKind.LOCAL, e.kind)
        assertEquals(1, e.usage.answers.get())
        assertEquals(localPrompt(nuqta, SubLang.ARABIC), r.prompts.single())
    }

    @Test fun aCutAnswerIsAskedOnceMore() = runBlocking {
        val r = FakeRunner(LocalAnswer("أر", "length"), LocalAnswer("أريد أمي", "stop"))
        assertEquals("أريد أمي", LocalEngine(r, nuqta, SubLang.ARABIC).recognize(img()))
        assertEquals(2, r.calls)
    }

    @Test fun anAnswerCutTwiceIsNeverTheSubtitle() = runBlocking {
        val r = FakeRunner(LocalAnswer("هههههه", "repetition"))
        try {
            LocalEngine(r, nuqta, SubLang.ARABIC).recognize(img())
            fail()
        } catch (e: OcrError.Cut) {
            assertEquals("هههههه", e.partial)
        }
        assertEquals(2, r.calls)
    }

    @Test fun aStoppedReadingStopsTheJob() = runBlocking {
        try {
            LocalEngine(FakeRunner(LocalAnswer("", "cancelled")), nuqta, SubLang.ARABIC).recognize(img())
            fail()
        } catch (e: CancellationException) { }
    }

    @Test fun anAnswerWithoutArabicLettersIsNoSubtitle() = runBlocking {
        assertEquals("", LocalEngine(FakeRunner(LocalAnswer("١", "stop")), nuqta, SubLang.ARABIC).recognize(img()))
        assertEquals("", LocalEngine(FakeRunner(LocalAnswer("いつものましくなる", "stop")), nuqta, SubLang.ARABIC).recognize(img()))
        // a line with Arabic letters and digits stays
        assertEquals("الحلقة ١٢", LocalEngine(FakeRunner(LocalAnswer("الحلقة ١٢", "stop")), nuqta, SubLang.ARABIC).recognize(img()))
        // English subtitles are not Arabic-filtered
        assertEquals("Hello", LocalEngine(FakeRunner(LocalAnswer("Hello", "stop")), nuqta, SubLang.ENGLISH).recognize(img()))
    }

    @Test fun thePicturesHandedInAgainAreNotReadAgain() = runBlocking {
        val r = FakeRunner(LocalAnswer("نعم", "stop"))
        val e = LocalEngine(r, nuqta, SubLang.ARABIC)
        val bytes = byteArrayOf(9, 9, 9)
        assertEquals("نعم", e.recognize(img(bytes)))
        assertEquals("نعم", e.recognize(img(bytes)))
        assertEquals(1, r.calls)
        // the same content in another array is another picture
        e.recognize(img(byteArrayOf(9, 9, 9)))
        assertEquals(2, r.calls)
    }

    @Test fun thinkingAndFencesAreRemoved() {
        assertEquals("نص", LocalEngine.withoutThinking("<think>reasoning</think>\nنص"))
        assertEquals("", LocalEngine.withoutThinking("<think>never closed"))
        assertEquals("نص", LocalEngine.withoutThinking("```\nنص\n```"))
        assertEquals("سطر ١\nسطر ٢", LocalEngine.withoutThinking("سطر ١\nسطر ٢"))
    }

    @Test fun theResumeMemoryKnowsWhatReadTheImage() {
        val r = FakeRunner()
        val base = LocalEngine(r, nuqta, SubLang.ARABIC).cacheId
        assertTrue(base.startsWith("local:"))
        assertNotEquals(base, LocalEngine(r, nuqta.copy(promptMode = LocalPromptMode.BARE), SubLang.ARABIC).cacheId)
        assertNotEquals(base, LocalEngine(r, nuqta.copy(detail = LocalDetail.FINE), SubLang.ARABIC).cacheId)
        assertNotEquals(base, LocalEngine(r, nuqta, SubLang.ENGLISH).cacheId)
        assertNotEquals(base, LocalEngine(r, other, SubLang.ARABIC).cacheId)
        // two models on a server (no files, no hash) are told apart by their names
        val s1 = other.copy(id = "server:a", sha256 = "", modelBytes = 0)
        val s2 = other.copy(id = "server:b", sha256 = "", modelBytes = 0)
        assertNotEquals(LocalEngine(r, s1, SubLang.ARABIC).cacheId, LocalEngine(r, s2, SubLang.ARABIC).cacheId)
        // never the same as a cloud engine's
        assertFalse(base.startsWith("gemini") || base.startsWith("openrouter"))
    }

    @Test fun localModelsFollowTheAiRules() {
        assertFalse(EngineKind.LOCAL.isClassicOcr)
    }

    // ------------------------------------------------------------------ the phone's model, in its own process

    private class FakeHost(private val loadResult: Result<String>, private val answer: Result<LlmNative.Answer>, private val slow: Long = 0) : LocalModelHost {
        var loads = 0
        var cancels = 0
        override suspend fun load(config: LlmNative.Config): Result<String> { loads++; return loadResult }
        override suspend fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<LlmNative.Answer> {
            if (slow > 0) kotlinx.coroutines.delay(slow)
            return answer
        }
        override fun cancel() { cancels++ }
    }

    private val cfg = LlmNative.Config("m.gguf", "p.gguf", 4, 4096, 0, 0, "auto")

    @Test fun thePhonesModelReadsThroughItsProcess() = runBlocking {
        val host = FakeHost(Result.success("HTP0"), Result.success(LlmNative.Answer("مرحبا", 150, 160, 3, 900, 40, LlmNative.FINISH_STOP)))
        val runner = LocalDeviceRunner(cfg, host)
        val e = LocalEngine(runner, nuqta, SubLang.ARABIC)
        assertEquals("مرحبا", e.recognize(img()))
        assertEquals("HTP0", e.device)
        assertEquals(150, e.last?.imageTokens)
    }

    @Test fun aProcessThatDiedStopsTheJobWithItsReason() = runBlocking {
        val why = OcrError.Fatal("توقفت عملية النموذج المحلي أثناء قراءة الصورة: أغلقها النظام لأن الذاكرة لم تكفِ")
        val host = FakeHost(Result.success("CPU"), Result.failure(why))
        try {
            LocalEngine(LocalDeviceRunner(cfg, host), nuqta, SubLang.ARABIC).recognize(img())
            fail()
        } catch (e: OcrError.Fatal) {
            assertTrue(e.message!!.contains("الذاكرة"))
        }
        val noLoad = FakeHost(Result.failure(OcrError.Fatal("تعذّر تحميل النموذج المحلي: x")), Result.success(LlmNative.Answer("", 0, 0, 0, 0, 0, 0)))
        try {
            LocalEngine(LocalDeviceRunner(cfg, noLoad), nuqta, SubLang.ARABIC).recognize(img())
            fail()
        } catch (e: OcrError.Fatal) { }
    }

    @Test fun aStoppedJobStopsTheReadingInTheModelsProcess() = runBlocking {
        val host = FakeHost(Result.success("CPU"), Result.success(LlmNative.Answer("x", 0, 0, 0, 0, 0, LlmNative.FINISH_STOP)), slow = 5_000)
        val job = launch { runCatching { LocalEngine(LocalDeviceRunner(cfg, host), nuqta, SubLang.ARABIC).recognize(img()) } }
        kotlinx.coroutines.delay(200)
        job.cancel()
        job.join()
        assertEquals(1, host.cancels)
    }

    @Test fun paddleOcrIsToldItsTask() {
        val p = other.copy(preset = LocalPresets.PADDLE_18.id)
        assertEquals("OCR:", localPrompt(p, SubLang.ARABIC))
        assertEquals("OCR:", localPrompt(p.copy(promptMode = LocalPromptMode.BARE), SubLang.ARABIC))
        // a known model gets its measured picture size, any other model its own
        assertEquals(LocalDetail.AUTO, LocalModel(id = "x", name = "x", modelFile = "a", mmprojFile = "b", modelBytes = 1, mmprojBytes = 1).detail)
        assertEquals(LocalDetail.BALANCED, nuqta.detail)
        assertEquals(LocalDetail.AUTO, p.detail.let { LocalModel(id = "p", name = "p", modelFile = "a", mmprojFile = "b", modelBytes = 1, mmprojBytes = 1, preset = LocalPresets.PADDLE_18.id).detail })
    }

    // ------------------------------------------------------------------ the server

    private class FakeHttp(private val code: Int, private val body: String) : HttpTransport {
        var request: HttpRequest? = null
        override suspend fun execute(request: HttpRequest): HttpResponse {
            this.request = request
            return HttpResponse(code, body.toByteArray(), emptyMap())
        }
    }

    @Test fun theServerAddress() {
        assertEquals("http://192.168.1.5:8080/v1/chat/completions", LocalServerRunner.chatUrl("http://192.168.1.5:8080"))
        assertEquals("http://192.168.1.5:8080/v1/chat/completions", LocalServerRunner.chatUrl("http://192.168.1.5:8080/"))
        assertEquals("http://localhost:1234/v1/chat/completions", LocalServerRunner.chatUrl("http://localhost:1234/v1"))
        assertEquals("http://h/x/chat/completions", LocalServerRunner.chatUrl(" http://h/x/chat/completions "))
    }

    @Test fun theServerGetsThePictureAndTheInstruction() = runBlocking {
        val http = FakeHttp(200, """{"choices":[{"message":{"content":"<think>\n\n</think>\n\nمرحبًا"},"finish_reason":"stop"}],"usage":{"prompt_tokens":470,"completion_tokens":5}}""")
        val runner = LocalServerRunner(http, "http://10.0.0.2:8080", "nuqta", "secret", parallel = 2)
        val a = runner.read(img(byteArrayOf(7, 8)), "Transcribe.", 512)
        assertEquals("stop", a.finish)
        assertEquals(470, a.promptTokens)
        assertEquals(5, a.outTokens)
        val req = http.request!!
        assertEquals("http://10.0.0.2:8080/v1/chat/completions", req.url)
        assertEquals("Bearer secret", req.headers["Authorization"])
        val body = Json.parseToJsonElement(String(req.body!!)) as JsonObject
        assertEquals("nuqta", (body["model"] as JsonPrimitive).content)
        assertEquals("0", (body["temperature"] as JsonPrimitive).content)
        assertEquals("512", (body["max_tokens"] as JsonPrimitive).content)
        val content = ((((body["messages"] as JsonArray)[0] as JsonObject)["content"]) as JsonArray)
        val image = ((content[0] as JsonObject)["image_url"] as JsonObject)["url"] as JsonPrimitive
        assertEquals("data:image/png;base64," + Base64.getEncoder().encodeToString(byteArrayOf(7, 8)), image.content)
        assertEquals("Transcribe.", ((content[1] as JsonObject)["text"] as JsonPrimitive).content)
        assertEquals("false", (((body["chat_template_kwargs"] as JsonObject)["enable_thinking"]) as JsonPrimitive).content)
        // and the engine takes the answer without its thinking block
        assertEquals("مرحبًا", LocalEngine(LocalServerRunner(http, "http://10.0.0.2:8080", "", "", 1), other, SubLang.ARABIC).recognize(img()))
        assertNull(LocalServerRunner(http, "http://h", "", "", 1).let { http.request = null; it.read(img(), "p", 10); http.request!!.headers["Authorization"] })
    }

    @Test fun theServersRefusals() = runBlocking {
        suspend fun err(code: Int, body: String): OcrError = try {
            LocalServerRunner(FakeHttp(code, body), "http://h", "m", "", 1).read(img(), "p", 10); fail(); throw IllegalStateException()
        } catch (e: OcrError) { e }
        assertTrue(err(401, """{"error":{"message":"bad key"}}""") is OcrError.Fatal)
        assertTrue(err(404, "not found") is OcrError.Fatal)
        assertTrue(err(400, """{"error":{"message":"image input is not supported"}}""") is OcrError.Failed)
        assertTrue((err(429, "busy") as OcrError.Retryable).rateLimited)
        assertTrue(err(503, "loading model") is OcrError.Retryable)
    }

    @Test fun aServerAnswerCutByLengthIsCut() = runBlocking {
        val http = FakeHttp(200, """{"choices":[{"message":{"content":"أر"},"finish_reason":"length"}]}""")
        try {
            LocalEngine(LocalServerRunner(http, "http://h", "", "", 1), other, SubLang.ARABIC).recognize(img())
            fail()
        } catch (e: OcrError.Cut) { }
    }
}
