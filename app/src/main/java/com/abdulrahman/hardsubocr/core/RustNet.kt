package com.abdulrahman.hardsubocr.core

/**
 * 3.0.52: small networks run on the phone's processor (native/rust: net.rs, reader.rs, letters_of.rs, in the letters
 * engine's library): no service, and no library of anyone's. One tells a subtitle's letters from the scene ([shares]); one
 * reads the page they are put on ([see], [speak]) and gets used to the letters of the video at hand ([learn]). Null or 0
 * whenever the library or a network is not there: the caller then goes on without it.
 */
object RustNet {
    /** How much of each pixel of a picture ([w]×[h]) is a letter, tashkeel, the letters' outline: 0 to 255 each. */
    class Shares(val letters: ByteArray, val marks: ByteArray, val outline: ByteArray, val w: Int, val h: Int)

    // a few at a time: each takes a processor core for a fraction of a second, and tens of megabytes
    private val room = java.util.concurrent.Semaphore(maxOf(2, Runtime.getRuntime().availableProcessors() / 2))

    fun loadShares(bytes: ByteArray): Long = if (!RustLetters.usable) 0L else runCatching { nativeLoad(bytes) }.getOrDefault(0L)
    fun loadReader(bytes: ByteArray): Long = if (!RustLetters.usable) 0L else runCatching { nativeReader(bytes) }.getOrDefault(0L)

    fun shares(net: Long, argb: IntArray, w: Int, h: Int): Shares? {
        if (net == 0L || w < 1 || h < 1 || argb.size != w * h) return null
        val s = Shares(ByteArray(w * h), ByteArray(w * h), ByteArray(w * h), w, h)
        return if (one { nativeShares(net, argb, w, h, s.letters, s.marks, s.outline) } == 1) s else null
    }

    /** The letters the reader's classes stand for, from class 1 on. */
    fun letters(reader: Long): String = if (reader == 0L) "" else runCatching { nativeLetters(reader) }.getOrDefault("")

    /** What the reader sees at the places of a [page] ([w]×[h], a byte a pixel, 0 for ink), in a form of its own; null: no text. */
    fun see(reader: Long, page: ByteArray, w: Int, h: Int): ByteArray? =
        if (reader == 0L || page.size != w * h) null else one { nativeSee(reader, page, w, h) }

    /** For every place of what was [seen], the probability of every class: by what was learned of a video ([top]), or as the reader is (0). */
    fun speak(reader: Long, top: Long, seen: ByteArray): FloatArray? = if (reader == 0L) null else runCatching { nativeSpeak(reader, top, seen) }.getOrNull()

    /** The reader used to a video's letters: from lines of it, what was [seen] of each and its [letters] (classes). [forget] it after. */
    fun learn(reader: Long, seen: Array<ByteArray>, letters: Array<ShortArray>, steps: Int, batch: Int, rate: Float, keep: Float): Long =
        if (reader == 0L || seen.isEmpty()) 0L else runCatching { nativeLearn(reader, seen, letters, steps, batch, rate, keep) }.getOrDefault(0L)

    fun forget(top: Long) { if (top != 0L) nativeForget(top) }

    private fun <T> one(run: () -> T): T? {
        room.acquireUninterruptibly()
        return try { run() } catch (e: Throwable) { null } finally { room.release() }
    }

    @JvmStatic external fun nativeLoad(bytes: ByteArray): Long
    @JvmStatic external fun nativeShares(net: Long, argb: IntArray, w: Int, h: Int, letters: ByteArray, marks: ByteArray, outline: ByteArray): Int
    @JvmStatic external fun nativeReader(bytes: ByteArray): Long
    @JvmStatic external fun nativeLetters(reader: Long): String
    @JvmStatic external fun nativeSee(reader: Long, page: ByteArray, w: Int, h: Int): ByteArray?
    @JvmStatic external fun nativeSpeak(reader: Long, top: Long, seen: ByteArray): FloatArray?
    @JvmStatic external fun nativeLearn(reader: Long, seen: Array<ByteArray>, letters: Array<ShortArray>, steps: Int, batch: Int, rate: Float, keep: Float): Long
    @JvmStatic external fun nativeForget(top: Long)
}
