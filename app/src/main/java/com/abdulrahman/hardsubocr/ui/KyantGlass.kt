package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.abdulrahman.hardsubocr.ui.theme.FitLabel
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.utils.DampedDragAnimation
import com.kyant.backdrop.catalog.utils.InteractiveHighlight
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

// ============================================================================ liquid glass (Kyant)
//
// 3.0.29: the bar, the rail and the main button are Kyant's Liquid Glass ("Backdrop", vendored under
// com.kyant.backdrop, Apache License 2.0), built as its LiquidBottomTabs and LiquidButton are: the page
// is recorded once (layerBackdrop) and each glass draws it again through its effects — vibrancy, a
// light blur and a lens that bends the page at the rim — with a lit edge and a soft shadow. The
// selected tab sits under a liquid lens: dragged, it follows the finger with a damped spring,
// stretches with its speed and magnifies the tabs under it; let go, it lands on the nearest tab.
// Kyant's numbers are kept as they are; what changed is the axis (also vertical, for the rail), the
// right-to-left order, and this app's tabs inside.

private val LocalTabScale = staticCompositionLocalOf { { 1f } }

private val Capsule = RoundedCornerShape(percent = 50)

/** The glass of the bar: Kyant's container colours; solid enough to read where Android cannot blur (before 12). */
@Composable
private fun containerColor(): Color {
    val dark = isDarkScheme()
    return if (!isRenderEffectSupported()) glassTint()
    else if (dark) Color(0xFF121212).copy(alpha = 0.4f) else Color(0xFFFAFAFA).copy(alpha = 0.4f)
}

/** Tests only: the last bar's lens — its speed and how pressed it is (both none at rest). */
internal object LiquidTabsProbe {
    var rest: () -> Pair<Float, Float> = { 0f to 0f }
}

/**
 * The tabs on liquid glass ([vertical]: the rail at the side of a wide screen). [extent]: one tab's
 * width (or height on the rail).
 */
@Composable
fun LiquidTabs(
    backdrop: Backdrop,
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    vertical: Boolean,
    modifier: Modifier = Modifier,
    extent: Dp = if (vertical) 62.dp else 70.dp,
    fold: () -> Float = { 0f },
    foldVelocity: () -> Float = { 0f },
    onUnfold: () -> Unit = {}
) {
    val dark = isDarkScheme()
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val ink = scheme.onSurface
    val container = containerColor()
    val haptic = LocalHapticFeedback.current
    val count = items.size.coerceAtLeast(1)
    val tabsBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    // along the bar: right to left in Arabic; down the rail
    val dir = if (vertical || isLtr) 1f else -1f
    val pad = 4.dp
    val cross = if (vertical) 72.dp else 64.dp
    val length = extent * count + pad * 2
    val tabPx = with(density) { extent.toPx() }
    val lengthPx = with(density) { length.toPx() }

    val latestSelected by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val scope = rememberCoroutineScope()
    val offsetAnimation = remember { Animatable(0f) }
    val panelOffset by remember(density, lengthPx) {
        derivedStateOf {
            val fraction = (offsetAnimation.value / lengthPx).coerceIn(-1f, 1f)
            with(density) { 4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
        }
    }
    var currentIndex by remember { mutableIntStateOf(selected) }
    val padPx = with(density) { pad.toPx() }
    // 3.0.30: where the finger means the lens to be, kept here at once. The animation's own target is
    // set a moment later (its coroutine starts on the next turn): a quick tap ended before that, so the
    // lens went back to the old tab — a tab changed only by a swipe, never by a tap.
    val aim = remember { floatArrayOf(selected.toFloat()) }
    val drag = remember(scope, count, tabPx, vertical, dir) {
        DampedDragAnimation(
            animationScope = scope,
            initialValue = selected.toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            // as on iOS: a finger anywhere on the bar takes the lens there, and it follows the finger
            onDragStarted = { at ->
                val along = if (vertical) at.y else if (dir > 0) at.x else lengthPx - at.x
                aim[0] = ((along - padPx) / tabPx - 0.5f).coerceIn(0f, (count - 1).toFloat())
                updateValue(aim[0])
            },
            onDragStopped = {
                val target = aim[0].roundToInt().coerceIn(0, count - 1)
                aim[0] = target.toFloat()
                currentIndex = target
                animateToValue(target.toFloat())
                scope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
            },
            onDrag = { _, amount ->
                val a = if (vertical) amount.y else amount.x
                aim[0] = (aim[0] + a / tabPx * dir).coerceIn(0f, (count - 1).toFloat())
                updateValue(aim[0])
                scope.launch { offsetAnimation.snapTo(offsetAnimation.value + a) }
            }
        )
    }
    // tests: how the lens rests (3.0.31: it stayed stretched by a speed left over)
    androidx.compose.runtime.SideEffect { LiquidTabsProbe.rest = { drag.velocityNow to drag.pressProgress } }
    // chosen from outside (a job that starts brings its tab forward)
    LaunchedEffect(selected) { currentIndex = selected; aim[0] = selected.toFloat() }
    LaunchedEffect(drag) {
        snapshotFlow { currentIndex }
            .drop(1)
            .collectLatest { index ->
                drag.animateToValue(index.toFloat())
                if (index != latestSelected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    select(index)
                }
            }
    }
    val highlight = remember(scope, vertical, dir, tabPx) {
        InteractiveHighlight(
            animationScope = scope,
            position = { size, _ ->
                val along = (drag.value + 0.5f) * tabPx + with(density) { pad.toPx() }
                if (vertical) Offset(size.width / 2f, along + panelOffset)
                else Offset(if (dir > 0) along + panelOffset else size.width - along + panelOffset, size.height / 2f)
            }
        )
    }

    val tabs: @Composable () -> Unit = {
        items.forEachIndexed { i, item ->
            LiquidTab(item, extent, vertical, onClick = { aim[0] = i.toFloat(); currentIndex = i })
        }
    }
    val panelShift: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
        if (vertical) translationY = panelOffset else translationX = panelOffset
    }

    // 3.0.31: folded (the page scrolled on, as X folds its bar): the bar narrows to a circle at its start
    // with the shown tab's icon in it; a touch there opens it again
    // Folding, the bar draws itself together like a drop: it narrows and lowers into a circle a little
    // smaller than the bar is high (on a spring that goes a little past the end, so it settles as a drop
    // does), leaning with its speed; the tabs on it close in on the shown one, blur and fade into it; the
    // shown tab's icon comes up in the circle.
    // 3.0.33: the glass keeps its full size all the way — only the part of it that shows narrows (a clip
    // of the bar's own shape, moved each frame) — so no frame makes the glass's effects anew (a new size
    // made blur and lens anew on every frame of 3.0.32's fold); what the bar reports as its size (for
    // touches, and for the button beside it) is the part that shows.
    val crossPx = with(density) { cross.toPx() }
    val drop = 56.dp
    val dropPx = with(density) { drop.toPx() }
    val folded by remember { derivedStateOf { !vertical && fold() > 0.5f } }
    val f01: () -> Float = { if (vertical) 0f else fold().coerceIn(0f, 1f) }
    val tabsAlpha: () -> Float = { (1f - f01() * 1.7f).coerceIn(0f, 1f) }
    val lensAlpha: () -> Float = { (1f - f01() * 2.6f).coerceIn(0f, 1f) }
    val selCentre = with(density) { pad.toPx() } + (selected + 0.5f) * tabPx
    val fullW = if (vertical) crossPx else lengthPx
    val fullH = if (vertical) lengthPx else crossPx
    // the part that shows: past the end on the spring a touch narrower (never below 90 % of the circle)
    val shownW: () -> Float = { if (vertical) fullW else (lengthPx + (dropPx - lengthPx) * fold()).coerceIn(dropPx * 0.9f, lengthPx) }
    val shownH: () -> Float = { if (vertical) fullH else crossPx + (dropPx - crossPx) * f01() }
    val rimTop = Color.White.copy(alpha = if (dark) 0.22f else 0.6f)
    val rimBottom = Color.White.copy(alpha = if (dark) 0.05f else 0.18f)
    Box(
        modifier
            .then(
                if (folded) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "إظهار الشريط") {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onUnfold()
                }
                else Modifier.then(highlight.gestureModifier).then(drag.modifier)
            )
            .layout { m, _ ->
                // laid out whole, reported (and touched) as the part that shows, from the start side
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(fullW.roundToInt(), fullH.roundToInt()))
                val w = shownW().roundToInt()
                val h = shownH().roundToInt()
                layout(w, h) { p.placeRelative(0, (h - p.height) / 2) }
            }
            .graphicsLayer {
                if (!vertical) {
                    val w = shownW()
                    val h = shownH()
                    if (w < fullW - 0.5f || h < fullH - 0.5f) {
                        clip = true
                        shape = FoldShape(w, h, fullH)
                    } else clip = false
                    // leaning with its speed: a moving drop stretches along its way and flattens
                    val s = (abs(foldVelocity()) * 0.018f).coerceAtMost(0.07f)
                    scaleX = 1f + s * 0.6f
                    scaleY = 1f - s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (dir > 0) 0f else 1f, 0.5f)
                }
            }
            .drawWithContent {
                drawContent()
                // the rim of the part that shows, where the clip cuts the glass
                val f = f01()
                if (f > 0.01f) {
                    val o = FoldShape(shownW(), shownH(), fullH).createOutline(size, layoutDirection, this)
                    drawOutline(
                        o, Brush.verticalGradient(listOf(rimTop.copy(alpha = rimTop.alpha * f.coerceAtMost(1f)), rimBottom)),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // the glass
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer(panelShift)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule },
                    effects = {
                        vibrancy()
                        blur(8f.dp.toPx())
                        lens(24f.dp.toPx(), 24f.dp.toPx())
                    },
                    layerBlock = {
                        val progress = drag.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / (if (vertical) size.height else size.width), progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(container) }
                )
                .then(highlight.modifier)
        )
        // the tabs on it, as long as the bar unfolded, fading as it folds
        Lane(
            vertical,
            Modifier
                .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .requiredSize(if (vertical) cross else length, if (vertical) length else cross)
                .graphicsLayer {
                    panelShift()
                    val f = f01()
                    alpha = tabsAlpha()
                    if (f > 0f) {
                        // the tabs close in on the shown one, which comes to the circle's middle
                        val frac = (selCentre / lengthPx).coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (dir > 0) frac else 1f - frac, 0.5f)
                        scaleX = 1f - 0.72f * f
                        scaleY = 1f - 0.22f * f
                        translationX += (dropPx / 2f - selCentre) * f * dir
                        if (android.os.Build.VERSION.SDK_INT >= 31) {
                            val r = 12.dp.toPx() * f
                            renderEffect = if (r > 0.5f) androidx.compose.ui.graphics.BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal) else null
                        }
                    } else renderEffect = null
                }
                .padding(pad),
            tint = ink,
            content = tabs
        )
        // the same tabs in the accent, unseen: what the lens shows under itself
        CompositionLocalProvider(LocalTabScale provides { lerp(1f, 1.2f, drag.pressProgress) }) {
            Lane(
                vertical,
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer(panelShift)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule },
                        effects = {
                            val progress = drag.pressProgress
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(24f.dp.toPx() * progress, 24f.dp.toPx() * progress)
                        },
                        highlight = {
                            val progress = drag.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(container) }
                    )
                    .then(highlight.modifier)
                    .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .requiredSize(if (vertical) cross - pad * 2 else length, if (vertical) length else cross - pad * 2)
                    .then(if (vertical) Modifier.padding(vertical = pad) else Modifier.padding(horizontal = pad)),
                tint = accent,
                content = tabs
            )
        }
        // the lens over the chosen tab
        Box(
            Modifier
                .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                .then(if (vertical) Modifier.padding(vertical = pad) else Modifier.padding(horizontal = pad))
                .graphicsLayer {
                    val along = drag.value * tabPx
                    if (vertical) translationY = along + panelOffset
                    else translationX = dir * along + panelOffset
                    alpha = lensAlpha()
                }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule },
                    effects = {
                        val progress = drag.pressProgress
                        lens(10f.dp.toPx() * progress, 14f.dp.toPx() * progress, chromaticAberration = true)
                    },
                    highlight = {
                        val progress = drag.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = drag.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = drag.pressProgress
                        InnerShadow(radius = 8f.dp * progress, alpha = progress)
                    },
                    layerBlock = {
                        scaleX = drag.scaleX
                        scaleY = drag.scaleY
                        val velocity = drag.velocity / 10f
                        if (vertical) {
                            scaleY /= 1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f)
                            scaleX *= 1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f)
                        } else {
                            scaleX /= 1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f)
                        }
                    },
                    onDrawSurface = {
                        val progress = drag.pressProgress
                        drawRect(if (!dark) Color.Black.copy(0.1f) else Color.White.copy(0.1f), alpha = 1f - progress)
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    }
                )
                .size(if (vertical) cross - pad * 2 else extent, if (vertical) extent else cross - pad * 2)
        )
        // folded: the shown tab's icon, in the accent, in the circle the bar became
        if (!vertical) {
            val item = items.getOrNull(selected)
            if (item != null) Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .size(drop)
                    .graphicsLayer {
                        val a = ((f01() - 0.42f) / 0.45f).coerceIn(0f, 1f)
                        alpha = a
                        val s = 0.6f + 0.4f * a
                        scaleX = s; scaleY = s
                    }
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                    item.progress?.let { f -> TabProgress(f, accent) }
                    Icon(item.icon, null, Modifier.size(if (item.progress != null) 18.dp else 26.dp), tint = accent)
                    if (item.dot) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(com.abdulrahman.hardsubocr.ui.theme.Amber, CircleShape))
                }
            }
        }
    }
}

/** A row along the bar, or a column down the rail. */
@Composable
private fun Lane(vertical: Boolean, modifier: Modifier, tint: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tint) {
        if (vertical) Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { content() }
        else Row(modifier, verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** One tab: its icon (a ring of progress round it, a dot when something waits) and its label. */
@Composable
private fun LiquidTab(item: NavItem, extent: Dp, vertical: Boolean, onClick: () -> Unit) {
    val scale = LocalTabScale.current
    val tint = androidx.compose.material3.LocalContentColor.current
    Column(
        Modifier
            .then(if (vertical) Modifier.size(64.dp, extent) else Modifier.size(extent, 56.dp))
            .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            .graphicsLayer {
                val s = scale()
                scaleX = s
                scaleY = s
            },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            item.progress?.let { f -> TabProgress(f, tint) }
            Icon(item.icon, null, Modifier.size(if (item.progress != null) 17.dp else 24.dp), tint = tint)
            if (item.dot) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(com.abdulrahman.hardsubocr.ui.theme.Amber, CircleShape))
        }
        FitLabel(item.label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TabProgress(fraction: Float, color: Color) {
    val track = color.copy(alpha = 0.25f)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val sw = 2.5.dp.toPx()
        val inset = sw / 2
        val arc = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arc,
            style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/**
 * The start / stop / save button beside the tabs: Kyant's tinted LiquidButton (vibrancy, a light blur,
 * a lens at the rim, the tint laid over the page's own hue), pressed it swells and leans toward the
 * finger. A circle, or a pill with its label when there is room.
 */
@Composable
fun LiquidAction(
    backdrop: Backdrop,
    running: Boolean,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 64.dp,
    save: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val stop = running && !save
    val tint = if (stop) Color(0xFFE5484D) else scheme.primary
    val onTint = if (stop) Color.White else scheme.onPrimary
    val scope = rememberCoroutineScope()
    val highlight = remember(scope) { InteractiveHighlight(animationScope = scope) }
    val solid = !isRenderEffectSupported()
    Box(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule },
                effects = {
                    vibrancy()
                    blur(2f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                layerBlock = {
                    val width = size.width
                    val height = size.height
                    // 3.0.33: a size not known yet (or none) never makes the button's transform NaN — a
                    // NaN scale or shift draws nothing at all, the button gone until something moved it
                    if (!(width > 0f && height > 0f) || width.isNaN() || height.isNaN()) return@drawBackdrop
                    val progress = highlight.pressProgress
                    val scale = lerp(1f, 1f + 4f.dp.toPx() / size.height, progress)
                    val maxOffset = size.minDimension
                    val initialDerivative = 0.05f
                    val offset = highlight.offset
                    translationX = maxOffset * tanh(initialDerivative * offset.x / maxOffset)
                    translationY = maxOffset * tanh(initialDerivative * offset.y / maxOffset)
                    val maxDragScale = 4f.dp.toPx() / size.height
                    val offsetAngle = atan2(offset.y, offset.x)
                    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / size.maxDimension) * (width / height).coerceAtMost(1f)
                    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / size.maxDimension) * (height / width).coerceAtMost(1f)
                },
                onDrawSurface = {
                    if (solid) drawRect(tint)
                    else {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.75f))
                    }
                }
            )
            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .then(highlight.modifier)
            .then(highlight.gestureModifier)
            .heightIn(min = diameter)
            .widthIn(min = diameter),
        contentAlignment = Alignment.Center
    ) {
        // 3.0.33: the three icons (start, stop, save) are always there, one shown: a change (the editor's
        // save coming and going with its tab) only moves their light and size — drawn, not composed
        // anew (an AnimatedContent composed the new icon in the frame of the change: the most of a tab
        // change's own work). The label comes and goes with the room for it, as before.
        val which = when { save -> 2; stop -> 1; else -> 0 }
        val shown = List(3) { k ->
            androidx.compose.animation.core.animateFloatAsState(
                if (k == which) 1f else 0f,
                if (k == which) spring<Float>(0.6f, Spring.StiffnessMedium) else Motion.quick<Float>(),
                label = "actionIcon$k"
            )
        }
        Row(
            Modifier
                .animateContentSize(spring(0.8f, 500f, IntSize.VisibilityThreshold))
                .padding(horizontal = if (label != null) 20.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                listOf(AppIcons.Play to "استخراج", AppIcons.Stop to "إيقاف", AppIcons.Save to "حفظ").forEachIndexed { k, (icon, name) ->
                    Icon(
                        icon, if (k == which) name else null,
                        Modifier
                            .size(if (k == 2) 24.dp else 26.dp)
                            .graphicsLayer {
                                val a = shown[k].value
                                alpha = a
                                val s = 0.6f + 0.4f * a
                                scaleX = s; scaleY = s
                            },
                        tint = onTint
                    )
                }
            }
            if (label != null) {
                Spacer(Modifier.width(8.dp))
                Text(label, color = onTint, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            }
        }
    }
}

/**
 * 3.0.33: the part of the folding bar that shows, in the bar's own (whole) box: [w] by [h], round at
 * both ends, from the start side (the right in Arabic), in the middle of its [fullH] height.
 */
private class FoldShape(private val w: Float, private val h: Float, private val fullH: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val top = (size.height - h) / 2f
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
        return androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(left, top, left + w, top + h, androidx.compose.ui.geometry.CornerRadius(h / 2f))
        )
    }
}
