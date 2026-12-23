package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.PageReader
import com.abdulrahman.hardsubocr.core.Pixels
import com.abdulrahman.hardsubocr.core.SubtitlePage
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 3.0.52: the networks that tell a subtitle's letters from the scene, on Android itself (the APK's own library and files):
 * lines drawn over frames of an open film — one colour, and one or two words in another, and an outline of their own —, and
 * how much of each word is on the page made of them. The numbers go to files/letters.txt, the pages to files/dev_L*.png.
 */
@RunWith(AndroidJUnit4::class)
class LettersOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val report = StringBuilder()
    private fun note(s: String) { report.append(s).append('\n'); File(ctx.filesDir, "letters.txt").writeText(report.toString()) }

    private class Word(val text: String, val fill: Int, val edge: Int = Color.BLACK)

    @Test
    fun words_in_other_colours_are_on_the_page() {
        LetterNets.load { name -> runCatching { ctx.assets.open("nets/$name").use { it.readBytes() } }.getOrNull() }
        val eyes = LetterNets.eyes
        assertTrue("the networks are not usable here", eyes != null)
        val clip = File(ctx.filesDir, "clip.mp4").takeIf { it.exists() } ?: File(ctx.filesDir, "clip_regions.mp4")
        val white = Color.rgb(245, 245, 245); val yellow = Color.rgb(250, 225, 60); val red = Color.rgb(225, 45, 50); val blue = Color.rgb(120, 190, 245); val pink = Color.rgb(245, 150, 205)
        val lines = listOf(
            listOf(Word("كنا نظن أن الشتاء لن ينتهي", white)),
            listOf(Word("كنا نظن أن", white), Word("الشتاء", yellow), Word("لن ينتهي", white)),
            listOf(Word("كانت", red), Word("المدينة على وشك السقوط", white)),
            listOf(Word("هل رأيت إلى أين", white), Word("ذهب", red)),
            listOf(Word("لا", blue), Word("تتوقف الآن الطريق ما زال طويلا", yellow)),
            listOf(Word("سأعود", pink, Color.rgb(90, 20, 80)), Word("قبل أن تغيب الشمس", blue, Color.rgb(15, 40, 90)))
        )
        var ms = 0L; var worst = 1.0
        val film = MediaMetadataRetriever()
        try {
            film.setDataSource(ctx, Uri.fromFile(clip))
            for ((n, line) in lines.withIndex()) {
                val frame = film.getFrameAtTime((2 + 5 * n) * 1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST)!!
                val all = Bitmap.createScaledBitmap(frame, 1280, 720, true); val b = Bitmap.createBitmap(all, 0, 520, 1280, 180).copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; strokeWidth = 7f; strokeJoin = Paint.Join.ROUND }
                val space = p.measureText(" ") * 1.2f; val wide = line.sumOf { p.measureText(it.text).toDouble() }.toFloat() + space * (line.size - 1)
                var x = (1280 + wide) / 2; val y = 120f
                // each word's own letters, to look for them on the page
                val masks = line.map { w ->
                    x -= p.measureText(w.text); val at = x; x -= space
                    p.style = Paint.Style.STROKE; p.color = w.edge; c.drawText(w.text, at, y, p); p.style = Paint.Style.FILL; p.color = w.fill; c.drawText(w.text, at, y, p)
                    val m = Bitmap.createBitmap(1280, 180, Bitmap.Config.ARGB_8888); p.color = Color.WHITE; Canvas(m).drawText(w.text, at, y, p)
                    IntArray(1280 * 180).also { m.getPixels(it, 0, 1280, 0, 0, 1280, 180); m.recycle() }
                }
                val px = IntArray(1280 * 180); b.getPixels(px, 0, 1280, 0, 0, 1280, 180); val own = Pixels(px, 1280, 180)
                val plain = SubtitlePage.scaled(own, SubtitlePage.scale(1280, 180)); val t = System.nanoTime()
                val seen = eyes!!.look(own, SubtitlePage.scaled(SubtitlePage.inksIn(plain), 180f / plain.h), false); val page = seen?.let { eyes.page(it) }; ms += (System.nanoTime() - t) / 1_000_000
                assertTrue("no page of line $n", page != null)
                Bitmap.createBitmap(page!!.argb, page.w, page.h, Bitmap.Config.ARGB_8888).let { o -> File(ctx.filesDir, "dev_L%02d.png".format(n)).outputStream().use { o.compress(Bitmap.CompressFormat.PNG, 100, it) }; o.recycle() }
                val k = page.w / 1280f
                for ((w, m) in line.zip(masks)) {
                    var ink = 0; var on = 0
                    for (i in m.indices) if ((m[i] ushr 24) > 200) { ink++; val u = ((i % 1280 + 0.5f) * k).toInt().coerceIn(0, page.w - 1); val v = ((i / 1280 + 0.5f) * k).toInt().coerceIn(0, page.h - 1); if ((page.argb[v * page.w + u] and 255) < 160) on++ }
                    val share = on.toDouble() / maxOf(1, ink); worst = minOf(worst, share)
                    note("line $n «${w.text}» ${"%06X".format(w.fill and 0xFFFFFF)} in ${"%06X".format(w.edge and 0xFFFFFF)}: ${"%.0f".format(100 * share)} % of its letters on the page")
                }
                b.recycle()
            }
        } finally {
            film.release()
        }
        note("${ms / lines.size} ms a picture on this machine's processor (${Runtime.getRuntime().availableProcessors()} cores), with the networks")
        note(PageReader::class.java.simpleName + ": the least of any word on its page %.0f %%".format(100 * worst))
        assertTrue("a word is missing from its page: %.2f".format(worst), worst > 0.6)
        note("✓ done")
    }
}
