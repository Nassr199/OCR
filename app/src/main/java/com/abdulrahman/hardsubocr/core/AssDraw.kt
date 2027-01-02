package com.abdulrahman.hardsubocr.core

import java.io.Closeable
import java.nio.ByteBuffer

/**
 * 3.0.59: a subtitle drawn as players draw it: by libass, the one inside the player's own library (native/ass, libhsocr_ass.so).
 * What it shows of a script — its styles, its tags, its movements — is what the same file shows in mpv and in every other
 * player that draws with libass. One thread at a time; [close] it after.
 */
class AssDraw private constructor(private var h: Long) : Closeable {
    private val b = IntArray(4)
    /** Of the picture drawn last: where it lies and how large it is. */
    var left = 0; private set
    var top = 0; private set
    var width = 0; private set
    var height = 0; private set

    /** The whole subtitle as its file has it; null: none. With [alone]: one line of it, for [where]. */
    fun script(text: String?, alone: Boolean = false): Boolean = h != 0L && nativeScript(h, text?.toByteArray(Charsets.UTF_8), alone)

    /** A font beside the phone's own. */
    fun font(name: String, data: ByteArray) { if (h != 0L) nativeFont(h, name, data) }

    /** It is drawn [w] by [high] points, over a film of [filmW] by [filmH] (0: not known). */
    fun size(w: Int, high: Int, filmW: Int, filmH: Int) { if (h != 0L) nativeSize(h, w, high, filmW, filmH) }

    /** What is there at [ms]: [NOTHING], what was drawn last and is there still ([SAME]), or another picture ([OTHER]), which [take] gives. */
    fun frame(ms: Long): Int {
        if (h == 0L) return NOTHING
        val f = nativeFrame(h, ms, b)
        if (f != NOTHING) { left = b[0]; top = b[1]; width = b[2] - b[0]; height = b[3] - b[1] }
        return f
    }

    /** The picture of the last [frame], [width] by [height], into a direct buffer of [room] bytes: RGBA, the colours multiplied by the alpha. */
    fun take(into: ByteBuffer): Boolean = h != 0L && nativeTake(h, into)
    val room: Int get() = width * height * 4

    /** Where the letters of the line given alone are at [ms], among all the lines: left, top, right, bottom. Null: nothing of it is there. */
    fun where(ms: Long): IntArray? = if (h != 0L && nativeWhere(h, ms, b)) b.copyOf() else null

    /** What libass said of the fonts it took since it was last asked: the one asked for, and the file that was found for it. */
    fun fonts(): List<Pair<String, String>> = if (h == 0L) emptyList() else said(nativeSaid(h))

    override fun close() {
        val was = h
        h = 0L
        if (was != 0L) nativeClose(was)
    }

    companion object {
        const val NOTHING = 0
        const val SAME = 1
        const val OTHER = 2

        private val lib: Boolean = runCatching { System.loadLibrary("hsocr_ass"); true }.getOrElse { false }
        /** libass is there, and of the version this was made for. */
        val usable: Boolean by lazy { lib && runCatching { nativeVersion() }.getOrDefault(0) != 0 }

        /** [family]: the font for what is written in one that is not there. */
        fun open(family: String): AssDraw? = if (!usable) null else runCatching { nativeOpen(family) }.getOrDefault(0L).let { if (it == 0L) null else AssDraw(it) }

        private val ASKED = Regex("^fontselect: (?:Using default font(?: family)?: )?\\((.*), \\d+, \\d+\\) -> (.*)$")
        internal fun said(text: String): List<Pair<String, String>> = text.lines().mapNotNull { l -> ASKED.find(l)?.let { it.groupValues[1] to it.groupValues[2] } }

        @JvmStatic external fun nativeVersion(): Int
        @JvmStatic external fun nativeOpen(family: String?): Long
        @JvmStatic external fun nativeClose(h: Long)
        @JvmStatic external fun nativeFont(h: Long, name: String, data: ByteArray)
        @JvmStatic external fun nativeScript(h: Long, text: ByteArray?, alone: Boolean): Boolean
        @JvmStatic external fun nativeSize(h: Long, w: Int, high: Int, filmW: Int, filmH: Int)
        @JvmStatic external fun nativeFrame(h: Long, ms: Long, box: IntArray): Int
        @JvmStatic external fun nativeTake(h: Long, into: ByteBuffer): Boolean
        @JvmStatic external fun nativeWhere(h: Long, ms: Long, box: IntArray): Boolean
        @JvmStatic external fun nativeSaid(h: Long): String
    }
}
