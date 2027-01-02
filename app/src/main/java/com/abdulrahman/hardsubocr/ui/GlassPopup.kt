package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// ============================================================================ what a button opens (3.0.57)
//
// A button's own glass grows into what it opens — a menu, a small tool, the player's speeds — where the button is, and goes back
// into it. The shape and its motion are those of the growing menu of Bilal Abdullah Gürşen's liquid-glass, version 4
// (glass-popup.tsx `opening: 'grow'`, engine.ts MENU; MIT), whose opening is a native context menu's measured frame by frame:
// the edge that leads runs on one spring and the size on another, along the way and across it, so the glass is thrown past its
// place and settles; round as a pill until it is nearly there; what lies on it comes into focus under the glass, a little larger
// than it is, from the edge by the button. Closing, every spring runs back as one, and a close turned round half way carries on
// from where it is.
//
// It lives in the window's own overlay ([LocalShellOverlay]): no second window over a film's picture, and the page itself seen
// through the glass, blurred past reading.

/** The growing menu's numbers (engine.ts MENU): periods in seconds, bounces, and shares of the way. */
private object Grow {
    /** A tool of work is opened many times a day: the kit's motion in this much of its time. */
    const val PACE = 0.70f
    const val OPEN = 0.94f; const val OPEN_BOUNCE = 0.18f
    const val CLOSE = 0.52f; const val CLOSE_BOUNCE = 0.1f
    const val REACH = 0.43f; const val REACH_BOUNCE = 0.47f
    const val SIZE = 0.33f; const val SIZE_BOUNCE = 0f
    const val REACH_ACROSS = 0.54f; const val REACH_ACROSS_BOUNCE = 0.28f
    const val SIZE_ACROSS = 0.58f; const val SIZE_ACROSS_BOUNCE = 0.2f
    const val ROUND_FROM = 0.55f; const val ROUND_UNTIL = 0.85f
    const val LABEL_FROM = 0.01f; const val LABEL_TO = 0.12f
    const val CONTENT_FROM = 0.3f; const val CONTENT_TO = 0.7f
    const val CONTENT_ZOOM = 0.22f; const val CONTENT_ZOOM_FROM = 0.45f
    const val CLOSE_FADE = 0.12f
    /**
     * 3.0.62: out of a row of the page and back into it. The row stays where it is: the glass comes over it in the first moments and is
     * whole long before it has its size; on the way back what lies on it goes with the way, and then the glass itself, so that the row
     * and what is round it are seen before it lies on them. (Until then a white pill lay on the row to the last, and the row was there
     * with all its words from one frame to the next.) Shares of the way; the least time either takes from end to end, s.
     */
    const val ROW_OPENS = 0.09f
    const val ROW_FROM = 0.03f; const val ROW_TO = 0.42f
    const val ROW_COMES = 0.05f; const val ROW_GOES = 0.07f
    const val ROW_CONTENT_FROM = 0.26f; const val ROW_CONTENT_TO = 0.78f
    /**
     * How much of its lag the edge by the button keeps. The kit's menu lies beside its button and is thrown clear of it; these lie
     * over theirs, and the glass stays on the button as it is drawn out of it: the far edge runs as it does there.
     */
    const val HOLDS = 0.36f
}

/** The glass on its way between a button and what it opens: its place and its corners, px. */
@Immutable
internal class Grown(val rect: Rect, val radius: Float)

/** The springs of what one button opens. They are stepped by a frame's clock and read as things are drawn. */
@Stable
internal class PopupMotion {
    private val pace = KitSpring()
    private val edgeA = KitSpring()
    private val sizeA = KitSpring()
    private val edgeX = KitSpring()
    private val sizeX = KitSpring()
    /** The size of what is open, going over to another when what is on it changes. */
    private val wide = KitSpring()
    private val high = KitSpring()
    private var wideTo = 0f
    private var highTo = 0f
    /** Where one stands in what is open: 0 its first page, 1 one that opened out of that, and so on. It goes by the spring of the size: the two are one movement. */
    private val level = KitSpring()
    private var levelTo = 0f
    var goal = 0f
        private set
    /** Every frame that moves anything. */
    private var tick by mutableIntStateOf(0)
    var wakes by mutableIntStateOf(0)
        private set
    /** How much of what lies on the glass is seen. */
    private var seen = 0f
    /** How much of the glass itself: all of it, but where it comes out of a row of the page ([rows]). */
    private var glass = 1f
    /** What opens here is a row of the page and stays in its place: the glass gives way to it as it comes to lie on it, and it is not there all at once. */
    var rows = false
    /** How long it has been on its way out, s of its own time. */
    private var since = 0f
    /** Still coming out of its button: a finger that comes down there now is the second touch of two on the button. */
    val fresh: Boolean get() = goal > 0f && since < 0.36f
    /** Away from its button: from the touch that opens it until it has landed on it again. */
    var up by mutableStateOf(false)
        private set
    /** What there is to open is made and laid out: it can go at once. */
    val ready: Boolean get() = wideTo > 0f

    /** How far open, 0 to 1 and a little past it. */
    val t: Float get() { tick; return pace.x }
    val content: Float get() { tick; return seen }
    val opaque: Float get() { tick; return if (rows) glass else 1f }
    val width: Float get() { tick; return wide.x }
    val height: Float get() { tick; return high.x }
    val depth: Float get() { tick; return level.x }
    val open: Boolean get() = goal > 0f
    /** How much of the kit's bounce the far edge keeps: less, the further it goes. */
    var bounce = 0.74f

    fun go(to: Float) {
        if (goal == to) return
        goal = to
        if (to > 0f) { if (!up) glass = 0f; up = true; since = 0f }
        wakes++
    }

    /** What is open is [w] by [h]: at once the first time, then over to it. */
    fun sized(w: Float, h: Float) {
        if (wideTo == w && highTo == h) return
        val first = wideTo == 0f || !up || pace.x < 0.02f
        wideTo = w; highTo = h
        if (first) { wide.snap(w); high.snap(h) } else wakes++
    }

    /** To the page at the depth [to]: there at once while it is shut. */
    fun deep(to: Int) {
        if (levelTo == to.toFloat()) return
        levelTo = to.toFloat()
        if (!up) level.snap(levelTo) else wakes++
    }

    private fun KitSpring.by(to: Float, period: Float, bounce: Float, dt: Float) = step(to, (2.0 * PI).toFloat() / period, 1f - bounce, dt)

    /** One frame of [dt] seconds; false once all of it rests. */
    fun step(dt: Float): Boolean {
        val open = goal > 0f
        since += dt
        val k = Grow.PACE
        var moves = if (open) pace.by(1f, Grow.OPEN * k, Grow.OPEN_BOUNCE, dt) else pace.by(0f, Grow.CLOSE * k, Grow.CLOSE_BOUNCE, dt)
        fun shape(s: KitSpring, period: Float, bounce: Float) { if (if (open) s.by(1f, period * k, bounce, dt) else s.by(0f, Grow.CLOSE * k, Grow.CLOSE_BOUNCE, dt)) moves = true }
        shape(edgeA, Grow.REACH, Grow.REACH_BOUNCE * bounce)
        shape(sizeA, Grow.SIZE, Grow.SIZE_BOUNCE)
        shape(edgeX, Grow.REACH_ACROSS, Grow.REACH_ACROSS_BOUNCE * bounce)
        shape(sizeX, Grow.SIZE_ACROSS, Grow.SIZE_ACROSS_BOUNCE * bounce)
        if (wide.by(wideTo, 0.36f, 0.06f, dt)) moves = true
        if (high.by(highTo, 0.36f, 0.06f, dt)) moves = true
        if (level.by(levelTo, 0.36f, 0.06f, dt)) moves = true
        val way = pace.x.coerceIn(0f, 1f)
        val follows = smoothstep(Grow.CONTENT_FROM, Grow.CONTENT_TO, way)
        seen = if (open) follows else if (rows) min(seen, smoothstep(Grow.ROW_CONTENT_FROM, Grow.ROW_CONTENT_TO, way)) else min(follows, max(0f, seen - dt / Grow.CLOSE_FADE))
        if (rows) glass += ((if (open) smoothstep(0f, Grow.ROW_OPENS, way) else smoothstep(Grow.ROW_FROM, Grow.ROW_TO, way)) - glass).coerceIn(-dt / Grow.ROW_GOES, dt / Grow.ROW_COMES)
        // back on the button, as good as still
        if (!open && pace.x <= 0.012f && abs(pace.v) <= 0.2f) {
            for (s in arrayOf(pace, edgeA, sizeA, edgeX, sizeX)) s.snap(0f)
            seen = 0f
            moves = false
            up = false
        }
        tick++
        return moves
    }

    /** The glass between the button [a] and what it opens, [c], whose corners are [corner]; [own]: those of a row it opens out of, which it is never rounder than. */
    fun shape(a: Rect, c: Rect, corner: Float, own: Float? = null): Grown {
        tick
        val apartY = c.top >= a.bottom - 0.5f || c.bottom <= a.top + 0.5f
        val apartX = c.left >= a.right - 0.5f || c.right <= a.left + 0.5f
        val offX = abs(c.center.x - a.center.x) / max(c.width, 1f)
        val offY = abs(c.center.y - a.center.y) / max(c.height, 1f)
        val alongY = if (apartY == apartX) offY >= offX else apartY
        val x = axis(a.center.x, a.width / 2f, c.center.x, c.width / 2f, if (alongY) edgeX.x else edgeA.x, if (alongY) sizeX.x else sizeA.x)
        val y = axis(a.center.y, a.height / 2f, c.center.y, c.height / 2f, if (alongY) edgeA.x else edgeX.x, if (alongY) sizeA.x else sizeX.x)
        val hx = x.y; val hy = y.y
        val far = pace.x.coerceIn(0f, 1f)
        val half = min(hx, hy)
        val at = Rect(x.x - hx, y.x - hy, x.x + hx, y.x + hy)
        if (own != null) return Grown(at, min(half, lerpF(own, corner, far)))
        val corners = lerpF(min(a.width, a.height) / 2f, min(corner, half), far)
        val round = min(half, max(corners, half))
        val r = min(half, lerpF(corners, round, 1f - smoothstep(Grow.ROUND_FROM, Grow.ROUND_UNTIL, far)))
        return Grown(at, r)
    }

    /** One axis: the edge on the surface's side goes by [e] and the size by [s]; (middle, half). */
    private fun axis(c0: Float, h0: Float, c1: Float, h1: Float, e: Float, s: Float): Offset {
        val dh = h1 - h0
        val w = (abs(c1 - c0) / max(abs(dh), 1f)).coerceIn(0f, 1f)
        val q = lerpF(e, s, w)
        val mid = c0 + (c1 - c0) * e + w * sign(c1 - c0) * dh * (e - q)
        val half = h0 + dh * q
        // the far edge where it is, the near one held back towards the button
        val back = w * (1f - Grow.HOLDS) * dh * (e - q)
        return Offset(mid - sign(c1 - c0) * back, max(half + back, 0.5f))
    }
}

/**
 * What lies on a button and on the glass that comes out of it: drawn by the button at rest, and by the glass on its way ([g], out of
 * the button's outline [a]), so that it goes on from the one to the other. [press] how pressed the button is, [t] how far open;
 * [rows] the first rows of what opens, as they are seen at that moment (none at rest).
 */
internal fun interface PopupFace { fun DrawScope.draw(g: Grown, a: Rect, press: Float, t: Float, ink: Color, rows: PopupRows.Seen?) }

/**
 * The first rows of something, their icons and their words, in its own px: what lies on a button is drawn out into those of what
 * opens. A small tool has its title for a row, and the way back for its icon ([HEAD]).
 */
@Stable
internal class PopupRows {
    private var root: LayoutCoordinates? = null
    private val icons = arrayOfNulls<Rect>(COUNT + 1)
    private val words = arrayOfNulls<Rect>(COUNT + 1)
    /** Words in the middle of their place, under their icon. */
    var centred = false
    fun on(c: LayoutCoordinates) { root = c }
    fun iconAt(i: Int, c: LayoutCoordinates) = put(icons, i, c)
    fun wordsAt(i: Int, c: LayoutCoordinates) = put(words, i, c)
    private fun put(all: Array<Rect?>, i: Int, c: LayoutCoordinates) {
        val r = root ?: return
        if (i in all.indices && r.isAttached && c.isAttached) all[i] = r.localBoundingBoxOf(c, clipBounds = false)
    }
    /** The middle of an icon. */
    fun icon(i: Int): Offset? = icons[i]?.center
    /** Where words begin, and the end of the room they have. */
    fun words(i: Int, rtl: Boolean): Pair<Offset, Offset>? = words[i]?.let { if (rtl) it.centerRight to it.centerLeft else it.centerLeft to it.centerRight }

    /** They as [laid] shows them now. */
    internal inner class Seen(private val laid: Laid) {
        fun icon(i: Int): Offset? = this@PopupRows.icon(i)?.let(laid::seen)
        fun words(i: Int, rtl: Boolean): Pair<Offset, Offset>? = this@PopupRows.words(i, rtl)?.let { (a, b) -> laid.seen(a) to laid.seen(b) }
        /** How much larger than they are. */
        val zoom: Float get() = laid.zoom
    }

    companion object { const val COUNT = 3; const val HEAD = 3 }
}

/** The rows of what opens tell their places to this. */
internal val LocalPopupRows = staticCompositionLocalOf<PopupRows?> { null }

/** The icon and the words of row [i] tell their places, where somebody asks for them. */
@Composable
internal fun Modifier.rowIcon(i: Int): Modifier { val r = LocalPopupRows.current; return if (r == null || i < 0) this else this.onPlaced { r.iconAt(i, it) } }
@Composable
internal fun Modifier.rowWords(i: Int): Modifier { val r = LocalPopupRows.current; return if (r == null || i < 0) this else this.onPlaced { r.wordsAt(i, it) } }

/** What lies on the glass as it is seen now: laid with its corner at [at], [zoom] times as large from [from], and [rides] px along with the glass. */
internal class Laid(val at: Offset, val from: Offset, val zoom: Float, val rides: Float) {
    fun seen(p: Offset): Offset = from + (at + p - from) * zoom + Offset(rides, 0f)
}

/** A button that something opens out of: where it is, how it is pressed, and what is on it. */
@Stable
class PopupAnchor {
    internal val motion = PopupMotion()
    internal val touch = GlassTouch()
    /** The button at rest, in the window. */
    internal var at by mutableStateOf<Rect?>(null)
    /** How far a held finger has drawn it after itself, px. */
    internal var pull by mutableStateOf(Offset.Zero)
    internal var face: PopupFace? = null
    internal val rows = PopupRows()
    /** 3.0.62: no round button, but a row of the page: how round its corners are. */
    internal var row: Dp? = null
        set(v) { field = v; motion.rows = v != null }
    /** What it opened is held by its right side, by its top: as it lies now. */
    internal var byRight by mutableStateOf(false)
    internal var byTop by mutableStateOf(true)
    /** A finger on the button while its glass is on the way back to it: it opens again, from where it is. */
    internal var again: () -> Unit = {}
    /** Whether its glass is away, in what it opened. */
    val away: Boolean get() = motion.up && motion.t > 0f

    /** The button's outline as it is now: swollen under a press, drawn a little after the finger, stretched along the pull. */
    internal fun now(density: Float): Rect? {
        val b = at ?: return null
        val k = 1f + 0.08f * touch.press
        var hx = b.width / 2f * k
        var hy = b.height / 2f * k
        var c = b.center
        if (pull != Offset.Zero) {
            val side = max(b.width, b.height) / density
            val small = side <= Pull.SMALL_UNTIL_DP
            val limit = (if (small) Pull.SMALL_REACH_DP + Pull.SMALL_REACH_PER_DP * side else min(Pull.REACH_MAX_DP, Pull.REACH_DP + Pull.REACH_PER_DP * side)) * density
            val by = Offset(rubberBand(pull.x, limit), rubberBand(pull.y, limit))
            val most = if (small) Pull.SMALL_STRETCH_MAX else Pull.STRETCH_MAX
            val sx = min(most, Pull.STRETCH * abs(by.x) / b.width)
            val sy = min(most, Pull.STRETCH * abs(by.y) / b.height)
            hx *= (1f + sx) / sqrt(1f + sy)
            hy *= (1f + sy) / sqrt(1f + sx)
            c += by
        }
        return Rect(c.x - hx, c.y - hy, c.x + hx, c.y + hy)
    }
}

@Composable
fun rememberPopupAnchor(): PopupAnchor = remember { PopupAnchor() }

/** The glass of a button that opens something, and of what it opens: one and the same (the kit's 4.0.5: «what opens has the colour of its button»). */
@Composable
private fun popupPane(onFilm: Boolean): Color {
    val scheme = MaterialTheme.colorScheme
    return if (onFilm) Color(0xFF2A2C31) else if (isDarkScheme()) scheme.surfaceContainerHighest else Color.White
}
private const val POPUP_UNIT = 0.5f
private const val POPUP_BLUR = 16f

/**
 * The button of a [GlassPopup]. Pressed it swells, lets the light in where the finger is and leans after it, as the kit's buttons
 * do; let go, its glass grows into what it opens from the outline it has at that moment, in the same frame. [face] is drawn on it,
 * and on the glass on its way.
 */
@Composable
internal fun PopupButton(
    anchor: PopupAnchor, name: String, onOpen: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, onFilm: Boolean = false, ink: Color = if (onFilm) Color.White else MaterialTheme.colorScheme.onSurface, face: PopupFace
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val dark = onFilm || isDarkScheme()
    val pane = popupPane(onFilm)
    val page = if (onFilm) Color.Black else scheme.background
    val parts = rememberGlassParts(needsSoft = false, needsWide = false)
    val m = anchor.motion
    val under = LocalUnderPage.current
    anchor.face = face
    GlassTouchClock(anchor.touch, small = true)
    var drawn by remember { mutableStateOf(Offset.Zero) }
    val pull by animateOffsetAsState(drawn, if (drawn == Offset.Zero) spring(1f - Pull.RELEASE_BOUNCE, 180f) else spring(1f, 700f), label = "popupPull")
    LaunchedEffect(anchor) { snapshotFlow { pull }.collect { anchor.pull = it } }
    val able by rememberUpdatedState(enabled)
    val open by rememberUpdatedState(onOpen)
    SideEffect { anchor.again = { if (able) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); m.go(1f); open() } } }
    Box(
        modifier
            .semantics(mergeDescendants = true) { contentDescription = name; role = Role.Button; if (!enabled) disabled() }
            .onGloballyPositioned {
                // where it is on its page, wherever that page stands under another: what lies on it goes along by itself ([UnderPage])
                val gone = under?.gone ?: 0f
                if (!it.isAttached || gone > 0f && gone < 1f) return@onGloballyPositioned
                val b = Rect(it.positionInRoot() - Offset(under?.shift ?: 0f, 0f), it.size.toSize())
                if (b.width > 1f && b.height > 1f && b != anchor.at) anchor.at = b
            }
            .pointerInput(anchor) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!able) return@awaitEachGesture
                    anchor.touch.buttonDown(down.position - Offset(size.width / 2f, size.height / 2f))
                    try {
                        while (true) {
                            val ch = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            drawn = ch.position - down.position
                        }
                    } finally {
                        anchor.touch.up()
                        drawn = Offset.Zero
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                // it goes with the lift of the finger; what it opens is told in the same breath
                if (m.ready) m.go(1f)
                open()
            }
            .drawBehind {
                if (anchor.away) return@drawBehind
                val b = anchor.at ?: return@drawBehind
                val a = (anchor.now(density.density) ?: return@drawBehind).translate(-b.topLeft)
                val unit = POPUP_UNIT * density.density
                val r = min(a.width, a.height) / 2f
                val room = Rect(Offset(-size.width * 0.35f, -size.height * 0.35f), Size(size.width * 1.7f, size.height * 1.7f))
                val optics = popupGlass(dark, pane, r / unit, 0f).copy(shadow = 0f)
                drawKitGlass(parts, a.center, Size(a.width / 2f, a.height / 2f), unit, optics, page, dark, alpha = if (enabled) 1f else 0.42f, touch = anchor.touch, small = true, room = room, roomOptics = optics) { drawRect(page) }
                with(face) { draw(Grown(a, r), a, anchor.touch.press, 0f, if (enabled) ink else ink.copy(alpha = ink.alpha * 0.4f), null) }
            }
    )
}

/** A plate of the same glass, for the buttons that stand beside one that opens: round for one, a capsule for more. */
@Composable
internal fun GlassPlate(modifier: Modifier = Modifier, high: Dp = 40.dp, onFilm: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = onFilm || isDarkScheme()
    val pane = popupPane(onFilm)
    val page = if (onFilm) Color.Black else scheme.background
    val parts = rememberGlassParts(needsSoft = false, needsWide = false)
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Row(
        modifier
            .height(high)
            .graphicsLayer { val k = 1f + 0.04f * touch.press; scaleX = k; scaleY = k }
            .drawBehind {
                val unit = POPUP_UNIT * density
                val half = Size(size.width / 2f, size.height / 2f)
                val optics = popupGlass(dark, pane, min(half.width, half.height) / unit, 0f).copy(shadow = 0f)
                drawKitGlass(parts, Offset(half.width, half.height), half, unit, optics, page, dark, touch = touch, small = true) { drawRect(page) }
            }
            .pointerInput(touch) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touch.buttonDown(down.position - Offset(size.width / 2f, size.height / 2f))
                    try { while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit } finally { touch.up() }
                }
            },
        verticalAlignment = Alignment.CenterVertically, content = content
    )
}

/** A button on a [GlassPlate]. */
@Composable
internal fun PlateButton(
    icon: ImageVector, name: String, enabled: Boolean = true, size: Dp = 40.dp, glyph: Dp = 20.dp, tint: Color = LocalContentColor.current,
    /** Held, it goes on and on. */
    repeats: Boolean = false, onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val press = remember { MutableInteractionSource() }
    val again = remember { booleanArrayOf(false) }
    if (repeats && enabled) {
        val act by rememberUpdatedState(onClick)
        LaunchedEffect(press) {
            press.interactions.collectLatest { i ->
                if (i !is PressInteraction.Press) return@collectLatest
                again[0] = false
                delay(420)
                while (true) { again[0] = true; act(); delay(210) }
            }
        }
    }
    Box(
        Modifier.size(size, 40.dp).clickable(interactionSource = press, indication = null, enabled = enabled, role = Role.Button) {
            // the lift that ends a held press is not one more
            if (again[0]) again[0] = false
            else { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
        },
        contentAlignment = Alignment.Center
    ) { Icon(icon, name, Modifier.size(glyph), tint = if (enabled) tint else tint.copy(alpha = 0.32f)) }
}

/** How what opens lies: [up] over its button upwards where there is room, [centred] on it; as wide as [width] says for the room there is. */
@Immutable
internal class PopupLook(
    val up: Boolean = false,
    val centred: Boolean = false,
    val corner: Dp = 26.dp,
    /** How much of the page is dimmed behind it: little, so that what a small tool does is seen as it does it. */
    val dims: Float = 0.16f,
    /** Dark glass whatever the app's colours: over a film. */
    val onFilm: Boolean = false,
    /** What is on it comes a little larger than it is, along with the edge it is read from, and settles; not where the button's own face goes to a place in it. */
    val zooms: Boolean = true,
    val bounce: Float = 0.74f,
    val title: String = "",
    /**
     * 3.0.59: what stays as it is while this is open: the film a tool works on. This lies beside it, never over it, and may take all of
     * the room there is on its side.
     */
    val through: (() -> Kept?)? = null,
    /** 3.0.60: so much of the page's start has the app's own bar: it stays clear of that, where it need not be narrower for it. */
    val clear: Dp = 0.dp,
    val width: (DpSize) -> Dp
)

/** What stays to be [seen], and what stays to be [touched] (the film with its controls, which may be covered where there is no other room); in the window. */
@Immutable
internal class Kept(val seen: Rect, val touched: Rect)

/**
 * Of [all], the part on the side of [film] that [at] is on: under it, over it, or beside it; the largest that has it. 3.0.60: where that
 * is not [least] high, the largest there is: over the film of a phone held upright there is a strip only, which held a row and a half
 * of the tags.
 */
internal fun beside(all: Rect, film: Rect?, at: Offset?, gap: Float, least: Float = 0f): Rect {
    if (film == null || !film.overlaps(all)) return all
    val sides = listOf(
        Rect(all.left, film.bottom + gap, all.right, all.bottom), Rect(all.left, all.top, all.right, film.top - gap),
        Rect(film.right + gap, all.top, all.right, all.bottom), Rect(all.left, all.top, film.left - gap, all.bottom)
    ).filter { it.width > 0f && it.height > 0f }
    val area = { r: Rect -> r.width * r.height }
    val most = sides.maxByOrNull(area) ?: return all
    return sides.filter { at != null && it.contains(at) && (it.height >= least || it.height >= most.height) }.maxByOrNull(area) ?: most
}

/**
 * 3.0.58: the page of a [SlideStack] under the one that opens over it, for what is open on it and lies in the window's overlay, above
 * both: it goes with its page, and is covered with it. [away] 1: nothing covers it; 0: all of it is covered. Read as things are drawn.
 */
@Stable
internal class UnderPage(val from: Float, private val away: () -> Float, private val stands: () -> Boolean) {
    /** Where the pages are, in the window. */
    var at by mutableStateOf(Rect.Zero)
    /** A page is over it, or on its way there or back. */
    var covered by mutableStateOf(false)
    /** The one over it has been let go of and is on its way out: the way back is for this one again. */
    var leaves by mutableStateOf(false)
    /** The one over it stands in its place: nothing of this one is seen. */
    val hidden: Boolean get() = covered && stands()
    /** The tab both are in is the one shown. */
    var tab by mutableStateOf(true)
    val gone: Float get() = if (covered) (1f - away()).coerceIn(0f, 1f) else 0f
    /** How far the page has gone aside, px. */
    val shift: Float get() = -from * UNDER_SHIFT * at.width * gone
    /** What of the window the page over it has taken by now. */
    fun taken(): Rect {
        val w = at.width * gone
        return if (from < 0f) Rect(at.left, at.top, at.left + w, at.bottom) else Rect(at.right - w, at.top, at.right, at.bottom)
    }
}

/** How much of the way the page under goes with the one over it, and how dark it is under it. */
internal const val UNDER_SHIFT = 0.25f
internal fun underDims(dark: Boolean) = if (dark) 0.5f else 0.28f

/** The page this is on, where another may open over it. */
internal val LocalUnderPage = staticCompositionLocalOf<UnderPage?> { null }

/** How wide what is open may be here. */
internal val LocalPopupRoom = androidx.compose.runtime.compositionLocalOf { 360.dp }

/** The light of a press on what is open, wherever on it the press lands. */
internal val LocalPopupTouch = staticCompositionLocalOf<GlassTouch?> { null }

/**
 * What [anchor]'s button opens, while [visible]. [content] is laid out at its own size (its height up to the room there is) and may
 * change it: the glass goes over to the new one. It is made while the app is quiet and kept, laid out and out of sight, so that the
 * first frame after the finger lifts is already on its way. [stays]: a page that opens over the one it is on covers it, and it is
 * there when that one has gone.
 */
@Composable
internal fun GlassPopup(visible: Boolean, anchor: PopupAnchor, onDismiss: () -> Unit, look: PopupLook, stays: Boolean = false, content: @Composable () -> Unit) {
    val overlay = LocalShellOverlay.current
    val here = LocalTabShown.current
    val under = LocalUnderPage.current.takeIf { stays }
    // (covered by a page of its own tab, it is still there; only not to be touched)
    val tabShown = if (under != null && under.covered) under.tab else here
    val dismiss by rememberUpdatedState(onDismiss)
    val there = rememberUpdatedState(visible)
    val body by rememberUpdatedState(content)
    val how by rememberUpdatedState(look)
    val m = anchor.motion
    LaunchedEffect(tabShown) { if (!tabShown && visible && under?.covered != true) dismiss() }
    BackHandler(enabled = visible && (here || under != null && under.leaves && under.tab)) { dismiss() }
    val panel: @Composable () -> Unit = remember(anchor, under) { { PopupSurface(anchor, how, there, under, onDismiss = { dismiss() }) { body() } } }
    if (overlay != null) {
        var made by remember { mutableStateOf(false) }
        LaunchedEffect(overlay) { delay(700); Quiet.inTurn { made = true; withFrameNanos { }; withFrameNanos { } } }
        LaunchedEffect(visible, tabShown) { if (visible) made = true }
        val kept = made && (tabShown || under?.covered == true)
        DisposableEffect(overlay, kept) {
            if (kept) overlay.kept.add(panel)
            onDispose { overlay.kept.remove(panel) }
        }
    } else if (visible || m.up) panel()
    LaunchedEffect(visible) {
        if (visible) { while (!m.ready) withFrameNanos { }; m.go(1f) } else m.go(0f)
    }
}

/** A rounded piece of a layer, anywhere in it. */
private data class Cut(val rect: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(RoundRect(rect, CornerRadius(radius)))
}

@Composable
private fun PopupSurface(anchor: PopupAnchor, look: PopupLook, there: State<Boolean>, under: UnderPage?, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val m = anchor.motion
    // open, or on its way there, and no page over it: only then can it be touched and read
    val live = m.up && there.value && under?.covered != true
    m.bounce = look.bounce
    val scheme = MaterialTheme.colorScheme
    val isDark = isDarkScheme()
    val dark = look.onFilm || isDark
    val density = LocalDensity.current
    val backdrop = LocalBackdrop.current
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = false)
    // drawn once ahead as it will be when it is open, a 255th of it: the first time it opens nothing is left to be made on the way
    val early = rememberEarly()
    LaunchedEffect(m) {
        snapshotFlow { m.wakes }.collectLatest {
            var last = 0L
            // (as slow as the phone's own setting for movements has it; with none wanted, it is there at once)
            val pace = kotlin.coroutines.coroutineContext[MotionDurationScale]
            while (true) {
                val now = withFrameNanos { it }
                val slow = pace?.scaleFactor ?: 1f
                // (a frame that came late goes on from where the last one was, not past it)
                val dt = if (slow <= 0f) 4f else if (last == 0L) 1f / 120f / slow else ((now - last) / 1e9f / slow).coerceIn(0.0002f, 1f / 40f)
                last = now
                val away = m.up
                if (!m.step(dt)) {
                    // back on its button, which takes it in with a little light
                    if (away && !m.up) anchor.touch.choiceFlash(brief = true)
                    break
                }
            }
        }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val insets = WindowInsets.safeDrawing
    val corner = with(density) { look.corner.toPx() }
    val margin = with(density) { 8.dp.toPx() }
    // whether it opens downwards, settled as it opens and kept while it is open
    val below = remember { arrayOfNulls<Boolean>(1) }
    var room by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    /** Where something [w] by [h] lies, in this overlay's px. */
    fun spot(w: Float, h: Float): Rect {
        val a = anchor.at?.translate(-origin) ?: return Rect(room.center - Offset(w / 2, h / 2), Size(w, h))
        val left = when {
            look.centred -> a.center.x - w / 2f
            a.center.x <= room.center.x -> a.left
            else -> a.right - w
        }.coerceIn(room.left, max(room.left, room.right - w))
        val top = (if (below[0] != false) a.top else a.bottom - h).coerceIn(room.top, max(room.top, room.bottom - h))
        return Rect(Offset(left, top), Size(w, h))
    }
    fun glass(): Grown? {
        val a = anchor.now(density.density)?.translate(-origin) ?: return null
        if (m.width < 1f) return null
        return m.shape(a, spot(m.width, m.height), corner, anchor.row?.let { with(density) { it.toPx() } })
    }

    val page = if (look.onFilm) Color.Black else scheme.background
    val pane = popupPane(look.onFilm)
    val unit = POPUP_UNIT * density.density
    val blur = POPUP_BLUR / POPUP_UNIT
    val ink = if (look.onFilm) Color.White else scheme.onSurface
    /** The corner of what is laid out, [w] by [h], held where the glass grew from. */
    fun held(w: Float, h: Float): Offset {
        val at = spot(m.width, m.height)
        val a = anchor.at?.translate(-origin)
        val x = if (look.centred) at.center.x - w / 2f else if (a != null && a.center.x > room.center.x) at.right - w else at.left
        return Offset(x, if (below[0] != false) at.top else at.bottom - h)
    }
    /**
     * How what is laid out, [w] by [h], is seen on the glass [g]: a little larger than it is as it comes, and along with the edge it is
     * read from until that edge is in its place, so that the rows are seen from their first word on, however far the glass has to go.
     */
    fun laid(w: Float, h: Float, g: Grown?): Laid {
        val at = held(w, h)
        val a = anchor.at?.translate(-origin)?.center ?: at
        val far = ((m.t - Grow.CONTENT_ZOOM_FROM) / (1f - Grow.CONTENT_ZOOM_FROM)).coerceIn(0f, 1f)
        val from = Offset(if (look.centred) a.x.coerceIn(at.x, at.x + w) else if (rtl) at.x + w else at.x, a.y.coerceIn(at.y, at.y + h))
        val rides = if (!look.zooms || look.centred || g == null) 0f else if (rtl) min(0f, g.rect.right - (at.x + w)) else max(0f, g.rect.left - at.x)
        return Laid(at, from, if (look.zooms) 1f + Grow.CONTENT_ZOOM * (1f - far).pow(1.5f) else 1f, rides)
    }
    /** Whether a finger at [p] on what is laid out, [w] by [h], is where the button is. */
    fun onButton(p: Offset, w: Float, h: Float): Boolean {
        val l = laid(w, h, glass())
        return anchor.at?.translate(-origin)?.inflate(with(density) { 6.dp.toPx() })?.contains(l.at + p + Offset(l.rides, 0f)) == true
    }

    val wide = with(density) { room.width.toDp() }
    CompositionLocalProvider(LocalPopupTouch provides touch, LocalContentColor provides ink, LocalPopupRoom provides if (wide > 0.dp) wide else 360.dp) {
        Layout(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { if (it.isAttached) origin = it.positionInRoot() }
                // (kept ahead and shut, it is not there for whoever reads the screen either)
                .then(if (live) Modifier.semantics { if (look.title.isNotEmpty()) paneTitle = look.title }.then(if (look.through != null) Modifier else Modifier.pointerInput(Unit) { detectTapGestures { if (m.open) onDismiss() } }) else Modifier.clearAndSetSemantics { })
                .drawBehind {
                    // the page behind it dimmed; not one that comes over them both
                    if (!anchor.away || look.dims <= 0f) return@drawBehind
                    val gone = under?.gone ?: 0f
                    if (gone >= 1f) return@drawBehind
                    val black = Color.Black.copy(alpha = look.dims * m.t.coerceIn(0f, 1f) * (1f - gone))
                    if (gone <= 0f) drawRect(black)
                    else under!!.taken().translate(-origin).let { t -> clipRect(t.left, t.top, t.right, t.bottom, ClipOp.Difference) { drawRect(black) } }
                }
                .then(
                    if (under == null) Modifier else Modifier.graphicsLayer {
                        val gone = under.gone
                        if (gone <= 0f) return@graphicsLayer
                        if (gone >= 1f) { alpha = 0f; return@graphicsLayer }
                        translationX = under.shift
                        val t = under.taken().translate(-origin)
                        clip = true
                        shape = Cut((if (under.from < 0f) Rect(t.right, 0f, size.width, size.height) else Rect(0f, 0f, t.left, size.height)).translate(Offset(-under.shift, 0f)), 0f)
                    }.drawWithContent {
                        drawContent()
                        // as dark as the page it is on
                        val gone = under.gone
                        if (gone > 0f && anchor.away) glass()?.let { g -> drawRoundRect(Color.Black.copy(alpha = underDims(isDark) * gone), g.rect.topLeft, g.rect.size, CornerRadius(g.radius)) }
                    }
                )
                .drawBehind {
                    if (!anchor.away) {
                        if (!early.now || m.width < 1f) return@drawBehind
                        val all = spot(m.width, m.height)
                        val optics = popupGlass(dark, pane, corner / unit, blur)
                        drawKitGlass(parts, all.center, Size(all.width / 2f, all.height / 2f), unit, optics, page, dark, alpha = early.light, touch = touch, room = all.inflate(12.dp.toPx()), roomOptics = optics) { if (backdrop != null) backdrop.drawAt(this, origin) else drawRect(page) }
                        return@drawBehind
                    }
                    val t = m.t.coerceIn(0f, 1f)
                    val g = glass() ?: return@drawBehind
                    val a = anchor.now(density.density)?.translate(-origin) ?: return@drawBehind
                    // the room it may take on its way, so that its layer is one and the same from first to last
                    val end = spot(m.width, m.height)
                    val over = Offset(end.width * 0.07f + 12.dp.toPx(), end.height * 0.07f + 12.dp.toPx())
                    val all = Rect(min(a.left, end.left) - over.x, min(a.top, end.top) - over.y, max(a.right, end.right) + over.x, max(a.bottom, end.bottom) + over.y)
                    val look1 = popupGlass(dark, pane, corner / unit, blur)
                    drawKitGlass(
                        parts, g.rect.center, Size(g.rect.width / 2f, g.rect.height / 2f), unit,
                        popupGlass(dark, pane, g.radius / unit, blur).copy(shadow = look1.shadow * smoothstep(0f, 0.6f, t)),
                        page, dark, alpha = m.opaque, touch = if (touch.active) touch else anchor.touch, room = all, roomOptics = look1
                    ) { if (backdrop != null) backdrop.drawAt(this, origin + Offset(under?.shift ?: 0f, 0f)) else drawRect(page) }
                    anchor.face?.let { with(it) { draw(g, a, anchor.touch.press, t, m.opaque.let { o -> if (o >= 1f) ink else ink.copy(alpha = ink.alpha * o) }, anchor.rows.Seen(laid(m.width, m.height, g))) } }
                },
            content = {
                // (all about what stays to be touched, a touch shuts this)
                if (look.through != null) repeat(4) { Box(if (live) Modifier.pointerInput(Unit) { detectTapGestures { if (m.open) onDismiss() } } else Modifier) }
                Box(
                    Modifier
                        .graphicsLayer {
                            if (!m.up) { alpha = early.light; clip = true; shape = Cut(Rect(Offset.Zero, size), corner); return@graphicsLayer }
                            val g = glass()
                            alpha = m.content
                            if (g != null) {
                                val l = laid(size.width, size.height, g)
                                translationX = l.rides
                                clip = true; shape = Cut(g.rect.translate(-l.at - Offset(l.rides, 0f)), g.radius)
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures { } }
                        .pointerInput(anchor) {
                            // two touches on the button, one after the other: the second does not choose what has come to lie there
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (!m.fresh || !onButton(down.position, size.width.toFloat(), size.height.toFloat())) return@awaitEachGesture
                                down.consume()
                                while (awaitPointerEvent(PointerEventPass.Initial).changes.onEach { it.consume() }.any { it.pressed }) Unit
                            }
                        }
                        .pointerInput(touch) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                touch.surfaceDown(down.position - Offset(size.width / 2f, size.height / 2f))
                                try { while (awaitPointerEvent().changes.any { it.pressed }) Unit } finally { touch.up() }
                            }
                        }
                ) {
                    Box(
                        Modifier.graphicsLayer {
                            val l = laid(size.width, size.height, null)
                            transformOrigin = TransformOrigin((l.from.x - l.at.x) / size.width.coerceAtLeast(1f), (l.from.y - l.at.y) / size.height.coerceAtLeast(1f))
                            scaleX = l.zoom; scaleY = l.zoom
                            val soft = if (!m.up) (if (early.now) 4.dp.toPx() else 0f) else m.content.let { if (it > 0f && it < 1f) 8.dp.toPx() * (1f - it) else 0f }
                            renderEffect = if (soft > 1.5f && GlassShader.available) BlurEffect(soft, soft, TileMode.Decal) else null
                        }.onPlaced { anchor.rows.on(it) }
                    ) { CompositionLocalProvider(LocalPopupRows provides anchor.rows) { content() } }
                    // on its way back (and drawn ahead) nothing in it takes a touch: a finger that comes down where the button is means the button
                    if (!live && (m.up || early.now)) Box(
                        Modifier.matchParentSize().pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val on = onButton(down.position, size.width.toFloat(), size.height.toFloat())
                                if (waitForUpOrCancellation() != null && on) anchor.again()
                            }
                        }
                    )
                }
            }
        ) { measurables, c ->
            val l = insets.getLeft(this, layoutDirection); val r = insets.getRight(this, layoutDirection)
            val a = anchor.at?.translate(-origin)
            val kept = look.through?.invoke()
            val film = kept?.seen?.translate(-origin)
            fun space(clear: Float): Rect {
                val all = Rect((if (rtl) l.toFloat() else max(l.toFloat(), clear)) + margin, insets.getTop(this) + margin * 0.5f, c.maxWidth - (if (rtl) max(r.toFloat(), clear) else r.toFloat()) - margin, c.maxHeight - insets.getBottom(this) - margin)
                return beside(all, film, a?.center, margin, 320.dp.toPx())
            }
            fun wide(of: Rect) = look.width(DpSize(of.width.toDp(), of.height.toDp())).toPx().coerceAtMost(of.width)
            // clear of the app's own bar at the side, where it is as wide there
            val now = space(0f).let { whole -> if (look.clear <= 0.dp) whole else space(look.clear.toPx()).takeIf { wide(it) >= wide(whole) - 0.5f } ?: whole }
            if (room != now) room = now
            val downwards = if (a == null || film != null) now.height else now.bottom - a.top.coerceAtLeast(now.top)
            val upwards = if (a == null || film != null) now.height else a.bottom.coerceAtMost(now.bottom) - now.top
            val w = wide(now).roundToInt().coerceAtLeast(1)
            val most = max(downwards, upwards).coerceAtLeast(1f)
            val p = measurables.last().measure(Constraints(minWidth = w, maxWidth = w, maxHeight = most.roundToInt()))
            val about = if (measurables.size == 1) emptyList() else {
                val f = kept?.touched?.translate(-origin) ?: Rect.Zero
                listOf(Rect(0f, 0f, c.maxWidth.toFloat(), f.top), Rect(0f, f.bottom, c.maxWidth.toFloat(), c.maxHeight.toFloat()), Rect(0f, f.top, f.left, f.bottom), Rect(f.right, f.top, c.maxWidth.toFloat(), f.bottom))
                    .mapIndexed { k, q -> q to measurables[k].measure(Constraints.fixed(q.width.roundToInt().coerceAtLeast(0), q.height.roundToInt().coerceAtLeast(0))) }
            }
            if (below[0] == null || !m.up) below[0] = when {
                look.up -> p.height > upwards && downwards > upwards
                else -> p.height <= downwards || downwards >= upwards
            }
            m.sized(p.width.toFloat(), p.height.toFloat())
            val right = a != null && a.center.x > now.center.x
            if (anchor.byRight != right) anchor.byRight = right
            if (anchor.byTop != (below[0] != false)) anchor.byTop = below[0] != false
            layout(c.maxWidth, c.maxHeight) {
                // out of sight, or under a page, it is kept as it is laid out, and nothing of it can be touched
                if (!m.up && !early.now || under?.hidden == true) return@layout
                if (m.up) for ((q, box) in about) box.place(q.left.roundToInt(), q.top.roundToInt())
                val at = held(p.width.toFloat(), p.height.toFloat())
                p.place(at.x.roundToInt(), at.y.roundToInt())
            }
        }
    }
}
