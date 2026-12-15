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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
        // [fill]: the picture takes the height the controls leave (beside the lines on a phone on its side)
        VideoSpot(slot, ui, Modifier.fillMaxWidth().then(if (fill) Modifier.weight(1f) else Modifier).then(videoModifier))
        if (player != null) androidx.compose.animation.AnimatedVisibility(controls, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            // 3.0.41: precision Liquid Glass studio deck under the picture
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassCard(RoundedCornerShape(22.dp))
                    .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 5.dp else 9.dp)
            ) {
                PlayerDeck(vm, player, ui, compact, light = false, onFullscreen = { ui.controls = true; vm.editor.fullscreen = true })
            }
        }
    }
}

/**
 * 3.0.41: Studio-proportioned player console for portrait, landscape split-pane, tablet, and fullscreen ([light]).
 *
 * - Portrait & landscape split-pane:
 *   1. Telemetry row (timecode / duration on left, optional past-end badge, speed chip on right);
 *   2. 100% full-width precision SeekBar with subtitle cue-marker lane (~2x scrubbable width);
 *   3. Mathematically symmetrical 3-zone transport bar: Insert Line wing (left) — centered frosted
 *      Transport Capsule `[LineBack · FrameBack · Play/Pause · FrameNext · LineNext]` — Fullscreen wing (right);
 *   4. Refined 4-segment `LineStrip` when a cue is open.
 * - Wide (tablet / landscape fullscreen):
 *   1. Full-span cinema SeekBar flanked by live timecode and duration;
 *   2. Balanced 3-zone studio transport bar with Speed + Insert left, centered Transport Capsule, and Fullscreen right;
 *   3. Centered `LineStrip` when a cue is open.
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
        val wide = width >= 600.dp
        val tight = !wide && (compact || width < 360.dp)
        val m = if (tight) DeckMetrics.Tight else if (wide) DeckMetrics.Wide else DeckMetrics.Regular
        Column(verticalArrangement = Arrangement.spacedBy(m.rowGap)) {
            val seek: @Composable (Modifier) -> Unit = { mod ->
                SeekBar(
                    position = { ui.scrub ?: player.position },
                    duration = player.duration,
                    entries = entries,
                    enabled = player.loaded,
                    onScrub = { t -> ui.scrub = t; if (t != null) player.seek(t, exact = false) },
                    onSeek = { player.seek(it) },
                    modifier = mod,
                    current = ed.playing,
                    light = light,
                    compact = tight
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (wide) {
                    // Wide studio / landscape fullscreen: full-span timeline row + balanced 3-zone transport bar
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TimeCode({ ui.scrub ?: player.position }, accent, m)
                        Spacer(Modifier.width(10.dp))
                        seek(Modifier.weight(1f))
                        Spacer(Modifier.width(10.dp))
                        Length(player.duration, ink, m)
                        if (after > 0) {
                            Spacer(Modifier.width(8.dp))
                            AfterEndPill(after)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.width(116.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SpeedChip(player, accent, ink, light, m)
                            InsertLineButton(vm, player, m, ink, light)
                        }
                        Spacer(Modifier.weight(1f))
                        TransportCapsule(vm, player, m, ink, accent, light, lines = true)
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.width(116.dp), contentAlignment = Alignment.CenterEnd) {
                            FullscreenButton(vm, m, ink, light, onFullscreen)
                        }
                    }
                } else {
                    // Portrait & landscape split-pane: telemetry header + 100% full-width seek bar + symmetrical 3-zone transport
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TimeCode({ ui.scrub ?: player.position }, accent, m)
                            Text(
                                " / ",
                                color = ink.copy(alpha = 0.35f),
                                fontSize = m.clock * 0.88f,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1
                            )
                            Length(player.duration, ink, m)
                        }
                        Spacer(Modifier.weight(1f))
                        if (after > 0) {
                            AfterEndPill(after)
                            Spacer(Modifier.width(6.dp))
                        }
                        SpeedChip(player, accent, ink, light, m)
                    }
                    seek(Modifier.fillMaxWidth())
                    // Symmetrical wings (identical circular frosted buttons left & right) keep TransportCapsule dead-center
                    val minWithLines = m.wing * 2 + m.button * 4 + m.play + m.gap * 4 + 24.dp
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InsertLineButton(vm, player, m, ink, light)
                        Spacer(Modifier.weight(1f))
                        TransportCapsule(vm, player, m, ink, accent, light, lines = width >= minWithLines)
                        Spacer(Modifier.weight(1f))
                        FullscreenButton(vm, m, ink, light, onFullscreen)
                    }
                }
            }
            LineStrip(vm, player, m, ink, accent, light, wide)
        }
    }
}

@Composable
private fun AfterEndPill(after: Int) {
    Text(
        "\u2067$after بعد الفيديو\u2069",
        color = Amber,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .background(Amber.copy(alpha = 0.16f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 1.5.dp)
    )
}

/** The deck's proportions: engineered on a clean rhythm for tight landscape split-pane, portrait, and wide studio layouts. */
private enum class DeckMetrics(
    val button: Dp,
    val glyph: Dp,
    val play: Dp,
    val playGlyph: Dp,
    val wing: Dp,
    val gap: Dp,
    val rowGap: Dp,
    val strip: Dp,
    val clock: androidx.compose.ui.unit.TextUnit
) {
    Tight(29.dp, 17.5.dp, 36.dp, 21.dp, 30.dp, 1.dp, 2.dp, 30.dp, 11.5.sp),
    Regular(34.dp, 20.dp, 44.dp, 24.dp, 36.dp, 2.dp, 6.dp, 36.dp, 12.5.sp),
    Wide(36.dp, 21.dp, 44.dp, 24.dp, 36.dp, 4.dp, 7.dp, 36.dp, 13.sp)
}

/** The video's clock: hours, minutes and seconds, the milliseconds quieter. */
@Composable
private fun TimeCode(seconds: () -> Double, color: Color, m: DeckMetrics) {
    val t = videoClock(seconds())
    val cut = t.lastIndexOf('.')
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append(t.substring(0, cut))
            pushStyle(androidx.compose.ui.text.SpanStyle(color = color.copy(alpha = 0.58f), fontSize = m.clock * 0.85f))
            append(t.substring(cut))
            pop()
        },
        color = color, maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontSize = m.clock, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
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

/** One round icon button inside the transport capsule. */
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
        colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(contentColor = ink, disabledContentColor = ink.copy(alpha = 0.30f))
    ) { Icon(icon, label, Modifier.size(m.glyph)) }
}

/** Circular frosted glass wing button (Insert Line / Fullscreen), visually separating utilities from playback transport. */
@Composable
private fun DeckWingButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    m: DeckMetrics,
    ink: Color,
    light: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val dark = isDarkScheme()
    val fill = when {
        light -> Color.White.copy(alpha = 0.14f)
        dark -> Color.White.copy(alpha = 0.08f)
        else -> ink.copy(alpha = 0.06f)
    }
    val rim = when {
        light -> Color.White.copy(alpha = 0.22f)
        dark -> Color.White.copy(alpha = 0.14f)
        else -> ink.copy(alpha = 0.10f)
    }
    Box(
        Modifier
            .size(m.wing)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(fill)
            .border(androidx.compose.foundation.BorderStroke(0.8.dp, rim), androidx.compose.foundation.shape.CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(m.glyph), tint = ink.copy(alpha = if (enabled) 0.92f else 0.32f))
    }
}

/** Centered frosted Liquid Glass transport capsule: line back, frame back, elevated Play/Pause, frame forward, line forward. */
@Composable
private fun TransportCapsule(
    vm: MainViewModel,
    player: MpvPlayer,
    m: DeckMetrics,
    ink: Color,
    accent: Color,
    light: Boolean,
    lines: Boolean
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val pillFill = when {
        light -> Color.White.copy(alpha = 0.12f)
        dark -> Color.White.copy(alpha = 0.07f)
        else -> scheme.onSurface.copy(alpha = 0.055f)
    }
    val pillRim = when {
        light -> Color.White.copy(alpha = 0.20f)
        dark -> Color.White.copy(alpha = 0.13f)
        else -> scheme.onSurface.copy(alpha = 0.09f)
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(pillFill)
            .border(androidx.compose.foundation.BorderStroke(0.8.dp, pillRim), RoundedCornerShape(50))
            .padding(horizontal = if (m == DeckMetrics.Tight) 4.dp else 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(m.gap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (lines) DeckButton(AppIcons.LineBack, "السطر السابق", m, ink, player.loaded) {
            ed.neighbourCue(false)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
        }
        DeckButton(AppIcons.FrameBack, "إطار للخلف", m, ink, player.loaded) { player.frameStep(false) }
        val onLight = accent == Color.White
        Spacer(Modifier.width(if (m == DeckMetrics.Tight) 2.dp else 4.dp))
        LiquidButton(
            onClick = { player.togglePause() },
            enabled = player.loaded,
            material = GlassMaterial.Tinted,
            tint = if (onLight) Color.White else scheme.primary,
            contentColor = if (onLight) Color.Black else scheme.onPrimary,
            minHeight = m.play,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(m.play)
        ) {
            Icon(if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت", Modifier.size(m.playGlyph))
        }
        Spacer(Modifier.width(if (m == DeckMetrics.Tight) 2.dp else 4.dp))
        DeckButton(AppIcons.FrameNext, "إطار للأمام", m, ink, player.loaded) { player.frameStep(true) }
        if (lines) DeckButton(AppIcons.LineNext, "السطر التالي", m, ink, player.loaded) {
            ed.neighbourCue(true)?.let { player.seek(ed.cues[it].e.startMs / 1000.0) }
        }
    }
}

/** Compact tactile playback speed pill; a touch lists playback speeds. */
@Composable
private fun SpeedChip(player: MpvPlayer, accent: Color, ink: Color, light: Boolean, m: DeckMetrics) {
    var menu by remember { mutableStateOf(false) }
    val active = player.speed != 1.0
    val chipH = if (m == DeckMetrics.Tight) 22.dp else 25.dp
    val textColor = if (active || !light) accent else ink
    val bg = when {
        active -> accent.copy(alpha = if (light) 0.24f else 0.14f)
        light -> Color.White.copy(alpha = 0.14f)
        else -> accent.copy(alpha = 0.08f)
    }
    val rim = when {
        active -> accent.copy(alpha = 0.45f)
        light -> Color.White.copy(alpha = 0.24f)
        else -> accent.copy(alpha = 0.26f)
    }
    Box {
        Text(
            "${fmt(player.speed)}×",
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = if (m == DeckMetrics.Tight) 11.sp else 12.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = if (m == DeckMetrics.Tight) 34.dp else 38.dp)
                .height(chipH)
                .clip(RoundedCornerShape(50))
                .border(androidx.compose.foundation.BorderStroke(0.8.dp, rim), RoundedCornerShape(50))
                .background(bg)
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

@Composable
private fun InsertLineButton(vm: MainViewModel, player: MpvPlayer, m: DeckMetrics, ink: Color, light: Boolean) {
    val ed = vm.editor
    DeckWingButton(AppIcons.Insert, "سطر جديد هنا", m, ink, light, player.loaded) {
        val at = (player.position * 1000).toLong()
        ed.insertAt(at)
        vm.message = "سطر جديد عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(at)}"
    }
}

@Composable
private fun FullscreenButton(vm: MainViewModel, m: DeckMetrics, ink: Color, light: Boolean, onFullscreen: () -> Unit) {
    val ed = vm.editor
    DeckWingButton(
        if (ed.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
        if (ed.fullscreen) "خروج من ملء الشاشة" else "ملء الشاشة",
        m,
        ink,
        light
    ) { if (ed.fullscreen) ed.fullscreen = false else onFullscreen() }
}

/**
 * With a line open, what can be done to it at the video's place, as one seamless frosted segmented bar:
 * set start here, play line, set end here, and mark/update sync point.
 */
@Composable
private fun LineStrip(vm: MainViewModel, player: MpvPlayer, m: DeckMetrics, ink: Color, accent: Color, light: Boolean, wide: Boolean) {
    val ed = vm.editor
    val i = ed.selected
    val cue = i?.let { ed.cues.getOrNull(it) }
    val here = { (player.position * 1000).toLong() }
    val dark = isDarkScheme()
    androidx.compose.animation.AnimatedVisibility(cue != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        // the line shown while it folds away
        var last by remember { mutableStateOf(cue) }
        if (cue != null) last = cue
        val c = cue ?: last ?: return@AnimatedVisibility
        val k = i ?: ed.cues.indexOfFirst { it.id == c.id }
        val tight = m == DeckMetrics.Tight
        val pointed = ed.syncPoints.any { it.cueId == c.id }
        val stripFill = when {
            light -> Color.White.copy(alpha = 0.11f)
            dark -> Color.White.copy(alpha = 0.07f)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.055f)
        }
        val stripRim = when {
            light -> Color.White.copy(alpha = 0.18f)
            dark -> Color.White.copy(alpha = 0.13f)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
        }
        Box(Modifier.fillMaxWidth().padding(top = 1.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .then(if (wide) Modifier.widthIn(max = 580.dp) else Modifier)
                    .fillMaxWidth()
                    .height(m.strip)
                    .clip(RoundedCornerShape(14.dp))
                    .background(stripFill)
                    .border(androidx.compose.foundation.BorderStroke(0.8.dp, stripRim), RoundedCornerShape(14.dp)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val segs: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>> = listOf(
                    Triple(AppIcons.SetStart, if (tight) "البداية" else "البداية هنا", { if (k >= 0) ed.setStartAt(k, here()) }),
                    Triple(AppIcons.Play, if (tight) "تشغيل" else "تشغيل السطر", { player.playSpan(c.e.startMs, c.e.endMs) }),
                    Triple(AppIcons.SetEnd, if (tight) "النهاية" else "النهاية هنا", { if (k >= 0) ed.setEndAt(k, here()) }),
                    Triple(AppIcons.Sync, if (pointed) "نقطة ✓" else if (tight) "مزامنة" else "نقطة مزامنة", {
                        if (k >= 0) {
                            ed.setSyncPoint(k, here())
                            vm.message = "نقطة مزامنة: السطر ${k + 1} يبدأ عند ${com.abdulrahman.hardsubocr.core.Timestamps.srt(here())} • ${ed.syncPoints.size} نقطة (مزامنة بالنقاط من القائمة ⋮)"
                        }
                    })
                )
                segs.forEachIndexed { n, (icon, label, act) ->
                    if (n > 0) Box(Modifier.width(1.dp).height(m.strip * 0.46f).background(ink.copy(alpha = 0.14f)))
                    val on = n == 3 && pointed
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (on) Modifier.background(accent.copy(alpha = if (light) 0.24f else 0.16f)) else Modifier)
                            .clickable(enabled = player.loaded, onClick = act)
                            .padding(horizontal = 3.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(icon, null, Modifier.size(if (tight) 14.dp else 15.dp), tint = accent.copy(alpha = if (player.loaded) 1f else 0.4f))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            label,
                            fontSize = if (tight) 10.5.sp else 11.5.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                            color = (if (on) accent else ink).copy(alpha = if (player.loaded) 0.94f else 0.4f),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * The picture's place in the layout: as large as fits at the video's shape; [VideoLayer] draws the picture there.
 * Implemented as a single subcomposition-free [Layout] reporting its fitted bounds on both [onPlaced] and
 * [onGloballyPositioned] so [VideoLayer] tracks animated [PlayerDeck] / [LineStrip] height changes on every frame
 * without ever lagging or overlapping the controls deck.
 */
@Composable
internal fun VideoSpot(slot: PlayerSlot, ui: EditorPlayerUi, modifier: Modifier) {
    val aspect = (slot.player?.aspect?.takeIf { it > 0f } ?: 16f / 9f).coerceIn(0.3f, 4f)
    fun publish(c: androidx.compose.ui.layout.LayoutCoordinates) {
        if (!c.isAttached) return
        val mw = c.size.width.toFloat()
        val mh = c.size.height.toFloat()
        if (mw <= 0f || mh <= 0f) return
        val w: Float
        val h: Float
        if (mw / aspect > mh) {
            h = mh
            w = (mh * aspect).coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / aspect).coerceAtMost(mh)
        }
        val pos = c.positionInRoot()
        val left = pos.x + (mw - w) / 2f
        val top = pos.y + (mh - h) / 2f
        val next = Rect(left, top, left + w, top + h)
        if (ui.spot != next) ui.spot = next
    }
    Layout(
        content = {},
        modifier = modifier
            .onPlaced(::publish)
            .onGloballyPositioned(::publish)
    ) { _, constraints ->
        val mw = constraints.maxWidth
        val mh = if (constraints.hasBoundedHeight) constraints.maxHeight else (mw / aspect).roundToInt()
        val w: Int
        val h: Int
        if (constraints.hasBoundedHeight && mw / aspect > mh) {
            h = mh
            w = (mh * aspect).roundToInt().coerceAtMost(mw)
        } else {
            w = mw
            h = (mw / aspect).roundToInt().coerceAtMost(mh)
        }
        layout(
            width = w.coerceIn(constraints.minWidth, constraints.maxWidth),
            height = h.coerceIn(constraints.minHeight, constraints.maxHeight)
        ) {}
    }
}

/**
 * The editor's picture with the subtitle on it: one view for as long as the editor shows a video, laid
 * over the editor where [VideoSpot] is, or over the whole screen. When [parked] (under a subpage such
 * as Sync or Point Sync), keeps the TextureView surface alive without tearing down mpv.
 */
@Composable
fun VideoLayer(vm: MainViewModel, slot: PlayerSlot, look: SubtitleLook, ui: EditorPlayerUi, full: Boolean, parked: Boolean = false) {
    val ed = vm.editor
    val player = slot.player
    Box(
        Modifier
            .fillMaxSize()
            // the whole screen is black around the picture
            .then(if (full) Modifier.background(Color.Black) else Modifier)
            .layout { m, c ->
                val r = when {
                    full -> Rect(0f, 0f, c.maxWidth.toFloat(), c.maxHeight.toFloat())
                    else -> {
                        val s = ui.spot?.translate(-ui.origin)
                        if (s != null && s.width >= 1f && s.height >= 1f) s
                        else if (parked) Rect(0f, 0f, 16f, 9f)
                        else Rect.Zero
                    }
                }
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
                editable = player != null && !parked,
                ghost = ed.selected?.let { ed.cues.getOrNull(it)?.e?.text }?.takeIf { it.isNotBlank() } ?: "نص الترجمة يظهر هنا",
                onTap = { if (!parked) { if (full) ui.controls = !ui.controls else player?.togglePause() } },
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
        // Bottom cinema scrim + frosted dark-glass studio deck
        AnimatedVisibility(ui.controls && player != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            val p = player ?: return@AnimatedVisibility
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 10.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 820.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black.copy(alpha = 0.48f))
                        .border(androidx.compose.foundation.BorderStroke(0.9.dp, Color.White.copy(alpha = 0.16f)), RoundedCornerShape(24.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(onSurface = Color.White)) {
                        PlayerDeck(vm, p, ui, compact = false, light = true, onFullscreen = {})
                    }
                }
            }
        }
        // Top frosted dark-glass exit button & video title pill (high contrast over pure black letterboxing)
        AnimatedVisibility(ui.controls, Modifier.align(Alignment.TopStart), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .border(androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)), androidx.compose.foundation.shape.CircleShape)
                        .clickable { ed.fullscreen = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.FullscreenExit, "خروج من ملء الشاشة", Modifier.size(21.dp), tint = Color.White)
                }
                if (!ed.videoName.isNullOrBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "⁨${ed.videoName}⁩",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.52f))
                            .border(androidx.compose.foundation.BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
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
