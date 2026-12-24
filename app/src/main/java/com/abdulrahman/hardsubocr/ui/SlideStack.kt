package com.abdulrahman.hardsubocr.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch

/** Material 3's emphasized deceleration: what comes in arrives fast and settles slowly. */
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * 3.0.31: a page opened over another, as Telegram and iOS move them. The page slides in from the
 * side the reading goes on to (the left in Arabic) and covers the one it came from; that one moves a
 * quarter of the way along with it (parallax) and dims. Back, the page goes the way it came.
 *
 * Back follows the hand all the way: the system's back gesture (Android 14 and on, from either edge)
 * and a swipe anywhere on the page toward the side it came from ([swipe]; not where something in the
 * page takes the swipe itself, a slider say) move the page with the finger, the page under it showing
 * as it goes; let go past a third of the way, or quickly, it goes; otherwise it comes back.
 * The page under stays as it was (its scroll, its state): it is never left.
 */
@Composable
fun <T : Any> SlideStack(
    page: T?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    swipe: Boolean = true,
    base: @Composable () -> Unit,
    content: @Composable (T) -> Unit
) {
    val back by rememberUpdatedState(onBack)
    val scope = rememberCoroutineScope()
    // 0: the page in its place; 1: away at the side it comes from
    val away = remember { Animatable(1f) }
    var shown by remember { mutableStateOf(page) }
    // the speed a hand let go with (in pages a second), for the page's way out
    var flung by remember { mutableStateOf(0f) }
    var held by remember { mutableStateOf(false) }

    LaunchedEffect(page) {
        if (page != null) {
            val fresh = shown == null || shown != page
            shown = page
            if (fresh) away.snapTo(1f)
            away.animateTo(0f, tween(420, easing = EmphasizedDecelerate))
        } else if (shown != null) {
            val v = flung
            flung = 0f
            away.animateTo(1f, spring(dampingRatio = 1f, stiffness = 420f), initialVelocity = v)
            shown = null
        }
    }

    // the system's back gesture moves the page with the finger (not while the tab is kept hidden)
    StackBack(page != null, onHeld = { held = it }, onProgress = { away.snapTo(it) }, onBack = { back() }) {
        scope.launch { away.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 500f)) }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // the side the page comes from: +1 the right (left-to-right reading), -1 the left (Arabic)
    val from = if (rtl) -1f else 1f
    val dark = isDarkScheme()
    val shadow = with(LocalDensity.current) { 18.dp.toPx() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val drag = rememberDraggableState { delta ->
            // toward the side the page came from: away; the other way: back in place, no further
            scope.launch { away.snapTo((away.value + delta * from / width).coerceIn(0f, 1f)) }
        }
        // the page under: a quarter along with the page, dimmed under it; not drawn while covered
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = if (shown == null) 0f else 1f - away.value
                    translationX = -from * 0.25f * width * p
                    alpha = if (shown != null && away.value == 0f && !held) 0f else 1f
                }
                .drawWithContent {
                    drawContent()
                    val p = if (shown == null) 0f else 1f - away.value
                    if (p > 0f) drawRect(Color.Black.copy(alpha = (if (dark) 0.5f else 0.28f) * p))
                }
                .then(if (shown != null) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            // covered, the page under is not the one shown (its back, its bar folding stay out of it)
            Covered(shown != null, base)
        }

        val current = shown
        if (current != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer { translationX = from * width * away.value }
                    // its edge over the page under casts a soft shadow
                    .drawBehind {
                        val a = 0.22f * (1f - away.value) * (if (away.value > 0f) 1f else 0f)
                        if (a > 0f) {
                            val x0 = if (from > 0) -shadow else size.width
                            drawRect(
                                Brush.horizontalGradient(
                                    if (from > 0) listOf(Color.Transparent, Color.Black.copy(alpha = a)) else listOf(Color.Black.copy(alpha = a), Color.Transparent),
                                    x0, x0 + shadow
                                ),
                                Offset(x0, 0f), Size(shadow, size.height)
                            )
                        }
                    }
                    // what the page does not take itself never reaches the page under it
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                    .then(
                        if (swipe) Modifier.draggable(
                            drag,
                            Orientation.Horizontal,
                            enabled = page != null,
                            onDragStarted = { held = true },
                            onDragStopped = { velocity ->
                                held = false
                                val v = velocity * from / width
                                if (away.value > 0.33f || v > 1.1f) {
                                    flung = v.coerceAtLeast(0f)
                                    back()
                                } else {
                                    away.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 500f), initialVelocity = v)
                                }
                            }
                        ) else Modifier
                    )
            ) {
                // 3.0.32: the page's own background drawn inside the page only. Its glows (circles far
                // larger than the screen) were drawn past its edges too: on its way out they lit the
                // page under it, which then went dark at once when the page was gone.
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    AppBackground()
                    content(current)
                }
            }
        }
    }
}

/**
 * The system's back gesture for a [SlideStack] while [enabled] and its tab is shown. 3.0.33: it reads
 * which tab is shown by itself, so a change of tab recomposes this alone, not the pages.
 */
@Composable
private fun StackBack(
    enabled: Boolean,
    onHeld: (Boolean) -> Unit,
    onProgress: suspend (Float) -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit
) {
    PredictiveBackHandler(enabled = enabled && LocalTabShown.current) { events ->
        try {
            events.collect { e: BackEventCompat ->
                onHeld(true)
                onProgress(e.progress.coerceIn(0f, 1f))
            }
            onHeld(false)
            onBack()
        } catch (c: kotlin.coroutines.cancellation.CancellationException) {
            onHeld(false)
            onCancel()
            throw c
        }
    }
}

/** The page under a [SlideStack]'s page: shown only when its tab is and nothing covers it. 3.0.33: reads the tab by itself. */
@Composable
private fun Covered(covered: Boolean, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalTabShown provides (LocalTabShown.current && !covered), content = content)
}
