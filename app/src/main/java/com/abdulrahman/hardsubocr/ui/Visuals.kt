package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import kotlinx.coroutines.delay
import kotlin.math.max

// ============================================================================ icons

/** The app's own icons (Material shapes, 24 × 24), so the tabs read as one set. */
object AppIcons {
    private fun icon(name: String, vararg paths: String): ImageVector = iconOf(name, false, *paths)

    /** [mirror]: turned round in a right-to-left layout (undo and redo point the way time runs in the text). */
    private fun iconOf(name: String, mirror: Boolean, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
        for (d in paths) b.addPath(addPathNodes(d), fill = SolidColor(Color.Black))
        return b.build()
    }

    /** Subtitles: a screen with two lines of text — the extraction tab. */
    val Subtitles: ImageVector = icon(
        "subtitles",
        "M20,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM4,12h4v2H4v-2zM14,18H4v-2h10v2zM20,18h-4v-2h4v2zM20,14H10v-2h10v2z"
    )

    /** A dial: the processing tab. */
    val Activity: ImageVector = icon(
        "activity",
        "M16.24,7.76C15.07,6.59 13.54,6 12,6v6l-4.24,4.24c2.34,2.34 6.14,2.34 8.49,0 2.34,-2.34 2.34,-6.14 -0.01,-8.48zM12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8z"
    )

    /** Sliders: the settings tab. */
    val Tune: ImageVector = icon(
        "tune",
        "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z"
    )

    val Play: ImageVector = icon("play", "M8,5v14l11,-7z")

    /** Stop: a square with soft corners. */
    val Stop: ImageVector = icon("stop", "M8,6h8c1.1,0 2,0.9 2,2v8c0,1.1 -0.9,2 -2,2H8c-1.1,0 -2,-0.9 -2,-2V8c0,-1.1 0.9,-2 2,-2z")

    // 3.0.26: the editor (Material Symbols shapes)

    /** A pen over lines of text: the editor tab. */
    val EditNote: ImageVector = icon(
        "editNote",
        "M3,10h11v2H3V10zM3,8h11V6H3V8zM3,16h7v-2H3V16zM18.01,12.87l0.71,-0.71c0.39,-0.39 1.02,-0.39 1.41,0l0.71,0.71c0.39,0.39 0.39,1.02 0,1.41l-0.71,0.71L18.01,12.87zM17.3,13.58l-5.3,5.3V21h2.12l5.3,-5.3L17.3,13.58z"
    )

    val Undo: ImageVector = iconOf(
        "undo", true,
        "M12.5,8c-2.65,0 -5.05,0.99 -6.9,2.6L2,7v9h9l-3.62,-3.62c1.39,-1.16 3.16,-1.88 5.12,-1.88 3.54,0 6.55,2.31 7.6,5.5l2.37,-0.78C21.08,11.03 17.15,8 12.5,8z"
    )

    val Redo: ImageVector = iconOf(
        "redo", true,
        "M18.4,10.6C16.55,8.99 14.15,8 11.5,8c-4.65,0 -8.58,3.03 -9.96,7.22L3.9,16c1.05,-3.19 4.05,-5.5 7.6,-5.5 1.95,0 3.73,0.72 5.12,1.88L13,16h9V7l-3.6,3.6z"
    )

    /** A floppy disk: save. */
    val Save: ImageVector = icon(
        "save",
        "M17,3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V7l-4,-4zM12,19c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3zM15,9H5V5h10v4z"
    )

    /** Two lines becoming one: merge with the next cue. */
    val Merge: ImageVector = icon(
        "merge",
        "M17,20.41L18.41,19 15,15.59 13.59,17 17,20.41zM7.5,8H11v5.59L5.59,19 7,20.41l6,-6V8h3.5L12,3.5 7.5,8z"
    )

    /** One line becoming two: split the cue. */
    val Split: ImageVector = icon(
        "split",
        "M14,4l2.29,2.29 -2.88,2.88 1.42,1.42 2.88,-2.88L20,10V4h-6zM10,4H4v6l2.29,-2.29 4.71,4.7V20h2v-8.41l-5.29,-5.3L10,4z"
    )

    /** A line with a plus: insert a cue after this one. */
    val Insert: ImageVector = icon(
        "insert",
        "M14,10H3v2h11V10zM14,6H3v2h11V6zM18,14v-4h-2v4h-4v2h4v4h2v-4h4v-2H18zM3,16h7v-2H3V16z"
    )

    /** Arrows both ways: the direction of a right-to-left line. */
    val Direction: ImageVector = icon(
        "direction",
        "M6.99,11L3,15l3.99,4v-3H14v-2H6.99v-3zM21,9l-3.99,-4v3H10v2h7.01v3L21,9z"
    )

    /** A picture: the subtitle images. */
    val Image: ImageVector = icon(
        "image",
        "M21,19V5c0,-1.1 -0.9,-2 -2,-2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2zM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5z"
    )

    /** A file with a fold: open a subtitle file. */
    val FileOpen: ImageVector = icon(
        "fileOpen",
        "M15,22H6c-1.1,0 -2,-0.9 -2,-2V4c0,-1.1 0.9,-2 2,-2h8l6,6v6h-2V9h-5V4H6v16h9V22zM19,21.66v-2.24l2.95,2.95 1.41,-1.41L20.41,18h2.24v-2H17v5.66H19z"
    )

    /** A clock with an arrow: match the times to the picture. */
    val Sync: ImageVector = icon(
        "sync",
        "M12,4V1L8,5l4,4V6c3.31,0 6,2.69 6,6 0,1.01 -0.25,1.97 -0.7,2.8l1.46,1.46C19.54,15.03 20,13.57 20,12c0,-4.42 -3.58,-8 -8,-8zM12,18c-3.31,0 -6,-2.69 -6,-6 0,-1.01 0.25,-1.97 0.7,-2.8L5.24,7.74C4.46,8.97 4,10.43 4,12c0,4.42 3.58,8 8,8v3l4,-4 -4,-4v3z"
    )
}

// ============================================================================ entrance

/**
 * Entrance of a card or a row: it rises 24 dp, fades in and settles from 97 % on a soft spring, one
 * after another in reading order ([index] × 45 ms, the first eight). Runs when the element first
 * appears — a tab or a page opening — and again when [key] changes.
 */
@Composable
fun Modifier.reveal(index: Int, key: Any? = Unit): Modifier {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(45L * index.coerceIn(0, 8))
        a.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 240f))
    }
    val rise = with(LocalDensity.current) { 24.dp.toPx() }
    return this.graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * rise
        val s = 0.97f + 0.03f * v
        scaleX = s; scaleY = s
    }
}

// ============================================================================ background

/**
 * The surface under every tab: the theme's background with two soft glows (teal from the top
 * corner, amber low on the other side). Static — nothing redraws while a long job runs — and it is
 * what the frosted bar shows when nothing scrolls under it.
 */
@Composable
fun AppBackground(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val teal = scheme.primary.copy(alpha = if (dark) 0.16f else 0.12f)
    val amber = scheme.secondary.copy(alpha = if (dark) 0.07f else 0.08f)
    Box(
        modifier
            .fillMaxSize()
            .background(scheme.background)
            .drawBehind {
                val r = max(size.width, size.height)
                drawCircle(Brush.radialGradient(listOf(teal, Color.Transparent), Offset(size.width * 0.85f, 0f), r * 0.65f), r * 0.65f, Offset(size.width * 0.85f, 0f))
                drawCircle(Brush.radialGradient(listOf(amber, Color.Transparent), Offset(size.width * 0.1f, size.height * 0.92f), r * 0.55f), r * 0.55f, Offset(size.width * 0.1f, size.height * 0.92f))
            }
    )
}
