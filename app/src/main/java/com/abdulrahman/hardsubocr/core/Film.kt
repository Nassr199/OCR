package com.abdulrahman.hardsubocr.core

import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 3.0.54: a film's sound and the subtitles inside its file (native/film: film.c, libhsocr_film.so), read through the FFmpeg
 * libraries that came with the player. One thread at a time for each [Film]; [close] it after.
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
        while (q.remaining() >= 12) {
            val from = q.int; val to = q.int; val n = q.int
            if (n < 0 || n > q.remaining()) break
            val t = ByteArray(n); q.get(t)
            into.add(SubEntry(from.toLong(), to.toLong(), String(t, Charsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n').replace("\\N", "\n").replace("\\n", "\n").trim('\n')))
        }
        return true
    }

    override fun close() {
        val was = h
        h = 0L
        if (was != 0L) runCatching { nativeClose(was) }
    }

    companion object {
        private val lib: Boolean = runCatching { System.loadLibrary("hsocr_film"); true }.getOrElse { false }

        /** The library is there, and FFmpeg's are of the version it was made for. */
        val usable: Boolean by lazy { lib && runCatching { nativeUsable() }.getOrDefault(false) }

        /** The film open at the file descriptor [fd], which stays the caller's; null: not a film, or not one that can be read here. */
        fun open(fd: Int): Film? = if (!usable) null else runCatching { nativeOpen(fd) }.getOrDefault(0L).let { if (it == 0L) null else Film(it) }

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
        @JvmStatic external fun nativeOpen(fd: Int): Long
        @JvmStatic external fun nativeClose(h: Long)
        @JvmStatic external fun nativeLength(h: Long): Long
        @JvmStatic external fun nativeDone(h: Long): Int
        @JvmStatic external fun nativeTracks(h: Long): ByteArray?
        @JvmStatic external fun nativeSound(h: Long, track: Int): Int
        @JvmStatic external fun nativeRead(h: Long, into: FloatArray): Int
        @JvmStatic external fun nativeLines(h: Long, track: Int, packets: Int): ByteArray?
    }
}
