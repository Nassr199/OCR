package com.abdulrahman.hardsubocr.img

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.ImageCropper
import com.abdulrahman.hardsubocr.core.ImagePreparer
import com.abdulrahman.hardsubocr.core.ImageV26
import com.abdulrahman.hardsubocr.core.LensProtocol
import com.abdulrahman.hardsubocr.core.OcrError
import com.abdulrahman.hardsubocr.core.PageReader
import com.abdulrahman.hardsubocr.core.Pixels
import com.abdulrahman.hardsubocr.core.PngGray
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.SavedPicture
import com.abdulrahman.hardsubocr.core.SubtitleFrame
import com.abdulrahman.hardsubocr.core.SubtitlePage
import com.abdulrahman.hardsubocr.core.isClassicOcr
import java.io.ByteArrayOutputStream

/**
 * - Google Lens gets JPEG ≤ 1500 px (2.8.0): what Chrome's own Lens upload is (JPEG). A JPEG source
 *   that fits goes as it is, with no re-encoding; anything else is encoded at [LENS_JPEG_QUALITY].
 *   Live bench (37 frames, same size): PNG 216 KB / median 559 ms; JPEG q95 44 KB / 409 ms; q85
 *   24 KB / 385 ms — the same readings (32/37 exact, 28/37 shape; errors 14 → 13). Vision keeps PNG.
 * - enhance = false: Vision gets PNG ≤ 1500 px; Gemini/OpenRouter get the original PNG/JPEG/WebP bytes.
 * - enhance = true : v2.6 prepare_image_for_ocr() (Pillow-identical) → 8-bit grayscale PNG.
 *   [cropBand] keeps only the subtitle band; it is switched off for video crops (already the ROI).
 *   For Gemini/OpenRouter the picture is then framed on the subtitle itself ([SubtitleFrame], 2.9.0).
 */
class AndroidImagePreparer(
    private val enhance: Boolean = false,
    private val cropBand: Boolean = true,
    /** 3.0.51: the reader (Lens, Vision) sizes what it sends by itself: it gets the picture as it is, up to [OWN_PIXELS]. */
    private val own: Boolean = false,
    /** 3.0.52: an AI engine is to see the subtitle's letters alone too, beside the picture ([PreparedImage.letters]); and what tells them from the scene. */
    private val letters: Boolean = false,
    private val eyes: com.abdulrahman.hardsubocr.core.LetterEyes? = null,
    /** 3.0.63: the app's own reader, which tells the subtitle's other lines from what is none ([PageReader.sheets]). */
    private val check: com.abdulrahman.hardsubocr.core.LetterCheck? = null
) : ImagePreparer {

    override fun prepare(bytes: ByteArray, nameHint: String, kind: EngineKind): PreparedImage {
        // 3.0.52: a picture this app saved from a video carries what its line is best read from (SavedPicture)
        if (own) SavedPicture.of(bytes)?.let { r -> return prepared(r.jpeg, nameHint, kind, r.inks) }
        val picture = shown(bytes)
        val image = prepared(picture, nameHint, kind, emptyList())
        return if (!letters || kind.isClassicOcr) image else PreparedImage(image.bytes, image.mime, image.width, image.height, image.name, letters = lettersOf(bytes, picture, nameHint))
    }

    /**
     * 3.0.52: the picture itself, for an engine that reads it as it is: without what the app saved with it, and without the
     * logos that may stand at the sides of a line of a further region, exactly as when it was read from its video; 3.0.60: nor
     * those the engine found beside a line.
     */
    private fun shown(bytes: ByteArray): ByteArray {
        val bare = SavedPicture.bare(bytes)
        val o = SavedPicture.origin(bytes) ?: return bare
        if (o.keep == null && o.fills.isEmpty()) return bare
        return runCatching {
            val px = AndroidResampler.pixels(PreparedImage(bare, "image/jpeg", 0, 0)) ?: return bare
            AndroidResampler.jpeg(Pixels(Regions.cleared(Regions.filled(px.argb, px.w, o.fills), px.w, o.keep), px.w, px.h), 95, "").bytes
        }.getOrDefault(bare)
    }

    /** The letters of the subtitle alone, black on white: from what the app saved with the picture, or from the picture. */
    private fun lettersOf(bytes: ByteArray, picture: ByteArray, name: String): PreparedImage? = runCatching {
        val r = SavedPicture.of(bytes)
        val px = AndroidResampler.pixels(PreparedImage(r?.jpeg ?: picture, "image/jpeg", 0, 0, name)) ?: return null
        val page = PageReader.sheets(px, r?.inks ?: emptyList(), eyes, check).first.firstOrNull()?.page ?: return null
        AndroidResampler.jpeg(SubtitlePage.fitted(Pixels(page.argb, page.w, page.h)), 92, "$name [النص وحده]")
    }.getOrNull()

    private fun prepared(bytes: ByteArray, nameHint: String, kind: EngineKind, inks: List<IntArray>): PreparedImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) throw OcrError.Failed("تعذر قراءة الصورة: $nameHint")
        val mime = bounds.outMimeType ?: "image/png"
        val longest = maxOf(w, h)

        // Gemini/OpenRouter read the original picture (2.9.0): measured live on 3.5 Flash-Lite, v2.6's
        // grayscale picture lost white letters on light scenes («أهوليام» for «هوليا»). v2.6's picture
        // is the second view of the cross-check (views).

        return when {
            own && kind.isClassicOcr -> {
                val f = Math.sqrt(OWN_PIXELS / (w.toDouble() * h))
                if (f >= 1) PreparedImage(bytes, mime, w, h, inks = inks) else encodeJpeg(bytes, w, h, (longest * f).toInt())
            }
            // Google Lens: the JPEG as it came, or encoded once (see above)
            kind == EngineKind.LENS -> {
                if (mime == "image/jpeg" && longest <= LensProtocol.MAX_DIMENSION) PreparedImage(bytes, "image/jpeg", w, h)
                else encodeJpeg(bytes, w, h, LensProtocol.MAX_DIMENSION)
            }
            // Vision: PNG ≤ 1500 px
            kind.isClassicOcr -> {
                if (mime == "image/png" && longest <= LensProtocol.MAX_DIMENSION) {
                    PreparedImage(bytes, "image/png", w, h)
                } else {
                    encodePng(bytes, w, h, LensProtocol.MAX_DIMENSION)
                }
            }
            else -> {
                // local models (llama.cpp, on the phone or a server) decode PNG and JPEG only: WebP is re-encoded
                val passThrough = mime == "image/png" || mime == "image/jpeg" || (mime == "image/webp" && kind != EngineKind.LOCAL)
                if (passThrough && longest <= 3072) PreparedImage(bytes, mime, w, h)
                else encodePng(bytes, w, h, 3072)
            }
        }
    }

    /**
     * The AI cross-check's pictures ([AiConsensus]): the original; v2.6's (grayscale, its band, enhanced)
     * when enhancement is on; the subtitle framed in the original colours ([SubtitleFrame]) to decide.
     */
    override fun views(bytes: ByteArray, nameHint: String, kind: EngineKind): List<PreparedImage> {
        if (kind.isClassicOcr) return listOf(prepare(bytes, nameHint, kind))
        val original = prepare(bytes, nameHint, kind)
        val picture = shown(bytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        // a picture the app cut from a video is its subtitle region already: its band is not cut again
        val v26 = if (enhance) enhanced(picture, w, h, kind, cropBand && SavedPicture.origin(bytes) == null) else original
        return listOf(original, v26, framed(picture, w, h) ?: original)
    }

    /** The subtitle and its margins, in the original colours, as JPEG (quality 95); null when not clear. */
    private fun framed(bytes: ByteArray, w: Int, h: Int): PreparedImage? {
        val bmp = decode(bytes, w, h, 3072)
        try {
            val bw = bmp.width
            val bh = bmp.height
            val px = IntArray(bw * bh)
            bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
            val b = SubtitleFrame.find(px, bw, bh) ?: return null
            val part = Bitmap.createBitmap(bmp, b.left, b.top, b.width, b.height)
            try {
                com.abdulrahman.hardsubocr.core.DiagLog.i("image", "AI framed view ${bw}×$bh → ${b.width}×${b.height} · subtitle $b")
                return PreparedImage(toJpeg(part, 95), "image/jpeg", part.width, part.height)
            } finally {
                if (part !== bmp) part.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun decode(bytes: ByteArray, w: Int, h: Int, maxDim: Int): Bitmap {
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            ?: throw OcrError.Failed("تعذر فك ترميز الصورة")
    }

    private fun enhanced(bytes: ByteArray, w: Int, h: Int, kind: EngineKind, band: Boolean): PreparedImage {
        val bmp = decode(bytes, w, h, 4096)
        val bw = bmp.width
        val bh = bmp.height
        val px = IntArray(bw * bh)
        bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
        bmp.recycle()
        val out = ImageV26.prepare(
            px, bw, bh,
            ImageV26.Options(
                cropBand = band,
                maxDimension = if (kind.isClassicOcr) LensProtocol.MAX_DIMENSION else 0,
                // the subtitle band never cuts a line of the subtitle (ImageV26.textSafeBand)
                keepText = true,
            )
        )
        return PreparedImage(PngGray.encode(out), "image/png", out.width, out.height)
    }

    private fun encodeJpeg(bytes: ByteArray, w: Int, h: Int, maxDim: Int): PreparedImage {
        val decoded = decode(bytes, w, h, maxDim)
        val bmp = scaleToFit(decoded, maxDim)
        try {
            return PreparedImage(toJpeg(bmp), "image/jpeg", bmp.width, bmp.height)
        } finally {
            if (bmp !== decoded) bmp.recycle()
            decoded.recycle()
        }
    }

    private fun encodePng(bytes: ByteArray, w: Int, h: Int, maxDim: Int): PreparedImage {
        val decoded = decode(bytes, w, h, maxDim)
        val bmp = scaleToFit(decoded, maxDim)
        try {
            return PreparedImage(toPng(bmp), "image/png", bmp.width, bmp.height)
        } finally {
            if (bmp !== decoded) bmp.recycle()
            decoded.recycle()
        }
    }

    companion object {
        fun scaleToFit(src: Bitmap, maxDim: Int): Bitmap {
            val longest = maxOf(src.width, src.height)
            if (longest <= maxDim) return src
            val scale = maxDim.toFloat() / longest
            val nw = maxOf(1, Math.round(src.width * scale))
            val nh = maxOf(1, Math.round(src.height * scale))
            return Bitmap.createScaledBitmap(src, nw, nh, true)
        }

        private const val OWN_PIXELS = 3_000_000.0

        /** Google Lens upload quality (see the class comment): no loss of reading at 85 and above on the bench. */
        const val LENS_JPEG_QUALITY = 90

        fun toJpeg(bmp: Bitmap, quality: Int = LENS_JPEG_QUALITY): ByteArray {
            val out = ByteArrayOutputStream(bmp.width * bmp.height / 8 + 1024)
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
            return out.toByteArray()
        }

        fun toPng(bmp: Bitmap): ByteArray {
            val out = ByteArrayOutputStream(bmp.width * bmp.height / 2 + 1024)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            return out.toByteArray()
        }
    }
}

/**
 * Lens's extra looks (ClassicViews): a part of the same picture, scaled (bilinear), as JPEG like the
 * first look (2.8.0) — the pixels themselves are not otherwise altered.
 */
object AndroidResampler : com.abdulrahman.hardsubocr.core.ImageResampler {
    override fun view(image: PreparedImage, x0: Int, y0: Int, x1: Int, y1: Int, scale: Float): PreparedImage? {
        val src = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size) ?: return null
        try {
            val l = x0.coerceIn(0, src.width - 1)
            val t = y0.coerceIn(0, src.height - 1)
            val r = x1.coerceIn(l + 1, src.width)
            val b = y1.coerceIn(t + 1, src.height)
            val part = if (l == 0 && t == 0 && r == src.width && b == src.height) src else Bitmap.createBitmap(src, l, t, r - l, b - t)
            val nw = maxOf(1, Math.round(part.width * scale))
            val nh = maxOf(1, Math.round(part.height * scale))
            val out = if (nw == part.width && nh == part.height) part else Bitmap.createScaledBitmap(part, nw, nh, true)
            try {
                return PreparedImage(AndroidImagePreparer.toJpeg(out), "image/jpeg", out.width, out.height, image.name)
            } finally {
                if (out !== part && out !== src) out.recycle()
                if (part !== src) part.recycle()
            }
        } finally {
            src.recycle()
        }
    }

    /** 3.0.51: the pixels, and pixels as a JPEG, for the subtitle's page ([com.abdulrahman.hardsubocr.core.SubtitlePage]). */
    override fun pixels(image: PreparedImage): com.abdulrahman.hardsubocr.core.Pixels? {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val src = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, opts) ?: return null
        try {
            val px = IntArray(src.width * src.height)
            src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
            return com.abdulrahman.hardsubocr.core.Pixels(px, src.width, src.height)
        } finally {
            src.recycle()
        }
    }

    override fun jpeg(p: com.abdulrahman.hardsubocr.core.Pixels, quality: Int, name: String): PreparedImage {
        val b = Bitmap.createBitmap(p.argb, p.w, p.h, Bitmap.Config.ARGB_8888)
        try {
            return PreparedImage(AndroidImagePreparer.toJpeg(b, quality), "image/jpeg", p.w, p.h, name)
        } finally {
            b.recycle()
        }
    }

    /** 3.0.13: Lens's last look — the subtitle's letters alone, black on white (PNG: two colours). */
    override fun isolate(image: PreparedImage, scale: Float, withPicture: Boolean): com.abdulrahman.hardsubocr.core.Isolated? {
        val src = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size) ?: return null
        try {
            val w = src.width
            val h = src.height
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            val letters = com.abdulrahman.hardsubocr.core.ClassicViews.letters(px, w, h) ?: return null
            val bw = Bitmap.createBitmap(letters.mask, w, h, Bitmap.Config.ARGB_8888)
            val nw = maxOf(1, Math.round(w * scale))
            val nh = maxOf(1, Math.round(h * scale))
            val out = if (nw == w && nh == h) bw else Bitmap.createScaledBitmap(bw, nw, nh, true)
            try {
                val alone = PreparedImage(AndroidImagePreparer.toPng(out), "image/png", out.width, out.height, image.name)
                if (!withPicture) return com.abdulrahman.hardsubocr.core.Isolated(alone, letters.trusted)
                // 3.0.15: the letters above the picture, one request for both views
                val g = com.abdulrahman.hardsubocr.core.twoViews(w, h, scale)
                val both = Bitmap.createBitmap(g[0], g[3], Bitmap.Config.ARGB_8888)
                try {
                    val c = android.graphics.Canvas(both)
                    c.drawColor(android.graphics.Color.WHITE)
                    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                    c.drawBitmap(bw, null, android.graphics.Rect(0, 0, g[0], g[1]), paint)
                    c.drawBitmap(src, null, android.graphics.Rect(0, g[1] + g[2], g[0], g[3]), paint)
                    return com.abdulrahman.hardsubocr.core.Isolated(
                        alone, letters.trusted,
                        PreparedImage(AndroidImagePreparer.toJpeg(both), "image/jpeg", g[0], g[3], image.name),
                        g[1].toFloat() / g[3], (g[1] + g[2]).toFloat() / g[3],
                        com.abdulrahman.hardsubocr.core.ClassicViews.glyphs(letters.mask, w, h, g[0].toFloat() / w)
                    )
                } finally {
                    both.recycle()
                }
            } finally {
                if (out !== bw) out.recycle()
                bw.recycle()
            }
        } finally {
            src.recycle()
        }
    }
}

/**
 * Google Vision's focused second look: the same picture cropped to the subtitle's area (Vision's
 * own word boxes), saved as PNG — nothing else about the pixels changes.
 */
object AndroidImageCropper : ImageCropper {
    override fun crop(image: PreparedImage, x0: Int, y0: Int, x1: Int, y1: Int): PreparedImage? {
        val src = BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size) ?: return null
        try {
            val l = x0.coerceIn(0, src.width - 1)
            val t = y0.coerceIn(0, src.height - 1)
            val r = x1.coerceIn(l + 1, src.width)
            val b = y1.coerceIn(t + 1, src.height)
            val part = Bitmap.createBitmap(src, l, t, r - l, b - t)
            try {
                return PreparedImage(AndroidImagePreparer.toPng(part), "image/png", part.width, part.height, image.name)
            } finally {
                if (part !== src) part.recycle()
            }
        } finally {
            src.recycle()
        }
    }
}
