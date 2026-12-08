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
    val ed = vm.editor
    val player = slot.player
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
        VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
        if (player != null) {
            val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
            SeekBar(
                position = { ui.scrub ?: player.position }, duration = player.duration,
                entries = entries,
                enabled = player.loaded,
                onScrub = { t -> ui.scrub = t; if (t != null) player.seek(t, exact = false) },
                onSeek = { player.seek(it) },
                current = ed.playing
            )
            TransportRow(vm, player, { ui.scrub }, compact, onFullscreen = { ui.controls = true; ed.fullscreen = true })
            LineActions(vm, player)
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
                onTap = { if (full) ui.controls = !ui.controls else player?.togglePause() }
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

/** The clock, a line back, a frame back, play / pause, a frame forward, a line forward, the speed, the whole screen. */
@Composable
private fun TransportRow(vm: MainViewModel, player: MpvPlayer, scrub: () -> Double?, compact: Boolean, onFullscreen: () -> Unit, light: Boolean = false) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var speedMenu by remember { mutableStateOf(false) }
    val ink = if (light) Color.White else scheme.onSurface
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomy = maxWidth >= 380.dp && !compact
            val small = if (compact) 34.dp else 38.dp
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    VideoClock({ scrub() ?: player.position }, ink)
                    Text(videoClock(player.duration).substringBeforeLast('.'), color = ink.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (roomy) TransportButton(AppIcons.LineBack, "السطر السابق", player.loaded, size = small) {
                        ed.neighbourCue(false)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
                    }
                    TransportButton(AppIcons.FrameBack, "إطار للخلف", player.loaded, size = small) { player.frameStep(false) }
                    TransportButton(
                        if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت",
                        player.loaded, main = true, size = if (compact) 42.dp else 46.dp
                    ) { player.togglePause() }
                    TransportButton(AppIcons.FrameNext, "إطار للأمام", player.loaded, size = small) { player.frameStep(true) }
                    if (roomy) TransportButton(AppIcons.LineNext, "السطر التالي", player.loaded, size = small) {
                        ed.neighbourCue(true)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
                    }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        TextButton(onClick = { speedMenu = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text("${fmt(player.speed)}×", color = if (light) Color.White else scheme.primary, fontWeight = FontWeight.Bold)
                        }
                        DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                            listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0).forEach { s ->
                                DropdownMenuItem(text = { Text("${fmt(s)}×") }, onClick = { speedMenu = false; player.changeSpeed(s) })
                            }
                        }
                    }
                    TransportButton(if (ed.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
                        if (ed.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة", size = small) {
                        if (ed.fullscreen) ed.fullscreen = false else onFullscreen()
                    }
                }
            }
        }
    }
}

/** With a line open: its start and end at the video's place, and the line played (its span, then a pause). */
@Composable
private fun LineActions(vm: MainViewModel, player: MpvPlayer) {
    val ed = vm.editor
    val i = ed.selected ?: return
    val cue = ed.cues.getOrNull(i) ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LineAction(AppIcons.SetStart, "ضبط البداية", player.loaded, Modifier.weight(1f)) { ed.setStartAt(i, (player.position * 1000).toLong()) }
        LineAction(AppIcons.Play, "تشغيل السطر", player.loaded, Modifier.weight(1f)) { player.playSpan(cue.e.startMs, cue.e.endMs) }
        LineAction(AppIcons.SetEnd, "ضبط النهاية", player.loaded, Modifier.weight(1f)) { ed.setEndAt(i, (player.position * 1000).toLong()) }
    }
}

@Composable
private fun LineAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier.height(38.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
        Icon(icon, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.5.sp, maxLines = 1)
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
    BackHandler(enabled = LocalTabShown.current) { ed.fullscreen = false }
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
                    val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
                    SeekBar(
                        position = { ui.scrub ?: p.position }, duration = p.duration,
                        entries = entries,
                        enabled = p.loaded,
                        onScrub = { t -> ui.scrub = t; if (t != null) p.seek(t, exact = false) },
                        onSeek = { p.seek(it) },
                        current = ed.playing
                    )
                    TransportRow(vm, p, { ui.scrub }, compact = false, onFullscreen = {}, light = true)
                    LineActions(vm, p)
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
