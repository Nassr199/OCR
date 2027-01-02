package com.abdulrahman.hardsubocr.core

/**
 * 3.0.46: the local models' runtime on the phone (native/llm: llama.cpp and this app's reading engine,
 * libhsocr_llm.so). On arm64 phones only (and the emulator of the device test): elsewhere [available] is false and
 * a local model can still be read through a server.
 *
 * 3.0.47: the library is loaded only in the models' own process (llm/LlmService, ":llm"): a model that crashes or
 * that the system kills for its memory takes that process down, never the app. The app's process only asks whether
 * the library is there ([available]) and talks to the service ([LocalModelHost]).
 *
 * One model is loaded at a time ([ensure] loads it when the files or the settings differ from the loaded one), and
 * one picture is read at a time (the native side holds a lock; a second reading waits for the first).
 */
object LlmNative {
    /** The app's native library folder (set by the app at start): where libhsocr_llm.so is when this phone runs models. */
    @Volatile var libraryDir: String = ""

    private val lib: Boolean by lazy { runCatching { System.loadLibrary("hsocr_llm"); true }.getOrElse { false } }

    /** This phone can run models itself: the library was installed for its processor (it is not loaded to ask). */
    val available: Boolean
        get() = previewAvailable ?: runCatching { libraryDir.isNotEmpty() && java.io.File(libraryDir, "libhsocr_llm.so").isFile }.getOrDefault(false)

    /** The app's screenshots on the JVM only: the panel as on a phone that runs models (no library is ever loaded). */
    @Volatile internal var previewAvailable: Boolean? = null

    /**
     * What is loaded: the files and the settings that change a reading. [device]: where the model runs — "cpu", or a
     * ggml device's name prefix ("GPUOpenCL", "HTP"); "auto" tries the NPU, then the GPU, then the CPU.
     */
    data class Config(
        val model: String,
        val mmproj: String,
        val threads: Int,
        val nCtx: Int,
        val minImageTokens: Int,
        val maxImageTokens: Int,
        val device: String = "cpu"
    )

    /**
     * One reading. [encodeMs] is the picture and the instruction before the first word; 3.0.48: of it, [visionMs] in the
     * vision encoder (the picture into tokens) and [imageDecodeMs] in the language model reading those tokens.
     */
    class Answer(
        val text: String, val imageTokens: Int, val promptTokens: Int, val outTokens: Int, val encodeMs: Int, val genMs: Int, val finish: Int,
        val visionMs: Int = 0, val imageDecodeMs: Int = 0
    )

    @Volatile private var loadedConfig: Config? = null
    @Volatile var arch: String = ""
        private set
    @Volatile var chatTemplate: String = ""
        private set
    /** The CPU backend chosen for this processor and the features it uses (for the log and the device test). */
    @Volatile var cpu: String = ""
        private set
    /** Where the model runs ("HTP0", "GPUOpenCL", "CPU") and why another device asked for was not used. */
    @Volatile var device: String = ""
        private set
    /** Every compute device this phone offered. */
    @Volatile var devices: String = ""
        private set
    /** 3.0.48: llama.cpp's report while loading: each part's device, the layers on the GPU, hops, missing operations. */
    @Volatile var notes: String = ""
        private set

    /** Loads [c] unless it is what is loaded; the error in words (English, from the engine) or null. */
    @Synchronized
    fun ensure(c: Config, backendDir: String, cacheDir: String = "", crashNote: String = ""): String? {
        if (!lib) return "local models are not available on this device (64-bit ARM only)"
        if (loadedConfig == c && nativeLoaded()) return null
        loadedConfig = null
        val t0 = System.nanoTime()
        val err = nativeLoad(c.model, c.mmproj, backendDir, c.threads, c.nCtx, c.minImageTokens, c.maxImageTokens, c.device, cacheDir, crashNote)
        if (err != null) return err
        loadedConfig = c
        loadMs = (System.nanoTime() - t0) / 1_000_000
        val info = nativeInfo()
        fun at(i: Int) = info.getOrNull(i)?.toString(Charsets.UTF_8).orEmpty()
        arch = at(0)
        chatTemplate = at(1)
        cpu = at(2)
        device = at(3)
        devices = at(4)
        notes = at(5)
        return null
    }

    /** How long the last load took (ms). */
    @Volatile var loadMs: Long = 0
        private set

    /**
     * One picture (JPEG or PNG bytes) and one instruction: the answer, or an error in words. Blocking: call it
     * off the main thread. The error is read on the same thread right after (it is kept per thread).
     */
    fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<Answer> {
        if (!lib) return Result.failure(IllegalStateException("local models are not available on this device"))
        val stats = IntArray(8)
        val bytes = nativeRead(image, prompt.toByteArray(Charsets.UTF_8), maxTokens, thinkOff, stats)
            ?: return Result.failure(IllegalStateException(nativeError()))
        return Result.success(Answer(bytes.toString(Charsets.UTF_8), stats[0], stats[1], stats[2], stats[3], stats[4], stats[5], stats[6], stats[7]))
    }

    /** Stops a reading in progress at its next token. */
    fun cancel() {
        if (lib) nativeCancel()
    }

    /** Frees the model (its memory goes back to the phone). */
    @Synchronized
    fun release() {
        if (!lib) return
        loadedConfig = null
        nativeUnload()
    }

    const val FINISH_STOP = 0
    const val FINISH_LENGTH = 1
    const val FINISH_LOOP = 2
    const val FINISH_CANCEL = 3

    @JvmStatic private external fun nativeLoad(
        model: String, mmproj: String, backendDir: String, threads: Int, nCtx: Int, minTokens: Int, maxTokens: Int,
        device: String, cacheDir: String, crashNote: String
    ): String?
    @JvmStatic private external fun nativeLoaded(): Boolean
    @JvmStatic private external fun nativeUnload()
    @JvmStatic private external fun nativeCancel()
    @JvmStatic private external fun nativeInfo(): Array<ByteArray>
    @JvmStatic private external fun nativeRead(image: ByteArray, prompt: ByteArray, maxTokens: Int, thinkOff: Boolean, stats: IntArray): ByteArray?
    @JvmStatic private external fun nativeError(): String
}
