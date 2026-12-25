package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.FitLabel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tanh
import kotlinx.coroutines.sync.withLock

// ============================================================================ the bar on liquid glass
//
// 3.0.39: the bar, the rail and the main button are the liquid-glass kit's (GlassEngine.kt): the bar
// is its clear glass (a button group's), tinted white over a light page and black over a dark one,
// bending the page at its rim and mirroring what lies around it; the chosen tab sits under the kit's
// lens (glass-lens.tsx / glass-tabs.tsx) — at rest a frosted pill, the chosen tab crisp on it; pressed,
// dragged or travelling it swells into clear glass (+12 % wide, +35 % tall) that magnifies the tabs
// under it, on the kit's springs (drag while held, slide when let go), and it is lit softly as it
// lands. The main button is the kit's tinted glass in its colour, pressed it swells (×1.08) and lets
// light in where the finger is (GLOW, LIGHT).

/** Tests only: the last bar's lens — its speed and how pressed it is (both none at rest). */
internal object LiquidTabsProbe {
    var rest: () -> Pair<Float, Float> = { 0f to 0f }
}

/** The kit's lens of the bar: where it is (in tabs), how pressed, and the finger on it. */
@Stable
private class TabLens(start: Float) {
    val pos = KitSpring(start)
    val press = KitSpring()
    var at by mutableFloatStateOf(start)
    var pressed by mutableFloatStateOf(0f)
    var goal = start
    var drag: Float? = null
    var held = false
    var wasTravelling = false
    var wakes by mutableIntStateOf(0)
    fun wake() {
        wakes++
    }

    /** One step; false once it rests. */
    fun step(dt: Float, onLand: () -> Unit): Boolean {
        val d = drag
        val dragging = d != null
        val target = d ?: goal
        val (w, z) = if (dragging) Springs.Drag else Springs.Slide
        val a = pos.step(target, w, z, dt)
        // the lens stays clear until it is within 6 % of a tab of where it goes
        val travelling = !dragging && abs(pos.x - goal) > 0.06f
        if (wasTravelling && !travelling && !held) onLand()
        wasTravelling = travelling
        val b = press.step(if (held || travelling) 1f else 0f, Springs.Press.first, Springs.Press.second, dt)
        at = pos.x
        pressed = press.x
        // a finger held still leaves nothing to move: the clock rests until the finger moves (wake)
        return a || b
    }
}

/**
 * The tabs on liquid glass ([vertical]: the rail at the side of a wide screen). [extent]: one tab's
 * width (or height on the rail); [maxExtent]: widest tab extent so the glass layer never reallocates
 * mid-transition when the action button beside the bar appears or disappears.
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
    maxExtent: Dp = extent,
    fold: () -> Float = { 0f },
    foldVelocity: () -> Float = { 0f },
    onUnfold: () -> Unit = {}
) = LiquidTabs(backdrop, items, selected, onSelect, vertical, { extent }, maxExtent, modifier, fold, foldVelocity, onUnfold)

/**
 * 3.0.55: with a width that changes on its way ([extent], when the button beside the bar comes or goes): it is read as the bar is
 * laid out and drawn, so a step of the way makes nothing anew. (Each step made the whole bar over again, its twelve tabs too.)
 */
@Composable
fun LiquidTabs(
    backdrop: Backdrop,
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    vertical: Boolean,
    extent: () -> Dp,
    maxExtent: Dp,
    modifier: Modifier = Modifier,
    fold: () -> Float = { 0f },
    foldVelocity: () -> Float = { 0f },
    onUnfold: () -> Unit = {}
) {
    val dark = isDarkScheme()
    val scheme = MaterialTheme.colorScheme
    val accent = scheme.primary
    val ink = scheme.onSurface
    val page = scheme.background
    val clarity = com.abdulrahman.hardsubocr.ui.theme.Appearance.clarity
    val haptic = LocalHapticFeedback.current
    val count = items.size.coerceAtLeast(1)
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    // along the bar: right to left in Arabic; down the rail
    val dir = if (vertical || isLtr) 1f else -1f
    val pad = 4.dp
    val cross = if (vertical) 72.dp else 64.dp
    val extentNow by rememberUpdatedState(extent)
    val lengthNow: () -> Dp = { extentNow() * count + pad * 2 }
    val tabPx: () -> Float = { with(density) { extentNow().toPx() } }
    val lengthPx: () -> Float = { with(density) { lengthNow().toPx() } }
    val widestPx = with(density) { (maxExtent * count + pad * 2).toPx() }
    val maxLengthPx: () -> Float = { max(lengthPx(), widestPx) }
    val padPx = with(density) { pad.toPx() }
    val crossPx = with(density) { cross.toPx() }
    val select by rememberUpdatedState(onSelect)
    val latestSelected by rememberUpdatedState(selected)

    val lens = remember { TabLens(selected.toFloat()) }
    val lensTouch = remember { GlassTouch() }
    val barTouch = remember { GlassTouch() }
    GlassTouchClock(lensTouch, small = false)
    GlassTouchClock(barTouch, small = false)
    LaunchedEffect(lens, lens.wakes) {
        var last = -1L
        var moving = true
        while (moving) {
            withFrameNanos { now ->
                val dt = if (last < 0) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
                GlassDebug.springFrames++
                // upstream glass-lens.tsx: soft brief choice flash when landing on a tab
                moving = lens.step(dt) { lensTouch.choiceFlash(brief = true) }
            }
        }
    }
    // chosen from outside (a job that starts brings its tab forward)
    LaunchedEffect(selected) {
        if (lens.drag == null && lens.goal != selected.toFloat()) {
            lens.goal = selected.toFloat()
            lens.wake()
        }
    }
    androidx.compose.runtime.SideEffect { LiquidTabsProbe.rest = { lens.pos.v to lens.press.x } }

    val barParts = rememberGlassParts()
    val lensParts = rememberGlassParts()
    val tabsBackdrop = rememberBackdrop()
    var origin by remember { mutableStateOf(Offset.Zero) }

    // 3.0.31: folded (the page scrolled on, as X folds its bar): the bar narrows to a circle at its start
    // with the shown tab's icon in it; a touch there opens it again. 3.0.39: the glass is drawn at the
    // size that shows (the kit's shader takes any size each frame), so its rim and shadow fold with it.
    val drop = 56.dp
    val dropPx = with(density) { drop.toPx() }
    val folded by remember { derivedStateOf { !vertical && fold() > 0.5f } }
    val f01: () -> Float = { if (vertical) 0f else fold().coerceIn(0f, 1f) }
    val tabsAlpha: () -> Float = { (1f - f01() * 1.7f).coerceIn(0f, 1f) }
    val lensAlpha: () -> Float = { (1f - f01() * 2.6f).coerceIn(0f, 1f) }
    val fullW: () -> Float = { if (vertical) crossPx else lengthPx() }
    val fullH: () -> Float = { if (vertical) lengthPx() else crossPx }
    val shownW: () -> Float = { val l = lengthPx(); if (vertical) crossPx else (l + (dropPx - l) * fold()).coerceIn(dropPx * 0.9f, l) }
    val shownH: () -> Float = { if (vertical) lengthPx() else crossPx + (dropPx - crossPx) * f01() }

    val latestTabPx by rememberUpdatedState(tabPx)
    val latestLengthPx by rememberUpdatedState(lengthPx)
    val latestFullW by rememberUpdatedState(fullW)
    val latestFullH by rememberUpdatedState(fullH)

    // where a finger on the bar means the lens to be, in tabs
    fun indexAt(p: Offset, tPx: Float = tabPx(), lPx: Float = lengthPx()): Float {
        val along = if (vertical) p.y else if (dir > 0) p.x else lPx - p.x
        return ((along - padPx) / tPx - 0.5f).coerceIn(0f, (count - 1).toFloat())
    }
    fun lensCentre(index: Float, tPx: Float = tabPx(), lPx: Float = lengthPx()): Offset {
        val along = padPx + (index + 0.5f) * tPx
        return if (vertical) Offset(crossPx / 2f, along) else Offset(if (dir > 0) along else lPx - along, crossPx / 2f)
    }

    // Do NOT key pointerInput on tabPx so tab width animation never tears down active gestures.
    val gestures = Modifier.pointerInput(vertical, dir, count) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val downTabPx = latestTabPx()
            val downLenPx = latestLengthPx()
            val start = indexAt(down.position, downTabPx, downLenPx)
            val tappedIndex = start.roundToInt().coerceIn(0, count - 1)
            val onSelected = tappedIndex == latestSelected
            // Upstream surface rule (engine.ts): bar & lens take LIGHT alone on press, fixed at landing point.
            barTouch.surfaceDown(down.position - Offset(latestFullW() / 2f, latestFullH() / 2f))
            var dragging = onSelected
            if (onSelected) {
                // On the selected tab, lens opens in place immediately (glass-lens.tsx).
                lens.held = true
                lens.drag = start
                lens.wake()
                lensTouch.surfaceDown(down.position - lensCentre(start, downTabPx, downLenPx))
            }
            val slop = viewConfiguration.touchSlop
            var lastIndex = tappedIndex
            try {
                while (true) {
                    val ev = if (!dragging) withTimeoutOrNull(100L) { awaitPointerEvent() } else awaitPointerEvent()
                    if (ev == null) {
                        // Held >= 100 ms on another tab: open the clear lens under the finger (glass-lens.tsx HOLD).
                        dragging = true
                        val cur = indexAt(down.position, latestTabPx(), latestLengthPx())
                        lens.held = true
                        lens.drag = cur
                        lens.wake()
                        lensTouch.surfaceDown(down.position - lensCentre(cur, latestTabPx(), latestLengthPx()))
                        continue
                    }
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) {
                        ch.consume()
                        break
                    }
                    if (!dragging && ch.position.distanceTo(down.position) > slop) {
                        dragging = true
                        val cur = indexAt(ch.position, latestTabPx(), latestLengthPx())
                        lens.held = true
                        lens.drag = cur
                        lens.wake()
                        lensTouch.surfaceDown(ch.position - lensCentre(cur, latestTabPx(), latestLengthPx()))
                    }
                    if (dragging && ch.positionChange() != Offset.Zero) {
                        ch.consume()
                        val i = indexAt(ch.position, latestTabPx(), latestLengthPx())
                        lens.drag = i
                        lens.wake()
                        val r = i.roundToInt()
                        if (r != lastIndex) {
                            lastIndex = r
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
            } finally {
                val target = if (dragging) (lens.drag ?: start).roundToInt().coerceIn(0, count - 1) else tappedIndex
                lens.drag = null
                lens.held = false
                lens.goal = target.toFloat()
                lens.wake()
                barTouch.up()
                lensTouch.up()
                if (target != latestSelected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    select(target)
                }
            }
        }
    }

    // how far the lens is gone through ahead, a step at a time: its blur has a width of its own at every one of them
    val tried = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (!Quiet.warms) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        try {
            for (k in 1..12) {
                Quiet.one.withLock { Quiet.wait(); tried.floatValue = k / 12f; androidx.compose.runtime.withFrameNanos { }; androidx.compose.runtime.withFrameNanos { } }
            }
        } finally { tried.floatValue = 0f }
    }

    val tabs: @Composable () -> Unit = {
        items.forEachIndexed { i, item ->
            LiquidTab(item, extentNow, vertical, onTap = {
                lens.goal = i.toFloat()
                lens.wake()
                if (i != latestSelected) select(i)
            })
        }
    }

    Box(
        modifier
            .then(
                if (folded) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "إظهار الشريط") {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onUnfold()
                }
                else gestures
            )
            .layout { m, _ ->
                // laid out whole, reported (and touched) as the part that shows, from the start side
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(fullW().roundToInt(), fullH().roundToInt()))
                val w = shownW().roundToInt()
                val h = shownH().roundToInt()
                layout(w, h) { p.placeRelative(0, (h - p.height) / 2) }
            }
            .graphicsLayer {
                if (!vertical) {
                    // leaning with its speed: a moving drop stretches along its way and flattens
                    val s = (abs(foldVelocity()) * 0.018f).coerceAtMost(0.07f)
                    scaleX = 1f + s * 0.6f
                    scaleY = 1f - s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (dir > 0) 0f else 1f, 0.5f)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // the glass of the bar
        Box(
            Modifier
                .matchParentSize()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .drawBehind {
                    val w = shownW()
                    val h = shownH()
                    val left = if (dir > 0) 0f else size.width - w
                    val c = Offset(left + w / 2f, size.height / 2f)
                    // Keep the layer sized to maxExtent so tab-width transitions never reallocate across 24 px buckets.
                    val most = maxLengthPx()
                    val barRoom = if (vertical) Rect(0f, 0f, size.width, most)
                    else if (dir > 0) Rect(0f, 0f, most, size.height)
                    else Rect(size.width - most, 0f, size.width, size.height)
                    drawKitGlass(
                        barParts, c, Size(w / 2f, h / 2f), crossPx / DESIGN_HEIGHT,
                        buttonGlass(0f, page, clarity.tint, clarity.frost, frostRim = clarity.rim), page, dark, touch = barTouch,
                        room = barRoom
                    ) { backdrop.drawAt(this, origin) }
                }
        )
        // the tabs on it, as long as the bar unfolded, fading as it folds
        Lane(
            vertical,
            Modifier
                .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .sized { if (vertical) DpSize(cross, lengthNow()) else DpSize(lengthNow(), cross) }
                .graphicsLayer {
                    val f = f01()
                    alpha = tabsAlpha()
                    if (f > 0f) {
                        // the tabs close in on the shown one, which comes to the circle's middle
                        val selCentre = padPx + (selected + 0.5f) * tabPx()
                        val frac = (selCentre / lengthPx()).coerceIn(0f, 1f)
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
        // the same tabs in the accent, unseen: what the lens shows under itself, and the chosen tab on it at rest
        Lane(
            vertical,
            Modifier
                .clearAndSetSemantics {}
                .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .sized { if (vertical) DpSize(cross, lengthNow()) else DpSize(lengthNow(), cross) }
                .alpha(0f)
                .backdropSource(tabsBackdrop)
                .padding(pad),
            tint = accent,
            content = tabs
        )
        // the lens over the chosen tab
        Box(
            Modifier
                .matchParentSize()
                .drawBehind {
                    val a = lensAlpha()
                    if (a <= 0.004f) return@drawBehind
                    val c = lensCentre(lens.at)
                    val baseW = if (vertical) crossPx - padPx * 2f else tabPx()
                    val baseH = if (vertical) tabPx() else crossPx - padPx * 2f
                    val highlight = GlassTokens.highlight(dark)
                    fun half(p: Float) = Size(baseW / 2f * (1f + 0.12f * p), baseH / 2f * (1f + 0.35f * p))
                    // the lens as far on its way from the frosted pill to clear glass as [pressed] says
                    fun glass(pressed: Float, alpha: Float) {
                        val unit = baseH.coerceAtMost(baseW) / 80f
                        val barTint = clearTint(page).copy(alpha = clarity.tint)
                        val boxW = size.width
                        val boxH = size.height
                        // its room: the lens at its largest (swollen, and a spring's overshoot), wherever it is
                        val mx = baseW / 2f * 1.12f * 1.15f
                        val my = baseH / 2f * 1.35f * 1.15f
                        drawKitGlass(
                            lensParts, c, half(pressed.coerceIn(-0.12f, 1.15f)), unit, choiceLens(pressed.coerceIn(0f, 1f), highlight), page, dark, alpha = alpha, touch = lensTouch,
                            room = Rect(c.x - mx, c.y - my, c.x + mx, c.y + my), roomOptics = choiceLens(1f, highlight),
                            // Mirror ONLY the page around the bar (glass-lens.tsx:414), never the tab icons themselves!
                            around = { backdrop.drawAt(this, origin) }
                        ) {
                            // under the lens: the page, the bar's glass as its middle is (the tint over the page;
                            // drawing the bar's own effect again here cost it once more per copy) and the tabs
                            backdrop.drawAt(this, origin)
                            val w = shownW()
                            val h = shownH()
                            val left = if (dir > 0) 0f else boxW - w
                            drawRoundRect(barTint, Offset(left, (boxH - h) / 2f), Size(w, h), androidx.compose.ui.geometry.CornerRadius(min(w, h) / 2f))
                            tabsBackdrop.drawAt(this, origin)
                        }
                    }
                    // At rest (upstream glass-lens.tsx): crisp frosted highlight pill once spring & touch light settle completely.
                    if (abs(lens.pressed) <= 0.001f && !lensTouch.active) {
                        val h = half(lens.pressed.coerceIn(-0.12f, 1.15f))
                        drawRoundRect(
                            highlight,
                            Offset(c.x - h.width, c.y - h.height),
                            Size(h.width * 2f, h.height * 2f),
                            androidx.compose.ui.geometry.CornerRadius(min(h.width, h.height)),
                            alpha = a
                        )
                        // 3.0.55: its way there and back gone through once, unseen (see Early)
                        val r = tried.floatValue
                        if (r > 0f) glass(r, 1f / 255f)
                        return@drawBehind
                    }
                    glass(lens.pressed, a)
                }
        )
        // the front: the chosen tab crisp on the frosted pill, in the accent, fading as the lens clears
        Lane(
            vertical,
            Modifier
                .clearAndSetSemantics {}
                .align(if (vertical) Alignment.TopCenter else Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .sized { if (vertical) DpSize(cross, lengthNow()) else DpSize(lengthNow(), cross) }
                .graphicsLayer {
                    val pc = lens.pressed.coerceIn(0f, 1f)
                    val p = lens.pressed.coerceIn(-0.12f, 1.15f)
                    alpha = ((1f - pc) * lensAlpha()).coerceIn(0f, 1f)
                    val c = lensCentre(lens.at)
                    val hx = (if (vertical) crossPx - padPx * 2f else tabPx()) / 2f * (1f + 0.12f * p)
                    val hy = (if (vertical) tabPx() else crossPx - padPx * 2f) / 2f * (1f + 0.35f * p)
                    shape = LensShape(Rect(c.x - hx, c.y - hy, c.x + hx, c.y + hy))
                    clip = true
                }
                .padding(pad),
            tint = accent,
            content = tabs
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

/** A pill at [r], in its node's own coordinates. */
private class LensShape(private val r: Rect) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: androidx.compose.ui.unit.Density) =
        androidx.compose.ui.graphics.Outline.Rounded(RoundRect(r, androidx.compose.ui.geometry.CornerRadius(min(r.width, r.height) / 2f)))

    override fun equals(other: Any?) = other is LensShape && other.r == r
    override fun hashCode() = r.hashCode()
}

/** As large as [size] says, read while laying out: a size on its way to another lays out anew, and makes nothing anew. */
private fun Modifier.sized(size: () -> DpSize): Modifier = layout { m, c ->
    val s = size()
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.constrainWidth(s.width.roundToPx()), c.constrainHeight(s.height.roundToPx())))
    layout(p.width, p.height) { p.place(0, 0) }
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
private fun LiquidTab(item: NavItem, extent: () -> Dp, vertical: Boolean, onTap: () -> Unit) {
    val tint = androidx.compose.material3.LocalContentColor.current
    Column(
        Modifier
            .sized { if (vertical) DpSize(64.dp, extent()) else DpSize(extent(), 56.dp) }
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                onClick(action = { onTap(); true })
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

/** 3.0.55: [fraction] is read as the ring is drawn: a job's progress, several times a second, draws the ring and makes nothing anew. */
@Composable
private fun TabProgress(fraction: () -> Float, color: Color) {
    val track = color.copy(alpha = 0.25f)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val sw = 2.5.dp.toPx()
        val inset = sw / 2
        val arc = Size(size.width - sw, size.height - sw)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
        drawArc(color, -90f, 360f * fraction().coerceIn(0f, 1f), false, Offset(inset, inset), arc,
            style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

/** What the main button does on the tab shown (3.0.39: each tab its own, or none). */
enum class BarAction(val label: String) {
    START("استخراج"), STOP("إيقاف"), SAVE("حفظ"), SAVED("محفوظ"), OPEN("فتح ترجمة"), NONE("")
}

/**
 * The main button beside the tabs: the kit's tinted glass in the colour of what it does (the accent;
 * red to stop), pressed it swells (×1.08), leans toward the finger through upstream PULL physics and
 * lets light in where the press landed (GLOW + LIGHT). A circle, or a pill with its label when there is room.
 */
@Composable
fun LiquidAction(
    action: BarAction,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 64.dp
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val haptic = LocalHapticFeedback.current
    val stop = action == BarAction.STOP
    val saved = action == BarAction.SAVED
    val tint by androidx.compose.animation.animateColorAsState(
        when {
            stop -> Color(0xFFE5484D)
            saved -> if (dark) Color(0xFF2E3B36) else Color(0xFFDDEFE6)
            else -> scheme.primary
        },
        Motion.quick(), label = "actionTint"
    )
    val onTint by androidx.compose.animation.animateColorAsState(
        when {
            stop -> Color.White
            saved -> if (dark) Color(0xFF8FD9B6) else Color(0xFF1E7A52)
            else -> scheme.onPrimary
        },
        Motion.quick(), label = "actionInk"
    )
    val touch = remember { GlassTouch() }
    val parts = rememberGlassParts(needsSoft = false, needsWide = false)
    val page = scheme.background
    val density = LocalDensity.current
    val small = label == null
    GlassTouchClock(touch, small)
    var pullTarget by remember { mutableStateOf(Offset.Zero) }
    val pull by androidx.compose.animation.core.animateOffsetAsState(
        pullTarget,
        if (pullTarget == Offset.Zero) spring(1f - Pull.RELEASE_BOUNCE, 180f) else spring(1f, 700f),
        label = "actionPull"
    )
    val heightPx = with(density) { diameter.toPx() }
    Box(
        modifier
            .graphicsLayer {
                // Upstream PULL (engine.ts): rubber-band pull with subtle gel stretch along the drag axis.
                val pxPerDp = density.density
                val maxSideDp = max(size.width, size.height) / pxPerDp
                val isSmall = maxSideDp <= Pull.SMALL_UNTIL_DP
                val limitPx = (if (isSmall) Pull.SMALL_REACH_DP + Pull.SMALL_REACH_PER_DP * maxSideDp
                else min(Pull.REACH_MAX_DP, Pull.REACH_DP + Pull.REACH_PER_DP * maxSideDp)) * pxPerDp
                val tx = rubberBand(pull.x, limitPx)
                val ty = rubberBand(pull.y, limitPx)
                translationX = tx
                translationY = ty
                val maxStretch = if (isSmall) Pull.SMALL_STRETCH_MAX else Pull.STRETCH_MAX
                val sx = min(maxStretch, Pull.STRETCH * abs(tx) / size.width.coerceAtLeast(1f))
                val sy = min(maxStretch, Pull.STRETCH * abs(ty) / size.height.coerceAtLeast(1f))
                scaleX = (1f + sx) / kotlin.math.sqrt(1f + sy)
                scaleY = (1f + sy) / kotlin.math.sqrt(1f + sx)
            }
            .drawBehind {
                val p = touch.press
                val k = 1f + (1.08f - 1f) * p
                val c = Offset(size.width / 2f, size.height / 2f)
                val kx = size.width / 2f * 1.08f * 1.15f
                val ky = size.height / 2f * 1.08f * 1.15f
                drawKitGlass(
                    parts, c, Size(size.width / 2f * k, size.height / 2f * k), heightPx / DESIGN_HEIGHT,
                    tintedGlass(p, tint), page, dark, touch = touch, small = small,
                    room = Rect(c.x - kx, c.y - ky, c.x + kx, c.y + ky), roomOptics = tintedGlass(1f, tint)
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val c = Offset(size.width / 2f, size.height / 2f)
                    touch.buttonDown(down.position - c)
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            pullTarget = ch.position - down.position
                        }
                    } finally {
                        touch.up()
                        pullTarget = Offset.Zero
                    }
                }
            }
            .semantics { contentDescription = label ?: action.label }
            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .heightIn(min = diameter)
            .widthIn(min = diameter),
        contentAlignment = Alignment.Center
    ) {
        // the icons are always there, one shown: a change only moves their light and size
        val which = action.ordinal
        val icons = listOf(AppIcons.Play, AppIcons.Stop, AppIcons.Save, AppIcons.Done, AppIcons.FileOpen)
        val shown = List(icons.size) { k ->
            animateFloatAsState(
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
                icons.forEachIndexed { k, icon ->
                    Icon(
                        icon, null,
                        Modifier
                            .size(if (k >= 2) 24.dp else 26.dp)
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
