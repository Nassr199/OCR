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
    val h = ceil(high.toPx()).coerceAtMost(size.height)
    val way = PerfProbe.soft
    if (a <= 0.004f || h < 1f || way == 9) { drawContent(); return@drawWithContent }
    val room = if (way == 4) h else maxOf(h, 64f).coerceAtMost(size.height)
    clipRect(top = room) { this@drawWithContent.drawContent() }
    drawIntoCanvas { c ->
        c.saveLayer(Rect(0f, 0f, size.width, room), Paint())
        clipRect(bottom = room) { this@drawWithContent.drawContent() }
        val gone = Color.Black.copy(alpha = 1f - a)
        val from = (clear.toPx() / h).coerceIn(0f, 0.95f)
        fun at(t: Float) = Color.Black.copy(alpha = (1f - a) + a * (t * t * (3f - 2f * t)))
        when (way) {
            1 -> { val k = h / room
                drawRect(Brush.verticalGradient(0f to gone, from * k to gone, (from + (1f - from) * 0.25f) * k to at(0.25f), (from + (1f - from) * 0.5f) * k to at(0.5f), (from + (1f - from) * 0.75f) * k to at(0.75f), k to Color.Black, 1f to Color.Black, startY = 0f, endY = room), size = Size(size.width, room), blendMode = BlendMode.DstIn) }
            2, 4 -> { var y = 0f
                while (y < h) { val t = (((y + 0.5f) / h - from) / (1f - from)).coerceIn(0f, 1f); drawRect(at(t), androidx.compose.ui.geometry.Offset(0f, y), Size(size.width, 1f), blendMode = BlendMode.DstIn); y += 1f } }
            3 -> { fun off(t: Float) = Color.Black.copy(alpha = a * (1f - t * t * (3f - 2f * t)))
                drawRect(Brush.verticalGradient(from to off(0f), from + (1f - from) * 0.25f to off(0.25f), from + (1f - from) * 0.5f to off(0.5f), from + (1f - from) * 0.75f to off(0.75f), 1f to off(1f), startY = 0f, endY = h), size = Size(size.width, h), blendMode = BlendMode.DstOut) }
            else -> drawRect(
                Brush.verticalGradient(
                    0f to gone, from to gone,
                    from + (1f - from) * 0.25f to at(0.25f), from + (1f - from) * 0.5f to at(0.5f), from + (1f - from) * 0.75f to at(0.75f), 1f to Color.Black,
                    startY = 0f, endY = h
                ),
                size = Size(size.width, room), blendMode = BlendMode.DstIn
            )
        }
        c.restore()
    }
}

/** How far a page has scrolled into its soft edge: all of it after [over] of the way. */
fun ScrollState.into(over: Float): Float = if (over <= 0f) 1f else value / over
