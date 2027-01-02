package com.abdulrahman.hardsubocr

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.core.YuvArgb
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/**
 * 3.0.34: the Rust letters engine on Android itself (ART, JNI, the APK's own library; an x86_64 emulator in CI,
 * workflow "mpv check"):
 *  1. on generated pictures, every int of the picture and of the letters equal to the Kotlin code, both timed;
 *  2. the real scanner over a real clip with subtitles burnt in (Big Buck Bunny, CC BY 3.0, made in CI), once
 *     with Rust and once without: the same subtitles, the same times, the same pictures.
 * The numbers and the scanner's own log go to files/rust.txt.
 */
@RunWith(AndroidJUnit4::class)
class RustOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val report = StringBuilder()

    private fun note(s: String) {
        report.append(s).append('\n')
        File(ctx.filesDir, "rust.txt").writeText(report.toString())
    }

    @Test
    fun rust_equals_kotlin_on_pictures_and_on_a_whole_scan() {
        note("library: ${RustLetters.info}")
        assertTrue("libhsocr_letters not loaded", RustLetters.usable)

        // 1) pictures
        val r = Random(34)
        var withLetters = 0
        var kNs = 0L
        var rNs = 0L
        for (k in 0 until 300) {
            val w = if (k % 3 == 0) 1280 else r.nextInt(16, 700)
            // (3.0.61: high areas too, whose picture is known: a letter is measured by that)
            val h = if (k % 10 == 1) r.nextInt(300, 560) else if (k % 3 == 0) 216 else r.nextInt(16, 160)
            val cw = maxOf(1, w / 2); val ch = maxOf(1, h / 2)
            val y = ByteArray(w * h) { (r.nextInt(30, 90)).toByte() }
            val u = ByteArray(cw * ch) { (128 + r.nextInt(-40, 40)).toByte() }
            val v = ByteArray(cw * ch) { (128 + r.nextInt(-40, 40)).toByte() }
            val lineH = maxOf(6, minOf(h / 4, 48))
            var x = 10
            while (x < w - 20) {
                val lw = r.nextInt(3, 14); val tall = r.nextInt(lineH / 3, lineH + 1); val base = h / 3
                for (yy in base + lineH - tall - 2..base + lineH + 2) for (xx in x - 2..x + lw + 2) if (yy in 0 until h && xx in 0 until w) y[yy * w + xx] = 12
                for (yy in base + lineH - tall..base + lineH) for (xx in x..x + lw) if (yy in 0 until h && xx in 0 until w) y[yy * w + xx] = r.nextInt(170, 236).toByte()
                x += lw + 6 + r.nextInt(4)
            }
            val step = if (k % 7 == 0) 2 else 1
            val side = when (k % 4) { 0 -> 0; 1 -> h / step; 2 -> h * 3 / 2 / step; else -> h * 3 / step }
            val t0 = System.nanoTime()
            val a = YuvArgb.argb(y, u, v, w, h, step)
            val m = ClassicViews.engineLetters(a, maxOf(1, w / step), maxOf(1, h / step), side)
            val t1 = System.nanoTime()
            val rs = RustLetters.letters(y, u, v, w, h, step, side)
            val t2 = System.nanoTime()
            if (k >= 30 && k % 3 == 0) { kNs += t1 - t0; rNs += t2 - t1 }
            assertTrue("no Rust result for $w×$h", rs != null)
            assertTrue("picture differs, $w×$h step $step side $side", a.contentEquals(rs!!.argb))
            assertTrue("letters differ, $w×$h step $step side $side", m == null && rs.letters == null || m != null && rs.letters != null && m.contentEquals(rs.letters))
            if (m != null) withLetters++
        }
        val n = (300 - 30) / 3
        note("pictures: 300 equal (${withLetters} with letters); 1280×216 on one core: Kotlin %.2f ms, Rust %.2f ms (debug build: CheckJNI on)".format(kNs / 1e6 / n, rNs / 1e6 / n))

        // 2) the whole scanner, twice
        val clip = File(ctx.filesDir, "clip_subs.mp4")
        if (!clip.exists()) { note("no clip_subs.mp4: scan skipped"); return }
        val uri = Uri.fromFile(clip)
        val info = VideoProbe.probe(ctx, uri)
        note("clip: ${info.label}")
        class Seg(val start: Long, val end: Long, val argb: IntArray)
        fun scan(rust: Boolean, top: Float = 0.70f): Pair<List<Seg>, List<String>> {
            val segs = ArrayList<Seg>()
            val log = ArrayList<String>()
            val sc = VideoScanner(
                ctx, uri, info, listOf(RoiRect(0f, top, 1f, 1f)), SubLang.ARABIC.bridgeMs, if (rust) Processing.RUST else Processing.KOTLIN,
                onLog = { synchronized(log) { log.add(it) } },
                onProgress = { _, _, _ -> },
                onLine = { s, e, img, _ -> synchronized(segs) { segs.add(Seg(s, e, img.argb)) } }
            )
            sc.run { true }
            return segs to log
        }
        val (withRust, logRust) = scan(true)
        val (withKotlin, logKotlin) = scan(false)
        note("--- scan with Rust: ${withRust.size} subtitles"); logRust.forEach { note("  $it") }
        note("--- scan with Kotlin only: ${withKotlin.size} subtitles"); logKotlin.forEach { note("  $it") }
        assertEquals("number of subtitles", withKotlin.size, withRust.size)
        for (i in withKotlin.indices) {
            val a = withKotlin[i]; val b = withRust[i]
            assertTrue("subtitle $i: times differ (${a.start}–${a.end} vs ${b.start}–${b.end})", a.start == b.start && a.end == b.end)
            assertTrue("subtitle $i: pictures differ", a.argb.contentEquals(b.argb))
        }
        // 3.0.61: the lower half of the picture: the same lines, by either
        val (halfRust, _) = scan(true, 0.5f); val (halfKotlin, _) = scan(false, 0.5f)
        note("--- the lower half: ${halfRust.size} with Rust, ${halfKotlin.size} with Kotlin")
        assertEquals("the lower half", halfKotlin.map { it.start to it.end }, halfRust.map { it.start to it.end })
        assertTrue("the lower half: pictures", halfKotlin.zip(halfRust).all { (a, b) -> a.argb.contentEquals(b.argb) })
        assertEquals("the lower half: the lines", emptyList<Pair<Long, Long>>(), withRust.map { it.start to it.end } - halfRust.map { it.start to it.end }.toSet())
        assertTrue("the scan with Rust never used it", logRust.any { it.startsWith("✓ ${Processing.RUST.title}") })
        assertTrue("Rust was turned off during the scan", logRust.none { it.startsWith("⚠") })
        note("✓ the same ${withKotlin.size} subtitles, times and pictures with Rust and with Kotlin")
    }
}
