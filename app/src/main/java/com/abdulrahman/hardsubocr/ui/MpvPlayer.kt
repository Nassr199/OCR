package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.jdtech.mpv.MPVLib

/**
 * 3.0.28: the editor's video player — libmpv, as Subtitle Edit plays video with mpv (its default
 * player). 3.0.29: mpv draws the picture alone; the subtitle on it is drawn by the app over the video
 * (PlayerViews.kt), so it can be moved and sized by touch, at once, and follows every edit without
 * rewriting a file. mpv shows no subtitle track of its own (sid=no), and reports the picture's size.
 * Also the region screen's player.
 */
@androidx.compose.runtime.Stable
class MpvPlayer private constructor(private val ctx: Context, private val mpv: MPVLib) {
    var position by mutableStateOf(0.0); private set
    var duration by mutableStateOf(0.0); private set
    var paused by mutableStateOf(true); private set
    var speed by mutableStateOf(1.0); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    /** The picture's width over its height as shown (pixel aspect and rotation applied); 0 before it is known. */
    var aspect by mutableStateOf(0f); private set

    private val main = Handler(Looper.getMainLooper())
    /**
     * 3.0.51: told of every change of [position] in the same turn of the main thread as it: the subtitle over the video
     * changes with the picture, not a turn or two after it.
     */
    var onPosition: ((Double) -> Unit)? = null

    /** Stop at this time (playing one line, Subtitle Edit's «play selected lines»). */
    private var stopAt: Double? = null
    private var dw = 0L
    private var dh = 0L
    private var rotate = 0L
    /** The surface mpv draws on now: a view that goes away detaches only its own. */
    private var surface: Surface? = null

    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {}
        override fun eventProperty(property: String, value: Long) {
            main.post {
                when (property) {
                    "video-params/dw" -> dw = value
                    "video-params/dh" -> dh = value
                    "video-params/rotate" -> rotate = value
                    else -> return@post
                }
                if (dw > 0 && dh > 0) aspect = if (rotate % 180L == 90L) dh.toFloat() / dw else dw.toFloat() / dh
            }
        }
        override fun eventProperty(property: String, value: Boolean) {
            main.post { if (property == "pause") paused = value }
        }
        override fun eventProperty(property: String, value: String) {}
        override fun eventProperty(property: String, value: Double) {
            main.post {
                when (property) {
                    "time-pos" -> {
                        position = value
                        onPosition?.invoke(value)
                        stopAt?.let { if (value >= it) { stopAt = null; mpv.setPropertyBoolean("pause", true) } }
                    }
                    "duration" -> duration = value
                    "speed" -> speed = value
                }
            }
        }
        override fun event(eventId: Int) {
            main.post {
                when (eventId) {
                    MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> { loaded = true; error = null }
                    MPVLib.MpvEvent.MPV_EVENT_END_FILE -> if (!loaded) error = "تعذّر فتح الفيديو"
                }
            }
        }
    }

    private fun setup() {
        mpv.setOptionString("config", "no")
        mpv.setOptionString("vo", "gpu")
        mpv.setOptionString("gpu-context", "android")
        mpv.setOptionString("opengl-es", "yes")
        mpv.setOptionString("hwdec", "mediacodec,mediacodec-copy")
        mpv.setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
        mpv.setOptionString("ao", "audiotrack,opensles")
        mpv.setOptionString("force-window", "no")
        mpv.setOptionString("idle", "yes")
        mpv.setOptionString("keep-open", "always")
        mpv.setOptionString("hr-seek", "yes")
        // the subtitle is the app's: no track of the file's own on the picture
        mpv.setOptionString("sid", "no")
        mpv.setOptionString("sub-auto", "no")
        mpv.setOptionString("osd-level", "0")
        mpv.init()
        mpv.addObserver(observer)
        mpv.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("speed", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("video-params/dw", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/dh", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/rotate", MPVLib.MpvFormat.MPV_FORMAT_INT64)
    }

    /** Released: every call after it does nothing (a view going away after the player was let go, say). */
    private var released = false

    // ------------------------------------------------------------------ the surface

    fun attach(s: Surface) {
        if (released) return
        // another view still holds the picture (the inline one, going full screen): mpv lets go of that
        // surface first, while it is still alive, and starts drawing anew on this one
        if (surface != null && surface !== s) detach(surface)
        surface = s
        mpv.attachSurface(s)
        mpv.setOptionString("force-window", "yes")
        mpv.setPropertyString("vo", "gpu")
        pending?.let { pending = null; open(it) }
    }

    fun resize(width: Int, height: Int) {
        if (released) return
        mpv.setPropertyString("android-surface-size", "${width}x$height")
        // 3.0.38: paused, mpv's output does not wake to the new size (its last picture stays at the old
        // size, smaller, in a corner, until it plays): once the size has settled it is woken by a change of
        // the zoom too small to see, then the zoom put back — the same frame drawn again, nothing decoded
        main.removeCallbacks(redraw)
        main.postDelayed(redraw, 160)
    }

    private val redraw = Runnable {
        if (released || !loaded || !paused) return@Runnable
        mpv.setPropertyDouble("video-zoom", 0.000001)
        main.postDelayed(unzoom, 32)
    }
    private val unzoom = Runnable { if (!released) mpv.setPropertyDouble("video-zoom", 0.0) }

    /**
     * The view of [s] went away (its texture already freed with it, so mpv's drawing there fails at
     * once instead of waiting). On the next turn of the main thread — after a player being let go in the
     * same frame has been: a view going away with its screen (a rotation, the editor closed) no longer
     * asks a busy mpv to change its output first (vo=null), which stalled the screen's thread on the
     * emulator. A view going away from a player that stays: mpv stops drawing there.
     */
    fun viewGone(s: Surface) {
        main.post {
            if (!released) detach(s)
            s.release()
        }
    }

    /** The view of [s] went away: mpv stops drawing there, unless it already draws on another. */
    fun detach(s: Surface? = null) {
        if (released || (s != null && s !== surface)) return
        surface = null
        mpv.setPropertyString("vo", "null")
        mpv.setOptionString("force-window", "no")
        mpv.detachSurface()
    }

    // ------------------------------------------------------------------ playing

    /** A video waiting for a surface to draw on (mpv cannot open its video output without one). */
    private var pending: Uri? = null

    /**
     * A video by its content uri: mpv reads it through a file descriptor it closes itself. Opened once
     * the view's surface is there: opened before, mpv fails to open its video output and drops the
     * video («No video or audio streams selected»), as the region screen showed on the emulator.
     */
    fun load(uri: Uri) {
        if (released) return
        loaded = false; error = null; aspect = 0f; dw = 0; dh = 0; rotate = 0
        if (surface == null) { pending = uri; return }
        pending = null
        open(uri)
    }

    private fun open(uri: Uri) {
        opened++
        val fd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.detachFd() }.getOrNull()
        if (fd == null) { error = "تعذّر فتح الفيديو"; return }
        mpv.command(arrayOf("loadfile", "fdclose://$fd"))
        mpv.setPropertyBoolean("pause", true)
    }

    fun togglePause() { if (released) return; stopAt = null; mpv.setPropertyBoolean("pause", !paused) }
    fun pause() { if (released) return; stopAt = null; mpv.setPropertyBoolean("pause", true) }

    /**
     * To [seconds]: exactly, to the frame (Subtitle Edit), or — while a finger drags the seek bar — to the
     * nearest key frame, which a phone decodes at once.
     */
    fun seek(seconds: Double, exact: Boolean = true) {
        if (released) return
        position = seconds.coerceIn(0.0, if (duration > 0) duration else Double.MAX_VALUE)
        onPosition?.invoke(position)
        mpv.command(arrayOf("seek", position.toString(), if (exact) "absolute+exact" else "absolute+keyframes"))
    }

    fun frameStep(forward: Boolean) { if (released) return; stopAt = null; mpv.command(arrayOf(if (forward) "frame-step" else "frame-back-step")) }

    fun changeSpeed(s: Double) { if (!released) mpv.setPropertyDouble("speed", s) }

    /** From [fromMs] to [toMs], then a pause (Subtitle Edit's «play selected lines»). */
    fun playSpan(fromMs: Long, toMs: Long) {
        if (released) return
        seek(fromMs / 1000.0)
        stopAt = toMs / 1000.0
        mpv.setPropertyBoolean("pause", false)
    }

    /**
     * Lets mpv go, on a thread of its own: mpv waits for its decoder to stop before it returns, which
     * may take a while (a hardware decoder being reopened, say) — never on the screen's thread.
     */
    fun release() {
        if (released) return
        released = true
        pending = null
        runCatching { mpv.removeObserver(observer) }
        val m = mpv
        Thread({ runCatching { m.destroy() } }, "mpv-release").start()
    }

    companion object {
        /** A player, or null with the reason when mpv cannot start here (no native library, say). */
        /** Tests: players made and videos opened so far (3.0.31: none again on going back to the editor). */
        @Volatile var made = 0
        @Volatile var opened = 0

        fun create(ctx: Context): Pair<MpvPlayer?, String?> = try {
            made++
            val lib = MPVLib.create(ctx) ?: return null to "تعذّر تشغيل mpv"
            MpvPlayer(ctx.applicationContext, lib).also { it.setup() } to null
        } catch (t: Throwable) {
            null to "تعذّر تشغيل mpv: ${t.message ?: t.javaClass.simpleName}"
        }
    }
}
