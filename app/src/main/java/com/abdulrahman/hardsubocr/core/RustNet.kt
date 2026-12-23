package com.abdulrahman.hardsubocr.core

/**
 * 3.0.52: small networks run on the phone's processor (native/rust: net.rs, reader.rs, letters_of.rs, language.rs, in the
 * letters engine's library): no service, and no library of anyone's. One tells a subtitle's letters from the scene ([shares]);
 * one reads the line, by its picture and the pages made of its letters ([rows], [see], [speak]), and gets used to the letters
 * of the work at hand ([learn]); one knows which letters follow which in subtitles ([likely]). Null or 0 whenever the library
 * or a network is not there: the caller then goes on without it.
 */
object RustNet {
    /** How much of each pixel of a picture ([w]×[h]) is a letter, tashkeel, the letters' outline: 0 to 255 each. */
    class Shares(val letters: ByteArray, val marks: ByteArray, val outline: ByteArray, val w: Int, val h: Int)

    // a few at a time: each takes a processor core for a fraction of a second, and tens of megabytes
    private val room = java.util.concurrent.Semaphore(maxOf(2, Runtime.getRuntime().availableProcessors() / 2))

    fun loadShares(bytes: ByteArray): Long = if (!RustLetters.usable) 0L else runCatching { nativeLoad(bytes) }.getOrDefault(0L)
    fun loadReader(bytes: ByteArray): Long = if (!RustLetters.usable) 0L else runCatching { nativeReader(bytes) }.getOrDefault(0L)
    fun loadLanguage(bytes: ByteArray): Long = if (!RustLetters.usable) 0L else runCatching { nativeLanguage(bytes) }.getOrDefault(0L)

    fun shares(net: Long, argb: IntArray, w: Int, h: Int): Shares? {
        if (net == 0L || w < 1 || h < 1 || argb.size != w * h) return null
        val s = Shares(ByteArray(w * h), ByteArray(w * h), ByteArray(w * h), w, h)
        return if (one { nativeShares(net, argb, w, h, s.letters, s.marks, s.outline) } == 1) s else null
    }

    /** The letters the reader's classes stand for, from class 1 on. */
    fun letters(reader: Long): String = if (reader == 0L) "" else runCatching { nativeLetters(reader) }.getOrDefault("")

    /**
     * A line's rows, cut out to be read: its [picture], and the pages made of its letters, either of which may be missing;
     * [tall]: how high the letters are on the first there is. In a form of its own; null: no row of text.
     */
    fun rows(picture: Pixels, net: SubtitlePage.Page?, shapes: SubtitlePage.Page?, tall: Float): ByteArray? {
        if (net == null && shapes == null || !RustLetters.usable) return null
        fun ink(p: SubtitlePage.Page?) = p?.let { q -> ByteArray(q.w * q.h) { (q.argb[it] and 255).toByte() } }
        return one { nativeRows(picture.argb, picture.w, picture.h, ink(net), net?.w ?: 0, net?.h ?: 0, ink(shapes), shapes?.w ?: 0, shapes?.h ?: 0, tall) }
    }

    /** What the reader sees at the places of a line's [rows] at its [look]th look (reader.rs: looks), in a form of its own; null: none of them is of the subtitle. */
    fun see(reader: Long, rows: ByteArray, look: Int): ByteArray? = if (reader == 0L) null else one { nativeSee(reader, rows, look) }

    /** How far the letters of each of a line's [rows] lean to the right at the top, as a part of their height; 0: they stand upright. */
    fun leans(rows: ByteArray): FloatArray = one { nativeLeans(rows) }?.let { l -> FloatArray(l.size) { l[it] / 100f } } ?: FloatArray(0)

    /** How many places each row of what was [seen] has. */
    fun places(seen: ByteArray): IntArray {
        fun u(i: Int) = (seen[4 * i].toInt() and 255) or ((seen[4 * i + 1].toInt() and 255) shl 8) or ((seen[4 * i + 2].toInt() and 255) shl 16) or ((seen[4 * i + 3].toInt() and 255) shl 24)
        if (seen.size < 8) return IntArray(0)
        val n = u(0); return if (n !in 1..64 || seen.size < 8 + 4 * n) IntArray(0) else IntArray(n) { u(it + 1) }
    }

    /** For every place of what was [seen], the probability of every class: by what was learned of a video ([top]), or as the reader is (0). */
    fun speak(reader: Long, top: Long, seen: ByteArray): FloatArray? = if (reader == 0L) null else runCatching { nativeSpeak(reader, top, seen) }.getOrNull()

    /** The reader used to a video's letters: from lines of it, what was [seen] of each and its [letters] (classes). [forget] it after. */
    fun learn(reader: Long, seen: Array<ByteArray>, letters: Array<ShortArray>, steps: Int, batch: Int, rate: Float, keep: Float): Long =
        if (reader == 0L || seen.isEmpty()) 0L else runCatching { nativeLearn(reader, seen, letters, steps, batch, rate, keep) }.getOrDefault(0L)

    /** How likely each of the [lines] (its letters, as the [language] numbers them) is in a subtitle: natural logarithms; null: it cannot be asked. */
    fun likely(language: Long, lines: List<ByteArray>): FloatArray? {
        if (language == 0L || lines.isEmpty()) return null
        val all = ByteArray(lines.sumOf { it.size }); var at = 0; for (l in lines) { l.copyInto(all, at); at += l.size }
        return one { nativeLikely(language, all, IntArray(lines.size) { lines[it].size }) }?.takeIf { it.size == lines.size }
    }

    fun forget(top: Long) { if (top != 0L) nativeForget(top) }

    private fun <T> one(run: () -> T): T? {
        room.acquireUninterruptibly()
        return try { run() } catch (e: Throwable) { null } finally { room.release() }
    }

    @JvmStatic external fun nativeLoad(bytes: ByteArray): Long
    @JvmStatic external fun nativeShares(net: Long, argb: IntArray, w: Int, h: Int, letters: ByteArray, marks: ByteArray, outline: ByteArray): Int
    @JvmStatic external fun nativeReader(bytes: ByteArray): Long
    @JvmStatic external fun nativeLetters(reader: Long): String
    @JvmStatic external fun nativeRows(argb: IntArray, w: Int, h: Int, net: ByteArray?, nw: Int, nh: Int, shapes: ByteArray?, sw: Int, sh: Int, tall: Float): ByteArray?
    @JvmStatic external fun nativeSee(reader: Long, rows: ByteArray, look: Int): ByteArray?
    @JvmStatic external fun nativeLeans(rows: ByteArray): ByteArray?
    @JvmStatic external fun nativeLanguage(bytes: ByteArray): Long
    @JvmStatic external fun nativeLikely(language: Long, letters: ByteArray, lengths: IntArray): FloatArray?
    @JvmStatic external fun nativeSpeak(reader: Long, top: Long, seen: ByteArray): FloatArray?
    @JvmStatic external fun nativeLearn(reader: Long, seen: Array<ByteArray>, letters: Array<ShortArray>, steps: Int, batch: Int, rate: Float, keep: Float): Long
    @JvmStatic external fun nativeForget(top: Long)
}
