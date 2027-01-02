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

    /** 3.0.63: one neck and three heads. */
    val Hydra: ImageVector = ImageVector.Builder("hydra", 24.dp, 24.dp, 24f, 24f).apply {
        for (d in arrayOf("M12,21.2V7", "M12,17.4C12,13.2 5,14.6 5,9", "M12,17.4C12,13.2 19,14.6 19,9")) addPath(addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
        for ((x, y) in listOf(5f to 6.7f, 12f to 4.7f, 19f to 6.7f)) addPath(addPathNodes("M${x - 2.5f},${y}a2.5,2.5 0,1 0,5 0a2.5,2.5 0,1 0,-5 0z"), fill = SolidColor(Color.Black))
    }.build()

    // 3.0.59: styles and tags (Material shapes)

    val Styles: ImageVector = icon("styles", "M2.53,19.65l1.34,0.56v-9.03l-2.43,5.86c-0.41,1.02 0.08,2.19 1.09,2.61zM22.03,15.95L17.07,3.98c-0.31,-0.75 -1.04,-1.21 -1.81,-1.23 -0.26,0 -0.53,0.04 -0.79,0.15L7.1,5.95c-0.75,0.31 -1.21,1.03 -1.23,1.8 -0.01,0.27 0.04,0.54 0.15,0.8l4.96,11.97c0.31,0.76 1.05,1.22 1.83,1.23 0.26,0 0.52,-0.05 0.77,-0.15l7.36,-3.05c1.02,-0.42 1.51,-1.59 1.09,-2.6zM7.88,8.75c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1 1,0.45 1,1 -0.45,1 -1,1zM5.88,19.75c0,1.1 0.9,2 2,2h1.45l-3.45,-8.34v6.34z")
    val Tags: ImageVector = icon("tags", "M21.41,11.58l-9,-9C12.05,2.22 11.55,2 11,2L4,2c-1.1,0 -2,0.9 -2,2v7c0,0.55 0.22,1.05 0.59,1.42l9,9c0.36,0.36 0.86,0.58 1.41,0.58 0.55,0 1.05,-0.22 1.41,-0.59l7,-7c0.37,-0.36 0.59,-0.86 0.59,-1.41 0,-0.55 -0.23,-1.06 -0.59,-1.42zM5.5,7C4.67,7 4,6.33 4,5.5S4.67,4 5.5,4 7,4.67 7,5.5 6.33,7 5.5,7z")
    val Bold: ImageVector = icon("bold", "M15.6,10.79c0.97,-0.67 1.65,-1.77 1.65,-2.79 0,-2.26 -1.75,-4 -4,-4L7,4v14h7.04c2.09,0 3.71,-1.7 3.71,-3.79 0,-1.52 -0.86,-2.82 -2.15,-3.42zM10,6.5h3c0.83,0 1.5,0.67 1.5,1.5s-0.67,1.5 -1.5,1.5h-3v-3zM13.5,15.5L10,15.5v-3h3.5c0.83,0 1.5,0.67 1.5,1.5s-0.67,1.5 -1.5,1.5z")
    val Italic: ImageVector = icon("italic", "M10,4v3h2.21l-3.42,8L6,15v3h8v-3h-2.21l3.42,-8L18,7L18,4z")
    val Underline: ImageVector = icon("underline", "M12,17c3.31,0 6,-2.69 6,-6L18,3h-2.5v8c0,1.93 -1.57,3.5 -3.5,3.5S8.5,12.93 8.5,11L8.5,3L6,3v8c0,3.31 2.69,6 6,6zM5,19v2h14v-2L5,19z")
    val Strikeout: ImageVector = icon("strikeout", "M10,19h4v-3h-4v3zM5,4v3h5v3h4L14,7h5L19,4L5,4zM3,14h18v-2L3,12v2z")
    val Font: ImageVector = icon("font", "M2.5,4v3h5v12h3L10.5,7h5L15.5,4h-13zM21.5,9h-9v3h3v7h3v-7h3L21.5,9z")
    val Place: ImageVector = icon("place", "M10,9h4L14,6h3l-5,-5 -5,5h3v3zM9,10L6,10L6,7l-5,5 5,5v-3h3v-4zM23,12l-5,-5v3h-3v4h3v3l5,-5zM14,15h-4v3L7,18l5,5 5,-5h-3v-3z")
    val Turn: ImageVector = icon("turn", "M7.11,8.53L5.7,7.11C4.8,8.27 4.24,9.61 4.07,11h2.02c0.14,-0.87 0.49,-1.72 1.02,-2.47zM6.09,13L4.07,13c0.17,1.39 0.72,2.73 1.62,3.89l1.41,-1.42c-0.52,-0.75 -0.87,-1.59 -1.01,-2.47zM7.1,18.32c1.16,0.9 2.51,1.44 3.9,1.61L11,17.9c-0.87,-0.15 -1.71,-0.49 -2.46,-1.03L7.1,18.32zM13,4.07L13,1L8.45,5.55 13,10L13,6.09c2.84,0.48 5,2.94 5,5.91s-2.16,5.43 -5,5.91v2.02c3.95,-0.49 7,-3.85 7,-7.93s-3.05,-7.44 -7,-7.93z")
    /** A line that comes, stays and goes. */
    val Fade: ImageVector = icon("fade", "M1.5,18.5L7.2,5.5h9.6l5.7,13h-2.4L15.4,7.6H8.6L3.9,18.5z")
    val Clip: ImageVector = icon("clip", "M17,15h2L19,7c0,-1.1 -0.9,-2 -2,-2L9,5v2h8v8zM7,17L7,1L5,1v4L1,5v2h4v10c0,1.1 0.9,2 2,2h10v4h2v-4h4v-2L7,17z")
    val Change: ImageVector = icon("change", "M23,8c0,1.1 -0.9,2 -2,2 -0.18,0 -0.35,-0.02 -0.51,-0.07l-3.56,3.55c0.05,0.16 0.07,0.34 0.07,0.52 0,1.1 -0.9,2 -2,2s-2,-0.9 -2,-2c0,-0.18 0.02,-0.36 0.07,-0.52l-2.55,-2.55c-0.16,0.05 -0.34,0.07 -0.52,0.07s-0.36,-0.02 -0.52,-0.07l-4.55,4.56c0.05,0.16 0.07,0.33 0.07,0.51 0,1.1 -0.9,2 -2,2s-2,-0.9 -2,-2 0.9,-2 2,-2c0.18,0 0.35,0.02 0.51,0.07l4.56,-4.55C8.02,9.36 8,9.18 8,9c0,-1.1 0.9,-2 2,-2s2,0.9 2,2c0,0.18 -0.02,0.36 -0.07,0.52l2.55,2.55c0.16,-0.05 0.34,-0.07 0.52,-0.07s0.36,0.02 0.52,0.07l3.55,-3.56C19.02,8.35 19,8.18 19,8c0,-1.1 0.9,-2 2,-2s2,0.9 2,2z")
    val Mic: ImageVector = icon("mic", "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z")
    val Tap: ImageVector = icon("tap", "M9,11.24V7.5C9,6.12 10.12,5 11.5,5S14,6.12 14,7.5v3.74c1.21,-0.81 2,-2.18 2,-3.74C16,5.01 13.99,3 11.5,3S7,5.01 7,7.5C7,9.06 7.79,10.43 9,11.24zM18.84,15.87l-4.54,-2.26c-0.17,-0.07 -0.35,-0.11 -0.54,-0.11H13v-6C13,6.67 12.33,6 11.5,6S10,6.67 10,7.5v10.74l-3.43,-0.72c-0.08,-0.01 -0.15,-0.03 -0.24,-0.03 -0.31,0 -0.59,0.13 -0.79,0.33l-0.79,0.8 4.94,4.94c0.27,0.27 0.65,0.44 1.06,0.44h6.79c0.75,0 1.33,-0.55 1.44,-1.28l0.75,-5.27c0.01,-0.07 0.02,-0.14 0.02,-0.2 0,-0.62 -0.38,-1.16 -0.91,-1.38z")
    val Braces: ImageVector = icon("braces", "M4,7v2c0,0.55 -0.45,1 -1,1L2,10v4h1c0.55,0 1,0.45 1,1v2c0,1.65 1.35,3 3,3h3v-2L7,18c-0.55,0 -1,-0.45 -1,-1v-2c0,-1.3 -0.84,-2.42 -2,-2.83v-0.34C5.16,11.42 6,10.3 6,9L6,7c0,-0.55 0.45,-1 1,-1h3L10,4L7,4C5.35,4 4,5.35 4,7z", "M21,10c-0.55,0 -1,-0.45 -1,-1L20,7c0,-1.65 -1.35,-3 -3,-3h-3v2h3c0.55,0 1,0.45 1,1v2c0,1.3 0.84,2.42 2,2.83v0.34c-1.16,0.41 -2,1.52 -2,2.83v2c0,0.55 -0.45,1 -1,1h-3v2h3c1.65,0 3,-1.35 3,-3v-2c0,-0.55 0.45,-1 1,-1h1v-4L21,10z")
    val NoTags: ImageVector = icon("noTags", "M3.27,5L2,6.27l6.97,6.97L6.5,19h3l1.57,-3.66L16.73,21 18,19.73 3.55,5.27 3.27,5zM6,5v0.18L8.82,8h2.4l-0.72,1.68 2.1,2.1L14.21,8L20,8L20,5L6,5z")
    /** A plate and the one behind it: the border and the shadow. */
    val Edges: ImageVector = icon("edges", "M3,5L1,5v16c0,1.1 0.9,2 2,2h16v-2L3,21L3,5zM21,1L7,1c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2L23,3c0,-1.1 -0.9,-2 -2,-2zM21,17L7,17L7,3h14v14z")
    val Dropper: ImageVector = icon("dropper", "M20.71,5.63l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-3.12,3.12 -1.93,-1.91 -1.41,1.41 1.42,1.42L3,16.25V21h4.75l8.92,-8.92 1.42,1.42 1.41,-1.41 -1.92,-1.92 3.12,-3.12c0.4,-0.4 0.4,-1.03 0.01,-1.42zM6.92,19L5,17.08l8.06,-8.06 1.92,1.92L6.92,19z")
    val Sort: ImageVector = icon("sort", "M3,18h6v-2L3,16v2zM3,6v2h18L21,6L3,6zM3,13h12v-2L3,11v2z")
    val ToTop: ImageVector = icon("toTop", "M8,11h3v10h2L13,11h3l-4,-4 -4,4zM4,3v2h16L20,3L4,3z")
    val ToEnd: ImageVector = icon("toEnd", "M16,13h-3L13,3h-2v10L8,13l4,4 4,-4zM4,19v2h16v-2L4,19z")
    val Layers: ImageVector = icon("layers", "M11.99,18.54l-7.37,-5.73L3,14.07l9,7 9,-7 -1.63,-1.27 -7.38,5.74zM12,16l7.36,-5.73L21,9l-9,-7 -9,7 1.63,1.27L12,16z")
    val Reset: ImageVector = icon("reset", "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z")
    val Plus: ImageVector = icon("plus", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val Saved: ImageVector = icon("saved", "M17,3H7c-1.1,0 -1.99,0.9 -1.99,2L5,21l7,-3 7,3V5c0,-1.1 -0.9,-2 -2,-2z")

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

    private const val FIVE = "l0.25,-2.17h2.39v0.71h-1.7l-0.11,0.92c0.03,-0.02 0.07,-0.03 0.11,-0.05s0.09,-0.04 0.15,-0.05 0.12,-0.03 0.18,-0.04 0.13,-0.02 0.2,-0.02c0.21,0 0.39,0.03 0.55,0.1s0.3,0.16 0.41,0.28 0.2,0.27 0.25,0.45 0.09,0.38 0.09,0.6c0,0.19 -0.03,0.37 -0.09,0.54s-0.15,0.32 -0.27,0.45 -0.27,0.24 -0.45,0.31 -0.39,0.12 -0.64,0.12c-0.18,0 -0.36,-0.03 -0.53,-0.08s-0.32,-0.14 -0.46,-0.24 -0.24,-0.24 -0.32,-0.39 -0.13,-0.33 -0.13,-0.53h0.84c0.02,0.18 0.08,0.32 0.19,0.41s0.25,0.15 0.42,0.15c0.11,0 0.2,-0.02 0.27,-0.06s0.14,-0.1 0.18,-0.17 0.08,-0.15 0.11,-0.25 0.03,-0.2 0.03,-0.31 -0.01,-0.21 -0.04,-0.31 -0.07,-0.17 -0.13,-0.24 -0.13,-0.12 -0.21,-0.15 -0.19,-0.05 -0.3,-0.05c-0.08,0 -0.15,0.01 -0.2,0.02s-0.11,0.03 -0.15,0.05 -0.08,0.05 -0.12,0.07 -0.07,0.06 -0.1,0.09l-0.67,-0.16z"

    /** Five seconds back, and on (Material «replay_5», «forward_5»). */
    val Back5: ImageVector = icon("back5", "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z", "M10.69,13.9$FIVE")
    val On5: ImageVector = icon("on5", "M18,13c0,3.31 -2.69,6 -6,6s-6,-2.69 -6,-6s2.69,-6 6,-6v4l5,-5 -5,-5v4c-4.42,0 -8,3.58 -8,8 0,4.42 3.58,8 8,8s8,-3.58 8,-8h-2z", "M10.69,13.9$FIVE")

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
    /** One line made two of a like length; and two made one. */
    val TwoLines: ImageVector = icon("two_lines", "M4,7.5h16v2H4zM4,14.5h16v2H4z")
    val OneLine: ImageVector = icon("one_line", "M3,11h18v2H3zM11,3h2v3h2.5L12,9.5 8.5,6H11zM13,21h-2v-3H8.5L12,14.5 15.5,18H13z")
    val Insert: ImageVector = icon(
        "insert",
        "M14,10H3v2h11V10zM14,6H3v2h11V6zM18,14v-4h-2v4h-4v2h4v4h2v-4h4v-2H18zM3,16h7v-2H3V16z"
    )

    /** A magnifier in turning arrows (Material «find_replace»): several replaces at once. */
    val FindReplace: ImageVector = icon(
        "find_replace",
        "M11,6c1.38,0 2.63,0.56 3.54,1.46L12,10h6V4l-2.05,2.05C14.68,4.78 12.93,4 11,4c-3.53,0 -6.43,2.61 -6.92,6H6.1c0.46,-2.28 2.48,-4 4.9,-4zM16.64,15.14c0.66,-0.9 1.12,-1.97 1.28,-3.14H15.9c-0.46,2.28 -2.48,4 -4.9,4 -1.38,0 -2.63,-0.56 -3.54,-1.46L10,12H4v6l2.05,-2.05C7.32,17.22 9.07,18 11,18c1.55,0 2.98,-0.51 4.14,-1.36L20,21.49 21.49,20l-4.85,-4.86z"
    )

    /** Ticked lines (Material «checklist»): pick lines by hand. */
    val SelectLines: ImageVector = icon(
        "select_lines",
        "M22,7h-9v2h9V7zM22,15h-9v2h9V15zM5.54,11L2,7.46l1.41,-1.41l2.12,2.12l4.24,-4.24l1.41,1.41L5.54,11zM5.54,19L2,15.46l1.41,-1.41l2.12,2.12l4.24,-4.24l1.41,1.41L5.54,19z"
    )

    /** A dashed frame round a square (Material «select_all»): every line. */
    val SelectAll: ImageVector = icon(
        "select_all",
        "M3,5h2L5,3c-1.1,0 -2,0.9 -2,2zM3,13h2v-2L3,11v2zM7,21h2v-2L7,19v2zM3,9h2L5,7L3,7v2zM13,3h-2v2h2L13,3zM19,3v2h2c0,-1.1 -0.9,-2 -2,-2zM5,21v-2L3,19c0,1.1 0.9,2 2,2zM3,17h2v-2L3,15v2zM9,3L7,3v2h2L9,3zM11,21h2v-2h-2v2zM19,13h2v-2h-2v2zM19,21c1.1,0 2,-0.9 2,-2h-2v2zM19,9h2L21,7h-2v2zM19,17h2v-2h-2v2zM15,21h2v-2h-2v2zM15,5h2L17,3h-2v2zM7,17h10L17,7L7,7v10zM9,9h6v6L9,15L9,9z"
    )

    /** A clock with an arrow round it (Material «history»): the searches made before. */
    val History: ImageVector = icon(
        "history",
        "M13,3c-4.97,0 -9,4.03 -9,9L1,12l3.89,3.89 0.07,0.14L9,12L6,12c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08L13.5,8L12,8z"
    )

    /** A letter in a box (Material «font_download»): the file's encoding. */
    val Encoding: ImageVector = icon(
        "encoding",
        "M9.93,13.5h4.14L12,7.98zM20,2H4c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM15.95,18.5l-1.14,-3H9.17l-1.12,3H5.96l5.11,-13h1.86l5.11,13h-2.09z"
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

    /** Bars of sound (Material «graphic_eq»): what is said in the film. */
    val Sound: ImageVector = icon("sound", "M7,18h2V6H7v12zM11,22h2V2h-2v20zM3,14h2v-4H3v4zM15,18h2V6h-2v12zM19,10v4h2v-4h-2z")

    /** A clip with a line of text in it: the subtitle inside a film's file. */
    val FilmSubtitle: ImageVector = icon(
        "film_subtitle",
        "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4C2.9,4 2,4.9 2,6v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4H18zM11,17H6v-2h5V17zM18,17h-5v-2h5V17zM18,13H6v-2h12V13z"
    )

    /** A clock with an arrow: match the times to the picture. */
    val Sync: ImageVector = icon(
        "sync",
        "M12,4V1L8,5l4,4V6c3.31,0 6,2.69 6,6 0,1.01 -0.25,1.97 -0.7,2.8l1.46,1.46C19.54,15.03 20,13.57 20,12c0,-4.42 -3.58,-8 -8,-8zM12,18c-3.31,0 -6,-2.69 -6,-6 0,-1.01 0.25,-1.97 0.7,-2.8L5.24,7.74C4.46,8.97 4,10.43 4,12c0,4.42 3.58,8 8,8v3l4,-4 -4,-4v3z"
    )

    // 3.0.27: the extraction tab's own marks, in place of emoji

    /** A page in a scanner's corners: the reading engine. */
    val Scan: ImageVector = icon(
        "scan",
        "M7,3H4v3H2V1h5V3zM22,6V1h-5v2h3v3H22zM7,21H4v-3H2v5h5V21zM20,18v3h-3v2h5v-5H20zM17,6H7v12h10V6zM19,18c0,1.1 -0.9,2 -2,2H7c-1.1,0 -2,-0.9 -2,-2V6c0,-1.1 0.9,-2 2,-2h10c1.1,0 2,0.9 2,2V18zM15,8H9v2h6V8zM15,11H9v2h6V11zM15,14H9v2h6V14z"
    )

    /** A folder: a folder of pictures. */
    val Folder: ImageVector = icon(
        "folder",
        "M10,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z"
    )

    /** A folder in front of another: many folders (whole episodes). */
    val Folders: ImageVector = icon(
        "folders",
        "M3,4h4.5l2,2H17v1.5H9c-1.1,0 -2,0.9 -2,2V17H4c-0.55,0 -1,-0.45 -1,-1V4z",
        "M10,9h3.5l2,2H21c0.55,0 1,0.45 1,1v7c0,0.55 -0.45,1 -1,1H10c-0.55,0 -1,-0.45 -1,-1v-9c0,-0.55 0.45,-1 1,-1z"
    )

    /** A clapperboard: a video. */
    val Movie: ImageVector = icon(
        "movie",
        "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z"
    )

    /** A tray with an arrow into it: where the subtitles are saved. */
    val SaveTo: ImageVector = icon(
        "saveTo",
        "M19,12v7H5v-7H3v7c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2zM13,12.67l2.59,-2.58L17,11.5l-5,5 -5,-5 1.41,-1.41L11,12.67V3h2z"
    )

    /** A picture under a magnifier: Google Lens (a generic mark, not Google's logo). */
    val ImageSearch: ImageVector = icon(
        "imageSearch",
        "M18,13v7H4V6h5.02c0.05,-0.71 0.22,-1.38 0.48,-2H4c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2v-5l-2,-2zM16.5,18h-11l2.75,-3.53 1.96,2.36 2.75,-3.54zM19.3,8.89c0.44,-0.7 0.7,-1.51 0.7,-2.39C20,4.01 17.99,2 15.5,2S11,4.01 11,6.5s2.01,4.5 4.49,4.5c0.88,0 1.7,-0.26 2.39,-0.7L21,13.42 22.42,12 19.3,8.89zM15.5,9C14.12,9 13,7.88 13,6.5S14.12,4 15.5,4 18,5.12 18,6.5 16.88,9 15.5,9z"
    )

    /** An eye: Google Vision. */
    val Eye: ImageVector = icon(
        "eye",
        "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z"
    )

    /** Sparkles: Gemini. */
    val Sparkle: ImageVector = icon(
        "sparkle",
        "M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9zM11.5,9.5L9,4 6.5,9.5 1,12l5.5,2.5L9,20l2.5,-5.5L17,12l-5.5,-2.5zM19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z"
    )

    /**
     * 3.0.29: the reading engines as the app's own marks, in two tones (the softer part at 45 %), drawn
     * for this app — no company's logo: reading text in a frame (Lens), an eye on a cloud (Cloud Vision),
     * sparkles (a model that writes: Gemini).
     */
    private fun duo(name: String, solid: List<String>, soft: List<String>, evenOdd: Boolean = false): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        val type = if (evenOdd) androidx.compose.ui.graphics.PathFillType.EvenOdd else androidx.compose.ui.graphics.PathFillType.NonZero
        for (d in soft) b.addPath(addPathNodes(d), fill = SolidColor(Color.Black), fillAlpha = 0.45f, pathFillType = type)
        for (d in solid) b.addPath(addPathNodes(d), fill = SolidColor(Color.Black), pathFillType = type)
        return b.build()
    }

    val EngineLens: ImageVector = duo(
        "engineLens",
        solid = listOf(
            "M3,8V5c0,-1.1 0.9,-2 2,-2h3v2H5v3H3z", "M16,3h3c1.1,0 2,0.9 2,2v3h-2V5h-3V3z",
            "M3,16h2v3h3v2H5c-1.1,0 -2,-0.9 -2,-2v-3z", "M19,16h2v3c0,1.1 -0.9,2 -2,2h-3v-2h3v-3z",
            "M8,9.25h8c0.55,0 1,0.45 1,1s-0.45,1 -1,1H8c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1z"
        ),
        soft = listOf("M8,12.75h5c0.55,0 1,0.45 1,1s-0.45,1 -1,1H8c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1z")
    )

    val EngineVision: ImageVector = duo(
        "engineVision",
        solid = listOf(
            "M6.6,14.2C7.9,12.1 9.8,11 12,11s4.1,1.1 5.4,3.2C16.1,16.3 14.2,17.4 12,17.4s-4.1,-1.1 -5.4,-3.2zM10.3,14.2a1.7,1.7 0 1,0 3.4,0a1.7,1.7 0 1,0 -3.4,0z"
        ),
        soft = listOf(
            "M19.35,10.04C18.67,6.59 15.64,4 12,4 9.11,4 6.6,5.64 5.35,8.04 2.34,8.36 0,10.91 0,14c0,3.31 2.69,6 6,6h13c2.76,0 5,-2.24 5,-5 0,-2.64 -2.05,-4.78 -4.65,-4.96z"
        ),
        evenOdd = true
    )

    val EngineAi: ImageVector = duo(
        "engineAi",
        solid = listOf("M11.5,9.5L9,4 6.5,9.5 1,12l5.5,2.5L9,20l2.5,-5.5L17,12l-5.5,-2.5z"),
        soft = listOf(
            "M19,9l1.25,-2.75L23,5l-2.75,-1.25L19,1l-1.25,2.75L15,5l2.75,1.25L19,9z",
            "M19,15l-1.25,2.75L15,19l2.75,1.25L19,23l1.25,-2.75L23,19l-2.75,-1.25L19,15z"
        )
    )

    /**
     * 3.0.46: a chip — a model that reads on the phone itself (the «محلي» engine). Drawn for this app: its body
     * with the core cut out, the pins in the softer tone.
     */
    val EngineLocal: ImageVector = duo(
        "engineLocal",
        solid = listOf(
            "M8,6h8c1.1,0 2,0.9 2,2v8c0,1.1 -0.9,2 -2,2H8c-1.1,0 -2,-0.9 -2,-2V8c0,-1.1 0.9,-2 2,-2zM10,10v4h4v-4h-4z"
        ),
        soft = listOf(
            "M8.75,2.5h1.5v3h-1.5zM13.75,2.5h1.5v3h-1.5z",
            "M8.75,18.5h1.5v3h-1.5zM13.75,18.5h1.5v3h-1.5z",
            "M2.5,8.75h3v1.5h-3zM2.5,13.75h3v1.5h-3z",
            "M18.5,8.75h3v1.5h-3zM18.5,13.75h3v1.5h-3z"
        ),
        evenOdd = true
    )

    /** A globe: OpenRouter's many models. */
    val Globe: ImageVector = icon(
        "globe",
        "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM11,19.93c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93zM17.9,17.39c-0.26,-0.81 -1,-1.39 -1.9,-1.39h-1v-3c0,-0.55 -0.45,-1 -1,-1H8v-2h2c0.55,0 1,-0.45 1,-1V7h2c1.1,0 2,-0.9 2,-2v-0.41c2.93,1.19 5,4.06 5,7.41 0,2.08 -0.8,3.97 -2.1,5.39z"
    )

    /** A key: an API key to enter. */
    val Key: ImageVector = icon(
        "key",
        "M12.65,10C11.83,7.67 9.61,6 7,6c-3.31,0 -6,2.69 -6,6s2.69,6 6,6c2.61,0 4.83,-1.67 5.65,-4H17v4h4v-4h2v-4H12.65zM7,14c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2z"
    )

    /** 3.0.29: the player — to the line before / after, a frame back / forward, the whole screen and back. */
    val LineBack: ImageVector = icon("lineBack", "M6,6h2v12H6zM9.5,12l8.5,6V6z")
    val LineNext: ImageVector = icon("lineNext", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z")
    val FrameBack: ImageVector = icon("frameBack", "M15.41,16.59L10.83,12l4.58,-4.59L14,6l-6,6 6,6 1.41,-1.41z")
    val FrameNext: ImageVector = icon("frameNext", "M8.59,16.59L13.17,12 8.59,7.41 10,6l6,6 -6,6 -1.41,-1.41z")
    /** 3.0.64: a line played from its beginning; over and over. */
    val Replay: ImageVector = icon("replay", "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z")
    val Repeat: ImageVector = icon("repeat", "M7,7h10v3l4,-4 -4,-4v3H5v6h2V7zM17,17H7v-3l-4,4 4,4v-3h12v-6h-2v4z")
    val Fullscreen: ImageVector = icon("fullscreen", "M7,14H5v5h5v-2H7v-3zM5,10h2V7h3V5H5v5zM17,17h-3v2h5v-5h-2v3zM14,5v2h3v3h2V5h-5z")
    val FullscreenExit: ImageVector = icon("fullscreenExit", "M5,16h3v3h2v-5H5v2zM8,8H5v2h5V5H8v3zM14,19h2v-3h3v-2h-5v5zM16,5v3h3v2h-5V5h2z")
    /** A line's start and end set at the video's place: an edge with an arrow into it. */
    val SetStart: ImageVector = icon("setStart", "M4,5h2v14H4zM20,11H11.83l3.58,-3.59L14,6l-6,6 6,6 1.41,-1.41L11.83,13H20z")
    val SetEnd: ImageVector = icon("setEnd", "M18,5h2v14h-2zM4,11h8.17L8.59,7.41 10,6l6,6 -6,6 -1.41,-1.41L12.17,13H4z")

    /** Two bars: pause. */
    val Pause: ImageVector = icon("pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")

    /** A clapperboard with a link: a video for the editor. */
    val VideoLink: ImageVector = icon(
        "videoLink",
        "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z"
    )

    /** A tick: everything is ready. */
    val Done: ImageVector = icon(
        "done",
        "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z"
    )

    // 3.0.54: the settings' and the cards' own marks, in place of the last emoji (Material shapes)

    val Palette: ImageVector = icon(
        "palette",
        "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 -0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8zM6.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,9 6.5,9 8,9.67 8,10.5 7.33,12 6.5,12zM9.5,8C8.67,8 8,7.33 8,6.5S8.67,5 9.5,5s1.5,0.67 1.5,1.5S10.33,8 9.5,8zM14.5,8c-0.83,0 -1.5,-0.67 -1.5,-1.5S13.67,5 14.5,5s1.5,0.67 1.5,1.5S15.33,8 14.5,8zM17.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S16.67,9 17.5,9s1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z"
    )
    val Compass: ImageVector = icon(
        "compass",
        "M12,10.9c-0.61,0 -1.1,0.49 -1.1,1.1s0.49,1.1 1.1,1.1c0.61,0 1.1,-0.49 1.1,-1.1s-0.49,-1.1 -1.1,-1.1zM12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM14.19,14.19L6,18l3.81,-8.19L18,6l-3.81,8.19z"
    )
    val Bolt: ImageVector = icon("bolt", "M7,2v11h3v9l7,-12h-4l4,-8z")
    val Battery: ImageVector = icon(
        "battery",
        "M15.67,4H14V2h-4v2H8.33C7.6,4 7,4.6 7,5.33v15.33C7,21.4 7.6,22 8.33,22h7.33c0.74,0 1.34,-0.6 1.34,-1.33V5.33C17,4.6 16.4,4 15.67,4zM11,20v-5.5H9L13,7v5.5h2L11,20z"
    )
    val Page: ImageVector = icon(
        "page",
        "M14,2H6c-1.1,0 -1.99,0.9 -1.99,2L4,20c0,1.1 0.89,2 1.99,2H18c1.1,0 2,-0.9 2,-2V8l-6,-6zM16,18H8v-2h8v2zM16,14H8v-2h8v2zM13,9V3.5L18.5,9H13z"
    )
    val Storage: ImageVector = icon("storage", "M2,20h20v-4H2v4zM4,17h2v2H4v-2zM2,4v4h20V4H2zM6,7H4V5h2v2zM2,14h20v-4H2v4zM4,11h2v2H4v-2z")
    val Report: ImageVector = icon(
        "report",
        "M20,8h-2.81c-0.45,-0.78 -1.07,-1.45 -1.82,-1.96L17,4.41 15.59,3l-2.17,2.17C12.96,5.06 12.49,5 12,5c-0.49,0 -0.96,0.06 -1.41,0.17L8.41,3 7,4.41l1.62,1.63C7.88,6.55 7.26,7.22 6.81,8H4v2h2.09c-0.05,0.33 -0.09,0.66 -0.09,1v1H4v2h2v1c0,0.34 0.04,0.67 0.09,1H4v2h2.81c1.04,1.79 2.97,3 5.19,3s4.15,-1.21 5.19,-3H20v-2h-2.09c0.05,-0.33 0.09,-0.66 0.09,-1v-1h2v-2h-2v-1c0,-0.34 -0.04,-0.67 -0.09,-1H20V8zM14,16h-4v-2h4v2zM14,12h-4v-2h4v2z"
    )
    /** The job's log: lines, each with its mark. */
    val Log: ImageVector = icon("log", "M4,10.5c-0.83,0 -1.5,0.67 -1.5,1.5s0.67,1.5 1.5,1.5 1.5,-0.67 1.5,-1.5 -0.67,-1.5 -1.5,-1.5zM4,4.5c-0.83,0 -1.5,0.67 -1.5,1.5S3.17,7.5 4,7.5 5.5,6.83 5.5,6 4.83,4.5 4,4.5zM4,16.5c-0.83,0 -1.5,0.68 -1.5,1.5s0.68,1.5 1.5,1.5 1.5,-0.68 1.5,-1.5 -0.67,-1.5 -1.5,-1.5zM7,19h14v-2L7,17v2zM7,13h14v-2L7,11v2zM7,5v2h14L21,5L7,5z")
    /** Nothing there: a picture with no text in it. */
    val Nothing: ImageVector = icon("nothing", "M12,2C6.47,2 2,6.47 2,12s4.47,10 10,10 10,-4.47 10,-10S17.53,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8zM7,11h10v2H7z")
    val Info: ImageVector = icon("info", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM13,17h-2v-6h2v6zM13,9h-2V7h2v2z")
    val Clock: ImageVector = icon(
        "clock",
        "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23 -4.5,-2.67z"
    )

    val Region: ImageVector = icon("region", "M3,5v4h2V5h4V3H5C3.9,3 3,3.9 3,5zM5,15H3v4c0,1.1 0.9,2 2,2h4v-2H5v-4zM19,19h-4v2h4c1.1,0 2,-0.9 2,-2v-4h-2v4zM19,3h-4v2h4v4h2V5c0,-1.1 -0.9,-2 -2,-2z")
    val Copy: ImageVector = icon("copy", "M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z")
    val Paste: ImageVector = icon("paste", "M19,2h-4.18C14.4,0.84 13.3,0 12,0c-1.3,0 -2.4,0.84 -2.82,2H5C3.9,2 3,2.9 3,4v16c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2V4C21,2.9 20.1,2 19,2zM12,2c0.55,0 1,0.45 1,1s-0.45,1 -1,1 -1,-0.45 -1,-1S11.45,2 12,2zM19,20H5V4h2v3h10V4h2V20z")
    val Download: ImageVector = icon("download", "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
    val Link: ImageVector = icon("link", "M3.9,12c0,-1.71 1.39,-3.1 3.1,-3.1h4V7H7c-2.76,0 -5,2.24 -5,5s2.24,5 5,5h4v-1.9H7c-1.71,0 -3.1,-1.39 -3.1,-3.1zM8,13h8v-2H8v2zM17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1s-1.39,3.1 -3.1,3.1h-4V17h4c2.76,0 5,-2.24 5,-5s-2.24,-5 -5,-5z")

    /** The mark of a card that was given only an emoji. */
    fun of(emoji: String): ImageVector? = when (emoji) {
        "🎞", "🎬" -> Movie; "💾" -> SaveTo; "📍" -> SetStart; "↔" -> Direction; "⏱", "⏳" -> Clock; "⚡" -> Bolt; "🔍", "🔎" -> Eye
        "📄" -> FileOpen; "📖", "🔤" -> Encoding; "🗂" -> Folder; "⚙️" -> Activity; "✅" -> Done; else -> null
    }
}

// ============================================================================ entrance

/** Whether the app's first screen has risen in (see [reveal]). */
object RevealGate {
    @Volatile var passed = false
}

/**
 * Entrance of a card or a row: it rises 24 dp, fades in and settles from 97 % on a soft spring, one
 * after another in reading order ([index] × 45 ms, the first eight). Runs when the element first
 * appears — a tab or a page opening — and again when [key] changes.
 */
@Composable
fun Modifier.reveal(index: Int, key: Any? = Unit): Modifier {
    // 3.0.27: only the app's first screen rises card by card. A tab or page opened later already
    // moves as a whole (fade-through, shared axis); a second motion on every card of it made each
    // switch long and uneven.
    val skip = remember(key) { RevealGate.passed && key == Unit }
    if (skip) return this
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(30L * index.coerceIn(0, 8))
        a.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 500f))
        RevealGate.passed = true
    }
    val rise = with(LocalDensity.current) { 16.dp.toPx() }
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
    // 3.0.39: the glow behind the pages is chosen in Appearance: none, soft (as before), or vivid — three
    // glows of the look's colours (its primary, secondary and tertiary) that the glass of the bar bends
    val aura = com.abdulrahman.hardsubocr.ui.theme.Appearance.aura
    val vivid = aura == com.abdulrahman.hardsubocr.ui.theme.Aura.VIVID
    val teal = scheme.primary.copy(alpha = if (vivid) (if (dark) 0.30f else 0.22f) else if (dark) 0.16f else 0.12f)
    val amber = scheme.secondary.copy(alpha = if (vivid) (if (dark) 0.16f else 0.16f) else if (dark) 0.07f else 0.08f)
    val third = scheme.tertiary.copy(alpha = if (dark) 0.18f else 0.14f)
    Box(
        modifier
            .fillMaxSize()
            .background(scheme.background)
            .drawBehind {
                if (aura == com.abdulrahman.hardsubocr.ui.theme.Aura.NONE) return@drawBehind
                val r = max(size.width, size.height)
                drawCircle(Brush.radialGradient(listOf(teal, Color.Transparent), Offset(size.width * 0.85f, 0f), r * 0.65f), r * 0.65f, Offset(size.width * 0.85f, 0f))
                drawCircle(Brush.radialGradient(listOf(amber, Color.Transparent), Offset(size.width * 0.1f, size.height * 0.92f), r * 0.55f), r * 0.55f, Offset(size.width * 0.1f, size.height * 0.92f))
                if (vivid) {
                    val c = Offset(size.width * 0.08f, size.height * 0.38f)
                    drawCircle(Brush.radialGradient(listOf(third, Color.Transparent), c, r * 0.45f), r * 0.45f, c)
                }
            }
    )
}
