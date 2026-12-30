package com.abdulrahman.hardsubocr.core

import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * 3.0.61: a picture put away while it waits, to the bit, in a quarter of its room or less: green by the pixels beside and above
 * it, red and blue by how far they are from green, and what is left of each by how often it comes. [LetterTrack] keeps the first
 * pictures of a large area so, until the look of the film's subtitles is known.
 */
internal class Packed private constructor(private val w: Int, private val n: Int, private val bytes: ByteArray) {
    val size get() = bytes.size

    fun open(): IntArray {
        val p = ByteArray(3 * n)
        val inf = Inflater(true)
        try { inf.setInput(bytes); var at = 0; while (at < p.size) { val k = inf.inflate(p, at, p.size - at); check(k > 0) { "a picture put away is not whole" }; at += k } } finally { inf.end() }
        val out = IntArray(n)
        var i = 0
        while (i < n) {
            var g = 0; var rg = 0; var bg = 0; val end = minOf(i + w, n)
            while (i < end) {
                val up = if (i >= w) (out[i - w] ushr 8) and 255 else g
                val c = if (i >= w && i % w > 0) (out[i - w - 1] ushr 8) and 255 else up
                g = (guess(g, up, c, i % w == 0) + p[i]) and 255
                rg = (rg + p[n + i]) and 255; bg = (bg + p[2 * n + i]) and 255
                out[i] = (0xFF shl 24) or (((g + rg) and 255) shl 16) or (g shl 8) or ((g + bg) and 255)
                i++
            }
        }
        return out
    }

    companion object {
        /** [argb], [w] pixels wide; null where it has a pixel that is not opaque. */
        fun of(argb: IntArray, w: Int): Packed? {
            val n = argb.size; val p = ByteArray(3 * n)
            var i = 0
            while (i < n) {
                var left = 0; var rg = 0; var bg = 0; val end = minOf(i + w, n); val row = i
                while (i < end) {
                    val v = argb[i]; if (v ushr 24 != 255) return null
                    val g = (v ushr 8) and 255
                    val up = if (i >= w) (argb[i - w] ushr 8) and 255 else left
                    val c = if (i >= w && i > row) (argb[i - w - 1] ushr 8) and 255 else up
                    p[i] = (g - guess(left, up, c, i == row)).toByte()
                    val r = ((v ushr 16) - g) and 255; val b = (v - g) and 255
                    p[n + i] = (r - rg).toByte(); p[2 * n + i] = (b - bg).toByte()
                    left = g; rg = r; bg = b
                    i++
                }
            }
            val d = Deflater(1, true)
            try {
                d.setStrategy(Deflater.HUFFMAN_ONLY); d.setInput(p); d.finish()
                var to = ByteArray(n + 64); var at = 0
                while (!d.finished()) { if (at == to.size) to = to.copyOf(to.size * 2); at += d.deflate(to, at, to.size - at) }
                return Packed(w, n, to.copyOf(at))
            } finally { d.end() }
        }

        /** What a pixel's green should be: that of the one before it, the one above it, or as far from both as they are from the one between them. */
        private fun guess(left: Int, up: Int, between: Int, first: Boolean): Int {
            if (first) return up
            val hi = if (left > up) left else up; val lo = if (left > up) up else left
            return if (between >= hi) lo else if (between <= lo) hi else left + up - between
        }
    }
}
