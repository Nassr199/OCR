package com.abdulrahman.hardsubocr

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.MpvPlayer
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import dev.jdtech.mpv.MPVLib
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 3.0.56: the editor's player on a real Android, under a real finger (.github/workflows/frames.yml, "[player]"): stopped and
 * started again, when does the next picture come, does the film go on evenly from there, and where is its sound meanwhile.
 * The figures go to the log under HSPLAYER.
 */
@RunWith(AndroidJUnit4::class)
class PlayerOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val auto: UiAutomation by lazy { inst.getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY) }
    private lateinit var act: ComponentActivity
    private var tab by mutableStateOf(Tab.EDITOR)

    private fun root(v: View): RootForTest? = v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
    private fun texture(v: View): TextureView? = v as? TextureView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { texture(g.getChildAt(it)) } }

    private fun at(vararg said: String): Pair<Float, Float>? {
        var p: Pair<Float, Float>? = null
        inst.runOnMainSync {
            p = root(act.window.decorView)?.semanticsOwner?.getAllSemanticsNodes(true)?.lastOrNull { n ->
                n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it in said } == true
            }?.boundsInWindow?.center?.let { it.x to it.y }
        }
        return p
    }

    private fun send(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        auto.injectInputEvent(e, false); e.recycle()
    }

    /** The play button under a finger; the moment the finger left it. */
    private fun press(): Long {
        val (x, y) = at("تشغيل", "إيقاف مؤقت") ?: throw AssertionError("no play button")
        val t = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, t, x, y); Thread.sleep(40)
        val up = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_UP, t, x, y)
        return up
    }

    /** Every picture that came on the view: when. */
    private val pictures = ConcurrentLinkedQueue<Long>()

    private fun listen(view: TextureView): MpvPlayer {
        val own = view.surfaceTextureListener!!
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = own.onSurfaceTextureAvailable(st, w, h)
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = own.onSurfaceTextureSizeChanged(st, w, h)
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = own.onSurfaceTextureDestroyed(st)
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) { pictures += SystemClock.uptimeMillis(); own.onSurfaceTextureUpdated(st) }
        }
        val f = own.javaClass.declaredFields.first { it.type == MpvPlayer::class.java }.apply { isAccessible = true }
        return f.get(own) as MpvPlayer
    }

    private fun lib(p: MpvPlayer): MPVLib? = MpvPlayer::class.java.getDeclaredField("mpv").apply { isAccessible = true }.get(p) as? MPVLib

    private fun say(s: String) { Log.i(TAG, s) }

    /** What mpv says of itself. */
    private val heard = ConcurrentLinkedQueue<String>()
    private fun said(vararg of: String) { for (l in heard.toList().filter { l -> of.any { it in l } }.distinct().take(8)) say("    mpv: $l") }
    private fun mid(l: List<Long>) = if (l.isEmpty()) -1 else l.sorted()[l.size / 2]
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(20) }; return false }

    private class Turn(val first: Long, val gap: Long, val count: Int, val went: Double, val apart: List<Double>)

    /** Stopped and started again [turns] times. */
    private fun turns(name: String, p: MpvPlayer, m: MPVLib, turns: Int, still: Long, fps: Double) {
        val all = ArrayList<Turn>()
        if (p.position > p.duration - 40) { inst.runOnMainSync { p.seek(4.0) }; wait(8_000) { p.settled }; Thread.sleep(1_000) }
        repeat(turns) {
            press()
            wait(3_000) { p.paused }
            Thread.sleep(still)
            pictures.clear()
            val from = m.getPropertyDouble("time-pos") ?: 0.0
            val t0 = press()
            val apart = ArrayList<Double>()
            while (SystemClock.uptimeMillis() - t0 < 2_400) {
                val k = apart.size
                if (SystemClock.uptimeMillis() - t0 >= k * 100L) apart += m.getPropertyDouble("avsync") ?: 9.0
                Thread.sleep(5)
            }
            val l = pictures.filter { it >= t0 }.map { it - t0 }.sorted()
            val near = l.filter { it <= 1_500 }
            all += Turn(l.firstOrNull() ?: -1, (listOf(near.firstOrNull() ?: 0) + near).zipWithNext { a, b -> b - a }.maxOrNull() ?: -1, l.count { it <= 1_000 }, (m.getPropertyDouble("time-pos") ?: 0.0) - from, apart)
        }
        say(String.format(Locale.US, "%-34s first picture after %4d ms (%s) | then the longest between two %4d ms (%s) | pictures in the first second %4.1f of %.0f | the film went %.2f s in 2.4",
            name, mid(all.map { it.first }), all.joinToString(" ") { it.first.toString() }, mid(all.map { it.gap }), all.joinToString(" ") { it.gap.toString() }, all.map { it.count }.average(), fps, all.map { it.went }.average()))
        say("    sound from picture (ms), every 0.1 s: " + (0 until 24).joinToString(" ") { k -> val v = all.mapNotNull { it.apart.getOrNull(k) }; if (v.isEmpty()) "-" else "%.0f".format(Locale.US, v.sorted()[v.size / 2] * 1000) })
    }

    /**
     * The player alone on the screen: the app's own drawing takes the emulator's processors from it, a fifth of a second for
     * every frame. What may be set otherwise is measured here against what is set.
     */
    @Test fun alone_it_goes_on_after_a_pause() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(args.getString("player") == "1")
        val film = File(inst.targetContext.filesDir, "talk.mp4")
        Assume.assumeTrue(film.exists())
        ActivityScenario.launch(ComponentActivity::class.java).use {
            lateinit var p: MpvPlayer
            InFront.put(TAG, auto) { a ->
                act = a
                p = MpvPlayer.create(a).first!!
                val view = TextureView(a)
                view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { p.attach(android.view.Surface(st)); p.resize(w, h) }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = p.resize(w, h)
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) { pictures += SystemClock.uptimeMillis(); p.drawn() }
                }
                val box = android.widget.FrameLayout(a)
                box.addView(view, android.widget.FrameLayout.LayoutParams(480, 200))
                a.setContentView(box)
                p.load(Uri.fromFile(film))
            }
            check(wait(60_000) { p.loaded && p.begun }) { "did not open: ${p.error} ${p.failed}" }
            Thread.sleep(2_000)
            val m = lib(p)!!
            val fps = m.getPropertyDouble("container-fps") ?: 24.0
            fun main(run: () -> Unit) = inst.runOnMainSync(run)
            m.addLogObserver(object : MPVLib.LogObserver { override fun logMessage(prefix: String, level: Int, text: String) { heard += "$prefix: ${text.trim()}" } })
            // how long this device's sound is on its way, as it says itself
            runCatching {
                val t = android.media.AudioTrack.Builder().setBufferSizeInBytes(52_920).setAudioFormat(android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(44_100).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build()).build()
                say("alone: the device's sound is ${android.media.AudioTrack::class.java.getMethod("getLatency").invoke(t)} ms on its way, by its own word"); t.release()
            }.onFailure { say("alone: no latency told: $it") }

            fun turns(name: String, turns: Int, still: Long, sayAll: Boolean = false) {
                main { p.seek(4.0) }; wait(10_000) { p.settled }; Thread.sleep(300)
                main { p.togglePause() }
                wait(10_000) { p.position > 5.5 }
                class T(val first: Long, val gap: Long, val at: Long, val half: Int, val sync: List<Double>, val times: List<Long>, val went: List<Double>)
                val all = ArrayList<T>()
                repeat(turns) {
                    main { p.pause() }
                    Thread.sleep(still)
                    pictures.clear()
                    val from = m.getPropertyDouble("time-pos") ?: 0.0
                    val t0 = SystemClock.uptimeMillis()
                    main { p.togglePause() }
                    val apart = ArrayList<Double>()
                    val went = ArrayList<Double>()
                    while (SystemClock.uptimeMillis() - t0 < 2_600) {
                        if (SystemClock.uptimeMillis() - t0 >= apart.size * 50L) { apart += m.getPropertyDouble("avsync") ?: 9.0; went += (m.getPropertyDouble("time-pos") ?: from) - from }
                        Thread.sleep(2)
                    }
                    val l = pictures.map { it - t0 }.filter { it >= 0 }.sorted()
                    val steps = (listOf(0L) + l).zipWithNext { a, b -> a to b - a }.filter { it.first < 1_600 }
                    val worst = steps.maxByOrNull { it.second } ?: (0L to -1L)
                    all += T(l.firstOrNull() ?: -1, worst.second, worst.first, l.count { it <= 500 }, apart, l, went)
                }
                main { p.pause() }
                say(String.format(Locale.US, "alone, %-26s first picture after %4d ms (%s) | the film stood still for %4d ms at most (%s) | pictures in the first half second %4.1f of %.0f",
                    name, mid(all.map { it.first }), all.joinToString(" ") { it.first.toString() }, mid(all.map { it.gap }), all.joinToString(" ") { "${it.gap} at ${it.at}" }, all.map { it.half }.average(), fps / 2))
                say("    sound from picture (ms), every 0.05 s: " + (0 until 50).joinToString(" ") { k -> val v = all.mapNotNull { it.sync.getOrNull(k) }; if (v.isEmpty()) "-" else "%.0f".format(Locale.US, v.sorted()[v.size / 2] * 1000) })
                said("underrun"); say("    ran dry ${heard.count { "underrun detected" in it }} times in $turns turns"); heard.clear()
                // how far the film has gone by then, and how evenly: a stand is less than the time gone by, a jump is more
                say("    the film has gone, ms (0.05 s, 0.1, 0.15 ...): " + (1 until 24).joinToString(" ") { k -> val v = all.mapNotNull { it.went.getOrNull(k) }; if (v.isEmpty()) "-" else "%.0f".format(Locale.US, v.sorted()[v.size / 2] * 1000) } + " | after 2.5 s: " + "%.0f".format(Locale.US, all.mapNotNull { it.went.getOrNull(50) }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] * 1000 }))
                if (sayAll) say("    pictures at: " + all.first().times.take(40).joinToString(" "))
            }
            // it plays evenly to begin with
            main { p.togglePause() }
            wait(10_000) { p.position > 2.0 }
            pictures.clear(); Thread.sleep(3_000)
            val l = pictures.toList().sorted(); val gaps = l.zipWithNext { a, b -> b - a }.sorted()
            say(String.format(Locale.US, "alone it plays: %.1f pictures a second, between two of them the middle %d ms, p95 %d, longest %d", l.size / 3.0, mid(gaps), gaps.getOrElse((gaps.size * 0.95).toInt()) { -1 }, gaps.lastOrNull() ?: -1))
            main { p.pause() }

            turns("as it is", 8, 900, sayAll = true)
            turns("as it is, a long pause", 3, 6_000)
            /** A line played: to its beginning, and on from there at once. */
            fun lines(name: String) {
                val firsts = ArrayList<Long>(); val seconds = ArrayList<Long>(); val gone = ArrayList<Double>()
                for (k in 0 until 6) {
                    val at = 6_000L + k * 5_300L
                    pictures.clear()
                    val t0 = SystemClock.uptimeMillis()
                    main { p.playSpan(at, at + 2_000) }
                    wait(6_000) { (m.getPropertyDouble("time-pos") ?: 0.0) * 1000 > at + 60 }
                    val began = SystemClock.uptimeMillis()
                    Thread.sleep(700)
                    val l = pictures.map { it - t0 }.sorted()
                    firsts += l.firstOrNull() ?: -1
                    seconds += pictures.map { it - began }.filter { it >= -200 }.sorted().zipWithNext { a, b -> b - a }.maxOrNull() ?: -1
                    gone += (m.getPropertyDouble("time-pos") ?: 0.0) - at / 1000.0
                    wait(4_000) { p.paused }
                    Thread.sleep(300)
                }
                say(String.format(Locale.US, "alone, %-26s a line played: its first picture after %4d ms (%s), then the longest stand %4d ms (%s)", name, mid(firsts), firsts.joinToString(" "), mid(seconds), seconds.joinToString(" ")))
            }
            lines("as it is")
            if (args.getString("ways") == "1") {
                fun output(ao: String, vararg more: Pair<String, String>) {
                    m.setPropertyString("ao", "null"); runCatching { m.command(arrayOf("ao-reload")) }
                    Thread.sleep(700)
                    for ((k, v) in more) m.setPropertyString(k, v)
                    heard.clear()
                    m.setPropertyString("ao", ao); runCatching { m.command(arrayOf("ao-reload")) }
                    Thread.sleep(1_500)
                    say("sound out by ${m.getPropertyString("current-ao")} ${more.joinToString { "${it.first}=${it.second}" }}")
                    said("soft-buffer", "bufferSize", "BufferSizeInFrames", "device buffer", "latency")
                }
                for (s in listOf("0.4", "0.6", "1.0")) {
                    output("audiotrack", "audio-buffer" to s)
                    turns("audiotrack, buffer $s", 8, 900, sayAll = s == "0.6"); lines("audiotrack, buffer $s")
                    if (s == "0.6") {
                        turns("audiotrack, buffer $s, long pause", 3, 6_000)
                        m.setPropertyString("autosync", "10"); turns("audiotrack, buffer $s, autosync=10", 8, 900); m.setPropertyString("autosync", "0")
                    }
                }
                for (ms in listOf("250", "100")) {
                    output("opensles", "audio-buffer" to "0.2", "opensles-buffer-size-in-ms" to ms)
                    turns("opensles $ms", 8, 900, sayAll = ms == "100"); lines("opensles $ms")
                }
                // and how evenly it plays on, by each
                for (ao in listOf("opensles" to "0.2", "audiotrack" to "0.6")) {
                    output(ao.first, "audio-buffer" to ao.second)
                    main { p.seek(4.0) }; wait(10_000) { p.settled }; main { p.togglePause() }; wait(10_000) { p.position > 6 }
                    val d0 = m.getPropertyInt("frame-drop-count") ?: 0
                    pictures.clear(); Thread.sleep(8_000)
                    val g = pictures.toList().sorted().zipWithNext { a, b -> b - a }.sorted()
                    say(String.format(Locale.US, "alone it plays by %s: %.1f pictures a second, between two the middle %d ms, p95 %d, longest %d, dropped %d", ao.first, g.size / 8.0, mid(g), g.getOrElse((g.size * 0.95).toInt()) { -1 }, g.lastOrNull() ?: -1, (m.getPropertyInt("frame-drop-count") ?: 0) - d0))
                    main { p.pause() }; Thread.sleep(300)
                }
            }
            // at the film's end, started again
            main { p.seek(p.duration - 0.6) }; wait(10_000) { p.settled }
            main { p.togglePause() }; Thread.sleep(2_500)
            say("at the end: stands ${p.position} of ${p.duration}, paused ${p.paused}")
            main { p.togglePause() }; Thread.sleep(2_000)
            say("started again there: stands ${p.position}, paused ${p.paused}")
            main { p.release() }
        }
    }

    @Test fun goes_on_after_a_pause() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(args.getString("player") == "1")
        // (the emulator draws the glass of the app's bar in software, a fifth of a second for every frame of the film)
        com.abdulrahman.hardsubocr.ui.PerfProbe.noGlass = true
        for (name in listOf("talk.mp4")) {
            val film = File(inst.targetContext.filesDir, name)
            if (!film.exists()) { say("no $name"); continue }
            ActivityScenario.launch(ComponentActivity::class.java).use {
                lateinit var vm: MainViewModel
                InFront.put(TAG, auto) { a ->
                    act = a
                    a.enableEdgeToEdge()
                    vm = ViewModelProvider(a)[MainViewModel::class.java]
                    a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
                }
                val lines = List(400) { k -> val s = 1_000L + k * 2_600L; SubEntry(s, s + 1_900, "هذا سطر من الترجمة رقمه ${k + 1}") }
                inst.runOnMainSync { vm.editor.previewForTest("clip", lines, emptyList(), null); vm.editor.linkVideo(Uri.fromFile(film), film.name) }
                Ahead.isDone(TAG)
                check(wait(60_000) { vm.editor.playheadMs != null }) { "$name did not open" }
                Thread.sleep(3_000)
                var view: TextureView? = null
                lateinit var p: MpvPlayer
                inst.runOnMainSync { view = texture(act.window.decorView); p = listen(view!!) }
                val m = lib(p)!!
                val log = ArrayList<String>()
                m.addLogObserver(object : MPVLib.LogObserver { override fun logMessage(prefix: String, level: Int, text: String) { if (prefix.startsWith("ao") || "udio" in text) synchronized(log) { log += "$prefix: ${text.trim()}" } } })
                val fps = m.getPropertyDouble("container-fps") ?: 24.0
                say("$name: ${m.getPropertyInt("width")}x${m.getPropertyInt("height")} at $fps, decoder ${m.getPropertyString("hwdec-current")}, sound out by ${m.getPropertyString("current-ao")}")
                // it plays evenly to begin with
                press()
                check(wait(20_000) { (m.getPropertyDouble("time-pos") ?: 0.0) > 2.0 }) { "$name does not play" }
                pictures.clear()
                val watch = HeldWatch().apply { start() }
                val t0 = SystemClock.elapsedRealtime()
                Thread.sleep(4_000)
                val l = pictures.toList().sorted()
                val gaps = l.zipWithNext { a, b -> b - a }.sorted()
                say(String.format(Locale.US, "%s plays: %.1f pictures a second, between two of them the middle %d ms, p95 %d, longest %d; dropped %d late %d", name, l.size / 4.0, mid(gaps), gaps.getOrElse((gaps.size * 0.95).toInt()) { -1 }, gaps.lastOrNull() ?: -1, m.getPropertyInt("frame-drop-count") ?: -1, m.getPropertyInt("vo-delayed-frame-count") ?: -1))
                HeldWatch.told("$name playing", watch.done(t0), t0).forEach(::say)

                turns("as the app is", p, m, 6, 900, fps)
                turns("as the app is, a long pause", p, m, 3, 6_000, fps)
                synchronized(log) { log.distinct().take(40).forEach { say("    mpv: $it") } }
                auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, "player_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            Thread.sleep(1_500)
        }
    }

    private companion object { const val TAG = "HSPLAYER" }
}
