package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ============================================================================ liquid glass controls
//
// Faithful Android/Compose ports of bilalgursen/liquid-glass (MIT):
// - LiquidButton    (glass-button.tsx): Clear or Tinted glass, ×1.08 press swell, PULL rubber band,
//                   button GLOW + LIGHT anchored where the press landed.
// - LiquidSlider    (controls/RangeSlider.tsx): Frosted white pill thumb -> clear magnifying glass
//                   lens on press/drag with velocity squash & stretch, surface LIGHT only, RTL aware.
// - LiquidCheckbox  (controls/Checkbox.tsx): Recessed well, animated accent fill + self-drawing
//                   checkmark beneath an overhanging clear glass cap that swells ×1.18 on press.
// - LiquidDialog    (glass-dialog.tsx): Frosted radial-refraction glass pane with concentric corners,
//                   scale-in spring, Apple HIG capsule action row/stack, and choice press light.

/** Glass material for [LiquidButton] (glass-layer.tsx). */
enum class GlassMaterial { Clear, Tinted }

// ============================================================================ LiquidButton

/**
 * A liquid-glass button (glass-button.tsx): swells (×1.08) on press, yields slightly along a held
 * drag via [Pull] rubber-band physics, and lets light in where the press lands (button GLOW + LIGHT).
 */
@Composable
fun LiquidButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    material: GlassMaterial = GlassMaterial.Tinted,
    tint: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = if (material == GlassMaterial.Tinted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    minHeight: Dp = 44.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    shapeRadius: Dp? = null,
    pull: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val clarity = com.abdulrahman.hardsubocr.ui.theme.Appearance.clarity
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val page = scheme.background
    val touch = remember { GlassTouch() }
    val parts = rememberGlassParts(needsSoft = false, needsWide = false)
    var boxSize by remember { mutableStateOf(Size.Zero) }
    val small = boxSize.width <= boxSize.height * 2.1f
    GlassTouchClock(touch, small = small)

    var pullTarget by remember { mutableStateOf(Offset.Zero) }
    val pullOffset by animateOffsetAsState(
        pullTarget,
        if (pullTarget == Offset.Zero) spring(1f - Pull.RELEASE_BOUNCE, 180f) else spring(1f, 700f),
        label = "btnPull"
    )
    val latestEnabled by rememberUpdatedState(enabled)
    val latestPull by rememberUpdatedState(pull)
    val btnAlpha = if (enabled) 1f else 0.42f

    Box(
        modifier
            .heightIn(min = minHeight)
            .onGloballyPositioned {
                boxSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            .graphicsLayer {
                alpha = btnAlpha
                if (pullOffset != Offset.Zero) {
                    val pxPerDp = density.density
                    val maxSideDp = max(size.width, size.height) / pxPerDp
                    val isSmall = maxSideDp <= Pull.SMALL_UNTIL_DP
                    val limitPx = (if (isSmall) Pull.SMALL_REACH_DP + Pull.SMALL_REACH_PER_DP * maxSideDp
                    else min(Pull.REACH_MAX_DP, Pull.REACH_DP + Pull.REACH_PER_DP * maxSideDp)) * pxPerDp
                    val tx = rubberBand(pullOffset.x, limitPx)
                    val ty = rubberBand(pullOffset.y, limitPx)
                    translationX = tx
                    translationY = ty
                    val maxStretch = if (isSmall) Pull.SMALL_STRETCH_MAX else Pull.STRETCH_MAX
                    val sx = min(maxStretch, Pull.STRETCH * abs(tx) / size.width.coerceAtLeast(1f))
                    val sy = min(maxStretch, Pull.STRETCH * abs(ty) / size.height.coerceAtLeast(1f))
                    scaleX = (1f + sx) / sqrt(1f + sy)
                    scaleY = (1f + sy) / sqrt(1f + sx)
                }
            }
            .drawBehind {
                val h = size.height.coerceAtLeast(1f)
                val unit = h / DESIGN_HEIGHT
                val p = touch.press
                val k = 1f + 0.08f * p
                val c = Offset(size.width / 2f, size.height / 2f)
                val radUnits = shapeRadius?.let { with(density) { it.toPx() } / unit }
                val optics = when (material) {
                    GlassMaterial.Tinted -> tintedGlass(p, tint, radius = radUnits).copy(
                        bezelShine = if (dark) 0.24f else 0.36f
                    )
                    GlassMaterial.Clear -> buttonGlass(
                        p, page,
                        tint = if (dark) 0.74f else max(clarity.tint, 0.80f),
                        frostBlur = 0f,
                        radius = radUnits
                    ).copy(
                        // Under-layer is uniform solid page: skipping redundant soft/wide blur passes cuts
                        // layer count 3 -> 1 while keeping continuous 3D AGSL bevel, glow, and touch light
                        // with ZERO visual snap when releasing a press.
                        blurCenter = 0f,
                        blurEdge = 0f,
                        mirror = 0f,
                        inner = lerpF(0.068f, 0.105f, p.coerceIn(0f, 1f)),
                        topRefl = lerpF(0.18f, 0.28f, p.coerceIn(0f, 1f)),
                        rim = lerpF(0.42f, 0.55f, p.coerceIn(0f, 1f)),
                        frostCenter = if (dark) scheme.surfaceContainerHighest else Color.White,
                        frostEdge = if (dark) scheme.surfaceContainerHigh else Color(0xFFF3F5F8),
                        borderColor = if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f),
                        borderWidthDp = 0.85f,
                        bezelShine = if (dark) 0.30f else 0.52f
                    )
                }
                val kx = size.width / 2f * 1.08f * 1.15f
                val ky = size.height / 2f * 1.08f * 1.15f
                val roomOptics = when (material) {
                    GlassMaterial.Tinted -> tintedGlass(1f, tint, radius = radUnits)
                    GlassMaterial.Clear -> buttonGlass(1f, page, clarity.tint, 0f, radius = radUnits).copy(
                        blurCenter = 0f,
                        blurEdge = 0f,
                        mirror = 0f
                    )
                }
                drawKitGlass(
                    parts, c, Size(size.width / 2f * k, size.height / 2f * k), unit,
                    optics, page, dark, touch = touch, small = small,
                    room = Rect(c.x - kx, c.y - ky, c.x + kx, c.y + ky), roomOptics = roomOptics
                ) {
                    if (material == GlassMaterial.Clear) drawRect(page)
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (!latestEnabled) return@awaitEachGesture
                    val c = Offset(size.width / 2f, size.height / 2f)
                    touch.buttonDown(down.position - c)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            if (latestPull) pullTarget = ch.position - down.position
                        }
                    } finally {
                        touch.up()
                        pullTarget = Offset.Zero
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(color = contentColor, fontWeight = FontWeight.SemiBold)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                content = content
            )
        }
    }
}

// ============================================================================ LiquidSlider

/**
 * The kit's range slider (controls/RangeSlider.tsx): a rounded track whose resting frosted white
 * pill thumb swells into a clear magnifying glass lens when pressed or dragged, with velocity-driven
 * squash & stretch, surface LIGHT only, and full RTL support.
 */
@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val sim = remember { KitSlider(fraction) }
    val touch = remember { GlassTouch() }
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    GlassTouchClock(touch, small = true)

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)
    val latestSteps by rememberUpdatedState(steps)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestFraction by rememberUpdatedState(fraction)

    LaunchedEffect(fraction) {
        if (!sim.dragging) {
            sim.target = fraction
            sim.wake()
        }
    }
    LaunchedEffect(sim, sim.wakes) {
        var last = -1L
        var moving = true
        while (moving) {
            withFrameNanos { now ->
                val dt = if (last < 0) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
                GlassDebug.springFrames++
                moving = sim.step(dt)
            }
        }
    }

    fun snapValue(f: Float): Float {
        val c = f.coerceIn(0f, 1f)
        val snapped = if (latestSteps > 0) {
            val count = latestSteps + 1
            (c * count).roundToInt().toFloat() / count
        } else c
        return latestRange.start + snapped * (latestRange.endInclusive - latestRange.start)
    }

    val trackCol = GlassTokens.track(dark)
    val accent = scheme.primary
    val page = scheme.background
    val density = LocalDensity.current
    val trackHeightPx = with(density) { KitSlider.TRACK_DP.toPx() }
    val unit = trackHeightPx / KitSlider.TRACK_UNITS

    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange, steps)
                setProgress { target ->
                    if (!latestEnabled) return@setProgress false
                    val clamped = target.coerceIn(latestRange.start, latestRange.endInclusive)
                    latestOnChange(clamped)
                    latestOnFinished?.invoke()
                    true
                }
            }
            .pointerInput(rtl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val dir = if (rtl) -1f else 1f
                    fun posToFrac(px: Float): Float = if (rtl) (1f - px / w).coerceIn(0f, 1f) else (px / w).coerceIn(0f, 1f)
                    val curThumbX = sim.thumbX(w, unit, rtl)
                    val restHalf = KitSlider.REST_W * 0.5f * unit
                    var startFrac = latestFraction
                    var lastStepped = snapValue(startFrac)
                    val beforeValue = lastStepped
                    var jumped = false
                    // Tapping the track away from the thumb jumps there immediately (RangeSlider.tsx:171).
                    if (abs(down.position.x - curThumbX) > restHalf + 8f * density.density) {
                        jumped = true
                        startFrac = posToFrac(down.position.x)
                        val v = snapValue(startFrac)
                        sim.target = ((v - latestRange.start) / (latestRange.endInclusive - latestRange.start).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
                        if (v != lastStepped) {
                            lastStepped = v
                            latestOnChange(v)
                        }
                    }
                    sim.pressed = true
                    sim.dragging = true
                    sim.wake()
                    touch.surfaceDown(down.position - Offset(sim.thumbX(w, unit, rtl), size.height / 2f))
                    val slop = viewConfiguration.touchSlop
                    var dx = 0f
                    var dy = 0f
                    var moved = false
                    var scrolled = false
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (moved) ch.consume()
                                break
                            }
                            val delta = ch.positionChange()
                            dx += delta.x
                            dy += delta.y
                            if (!moved) {
                                if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                    scrolled = true
                                    break
                                }
                                if (abs(dx) > slop * 0.5f) moved = true
                            }
                            if (moved) {
                                ch.consume()
                                val nextFrac = (startFrac + dir * dx / w).coerceIn(0f, 1f)
                                val nextVal = snapValue(nextFrac)
                                sim.target = ((nextVal - latestRange.start) / (latestRange.endInclusive - latestRange.start).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
                                sim.wake()
                                if (nextVal != lastStepped) {
                                    lastStepped = nextVal
                                    if (latestSteps > 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnChange(nextVal)
                                }
                            }
                        }
                    } finally {
                        if (scrolled && !moved && lastStepped != beforeValue) {
                            latestOnChange(beforeValue)
                        } else if (moved || jumped) {
                            latestOnFinished?.invoke()
                        }
                        sim.pressed = false
                        sim.dragging = false
                        touch.up()
                        sim.wake()
                    }
                }
            }
            .drawBehind {
                val w = size.width
                val cy = size.height / 2f
                val trackH = trackHeightPx
                val r = CornerRadius(trackH / 2f)
                val f = sim.shownPos.coerceIn(0f, 1f)
                val fillW = (w * f).coerceAtLeast(0f)
                val drawTrack: DrawScope.() -> Unit = {
                    drawRoundRect(trackCol, Offset(0f, cy - trackH / 2f), Size(w, trackH), r)
                    if (fillW > 0.5f) {
                        val fillLeft = if (rtl) w - fillW else 0f
                        drawRoundRect(accent, Offset(fillLeft, cy - trackH / 2f), Size(fillW, trackH), r)
                    }
                }
                drawTrack()

                val p = sim.shownPress.coerceIn(-0.12f, 1.15f)
                val pc = sim.shownPress.coerceIn(0f, 1f)
                val stretch = sim.shownStretch
                val stretchX = 1f + abs(stretch)
                val stretchY = 1f - abs(stretch) * 0.45f
                val hx = lerpF(KitSlider.REST_W * 0.5f, KitSlider.LENS_W * 0.5f, p) * unit * stretchX
                val hy = lerpF(KitSlider.REST_H * 0.5f, KitSlider.LENS_H * 0.5f, p) * unit * stretchY
                val shiftX = stretch * -60f * unit * (if (rtl) -1f else 1f)
                val cx = sim.thumbX(w, unit, rtl) + shiftX
                val k = KitSlider.LENS_H / 120f
                val optics = controlLens(pc, k, KitSlider.REST_H, frostAtRest = 1f, refraction = 37f)
                val rx = KitSlider.LENS_W * 0.5f * 1.18f * unit
                val ry = KitSlider.LENS_H * 0.5f * 1.18f * unit
                drawKitGlass(
                    parts, Offset(cx, cy), Size(hx, hy), unit, optics, page, dark,
                    touch = touch, small = true,
                    room = Rect(cx - rx, cy - ry, cx + rx, cy + ry),
                    roomOptics = controlLens(1f, k, KitSlider.REST_H, frostAtRest = 1f, refraction = 37f)
                ) { drawTrack() }
            }
    )
}

@Stable
private class KitSlider(start: Float) {
    val pos = KitSpring(start)
    val press = KitSpring()
    var target = start
    var pressed = false
    var dragging = false
    var stretch = 0f
    var wakes by mutableIntStateOf(0)
    var shownPos by mutableFloatStateOf(start)
    var shownPress by mutableFloatStateOf(0f)
    var shownStretch by mutableFloatStateOf(0f)

    fun wake() {
        wakes++
    }

    fun step(dt: Float): Boolean {
        val a = pos.step(target, 30f, 1f, dt)
        val rawStretch = (pos.v * 900f * 3e-5f * 3f).coerceIn(-0.04f, 0.04f)
        stretch += (rawStretch - stretch) * min(1f, dt * 18f)
        if (abs(stretch) < 1e-4f && !a) stretch = 0f
        val b = press.step(if (pressed) 1f else 0f, Springs.Press.first, Springs.Press.second, dt)
        shownPos = pos.x
        shownPress = press.x
        shownStretch = stretch
        return a || b || abs(stretch) > 1e-4f
    }

    fun thumbX(widthPx: Float, unit: Float, rtl: Boolean): Float {
        val length = max(widthPx / unit, 1f)
        val pc = shownPress.coerceIn(0f, 1f)
        val hx = lerpF(REST_W * 0.5f, LENS_W * 0.5f, pc)
        val inset = hx * (1f - 0.44f * pc)
        val raw = shownPos.coerceIn(0f, 1f) * length - PRESS_LEAD * pc
        val clamped = raw.coerceIn(inset, max(inset, length - inset))
        return if (rtl) widthPx - clamped * unit else clamped * unit
    }

    companion object {
        val TRACK_DP = 10.dp
        const val TRACK_UNITS = 32f
        const val REST_W = 132f
        const val REST_H = 68f
        const val LENS_W = 245f
        const val LENS_H = 120f
        const val PRESS_LEAD = 22f
    }
}

// ============================================================================ LiquidCheckbox

/**
 * The kit's checkbox (controls/Checkbox.tsx): a recessed well that fills with the accent and draws
 * a crisp checkmark beneath an overhanging clear liquid-glass cap (`1.2×`, swelling `1.18×` on press
 * with surface LIGHT). When [onCheckedChange] is `null`, acts as a non-clickable visual indicator
 * inside a parent clickable row without stealing taps.
 */
@Composable
fun LiquidCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 24.dp,
    circle: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val haptic = LocalHapticFeedback.current
    val sim = remember { KitCheck(if (checked) 1f else 0f) }
    val touch = remember { GlassTouch() }
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    GlassTouchClock(touch, small = true)

    LaunchedEffect(checked) {
        sim.on = checked
        sim.wake()
    }
    LaunchedEffect(sim, sim.wakes) {
        var last = -1L
        var moving = true
        while (moving) {
            withFrameNanos { now ->
                val dt = if (last < 0) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
                GlassDebug.springFrames++
                moving = sim.step(dt)
            }
        }
    }

    val well = GlassTokens.well(dark)
    val accent = scheme.primary
    val onAccent = scheme.onPrimary
    val page = scheme.background
    val latestEnabled by rememberUpdatedState(enabled)

    val interactionMod = if (onCheckedChange != null) {
        Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    sim.pressed = true
                    sim.wake()
                    touch.surfaceDown(down.position - Offset(this.size.width / 2f, this.size.height / 2f))
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                        }
                    } finally {
                        sim.pressed = false
                        touch.up()
                        sim.wake()
                    }
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Checkbox
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
    } else Modifier

    Box(
        modifier
            .size(size)
            .then(interactionMod)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .drawBehind {
                val b = this.size.minDimension
                val unit = b / KitCheck.BOX
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val radiusUnits = if (circle) KitCheck.BOX * 0.5f else 30f
                val cornerPx = (radiusUnits / KitCheck.BOX) * b
                val tl = Offset(cx - b / 2f, cy - b / 2f)
                val fill = sim.shownFill.coerceIn(0f, 1f)

                val drawWell: DrawScope.() -> Unit = {
                    drawRoundRect(well, tl, Size(b, b), CornerRadius(cornerPx))
                    if (fill > 0.004f) {
                        drawRoundRect(accent, tl, Size(b, b), CornerRadius(cornerPx), alpha = fill)
                        if (fill > 0.02f) {
                            // Self-drawing checkmark stroke (Checkbox.tsx:142-160).
                            val p0 = Offset(cx - 0.27f * b, cy + 0.02f * b)
                            val p1 = Offset(cx - 0.08f * b, cy + 0.20f * b)
                            val p2 = Offset(cx + 0.29f * b, cy - 0.20f * b)
                            val l1 = hypot(p1.x - p0.x, p1.y - p0.y)
                            val l2 = hypot(p2.x - p1.x, p2.y - p1.y)
                            val total = l1 + l2
                            val drawn = total * fill
                            val path = Path().apply {
                                moveTo(p0.x, p0.y)
                                if (drawn <= l1) {
                                    val t = (drawn / l1).coerceIn(0f, 1f)
                                    lineTo(lerpF(p0.x, p1.x, t), lerpF(p0.y, p1.y, t))
                                } else {
                                    lineTo(p1.x, p1.y)
                                    val t = ((drawn - l1) / l2).coerceIn(0f, 1f)
                                    lineTo(lerpF(p1.x, p2.x, t), lerpF(p1.y, p2.y, t))
                                }
                            }
                            drawPath(
                                path, onAccent, alpha = fill,
                                style = Stroke(width = b * 0.13f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }
                drawWell()

                // Overhanging clear glass cap (CAP = 1.2, SWELL = 1.18).
                val p = sim.shownPress.coerceIn(-0.12f, 1.15f)
                val pc = sim.shownPress.coerceIn(0f, 1f)
                val scale = lerpF(KitCheck.CAP, KitCheck.CAP * KitCheck.SWELL, p)
                val half = b * 0.5f * scale
                val k = (KitCheck.BOX * KitCheck.CAP * KitCheck.SWELL) / 120f
                val capRadius = radiusUnits * scale
                val optics = controlLens(
                    pc, k, KitCheck.BOX * KitCheck.CAP,
                    frostAtRest = 0f,
                    refraction = lerpF(37f * k * KitCheck.REST_BEND, 37f * k, pc)
                ).copy(radius = capRadius)
                val maxHalf = b * 0.5f * KitCheck.CAP * KitCheck.SWELL * 1.15f
                drawKitGlass(
                    parts, Offset(cx, cy), Size(half, half), unit, optics, page, dark,
                    touch = touch, small = true,
                    room = Rect(cx - maxHalf, cy - maxHalf, cx + maxHalf, cy + maxHalf),
                    roomOptics = optics.copy(shadow = 0.12f)
                ) { drawWell() }
            }
    )
}

@Stable
private class KitCheck(start: Float) {
    val fill = KitSpring(start)
    val press = KitSpring()
    var on = start > 0.5f
    var pressed = false
    var wakes by mutableIntStateOf(0)
    var shownFill by mutableFloatStateOf(start)
    var shownPress by mutableFloatStateOf(0f)

    fun wake() {
        wakes++
    }

    fun step(dt: Float): Boolean {
        val a = fill.step(if (on) 1f else 0f, 18f, 1f, dt)
        val b = press.step(if (pressed) 1f else 0f, Springs.Press.first, Springs.Press.second, dt)
        shownFill = fill.x
        shownPress = press.x
        return a || b
    }

    companion object {
        const val BOX = 100f
        const val CAP = 1.2f
        const val SWELL = 1.18f
        const val REST_BEND = 0.55f
    }
}

// ============================================================================ LiquidDialog

/** Visual style of a capsule button inside [LiquidDialog] (glass-dialog.tsx). */
enum class DialogActionStyle { Quiet, Solid, Destructive }

/** How much of the page behind a dialog is taken by its dim (the kit has 0.30). */
private const val DIALOG_DIM = 0.36f

/** One capsule action at the bottom of a [LiquidDialog]. */
data class LiquidDialogAction(
    val label: String,
    val style: DialogActionStyle = DialogActionStyle.Quiet,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/**
 * The kit's dialog (glass-dialog.tsx): a frosted liquid-glass pane with concentric corners (32 dp),
 * radial rim refraction, directional specular bezel shine, spring scale-in (0.92 -> 1.0), and
 * Apple HIG capsule actions. Self-contained inside Android's Dialog window (no cross-window
 * GraphicsLayer sampling), so it runs smoothly and reliably across all Android versions and tests.
 */
@Composable
fun LiquidDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    actions: List<LiquidDialogAction> = emptyList(),
    stackActions: Boolean? = null,
    maxWidth: Dp = 440.dp,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null
) = LiquidDialog(
    onDismissRequest = onDismissRequest,
    title = androidx.compose.ui.text.AnnotatedString(title),
    modifier = modifier,
    description = description,
    icon = icon,
    actions = actions,
    stackActions = stackActions,
    maxWidth = maxWidth,
    dismissOnClickOutside = dismissOnClickOutside,
    dismissOnBackPress = dismissOnBackPress,
    content = content
)

@Composable
fun LiquidDialog(
    onDismissRequest: () -> Unit,
    title: androidx.compose.ui.text.AnnotatedString,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: (@Composable () -> Unit)? = null,
    actions: List<LiquidDialogAction> = emptyList(),
    stackActions: Boolean? = null,
    maxWidth: Dp = 440.dp,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    val paneTouch = remember { GlassTouch() }
    GlassTouchClock(paneTouch, small = false)

    var visible by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (visible) 1f else 0.92f,
        spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "dialogScale"
    )
    val fade by animateFloatAsState(
        if (visible) 1f else 0f,
        tween(180),
        label = "dialogFade"
    )

    val paneColor = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
    val page = scheme.background
    val glowPrimary = scheme.primary.copy(alpha = if (dark) 0.14f else 0.16f)
    val glowSecondary = scheme.secondary.copy(alpha = if (dark) 0.10f else 0.12f)
    val blurPx = with(density) { 10.25.dp.toPx() }
    val stacked = stackActions ?: (actions.size > 2)

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 3.0.45: a dialog is a window of its own: it votes for the screen's full rate too (ScreenRate.kt)
        ScreenRateEffect()
        // 3.0.57: the page behind is dimmed once, by the window (all of the screen, the camera's side too). It was dimmed by the window
        // and again by the dialog, down to a quarter of itself
        val view = LocalView.current
        DisposableEffect(view) { ScreenRate.windowOf(view)?.setDimAmount(DIALOG_DIM); onDispose { } }
        // 3.0.55: it comes in once its window is up and drawn, not while that is being made
        LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; visible = true }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = dismissOnClickOutside
                ) { onDismissRequest() }
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            val shortLand = this.maxHeight < 460.dp
            val cornerDp = if (shortLand) 26.dp else 32.dp
            val cornerPx = with(density) { cornerDp.toPx() }
            val boundedW = maxWidth.coerceAtMost(this.maxWidth)
            Box(
                modifier
                    .widthIn(max = boundedW)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        alpha = fade
                    }
                    // Consume clicks on the pane so tapping inside doesn't dismiss via scrim.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .drawBehind {
                        val h = size.height.coerceAtLeast(1f)
                        val unit = h / DESIGN_HEIGHT
                        val optics = dialogGlass(
                            dark = dark,
                            paneColor = paneColor,
                            radiusUnits = cornerPx / unit,
                            frostBlurUnits = blurPx / unit
                        )
                        // (where the glass is laid flat it lets what is behind through, with nothing to blur it: the page's writing under the dialog's)
                        if (!GlassShader.available || !drawContext.canvas.nativeCanvas.isHardwareAccelerated) drawRoundRect(page, cornerRadius = CornerRadius(cornerPx))
                        drawKitGlass(
                            parts,
                            Offset(size.width / 2f, size.height / 2f),
                            Size(size.width / 2f, size.height / 2f),
                            unit,
                            optics,
                            page,
                            dark,
                            touch = paneTouch
                        ) {
                            // Ambient backdrop inside the dialog window so radial refraction + saturation stay rich & crash-free.
                            drawRect(page)
                            drawRect(
                                Brush.radialGradient(
                                    listOf(glowPrimary, Color.Transparent),
                                    Offset(size.width * 0.85f, size.height * 0.08f),
                                    size.maxDimension * 0.9f
                                )
                            )
                            drawRect(
                                Brush.radialGradient(
                                    listOf(glowSecondary, Color.Transparent),
                                    Offset(size.width * 0.15f, size.height * 0.92f),
                                    size.maxDimension * 0.8f
                                )
                            )
                        }
                    }
                    .clip(RoundedCornerShape(cornerDp))
                    .padding(
                        start = if (shortLand) 18.dp else 22.dp,
                        end = if (shortLand) 18.dp else 22.dp,
                        top = if (shortLand) 16.dp else 22.dp,
                        bottom = if (shortLand) 12.dp else 14.dp
                    )
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(if (shortLand) 8.dp else 12.dp)) {
                    if (icon != null) {
                        Box(
                            Modifier
                                .size(if (shortLand) 40.dp else 48.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurface.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            icon()
                        }
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = if (shortLand) 17.sp else 18.sp, fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    if (description != null) {
                        Text(
                            description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    if (content != null) {
                        Column(
                            Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(if (shortLand) 8.dp else 10.dp),
                            content = content
                        )
                    }
                    if (actions.isNotEmpty()) {
                        Spacer(Modifier.height(if (shortLand) 2.dp else 4.dp))
                        val runAction: (LiquidDialogAction) -> Unit = { act ->
                            paneTouch.choiceFlash(brief = true)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            act.onClick()
                        }
                        val minCapH = if (shortLand) 40.dp else 46.dp
                        val labels = rememberLabels(actions.map { it.label }, 15.sp, FontWeight.SemiBold)
                        if (stacked) {
                            Column(
                                Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(if (shortLand) 8.dp else 10.dp)
                            ) {
                                actions.forEach { act ->
                                    DialogActionCapsule(act, labels, Modifier.fillMaxWidth(), minHeight = minCapH) { runAction(act) }
                                }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                actions.forEach { act ->
                                    DialogActionCapsule(act, labels, Modifier.weight(1f), minHeight = minCapH) { runAction(act) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogActionCapsule(action: LiquidDialogAction, labels: LabelSet, modifier: Modifier, minHeight: Dp = 46.dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val bg = when (action.style) {
        DialogActionStyle.Quiet -> scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.09f)
        DialogActionStyle.Solid -> scheme.primary
        DialogActionStyle.Destructive -> scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.09f)
    }
    val fg = when (action.style) {
        DialogActionStyle.Quiet -> scheme.onSurface
        DialogActionStyle.Solid -> scheme.onPrimary
        DialogActionStyle.Destructive -> if (dark) Color(0xFFFF5A5F) else Color(0xFFD92D20)
    }
    val src = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = minHeight)
            .pressScale(src)
            .graphicsLayer { alpha = if (action.enabled) 1f else 0.4f }
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = src,
                indication = null,
                enabled = action.enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Label(action.label, color = fg, style = MaterialTheme.typography.labelLarge, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, align = TextAlign.Center, among = labels)
    }
}
