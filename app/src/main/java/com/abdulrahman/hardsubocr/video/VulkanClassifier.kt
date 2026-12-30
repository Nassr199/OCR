package com.abdulrahman.hardsubocr.video


/** JNI entry points of libhsocrvk.so (native/vk_classify.c, built with the NDK in CI). */
object VulkanNative {
    val loaded: Boolean = runCatching { System.loadLibrary("hsocrvk"); true }.getOrElse { false }

    @JvmStatic external fun nativeCreate(): Long
    @JvmStatic external fun nativeInfo(handle: Long): String
    @JvmStatic external fun nativeError(): String
    @JvmStatic external fun nativeDestroy(handle: Long)
    /** 3.0.22: the letters engine's stage (native/letters.comp). */
    @JvmStatic external fun nativeLetters(
        handle: Long, y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, params: IntArray, argbOut: IntArray, rootsOut: IntArray
    ): Boolean
}

/**
 * The letters of a frame ([com.abdulrahman.hardsubocr.core.ClassicViews.engineLetters]) as a Vulkan compute shader on the
 * phone's graphics processor, through its own driver (Adreno, Mali, Xclipse…). Integers only: the result is the processor's own,
 * to the bit, which [FrameStage] checks. One serves areas of any size: its buffers grow to the largest.
 */
class VulkanClassifier private constructor(private var handle: Long, raw: String) {

    /** key=value lines reported by the driver: device, vendor, type, vulkan, driverVersion, driverName, driverInfo. */
    val fields: Map<String, String> = raw.lines().mapNotNull { l ->
        val i = l.indexOf('=')
        if (i <= 0) null else l.substring(0, i) to l.substring(i + 1).trim()
    }.toMap()

    val device get() = fields["device"].orEmpty()
    val isSoftware get() = fields["type"].orEmpty().startsWith("CPU")

    /** One line for the log: "Adreno (TM) 740 · Qualcomm · Vulkan 1.3.128 · driver 512.744.0 (…)". */
    val summary: String
        get() {
            val drv = listOf(fields["driverName"], fields["driverInfo"]).filter { !it.isNullOrBlank() }.joinToString(" ")
            return buildString {
                append(device).append(" · ").append(fields["vendor"].orEmpty().substringBefore(" ("))
                append(" · Vulkan ").append(fields["vulkan"].orEmpty())
                append(" · driver ").append(fields["driverVersion"].orEmpty())
                if (drv.isNotEmpty()) append(" (").append(drv).append(')')
            }
        }

    private val lock = Any()

    /**
     * 3.0.22: the subtitle area of one frame for the letters engine, on the GPU: its ARGB (as
     * [RoiFrame.toArgb]) and, per pixel, the root of its letter-sized light shape or -1 (as the first stage of
     * [com.abdulrahman.hardsubocr.core.ClassicViews.letters]); [com.abdulrahman.hardsubocr.core.ClassicViews.lettersFromRoots]
     * makes the letters of it. [side]: [com.abdulrahman.hardsubocr.core.ClassicViews.sizeIn]'s. Thread-safe.
     */
    fun letters(y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, side: Int = 0): LettersOut {
        val n = w * h
        val argb = IntArray(n)
        val roots = IntArray(n)
        val prm = com.abdulrahman.hardsubocr.core.ClassicViews.lettersParams(w, h, side)
        var nanos = 0L
        val ok = synchronized(lock) {
            val t0 = System.nanoTime()
            val r = handle != 0L && VulkanNative.nativeLetters(handle, y, u, v, w, h, prm, argb, roots)
            nanos = System.nanoTime() - t0
            r
        }
        if (!ok) throw IllegalStateException("Vulkan: " + runCatching { VulkanNative.nativeError() }.getOrDefault("?"))
        return LettersOut(argb, roots, nanos)
    }

    /** [nanos]: the time the GPU was busy with this frame (copies in and out included, waiting for it not). */
    class LettersOut(val argb: IntArray, val roots: IntArray, val nanos: Long)

    fun close() {
        synchronized(lock) {
            if (handle != 0L) runCatching { VulkanNative.nativeDestroy(handle) }
            handle = 0L
        }
    }

    companion object {
        /** Null when Vulkan cannot run here; [why] gets the reason. */
        fun create(why: (String) -> Unit = {}): VulkanClassifier? {
            if (!VulkanNative.loaded) {
                why("مكتبة Vulkan (libhsocrvk.so) غير موجودة في هذا البناء")
                return null
            }
            val h = runCatching { VulkanNative.nativeCreate() }.getOrElse {
                why(it.message ?: it.javaClass.simpleName)
                return null
            }
            if (h == 0L) {
                why(runCatching { VulkanNative.nativeError() }.getOrDefault("Vulkan غير متاح"))
                return null
            }
            return VulkanClassifier(h, runCatching { VulkanNative.nativeInfo(h) }.getOrDefault(""))
        }
    }
}
