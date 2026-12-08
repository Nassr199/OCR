package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.withTransform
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
 * 3.0.31: the app's mark: a screen, and the subtitle burned into it lifted out across its lower edge —
 * a gold strip of Arabic-like writing (the yellow of hard subtitles) — under the line of light of a
 * reader passing over the picture, in the look's own accent. On a tile of the look's dark colours, lit
 * from above like the app's glass. The launcher icon is the same drawing
 * (res/drawable/ic_launcher_foreground.xml).
 */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    val (top, bottom) = Appearance.design.logo()
    val beam = Appearance.design.scheme(true).primary
    Canvas(modifier.size(size)) { drawAppMark(top, bottom, beam) }
}

/** Gold of a burned-in subtitle, light to deep, and its ink. */
private val GoldLight = Color(0xFFFFDA75)
private val GoldDeep = Color(0xFFF2A62E)
private val Ink = Color(0xFF3A2508)

internal fun DrawScope.drawAppMark(top: Color, bottom: Color, beam: Color) {
    val s = size.minDimension
    val u = s / 100f
    val corner = CornerRadius(s * 0.29f)
    // the tile, lit from above
    drawRoundRect(Brush.linearGradient(listOf(top, bottom), Offset.Zero, Offset(s, s)), cornerRadius = corner)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), 0f, s * 0.55f), cornerRadius = corner)
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.05f))),
        cornerRadius = corner, style = Stroke(width = 1.4f * u)
    )

    // the reader's line of light, and its glow falling toward the subtitle
    withTransform({ scale(1f, 0.34f, Offset(50f * u, 46f * u)) }) {
        drawCircle(Brush.radialGradient(listOf(beam.copy(alpha = 0.30f), Color.Transparent), Offset(50f * u, 46f * u), 30f * u), 30f * u, Offset(50f * u, 46f * u))
    }
    drawRoundRect(
        Brush.horizontalGradient(listOf(Color.Transparent, beam, Color.Transparent), 24f * u, 76f * u),
        topLeft = Offset(24f * u, 43.8f * u), size = Size(52f * u, 2.4f * u), cornerRadius = CornerRadius(1.2f * u)
    )

    // the screen, open where the subtitle leaves it
    val screen = Path().apply {
        moveTo(27.5f * u, 70f * u); lineTo(30f * u, 70f * u)
        quadraticTo(18f * u, 70f * u, 18f * u, 58f * u); lineTo(18f * u, 34f * u)
        quadraticTo(18f * u, 22f * u, 30f * u, 22f * u); lineTo(70f * u, 22f * u)
        quadraticTo(82f * u, 22f * u, 82f * u, 34f * u); lineTo(82f * u, 58f * u)
        quadraticTo(82f * u, 70f * u, 70f * u, 70f * u); lineTo(72.5f * u, 70f * u)
    }
    drawPath(screen, Color.White.copy(alpha = 0.94f), style = Stroke(width = 4.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))

    // the subtitle: a gold strip with its shadow, and the writing on it (read from the right)
    drawRoundRect(Color.Black.copy(alpha = 0.30f), Offset(25f * u, 64.2f * u), Size(50f * u, 15f * u), CornerRadius(7.5f * u))
    drawRoundRect(
        Brush.verticalGradient(listOf(GoldLight, GoldDeep), 62.5f * u, 77.5f * u),
        Offset(25f * u, 62.5f * u), Size(50f * u, 15f * u), CornerRadius(7.5f * u)
    )
    val writing = Path().apply {
        moveTo(65.5f * u, 65.6f * u); lineTo(65.5f * u, 71f * u); lineTo(35.5f * u, 71f * u)
        moveTo(52f * u, 71f * u); lineTo(52f * u, 68.2f * u)
    }
    drawPath(writing, Ink, style = Stroke(width = 2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(Ink, 1.35f * u, Offset(59.2f * u, 67.2f * u))
    drawCircle(Ink, 1.35f * u, Offset(55.7f * u, 67.2f * u))
    drawCircle(Ink, 1.35f * u, Offset(43f * u, 74.4f * u))
}
