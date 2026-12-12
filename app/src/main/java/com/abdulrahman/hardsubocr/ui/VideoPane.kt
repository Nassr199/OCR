package com.abdulrahman.hardsubocr.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import com.abdulrahman.hardsubocr.ui.theme.Amber
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/**
 * 3.0.29: what the editor's player shares between its parts: the finger's place on the seek bar while
 * it drags, whether the full screen shows its controls, and where the picture's place is laid out.
 * The picture itself is one view for the editor's whole life ([VideoLayer]): going full screen and back
 * moves it — it is never made again, so mpv never changes surface (which stalled it on the emulator).
 */
@Stable
class EditorPlayerUi {
    var scrub by mutableStateOf<Double?>(null)
    var controls by mutableStateOf(true)
    /** The editor's box and the picture's place in it, in root coordinates. */
    var origin by mutableStateOf(Offset.Zero)
    var spot by mutableStateOf<Rect?>(null)
}

/**
 * 3.0.28: the video in the editor (Subtitle Edit's video player, on mpv). 3.0.29: the place the picture
 * takes (drawn there by [VideoLayer]), the seek bar that moves the picture with the finger and carries
 * the lines as marks, the transport and the whole screen; with a line open, «set start», «set end» at
 * the video's place and «play line».
 *
 * 3.0.36: the controls are one deck under the picture: the timeline with its two clocks, the transport
 * centred, and what can be done at the video's place — with a line open its start, its end, playing it
 * and a sync point; with none, a new line there (Subtitle Edit's «insert new subtitle at video position»).
 * Lines past the video's end are said, not drawn outside the bar.
 */
@Composable
fun VideoPane(
    vm: MainViewModel,
    slot: PlayerSlot,
    ui: EditorPlayerUi,
    modifier: Modifier = Modifier,
    videoModifier: Modifier = Modifier,
    compact: Boolean = false,
    fill: Boolean = false
) {
    val player = slot.player
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
        VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
        if (player != null) {
            val scheme = MaterialTheme.colorScheme
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = if (isDarkScheme()) 0.62f else 0.78f))
                    .padding(horizontal = 6.dp, vertical = if (compact) 4.dp else 6.dp)
            ) {
                PlayerDeck(vm, player, ui, compact, light = false, onFullscreen = { ui.controls = true; vm.editor.fullscreen = true })
            }
        }
    }
}

/** The timeline, the transport and the line's actions: the deck under the picture, and over it on the whole screen ([light]). */
@Composable
private fun PlayerDeck(vm: MainViewModel, player: MpvPlayer, ui: EditorPlayerUi, compact: Boolean, light: Boolean, onFullscreen: () -> Unit) {
    val ed = vm.editor
    val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
    SeekBar(
        position = { ui.scrub ?: player.position }, duration = player.duration,
        entries = entries,
        enabled = player.loaded,
        onScrub = { t -> ui.scrub = t; if (t != null) player.seek(t, exact = false) },
        onSeek = { player.seek(it) },
        current = ed.playing,
        light = light
    )
    TimeRow(player, ui, entries, light)
    TransportRow(vm, player, compact, onFullscreen = onFullscreen, light = light)
    LineActions(vm, player, light)
}

/** The video's place and its length under the bar, and a word when lines start after its end. */
@Composable
private fun TimeRow(player: MpvPlayer, ui: EditorPlayerUi, entries: List<com.abdulrahman.hardsubocr.core.SubEntry>, light: Boolean) {
    val ink = if (light) Color.White else MaterialTheme.colorScheme.onSurface
    val after = remember(entries, player.duration) { linesAfterEnd(entries, player.duration) }
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoClock({ ui.scrub ?: player.position }, ink, 12.5.sp)
            Spacer(Modifier.weight(1f))
            if (after > 0) {
                // a subtitle longer than the video (or of another one): its lines past the end are not on the bar
                Text(
                    "⁨$after سطر بعد نهاية الفيديو⁩", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp).background(Amber.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Spacer(Modifier.weight(1f))
            }
            Text(
                videoClock(player.duration).substringBeforeLast('.'), color = ink.copy(alpha = 0.6f), maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontFeatureSettings = "tnum")
            )
        }
    }
}

/** The picture's place in the layout: as large as fits at the video's shape; [VideoLayer] draws the picture there. */
@Composable
private fun VideoSpot(slot: PlayerSlot, ui: EditorPlayerUi, modifier: Modifier) {
    val aspect = (slot.player?.aspect?.takeIf { it > 0f } ?: 16f / 9f).coerceIn(0.3f, 4f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w: Dp
        val h: Dp
        if (constraints.hasBoundedHeight && maxWidth / aspect > maxHeight) { h = maxHeight; w = maxHeight * aspect }
        else { w = maxWidth; h = maxWidth / aspect }
        Box(
            Modifier
                .size(w, h)
                .onGloballyPositioned { c -> if (c.isAttached) ui.spot = Rect(c.positionInRoot(), c.size.toSize()) }
        )
    }
}

/**
 * The editor's picture with the subtitle on it: one view for as long as the editor shows a video, laid
 * over the editor where [VideoSpot] is, or over the whole screen. A tap plays and stops it inline, and
 * shows or hides the controls on the whole screen.
 */
@Composable
fun VideoLayer(vm: MainViewModel, slot: PlayerSlot, look: SubtitleLook, ui: EditorPlayerUi, full: Boolean) {
    val ed = vm.editor
    val player = slot.player
    Box(
        Modifier
            .fillMaxSize()
            // the whole screen is black around the picture
            .then(if (full) Modifier.background(Color.Black) else Modifier)
            .layout { m, c ->
                val r = if (full) Rect(0f, 0f, c.maxWidth.toFloat(), c.maxHeight.toFloat())
                else ui.spot?.translate(-ui.origin) ?: Rect.Zero
                val w = r.width.roundToInt().coerceAtLeast(0)
                val h = r.height.roundToInt().coerceAtLeast(0)
                val p = m.measure(Constraints.fixed(w, h))
                layout(c.maxWidth, c.maxHeight) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
            }
    ) {
        VideoBox(slot, Modifier.fillMaxSize(), shape = if (full) RectangleShape else RoundedCornerShape(18.dp)) {
            SubtitleLayer(
                text = ed.playing?.let { ed.cues.getOrNull(it)?.e?.text },
                look = look,
                editable = player != null,
                ghost = ed.selected?.let { ed.cues.getOrNull(it)?.e?.text }?.takeIf { it.isNotBlank() } ?: "نص الترجمة يظهر هنا",
                onTap = { if (full) ui.controls = !ui.controls else player?.togglePause() },
                rtl = ed.rtlMode
            )
        }
    }
}

/** The editor's player as a whole: the video's place into the editor (for the list), and a line opened takes the video there. */
@Composable
fun PlayerEffects(vm: MainViewModel, slot: PlayerSlot, ui: EditorPlayerUi) {
    val ed = vm.editor
    val player = slot.player ?: return
    val scrubNow by androidx.compose.runtime.rememberUpdatedState(ui)
    LaunchedEffect(player) {
        snapshotFlow { if (player.loaded) ((scrubNow.scrub ?: player.position) * 1000).toLong() else null }
            .collect { ed.playheadMs = it }
    }
    DisposableEffect(player) { onDispose { ed.playheadMs = null } }
    LaunchedEffect(player, ed.selected, player.loaded) {
        val i = ed.selected ?: return@LaunchedEffect
        if (player.loaded) ed.cues.getOrNull(i)?.let { player.seek(it.e.startMs / 1000.0) }
    }
}

/**
 * The speed at the start, the whole screen at the end, and between them, centred whatever their
 * widths: a line back, a frame back, play / pause, a frame forward, a line forward (the lines only
 * where there is room).
 */
@Composable
private fun TransportRow(vm: MainViewModel, player: MpvPlayer, compact: Boolean, onFullscreen: () -> Unit, light: Boolean = false) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var speedMenu by remember { mutableStateOf(false) }
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            val roomy = maxWidth >= 360.dp && !compact
            val small = if (compact) 36.dp else 40.dp
            Box(Modifier.align(Alignment.CenterStart)) {
                Text(
                    "${fmt(player.speed)}×",
                    color = if (light) Color.White else scheme.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background((if (light) Color.White else scheme.primary).copy(alpha = 0.12f))
                        .clickable { speedMenu = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
                DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                    listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0).forEach { s ->
                        DropdownMenuItem(text = { Text("${fmt(s)}×", fontWeight = if (s == player.speed) FontWeight.Bold else null) }, onClick = { speedMenu = false; player.changeSpeed(s) })
                    }
                }
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (roomy) TransportButton(AppIcons.LineBack, "السطر السابق", player.loaded, size = small) {
                    ed.neighbourCue(false)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
                }
                TransportButton(AppIcons.FrameBack, "إطار للخلف", player.loaded, size = small) { player.frameStep(false) }
                TransportButton(
                    if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت",
                    player.loaded, main = true, size = if (compact) 46.dp else 52.dp
                ) { player.togglePause() }
                TransportButton(AppIcons.FrameNext, "إطار للأمام", player.loaded, size = small) { player.frameStep(true) }
                if (roomy) TransportButton(AppIcons.LineNext, "السطر التالي", player.loaded, size = small) {
                    ed.neighbourCue(true)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
                }
            }
            Box(Modifier.align(Alignment.CenterEnd)) {
                TransportButton(
                    if (ed.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
                    if (ed.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة", size = small
                ) { if (ed.fullscreen) ed.fullscreen = false else onFullscreen() }
            }
        }
    }
}

/**
 * What can be done at the video's place. A line open: its start and its end set there, the line
 * played (its span, then a pause), and a sync point (the line really starts here). None: a new line
 * from here.
 */
@Composable
private fun LineActions(vm: MainViewModel, player: MpvPlayer, light: Boolean) {
    val ed = vm.editor
    val i = ed.selected
    val cue = i?.let { ed.cues.getOrNull(it) }
    val here = { (player.position * 1000).toLong() }
    androidx.compose.animation.AnimatedContent(cue != null, transitionSpec = { Motion.fadeThrough() }, label = "lineActions") { open ->
        // 3.0.36: the four actions of the open line share the width (a row of pills overflowed a phone)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            if (open && i != null && cue != null) {
                LineTile(AppIcons.SetStart, "البداية هنا", player.loaded, light, Modifier.weight(1f)) { ed.setStartAt(i, here()) }
                LineTile(AppIcons.Play, "تشغيل السطر", player.loaded, light, Modifier.weight(1f)) { player.playSpan(cue.e.startMs, cue.e.endMs) }
                LineTile(AppIcons.SetEnd, "النهاية هنا", player.loaded, light, Modifier.weight(1f)) { ed.setEndAt(i, here()) }
                val pointed = ed.syncPoints.any { it.cueId == cue.id }
                LineTile(AppIcons.Sync, if (pointed) "نقطة ✓" else "نقطة مزامنة", player.loaded, light, Modifier.weight(1f), on = pointed) {
                    ed.setSyncPoint(i, here())
                    vm.message = "نقطة مزامنة: السطر ${i + 1} يبدأ عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(here())} • ${ed.syncPoints.size} نقطة (المزامنة من القائمة ⋮)"
                }
            } else {
                LineChip(AppIcons.Insert, "سطر جديد هنا", player.loaded, light) { ed.insertAt(here()) }
            }
        }
    }
}

/** One action of the open line: its icon over its name, a share of the row's width. */
@Composable
private fun LineTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    light: Boolean,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (light) Color.White else scheme.onSurface
    val tint = if (light) Color.White else scheme.primary
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = if (!enabled) 0.05f else if (on) 0.24f else 0.11f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = tint.copy(alpha = if (enabled) 1f else 0.4f))
        Spacer(Modifier.height(3.dp))
        Text(
            label, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
            color = ink.copy(alpha = if (enabled) 1f else 0.4f), maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LineChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, light: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (light) Color.White else scheme.onSurface
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background((if (light) Color.White else scheme.primary).copy(alpha = if (enabled) 0.13f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (light) Color.White else scheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ink.copy(alpha = if (enabled) 1f else 0.4f), maxLines = 1)
    }
}

/**
 * The whole screen's controls, over the picture ([VideoLayer] fills the screen; the phone's bars
 * hidden): a tap on the video shows or hides them, and they leave by themselves while it plays.
 */
@Composable
fun FullscreenControls(vm: MainViewModel, slot: PlayerSlot, ui: EditorPlayerUi) {
    val ed = vm.editor
    val player = slot.player
    TabBackHandler { ed.fullscreen = false }
    // the phone's own bars leave while the video fills the screen
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val c = window?.let { WindowCompat.getInsetsController(it, view) }
        c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { c?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(ui.controls, player?.paused, ui.scrub) {
        if (ui.controls && player?.paused == false && ui.scrub == null) { delay(3200); ui.controls = false }
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(ui.controls && player != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            val p = player ?: return@AnimatedVisibility
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 8.dp)
            ) {
                MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(onSurface = Color.White)) {
                    PlayerDeck(vm, p, ui, compact = false, light = true, onFullscreen = {})
                }
            }
        }
        AnimatedVisibility(ui.controls, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.statusBarsPadding().padding(12.dp)) {
                TransportButton(AppIcons.FullscreenExit, "خروج من ملء الشاشة") { ed.fullscreen = false }
                Spacer(Modifier.width(10.dp))
                Text(
                    "⁨${ed.videoName ?: ""}⁩", color = Color.White, fontSize = 13.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterVertically).background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/** A draggable bar between two panes: [onDrag] gets the finger's movement in px along [vertical] (true: up and down). */
@Composable
fun SplitHandle(vertical: Boolean, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier, thickness: Dp = 22.dp) {
    val scheme = MaterialTheme.colorScheme
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var active by remember { mutableStateOf(false) }
    val drag by androidx.compose.runtime.rememberUpdatedState(onDrag)
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .then(if (vertical) Modifier.fillMaxWidth().height(thickness) else Modifier.width(thickness).fillMaxHeight())
            .pointerInputDrag(vertical, rtl, onStart = { active = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) },
                onDrag = { drag(it) }, onEnd = { active = false; done() }),
        contentAlignment = Alignment.Center
    ) {
        val c = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f)
        Box(
            Modifier
                .then(if (vertical) Modifier.size(width = if (active) 56.dp else 40.dp, height = 5.dp) else Modifier.size(width = 5.dp, height = if (active) 56.dp else 40.dp))
                .background(c, RoundedCornerShape(50))
        )
    }
}

private fun Modifier.pointerInputDrag(vertical: Boolean, rtl: Boolean, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit): Modifier =
    this.then(
        Modifier.pointerInput(vertical, rtl) {
            detectDragGestures(
                onDragStart = { onStart() },
                onDragEnd = { onEnd() },
                onDragCancel = { onEnd() }
            ) { change, amount ->
                change.consume()
                onDrag(if (vertical) amount.y else if (rtl) -amount.x else amount.x)
            }
        }
    )

private fun fmt(s: Double): String = if (s == s.toLong().toDouble()) s.toLong().toString() else s.toString()
