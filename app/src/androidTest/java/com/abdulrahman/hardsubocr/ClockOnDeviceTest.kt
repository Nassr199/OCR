package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.ui.MpvPlayer
import dev.jdtech.mpv.MPVLib
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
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

    private class At(val n: Int, val ns: Long)
    private fun grey(v: Int) = ((v - 30) / 25f).roundToInt().coerceIn(0, 7)

    /** How long after its picture each place came (ms). */
    private fun off(places: List<At>, shots: List<At>): List<Double> = places.mapNotNull { a ->
        shots.filter { it.n == a.n % 64 && abs(it.ns - a.ns) < 400_000_000 }.minByOrNull { abs(it.ns - a.ns) }?.let { (a.ns - it.ns) / 1e6 } }
    private fun told(what: String, l: List<Double>): String = l.sorted().let { s ->
        if (s.isEmpty()) "$what: none" else String.format(Locale.US, "%s %+.1f (%+.1f to %+.1f; nine of ten %+.1f to %+.1f)", what, s[s.size / 2], s.first(), s.last(), s[s.size / 20], s[s.size - 1 - s.size / 20]) }

    private fun heard(p: MpvPlayer, fps: Double, words: ConcurrentLinkedQueue<At>, places: ConcurrentLinkedQueue<At>) {
        lib(p)!!.addObserver(object : MPVLib.EventObserver {
            override fun eventProperty(property: String) {}
            override fun eventProperty(property: String, value: Long) {}
            override fun eventProperty(property: String, value: Boolean) {}
            override fun eventProperty(property: String, value: String) {}
            override fun eventProperty(property: String, value: Double) { if (property == "time-pos") words += At((value * fps).roundToInt(), System.nanoTime()) }
            override fun event(eventId: Int) {}
        })
        p.onPosition = { if (!p.paused) places += At((it * fps).roundToInt(), System.nanoTime()) }
    }

    @Test fun a_place_comes_with_its_picture() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        val thread = HandlerThread("shots").apply { start() }
        for ((name, fps) in listOf("18" to 18.0, "24000" to 24_000 / 1001.0, "25" to 25.0, "30" to 30.0, "60" to 60.0)) {
            val film = File(inst.targetContext.filesDir, "beat_$name.mp4"); if (!film.exists()) continue
            val shots = ConcurrentLinkedQueue<At>(); val words = ConcurrentLinkedQueue<At>(); val places = ConcurrentLinkedQueue<At>()
            val reader = ImageReader.newInstance(320, 180, PixelFormat.RGBA_8888, 6)
            reader.setOnImageAvailableListener({ r ->
                while (true) {
                    val i = runCatching { r.acquireNextImage() }.getOrNull() ?: break
                    val b = i.planes[0]; val row = b.rowStride * 90
                    shots += At(grey(b.buffer.get(row + 80 * b.pixelStride).toInt() and 255) + 8 * grey(b.buffer.get(row + 240 * b.pixelStride).toInt() and 255), i.timestamp); i.close()
                }
            }, Handler(thread.looper))
            lateinit var p: MpvPlayer
            main { p = MpvPlayer.create(inst.targetContext).first!!; p.attach(reader.surface); p.resize(320, 180); p.load(Uri.fromFile(film)) }
            check(wait(60_000) { p.loaded && p.begun }) { "did not open: ${p.error} ${p.failed}" }
            Thread.sleep(800); heard(p, fps, words, places)
            fun played(what: String, ms: Long, before: () -> Unit) {
                main { before() }; Thread.sleep(if (p.paused) 300 else 0); shots.clear(); words.clear(); places.clear()
                main { if (p.paused) p.togglePause() }; Thread.sleep(ms)
                val w = words.toList(); val a = places.toList(); main { p.pause() }; Thread.sleep(400); val s = shots.toList()
                val x = off(a.dropLast(1), s)
                say(String.format(Locale.US, "%s fps, %-24s %3d pictures, %3d places; ms after the picture: ", name, what, s.size, a.size) + told("mpv's word", off(w.dropLast(1), s)) + " | " + told("the player's place", x) +
                    " | the first three " + x.take(3).joinToString(" ") { String.format(Locale.US, "%+.1f", it) })
            }
            played("from a stop", 5_000) {}
            played("after a place", 2_500) { p.seek(3.0) }
            played("half as fast again", 3_000) { p.changeSpeed(1.5) }
            main { p.changeSpeed(1.0); p.release() }; Thread.sleep(600); reader.close()
        }
        thread.quitSafely()
    }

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
                InFront.put(TAG, auto) { a ->
                    p = MpvPlayer.create(a).first!!
                    view = TextureView(a)
                    view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { p.attach(android.view.Surface(st)); p.resize(w, h) }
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
                    lib(p)!!.addObserver(object : MPVLib.EventObserver {
                        override fun eventProperty(property: String) {}
                        override fun eventProperty(property: String, value: Long) {}
                        override fun eventProperty(property: String, value: Boolean) {}
                        override fun eventProperty(property: String, value: String) {}
                        override fun eventProperty(property: String, value: Double) { if (property == "time-pos") word.set((value * fps).roundToInt()) }
                        override fun event(eventId: Int) {}
                    })
                    // a turn: what has come by its beginning is drawn in it
                    val each = object : Choreographer.FrameCallback {
                        override fun doFrame(t: Long) {
                            if (!runs) return
                            turns += t; drawn += place; before += word.get(); took = false
                            view.post { shown += if (took) { view.getBitmap(small); grey(small.getPixel(4, 4) and 255) + 8 * grey(small.getPixel(12, 4) and 255) } else -1 }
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
                main { p.release() }; Thread.sleep(500)
            }
        }
    }

    private companion object { const val TAG = "HSPLAYER" }
}
