package com.abdulrahman.hardsubocr.core

/**
 * 3.0.46: the local models' runtime on the phone (native/llm: llama.cpp and this app's reading engine,
 * libhsocr_llm.so). On arm64 phones only (and the emulator of the device test): elsewhere [available] is false and
 * a local model can still be read through a server.
 *
 * One model is loaded at a time ([ensure] loads it when the files or the settings differ from the loaded one), and
 * one picture is read at a time (the native side holds a lock; a second reading waits for the first).
 */
object LlmNative {
    private val lib: Boolean = runCatching { System.loadLibrary("hsocr_llm"); true }.getOrElse { false }

    val available: Boolean get() = previewAvailable ?: lib

    /** The app's screenshots on the JVM only: the panel as on a phone that runs models (no library is ever loaded). */
    @Volatile internal var previewAvailable: Boolean? = null

    /** What is loaded: the files and the settings that change a reading. */
    data class Config(
        val model: String,
        val mmproj: String,
        val threads: Int,
        val nCtx: Int,
        val minImageTokens: Int,
        val maxImageTokens: Int
    )

    class Answer(val text: String, val imageTokens: Int, val promptTokens: Int, val outTokens: Int, val encodeMs: Int, val genMs: Int, val finish: Int)

    @Volatile private var loadedConfig: Config? = null
    @Volatile var arch: String = ""
        private set
    @Volatile var chatTemplate: String = ""
        private set
    /** The CPU backend chosen for this processor and the features it uses (for the log and the device test). */
    @Volatile var cpu: String = ""
        private set

    /** Loads [c] unless it is what is loaded; the error in words (English, from the engine) or null. */
    @Synchronized
    fun ensure(c: Config, backendDir: String): String? {
        if (!lib) return "local models are not available on this device (64-bit ARM only)"
        if (loadedConfig == c && nativeLoaded()) return null
        loadedConfig = null
        val t0 = System.nanoTime()
        val err = nativeLoad(c.model, c.mmproj, backendDir, c.threads, c.nCtx, c.minImageTokens, c.maxImageTokens)
        if (err != null) {
            DiagLog.w("ai", "local model not loaded: $err")
            return err
        }
        loadedConfig = c
        val info = nativeInfo()
        arch = info.getOrNull(0)?.toString(Charsets.UTF_8).orEmpty()
        chatTemplate = info.getOrNull(1)?.toString(Charsets.UTF_8).orEmpty()
        cpu = info.getOrNull(2)?.toString(Charsets.UTF_8).orEmpty()
        DiagLog.i("ai", "local model loaded in ${(System.nanoTime() - t0) / 1_000_000} ms: $arch · ${c.threads} threads · picture ${c.minImageTokens}–${c.maxImageTokens} tokens · $cpu")
        return null
    }

    /**
     * One picture (JPEG or PNG bytes) and one instruction: the answer, or an error in words. Blocking: call it
     * off the main thread. The error is read on the same thread right after (it is kept per thread).
     */
    fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<Answer> {
        if (!lib) return Result.failure(IllegalStateException("local models are not available on this device"))
        val stats = IntArray(6)
        val bytes = nativeRead(image, prompt.toByteArray(Charsets.UTF_8), maxTokens, thinkOff, stats)
            ?: return Result.failure(IllegalStateException(nativeError()))
        return Result.success(Answer(bytes.toString(Charsets.UTF_8), stats[0], stats[1], stats[2], stats[3], stats[4], stats[5]))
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

    @JvmStatic private external fun nativeLoad(model: String, mmproj: String, backendDir: String, threads: Int, nCtx: Int, minTokens: Int, maxTokens: Int): String?
    @JvmStatic private external fun nativeLoaded(): Boolean
    @JvmStatic private external fun nativeUnload()
    @JvmStatic private external fun nativeCancel()
    @JvmStatic private external fun nativeInfo(): Array<ByteArray>
    @JvmStatic private external fun nativeRead(image: ByteArray, prompt: ByteArray, maxTokens: Int, thinkOff: Boolean, stats: IntArray): ByteArray?
    @JvmStatic private external fun nativeError(): String
}
