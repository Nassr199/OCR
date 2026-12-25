package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * 3.0.55: what scrolls up to an edge of its room fades away toward it, in place of being cut along a line. Over the first
 * [high] of the room; from its very top to [clear] nothing is left of it (the phone's own clock is there, say). [amount]: 0
 * while nothing has scrolled up to the edge (the content is drawn as it is), 1 when it is all in use; read while drawing.
 *
 * Only that strip is drawn into a layer of its own, however tall the page is: the rest costs what it did.
 */
fun Modifier.softTop(high: Dp, clear: Dp = 0.dp, amount: () -> Float): Modifier = drawWithContent {
    val a = amount().coerceIn(0f, 1f)
    val h = ceil(high.toPx()).coerceAtMost(size.height).let { if (PerfProbe.soft == 1) maxOf(it, 64f) else it }
    if (a <= 0.004f || h < 1f || PerfProbe.soft == 9) { drawContent(); return@drawWithContent }
    if (PerfProbe.soft != 4) clipRect(top = h) { this@drawWithContent.drawContent() }
    if (PerfProbe.soft == 2) { clipRect(bottom = h) { this@drawWithContent.drawContent() }; return@drawWithContent }
    val strip = Rect(0f, 0f, size.width, h)
    drawIntoCanvas { c ->
        c.saveLayer(strip, Paint())
        clipRect(bottom = h) { this@drawWithContent.drawContent() }
        if (PerfProbe.soft == 3) { c.restore(); return@drawWithContent }
        val gone = Color.Black.copy(alpha = 1f - a)
        val from = (clear.toPx() / h).coerceIn(0f, 0.95f)
        // eased at both ends, so no line is seen where it begins or ends
        fun at(t: Float) = Color.Black.copy(alpha = (1f - a) + a * (t * t * (3f - 2f * t)))
        val stops = arrayOf(0f to gone, from to gone, from + (1f - from) * 0.25f to at(0.25f), from + (1f - from) * 0.5f to at(0.5f), from + (1f - from) * 0.75f to at(0.75f), 1f to Color.Black)
        drawRect(
            // (nothing kept clear, the two first are one: said twice at the same place, the emulator's graphics died of it)
            Brush.verticalGradient(*(if (from > 0f) stops else stops.copyOfRange(1, stops.size)), startY = 0f, endY = h),
            size = Size(size.width, h), blendMode = BlendMode.DstIn
        )
        c.restore()
    }
}

/** How far a page has scrolled into its soft edge: all of it after [over] of the way. */
fun ScrollState.into(over: Float): Float = if (over <= 0f) 1f else value / over
