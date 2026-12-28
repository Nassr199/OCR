package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// ============================================================================ numbers set by hand (3.0.59)

/** The wheel of a number: where it is turned to, in steps, and what turns it. */
@Stable
private class Wheel(at: Double) {
    var at by mutableDoubleStateOf(at)
    var held by mutableStateOf(false)
    /** The last step it gave. */
    var said = at.roundToLong()
    var runs: Job? = null
    /** When it was felt last: a wheel that runs fast is felt as one, not as every mark of it. */
    var felt = 0L
}

/**
 * A number on a wheel with its marks, turned under the finger and let run: what stands at the needle in the middle is the value. It
 * has no length of its own to be divided among all its values, as a slider has, so that a letter's size and half a point of a border
 * are both set as finely as they need. [rest]: where it is without being set (its mark has a point under it, and holds the wheel a
 * little). [value] null: not one and the same for all that it is set for.
 */
@Composable
internal fun ValueRuler(
    name: String, value: Double?, step: Double, range: ClosedFloatingPointRange<Double>, onHold: () -> Unit, onValue: (Double) -> Unit,
    modifier: Modifier = Modifier, rest: Double? = null, enabled: Boolean = true, each: Dp = 7.dp, major: Int = 10
) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val shown = value ?: rest ?: range.start.coerceAtLeast(0.0)
    val wheel = remember { Wheel(shown / step) }
    val act by rememberUpdatedState(onValue)
    val holds by rememberUpdatedState(onHold)
    val able by rememberUpdatedState(enabled)
    val low = range.start / step; val high = range.endInclusive / step
    val home = rest?.let { it / step }
    // set from elsewhere (typed, undone, another line's): it turns to it
    LaunchedEffect(shown, step) {
        val to = shown / step
        if (wheel.held || wheel.runs?.isActive == true || abs(to - wheel.at) < 1e-6) return@LaunchedEffect
        wheel.said = to.roundToLong()
        if (abs(to - wheel.at) > 60) { wheel.at = to; return@LaunchedEffect }
        val from = wheel.at
        AnimationState(0f).animateTo(1f, spring(1f, 700f)) { if (!wheel.held) wheel.at = from + (to - from) * this.value }
    }
    fun turned(to: Double) {
        wheel.at = to.coerceIn(low, high)
        val now = wheel.at.roundToLong()
        if (now == wheel.said) return
        wheel.said = now
        System.nanoTime().let { if (it - wheel.felt > 24_000_000L) { wheel.felt = it; view.feel(false) } }
        act((now * step).coerceIn(range.start, range.endInclusive))
    }
    val lit by animateFloatAsState(if (wheel.held) 1f else 0f, Motion.quick(), label = "wheel")
    Box(
        modifier
            .height(40.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.38f }
            .semantics {
                contentDescription = name
                stateDescription = value?.let { AssWords.number(it, 3) } ?: "قيم مختلفة"
                setProgress { to -> if (!able) false else { holds(); act(Math.round(to / step) * step); true } }
            }
            .pointerInput(Unit) {
                val px = each.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!able) return@awaitEachGesture
                    // (a finger on it as it runs stops it)
                    val ran = wheel.runs?.isActive == true
                    wheel.runs?.cancel(); wheel.runs = null
                    val track = VelocityTracker().apply { addPointerInputChange(down) }
                    var dx = 0f; var dy = 0f
                    var began = ran
                    if (ran) down.consume()
                    val slop = viewConfiguration.touchSlop
                    var from = wheel.at
                    try {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            track.addPointerInputChange(c)
                            val d = c.positionChange()
                            dx += d.x; dy += d.y
                            if (!began) {
                                if (abs(dy) > slop && abs(dy) > abs(dx)) return@awaitEachGesture
                                if (abs(dx) < slop * 0.6f) continue
                                began = true; dx = 0f; from = wheel.at
                                holds()
                            }
                            wheel.held = true
                            c.consume()
                            // the home mark holds it a little
                            val to = from - dx / px
                            turned(if (home != null && abs(to - home) < 0.8) home else to)
                        }
                    } finally { wheel.held = false }
                    if (!began) return@awaitEachGesture
                    val v = -track.calculateVelocity().x / px
                    wheel.runs = scope.launch {
                        val fast = abs(v) > 14f
                        val base = wheel.at
                        if (fast) AnimationState(0f, v).animateDecay(exponentialDecay(1.9f, 1.2f)) {
                            turned(base + this.value)
                            if (wheel.at <= low || wheel.at >= high) cancelAnimation()
                        }
                        val now = wheel.at; val to = Math.round(now).toDouble()
                        AnimationState(0f).animateTo(1f, spring(1f, 900f)) { wheel.at = (now + (to - now) * this.value).coerceIn(low, high) }
                    }
                }
            }
            .drawBehind {
                val px = each.toPx()
                val at = wheel.at
                val mid = size.width / 2f
                val cy = size.height / 2f
                val n = ceil(mid / px).toInt()
                val first = floor(at).toLong() - n
                for (i in first..first + 2 * n + 1) {
                    if (i < low - 1e-6 || i > high + 1e-6) continue
                    val x = mid + ((i - at) * px).toFloat()
                    val far = abs(x - mid) / mid
                    if (far >= 1f) continue
                    val big = i % major == 0L; val half = major % 2 == 0 && i % (major / 2) == 0L
                    val h = (if (big) 15 else if (half) 11 else 7).dp.toPx()
                    val a = (1f - far * far) * (if (big) 0.62f else if (half) 0.46f else 0.32f)
                    drawLine(ink.copy(alpha = a), Offset(x, cy - h / 2f), Offset(x, cy + h / 2f), 1.3.dp.toPx())
                }
                if (home != null) {
                    val x = mid + ((home - at) * px).toFloat()
                    if (abs(x - mid) < mid - 3.dp.toPx()) drawCircle(ink.copy(alpha = 0.55f * (1f - (x - mid) * (x - mid) / (mid * mid))), 1.9.dp.toPx(), Offset(x, cy + 14.dp.toPx()))
                }
                val high1 = (20 + 4 * lit).dp.toPx(); val w = (2.4f + 0.6f * lit).dp.toPx()
                drawRoundRect(if (value == null) ink.copy(alpha = 0.4f) else scheme.primary, Offset(mid - w / 2f, cy - high1 / 2f), Size(w, high1), CornerRadius(w / 2f))
            }
    )
}

/**
 * A number of a tool on a row of its own: its name, its wheel, and the number itself, which is written by hand at a touch. When it is
 * not as it is by itself ([rest]), what takes it back there stands beside it.
 */
@Composable
internal fun RulerRow(
    name: String, names: LabelSet?, value: Double?, step: Double, range: ClosedFloatingPointRange<Double>, onHold: () -> Unit, onValue: (Double) -> Unit,
    rest: Double? = null, unit: String = "", places: Int = 2, enabled: Boolean = true, each: Dp = 7.dp, major: Int = 10, wide: Dp = 84.dp, onRest: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val changed = enabled && rest != null && (value == null || abs(value - rest) > 1e-6)
    Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(name, Modifier.width(wide).padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium, lines = 2, among = names)
        Spacer(Modifier.width(6.dp))
        ValueRuler(name, value, step, range, onHold, onValue, Modifier.weight(1f), rest, enabled, each, major)
        Back(changed, "$name: القيمة الأصلية") { onHold(); if (onRest != null) onRest() else rest?.let(onValue) }
        NumberCell(name, value, unit, places, range, Modifier.width(54.dp), if (changed) scheme.primary else LocalContentColor.current, enabled) { onHold(); onValue(it) }
    }
}

/** Takes something back to what it is by itself: there only when it is not. */
@Composable
internal fun Back(there: Boolean, name: String, onClick: () -> Unit) {
    val a by animateFloatAsState(if (there) 1f else 0f, Motion.quick(), label = "back")
    val act by rememberUpdatedState(onClick)
    Box(Modifier.size(26.dp, 40.dp).graphicsLayer { alpha = a; scaleX = 0.7f + 0.3f * a; scaleY = scaleX }.then(if (there) Modifier.tapped(name, 13.dp) { act() } else Modifier), contentAlignment = Alignment.Center) {
        if (a > 0f) Icon(AppIcons.Reset, null, Modifier.size(15.dp), tint = LocalContentColor.current.copy(alpha = 0.62f))
    }
}

/** A touch with a plate of light under it. */
@Composable
internal fun Modifier.tapped(name: String?, corner: Dp, enabled: Boolean = true, restLight: Float = 0f, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    return this
        .panelPress(src, corner, restLight)
        .clickable(interactionSource = src, indication = null, enabled = enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
        .then(if (name == null) Modifier else Modifier.semantics { contentDescription = name })
}
/** A number as it is, and, touched, the field it is written in. */
@Composable
internal fun NumberCell(
    name: String, value: Double?, unit: String, places: Int, range: ClosedFloatingPointRange<Double>, modifier: Modifier, ink: Color, enabled: Boolean = true,
    align: TextAlign = TextAlign.Center, onValue: (Double) -> Unit
) {
    var writes by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", textAlign = align, textDirection = TextDirection.Ltr)
    Box(modifier.height(34.dp), contentAlignment = Alignment.Center) {
        if (!writes) Box(Modifier.fillMaxWidth().height(32.dp).tapped("$name: كتابة القيمة", 10.dp, enabled) { writes = true }, contentAlignment = Alignment.Center) {
            Text(value?.let { AssStyle.short(it, places) + unit } ?: "—", Modifier.fillMaxWidth(), color = ink, style = style, maxLines = 1, softWrap = false)
        } else WrittenNumber(value?.let { AssStyle.short(it, places) } ?: "", range, style.copy(color = MaterialTheme.colorScheme.onSurface)) { v -> writes = false; if (v != null && v != value) onValue(v) }
    }
}

/** The number written by hand: taken as the keyboard's «done» is touched, or as the field is left. */
@Composable
private fun WrittenNumber(from: String, range: ClosedFloatingPointRange<Double>, style: TextStyle, onDone: (Double?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var text by remember { mutableStateOf(TextFieldValue(from, TextRange(0, from.length))) }
    val focus = remember { FocusRequester() }
    var had by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    fun read(): Double? = westernDigits(text.text).replace(',', '.').replace('−', '-').trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(range.start, range.endInclusive)
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        text, { text = it }, Modifier.fillMaxWidth().height(32.dp).focusRequester(focus).onFocusChanged { if (it.isFocused) had = true else if (had) { had = false; done(read()) } },
        textStyle = style, singleLine = true, cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = if (range.start < 0) KeyboardType.Text else KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { had = false; done(read()) }),
        decorationBox = { inner -> Box(Modifier.drawBehind { drawRoundRect(scheme.primary.copy(alpha = 0.14f), cornerRadius = CornerRadius(10.dp.toPx())) }.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) { inner() } }
    )
}

/** Arabic figures as the format writes them. */
internal fun westernDigits(s: String): String = buildString(s.length) { for (c in s) append(when (c) { in '٠'..'٩' -> '0' + (c - '٠'); in '۰'..'۹' -> '0' + (c - '۰'); '٫' -> '.'; '٬' -> ','; else -> c }) }
