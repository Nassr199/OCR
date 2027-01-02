package com.abdulrahman.hardsubocr.core

/**
 * 3.0.63: a film as it is seen by the two colours a line is drawn in, its letters' and their outline's (r, g, b each): every pixel by how
 * far it is on the way from the outline's colour to the letters', less what it is off that way. The letters are white then and their
 * outline black, whatever they are drawn in — magenta in yellow, blue in a darker blue, pink in brown —, and the letters engine, which
 * looks for light letters in a dark outline, follows them as it follows any other: the same code, in Kotlin, in Rust or on the graphics
 * processor, shown another picture ([Negative] is the like of it for dark letters).
 *
 * Which films need it, and by which colours, is told before they are gone through ([FilmColours]).
 */
class ColourView(letters: IntArray, outline: IntArray) {
    // (a look's colours differ by one or two from processor to processor: the lines are not to)
    val letters = IntArray(3) { round(letters[it]) }; val outline = IntArray(3) { round(outline[it]) }
    private val dx = this.letters[0] - this.outline[0]; private val dy = this.letters[1] - this.outline[1]; private val dz = this.letters[2] - this.outline[2]
    private val far2 = maxOf(1, dx * dx + dy * dy + dz * dz)

    /** What of a line in these colours the engine finds as it always does, light in dark: its letters, or an outline lighter than they are. */
    val found: List<IntArray> = if (inLight(this.letters, this.outline)) listOf(this.letters, this.outline) else listOf(this.letters)

    /** The frame's light as it is seen so, 16 the outline's to 235 the letters', into [to]; [y], [u] and [v] as [YuvArgb.argb] takes them, [w]×[h]. */
    fun light(y: ByteArray, u: ByteArray, v: ByteArray, w: Int, h: Int, to: ByteArray) {
        val cw = maxOf(1, w / 2); val ch = maxOf(1, h / 2); val ox = outline[0]; val oy = outline[1]; val oz = outline[2]; val way = 255f / far2
        for (j in 0 until h) {
            val o = j * w; val c0 = minOf(ch - 1, j shr 1) * cw
            for (i in 0 until w) {
                val at = c0 + minOf(cw - 1, i shr 1); val uu = (u[at].toInt() and 0xFF) - 128; val vv = (v[at].toInt() and 0xFF) - 128
                val yy = (y[o + i].toInt() and 0xFF) - 16; val c = (if (yy < 0) 0 else yy) * 1192
                var r = (c + 1634 * vv) shr 10; var g = (c - 833 * vv - 400 * uu) shr 10; var b = (c + 2066 * uu) shr 10
                if (r < 0) r = 0 else if (r > 255) r = 255; if (g < 0) g = 0 else if (g > 255) g = 255; if (b < 0) b = 0 else if (b > 255) b = 255
                r -= ox; g -= oy; b -= oz
                val dot = r * dx + g * dy + b * dz
                if (dot <= 0) { to[o + i] = 16; continue }
                var k = dot * way; val off2 = r * r + g * g + b * b - dot.toFloat() * dot / far2
                if (k > 255f) k = 255f
                if (off2 > ASIDE * ASIDE) { k -= SLOPE * (Math.sqrt(off2.toDouble()).toFloat() - ASIDE); if (k < 0f) k = 0f }
                to[o + i] = (16 + (k * 219f / 255f).toInt()).toByte()
            }
        }
    }

    // a picture has no more contrast between letters and outline than they have on the film: its coding's noise is no greater in it
    private val grey = IntArray(256) { v -> val k = (v.coerceIn(16, 235) - 16) / 219.0; val low = WHITE * minOf(1.0, Math.sqrt(far2.toDouble()) / WHITE); val q = Math.round(LIGHT - (1 - k) * low).toInt().coerceIn(0, 255); (0xFF shl 24) or (q * 0x010101) }

    /** The picture of a frame's [light], every [step]th pixel of it: in shades of grey, its letters nearly white. */
    fun picture(light: ByteArray, w: Int, h: Int, step: Int = 1): IntArray {
        val ow = maxOf(1, w / step); val oh = maxOf(1, h / step)
        return IntArray(ow * oh) { grey[light[it / ow * step * w + it % ow * step].toInt() and 0xFF] }
    }

    override fun toString() = "#%02X%02X%02X/#%02X%02X%02X".format(letters[0], letters[1], letters[2], outline[0], outline[1], outline[2])

    companion object {
        @JvmField var ASIDE = 60f; @JvmField var SLOPE = 2f     // so far off the way between the two is the coding's; what is farther loses twice that
        /** How light its letters are in its [picture]. */
        const val LIGHT = 235.0; private const val WHITE = 215.0
        /** Whether an outline is lighter than its letters, plainly. */
        fun inLight(letters: IntArray, outline: IntArray) = light(outline) >= light(letters) + LIGHTER
        private fun light(c: IntArray) = (c[0] * 299 + c[1] * 587 + c[2] * 114) / 1000
        private const val LIGHTER = 20
        private fun round(v: Int) = ((v.coerceIn(0, 255) + 2) / 4 * 4).coerceAtMost(255)

        /**
         * The letters by the dialogue's own colours, [by], and on the rows where these show next to none, those the engine finds as it
         * always does ([usual]): a word all of which the scene behind has tinged is not in those colours. On the rows of a line that they
         * do show, theirs alone: with half of another's letters among them it would be another line on every frame.
         */
        fun rows(by: IntArray?, usual: IntArray?, w: Int): IntArray? {
            if (by == null || usual == null) return by ?: usual
            val h = by.size / w; val a = IntArray(h); val b = IntArray(h)
            for (y in 0 until h) { var m = 0; var n = 0; for (i in y * w until y * w + w) { if (by[i] != -1) m++; if (usual[i] != -1) n++ }; a[y] = m; b[y] = n }
            var out: IntArray? = null; var y = 0
            while (y < h) {
                if (b[y] == 0) { y++; continue }
                // a row of letters, their dots and all
                var e = y; var gap = 0; var k = y; while (k < h && gap <= ROWS_GAP) { if (b[k] > 0) { e = k; gap = 0 } else gap++; k++ }
                var m = 0; var n = 0; for (q in y..e) { m += a[q]; n += b[q] }
                if (m * NEXT_TO_NONE < n) { val o = out ?: by.copyOf().also { out = it }; System.arraycopy(usual, y * w, o, y * w, (e - y + 1) * w) }
                y = e + 1
            }
            return out ?: by
        }
        private const val ROWS_GAP = 3; private const val NEXT_TO_NONE = 5

        /** What either of the two finds: letters' pixels (-1: none, as [ClassicViews.engineLetters] has them). */
        fun both(a: IntArray?, b: IntArray?): IntArray? = if (a == null) b else if (b == null) a else IntArray(a.size) { if (a[it] != -1) a[it] else b[it] }
    }
}
