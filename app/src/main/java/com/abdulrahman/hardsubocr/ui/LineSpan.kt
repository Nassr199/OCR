package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.Label
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// ============================================================================ the time a line is there, and two places in it (3.0.59)

/** What is drawn of a line's time between its two places: it appears and goes; it changes evenly, or faster at first or at last ([accel]). */
internal enum class SpanShape { FADES, CHANGES }

/**
 * The [length] ms a line is there, from its beginning at the left as the film's own strips have it, with two places in it, [a] and
 * [b], each under a finger; under them what they are called and how much they are, to be written by hand. [film]: where the film is,
 * ms from the line's beginning.
 */
@Composable
internal fun LineSpan(
    shape: SpanShape, length: Int, a: Int, b: Int, names: Pair<String, String>, values: Pair<Int, Int>, onHold: () -> Unit, onChange: (Int, Int) -> Unit, onValues: (Int, Int) -> Unit,
    film: () -> Int?, accel: Double = 1.0
) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val view = LocalView.current
    val whole = length.coerceAtLeast(1)
    var part by remember { mutableIntStateOf(0) }
    val now by rememberUpdatedState(Triple(a.coerceIn(0, whole), b.coerceIn(0, whole), whole))
    val holds by rememberUpdatedState(onHold)
    val act by rememberUpdatedState(onChange)
    val one by animateFloatAsState(if (part == 1) 1f else 0f, Motion.quick(), label = "spanFrom")
    val two by animateFloatAsState(if (part == 2) 1f else 0f, Motion.quick(), label = "spanTo")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth().height(70.dp)
                    .semantics { contentDescription = "${names.first}، ${names.second}"; stateDescription = "${values.first}، ${values.second}" }
                    .pointerInput(Unit) {
                        val pad = PAD.toPx()
                        awaitEachGesture {
                            val d = awaitFirstDown(requireUnconsumed = false)
                            val (a0, b0, all) = now
                            val room = size.width - 2 * pad
                            fun x(ms: Int) = pad + room * ms / all
                            var which = 0
                            val na = abs(d.position.x - x(a0)); val nb = abs(d.position.x - x(b0))
                            if (abs(na - nb) > 10.dp.toPx() || a0 == b0 && (a0 == 0 || a0 == all)) which = if (a0 == b0) (if (a0 == 0) 2 else 1) else if (na < nb) 1 else 2
                            var dx = 0f; var dy = 0f
                            var began = false
                            var last = -1
                            try {
                                while (true) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                                    if (!c.pressed) break
                                    val m = c.positionChange()
                                    dx += m.x; dy += m.y
                                    if (!began) {
                                        val slop = viewConfiguration.touchSlop
                                        if (abs(dy) > slop && abs(dy) > abs(dx)) return@awaitEachGesture
                                        if (abs(dx) < slop * 0.6f) continue
                                        // (both under the finger: the one on the side it goes to)
                                        if (which == 0) which = if (dx < 0) 1 else 2
                                        began = true; part = which; dx = 0f
                                        holds(); view.feel(false)
                                    }
                                    c.consume()
                                    val from = if (which == 1) a0 else b0
                                    var to = ((from + dx / room * all) / 10f).roundToInt() * 10
                                    // its beginning and its end hold it a little
                                    if (to < all * 0.012f) to = 0
                                    if (all - to < all * 0.012f) to = all
                                    to = if (which == 1) to.coerceIn(0, b0) else to.coerceIn(a0, all)
                                    if (to != last) { if (last >= 0 && (to == 0 || to == all)) view.feel(false); last = to; if (which == 1) act(to, b0) else act(a0, to) }
                                }
                            } finally { part = 0 }
                        }
                    }
                    .drawBehind {
                        val pad = PAD.toPx()
                        val box = Rect(pad, 9.dp.toPx(), size.width - pad, size.height - 9.dp.toPx())
                        fun x(ms: Int) = box.left + box.width * ms / whole
                        val xa = x(now.first); val xb = x(now.second)
                        val low = box.bottom; val top = box.top + 5.dp.toPx()
                        val ground = Rect(pad - 8.dp.toPx(), box.top - 6.dp.toPx(), size.width - pad + 8.dp.toPx(), box.bottom + 6.dp.toPx())
                        drawRoundRect(ink.copy(alpha = 0.055f), ground.topLeft, ground.size, CornerRadius(13.dp.toPx()))
                        // tenths of a second, or seconds, whichever there is room for
                        val per = listOf(100, 250, 500, 1000, 2000, 5000, 10000).firstOrNull { box.width * it / whole >= 9.dp.toPx() } ?: 30_000
                        var t = per
                        while (t < whole) { val s = t % 1000 == 0; drawLine(ink.copy(alpha = if (s) 0.3f else 0.15f), Offset(x(t), low + 6.dp.toPx() - (if (s) 7 else 4).dp.toPx()), Offset(x(t), low + 6.dp.toPx()), 1.dp.toPx()); t += per }
                        val line = Path(); val fill = Path()
                        when (shape) {
                            SpanShape.FADES -> { line.moveTo(box.left, low); line.lineTo(xa, top); line.lineTo(xb, top); line.lineTo(box.right, low) }
                            SpanShape.CHANGES -> {
                                line.moveTo(box.left, low); line.lineTo(xa, low)
                                val n = 24
                                for (k in 1..n) { val f = k / n.toFloat(); line.lineTo(xa + (xb - xa) * f, low - (low - top) * f.toDouble().pow(accel.coerceIn(0.05, 20.0)).toFloat()) }
                                line.lineTo(box.right, top)
                            }
                        }
                        fill.addPath(line); fill.lineTo(box.right, low); fill.lineTo(box.left, low); fill.close()
                        drawPath(fill, scheme.primary.copy(alpha = 0.16f))
                        drawPath(line, scheme.primary, style = Stroke(1.8.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        film()?.takeIf { it in 0..whole }?.let { drawLine(ink.copy(alpha = 0.55f), Offset(x(it), ground.top + 3.dp.toPx()), Offset(x(it), ground.bottom - 3.dp.toPx()), 1.4.dp.toPx()) }
                        val ya = if (shape == SpanShape.FADES) top else low; val yb = top
                        hold(Offset(xa, ya), one, scheme.primary, scheme.surface); hold(Offset(xb, yb), two, scheme.primary, scheme.surface)
                    }
            )
            Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                val range = 0.0..max(whole, 1).toDouble()
                Named(names.first, values.first, range) { onHold(); onValues(it, values.second) }
                Spacer(Modifier.weight(1f))
                Named(names.second, values.second, range) { onHold(); onValues(values.first, it) }
            }
        }
    }
}
private val PAD = 16.dp

private fun DrawScope.hold(at: Offset, lit: Float, c: Color, ground: Color) {
    val r = (7.5f + 2f * lit).dp.toPx()
    drawCircle(c.copy(alpha = 0.22f * lit), r * 2f, at)
    drawCircle(ground, r, at)
    drawCircle(c, r, at, style = Stroke(2.6.dp.toPx()))
}

/** A place in the time: what it is called, and its milliseconds. */
@Composable
internal fun Named(name: String, ms: Int, range: ClosedFloatingPointRange<Double>, onValue: (Int) -> Unit) {
    val ink = LocalContentColor.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(name, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = ink.copy(alpha = 0.72f))
            Spacer(Modifier.width(2.dp))
            NumberCell(name, ms.toDouble(), "", 0, range, Modifier.width(54.dp), ink, align = TextAlign.Center) { onValue(it.roundToInt()) }
            Label("م.ث", fontSize = 11.5.sp, color = ink.copy(alpha = 0.55f), tail = false)
        }
    }
}
