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
    private fun mid(l: List<Long>) = if (l.isEmpty()) -1 else l.sorted()[l.size / 2]
    private fun wait(ms: Long, until: () -> Boolean): Boolean { val t = SystemClock.uptimeMillis(); while (SystemClock.uptimeMillis() - t < ms) { if (until()) return true; Thread.sleep(20) }; return false }

    private class Turn(val first: Long, val gap: Long, val count: Int, val went: Double, val apart: List<Double>)

    /** Stopped and started again [turns] times. */
    private fun turns(name: String, p: MpvPlayer, m: MPVLib, turns: Int, still: Long, fps: Double) {
        val all = ArrayList<Turn>()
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

    @Test fun goes_on_after_a_pause() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(args.getString("player") == "1")
        for (name in listOf("talk.mp4", "long4k.mp4")) {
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
                // what may be set otherwise
                if (args.getString("ways") == "1") {
                    val was = m.getPropertyString("autosync") ?: "-1"
                    say("autosync is $was, ao is ${m.getPropertyString("ao")}, audio-buffer ${m.getPropertyString("audio-buffer")}")
                    for (n in listOf("0", "5", "10", "30")) { m.setPropertyString("autosync", n); turns("autosync=$n", p, m, 6, 900, fps) }
                    m.setPropertyString("autosync", was)
                    for (ao in listOf("aaudio", "opensles")) {
                        m.setPropertyString("ao", ao); runCatching { m.command(arrayOf("ao-reload")) }
                        Thread.sleep(2_500)
                        say("sound out by ${m.getPropertyString("current-ao")}")
                        turns("ao=$ao", p, m, 6, 900, fps)
                    }
                    m.setPropertyString("ao", "audiotrack"); runCatching { m.command(arrayOf("ao-reload")) }
                    m.setPropertyString("aid", "no"); Thread.sleep(800)
                    turns("no sound at all", p, m, 6, 900, fps)
                    m.setPropertyString("aid", "auto"); Thread.sleep(800)
                }
                synchronized(log) { log.distinct().take(40).forEach { say("    mpv: $it") } }
                auto.takeScreenshot()?.let { b -> File(inst.targetContext.filesDir, "player_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            Thread.sleep(1_500)
        }
    }

    private companion object { const val TAG = "HSPLAYER" }
}
