package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.abdulrahman.hardsubocr.ui.theme.Appearance

/**
 * 3.0.32: the app's mark (the one Abdulrahman chose of three): two lines of a subtitle, words read from
 * the right — the first white, the second in the gold of hard subtitles — and over their start a drop
 * of glass, the app's own lens, that makes what is under it larger, with the faint coloured fringe a
 * real lens gives. On a tile of the look's dark colours lit from above in its accent. The launcher icon
 * is the same drawing (res/drawable/ic_launcher_*.xml).
 */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    val (top, bottom) = Appearance.design.logo()
    val glow = Appearance.design.scheme(true).primary
    Canvas(modifier.size(size)) { drawAppMark(top, bottom, glow) }
}

private val GoldLight = Color(0xFFFFE08A)
private val GoldDeep = Color(0xFFF3AE3A)

/** The words of the two lines: (x, width) in a 100-unit square, read from the right. */
private val LineOne = listOf(18f to 13f, 34f to 22f, 59f to 23f)
private val LineTwo = listOf(31f to 19f, 53f to 29f)
private const val Y1 = 42.5f
private const val Y2 = 52.5f
private const val H = 5.2f
private const val LX = 63f
private const val LY = 47f
private const val LR = 17f

private fun DrawScope.words(y: Float, segs: List<Pair<Float, Float>>, u: Float, brush: Brush?, color: Color = Color.White) {
    for ((x, w) in segs) {
        if (brush != null) drawRoundRect(brush, Offset(x * u, y * u), Size(w * u, H * u), CornerRadius(H / 2 * u))
        else drawRoundRect(color, Offset(x * u, y * u), Size(w * u, H * u), CornerRadius(H / 2 * u))
    }
}

internal fun DrawScope.drawAppMark(top: Color, bottom: Color, glow: Color) {
    val s = size.minDimension
    val u = s / 100f
    val corner = CornerRadius(23f * u)
    val tile = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, s, s, corner)) }
    clipPath(tile) {
        // the tile, and the light of the accent from above
        drawRect(Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(s * 0.35f, s)))
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.42f), Color.Transparent), Offset(55f * u, 0f), 80f * u), 80f * u, Offset(55f * u, 0f))

        val gold = Brush.verticalGradient(listOf(GoldLight, GoldDeep), Y2 * u, (Y2 + H) * u)
        words(Y1, LineOne, u, null)
        words(Y2, LineTwo, u, gold)

        // the lens's shadow on the tile
        withTransform({ scale(1f, 0.2f, Offset((LX + 2f) * u, (LY + LR + 3.5f) * u)) }) {
            drawCircle(
                Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), Offset((LX + 2f) * u, (LY + LR + 3.5f) * u), 15f * u),
                15f * u, Offset((LX + 2f) * u, (LY + LR + 3.5f) * u)
            )
        }

        // inside the lens: the words larger, a coloured fringe on either side
        val c = Offset(LX * u, LY * u)
        val lens = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, LR * u)) }
        clipPath(lens) {
            drawCircle(Color(0xFF0A1120).copy(alpha = 0.35f), LR * u, c)
            withTransform({ scale(1.32f, 1.32f, c) }) {
                withTransform({ translate(-0.7f * u, 0f) }) {
                    words(Y1, LineOne, u, null, Color(0xFFFF5C7C).copy(alpha = 0.55f))
                    words(Y2, LineTwo, u, null, Color(0xFFFF5C7C).copy(alpha = 0.55f))
                }
                withTransform({ translate(0.7f * u, 0f) }) {
                    words(Y1, LineOne, u, null, Color(0xFF53C8FF).copy(alpha = 0.55f))
                    words(Y2, LineTwo, u, null, Color(0xFF53C8FF).copy(alpha = 0.55f))
                }
                words(Y1, LineOne, u, null)
                words(Y2, LineTwo, u, gold)
            }
            // the glass itself, a dark edge low on its far side, and its light high on the near side
            drawCircle(
                Brush.radialGradient(
                    0f to Color.White.copy(alpha = 0.20f), 0.6f to Color(0xFFA9C2FF).copy(alpha = 0.07f), 1f to Color(0xFFA9C2FF).copy(alpha = 0.16f),
                    center = Offset((LX - 0.4f * LR) * u, (LY - 0.5f * LR) * u), radius = 1.9f * LR * u
                ),
                LR * u, c
            )
            drawCircle(Color.Black.copy(alpha = 0.22f), LR * u, c + Offset(1f * u, 1.2f * u), style = Stroke(3f * u))
            drawArc(
                Color.White.copy(alpha = 0.85f), 180f + 12f, 75f, false,
                Offset((LX - LR + 3.4f) * u, (LY - LR + 3.4f) * u), Size((LR - 3.4f) * 2f * u, (LR - 3.4f) * 2f * u),
                style = Stroke(2.2f * u, cap = StrokeCap.Round)
            )
        }
        // its rim, bright where the light falls
        drawCircle(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.95f), 0.45f to Color.White.copy(alpha = 0.12f), 1f to Color(0xFFBFD3FF).copy(alpha = 0.6f),
                start = Offset((LX - LR) * u, (LY - LR) * u), end = Offset((LX + LR) * u, (LY + LR) * u)
            ),
            (LR - 0.5f) * u, c, style = Stroke(1.2f * u)
        )
        // the tile's own rim
        drawRoundRect(Color.White.copy(alpha = 0.13f), Offset(0.6f * u, 0.6f * u), Size(98.8f * u, 98.8f * u), CornerRadius(22.4f * u), style = Stroke(1.2f * u))
    }
}
