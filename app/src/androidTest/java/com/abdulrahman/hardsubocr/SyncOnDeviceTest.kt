package com.abdulrahman.hardsubocr

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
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
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.AutoSync
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.RustSync
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.SyncBy
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * 3.0.54: the automatic synchronization on a real Android: a film's streams, the subtitle inside it and its sound read
 * through the player's own FFmpeg, the speech found in it, and both matchings — on Tears of Steel (Blender Foundation,
 * CC BY 3.0): its sound with its English subtitle in one file, and its French one, which is moved here to 25 frames a
 * second and 7.3 seconds late. Then the page itself, as it is seen under the real glass.
 */
@RunWith(AndroidJUnit4::class)
class SyncOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val dir: File get() = inst.targetContext.filesDir
    private val report = StringBuilder()

    private fun say(s: String) {
        report.append(s).append('\n')
        File(dir, "sync_result.txt").writeText(report.toString())
    }

    private fun lines(name: String): List<SubEntry> = File(dir, name).readBytes().let { SubFormats.load(SeEncoding.read(it, SeEncoding.detect(it)), name).entries }
    private fun late(l: List<SubEntry>) = l.map { SubEntry((it.startMs * 24.0 / 25.0).toLong() + 7_300, (it.endMs * 24.0 / 25.0).toLong() + 7_300, it.text) }

    private fun <T> film(use: (Film) -> T): T =
        ParcelFileDescriptor.open(File(dir, "clip_talk.mkv"), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val f = Film.open(fd.fd)
            assertNotNull("the film was not opened", f)
            f!!.use(use)
        }

    private fun told(what: String, r: AutoSync.Result?, truth: List<SubEntry>): Long {
        assertNotNull("$what: no answer", r)
        val off = truth.indices.map { r!!.start(it) - truth[it].startMs }.sorted()
        say("$what: ${r!!.trust}, rate ${r.rate}, ${r.found} of ${r.counted}, moved ${r.parts.map { it.shiftMs }}, middle ${off[off.size / 2]} ms, from ${off.first()} to ${off.last()}")
        return off[off.size / 2]
    }

    @Test fun aFilmsSoundAndSubtitleAreReadAndMatched() {
        assertTrue("the film library", Film.usable)
        assertTrue("the matching library", RustSync.usable)
        val en = lines("tos_en.srt")
        val fr = lines("tos_fr.srt")
        val streams = film { it.tracks to it.lengthMs }
        say("streams: " + streams.first.joinToString { "${it.index} ${it.kind} ${it.codec} ${it.language} ${it.channels}" } + ", ${streams.second} ms")
        assertEquals(listOf(Film.Kind.SOUND, Film.Kind.WRITTEN), streams.first.map { it.kind })
        val t0 = SystemClock.elapsedRealtime()
        val inside = film { f -> ArrayList<SubEntry>().also { while (f.lines(1, 400, it)) Unit } }
        say("the subtitle inside: ${inside.size} lines in ${SystemClock.elapsedRealtime() - t0} ms")
        assertEquals(en.map { Triple(it.startMs, it.endMs, it.text) }, inside.map { Triple(it.startMs, it.endMs, it.text) })

        val off = told("French to the English inside", AutoSync.sync(inside, late(fr), RustSync.Told()), fr)
        assertTrue("$off ms off", abs(off) <= 5)

        val ear = RustSync.Ear.open(inst.targetContext.assets.open("nets/speech.bin").use { it.readBytes() })
        assertNotNull("the ear", ear)
        val t1 = SystemClock.elapsedRealtime()
        var n = 0L
        film { f ->
            assertTrue("the sound was not opened", f.sound(0))
            val b = FloatArray(16_000 * 4)
            while (true) {
                val k = f.read(b)
                if (k <= 0) break
                ear!!.hear(b, k); n += k
            }
        }
        val said = ear!!.heard()
        say("sound: ${n / 16} ms heard in ${SystemClock.elapsedRealtime() - t1} ms, ${said?.size} windows")
        assertTrue("only ${n / 16} ms of the sound", n / 16 > 700_000)
        val by = told("French to the sound", AutoSync.syncSound(said!!, late(fr), RustSync.Told()), fr)
        assertTrue("$by ms off", abs(by) <= 400)
    }

    private fun shot(name: String) {
        Thread.sleep(700)
        val b = inst.uiAutomation.takeScreenshot() ?: run { Thread.sleep(700); inst.uiAutomation.takeScreenshot() }
        if (b != null) File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun until(what: String, ms: Long, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) {
            var yes = false
            inst.runOnMainSync { yes = ok() }
            if (yes) return
            Thread.sleep(100)
        }
        throw AssertionError("waited $ms ms: $what")
    }

    @Test fun thePageOnThisPhone() {
        val fr = lines("tos_fr.srt")
        val mine = File(dir, "الحلقة 12.srt").also { f ->
            f.writeText(late(fr).withIndex().joinToString("\n") { (k, e) -> "${k + 1}\n${com.abdulrahman.hardsubocr.core.Timestamps.srt(e.startMs)} --> ${com.abdulrahman.hardsubocr.core.Timestamps.srt(e.endMs)}\n${e.text}\n" })
        }
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            lateinit var vm: MainViewModel
            var tab by mutableStateOf(Tab.EDITOR)
            sc.onActivity { a ->
                a.enableEdgeToEdge()
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                vm.setBackgroundCardForTest(true)
                a.setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Shell(vm, tab, onTab = { tab = it }, onOpenRoi = {}, onOpenEditor = {}) } } }
            }
            shot("sync_0_start")
            inst.runOnMainSync { vm.syncOnOpen = true; vm.editor.openFile(Uri.fromFile(mine)) { say("open: $it") } }
            until("the subtitle opened", 20_000) { vm.editor.cues.size == fr.size }
            val m = vm.autoSync
            inst.runOnMainSync { m.useFile(Uri.fromFile(File(dir, "tos_en.srt"))) }
            until("matched with the file (${m.error})", 30_000) { m.result != null }
            shot("sync_1_file")
            inst.runOnMainSync { m.apply() }
            until("applied", 5_000) { m.now == com.abdulrahman.hardsubocr.ui.AutoSyncModel.Now.APPLIED }
            val first = vm.editor.cues.first().e.startMs
            say("applied: the first line at $first, meant ${fr.first().startMs}")
            assertTrue(abs(first - fr.first().startMs) <= 60)
            inst.runOnMainSync { m.undo(); m.choose(SyncBy.TRACK); m.pickFilm(Uri.fromFile(File(dir, "clip_talk.mkv"))) }
            until("matched with the subtitle inside (${m.error})", 40_000) { m.result != null }
            shot("sync_2_track")
            inst.runOnMainSync { m.choose(SyncBy.SOUND) }
            until("listening", 20_000) { m.stage != null || m.result != null }
            shot("sync_3_listening")
            until("matched with the sound (${m.error})", 400_000) { m.result != null }
            say("by the sound: ${m.result!!.trust}")
            shot("sync_4_sound")
            sc.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Thread.sleep(2_500)
            shot("sync_5_side")
            sc.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        }
    }
}
