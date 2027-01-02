package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubEntry
import kotlin.math.abs
import kotlin.math.roundToInt

// ============================================================================ the time in the editor's player
//
// 3.0.56: a bar of the whole film with the subtitle's lines under it, as before; and, held, the few seconds around the playhead
// in its place and its clock's, so that nothing beside them moves (TimeStrip.kt has the hand and the finger): the film's
// frames, a mark for each, and under them every line from the frame it comes on to the one it leaves with, and its words.

/** Where the time lies on the screen: all a finger may take it by, and the bar in that. */
@Stable
internal class TimePlace {
    var all: LayoutCoordinates? = null
    var bar: LayoutCoordinates? = null
    /** 3.0.57: where the few seconds open, when that is more than the time's own place: the whole of the deck. */
    var deck: LayoutCoordinates? = null

    private fun rect(c: LayoutCoordinates?, of: LayoutCoordinates?): Rect? =
        if (c == null || of == null || !c.isAttached || !of.isAttached) null else of.localBoundingBoxOf(c, clipBounds = false)

    /** The bar, and all of it, as [of] sees them. */
    fun barIn(of: LayoutCoordinates?) = rect(bar, of)
    fun allIn(of: LayoutCoordinates?) = rect(all, of)
    fun stripIn(of: LayoutCoordinates?) = rect(deck, of) ?: rect(all, of)
}

/** From the bar's edge to where its line begins: the knob's room. */
private val EDGE = 9.dp
/** How far a finger may be from the bar and still take it. */
private val REACH = 10.dp

/** How much of the bar and the clock is seen while the few seconds open over them ([open] 0…1). */
internal fun shut(open: Float) = (1f - open * 1.8f).coerceIn(0f, 1f)
/** And of the few seconds. */
private fun few(open: Float) = ((open - 0.12f) / 0.7f).coerceIn(0f, 1f)

/**
 * The time in the deck: [content] lays out its clock and its bar ([WholeBar]), and a finger on the bar, or beside it, takes the
 * time by it. Open to a few seconds, all of the place is the strip's.
 */
@Composable
internal fun TimeFingers(hand: TimeHand, place: TimePlace, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val second by remember(hand) { derivedStateOf { hand.now / 1_000_000 } }
    Box(
        modifier
            .fillMaxWidth()
            .onPlaced { place.all = it }
            .systemGestureExclusion()
            .semantics {
                contentDescription = "الوقت في الفيديو"
                stateDescription = videoClock(second.toDouble()).substringBefore('.')
                val whole = (hand.length / 1e6f).coerceAtLeast(1f)
                progressBarRangeInfo = ProgressBarRangeInfo(second.toFloat().coerceIn(0f, whole), 0f..whole)
                setProgress { hand.goTo((it * 1e6).toLong()); true }
            }
            .pointerInput(hand, place) {
                fingerOnTime(hand) { at ->
                    val bar = place.barIn(place.all)
                    if (bar == null || hand.length <= 0) return@fingerOnTime false
                    val reach = REACH.toPx()
                    val on = hand.fine || (at.y >= bar.top - reach && at.y <= bar.bottom + reach && at.x >= bar.left - reach && at.x <= bar.right + reach)
                    if (on) hand.lies(bar, place.stripIn(place.all), size.width.toFloat(), this)
                    on
                }
            }
    ) {
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = shut(hand.open.value) }) { content() }
    }
}

/** The hand's places on the deck: the whole film along [bar], the few seconds over [strip] (or all of the time's place, [wide] across). */
private fun TimeHand.lies(bar: Rect, strip: Rect?, wide: Float, d: androidx.compose.ui.unit.Density) = with(d) { laidOut(bar.left + EDGE.toPx(), bar.width - 2 * EDGE.toPx(), strip?.left ?: 0f, strip?.width ?: wide, density) }

/**
 * The lines of the whole film as runs of points on a bar [wide] points long, (from, to) for each, flat: lines that touch at this
 * size are one run, and none is shorter than [least]. A long film's two thousand lines are drawn at once, as a few hundred.
 */
internal fun runs(spans: LineSpans, wide: Float, least: Float): FloatArray {
    val n = spans.count
    val order = (0 until n).sortedBy { spans.from(it * 2) }
    val out = FloatArray(n * 2)
    var k = 0
    for (i in order) {
        val a = spans.from(i * 2) * wide
        val b = maxOf(a + least, spans.to(i * 2) * wide)
        if (k > 0 && a - out[k - 1] < 1f) { if (b > out[k - 1]) out[k - 1] = b } else { out[k++] = a; out[k++] = b }
    }
    return out.copyOf(k)
}

/**
 * The whole film: what is behind the playhead, the subtitle's lines in a lane under it, and the knob; the time over it while a
 * finger leads it. The lines are drawn once, apart from what moves; as the film plays only the knob and what it passes are drawn.
 */
@Composable
internal fun WholeBar(hand: TimeHand, entries: List<SubEntry>, playing: () -> Int?, place: TimePlace, tight: Boolean, light: Boolean, modifier: Modifier = Modifier, high: Dp = if (tight) 22.dp else 28.dp) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val ink = if (light) Color.White else scheme.onSurface
    val mark = if (light) Color.White.copy(alpha = 0.52f) else scheme.tertiary.copy(alpha = 0.56f)
    val track = ink.copy(alpha = if (light) 0.24f else if (dark) 0.16f else 0.13f)
    val rim = Color.White.copy(alpha = if (light) 0.22f else if (dark) 0.10f else 0.45f)
    val played = if (light) Color.White else scheme.primary
    val core = scheme.primary
    val length = hand.length
    val spans = remember(entries, length) { lineSpans(entries, length / 1e6) }
    val grow by animateFloatAsState(if (hand.held && !hand.fine) 1f else 0f, Motion.quick(), label = "seekGrow")
    val measurer = rememberTextMeasurer(4)
    val bubble = TextStyle(color = scheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum")
    val now by rememberUpdatedState(playing)
    Box(modifier.fillMaxWidth().height(high).onPlaced { place.bar = it }) {
        // what does not move
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            val pad = EDGE.toPx()
            val w = (size.width - 2 * pad).coerceAtLeast(1f)
            val cy = lineAt(spans.isNotEmpty())
            val th = (if (tight) 3.6.dp else 4.2.dp).toPx()
            val laneAt = cy + laneBelow(tight)
            val high = laneHigh(tight)
            val runs = runs(spans, w, 2f)
            // (the pen's round ends are part of a run)
            val points = FloatArray(runs.size * 2)
            for (k in runs.indices step 2) {
                val h = minOf(high, runs[k + 1] - runs[k]) / 2f
                points[k * 2] = pad + runs[k] + h; points[k * 2 + 1] = laneAt
                points[k * 2 + 2] = pad + runs[k + 1] - h; points[k * 2 + 3] = laneAt
            }
            val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = high; strokeCap = android.graphics.Paint.Cap.ROUND; color = mark.toArgb() }
            onDrawBehind {
                val round = CornerRadius(th / 2f)
                drawRoundRect(track, Offset(pad, cy - th / 2f), Size(w, th), round)
                drawRoundRect(rim, Offset(pad, cy - th / 2f), Size(w, th), round, style = Stroke(0.6.dp.toPx()))
                if (points.isNotEmpty()) drawIntoCanvas { it.nativeCanvas.drawLines(points, pen) }
            }
        })
        Spacer(Modifier.matchParentSize().graphicsLayer().drawBehind {
            val pad = EDGE.toPx()
            val w = (size.width - 2 * pad).coerceAtLeast(1f)
            val dur = length.coerceAtLeast(1)
            val cy = lineAt(spans.isNotEmpty())
            val th = ((if (tight) 3.6.dp else 4.2.dp) + 1.8.dp * grow).toPx()
            // where the finger or the film is; on its way to a place asked for, where it is seen
            val here = place.barIn(place.all)
            if (here != null) hand.lies(here, place.stripIn(place.all), place.all!!.size.width.toFloat(), this)
            val kx = if (hand.busy && !hand.fine && here != null) (hand.x() - here.left).coerceIn(pad, pad + w) else pad + (hand.now.toDouble() / dur).toFloat().coerceIn(0f, 1f) * w
            // the line spoken now
            now()?.let { entries.getOrNull(it) }?.let { e ->
                val x0 = pad + (e.startMs * 1000.0 / dur).toFloat().coerceIn(0f, 1f) * w
                val x1 = pad + (e.endMs * 1000.0 / dur).toFloat().coerceIn(0f, 1f) * w
                val h = laneHigh(tight) + 1.4.dp.toPx()
                drawRoundRect(core, Offset(x0, cy + laneBelow(tight) - h / 2f), Size((x1 - x0).coerceAtLeast(3f), h), CornerRadius(h / 2f))
            }
            if (kx - pad > 0.5f) drawRoundRect(Brush.horizontalGradient(listOf(played.copy(alpha = 0.84f), played), pad, kx), Offset(pad, cy - th / 2f), Size(kx - pad, th), CornerRadius(th / 2f))
            knob(kx, cy, ((if (tight) 6.2.dp else 7.2.dp) + 3.dp * grow).toPx(), grow, core)
            if (hand.held && grow > 0.01f) {
                val said = measurer.measure(videoClock(hand.now / 1e6).substringBeforeLast('.').removePrefix("00:"), bubble)
                val bw = said.size.width + 14.dp.toPx()
                val bh = said.size.height + 6.dp.toPx()
                val bx = (kx - bw / 2f).coerceIn(0f, (size.width - bw).coerceAtLeast(0f))
                val by = cy - (if (tight) 6.2.dp else 7.2.dp).toPx() - bh - 8.dp.toPx()
                val round = CornerRadius(bh / 2f)
                drawRoundRect(Brush.verticalGradient(listOf(lerp(core, Color.White, 0.12f).copy(alpha = grow), lerp(core, Color.Black, 0.10f).copy(alpha = grow)), by, by + bh), Offset(bx, by), Size(bw, bh), round)
                drawRoundRect(Color.White.copy(alpha = 0.42f * grow), Offset(bx + 0.5.dp.toPx(), by + 0.5.dp.toPx()), Size(bw - 1.dp.toPx(), bh - 1.dp.toPx()), round, style = Stroke(0.9.dp.toPx()))
                drawText(said, topLeft = Offset(bx + 7.dp.toPx(), by + 3.dp.toPx()), alpha = grow)
            }
        })
    }
}

/**
 * 3.0.64: the time of one line, [long] ms from its beginning to its end, as the film's whole time is in [WholeBar]. [parts]: what goes on in it, each
 * from when until when, in the lane under it. A finger takes the film along it ([onPut]); [now]: where that is, read as it is drawn.
 */
@Composable
internal fun LineBar(long: Int, now: () -> Int, parts: List<IntRange>, tight: Boolean, modifier: Modifier = Modifier, high: Dp = if (tight) 22.dp else 28.dp, onPut: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val ink = scheme.onSurface
    val track = ink.copy(alpha = if (dark) 0.16f else 0.13f)
    val mark = scheme.tertiary.copy(alpha = 0.56f)
    val played = scheme.primary
    var held by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (held) 1f else 0f, Motion.quick(), label = "lineGrow")
    val put by rememberUpdatedState(onPut); val at by rememberUpdatedState(now); val all by rememberUpdatedState(long.coerceAtLeast(1))
    Spacer(
        modifier.fillMaxWidth().height(high).semantics {
            contentDescription = "وقت السطر"
            progressBarRangeInfo = ProgressBarRangeInfo((at().toFloat() / all).coerceIn(0f, 1f), 0f..1f)
            setProgress { v -> put((v.coerceIn(0f, 1f) * (all - 1)).roundToInt()); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val pad = EDGE.toPx(); val w = (size.width - 2 * pad).coerceAtLeast(1f)
                // (on the knob it is taken from where it is; elsewhere it comes to the finger)
                val knob = pad + (at().toFloat() / all).coerceIn(0f, 1f) * w
                val off = if (abs(down.position.x - knob) <= 20.dp.toPx()) knob - down.position.x else 0f
                fun to(x: Float) = put((((x + off - pad) / w).coerceIn(0f, 1f) * (all - 1)).roundToInt())
                held = true
                if (off == 0f) to(down.position.x)
                try {
                    while (true) {
                        val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) { c.consume(); break }
                        if (c.positionChanged()) { c.consume(); to(c.position.x) }
                    }
                } finally { held = false }
            }
        }.graphicsLayer().drawBehind {
            val pad = EDGE.toPx(); val w = (size.width - 2 * pad).coerceAtLeast(1f)
            val cy = lineAt(parts.isNotEmpty()); val th = ((if (tight) 3.6.dp else 4.2.dp) + 1.8.dp * grow).toPx()
            val round = CornerRadius(th / 2f)
            drawRoundRect(track, Offset(pad, cy - th / 2f), Size(w, th), round)
            val lane = cy + laneBelow(tight); val h = laneHigh(tight)
            for (p in parts) {
                val a = pad + (p.first.toFloat() / all).coerceIn(0f, 1f) * w; val b = pad + (p.last.toFloat() / all).coerceIn(0f, 1f) * w
                drawRoundRect(mark, Offset(a, lane - h / 2f), Size((b - a).coerceAtLeast(h), h), CornerRadius(h / 2f))
            }
            val kx = pad + (at().toFloat() / all).coerceIn(0f, 1f) * w
            if (kx - pad > 0.5f) drawRoundRect(Brush.horizontalGradient(listOf(played.copy(alpha = 0.84f), played), pad, kx), Offset(pad, cy - th / 2f), Size(kx - pad, th), round)
            knob(kx, cy, ((if (tight) 6.2.dp else 7.2.dp) + 3.dp * grow).toPx(), grow, played)
        }
    )
}

/** The bar's line: over the lane of the subtitle's lines, or in the middle where there are none. */
private fun DrawScope.lineAt(lines: Boolean) = size.height * if (lines) 0.38f else 0.5f
private fun androidx.compose.ui.draw.CacheDrawScope.lineAt(lines: Boolean) = size.height * if (lines) 0.38f else 0.5f
private fun androidx.compose.ui.unit.Density.laneBelow(tight: Boolean) = (if (tight) 6.2.dp else 7.6.dp).toPx()
private fun androidx.compose.ui.unit.Density.laneHigh(tight: Boolean) = (if (tight) 2.4.dp else 3.dp).toPx()

/** The knob: a bead of glass, larger and clearer under a finger. */
private fun DrawScope.knob(x: Float, y: Float, r: Float, grown: Float, core: Color) {
    if (grown > 0.02f) {
        val glow = r + 7.dp.toPx() * grown
        drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.30f * grown), Color.Transparent), Offset(x, y), glow), glow, Offset(x, y))
    }
    drawCircle(Color.Black.copy(alpha = 0.28f), r + 1.1.dp.toPx(), Offset(x, y + 1.1.dp.toPx()))
    val body = 0.96f - 0.28f * grown
    drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = body), Color(0xFFE7ECF4).copy(alpha = body)), y - r, y + r), r, Offset(x, y))
    drawCircle(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.70f)), Offset(x - r, y - r), Offset(x + r, y + r)),
        r - 0.6.dp.toPx(), Offset(x, y), style = Stroke(1.15.dp.toPx())
    )
    drawCircle(core.copy(alpha = 0.95f - 0.25f * grown), r * (0.38f - 0.08f * grown), Offset(x, y))
}

// ---------------------------------------------------------------------------- the few seconds

/** A line on the strip: where it begins and ends (µs), its words on one line, whether it is the one spoken now, and the one open to be edited. */
internal class LineOnStrip(val from: Long, val to: Long, val words: String, val now: Boolean, val open: Boolean)

/**
 * The few seconds, drawn over the bar and the clock from the bar's own line upward: the frames, a mark for each and the seconds'
 * times; under them the subtitle's lines ([lines], of the time from the first to the second) from the frame they come on to the
 * frame they leave with. It takes no touch: the finger is on what lies under it.
 */
@Composable
internal fun BoxScope.FewSeconds(hand: TimeHand, place: TimePlace, tight: Boolean, lines: (Long, Long) -> List<LineOnStrip>) {
    val scheme = MaterialTheme.colorScheme
    val grown by animateFloatAsState(if (hand.held) 1f else 0f, Motion.quick(), label = "playhead")
    val measurer = rememberTextMeasurer(48)
    val family = MaterialTheme.typography.labelLarge.fontFamily
    val times = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFamily = family, fontFeatureSettings = "tnum")
    val words = TextStyle(fontSize = if (tight) 9.5.sp else 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = family, textDirection = TextDirection.Content)
    val told by rememberUpdatedState(lines)
    val me = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val there by remember(hand) { derivedStateOf { hand.fine || hand.open.value > 0f } }
    if (!there) return
    FlowsOn(hand)
    Spacer(Modifier.matchParentSize().onPlaced { me[0] = it }.graphicsLayer().drawWithCache {
        val marks = Marks(this)
        onDrawBehind {
            val z = hand.open.value
            val seen = few(z)
            val all = place.allIn(me[0])
            val bar = place.barIn(me[0])
            if (seen <= 0f || all == null || bar == null) return@onDrawBehind
            val line = bar.top + bar.height * 0.38f
            // out of the bar's own line, up over the clock; on a deck, over all of it
            val deck = if (place.deck != null) place.stripIn(me[0]) else null
            val foot = deck?.bottom ?: (bar.bottom + 1.dp.toPx())
            val head = deck?.top ?: (foot - (if (tight) 48.dp else 58.dp).toPx())
            val box = Rect(deck?.left ?: all.left, line + (head - line) * z, deck?.right ?: all.right, line + (foot - line) * z)
            val x = all.left + hand.x()
            val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius((if (deck != null) 16.dp else 11.dp).toPx()))) }
            val lane = (if (tight) 15.dp else 19.dp).toPx()
            val film = Rect(box.left, box.top, box.right, (box.bottom - lane).coerceAtLeast(box.top))
            drawPath(shape, Color.Black.copy(alpha = 0.30f * seen), style = Stroke(3.dp.toPx()))
            clipPath(shape) {
                drawRect(Color(0xFF11151A).copy(alpha = seen), box.topLeft, box.size)
                val deep = hand.deep()
                val flat = seen * (1f - deep)
                val inside = Rect(0f, film.top, film.width, film.bottom)
                if (flat > 0f) {
                    withTransform({ scale(0.35f + 0.65f * z, 1f, Offset(x, 0f)) }) {
                        val each = (film.height * 16f / 9f).coerceAtLeast(1f)
                        withTransform({ translate(left = film.left) }) { frames(hand, emptyList(), inside, flat, (film.width / each).roundToInt().coerceIn(4, 24)) }
                    }
                    withTransform({ translate(left = film.left) }) { ruler(hand, inside, flat, marks, measurer, times) }
                }
                if (deep > 0f) withTransform({ translate(left = film.left) }) { cells(hand, inside, seen * deep, measurer, times) }
                drawRect(Color(0xFF0B0E12).copy(alpha = seen), Offset(box.left, film.bottom), Size(box.width, box.bottom - film.bottom))
                val gap = 1.5.dp.toPx()
                val from = hand.from
                val span = hand.span.coerceAtLeast(1)
                fun at(us: Long) = box.left + ((us - from).toDouble() / span * box.width).toFloat()
                val small = times.copy(fontSize = if (tight) 9.sp else 10.sp)
                for (l in told(from, from + span)) {
                    // (among the frames themselves: where it begins and ends is seen against them)
                    if (deep > 0f) for (us in longArrayOf(l.from, l.to)) if (us in from..from + span) {
                        val c = if (l.now || l.open) lerp(scheme.primary, Color.White, 0.25f) else Color.White.copy(alpha = 0.6f)
                        drawLine(c.copy(alpha = c.alpha * seen * deep), Offset(at(us), film.top), Offset(at(us), film.bottom), 1.6.dp.toPx())
                    }
                    val a = at(l.from).coerceAtLeast(box.left - 12f)
                    val b = at(l.to).coerceAtMost(box.right + 12f)
                    val block = Rect(a, film.bottom + gap, maxOf(b, a + 3f), box.bottom - gap)
                    val round = CornerRadius(5.dp.toPx())
                    val fill = if (l.now) scheme.primary else if (l.open) lerp(scheme.primary, Color(0xFF0B0E12), 0.55f) else Color.White.copy(alpha = 0.17f)
                    drawRoundRect(fill.copy(alpha = fill.alpha * seen), block.topLeft, block.size, round)
                    if (l.open && !l.now) drawRoundRect(scheme.primary.copy(alpha = seen), block.topLeft, block.size, round, style = Stroke(1.2.dp.toPx()))
                    val pad = 5.dp.toPx()
                    var left = maxOf(block.left, box.left) + pad
                    var right = minOf(block.right, box.right) - pad
                    // deeper than the frames, when it begins and when it ends stand at its ends
                    if (deep > 0.5f) for (begins in listOf(true, false)) {
                        val us = if (begins) l.from else l.to
                        if (us !in from..from + span) continue
                        val t = measurer.measure(toMs(us), small, maxLines = 1, softWrap = false)
                        if (right - left < t.size.width + pad) continue
                        drawText(t, if (l.now) scheme.onPrimary else Color.White, Offset(if (begins) left else right - t.size.width, block.center.y - t.size.height / 2f), alpha = seen * (deep - 0.5f) * 2f)
                        if (begins) left += t.size.width + 2 * pad else right -= t.size.width + 2 * pad
                    }
                    if (right - left > 10.dp.toPx()) {
                        val t = measurer.measure(l.words, words, maxLines = 1, softWrap = false)
                        val rtl = t.getParagraphDirection(0) == ResolvedTextDirection.Rtl
                        val wide = t.size.width.toFloat()
                        // its beginning, where it is longer than its place
                        val tx = if (wide <= right - left) (left + right - wide) / 2f else if (rtl) right - wide else left
                        clipRect(left, block.top, right, block.bottom) {
                            drawText(t, if (l.now) scheme.onPrimary else Color.White, Offset(tx, block.center.y - t.size.height / 2f), alpha = seen * if (l.now || l.open) 1f else 0.9f)
                        }
                    }
                }
            }
            drawPath(shape, Color.White.copy(alpha = 0.20f * seen), style = Stroke(1.dp.toPx()))
            playhead(x, box, grown, scheme.primary, seen)
        }
    })
}

/** A time as the rulers have it: the seconds of its minute, to the thousandth. */
private fun toMs(us: Long): String { val ms = us / 1000; return "%02d.%03d".format(java.util.Locale.US, ms / 1000 % 60, ms % 1000) }

/**
 * Deeper than the frames: each of them as wide as it is long, from the time it comes on, which is told at its beginning; under them a
 * ruler of hundredths, and of thousandths as they grow apart.
 */
private fun DrawScope.cells(hand: TimeHand, box: Rect, alpha: Float, measurer: androidx.compose.ui.text.TextMeasurer, style: TextStyle) {
    if (box.height < 4f || box.width < 4f) return
    val from = hand.from; val span = hand.span.coerceAtLeast(1); val f = hand.frame.coerceAtLeast(1)
    fun x(us: Long) = ((us - from).toDouble() / span * box.width).toFloat()
    /** How wide a thousandth is, dp. */
    val ms = (box.width / (span / 1000.0)).toFloat() / density
    val shots = hand.frames?.shots.orEmpty()
    // (those that are here at their own times; those still to come, evenly beside them)
    val starts = ArrayList<Pair<Long, ImageBitmap?>>()
    for (s in shots) if (s.us > from - 2 * f && s.us <= from + span) starts.add(s.us to s.picture)
    if (starts.isEmpty()) starts.add(from / f * f to null)
    while (starts[0].first > from && starts.size < 400) starts.add(0, starts[0].first - f to null)
    while (starts.last().first + f <= from + span && starts.size < 400) starts.add(starts.last().first + f to null)
    val told = smoothstep(1.6f, 3.4f, ms)
    for ((k, s) in starts.withIndex()) {
        val a = x(s.first); val b = x(starts.getOrNull(k + 1)?.first?.takeIf { it - s.first < f * 8 / 5 } ?: (s.first + f))
        if (b < 0f || a > box.width) continue
        val p = s.second
        if (p != null) clipRect(a, box.top, b, box.bottom) {
            val wide = (box.height * p.width / p.height).coerceAtLeast(1f)
            if (b - a <= wide) fitted(p, Rect(a, box.top, b, box.bottom), alpha)
            // (longer than its picture is wide: the picture, and behind it the same one still)
            else { var l = a; while (l < b) { fitted(p, Rect(l, box.top, l + wide, box.bottom), if (l == a) alpha else alpha * 0.34f); l += wide } }
        }
        // (clear over the pictures, faint among the ruler's figures)
        val waist = box.bottom - 23.dp.toPx()
        drawLine(Color.Black.copy(alpha = 0.5f * alpha), Offset(a, box.top), Offset(a, waist), 3.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.92f * alpha), Offset(a, box.top), Offset(a, waist), 1.2.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.26f * alpha), Offset(a, waist), Offset(a, box.bottom), 1.2.dp.toPx())
    }
    val deep = 24.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.74f * alpha)), box.bottom - deep, box.bottom), Offset(0f, box.bottom - deep), Size(box.width, deep))
    // when each frame comes on, at its beginning; on a low strip the ruler's own figures give way to it
    class Told(val text: TextLayoutResult, val x: Float)
    val names = if (told <= 0f) emptyList() else starts.map { x(it.first) to it.first }.filter { it.first > -60.dp.toPx() && it.first < box.width }.map { (a, us) -> Told(measurer.measure(toMs(us), style, maxLines = 1, softWrap = false), a + 4.dp.toPx()) }
    val lowly = box.height < 42.dp.toPx() && told > 0.5f
    val low = box.bottom - 2.5.dp.toPx()
    for (step in longArrayOf(1, 10, 100, 1000)) {
        val gap = step * ms
        val seen = smoothstep(2.4f, 4.2f, gap)
        if (seen <= 0f) continue
        val high = lerpF(4f, 9f, smoothstep(8f, 44f, gap)).dp.toPx()
        val named = smoothstep(36f, 46f, gap)
        var t = (from / 1000 + step - 1) / step * step
        while (t * 1000 <= from + span) {
            // (one that belongs to a longer step is drawn with it)
            if (step == 1000L || t % (step * 10) != 0L) {
                val at = x(t * 1000)
                val mid = t / step % 5 == 0L && named < 1f
                drawLine(Color.White.copy(alpha = 0.85f * alpha * seen), Offset(at, low), Offset(at, low - if (mid) high * 1.4f else high), 1.1.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                if (named > 0f) {
                    val m = measurer.measure(toMs(t * 1000), style, maxLines = 1, softWrap = false)
                    val half = m.size.width / 2f + 3.dp.toPx()
                    if (!lowly || names.none { it.x < at + half && it.x + it.text.size.width + 8.dp.toPx() > at - half }) drawText(m, topLeft = Offset(at - m.size.width / 2f, low - 9.5.dp.toPx() - m.size.height), alpha = alpha * named)
                }
            }
            t += step
        }
    }
    for (n in names) {
        val at = Offset(n.x, box.top + 3.dp.toPx())
        drawRoundRect(Color.Black.copy(alpha = 0.62f * alpha * told), at, Size(n.text.size.width + 8.dp.toPx(), n.text.size.height + 1.dp.toPx()), CornerRadius(5.dp.toPx()))
        drawText(n.text, topLeft = at + Offset(4.dp.toPx(), 0.5.dp.toPx()), alpha = alpha * told)
    }
}

/** How deep the finger is in the time, and how much deeper it may go, at the side of the picture it is not on: the higher the finger, the finer. */
@Composable
internal fun BoxScope.DepthOnPicture(hand: TimeHand) {
    if (!hand.deepens) return
    val scheme = MaterialTheme.colorScheme
    val there by remember(hand) { derivedStateOf { hand.fine && hand.held } }
    val a by animateFloatAsState(if (there) 1f else 0f, Motion.quick(), label = "depth")
    if (a <= 0.004f) return
    val left = remember(there) { hand.x() > hand.middle }
    val at by animateFloatAsState(hand.depth.toFloat(), androidx.compose.animation.core.spring(0.9f, 700f), label = "depthAt")
    val measurer = rememberTextMeasurer(8)
    val style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, textDirection = TextDirection.Content, fontFeatureSettings = "tnum")
    val names = remember(style, measurer) { DEPTHS.map { measurer.measure(it, style, maxLines = 1, softWrap = false) } }
    Spacer(
        Modifier
            .align(if (left) androidx.compose.ui.AbsoluteAlignment.CenterLeft else androidx.compose.ui.AbsoluteAlignment.CenterRight)
            .padding(horizontal = 10.dp)
            .size(64.dp, 96.dp)
            .graphicsLayer { alpha = a; translationX = (1f - a) * (if (left) -10 else 10).dp.toPx() }
            .semantics { text = AnnotatedString(DEPTHS[hand.depth]) }
            .drawBehind {
                val row = size.height / 3f
                drawRoundRect(Color.Black.copy(alpha = 0.62f), cornerRadius = CornerRadius(16.dp.toPx()))
                val g = 4.dp.toPx()
                drawRoundRect(scheme.primary, Offset(g, row * (2f - at) + g), Size(size.width - 2 * g, row - 2 * g), CornerRadius(12.dp.toPx()))
                for ((k, n) in names.withIndex()) {
                    val on = (1f - kotlin.math.abs(at - k)).coerceIn(0f, 1f)
                    drawText(n, lerp(Color.White.copy(alpha = 0.72f), scheme.onPrimary, on), Offset((size.width - n.size.width) / 2f, row * (2 - k) + (row - n.size.height) / 2f))
                }
            }
    )
}
/** Under the time on the picture: how far it is from the line that is nearest, or, the first times, how to go deeper. */
@Composable
internal fun BesideOnPicture(hand: TimeHand, near: () -> String?, hint: Boolean) {
    val told by rememberUpdatedState(near)
    val said by remember(hand, hint) { derivedStateOf { if (!hand.deepens || !hand.fine) null else if (hand.depth > 0) told() else if (hint && hand.held) "اسحب إصبعك إلى أعلى لزيادة الدقة" else null } }
    val now = said ?: return
    Text(
        now, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = TextStyle(textDirection = TextDirection.Rtl, fontFeatureSettings = "tnum", fontFamily = MaterialTheme.typography.labelLarge.fontFamily),
        modifier = Modifier.background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 3.dp)
    )
}
/** A step of the finger at each depth. */
internal val DEPTHS = listOf("إطار", "\u20660.01\u2069 ث", "\u20660.001\u2069 ث")

// ---------------------------------------------------------------------------- the clock

/**
 * A clock that runs with the film: its digits are laid out once and only drawn, each in a place of its own, as it runs (laying
 * out its text for every frame was much of what a playing film cost the screen's thread).
 */
@Composable
internal fun RunningClock(
    us: () -> Long, color: Color, size: TextUnit, modifier: Modifier = Modifier, fine: Color = color.copy(alpha = 0.6f), hours: Boolean = true,
    /** 3.0.64: of a line, which is seconds long: no minutes, and no noughts before them. */ bare: Boolean = false
) {
    val family = MaterialTheme.typography.labelLarge.fontFamily
    val measurer = rememberTextMeasurer(0)
    val faces = remember(size, family, measurer) {
        fun of(s: TextUnit, w: FontWeight) = ClockFace("0123456789:.".map { measurer.measure(it.toString(), TextStyle(fontSize = s, fontWeight = w, fontFamily = family, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr)) })
        of(size, FontWeight.Bold) to of(size * 0.84f, FontWeight.Bold)
    }
    val (big, small) = faces
    val time by rememberUpdatedState(us)
    val second by remember { derivedStateOf { time() / 1_000_000 } }
    val density = LocalDensity.current
    val wide = with(density) { (big.width(if (bare) "00" else if (hours) "00:00:00" else "00:00") + small.width(".000")).toDp() }
    val high = with(density) { big.high.toDp() }
    Spacer(
        modifier
            .size(wide, high)
            .semantics { text = AnnotatedString(videoClock(second.toDouble()).substringBefore('.')) }
            .drawBehind {
                var ms = (time() / 1000).coerceAtLeast(0)
                val h = ms / 3_600_000; ms %= 3_600_000
                val m = ms / 60_000; ms %= 60_000
                val s = ms / 1000; ms %= 1000
                var x = 0f
                fun two(f: ClockFace, v: Long, c: Color) { x = f.draw(this, (v / 10 % 10).toInt(), x, 0f, c); x = f.draw(this, (v % 10).toInt(), x, 0f, c) }
                if (bare) {
                    val all = h * 3600 + m * 60 + s
                    if (all >= 10) two(big, all % 100, color) else { x = big.width("0"); x = big.draw(this, all.toInt(), x, 0f, color) }
                } else {
                    if (hours) { two(big, h, color); x = big.draw(this, 10, x, 0f, color) }
                    two(big, m, color); x = big.draw(this, 10, x, 0f, color); two(big, s, color)
                }
                val low = big.base - small.base
                x = small.draw(this, 11, x, low, fine)
                x = small.draw(this, (ms / 100).toInt(), x, low, fine); x = small.draw(this, (ms / 10 % 10).toInt(), x, low, fine); small.draw(this, (ms % 10).toInt(), x, low, fine)
            }
    )
}

/** The ten digits, the colon and the point, laid out; every digit as wide as the widest. */
private class ClockFace(private val signs: List<TextLayoutResult>) {
    private val digit = signs.take(10).maxOf { it.size.width }.toFloat()
    val high = signs.maxOf { it.size.height }
    val base = signs[0].firstBaseline
    private fun wide(k: Int) = if (k < 10) digit else signs[k].size.width.toFloat()
    fun width(s: String) = s.sumOf { c -> wide(if (c.isDigit()) c - '0' else if (c == ':') 10 else 11).toDouble() }.toFloat()
    /** Draws sign [k] at [x]; where the next one goes. */
    fun draw(d: DrawScope, k: Int, x: Float, y: Float, color: Color): Float {
        val t = signs[k]
        d.drawText(t, color, Offset(x + (wide(k) - t.size.width) / 2f, y))
        return x + wide(k)
    }
}

/** On the picture while it goes frame by frame: the time of the frame shown, and that it does. */
@Composable
internal fun BoxScope.TimeOnPicture(hand: TimeHand, top: Dp = 8.dp, beside: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val there by remember(hand) { derivedStateOf { hand.fine || hand.open.value > 0f } }
    if (!there) return
    Column(
        Modifier.align(Alignment.TopCenter).padding(top = top).graphicsLayer { val a = few(hand.open.value); alpha = a; translationY = (a - 1f) * 8.dp.toPx() },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
    Row(
        Modifier
            .background(Color.Black.copy(alpha = 0.66f), RoundedCornerShape(50))
            .padding(start = 12.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        RunningClock({ hand.shown }, Color.White, 14.sp, fine = Color.White.copy(alpha = 0.78f))
        Text(
            if (hand.depth == 0) "إطار بإطار" else DEPTHS[hand.depth], color = scheme.onPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = TextDirection.Rtl),
            modifier = Modifier.background(scheme.primary, RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 2.dp)
        )
    }
    beside?.invoke()
    }
}
