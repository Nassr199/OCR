package com.abdulrahman.hardsubocr.core

/**
 * 3.0.34: the picture of the subtitle area, from the planes [com.abdulrahman.hardsubocr.video.RoiFrame] keeps
 * (luma [w]×[h], chroma max(1, w/2)×max(1, h/2)): BT.601 limited-range → ARGB, every [step] pixels (same math
 * as [Yuv.toArgb]). Moved here unchanged from RoiFrame.toArgb so that plain Kotlin (the checks in CI) runs the
 * very code the app runs; [RustLetters] gives the same ints.
 */
object YuvArgb {
    fun argb(y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, step: Int): IntArray {
        val cw = maxOf(1, w / 2)
        val ch = maxOf(1, h / 2)
        val ow = maxOf(1, w / step)
        val oh = maxOf(1, h / step)
        val px = IntArray(ow * oh)
        for (j in 0 until oh) {
            val sy = j * step
            val cy = minOf(ch - 1, sy shr 1)
            val o = j * ow
            for (i in 0 until ow) {
                val sx = i * step
                val cx = minOf(cw - 1, sx shr 1)
                val yy = (y[sy * w + sx].toInt() and 0xFF) - 16
                val uu = (u[cy * cw + cx].toInt() and 0xFF) - 128
                val vv = (v[cy * cw + cx].toInt() and 0xFF) - 128
                val c = (if (yy < 0) 0 else yy) * 1192
                var rr = (c + 1634 * vv) shr 10
                var gg = (c - 833 * vv - 400 * uu) shr 10
                var bb = (c + 2066 * uu) shr 10
                if (rr < 0) rr = 0 else if (rr > 255) rr = 255
                if (gg < 0) gg = 0 else if (gg > 255) gg = 255
                if (bb < 0) bb = 0 else if (bb > 255) bb = 255
                px[o + i] = -0x1000000 or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return px
    }
}
