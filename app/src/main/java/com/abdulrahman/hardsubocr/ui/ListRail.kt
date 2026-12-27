package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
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
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

// ============================================================================ a long list's side
//
// 3.0.56: a grip at the side of a long list: where in it the screen is, and, under a finger, the way to any place in it: two
// thousand lines from the first to the last in one movement. What the finger is at is said beside it as it goes.

/** What a list's own grip and the list share: whether it is under a finger, and when the list was last moved by hand. */
@Stable
class RailHold {
    /** A finger has the grip. */
    var held by mutableStateOf(false); internal set
    /** Until when (uptime, ms) the list is left where a hand has put it: nothing brings another line into view by itself. */
    @Volatile internal var until = 0L
    internal fun touched() { until = android.os.SystemClock.uptimeMillis() + 5_000 }
    val lets: Boolean get() = !held && android.os.SystemClock.uptimeMillis() >= until
}

/** The grip's height, and the room a finger has for it, inward from the list's edge. */
private val GRIP = 46.dp
private val ROOM = 30.dp

/** How many of a list's items fit in its view, by the ones in it now; and how high one is on the average (px). */
private fun LazyListState.fit(): Pair<Float, Float> {
    val i = layoutInfo
    val seen = i.visibleItemsInfo
    if (seen.isEmpty()) return 1f to 1f
    val mean = seen.sumOf { it.size }.toFloat() / seen.size + i.mainAxisItemSpacing
    return (i.viewportEndOffset - i.viewportStartOffset - i.beforeContentPadding - i.afterContentPadding).coerceAtLeast(1) / mean to mean.coerceAtLeast(1f)
}

/** How far down the list its view is: 0 its beginning, 1 its end. */
private fun LazyListState.part(): Float {
    val i = layoutInfo
    val first = i.visibleItemsInfo.firstOrNull() ?: return 0f
    if (!canScrollBackward) return 0f
    if (!canScrollForward) return 1f
    val at = first.index - first.offset / first.size.coerceAtLeast(1).toFloat()
    return (at / (i.totalItemsCount - fit().first).coerceAtLeast(1f)).coerceIn(0f, 1f)
}

/**
 * The grip of [list], over it (both in one box): at its left side, or its right ([right]). There while the list is several times
 * as long as its view; faint at rest, clear while the list moves, and large under a finger, with [says] of the item it is at
 * beside it: a name and what is under it. [top] and [foot]: how much of the list's height lies under other things; [head]: and what
 * lies over its top.
 */
@Composable
internal fun BoxScope.ListRail(list: LazyListState, hold: RailHold, right: Boolean, head: HeadRoom? = null, top: Dp = 4.dp, foot: Dp = 4.dp, says: (Int) -> Pair<String, String>?) {
    val long by remember(list) { derivedStateOf { list.layoutInfo.let { i -> i.visibleItemsInfo.isNotEmpty() && i.totalItemsCount >= 24 && i.totalItemsCount > i.visibleItemsInfo.size * 3 } } }
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val view = LocalView.current
    val told by rememberUpdatedState(says)
    // where the finger has put the grip (0…1), and the item there
    var put by remember { mutableFloatStateOf(0f) }
    var item by remember { mutableIntStateOf(0) }
    val here = remember { Animatable(0f) }
    LaunchedEffect(long) { here.animateTo(if (long) 1f else 0f, tween(220)) }
    if (!long && here.value <= 0f) return
    // clear while the list moves, and for a moment after
    var moves by remember { mutableStateOf(false) }
    LaunchedEffect(list.isScrollInProgress, hold.held) {
        if (list.isScrollInProgress || hold.held) moves = true else { delay(900); moves = false }
    }
    // a hand on the list itself: it is left where it was put, for a while
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) hold.touched() else if (hold.until > 0) hold.touched() }
    val clear by animateFloatAsState(if (hold.held) 1f else if (moves) 0.72f else 0.34f, tween(if (moves) 120 else 500), label = "railClear")
    val grown by animateFloatAsState(if (hold.held) 1f else 0f, spring(dampingRatio = 0.72f, stiffness = 620f), label = "railGrown")
    // (left and right as they are, whatever way the page is written)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.align(if (right) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft).fillMaxHeight().padding(remember(head, top, foot) { head?.over(top = top, bottom = foot) ?: PaddingValues(top = top, bottom = foot) }).width(ROOM).graphicsLayer { alpha = here.value }) {
            var track by remember { mutableFloatStateOf(1f) }
            /** Where the grip lies now (px): what a finger does is told as seen from it. */
            val lies = remember { FloatArray(1) }
            Box(Modifier.fillMaxHeight().width(ROOM).onSizeChanged { track = it.height.toFloat() }) {
                Box(
                    Modifier
                        .offset { val way = (track - GRIP.toPx()).coerceAtLeast(1f); IntOffset(0, ((if (hold.held) put else list.part()) * way).roundToInt()) }
                        .size(ROOM, GRIP)
                        .onPlaced { lies[0] = it.positionInParent().y }
                        .systemGestureExclusion()
                        .semantics { contentDescription = "شريط التنقل السريع" }
                        .pointerInput(list) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                val way = { (track - GRIP.toPx()).coerceAtLeast(1f) }
                                val total = list.layoutInfo.totalItemsCount
                                val (fits, mean) = list.fit()
                                val most = (total - fits).coerceAtLeast(1f)
                                put = list.part()
                                // the grip goes with the finger from where it was taken
                                val taken = put * way() - (lies[0] + down.position.y)
                                var y = put * way()
                                var last = -1
                                var toldAt = 0L
                                hold.held = true
                                view.feel(true)
                                try {
                                    fun goes() {
                                        put = (y / way()).coerceIn(0f, 1f)
                                        val to = put * most
                                        item = (put * (total - 1)).roundToInt().coerceIn(0, total - 1)
                                        if (put >= 1f) list.requestScrollToItem(total - 1, 1_000_000)
                                        else floor(to).let { k -> list.requestScrollToItem(k.toInt(), ((to - k) * mean).roundToInt()) }
                                    }
                                    item = (put * (total - 1)).roundToInt().coerceIn(0, total - 1); last = item
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!c.pressed) break
                                        val to = lies[0] + c.position.y + taken
                                        if (abs(to - y) >= 0.5f) {
                                            y = to.coerceIn(0f, way())
                                            c.consume()
                                            goes()
                                            if (item != last && c.uptimeMillis - toldAt > 34) { last = item; toldAt = c.uptimeMillis; view.feel(false) }
                                        }
                                    }
                                } finally { hold.held = false; hold.touched() }
                            }
                        }
                ) {
                    val rest = scheme.onSurfaceVariant
                    val lit = scheme.primary
                    Box(Modifier.matchParentSize().drawBehind {
                        val wide = (4.5.dp + 5.5.dp * grown).toPx()
                        val high = size.height - (10.dp * (1f - grown)).toPx()
                        val mid = (if (right) size.width - 8.dp.toPx() else 8.dp.toPx())
                        val at = Offset(mid - wide / 2f, (size.height - high) / 2f)
                        val round = CornerRadius(wide / 2f)
                        drawRoundRect(lerp(rest, lit, grown).copy(alpha = clear), at, Size(wide, high), round)
                        if (grown > 0.01f) drawRoundRect(Color.White.copy(alpha = 0.34f * grown), at, Size(wide, high), round, style = Stroke(1.dp.toPx()))
                    })
                }
                // what the finger is at, beside the grip and clear of the finger
                if (grown > 0.01f) {
                    val words = told(item)
                    if (words != null) Column(
                        Modifier
                            .align(if (right) Alignment.TopEnd else Alignment.TopStart)
                            .offset {
                                val way = (track - GRIP.toPx()).coerceAtLeast(1f)
                                IntOffset(((if (right) -1 else 1) * 62.dp.toPx()).roundToInt(), (put * way).roundToInt())
                            }
                            .wrapContentWidth(if (right) Alignment.End else Alignment.Start, unbounded = true)
                            .graphicsLayer {
                                alpha = grown.coerceIn(0f, 1f)
                                val s = 0.86f + 0.14f * grown
                                scaleX = s; scaleY = s
                                transformOrigin = TransformOrigin(if (right) 1f else 0f, 0.5f)
                            }
                            .shadow(12.dp, RoundedCornerShape(17.dp), clip = false)
                            .background(if (dark) scheme.surfaceContainerHighest else scheme.surfaceContainerLowest, RoundedCornerShape(17.dp))
                            .border(1.dp, if (dark) Color.White.copy(alpha = 0.18f) else scheme.primary.copy(alpha = 0.22f), RoundedCornerShape(17.dp))
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val family = MaterialTheme.typography.labelLarge.fontFamily
                        Text(words.first, maxLines = 1, style = TextStyle(color = scheme.primary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, fontFamily = family, fontFeatureSettings = "tnum", textDirection = TextDirection.Rtl))
                        Text(words.second, maxLines = 1, style = TextStyle(color = scheme.onSurfaceVariant, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = family, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr))
                    }
                }
            }
        }
    }
}
