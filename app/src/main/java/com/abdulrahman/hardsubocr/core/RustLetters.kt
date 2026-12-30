package com.abdulrahman.hardsubocr.core

/**
 * 3.0.34: the letters engine's per-frame stage — the area's picture ([YuvArgb.argb]) and its letters
 * ([ClassicViews.engineLetters]) — in Rust (native/rust, libhsocr_letters.so): hand-written NEON on arm64
 * (Oryon, Cortex-X/A, Exynos, Dimensity…), portable code on armeabi-v7a and the emulators. Every buffer it
 * needs is its own, per worker thread and reused, so a frame allocates nothing but the two arrays it returns.
 *
 * Bit for bit the Kotlin code's result (checked in CI on x86_64 and on a real arm64 CPU, and by the scanner
 * while it scans: any difference turns it off). Null whenever the library cannot give a frame: the caller
 * then uses the Kotlin code.
 */
object RustLetters {
    private val lib: Boolean = runCatching { System.loadLibrary("hsocr_letters"); true }.getOrElse { false }

    /** "hsocr_letters 1.0.0 · aarch64 NEON", or null when the library is not there. */
    val info: String? by lazy { if (lib) runCatching { nativeInfo() }.getOrNull() else null }

    val usable: Boolean get() = info != null

    /** The picture and its letters (null: none), as YuvArgb.argb and ClassicViews.engineLetters give them. */
    class Frame(val argb: IntArray, val letters: IntArray?)

    /** Planes as [com.abdulrahman.hardsubocr.video.RoiFrame] keeps them; [side]: [ClassicViews.sizeIn]'s, in pixels of what comes out; null on any error. Thread-safe. */
    fun letters(y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, step: Int, side: Int = 0): Frame? {
        if (!usable || w < 1 || h < 1 || step < 1) return null
        val ow = maxOf(1, w / step)
        val oh = maxOf(1, h / step)
        val argb = IntArray(ow * oh)
        val r = runCatching { nativeLetters(y, u, v, w, h, step, side, argb) }.getOrElse { return null }
        if (r < 0) return null
        if (r == 0) return Frame(argb, null)
        val mask = IntArray(ow * oh)
        if (runCatching { nativeMask(mask) }.getOrElse { return null } != 1) return null
        return Frame(argb, mask)
    }

    @JvmStatic external fun nativeInfo(): String

    /** 1: letters found (the mask waits for [nativeMask] on this thread), 0: none, < 0: error. */
    @JvmStatic external fun nativeLetters(y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, step: Int, side: Int, argbOut: IntArray): Int

    /** The mask of this thread's last [nativeLetters] that found letters: 1 written, < 0 none. */
    @JvmStatic external fun nativeMask(maskOut: IntArray): Int
}
