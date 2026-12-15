package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
 * In-window Liquid Glass editor tools panel hosted in [LocalShellOverlay] (never creates a separate
 * Android Dialog window over mpv's TextureView, eliminating open/close tearing and inset jumps).
 *
 * - Landscape phones & tablets: centered floating Liquid Glass command palette framed inside the
 *   workspace area (leaving the start navigation rail, status bar, and gesture bar clear) with
 *   balanced 3-column layout sized so every tool row fits cleanly without bottom clipping.
 * - Portrait phones: floating bottom Liquid Glass sheet with drag-to-dismiss handle and 2-column
 *   grouped cards.
 */
@Composable
fun EditorToolsSheet(
    title: String,
    info: String,
    status: List<EditorToolStatus>,
    groups: List<EditorToolGroup>,
    onDismiss: () -> Unit,
    visible: Boolean = true
) {
    val overlay = LocalShellOverlay.current
    val tabShown = LocalTabShown.current
    val dismissState = rememberUpdatedState(onDismiss)
    val titleState = rememberUpdatedState(title)
    val infoState = rememberUpdatedState(info)
    val statusState = rememberUpdatedState(status)
    val groupsState = rememberUpdatedState(groups)

    // Auto-dismiss if the user switches away from the editor tab.
    LaunchedEffect(tabShown) {
        if (!tabShown && visible) dismissState.value()
    }

    var mounted by remember { mutableStateOf(visible) }
    if (visible) mounted = true
    val progressState = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 210 else 160, easing = FastOutSlowInEasing),
        finishedListener = { v -> if (!visible && v <= 0.01f) mounted = false },
        label = "editorToolsProgress"
    )

    BackHandler(enabled = visible && tabShown) { dismissState.value() }

    val panel: @Composable () -> Unit = remember {
        {
            EditorToolsOverlayContent(
                title = titleState.value,
                info = infoState.value,
                status = statusState.value,
                groups = groupsState.value,
                progress = { progressState.value },
                onDismiss = { dismissState.value() },
                onRun = { tool ->
                    dismissState.value()
                    tool.action()
                }
            )
        }
    }

    if (overlay != null) {
        LaunchedEffect(overlay, mounted) {
            if (mounted) {
                overlay.content = panel
            } else if (overlay.content === panel) {
                overlay.content = null
            }
        }
        DisposableEffect(overlay) {
            onDispose {
                if (overlay.content === panel) overlay.content = null
            }
        }
    } else if (mounted) {
        panel()
    }
}

@Composable
private fun EditorToolsOverlayContent(
    title: String,
    info: String,
    status: List<EditorToolStatus>,
    groups: List<EditorToolGroup>,
    progress: () -> Float,
    onDismiss: () -> Unit,
    onRun: (EditorTool) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val chrome = LocalChrome.current
    val density = LocalDensity.current
    val baseScrim = if (dark) 0.54f else 0.34f
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val a = baseScrim * progress().coerceIn(0f, 1f)
                if (a > 0.001f) drawRect(Color.Black.copy(alpha = a))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        val wide = maxWidth >= 560.dp
        val shortLand = wide && maxHeight < 460.dp

        if (wide) {
            // Landscape phone & tablet: centered floating Liquid Glass command palette inside the workspace area,
            // respecting the start navigation rail and system bars with comfortable breathing room all around.
            val railClearance = if (chrome.wide) chrome.start else 16.dp
            val cardMaxW = (maxWidth - railClearance - 20.dp).coerceAtMost(660.dp).coerceAtLeast(320.dp)
            val shape = RoundedCornerShape(26.dp)
            val rowH = if (shortLand) 38.dp else 44.dp

            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = railClearance, end = 16.dp, top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .widthIn(min = 420.dp.coerceAtMost(cardMaxW), max = cardMaxW)
                        .graphicsLayer {
                            val p = progress().coerceIn(0f, 1f)
                            val s = 0.94f + 0.06f * p
                            scaleX = s
                            scaleY = s
                            alpha = p
                        }
                        .shadow(22.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.32f))
                        .editorToolsPanelSurface(shape, dark)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                ) {
                    ToolsHeader(
                        title = title,
                        info = info,
                        status = status,
                        wide = true,
                        compact = shortLand,
                        onClose = onDismiss
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = 0.35f)))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = if (shortLand) 10.dp else 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        groups.forEach { g ->
                            Column(Modifier.weight(1f)) {
                                ToolGroupTitle(g.title, compact = shortLand)
                                ToolGroupCard {
                                    g.tools.forEachIndexed { n, t ->
                                        if (n > 0) ToolHairline()
                                        ToolRow(t, Modifier.fillMaxWidth(), rowHeight = rowH) { onRun(t) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Portrait phone: sleek floating bottom Liquid Glass sheet with drag-to-dismiss handle.
            val shape = RoundedCornerShape(28.dp)
            val sheetMaxH = maxHeight * 0.84f
            val slidePx = with(density) { 420.dp.toPx() }
            val dismissThresholdPx = with(density) { 72.dp.toPx() }

            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .heightIn(max = sheetMaxH)
                        .graphicsLayer {
                            val p = progress().coerceIn(0f, 1f)
                            translationY = (1f - p) * slidePx + dragOffsetPx.coerceAtLeast(0f)
                            alpha = p
                        }
                        .shadow(20.dp, shape, ambientColor = Color.Black.copy(alpha = 0.26f), spotColor = Color.Black.copy(alpha = 0.30f))
                        .editorToolsPanelSurface(shape, dark)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                ) {
                    // Drag handle + header (supports pulling down to close smoothly).
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dragOffsetPx > dismissThresholdPx) onDismiss()
                                        dragOffsetPx = 0f
                                    },
                                    onDragCancel = { dragOffsetPx = 0f }
                                ) { _, dy ->
                                    dragOffsetPx = (dragOffsetPx + dy).coerceAtLeast(0f)
                                }
                            }
                    ) {
                        Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(scheme.onSurfaceVariant.copy(alpha = 0.36f))
                            )
                        }
                        ToolsHeader(
                            title = title,
                            info = info,
                            status = status,
                            wide = false,
                            compact = false,
                            onClose = onDismiss
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant.copy(alpha = 0.30f)))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp)
                    ) {
                        groups.forEachIndexed { k, g ->
                            if (k > 0) Spacer(Modifier.height(10.dp))
                            ToolGroupTitle(g.title, compact = false)
                            ToolGroupCard {
                                g.tools.chunked(2).forEachIndexed { n, pair ->
                                    if (n > 0) ToolHairline()
                                    if (pair.size == 1) {
                                        ToolRow(pair[0], Modifier.fillMaxWidth(), rowHeight = 46.dp) { onRun(pair[0]) }
                                    } else {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            ToolRow(pair[0], Modifier.weight(1f), rowHeight = 46.dp) { onRun(pair[0]) }
                                            Box(Modifier.width(1.dp).height(24.dp).background(scheme.outlineVariant.copy(alpha = 0.45f)))
                                            ToolRow(pair[1], Modifier.weight(1f), rowHeight = 46.dp) { onRun(pair[1]) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Frosted Liquid Glass floating panel backdrop with top luminous sheen and directional Glisse specular rim. */
@Composable
private fun Modifier.editorToolsPanelSurface(shape: RoundedCornerShape, dark: Boolean): Modifier {
    val scheme = MaterialTheme.colorScheme
    val fill = (if (dark) scheme.surfaceContainerLow else scheme.surfaceContainerLowest).copy(alpha = if (dark) 0.94f else 0.96f)
    val sheen = Color.White.copy(alpha = if (dark) 0.06f else 0.45f)
    val borderCol = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.85f)
    val shineHigh = Color.White.copy(alpha = if (dark) 0.28f else 0.80f)
    val shineLow = Color.White.copy(alpha = if (dark) 0.02f else 0.08f)
    val shineEcho = Color.White.copy(alpha = if (dark) 0.14f else 0.40f)
    return this
        .clip(shape)
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline, fill)
            drawOutline(outline, Brush.verticalGradient(listOf(sheen, Color.Transparent), 0f, size.height * 0.28f))
            drawOutline(outline, borderCol, style = Stroke(0.9.dp.toPx()))
            drawOutline(
                outline,
                Brush.linearGradient(listOf(shineHigh, shineLow, shineEcho), Offset.Zero, Offset(size.width, size.height)),
                style = Stroke(1.15.dp.toPx())
            )
        }
}

/** The file the tools work on, its status chips, and a clean close button. */
@Composable
private fun ToolsHeader(
    title: String,
    info: String,
    status: List<EditorToolStatus>,
    wide: Boolean,
    compact: Boolean,
    onClose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val chips: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            status.forEach { st ->
                val tint = if (st.on) scheme.primary else scheme.onSurfaceVariant
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(tint.copy(alpha = if (st.on) 0.14f else 0.09f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(st.icon, null, Modifier.size(12.5.dp), tint = tint)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        st.text,
                        fontSize = 11.sp,
                        color = tint,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = if (wide) 110.dp else 145.dp)
                    )
                }
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(if (compact) 32.dp else 36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(AppIcons.Subtitles, null, Modifier.size(if (compact) 18.dp else 20.dp), tint = scheme.primary) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    info,
                    fontSize = 11.5.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (wide && status.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                chips()
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurface.copy(alpha = 0.09f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, "إغلاق", Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            }
        }
        if (!wide && status.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) { chips() }
        }
    }
}

@Composable
private fun ToolGroupTitle(text: String, compact: Boolean) {
    Text(
        text,
        style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp, bottom = if (compact) 4.dp else 5.dp)
    )
}

/** A group's card: frosted liquid glass with directional specular rim over the panel. */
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
    Box(Modifier.fillMaxWidth().padding(start = 42.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)))
}

/** A tool: one row of uniform height — its icon, its name, and at its end what it is set to. */
@Composable
private fun ToolRow(tool: EditorTool, modifier: Modifier, rowHeight: Dp = 44.dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (tool.primary) scheme.onPrimary else scheme.primary
    val compact = rowHeight < 42.dp
    Row(
        modifier
            .height(rowHeight)
            .clickable(enabled = tool.enabled, onClick = onClick)
            .alpha(if (tool.enabled) 1f else 0.38f)
            .padding(horizontal = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (compact) 24.dp else 26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (tool.primary) scheme.primary else scheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(tool.icon, null, Modifier.size(if (compact) 14.5.dp else 16.dp), tint = tint) }
        Spacer(Modifier.width(if (compact) 8.dp else 10.dp))
        Text(
            tool.title,
            fontSize = if (compact) 12.5.sp else 13.5.sp,
            fontWeight = if (tool.primary) FontWeight.Bold else FontWeight.Medium,
            color = if (tool.primary) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (tool.value != null) {
            Spacer(Modifier.width(4.dp))
            Text(tool.value, fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
