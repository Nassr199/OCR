package com.abdulrahman.hardsubocr.core

/** The names the pictures of a video are saved by. */
object FrameComposite {
    /**
     * VideoSubFinder file name, byte-compatible with its OCR/"join images" stage:
     * `h_mm_ss_mmm__h_mm_ss_mmm_` + `%.1d%.4d%.4d%.4d%.4d%.4d%.4d` (line, xmin, ymin, w, h, W, H).
     * [endMs]: when the first frame without the line is shown, as in the subtitle made of the pictures. (3.0.64: VSF writes a thousandth
     * less, and so did the app: for that thousandth the film still had its line, and the subtitle none.)
     */
    fun vsfFileName(startMs: Long, endMs: Long, xmin: Int, ymin: Int, w: Int, h: Int, frameW: Int, frameH: Int, ext: String): String {
        val end = maxOf(startMs, endMs)
        fun d4(v: Int) = v.coerceIn(0, 9999).toString().padStart(4, '0')
        val suffix = "0" + d4(xmin) + d4(ymin) + d4(w) + d4(h) + d4(frameW) + d4(frameH)
        return Timestamps.vsfPart(startMs) + "__" + Timestamps.vsfPart(end) + "_" + suffix + "." + ext
    }
}
