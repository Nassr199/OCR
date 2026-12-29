package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.Label

// ============================================================================ the top of a page
//
// 3.0.57: every page goes on to the very top of the screen, under the phone's clock, out of focus there (goesUnder): the whole of
// the screen is the page's, on its side as upright. A tab's title goes up with its page. The settings' titles stay (large over the
// page at rest, it goes up as the page does and grows small), and so do a tool's own buttons: the page passes under them. All of it
// follows the page itself, by the pixel: nothing plays on its own, so nothing is late and nothing jumps when the finger turns back.

/** The line the small title stands on, under the phone's status bar. */
internal val SMALL_TOP = 44.dp
/** A page with a way back: its button and its title on one line. */
internal val BACK_TOP = 56.dp
/** From the status bar to the first of a page's content, a large title over it. */
internal val LARGE_TOP = 72.dp

/** How far the page has gone (px); all the way as soon as its first item is out of sight. */
internal fun LazyListState.gone(): Float = if (firstVisibleItemIndex > 0) 1e6f else firstVisibleItemScrollOffset.toFloat()
internal fun ScrollState.gone(): Float = value.toFloat()
/** How much of a list is still below its room (px). */
internal fun LazyListState.left(): Float {
    val i = layoutInfo
    val last = i.visibleItemsInfo.lastOrNull() ?: return 0f
    if (last.index < i.totalItemsCount - 1) return 1e6f
    return (last.offset + last.size + i.afterContentPadding - i.viewportEndOffset).toFloat()
}

/** What scrolls up to something that stays over it in the middle of a page fades away there. */
internal fun Modifier.underHead(list: LazyListState): Modifier = softTop(16.dp) { list.gone() / 40f }
internal fun Modifier.underHead(scroll: ScrollState): Modifier = softTop(16.dp) { scroll.gone() / 40f }

/** The page goes on under its title's line ([line] high) and the phone's status bar, to the top of the screen. */
fun Modifier.underTop(statusBar: Dp, line: Dp, gone: () -> Float): Modifier =
    goesUnder({ (statusBar + line + 20.dp).toPx() }, { 34.dp.toPx() }, seen = 0.42f) { gone() / 60f }

/** The page goes on under the phone's status bar to the top of the screen. */
fun Modifier.underStatus(statusBar: Dp, gone: () -> Float): Modifier =
    if (statusBar <= 0.dp) this else goesUnder({ (statusBar + 16.dp).toPx() }, { (statusBar * 0.5f + 16.dp).toPx() }, seen = 0.6f) { gone() / 60f }

// ---------------------------------------------------------------------------- a page whose head stays

/** How much of the top of a page lies under its head: read as the page is laid out, so the two are never apart. */
@Stable
internal class HeadRoom(private val density: Density) {
    var px by mutableIntStateOf(0)
        internal set
    /** How high the list under it is, all of it (told by [underHead]). */
    internal var view = 0
    /** The room for a list's own content under the head. */
    fun over(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues = Over(this, density, start, top, end, bottom)

    private data class Over(val room: HeadRoom, val density: Density, val start: Dp, val top: Dp, val end: Dp, val bottom: Dp) : PaddingValues {
        override fun calculateLeftPadding(layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Ltr) start else end
        override fun calculateTopPadding() = with(density) { room.px.toDp() } + top
        override fun calculateRightPadding(layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Ltr) end else start
        override fun calculateBottomPadding() = bottom
    }
}

/** What is written in is brought into view under the head, not behind it. (Rows that go sideways in the page are left as they are.) */
@OptIn(ExperimentalFoundationApi::class)
private class InView(private val room: HeadRoom) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val head = if (containerSize == room.view.toFloat()) room.px.toFloat().coerceAtMost(containerSize / 2) else 0f
        return super.calculateScrollDistance(offset - head, size, containerSize - head)
    }
}

/**
 * A page whose [head] stays (its title, its buttons, its tabs) while the page goes on under it to the top of the screen. The head is
 * laid out first, at the page's top or under another head ([under]); [body] has the whole of the page and is told how much of it
 * lies under.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Headed(modifier: Modifier = Modifier, under: HeadRoom? = null, head: @Composable () -> Unit, body: @Composable (HeadRoom) -> Unit) {
    val density = LocalDensity.current
    val room = remember(density) { HeadRoom(density) }
    val inView = remember(room) { InView(room) }
    Layout(
        content = {
            Box(Modifier.semantics { isTraversalGroup = true }) { CompositionLocalProvider(LocalBringIntoViewSpec provides inView) { body(room) } }
            // read first, and a touch on it is its own: it does not go through to what passes under it
            Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) { head() }
        },
        modifier = modifier
    ) { (b, h), c ->
        val from = under?.px ?: 0
        val top = h.measure(c.copy(minHeight = 0, maxHeight = (c.maxHeight - from).coerceAtLeast(0)))
        room.px = from + top.height
        val page = b.measure(c)
        layout(page.width, page.height) { page.place(0, 0); top.place(0, from) }
    }
}

/** The page goes on under its head, and the phone's status bar over that, to the top of the screen. */
internal fun Modifier.underHead(room: HeadRoom, gone: () -> Float): Modifier = onSizeChanged { room.view = it.height }.goesUnder({ room.px + 14.dp.toPx() }, { 26.dp.toPx() }, seen = 0.42f) { gone() / 60f }

/**
 * A page's title: at rest large, [at] below the status bar; as the page goes up by [over] it comes to the middle of the small
 * line, growing small on the way.
 */
@Composable
fun PageTitle(title: String, statusBar: Dp, gone: () -> Float, modifier: Modifier = Modifier, start: Dp = 20.dp, at: Dp = 12.dp, over: Dp = 48.dp) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Label(
        title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 27.sp),
        modifier = modifier
            .padding(start = start, end = 16.dp, top = statusBar + at)
            .graphicsLayer {
                val p = (gone() / over.toPx()).coerceIn(0f, 1f)
                val k = 1f - p * (1f - SMALL / 27f)
                scaleX = k; scaleY = k
                transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                translationY = (SMALL_TOP.toPx() / 2 - (at.toPx() + size.height / 2)) * p
            }
            .semantics { heading() }
    )
}
private const val SMALL = 18f

/** A page's title on one line with the way back; it stays. */
@Composable
fun BackTitle(title: String, statusBar: Dp, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = statusBar, start = 4.dp, end = 16.dp).height(BACK_TOP), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
        Spacer(Modifier.width(4.dp))
        Label(
            title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
    }
}
