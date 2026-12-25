package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Reel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ============================================================================ the time of a video, under a finger
//
// 3.0.55: a strip of the whole video with a playhead on it. A finger moves the playhead, and the picture follows. Held still
// for a moment, the strip opens up around the playhead until it is a few seconds long, a mark for every frame: the same
// movement of the finger is now fractions of a second, and the picture goes frame by frame, forward and back, out of memory
// (video/FrameReel.kt) — nothing is decoded anew under the finger, so nothing is waited for and no frame is left out.
// Let go, the playhead stands on a frame, and the player shows that very frame at its full size.

/** The frames around a moment, as the time strip asks for them ([com.abdulrahman.hardsubocr.video.FrameReel]). */
interface NearFrames {
    /** Why there are none to be had on this device. */
    val failed: String?
    /** All that are here, in order. */
    val shots: List<Reel.Shot<ImageBitmap>>
    fun at(us: Long): Reel.Shot<ImageBitmap>?
    fun nearest(us: Long, within: Long): Reel.Shot<ImageBitmap>?
    fun beside(us: Long, forward: Boolean): Reel.Shot<ImageBitmap>?
    fun want(at: Long, from: Long, to: Long)
    fun rest()
    /** The page has gone, or the app: nothing is held for it. */
    fun pause() {}
}

/**
 * The hand on a video's time: where the playhead is, whether the strip shows the whole video or a few seconds of it, and what
 * the player and the frames in memory are asked for. All of it on the screen's thread, and none of it waits for anything.
 */
@Stable
class TimeHand(
    private val scope: CoroutineScope,
    private val slot: PlayerSlot?,
    val frames: NearFrames?,
    /** Where the video stands (µs) while no hand is on its time. */
    private val stands: () -> Long,
    /** Shows the frame at a time (µs) where there is no player. */
    private val still: (Long) -> Unit,
    /** Felt in the hand: true, strongly (the strip opened); false, a frame passed. */
    private val felt: (Boolean) -> Unit
) {
    private val player: MpvPlayer? get() = slot?.player

    var length by mutableLongStateOf(0L)
    var frame by mutableLongStateOf(41_708L)

    /** A finger is on the strip. */
    var held by mutableStateOf(false); private set
    /** The strip shows a few seconds, frame by frame. */
    var fine by mutableStateOf(false); private set
    /** Where the hand has put the playhead (µs); -1: it is where the video is. */
    private var put by mutableLongStateOf(-1L)
    /** The few seconds shown: from [from], [span] long. */
    var from by mutableLongStateOf(0L); private set
    var span by mutableLongStateOf(1L); private set
    /** 0: the whole video; 1: the few seconds. */
    val open = Animatable(0f)
    /** How far (px) the playhead still is from its place, on its way there. */
    private val lag = Animatable(0f)

    private var width = 1f
    private var density = 1f
    private var fingerX = 0f
    private var anchorX = 0f
    private var anchorUs = 0.0
    private var moved = false
    private var resume = false
    private var closing: Job? = null
    /** The strip moves on by itself on a side only once the finger has gone that way. */
    private var toLeft = false
    private var toRight = false
    private var enteredX = 0f

    /** The time of the finger's last word (ms). */
    private var ms = 0L
    /** The frame under the playhead: which, since when; and the one before it. */
    private var on = -1L
    private var onSince = 0L
    private var was = -1L
    private var wasSince = 0L

    /** The frame the player was asked for last, exactly. */
    private var asked by mutableLongStateOf(-1L)

    val now: Long get() = put.let { if (it >= 0) it else stands() }
    /** The hand is on the time, or its last word is still on its way to the player. */
    val busy: Boolean get() = put >= 0

    // a frame's time as the player tells it and as the file does may differ in the last digit
    private fun shot(us: Long) = frames?.at(us + 1_000)

    /** The time of the frame shown: what a clock shows of [now]. */
    val shown: Long get() = now.let { t -> if (put >= 0) shot(t)?.us ?: t else t }

    // ------------------------------------------------------------------ the picture

    private var lastCover: ImageBitmap? = null

    /** The frame under the playhead covers the player's picture until the player shows that frame itself. */
    val covering: Boolean get() {
        if (put < 0) return false
        val s = under() ?: return false
        val p = player ?: return true
        return !(p.settled && asked == s.us)
    }

    private fun under() = shot(put) ?: if (fine) frames?.nearest(put, 700_000) else null

    /** What covers it (as it goes, what covered it last). */
    fun cover(): ImageBitmap? { if (covering) under()?.let { lastCover = it.picture }; return lastCover }

    // ------------------------------------------------------------------ places on the strip

    private fun onWhole(us: Long) = if (length <= 0) 0f else (us.toDouble() / length * width).toFloat().coerceIn(0f, width)
    private fun onFine(us: Long) = ((us - from).toDouble() / span * width).toFloat()
    /** The playhead's place (px). */
    fun x(): Float {
        val t = now
        val z = open.value
        val a = onWhole(t)
        return ((if (z <= 0f) a else a + (onFine(t).coerceIn(0f, width) - a) * z) + lag.value).coerceIn(0f, width)
    }

    fun laidOut(widthPx: Float, density: Float) {
        this.density = density
        if (widthPx == width) return
        width = widthPx.coerceAtLeast(1f)
        if (fine) { span = fineSpan(); from = (now - span / 2).coerceIn(0, (length - span).coerceAtLeast(0)) }
    }

    /** A frame every 5 dp: about three seconds on a phone. */
    private fun fineSpan(): Long = (width / (5f * density) * frame).toLong().coerceIn(400_000L, maxOf(400_000L, length / 2))
    private fun perPx() = (if (fine) span else length).toDouble() / width

    // ------------------------------------------------------------------ the finger

    fun down(x: Float, atMs: Long) {
        if (length <= 0) return
        ms = atMs
        // open still from the last time, the strip stays open under the finger
        closing?.cancel()
        val p = player
        resume = p != null && p.loaded && !p.paused
        if (resume) p?.pause()
        val t = now
        val px = x()
        put = t
        held = true
        moved = false
        fingerX = x; anchorX = x; enteredX = x
        toLeft = false; toRight = false
        if (abs(x - px) <= 24f * density) {
            // taken where it is: the time does not change until the finger moves
            anchorUs = t.toDouble()
            keep(t)
        } else {
            anchorUs = ((if (fine) from else 0L) + x * perPx()).coerceIn(0.0, length.toDouble())
            moved = true
            place(anchorUs)
            slideFrom(px)
        }
        felt(false)
    }

    /** The playhead goes to its place from where it was seen ([px]). */
    private fun slideFrom(px: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            lag.snapTo(0f)
            lag.snapTo(px - x())
            lag.animateTo(0f, spring(dampingRatio = 1f, stiffness = 900f))
        }
    }

    fun move(x: Float, atMs: Long) {
        if (!held) return
        ms = atMs
        if (x < enteredX - 8f * density) toLeft = true
        if (x > enteredX + 8f * density) toRight = true
        fingerX = x
        moved = true
        val t = anchorUs + (x - anchorX) * perPx()
        val c = t.coerceIn(0.0, length.toDouble())
        // past an end the finger pulls nothing: turned back, it moves at once
        if (c != t) { anchorUs = c; anchorX = x }
        place(c)
    }

    private fun place(us: Double) {
        val t = us.roundToLong()
        val changed = keep(t)
        put = t
        val p = player
        if (!fine) {
            if (p != null) { if (p.loaded) p.seek(t / 1_000_000.0, exact = false) } else still(t)
        } else if (changed) {
            if (ms - feltAt > 28) { feltAt = ms; felt(false) }
            near()
        }
    }
    private var feltAt = 0L

    /** Notes which frame is under the playhead; true when it is another than before. */
    private fun keep(t: Long): Boolean {
        val f = shot(t)?.us ?: (t / frame * frame)
        if (f == on) return false
        was = on; wasSince = onSince
        on = f; onSince = ms
        return true
    }

    /** The frames of the strip as it stands, and some on either side. */
    private fun near() {
        val m = span / 6
        frames?.want(now, from - m, from + span + m)
    }

    /** The finger rests: the frames about it are fetched, before it is known whether it will stay. */
    fun rests() { if (held && !fine && length > 0) { val s = fineSpan(); frames?.want(now, now - s / 3, now + s / 2) } }

    /** It stayed: the strip opens up around the playhead. */
    fun opens() {
        if (!held || fine || length <= 0) return
        val t = now
        span = fineSpan()
        // around the playhead where it is, with some room on both sides of it
        val px = onWhole(t).coerceIn(width * 0.15f, width * 0.85f)
        from = (t - (px / width * span).toLong()).coerceIn(0, (length - span).coerceAtLeast(0))
        fine = true
        anchorUs = t.toDouble(); anchorX = fingerX; enteredX = fingerX
        toLeft = false; toRight = false
        felt(true)
        near()
        scope.launch { open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 340f)) }
    }

    /** Held still on a frame: the player shows it at its full size. */
    fun looksAt() { if (held && fine) shot(now)?.let { if (asked != it.us || player?.settled != true) ask(it.us) } }

    /** Between two of the screen's frames ([dt] seconds): at an end of the strip, the video goes on under the finger. */
    fun flows(dt: Float, atMs: Long) {
        if (!held || !fine) return
        val zone = 40f * density
        val px = onFine(now)
        val push = when {
            toRight && px > width - zone -> ((px - (width - zone)) / zone).coerceIn(0f, 1f)
            toLeft && px < zone -> -((zone - px) / zone).coerceIn(0f, 1f)
            else -> 0f
        }
        if (push == 0f) return
        val by = (if (push > 0) 1 else -1) * abs(push).pow(1.6f) * span * 0.8 * dt
        val to = (from + by).coerceIn(0.0, (length - span).coerceAtLeast(0).toDouble())
        val real = to - from
        if (abs(real) < 1.0) return
        from = to.toLong()
        anchorUs += real
        ms = maxOf(ms, atMs)
        place((anchorUs + (fingerX - anchorX) * perPx()).coerceIn(0.0, length.toDouble()))
        near()
    }

    fun up(atMs: Long) {
        if (!held) return
        held = false
        if (fine) {
            // a finger that lifts pushes a little: the frame it stood on a moment ago is the one meant
            val slipped = was >= 0 && atMs - onSince < 60 && onSince - wasSince > 110 && abs(on - was) <= frame * 5 / 2
            val px = x()
            val t = (if (slipped) was else now).let { shot(it)?.us ?: it }
            keep(t); put = t
            slideFrom(px)
            ask(t)
            closes(1_500)
        } else {
            if (moved) ask(now) else put = -1
            if (resume) player?.togglePause()
        }
        resume = false
    }

    private fun closes(after: Long) {
        closing?.cancel()
        closing = scope.launch {
            delay(after)
            fine = false
            // on its own from here: a finger that comes meanwhile is on the whole video already
            scope.launch { open.animateTo(0f, spring(dampingRatio = 1f, stiffness = 300f)) }
        }
    }

    private fun ask(us: Long) {
        asked = us
        val p = player
        if (p != null) { if (p.loaded) p.seek(us / 1_000_000.0) } else still(us)
    }

    // ------------------------------------------------------------------ steps, without a finger on the strip

    /** To the next frame or the one before it: out of memory at once where it is there, else by the player. */
    fun step(forward: Boolean) {
        if (length <= 0) return
        val p = player
        if (p != null && !p.paused) p.pause()
        val t = now
        val s = frames?.beside(t + 1_000, forward)
        when {
            s != null -> goTo(s.us)
            p != null && p.loaded && put < 0 -> p.frameStep(forward)
            else -> goTo(t + if (forward) frame else -frame)
        }
        // the frames further on in that direction, before they are asked for
        frames?.want(now, now - frame * (if (forward) 12 else 36), now + frame * (if (forward) 36 else 12))
        felt(false)
    }

    /** [us] on from here, or back. */
    fun skip(us: Long) = goTo(now + us)

    fun goTo(us: Long) {
        if (length <= 0) return
        val px = x()
        val t = us.coerceIn(0, (length - frame).coerceAtLeast(0))
        put = t
        if (fine) {
            if (t < from || t > from + span) from = (t - span / 2).coerceIn(0, (length - span).coerceAtLeast(0))
            near()
            closes(1_500)
        }
        slideFrom(px)
        ask(t)
    }

    /** The player has opened the video: what the hand asked for meanwhile is asked for now. */
    fun opened() { if (put >= 0 && !held) ask(put) }

    /** The player has it: the playhead is the video's again. */
    fun landed() { if (!held && put >= 0 && (player == null || player?.settled == true)) put = -1 }

    /** The page has gone (it is kept for the next time): it opens as new. */
    fun leaves() {
        closing?.cancel()
        held = false; fine = false; resume = false
        put = -1; asked = -1; lastCover = null
        scope.launch { open.snapTo(0f); lag.snapTo(0f) }
        frames?.pause()
    }

    /** The video plays: the hand is off it. */
    fun plays() { if (!held) { closing?.cancel(); if (fine) closes(0); put = -1; frames?.rest() } }
}

/** How long a finger stays in one place before the frames there are fetched, and before the strip opens up (ms). */
private const val RESTS = 110L
private const val STAYS = 300L

/**
 * The strip: [pictures] of the whole video, evenly spread (null: not here yet), or the frames of a few seconds; the playhead
 * over it. Time runs from the left to the right, as on every player. Drawn in one piece: what moves is read while drawing, so
 * a finger on it composes nothing.
 */
@Composable
fun TimeStrip(hand: TimeHand, pictures: List<Bitmap?>, modifier: Modifier = Modifier, high: Dp = 54.dp) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val images = remember(pictures) { pictures.map { it?.asImageBitmap() } }
    // each picture comes in softly, once
    val seen = remember(pictures.size) { List(pictures.size) { Animatable(0f) } }
    // (each on its own: together, the next one's coming stopped the one before it on its way, and it stayed all but unseen)
    for (k in pictures.indices) androidx.compose.runtime.key(k) {
        val here = pictures[k] != null
        LaunchedEffect(seen, here) { if (here) seen[k].animateTo(1f, tween(200)) else seen[k].snapTo(0f) }
    }
    val grown by animateFloatAsState(if (hand.held) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 700f), label = "playhead")
    val measurer = rememberTextMeasurer(24)
    val second by remember(hand) { derivedStateOf { hand.now / 1_000_000 } }
    val label = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    // at an end of the strip the video goes on by itself, a little every frame of the screen
    LaunchedEffect(hand.held && hand.fine) {
        if (!hand.held || !hand.fine) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { t -> hand.flows(((t - last) / 1e9f).coerceAtMost(0.05f), t / 1_000_000); last = t }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Spacer(
            modifier
                .fillMaxWidth()
                .height(high + HEAD * 2)
                // the edges of the strip are not the phone's back gesture
                .systemGestureExclusion()
                .semantics {
                    contentDescription = "الوقت في الفيديو"
                    stateDescription = videoClock(second.toDouble()).substringBefore('.')
                    val whole = (hand.length / 1e6f).coerceAtLeast(1f)
                    progressBarRangeInfo = ProgressBarRangeInfo(second.toFloat().coerceIn(0f, whole), 0f..whole)
                    setProgress { hand.goTo((it * 1e6).toLong()); true }
                }
                .pointerInput(hand) {
                    val still = 3.5f * density
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        hand.laidOut(size.width.toFloat(), density)
                        hand.down(down.position.x, down.uptimeMillis)
                        // where the finger rests, and since when
                        var at = down.position
                        var since = down.uptimeMillis
                        var now = since
                        var rested = false
                        var stayed = false
                        try {
                            while (true) {
                                val wait = if (!rested) since + RESTS - now else if (!stayed) since + STAYS - now else Long.MAX_VALUE
                                val ev = if (wait == Long.MAX_VALUE) awaitPointerEvent() else if (wait <= 0) null else withTimeoutOrNull(wait) { awaitPointerEvent() }
                                if (ev == null) {
                                    // nothing moved: the finger is where it was
                                    now = since + if (!rested) RESTS else STAYS
                                    if (!rested) { rested = true; if (!hand.fine) hand.rests() }
                                    else if (hand.fine) { stayed = true; hand.looksAt() }
                                    // open now; resting on, the finger looks at the frame it is on
                                    else { hand.opens(); since = now; rested = false }
                                    continue
                                }
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                now = c.uptimeMillis
                                if (!c.pressed) break
                                // the strip opened: from there on a rest is a look at the frame
                                if (abs(c.position.x - at.x) > (if (hand.fine) still / 2 else still)) { at = c.position; since = now; rested = false; stayed = false }
                                if (c.position.x != c.previousPosition.x) { c.consume(); hand.move(c.position.x, now) }
                            }
                        } finally {
                            // taken from it too (a call comes in, the screen is left), the finger is off it
                            hand.up(now)
                        }
                    }
                }
                .drawWithCache {
                    val box = Rect(0f, HEAD.toPx(), size.width, HEAD.toPx() + high.toPx())
                    val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius(12.dp.toPx()))) }
                    val marks = Marks(this)
                    onDrawBehind {
                        hand.laidOut(size.width, density)
                        val z = hand.open.value
                        val x = hand.x()
                        clipPath(shape) {
                            drawRect(Color(0xFF14181C), box.topLeft, box.size)
                            // the whole video opens up around the playhead, and the few seconds come up out of it
                            val whole = (1f - z * 1.8f).coerceIn(0f, 1f)
                            if (whole > 0f) withTransform({ scale(1f + 3f * z, 1f, Offset(x, 0f)) }) { film(images, box, whole) { seen[it].value } }
                            val few = ((z - 0.12f) / 0.7f).coerceIn(0f, 1f)
                            if (few > 0f) {
                                withTransform({ scale(0.35f + 0.65f * z, 1f, Offset(x, 0f)) }) { frames(hand, images, box, few) }
                                ruler(hand, box, few, marks, measurer, label)
                            }
                            // how much of it is behind the playhead
                            if (whole > 0f) {
                                val h = 3.dp.toPx()
                                drawRect(Color.White.copy(alpha = 0.30f * whole), Offset(0f, box.bottom - h), Size(size.width, h))
                                drawRect(scheme.primary.copy(alpha = whole), Offset(0f, box.bottom - h), Size(x, h))
                            }
                        }
                        drawPath(shape, Color.White.copy(alpha = 0.16f), style = Stroke(1.dp.toPx()))
                        playhead(x, box, grown, scheme.primary)
                    }
                }
        )
    }
}

/** Room above and below the strip for the playhead's ends. */
private val HEAD = 7.dp

/** A picture in [to], as large as covers it, its middle kept: the subtitles are there. */
private fun DrawScope.fitted(p: ImageBitmap, to: Rect, alpha: Float) {
    if (to.width < 1f || alpha <= 0f) return
    val k = maxOf(to.width / p.width, to.height / p.height)
    val w = (to.width / k).roundToInt().coerceIn(1, p.width)
    val h = (to.height / k).roundToInt().coerceIn(1, p.height)
    val l = to.left.roundToInt()
    drawImage(
        p, IntOffset((p.width - w) / 2, (p.height - h) / 2), IntSize(w, h),
        IntOffset(l, to.top.roundToInt()), IntSize(to.right.roundToInt() - l, (to.bottom - to.top).roundToInt()),
        alpha = alpha, filterQuality = FilterQuality.Low
    )
}

private inline fun DrawScope.film(images: List<ImageBitmap?>, box: Rect, alpha: Float, seen: (Int) -> Float) {
    val n = images.size
    for (k in 0 until n) images[k]?.let { fitted(it, Rect(box.width * k / n, box.top, box.width * (k + 1) / n, box.bottom), alpha * seen(k)) }
}

/** The few seconds: a frame for every stretch of them, the one in its middle; until it is here, the whole video's picture there, dimmed. */
private fun DrawScope.frames(hand: TimeHand, images: List<ImageBitmap?>, box: Rect, alpha: Float) {
    val n = images.size.coerceAtLeast(4)
    val each = (hand.span / n).coerceAtLeast(1)
    var k = hand.from / each
    while (k * each < hand.from + hand.span) {
        val l = ((k * each - hand.from).toDouble() / hand.span * box.width).toFloat()
        val to = Rect(l, box.top, l + box.width / n, box.bottom)
        val mid = k * each + each / 2
        val s = hand.frames?.nearest(mid, each / 2 + 1)
        if (s != null) fitted(s.picture, to, alpha)
        else if (hand.length > 0) images.getOrNull((mid.toDouble() / hand.length * images.size).toInt().coerceIn(0, maxOf(0, images.size - 1)))?.let { fitted(it, to, alpha * 0.35f) }
        k++
    }
}

/** The marks of the frames: their lines and pens, kept from one drawing to the next. */
private class Marks(d: androidx.compose.ui.unit.Density) {
    private var lines = FloatArray(1024)
    private var n = 0
    private val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeCap = android.graphics.Paint.Cap.ROUND; strokeWidth = with(d) { 1.2.dp.toPx() }; color = -1 }
    fun clear() { n = 0 }
    fun add(x: Float, low: Float, high: Float) {
        if (n + 4 > lines.size) lines = lines.copyOf(lines.size * 2)
        lines[n++] = x; lines[n++] = low; lines[n++] = x; lines[n++] = high
    }
    fun DrawScope.draw(alpha: Float) {
        if (n == 0) return
        pen.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
        drawIntoCanvas { it.nativeCanvas.drawLines(lines, 0, n, pen) }
        n = 0
    }
}

/** A mark for every frame, a taller one for every second with its time over it. */
private fun DrawScope.ruler(hand: TimeHand, box: Rect, alpha: Float, marks: Marks, measurer: TextMeasurer, style: TextStyle) {
    val deep = 26.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f * alpha)), box.bottom - deep, box.bottom), Offset(0f, box.bottom - deep), Size(box.width, deep))
    val a = hand.from
    val b = a + hand.span
    fun x(us: Long) = ((us - a).toDouble() / hand.span * box.width).toFloat()
    val low = box.bottom - 3.dp.toPx()
    val top = low - 5.dp.toPx()
    // the frames that are here stand at their own times; those still to come, evenly beside them
    var first = Long.MAX_VALUE
    var last = Long.MIN_VALUE
    for (s in hand.frames?.shots.orEmpty()) if (s.us in a..b) {
        first = minOf(first, s.us); last = maxOf(last, s.us)
        marks.add(x(s.us), low, top)
    }
    with(marks) { draw(0.66f * alpha) }
    val f = hand.frame.coerceAtLeast(1)
    if (first == Long.MAX_VALUE) { var t = (a / f + 1) * f; while (t <= b) { marks.add(x(t), low, top); t += f } }
    else {
        var t = first - f
        while (t >= a) { marks.add(x(t), low, top); t -= f }
        t = last + f
        while (t <= b) { marks.add(x(t), low, top); t += f }
    }
    with(marks) { draw(0.28f * alpha) }
    var s = a / 1_000_000 + if (a % 1_000_000 == 0L) 0 else 1
    while (s * 1_000_000 <= b) {
        val sx = x(s * 1_000_000)
        drawLine(Color.White.copy(alpha = 0.95f * alpha), Offset(sx, low), Offset(sx, low - 9.dp.toPx()), 1.8.dp.toPx(), StrokeCap.Round)
        val text = if (s >= 3600) "%d:%02d:%02d".format(Locale.US, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.US, s / 60, s % 60)
        val m = measurer.measure(text, style)
        drawText(m, topLeft = Offset(sx - m.size.width / 2f, low - 10.dp.toPx() - m.size.height), alpha = alpha)
        s++
    }
}

/** A line across the strip and a knob at its head, as the seek bar's; both a little larger under a finger. */
private fun DrawScope.playhead(x: Float, box: Rect, grown: Float, core: Color) {
    val r = (6.2.dp + 2.dp * grown).toPx()
    val cy = box.top
    val c = x.coerceIn(r * 0.6f, size.width - r * 0.6f)
    val foot = box.bottom + 3.dp.toPx()
    val w = (2.6.dp + 0.8.dp * grown).toPx()
    drawLine(Color.Black.copy(alpha = 0.45f), Offset(c, cy), Offset(c, foot), w + 2.4.dp.toPx(), StrokeCap.Round)
    if (grown > 0.01f) drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.38f * grown), Color.Transparent), Offset(c, cy), r * 2.6f), r * 2.6f, Offset(c, cy))
    drawLine(Color.White, Offset(c, cy), Offset(c, foot), w, StrokeCap.Round)
    drawCircle(Color.Black.copy(alpha = 0.32f), r + 1.2.dp.toPx(), Offset(c, cy + 0.8.dp.toPx()))
    drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFFE7ECF4)), cy - r, cy + r), r, Offset(c, cy))
    drawCircle(core, r * 0.42f, Offset(c, cy))
}
