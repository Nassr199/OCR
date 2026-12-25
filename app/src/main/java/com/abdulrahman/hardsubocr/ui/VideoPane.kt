package com.abdulrahman.hardsubocr.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 3.0.29: what the editor's player shares between its parts: whether the full screen shows its controls, and where the
 * picture's place is laid out. 3.0.56: where its time lies, and the sign of a touch on the picture.
 * The picture itself is one view for the editor's whole life ([VideoLayer]): going full screen and back
 * moves it — it is never made again, so mpv never changes surface (which stalled it on the emulator).
 */
@Stable
class EditorPlayerUi {
    var controls by mutableStateOf(true)
    /** True while the Liquid Glass speed selector overlay is open (keeps fullscreen controls visible). */
    var speedOpen by mutableStateOf(false)
    /** The editor's box and the picture's place in it, in root coordinates. */
    var origin by mutableStateOf(Offset.Zero)
    var spot by mutableStateOf<Rect?>(null)
    /** The time's place in the deck that is shown. */
    internal val place = TimePlace()
    /** What a touch on the picture did. */
    internal var sign by mutableStateOf<Sign?>(null)
    /** How much of the whole screen the controls cover from its bottom (px): the subtitle stands above them. */
    internal var covered by mutableFloatStateOf(0f)
}

private val PLAYBACK_SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

/**
 * 3.0.28: the video in the editor (Subtitle Edit's video player, on mpv). 3.0.29: the place the picture
 * takes (drawn there by [VideoLayer]), the seek bar that moves the picture with the finger and carries
 * the lines as marks, the transport and the whole screen; with a line open, «set start», «set end» at
 * the video's place and «play line».
 *
 * 3.0.42: space-efficient authentic Liquid Glass studio console across portrait, landscape split-pane,
 * tablet, and fullscreen. In landscape split-pane ([fill] = true), the cue strip reserves a constant
 * slim slot so opening or closing a subtitle line NEVER shrinks the video or flashes a black edge.
 */
@Composable
fun VideoPane(
    vm: MainViewModel,
    slot: PlayerSlot,
    hand: TimeHand,
    ui: EditorPlayerUi,
    modifier: Modifier = Modifier,
    videoModifier: Modifier = Modifier,
    compact: Boolean = false,
    fill: Boolean = false,
    controls: Boolean = true
) {
    val player = slot.player
    Box(modifier) {
        Column(if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
            // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
            VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
            if (player != null) AnimatedVisibility(controls, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(if (compact) 20.dp else 22.dp))
                        .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 5.dp else 7.dp)
                ) {
                    PlayerDeck(
                        vm = vm,
                        player = player,
                        hand = hand,
                        ui = ui,
                        compact = compact,
                        light = false,
                        fixedStrip = fill,
                        onFullscreen = { ui.controls = true; vm.editor.fullscreen = true }
                    )
                }
            }
        }
        if (player != null && controls) FewSeconds(hand, ui.place, compact) { a, b -> linesOnStrip(vm.editor, a, b) }
    }
}

/** The subtitle's lines from [from] to [to] (µs), as the open strip shows them. */
private fun linesOnStrip(ed: SubtitleEditor, from: Long, to: Long): List<LineOnStrip> {
    val now = ed.showing
    val open = ed.selected
    return ed.within(from / 1000, to / 1000 + 1).mapNotNull { i ->
        val e = ed.cues.getOrNull(i)?.e ?: return@mapNotNull null
        LineOnStrip(e.startMs * 1000, e.endMs * 1000, plainWords(e.text), i in now, i == open)
    }
}

private val TAGS = Regex("\\{\\\\[^}]*\\}|</?[^>]{1,24}>")
/** A line's words without their marks, on one line. */
internal fun plainWords(text: String): String = text.replace(TAGS, "").replace("\\N", " ").replace('\n', ' ').replace("\r", "").trim()

/**
 * 3.0.42: Ultra-compact Liquid Glass studio player console for portrait, landscape split-pane,
 * tablet, and fullscreen ([light]).
 *
 * - Integrated timeline block (micro-telemetry + Liquid Glass speed selector flush above the precision SeekBar).
 * - Sculpted Liquid Glass transport capsule flanked by symmetrical circular Liquid Glass wing buttons.
 * - Precision Liquid Glass cue strip — constant height in landscape split-pane ([fixedStrip] = true)
 *   so toggling cues never resizes [VideoSpot] or causes mpv surface reallocation flicker.
 */
@Composable
private fun PlayerDeck(
    vm: MainViewModel,
    player: MpvPlayer,
    hand: TimeHand,
    ui: EditorPlayerUi,
    compact: Boolean,
    light: Boolean,
    fixedStrip: Boolean = false,
    onFullscreen: () -> Unit
) {
    val ed = vm.editor
    val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
    val ink = if (light) Color.White else MaterialTheme.colorScheme.onSurface
    val accent = if (light) Color.White else MaterialTheme.colorScheme.primary
    val after = remember(entries, player.duration) { linesAfterEnd(entries, player.duration) }
    var speedMenu by remember { mutableStateOf(false) }
    LaunchedEffect(speedMenu) { ui.speedOpen = speedMenu }
    DisposableEffect(Unit) { onDispose { ui.speedOpen = false } }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val wide = width >= 600.dp
        val tight = !wide && (compact || width < 340.dp)
        val m = if (tight) DeckMetrics.Tight else if (wide) DeckMetrics.Wide else DeckMetrics.Regular
        // 3.0.56: the clock and the bar are drawn as the film goes on, and nothing here is made anew for it
        val clock: @Composable () -> Unit = { RunningClock({ hand.shown }, accent, m.clock) }
        val bar: @Composable (Modifier) -> Unit = { mod -> WholeBar(hand, entries, { ed.playing }, ui.place, tight, light, mod) }
        Column(verticalArrangement = Arrangement.spacedBy(m.rowGap)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (wide) {
                    // Wide studio / landscape fullscreen: full-span cinema bar + 3-zone Liquid Glass transport
                    TimeFingers(hand, ui.place) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            clock()
                            Spacer(Modifier.width(6.dp))
                            bar(Modifier.weight(1f))
                            Spacer(Modifier.width(6.dp))
                            Length(player.duration, ink, m)
                            if (after > 0) {
                                Spacer(Modifier.width(8.dp))
                                AfterEndPill(after)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.width(132.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpeedChip(player, accent, ink, light, m) { speedMenu = true }
                            InsertLineButton(vm, hand, player, m, ink, light)
                        }
                        Spacer(Modifier.weight(1f))
                        TransportCapsule(vm, player, hand, m, ink, accent, light, lines = true)
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.width(132.dp), contentAlignment = Alignment.CenterEnd) {
                            FullscreenButton(vm, m, ink, light, onFullscreen)
                        }
                    }
                } else {
                    // Portrait & landscape split-pane: fused timeline block (zero gap between the clock & the bar)
                    TimeFingers(hand, ui.place) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    clock()
                                    Text(
                                        " / ",
                                        color = ink.copy(alpha = 0.35f),
                                        fontSize = m.clock * 0.88f,
                                        fontWeight = FontWeight.Normal,
                                        maxLines = 1
                                    )
                                    Length(player.duration, ink, m)
                                }
                                Spacer(Modifier.weight(1f))
                                if (after > 0) {
                                    AfterEndPill(after)
                                    Spacer(Modifier.width(5.dp))
                                }
                                SpeedChip(player, accent, ink, light, m, enabled = !hand.fine) { speedMenu = true }
                            }
                            bar(Modifier.fillMaxWidth())
                        }
                    }
                    // Symmetrical Liquid Glass wings keep TransportCapsule optically dead-center
                    val minWithLines = m.wing * 2 + m.button * 4 + m.play + m.gap * 4 + 22.dp
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InsertLineButton(vm, hand, player, m, ink, light)
                        Spacer(Modifier.weight(1f))
                        TransportCapsule(vm, player, hand, m, ink, accent, light, lines = width >= minWithLines)
                        Spacer(Modifier.weight(1f))
                        FullscreenButton(vm, m, ink, light, onFullscreen)
                    }
                }
            }
            LineStrip(vm, player, hand, m, ink, accent, light, wide, fixed = fixedStrip)
        }
    }

    LiquidSpeedSheet(
        visible = speedMenu,
        currentSpeed = player.speed,
        onSelect = { s ->
            player.changeSpeed(s)
            speedMenu = false
        },
        onDismiss = { speedMenu = false }
    )
}

/**
 * Shared optical Liquid Glass surface for inner deck controls (clear frosted glass or primary tinted
 * glass with luminous crown sheen, internal caustic, Glisse specular bezel, and live radial touch light).
 */
@Composable
internal fun Modifier.liquidDeckSurface(
    shape: Shape,
    light: Boolean,
    tinted: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.primary,
    touch: GlassTouch? = null
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val topFill = when {
        tinted -> lerp(tint, Color.White, 0.12f)
        light -> Color.White.copy(alpha = 0.17f)
        dark -> scheme.surfaceContainerHighest.copy(alpha = 0.54f)
        else -> Color.White.copy(alpha = 0.82f)
    }
    val botFill = when {
        tinted -> lerp(tint, Color.Black, 0.14f)
        light -> Color.White.copy(alpha = 0.08f)
        dark -> scheme.surfaceContainerHigh.copy(alpha = 0.34f)
        else -> Color(0xFFEDF1F7).copy(alpha = 0.64f)
    }
    val crownSheen = Color.White.copy(alpha = when {
        tinted -> 0.22f
        light -> 0.18f
        dark -> 0.09f
        else -> 0.56f
    })
    val caustic = Color.White.copy(alpha = when {
        tinted -> 0.14f
        light -> 0.08f
        dark -> 0.045f
        else -> 0.26f
    })
    val borderCol = when {
        tinted -> Color.White.copy(alpha = 0.36f)
        light -> Color.White.copy(alpha = 0.24f)
        dark -> Color.White.copy(alpha = 0.17f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val shineHigh = Color.White.copy(alpha = when {
        tinted -> 0.58f
        light -> 0.44f
        dark -> 0.32f
        else -> 0.88f
    })
    val shineLow = Color.White.copy(alpha = if (dark || light) 0.03f else 0.12f)
    val shineEcho = Color.White.copy(alpha = when {
        tinted -> 0.28f
        light -> 0.20f
        dark -> 0.15f
        else -> 0.48f
    })
    return this
        .clip(shape)
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline, Brush.verticalGradient(listOf(topFill, botFill), 0f, size.height))
            // Luminous top crown reflection
            drawOutline(outline, Brush.verticalGradient(listOf(crownSheen, Color.Transparent), 0f, size.height * 0.48f))
            // Lower edge internal caustic
            drawOutline(outline, Brush.verticalGradient(listOf(Color.Transparent, caustic), size.height * 0.72f, size.height))
            // Live radial touch light where finger lands
            val tl = if (Appearance.touchLight) touch?.light ?: 0f else 0f
            if (tl > 0.004f) {
                val at = Offset(size.width / 2f, size.height / 2f) + (touch?.at ?: Offset.Zero)
                val r = max(size.width, size.height) * 0.85f
                drawCircle(
                    Brush.radialGradient(listOf(Color.White.copy(alpha = (if (dark || light) 0.24f else 0.36f) * tl), Color.Transparent), at, r),
                    r,
                    at
                )
            }
            // Crisp frosted rim + directional Glisse specular highlight
            drawOutline(outline, borderCol, style = Stroke(0.8.dp.toPx()))
            drawOutline(
                outline,
                Brush.linearGradient(listOf(shineHigh, shineLow, shineEcho), Offset.Zero, Offset(size.width, size.height)),
                style = Stroke(1.05.dp.toPx())
            )
        }
}

/** Tracks touch-down anchor for [GlassTouch] press swell + radial light without stealing clicks. */
private fun Modifier.trackGlassPress(touch: GlassTouch, enabled: Boolean, small: Boolean = true): Modifier =
    this.pointerInput(enabled) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (!enabled) return@awaitEachGesture
            val c = Offset(size.width / 2f, size.height / 2f)
            if (small) touch.buttonDown(down.position - c) else touch.surfaceDown(down.position - c)
            try {
                while (true) {
                    val ch = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                }
            } finally {
                touch.up()
            }
        }
    }

@Composable
private fun AfterEndPill(after: Int) {
    Text(
        "\u2067$after بعد الفيديو\u2069",
        color = Amber,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .background(Amber.copy(alpha = 0.16f), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

/** The deck's proportions: precision studio rhythm for tight landscape split-pane, portrait, and wide studio layouts. */
internal enum class DeckMetrics(
    val button: Dp,
    val glyph: Dp,
    val play: Dp,
    val playGlyph: Dp,
    val wing: Dp,
    val gap: Dp,
    val rowGap: Dp,
    val strip: Dp,
    val clock: androidx.compose.ui.unit.TextUnit
) {
    // 3.0.56: a finger's room for every button (they were 28, 32 and 34 dp), as much as each place has
    Tight(35.dp, 19.dp, 41.dp, 22.dp, 35.dp, 1.dp, 3.dp, 29.dp, 11.5.sp),
    Regular(42.dp, 22.dp, 50.dp, 26.dp, 42.dp, 3.dp, 4.dp, 34.dp, 13.sp),
    Wide(44.dp, 23.dp, 52.dp, 27.dp, 44.dp, 5.dp, 5.dp, 36.dp, 13.5.sp),
    /** 3.0.55: the region screen's: a few buttons, with a finger's room for each. */
    Roomy(42.dp, 23.dp, 48.dp, 26.dp, 42.dp, 4.dp, 6.dp, 36.dp, 14.sp)
}

/** The video's length, quiet. */
@Composable
private fun Length(seconds: Double, ink: Color, m: DeckMetrics) {
    Text(
        videoClock(seconds).substringBeforeLast('.'), color = ink.copy(alpha = 0.55f), maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontSize = m.clock * 0.92f, fontWeight = FontWeight.Medium, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum")
    )
}

/**
 * One tactile round icon button inside the Liquid Glass transport capsule (spring press + radial touch light).
 * 3.0.55: with [repeats], held down it acts again and again, every [every] ms, until the finger lifts.
 */
@Composable
internal fun DeckButton(
    icon: ImageVector,
    label: String,
    m: DeckMetrics,
    ink: Color,
    enabled: Boolean = true,
    repeats: Boolean = false,
    every: Long = 75,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    val press = remember { MutableInteractionSource() }
    val again = remember { booleanArrayOf(false) }
    if (repeats && enabled) {
        val act by rememberUpdatedState(onClick)
        LaunchedEffect(press) {
            press.interactions.collectLatest { i ->
                if (i !is PressInteraction.Press) return@collectLatest
                again[0] = false
                delay(360)
                while (true) { again[0] = true; act(); delay(every) }
            }
        }
    }
    Box(
        Modifier
            .size(m.button)
            .graphicsLayer {
                val s = 1f + 0.08f * touch.press
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.32f
            }
            .clip(CircleShape)
            .drawBehind {
                val tl = if (Appearance.touchLight) touch.light else 0f
                if (tl > 0.004f) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        Brush.radialGradient(listOf(ink.copy(alpha = 0.22f * tl), Color.Transparent), c + touch.at, size.maxDimension * 0.7f),
                        size.maxDimension * 0.7f,
                        c + touch.at
                    )
                }
            }
            .trackGlassPress(touch, enabled = enabled, small = true)
            .clickable(
                interactionSource = press,
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                // the lift that ends a held press is not one more
                if (again[0]) again[0] = false
                else {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(m.glyph), tint = ink)
    }
}

/** Circular Liquid Glass wing button (Insert Line / Fullscreen) with optical bevel, swell, and radial touch light. */
@Composable
private fun DeckWingButton(
    icon: ImageVector,
    label: String,
    m: DeckMetrics,
    ink: Color,
    light: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Box(
        Modifier
            .size(m.wing)
            .graphicsLayer {
                val s = 1f + 0.08f * touch.press
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.34f
            }
            .liquidDeckSurface(CircleShape, light = light, touch = touch)
            .trackGlassPress(touch, enabled = enabled, small = true)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(m.glyph), tint = ink.copy(alpha = 0.94f))
    }
}

/** Centered sculpted Liquid Glass transport capsule: line back, frame back, elevated Play/Pause, frame next, line next. */
@Composable
private fun TransportCapsule(
    vm: MainViewModel,
    player: MpvPlayer,
    hand: TimeHand,
    m: DeckMetrics,
    ink: Color,
    accent: Color,
    light: Boolean,
    lines: Boolean
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .liquidDeckSurface(RoundedCornerShape(50), light = light)
            .padding(horizontal = if (m == DeckMetrics.Tight) 4.dp else 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(m.gap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (lines) DeckButton(AppIcons.LineBack, "السطر السابق", m, ink, player.loaded, repeats = true, every = 170) {
            ed.neighbourCue(false)?.let { hand.goTo(ed.cues[it].e.startMs * 1000) }
        }
        DeckButton(AppIcons.FrameBack, "إطار للخلف", m, ink, player.loaded, repeats = true) { hand.step(false) }
        val onLight = accent == Color.White
        Spacer(Modifier.width(if (m == DeckMetrics.Tight) 2.dp else 4.dp))
        LiquidButton(
            onClick = { playOrStop(player, hand) },
            enabled = player.loaded,
            material = GlassMaterial.Tinted,
            tint = if (onLight) Color.White else scheme.primary,
            contentColor = if (onLight) Color.Black else scheme.onPrimary,
            minHeight = m.play,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(m.play)
        ) {
            Icon(if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت", Modifier.size(m.playGlyph))
        }
        Spacer(Modifier.width(if (m == DeckMetrics.Tight) 2.dp else 4.dp))
        DeckButton(AppIcons.FrameNext, "إطار للأمام", m, ink, player.loaded, repeats = true) { hand.step(true) }
        if (lines) DeckButton(AppIcons.LineNext, "السطر التالي", m, ink, player.loaded, repeats = true, every = 170) {
            ed.neighbourCue(true)?.let { hand.goTo(ed.cues[it].e.startMs * 1000) }
        }
    }
}

/** Tactile Liquid Glass playback speed pill; tapping opens the live-refracting [LiquidSpeedSheet]. */
@Composable
private fun SpeedChip(
    player: MpvPlayer,
    accent: Color,
    ink: Color,
    light: Boolean,
    m: DeckMetrics,
    enabled: Boolean = true,
    onOpen: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val active = player.speed != 1.0
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    val chipH = if (m == DeckMetrics.Tight) 25.dp else 29.dp
    val fg = when {
        active && light -> Color.Black
        active -> scheme.onPrimary
        light -> Color.White
        else -> accent
    }
    Row(
        Modifier
            .height(chipH)
            .widthIn(min = if (m == DeckMetrics.Tight) 44.dp else 50.dp)
            .graphicsLayer {
                val s = 1f + 0.08f * touch.press
                scaleX = s
                scaleY = s
            }
            .liquidDeckSurface(
                shape = RoundedCornerShape(50),
                light = light,
                tinted = active,
                tint = if (light) Color.White else scheme.primary,
                touch = touch
            )
            .trackGlassPress(touch, enabled = enabled, small = true)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpen()
            }
            .padding(horizontal = if (m == DeckMetrics.Tight) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            "${fmt(player.speed)}×",
            color = fg,
            fontWeight = FontWeight.Bold,
            fontSize = if (m == DeckMetrics.Tight) 10.5.sp else 11.5.sp,
            maxLines = 1
        )
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(if (m == DeckMetrics.Tight) 12.dp else 14.dp),
            tint = fg.copy(alpha = 0.78f)
        )
    }
}

/**
 * In-window Liquid Glass playback speed selector hosted in [LocalShellOverlay] with real live
 * [LocalBackdrop] AGSL refraction, spring physics, and tactile glass choice pills — replaces stock
 * Material [DropdownMenu] across portrait, landscape, and fullscreen video.
 */
@Composable
internal fun LiquidSpeedSheet(
    visible: Boolean,
    currentSpeed: Double,
    onSelect: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val overlay = LocalShellOverlay.current
    val tabShown = LocalTabShown.current
    val dismissState = rememberUpdatedState(onDismiss)
    val selectState = rememberUpdatedState(onSelect)
    val speedState = rememberUpdatedState(currentSpeed)

    LaunchedEffect(tabShown) {
        if (!tabShown && visible) dismissState.value()
    }

    var mounted by remember { mutableStateOf(visible) }
    val openAnim = remember { Animatable(if (visible) 1f else 0f) }
    val panel: @Composable () -> Unit = remember {
        {
            LiquidSpeedOverlayContent(
                currentSpeed = speedState.value,
                progress = { openAnim.value },
                onSelect = { selectState.value(it) },
                onDismiss = { dismissState.value() }
            )
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            overlay.stands(panel)
            openAnim.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 480f))
        } else if (mounted) {
            try {
                openAnim.animateTo(0f, spring(dampingRatio = 1f, stiffness = 560f))
            } finally {
                if (!visible) mounted = false
            }
        }
    }

    BackHandler(enabled = visible && tabShown) { dismissState.value() }

    if (overlay != null) {
        LaunchedEffect(overlay, mounted) {
            if (mounted) overlay.content = panel
            else if (overlay.content === panel) overlay.content = null
        }
        DisposableEffect(overlay) {
            onDispose { if (overlay.content === panel) overlay.content = null }
        }
    } else if (mounted) {
        panel()
    }
}

@Composable
private fun LiquidSpeedOverlayContent(
    currentSpeed: Double,
    progress: () -> Float,
    onSelect: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val chrome = LocalChrome.current
    val backdrop = LocalBackdrop.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    val panelTouch = remember { GlassTouch() }
    GlassTouchClock(panelTouch, small = false)
    var panelOrigin by remember { mutableStateOf(Offset.Zero) }

    val page = scheme.background
    val paneColor = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
    val glowPrimary = scheme.primary.copy(alpha = if (dark) 0.14f else 0.16f)
    val glowSecondary = scheme.secondary.copy(alpha = if (dark) 0.10f else 0.12f)
    val cornerDp = 28.dp
    val cornerPx = with(density) { cornerDp.toPx() }
    val blurPx = with(density) { 12.dp.toPx() }
    val baseScrim = if (dark) 0.44f else 0.26f

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val a = baseScrim * progress().coerceIn(0f, 1f)
                if (a > 0.001f) drawRect(Color.Black.copy(alpha = a))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        val wide = maxWidth >= 560.dp
        val railClearance = if (wide && chrome.wide) chrome.start else 16.dp
        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = railClearance, end = 16.dp, top = 16.dp, bottom = 18.dp),
            contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .widthIn(min = 290.dp, max = if (wide) 520.dp else 400.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { if (it.isAttached) panelOrigin = it.positionInRoot() }
                    .graphicsLayer {
                        val p = progress().coerceIn(0f, 1.15f)
                        val s = 0.90f + 0.10f * p
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * (if (wide) 14.dp.toPx() else 44.dp.toPx())
                        alpha = p.coerceIn(0f, 1f)
                    }
                    .shadow(22.dp, RoundedCornerShape(cornerDp), ambientColor = Color.Black.copy(alpha = 0.26f), spotColor = Color.Black.copy(alpha = 0.30f))
                    .drawBehind {
                        val h = size.height.coerceAtLeast(1f)
                        val unit = h / DESIGN_HEIGHT
                        val optics = dialogGlass(
                            dark = dark,
                            paneColor = paneColor,
                            radiusUnits = cornerPx / unit,
                            frostBlurUnits = blurPx / unit
                        ).copy(
                            frost = if (dark) 0.56f else 0.64f,
                            frostMix = 0.88f,
                            borderColor = if (dark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.85f),
                            borderWidthDp = 0.85f,
                            bezelShine = if (dark) 0.36f else 0.54f,
                            topRefl = if (dark) 0.12f else 0.18f
                        )
                        drawKitGlass(
                            parts = parts,
                            center = Offset(size.width / 2f, size.height / 2f),
                            half = Size(size.width / 2f, size.height / 2f),
                            unit = unit,
                            optics = optics,
                            surface = page,
                            dark = dark,
                            touch = panelTouch
                        ) {
                            if (backdrop != null) {
                                val p = progress().coerceIn(0f, 1.15f)
                                val ty = (1f - p) * (if (wide) 14.dp.toPx() else 44.dp.toPx())
                                backdrop.drawAt(this, panelOrigin + Offset(0f, ty))
                            } else {
                                drawRect(page)
                                drawRect(
                                    Brush.radialGradient(
                                        listOf(glowPrimary, Color.Transparent),
                                        Offset(size.width * 0.85f, size.height * 0.1f),
                                        size.maxDimension * 0.9f
                                    )
                                )
                                drawRect(
                                    Brush.radialGradient(
                                        listOf(glowSecondary, Color.Transparent),
                                        Offset(size.width * 0.15f, size.height * 0.9f),
                                        size.maxDimension * 0.8f
                                    )
                                )
                            }
                        }
                    }
                    .clip(RoundedCornerShape(cornerDp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.primary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(AppIcons.Activity, null, Modifier.size(18.dp), tint = scheme.primary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                swashTitle("سرعة التشغيل"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface
                            )
                            Text(
                                "الحالية: \u2066${fmt(currentSpeed)}×\u2069",
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant
                            )
                        }
                        if (currentSpeed != 1.0) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(scheme.primary.copy(alpha = 0.14f))
                                    .clickable {
                                        panelTouch.choiceFlash(brief = true)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(1.0)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text("إعادة \u20661×\u2069", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = scheme.primary)
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            Modifier
                                .size(30.dp)
                                .liquidDeckSurface(CircleShape, light = false)
                                .clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "إغلاق", Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
                        }
                    }

                    // Tactile Liquid Glass speed pills: single studio strip on wide screens, 4 + 3 balanced rows on portrait
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val pick: (Double) -> Unit = { s ->
                            panelTouch.choiceFlash(brief = true)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(s)
                        }
                        if (wide) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                PLAYBACK_SPEEDS.forEach { s ->
                                    SpeedOptionPill(s, selected = s == currentSpeed, modifier = Modifier.weight(1f)) { pick(s) }
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PLAYBACK_SPEEDS.take(4).forEach { s ->
                                        SpeedOptionPill(s, selected = s == currentSpeed, modifier = Modifier.weight(1f)) { pick(s) }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PLAYBACK_SPEEDS.drop(4).forEach { s ->
                                        SpeedOptionPill(s, selected = s == currentSpeed, modifier = Modifier.weight(1f)) { pick(s) }
                                    }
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
private fun SpeedOptionPill(speed: Double, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Box(
        modifier
            .height(42.dp)
            .graphicsLayer {
                val s = 1f + 0.06f * touch.press
                scaleX = s
                scaleY = s
            }
            .liquidDeckSurface(
                shape = RoundedCornerShape(14.dp),
                light = false,
                tinted = selected,
                tint = scheme.primary,
                touch = touch
            )
            .trackGlassPress(touch, enabled = true, small = true)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "${fmt(speed)}×",
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun InsertLineButton(vm: MainViewModel, hand: TimeHand, player: MpvPlayer, m: DeckMetrics, ink: Color, light: Boolean) {
    val ed = vm.editor
    DeckWingButton(AppIcons.Insert, "سطر جديد هنا", m, ink, light, player.loaded) {
        val at = hereMs(player, hand)
        ed.insertAt(at)
        vm.message = "سطر جديد عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}"
    }
}

@Composable
private fun FullscreenButton(vm: MainViewModel, m: DeckMetrics, ink: Color, light: Boolean, onFullscreen: () -> Unit) {
    val ed = vm.editor
    DeckWingButton(
        if (ed.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
        if (ed.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة",
        m,
        ink,
        light
    ) { if (ed.fullscreen) ed.fullscreen = false else onFullscreen() }
}

/** Where the film is (ms): the frame under the hand, or the player's place. */
private fun hereMs(player: MpvPlayer, hand: TimeHand): Long = if (hand.busy) hand.shown / 1000 else (player.position * 1000).toLong()

/**
 * Precision Liquid Glass cue timing bar matching Subtitle Edit's waveform/video timing workflow:
 * - تعيين البداية هنا (Set start)
 * - تعيين النهاية هنا (Set end; long-press: Set end and go to next cue)
 * - إزاحة الباقي (Set start and offset the rest — shifts selected cue and all following cues)
 * - معاينة السطر (Play selection — plays only this cue span)
 *
 * When [fixed] is true (landscape split-pane), keeps a strictly constant height (`m.strip`) and smoothly
 * crossfades between active cue actions and a quick live-cue bar so the video NEVER shrinks or flickers.
 */
@Composable
private fun LineStrip(
    vm: MainViewModel,
    player: MpvPlayer,
    hand: TimeHand,
    m: DeckMetrics,
    ink: Color,
    accent: Color,
    light: Boolean,
    wide: Boolean,
    fixed: Boolean = false
) {
    val ed = vm.editor
    val i = ed.selected
    val cue = i?.let { ed.cues.getOrNull(it) }
    val here = { hereMs(player, hand) }
    val tight = m == DeckMetrics.Tight

    val activeStrip: @Composable (Cue, Int) -> Unit = { c, k ->
        Row(
            Modifier
                .then(if (wide) Modifier.widthIn(max = 600.dp) else Modifier)
                .fillMaxWidth()
                .height(m.strip)
                .liquidDeckSurface(RoundedCornerShape(13.dp), light = light),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Natural RTL reading order: Set Start -> Set End (long-press: End + Next) -> Offset Rest -> Play Selection
            LineStripSegment(
                icon = AppIcons.SetStart,
                label = if (tight) "البداية" else "البداية هنا",
                tight = tight,
                active = false,
                enabled = player.loaded && k >= 0,
                ink = ink,
                accent = accent,
                light = light,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = {
                    if (k >= 0) {
                        val at = here()
                        ed.setStartAt(k, at)
                        vm.message = "بداية السطر #${k + 1} عند \u2066${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}\u2069"
                    }
                }
            )
            Box(Modifier.width(0.8.dp).height(m.strip * 0.44f).background(ink.copy(alpha = 0.14f)))
            LineStripSegment(
                icon = AppIcons.SetEnd,
                label = if (tight) "النهاية" else "النهاية هنا",
                tight = tight,
                active = false,
                enabled = player.loaded && k >= 0,
                ink = ink,
                accent = accent,
                light = light,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onLongClick = {
                    if (k >= 0) {
                        val at = here()
                        ed.setEndAndGoToNext(k, at)
                        vm.message = "نهاية السطر #${k + 1} عند \u2066${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}\u2069 والانتقال للتالي"
                    }
                },
                onClick = {
                    if (k >= 0) {
                        val at = here()
                        ed.setEndAt(k, at)
                        vm.message = "نهاية السطر #${k + 1} عند \u2066${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}\u2069"
                    }
                }
            )
            Box(Modifier.width(0.8.dp).height(m.strip * 0.44f).background(ink.copy(alpha = 0.14f)))
            LineStripSegment(
                icon = AppIcons.Sync,
                label = if (tight) "إزاحة الباقي" else "إزاحة ما بعده",
                tight = tight,
                active = false,
                enabled = player.loaded && k >= 0,
                ink = ink,
                accent = accent,
                light = light,
                modifier = Modifier.weight(1.12f).fillMaxHeight(),
                onClick = {
                    if (k >= 0) {
                        val at = here()
                        val delta = ed.setStartAndOffsetRest(k, at)
                        if (delta != 0L) {
                            val sign = if (delta < 0) "−" else "+"
                            val sec = String.format(java.util.Locale.ROOT, "%.3f", kotlin.math.abs(delta) / 1000.0)
                            vm.message = "أُزيح السطر #${k + 1} وما بعده بمقدار \u2066$sign$sec\u2069 ث"
                        }
                    }
                }
            )
            Box(Modifier.width(0.8.dp).height(m.strip * 0.44f).background(ink.copy(alpha = 0.14f)))
            LineStripSegment(
                icon = AppIcons.Play,
                label = if (tight) "معاينة" else "معاينة السطر",
                tight = tight,
                active = false,
                enabled = player.loaded,
                ink = ink,
                accent = accent,
                light = light,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = { hand.plays(); player.playSpan(c.e.startMs, c.e.endMs) }
            )
        }
    }

    if (fixed) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 1.dp)
                .height(m.strip),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = cue != null,
                transitionSpec = { Motion.fadeThrough() },
                label = "fixedLineStrip"
            ) { hasCue ->
                if (hasCue && cue != null && i != null) {
                    activeStrip(cue, i)
                } else {
                    val liveIdx = ed.playing
                    val liveCue = liveIdx?.let { ed.cues.getOrNull(it) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(m.strip)
                            .liquidDeckSurface(RoundedCornerShape(13.dp), light = light),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (liveIdx != null && liveCue != null) {
                            LineStripSegment(
                                icon = AppIcons.EditNote,
                                label = "تحرير السطر #${liveIdx + 1}",
                                tight = true,
                                active = false,
                                enabled = true,
                                ink = ink,
                                accent = accent,
                                light = light,
                                modifier = Modifier.weight(1.1f).fillMaxHeight(),
                                onClick = { ed.selected = liveIdx }
                            )
                            Box(Modifier.width(0.8.dp).height(m.strip * 0.44f).background(ink.copy(alpha = 0.14f)))
                            LineStripSegment(
                                icon = AppIcons.Play,
                                label = "معاينة السطر",
                                tight = true,
                                active = false,
                                enabled = player.loaded,
                                ink = ink,
                                accent = accent,
                                light = light,
                                modifier = Modifier.weight(0.9f).fillMaxHeight(),
                                onClick = { hand.plays(); player.playSpan(liveCue.e.startMs, liveCue.e.endMs) }
                            )
                        } else {
                            Text(
                                if (ed.cues.isEmpty()) "اضغط + لإدراج أول سطر عند موضع الفيديو"
                                else "اختر سطرًا لضبط بدايته ونهايته أو إزاحة ما بعده",
                                fontSize = 10.5.sp,
                                color = ink.copy(alpha = 0.56f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    } else {
        AnimatedVisibility(cue != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            var last by remember { mutableStateOf(cue) }
            if (cue != null) last = cue
            val c = cue ?: last ?: return@AnimatedVisibility
            val k = i ?: ed.cues.indexOfFirst { it.id == c.id }
            Box(Modifier.fillMaxWidth().padding(top = 1.dp), contentAlignment = Alignment.Center) {
                activeStrip(c, k)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineStripSegment(
    icon: ImageVector,
    label: String,
    tight: Boolean,
    active: Boolean,
    enabled: Boolean,
    ink: Color,
    accent: Color,
    light: Boolean,
    modifier: Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Row(
        modifier
            .then(if (active) Modifier.background(accent.copy(alpha = if (light) 0.24f else 0.16f)) else Modifier)
            .drawBehind {
                val tl = if (Appearance.touchLight) touch.light else 0f
                if (tl > 0.001f) {
                    val at = Offset(size.width / 2f, size.height / 2f) + touch.at
                    val r = max(size.width, size.height) * 0.75f
                    drawCircle(
                        Brush.radialGradient(listOf(accent.copy(alpha = 0.26f * tl), Color.Transparent), at, r),
                        r,
                        at
                    )
                }
            }
            .trackGlassPress(touch, enabled = enabled, small = true)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick?.let { cb ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        cb()
                    }
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .alpha(if (enabled) 1f else 0.40f)
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(if (tight) 13.dp else 14.5.dp), tint = accent)
        Spacer(Modifier.width(3.dp))
        Text(
            label,
            fontSize = if (tight) 10.sp else 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) accent else ink.copy(alpha = 0.94f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The picture's place in the layout: as large as fits at the video's shape; [VideoLayer] draws the picture there.
 * Implemented as a single subcomposition-free [Layout] reporting its fitted bounds on both [onPlaced] and
 * [onGloballyPositioned] so [VideoLayer] tracks [PlayerDeck] height changes on every frame without ever
 * lagging or overlapping the controls deck.
 */
@Composable
internal fun VideoSpot(slot: PlayerSlot, ui: EditorPlayerUi, modifier: Modifier) {
    val aspect = (slot.player?.aspect?.takeIf { it > 0f } ?: 16f / 9f).coerceIn(0.3f, 4f)
    // 3.0.56: one and the same for both, and it asks for the shape as it is called. References to a function in here are equal to
    // Compose whatever shape they hold: one of the two went on with the shape taken before the film's own was known, each undid
    // what the other had written, and the whole window was laid out and drawn anew, frame after frame, shown or not, for as long
    // as a film of another shape than 16:9 was in the editor.
    val shape = rememberUpdatedState(aspect)
    val publish: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit = remember(ui) { put@{ c ->
        if (!c.isAttached) return@put
        val mw = c.size.width.toFloat()
        val mh = c.size.height.toFloat()
        if (mw <= 0f || mh <= 0f) return@put
        val w: Float
        val h: Float
        if (mw / shape.value > mh) {
            h = mh
            w = (mh * shape.value).coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / shape.value).coerceAtMost(mh)
        }
        val pos = c.positionInRoot()
        val left = pos.x + (mw - w) / 2f
        val top = pos.y + (mh - h) / 2f
        val next = Rect(left, top, left + w, top + h)
        val was = ui.spot
        if (was == null || maxOf(abs(was.left - next.left), abs(was.top - next.top), abs(was.right - next.right), abs(was.bottom - next.bottom)) > 0.25f) ui.spot = next
    } }
    Layout(
        content = {},
        modifier = modifier
            .onPlaced(publish)
            .onGloballyPositioned(publish)
    ) { _, constraints ->
        val mw = constraints.maxWidth
        val mh = if (constraints.hasBoundedHeight) constraints.maxHeight else (mw / aspect).roundToInt()
        val w: Int
        val h: Int
        if (constraints.hasBoundedHeight && mw / aspect > mh) {
            h = mh
            w = (mh * aspect).roundToInt().coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / aspect).roundToInt().coerceAtMost(mh)
        }
        layout(
            width = w.coerceIn(constraints.minWidth, constraints.maxWidth),
            height = h.coerceIn(constraints.minHeight, constraints.maxHeight)
        ) {}
    }
}

/**
 * The editor's picture with the subtitle on it: one view for as long as the editor shows a video, laid
 * over the editor where [VideoSpot] is, or over the whole screen. When [parked] (under a subpage such
 * as Sync or Point Sync), keeps the TextureView surface alive without tearing down mpv.
 *
 * 3.0.56: over the player's picture, the frame under the hand out of memory; a finger that stays on the picture goes over the
 * film frame by frame; a tap plays or stops it, and says so. On the whole screen a tap shows the controls or puts them away, two
 * at a side go five seconds back or on, and the subtitle stands above the controls while they are there.
 */
@Composable
fun VideoLayer(vm: MainViewModel, slot: PlayerSlot, hand: TimeHand, look: SubtitleLook, ui: EditorPlayerUi, full: Boolean, parked: Boolean = false) {
    val ed = vm.editor
    val player = slot.player
    // (open to the few seconds, the strip stands over the deck by that much more)
    val more = with(LocalDensity.current) { 26.dp.toPx() }
    val lifted by animateFloatAsState(if (full && ui.controls) ui.covered + (if (hand.fine) more else 0f) else 0f, spring(dampingRatio = 1f, stiffness = 500f), label = "lifted")
    var high by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .fillMaxSize()
            // the whole screen is black around the picture
            .then(if (full) Modifier.background(Color.Black) else Modifier)
            .layout { m, c ->
                val r = when {
                    full -> Rect(0f, 0f, c.maxWidth.toFloat(), c.maxHeight.toFloat())
                    else -> {
                        val s = ui.spot?.translate(-ui.origin)
                        if (s != null && s.width >= 1f && s.height >= 1f) s
                        else if (parked) Rect(0f, 0f, 16f, 9f)
                        else Rect.Zero
                    }
                }
                val w = r.width.roundToInt().coerceAtLeast(0)
                val h = r.height.roundToInt().coerceAtLeast(0)
                val p = m.measure(Constraints.fixed(w, h))
                layout(c.maxWidth, c.maxHeight) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
            }
            .onSizeChanged { high = it.height.toFloat() }
    ) {
        VideoBox(slot, Modifier.fillMaxSize(), shape = if (full) RectangleShape else RoundedCornerShape(18.dp)) {
            HandPicture(hand)
            // 3.0.51: every line of this moment, each at its place: a second character's at the top ({\an8}); of two at
            // the bottom the later above the earlier, as players stack them
            val on = ed.showing.mapNotNull { ed.cues.getOrNull(it)?.e?.text }
            SubtitleLayer(
                text = on.filterNot(Regions::isTop).reversed().joinToString("\n").ifEmpty { null },
                top = on.filter(Regions::isTop).joinToString("\n").ifEmpty { null },
                look = look,
                editable = player != null && !parked,
                ghost = ed.selected?.let { ed.cues.getOrNull(it)?.e?.text }?.takeIf { it.isNotBlank() } ?: "نص الترجمة يظهر هنا",
                onTap = {
                    if (!parked) {
                        if (full) ui.controls = !ui.controls
                        else if (player != null && player.loaded) { ui.sign = Sign(if (player.paused) AppIcons.Play else AppIcons.Pause, null, 0); playOrStop(player, hand) }
                    }
                },
                rtl = ed.rtlMode,
                hand = hand.takeIf { player != null && !parked },
                sides = if (full && player != null) { side -> ui.sign = Sign(if (side < 0) AppIcons.Back5 else AppIcons.On5, null, side); hand.skip(side * 5_000_000L) } else null,
                // the picture may end above the screen's end
                covered = { h -> if (lifted <= 0f) 0f else (lifted - (high - h) / 2f).coerceAtLeast(0f) }
            )
            if (player != null && !parked) {
                OnItsWay(player, hand)
                SignOnPicture { ui.sign }
                TimeOnPicture(hand, top = if (full) 14.dp else 8.dp)
                if (!full) HeldTold(vm, player, hand)
            }
        }
    }
}

/**
 * The whole screen's controls, over the picture ([VideoLayer] fills the screen; the phone's bars
 * hidden): a tap on the video shows or hides them, and they leave by themselves while it plays.
 * 3.0.56: a wide film is seen on a phone lying on its side, whichever way the phone is held.
 */
@Composable
fun FullscreenControls(vm: MainViewModel, slot: PlayerSlot, hand: TimeHand, ui: EditorPlayerUi) {
    val ed = vm.editor
    val player = slot.player
    TabBackHandler { ed.fullscreen = false }
    // the phone's own bars leave while the video fills the screen
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val c = window?.let { WindowCompat.getInsetsController(it, view) }
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { c?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LiesAsTheFilm(player?.aspect ?: 0f)
    LaunchedEffect(ui.controls, player?.paused, hand.held, hand.fine, ui.speedOpen) {
        if (ui.controls && player?.paused == false && !hand.held && !hand.fine && !ui.speedOpen) {
            delay(3200)
            ui.controls = false
        }
    }
    // a finger that stays on the picture is shown its frames on the strip
    LaunchedEffect(hand.fine) { if (hand.fine) ui.controls = true }
    Box(Modifier.fillMaxSize()) {
        // Bottom cinema scrim + dark Liquid Glass studio deck
        AnimatedVisibility(ui.controls && player != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            val p = player ?: return@AnimatedVisibility
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 10.dp)
                    // (from the deck's top to the screen's end)
                    .onPlaced { c -> c.parentLayoutCoordinates?.let { ui.covered = c.size.height + (it.size.height - c.size.height - c.positionInParent().y) } },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 820.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .drawBehind {
                            val shape = RoundedCornerShape(24.dp)
                            val outline = shape.createOutline(size, layoutDirection, this)
                            drawOutline(outline, Brush.verticalGradient(listOf(Color(0xA614171D), Color(0xBD0A0C10)), 0f, size.height))
                            drawOutline(outline, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), 0f, size.height * 0.42f))
                            drawOutline(
                                outline,
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.22f)), Offset.Zero, Offset(size.width, size.height)),
                                style = Stroke(1.1.dp.toPx())
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(onSurface = Color.White)) {
                        PlayerDeck(vm, p, hand, ui, compact = false, light = true, fixedStrip = false, onFullscreen = {})
                    }
                }
            }
        }
        // Top Liquid Glass exit button & video title pill (while the picture goes frame by frame, its time stands there)
        AnimatedVisibility(ui.controls && !hand.fine, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val exitTouch = remember { GlassTouch() }
                GlassTouchClock(exitTouch, small = true)
                Box(
                    Modifier
                        .size(44.dp)
                        .graphicsLayer {
                            val s = 1f + 0.08f * exitTouch.press
                            scaleX = s
                            scaleY = s
                        }
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.46f))
                        .liquidDeckSurface(CircleShape, light = true, touch = exitTouch)
                        .trackGlassPress(exitTouch, enabled = true, small = true)
                        .clickable { ed.fullscreen = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.FullscreenExit, "خروج من ملء الشاشة", Modifier.size(21.dp), tint = Color.White)
                }
                if (!ed.videoName.isNullOrBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        Words.file(ed.videoName.orEmpty()),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.44f))
                            .liquidDeckSurface(RoundedCornerShape(50), light = true)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
        if (player != null && ui.controls) FewSeconds(hand, ui.place, tight = false) { a, b -> linesOnStrip(ed, a, b) }
    }
}

/** While the film fills a phone's screen, the screen lies as the film does; after it, as it did before. A tablet stays as it is held. */
@Composable
private fun LiesAsTheFilm(aspect: Float) {
    val act = LocalView.current.context as? Activity ?: return
    val phone = LocalConfiguration.current.smallestScreenWidthDp < 600
    val lies = when { !phone || aspect <= 0f -> 0; aspect > 1.2f -> 1; aspect < 0.84f -> 2; else -> 0 }
    DisposableEffect(act, lies) {
        val was = act.requestedOrientation
        if (lies != 0) act.requestedOrientation =
            if (lies == 1) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
        onDispose { if (lies != 0) act.requestedOrientation = was }
    }
}

/** A draggable bar between two panes: [onDrag] gets the finger's movement in px along [vertical] (true: up and down). */
@Composable
fun SplitHandle(vertical: Boolean, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, thickness: Dp = 22.dp) {
    val scheme = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var active by remember { mutableStateOf(false) }
    val drag by androidx.compose.runtime.rememberUpdatedState(onDrag)
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .then(if (vertical) Modifier.fillMaxWidth().height(thickness) else Modifier.width(thickness).fillMaxHeight())
            .pointerInputDrag(vertical, rtl, onStart = { active = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) },
                onDrag = { drag(it) }, onEnd = { active = false; done() }),
        contentAlignment = Alignment.Center
    ) {
        val c = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f)
        Box(
            Modifier
                .then(if (vertical) Modifier.size(width = if (active) 56.dp else 40.dp, height = 5.dp) else Modifier.size(width = 5.dp, height = if (active) 56.dp else 40.dp))
                .background(c, RoundedCornerShape(50))
        )
    }
}

private fun Modifier.pointerInputDrag(vertical: Boolean, rtl: Boolean, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(vertical, rtl) {
            detectDragGestures(
                onDragStart = { onStart() },
                onDragEnd = { onEnd() },
                onDragCancel = { onEnd() }
            ) { change, amount ->
                change.consume()
                onDrag(if (vertical) amount.y else if (rtl) -amount.x else amount.x)
            }
        }
    )

private fun fmt(s: Double): String = if (s == s.toLong().toDouble()) s.toLong().toString() else s.toString()
