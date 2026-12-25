package com.abdulrahman.hardsubocr.ui

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * 3.0.55: the blurs of the glass, each drawn once while nothing else goes on, small and under the app's own ground, where
 * nobody sees them.
 *
 * The phone's graphics driver makes a program for every width of blur the first time that width is drawn, and that takes a
 * frame or several; and the bar's lens goes through one width after another on its way from frosted to clear, as the bar's
 * names do when it folds. What the driver made is kept from one start of the app to the next, and thrown away with every
 * update: the first touch on the bar after one stood still for it, step after step. Made here ahead, one at a time, they are
 * there by the first touch.
 */
@Composable
fun WarmEffects() {
    if (Build.VERSION.SDK_INT < 31) return
    val step = remember { mutableIntStateOf(-1) }
    LaunchedEffect(Unit) {
        delay(900)
        for (k in 0 until WIDTHS.size * 2) {
            Quiet.wait()
            step.intValue = k
            withFrameNanos { }
            withFrameNanos { }
            delay(20)
        }
        step.intValue = -1
    }
    Spacer(
        Modifier
            .size(24.dp)
            .graphicsLayer {
                val k = step.intValue
                renderEffect = if (k < 0) null else WIDTHS[k % WIDTHS.size].let { BlurEffect(it, it, if (k < WIDTHS.size) TileMode.Clamp else TileMode.Decal) }
            }
            .drawBehind { if (step.intValue >= 0) drawRect(Color.Gray, size = size / 2f) }
    )
}

/**
 * The widths: Android adds to the one it is told (0.577 of it, and 0.5), and the program is for three times that, in whole
 * points: one in the middle of each of these, 3 to 12; what is wider is drawn smaller and enlarged, by the same programs and
 * one for each way there.
 */
private val WIDTHS: FloatArray = FloatArray(14) { k -> if (k < 10) (k + 3 - 0.5f - 1.5f) / 1.732f else floatArrayOf(8f, 14f, 24f, 40f)[k - 10] }
