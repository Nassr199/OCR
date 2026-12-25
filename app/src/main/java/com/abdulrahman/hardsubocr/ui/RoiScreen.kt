@file:OptIn(ExperimentalMaterial3Api::class)

package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.abdulrahman.hardsubocr.video.FrameReel
import com.abdulrahman.hardsubocr.video.VideoInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToLong
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

// ============================================================================ the region screen
//
// Where the subtitles are in the video: the picture with the region on it, the video's time under it to
// find a frame that has subtitles (TimeStrip.kt), and the text detector's settings. Display only: what the
// extraction reads is the region and the two thresholds, exactly as before. 3.0.51: more than one region
// (Regions.MAX), each read with times of its own; one of them is being set at a time. 3.0.55: the picture
// and its time stay in place, one under the other, and the settings scroll beside or below them.

/** Smallest region: 4 % of the height, 10 % of the width. */
private const val MIN_H = 0.04f
private const val MIN_W = 0.10f

/** What a drag on the picture changes. */
private enum class Grip { TOP, BOTTOM, LEFT, RIGHT, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE, NEW }

@Composable
fun RoiScreen(vm: MainViewModel, onBack: () -> Unit) {
    // 3.0.29: the source video plays here on mpv, under the region (the frame picture where mpv cannot run)
    // 3.0.55: the screen is made before it is asked for (AppRoot); its player only while it is shown
    val place = remember { PlayerSlot(null, null) }
    val slot = place.takeIf { vm.video != null }
    PlayerWhileShown(place, vm.video?.uri) { vm.previewTimeUs / 1e6 }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(swashTitle("منطقة الترجمة"), fontWeight = FontWeight.Bold, maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
                // 3.0.54: a button that says what it does (a small tick stood here); every change is kept as it is made
                actions = {
                    LiquidButton(onClick = onBack, material = GlassMaterial.Tinted, minHeight = 40.dp, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp), modifier = Modifier.padding(end = 8.dp)) {
                        Icon(AppIcons.Done, null, Modifier.size(18.dp)); Text("تم")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
            )
        },
        // the app's own ground shows through, as under every page
        containerColor = Color.Transparent,
        // the page goes on under the phone's own bar at the foot, as every other page does
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight
            val tall = maxHeight
            val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val hand = rememberTimeHand(vm, slot, if (wide) maxWidth * 0.56f else maxWidth - 24.dp)
            RoiEffects(vm, slot, hand)
            // one picture for both ways the phone is held: turned, it moves, and the player keeps the surface it draws on
            val picture = remember(vm, slot, hand) { movableContentOf { high: Dp -> RegionPicture(vm, slot, hand, high) } }
            if (wide) {
                // a phone on its side or a tablet: the picture and its time beside the settings
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1.3f).fillMaxHeight().padding(top = 4.dp, bottom = foot + 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                        BoxWithConstraints(Modifier.weight(1f, fill = false)) { picture(maxHeight) }
                        TimePanel(vm, slot, hand, oneRow = true)
                    }
                    RoiSettings(vm, Modifier.weight(1f).fillMaxHeight(), foot)
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    Spacer(Modifier.height(4.dp))
                    picture(tall * 0.44f)
                    Spacer(Modifier.height(8.dp))
                    TimePanel(vm, slot, hand, oneRow = false)
                    Spacer(Modifier.height(4.dp))
                    RoiSettings(vm, Modifier.weight(1f).fillMaxWidth(), foot)
                }
            }
        }
    }
}

/** Everything about the regions but the picture; it scrolls under the picture's time, or beside it. */
@Composable
private fun RoiSettings(vm: MainViewModel, modifier: Modifier, foot: Dp) {
    val scroll = rememberScrollState()
    AtTopAgain(scroll)
    val over = with(LocalDensity.current) { 18.dp.toPx() }
    Column(
        modifier.softTop(18.dp) { scroll.into(over) }.verticalScroll(scroll).padding(top = 8.dp, bottom = foot + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GuideHint()
        RegionTabs(vm)
        RegionReadout(vm)
        Presets(vm)
        DetectorCard(vm)
    }
}

@Composable
private fun GuideHint() {
    Hint("اسحب حافة المستطيل أو زاويته لضبطه، واسحب داخله لتحريكه، أو ارسم مستطيلًا جديدًا خارجه. الأحمر هو ما سيعتبره البرنامج نصًا.")
}

// ---------------------------------------------------------------------------- the picture

/** The frame with the region on it: edges and corners have grips, the inside moves, outside draws anew. */
@Composable
private fun RegionPicture(vm: MainViewModel, slot: PlayerSlot?, hand: TimeHand, maxPictureHeight: Dp) {
    val info = vm.videoInfo
    val bmp = vm.preview
    val player = slot?.player
    val aspect = when {
        player != null && player.aspect > 0f -> player.aspect
        bmp != null -> bmp.width.toFloat() / bmp.height
        info != null && info.height > 0 -> info.width.toFloat() / info.height
        else -> 16f / 9f
    }.coerceIn(0.3f, 4f)
    val haptic = LocalHapticFeedback.current
    var grip by remember { mutableStateOf<Grip?>(null) }
    val measurer = rememberTextMeasurer()
    val overlay = vm.maskOverlay
    val overlayImg = remember(overlay) { overlay?.asImageBitmap() }
    val img = remember(bmp) { bmp?.asImageBitmap() }
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val w = min(maxWidth, maxPictureHeight * aspect)
        // video pixels are never mirrored: the picture is drawn left to right in the RTL app
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                Modifier
                    .width(w)
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
            ) {
                if (player != null) VideoBox(slot, Modifier.fillMaxSize(), fallbackAspect = aspect, shape = RoundedCornerShape(16.dp))
                // 3.0.55: the frame made ready before the screen was opened, until the player shows its first; over the player's
                // picture, the frame the hand on the time is at, until the player shows that one itself
                StillPicture(img, info, shown = player == null || !player.begun)
                HandPicture(hand)
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val sw = size.width.toFloat().coerceAtLeast(1f)
                                val sh = size.height.toFloat().coerceAtLeast(1f)
                                var start = vm.roi.normalized()
                                var g = hit(down.position, start, sw, sh, 26.dp.toPx())
                                // 3.0.51: outside the region being set, on another one: that one
                                val other = if (g != Grip.NEW) -1 else vm.regions.indices.indexOfFirst { n ->
                                    n != vm.regionAt && hit(down.position, vm.regions[n].normalized(), sw, sh, 12.dp.toPx()) != Grip.NEW
                                }
                                val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                if (moved == null) {
                                    if (currentEvent.changes.none { it.pressed }) {
                                        // a tap: another region is the one being set now; elsewhere the video plays or stops
                                        if (other >= 0) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            vm.selectRegion(other)
                                        } else player?.let { if (it.paused) hand.plays(); it.togglePause() }
                                    }
                                    return@awaitEachGesture
                                }
                                if (other >= 0) {
                                    vm.selectRegion(other)
                                    start = vm.roi.normalized()
                                    g = hit(down.position, start, sw, sh, 26.dp.toPx())
                                }
                                grip = g
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.setRoi(dragged(g, start, down.position, moved.position, sw, sh), persist = false)
                                drag(moved.id) { change ->
                                    change.consume()
                                    vm.setRoi(dragged(g, start, down.position, change.position, sw, sh), persist = false)
                                }
                                grip = null
                                // a new rectangle too small to be a region keeps the old one
                                val r = vm.roi
                                val ok = abs(r.bottom - r.top) >= MIN_H && abs(r.right - r.left) >= MIN_W
                                vm.setRoi(if (ok) r.normalized() else start, persist = true)
                            }
                        }
                ) {
                    val r = vm.roi.normalized()
                    val at = vm.regionAt
                    fun boxOf(q: RoiRect) = Rect(q.left * size.width, q.top * size.height, q.right * size.width, q.bottom * size.height)
                    val box = boxOf(r)
                    val all = vm.regions.map { boxOf(it.normalized()) }
                    // what no region reads is shaded
                    outside(all) { drawRect(Color.Black.copy(alpha = 0.5f)) }
                    val still = !hand.busy && (player == null || (player.paused && abs((player.position * 1_000_000).toLong() - vm.previewTimeUs) < 120_000))
                    if (vm.showMask && overlayImg != null && grip == null && still) {
                        drawImage(
                            overlayImg,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(overlayImg.width, overlayImg.height),
                            dstOffset = IntOffset(box.left.roundToInt(), box.top.roundToInt()),
                            dstSize = IntSize(box.width.roundToInt().coerceAtLeast(1), box.height.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.None
                        )
                    }
                    for ((n, b) in all.withIndex()) if (n != at) drawRect(
                        Color.White.copy(alpha = 0.75f), b.topLeft, b.size,
                        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())))
                    )
                    regionFrame(box, grip)
                    if (all.size > 1 && grip == null) for ((n, b) in all.withIndex()) {
                        // which one is which: its number, as on its tab
                        val layout = measurer.measure("${n + 1}", labelStyle)
                        val d = 20.dp.toPx()
                        val c = Offset(b.left + 7.dp.toPx() + d / 2, b.top + 7.dp.toPx() + d / 2)
                        drawCircle(if (n == at) Amber else Color.White.copy(alpha = 0.85f), d / 2, c)
                        drawText(layout, topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f))
                    }
                    if (grip != null) {
                        // while dragging: where the region runs, in % of the height
                        val text = "${pct(r.top)} – ${pct(r.bottom)}"
                        val layout = measurer.measure(text, labelStyle)
                        val pad = 6.dp.toPx()
                        val bw = layout.size.width + 2 * pad
                        val bh = layout.size.height + pad
                        val x = (box.left + 8.dp.toPx()).coerceIn(0f, size.width - bw)
                        val y = if (box.top - bh - 6.dp.toPx() >= 0f) box.top - bh - 6.dp.toPx() else box.top + 6.dp.toPx()
                        drawRoundRect(Amber, Offset(x, y), Size(bw, bh), CornerRadius(bh / 2))
                        drawText(layout, topLeft = Offset(x + pad, y + pad / 2))
                    }
                }
                // nothing to see yet, neither the frame made ready nor the player's
                val none = slot == null || slot.problem != null
                if (bmp == null && (vm.previewLoading || !none && player?.begun != true && player?.error == null)) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(26.dp),
                        strokeWidth = 2.5.dp, color = Color.White
                    )
                }
                if (none && bmp == null && !vm.previewLoading) {
                    Text("لا توجد معاينة", color = Color.White, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

/**
 * The frame read for the detector, under the region. The reader makes its colours by one rule, that of small pictures; a film
 * of 720 lines and more is made by another, as the player knows: brought to it here, so nothing changes colour as the player
 * takes over. What the detector is given stays as it is read.
 */
@Composable
private fun BoxScope.StillPicture(img: ImageBitmap?, info: VideoInfo?, shown: Boolean) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, if (shown) snap() else tween(180), label = "still")
    val even = remember(info) { if (info != null && (info.width >= 1280 || info.height > 576)) ColorFilter.colorMatrix(HD_COLOURS) else null }
    if (img != null) Canvas(Modifier.matchParentSize()) {
        if (alpha > 0f) drawImage(img, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, colorFilter = even)
    }
}

/** BT.601's colours as BT.709 has them. */
private val HD_COLOURS = ColorMatrix(floatArrayOf(
    1.0865f, -0.0724f, -0.0141f, 0f, 0f,
    0.0965f, 0.8449f, 0.0586f, 0f, 0f,
    -0.0141f, -0.0276f, 1.0417f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f
))

/** The frame under the playhead, out of memory, over the player's picture; it leaves softly once the player shows the same one. */
@Composable
private fun BoxScope.HandPicture(hand: TimeHand) {
    val covering by remember(hand) { derivedStateOf { hand.covering } }
    val alpha by animateFloatAsState(if (covering) 1f else 0f, if (covering) snap() else tween(140), label = "hand")
    Canvas(Modifier.matchParentSize()) {
        val a = if (hand.covering) 1f else alpha
        if (a > 0f) hand.cover()?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = a, filterQuality = FilterQuality.Medium) }
    }
}

/** Draws [content] where none of [boxes] is. */
private fun DrawScope.outside(boxes: List<Rect>, content: DrawScope.() -> Unit) {
    val b = boxes.firstOrNull() ?: return content()
    clipRect(b.left, b.top, b.right, b.bottom, ClipOp.Difference) { outside(boxes.drop(1), content) }
}

/** The region's outline with grips on its edges and corners; the edge being dragged is lit. */
private fun DrawScope.regionFrame(box: Rect, active: Grip?) {
    val line = 2.dp.toPx()
    drawRect(Amber, box.topLeft, box.size, style = Stroke(line))
    fun isActive(vararg g: Grip) = active != null && g.any { it == active }
    // the edges being dragged are lit
    val w3 = 3.dp.toPx()
    if (isActive(Grip.TOP, Grip.TOP_LEFT, Grip.TOP_RIGHT, Grip.MOVE)) drawLine(Color.White, box.topLeft, box.topRight, w3)
    if (isActive(Grip.BOTTOM, Grip.BOTTOM_LEFT, Grip.BOTTOM_RIGHT, Grip.MOVE)) drawLine(Color.White, box.bottomLeft, box.bottomRight, w3)
    if (isActive(Grip.LEFT, Grip.TOP_LEFT, Grip.BOTTOM_LEFT, Grip.MOVE)) drawLine(Color.White, box.topLeft, box.bottomLeft, w3)
    if (isActive(Grip.RIGHT, Grip.TOP_RIGHT, Grip.BOTTOM_RIGHT, Grip.MOVE)) drawLine(Color.White, box.topRight, box.bottomRight, w3)
    // grips: pills on the edges, brackets on the corners
    val long = 34.dp.toPx().coerceAtMost(box.width * 0.4f)
    val tall = 26.dp.toPx().coerceAtMost(box.height * 0.6f)
    val thick = 6.dp.toPx()
    fun pill(c: Offset, w: Float, h: Float) {
        drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(c.x - w / 2 - 1.5f, c.y - h / 2 - 1.5f), Size(w + 3f, h + 3f), CornerRadius(h))
        drawRoundRect(Color.White, Offset(c.x - w / 2, c.y - h / 2), Size(w, h), CornerRadius(h / 2))
    }
    pill(Offset(box.center.x, box.top), long, thick)
    pill(Offset(box.center.x, box.bottom), long, thick)
    pill(Offset(box.left, box.center.y), thick, tall)
    pill(Offset(box.right, box.center.y), thick, tall)
    val arm = 14.dp.toPx().coerceAtMost(minOf(box.width, box.height) * 0.4f)
    val bw = 3.5.dp.toPx()
    for ((corner, dir) in listOf(
        box.topLeft to Offset(1f, 1f), box.topRight to Offset(-1f, 1f),
        box.bottomLeft to Offset(1f, -1f), box.bottomRight to Offset(-1f, -1f)
    )) {
        drawLine(Color.White, corner, corner + Offset(arm * dir.x, 0f), bw, StrokeCap.Round)
        drawLine(Color.White, corner, corner + Offset(0f, arm * dir.y), bw, StrokeCap.Round)
    }
}

/** Which part of the region a finger at [p] takes: the nearest edge or corner within [tol] px, else inside or outside. */
private fun hit(p: Offset, r: RoiRect, w: Float, h: Float, tol: Float): Grip {
    val l = r.left * w
    val t = r.top * h
    val rr = r.right * w
    val b = r.bottom * h
    val inX = p.x in (l - tol)..(rr + tol)
    val inY = p.y in (t - tol)..(b + tol)
    val dT = if (inX) abs(p.y - t) else Float.MAX_VALUE
    val dB = if (inX) abs(p.y - b) else Float.MAX_VALUE
    val dL = if (inY) abs(p.x - l) else Float.MAX_VALUE
    val dR = if (inY) abs(p.x - rr) else Float.MAX_VALUE
    val vertical = if (minOf(dT, dB) <= tol) (if (dT <= dB) Grip.TOP else Grip.BOTTOM) else null
    val horizontal = if (minOf(dL, dR) <= tol) (if (dL <= dR) Grip.LEFT else Grip.RIGHT) else null
    return when {
        vertical == Grip.TOP && horizontal == Grip.LEFT -> Grip.TOP_LEFT
        vertical == Grip.TOP && horizontal == Grip.RIGHT -> Grip.TOP_RIGHT
        vertical == Grip.BOTTOM && horizontal == Grip.LEFT -> Grip.BOTTOM_LEFT
        vertical == Grip.BOTTOM && horizontal == Grip.RIGHT -> Grip.BOTTOM_RIGHT
        vertical != null -> vertical
        horizontal != null -> horizontal
        p.x in l..rr && p.y in t..b -> Grip.MOVE
        else -> Grip.NEW
    }
}

/** The region after a drag of [grip] from [from] to [to] (px), starting from [start]. */
private fun dragged(grip: Grip, start: RoiRect, from: Offset, to: Offset, w: Float, h: Float): RoiRect {
    val dx = (to.x - from.x) / w
    val dy = (to.y - from.y) / h
    var l = start.left
    var t = start.top
    var r = start.right
    var b = start.bottom
    fun top() { t = (start.top + dy).coerceIn(0f, b - MIN_H) }
    fun bottom() { b = (start.bottom + dy).coerceIn(t + MIN_H, 1f) }
    fun left() { l = (start.left + dx).coerceIn(0f, r - MIN_W) }
    fun right() { r = (start.right + dx).coerceIn(l + MIN_W, 1f) }
    when (grip) {
        Grip.TOP -> top()
        Grip.BOTTOM -> bottom()
        Grip.LEFT -> left()
        Grip.RIGHT -> right()
        Grip.TOP_LEFT -> { top(); left() }
        Grip.TOP_RIGHT -> { top(); right() }
        Grip.BOTTOM_LEFT -> { bottom(); left() }
        Grip.BOTTOM_RIGHT -> { bottom(); right() }
        Grip.MOVE -> {
            val mx = dx.coerceIn(-start.left, 1f - start.right)
            val my = dy.coerceIn(-start.top, 1f - start.bottom)
            l = start.left + mx; r = start.right + mx; t = start.top + my; b = start.bottom + my
        }
        Grip.NEW -> {
            val ax = (from.x / w).coerceIn(0f, 1f)
            val ay = (from.y / h).coerceIn(0f, 1f)
            val bx = (to.x / w).coerceIn(0f, 1f)
            val by = (to.y / h).coerceIn(0f, 1f)
            l = minOf(ax, bx); r = maxOf(ax, bx); t = minOf(ay, by); b = maxOf(ay, by)
        }
    }
    return RoiRect(l, t, r, b)
}

private fun pct(f: Float) = String.format(java.util.Locale.US, "%.1f%%", f * 100f)

// ---------------------------------------------------------------------------- several regions

/** Where region [n] is on the picture, in a word; a number after it where another one has the same. */
internal fun regionName(all: List<Regions.Span>, n: Int): String {
    fun word(k: Int) = when {
        all[k].middle < 0.4f -> "أعلى"
        all[k].middle > 0.6f -> "أسفل"
        else -> "وسط"
    }
    val w = word(n)
    val before = (0 until n).count { word(it) == w }
    return if (before == 0) w else "$w ${before + 1}"
}

/**
 * 3.0.51: the regions of the video: the subtitles' own, and any other place that has lines of its own — a second
 * character talking at the top while the first talks at the bottom. The one chosen here is the one being set on the
 * picture, on the rulers and by the ready-made places.
 */
@Composable
private fun RegionTabs(vm: MainViewModel) {
    val all = vm.regions.map { it.normalized() }
    val spans = all.map { it.span() }
    val several = all.size > 1
    Column(
        Modifier.fillMaxWidth().glassCard(RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (several) Segmented(spans.indices.map { it to "${it + 1} · ${regionName(spans, it)}" }, vm.regionAt) { vm.selectRegion(it) }
        RowSpaced {
            if (all.size < Regions.MAX) RegionButton(Icons.Filled.Add, "إضافة منطقة", Modifier.weight(1f)) { vm.addRegion() }
            if (several) RegionButton(Icons.Filled.Delete, "حذف المنطقة ${vm.regionAt + 1}", Modifier.weight(1f)) { vm.removeRegion(vm.regionAt) }
        }
        if (spans.indices.any { Regions.atTop(spans, it) }) SwitchRow(
            "إظهار سطور الأعلى في أعلى الشاشة",
            "يُكتب معها الرمز \u2066{\\an8}\u2069 الذي تفهمه أغلب المشغلات. أوقفه إن كان مشغلك يعرضه نصًا.",
            vm.topAtTop
        ) { vm.chooseTopAtTop(it) }
        val crossed = all.indices.any { a -> all.indices.any { b -> a < b && overlap(all[a], all[b]) } }
        when {
            crossed -> Text(
                "منطقتان متداخلتان: أبعد إحداهما عن الأخرى، فالسطر الواقع فيهما معًا يُقرأ مرتين وقد يتكرر في الملف.",
                style = MaterialTheme.typography.bodySmall, color = Amber.ink
            )
            several && vm.darkText -> Text(
                "مع خيار «نص داكن على خلفية فاتحة» تُقرأ المنطقة 1 وحدها.",
                style = MaterialTheme.typography.bodySmall, color = Amber.ink
            )
            several -> Hint("لكل منطقة توقيتها المستقل: سطر شخصية ثانوية في الأعلى لا يقطع سطر الشخصية الرئيسية في الأسفل، ويجتمعان في ملف واحد. وفي المنطقة الإضافية لا تُحسب الشعارات على جانبي الصورة سطورًا. اضغط على منطقة في الصورة لضبطها.")
            else -> Hint("تظهر في بعض الحلقات سطور لشخصية ثانوية في أعلى الفيديو أثناء الترجمة الأساسية. أضف لها منطقة ليُستخرج كل منهما بتوقيته.")
        }
    }
}

/** Two regions share a strip of the picture (more than their edges touching). */
private fun overlap(a: RoiRect, b: RoiRect): Boolean =
    minOf(a.bottom, b.bottom) - maxOf(a.top, b.top) > 0.01f && minOf(a.right, b.right) - maxOf(a.left, b.left) > 0.01f

@Composable
private fun RegionButton(icon: ImageVector, text: String, modifier: Modifier, onClick: () -> Unit) {
    LiquidButton(onClick = onClick, material = GlassMaterial.Clear, minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), modifier = modifier) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(text, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------- the region in numbers

/**
 * Where the top and bottom edges are (% of the height and video px). 3.0.29: each set on a ruler — a
 * finger drags it as far and as finely as it likes (a whole ruler's width moves the edge 12 % of the
 * height, a tick every half per cent felt in the hand); no arrows to press again and again.
 */
@Composable
private fun RegionReadout(vm: MainViewModel) {
    val r = vm.roi.normalized()
    val videoH = vm.videoInfo?.height ?: 0
    fun set(top: Boolean, to: Float, persist: Boolean) {
        val now = vm.roi.normalized()
        val n = if (top) now.copy(top = to.coerceIn(0f, now.bottom - MIN_H))
        else now.copy(bottom = to.coerceIn(now.top + MIN_H, 1f))
        vm.setRoi(n, persist)
    }
    Column(Modifier.fillMaxWidth().glassCard(RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EdgeRuler("الحد العلوي", r.top, videoH, onMove = { set(true, it, false) }, onDone = { set(true, it, true) })
        EdgeRuler("الحد السفلي", r.bottom, videoH, onMove = { set(false, it, false) }, onDone = { set(false, it, true) })
    }
}

@Composable
private fun EdgeRuler(label: String, at: Float, videoH: Int, onMove: (Float) -> Unit, onDone: (Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val value by rememberUpdatedState(at)
    var active by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(92.dp)) {
            Text(swashTitle(label), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Text("⁦" + pct(at) + "⁩", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (active) scheme.primary else scheme.onSurface, maxLines = 1)
            if (videoH > 0) Text("⁦${(at * videoH).roundToInt()} px⁩", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        // a ruler of the edge's place, in half per cents
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.onSurface.copy(alpha = if (active) 0.10f else 0.06f))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            active = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            var v = value
                            var lastTick = (v * 200).roundToInt()
                            val perPx = 0.12f / size.width.coerceAtLeast(1)
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) break
                                val dx = c.positionChange().x
                                if (dx != 0f) {
                                    c.consume()
                                    // the ruler follows the finger: pulled left, a lower edge comes to the middle mark
                                    v = (v - dx * perPx).coerceIn(0f, 1f)
                                    onMove(v)
                                    val tick = (v * 200).roundToInt()
                                    if (tick != lastTick) { lastTick = tick; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                }
                            }
                            onDone(v)
                            active = false
                        }
                    }
            ) {
                val cx = size.width / 2
                val step = size.width / 0.12f * 0.005f   // px between ticks of 0.5 %
                val first = ((at * 200f) - (cx / step)).toInt() - 1
                val count = (size.width / step).toInt() + 3
                for (k in 0..count) {
                    val tick = first + k
                    if (tick < 0 || tick > 200) continue
                    // the values grow to the right; the ruler moves with the finger
                    val x = cx + (tick / 200f - at) * (size.width / 0.12f)
                    val major = tick % 10 == 0
                    val h = if (major) size.height * 0.42f else size.height * 0.22f
                    drawLine(
                        scheme.onSurfaceVariant.copy(alpha = if (major) 0.7f else 0.35f),
                        Offset(x, size.height / 2 - h / 2), Offset(x, size.height / 2 + h / 2),
                        (if (major) 1.6.dp else 1.dp).toPx(), StrokeCap.Round
                    )
                }
                // the edge's place, fixed in the middle
                drawLine(if (active) scheme.primary else Amber, Offset(cx, 6.dp.toPx()), Offset(cx, size.height - 6.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun Presets(vm: MainViewModel) {
    fun apply(r: RoiRect) = vm.setRoi(r, persist = true)
    // 3.0.54: all of them in view, on as many lines as they need (the last ones ran past the screen's edge)
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { apply(RoiRect(0.02f, 0.70f, 0.98f, 0.98f)) }, label = { Text("أسفل 30%") })
        AssistChip(onClick = { apply(RoiRect(0.05f, 0.78f, 0.95f, 0.98f)) }, label = { Text("أسفل 20%") })
        AssistChip(onClick = { apply(RoiRect(0.02f, 0.55f, 0.98f, 0.98f)) }, label = { Text("أسفل 45%") })
        AssistChip(onClick = { apply(RoiRect(0.02f, 0.02f, 0.98f, 0.28f)) }, label = { Text("أعلى الشاشة") })
        AssistChip(onClick = { apply(RoiRect(0f, 0f, 1f, 1f)) }, label = { Text("الإطار كامل") })
    }
}

// ---------------------------------------------------------------------------- the video's time

/** The hand on the video's time, with the frames around it, for as long as the screen is shown. [across]: the strip's width. */
@Composable
private fun rememberTimeHand(vm: MainViewModel, slot: PlayerSlot?, across: Dp): TimeHand {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val uri = vm.video?.uri
    val info = vm.videoInfo
    val frames: NearFrames? = vm.framesForTest ?: remember(uri) {
        if (uri == null || android.os.Build.FINGERPRINT.contains("robolectric")) null
        else {
            // as many frames as the strip shows when it is open, and some on either side; as large as this phone has room for
            val most = (across.value / 5f * 1.35f).roundToInt().coerceIn(96, 260)
            val memory = android.app.ActivityManager.MemoryInfo().also { (ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }.totalMem
            val bytes = when { memory >= 7e9 -> 96e6; memory >= 5e9 -> 72e6; memory >= 3.3e9 -> 44e6; else -> 24e6 }
            val shape = if (info != null && info.height > 0) info.width.toDouble() / info.height else 16.0 / 9
            FrameReel(ctx.applicationContext, uri, most, kotlin.math.sqrt(bytes / most / 2 * shape).toInt().coerceIn(288, 960))
        }
    }
    if (frames is FrameReel) {
        DisposableEffect(frames) { onDispose { frames.close() } }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { frames.pause() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { slot?.player?.pause() }
    return remember(slot, frames) {
        TimeHand(
            scope, slot, frames,
            stands = { slot?.player?.takeIf { it.loaded }?.let { (it.position * 1e6).roundToLong() } ?: vm.previewTimeUs },
            still = { vm.loadPreview(it) },
            felt = { strong -> view.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK) }
        ).also { vm.handForTest = it }
    }
}

/**
 * What follows what, on this screen. The player first; when its first picture is there, the detector's frame, the strip's
 * pictures and the frames around, one after another: opened all together, each made the others wait. And whenever the video
 * rests on a frame, that frame is read for the red mask (the text the detector sees).
 */
@Composable
private fun RoiEffects(vm: MainViewModel, slot: PlayerSlot?, hand: TimeHand) {
    val p = slot?.player
    val info = vm.videoInfo
    val length = info?.durationUs?.takeIf { it > 0 } ?: ((p?.duration ?: 0.0) * 1e6).toLong()
    SideEffect { hand.length = length; hand.frame = info?.frameUs ?: 41_708L }
    // kept for the next time once it has gone: nothing of the video is held meanwhile
    val here = LocalTabShown.current
    LaunchedEffect(here, hand) { vm.regionShown(here); if (!here) hand.leaves() }
    // no player to be had on this device: the frame the detector is given, alone
    val none = here && (slot == null || slot.problem != null)
    if (p == null) LaunchedEffect(hand, none) { if (none && vm.preview == null) vm.loadPreview(vm.previewTimeUs) }
    else {
        LaunchedEffect(p, p.loaded, info) {
            if (!p.loaded) return@LaunchedEffect
            hand.opened()
            // opened before it was known how long the video is: to the place it begins at here
            if (!hand.busy && p.position < 0.05 && vm.previewTimeUs > 100_000) p.seek(vm.previewTimeUs / 1e6)
        }
        LaunchedEffect(p, hand) { snapshotFlow { p.settled && !hand.held && hand.busy }.collect { if (it) hand.landed() } }
        LaunchedEffect(p, hand) {
            snapshotFlow { if (p.begun && p.paused && p.settled && !hand.busy) (p.position * 1e6).roundToLong() else null }.collectLatest { t ->
                if (t == null) return@collectLatest
                if (vm.preview == null || abs(t - vm.previewTimeUs) > 20_000) {
                    delay(260)
                    vm.loadPreview(t)
                    delay(200)
                    snapshotFlow { vm.previewLoading }.first { !it }
                } else delay(500)
                // the strip's own pictures first, which are seen already
                withTimeoutOrNull(4_000) { snapshotFlow { vm.filmstrip.isNotEmpty() && vm.filmstrip.none { it == null } }.first { it } }
                // for the buttons, and for a finger that comes: the frames about this one
                hand.frames?.want(t, t - 1_000_000, t + 1_000_000)
            }
        }
    }
    // the strip's pictures: when the video is on the screen, or cannot be
    var begun by remember(p, here) { mutableStateOf(false) }
    LaunchedEffect(p, none) {
        if (p == null && !none) return@LaunchedEffect
        if (p != null) withTimeoutOrNull(2_500) { snapshotFlow { p.begun || p.error != null }.first { it } }
        begun = true
    }
    val frames = hand.frames
    LaunchedEffect(begun, vm.video, length, frames?.failed) { if (begun && length > 0) vm.loadFilmstrip(STRIP, frames as? FrameReel) }
}

/** Pictures on the strip. */
internal const val STRIP = 8

/**
 * The video's time under its picture: where it is and how long it is, the strip, and the buttons. [oneRow]: on a phone on its
 * side and on a tablet the buttons stand between the two times, over the strip, so the hand on it hides none of them.
 */
@Composable
private fun TimePanel(vm: MainViewModel, slot: PlayerSlot?, hand: TimeHand, oneRow: Boolean) {
    val player = slot?.player
    // a player is here, or on its way: its button has its place from the start
    val plays = slot != null && slot.problem == null
    val ready = !plays || player?.loaded == true
    val clock: @Composable () -> Unit = { HandClock(hand) }
    val end: @Composable () -> Unit = {
        // open to a few seconds, the strip says so where the video's length stood
        AnimatedContent(hand.fine, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) }, contentAlignment = Alignment.CenterEnd, label = "timeEnd") { fine ->
            if (fine) Text(
                "إطار بإطار", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                modifier = Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp)
            )
            else Text(
                videoClock(hand.length / 1e6).substringBefore('.'), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
            )
        }
    }
    val buttons: @Composable () -> Unit = {
        val m = DeckMetrics.Roomy
        val ink = MaterialTheme.colorScheme.onSurface
        Row(
            Modifier.liquidDeckSurface(RoundedCornerShape(50), light = false).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(m.gap), verticalAlignment = Alignment.CenterVertically
        ) {
            DeckButton(AppIcons.Back5, "تراجع 5 ثوانٍ", m, ink, ready, repeats = true) { hand.skip(-5_000_000) }
            DeckButton(AppIcons.FrameBack, "الإطار السابق", m, ink, ready, repeats = true) { hand.step(false) }
            if (plays) LiquidButton(
                onClick = { player?.let { if (it.paused) hand.plays(); it.togglePause() } }, enabled = ready, material = GlassMaterial.Tinted,
                tint = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                minHeight = m.play, contentPadding = PaddingValues(0.dp), modifier = Modifier.padding(horizontal = 4.dp).size(m.play)
            ) { val still = player?.paused != false; Icon(if (still) AppIcons.Play else AppIcons.Pause, if (still) "تشغيل" else "إيقاف مؤقت", Modifier.size(m.playGlyph)) }
            DeckButton(AppIcons.FrameNext, "الإطار التالي", m, ink, ready, repeats = true) { hand.step(true) }
            DeckButton(AppIcons.On5, "تقدم 5 ثوانٍ", m, ink, ready, repeats = true) { hand.skip(5_000_000) }
        }
    }
    LaunchedEffect(hand.fine) { if (hand.fine && !vm.s.knowsFineTime) { vm.s.knowsFineTime = true } }
    // time runs from the left to the right, as on every player
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth()) {
            if (oneRow) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { clock() }
                    buttons()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { end() }
                }
                TimeStrip(hand, vm.filmstrip, high = 46.dp)
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { clock() }
                    end()
                }
                TimeStrip(hand, vm.filmstrip)
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { buttons() }
            }
        }
    }
    // told once, until the strip has been opened a first time
    var told by remember { mutableStateOf(!vm.s.knowsFineTime) }
    LaunchedEffect(hand.fine) { if (hand.fine) told = false }
    AnimatedVisibility(told, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        Hint("اضغط مطولًا على الشريط لتتحرك إطارًا بإطار.", Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp, end = 4.dp))
    }
}

/** The time of the frame shown; recomposed alone. */
@Composable
private fun HandClock(hand: TimeHand) {
    val color = MaterialTheme.colorScheme.primary
    val t = videoClock(hand.shown / 1e6)
    val cut = t.lastIndexOf('.')
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(t.substring(0, cut))
            pushStyle(androidx.compose.ui.text.SpanStyle(color = color.copy(alpha = 0.66f), fontSize = 14.sp))
            append(t.substring(cut))
            pop()
        },
        color = color, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    )
}

// ---------------------------------------------------------------------------- the detector

@Composable
private fun DetectorCard(vm: MainViewModel) {
    var bright by remember { mutableFloatStateOf(vm.brightThreshold.toFloat()) }
    var contrast by remember { mutableFloatStateOf(vm.contrastDelta.toFloat()) }
    SectionCard("كاشف النص", "", icon = AppIcons.Scan) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ok = vm.textDetected()
            Text(
                if (ok) "رُصد نص في هذا الإطار" else "لا يوجد نص واضح في هذا الإطار",
                color = if (ok) Good.ink else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
            )
            Text(Words.ltr("${Words.num(vm.maskCount)} px"), style = MaterialTheme.typography.labelMedium)
        }
        SwitchRow("إظهار القناع الأحمر", null, vm.showMask) { vm.showMask = it }
        SliderRow("حد سطوع النص", "${bright.roundToInt()}", bright, 90f..240f, 0,
            onChange = { bright = it }, onDone = { vm.setMaskParams(bright = bright.roundToInt()) })
        SliderRow("تباين الحدود", "${contrast.roundToInt()}", contrast, 20f..150f, 0,
            onChange = { contrast = it }, onDone = { vm.setMaskParams(contrast = contrast.roundToInt()) })
        SwitchRow("نص داكن على خلفية فاتحة", "نادر — فعّله فقط إن كانت الترجمة سوداء", vm.darkText) {
            vm.setMaskParams(dark = it)
        }
        Hint("انقل الوقت إلى لحظة فيها ترجمة: يجب أن تغطي البكسلات الحمراء حروف الترجمة فقط. الافتراضي (150 / 60) مناسب للترجمة البيضاء والصفراء والرمادية ذات الحدود أو الظل. لا يلزم أن تكون كل الحروف حمراء — الأهم ألا تكون الخلفية حمراء.")
    }
}
