package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

/**
 * 3.0.55: what scrolls up to an edge of its room fades away toward it, in place of being cut along a line. Over the first
 * [high] of the room; from its very top to [clear] nothing is left of it (the phone's own clock is there, say). [amount]: 0
 * while nothing has scrolled up to the edge (the content is drawn as it is), 1 when it is all in use; read while drawing.
 *
 * Only that strip is drawn into a layer of its own, however tall the page is: the rest costs what it did.
 */
fun Modifier.softTop(high: Dp, clear: Dp = 0.dp, amount: () -> Float): Modifier = drawWithCache {
    val h = ceil(high.toPx()).coerceAtMost(size.height)
    val from = clear.toPx().coerceIn(0f, h * 0.95f)
    val all = fade(from, h, 1f)
    onDrawWithContent {
        val a = amount().coerceIn(0f, 1f)
        if (a <= 0.004f || h < 1f) { drawContent(); return@onDrawWithContent }
        clipRect(top = h) { this@onDrawWithContent.drawContent() }
        drawIntoCanvas { c ->
            c.saveLayer(Rect(0f, 0f, size.width, h), Paint())
            clipRect(bottom = h) { this@onDrawWithContent.drawContent() }
            for (f in if (a >= 1f) all else fade(from, h, a)) drawRect(f.brush, Offset(0f, f.top), Size(size.width, f.high), blendMode = BlendMode.DstIn)
            c.restore()
        }
    }
}

/**
 * A room with something standing over it and under it (a title that stays, a button at the foot): what scrolls fades away toward
 * both, over [high]. [above], [below]: how much of it is out of the room there, from 0 to 1.
 */
fun Modifier.softEnds(high: Dp, above: () -> Float, below: () -> Float): Modifier = drawWithCache {
    val h = ceil(high.toPx()).coerceAtMost(size.height / 2)
    onDrawWithContent {
        val a = above().coerceIn(0f, 1f)
        val b = below().coerceIn(0f, 1f)
        val top = if (a <= 0.004f || h < 1f) 0f else h
        val foot = if (b <= 0.004f || h < 1f) 0f else h
        if (top == 0f && foot == 0f) { drawContent(); return@onDrawWithContent }
        clipRect(top = top, bottom = size.height - foot) { this@onDrawWithContent.drawContent() }
        fun strip(from: Float, gone: List<Fade>) = drawIntoCanvas { c ->
            c.saveLayer(Rect(0f, from, size.width, from + h), Paint())
            clipRect(top = from, bottom = from + h) { this@onDrawWithContent.drawContent() }
            for (f in gone) drawRect(f.brush, Offset(0f, f.top), Size(size.width, f.high), blendMode = BlendMode.DstIn)
            c.restore()
        }
        if (top > 0f) strip(0f, fade(0f, h, a))
        if (foot > 0f) strip(size.height - h, fade(size.height, size.height - h, b))
    }
}

/** Whole rows of the strip, from [top] on, and what is left of them. */
private class Fade(val top: Float, val high: Float, val brush: Brush)

/**
 * From [from] to [to] (down the page, or up it), eased at both ends, so no line is seen where it begins or ends; before [from]
 * nothing is left ([a] of the way there). In pieces of two colours each, the simplest gradient there is. (One of all the colours looks them up in a table while
 * it is drawn: Android's emulator, which draws in software, reads past the table there, and dies.)
 */
private fun fade(from: Float, to: Float, a: Float): List<Fade> = buildList {
    fun left(t: Float) = Color.Black.copy(alpha = 1f - a + a * (t * t * (3f - 2f * t)))
    val first = round(from)
    if (to > from && first >= 1f) add(Fade(0f, first, SolidColor(left(0f))))
    for (k in 0 until PIECES) {
        val t0 = k.toFloat() / PIECES; val t1 = (k + 1f) / PIECES
        val y0 = from + (to - from) * t0; val y1 = from + (to - from) * t1
        val r0 = round(y0); val r1 = round(y1)
        if (r1 != r0) add(Fade(minOf(r0, r1), abs(r1 - r0), Brush.verticalGradient(listOf(left(t0), left(t1)), startY = y0, endY = y1)))
    }
}
private const val PIECES = 4

/** How far a page has scrolled into its soft edge: all of it after [over] of the way. */
fun ScrollState.into(over: Float): Float = if (over <= 0f) 1f else value / over
/** And how much of it is still below the edge at its foot. */
fun ScrollState.rest(over: Float): Float = if (maxValue == Int.MAX_VALUE) 0f else if (over <= 0f) 1f else (maxValue - value) / over
