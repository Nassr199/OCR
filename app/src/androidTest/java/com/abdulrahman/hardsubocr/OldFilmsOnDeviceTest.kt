package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.ColourLook
import com.abdulrahman.hardsubocr.core.LetterNets
import com.abdulrahman.hardsubocr.core.ScreenCheck
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.video.FilmReader
import com.abdulrahman.hardsubocr.video.FramePreview
import com.abdulrahman.hardsubocr.video.FrameReel
import com.abdulrahman.hardsubocr.video.Picture
import com.abdulrahman.hardsubocr.video.VideoDecoder
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import java.io.File
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3.0.58: the films the phone itself does not read, on Android (.github/workflows/frames.yml, "[old]"; the films: tools/oldfilms.sh).
 *  1. Films with a number in every frame, written as the programs of their day wrote them: in every place of the film the frame that
 *     belongs there, read through, after a jump, and under the finger on the region screen.
 *  2. A clip with burnt-in subtitles, as MP4 by the phone's own decoder and in other files through FFmpeg: the same lines, from the
 *     same frame to the same frame; from the AVI that holds the very same H.264, of the same pixels.
 *  3. A clip whose pictures stay for one to four frames, written with one of them: the lines of the one that has them all.
 *  4. Old films of other makers (RealVideo, Windows Media…): opened, named, read to their end, each frame when a player shows it.
 * What came of it goes to the log under HSREGION.
 */
@RunWith(AndroidJUnit4::class)
class OldFilmsOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private fun say(s: String) { Log.i("HSREGION", s) }
    private fun file(name: String) = File(ctx.filesDir, name)
    private val step = 1001.0 / 24000 * 1e6

    /** The number written along the top of a frame. */
    private fun number(p: Picture): Int {
        val y = p.planes[0]; val hi = if (p.format == 0x36) 1 else 0
        val side = p.cropRect.width() / 16
        return (0 until 16).fold(0) { k, i ->
            val at = (p.cropRect.top + side / 2) * y.rowStride + (p.cropRect.left + side * i + side / 2) * y.pixelStride + hi
            k * 2 + if (y.buffer.get(at).toInt() and 0xFF > 126) 1 else 0
        }
    }
    private fun number(b: Bitmap): Int {
        val side = b.width / 16f
        return (0 until 16).fold(0) { k, i -> k * 2 + if (android.graphics.Color.green(b.getPixel((side * (i + 0.5f)).toInt(), (side / 2).toInt())) > 126) 1 else 0 }
    }

    /** The places of the film (one every 1001/24000 s, the first at [offset] µs) in which something else is seen than belongs there. */
    private fun wrong(got: List<Pair<Long, Int>>, of: List<Int>, offset: Long): List<Int> {
        var i = -1
        return of.indices.filter { k ->
            val t = offset + ((k + 0.5) * step).toLong()
            while (i + 1 < got.size && got[i + 1].first <= t) i++
            i < 0 || got[i].second != of[k]
        }
    }

    @Test
    fun every_frame_in_its_place() {
        Assume.assumeTrue(file("old_truth.txt").exists())
        val of = file("old_src.txt").readText().trim().split(' ').map { it.toInt() }
        val bad = ArrayList<String>()
        for (l in file("old_truth.txt").readLines()) {
            val (name, o) = l.split(' ')
            val uri = Uri.fromFile(file(name)); val offset = o.toLong()
            try {
                val info = VideoProbe.probe(ctx, uri)
                var with = ""
                val got = ArrayList<Pair<Long, Int>>()
                val t0 = SystemClock.elapsedRealtime()
                VideoDecoder(ctx, uri).apply { onCodec = { n, _ -> with = n } }.decode(isActive = { true }, want = { true }, onFrame = { us, p -> got += us to number(p); true })
                val ms = SystemClock.elapsedRealtime() - t0
                val off = wrong(got, of, offset)
                // a jump, as the region screen makes it: from a whole frame at the time asked for or before it, the same frames at the same times
                val r = Random(7)
                var jumps = 0
                repeat(10) {
                    val at = (r.nextDouble() * of.size * step).toLong()
                    val some = ArrayList<Pair<Long, Int>>()
                    VideoDecoder(ctx, uri).decode(startUs = at, isActive = { true }, want = { true }, onFrame = { us, p -> some += us to number(p); some.size < 12 })
                    val k = got.indexOfFirst { it.first == some.firstOrNull()?.first }
                    if (k >= 0 && (some[0].first <= at || k == 0) && got.subList(k, minOf(got.size, k + some.size)) == some) jumps++
                }
                // and under a finger
                val reel = FrameReel(ctx, uri, 60, 640)
                val mid = got[got.size / 2].first
                InstrumentationRegistry.getInstrumentation().runOnMainSync { reel.want(mid, mid - 500_000, mid + 500_000) }
                val until = SystemClock.elapsedRealtime() + 15_000
                while (reel.failed == null && reel.shots.size < 12 && SystemClock.elapsedRealtime() < until) Thread.sleep(40)
                Thread.sleep(300)
                val shots = reel.shots.map { it.us to number(it.picture.asAndroidBitmap()) }
                val same = shots.count { it in got }
                reel.close()
                val thumb = FramePreview.grab(ctx, uri, mid)?.let { number(it) }
                say("%-20s %s | %s | %d frames in %d ms | wrong places %d of %d %s | jumps %d of 10 | reel %d of %d%s | grab %s".format(
                    name, if (FilmReader.reads(ctx, uri)) "FFmpeg" else "phone ", info.label + " " + info.codec + " " + with, got.size, ms, off.size, of.size, off.take(6), jumps, same, shots.size, reel.failed?.let { " ($it)" } ?: "", if (thumb == got[got.size / 2].second) "right" else "$thumb"))
                if (off.isNotEmpty() || jumps < 10 || shots.size < 8 || same < shots.size || thumb != got[got.size / 2].second) bad += name
                if (name.endsWith(".mp4") == FilmReader.reads(ctx, uri)) bad += "$name: read by the other"
            } catch (e: Throwable) {
                say("$name: ${e.javaClass.simpleName} ${e.message}"); bad += name
            }
        }
        assertEquals("films with something wrong in them", emptyList<String>(), bad)
    }

    private class Seg(val from: Long, val to: Long, val pixels: Int)

    private fun lines(name: String): List<Seg> {
        val uri = Uri.fromFile(file(name))
        val info = VideoProbe.probe(ctx, uri)
        val s = (ctx.applicationContext as App).settings
        val out = ArrayList<Seg>(); var with = ""; var looked = ""
        // (3.0.63: some of its frames are looked at first, as in the app)
        LetterNets.load { n -> runCatching { ctx.assets.open("nets/$n").use { it.readBytes() } }.getOrNull() }; val eyes = LetterNets.eyes; val check = LetterNets.check
        val t0 = SystemClock.elapsedRealtime()
        VideoScanner(
            ctx, uri, info, listOf(RoiRect.DEFAULT), s.bridgeMs, com.abdulrahman.hardsubocr.core.Processing.RUST,
            onLog = { if ("🎞" in it) with = it; if ("🎨" in it) looked = it }, onProgress = { _, _, _ -> },
            onLine = { a, b, img, _ -> synchronized(out) { out.add(Seg(a, b, img.argb.contentHashCode())) } }, blend = true,
            reader = check?.let { ScreenCheck(it, eyes) }, colours = if (eyes == null || check == null) null else { w, h -> ColourLook(eyes, check, w, h) }
        ).run { true }
        if (eyes != null) say("    $looked")
        say("%-22s %s • %s | %s | %d lines in %d ms".format(name, info.label, info.codec, with, out.size, SystemClock.elapsedRealtime() - t0))
        return out.sortedBy { it.from }
    }

    @Test
    fun the_same_lines_as_from_the_mp4() {
        Assume.assumeTrue(file("old_clip_h264.avi").exists())
        val real = lines("clip_subs.mp4")
        assertTrue("the clip has lines", real.size > 5)
        val bad = ArrayList<String>()
        for ((name, first) in file("old_clips.txt").readLines().map { it.split(' ') }) try {
            val f = file(name)
            // (counted from the picture's own beginning: some files begin with their sound)
            val l = lines(f.name).map { Seg((it.from - first.toLong()).coerceAtLeast(0), it.to - first.toLong(), it.pixels) }
            val far = if (l.size == real.size) l.zip(real).maxOf { (a, b) -> maxOf(Math.abs(a.from - b.from), Math.abs(a.to - b.to)) } else -1L
            val same = if (l.size == real.size) l.zip(real).count { (a, b) -> a.pixels == b.pixels } else 0
            say("%-22s against the MP4: %d lines and %d, times %.2f ms apart at the most, %d pictures the same to the last point".format(f.name, l.size, real.size, far / 1000.0, same))
            if (l.size != real.size) for (k in 0 until maxOf(l.size, real.size)) say("    ${l.getOrNull(k)?.let { "${it.from}–${it.to}" }}    ${real.getOrNull(k)?.let { "${it.from}–${it.to}" }}")
            // the same picture in another file gives the very same; one compressed once more may lose a thin line in it, and what is
            // found is found from the same frame to the same frame
            if (f.name == "old_clip_h264.avi") { if (l.size != real.size || far > 1_000 || same != real.size) bad += f.name }
            else if (l.size < real.size - 1 || l.any { a -> real.none { b -> Math.abs(a.from - b.from) <= 2_000 && Math.abs(a.to - b.to) <= 2_000 } }) bad += f.name
        } catch (e: Throwable) {
            say("$name: ${e.javaClass.simpleName} ${e.message}"); bad += name
        }
        assertEquals("films with other lines", emptyList<String>(), bad)
    }

    /** A film whose still frames were left out by the one who wrote it, against the same film with all of them. */
    @Test
    fun a_picture_that_stays_is_given_again() {
        Assume.assumeTrue(file("old_held.avi").exists())
        val real = lines("clip_held.mp4")
        assertTrue("the clip has lines", real.size > 5)
        val bad = ArrayList<String>()
        for (name in listOf("old_held.avi", "old_held.wmv")) {
            val l = lines(name)
            // (compressed once more, a thin line may be lost; and where the last picture ends, only an AVI says)
            val off = l.filter { a -> real.none { b -> Math.abs(a.from - b.from) <= 2_000 && (Math.abs(a.to - b.to) <= 2_000 || b === real.last() && Math.abs(a.to - b.to) <= 170_000) } }
            say("%-22s against the MP4 with every frame: %d lines and %d, %d of them at other frames".format(name, l.size, real.size, off.size))
            if (l.size != real.size || off.isNotEmpty()) for (k in 0 until maxOf(l.size, real.size)) say("    ${l.getOrNull(k)?.let { "${it.from}–${it.to}" }}    ${real.getOrNull(k)?.let { "${it.from}–${it.to}" }}")
            if (l.size < real.size - 1 || off.isNotEmpty()) bad += name
        }
        assertEquals("films with other lines", emptyList<String>(), bad)
    }

    @Test
    fun old_films_of_other_makers() {
        Assume.assumeTrue(file("old_real.txt").exists())
        val bad = ArrayList<String>()
        for (l in file("old_real.txt").readLines()) {
            val name = l.substringBefore(' '); val said = l.substringAfter(' ')
            val uri = Uri.fromFile(file(name))
            try {
                val info = VideoProbe.probe(ctx, uri)
                var n = 0; var last = Long.MIN_VALUE; var back = 0; var with = ""
                // when a player shows each of its frames
                val player = file("$name.times").takeIf { it.exists() }?.readLines()?.mapNotNull { it.toDoubleOrNull() }?.map { Math.round(it * 1e6) }?.sorted().orEmpty()
                val ours = ArrayList<Long>()
                val t0 = SystemClock.elapsedRealtime()
                VideoDecoder(ctx, uri).apply { onCodec = { c, _ -> with = c } }.decode(isActive = { true }, want = { true }, onFrame = { us, _ -> n++; if (us <= last) back++; last = us; ours += us; true })
                // (ours are more where the film leaves out its still frames)
                var off = 0; var far = 0L
                if (ours.isNotEmpty()) for (us in player) {
                    val k = ours.binarySearch(us).let { if (it >= 0) it else -it - 1 }
                    val d = listOfNotNull(ours.getOrNull(k), ours.getOrNull(k - 1)).minOf { Math.abs(it - us) }
                    if (d > 1_500) off++; far = maxOf(far, d)
                }
                val ms = SystemClock.elapsedRealtime() - t0
                // (some of the samples are the beginning of a longer film)
                val mid = FramePreview.grab(ctx, uri, last / 2)
                say("%-18s %s • %s | %s | %d frames, the last at %.2f s of %.2f, %d ms | %d not after the one before | mpv: %d frames, %d of them elsewhere than ours (%.1f ms at the most) | a picture from its middle: %s | ffprobe: %s".format(
                    name, info.label, info.codec, with, n, last / 1e6, info.durationUs / 1e6, ms, back, player.size, off, far / 1000.0, mid?.let { "${it.width}×${it.height}" }, said))
                if (n == 0 || back > 0 || mid == null) bad += name
            } catch (e: Throwable) {
                say("$name: ${e.javaClass.simpleName} ${e.message} | ffprobe: $said"); bad += name
            }
        }
        assertEquals("films that were not read", emptyList<String>(), bad)
    }
}
