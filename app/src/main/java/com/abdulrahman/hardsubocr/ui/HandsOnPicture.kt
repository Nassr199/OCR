package com.abdulrahman.hardsubocr.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssClip
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.AssMove
import com.abdulrahman.hardsubocr.core.AssPoint
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ============================================================================ the open line under the finger, on the picture (3.0.59)
//
// Aegisub's visual tools (src/visual_tool_drag.cpp, _rotatez, _rotatexy, _scale, _clip) by touch: a finger takes the line where it
// is to be, two make it larger and turn it; what is written is what they write: \pos or \move, \fs, \frz, \frx, \fry, \clip.

private val TURNS = arrayOf("frx", "fry", "frz", "fr", "fax", "fay")

/** A line turned in depth, as libass turns it (ass_render.c, calc_transform_matrix): about [at], px; [far]: how far the eye is, px. */
private class Turned(rx: Double, ry: Double, rz: Double, val at: Offset, val far: Double) {
    private val sx = -sin(rx * PI / 180); private val cx = cos(rx * PI / 180)
    private val sy = sin(ry * PI / 180); private val cy = cos(ry * PI / 180)
    private val sz = -sin(rz * PI / 180); private val cz = cos(rz * PI / 180)
    fun of(p: Offset): Offset {
        val x = (p.x - at.x).toDouble(); val y = (p.y - at.y).toDouble()
        val x2 = x * cz - y * sz; val y2 = x * sz + y * cz
        val y3 = y2 * cx; val z3 = y2 * sx
        val x4 = x2 * cy - z3 * sy; val z4 = x2 * sy + z3 * cy
        val k = far / max(far * 0.08, z4 + far)
        return Offset((at.x + x4 * k).toFloat(), (at.y + y3 * k).toFloat())
    }
}

/** What the tool in use shows and does over the picture; [still]: the film's picture as it is now, to take a colour from. */
@Composable
internal fun HandsOnPicture(screen: AssScreen, hands: LineHands, modifier: Modifier = Modifier, /** A touch that moves nothing. */ onTap: () -> Unit, /** Where the film is, ms from the open line's beginning. */ time: () -> Int?, /** 3.0.64: it plays; null: it is the line that is looked at, and its frame is there only for a finger. */ plays: Boolean? = null, still: () -> Bitmap?) {
    val ed = hands.ed
    val on = hands.on
    val follows = on == OnPicture.PLACE || on == OnPicture.TURN || on == OnPicture.CLIP
    LaunchedEffect(screen, follows) {
        if (!follows) { screen.follow(null); return@LaunchedEffect }
        snapshotFlow { Triple(hands.first, ed.head, hands.style) }.collect { (e, head, style) ->
            if (e == null || !drawable(e, style, ed.playRes.second, hands::named)) screen.follow(null) else screen.follow {
                // (where it lies before it is turned: the frame is turned with it)
                val l = TagLine.parse(e.text).free(*TURNS).let { if (style.angle != 0.0) it.whole(AssTag("frz", "0")) else it }
                SubFormats.toText(SubDoc(SubFormat.ASSA, head?.toString(), null, listOf(e.copy(text = l.toString()))), "")
            }
        }
    }
    if (on == OnPicture.NOTHING) return
    val view = LocalView.current
    val measurer = rememberTextMeasurer(8)
    val picture by rememberUpdatedState(still)
    val tap by rememberUpdatedState(onTap)
    val now by rememberUpdatedState(time)
    val touch = remember { Touch() }
    val seen by animateFloatAsState(if (touch.down) 1f else 0f, label = "handsDown")
    // (on a page that shows what a line looks like: there as it opens and while a finger is on it, and for a moment after)
    var there by remember { mutableStateOf(true) }
    if (plays != null) LaunchedEffect(touch.down, plays) { if (plays) there = false else if (touch.down) there = true else if (there) { kotlinx.coroutines.delay(1_500); there = false } }
    val frame by animateFloatAsState(if (plays == null || there || touch.down) 1f else 0f, label = "handsFrame")
    Box(
        modifier
            .clipToBounds()
            .pointerInput(hands, on) {
                when (on) {
                    OnPicture.PLACE -> places(hands, screen, touch, { tap() }) { view.feel(false) }
                    OnPicture.TURN -> turns(hands, touch, { tap() }) { view.feel(false) }
                    OnPicture.CLIP -> clips(hands, screen, touch, { tap() }) { view.feel(false) }
                    OnPicture.PICK -> picks(touch, picture) { hands.picks?.invoke(it) }
                    OnPicture.DRAW -> draws(hands, touch, { tap() }) { view.feel(false) }
                    OnPicture.NOTHING -> {}
                }
            }
            .drawBehind {
                when (on) {
                    OnPicture.PLACE -> if (frame > 0.004f) {
                        val all = Rect(Offset.Zero, size)
                        if (frame < 1f) drawContext.canvas.saveLayer(all, androidx.compose.ui.graphics.Paint().also { it.alpha = frame })
                        drawPlace(hands, screen, touch, seen, measurer, now())
                        if (frame < 1f) drawContext.canvas.restore()
                    }
                    OnPicture.TURN -> drawTurn(hands, screen, touch, seen, measurer, now())
                    OnPicture.CLIP -> drawClip(hands, screen, touch, measurer)
                    OnPicture.PICK -> drawPick(touch)
                    OnPicture.DRAW -> drawStrokes(hands, measurer)
                    OnPicture.NOTHING -> {}
                }
            }
    )
}

/** The finger that is down now, and what holds what is under it. */
private class Touch {
    var down by mutableStateOf(false)
    var middleX by mutableStateOf(false)
    var middleY by mutableStateOf(false)
    var at by mutableStateOf<Offset?>(null)
    var color by mutableStateOf(0)
    var picture: Bitmap? = null
}

private fun LineHands.px(p: AssPoint, s: Size): Offset = ed.playRes.let { (x, y) -> Offset((p.x / x * s.width).toFloat(), (p.y / y * s.height).toFloat()) }
private fun LineHands.of(p: Offset, s: Size): AssPoint = ed.playRes.let { (x, y) -> AssPoint(neat(p.x.toDouble() / s.width * x), neat(p.y.toDouble() / s.height * y)) }
/** No finer than a hand puts it: whole points in a script of a film's size. */
private fun LineHands.neat(d: Double): Double = if (ed.playRes.second >= 480) Math.round(d).toDouble() else Math.round(d * 10) / 10.0
private fun Rect.on(s: Size) = Rect(left * s.width, top * s.height, right * s.width, bottom * s.height)
private fun Rect.corners() = listOf(topLeft, topRight, bottomRight, bottomLeft)

// ---------------------------------------------------------------------------- a stroke of the finger (3.0.63)

/** One stroke after another, as many as are asked for; the next one after them begins anew. */
private suspend fun PointerInputScope.draws(hands: LineHands, touch: Touch, tap: () -> Unit, felt: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val s = Size(size.width.toFloat().coerceAtLeast(1f), size.height.toFloat().coerceAtLeast(1f))
    val before = hands.drawn.let { if (it.size >= 2 * hands.strokes) emptyList() else it }
    var began = false
    try {
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: break
            if (!began) { if ((c.position - down.position).getDistance() < viewConfiguration.touchSlop) continue; began = true; touch.down = true; felt() }
            c.consume()
            hands.drawn = before + hands.of(down.position, s) + hands.of(c.position, s)
        }
    } finally { touch.down = false }
    if (!began) tap()
}

private fun DrawScope.drawStrokes(hands: LineHands, measurer: TextMeasurer) {
    for ((k, q) in hands.drawn.chunked(2).withIndex()) if (q.size == 2) {
        val a = hands.px(q[0], size); val z = hands.px(q[1], size); val way = z - a; val long = way.getDistance(); if (long < 1f) continue
        val u = way / long; val tip = 9.dp.toPx(); val end = if (hands.strokes == 1) z - u * tip else z
        drawLine(Color.Black.copy(alpha = 0.42f), a, end, 4.dp.toPx()); drawLine(AIM, a, end, 2.dp.toPx())
        held(a)
        if (hands.strokes == 1) { val side = Offset(-u.y, u.x) * 5.dp.toPx(); drawPath(Path().apply { moveTo(z.x, z.y); lineTo((end + side).x, (end + side).y); lineTo((end - side).x, (end - side).y); close() }, AIM) }
        else { held(z); said(measurer, "${k + 1}", Offset((a.x + z.x) / 2, (a.y + z.y) / 2 + 8.dp.toPx())) }
    }
}

// ---------------------------------------------------------------------------- its place, its size, its turning

private suspend fun PointerInputScope.places(hands: LineHands, screen: AssScreen, touch: Touch, tap: () -> Unit, felt: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val s = Size(size.width.toFloat().coerceAtLeast(1f), size.height.toFloat().coerceAtLeast(1f))
    val from = hands.anchor() ?: return@awaitEachGesture
    val goes = AssLine.move(hands.line)
    val usual = hands.first?.let { AssLine.usual(hands.line, hands.style, it.info, hands.ed.playRes) }
    val box = screen.box
    val high = hands.look.size
    val turned = hands.look[AssProp.TURN_Z]
    // of a line that moves, the end that is under the finger goes; both, where neither is
    val reach = 34.dp.toPx()
    val part = if (goes == null) 0 else {
        val a = (hands.px(goes.from, s) - down.position).getDistance(); val b = (hands.px(goes.to, s) - down.position).getDistance()
        if (b < reach && b <= a) 2 else if (a < reach) 1 else 0
    }
    val hold = 7.dp.toPx()
    var pan = Offset.Zero
    var zoom = 1f
    var rot = 0f
    var began = false
    try {
        while (true) {
            val ev = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            pan += ev.calculatePan()
            if (pressed.size >= 2) { zoom *= ev.calculateZoom(); rot += ev.calculateRotation() }
            if (!began) {
                if (pan.getDistance() < viewConfiguration.touchSlop && abs(zoom - 1f) < 0.04f && abs(rot) < 3f) continue
                began = true; touch.down = true; pan = Offset.Zero; zoom = 1f; rot = 0f
                hands.holds(); felt()
            }
            ev.changes.forEach { it.consume() }
            var by = pan
            // the middle of the picture holds the line a little, and so does the place it has by itself
            var mx = false; var my = false
            if (box != null && part == 0) {
                val c = box.on(s).center + pan
                if (abs(c.x - s.width / 2) < hold) { by = by.copy(x = by.x - (c.x - s.width / 2)); mx = true }
                if (abs(c.y - s.height / 2) < hold) { by = by.copy(y = by.y - (c.y - s.height / 2)); my = true }
            }
            if (usual != null && part == 0 && goes == null) {
                val at = hands.px(from, s) + pan; val own = hands.px(usual, s)
                if (!mx && abs(at.x - own.x) < hold) { by = by.copy(x = own.x - hands.px(from, s).x); mx = abs(own.x - s.width / 2) < 1f }
                if (!my && abs(at.y - own.y) < hold) by = by.copy(y = own.y - hands.px(from, s).y)
            }
            if (mx && !touch.middleX || my && !touch.middleY) felt()
            touch.middleX = mx; touch.middleY = my
            val (rx, ry) = hands.ed.playRes
            hands.moved(by.x.toDouble() / s.width * rx, by.y.toDouble() / s.height * ry, part, hands::neat)
            if (zoom != 1f) hands.number(AssProp.SIZE, (high * zoom).let { if (it >= 20) Math.round(it).toDouble() else Math.round(it * 2) / 2.0 }.coerceIn(1.0, 2000.0), held = true)
            if (rot != 0f) hands.number(AssProp.TURN_Z, upright(turned - rot), held = true)
        }
    } finally { touch.down = false; touch.middleX = false; touch.middleY = false }
    if (!began) tap()
}

/** An angle between −180 and 180, a tenth fine; upright and on its side hold it a little. */
internal fun upright(d: Double, hold: Double = 2.5): Double {
    val a = ((d % 360) + 540) % 360 - 180
    val q = Math.round(a / 90) * 90.0
    return if (abs(a - q) < hold) (if (q == -180.0) 180.0 else q) + 0.0 else Math.round(a * 10) / 10.0
}

/** The line's turning, as it is on the picture [ms] from its beginning. */
private fun LineHands.turned(s: Size, ms: Int?): Turned {
    val l = lookAt(ms)
    val e = first
    val origin = AssLine.origin(line) ?: AssLine.move(line)?.let { if (ms == null || e == null) null else AssLine.at(it, ms, (e.endMs - e.startMs).toInt()) } ?: anchor() ?: AssPoint(0.0, 0.0)
    val film = ed.film?.second ?: 1080
    return Turned(l[AssProp.TURN_X], l[AssProp.TURN_Y], l[AssProp.TURN_Z], px(origin, s), 312.5 * s.height / film)
}

private fun DrawScope.frame(points: List<Offset>, alpha: Float) {
    val path = Path().apply { moveTo(points[0].x, points[0].y); for (p in points.drop(1)) lineTo(p.x, p.y); close() }
    drawPath(path, Color.Black.copy(alpha = 0.45f * alpha), style = Stroke(2.6.dp.toPx()))
    drawPath(path, Color.White.copy(alpha = alpha), style = Stroke(1.1.dp.toPx()))
    for (p in points) { drawCircle(Color.Black.copy(alpha = 0.4f * alpha), 4.2.dp.toPx(), p); drawCircle(Color.White.copy(alpha = alpha), 3.2.dp.toPx(), p) }
}

/** The point a line is held by. */
private fun DrawScope.held(p: Offset, alpha: Float = 1f) {
    drawCircle(Color.Black.copy(alpha = 0.45f * alpha), 6.4.dp.toPx(), p, style = Stroke(3.dp.toPx()))
    drawCircle(AIM.copy(alpha = alpha), 6.4.dp.toPx(), p, style = Stroke(1.6.dp.toPx()))
    drawCircle(AIM.copy(alpha = alpha), 1.7.dp.toPx(), p)
}
private val AIM = Color(0xFFFFC94D)

private fun DrawScope.said(measurer: TextMeasurer, text: String, at: Offset) {
    val t = measurer.measure(text, TextStyle(color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
    val pad = Offset(8.dp.toPx(), 3.dp.toPx())
    val w = t.size.width + 2 * pad.x; val h = t.size.height + 2 * pad.y
    val x = (at.x - w / 2).coerceIn(4.dp.toPx(), max(4.dp.toPx(), size.width - w - 4.dp.toPx())); val y = at.y.coerceIn(4.dp.toPx(), max(4.dp.toPx(), size.height - h - 4.dp.toPx()))
    drawRoundRect(Color.Black.copy(alpha = 0.66f), Offset(x, y), Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
    drawText(t, topLeft = Offset(x, y) + pad)
}

/** The middle of the picture, and the part of it that is seen on every screen. */
private fun DrawScope.guides(touch: Touch, alpha: Float) {
    if (alpha <= 0f) return
    fun line(a: Offset, b: Offset, on: Boolean) = drawLine(if (on) AIM.copy(alpha = alpha) else Color.White.copy(alpha = 0.3f * alpha), a, b, (if (on) 1.4f else 1f).dp.toPx())
    line(Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), touch.middleX)
    line(Offset(0f, size.height / 2), Offset(size.width, size.height / 2), touch.middleY)
    val m = Offset(size.width * 0.05f, size.height * 0.05f)
    drawRect(Color.White.copy(alpha = 0.2f * alpha), m, Size(size.width - 2 * m.x, size.height - 2 * m.y), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
}

private fun DrawScope.drawPlace(hands: LineHands, screen: AssScreen, touch: Touch, seen: Float, measurer: TextMeasurer, ms: Int?) {
    guides(touch, seen)
    val at = hands.anchor() ?: return
    val turned = hands.turned(size, ms)
    val box = screen.box?.on(size)
    val goes = AssLine.move(hands.line)
    if (box != null) {
        val b = box.inflate(5.dp.toPx())
        // (a line on its way: its frame where it is now)
        frame(b.corners().map(turned::of), 0.92f)
    }
    if (goes != null) {
        val a = hands.px(goes.from, size); val z = hands.px(goes.to, size)
        val way = z - a
        val long = way.getDistance()
        if (long > 18.dp.toPx()) {
            val u = way / long
            val tip = z - u * 9.dp.toPx(); val back = tip - u * 9.dp.toPx(); val side = Offset(-u.y, u.x) * 4.5.dp.toPx()
            drawLine(Color.Black.copy(alpha = 0.4f), a + u * 9.dp.toPx(), back, 3.4.dp.toPx())
            drawLine(AIM, a + u * 9.dp.toPx(), back, 1.6.dp.toPx())
            drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo((back + side).x, (back + side).y); lineTo((back - side).x, (back - side).y); close() }, AIM)
        }
        held(a); held(z)
        if (seen > 0f) said(measurer, "${n(goes.from.x)}, ${n(goes.from.y)}  →  ${n(goes.to.x)}, ${n(goes.to.y)}", Offset(size.width / 2, 6.dp.toPx()))
    } else {
        held(hands.px(at, size))
        if (seen > 0f) said(measurer, "${n(at.x)}, ${n(at.y)}   ${n(hands.look.size)}   ${n(hands.look[AssProp.TURN_Z])}°", Offset(size.width / 2, 6.dp.toPx()))
    }
}
private fun n(d: Double) = AssWords.number(d, 1)

private suspend fun PointerInputScope.turns(hands: LineHands, touch: Touch, tap: () -> Unit, felt: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val s = Size(size.width.toFloat(), size.height.toFloat())
    val about = hands.px(AssLine.origin(hands.line) ?: hands.anchor() ?: return@awaitEachGesture, s)
    val l = hands.look
    val x0 = l[AssProp.TURN_X]; val y0 = l[AssProp.TURN_Y]; val z0 = l[AssProp.TURN_Z]
    val leans = hands.leans
    var pan = Offset.Zero
    var rot = 0f
    var began = false
    fun angle(p: Offset) = atan2((p.y - about.y).toDouble(), (p.x - about.x).toDouble()) * 180 / PI
    var was = angle(down.position)
    var sum = 0.0
    try {
        while (true) {
            val ev = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            pan += ev.calculatePan()
            if (pressed.size >= 2) rot += ev.calculateRotation()
            val p = pressed.first().position
            val now = angle(p)
            // (round the middle of the turning; from very near it, a finger's angle says nothing)
            if (pressed.size == 1 && (p - about).getDistance() > 14.dp.toPx()) sum += ((now - was + 540) % 360) - 180
            was = now
            if (!began) {
                if (pan.getDistance() < viewConfiguration.touchSlop && abs(rot) < 2f) continue
                began = true; touch.down = true; hands.holds(); felt()
            }
            ev.changes.forEach { it.consume() }
            if (leans) {
                val k = 0.45 / density
                hands.number(AssProp.TURN_X, upright(x0 - pan.y * k, 1.5), held = true)
                hands.number(AssProp.TURN_Y, upright(y0 + pan.x * k, 1.5), held = true)
            } else hands.number(AssProp.TURN_Z, upright(z0 - sum - rot), held = true)
        }
    } finally { touch.down = false }
    if (!began) tap()
}

private fun DrawScope.drawTurn(hands: LineHands, screen: AssScreen, touch: Touch, seen: Float, measurer: TextMeasurer, ms: Int?) {
    val t = hands.turned(size, ms)
    val l = hands.look
    val box = screen.box?.on(size)
    if (hands.leans) {
        // a plate that lies as the letters do
        val r = 5; val step = 16.dp.toPx()
        for (i in -r..r) {
            val a = (1f - abs(i) / (r + 1f)) * 0.75f
            fun line(from: Offset, to: Offset, c: Color, w: Float) = drawLine(c, t.of(t.at + from), t.of(t.at + to), w)
            val c = if (i == 0) AIM else Color.White.copy(alpha = a)
            val w = (if (i == 0) 1.6f else 1f).dp.toPx()
            line(Offset(i * step, -r * step), Offset(i * step, r * step), c, w)
            line(Offset(-r * step, i * step), Offset(r * step, i * step), c, w)
        }
    } else {
        val r = min(size.minDimension * 0.42f, max(46.dp.toPx(), (box?.let { hypot(it.width, it.height) / 2f } ?: 0f)))
        drawCircle(Color.Black.copy(alpha = 0.35f), r, t.at, style = Stroke(4.dp.toPx()))
        drawCircle(Color.White.copy(alpha = 0.85f), r, t.at, style = Stroke(1.4.dp.toPx()))
        for (k in 0 until 24) {
            val a = k * PI / 12; val long = (if (k % 6 == 0) 9 else 5).dp.toPx()
            val u = Offset(cos(a).toFloat(), sin(a).toFloat())
            drawLine(Color.White.copy(alpha = 0.7f), t.at + u * (r - long), t.at + u * r, 1.dp.toPx())
        }
        val a = -l[AssProp.TURN_Z] * PI / 180
        val u = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(AIM, t.at - u * r, t.at + u * r, 1.6.dp.toPx())
        for (p in listOf(t.at + u * r, t.at - u * r)) { drawCircle(Color.Black.copy(alpha = 0.4f), 8.dp.toPx(), p); drawCircle(AIM, 6.5.dp.toPx(), p) }
    }
    if (box != null) frame(box.inflate(5.dp.toPx()).corners().map(t::of), 0.85f)
    held(t.at)
    if (seen > 0f) said(measurer, if (hands.leans) "${n(l[AssProp.TURN_X])}°   ${n(l[AssProp.TURN_Y])}°" else "${n(l[AssProp.TURN_Z])}°", Offset(size.width / 2, 6.dp.toPx()))
}

// ---------------------------------------------------------------------------- the part of it that is seen

private fun LineHands.clipOn(screen: AssScreen, s: Size): Rect? {
    val (x, y) = ed.playRes
    val c = AssLine.clip(line)
    if (c != null && c.drawing == null) return Rect(min(c.x1, c.x2).toFloat() / x * s.width, min(c.y1, c.y2).toFloat() / y * s.height, max(c.x1, c.x2).toFloat() / x * s.width, max(c.y1, c.y2).toFloat() / y * s.height)
    return screen.box?.on(s)?.let { b -> b.inflate(min(s.width, s.height) * 0.04f).intersect(Rect(Offset.Zero, s)) }
}

private suspend fun PointerInputScope.clips(hands: LineHands, screen: AssScreen, touch: Touch, tap: () -> Unit, felt: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val s = Size(size.width.toFloat(), size.height.toFloat())
    val r = hands.clipOn(screen, s) ?: return@awaitEachGesture
    val reach = 26.dp.toPx()
    val p = down.position
    // the sides that go with the finger: those it came down near; inside, all of them
    val near = r.inflate(reach).contains(p)
    var left = near && abs(p.x - r.left) < reach; var right = near && !left && abs(p.x - r.right) < reach
    var top = near && abs(p.y - r.top) < reach; var bottom = near && !top && abs(p.y - r.bottom) < reach
    if (!left && !right && !top && !bottom) { if (!r.contains(p)) return@awaitEachGesture; left = true; right = true; top = true; bottom = true }
    val all = left && right
    var pan = Offset.Zero
    var began = false
    val (x, y) = hands.ed.playRes
    try {
        while (true) {
            val ev = awaitPointerEvent()
            if (ev.changes.none { it.pressed }) break
            pan += ev.calculatePan()
            if (!began) { if (pan.getDistance() < viewConfiguration.touchSlop) continue; began = true; touch.down = true; hands.holds(); felt() }
            ev.changes.forEach { it.consume() }
            val by = if (!all) pan else Offset(pan.x.coerceIn(-r.left, max(-r.left, s.width - r.right)), pan.y.coerceIn(-r.top, max(-r.top, s.height - r.bottom)))
            val a = Rect(if (left) r.left + by.x else r.left, if (top) r.top + by.y else r.top, if (right) r.right + by.x else r.right, if (bottom) r.bottom + by.y else r.bottom)
            fun ax(v: Float) = (v.coerceIn(0f, s.width) / s.width * x).roundToInt()
            fun ay(v: Float) = (v.coerceIn(0f, s.height) / s.height * y).roundToInt()
            hands.whole(held = true) { l, _ -> AssLine.clipped(l, AssClip(ax(a.left), ay(a.top), ax(a.right), ay(a.bottom), AssLine.clip(l)?.inverse == true)) }
        }
    } finally { touch.down = false }
    if (!began) tap()
}

private fun DrawScope.drawClip(hands: LineHands, screen: AssScreen, touch: Touch, measurer: TextMeasurer) {
    val r = hands.clipOn(screen, size) ?: return
    val c = AssLine.clip(hands.line)
    if (c?.drawing != null) return
    val set = c != null
    val shade = Color.Black.copy(alpha = if (set) 0.42f else 0.16f)
    if (c?.inverse == true) drawRect(shade, r.topLeft, r.size)
    else clipRect(r.left, r.top, r.right, r.bottom, ClipOp.Difference) { drawRect(shade) }
    val edge = Stroke(1.4.dp.toPx(), pathEffect = if (set) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
    drawRect(Color.Black.copy(alpha = 0.4f), r.topLeft, r.size, style = Stroke(3.dp.toPx()))
    drawRect(Color.White, r.topLeft, r.size, style = edge)
    val long = min(16.dp.toPx(), min(r.width, r.height) / 3f); val w = 3.4.dp.toPx()
    for ((p, dx, dy) in listOf(Triple(r.topLeft, 1f, 1f), Triple(r.topRight, -1f, 1f), Triple(r.bottomRight, -1f, -1f), Triple(r.bottomLeft, 1f, -1f))) {
        drawLine(Color.White, p, p + Offset(long * dx, 0f), w); drawLine(Color.White, p, p + Offset(0f, long * dy), w)
    }
    if (touch.down && c != null) said(measurer, "${c.x1}, ${c.y1}  →  ${c.x2}, ${c.y2}", Offset(size.width / 2, 6.dp.toPx()))
}

// ---------------------------------------------------------------------------- a colour of the film

/** A colour taken from the picture [still] by a finger on it. */
@Composable
internal fun PickOnPicture(modifier: Modifier, still: () -> Bitmap?, onPick: (Int) -> Unit) {
    val touch = remember { Touch() }
    val picture by rememberUpdatedState(still)
    val act by rememberUpdatedState(onPick)
    Box(modifier.clipToBounds().pointerInput(touch) { picks(touch, { picture() }) { act(it) } }.drawBehind { drawPick(touch) })
}

private suspend fun PointerInputScope.picks(touch: Touch, still: () -> Bitmap?, onPick: (Int) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    down.consume()
    touch.picture = still()
    fun at(p: Offset) {
        val b = touch.picture ?: return
        val x = (p.x / size.width * b.width).toInt().coerceIn(0, b.width - 1); val y = (p.y / size.height * b.height).toInt().coerceIn(0, b.height - 1)
        touch.at = Offset(p.x.coerceIn(0f, size.width.toFloat()), p.y.coerceIn(0f, size.height.toFloat()))
        // the mean of the nine points about it: one point of a film is never quite its colour
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (j in -1..1) for (i in -1..1) {
            val c = b.getPixel((x + i).coerceIn(0, b.width - 1), (y + j).coerceIn(0, b.height - 1))
            r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; bl += c and 0xFF; n++
        }
        touch.color = AssColor.of((r + n / 2) / n, (g + n / 2) / n, (bl + n / 2) / n)
    }
    at(down.position)
    var there = true
    while (true) {
        val ev = awaitPointerEvent()
        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
        c.consume()
        if (!c.pressed) break
        if (ev.changes.count { it.pressed } > 1) there = false
        at(c.position)
    }
    val got = touch.color
    val had = touch.at != null
    touch.at = null
    touch.picture = null
    if (there && had) onPick(got)
}

private fun DrawScope.drawPick(touch: Touch) {
    val p = touch.at ?: return
    val b = touch.picture ?: return
    val r = 34.dp.toPx()
    // over the finger, or under it where there is no room
    val c = Offset(p.x.coerceIn(r + 4.dp.toPx(), max(r + 4.dp.toPx(), size.width - r - 4.dp.toPx())), if (p.y - r * 1.9f > r) p.y - r * 1.9f else (p.y + r * 1.9f).coerceAtMost(size.height - r - 4.dp.toPx()))
    val zoom = 7f
    val w = (2 * r / zoom / size.width * b.width).roundToInt().coerceAtLeast(3); val h = (2 * r / zoom / size.height * b.height).roundToInt().coerceAtLeast(3)
    val x = (p.x / size.width * b.width).toInt(); val y = (p.y / size.height * b.height).toInt()
    clipPath(Path().apply { addOval(Rect(c, r)) }) {
        drawRect(Color.Black)
        drawImage(b.asImageBitmap(), IntOffset(x - w / 2, y - h / 2), IntSize(w, h), IntOffset((c.x - r).roundToInt(), (c.y - r).roundToInt()), IntSize((2 * r).roundToInt(), (2 * r).roundToInt()), filterQuality = FilterQuality.None)
    }
    drawCircle(Color(AssColor.toArgb(touch.color)), r, c, style = Stroke(7.dp.toPx()))
    drawCircle(Color.White, r + 4.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
    val k = 5.dp.toPx()
    drawRect(Color.White, c - Offset(k, k), Size(2 * k, 2 * k), style = Stroke(1.4.dp.toPx()))
    drawCircle(Color.White, 5.dp.toPx(), p, style = Stroke(1.6.dp.toPx()))
}
