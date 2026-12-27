package com.abdulrahman.hardsubocr.video

import android.content.Context
import android.graphics.Rect
import android.media.Image
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.FilmKind
import com.abdulrahman.hardsubocr.core.FrameRate
import java.io.IOException
import java.nio.ByteBuffer

/**
 * 3.0.58: one decoded frame, whoever decoded it: the phone (an [Image], [Picture.of]) or FFmpeg ([FilmPicture]). What reads
 * the pictures reads the same thing from both: brightness and two colours of half the size, each with its strides.
 */
interface Picture {
    interface Plane { val buffer: ByteBuffer; val rowStride: Int; val pixelStride: Int }

    val format: Int
    /** The part of it that is to be seen. */
    val cropRect: Rect
    val planes: Array<out Plane>

    companion object {
        fun of(image: Image): Picture = object : Picture {
            override val format = image.format
            override val cropRect: Rect = image.cropRect
            override val planes = image.planes.let { p -> Array<Plane>(p.size) { PhonePlane(p[it]) } }
        }
    }

    private class PhonePlane(private val of: Image.Plane) : Plane {
        override val buffer: ByteBuffer get() = of.buffer
        override val rowStride: Int get() = of.rowStride
        override val pixelStride: Int get() = of.pixelStride
    }
}

/** A frame of a film read through FFmpeg, eight bits to a colour: the buffer is filled anew for each. */
class FilmPicture(val width: Int, val height: Int) : Picture {
    private class Part(override val buffer: ByteBuffer, override val rowStride: Int) : Picture.Plane { override val pixelStride: Int get() = 1 }

    val whole: ByteBuffer = ByteBuffer.allocateDirect(Film.room(width, height))
    override val format: Int get() = android.graphics.ImageFormat.YUV_420_888
    override val cropRect = Rect(0, 0, width, height)
    override val planes: Array<out Picture.Plane> = run {
        val half = (width + 1) / 2
        val size = half * ((height + 1) / 2)
        fun part(from: Int, n: Int) = whole.duplicate().apply { position(from); limit(from + n) }.slice()
        arrayOf(Part(part(0, width * height), width), Part(part(width * height, size), half), Part(part(width * height + size, size), half))
    }
}

/** 3.0.58: who reads a film: the phone wherever it can, FFmpeg where it cannot ([FilmKind]). A file is asked once. */
object FilmReader {
    private var last: Pair<Uri, Boolean>? = null

    /** The film at [uri] is read through FFmpeg. */
    fun reads(context: Context, uri: Uri): Boolean {
        synchronized(this) { last?.let { if (it.first == uri) return it.second } }
        val ex = MediaExtractor()
        return try { reads(context, uri, ex) } catch (e: Exception) { false } finally { ex.release() }
    }

    /** The same; when it is the phone that reads it, [ex] (a new one) is open on it after. */
    @Synchronized
    fun reads(context: Context, uri: Uri, ex: MediaExtractor): Boolean {
        val known = last?.takeIf { it.first == uri }?.second
        if (known == true) return true
        if (known == null && Film.usable && foreign(context, uri)) return ours(uri, "صيغة لا يقرؤها أندرويد")
        try {
            ex.setDataSource(context, uri, null)
        } catch (e: Exception) {
            if (known == null && film(context, uri)) return ours(uri, "لا يفتحه أندرويد")
            throw e
        }
        if (known == null) {
            val why = if (Film.usable) runCatching { why(ex) }.getOrNull() else null
            if (why != null && film(context, uri)) return ours(uri, why)
            last = uri to false
        }
        return false
    }

    private fun ours(uri: Uri, why: String): Boolean {
        DiagLog.i("Video", "يُقرأ بـ FFmpeg: $why")
        last = uri to true
        return true
    }

    /** FFmpeg finds a picture in it. */
    private fun film(context: Context, uri: Uri): Boolean = Film.usable && runCatching { open(context, uri).use { it.facts != null } }.getOrDefault(false)

    private fun foreign(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
            val b = ByteBuffer.allocate(FilmKind.HEAD)
            java.io.FileInputStream(fd.fileDescriptor).channel.let { c -> while (b.hasRemaining() && c.read(b, b.position().toLong()) > 0) Unit }
            FilmKind.foreign(b.array().copyOf(b.position()))
        }
    }.getOrNull() == true

    /** Why the phone does not read the film [ex] is open on; null: it does. */
    private fun why(ex: MediaExtractor): String? {
        val track = VideoProbe.findVideoTrack(ex) ?: return "لا يجد فيه أندرويد فيديو"
        val f = ex.getTrackFormat(track)
        val mime = f.getString(MediaFormat.KEY_MIME)!!.lowercase(java.util.Locale.ROOT)
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        if (list.codecInfos.none { c -> !c.isEncoder && c.supportedTypes.any { it.equals(mime, ignoreCase = true) } }) return "لا يوجد مفكك لـ $mime"
        // old ones, and H.264 of ten bits: the phone reads them where one of its decoders says that it can read this very one
        val head = if (mime == "video/avc") f.getByteBuffer("csd-0")?.duplicate()?.let { b -> b.rewind(); ByteArray(b.remaining()).also { b.get(it) } } else null
        val profile = head?.let { FilmKind.profile(it) } ?: 0
        if (mime !in FilmKind.OLD && !FilmKind.beyond(profile)) return null
        val asked = MediaFormat.createVideoFormat(mime, f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT))
        val told = if (f.containsKey(MediaFormat.KEY_PROFILE)) f.getInteger(MediaFormat.KEY_PROFILE) else TOLD[profile]
        if (told != null) asked.setInteger(MediaFormat.KEY_PROFILE, told)
        return if (list.findDecoderForFormat(asked) == null) "لا يوجد مفكك لهذا النوع من $mime" else null
    }

    private val TOLD = mapOf(
        110 to android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10, 122 to android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422,
        244 to android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444, 44 to android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444
    )

    /** The film open for its picture; [IOException] when it is not one, or not one that can be read. */
    fun open(context: Context, uri: Uri): Film =
        context.contentResolver.openFileDescriptor(uri, "r")?.use { Film.open(it.fd, picture = true) } ?: throw IOException("صيغة الملف غير مدعومة")

    private var paced: Pair<Uri, FrameRate.Found?>? = null

    /**
     * The rate the film at [uri] was made at, whatever its encoder left out ([FrameRate.beat]): told by a stretch at its beginning and
     * one well into it. A file is asked once; [on] is the film, open, where its place is of no matter after.
     */
    fun rate(context: Context, uri: Uri, on: Film? = null): FrameRate.Found? {
        synchronized(this) { paced?.let { if (it.first == uri) return it.second } }
        fun told(film: Film): FrameRate.Found? {
            val us = film.lengthMs * 1000
            return FrameRate.beat(listOfNotNull(film.times(0, 200, 1_500), if (us > 60_000_000) film.times(us * 2 / 5, 200, 1_500) else null), film.facts?.fps ?: 0.0)
        }
        val r = runCatching { if (on != null) told(on) else open(context, uri).use { told(it) } }.getOrNull()
        synchronized(this) { paced = uri to r }
        return r
    }

    /** On how many threads its frames are decoded. */
    val threads: Int get() = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
}
