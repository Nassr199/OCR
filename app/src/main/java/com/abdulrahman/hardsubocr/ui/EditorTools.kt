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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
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

/**
 * One tool of the editor's ⋮: its icon and its whole name; [value] what it is set to now (shown at its
 * end); [primary] the step that comes next here (marked in the accent).
 */
class EditorTool(
    val icon: ImageVector,
    val title: String,
    val enabled: Boolean = true,
    val value: String? = null,
    val primary: Boolean = false,
    val action: () -> Unit
)

/** The tools of one of Subtitle Edit's menus (the file, the video and timing, editing). */
class EditorToolGroup(val title: String, val tools: List<EditorTool>)

/** What the editor has now, said at the top of the ⋮: a video, the pictures, whether all is saved. */
class EditorToolStatus(val icon: ImageVector, val text: String, val on: Boolean)

/**
 * 3.0.37: the editor's ⋮ as a bottom sheet (Material's): it follows the finger — dragged down it goes,
 * a tap outside or «back» closes it — and scrolls when it is taller than the screen.
 *
 * 3.0.39, redrawn: at the top the file it works on and what the editor has now (the video, the
 * pictures, saved or not); under it Subtitle Edit's menus. A wide sheet (a phone on its side, a tablet)
 * lays the menus side by side as a menu bar opened at once, each a column of compact rows; a narrow
 * one stacks them, each a card of rows two to a line. Every tool is a row of one height: its icon, its
 * name, and at its end what it is set to. The tools follow what is open — their names say what they
 * will do now — and the next step is marked in the accent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorToolsSheet(title: String, info: String, status: List<EditorToolStatus>, groups: List<EditorToolGroup>, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // a tool: the sheet slides away, then the tool does its work
    fun run(tool: EditorTool) {
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); tool.action() }
    }
    val dark = isDarkScheme()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = scheme.surfaceContainerLow.copy(alpha = if (dark) 0.94f else 0.96f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetMaxWidth = 720.dp,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(Modifier.padding(top = 6.dp, bottom = 2.dp), width = 36.dp, height = 4.dp) }
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 560.dp
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                ToolsHeader(title, info, status, wide)
                Spacer(Modifier.height(if (wide) 10.dp else 12.dp))
                if (wide) {
                    // the menus side by side, each a column
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        groups.forEach { g ->
                            Column(Modifier.weight(1f)) {
                                ToolGroupTitle(g.title)
                                ToolGroupCard {
                                    g.tools.forEachIndexed { n, t ->
                                        if (n > 0) ToolHairline()
                                        ToolRow(t, Modifier.fillMaxWidth()) { run(t) }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    groups.forEachIndexed { k, g ->
                        if (k > 0) Spacer(Modifier.height(10.dp))
                        ToolGroupTitle(g.title)
                        ToolGroupCard {
                            g.tools.chunked(2).forEachIndexed { n, pair ->
                                if (n > 0) ToolHairline()
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    ToolRow(pair[0], Modifier.weight(1f)) { run(pair[0]) }
                                    Box(Modifier.width(1.dp).height(24.dp).background(scheme.outlineVariant.copy(alpha = 0.5f)))
                                    if (pair.size > 1) ToolRow(pair[1], Modifier.weight(1f)) { run(pair[1]) } else Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The file the tools work on, and what the editor has now, as quiet chips. */
@Composable
private fun ToolsHeader(title: String, info: String, status: List<EditorToolStatus>, wide: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val chips: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            status.forEach { st ->
                val tint = if (st.on) scheme.primary else scheme.onSurfaceVariant
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(tint.copy(alpha = if (st.on) 0.12f else 0.08f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(st.icon, null, Modifier.size(13.dp), tint = tint)
                    Spacer(Modifier.width(4.dp))
                    Text(st.text, fontSize = 11.5.sp, color = tint, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(scheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { Icon(AppIcons.Subtitles, null, Modifier.size(20.dp), tint = scheme.primary) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(info, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (wide) {
            Spacer(Modifier.width(8.dp))
            chips()
        }
    }
    if (!wide && status.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) { chips() }
    }
}

@Composable
private fun ToolGroupTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
    )
}

/** A group's card: frosted liquid glass with directional specular rim over the sheet. */
@Composable
private fun ToolGroupCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(18.dp), refract = false)
    ) { content() }
}

@Composable
private fun ToolHairline() {
    Box(Modifier.fillMaxWidth().padding(start = 44.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)))
}

/** A tool: one row of one height — its icon, its name, and at its end what it is set to. */
@Composable
private fun ToolRow(tool: EditorTool, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (tool.primary) scheme.onPrimary else scheme.primary
    Row(
        modifier
            .height(46.dp)
            .clickable(enabled = tool.enabled, onClick = onClick)
            .alpha(if (tool.enabled) 1f else 0.38f)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (tool.primary) scheme.primary else scheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(tool.icon, null, Modifier.size(16.dp), tint = tint) }
        Spacer(Modifier.width(10.dp))
        Text(
            tool.title, fontSize = 13.5.sp, fontWeight = if (tool.primary) FontWeight.Bold else FontWeight.Medium,
            color = if (tool.primary) scheme.primary else scheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        if (tool.value != null) {
            Spacer(Modifier.width(6.dp))
            Text(tool.value, fontSize = 11.5.sp, color = scheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
