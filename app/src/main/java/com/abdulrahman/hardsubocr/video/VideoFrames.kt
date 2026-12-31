package com.abdulrahman.hardsubocr.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.FilmKind
import com.abdulrahman.hardsubocr.core.FrameRate
import com.abdulrahman.hardsubocr.core.Mp4Clock
import com.abdulrahman.hardsubocr.data.RoiRect
import java.io.IOException

class VideoInfo(
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val rotation: Int,
    /** What the engine counts by: the file's own figure where its frames bear it out, else what they show ([FrameRate]). */
    val frameRate: Float,
    val mime: String,
    /** 3.0.56: what its frames show: how many a second, and whether they come evenly. Null: they were not to be read. */
    val rate: FrameRate.Found? = null,
    /** In bytes; 0: not known. */
    val size: Long = 0,
    /** Ten bits to a colour; and the wide range of light it is made for, if it is («HDR10», «HLG», «Dolby Vision»). */
    val deep: Boolean = false,
    val light: String? = null,
    /** 3.0.58: what its codec is called, where the phone has no name for it: one read through FFmpeg ([FilmReader]). */
    private val called: String? = null
) {
    val frameUs: Long get() = if (frameRate > 1f) (1_000_000f / frameRate).toLong() else 41_708L

    /** As it is seen: a film held upright is taller than it is wide, however its file has it. */
    val shape: String get() = if (rotation % 180 == 0) "$width×$height" else "$height×$width"

    /** «25 fps»; «≈24.8 fps» of one whose frames do not come evenly. */
    val fps: String get() = when {
        rate != null -> (if (rate.steady) "" else "≈") + FrameRate.text(rate.fps, rate.steady) + " fps"
        frameRate > 0 -> FrameRate.text(frameRate.toDouble()) + " fps"
        else -> ""
    }

    /** How it is written, by the name people know it by. */
    val codec: String get() = (called ?: when (mime) {
        "video/avc" -> "H.264"; "video/hevc" -> "H.265"; "video/av01" -> "AV1"; "video/x-vnd.on2.vp9" -> "VP9"; "video/x-vnd.on2.vp8" -> "VP8"
        "video/mp4v-es" -> "MPEG-4"; "video/mpeg2" -> "MPEG-2"; "video/3gpp" -> "H.263"; "video/dolby-vision" -> "Dolby Vision"; "video/wvc1", "video/x-ms-wmv" -> "VC-1"
        else -> mime.substringAfter('/').removePrefix("x-").uppercase(java.util.Locale.ROOT)
    }) + if (deep) " 10-bit" else ""

    val label: String
        get() = listOf(shape, fps, if (durationUs > 0) com.abdulrahman.hardsubocr.core.Timestamps.srt(durationUs / 1000).substringBefore(',') else "").filter { it.isNotEmpty() }.joinToString(" • ")
}

object VideoProbe {

    fun findVideoTrack(ex: MediaExtractor): Int? {
        for (i in 0 until ex.trackCount) {
            val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("video/")) return i
        }
        return null
    }

    fun frameRate(f: MediaFormat): Float {
        if (!f.containsKey(MediaFormat.KEY_FRAME_RATE)) return 0f
        return try {
            f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
        } catch (e: Exception) {
            try {
                f.getFloat(MediaFormat.KEY_FRAME_RATE)
            } catch (e2: Exception) {
                0f
            }
        }
    }

    fun probe(context: Context, uri: Uri): VideoInfo {
        val ex = MediaExtractor()
        try {
            if (FilmReader.reads(context, uri, ex)) return byFilm(context, uri)
            val idx = findVideoTrack(ex) ?: throw IOException("لا يوجد مسار فيديو في هذا الملف")
            val f = ex.getTrackFormat(idx)
            var dur = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
            if (dur <= 0) dur = retrieverDurationUs(context, uri)
            val rot = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
            val said = frameRate(f)
            val shown = runCatching { ex.selectTrack(idx); FrameRate.of(stretches(ex, dur)) }.getOrNull()
            val by = FrameRate.countBy(said.toDouble(), shown).toFloat()
            if (by != said) DiagLog.i("Video", "معدل الإطارات: يقول الملف $said، وأوقات إطاراته تدل على $by")
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            return VideoInfo(
                dur, f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT), rot, by, mime,
                shown, com.abdulrahman.hardsubocr.data.Saf.size(context, uri).coerceAtLeast(0), deep(f, mime), light(f, mime)
            )
        } finally {
            ex.release()
        }
    }

    /**
     * 3.0.58: the same of a film the phone does not read. What its frames show goes before what its file says: many round it. A film
     * whose still frames were left out has the rate it was made at: that is how its frames are given ([VideoDecoder]).
     */
    private fun byFilm(context: Context, uri: Uri): VideoInfo = FilmReader.open(context, uri).use { film ->
        val f = film.facts ?: throw IOException("لا يوجد مسار فيديو في هذا الملف")
        val dur = film.lengthMs * 1000
        val shown = FilmReader.rate(context, uri, film)
        val by = if (shown != null && shown.steady) shown.fps else FrameRate.countBy(f.fps, shown)
        VideoInfo(
            dur, f.width, f.height, f.rotation, by.toFloat(), "ffmpeg/${f.codec}", shown, com.abdulrahman.hardsubocr.data.Saf.size(context, uri).coerceAtLeast(0),
            f.bits > 8, when (f.transfer) { 16 -> "HDR10"; 18 -> "HLG"; else -> null }, FilmKind.name(f.codec, f.letters)
        )
    }

    /**
     * The times of the video's frames, as the file has them: a stretch at its beginning, and one well into it (a film may begin
     * with a title of another making). Nothing is decoded. A file that is slow to read is not waited for.
     */
    private fun stretches(ex: MediaExtractor, durationUs: Long): List<LongArray> {
        val until = android.os.SystemClock.elapsedRealtime() + 1_500
        fun from(us: Long, n: Int): LongArray {
            ex.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val t = LongArray(n)
            var k = 0
            while (k < n) {
                val at = ex.sampleTime
                if (at < 0) break
                t[k++] = at
                if (!ex.advance() || android.os.SystemClock.elapsedRealtime() > until) break
            }
            return t.copyOf(k)
        }
        val first = from(0, 160)
        return if (durationUs > 60_000_000) listOf(first, from(durationUs * 2 / 5, 96)) else listOf(first)
    }

    private fun MediaFormat.int(key: String): Int = if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(-1) else -1

    private fun deep(f: MediaFormat, mime: String): Boolean {
        val p = f.int(MediaFormat.KEY_PROFILE)
        return when (mime) {
            "video/hevc" -> p == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 || p >= 0x1000
            "video/avc" -> p == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10
            "video/x-vnd.on2.vp9" -> p in intArrayOf(4, 8, 0x1000, 0x2000, 0x4000, 0x8000)
            "video/av01" -> p == 2 || p >= 0x1000
            else -> false
        }
    }

    private fun light(f: MediaFormat, mime: String): String? = when {
        mime == "video/dolby-vision" -> null // (its codec's name says it)
        f.int(MediaFormat.KEY_COLOR_TRANSFER) == MediaFormat.COLOR_TRANSFER_ST2084 -> "HDR10"
        f.int(MediaFormat.KEY_COLOR_TRANSFER) == MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
        else -> null
    }

    private fun retrieverDurationUs(context: Context, uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { r.release() }
        }
    }
}

/** YUV_420_888 (and 10-bit P010) access helpers. */
object Yuv {
    private const val FORMAT_P010 = 0x36 // ImageFormat.YCBCR_P010 (API 33)

    private fun hiByte(image: Picture): Int = if (image.format == FORMAT_P010) 1 else 0

    /** ROI in pixel coordinates inside the visible (crop) area of the decoded frame. */
    fun roiPixels(image: Picture, roi: RoiRect): Rect {
        val c = image.cropRect
        val cw = c.width()
        val ch = c.height()
        val r = roi.normalized()
        var l = c.left + (r.left * cw).toInt()
        var t = c.top + (r.top * ch).toInt()
        var rr = c.left + (r.right * cw).toInt()
        var b = c.top + (r.bottom * ch).toInt()
        l = l.coerceIn(c.left, c.right - 2); rr = rr.coerceIn(l + 2, c.right)
        t = t.coerceIn(c.top, c.bottom - 2); b = b.coerceIn(t + 2, c.bottom)
        // even origin keeps chroma aligned
        if (l % 2 == 1) l -= 1
        if (t % 2 == 1) t -= 1
        return Rect(l, t, rr, b)
    }

    /** Colour crop of [r] (BT.601) every [step] pixels. */
    fun toBitmap(image: Picture, r: Rect, step: Int = 1): Bitmap {
        val w = maxOf(1, r.width() / step)
        val h = maxOf(1, r.height() / step)
        return Bitmap.createBitmap(toArgb(image, r, step), w, h, Bitmap.Config.ARGB_8888)
    }

    /** Same as [toBitmap] but as an ARGB array (kept in memory for multi-frame composites). */
    fun toArgb(image: Picture, r: Rect, step: Int = 1): IntArray {
        val w = maxOf(1, r.width() / step)
        val h = maxOf(1, r.height() / step)
        val px = IntArray(w * h)
        val yP = image.planes[0]
        val uP = image.planes[1]
        val vP = image.planes[2]
        val yb = yP.buffer
        val ub = uP.buffer
        val vb = vP.buffer
        val yrs = yP.rowStride
        val yps = yP.pixelStride
        val urs = uP.rowStride
        val ups = uP.pixelStride
        val vrs = vP.rowStride
        val vps = vP.pixelStride
        val hi = hiByte(image)
        for (j in 0 until h) {
            val sy = r.top + j * step
            val yRow = sy * yrs
            val cy = sy shr 1
            val uRow = cy * urs
            val vRow = cy * vrs
            val o = j * w
            for (i in 0 until w) {
                val sx = r.left + i * step
                val y = (yb.get(yRow + sx * yps + hi).toInt() and 0xFF) - 16
                val cx = sx shr 1
                val u = (ub.get(uRow + cx * ups + hi).toInt() and 0xFF) - 128
                val v = (vb.get(vRow + cx * vps + hi).toInt() and 0xFF) - 128
                val c = (if (y < 0) 0 else y) * 1192
                var rr = (c + 1634 * v) shr 10
                var gg = (c - 833 * v - 400 * u) shr 10
                var bb = (c + 2066 * u) shr 10
                if (rr < 0) rr = 0 else if (rr > 255) rr = 255
                if (gg < 0) gg = 0 else if (gg > 255) gg = 255
                if (bb < 0) bb = 0 else if (bb > 255) bb = 255
                px[o + i] = -0x1000000 or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return px
    }

    fun previewBitmap(image: Picture, maxWidth: Int = 1280): Bitmap {
        val c = image.cropRect
        val step = maxOf(1, (c.width() + maxWidth - 1) / maxWidth)
        val r = Rect(c.left - (c.left % 2), c.top - (c.top % 2), c.right, c.bottom)
        return toBitmap(image, r, step)
    }
}

/** 3.0.51: how much later than players this phone's reader is with a video ([Mp4Clock]); a file is asked once. */
object VideoClock {
    private var last: Pair<Uri, Mp4Clock.First?>? = null

    /** [givenUs]: the time the reader gives for the video's first picture. */
    fun lateUs(context: Context, uri: Uri, givenUs: Long): Long = Mp4Clock.late(first(context, uri), givenUs)

    /** Where a video begins whose first picture comes only at [pictureUs]: with its sound, when that is earlier. */
    fun beginsUs(context: Context, uri: Uri, pictureUs: Long): Long {
        // (a film read through FFmpeg has the player's own times already)
        if (FilmReader.reads(context, uri)) return 0
        var first = pictureUs
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            for (i in 0 until ex.trackCount) {
                if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") != true) continue
                ex.selectTrack(i)
                val t = ex.sampleTime     // -1: nothing in it
                if (t != -1L) first = minOf(first, maxOf(0L, t))
                ex.unselectTrack(i)
            }
        } catch (e: Exception) {
            // its sound cannot be read: the picture's own beginning is all there is to go by
        } finally {
            ex.release()
        }
        return first
    }

    @Synchronized
    private fun first(context: Context, uri: Uri): Mp4Clock.First? {
        last?.let { if (it.first == uri) return it.second }
        val f = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                val ch = java.io.FileInputStream(fd.fileDescriptor).channel
                Mp4Clock.first(ch.size()) { at, n ->
                    val b = java.nio.ByteBuffer.allocate(n)
                    while (b.hasRemaining() && ch.read(b, at + b.position()) > 0) Unit
                    b.array().copyOf(b.position())
                }
            }
        }.getOrNull()
        last = uri to f
        return f
    }
}

/**
 * Sequential hardware decoding with MediaCodec. Unlike MediaMetadataRetriever (one seek per
 * frame) every frame is decoded exactly once, so a full episode is analysed frame by frame.
 *
 * 3.0.58: a film the phone has no reader or no decoder for ([FilmReader]) is read through FFmpeg, on the processor; what comes
 * out is the same: a frame's picture and the time it is shown at.
 */
class VideoDecoder(private val context: Context, private val uri: Uri) {

    /** Told which decoder is used (e.g. c2.qti.avc.decoder = Qualcomm hardware). */
    var onCodec: ((name: String, software: Boolean) -> Unit)? = null

    /** Told when the phone's reader gives the video's times later than players show them, by how much (µs): it is taken off here. */
    var onLate: ((Long) -> Unit)? = null

    private fun createCodec(mime: String, format: MediaFormat, software: Boolean): MediaCodec {
        if (!software) return MediaCodec.createDecoderByType(mime)
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val info = list.codecInfos.firstOrNull { ci ->
            !ci.isEncoder && ci.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                (ci.name.startsWith("c2.android.") || ci.name.startsWith("OMX.google."))
        } ?: return MediaCodec.createDecoderByType(mime)
        return MediaCodec.createByCodecName(info.name)
    }

    /**
     * @param want  return true for presentation times whose pixels are needed
     * @param onFrame called with the decoded image; return false to stop early
     * @return last presentation time seen (µs) or -1
     */
    fun decode(
        startUs: Long = 0,
        isActive: () -> Boolean,
        want: (Long) -> Boolean,
        onFrame: (Long, Picture) -> Boolean
    ): Long {
        if (FilmReader.reads(context, uri)) return decodeFilm(startUs, NONE, isActive, want, onFrame)
        var lastErr: Exception? = null
        // the last frame given: a decoder that takes over from one that stopped goes on after it, and gives none twice
        var given = NONE
        val give = { pts: Long, image: Picture -> given = pts + 1_000; onFrame(pts, image) }
        for (software in listOf(false, true)) {
            try {
                return decodeOnce(startUs, given, software, isActive, want, give)
            } catch (e: MediaCodec.CodecException) {
                lastErr = e
            } catch (e: IllegalStateException) {
                lastErr = e
            } catch (e: IllegalArgumentException) {
                lastErr = e
            }
        }
        // neither of the phone's decoders gets through it
        if (Film.usable && isActive()) try {
            DiagLog.w("Video", "يُكمل بـ FFmpeg بعد توقف مفكك الجهاز: ${lastErr?.message}")
            return decodeFilm(startUs, given, isActive, want, give)
        } catch (e: IOException) {
            DiagLog.w("Video", "FFmpeg: ${e.message}")
        }
        throw IOException("تعذر فك ترميز الفيديو: ${lastErr?.message}", lastErr)
    }

    /**
     * 3.0.63: some of the film's whole frames, until [untilUs]: the one at each [everyUs] or right before it, once each. Every one is
     * decoded by itself, so a film is looked at in the time a small part of it takes. How many there were.
     */
    fun glance(everyUs: Long, untilUs: Long, isActive: () -> Boolean, onFrame: (Long, Picture) -> Unit): Int {
        if (FilmReader.reads(context, uri)) return FilmReader.open(context, uri).use { film ->
            if (film.facts == null || !film.video(FilmReader.threads)) return 0
            val picture = FilmPicture(film.width, film.height); var last = NONE; var n = 0; var at = 0L
            while (at < untilUs && isActive()) {
                if (film.go(at) == null) break
                var pts = film.next(); while (pts == Film.WAIT && isActive()) pts = film.next()
                at += everyUs
                if (pts == Film.END || pts == Film.WAIT) break
                if (pts <= last) continue
                last = pts
                if (film.take(picture.whole, picture.width, picture.height)) { onFrame(pts, picture); n++ }
            }
            n
        }
        val ex = MediaExtractor(); var codec: MediaCodec? = null; var n = 0
        try {
            ex.setDataSource(context, uri, null)
            val track = VideoProbe.findVideoTrack(ex) ?: return 0; ex.selectTrack(track)
            val format = ex.getTrackFormat(track); val mime = format.getString(MediaFormat.KEY_MIME) ?: return 0
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val late = VideoClock.lateUs(context, uri, ex.sampleTime)
            val c = MediaCodec.createDecoderByType(mime); codec = c
            c.configure(format, null, null, 0); c.start()
            val info = MediaCodec.BufferInfo(); var last = NONE; var begun = false; var warm = false; var at = 0L
            while (at < untilUs && isActive()) {
                ex.seekTo(at + late, MediaExtractor.SEEK_TO_PREVIOUS_SYNC); val key = ex.sampleTime; at += everyUs
                if (key < 0 || key <= last) continue
                last = key
                if (begun) {
                    c.flush()
                    // emptied before anything came out of it, a decoder may have lost what the file says of the video at its head
                    if (!warm) for (k in 0..2) format.getByteBuffer("csd-$k")?.let { said ->
                        val i = c.dequeueInputBuffer(200_000)
                        if (i >= 0) { val b = said.duplicate().apply { rewind() }; val size = b.remaining(); c.getInputBuffer(i)!!.put(b); c.queueInputBuffer(i, 0, size, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG) }
                    }
                }
                // the key frame, and as many after it as the decoder asks for before it gives it
                var fed = false; var idle = 0; var got = false
                while (!got && isActive()) {
                    if (!fed) {
                        val i = c.dequeueInputBuffer(2_000)
                        if (i >= 0) {
                            begun = true; val size = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                            if (size < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                            else { c.queueInputBuffer(i, 0, size, ex.sampleTime, 0); ex.advance() }
                        }
                    }
                    val o = c.dequeueOutputBuffer(info, 2_000)
                    if (o < 0) { if (o != MediaCodec.INFO_TRY_AGAIN_LATER) warm = true else if (++idle > 1500) throw IOException("مفكك الفيديو توقف عن الاستجابة"); continue }
                    idle = 0; warm = true
                    if (info.presentationTimeUs >= key && info.size > 0) {
                        c.getOutputImage(o)?.let { img -> try { onFrame(info.presentationTimeUs - late, Picture.of(img)); n++ } finally { img.close() } }
                        got = true
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) got = true
                    c.releaseOutputBuffer(o, false)
                }
            }
            return n
        } finally {
            codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
            ex.release()
        }
    }

    /**
     * The film's frames through FFmpeg, those shown after [after]. A picture that stays longer than one of the film's steps is given
     * again at each of them, as it is seen and as another file of the same film has it: an encoder that leaves out the frames that are
     * as good as the one before (WMV, RealVideo, «the same again» of an AVI) leaves a line that stands on a still picture two or three
     * frames to be found by.
     */
    private fun decodeFilm(startUs: Long, after: Long, isActive: () -> Boolean, want: (Long) -> Boolean, onFrame: (Long, Picture) -> Boolean): Long =
        FilmReader.open(context, uri).use { film ->
            val facts = film.facts ?: throw IOException("لا يوجد مسار فيديو")
            val name = FilmKind.name(facts.codec, facts.letters)
            if (!film.video(FilmReader.threads)) throw IOException("تعذر فك ترميز الفيديو: $name")
            runCatching { onCodec?.invoke("FFmpeg ($name)", true) }
            val from = maxOf(startUs, after)
            if (from > 0 && film.go(from) == null) throw IOException("تعذر الانتقال داخل الفيديو")
            val picture = FilmPicture(film.width, film.height)
            val step = FilmReader.rate(context, uri)?.us ?: 0.0
            var lastPts = -1L
            // the time of the last frame that came, and of the one whose picture is in [picture]
            var came = NONE
            var held = NONE
            /** One frame given at [pts]; false: no more is wanted. */
            fun give(pts: Long, before: Boolean): Boolean {
                var more = true
                if (pts > after && pts >= -1_000 && want(pts)) {
                    val of = if (before) came else pts
                    if (held != of && !film.take(picture.whole, picture.width, picture.height, before)) throw IOException("تعذر فك ترميز الفيديو: $name")
                    held = of
                    more = onFrame(pts, picture)
                }
                if (pts > lastPts) lastPts = pts
                return more
            }
            var goes = true
            while (goes && isActive()) {
                val pts = film.next()
                if (pts == Film.WAIT) continue
                val over = pts == Film.END
                if (step > 0 && came != NONE) {
                    // (after the last one, to where the picture ends, if the file says so: a frame or three more there are only the way its encoder ends)
                    val until = minOf(came + STANDS, if (!over) pts else if (facts.ends > came + 4.5 * step) facts.ends else came)
                    var k = 1
                    while (goes && isActive()) {
                        val at = came + Math.round(k++ * step)
                        if (at >= until - step / 2) break
                        goes = give(at, before = true)
                    }
                }
                if (over || !goes) break
                goes = give(pts, before = false)
                came = pts
            }
            lastPts
        }

    private companion object {
        const val NONE = Long.MIN_VALUE
        /** So long is a picture that stays given again, at the most. */
        const val STANDS = 120_000_000L
    }

    private fun decodeOnce(
        startUs: Long,
        after: Long,
        software: Boolean,
        isActive: () -> Boolean,
        want: (Long) -> Boolean,
        onFrame: (Long, Picture) -> Boolean
    ): Long {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        var lastPts = -1L
        try {
            ex.setDataSource(context, uri, null)
            val track = VideoProbe.findVideoTrack(ex) ?: throw IOException("لا يوجد مسار فيديو")
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw IOException("نوع فيديو غير معروف")
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val late = VideoClock.lateUs(context, uri, ex.sampleTime)
            if (late != 0L) runCatching { onLate?.invoke(late) }
            if (startUs > 0) ex.seekTo(startUs + late, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = createCodec(mime, format, software)
            codec = c
            runCatching { onCodec?.invoke(c.name, software) }
            c.configure(format, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var stop = false
            var idle = 0
            while (!outputDone && !stop) {
                if (!isActive()) break
                if (idle > 3000) throw IOException("مفكك الفيديو توقف عن الاستجابة")
                if (!inputDone) {
                    var guard = 0
                    while (guard++ < 8) {
                        val inIdx = c.dequeueInputBuffer(if (guard == 1) 5_000L else 0L)
                        if (inIdx < 0) break
                        val buf = c.getInputBuffer(inIdx) ?: break
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                            break
                        } else {
                            c.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                var drained = 0
                while (drained++ < 8) {
                    val outIdx = c.dequeueOutputBuffer(info, 5_000L)
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        idle++; break
                    }
                    if (outIdx < 0) continue // format / buffers changed
                    idle = 0
                    val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    val pts = info.presentationTimeUs - late
                    if (info.size > 0 || !eos) {
                        // a picture before the video's beginning is decoded for those after it, and never shown
                        if (pts >= -1_000 && pts > after && want(pts)) {
                            val image = c.getOutputImage(outIdx)
                            if (image != null) {
                                try {
                                    if (!onFrame(pts, Picture.of(image))) stop = true
                                } finally {
                                    image.close()
                                }
                            }
                        }
                        if (pts > lastPts) lastPts = pts
                    }
                    c.releaseOutputBuffer(outIdx, false)
                    if (eos) {
                        outputDone = true; break
                    }
                    if (stop) break
                }
            }
            return lastPts
        } finally {
            codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
            ex.release()
        }
    }
}

object FramePreview {
    /**
     * A small picture for the timeline strip of the region screen: the key frame at or just before
     * [timeUs] (one frame decoded, so it is quick), <= [maxWidth] px wide, in the same orientation as
     * the preview. Display only: nothing of the extraction uses it.
     */
    fun thumb(context: Context, uri: Uri, timeUs: Long, maxWidth: Int = 240): Bitmap? {
        var bmp: Bitmap? = null
        VideoDecoder(context, uri).decode(
            startUs = timeUs,
            isActive = { true },
            want = { true },
            onFrame = { _, img -> bmp = Yuv.previewBitmap(img, maxWidth); false }
        )
        return bmp
    }

    /** First frame at or after [timeUs], down-scaled to <= 1280 px wide. */
    fun grab(context: Context, uri: Uri, timeUs: Long): Bitmap? {
        var bmp: Bitmap? = null
        VideoDecoder(context, uri).decode(
            startUs = timeUs,
            isActive = { true },
            want = { pts -> pts >= timeUs - 1_000 },
            onFrame = { _, img -> bmp = Yuv.previewBitmap(img); false }
        )
        return bmp
    }
}
