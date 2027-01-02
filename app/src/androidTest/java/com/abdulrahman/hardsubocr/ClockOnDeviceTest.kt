package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.ui.FilmTexture
import com.abdulrahman.hardsubocr.ui.MpvPlayer
import dev.jdtech.mpv.MPVLib
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 3.0.64: while a film plays, the editor's player is at a frame's place when that frame is on the screen: the subtitle over the film changes with
 * it (.github/workflows/frames.yml, "[player] [clock]"). The films count their own frames (tools/beat.sh): what each picture is, is read off it.
 * The figures go to the log under HSPLAYER.
 */
@RunWith(AndroidJUnit4::class)
class ClockOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private fun say(s: String) { Log.i(TAG, s) }
    private fun main(run: () -> Unit) = inst.runOnMainSync(run)
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = System.nanoTime(); while (System.nanoTime() - t < ms * 1_000_000) { if (until()) return true; Thread.sleep(20) }; return false }
    private fun lib(p: MpvPlayer): MPVLib? = MpvPlayer::class.java.getDeclaredField("mpv").apply { isAccessible = true }.get(p) as? MPVLib

    private fun grey(v: Int) = ((v - 30) / 25f).roundToInt().coerceIn(0, 7)

    /** Each picture as it comes, straight from mpv: whether the player's place is its frame's, and whether mpv's last word was. */
    @Test fun a_place_is_its_pictures() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        for ((name, fps) in listOf("18" to 18.0, "24000" to 24_000 / 1001.0, "25" to 25.0, "30" to 30.0, "60" to 60.0)) {
            val film = File(inst.targetContext.filesDir, "beat_$name.mp4"); if (!film.exists()) continue
            val reader = ImageReader.newInstance(320, 180, PixelFormat.RGBX_8888, 6)
            lateinit var p: MpvPlayer; var place = -1; val word = java.util.concurrent.atomic.AtomicInteger(-1)
            var all = 0; var right = 0; var early = 0; var late = 0; var byWord = 0; var row = 0; var most = 0; var counts = false; val apart = ArrayList<Long>(); var before = 0L; var trouble = ""
            // what came, in its order: a word of mpv's, a picture with the place the player was at
            val went = java.util.Collections.synchronizedList(ArrayList<Pair<Long, String>>())
            main {
                reader.setOnImageAvailableListener({ r ->
                    run {
                        val i = try { r.acquireNextImage() } catch (t: Throwable) { trouble = "$t"; null } ?: return@run
                        val b = i.planes[0]; val line = b.rowStride * 90
                        val n = grey(b.buffer.get(line + 80 * b.pixelStride).toInt() and 255) + 8 * grey(b.buffer.get(line + 240 * b.pixelStride).toInt() and 255); val ns = i.timestamp; i.close()
                        p.pictured()
                        if (!counts) return@run
                        if (before > 0) apart += (ns - before) / 1000; before = ns
                        all++; if (word.get() % 64 == n) byWord++
                        val by = (place % 64 - n + 96) % 64 - 32
                        went += System.nanoTime() to "p$n" + (if (by == 0) "" else "(${place % 64})")
                        if (by == 0) { right++; row = 0 } else { if (by > 0) early++ else late++; row++; most = maxOf(most, row) }
                    }
                }, Handler(android.os.Looper.getMainLooper()))
                p = MpvPlayer.create(inst.targetContext).first!!; p.attach(reader.surface); p.resize(320, 180); p.load(Uri.fromFile(film))
            }
            check(wait(60_000) { p.loaded && p.begun }) { "did not open: ${p.error} ${p.failed}" }
            Thread.sleep(800); heard(p, fps, word, { if (counts) went += System.nanoTime() to "w${it % 64}" }) { if (counts) went += System.nanoTime() to "left$it" }; main { p.onPosition = { place = (it * fps).roundToInt() } }
            fun played(what: String, ms: Long, span: Boolean = false, places: List<Double> = emptyList(), before_: () -> Unit) {
                main { before_() }; Thread.sleep(600)
                main { all = 0; right = 0; early = 0; late = 0; byWord = 0; row = 0; most = 0; apart.clear(); before = 0; went.clear(); counts = true; if (span) p.playSpan(3_000, 7_900) else if (p.paused) p.togglePause() }
                for (at in places) { Thread.sleep(ms / (places.size + 1)); main { p.seek(at) } }; Thread.sleep(ms / (places.size + 1))
                main { counts = false; p.pause() }; Thread.sleep(400)
                val a = apart.sorted()
                say(String.format(Locale.US, "%-5s fps, %-20s %3d pictures, %.1f ms apart (%.1f to %.1f): the player's place is the picture's own %d times (%.1f%%), a frame before it %d, after it %d, at most %d together | mpv's word was %d times %s", name, what, all,
                    a.getOrElse(a.size / 2) { 0 } / 1000.0, a.getOrElse(a.size / 20) { 0 } / 1000.0, a.getOrElse(a.size - 1 - a.size / 20) { 0 } / 1000.0, right, 100.0 * right / maxOf(1, all), early, late, most, byWord, trouble))
            }
            /** All of it, where the two did not go together for a while. */
            fun told() { if (most > 2) { val l = went.toList(); val t0 = l.firstOrNull()?.first ?: 0L; l.map { (t, w) -> "${(t - t0) / 1_000_000}:$w" }.chunked(24).forEach { say("   " + it.joinToString(" ")) } } }
            played("from a stop", 5_000) {}; told()
            played("after a place", 2_500) { p.seek(3.0) }; told()
            played("half as fast again", 3_000) { p.seek(1.0); p.changeSpeed(1.5) }; told()
            main { p.changeSpeed(1.0) }; played("one line of it", 2_200, span = true) { p.seek(0.5) }; told()
            played("places while it plays", 3_600, places = listOf(4.0, 2.0, 5.0)) { p.seek(1.0) }; told()
            main { p.changeSpeed(1.0); p.release() }; Thread.sleep(600); reader.close()
        }
    }

    private fun heard(p: MpvPlayer, fps: Double, word: java.util.concurrent.atomic.AtomicInteger, then: (Int) -> Unit = {}, left: (Long) -> Unit = {}) = lib(p)!!.addObserver(object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {}
        override fun eventProperty(property: String, value: Long) { if (property == "frame-drop-count") left(value) }
        override fun eventProperty(property: String, value: Boolean) {}
        override fun eventProperty(property: String, value: String) {}
        override fun eventProperty(property: String, value: Double) { if (property == "time-pos") { val n = (value * fps).roundToInt(); word.set(n); then(n) } }
        override fun event(eventId: Int) {}
    })

    /** On a view, beside something the app draws: how many of the screen's turns are between the two. */
    @Test fun what_is_drawn_over_it_changes_in_the_same_turn() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        for ((name, fps) in listOf("18" to 18.0, "24000" to 24_000 / 1001.0, "30" to 30.0)) {
            val film = File(inst.targetContext.filesDir, "beat_$name.mp4"); if (!film.exists()) continue
            ActivityScenario.launch(ComponentActivity::class.java).use {
                // the screen's turns; the place each was drawn at; the picture each took
                val turns = ArrayList<Long>(); var place = -1; val drawn = ArrayList<Int>(); val shown = ArrayList<Int>(); var old = -1; val before = ArrayList<Int>(); var took = false; var runs = true
                lateinit var p: MpvPlayer; lateinit var view: TextureView
                val small = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
                // words (w), frames left out (left), what the view's texture tells (m), what is seen after a turn (s: the frame, the place it was drawn at, when mpv gave it)
                val went = java.util.Collections.synchronizedList(ArrayList<Pair<Long, String>>())
                InFront.put(TAG, auto) { a ->
                    p = MpvPlayer.create(a).first!!
                    view = TextureView(a)
                    view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { val f = FilmTexture { p.pictured(); went += System.nanoTime() to "m${place % 64}" }.apply { setDefaultBufferSize(w, h) }; view.setSurfaceTexture(f); p.attach(android.view.Surface(f)); p.resize(w, h) }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = p.resize(w, h)
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) { took = true; p.drawn() }
                    }
                    a.setContentView(android.widget.FrameLayout(a).apply { addView(view, android.widget.FrameLayout.LayoutParams(320, 180)) })
                    p.load(Uri.fromFile(film))
                }
                check(wait(60_000) { p.loaded && p.begun }) { "did not open: ${p.error} ${p.failed}" }
                Thread.sleep(800)
                val word = java.util.concurrent.atomic.AtomicInteger(-1)
                main {
                    p.onPosition = { if (!p.paused) place = (it * fps).roundToInt() }
                    heard(p, fps, word, { went += System.nanoTime() to "w${it % 64}" }) { went += System.nanoTime() to "left$it" }
                    // a turn: what has come by its beginning is drawn in it
                    val each = object : Choreographer.FrameCallback {
                        override fun doFrame(t: Long) {
                            if (!runs) return
                            turns += t; drawn += place; before += word.get(); took = false
                            view.post { shown += if (took) { view.getBitmap(small); val n = grey(small.getPixel(4, 4) and 255) + 8 * grey(small.getPixel(12, 4) and 255); went += System.nanoTime() to "s$n(${(drawn.last() % 64)})@${(view.surfaceTexture?.timestamp ?: 0L) / 1_000_000}"; n } else -1 }
                            view.invalidate(); Choreographer.getInstance().postFrameCallback(this)
                        }
                    }
                    Choreographer.getInstance().postFrameCallback(each); p.togglePause()
                }
                Thread.sleep(6_000); main { runs = false; p.pause() }; Thread.sleep(300)
                main {
                    // of every picture: the turn it came in, and the turn the place came in
                    fun apart(l: List<Int>): Map<Int, Int> { val out = ArrayList<Int>(); for (k in 1 until minOf(l.size, shown.size)) { val n = shown[k]; if (n < 0) continue; val at = (maxOf(0, k - 12)..minOf(l.size - 1, k + 12)).filter { l[it] >= 0 && l[it] % 64 == n && (it == 0 || l[it - 1] != l[it]) }.minByOrNull { abs(it - k) } ?: continue; out += at - k }; return out.groupingBy { it }.eachCount().toSortedMap() }
                    val ms = turns.zipWithNext { a, b -> (b - a) / 1e6 }.sorted().let { it[it.size / 2] }
                    say(String.format(Locale.US, "%s fps on a view: a turn of the screen every %.1f ms; turns from the picture to what is drawn over it: by mpv's word %s, by the player's place %s", name, ms, apart(before), apart(drawn)))
                }
                val l = went.toList(); val t0 = l.firstOrNull()?.first ?: 0L; say("   from ${t0 / 1_000_000}")
                l.map { (t, w) -> "${(t - t0) / 1_000_000}:$w" }.chunked(18).forEach { say("   " + it.joinToString(" ")) }
                main { p.release() }; Thread.sleep(500)
            }
        }
    }

    private companion object { const val TAG = "HSPLAYER" }
}
