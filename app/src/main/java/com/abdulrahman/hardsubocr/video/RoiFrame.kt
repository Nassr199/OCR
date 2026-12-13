package com.abdulrahman.hardsubocr.video

import android.graphics.Rect
import android.media.Image
import com.abdulrahman.hardsubocr.core.LumaGrid
import com.abdulrahman.hardsubocr.core.YuvArgb

/**
 * Copy of the subtitle region of one decoded frame (luma full resolution, chroma half), so the
 * hardware decoder's buffer can be released at once and the frame analysed on another core.
 * Handles 8-bit YUV_420_888 (planar or semi-planar) and 10-bit P010 (high byte), any strides.
 */
class RoiFrame(val w: Int, val h: Int) {
    val y = ByteArray(w * h)
    private val cw = maxOf(1, w / 2)
    private val ch = maxOf(1, h / 2)
    val u = ByteArray(cw * ch)
    val v = ByteArray(cw * ch)
    private var row = ByteArray(0)
    var ptsUs = 0L

    fun fill(image: Image, r: Rect) {
        val hi = if (image.format == FORMAT_P010) 1 else 0
        copy(image.planes[0], r.left, r.top, w, h, hi, y)
        copy(image.planes[1], r.left / 2, r.top / 2, cw, ch, hi, u)
        copy(image.planes[2], r.left / 2, r.top / 2, cw, ch, hi, v)
    }

    private fun copy(pl: Image.Plane, x0: Int, y0: Int, cols: Int, rows: Int, hi: Int, dst: ByteArray) {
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

    /** Same sampling as [Yuv.lumaGrid] (nearest pixel every [step]). */
    fun grid(step: Int): LumaGrid {
        val gw = maxOf(1, w / step)
        val gh = maxOf(1, h / step)
        val data = ByteArray(gw * gh)
        for (gy in 0 until gh) {
            val src = gy * step * w
            val o = gy * gw
            for (gx in 0 until gw) data[o + gx] = y[src + gx * step]
        }
        return LumaGrid(gw, gh, data)
    }

    /** BT.601 limited-range → ARGB, every [step] pixels (same math as [Yuv.toArgb]; the code is [YuvArgb]). */
    fun toArgb(step: Int): IntArray = YuvArgb.argb(y, u, v, w, h, step)

    private companion object {
        const val FORMAT_P010 = 0x36
    }
}
