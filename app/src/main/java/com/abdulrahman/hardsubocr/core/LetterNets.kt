package com.abdulrahman.hardsubocr.core

import java.io.File
import java.io.RandomAccessFile

/**
 * 3.0.52: the networks that tell a subtitle's letters from the scene, read them (3.0.53: the line in three views) and know the
 * language of subtitles, as the app carries them (assets/nets):
 * loaded once, for every reading after it. Without them — an older processor's library, a file missing, a processor on which
 * a picture would take many seconds — the app reads by the closed shapes alone, as 3.0.51 did.
 */
object LetterNets {
    private var tried = false
    /** A picture is about [PICTURE] pixels to the networks in all; one that takes a core longer than this is too much to ask of the phone. */
    private const val PICTURE = 380_000; private const val MOST_MS = 6_000L
    private var finder = 0L; private var closer = 0L; private var reader = 0L; private var language: Language? = null

    /** [open]: the bytes of one of the app's own files, by its name. A few megabytes: not on the main thread. */
    @Synchronized fun load(open: (String) -> ByteArray?) {
        if (tried) return
        tried = true
        if (!RustLetters.usable) return
        fun net(name: String, make: (ByteArray) -> Long): Long = runCatching { open(name)?.let(make) ?: 0L }.getOrDefault(0L)
        finder = net("finder.bin") { RustNet.loadShares(it) }
        closer = net("closer.bin") { RustNet.loadShares(it) }
        reader = net("reader.bin") { RustNet.loadReader(it) }
        if (finder != 0L && closer != 0L) {
            // how long this processor takes: the better of two tries at a small picture
            val w = 384; val h = 64; val grey = IntArray(w * h) { 0xFF808080.toInt() }
            val ms = (0..1).minOf { val t = System.nanoTime(); RustNet.shares(closer, grey, w, h); System.nanoTime() - t } / 1000 * PICTURE / (w * h) / 1000
            DiagLog.i("nets", "زمن عزل النص للصورة على نواة واحدة: نحو $ms مللي ثانية")
            if (ms > MOST_MS) { finder = 0L; closer = 0L; reader = 0L; slow = true }
        }
        language = Language(net("language.bin") { RustNet.loadLanguage(it) }).takeIf { it.usable }
        DiagLog.i("nets", "عزل النص بالشبكات: ${if (eyes != null) "جاهز" else if (slow) "بطيء على هذا الجهاز، يُعزل النص باللون وحده" else "غير متاح، يُعزل النص باللون وحده"} • قارئ التطبيق: ${if (reader != 0L) "جاهز" else "غير متاح"} • لغة الترجمات: ${if (language != null) "جاهزة" else "غير متاحة"}")
    }

    /** The networks are here, and this phone is too slow for them. */
    @Volatile var slow = false
        private set

    /** What tells the letters from the scene, or null. */
    val eyes: LetterEyes? get() = LetterEyes(finder, closer).takeIf { it.usable }

    /** The app's own reader, with the language of subtitles; or null. */
    val check: LetterCheck? get() = if (reader == 0L) null else LetterCheck(reader, language = language)

    /** The letters of one work, to be filled as it is read; [store]: where what was seen of its lines is kept meanwhile. */
    fun video(store: SeenStore? = null): VideoLetters? = check?.let { VideoLetters(reader, it, store) }
}

/** An engine that reads by pages ([PageReader]): what it sees of a video's letters goes to [letters], one for each video or folder. */
interface ReadsPages : java.io.Closeable {
    var letters: VideoLetters?
    /** Whether it reads by pages now, several lines to a request ([Sheaf]): then more lines than requests are at work at once. */
    val byPages: Boolean
}

/**
 * What was seen of the lines of a work (some 40 KB a line: a film has thousands), kept in a file of its own until all its
 * lines are read. Closed, it is deleted.
 */
class SeenStore(private val file: File) : java.io.Closeable {
    private val f = RandomAccessFile(file, "rw").also { it.setLength(0) }
    private var end = 0L

    /** Where [bytes] was put: its place and its length. */
    @Synchronized fun put(bytes: ByteArray): LongArray { val at = end; f.seek(at); f.write(bytes); end += bytes.size; return longArrayOf(at, bytes.size.toLong()) }
    @Synchronized fun get(at: LongArray): ByteArray { val b = ByteArray(at[1].toInt()); f.seek(at[0]); f.readFully(b); return b }
    override fun close() { runCatching { f.close() }; file.delete() }
}
