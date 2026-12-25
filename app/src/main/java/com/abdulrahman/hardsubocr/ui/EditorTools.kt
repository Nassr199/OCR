package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import kotlinx.coroutines.launch
import kotlin.math.max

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
 * In-window authentic Liquid Glass editor tools panel hosted in [LocalShellOverlay] (never creates a
 * separate Android Dialog window over mpv's TextureView, and samples live [LocalBackdrop] via AGSL
 * [drawKitGlass] + [dialogGlass]).
 *
 * - Landscape phones & tablets: centered floating Liquid Glass command palette framed inside the
 *   workspace area with spring scale-in/out physics and balanced 3-column translucent groups.
 * - Portrait phones: floating bottom Liquid Glass sheet driven by a unified spring [Animatable] with
 *   velocity-tracked, zero-glitch drag-to-dismiss (from both handle/header and top of scroll list).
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
    val openAnim = remember { Animatable(if (visible) 1f else 0f) }
    var flungVelocity by remember { mutableFloatStateOf(0f) }

    BackHandler(enabled = visible && tabShown) { dismissState.value() }

    val panel: @Composable () -> Unit = remember {
        {
            EditorToolsOverlayContent(
                title = titleState.value,
                info = infoState.value,
                status = statusState.value,
                groups = groupsState.value,
                openAnim = openAnim,
                onFlingDismiss = { vel ->
                    flungVelocity = vel.coerceAtMost(0f)
                    dismissState.value()
                },
                onDismiss = {
                    flungVelocity = 0f
                    dismissState.value()
                },
                onRun = { tool ->
                    flungVelocity = 0f
                    dismissState.value()
                    tool.action()
                }
            )
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            flungVelocity = 0f
            overlay.stands(panel)
            openAnim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 420f))
        } else if (mounted) {
            val v = flungVelocity
            flungVelocity = 0f
            try {
                openAnim.animateTo(0f, spring(dampingRatio = 1f, stiffness = 460f), initialVelocity = v)
            } finally {
                if (!visible) mounted = false
            }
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
    openAnim: Animatable<Float, *>,
    onFlingDismiss: (Float) -> Unit,
    onDismiss: () -> Unit,
    onRun: (EditorTool) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val chrome = LocalChrome.current
    val backdrop = LocalBackdrop.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val parts = rememberGlassParts(needsSoft = true, needsWide = false)
    val panelTouch = remember { GlassTouch() }
    GlassTouchClock(panelTouch, small = false)

    val page = scheme.background
    val paneColor = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest
    val glowPrimary = scheme.primary.copy(alpha = if (dark) 0.14f else 0.16f)
    val glowSecondary = scheme.secondary.copy(alpha = if (dark) 0.10f else 0.12f)
    val baseScrim = if (dark) 0.50f else 0.30f
    val blurPx = with(density) { 12.dp.toPx() }
    val flingThresholdPx = with(density) { 520.dp.toPx() }
    val bottomExtraPx = with(density) { 28.dp.toPx() }

    val runTool: (EditorTool) -> Unit = { tool ->
        panelTouch.choiceFlash(brief = true)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onRun(tool)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val a = baseScrim * openAnim.value.coerceIn(0f, 1f)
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
            // Landscape phone & tablet: centered live-refracting Liquid Glass command palette
            val railClearance = if (chrome.wide) chrome.start else 16.dp
            val cardMaxW = (maxWidth - railClearance - 20.dp).coerceAtMost(660.dp).coerceAtLeast(320.dp)
            val cornerDp = 28.dp
            val cornerPx = with(density) { cornerDp.toPx() }
            val shape = RoundedCornerShape(cornerDp)
            val rowH = if (shortLand) 38.dp else 44.dp
            val floatPx = with(density) { 18.dp.toPx() }
            var restOrigin by remember { mutableStateOf(Offset.Zero) }

            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = railClearance, end = 16.dp, top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .widthIn(min = 420.dp.coerceAtMost(cardMaxW), max = cardMaxW)
                        .onGloballyPositioned { if (it.isAttached) restOrigin = it.positionInRoot() }
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = openAnim.value.coerceIn(0f, 1.12f)
                                val s = 0.90f + 0.10f * p
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * floatPx
                                alpha = p.coerceIn(0f, 1f)
                            }
                            .shadow(24.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.34f))
                            .drawBehind {
                                val h = size.height.coerceAtLeast(1f)
                                val unit = h / DESIGN_HEIGHT
                                val p = openAnim.value.coerceIn(0f, 1.12f)
                                val ty = (1f - p) * floatPx
                                val optics = dialogGlass(
                                    dark = dark,
                                    paneColor = paneColor,
                                    radiusUnits = cornerPx / unit,
                                    frostBlurUnits = blurPx / unit
                                ).copy(
                                    frost = if (dark) 0.60f else 0.68f,
                                    frostMix = 0.87f,
                                    borderColor = if (dark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.86f),
                                    borderWidthDp = 0.85f,
                                    bezelShine = if (dark) 0.38f else 0.56f,
                                    topRefl = if (dark) 0.13f else 0.20f
                                )
                                drawKitGlass(
                                    parts = parts,
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    half = Size(size.width / 2f, size.height / 2f),
                                    unit = unit,
                                    optics = optics,
                                    surface = page,
                                    dark = dark,
                                    touch = panelTouch
                                ) {
                                    if (backdrop != null) {
                                        backdrop.drawAt(this, restOrigin + Offset(0f, ty))
                                    } else {
                                        drawRect(page)
                                        drawRect(Brush.radialGradient(listOf(glowPrimary, Color.Transparent), Offset(size.width * 0.86f, size.height * 0.10f), size.maxDimension * 0.9f))
                                        drawRect(Brush.radialGradient(listOf(glowSecondary, Color.Transparent), Offset(size.width * 0.14f, size.height * 0.90f), size.maxDimension * 0.8f))
                                    }
                                }
                            }
                            .clip(shape)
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
                        Box(Modifier.fillMaxWidth().height(0.8.dp).background(Color.White.copy(alpha = if (dark) 0.12f else 0.45f)))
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
                                    ToolGroupCard(dark) {
                                        g.tools.forEachIndexed { n, t ->
                                            if (n > 0) ToolHairline(dark)
                                            ToolRow(t, Modifier.fillMaxWidth(), rowHeight = rowH) { runTool(t) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Portrait phone: live-refracting floating bottom Liquid Glass sheet with unified spring + velocity drag-to-dismiss.
            val cornerDp = 30.dp
            val cornerPx = with(density) { cornerDp.toPx() }
            val shape = RoundedCornerShape(cornerDp)
            val sheetMaxH = maxHeight * 0.84f
            val fallbackHeightPx = with(density) { 420.dp.toPx() }
            var sheetHeightPx by remember { mutableFloatStateOf(fallbackHeightPx) }
            var restOrigin by remember { mutableStateOf(Offset.Zero) }
            val slideSpan = (sheetHeightPx + bottomExtraPx).coerceAtLeast(180f)
            val maxUpPullPx = with(density) { 14.dp.toPx() }

            fun dragBy(dy: Float) {
                val next = (openAnim.value - dy / slideSpan).coerceIn(0f, 1.04f)
                scope.launch { openAnim.snapTo(next) }
            }

            fun releaseDrag(velocityY: Float) {
                val velProgress = -velocityY / slideSpan
                if (openAnim.value < 0.72f || velocityY > flingThresholdPx) {
                    onFlingDismiss(velProgress.coerceAtMost(0f))
                } else {
                    scope.launch {
                        openAnim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 460f), initialVelocity = velProgress)
                    }
                }
            }

            // Pull-down from the top of the tools list seamlessly continues into sheet drag-to-dismiss.
            val nestedPull = remember(slideSpan) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput && openAnim.value < 0.999f && available.y < 0f) {
                            dragBy(available.y)
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput && available.y > 0f) {
                            dragBy(available.y)
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (openAnim.value < 0.995f) {
                            releaseDrag(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .heightIn(max = sheetMaxH)
                        .onGloballyPositioned { if (it.isAttached) restOrigin = it.positionInRoot() }
                        .onSizeChanged { if (it.height > 0) sheetHeightPx = it.height.toFloat() }
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val p = openAnim.value
                                val ty = if (p <= 1f) (1f - p) * slideSpan else -(p - 1f) * maxUpPullPx * 20f
                                translationY = ty.coerceAtLeast(-maxUpPullPx)
                                // Keep glass crisp until nearly offscreen so drag-to-dismiss feels physical and solid
                                alpha = (p * 2.2f).coerceIn(0f, 1f)
                            }
                            .shadow(22.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.32f))
                            .drawBehind {
                                val h = size.height.coerceAtLeast(1f)
                                val unit = h / DESIGN_HEIGHT
                                val p = openAnim.value
                                val ty = (if (p <= 1f) (1f - p) * slideSpan else -(p - 1f) * maxUpPullPx * 20f).coerceAtLeast(-maxUpPullPx)
                                val optics = dialogGlass(
                                    dark = dark,
                                    paneColor = paneColor,
                                    radiusUnits = cornerPx / unit,
                                    frostBlurUnits = blurPx / unit
                                ).copy(
                                    frost = if (dark) 0.60f else 0.68f,
                                    frostMix = 0.87f,
                                    borderColor = if (dark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.86f),
                                    borderWidthDp = 0.85f,
                                    bezelShine = if (dark) 0.38f else 0.56f,
                                    topRefl = if (dark) 0.13f else 0.20f
                                )
                                drawKitGlass(
                                    parts = parts,
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    half = Size(size.width / 2f, size.height / 2f),
                                    unit = unit,
                                    optics = optics,
                                    surface = page,
                                    dark = dark,
                                    touch = panelTouch
                                ) {
                                    if (backdrop != null) {
                                        backdrop.drawAt(this, restOrigin + Offset(0f, ty))
                                    } else {
                                        drawRect(page)
                                        drawRect(Brush.radialGradient(listOf(glowPrimary, Color.Transparent), Offset(size.width * 0.85f, size.height * 0.08f), size.maxDimension * 0.9f))
                                        drawRect(Brush.radialGradient(listOf(glowSecondary, Color.Transparent), Offset(size.width * 0.15f, size.height * 0.92f), size.maxDimension * 0.8f))
                                    }
                                }
                            }
                            .clip(shape)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    ) {
                        // Drag handle + header: velocity-tracked vertical pull-to-dismiss (zero snap-back glitch)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .pointerInput(slideSpan) {
                                    val tracker = VelocityTracker()
                                    detectVerticalDragGestures(
                                        onDragStart = { tracker.resetTracking() },
                                        onDragEnd = { releaseDrag(tracker.calculateVelocity().y) },
                                        onDragCancel = { releaseDrag(0f) }
                                    ) { change, dy ->
                                        change.consume()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        dragBy(dy)
                                    }
                                }
                        ) {
                            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .size(width = 40.dp, height = 4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = if (dark) 0.34f else 0.45f))
                                        .then(if (!dark) Modifier.background(scheme.onSurfaceVariant.copy(alpha = 0.25f)) else Modifier)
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
                        Box(Modifier.fillMaxWidth().height(0.8.dp).background(Color.White.copy(alpha = if (dark) 0.12f else 0.45f)))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .nestedScroll(nestedPull)
                                .verticalScroll(rememberScrollState())
                                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp)
                        ) {
                            groups.forEachIndexed { k, g ->
                                if (k > 0) Spacer(Modifier.height(10.dp))
                                ToolGroupTitle(g.title, compact = false)
                                ToolGroupCard(dark) {
                                    g.tools.chunked(2).forEachIndexed { n, pair ->
                                        if (n > 0) ToolHairline(dark)
                                        if (pair.size == 1) {
                                            ToolRow(pair[0], Modifier.fillMaxWidth(), rowHeight = 46.dp) { runTool(pair[0]) }
                                        } else {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                ToolRow(pair[0], Modifier.weight(1f), rowHeight = 46.dp) { runTool(pair[0]) }
                                                Box(Modifier.width(0.8.dp).height(24.dp).background(scheme.outlineVariant.copy(alpha = if (dark) 0.32f else 0.45f)))
                                                ToolRow(pair[1], Modifier.weight(1f), rowHeight = 46.dp) { runTool(pair[1]) }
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
}

/** The file the tools work on, its frosted Liquid Glass status chips, and a tactile close pill. */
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
    val dark = isDarkScheme()
    val closeSrc = remember { MutableInteractionSource() }
    val chips: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            status.forEach { st ->
                val tint = if (st.on) scheme.primary else scheme.onSurfaceVariant
                val chipShape = RoundedCornerShape(50)
                val fill = if (st.on) tint.copy(alpha = if (dark) 0.18f else 0.13f) else scheme.onSurface.copy(alpha = if (dark) 0.08f else 0.06f)
                val rim = if (st.on) tint.copy(alpha = if (dark) 0.34f else 0.28f) else Color.White.copy(alpha = if (dark) 0.14f else 0.60f)
                Row(
                    Modifier
                        .clip(chipShape)
                        .drawBehind {
                            val o = chipShape.createOutline(size, layoutDirection, this)
                            drawOutline(o, fill)
                            drawOutline(o, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.08f else 0.40f), Color.Transparent), 0f, size.height * 0.5f))
                            drawOutline(o, rim, style = Stroke(0.75.dp.toPx()))
                        }
                        .padding(horizontal = 9.dp, vertical = 3.5.dp),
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
                    .clip(RoundedCornerShape(11.dp))
                    .drawBehind {
                        val s = RoundedCornerShape(11.dp)
                        val o = s.createOutline(size, layoutDirection, this)
                        drawOutline(o, scheme.primary.copy(alpha = if (dark) 0.20f else 0.14f))
                        drawOutline(o, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.12f else 0.45f), Color.Transparent), 0f, size.height * 0.55f))
                        drawOutline(o, scheme.primary.copy(alpha = 0.28f), style = Stroke(0.8.dp.toPx()))
                    },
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
                    .size(32.dp)
                    .pressScale(closeSrc)
                    .clip(CircleShape)
                    .drawBehind {
                        val o = CircleShape.createOutline(size, layoutDirection, this)
                        drawOutline(o, scheme.onSurface.copy(alpha = if (dark) 0.11f else 0.08f))
                        drawOutline(o, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.12f else 0.55f), Color.Transparent), 0f, size.height * 0.5f))
                        drawOutline(o, Color.White.copy(alpha = if (dark) 0.20f else 0.72f), style = Stroke(0.8.dp.toPx()))
                    }
                    .clickable(interactionSource = closeSrc, indication = null, onClick = onClose),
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

/** 3.0.54: the same tools laid on the page itself, under the open line of a tablet, in one card: timing, editing, the file. */
@Composable
internal fun EditorToolsCard(groups: List<EditorToolGroup>, modifier: Modifier = Modifier) {
    val dark = isDarkScheme()
    Column(modifier.fillMaxWidth()) {
        ToolGroupTitle("أدوات الملف", compact = false)
        ToolGroupCard(dark) {
            // the file's own tools, first in the ⋮, come last here: the ones above work on the lines
            (groups.drop(1) + groups.take(1)).flatMap { it.tools }.chunked(3).forEachIndexed { n, line ->
                if (n > 0) ToolHairline(dark)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    line.forEach { t -> ToolRow(t, Modifier.weight(1f), rowHeight = 44.dp) { t.action() } }
                    repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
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

/**
 * Translucent inner glass well inside the live-refracting tools panel: lets the parent's AGSL
 * refracted backdrop shine through while framing each group with crisp specular edges.
 */
@Composable
private fun ToolGroupCard(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val fill = if (dark) scheme.surfaceContainerHighest.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.50f)
    val sheen = Color.White.copy(alpha = if (dark) 0.055f else 0.38f)
    val border = if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.78f)
    val shineHigh = Color.White.copy(alpha = if (dark) 0.22f else 0.72f)
    val shineLow = Color.White.copy(alpha = if (dark) 0.02f else 0.08f)
    val shineEcho = Color.White.copy(alpha = if (dark) 0.11f else 0.38f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind {
                val o = shape.createOutline(size, layoutDirection, this)
                drawOutline(o, fill)
                drawOutline(o, Brush.verticalGradient(listOf(sheen, Color.Transparent), 0f, size.height * 0.36f))
                drawOutline(o, border, style = Stroke(0.75.dp.toPx()))
                drawOutline(o, Brush.linearGradient(listOf(shineHigh, shineLow, shineEcho), Offset.Zero, Offset(size.width, size.height)), style = Stroke(0.95.dp.toPx()))
            }
    ) { content() }
}

@Composable
private fun ToolHairline(dark: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 42.dp)
            .height(0.8.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.28f else 0.40f))
    )
}

/** A tactile Liquid Glass tool row with subtle spring press and radial touch light. */
@Composable
private fun ToolRow(tool: EditorTool, modifier: Modifier, rowHeight: Dp = 44.dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val tint = if (tool.primary) scheme.onPrimary else scheme.primary
    val compact = rowHeight < 42.dp
    val src = remember { MutableInteractionSource() }
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = false)
    Row(
        modifier
            .height(rowHeight)
            .pressScale(src)
            .drawBehind {
                val tl = if (Appearance.touchLight) touch.light else 0f
                if (tl > 0.004f) {
                    val at = Offset(size.width / 2f, size.height / 2f) + touch.at
                    val r = max(size.width, size.height) * 0.75f
                    drawCircle(
                        Brush.radialGradient(
                            listOf((if (dark) Color.White else scheme.primary).copy(alpha = (if (dark) 0.14f else 0.12f) * tl), Color.Transparent),
                            at,
                            r
                        ),
                        r,
                        at
                    )
                }
            }
            .pointerInput(tool.enabled) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!tool.enabled) return@awaitEachGesture
                    touch.surfaceDown(down.position - Offset(size.width / 2f, size.height / 2f))
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                        }
                    } finally {
                        touch.up()
                    }
                }
            }
            .clickable(interactionSource = src, indication = null, enabled = tool.enabled, onClick = onClick)
            .alpha(if (tool.enabled) 1f else 0.38f)
            .padding(horizontal = if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(if (compact) 24.dp else 26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (tool.primary) scheme.primary else scheme.primary.copy(alpha = if (dark) 0.16f else 0.12f)),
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
