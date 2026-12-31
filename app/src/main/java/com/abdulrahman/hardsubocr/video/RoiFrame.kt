package com.abdulrahman.hardsubocr.video

import android.graphics.Rect
import com.abdulrahman.hardsubocr.core.Negative
import com.abdulrahman.hardsubocr.core.YuvArgb

/**
 * Copy of the subtitle region of one decoded frame (luma full resolution, chroma half), so the
 * hardware decoder's buffer can be released at once and the frame analysed on another core.
 * Handles 8-bit YUV_420_888 (planar or semi-planar) and 10-bit P010 (high byte), any strides.
 */
class RoiFrame(
    val w: Int, val h: Int,
    /** 3.0.61: the shorter side of the whole picture, by which its letters are measured ([com.abdulrahman.hardsubocr.core.ClassicViews.sizeIn]); 0: not known. */
    val side: Int = 0
) {
    val y = ByteArray(w * h)
    private val cw = maxOf(1, w / 2)
    private val ch = maxOf(1, h / 2)
    val u = ByteArray(cw * ch)
    val v = ByteArray(cw * ch)
    private var row = ByteArray(0)
    var ptsUs = 0L

    fun fill(image: Picture, r: Rect) {
        val hi = if (image.format == FORMAT_P010) 1 else 0
        copy(image.planes[0], r.left, r.top, w, h, hi, y)
        copy(image.planes[1], r.left / 2, r.top / 2, cw, ch, hi, u)
        copy(image.planes[2], r.left / 2, r.top / 2, cw, ch, hi, v)
    }

    private fun copy(pl: Picture.Plane, x0: Int, y0: Int, cols: Int, rows: Int, hi: Int, dst: ByteArray) {
        val buf = pl.buffer.duplicate()
        val rs = pl.rowStride
        val ps = pl.pixelStride
        val need = (cols - 1) * ps + 1 + hi
        if (row.size < need) row = ByteArray(need)
        for (j in 0 until rows) {
            val start = (y0 + j) * rs + x0 * ps
            if (start >= buf.limit()) break
            val len = minOf(need, buf.limit() - start)
            buf.position(start)
            buf.get(row, 0, len)
            val o = j * cols
            if (ps == 1 && hi == 0) {
                System.arraycopy(row, 0, dst, o, minOf(cols, len))
            } else {
                var k = hi
                for (i in 0 until cols) {
                    if (k < len) dst[o + i] = row[k]
                    k += ps
                }
            }
        }
    }

    /** 3.0.60: becomes the negative of [of] ([Negative]), a frame of the same size. */
    fun negativeOf(of: RoiFrame) {
        Negative.light(of.y, y); Negative.colour(of.u, u); Negative.colour(of.v, v)
        ptsUs = of.ptsUs
    }

    /** 3.0.63: becomes [of], a frame of the same size, as [view] shows it. */
    fun seenBy(of: RoiFrame, view: com.abdulrahman.hardsubocr.core.ColourView) {
        view.light(of.y, of.u, of.v, w, h, y); u.fill(-128); v.fill(-128)
        ptsUs = of.ptsUs
    }

    /** BT.601 limited-range → ARGB, every [step] pixels (same math as [Yuv.toArgb]; the code is [YuvArgb]). */
    fun toArgb(step: Int): IntArray = YuvArgb.argb(y, u, v, w, h, step)

    private companion object {
        const val FORMAT_P010 = 0x36
    }
}
