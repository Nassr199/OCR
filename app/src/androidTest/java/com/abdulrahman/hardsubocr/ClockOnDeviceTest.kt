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
import org.junit.Assert.assertTrue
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

    /**
     * On a view, as the eye has it: in each turn of the screen that shows a new picture, whether the player's place, as that turn found it, is the
     * picture's. What the view took is told by its texture: when mpv gave the picture, so which of the film's it is (they come as far apart as they
     * lie in the film; the first and the last are read off the view itself). Then the same with the phone standing still now and then.
     */
    @Test fun what_is_drawn_over_it_changes_in_the_same_turn() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        for ((name, fps) in listOf("18" to 18.0, "24000" to 24_000 / 1001.0, "25" to 25.0, "30" to 30.0, "60" to 60.0)) for (stops in listOf(0, 75)) {
            val film = File(inst.targetContext.filesDir, "beat_$name.mp4"); if (!film.exists()) continue
            ActivityScenario.launch(ComponentActivity::class.java).use {
                var place = -1; var runs = false; val turns = ArrayList<Long>(); val drawn = ArrayList<Int>(); val took = ArrayList<Long>()
                // what the app's one thread was told, in its order: words (w), frames left out (left), pictures (m), turns with a new picture (t)
                val went = ArrayList<Pair<Long, String>>(); fun now() = System.nanoTime() / 1_000_000
                lateinit var p: MpvPlayer; lateinit var view: TextureView
                val small = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
                fun there(): Int { var n = -1; main { view.getBitmap(small); n = grey(small.getPixel(4, 4) and 255) + 8 * grey(small.getPixel(12, 4) and 255) }; return n }
                InFront.put(TAG, auto) { a ->
                    p = MpvPlayer.create(a).first!!
                    view = TextureView(a)
                    view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { val f = FilmTexture { p.pictured(); if (runs) went += now() to "m$place" }.apply { setDefaultBufferSize(w, h) }; view.setSurfaceTexture(f); p.attach(android.view.Surface(f)); p.resize(w, h) }
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = p.resize(w, h)
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) { p.drawn(); if (runs) went += now() to "t" }
                    }
                    a.setContentView(android.widget.FrameLayout(a).apply { addView(view, android.widget.FrameLayout.LayoutParams(320, 180)) })
                    p.load(Uri.fromFile(film))
                }
                check(wait(60_000) { p.loaded && p.begun }) { "did not open: ${p.error} ${p.failed}" }
                Thread.sleep(1_200); val hand = Handler(android.os.Looper.getMainLooper()); val word = java.util.concurrent.atomic.AtomicInteger(-1)
                main {
                    p.onPosition = { place = (it * fps).roundToInt() }
                    heard(p, fps, word, { n -> val t = now(); hand.post { if (runs) went += t to "w$n" } }) { n -> val t = now(); hand.post { if (runs) went += t to "left$n" } }
                    runs = true
                    Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
                        override fun doFrame(t: Long) {
                            if (!runs) return
                            turns += t / 1_000_000; drawn += place; took += view.surfaceTexture?.timestamp ?: 0L
                            if (stops > 0 && turns.size % stops == 0) Thread.sleep(60L + turns.size % 7 * 20)
                            Choreographer.getInstance().postFrameCallback(this)
                        }
                    })
                    p.togglePause()
                }
                Thread.sleep(7_000); main { p.pause() }; Thread.sleep(500); main { runs = false }; val end = there()
                main {
                    // the pictures the view took, each with the turn it was drawn in
                    val seen = ArrayList<Pair<Int, Double>>(); for (k in 1 until took.size) if (took[k] != took[k - 1]) seen += k - 1 to took[k] / 1e6
                    // which they are: from the last one, read off the view, back to the first, as far apart as they lie in the film. (A fast film slips in that
                    // on a slow machine: there mpv's own order tells, which has shown by then no more than the last frame it told of, and the one before)
                    val gap = 1000 / fps; val n = IntArray(seen.size); val told = went.filter { it.second[0] == 'w' }.map { it.first to it.second.drop(1).toInt() }.sortedBy { it.first }
                    fun last(at: Double) = told.lastOrNull { it.first <= at }?.second ?: 0
                    if (seen.isNotEmpty()) {
                        val z = seen.size - 1; val near = last(seen[z].second); n[z] = near + ((end - near + 96) % 64).let { if (it > 32) it - 64 else it }; var line = seen[z].second - n[z] * gap
                        for (k in z - 1 downTo 0) { n[k] = minOf(n[k + 1] - 1, ((seen[k].second - line) / gap).roundToInt()); val off = seen[k].second - n[k] * gap - line; line += if (off > 0) minOf(off, 1.0) else if (off > -gap / 2) off else 0.0 }
                    }
                    var same = 0; var before = 0; var after = 0; var row = 0; var most = 0; val off = StringBuilder(); val from = 24; var order = 0
                    for (k in from until seen.size) {
                        val at = drawn[seen[k].first]; val by = at - n[k]; if (last(seen[k].second) - at in 0..1) order++
                        if (by == 0) { same++; row = 0 } else { if (by > 0) before++ else after++; row++; most = maxOf(most, row); off.append(" ${n[k]}($at)") }
                    }
                    val all = maxOf(1, seen.size - from); val ms = turns.zipWithNext { a, b -> b - a }.sorted()
                    say(String.format(Locale.US, "%-5s fps on a view%s: %d pictures seen, a turn of %d ms (%d at most): the line over them is the picture's own in %.1f%%, a frame before it %d, after it %d, at most %d together; by mpv's own order it can be in %.1f%%; on the view %d", name,
                        if (stops > 0) ", the phone standing still now and then" else "", all, ms[ms.size / 2], ms.last(), 100.0 * same / all, before, after, most, 100.0 * order / all, end))
                    if (off.isNotEmpty()) say("   not in their turn:" + off.take(600))
                    if (fps < 31) { assertTrue("$name fps, $stops: $same of $all", same >= all * if (stops > 0) 0.85 else 0.95); assertTrue("$name fps, $stops: $most together", most <= 5) }
                    val t0 = went.firstOrNull()?.first ?: 0L
                    (went.map { (t, w) -> t to w } + seen.mapIndexed { k, (turn, ns) -> turns[turn] to "S${n[k]}(${drawn[turn]})@${ns.toLong() - t0}" }).sortedBy { it.first }.map { (t, w) -> "${t - t0}:$w" }.chunked(20).forEach { say("   " + it.joinToString(" ")) }
                }
                main { p.release() }; Thread.sleep(500)
            }
        }
    }

    private companion object { const val TAG = "HSPLAYER" }
}
