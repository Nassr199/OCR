package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

// ============================================================================ the player's deck (3.0.57)
//
// One surface: the time on a line of its own (the clock, the whole film, its length), the buttons under it, nothing round them;
// and, only while a line is open, what is done to it from the film, on a third line. On a wide place all of it stands on one line.
// (It had a card, a capsule in the card, a glass round each wing and a strip of its own under them, in twice the height.) The speed
// is a button whose glass grows along the deck into all the speeds and goes back into it.

private val PLAYBACK_SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

/** The deck's proportions, by the room it has: beside the lines, upright, on a wide place; [Roomy] is the region screen's. */
internal enum class DeckMetrics(
    /** A button's place, and its sign. */
    val button: Dp, val glyph: Dp,
    val play: Dp, val playGlyph: Dp,
    val gap: Dp,
    /** The line of buttons; the bar's; the open line's. */
    val row: Dp, val bar: Dp, val strip: Dp,
    val clock: TextUnit
) {
    Tight(34.dp, 19.dp, 38.dp, 21.dp, 0.dp, 38.dp, 22.dp, 30.dp, 11.5.sp),
    Regular(38.dp, 21.dp, 42.dp, 23.dp, 2.dp, 42.dp, 26.dp, 34.dp, 12.5.sp),
    Wide(40.dp, 22.dp, 44.dp, 24.dp, 3.dp, 46.dp, 28.dp, 36.dp, 13.sp),
    /** 3.0.55: the region screen's: a few buttons, with a finger's room for each. */
    Roomy(42.dp, 23.dp, 48.dp, 26.dp, 4.dp, 50.dp, 28.dp, 36.dp, 14.sp)
}

@Composable
internal fun PlayerDeck(
    vm: MainViewModel, player: MpvPlayer, hand: TimeHand, ui: EditorPlayerUi,
    /** Beside the lines, on a phone on its side. */
    compact: Boolean,
    /** Over a film that fills the screen. */
    light: Boolean,
    /** The open line's place is kept while none is open: the picture above keeps its size (a change of it is a change of the player's surface). */
    keepsLine: Boolean = false
) {
    val ed = vm.editor
    val entries by remember { derivedStateOf { ed.cues.map { it.e } } }
    val scheme = MaterialTheme.colorScheme
    val ink = if (light) Color.White else scheme.onSurface
    val accent = if (light) Color.White else scheme.primary
    val after = remember(entries, player.duration) { linesAfterEnd(entries, player.duration) }
    val hours = player.duration >= 3600.0
    DisposableEffect(ui) { onDispose { ui.place.deck = null; ui.speedOpen = false } }
    // while the few seconds are open they lie over the whole deck, and its buttons are out of their way; so are its other buttons
    // while the speeds lie over them
    val speeds = rememberPopupAnchor()
    val aside = Modifier.graphicsLayer { alpha = shut(hand.open.value) }
    val under = Modifier.graphicsLayer { alpha = shut(hand.open.value) * (1f - smoothstep(0.04f, 0.42f, speeds.motion.t)) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth
        val one = wide >= 720.dp
        val m = if (one) DeckMetrics.Wide else if (compact || wide < 336.dp) DeckMetrics.Tight else DeckMetrics.Regular
        // at each side of the line of buttons: the speed at the one, a new line at the other
        val side = if (m == DeckMetrics.Tight) 46.dp else 54.dp
        val lines = one || wide >= side * 2 + m.button * 4 + m.play + m.gap * 6 + 4.dp
        val time: @Composable (Modifier) -> Unit = { mod ->
            TimeFingers(hand, ui.place, mod) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // the clock and the bar are drawn as the film goes on, and nothing here is made anew for it
                    RunningClock({ hand.shown }, accent, m.clock, hours = hours)
                    Spacer(Modifier.width(5.dp))
                    WholeBar(hand, entries, { ed.playing }, ui.place, compact, light, Modifier.weight(1f), high = m.bar)
                    Spacer(Modifier.width(5.dp))
                    if (after > 0) { AfterEnd(after); Spacer(Modifier.width(5.dp)) }
                    Length(player.duration, ink, m)
                }
            }
        }
        val transport: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.gap)) {
                if (lines) DeckButton(AppIcons.LineBack, "السطر السابق", m, ink, player.loaded, repeats = true, every = 170) { ed.neighbourCue(false)?.let { hand.goToLine(ed.cues[it].e.startMs) } }
                DeckButton(AppIcons.FrameBack, "إطار للخلف", m, ink, player.loaded, repeats = true) { hand.step(false) }
                PlayButton(player, hand, m, light)
                DeckButton(AppIcons.FrameNext, "إطار للأمام", m, ink, player.loaded, repeats = true) { hand.step(true) }
                if (lines) DeckButton(AppIcons.LineNext, "السطر التالي", m, ink, player.loaded, repeats = true, every = 170) { ed.neighbourCue(true)?.let { hand.goToLine(ed.cues[it].e.startMs) } }
            }
        }
        val speed: @Composable () -> Unit = { SpeedButton(player, speeds, m, light, across = if (one) 0.dp else wide, enabled = !hand.fine) { ui.speedOpen = it } }
        val insert: @Composable () -> Unit = {
            DeckButton(AppIcons.Insert, "سطر جديد هنا", m, ink, player.loaded) {
                val at = hereMs(player, hand)
                ed.insertAt(at)
                vm.message = "سطر جديد عند ${Words.ltr(ed.time(ed.onFrame(at)))}"
            }
        }
        Column(Modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (one) Row(Modifier.fillMaxWidth().height(m.row).onPlaced { ui.place.deck = it }, verticalAlignment = Alignment.CenterVertically) {
                    Box(aside) { transport() }
                    Spacer(Modifier.width(8.dp))
                    time(Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.gap)) { Box(aside) { speed() }; Box(under) { insert() } }
                } else Column(Modifier.fillMaxWidth().onPlaced { ui.place.deck = it }) {
                    time(Modifier)
                    Row(Modifier.fillMaxWidth().height(m.row), verticalAlignment = Alignment.CenterVertically) {
                        // the play button stands in the middle, whatever is at the sides
                        Row(aside.width(side), verticalAlignment = Alignment.CenterVertically) { speed() }
                        Row(under.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            transport()
                            Spacer(Modifier.weight(1f))
                            Row(Modifier.width(side), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { insert() }
                        }
                    }
                }
            }
            OpenLine(vm, player, hand, m, ink, accent, keepsLine)
        }
    }
}

/** Where the film is (ms): the frame under the hand, or the player's place; the thousandth a frame is in, never the next: a line that begins on it is seen on it. */
internal fun hereMs(player: MpvPlayer, hand: TimeHand): Long = if (hand.busy) hand.shown / 1000 else (player.position * 1000 + 1e-5).toLong()

/** The film's length, quiet. */
@Composable
private fun Length(seconds: Double, ink: Color, m: DeckMetrics) {
    Text(
        videoClock(seconds).substringBeforeLast('.').removePrefix("00:"), color = ink.copy(alpha = 0.55f), maxLines = 1, softWrap = false,
        style = TextStyle(fontSize = m.clock * 0.94f, fontWeight = FontWeight.Medium, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum")
    )
}

/** Lines of the file that come after the film's end. */
@Composable
private fun AfterEnd(n: Int) {
    Text(
        "+$n", color = Amber, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.semantics { contentDescription = "$n بعد نهاية الفيديو" }.background(Amber.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

@Composable
internal fun PlayButton(player: MpvPlayer, hand: TimeHand, m: DeckMetrics, light: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.padding(horizontal = if (m == DeckMetrics.Tight) 2.dp else 4.dp)) {
        LiquidButton(
            onClick = { playOrStop(player, hand) },
            enabled = player.loaded,
            material = GlassMaterial.Tinted,
            tint = if (light) Color.White else scheme.primary,
            contentColor = if (light) Color.Black else scheme.onPrimary,
            minHeight = m.play,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(m.play)
        ) { Icon(if (player.paused) AppIcons.Play else AppIcons.Pause, if (player.paused) "تشغيل" else "إيقاف مؤقت", Modifier.size(m.playGlyph)) }
    }
}

/**
 * A button of the deck: its sign, and the light of a press under it.
 * 3.0.55: with [repeats], held down it acts again and again, every [every] ms, until the finger lifts.
 */
@Composable
internal fun DeckButton(
    icon: ImageVector, label: String, m: DeckMetrics, ink: Color, enabled: Boolean = true,
    repeats: Boolean = false, every: Long = 75, onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    val press = remember { MutableInteractionSource() }
    val again = remember { booleanArrayOf(false) }
    if (repeats && enabled) {
        val act by rememberUpdatedState(onClick)
        LaunchedEffect(press) {
            press.interactions.collectLatest { i ->
                if (i !is PressInteraction.Press) return@collectLatest
                again[0] = false
                delay(360)
                while (true) { again[0] = true; act(); delay(every) }
            }
        }
    }
    Box(
        Modifier
            .size(m.button, m.row.coerceAtLeast(m.button))
            .graphicsLayer {
                val s = 1f + 0.10f * touch.press
                scaleX = s; scaleY = s
                alpha = if (enabled) 1f else 0.32f
            }
            .drawBehind {
                val l = max(if (Appearance.touchLight) touch.light else 0f, touch.press.coerceIn(0f, 1f) * 0.6f)
                if (l > 0.004f) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = m.button.toPx() / 2f
                    drawCircle(ink.copy(alpha = 0.10f * l), r, c)
                    drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.16f * l), Color.Transparent), c + touch.at * 0.5f, r), r, c)
                }
            }
            .trackGlassPress(touch, enabled = enabled, small = true)
            .clickable(interactionSource = press, indication = null, enabled = enabled, role = Role.Button) {
                // the lift that ends a held press is not one more
                if (again[0]) again[0] = false
                else {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, Modifier.size(m.glyph), tint = ink) }
}

private fun fmt(s: Double): String = if (s == s.toLong().toDouble()) s.toLong().toString() else s.toString()

/**
 * The speed, and the speeds its glass grows into along the deck: the one in use goes from the button to its place among them, under
 * the lens, which may be slid over the others; one is chosen, and it goes back into the button with it.
 */
@Composable
internal fun SpeedButton(player: MpvPlayer, anchor: PopupAnchor, m: DeckMetrics, light: Boolean, across: Dp, enabled: Boolean, onOpen: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val at = PLAYBACK_SPEEDS.indexOfFirst { abs(it - player.speed) < 0.01 }.let { if (it < 0) 3 else it }
    val changed = player.speed != 1.0
    val high = if (m == DeckMetrics.Tight) 32.dp else 36.dp
    val each = if (m == DeckMetrics.Tight) 45.dp else 48.dp
    val pad = 4.dp
    val accent = if (light) Color.White else scheme.primary
    val onAccent = if (light) Color.Black else scheme.onPrimary
    val style = LocalTextStyle.current.merge(TextStyle(color = Color.Unspecified, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum"))
    val measurer = rememberTextMeasurer(4)
    val said = remember(player.speed, style, measurer) { measurer.measure("${fmt(player.speed)}×", style, softWrap = false, maxLines = 1) }
    val rest = if (changed) accent else if (light) Color.White else scheme.onSurface
    val face = remember(said, at, rest, onAccent) {
        PopupFace { g, a, press, t, _, _ ->
            // to its own place among the speeds, which are laid out from the glass's edge by the button
            val way = smoothstep(0.02f, 0.62f, t)
            val cell = (g.rect.width - 2 * pad.toPx()) / PLAYBACK_SPEEDS.size
            val c = Offset(lerpF(a.center.x, g.rect.left + pad.toPx() + cell * (at + 0.5f), way), lerpF(a.center.y, g.rect.center.y, way))
            // (there it is written by the row itself)
            val gone = 1f - smoothstep(0.62f, 0.78f, t)
            if (gone > 0.004f) drawText(said, lerp(rest, onAccent, smoothstep(0.35f, 0.6f, t)), c - Offset(said.size.width / 2f, said.size.height / 2f) * (1f + 0.04f * press), alpha = gone)
        }
    }
    PopupButton(anchor, "سرعة التشغيل ${fmt(player.speed)}×", onOpen = { open = true; onOpen(true) }, modifier = Modifier.size(if (m == DeckMetrics.Tight) 44.dp else 48.dp, high), enabled = enabled, onFilm = light, face = face)
    fun shutIt() { open = false; onOpen(false) }
    GlassPopup(
        visible = open, anchor = anchor, onDismiss = { shutIt() },
        // along the whole of the deck, or as wide as they need beside a bar
        look = remember(light, each, high, across) { PopupLook(corner = high / 2, dims = 0f, onFilm = light, zooms = false, bounce = 0.4f, title = "سرعة التشغيل") { room -> (if (across > 0.dp) across else each * PLAYBACK_SPEEDS.size + pad * 2).coerceAtMost(room.width) } }
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            LiquidSelector(
                selected = at,
                onSelect = { i -> PLAYBACK_SPEEDS.getOrNull(i)?.let { player.changeSpeed(it) }; scope.launch { delay(230); shutIt() } },
                rest = remember(accent) { LensRest.fill(accent) },
                modifier = Modifier.fillMaxWidth(), axis = LensAxis.Horizontal, corner = high / 2 - pad, growX = 0.06f, growY = 0.16f
            ) {
                val g = glass
                val all = rememberLabels(remember { PLAYBACK_SPEEDS.map { "${fmt(it)}×" } }, style, tail = false)
                Row(Modifier.fillMaxWidth().height(high).padding(pad)) {
                    PLAYBACK_SPEEDS.forEachIndexed { i, s ->
                        val on = i == at
                        Box(
                            Modifier.weight(1f).fillMaxHeight().liquidItem(i).selectable(selected = on, interactionSource = null, indication = null, role = Role.RadioButton) { player.changeSpeed(s); scope.launch { delay(230); shutIt() } },
                            contentAlignment = Alignment.Center
                        ) {
                            val plain = if (light) Color.White.copy(alpha = 0.86f) else scheme.onSurface
                            Label("${fmt(s)}×", style = style, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = if (on) lerp(onAccent, plain, g) else plain, among = all, tail = false)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What is done to the open line from the film: it begins here, it ends here (held: and on to the next), it and all after it moved so
 * that it begins here, it alone played. Subtitle Edit's «set start», «set end», «set start and offset the rest», «play selection».
 */
@Composable
private fun OpenLine(vm: MainViewModel, player: MpvPlayer, hand: TimeHand, m: DeckMetrics, ink: Color, accent: Color, kept: Boolean) {
    val ed = vm.editor
    val i = ed.selected
    val cue = i?.let { ed.cues.getOrNull(it) }
    val tight = m == DeckMetrics.Tight
    val names = if (tight) listOf("البداية هنا", "النهاية هنا", "إزاحة الباقي", "معاينة") else listOf("البداية هنا", "النهاية هنا", "إزاحة ما بعده", "معاينة السطر")
    val labels = rememberLabels(names, if (tight) 11.sp else 12.sp, FontWeight.Medium)
    val row: @Composable (Modifier, @Composable RowScope.() -> Unit) -> Unit = { mod, inside ->
        Column(mod.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(0.7.dp).background(ink.copy(alpha = 0.12f)))
            Row(Modifier.fillMaxWidth().height(m.strip), verticalAlignment = Alignment.CenterVertically, content = inside)
        }
    }
    val acts: @Composable (Cue, Int) -> Unit = { c, k ->
        row(Modifier) {
            fun said(at: Long) = Words.ltr(ed.time(ed.onFrame(at)))
            LineAct(AppIcons.SetStart, names[0], labels, tight, ink, accent, player.loaded && k >= 0) { val at = hereMs(player, hand); ed.setStartAt(k, at); vm.message = "بداية السطر ${k + 1} عند ${said(at)}" }
            Between(ink)
            LineAct(
                AppIcons.SetEnd, names[1], labels, tight, ink, accent, player.loaded && k >= 0,
                onHeld = { val at = hereMs(player, hand); ed.setEndAndGoToNext(k, at); vm.message = "نهاية السطر ${k + 1} عند ${said(at)}، ثم التالي" }
            ) { val at = hereMs(player, hand); ed.setEndAt(k, at); vm.message = "نهاية السطر ${k + 1} عند ${said(at)}" }
            Between(ink)
            LineAct(AppIcons.Sync, names[2], labels, tight, ink, accent, player.loaded && k >= 0) {
                val delta = ed.setStartAndOffsetRest(k, hereMs(player, hand))
                if (delta != 0L) vm.message = "أُزيح السطر ${k + 1} وما بعده ${Words.ltr((if (delta < 0) "−" else "+") + String.format(java.util.Locale.ROOT, "%.3f", abs(delta) / 1000.0))} ث"
            }
            Between(ink)
            LineAct(AppIcons.Play, names[3], labels, tight, ink, accent, player.loaded) { hand.plays(); player.playSpan(c.e.startMs, c.e.endMs) }
        }
    }
    if (!kept) {
        AnimatedVisibility(cue != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            var last by remember { mutableStateOf(cue) }
            if (cue != null) last = cue
            val c = cue ?: last ?: return@AnimatedVisibility
            acts(c, i ?: ed.cues.indexOfFirst { it.id == c.id })
        }
        return
    }
    AnimatedContent(cue != null, transitionSpec = { Motion.fadeThrough() }, label = "openLine") { there ->
        if (there && cue != null && i != null) acts(cue, i)
        else {
            val now = ed.playing
            val on = now?.let { ed.cues.getOrNull(it) }
            row(Modifier) {
                if (now != null && on != null) {
                    LineAct(AppIcons.EditNote, "تحرير السطر ${now + 1}", labels, tight, ink, accent, true) { ed.selected = now }
                    Between(ink)
                    LineAct(AppIcons.Play, "معاينة السطر", labels, tight, ink, accent, player.loaded) { hand.plays(); player.playSpan(on.e.startMs, on.e.endMs) }
                } else Text(
                    if (ed.cues.isEmpty()) "اضغط + لإدراج أول سطر عند موضع الفيديو" else "افتح سطرًا لضبط بدايته ونهايته من الفيديو",
                    Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 11.sp, color = ink.copy(alpha = 0.56f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun Between(ink: Color) = Box(Modifier.width(0.7.dp).height(15.dp).background(ink.copy(alpha = 0.14f)))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.LineAct(icon: ImageVector, name: String, among: LabelSet, tight: Boolean, ink: Color, accent: Color, enabled: Boolean, onHeld: (() -> Unit)? = null, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val touch = remember { GlassTouch() }
    GlassTouchClock(touch, small = true)
    Row(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .drawBehind { val l = touch.press.coerceIn(0f, 1f); if (l > 0.004f) drawRect(ink.copy(alpha = 0.10f * l)) }
            .trackGlassPress(touch, enabled = enabled, small = true)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Button,
                onLongClick = onHeld?.let { cb -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); cb() } },
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            )
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(15.dp), tint = accent)
        Spacer(Modifier.width(4.dp))
        Label(name, color = ink.copy(alpha = 0.94f), fontSize = if (tight) 11.sp else 12.sp, fontWeight = FontWeight.Medium, lines = 1, among = if (name in SHARED) among else null)
    }
}
private val SHARED = setOf("البداية هنا", "النهاية هنا", "إزاحة ما بعده", "إزاحة الباقي", "معاينة السطر", "معاينة")
