package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.ScrollState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

// ============================================================================ the top of a page
//
// 3.0.55: a page goes on under the phone's status bar and fades away there (softTop), and its title never leaves: large over
// the page at rest, it goes up as the page does and grows small, and stays at the top. All of it follows the page itself, by
// the pixel: nothing plays on its own, so nothing is late and nothing jumps when the finger turns back. (The first tab has the
// app's name for a title, which says nothing once the page has been read past: it goes up with the page and is gone.)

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
/** What scrolls up to a title or a row that stays over it fades away there. */
internal fun Modifier.underHead(list: LazyListState): Modifier = softTop(16.dp) { list.gone() / 40f }
internal fun Modifier.underHead(scroll: ScrollState): Modifier = softTop(16.dp) { scroll.gone() / 40f }

/** The page's content fades away under its title's line ([line] high) and the phone's status bar: gone before it reaches the title, with room between them. */
fun Modifier.underTop(statusBar: Dp, line: Dp, gone: () -> Float): Modifier =
    softTop(statusBar + line + 26.dp, clear = statusBar + line - 6.dp) { gone() / 60f }

/** A page with no title of its own over it (the second of two side by side): only the phone's status bar is kept clear. */
fun Modifier.underStatus(statusBar: Dp, gone: () -> Float): Modifier =
    if (statusBar <= 0.dp) this else softTop(statusBar + 10.dp, clear = statusBar * 0.55f) { gone() / 60f }

/**
 * A page's title: at rest large, [at] below the status bar; as the page goes up by [over] it comes to the middle of the small
 * line, growing small on the way.
 */
@Composable
fun PageTitle(title: String, statusBar: Dp, gone: () -> Float, modifier: Modifier = Modifier, start: Dp = 20.dp, at: Dp = 12.dp, over: Dp = 48.dp) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Text(
        swashTitle(title), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 27.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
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

/** A tab's title over its list ([TabHeader] keeps its place there): it goes and stays as [PageTitle] does. */
@Composable
fun TabTitle(title: String, statusBar: Dp, list: LazyListState) = PageTitle(title, statusBar, { list.gone() }, Modifier.reveal(0), at = 14.dp)

/** A page's title on one line with the way back; it stays. */
@Composable
fun BackTitle(title: String, statusBar: Dp, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = statusBar, start = 4.dp, end = 16.dp).height(BACK_TOP), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
        Spacer(Modifier.width(4.dp))
        Text(
            swashTitle(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() }
        )
    }
}
