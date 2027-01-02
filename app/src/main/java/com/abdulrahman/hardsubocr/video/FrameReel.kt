package com.abdulrahman.hardsubocr.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.Surface
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.Reel
import com.abdulrahman.hardsubocr.ui.NearFrames
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * 3.0.55: the frames around a moment of a video, every one of them, small and in memory: what a finger passes over frame by
 * frame on the region screen's time strip, forward and back, with nothing to wait for. And the strip's own pictures.
 *
 * One hardware decoder, kept open on the file, drawing into a texture; the graphics chip makes each frame small (every pixel
 * of it counted, not one in five picked) and only the small picture is read back: the frame's own size costs the processor
 * nothing. Everything here runs on a thread of its own. A frame is decoded once: the reel goes on from where it stands, and
 * only a place behind it needs a way back to the key frame before ([Reel] says what is still to be decoded).
 *
 * Display only. Its times are the app's ([VideoClock]): the frame shown at a time is the one players show at it, and the one
 * the extraction reads at it.
 */
@Stable
class FrameReel(
    private val ctx: Context, private val uri: Uri, override val most: Int, private val wide: Int,
    /** How many points a frame may have, where that says how large it is kept: a film of any shape takes as much memory (0: [wide] says). */
    private val area: Int = 0
) : NearFrames {

    /** Counts the frames that came in: what draws them reads it. */
    var version by mutableIntStateOf(0); private set
    /** This device cannot do it (no decoder to spare, say), and why: the player alone shows the frames then. */
    override var failed by mutableStateOf<String?>(null); private set
    /** Frames decoded so far, and the time that took (ns): for the measurements. */
    @Volatile var decoded = 0; private set
    @Volatile var busy = 0L; private set

    private val source = Source()
    private val reel = Reel(source, most) { version++ }
    val size: Int get() { version; return reel.shots.size }

    /** The frame shown at [us], if it is here. */
    override fun at(us: Long): Reel.Shot<ImageBitmap>? { version; return reel.at(us) }
    /** The frame shown at [us], or the one nearest to it that is here, at most [within] away. */
    override fun nearest(us: Long, within: Long): Reel.Shot<ImageBitmap>? { version; return reel.nearest(us, within) }
    /** The frame after the one shown at [us], or the one before it, when nothing is missing between the two. */
    override fun beside(us: Long, forward: Boolean): Reel.Shot<ImageBitmap>? = reel.beside(us, forward)
    /** All the frames here, in order. */
    override val shots: List<Reel.Shot<ImageBitmap>> get() { version; return reel.shots }

    // ------------------------------------------------------------------ what is asked for (from the screen's thread)

    private val thread = HandlerThread("reel", Process.THREAD_PRIORITY_DEFAULT).apply { start() }
    private val hand = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    @Volatile private var wish: Reel.Wish? = null
    @Volatile private var fails = 0

    /** The frames from [from] to [to] are wanted, those from [at] on first. Asked again, only what is missing is decoded. */
    override fun want(at: Long, from: Long, to: Long) {
        if (closed || failed != null) return
        val w = Reel.Wish(at, from.coerceAtLeast(0), to)
        if (wish?.covers(w) == true) return
        wish = w
        hand.post { serve() }
    }

    /** Nothing more is wanted for now; what is here stays. */
    override fun rest() { wish = null }

    /**
     * A small picture for each of [times] (the key frame before it), [high] pixels high, given to [got] on the screen's thread
     * as it comes, and then [done]. A wish for frames goes before the next of them. One that did not come (the decoder was
     * taken away meanwhile, say) is asked for once more, after the others.
     */
    fun strip(times: LongArray, high: Int, got: (Int, Bitmap) -> Unit, done: () -> Unit = {}) {
        val since = turn
        val left = ArrayDeque(times.indices.toList())
        val lost = ArrayList<Int>()
        var again = false
        fun one() {
            if (closed || since != turn) return
            if (left.isEmpty() && !again) { again = true; left += lost }
            val k = left.removeFirstOrNull()
            if (k == null || fails >= 2) { main.post(done); return }
            hand.post {
                if (since != turn) return@post
                serve()
                val b = guarded { source.keyFrame(times[k], high) }
                if (b != null) main.post { if (!closed) got(k, b) } else if (!again) lost += k
                one()
            }
        }
        one()
    }
    /** Counts the times it was let go: what was being fetched for the time before is not fetched on. */
    @Volatile private var turn = 0

    /** The decoder is let go, and the frames with it; what is asked for later opens it again, one that could not be had too. */
    override fun pause() {
        wish = null; turn++
        if (closed) return
        failed = null
        hand.post { fails = 0; source.letGo(); reel.clear() }
    }

    fun close() {
        if (closed) return
        closed = true
        wish = null
        hand.post { source.letGo(); reel.clear(); thread.quitSafely() }
    }

    // ------------------------------------------------------------------ the work (on the reel's thread)

    private fun serve() { guarded { reel.serve { if (closed) null else wish } } }

    private fun <T : Any> guarded(run: () -> T): T? {
        if (closed || fails >= 2) return null
        val t = System.nanoTime()
        try {
            return run().also { fails = 0 }
        } catch (e: Throwable) {
            if (e !is Exception && e !is OutOfMemoryError) throw e
            source.letGo()
            if (e is OutOfMemoryError) reel.clear()
            // let go of in the middle of a picture: nothing is wrong
            if (closed) return null
            DiagLog.w("Video", "إطارات منطقة الترجمة: ${e.message ?: e.javaClass.simpleName}")
            // a decoder the system took away is opened again; one that cannot be had is not asked for on and on
            if (++fails >= 2) main.post { failed = e.message ?: e.javaClass.simpleName }
            else if (wish != null) hand.post { serve() }
            return null
        } finally {
            busy += System.nanoTime() - t
        }
    }

    /** What gives the frames; opened when it is first asked for something. */
    private interface Frames : Reel.Source<ImageBitmap> {
        /** The key frame shown at [us], or before it, [high] pixels high. */
        fun keyFrame(us: Long, high: Int): Bitmap
        fun letGo()
    }

    /** The phone's decoder; for a film the phone does not read, FFmpeg's ([FilmReader]). */
    private inner class Source : Frames {
        private val of: Frames by lazy { if (FilmReader.reads(ctx, uri)) FilmFrames() else Decoder() }
        private var asked = false
        private fun frames(): Frames { asked = true; return of }
        override fun jump(us: Long) = frames().jump(us)
        override fun next(go: () -> Boolean) = frames().next(go)
        override fun take() = frames().take()
        override fun pass() = frames().pass()
        override fun keyFrame(us: Long, high: Int) = frames().keyFrame(us, high)
        override fun letGo() { if (asked) of.letGo() }
    }

    /** How wide a frame [w] by [h] is kept: at most [wide], and no larger than [area] says. */
    private fun across(w: Int, h: Int) = if (area > 0) Math.sqrt(area.toDouble() * w / h.coerceAtLeast(1)).toInt().coerceIn(288, wide) else wide

    /**
     * 3.0.58: the frames of a film the phone does not read (AVI, WMV…), decoded by FFmpeg on the processor and made small there.
     * Films of that age are small: one of their frames is a few milliseconds' work.
     */
    private inner class FilmFrames : Frames {
        private var film: Film? = null
        private var w = 0
        private var h = 0
        private var bytes: ByteBuffer = ByteBuffer.allocateDirect(0)

        private fun open(): Film = film ?: FilmReader.open(ctx, uri).also {
            film = it
            // (the strip of the region screen and the reel are at work beside the player: half of the processor is enough)
            if (!it.video((FilmReader.threads + 1) / 2)) throw IOException("no decoder for it")
            w = minOf(across(it.width, it.height), it.width).coerceAtLeast(16) and -2
            h = (w.toLong() * it.height / it.width).toInt().coerceAtLeast(16) and -2
        }

        override fun letGo() { film?.close(); film = null; reel.stopped() }

        override fun jump(us: Long): Boolean = open().go(us.coerceAtLeast(0)) ?: throw IOException("it cannot be gone to a place in it")

        override fun next(go: () -> Boolean): Long {
            val f = open()
            while (true) {
                if (!go()) return Reel.STOP
                val us = f.next()
                if (us == Film.END) return Reel.OVER
                if (us == Film.WAIT || us < -1_000) continue
                decoded++
                return us.coerceAtLeast(0)
            }
        }

        private fun picture(dw: Int, dh: Int): Bitmap {
            val need = dw * dh * 2
            if (bytes.capacity() < need) bytes = ByteBuffer.allocateDirect(need).order(ByteOrder.nativeOrder())
            if (!open().small(bytes, dw, dh)) throw IOException("no picture from the decoder")
            bytes.clear().limit(need)
            return Bitmap.createBitmap(dw, dh, Bitmap.Config.RGB_565).apply { copyPixelsFromBuffer(bytes) }
        }
        override fun take(): ImageBitmap = picture(w, h).asImageBitmap()
        override fun pass() = Unit

        override fun keyFrame(us: Long, high: Int): Bitmap {
            reel.stopped()
            jump(us)
            if (next { !closed } < 0) throw IOException("no frame there")
            val dh = minOf(high, h) and -2
            return picture((dh.toLong() * w / h).toInt().coerceAtLeast(2) and -2, dh)
        }
    }

    /** The phone's decoder on the file, drawing into [ReelGlass]. */
    private inner class Decoder : Frames {
        private var ex: MediaExtractor? = null
        private var codec: MediaCodec? = null
        private var glass: ReelGlass? = null
        private var format: MediaFormat? = null
        private val info = MediaCodec.BufferInfo()
        /** The phone's reader gives the video's times this much later than players do (see [VideoClock]). */
        private var late = 0L
        private var firstAt = 0L
        /** The key frame gone to: frames shown before it belong to the part before, and do not come out whole. */
        private var syncAt = Long.MIN_VALUE
        /** Something has gone into the decoder since it began; something has come out of it; the file's end has gone in; and come out. */
        private var begun = false
        private var warm = false
        private var fed = false
        private var over = false
        private var slot = -1

        private fun open() {
            if (codec != null) return
            val e = MediaExtractor().also { ex = it }
            e.setDataSource(ctx, uri, null)
            val track = VideoProbe.findVideoTrack(e) ?: throw IOException("no video in it")
            e.selectTrack(track)
            val f = e.getTrackFormat(track).also { format = it }
            val mime = f.getString(MediaFormat.KEY_MIME) ?: throw IOException("a video of no kind")
            late = VideoClock.lateUs(ctx, uri, e.sampleTime)
            firstAt = e.sampleTime - late
            val turned = if (f.containsKey(MediaFormat.KEY_ROTATION)) f.getInteger(MediaFormat.KEY_ROTATION) else 0
            var w = f.getInteger(MediaFormat.KEY_WIDTH)
            var h = f.getInteger(MediaFormat.KEY_HEIGHT)
            if (turned % 180 != 0) { val t = w; w = h; h = t }
            val g = ReelGlass(w, h, across(w, h), if (f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) f.getInteger(MediaFormat.KEY_COLOR_TRANSFER) else 0).also { glass = it }
            // colours the file says nothing of are read as the player reads them, by the picture's size (Android takes any film of
            // 3840 lines across for one of wide colours: the frame under the finger was redder than the player's)
            if (!f.containsKey(MediaFormat.KEY_COLOR_STANDARD) && !f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                f.setInteger(MediaFormat.KEY_COLOR_STANDARD, if (w >= 1280 || h > 576) MediaFormat.COLOR_STANDARD_BT709 else MediaFormat.COLOR_STANDARD_BT601_PAL)
                f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                if (!f.containsKey(MediaFormat.KEY_COLOR_RANGE)) f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            }
            // best effort: what plays the video, or reads it, comes first
            f.setInteger(MediaFormat.KEY_PRIORITY, 1)
            val c = MediaCodec.createDecoderByType(mime).also { codec = it }
            c.configure(f, g.surface, null, 0)
            c.start()
            begun = false; warm = false; fed = false; over = false
        }

        override fun letGo() {
            codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
            codec = null
            runCatching { glass?.release() }
            glass = null
            runCatching { ex?.release() }
            ex = null
            reel.stopped()
        }

        override fun jump(us: Long): Boolean {
            open()
            val e = ex!!
            val c = codec!!
            if (begun) {
                c.flush()
                // emptied before anything came out of it, a decoder may have lost what the file says of the video at its head
                if (!warm) for (k in 0..2) format?.getByteBuffer("csd-$k")?.let { said ->
                    val i = c.dequeueInputBuffer(200_000)
                    if (i >= 0) {
                        val b = said.duplicate().apply { rewind() }
                        val n = b.remaining()
                        c.getInputBuffer(i)!!.put(b)
                        c.queueInputBuffer(i, 0, n, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
                    }
                }
            }
            fed = false; over = false
            e.seekTo((us + late).coerceAtLeast(0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            if (e.sampleTime < 0) e.seekTo((us + late).coerceAtLeast(0), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            syncAt = if (e.sampleTime >= 0) e.sampleTime - late else Long.MIN_VALUE
            return syncAt <= firstAt
        }

        override fun next(go: () -> Boolean): Long {
            open()
            val e = ex!!
            val c = codec!!
            var idle = 0
            while (true) {
                if (over) return Reel.OVER
                if (!go()) return Reel.STOP
                while (!fed) {
                    val i = c.dequeueInputBuffer(0)
                    if (i < 0) break
                    begun = true
                    val n = e.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                    else { c.queueInputBuffer(i, 0, n, e.sampleTime, 0); e.advance() }
                }
                val o = c.dequeueOutputBuffer(info, 4_000)
                if (o < 0) {
                    if (o != MediaCodec.INFO_TRY_AGAIN_LATER) warm = true
                    else if (++idle > 900) throw IOException("the decoder stands still")
                    continue
                }
                idle = 0
                warm = true
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) over = true
                val us = info.presentationTimeUs - late
                if (over && info.size <= 0 || us < syncAt || us < -1_000) { c.releaseOutputBuffer(o, false); continue }
                slot = o
                decoded++
                return us.coerceAtLeast(0)
            }
        }

        /** The frame in hand is drawn into the texture. Its own time is told apart from every other's: one drawn twice is two. */
        private fun show() = codec!!.releaseOutputBuffer(slot, System.nanoTime())
        override fun take(): ImageBitmap { show(); return glass!!.take() }
        override fun pass() { codec!!.releaseOutputBuffer(slot, false) }

        /** The key frame drawn last, and where it stands: in a short film two places of the strip have the same one before them. */
        private var key: Bitmap? = null
        private var keyAt = Long.MIN_VALUE
        private var keyHigh = 0

        override fun keyFrame(us: Long, high: Int): Bitmap {
            // the decoder is taken elsewhere: the reel does not go on from where it stood
            reel.stopped()
            jump(us)
            key?.let { if (keyAt == syncAt && keyHigh == high) return it }
            if (next { !closed } < 0) throw IOException("no frame there")
            show()
            return glass!!.small(high).also { key = it; keyAt = syncAt; keyHigh = high }
        }
    }
}

/** The texture the decoder draws into, and the small picture made of it by the graphics chip. */
private class ReelGlass(srcW: Int, srcH: Int, wide: Int, private val transfer: Int) {
    private val w = minOf(wide, srcW).coerceAtLeast(16) and -2
    private val h = (w.toLong() * srcH / srcW).toInt().coerceAtLeast(16) and -2
    private val scale = srcW.toFloat() / w
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var dummy: EGLSurface = EGL14.EGL_NO_SURFACE
    private val came = Semaphore(0)
    private val ear = HandlerThread("reel-frames").apply { start() }
    private var tex = 0
    private var fbo = 0
    private var out = 0
    private val texture: SurfaceTexture
    val surface: Surface
    private val programs = HashMap<Int, Int>()
    private val turn = FloatArray(16)
    private val bytes: ByteBuffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
    private val whole = HashMap<Long, Bitmap>()
    private val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }

    init {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        val want = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE
        )
        check(EGL14.eglChooseConfig(display, want, 0, configs, 0, 1, n, 0) && n[0] > 0) { "EGL config" }
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "EGL context" }
        dummy = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, dummy, dummy, context)) { "EGL current" }
        val ids = IntArray(3)
        GLES20.glGenTextures(2, ids, 0)
        tex = ids[0]; out = ids[1]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        for ((k, p) in listOf(GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE))
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, p)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, out)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glGenFramebuffers(1, ids, 2)
        fbo = ids[2]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, out, 0)
        check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) { "GL frame" }
        texture = SurfaceTexture(tex)
        texture.setOnFrameAvailableListener({ came.release() }, Handler(ear.looper))
        surface = Surface(texture)
    }

    /** How many places of the source are looked at, each way, for one small pixel: each look takes in two source pixels. */
    private fun taps(s: Float) = Math.ceil(s / 2.0).toInt().coerceIn(1, 8)

    private fun program(n: Int): Int = programs.getOrPut(n) {
        fun shader(kind: Int, src: String): Int {
            val s = GLES20.glCreateShader(kind)
            GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
            val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "GL: " + GLES20.glGetShaderInfoLog(s).take(200) }
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, VERTEX))
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external : require\n#define N $n\n#define TRANSFER $transfer\n$FRAGMENT"))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "GL: " + GLES20.glGetProgramInfoLog(p).take(200) }
        p
    }

    private fun draw(dw: Int, dh: Int): Bitmap {
        check(came.tryAcquire(2_500, TimeUnit.MILLISECONDS)) { "no picture from the decoder" }
        texture.updateTexImage()
        texture.getTransformMatrix(turn)
        val p = program(taps(scale * w / dw))
        GLES20.glUseProgram(p)
        GLES20.glViewport(0, 0, dw, dh)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(p, "film"), 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p, "turn"), 1, false, turn, 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(p, "pixel"), 1f / dw, 1f / dh)
        val a = GLES20.glGetAttribLocation(p, "at")
        GLES20.glEnableVertexAttribArray(a)
        GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        bytes.clear()
        GLES20.glReadPixels(0, 0, dw, dh, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bytes)
        val e = GLES20.glGetError()
        check(e == GLES20.GL_NO_ERROR) { "GL $e" }
        bytes.rewind()
        val full = whole.getOrPut(dw * 10_000L + dh) { Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888) }
        full.copyPixelsFromBuffer(bytes)
        // two bytes a pixel (dithered in the shader): twice the frames in the same memory
        return full.copy(Bitmap.Config.RGB_565, false)
    }

    fun take(): ImageBitmap = draw(w, h).asImageBitmap()
    fun small(high: Int): Bitmap { val dh = minOf(high, h) and -2; return draw((dh.toLong() * w / h).toInt().coerceAtLeast(2) and -2, dh) }

    fun release() {
        surface.release()
        texture.release()
        ear.quitSafely()
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, dummy)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
    }

    private companion object {
        /** The picture's top row is written first, as a bitmap has it. */
        const val VERTEX = """
attribute vec2 at;
varying highp vec2 place;
void main() {
  gl_Position = vec4(at, 0.0, 1.0);
  place = vec2(at.x * 0.5 + 0.5, 0.5 - at.y * 0.5);
}
"""
        /**
         * One small pixel is the mean of the source's pixels it covers. A film in high dynamic range (PQ 6, HLG 7) is brought to an
         * ordinary screen's range. The last line spreads the rounding to 5 and 6 bits, so a dark sky does not come out in steps.
         */
        const val FRAGMENT = """
precision highp float;
varying highp vec2 place;
uniform samplerExternalOES film;
uniform mat4 turn;
uniform vec2 pixel;
#if TRANSFER == 6 || TRANSFER == 7
vec3 plain(vec3 c) {
#if TRANSFER == 6
  vec3 p = pow(max(c, 0.0), vec3(1.0 / 78.84375));
  vec3 l = pow(max(p - 0.8359375, 0.0) / (18.8515625 - 18.6875 * p), vec3(1.0 / 0.1593017578)) * (10000.0 / 203.0);
#else
  vec3 e = mix(c * c / 3.0, (exp((c - 0.55991073) / 0.17883277) + 0.28466892) / 12.0, step(0.5, c));
  vec3 l = e * pow(max(dot(e, vec3(0.2627, 0.678, 0.0593)), 0.0001), 0.2) * (1000.0 / 203.0);
#endif
  l = vec3(dot(l, vec3(1.6605, -0.5876, -0.0728)), dot(l, vec3(-0.1246, 1.1329, -0.0083)), dot(l, vec3(-0.0182, -0.1006, 1.1187)));
  l = max(l, 0.0);
  float m = max(max(l.r, l.g), max(l.b, 0.0001));
  float t = m < 0.6 ? m : 0.6 + 0.4 * (1.0 - exp(-(m - 0.6) / 0.4 * 0.75));
  return pow(l * (min(t, 1.0) / m), vec3(1.0 / 2.2));
}
#endif
void main() {
  vec3 c = vec3(0.0);
  for (int j = 0; j < N; j++) for (int i = 0; i < N; i++) {
    vec2 o = (vec2(float(i), float(j)) + 0.5) / float(N) - 0.5;
    c += texture2D(film, (turn * vec4(place + o * pixel, 0.0, 1.0)).xy).rgb;
  }
  c /= float(N * N);
#if TRANSFER == 6 || TRANSFER == 7
  c = plain(c);
#endif
  float n = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715)))) - 0.5;
  gl_FragColor = vec4(c + n * vec3(1.0 / 31.0, 1.0 / 63.0, 1.0 / 31.0), 1.0);
}
"""
    }
}
