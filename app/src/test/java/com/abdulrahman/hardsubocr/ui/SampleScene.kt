package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.abdulrahman.hardsubocr.core.Reel

// Pictures of a film for the tests that have none: drawn here, nobody's.

/** A frame of a drama with a two-line subtitle, the upper line high in the picture; [second]: a second character's line at the top. */
internal fun sampleFrame(w: Int, h: Int, shade: Int = 0, second: Boolean = false): Bitmap {
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(),
        android.graphics.Color.rgb(70 + shade, 92, 104), android.graphics.Color.rgb(176, 140 - shade, 112), android.graphics.Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    p.color = android.graphics.Color.rgb(60, 44, 38)
    c.drawCircle(w * 0.62f, h * 0.42f, h * 0.30f, p)
    p.color = android.graphics.Color.rgb(32, 30, 34)
    c.drawCircle(w * 0.30f, h * 0.55f, h * 0.36f, p)
    p.textAlign = android.graphics.Paint.Align.CENTER
    p.textSize = h * 0.075f
    for ((line, y) in listOf("- لم أنظر إلى أي امرأة غيرك قط" to h * 0.70f, "- أعرف ذلك" to h * 0.82f) + (if (second) listOf("هل سمعتم ما قالاه؟" to h * 0.14f) else emptyList())) {
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = h * 0.012f; p.color = android.graphics.Color.BLACK
        c.drawText(line, w / 2f, y, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = android.graphics.Color.WHITE
        c.drawText(line, w / 2f, y, p)
    }
    return b
}

/** A frame of the few seconds around a moment: the same scene, its two circles moving on. */
internal fun sceneAt(us: Long, w: Int = 480, h: Int = 270): Bitmap {
    val t = us / 1e6f
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
    val c = android.graphics.Canvas(b)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.shader = android.graphics.LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), android.graphics.Color.rgb(70, 92, 104), android.graphics.Color.rgb(176, 140, 112), android.graphics.Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    p.color = android.graphics.Color.rgb(60, 44, 38); c.drawCircle(w * (0.62f + 0.09f * (t % 5f - 2.5f)), h * 0.42f, h * 0.30f, p)
    p.color = android.graphics.Color.rgb(32, 30, 34); c.drawCircle(w * (0.30f - 0.07f * (t % 5f - 2.5f)), h * 0.55f, h * 0.36f, p)
    return b
}

/** The frames around a moment as the phone's decoder would have given them, in a test that has none. */
internal class SceneFrames : NearFrames, Reel.Source<ImageBitmap> {
    private var k = 0L
    private val reel = Reel(this, 260) {}
    private fun us(n: Long) = n * 1_001_000 / 24
    override val failed: String? = null
    override val shots get() = reel.shots
    override fun at(us: Long) = reel.at(us)
    override fun nearest(us: Long, within: Long) = reel.nearest(us, within)
    override fun beside(us: Long, forward: Boolean) = reel.beside(us, forward)
    override fun want(at: Long, from: Long, to: Long) { val w = Reel.Wish(at, from, to); reel.serve { w } }
    override fun rest() {}
    override fun jump(us: Long): Boolean { k = us * 24 / 1_001_000 / 48 * 48; return k == 0L }
    override fun next(go: () -> Boolean): Long = if (go()) us(k++) else Reel.STOP
    override fun take() = sceneAt(us(k - 1)).asImageBitmap()
    override fun pass() {}
}
