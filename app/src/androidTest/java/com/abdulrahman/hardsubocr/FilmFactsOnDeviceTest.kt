package com.abdulrahman.hardsubocr

import android.media.MediaExtractor
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.video.VideoInfo
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.56: a film whose head says 120 frames a second while it has 25 (tools/says120.py), on a real Android: what the phone's
 * reader tells of it, what the app shows, and what the engine finds in it of lines from three seconds down to a quarter of one,
 * counting by the reader's figure (as 3.0.55 did), by 120 (as a phone's reader said of a film a user has; this one's says
 * nothing), and by the measured one. Beside it the same film with its head as it was.
 */
@RunWith(AndroidJUnit4::class)
class FilmFactsOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun say(s: String) { Log.i("HSPLAYER", s) }
    private class Found(val from: Long, val to: Long)

    private fun scan(uri: Uri, info: VideoInfo): List<Found> {
        val out = ArrayList<Found>()
        VideoScanner(
            ctx, uri, info, listOf(RoiRect.DEFAULT), (ctx.applicationContext as App).settings.bridgeMs, Processing.RUST,
            onLog = {}, onProgress = { _, _, _ -> }, onLine = { a, b, _, _ -> synchronized(out) { out += Found(a / 1000, b / 1000) } }
        ).run { true }
        return out.sortedBy { it.from }
    }

    @Test fun a_film_that_says_120() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("player") == "1")
        val says = File(ctx.filesDir, "says120.mp4"); val plain = File(ctx.filesDir, "says25.mp4"); val ass = File(ctx.filesDir, "short.ass")
        Assume.assumeTrue(says.exists() && ass.exists())
        fun ms(t: String) = t.split(':').let { (h, m, s) -> h.toLong() * 3_600_000 + m.toLong() * 60_000 + Math.round(s.toDouble() * 1000) }
        val asked = ass.readLines().filter { it.startsWith("Dialogue:") }.map { it.split(',', limit = 10) }.map { Found(ms(it[1].trim()), ms(it[2].trim())) }
        for (f in listOf(plain, says)) {
            val uri = Uri.fromFile(f)
            val ex = MediaExtractor().apply { setDataSource(ctx, uri, null) }
            val track = VideoProbe.findVideoTrack(ex)!!; val told = VideoProbe.frameRate(ex.getTrackFormat(track))
            // (the file, made in pieces, begins with its first frame two frames late, and says so: every player shows its lines so much later too)
            ex.selectTrack(track); var begins = Long.MAX_VALUE; for (k in 0 until 12) { begins = minOf(begins, ex.sampleTime / 1000); if (!ex.advance()) break }; ex.release()
            val real = asked.map { Found(it.from + begins, it.to + begins) }; say("${f.name}: its first frame is at $begins ms")
            val t = System.nanoTime()
            val info = VideoProbe.probe(ctx, uri)
            say(String.format(Locale.US, "%s: the phone's reader says %.3f; the app shows «%s», counts by %.3f (known in %d ms)", f.name, told, info.label, info.frameRate, (System.nanoTime() - t) / 1_000_000))
            assertEquals("measured", 25f, info.frameRate, 0.02f)
            assertTrue(info.label, info.label.contains("25 fps"))
            val now = scan(uri, info)
            val was = scan(uri, VideoInfo(info.durationUs, info.width, info.height, info.rotation, told, info.mime))
            val by120 = if (f === says) scan(uri, VideoInfo(info.durationUs, info.width, info.height, info.rotation, 120f, info.mime)) else null
            for ((name, found) in listOfNotNull("by the measured figure" to now, "by the reader's" to was, by120?.let { "by 120" to it })) {
                val missed = real.filter { r -> found.none { abs(it.from - r.from) < 200 } }
                val off = found.mapNotNull { g -> real.minByOrNull { abs(it.from - g.from) }?.takeIf { abs(it.from - g.from) < 200 }?.let { maxOf(abs(it.from - g.from), abs(it.to - g.to)) } }
                val far = found.mapNotNull { g -> real.minByOrNull { abs(it.from - g.from) }?.let { r -> if (abs(r.from - g.from) > 25 || abs(r.to - g.to) > 25) "${r.from}-${r.to} found ${g.from}-${g.to}" else null } }
                if (far.isNotEmpty()) say("        further than half a frame: " + far.joinToString("; "))
                say("    $name: ${found.size} lines of ${real.size}; missed ${missed.size}" + (if (missed.isEmpty()) "" else ", as long as " + missed.map { it.to - it.from }.sorted().joinToString(" ") + " ms") + "; a time is ${off.maxOrNull() ?: 0} ms off at most")
            }
            assertTrue("every line of a quarter of a second or more", real.filter { it.to - it.from >= 320 }.all { r -> now.any { abs(it.from - r.from) < 45 } })
        }
    }
}
