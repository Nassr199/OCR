package com.abdulrahman.hardsubocr.ui

import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.data.PLAYER_SUB_SIZE
import com.abdulrahman.hardsubocr.data.PLAYER_SUB_Y
import com.abdulrahman.hardsubocr.data.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================================ the player's parts
//
// 3.0.29: what the editor and the region screen share of the mpv player — the picture at its own shape,
// the subtitle on it (moved with a finger, sized with two), the seek bar (the picture follows the finger)
// and the transport.

/** A player for a place on the screen, or why there is none (no mpv on this device, say). */
@Stable
class PlayerSlot(made: MpvPlayer?, why: String?) {
    private var made by mutableStateOf(made)
    private var why by mutableStateOf(why)
    /** 3.0.55: mpv is made away from the screen's thread: that it cannot run here is known a moment later. */
    val player: MpvPlayer? get() = made?.takeIf { it.failed == null }
    val problem: String? get() = why ?: made?.failed
    internal fun begin(ctx: android.content.Context) { val (p, no) = MpvPlayer.create(ctx); made = p; why = no }
    /** The player is let go; the place stays, for another ([begin]). */
    fun release() { made?.release(); made = null }
}

/** [from]: where in the video it opens, in seconds, asked for when it is opened. */
@Composable
fun rememberPlayer(uri: Uri?, from: () -> Double = { 0.0 }): PlayerSlot? {
    if (uri == null) return null
    val ctx = LocalContext.current
    val slot = remember {
        val (p, why) = MpvPlayer.create(ctx)
        PlayerSlot(p, why)
    }
    DisposableEffect(slot) { onDispose { slot.release() } }
    LaunchedEffect(slot, uri) { slot.player?.load(uri, from()) }
    return slot
}

/**
 * 3.0.55: the player of a page that is made before it is asked for ([SlideStack]): there while that page is the one shown, from
 * when it has come to its place (a decoder and a picture's output opened on its way in took steps from its motion), and let go
 * when it has gone. Apart from the page, so that the page is not made over again for it: only what shows the player is.
 */
@Composable
fun PlayerWhileShown(slot: PlayerSlot, uri: Uri?, from: () -> Double) {
    val ctx = LocalContext.current
    val here = LocalTabShown.current
    val stands = LocalPageStands.current
    LaunchedEffect(slot, here, uri) {
        if (!here || uri == null) return@LaunchedEffect
        snapshotFlow { stands.value }.first { it }
        slot.begin(ctx)
        slot.player?.load(uri, from())
    }
    DisposableEffect(slot, here, uri) { onDispose { slot.release() } }
}

/**
 * 3.0.64: the film's texture in a [TextureView], which says of each picture as it comes ([came]), on the screen's thread: the view draws it in the
 * next turn of the screen, and what is changed at that word is drawn in the same turn.
 */
internal class FilmTexture(private val came: () -> Unit) : SurfaceTexture(false) {
    override fun setOnFrameAvailableListener(listener: OnFrameAvailableListener?, handler: android.os.Handler?) =
        super.setOnFrameAvailableListener(listener?.let { l -> OnFrameAvailableListener { came(); l.onFrameAvailable(it) } }, handler)
}

/**
 * The picture, as large as fits the space it is given at the video's own shape (16:9 until mpv knows
 * it), with [content] over it in the picture's own box: what is drawn there sits on the video itself.
 */
@Composable
fun VideoBox(
    slot: PlayerSlot?,
    modifier: Modifier = Modifier,
    fallbackAspect: Float = 16f / 9f,
    shape: Shape = RoundedCornerShape(18.dp),
    onView: ((TextureView?) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val player = slot?.player
    val aspect = (player?.aspect?.takeIf { it > 0f } ?: fallbackAspect).coerceIn(0.3f, 4f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w: Dp
        val h: Dp
        if (constraints.hasBoundedHeight && maxWidth / aspect > maxHeight) { h = maxHeight; w = maxHeight * aspect }
        else { w = maxWidth; h = maxWidth / aspect }
        // video pixels are never mirrored: the picture and what is on it are laid out left to right
        androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(Modifier.size(w, h).clip(shape).background(Color.Black)) {
                if (player != null && !player.pretends) {
                    // the screen stays lit while the film plays. Said a moment after it goes on, and taken back a while after it
                    // stops: the window is laid out anew for it, and the film's first pictures are not to wait for that
                    var lit by remember(player) { mutableStateOf(false) }
                    LaunchedEffect(player, player.paused) { delay(if (player.paused) 15_000 else 1_200); lit = !player.paused }
                    DisposableEffect(player) { onDispose { onView?.invoke(null) } }
                    AndroidView(
                        factory = { c ->
                            TextureView(c).apply {
                                onView?.invoke(this)
                                isOpaque = false
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    var surface: Surface? = null
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, sw: Int, sh: Int) {
                                        // (its own in place of the view's: that one is let go by the view)
                                        val film = FilmTexture(player::pictured).apply { setDefaultBufferSize(sw, sh) }
                                        setSurfaceTexture(film)
                                        surface = Surface(film).also { player.attach(it) }
                                        player.resize(sw, sh)
                                    }
                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, sw: Int, sh: Int) = player.resize(sw, sh)
                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        // see MpvPlayer.viewGone: no change of mpv's output on the screen's thread here
                                        surface?.let { player.viewGone(it) }
                                        surface = null
                                        return true
                                    }
                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = player.drawn()
                                }
                            }
                        },
                        // (a layer of its own: a new picture of the film is drawn anew alone, not the subtitle and the rest over it too)
                        modifier = Modifier.fillMaxSize().graphicsLayer(),
                        update = { it.keepScreenOn = lit }
                    )
                }
                content()
                val note = slot?.problem ?: player?.error
                if (note != null) {
                    Text(note, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                }
            }
        }
    }
}

// ============================================================================ the subtitle on the video

/** Its smallest and largest size, as shares of the video's height. */
private const val SUB_MIN = 0.02f
private const val SUB_MAX = 0.45f

/**
 * Where the subtitle sits on the video and how large it is: [size] a share of the video's height (its
 * letters' em), [x] and [y] the middle of its bottom edge as shares of the video's width and height.
 * Kept in the settings when a gesture ends.
 */
@Stable
class SubtitleLook(private val s: Settings) {
    var size by mutableFloatStateOf(s.playerSubSize.coerceIn(SUB_MIN, SUB_MAX))
    var x by mutableFloatStateOf(s.playerSubX.coerceIn(0f, 1f))
    var y by mutableFloatStateOf(s.playerSubY.coerceIn(0.05f, 1f))
    /** A gesture is on it now, or ended a moment ago (the guides and the size label show). */
    var adjusting by mutableStateOf(false)
    private var rawX = x

    val isDefault: Boolean get() = abs(size - PLAYER_SUB_SIZE) < 0.0005f && abs(x - 0.5f) < 0.0005f && abs(y - PLAYER_SUB_Y) < 0.0005f

    internal fun begin() { rawX = x; adjusting = true }

    /** Moves by a share of the width and height; the middle holds the subtitle a little (true when it lands there). */
    internal fun move(dx: Float, dy: Float): Boolean {
        val was = x == 0.5f
        rawX = (rawX + dx).coerceIn(0f, 1f)
        x = if (abs(rawX - 0.5f) < 0.018f) 0.5f else rawX
        y = (y + dy).coerceIn(0.05f, 1f)
        return !was && x == 0.5f
    }

    internal fun scale(by: Float) { size = (size * by).coerceIn(SUB_MIN, SUB_MAX) }

    fun save() { s.playerSubSize = size; s.playerSubX = x; s.playerSubY = y }

    fun reset() { size = PLAYER_SUB_SIZE; x = 0.5f; y = PLAYER_SUB_Y; rawX = x; save() }
}

/**
 * The subtitle drawn over the video, as Subtitle Edit previews it (bold white, a black outline and a
 * soft shadow; 3.0.38: each line as it is in the file, laid out from the left as players and Subtitle
 * Edit's mpv preview lay it out — nothing added to it — so a line needing a right-to-left fix shows it;
 * in «Right-to-left mode» ([rtl]) a line with right-to-left letters in a right-to-left embedding,
 * FixRtlViaUnicodeChars, as Subtitle Edit's preview does in that mode),
 * where [look] puts it. With [editable]: a finger on the subtitle moves it, two fingers anywhere on the
 * video size it (and move it), without limit in steps; a tap elsewhere is [onTap]. While it is being
 * adjusted and nothing is shown at this time, [ghost] stands in for it. 3.0.51: [top], the lines of this moment written
 * for the top of the picture ({\an8}), there in the same size, as far from its edge as the others are from the bottom's.
 * 3.0.56: a finger that stays on the picture itself takes its time ([hand]) and goes over it frame by frame; [sides]: a second tap
 * at the picture's left (-1) or right (1) — with it, a tap there waits a moment for it. [covered]: how much of the picture's
 * bottom (px, of a picture so high) lies under the player's controls: the subtitle stands above them.
 */
@Composable
fun BoxScope.SubtitleLayer(
    text: String?, look: SubtitleLook, editable: Boolean, ghost: String?, onTap: () -> Unit, rtl: Boolean = false, top: String? = null,
    /** 3.0.61: the lines written for the middle of the picture ({\an5}): the texts of the picture itself. */
    middle: String? = null,
    hand: TimeHand? = null, sides: ((Int) -> Unit)? = null, covered: (Float) -> Float = { 0f },
    /** 3.0.59: the lines here are the app's own to place and size; not those of a script, which says that itself. */
    own: Boolean = true
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    // where the subtitle was placed last (written while laying out, read by the gestures)
    val placed = remember { RectRef() }
    val tap by rememberUpdatedState(onTap)
    val side by rememberUpdatedState(sides)
    // the guides stay a moment after the fingers leave
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(touching) {
        if (!touching && look.adjusting) { delay(1600); look.adjusting = false }
    }
    val shown = text?.takeIf { it.isNotBlank() } ?: if (own && look.adjusting) ghost else null

    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .pointerInput(editable, own, hand) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val reach = 22.dp.toPx()
                    val b = placed.rect
                    val onSub = editable && own && b != Rect.Zero && b.inflate(reach).contains(down.position)
                    var gone = false
                    if (hand != null && editable && !onSub && !down.isConsumed) {
                        // on the picture itself: a finger that stays takes the film's time
                        var at = down
                        var other = false
                        when (meant(down, after = 190, rests = { hand.mayHold() }) { at = it; if (it.isConsumed) other = true }) {
                            Means.STAYS -> if (!other) {
                                var now = at.uptimeMillis
                                hand.holds(at.position.x, now, at.position.y)
                                try { follow(hand, down.id, at.position.x, now) { now = it } } finally { hand.up(now) }
                                return@awaitEachGesture
                            }
                            Means.LIFTS -> { if (!other) tapped(at.position.x / w, side, tap); return@awaitEachGesture }
                            Means.GOES -> gone = true
                            Means.MORE -> {}
                        }
                    }
                    var moved = gone
                    var two = false
                    var started = false
                    fun start() {
                        if (!started) { started = true; touching = true; look.begin(); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    }
                    var taken = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        // a button over the video (the size label's «الأصل») took this touch
                        if (!started && ev.changes.any { it.isConsumed }) taken = true
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2 && editable && own) {
                            two = true; moved = true
                            start()
                            val zoom = ev.calculateZoom()
                            val pan = ev.calculatePan()
                            look.scale(zoom)
                            if (look.move(pan.x / w, pan.y / h)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            ev.changes.forEach { it.consume() }
                        } else {
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: pressed.first()
                            if (!moved && (c.position - down.position).getDistance() > slop) moved = true
                            if (moved && onSub && !two) {
                                start()
                                val d = c.positionChange()
                                if (look.move(d.x / w, d.y / h)) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                c.consume()
                            }
                        }
                    }
                    if (started) { look.save(); touching = false }
                    else if (!moved && !taken) tap()
                }
            }
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        if (own && look.adjusting) {
            // the middle line and the safe area, faint
            Canvas(Modifier.matchParentSize()) {
                val c = Color.White.copy(alpha = 0.35f)
                drawLine(c, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.dp.toPx())
                val m = size.width * 0.05f
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(m, size.height * 0.05f), Size(size.width - 2 * m, size.height * 0.9f), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
        }
        val fontPx = look.size * hPx
        val fontSp = with(density) { fontPx.toSp() }
        // the subtitle in the phone's own font, as a player shows it (not the app's Thmanyah)
        val base = TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Default,
            fontSize = fontSp, lineHeight = 1.18.em, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            textDirection = if (rtl) TextDirection.Content else TextDirection.Ltr, platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
        val letters: @Composable (String) -> Unit = { t ->
            val display = remember(t, rtl) { subtitleText(if (rtl && Rtl.hasRtlLetter(t)) Rtl.embed(t) else t) }
            Text(
                display,
                style = base.copy(
                    color = Color.Black,
                    drawStyle = Stroke(width = fontPx * 0.13f, join = StrokeJoin.Round),
                    shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(fontPx * 0.05f, fontPx * 0.06f), fontPx * 0.08f)
                )
            )
            Text(display, style = base.copy(color = Color.White))
        }
        if (!top.isNullOrBlank()) Layout(content = { Box { letters(top) } }, modifier = Modifier.matchParentSize()) { measurables, cons ->
            val p = measurables.first().measure(Constraints(maxWidth = (wPx * 0.94f).roundToInt().coerceAtLeast(1)))
            layout(cons.maxWidth, cons.maxHeight) {
                val px = (wPx - p.width) / 2f
                val py = ((1f - look.y).coerceIn(0.02f, 0.12f) * hPx).coerceAtMost((hPx - p.height).coerceAtLeast(0f))
                p.place(px.roundToInt(), py.roundToInt())
            }
        }
        if (!middle.isNullOrBlank()) Layout(content = { Box { letters(middle) } }, modifier = Modifier.matchParentSize()) { measurables, cons ->
            val p = measurables.first().measure(Constraints(maxWidth = (wPx * 0.94f).roundToInt().coerceAtLeast(1)))
            layout(cons.maxWidth, cons.maxHeight) { p.place(((wPx - p.width) / 2f).roundToInt(), ((hPx - p.height) / 2f).coerceAtLeast(0f).roundToInt()) }
        }
        if (shown != null) {
            val ghostly = text.isNullOrBlank()
            Layout(
                content = {
                    Box {
                        letters(shown)
                        if (look.adjusting) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .border(1.dp, Color.White.copy(alpha = if (ghostly) 0.45f else 0.7f), RoundedCornerShape(6.dp))
                            )
                        }
                    }
                },
                modifier = Modifier.matchParentSize().alpha(if (ghostly) 0.6f else 1f)
            ) { measurables, cons ->
                val p = measurables.first().measure(Constraints(maxWidth = (wPx * 0.94f).roundToInt().coerceAtLeast(1)))
                layout(cons.maxWidth, cons.maxHeight) {
                    val px = (look.x * wPx - p.width / 2f).coerceIn(0f, (wPx - p.width).coerceAtLeast(0f))
                    val under = if (look.adjusting) 0f else covered(hPx)
                    val low = if (under > 0f) minOf(look.y * hPx, hPx - under - 6.dp.toPx()) else look.y * hPx
                    val py = (low - p.height).coerceIn(0f, (hPx - p.height).coerceAtLeast(0f))
                    placed.rect = Rect(px, py, px + p.width, py + p.height)
                    p.place(px.roundToInt(), py.roundToInt())
                }
            }
        } else placed.rect = Rect.Zero

        // the size, and a way back to where it started, while it is being adjusted
        AnimatedVisibility(own && look.adjusting, Modifier.align(Alignment.TopCenter).padding(top = 8.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "⁨الحجم ${String.format(Locale.US, "%.1f", look.size * 100)}٪⁩",
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "الأصل", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !look.isDefault) { look.reset(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private class RectRef { var rect: Rect = Rect.Zero }

/** A tap at [at] of the picture's width. Where the sides mean something ([sides]), one there is waited for a moment: a second one is no tap but that. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.tapped(at: Float, sides: ((Int) -> Unit)?, tap: () -> Unit) {
    fun sideOf(x: Float) = if (x < 0.3f) -1 else if (x > 0.7f) 1 else 0
    val side = sideOf(at)
    if (sides == null || side == 0) { tap(); return }
    var more = 0
    while (true) {
        val next = withTimeoutOrNull(if (more == 0) 250L else 650L) { awaitFirstDown(requireUnconsumed = false) } ?: break
        val same = sideOf(next.position.x / size.width.coerceAtLeast(1)) == side
        while (awaitPointerEvent().changes.any { it.pressed }) Unit
        if (!same) break
        more++
        sides(side)
    }
    if (more == 0) tap()
}

/** SubRip text as styled text: <i>, <b>, <u> kept; other tags and ASSA override blocks dropped. */
internal fun subtitleText(src: String): AnnotatedString = buildAnnotatedString {
    var italic = 0; var bold = 0; var under = 0
    var k = 0
    val s = src.replace("\r\n", "\n").replace('\r', '\n').replace("\\N", "\n").replace("\\n", "\n")
    while (k < s.length) {
        val c = s[k]
        if (c == '<') {
            val close = s.indexOf('>', k)
            if (close > k) {
                val tag = s.substring(k + 1, close).trim().lowercase(Locale.ROOT)
                when {
                    tag == "i" -> italic++; tag == "/i" -> italic = (italic - 1).coerceAtLeast(0)
                    tag == "b" -> bold++; tag == "/b" -> bold = (bold - 1).coerceAtLeast(0)
                    tag == "u" -> under++; tag == "/u" -> under = (under - 1).coerceAtLeast(0)
                }
                k = close + 1; continue
            }
        }
        if (c == '{' && k + 1 < s.length && s[k + 1] == '\\') {
            val close = s.indexOf('}', k)
            if (close > k) { k = close + 1; continue }
        }
        if (italic > 0 || bold > 0 || under > 0) {
            withStyle(
                SpanStyle(
                    fontStyle = if (italic > 0) FontStyle.Italic else null,
                    fontWeight = if (bold > 0) FontWeight.Black else null,
                    textDecoration = if (under > 0) TextDecoration.Underline else null
                )
            ) { append(c) }
        } else append(c)
        k++
    }
}

private inline fun AnnotatedString.Builder.withStyle(style: SpanStyle, block: AnnotatedString.Builder.() -> Unit) {
    val i = pushStyle(style)
    try { block() } finally { pop(i) }
}

// ============================================================================ the lines on a bar

/** The lines of a subtitle as fractions of a video [duration] s long: (from, to) for each that starts inside it, flat, and its index. */
@Stable
class LineSpans(private val v: FloatArray, private val idx: IntArray) {
    val indices: IntRange get() = 0 until v.size
    val count: Int get() = idx.size
    fun isNotEmpty() = v.isNotEmpty()
    fun from(k: Int) = v[k]
    fun to(k: Int) = v[k + 1]
    fun index(k: Int) = idx[k / 2]
}

internal fun lineSpans(entries: List<SubEntry>, duration: Double): LineSpans {
    if (entries.isEmpty() || duration <= 0) return LineSpans(FloatArray(0), IntArray(0))
    val ms = duration * 1000
    val v = ArrayList<Float>(entries.size * 2)
    val idx = ArrayList<Int>(entries.size)
    for ((k, e) in entries.withIndex()) {
        if (e.startMs >= ms || e.endMs <= 0) continue
        v.add((e.startMs.coerceAtLeast(0) / ms).toFloat()); v.add((minOf(e.endMs.toDouble(), ms) / ms).toFloat())
        idx.add(k)
    }
    return LineSpans(v.toFloatArray(), idx.toIntArray())
}

/** How many lines start at or after the video's end (a subtitle longer than the video, or of another video). */
internal fun linesAfterEnd(entries: List<SubEntry>, duration: Double): Int =
    if (duration <= 0) 0 else entries.count { it.startMs >= duration * 1000 }

/** The video's clock, recomposed alone as the video plays; its digits of one width, so it does not shake as it runs. */
@Composable
fun VideoClock(seconds: () -> Double, color: Color, size: androidx.compose.ui.unit.TextUnit = 13.sp) {
    Text(
        videoClock(seconds()), color = color, maxLines = 1,
        style = TextStyle(fontSize = size, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    )
}

/** 00:08:15.550 (the video's own clock, as Subtitle Edit shows it). */
internal fun videoClock(seconds: Double): String {
    val ms = (seconds * 1000).toLong().coerceAtLeast(0)
    val h = ms / 3_600_000
    val m = ms / 60_000 % 60
    val s = ms / 1000 % 60
    val r = ms % 1000
    return String.format(Locale.US, "%02d:%02d:%02d.%03d", h, m, s, r)
}

/**
 * A round transport button; [main] is the larger, filled one (play / pause). Material's own icon
 * buttons (filled and tonal): custom ones drew without their circle in the editor on the emulator.
 */
@Composable
fun TransportButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    main: Boolean = false,
    size: Dp = if (main) 48.dp else 40.dp,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val glyph: @Composable () -> Unit = { androidx.compose.material3.Icon(icon, label, Modifier.size(if (main) 26.dp else 22.dp)) }
    if (main) {
        androidx.compose.material3.FilledIconButton(
            onClick = onClick, enabled = enabled, modifier = Modifier.size(size),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = scheme.primary, contentColor = scheme.onPrimary,
                disabledContainerColor = scheme.primary.copy(alpha = 0.35f), disabledContentColor = scheme.onPrimary.copy(alpha = 0.7f)
            ),
            content = glyph
        )
    } else {
        androidx.compose.material3.FilledTonalIconButton(
            onClick = onClick, enabled = enabled, modifier = Modifier.size(size),
            colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = scheme.onSurface.copy(alpha = 0.08f), contentColor = scheme.onSurface,
                disabledContainerColor = scheme.onSurface.copy(alpha = 0.04f), disabledContentColor = scheme.onSurface.copy(alpha = 0.38f)
            ),
            content = glyph
        )
    }
}
