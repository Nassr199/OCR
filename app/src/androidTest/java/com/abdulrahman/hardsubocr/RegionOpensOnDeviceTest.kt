package com.abdulrahman.hardsubocr

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.RoiScreen
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 3.0.55: the region screen opened on a film of two hours, 3840 pixels wide: how long the screen's thread is held at a time, and
 * how long until the film's picture is there. The same test runs on 3.0.54, whose player was made and spoken to on that thread.
 * (.github/workflows/frames.yml, "[region]"; figures in the log under HSREGION.)
 */
@RunWith(AndroidJUnit4::class)
class RegionOpensOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()

    /** Asks the screen's thread for a word every 2 ms: how long each word took to come. */
    private class Watch : Thread("watch") {
        private val main = Handler(Looper.getMainLooper())
        private val on = AtomicBoolean(true)
        val held = ArrayList<Pair<Long, Long>>()
        override fun run() {
            while (on.get()) {
                val t = SystemClock.elapsedRealtimeNanos()
                val said = java.util.concurrent.CountDownLatch(1)
                main.postAtFrontOfQueue { said.countDown() }
                said.await()
                val ms = (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000
                if (ms >= 8) held += t / 1_000_000 to ms
                sleep(2)
            }
        }
        fun done(): List<Pair<Long, Long>> { on.set(false); join(); return held }
    }

    private fun texture(v: View): TextureView? = v as? TextureView ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { texture(g.getChildAt(it)) } }

    @Test fun opened_on_a_long_film_of_high_resolution() {
        val a = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(a.getString("region") == "1")
        for (name in listOf("long4k.mp4", "clip_subs.mp4")) {
            val film = File(inst.targetContext.filesDir, name)
            if (!film.exists()) { Log.i(TAG, "no $name"); continue }
            repeat(3) { turn -> open(film, turn) }
        }
    }

    private fun open(film: File, turn: Int) {
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            var shown by mutableStateOf(false)
            lateinit var act: ComponentActivity
            lateinit var model: MainViewModel
            sc.onActivity { x ->
                act = x
                x.enableEdgeToEdge()
                val vm = ViewModelProvider(x)[MainViewModel::class.java]
                model = vm
                vm.useVideoForTest(Uri.fromFile(film), film.name)
                x.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { if (shown) RoiScreen(vm, onBack = {}) else Box(Modifier.fillMaxSize()) } } }
            }
            // a video is chosen, and a few seconds later its region is set
            Thread.sleep(6_000)
            val watch = Watch().apply { start() }
            Thread.sleep(400)
            val t0 = SystemClock.elapsedRealtime()
            // (3.0.54 read the detector's frame as the button was pressed)
            inst.runOnMainSync { runCatching { MainViewModel::class.java.getMethod("openRoiEditor").invoke(model) }; shown = true }
            var picture = -1L
            var looks = 0
            while (SystemClock.elapsedRealtime() - t0 < 12_000) {
                if (picture < 0) {
                    // a picture of the film is on the player's own view
                    var lit = false
                    inst.runOnMainSync { lit = texture(act.window.decorView)?.takeIf { it.isAvailable }?.getBitmap(16, 9)?.let { b -> (0 until 144).any { (b.getPixel(it % 16, it / 16) and 0xFFFFFF) != 0 } } == true }
                    if (lit) picture = SystemClock.elapsedRealtime() - t0
                    looks++
                }
                Thread.sleep(50)
            }
            val held = watch.done().filter { it.first >= t0 }
            Log.i(TAG, String.format(Locale.US, "%-14s turn %d | held longest %4d ms, in all %5d ms over 16 ms (%d times); in the first second %4d ms at most | the player's picture after %5d ms",
                film.name, turn, held.maxOfOrNull { it.second } ?: 0, held.filter { it.second > 16 }.sumOf { it.second }, held.count { it.second > 16 },
                held.filter { it.first < t0 + 1_000 }.maxOfOrNull { it.second } ?: 0, picture))
            Log.i(TAG, "    the longest: " + held.sortedByDescending { it.second }.take(6).joinToString { "${it.second} ms at ${it.first - t0}" })
        }
        Thread.sleep(1_500)
    }

    private companion object { const val TAG = "HSREGION" }
}
