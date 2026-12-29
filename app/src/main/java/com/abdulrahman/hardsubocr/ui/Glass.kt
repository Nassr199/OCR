package com.abdulrahman.hardsubocr.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector

// ============================================================================ the glass's common parts
//
// 3.0.39: the liquid glass of the whole app is a port of bilalgursen/liquid-glass (MIT): its engine is
// GlassEngine.kt, the bar GlassBar.kt, the lens of every choice and the switch Liquid.kt. What is left here
// is shared.

/** True when the app shows its dark scheme. */
@Composable
fun isDarkScheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** The tint of the bar and the rail where Android cannot blur (before 12). */
@Composable
fun glassTint(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (isDarkScheme()) scheme.surfaceContainerLowest.copy(alpha = 0.72f) else scheme.background.copy(alpha = 0.74f)
}

// 3.0.33: a data class — equal items are equal: a change of tab no longer makes every tab of the bar
// (twice over: the tabs and their accent copy under the lens) and its label anew
@androidx.compose.runtime.Immutable
data class NavItem(val label: String, val icon: ImageVector, val progress: (() -> Float)? = null, val dot: Boolean = false)
