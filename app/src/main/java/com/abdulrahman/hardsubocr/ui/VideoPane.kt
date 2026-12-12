package com.abdulrahman.hardsubocr.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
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
 * 3.0.36: the controls are one deck under the picture, the same on a phone upright, on its side and on
 * the whole screen: the timeline with its two clocks; one row with the speed, the transport centred, a
 * new line at the video's place (Subtitle Edit's «insert new subtitle at video position») and the whole
 * screen; and, only while a line is open, its start and end set there, playing it and a sync point.
 * Lines past the video's end are said, not drawn outside the bar. [controls] off: the deck folds away.
 */
@Composable
fun VideoPane(
    vm: MainViewModel,
    slot: PlayerSlot,
    ui: EditorPlayerUi,
    modifier: Modifier = Modifier,
    videoModifier: Modifier = Modifier,
    compact: Boolean = false,
    fill: Boolean = false,
    controls: Boolean = true
) {
    val player = slot.player
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
        VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
        if (player != null) androidx.compose.animation.AnimatedVisibility(controls, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            val scheme = MaterialTheme.colorScheme
            val dark = isDarkScheme()
            // 3.0.39: one console under the picture: a hairline round it, the page's own surface a step up
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = if (dark) 0.7f else 0.82f))
                    .border(androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = if (dark) 0.45f else 0.6f)), RoundedCornerShape(20.dp))
                    .padding(horizontal = 6.dp, vertical = if (compact) 4.dp else 6.dp)
            ) {
                PlayerDeck(vm, player, ui, compact, light = false, onFullscreen = { ui.controls = true; vm.editor.fullscreen = true })
            }
        }
    }
}

/**
 * The deck under the picture, and over it on the whole screen ([light]).
 *
 * 3.0.39, redrawn as one console on a grid of 4 dp, the same parts at every size:
 * - the timeline between the video's clock (its milliseconds quieter) and its length;
 * - the transport — a line back, a frame back, play / pause (the one filled button), a frame forward, a
 *   line forward — centred, with the speed on one side and a new line here and the whole screen on the
 *   other, every button the same plain round size;
 * - while a line is open, its four actions as one segmented strip (icon and name on one line).
 * A wide deck (a tablet, the whole screen on a phone on its side) lays the transport, the timeline and
 * the tools in a single row, as an editing program's transport bar; a narrow one (beside the lines) is
 * tighter. A subtitle running past the video's end says so in a line of its own.
 */
@Composable
private fun PlayerDeck(vm: MainViewModel, player: MpvPlayer, ui: EditorPlayerUi, compact: Boolean, light: Boolean, onFullscreen: () -> Unit) {
    val ed = vm.editor
    val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
    val ink = if (light) Color.White else MaterialTheme.colorScheme.onSurface
    val accent = if (light) Color.White else MaterialTheme.colorScheme.primary
    val after = remember(entries, player.duration) { linesAfterEnd(entries, player.duration) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        val wide = width >= 620.dp
        val tight = !wide && (compact || width < 360.dp)
        val m = if (tight) DeckMetrics.Tight else if (wide) DeckMetrics.Wide else DeckMetrics.Regular
        Column(verticalArrangement = Arrangement.spacedBy(m.rowGap)) {
            val seek: @Composable (Modifier) -> Unit = { mod ->
                SeekBar(
                    position = { ui.scrub ?: player.position }, duration = player.duration,
                    entries = entries,
                    enabled = player.loaded,
                    onScrub = { t -> ui.scrub = t; if (t != null) player.seek(t, exact = false) },
                    onSeek = { player.seek(it) },
                    modifier = mod,
                    current = ed.playing,
                    light = light
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (wide) {
                    // one row: the transport, the timeline between its clocks, the tools
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Transport(vm, player, m, ink, accent, lines = true)
                        Spacer(Modifier.width(12.dp))
                        TimeCode({ ui.scrub ?: player.position }, accent, m)
                        Spacer(Modifier.width(8.dp))
                        seek(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Length(player.duration, ink, m)
                        Spacer(Modifier.width(12.dp))
                        SpeedChip(player, accent, m)
                        Spacer(Modifier.width(m.gap))
                        DeckTools(vm, player, m, ink, onFullscreen)
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TimeCode({ ui.scrub ?: player.position }, accent, m)
                        Spacer(Modifier.width(8.dp))
                        seek(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Length(player.duration, ink, m)
                    }
                    // the transport in the middle whatever its sides: both sides as wide
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val side = m.button * 2 + m.gap
                        Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) { SpeedChip(player, accent, m) }
                        Spacer(Modifier.weight(1f))
                        Transport(vm, player, m, ink, accent, lines = width >= m.button * 4 + m.play + m.gap * 4 + side * 2 + 16.dp)
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.width(side), contentAlignment = Alignment.CenterEnd) { DeckTools(vm, player, m, ink, onFullscreen) }
                    }
                }
            }
            if (after > 0) {
                // a subtitle longer than the video (or of another one): its lines past the end are not on the bar
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "$after سطر بعد نهاية الفيديو", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        modifier = Modifier
                            .background(Amber.copy(alpha = 0.14f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                    )
                }
            }
            LineStrip(vm, player, m, ink, accent, wide)
        }
    }
}

/** The deck's sizes: one set per width, on a 4 dp grid. */
private enum class DeckMetrics(val button: Dp, val glyph: Dp, val play: Dp, val playGlyph: Dp, val gap: Dp, val rowGap: Dp, val strip: Dp, val clock: androidx.compose.ui.unit.TextUnit) {
    Tight(34.dp, 20.dp, 42.dp, 24.dp, 2.dp, 2.dp, 32.dp, 11.5.sp),
    Regular(38.dp, 22.dp, 46.dp, 26.dp, 4.dp, 4.dp, 36.dp, 12.5.sp),
    Wide(38.dp, 22.dp, 44.dp, 24.dp, 4.dp, 6.dp, 36.dp, 13.sp)
}

/** The video's clock: hours, minutes and seconds, the milliseconds quieter. */
@Composable
private fun TimeCode(seconds: () -> Double, color: Color, m: DeckMetrics) {
    val t = videoClock(seconds())
    val cut = t.lastIndexOf('.')
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(t.substring(0, cut))
            pushStyle(androidx.compose.ui.text.SpanStyle(color = color.copy(alpha = 0.6f), fontSize = m.clock * 0.86f))
            append(t.substring(cut))
            pop()
        },
        color = color, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontSize = m.clock, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    )
}

/** The video's length, quiet. */
@Composable
private fun Length(seconds: Double, ink: Color, m: DeckMetrics) {
    Text(
        videoClock(seconds).substringBeforeLast('.'), color = ink.copy(alpha = 0.55f), maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontSize = m.clock * 0.92f, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    )
}

/** One round button of the deck: plain, the same size everywhere; [on] marks a state that is on. */
@Composable
private fun DeckButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    m: DeckMetrics,
    ink: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    androidx.compose.material3.IconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(m.button),
        colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(contentColor = ink, disabledContentColor = ink.copy(alpha = 0.32f))
    ) { Icon(icon, label, Modifier.size(m.glyph)) }
}

/** A line back, a frame back, play / pause, a frame forward, a line forward ([lines]: the two line buttons). */
@Composable
private fun Transport(vm: MainViewModel, player: MpvPlayer, m: DeckMetrics, ink: Color, accent: Color, lines: Boolean) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(m.gap), verticalAlignment = Alignment.CenterVertically) {
        if (lines) DeckButton(AppIcons.LineBack, "السطر السابق", m, ink, player.loaded) {
            ed.neighbourCue(false)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
        }
        DeckButton(AppIcons.FrameBack, "إطار للخلف", m, ink, player.loaded) { player.frameStep(false) }
        val onLight = accent == Color.White
        androidx.compose.material3.FilledIconButton(
            onClick = { player.togglePause() }, enabled = player.loaded, modifier = Modifier.size(m.play),
            colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                containerColor = if (onLight) Color.White else scheme.primary,
                contentColor = if (onLight) Color.Black else scheme.onPrimary,
                disabledContainerColor = (if (onLight) Color.White else scheme.primary).copy(alpha = 0.35f),
                disabledContentColor = (if (onLight) Color.Black else scheme.onPrimary).copy(alpha = 0.7f)
            )
        ) {
            Icon(if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت", Modifier.size(m.playGlyph))
        }
        DeckButton(AppIcons.FrameNext, "إطار للأمام", m, ink, player.loaded) { player.frameStep(true) }
        if (lines) DeckButton(AppIcons.LineNext, "السطر التالي", m, ink, player.loaded) {
            ed.neighbourCue(true)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
        }
    }
}

/** The speed, as a small outlined chip; a touch lists the speeds. */
@Composable
private fun SpeedChip(player: MpvPlayer, accent: Color, m: DeckMetrics) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Text(
            "${fmt(player.speed)}×",
            color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
            modifier = Modifier
                .widthIn(min = m.button + 6.dp)
                .height(m.button - 8.dp)
                .clip(RoundedCornerShape(50))
                .border(androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f)), RoundedCornerShape(50))
                .background(accent.copy(alpha = 0.08f))
                .clickable { menu = true }
                .wrapContentHeight(Alignment.CenterVertically)
                .padding(horizontal = 8.dp)
        )
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0).forEach { s ->
                DropdownMenuItem(text = { Text("${fmt(s)}×", fontWeight = if (s == player.speed) FontWeight.Bold else null) }, onClick = { menu = false; player.changeSpeed(s) })
            }
        }
    }
}

/** A new line at the video's place (Subtitle Edit's «insert new subtitle at video position») and the whole screen. */
@Composable
private fun DeckTools(vm: MainViewModel, player: MpvPlayer, m: DeckMetrics, ink: Color, onFullscreen: () -> Unit) {
    val ed = vm.editor
    Row(horizontalArrangement = Arrangement.spacedBy(m.gap), verticalAlignment = Alignment.CenterVertically) {
        DeckButton(AppIcons.Insert, "سطر جديد هنا", m, ink, player.loaded) {
            val at = (player.position * 1000).toLong()
            ed.insertAt(at)
            vm.message = "سطر جديد عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}"
        }
        DeckButton(
            if (ed.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
            if (ed.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة", m, ink
        ) { if (ed.fullscreen) ed.fullscreen = false else onFullscreen() }
    }
}

/**
 * With a line open, what can be done to it at the video's place, as one segmented strip: its start
 * and its end set there, the line played (its span, then a pause), and a sync point (the line really
 * starts here). Shown only while a line is open; on a wide deck the strip keeps to the middle.
 */
@Composable
private fun LineStrip(vm: MainViewModel, player: MpvPlayer, m: DeckMetrics, ink: Color, accent: Color, wide: Boolean) {
    val ed = vm.editor
    val i = ed.selected
    val cue = i?.let { ed.cues.getOrNull(it) }
    val here = { (player.position * 1000).toLong() }
    androidx.compose.animation.AnimatedVisibility(cue != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        // the line shown while it folds away
        var last by remember { mutableStateOf(cue) }
        if (cue != null) last = cue
        val c = cue ?: last ?: return@AnimatedVisibility
        val k = i ?: ed.cues.indexOfFirst { it.id == c.id }
        val tight = m == DeckMetrics.Tight
        val pointed = ed.syncPoints.any { it.cueId == c.id }
        Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .then(if (wide) Modifier.widthIn(max = 560.dp) else Modifier)
                    .fillMaxWidth()
                    .height(m.strip)
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.1f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val segs: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>> = listOf(
                    Triple(AppIcons.SetStart, if (tight) "البداية" else "البداية هنا", { if (k >= 0) ed.setStartAt(k, here()) }),
                    Triple(AppIcons.Play, if (tight) "تشغيل" else "تشغيل السطر", { player.playSpan(c.e.startMs, c.e.endMs) }),
                    Triple(AppIcons.SetEnd, if (tight) "النهاية" else "النهاية هنا", { if (k >= 0) ed.setEndAt(k, here()) }),
                    Triple(AppIcons.Sync, if (pointed) "نقطة ✓" else if (tight) "مزامنة" else "نقطة مزامنة", {
                        if (k >= 0) {
                            ed.setSyncPoint(k, here())
                            vm.message = "نقطة مزامنة: السطر ${k + 1} يبدأ عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(here())} • ${ed.syncPoints.size} نقطة (المزامنة من القائمة ⋮)"
                        }
                    })
                )
                segs.forEachIndexed { n, (icon, label, act) ->
                    if (n > 0) Box(Modifier.width(1.dp).height(m.strip * 0.5f).background(ink.copy(alpha = 0.14f)))
                    val on = n == 3 && pointed
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (on) Modifier.background(accent.copy(alpha = 0.18f)) else Modifier)
                            .clickable(enabled = player.loaded, onClick = act)
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, null, Modifier.size(if (tight) 15.dp else 16.dp), tint = accent.copy(alpha = if (player.loaded) 1f else 0.4f))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            label, fontSize = if (tight) 11.sp else 12.sp, fontWeight = FontWeight.Medium,
                            color = ink.copy(alpha = if (player.loaded) 0.92f else 0.4f), maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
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
