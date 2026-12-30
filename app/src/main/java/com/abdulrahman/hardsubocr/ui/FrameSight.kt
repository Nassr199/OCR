package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.graphics.Bitmap
import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.LetterTrack
import com.abdulrahman.hardsubocr.core.Negative
import com.abdulrahman.hardsubocr.core.Pixels
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.core.ScreenList
import com.abdulrahman.hardsubocr.core.ScreenTexts
import com.abdulrahman.hardsubocr.data.RoiRect

/**
 * 3.0.60: the frame on the region screen as the extraction sees it: the letters of the region, found by the engine's own code
 * ([ClassicViews.engineLetters]; of dark lines too, where they are looked for), those of them that are drawn as text is; and,
 * where the texts of the picture itself are looked for, the Arabic ones of this frame. Until 3.0.59 the region showed what the
 * detector of the versions before 3.0.21 saw, and its two sliders set that alone.
 */
internal class FrameSight(
    /** The frame it is of. */
    val of: Bitmap,
    /** The letters of the region, as a picture of its size (null: none). */
    val letters: Bitmap?,
    /** The texts of the picture itself: where they stand, as shares of its width and height (left, top, right, bottom). */
    val texts: List<FloatArray> = emptyList()
) {
    fun with(texts: List<FloatArray>) = FrameSight(of, letters, texts)

    companion object {
        private const val RED = 0xE6FF3B30.toInt()

        /** Not on the main thread. */
        fun of(bmp: Bitmap, r: RoiRect, dark: Boolean): FrameSight {
            val l = (r.left * bmp.width).toInt().coerceIn(0, bmp.width - 2); val t = (r.top * bmp.height).toInt().coerceIn(0, bmp.height - 2)
            val w = ((r.right * bmp.width).toInt() - l).coerceIn(2, bmp.width - l); val h = ((r.bottom * bmp.height).toInt() - t).coerceIn(2, bmp.height - t)
            val px = IntArray(w * h); bmp.getPixels(px, 0, w, l, t, w, h)
            fun texts(of: IntArray) = ClassicViews.engineLetters(of, w, h, minOf(bmp.width, bmp.height))?.let { ScreenTexts.textsOf(LetterTrack.components(it, w, h), of, w) }.orEmpty()
            val light = texts(px)
            // the edges of light letters are no dark ones
            val dim = if (dark) texts(Negative.of(px)).filter { d -> light.none { q -> ScreenTexts.within(d.box, q.box) } } else emptyList()
            if (light.isEmpty() && dim.isEmpty()) return FrameSight(bmp, null)
            val out = IntArray(w * h); for (x in light + dim) for (p in x.cells) for (i in p) out[i] = RED
            return FrameSight(bmp, Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888))
        }

        /** The Arabic texts of the whole frame, as [ScreenTexts] and [ScreenCheck] find them; a second or two of work. */
        fun texts(context: Context, bmp: Bitmap): List<FloatArray> {
            LetterNets.load { name -> runCatching { context.assets.open("nets/$name").use { it.readBytes() } }.getOrNull() }
            val check = LetterNets.video(null)?.check ?: return emptyList()
            val small = if (bmp.width <= MOST) bmp else Bitmap.createScaledBitmap(bmp, MOST, Math.round(bmp.height * MOST.toFloat() / bmp.width), true)
            val w = small.width; val h = small.height; val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); if (small !== bmp) small.recycle()
            val whole = Pixels(px, w, h); val c = ScreenCheck(check)
            val found = ScreenTexts(w, h, 41_708L).look(px).texts.mapNotNull { t ->
                val said = ScreenCheck.ready(whole, 0, 0, 1f, ScreenTexts.Found(0, 1_000_000, 0, 1_000_000, listOf(t), t.box, null, 0), w)?.let { c.said(it) } ?: return@mapNotNull null
                if (!said.arabic) null else ScreenList.Item(0, 1_000_000, 0, 1_000_000, t.box, listOf(t.box), t.dark, said.text)
            }
            return ScreenList.settled(found).map { i -> floatArrayOf(i.box[0].toFloat() / w, i.box[1].toFloat() / h, (i.box[2] + 1f) / w, (i.box[3] + 1f) / h) }
        }
        private const val MOST = 1280
    }
}
