package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** One tool of the editor's ⋮: its icon and its whole name. */
class EditorTool(val icon: ImageVector, val title: String, val enabled: Boolean = true, val action: () -> Unit)

/** The tools of one of Subtitle Edit's menus (the file, the video and timing, editing). */
class EditorToolGroup(val title: String, val tools: List<EditorTool>)

/**
 * 3.0.36: the editor's ⋮ — its tools as tiles, grouped as Subtitle Edit's menus, every name whole (no
 * «…», no cut word), the same grid in every group. On a phone upright it rises from the bottom; on a
 * phone on its side or a wide screen it is a card in the middle, its groups side by side, all of it in
 * view. A tool closes it and does its work; a tap outside or «back» closes it.
 */
@Composable
fun EditorToolsSheet(title: String, info: String, groups: List<EditorToolGroup>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val scheme = MaterialTheme.colorScheme
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
        ) {
            val wide = maxWidth >= 600.dp
            val bottom = !wide
            val maxH = maxHeight
            val panelMax = if (wide) 820.dp else 560.dp
            val shape = if (bottom) RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp) else RoundedCornerShape(30.dp)
            Box(Modifier.fillMaxSize().padding(if (bottom) 0.dp else 16.dp), contentAlignment = if (bottom) Alignment.BottomCenter else Alignment.Center) {
                AnimatedVisibility(
                    shown,
                    enter = if (bottom) slideInVertically { it / 3 } + fadeIn() else scaleIn(initialScale = 0.94f) + fadeIn()
                ) {
                    Column(
                        Modifier
                            .widthIn(max = panelMax)
                            .fillMaxWidth()
                            .heightIn(max = maxH - if (bottom) 24.dp else 0.dp)
                            .clip(shape)
                            .background(scheme.surfaceContainerLow)
                            // a tap on the card is not a tap outside
                            .clickable(remember { MutableInteractionSource() }, indication = null) {}
                            .then(if (bottom) Modifier.navigationBarsPadding() else Modifier)
                            .padding(start = 16.dp, end = 16.dp, top = if (bottom) 10.dp else 16.dp, bottom = 16.dp)
                    ) {
                        if (bottom) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(scheme.onSurfaceVariant.copy(alpha = 0.35f))
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        // the file the tools work on
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(scheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) { Icon(AppIcons.Subtitles, null, Modifier.size(22.dp), tint = scheme.primary) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Hint(info, maxLines = 1)
                            }
                            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "إغلاق") }
                        }
                        Spacer(Modifier.height(12.dp))
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            if (wide && groups.size > 1) {
                                // side by side: the first groups in one column, the last (the largest) in the other
                                val left = groups.dropLast(1)
                                val right = groups.last()
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        left.forEach { g -> ToolGroupCard(g, onDismiss) }
                                    }
                                    Column(Modifier.weight(1f)) { ToolGroupCard(right, onDismiss) }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    groups.forEach { g -> ToolGroupCard(g, onDismiss) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A group: its name, then its tools in rows of as many tiles as fit (at least three), right first. */
@Composable
private fun ToolGroupCard(group: EditorToolGroup, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(22.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Text(
            group.title, style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = (maxWidth / TILE_MIN).toInt().coerceIn(3, 6)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                group.tools.chunked(perRow).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { t -> ToolTile(t, Modifier.weight(1f), onDismiss) }
                        // the last row keeps the grid's widths
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private val TILE_MIN: Dp = 82.dp

/** A tool: its icon in a tinted square, its name under it on up to two lines, never cut. */
@Composable
private fun ToolTile(tool: EditorTool, modifier: Modifier, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = tool.enabled) { onDismiss(); tool.action() }
            .alpha(if (tool.enabled) 1f else 0.4f)
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(scheme.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) { Icon(tool.icon, null, Modifier.size(23.dp), tint = scheme.primary) }
        Spacer(Modifier.height(6.dp))
        Text(
            tool.title, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            minLines = 2, maxLines = 2, color = scheme.onSurface
        )
    }
}
