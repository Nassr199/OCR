package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abdulrahman.hardsubocr.core.FramesShown
import dev.jdtech.mpv.MPVLib

/**
 * 3.0.28: the editor's video player — libmpv, as Subtitle Edit plays video with mpv (its default
 * player). 3.0.29: mpv draws the picture alone; the subtitle on it is drawn by the app over the video
 * (PlayerViews.kt), so it can be moved and sized by touch, at once, and follows every edit without
 * rewriting a file. mpv shows no subtitle track of its own (sid=no), and reports the picture's size.
 * Also the region screen's player.
 *
 * 3.0.55: every word to mpv is said on a thread of the player's own ([calls]), its making too. mpv answers a call when it is
 * done with the frame in hand, and with a large picture or a long way between key frames that is a good part of a second:
 * said on the screen's thread, opening a film and dragging its time held the whole screen for as long. What the screen shows
 * ([position], [paused]) changes at once; mpv follows. Of the places asked for while a finger drags only the newest is sent,
 * one at a time.
 */
@androidx.compose.runtime.Stable
class MpvPlayer private constructor(private val ctx: Context) {
    var position by mutableStateOf(0.0); private set
    var duration by mutableStateOf(0.0); private set
    var paused by mutableStateOf(true); private set
    var speed by mutableStateOf(1.0); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    /** mpv cannot run here, and why: known a moment after the player is made. */
    var failed by mutableStateOf<String?>(null); private set
    /**
     * The picture of the place asked for last is on the view: false from the asking (or the opening) until then. What
     * covers the video meanwhile — the same frame from the reel, say — is taken away on it, and nothing is seen to change.
     */
    var settled by mutableStateOf(false); private set
    /** mpv has shown a picture of this video: until then there is nothing on the view. */
    var begun by mutableStateOf(false); private set
    /** The film stands at its end: played again, it begins from its beginning. */
    var ended by mutableStateOf(false); private set
    /** The picture's width over its height as shown (pixel aspect and rotation applied); 0 before it is known. */
    var aspect by mutableStateOf(0f); private set

    private val main = Handler(Looper.getMainLooper())
    private val calls = android.os.HandlerThread("mpv-calls").apply { start() }
    private val hand = Handler(calls.looper)
    /** Touched on [calls] alone; null until mpv is made, and once it is let go. */
    private var mpv: MPVLib? = null

    private fun call(say: (MPVLib) -> Unit) { if (!released) hand.post { if (!released) mpv?.let(say) } }

    private fun begin() {
        hand.post {
            if (released) return@post
            try {
                val lib = MPVLib.create(ctx) ?: throw IllegalStateException("mpv_create")
                setup(lib)
                mpv = lib
            } catch (t: Throwable) {
                main.post { failed = "تعذّر تشغيل mpv: ${t.message ?: t.javaClass.simpleName}" }
            }
        }
    }

    /**
     * 3.0.51: told of every change of [position] in the same turn of the main thread as it: the subtitle over the video
     * changes with the picture, not a turn or two after it.
     */
    var onPosition: ((Double) -> Unit)? = null

    /** Stop at this time (playing one line, Subtitle Edit's «play selected lines»). */
    private var stopAt: Double? = null
    /** 3.0.64: where that began; asked as it comes to its end: true, and it is played again; told once it has stopped there. */
    private var spanFrom = 0.0
    private var again: (() -> Boolean)? = null
    private var ends: (() -> Unit)? = null
    private var dw = 0L
    private var dh = 0L
    private var rotate = 0L
    private var fw = 0L
    private var fh = 0L
    /** 3.0.59: its size as it is shown, points across and down (no wider or narrower than the film is), and as its file has it; null before it is known. */
    var shownSize by mutableStateOf<Pair<Int, Int>?>(null); private set
    var fileSize by mutableStateOf<Pair<Int, Int>?>(null); private set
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
                    "video-params/w" -> fw = value
                    "video-params/h" -> fh = value
                    // (3.0.64: how many frames it has not shown)
                    "frame-drop-count" -> { frames.leftOut(value); return@post }
                    else -> return@post
                }
                val lies = rotate % 180L == 90L
                if (dw > 0 && dh > 0) {
                    aspect = if (lies) dh.toFloat() / dw else dw.toFloat() / dh
                    shownSize = if (lies) dh.toInt() to dw.toInt() else dw.toInt() to dh.toInt()
                }
                if (fw > 0 && fh > 0) fileSize = if (lies) fh.toInt() to fw.toInt() else fw.toInt() to fh.toInt()
            }
        }
        override fun eventProperty(property: String, value: Boolean) {
            main.post {
                when (property) {
                    // (what it says of a word said a moment ago may be older than that word)
                    "pause" -> if (value != paused) { if (android.os.SystemClock.uptimeMillis() - heldAt > 250) paused = value else { main.removeCallbacks(sure); main.postDelayed(sure, 260) } }
                    // it stands at its end, whether or not it says that it was stopped there
                    "eof-reached" -> { ended = value && loaded; if (ended && !paused) hold(true) }
                }
            }
        }
        override fun eventProperty(property: String, value: String) {
            main.post {
                when (property) {
                    "video-params/primaries" -> primaries = value
                    "video-params/gamma" -> gamma = value
                    else -> return@post
                }
                colours()
            }
        }
        override fun eventProperty(property: String, value: Double) {
            val told = System.nanoTime()
            main.post {
                when (property) {
                    "time-pos" -> {
                        // on the way to a place asked for, mpv tells of others: the playhead stays where it was put. (From where it has turned to
                        // that place on its frames are counted, and their pictures)
                        if (sent != null) { if (onIt && !paused) frames.told(value, told, speed); return@post }
                        if (paused) at(value) else plays(value, told)
                        stopAt?.let { end ->
                            if (value < end) return@let
                            if (again?.invoke() == true) { seek(spanFrom); if (want != null) send() }
                            else { stopAt = null; call { m -> m.setPropertyBoolean("pause", true) }; ends.also { ends = null }?.invoke() }
                        }
                    }
                    "duration" -> duration = value
                    "speed" -> { speed = value; frames.breaks() }
                }
            }
        }
        override fun event(eventId: Int) {
            main.post {
                when (eventId) {
                    MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> { loaded = true; error = null; evenly() }
                    MPVLib.MpvEvent.MPV_EVENT_END_FILE -> if (!loaded) error = "تعذّر فتح الفيديو"
                    MPVLib.MpvEvent.MPV_EVENT_SEEK -> {
                        onIt = true; frames.breaks()
                        // the picture is on its way again, in its right colours: that one is waited for
                        if (tinted) { tinted = false; reached = false; main.removeCallbacks(settle) }
                    }
                    // a place reached before mpv turned to the one sent last is an older one's, or the opening's
                    MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> if (sent == null || onIt) there()
                }
            }
        }
    }

    private fun at(seconds: Double) { main.removeCallbacks(rests); frames.breaks(); shown(seconds) }
    private fun shown(seconds: Double) { position = seconds; onPosition?.invoke(seconds) }

    // 3.0.64: while it plays, mpv tells of a frame as it takes it up, a whole frame before it is on the screen: the film is at that place
    // when its picture comes to the view, and the subtitle over it changes with the picture, not before it
    private val frames = FramesShown()
    private val rests = Runnable { frames.rest().let { if (!it.isNaN()) shown(it) } }
    private fun plays(seconds: Double, told: Long) {
        frames.told(seconds, told, speed).let { if (!it.isNaN()) shown(it) }
        main.removeCallbacks(rests); main.postDelayed(rests, 240)
    }
    /** A new picture of mpv's has come to the view, and is drawn in the next turn of the screen. */
    fun pictured() { frames.came(System.nanoTime()).let { if (!it.isNaN() && sent == null) shown(it) } }

    // ------------------------------------------------------------------ its colours

    private var primaries = ""
    private var gamma = ""
    private var video: Uri? = null
    /** This video's colours are said to be the ordinary ones. */
    private var plain = false
    /** Its first picture is in the wrong ones, and is not shown: the same one is on its way again ([colours]). */
    private var tinted = false

    /**
     * Android's decoders say of any film of 3840 points across, when its file says nothing of its colours, that they are the
     * wide ones (BT.2020), and mpv made them stronger for it: reds and greens no other player shows, and not those of the
     * frames under the finger on the region screen. Ordinary ones, as mpv itself takes them everywhere else.
     */
    private fun colours() {
        val uri = video ?: return
        if (plain || !loaded || primaries != "bt.2020" || gamma != "bt.1886") return
        plain = true; tinted = true
        call { m ->
            val wrong = !saysColours(uri)
            if (wrong) m.setPropertyString("vf", "format:primaries=bt.709:colormatrix=bt.709")
            main.postDelayed({ if (tinted) { tinted = false; if (reached) settle.run() } }, if (wrong) 1_500 else 0)
        }
    }

    /** The file itself says what its colours are. */
    private fun saysColours(uri: Uri): Boolean {
        val ex = android.media.MediaExtractor()
        return try {
            ex.setDataSource(ctx, uri, null)
            (0 until ex.trackCount).map { ex.getTrackFormat(it) }
                .firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.containsKey(android.media.MediaFormat.KEY_COLOR_STANDARD) == true
        } catch (_: Exception) { true } finally { runCatching { ex.release() } }
    }

    /** The picture comes to where the sound is within some 0.6 s, whatever the film's rate: mpv counts that in frames. */
    private fun evenly() = call { m ->
        val fps = m.getPropertyDouble("container-fps") ?: return@call
        m.setPropertyString("autosync", (fps * 0.6).let { if (it.isNaN()) 15 else Math.round(it).toInt() }.coerceIn(12, 36).toString())
    }

    private fun setup(mpv: MPVLib) {
        mpv.setOptionString("config", "no")
        mpv.setOptionString("vo", "gpu")
        mpv.setOptionString("gpu-context", "android")
        mpv.setOptionString("opengl-es", "yes")
        mpv.setOptionString("hwdec", "mediacodec,mediacodec-copy")
        // (3.0.58: MPEG-4 of the old films (XviD, DivX) on the processor: two of its frames in one packet, and frames without a
        // time of their own, are not for the phone's decoder; one of these films is little work)
        mpv.setOptionString("hwdec-codecs", "h264,hevc,mpeg2video,vp8,vp9,av1")
        mpv.setOptionString("ao", "audiotrack,opensles")
        // 3.0.56: going on after a pause. mpv empties the phone's sound when it pauses, and filling it again takes 0.3 s of sound
        // at once: more than the 0.2 s mpv keeps ready. Its sound ran dry every time the film went on, was begun anew, and the
        // picture stood still for it. Half a second kept ready, it does not run dry.
        mpv.setOptionString("audio-buffer", "0.5")
        // …and what is left between sound and picture then (the sound thrown away at the pause; a delay the phone tells wrongly
        // until it has played for a moment) is made up over a good half of a second, not in one leap: see [evenly]
        mpv.setOptionString("autosync", "15")
        mpv.setOptionString("force-window", "no")
        mpv.setOptionString("idle", "yes")
        mpv.setOptionString("keep-open", "always")
        mpv.setOptionString("hr-seek", "yes")
        // it opens paused, and says so from its first word (its own default stood on the button for a moment)
        mpv.setOptionString("pause", "yes")
        // the subtitle is the app's: no track of the file's own on the picture
        mpv.setOptionString("sid", "no")
        mpv.setOptionString("sub-auto", "no")
        mpv.setOptionString("osd-level", "0")
        mpv.init()
        mpv.addObserver(observer)
        mpv.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("frame-drop-count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("speed", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("video-params/dw", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/dh", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/rotate", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("video-params/primaries", MPVLib.MpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("video-params/gamma", MPVLib.MpvFormat.MPV_FORMAT_STRING)
    }

    /** No mpv in it (the JVM's tests). */
    internal var pretends = false; private set
    internal fun pretend(length: Double, shape: Float, at: Double, plays: Boolean = false): MpvPlayer {
        duration = length; aspect = shape; position = at; paused = !plays
        shownSize = Math.round(shape * 1080) to 1080; fileSize = shownSize
        loaded = true; settled = true; begun = true
        return this
    }
    /** The film has gone on to [seconds], as mpv tells of it. */
    internal fun pretendAt(seconds: Double) = at(seconds)

    /** Released: every call after it does nothing (a view going away after the player was let go, say). */
    @Volatile private var released = false

    // ------------------------------------------------------------------ the surface

    fun attach(s: Surface) {
        if (released) return
        // another view still holds the picture (the inline one, going full screen): mpv lets go of that
        // surface first, while it is still alive, and starts drawing anew on this one
        if (surface != null && surface !== s) detach(surface)
        surface = s
        call { m ->
            m.attachSurface(s)
            m.setOptionString("force-window", "yes")
            m.setPropertyString("vo", "gpu")
        }
        pending?.let { pending = null; open(it.first, it.second) }
    }

    fun resize(width: Int, height: Int) {
        if (released) return
        call { it.setPropertyString("android-surface-size", "${width}x$height") }
        // 3.0.38: paused, mpv's output does not wake to the new size (its last picture stays at the old
        // size, smaller, in a corner, until it plays): once the size has settled it is woken by a change of
        // the zoom too small to see, then the zoom put back — the same frame drawn again, nothing decoded
        main.removeCallbacks(redraw)
        main.postDelayed(redraw, 160)
    }

    private val redraw = Runnable {
        if (released || !loaded || !paused) return@Runnable
        call { it.setPropertyDouble("video-zoom", 0.000001) }
        main.postDelayed(unzoom, 32)
    }
    private val unzoom = Runnable { call { it.setPropertyDouble("video-zoom", 0.0) } }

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
            // once mpv has let go of it
            if (released || !hand.post { s.release() }) s.release()
        }
    }

    /** The view of [s] went away: mpv stops drawing there, unless it already draws on another. */
    fun detach(s: Surface? = null) {
        if (released || (s != null && s !== surface)) return
        surface = null; frames.gone()
        call { m ->
            m.setPropertyString("vo", "null")
            m.setOptionString("force-window", "no")
            m.detachSurface()
        }
    }

    // ------------------------------------------------------------------ playing

    /** A video waiting for a surface to draw on (mpv cannot open its video output without one), and where in it to begin. */
    private var pending: Pair<Uri, Double>? = null

    /**
     * A video by its content uri: mpv reads it through a file descriptor it closes itself. Opened once
     * the view's surface is there: opened before, mpv fails to open its video output and drops the
     * video («No video or audio streams selected»), as the region screen showed on the emulator.
     * [from]: the place it opens at (3.0.55), its first picture that one: not the film's first, and then a way to it.
     */
    fun load(uri: Uri, from: Double = 0.0) {
        if (released || pretends) return
        loaded = false; error = null; aspect = 0f; dw = 0; dh = 0; rotate = 0; fw = 0; fh = 0; shownSize = null; fileSize = null; settled = false; begun = false; ended = false
        want = null; sent = null; reached = false
        main.removeCallbacks(late); main.removeCallbacks(settle)
        if (from > 0) at(from)
        if (surface == null) { pending = uri to from; return }
        pending = null
        open(uri, from)
    }

    private fun open(uri: Uri, from: Double) {
        opened++
        video = uri; primaries = ""; gamma = ""
        val asItWas = plain
        plain = false; tinted = false
        call { m ->
            if (asItWas) m.setPropertyString("vf", "")
            val fd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.detachFd() }.getOrNull()
            if (fd == null) main.post { error = "تعذّر فتح الفيديو" }
            else {
                m.setPropertyString("start", if (from > 0) String.format(java.util.Locale.US, "%.6f", from) else "none")
                m.setPropertyBoolean("pause", true)
                m.command(arrayOf("loadfile", "fdclose://$fd"))
                m.setPropertyBoolean("pause", true)
            }
        }
    }

    /** When it was last told to play or to stop. */
    private var heldAt = 0L
    private val sure: Runnable = Runnable {
        call { m -> val v = m.getPropertyBoolean("pause") ?: return@call; main.post { if (android.os.SystemClock.uptimeMillis() - heldAt > 250) paused = v } }
    }

    private fun hold(now: Boolean) {
        stopAt = null
        paused = now
        heldAt = android.os.SystemClock.uptimeMillis()
        if (!now) sounds()
        call { it.setPropertyBoolean("pause", now) }
    }
    fun togglePause() {
        if (released) return
        lent = false
        if (paused && ended) seek(0.0)
        hold(!paused)
    }
    fun pause() { if (!released) { lent = false; hold(true) } }

    // ------------------------------------------------------------------ among the phone's other sounds

    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
    /** Stopped by a sound that is soon over (a message read out, say): it goes on after it. */
    private var lent = false
    private var asked = false
    private val focus = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                // a call, or another player: this one stops
                android.media.AudioManager.AUDIOFOCUS_LOSS -> { asked = false; pause() }
                android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (!released && !paused) { hold(true); lent = true }
                android.media.AudioManager.AUDIOFOCUS_GAIN -> if (!released && lent && paused) { lent = false; hold(false) }
            }
        }, main).build()
    /** The earphones are pulled out: the film does not go on aloud. */
    private val unplugged = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: android.content.Intent?) { if (!paused) pause() }
    }
    private var listens = false

    /** It is about to be heard: what else the phone plays stops for it. */
    private fun sounds() {
        if (asked || pretends) return
        asked = true
        val first = !listens
        listens = true
        hand.post {
            if (released) return@post
            runCatching { audio.requestAudioFocus(focus) }
            if (first) runCatching {
                androidx.core.content.ContextCompat.registerReceiver(
                    ctx, unplugged, android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY), null, main, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }
        }
    }

    // ------------------------------------------------------------------ places

    /** [passing]: only looked at, a finger resting on its way: the next place does not wait for it. */
    private class Want(val seconds: Double, val exact: Boolean, val passing: Boolean = false)
    /** Asked for last and not sent yet; sent and not reached yet. */
    private var want: Want? = null
    private var sent: Want? = null
    /** mpv has turned to the place sent last. */
    private var onIt = false
    /** Reached, its picture not on the view yet as far as is known. */
    private var reached = false
    /**
     * A place mpv does not say it reached (a broken part, a video that cannot be sought in) does not keep the next one
     * waiting. While it is still on its way there — a large picture, far from a key frame — it is waited for.
     */
    private val late = object : Runnable {
        override fun run() { if (onIt && want == null && paused && ++waited < 8) main.postDelayed(this, 4_000) else there() }
    }
    private var waited = 0
    private val settle = Runnable { if (!tinted) { reached = false; if (sent == null) { settled = true; begun = true } } }

    /** The view shows a new picture of mpv's. */
    fun drawn() { frames.drawn(System.nanoTime()); if (reached) { main.removeCallbacks(settle); settle.run() } }

    /**
     * To [seconds]: exactly, to the frame (Subtitle Edit), or — while a finger drags the seek bar — to the
     * nearest key frame, which a phone decodes at once.
     */
    fun seek(seconds: Double, exact: Boolean = true, passing: Boolean = false) {
        if (released) return
        at(seconds.coerceIn(0.0, if (duration > 0) duration else Double.MAX_VALUE))
        ended = false
        if (pretends) { settled = false; return }
        want = Want(position, exact || passing, passing)
        settled = false
        if (sent?.passing != false) send()
    }

    private fun send() {
        val w = want ?: return
        want = null; sent = w; reached = false; onIt = false; waited = 0
        main.removeCallbacks(late)
        main.postDelayed(late, if (w.exact) 4_000 else 1_200)
        call { it.command(arrayOf("seek", w.seconds.toString(), if (w.exact) "absolute+exact" else "absolute+keyframes")) }
    }

    /** mpv is at the place sent last: the newest one asked for since is sent now, or the playhead stands on the frame shown. */
    private fun there() {
        val s = sent
        sent = null
        main.removeCallbacks(late)
        if (want != null) { send(); return }
        reached = true
        main.removeCallbacks(settle)
        main.postDelayed(settle, 150)
        // the frame's own time, asked for now: what mpv told of on the way may be older
        if (s != null && s.exact) call { m ->
            val t = m.getPropertyDouble("time-pos") ?: return@call
            main.post { if (!released && sent == null && paused) at(t) }
        }
    }

    fun frameStep(forward: Boolean) {
        if (released) return
        stopAt = null
        // (mpv plays for the length of the step, and says so: the button does not change for it)
        heldAt = android.os.SystemClock.uptimeMillis()
        // steps after a place still on its way count from it
        call { it.command(arrayOf(if (forward) "frame-step" else "frame-back-step")) }
    }

    fun changeSpeed(s: Double) = call { it.setPropertyDouble("speed", s) }

    /** From [fromMs] to [toMs], then a pause (Subtitle Edit's «play selected lines»); [again]: as long as it says so, over and over; [ends]: once it has stopped there by itself. */
    fun playSpan(fromMs: Long, toMs: Long, again: (() -> Boolean)? = null, ends: (() -> Unit)? = null) {
        if (released) return
        seek(fromMs / 1000.0)
        if (want != null) send()
        hold(false)
        stopAt = toMs / 1000.0; spanFrom = fromMs / 1000.0; this.again = again; this.ends = ends
    }
    /** What is left of a span that was stopped within it: from here to its end. */
    fun goesOnTo(fromMs: Long, toMs: Long, again: (() -> Boolean)? = null, ends: (() -> Unit)? = null) {
        if (released) return
        hold(false)
        stopAt = toMs / 1000.0; spanFrom = fromMs / 1000.0; this.again = again; this.ends = ends
    }

    /**
     * Lets mpv go, on a thread of its own: mpv waits for its decoder to stop before it returns, which
     * may take a while (a hardware decoder being reopened, say) — never on the screen's thread.
     */
    fun release() {
        if (released) return
        released = true
        pending = null; want = null; sent = null
        main.removeCallbacks(late); main.removeCallbacks(settle); main.removeCallbacks(redraw); main.removeCallbacks(unzoom); main.removeCallbacks(sure); main.removeCallbacks(rests)
        // what was still to be said is passed over (see call), the surfaces are let go, then mpv
        hand.post {
            val m = mpv
            mpv = null
            if (asked) runCatching { audio.abandonAudioFocusRequest(focus) }
            if (listens) runCatching { ctx.unregisterReceiver(unplugged) }
            runCatching { m?.removeObserver(observer) }
            runCatching { m?.destroy() }
            calls.quitSafely()
        }
    }

    companion object {
        /** The JVM's tests: a player with no mpv in it, as they set it; it shows what a player is told, at once. */
        internal var pretended: ((MpvPlayer) -> MpvPlayer)? = null

        /** Tests: players made and videos opened so far (3.0.31: none again on going back to the editor). */
        @Volatile var made = 0
        @Volatile var opened = 0

        /** A player, being made; or null with the reason. That mpv cannot start here is told later, by [failed]. */
        fun create(ctx: Context): Pair<MpvPlayer?, String?> {
            made++
            // the JVM's tests have no mpv at all
            if (android.os.Build.FINGERPRINT.contains("robolectric")) return pretended?.let { it(MpvPlayer(ctx.applicationContext).apply { pretends = true }) } to if (pretended == null) "تعذّر تشغيل mpv" else null
            return MpvPlayer(ctx.applicationContext).also { it.begin() } to null
        }

        /** mpv's libraries (some 30 MB) read ahead, when a video is chosen: the first player is then made at once. */
        fun warm() {
            if (warmed || android.os.Build.FINGERPRINT.contains("robolectric")) return
            warmed = true
            Thread({ runCatching { Class.forName("dev.jdtech.mpv.MPVLib") } }, "mpv-warm").apply { priority = Thread.MIN_PRIORITY }.start()
        }
        @Volatile private var warmed = false

    }
}
