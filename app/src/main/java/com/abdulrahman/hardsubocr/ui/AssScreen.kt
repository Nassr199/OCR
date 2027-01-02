package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.abdulrahman.hardsubocr.core.AssDraw
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.data.FontShelf
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================ a script as players draw it (3.0.59)

/**
 * A script drawn by libass on a thread of its own ([AssDraw]): what is on the picture at the time asked for last ([shot]) and
 * where one line of it lies ([box]). Of what is asked while it draws only the newest is done. While the film plays, the next frame's
 * lines are drawn ahead, and stand on the picture in the same turn as the film's own frame.
 */
@Stable
internal class AssScreen(ctx: Context, private val fonts: FontShelf) {
    /** A picture of the lines ([image] null: nothing is there), where it lies on one of [width] by [height] points. */
    class Shot(val image: ImageBitmap?, val left: Int, val top: Int, val width: Int, val height: Int)

    var shot by mutableStateOf<Shot?>(null); private set
    /** Where the letters of the line given to [follow] are, of a picture one by one large; null: not there now. */
    var box by mutableStateOf<Rect?>(null); private set
    /** Drawn once at least: what is not there now is not there, rather than not drawn yet. */
    var drawn by mutableStateOf(false); private set

    private val app = ctx.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("ass").apply { start() }
    private val hand = Handler(thread.looper)
    private val asked = AtomicBoolean(false)
    @Volatile private var closed = false

    // what is wanted: written on the screen's thread, read on the drawing one
    @Volatile private var script: ((LongRange) -> String)? = null
    @Volatile private var scripts = 0
    @Volatile private var alone: (() -> String?)? = null
    @Volatile private var alones = 0
    @Volatile private var after: String? = null
    @Volatile private var size = IntSize.Zero
    @Volatile private var film = 0 to 0
    @Volatile private var time = -1L
    @Volatile private var frame = 0L
    @Volatile private var shelf = -1

    /** The script, made on the drawing thread: at least the lines that are there between two times of it (ms); [footer]: what holds the fonts inside it. */
    fun script(footer: String?, text: (LongRange) -> String) { script = text; after = footer; scripts++; ahead = null; ask() }
    /** The line whose [box] is told: a script of it alone. Null: none. */
    fun follow(text: (() -> String?)?) { alone = text; alones++; if (text == null) box = null; ask() }
    fun sized(w: Int, h: Int) { val s = IntSize(w, h); if (s != size) { size = s; ahead = null; ask() } }
    /** The film's own size, points in its file. */
    fun film(w: Int, h: Int) { if (film != w to h) { film = w to h; ahead = null; ask() } }
    fun fontsChanged(version: Int) { if (shelf != version) { shelf = version; ahead = null; ask() } }

    /** Whether the film goes on by itself, and how long a frame of it is, ms. */
    fun goesOn(plays: Boolean, every: Long) { frame = if (plays) every.coerceAtLeast(1) else 0L }

    /** What is on the picture at [ms], as far as it is known by now; what is missing is asked for. Asked as the picture itself is drawn. */
    fun seen(ms: Long): Shot? {
        if (ms != time) { time = ms; ask() }
        // (3.0.60: looked at whichever is shown: the picture is drawn anew when this one comes. A film that was stopped on a frame drawn
        // ahead went on showing that, and what was done to its line was seen only once the film went on)
        val now = shot
        val a = ahead
        return if (a != null && abs(a.first - ms) <= 1) a.second else now
    }

    /** Drawn for the frame that comes next: its time, and what is on it. */
    private var ahead: Pair<Long, Shot>? = null

    private fun ask() {
        if (closed) return
        if (atOnce) { work(); return }
        if (asked.compareAndSet(false, true)) hand.post { asked.set(false); if (!closed) work() }
    }

    // ------------------------------------------------------------------ on the drawing thread

    private var draw: AssDraw? = null
    private var doneShelf = -2
    private var doneAfter: String? = null
    private var doneScript = -1
    /** The times the script was read for: what is elsewhere in a long one is not on the picture, and a change costs in it what it costs in a short one. */
    private var part = LongRange.EMPTY
    private var doneAlone = -1
    private var doneSize = IntSize.Zero
    private var doneFilm = 0 to 0
    private var last: Shot? = null
    private var room: ByteBuffer? = null
    private var boxOf: Triple<Int, Int, Long>? = null

    private fun work() {
        val s = size
        if (s.width <= 0 || s.height <= 0) return
        val text = script ?: return
        val v = scripts; val av = alones; val t = time; val f = film; val every = frame
        fonts.ready()
        if (after !== doneAfter) { doneAfter = after; fonts.script(after) }
        val fv = fonts.version
        if (draw == null || doneShelf != fv) {
            draw?.close()
            draw = AssDraw.open(FontShelf.INSTEAD)?.also { d -> for ((n, b) in fonts.own()) d.font(n, b) }
            doneShelf = fv; doneScript = -1; doneAlone = -1; doneSize = IntSize.Zero; last = null
        }
        val d = draw ?: return
        if (doneSize != s || doneFilm != f) { d.size(s.width, s.height, f.first, f.second); doneSize = s; doneFilm = f; boxOf = null }
        if (doneScript != v || t !in part || t + every !in part) { part = t - ABOUT..t + 2 * ABOUT; d.script(text(part)); doneScript = v; boxOf = null }
        if (doneAlone != av) { d.script(alone?.invoke(), alone = true); doneAlone = av; boxOf = null }
        val now = take(d, t, s)
        // (where the line is, is asked again only when something of it may have changed)
        var where: Rect? = null
        val follows = alone != null
        val key = Triple(v, av, t)
        val again = follows && boxOf != key
        if (again) {
            where = d.where(t)?.let { Rect(it[0].toFloat() / s.width, it[1].toFloat() / s.height, it[2].toFloat() / s.width, it[3].toFloat() / s.height) }
            boxOf = key
        }
        said(d)
        // (what is drawn is shown, though it was written anew meanwhile: under a finger that goes on it always is, and what is drawn
        // next comes after it)
        give { if (s == size) { if (shot !== now) shot = now; if (again && alone != null) box = where; drawn = true } }
        // the film goes on: the next frame's, before it is asked for
        if (every > 0 && time == t && scripts == v) {
            val next = take(d, t + every, s)
            give { if (v == scripts && s == size && time == t) ahead = (t + every) to next }
        }
    }

    private fun give(what: () -> Unit) { if (atOnce) what() else main.post { if (!closed) what() } }

    /** What is there at [t]: the same picture as long as it is the same. */
    private fun take(d: AssDraw, t: Long, s: IntSize): Shot {
        val f = d.frame(t)
        val was = last
        if (f == AssDraw.SAME && was != null && was.image != null) return was
        if (f == AssDraw.NOTHING) return if (was != null && was.image == null && was.width == s.width && was.height == s.height) was else Shot(null, 0, 0, s.width, s.height).also { last = it }
        val need = d.room
        val b = room?.takeIf { it.capacity() >= need } ?: ByteBuffer.allocateDirect(need + need / 4).also { room = it }
        val bmp = d.picture(b) ?: return Shot(null, 0, 0, s.width, s.height).also { last = it }
        bmp.prepareToDraw()
        return Shot(bmp.asImageBitmap(), d.left, d.top, s.width, s.height).also { last = it }
    }

    /** The fonts libass was asked for, and the file it took for each. */
    var took by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private fun said(d: AssDraw) { val l = d.fonts(); if (l.isNotEmpty()) give { took = took + l } }

    fun close() {
        if (closed) return
        closed = true
        hand.post { draw?.close(); draw = null; thread.quitSafely() }
    }

    companion object {
        private const val ABOUT = 20_000L
        /** The tests' pictures: drawn in the same turn as they are asked for. */
        internal var atOnce = false
    }
}

/** What was drawn last, through [b], which has the room for it; null: nothing was. */
internal fun AssDraw.picture(b: ByteBuffer): Bitmap? {
    b.clear()
    if (width <= 0 || height <= 0 || !take(b)) return null
    if (TURNED) for (i in 0 until room step 4) { val r = b.get(i); b.put(i, b.get(i + 2)); b.put(i + 2, r) }
    b.position(0); b.limit(room)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(b) }
}
/** Android keeps a point as red, green, blue, alpha; the desktop's, which draws the tests' pictures, has the first and the third the other way round. */
private val TURNED: Boolean by lazy { val p = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { setPixel(0, 0, 0xFFFF0000.toInt()) }; ByteBuffer.allocate(4).let { p.copyPixelsToBuffer(it); it.get(0).toInt() == 0 } }

/**
 * Whether [e] can be drawn: letters some times as high as the picture are not read on it, and each of them would take tens of megabytes (libass draws
 * a letter whole, whatever of it is on the picture): a slip of a finger on a size would end the app.
 */
internal fun drawable(e: SubEntry, style: AssStyle, high: Int, styles: (String) -> AssStyle?): Boolean {
    if ("\\fs" !in e.text && "\\r" !in e.text) return style.size * maxOf(style.scaleX, style.scaleY) / 100 <= MOST_HIGH * high
    val l = TagLine.parse(e.text)
    return l.draws || AssLine.tallest(l, style, styles) <= MOST_HIGH * high
}
private const val MOST_HIGH = 3.2

/** Null where libass is not to be had. */
@Composable
internal fun rememberAssScreen(fonts: FontShelf): AssScreen? {
    val ctx = LocalContext.current
    // (its library is asked for away from the screen's thread, once)
    val there by produceState(AssScreen.atOnce && AssDraw.usable) { if (!value) value = withContext(Dispatchers.Default) { AssDraw.usable } }
    if (!there) return null
    val screen = remember { AssScreen(ctx, fonts) }
    DisposableEffect(screen) { onDispose { screen.close() } }
    LaunchedEffect(screen) { snapshotFlow { fonts.version }.collect { screen.fontsChanged(it) } }
    return screen
}

/** All of the open script on [screen], as it is written now. */
@Composable
internal fun WholeScript(ed: SubtitleEditor, screen: AssScreen) {
    LaunchedEffect(screen, ed) {
        snapshotFlow { Triple(ed.trial.let { t -> if (t == null) ed.cues.map { it.e } else ed.cues.flatMap { t[it.id] ?: listOf(it.e) } }, ed.head, ed.after) }.collect { (cues, head, after) ->
            val styles = head?.styles.orEmpty().associateBy { it.name }
            val high = head?.playRes?.second ?: 288
            screen.script(after) { part ->
                SubFormats.toText(SubDoc(SubFormat.ASSA, head?.toString(), null, cues.mapNotNull { e -> e.takeIf { it.startMs <= part.last && it.endMs >= part.first && drawable(it, styles[it.info?.extra] ?: styles["Default"] ?: AssStyle(), high, styles::get) } }), "")
            }
        }
    }
}

/**
 * 3.0.63: where on the script's own picture each of [lines] is drawn, from when it is there whole until it goes: left, top, right and
 * bottom, its border and its shadow and all; null: nothing of it is seen. Not for the screen's own thread.
 */
internal fun boxesOf(fonts: FontShelf, head: com.abdulrahman.hardsubocr.core.AssHead, after: String?, lines: List<SubEntry>): List<IntArray?> {
    if (lines.isEmpty() || !AssDraw.usable) return lines.map { null }
    fonts.ready(); fonts.script(after)
    val d = AssDraw.open(FontShelf.INSTEAD) ?: return lines.map { null }
    try {
        for ((n, b) in fonts.own()) d.font(n, b)
        val (w, h) = head.playRes; d.size(w, h, w, h)
        return lines.map { e ->
            if (!drawable(e, head.style(e.info?.extra ?: "Default") ?: AssStyle(), h) { n -> head.styles.lastOrNull { it.name == n } }) return@map null
            d.script(SubFormats.toText(SubDoc(SubFormat.ASSA, head.toString(), null, listOf(e)), ""), alone = true)
            val (comes, goes) = AssLine.fade(TagLine.parse(e.text)) ?: (0 to 0); val from = e.startMs + comes.coerceAtLeast(0); val to = (e.endMs - 1 - goes.coerceAtLeast(0)).coerceAtLeast(from)
            listOf(from, (from + to) / 2, to).distinct().mapNotNull { d.where(it) }.takeIf { it.isNotEmpty() }?.let { b -> intArrayOf(b.minOf { it[0] }, b.minOf { it[1] }, b.maxOf { it[2] }, b.maxOf { it[3] }) }
        }
    } finally { d.close() }
}

/** The lines of the script of [screen] at [time], over the whole of this place. */
@Composable
internal fun AssLines(screen: AssScreen, modifier: Modifier = Modifier, time: () -> Long) {
    Box(
        modifier
            .onSizeChanged { screen.sized(it.width, it.height) }
            .drawBehind {
                val s = screen.seen(time()) ?: return@drawBehind
                val i = s.image ?: return@drawBehind
                // (drawn for another size, while the place goes over to a new one: as it will be there)
                val kx = size.width / s.width; val ky = size.height / s.height
                if (kx == 1f && ky == 1f) drawImage(i, Offset(s.left.toFloat(), s.top.toFloat()))
                else drawImage(
                    i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset((s.left * kx).roundToInt(), (s.top * ky).roundToInt()),
                    IntSize((i.width * kx).roundToInt().coerceAtLeast(1), (i.height * ky).roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium
                )
            }
    )
}
