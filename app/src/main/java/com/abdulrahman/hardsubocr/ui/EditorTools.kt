package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** One tool of the editor's ⋮: its icon and its whole name. */
class EditorTool(val icon: ImageVector, val title: String, val enabled: Boolean = true, val action: () -> Unit)

/** The tools of one of Subtitle Edit's menus (the file, the video and timing, editing). */
class EditorToolGroup(val title: String, val tools: List<EditorTool>)

/**
 * 3.0.37: the editor's ⋮ as a bottom sheet (Material's): it follows the finger — dragged down it goes,
 * a tap outside or «back» closes it — and scrolls when it is taller than the screen (a phone on its
 * side). Inside, the file it works on, then each group's tools in one grid of small tiles (as many to a
 * row as fit, at least four), every name whole.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorToolsSheet(title: String, info: String, groups: List<EditorToolGroup>, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // a tool: the sheet slides away, then the tool does its work
    fun run(tool: EditorTool) {
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); tool.action() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
        ) {
            // the file the tools work on
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(scheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) { Icon(AppIcons.Subtitles, null, Modifier.size(20.dp), tint = scheme.primary) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(info, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // one grid for all the groups: the same number to a row, so the tiles line up from group to group
                val perRow = (maxWidth / 78.dp).toInt().coerceIn(4, 8)
                Column {
                    groups.forEach { g ->
                        Text(
                            g.title, style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            g.tools.chunked(perRow).forEach { row ->
                                Row(Modifier.fillMaxWidth()) {
                                    row.forEach { t -> ToolTile(t, Modifier.weight(1f)) { run(t) } }
                                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A tool: its icon in a small tinted square, its name under it (on two lines when it must, never cut). */
@Composable
private fun ToolTile(tool: EditorTool, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = tool.enabled, onClick = onClick)
            .alpha(if (tool.enabled) 1f else 0.4f)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(scheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(tool.icon, null, Modifier.size(21.dp), tint = scheme.primary) }
        Spacer(Modifier.height(5.dp))
        Text(
            tool.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            maxLines = 2, color = scheme.onSurface
        )
    }
}
