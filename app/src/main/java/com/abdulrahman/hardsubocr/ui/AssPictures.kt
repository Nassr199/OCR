package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.abdulrahman.hardsubocr.core.AssDraw
import com.abdulrahman.hardsubocr.core.AssHead
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.data.FontShelf
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 3.0.59: a few words in the look of a style, drawn by libass itself as it will draw them on the film, for the lists of styles: in the
 * middle of a small place, as large as fits it. Kept once drawn.
 */
internal class AssPictures(private val fonts: FontShelf) {
    private val hand by lazy { Executors.newSingleThreadExecutor { Thread(it, "ass-small") }.asCoroutineDispatcher() }
    /** (a script may have hundreds of styles: what is kept is counted in bytes) */
    private val kept = object : LruCache<String, ImageBitmap>(24 shl 20) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 }
    private var draw: AssDraw? = null
    private var shelf = -1

    private fun key(s: AssStyle, words: String, w: Int, h: Int) = "$s|$words|$w×$h|${fonts.version}"
    fun kept(s: AssStyle, words: String, w: Int, h: Int): ImageBitmap? = kept.get(key(s, words, w, h)) ?: if (AssScreen.atOnce) made(s, words, w, h) else null
    suspend fun of(s: AssStyle, words: String, w: Int, h: Int): ImageBitmap? = kept(s, words, w, h) ?: withContext(hand) { made(s, words, w, h) }

    /** [share]: how much of the place's height a letter's whole height takes, before it is seen whether the words fit across. */
    private fun made(s: AssStyle, words: String, w: Int, h: Int, share: Float = 0.62f): ImageBitmap? {
        if (w <= 0 || h <= 0 || !AssDraw.usable) return null
        fonts.ready()
        if (draw == null || shelf != fonts.version) {
            draw?.close()
            shelf = fonts.version
            draw = AssDraw.open(FontShelf.INSTEAD)?.also { d -> for ((n, b) in fonts.own()) d.font(n, b) }
        }
        val d = draw ?: return null
        val lines = words.count { it == '\n' } + 1
        fun put(k: Double, across: Int): Boolean {
            val small = s.copy(size = s.size * k, outlineWidth = s.outlineWidth * k, shadowDepth = s.shadowDepth * k, spacing = s.spacing * k, marginL = 0, marginR = 0, marginV = 0, alignment = 5)
            d.size(across, h, across, h)
            d.script(AssHead.fresh("", across, h, small).toString() + "\nDialogue: 0,0:00:00.00,0:00:10.00,${AssStyle.clean(s.name)},,0,0,0,,{\\q2}${words.replace("\n", "\\N")}\n")
            return d.frame(1_000) != AssDraw.NOTHING
        }
        var k = h * share / lines / s.size.coerceAtLeast(1.0)
        // (how wide the words are, where nothing cuts them)
        if (!put(k, w * 8)) return null
        val wide = d.width / (w * 0.92)
        if (wide > 1) k /= wide
        if (!put(k, w)) return null
        val letters = d.picture(ByteBuffer.allocateDirect(d.room)) ?: return null
        val whole = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(whole).drawBitmap(letters, d.left.toFloat(), d.top.toFloat(), null)
        whole.prepareToDraw()
        return whole.asImageBitmap().also { kept.put(key(s, words, w, h), it) }
    }

    fun close() { runCatching { hand.executor.execute { draw?.close(); draw = null }; hand.close() } }
}
