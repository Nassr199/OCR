package com.abdulrahman.hardsubocr.core

import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.0.54: a film's sound and the subtitles inside its file (native/film: film.c, libhsocr_film.so), read through the FFmpeg
 * libraries that came with the player. 3.0.58: and its picture, for the films the phone itself does not read ([FilmKind]).
 * One thread at a time for each [Film]; [close] it after.
 */
class Film private constructor(private var h: Long) : Closeable {
    enum class Kind { SOUND, WRITTEN, PICTURES }

    /** A stream of the file: [language] as the file has it («ara», «eng»…), [channels] of a sound. */
    class Track(val index: Int, val kind: Kind, val codec: String, val language: String, val title: String, val channels: Int, val default: Boolean, val forced: Boolean, val hearing: Boolean, val comment: Boolean)

    val tracks: List<Track> by lazy { if (h == 0L) emptyList() else parse(runCatching { nativeTracks(h) }.getOrNull()) }

    /** How long it is in milliseconds; 0 when the file does not say. */
    val lengthMs: Long get() = if (h == 0L) 0L else runCatching { nativeLength(h) }.getOrDefault(0L)

    /** How much of the file has been read, 0 to 1. */
    val done: Float get() = if (h == 0L) 0f else runCatching { nativeDone(h) }.getOrDefault(0) / 1000f

    /** Begins to read the sound of [track]; true when it can be read. Then [read]. */
    fun sound(track: Int): Boolean = h != 0L && runCatching { nativeSound(h, track) }.getOrDefault(-1) == 0

    /** The next samples (one channel, 16 000 a second, the first at the film's beginning): how many; 0: the end; < 0: an error. */
    fun read(into: FloatArray): Int = if (h == 0L) -1 else runCatching { nativeRead(h, into) }.getOrDefault(-1)

    /** The lines of the next [packets] packets of the subtitle [track], into [into]; false once the file has ended. */
    fun lines(track: Int, packets: Int, into: MutableList<SubEntry>): Boolean {
        val b = (if (h == 0L) null else runCatching { nativeLines(h, track, packets) }.getOrNull()) ?: return false
        val q = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val timed = tracks.any { it.index == track && it.codec == "mov_text" }
        while (q.remaining() >= 12) {
            val from = q.int; val to = q.int; val n = q.int
            if (n < 0 || n > q.remaining()) break
            val t = ByteArray(n); q.get(t)
            into.add(SubEntry(from.toLong(), to.toLong(), (if (timed && n > 0) TimedText.read(t) else String(t, Charsets.UTF_8)).replace("\r\n", "\n").replace('\r', '\n').replace("\\N", "\n").replace("\\n", "\n").trim('\n')))
        }
        return true
    }

    /**
     * What the file says of its picture: [codec] by FFmpeg's name for it and the four [letters] the file has for it, [fps] (0: not
     * said), its [profile], the [bits] of a colour, its [transfer] by the standards' number, how it is turned, the file's own kind,
     * and where the picture [ends] (µs) with what stands after its last frame, as an AVI says it (0: nothing does).
     */
    class Facts(
        val codec: String, val letters: String, val width: Int, val height: Int, val fps: Double, val profile: Int, val bits: Int,
        val transfer: Int, val rotation: Int, val container: String, val ends: Long = 0
    )

    /** Null: there is no picture in it. Of a film opened for its picture, like all that follows. */
    val facts: Facts? get() = if (h == 0L) null else facts(runCatching { nativeFacts(h) }.getOrNull())

    /** The times of the next [count] frames from [fromUs] on, as the file has them; nothing is decoded, and it is given up after [ms]. Before [video]. */
    fun times(fromUs: Long, count: Int, ms: Int): LongArray {
        val t = LongArray(count)
        return t.copyOf(if (h == 0L) 0 else runCatching { nativeTimes(h, fromUs, t, ms) }.getOrDefault(0).coerceIn(0, count))
    }

    /** Begins to read the picture, on so many [threads]; true when it can be read. Then [next]. */
    fun video(threads: Int): Boolean = h != 0L && runCatching { nativeVideo(h, threads) }.getOrDefault(-1) == 0

    /** The time (µs) the next frame is shown at, as players count it; then [take] gives its picture. [END], or [WAIT]: nothing came yet, ask again. */
    fun next(): Long = if (h == 0L) END else nativeNext(h)

    /** To the last whole frame at [us] or before it, which is then the [next] one: true when it is the film's first. Null: it cannot be gone to. */
    fun go(us: Long): Boolean? = if (h == 0L) null else when (nativeGo(h, us)) { 1 -> true; 0 -> false; else -> null }

    /** Of the frame in hand, or of the one to come before the first. */
    val width: Int get() = if (h == 0L) 0 else (nativeSize(h) shr 32).toInt()
    val height: Int get() = if (h == 0L) 0 else nativeSize(h).toInt()

    /**
     * The frame in hand, or ([before]) the one that was before the last [next]: [wide] by [high] of 4:2:0, eight bits, its three planes
     * one after the other in [into] (a direct buffer, [room] says how large).
     */
    fun take(into: ByteBuffer, wide: Int, high: Int, before: Boolean = false): Boolean = h != 0L && nativeTake(h, into, wide, high, false, before)

    /** The frame in hand made [wide] by [high], two bytes a point (RGB 565), for the screen. */
    fun small(into: ByteBuffer, wide: Int, high: Int): Boolean = h != 0L && nativeTake(h, into, wide, high, true, false)

    override fun close() {
        val was = h
        h = 0L
        if (was != 0L) runCatching { nativeClose(was) }
    }

    companion object {
        private val lib: Boolean = runCatching { System.loadLibrary("hsocr_film"); true }.getOrElse { false }

        /** The library is there, and FFmpeg's are of the version it was made for. */
        val usable: Boolean by lazy { lib && runCatching { nativeUsable() }.getOrDefault(false) }

        /** The film open at the file descriptor [fd], which stays the caller's; [picture]: for its picture. Null: not a film, or not one that can be read here. */
        fun open(fd: Int, picture: Boolean = false): Film? = if (!usable) null else runCatching { nativeOpen(fd, picture) }.getOrDefault(0L).let { if (it == 0L) null else Film(it) }

        const val END = Long.MIN_VALUE
        const val WAIT = Long.MIN_VALUE + 1

        /** The bytes a frame of this size takes in [take]. */
        fun room(wide: Int, high: Int): Int = wide * high + 2 * ((wide + 1) / 2) * ((high + 1) / 2)

        internal fun facts(b: ByteArray?): Facts? {
            val c = String(b ?: return null, Charsets.UTF_8).split('\t')
            if (c.size < 11) return null
            fun n(k: Int) = c[k].toIntOrNull() ?: 0
            return Facts(c[0], c[1], n(2), n(3), if (n(4) > 0 && n(5) > 0) n(4).toDouble() / n(5) else 0.0, n(6), n(7), n(8), n(9), c[10], c.getOrNull(11)?.toLongOrNull() ?: 0)
        }

        internal fun parse(b: ByteArray?): List<Track> {
            if (b == null) return emptyList()
            return String(b, Charsets.UTF_8).split('\n').mapNotNull { l ->
                val c = l.split('\t')
                val index = c[0].toIntOrNull()
                val kind = when (c.getOrNull(1)) { "sound" -> Kind.SOUND; "written" -> Kind.WRITTEN; "pictures" -> Kind.PICTURES; else -> null }
                if (c.size < 7 || index == null || kind == null) null
                else Track(index, kind, c[2], if (c[3] == "und") "" else c[3], c[4].trim(), c[5].toIntOrNull() ?: 0, 'd' in c[6], 'f' in c[6], 'h' in c[6], 'c' in c[6])
            }
        }

        @JvmStatic external fun nativeUsable(): Boolean
        @JvmStatic external fun nativeOpen(fd: Int, picture: Boolean): Long
        @JvmStatic external fun nativeClose(h: Long)
        @JvmStatic external fun nativeLength(h: Long): Long
        @JvmStatic external fun nativeDone(h: Long): Int
        @JvmStatic external fun nativeTracks(h: Long): ByteArray?
        @JvmStatic external fun nativeSound(h: Long, track: Int): Int
        @JvmStatic external fun nativeRead(h: Long, into: FloatArray): Int
        @JvmStatic external fun nativeLines(h: Long, track: Int, packets: Int): ByteArray?
        @JvmStatic external fun nativeFacts(h: Long): ByteArray?
        @JvmStatic external fun nativeTimes(h: Long, from: Long, to: LongArray, ms: Int): Int
        @JvmStatic external fun nativeVideo(h: Long, threads: Int): Int
        @JvmStatic external fun nativeNext(h: Long): Long
        @JvmStatic external fun nativeGo(h: Long, us: Long): Int
        @JvmStatic external fun nativeSize(h: Long): Long
        @JvmStatic external fun nativeTake(h: Long, to: ByteBuffer, wide: Int, high: Int, small: Boolean, past: Boolean): Boolean
    }
}

/**
 * 3.0.62: a line of an MP4 (3GPP timed text, «tx3g»): how long its words are, its words, then boxes with the looks of some of them. Bold,
 * italic, underlined and coloured letters come out in SubRip's marks, as Subtitle Edit has them (Mp4TextSampleHelper).
 */
internal object TimedText {
    private data class Look(val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val color: Int? = null)

    fun read(b: ByteArray): String {
        fun u16(k: Int) = (b[k].toInt() and 0xFF) shl 8 or (b[k + 1].toInt() and 0xFF)
        if (b.size < 2) return ""
        val n = u16(0)
        if (n == 0 || n > b.size - 2) return ""
        val t = when {
            n >= 2 && u16(2) == 0xFEFF -> String(b, 4, n - 2, Charsets.UTF_16BE)
            n >= 2 && u16(2) == 0xFFFE -> String(b, 4, n - 2, Charsets.UTF_16LE)
            else -> String(b, 2, n, Charsets.UTF_8).removePrefix("\uFEFF")
        }
        val looks = arrayOfNulls<Look>(t.length)
        var k = 2 + n
        while (k + 8 <= b.size) {
            val size = u16(k) shl 16 or u16(k + 2)
            if (size < 8 || size > b.size - k) break
            if (String(b, k + 4, 4, Charsets.ISO_8859_1) == "styl" && size >= 10) {
                val count = u16(k + 8)
                // (QuickTime's own box of that name has other records)
                if (10 + count * 12 == size) for (r in 0 until count) {
                    val at = k + 10 + r * 12
                    val face = b[at + 6].toInt(); val rgb = u16(at + 8) shl 8 or (b[at + 10].toInt() and 0xFF)
                    val color = rgb.takeIf { b[at + 11].toInt() != 0 && rgb != 0xFFFFFF }
                    if (face and 7 == 0 && color == null) continue
                    for (c in u16(at) until minOf(u16(at + 2), t.length)) (looks[c] ?: Look()).let { looks[c] = Look(it.bold || face and 1 != 0, it.italic || face and 2 != 0, it.underline || face and 4 != 0, it.color ?: color) }
                }
            }
            k += size
        }
        if (looks.all { it == null }) return t
        val out = StringBuilder()
        var now: Look? = null
        fun shut() = now?.let { if (it.underline) out.append("</u>"); if (it.italic) out.append("</i>"); if (it.bold) out.append("</b>"); if (it.color != null) out.append("</font>") }
        for (c in t.indices) {
            val l = looks[c]
            if (l != now) { shut(); now = l; l?.let { if (it.color != null) out.append("<font color=\"#%06x\">".format(it.color)); if (it.bold) out.append("<b>"); if (it.italic) out.append("<i>"); if (it.underline) out.append("<u>") } }
            out.append(t[c])
        }
        shut()
        return out.toString()
    }
}
