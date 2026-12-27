package com.abdulrahman.hardsubocr.ui

import android.os.Build
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 3.0.55: the blurs of the glass, the circle that spreads under a touch, the soft edge of a scrolled page and the frame of what
 * opens over one, each drawn once while nothing else goes on, small and under the app's own ground, where nobody sees them.
 *
 * The phone's graphics driver makes a program for every width of blur the first time that width is drawn (two: along and
 * across), and that takes a frame or several; and a lens of glass goes through one width after another on its way from frosted
 * to clear, as the bar's names do when it folds. What the driver made is kept from one start of the app to the next, and
 * thrown away with every update: the first touches after one stood still for it, step after step. Made here ahead, one at a
 * time, they are there by the first touch.
 */
@Composable
fun WarmEffects() {
    if (Build.VERSION.SDK_INT < 31) return
    val step = remember { mutableIntStateOf(-1) }
    val edge = remember { mutableStateOf(false) }
    val touches = remember { List(3) { MutableInteractionSource() } }
    LaunchedEffect(Unit) {
        Quiet.ahead {
            delay(900)
            // what the first touch and the first scroll need, before the rest
            Quiet.inTurn {
                val p = touches.map { it to PressInteraction.Press(Offset(20f, 20f)) }
                try {
                    edge.value = true
                    for ((s, t) in p) s.emit(t)
                    repeat(6) { withFrameNanos { } }
                } finally { edge.value = false; for ((s, t) in p) s.tryEmit(PressInteraction.Release(t)) }
            }
            try { for (k in 0 until WIDTHS.size * 2) Quiet.inTurn { step.intValue = k; withFrameNanos { }; withFrameNanos { } } } finally { step.intValue = -1 }
        }
    }
    Row {
        Blurred(step)
        // a row of a card, a row with square corners, a round button
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).indication(touches[0], ripple()))
        Box(Modifier.size(56.dp).indication(touches[1], ripple()))
        Box(Modifier.size(56.dp).indication(touches[2], ripple(bounded = false, radius = 20.dp)))
        Edge(edge)
        // and in a picture of its own, as in a page that moves: another program
        Row(Modifier.graphicsLayer { compositingStrategy = if (step.intValue >= 0 || edge.value) CompositingStrategy.Offscreen else CompositingStrategy.Auto }) { Blurred(step); Edge(edge) }
    }
}

@Composable
private fun Edge(on: State<Boolean>) {
    Spacer(Modifier.size(56.dp).softTop(24.dp, 4.dp) { if (on.value) 1f else 0f }.drawBehind { if (on.value) drawRect(Color.Gray) })
    // the page under the phone's clock
    Spacer(Modifier.size(56.dp).goesUnder({ 40.dp.toPx() }, { 26.dp.toPx() }, 0.5f) { if (on.value) 1f else 0f }.drawBehind { if (on.value) drawRect(Color.Gray) })
    // the frame of what opens over the page
    if (Build.VERSION.SDK_INT >= 33) {
        val parts = rememberGlassParts(needsSoft = false, needsWide = false)
        Spacer(Modifier.size(56.dp).drawBehind { if (on.value) drawFrame(parts, center, Size(size.width / 2, size.height / 2), 16.dp.toPx(), GlassFrame.Dark, FRAMED, Color.Black, 1f) })
    }
}

private val FRAMED = popupGlass(dark = true, pane = Color.Black, radiusUnits = 32f, frostBlurUnits = 0f)

/** Large enough for a middle no edge comes into: the edges and the middle are drawn by programs of their own. */
@Composable
private fun Blurred(step: IntState) = Spacer(
    Modifier
        .size(56.dp)
        .graphicsLayer {
            val k = step.intValue
            renderEffect = if (k < 0) null else WIDTHS[k % WIDTHS.size].let { BlurEffect(it, it, if (k < WIDTHS.size) TileMode.Clamp else TileMode.Decal) }
        }
        .drawBehind { if (step.intValue >= 0) drawRect(Color.Gray) }
)

/**
 * The widths: Android adds to the one it is told (0.577 of it, and 0.5), and the program is for three times that, in whole
 * points: one in the middle of each of these, 3 to 12; what is wider is drawn smaller and enlarged, by the same programs and
 * one for each way there.
 */
private val WIDTHS: FloatArray = FloatArray(14) { k -> if (k < 10) (k + 3 - 0.5f - 1.5f) / 1.732f else floatArrayOf(8f, 14f, 24f, 40f)[k - 10] }
