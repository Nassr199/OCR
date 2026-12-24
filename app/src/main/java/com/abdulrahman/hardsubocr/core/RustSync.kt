package com.abdulrahman.hardsubocr.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.0.54: a subtitle put in step with another one of the same work, whatever the language of each, or with what is said in the
 * film (native/rust: sync.rs, sound.rs, speech.rs, in the letters engine's library). What it returns is read by [AutoSync].
 */
object RustSync {
    val usable: Boolean get() = RustLetters.usable

    /** How far a work is, and the way to stop it: the native code writes the one and reads the other while it runs. */
    class Told {
        internal val state: ByteBuffer = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        val part: Float get() = state.getFloat(0).coerceIn(0f, 1f)
        val stopped: Boolean get() = state.getInt(4) != 0
        fun stop() { state.putInt(4, 1) }
    }

    /** Lines as the native code takes them. */
    class Lines(val starts: IntArray, val ends: IntArray, val texts: ByteArray, val lengths: IntArray)

    /** Other frame rates are tried; the subtitle may be divided into parts. */
    const val RATES = 1
    const val PARTS = 2

    fun sync(reference: Lines, subtitle: Lines, how: Int, reachMs: Int, told: Told): IntArray? = if (!usable) null else runCatching {
        nativeSync(reference.starts, reference.ends, reference.texts, reference.lengths, subtitle.starts, subtitle.ends, subtitle.texts, subtitle.lengths, how, reachMs, told.state)
    }.getOrNull()

    fun syncSound(said: ByteArray, subtitle: Lines, how: Int, reachMs: Int, told: Told): IntArray? = if (!usable) null else runCatching {
        nativeSyncSound(said, subtitle.starts, subtitle.ends, subtitle.texts, subtitle.lengths, how, reachMs, told.state)
    }.getOrNull()

    /** Listens to a film's sound as it is decoded: [hear] each piece of it, then [heard]. */
    class Ear private constructor(private var h: Long) {
        fun hear(sound: FloatArray, n: Int): Boolean = h != 0L && runCatching { nativeHear(h, sound, n) }.getOrDefault(-1) == 1

        /** For every 32 ms of the sound, how likely it is that somebody speaks (0..255). The ear is gone after this. */
        fun heard(): ByteArray? {
            val was = h
            h = 0L
            return if (was == 0L) null else runCatching { nativeHeard(was) }.getOrNull()
        }

        companion object {
            /** [net]: the bytes of assets/nets/speech.bin. */
            fun open(net: ByteArray): Ear? = if (!usable) null else runCatching { nativeEar(net) }.getOrDefault(0L).let { if (it == 0L) null else Ear(it) }
        }
    }

    @JvmStatic external fun nativeSync(
        rs: IntArray, re: IntArray, rt: ByteArray, rl: IntArray, ts: IntArray, te: IntArray, tt: ByteArray, tl: IntArray, how: Int, reach: Int, state: ByteBuffer
    ): IntArray?
    @JvmStatic external fun nativeSyncSound(said: ByteArray, ts: IntArray, te: IntArray, tt: ByteArray, tl: IntArray, how: Int, reach: Int, state: ByteBuffer): IntArray?
    @JvmStatic external fun nativeEar(net: ByteArray): Long
    @JvmStatic external fun nativeHear(ear: Long, sound: FloatArray, n: Int): Int
    @JvmStatic external fun nativeHeard(ear: Long): ByteArray?
}
