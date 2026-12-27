package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.TextEnc
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ============================================================================ the editor's tools (3.0.57)
//
// The three dots' own glass grows into them (GlassPopup.kt). What is done at a touch is done from there; a tool of a few choices —
// the shift of the times, the text's direction, the encoding, the format to save in — opens in the same glass, which goes over to
// its size, with the lines still seen behind it; only the tools that need the whole page (the automatic synchronization, the
// points, the multiple replace) take it.

/** What a tool opens: nothing (it is done), a small tool in the panel itself, or a page of its own. */
enum class ToolOpens { NOTHING, PANEL, PAGE }

/** The small tools of the panel. */
enum class PanelTool { MENU, SHIFT, DIRECTION, ENCODING, ENCODINGS, SAVE }

/**
 * One tool: its icon and its whole name; [value] what it is set to now (shown at its end); [primary] the step that comes next here
 * (in the accent); [undo] puts away what it brought (a video, a folder of pictures).
 */
class EditorTool(
    val icon: ImageVector,
    val title: String,
    val enabled: Boolean = true,
    val value: String? = null,
    /** [value] is a file's name: a long one ends in dots; any other is shown whole or not at all. */
    val named: Boolean = false,
    val primary: Boolean = false,
    val opens: ToolOpens = ToolOpens.NOTHING,
    val panel: PanelTool? = null,
    val undoName: String? = null,
    val undo: (() -> Unit)? = null,
    val action: () -> Unit = {}
)

/** Tools that belong together. */
class EditorToolGroup(val title: String, val tools: List<EditorTool>)

/** All of them: [quick] the ones of the file, side by side at the top, and the rest by what they work on. */
class EditorMenu(val quick: List<EditorTool>, val groups: List<EditorToolGroup>)

/**
 * The three dots. Pressed they part a little; let go, they run to the first three rows as the glass grows, each to its row's icon with
 * the row's words drawn out behind it, and the rows come into focus where they are; closing, they are drawn back into the dots.
 */
internal val DotsFace = PopupFace { g, a, press, t, ink, rows ->
    val gone = 1f - smoothstep(0.24f, 0.58f, t)
    if (gone <= 0.004f) return@PopupFace
    val one = density
    val apart = (6f + 1.5f * press) * one
    val r = (2.1f + 0.25f * press) * one
    val way = smoothstep(0f, 0.44f, t)
    val opens = smoothstep(0.20f, 0.46f, t)
    val rtl = layoutDirection == LayoutDirection.Rtl
    // they stay on the glass, however far it has come, and as far from one another
    val room = Room(g, r + 5f * one * way)
    fun home(i: Int) = Offset(a.center.x, a.center.y + (i - 1) * apart)
    val first = home(0).let { lerpF(it.y, rows?.icon(0)?.y ?: it.y, way) }
    val last = home(PopupRows.COUNT - 1).let { lerpF(it.y, rows?.icon(PopupRows.COUNT - 1)?.y ?: it.y, way) }
    val low0 = last.coerceIn(room.top, room.bottom)
    val high0 = min(first, low0 - min(last - first, 27f * one * way)).coerceIn(room.top, room.bottom)
    fun kept(p: Offset) = room.across(p.x, high0 + (low0 - high0) * ((p.y - first) / (last - first).coerceAtLeast(1f)))
    for (i in 0 until PopupRows.COUNT) {
        val from = home(i)
        val icon = rows?.icon(i) ?: from
        val (starts, ends) = rows?.words(i, rtl) ?: (from to from)
        val long = min(abs(ends.x - starts.x), DOTS_WORDS[i] * one)
        val dot = kept(lerpO(from, icon, way))
        val near = kept(lerpO(from, starts, way))
        val far = kept(lerpO(from, starts.copy(x = starts.x + if (rtl) -long else long), way))
        // there they open to the height of the icon and of the words, as much fainter as they are larger
        val ball = lerpF(r, 3.4f * one, way)
        val wide = lerpF(ball, 8.5f * one, opens)
        drawCircle(ink.copy(alpha = ink.alpha * 0.92f * gone * ball / wide), wide, dot)
        val high = lerpF(r, 5.5f * one, opens)
        if (way > 0f) drawRoundRect(ink.copy(alpha = ink.alpha * 0.92f * gone * r / high), Offset(min(near.x, far.x) - r, near.y - high), Size(abs(far.x - near.x) + 2 * r, 2 * high), CornerRadius(min(high, 4f * one)))
    }
}
/**
 * A tool of the page's own card, as its glass grows out of it: its icon goes to the place of the way back and its name to that of the
 * title, where they are then written by the tool itself; and back again as it closes. [from]: where the two are on the tool.
 */
private class ToolFace(private val name: TextLayoutResult, private val sp: Float, private val icon: Painter, private val from: PopupRows) : PopupFace {
    override fun DrawScope.draw(g: Grown, a: Rect, press: Float, t: Float, ink: Color, rows: PopupRows.Seen?) {
        val gone = 1f - smoothstep(0.30f, 0.62f, t)
        if (gone <= 0.004f) return
        val rtl = layoutDirection == LayoutDirection.Rtl
        val way = smoothstep(0.02f, 0.52f, t)
        val lies = a.topLeft
        val icon0 = from.icon(0)?.let { lies + it } ?: return
        val (starts, ends) = from.words(0, rtl) ?: return
        // (a name is written from where its place begins; one over the other, in the middle of it)
        val slack = (abs(ends.x - starts.x) - name.size.width).coerceAtLeast(0f)
        val name0 = lies + starts + Offset(if (from.centred) (if (rtl) -slack else slack) / 2f else 0f, 0f)
        // (on the glass, wherever the title lies)
        val room = Room(g, 14f * density)
        fun kept(p: Offset) = room.across(p.x, p.y.coerceIn(room.top, room.bottom))
        val at = kept(lerpO(icon0, rows?.icon(PopupRows.HEAD) ?: icon0, way))
        val side = 20f * density
        translate(at.x - side / 2, at.y - side / 2) { with(icon) { draw(Size(side, side), alpha = ink.alpha * gone * (1f - smoothstep(0.2f, 0.5f, t)), colorFilter = ColorFilter.tint(ink.copy(alpha = 1f))) } }
        val to = rows?.words(PopupRows.HEAD, rtl)?.first ?: name0
        val p = kept(lerpO(name0, to, way))
        val k = lerpF(1f, 16f / sp * (rows?.zoom ?: 1f), way)
        withTransform({ translate(p.x, p.y); scale(k, k, Offset.Zero) }) { drawText(name, ink, Offset(if (rtl) -name.size.width.toFloat() else 0f, -name.size.height / 2f), alpha = gone) }
    }
}

/** Where on a glass on its way, round as it is at its ends, something may be drawn: [pad] px within its edge. */
private class Room(private val g: Grown, private val pad: Float) {
    private val ends = min(max(pad, g.radius * 0.3f), g.rect.height / 2f)
    val top = g.rect.top + ends
    val bottom = max(top, g.rect.bottom - ends)
    /** [x] at the height [y], or the nearest to it that is on the glass. */
    fun across(x: Float, y: Float): Offset {
        val into = max(g.rect.top + g.radius - y, y - (g.rect.bottom - g.radius)).coerceIn(0f, g.radius)
        val side = min(pad + g.radius - sqrt(g.radius * g.radius - into * into), g.rect.width / 2f)
        return Offset(x.coerceIn(g.rect.left + side, g.rect.right - side), y)
    }
}

/** About as long as the words of the first rows, dp. */
private val DOTS_WORDS = floatArrayOf(82f, 74f, 86f)
private fun lerpO(a: Offset, b: Offset, t: Float) = Offset(lerpF(a.x, b.x, t), lerpF(a.y, b.y, t))

/** The button of the tools and the panel its glass becomes. */
@Composable
internal fun EditorToolsButton(
    vm: MainViewModel, open: Boolean, onOpen: (Boolean) -> Unit, menu: EditorMenu,
    onSaveIn: (SubFormat) -> Unit, onMoreTiming: () -> Unit, onReadIn: () -> Unit, modifier: Modifier = Modifier
) {
    val anchor = rememberPopupAnchor()
    var page by remember { mutableStateOf(PanelTool.MENU) }
    PopupButton(anchor, "الأدوات", onOpen = { page = PanelTool.MENU; onOpen(true) }, modifier = modifier.size(40.dp), face = DotsFace)
    ToolsPopup(vm, anchor, open, onOpen, page, { page = it }, PanelTool.MENU, menu, onSaveIn, onMoreTiming, onReadIn)
    // (opened again, it is the menu)
    LaunchedEffect(open) { if (!open) { kotlinx.coroutines.delay(420); page = PanelTool.MENU } }
}

/** The panel, out of [anchor]: the menu and the small tools, one in the place of another. [root] is where it began: back from there closes it. */
@Composable
private fun ToolsPopup(
    vm: MainViewModel, anchor: PopupAnchor, open: Boolean, onOpen: (Boolean) -> Unit, page: PanelTool, onPage: (PanelTool) -> Unit, root: PanelTool, menu: EditorMenu,
    onSaveIn: (SubFormat) -> Unit, onMoreTiming: () -> Unit, onReadIn: () -> Unit
) {
    val chrome = LocalChrome.current
    val wide = chrome.wide && chrome.short
    fun across(p: PanelTool): Dp = when (p) { PanelTool.MENU -> if (wide) 560.dp else 306.dp; else -> 326.dp }
    val back = { if (page == root) onOpen(false) else onPage(if (page == PanelTool.ENCODINGS) PanelTool.ENCODING else PanelTool.MENU) }
    GlassPopup(
        visible = open, anchor = anchor, onDismiss = { onOpen(false) },
        look = remember(page, wide) { PopupLook(title = "أدوات التحرير") { room -> across(page).coerceAtMost(room.width) } }
    ) {
        BackHandler(enabled = open && page != root) { back() }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val room = LocalPopupRoom.current
        AnimatedContent(
            page,
            transitionSpec = {
                // on into a tool from the end's side, back from the start's; the glass has the new one's size from the first frame
                // to go to, whichever is the larger, so that it and what is on it go over together
                val on = (if (targetState.ordinal > initialState.ordinal) 1 else -1) * (if (rtl) -1 else 1)
                (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { on * it / 4 } + fadeIn(tween(200, delayMillis = 40)))
                    .togetherWith(slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -on * it / 6 } + fadeOut(tween(140)))
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            },
            contentAlignment = Alignment.TopStart, label = "panelTool"
        ) { p ->
            Box(Modifier.requiredWidth(across(p).coerceAtMost(room))) {
                when (p) {
                    PanelTool.MENU -> ToolsMenu(menu, wide, { t -> if (t.panel != null) onPage(t.panel) else { onOpen(false); t.action() } }) { onOpen(false); it() }
                    PanelTool.SHIFT -> {
                        val more = { onOpen(false); onMoreTiming() }
                        // (a phone on its side has no height for a row of it: it stands beside the title)
                        ToolPage("إزاحة التوقيت", back, end = if (wide) { { TextButton(more, Modifier.height(36.dp)) { Label("السرعة والمدة", fontSize = 13.sp) } } } else null) { ShiftTool(vm, if (wide) null else more) }
                    }
                    PanelTool.DIRECTION -> ToolPage("اتجاه النص", back) { DirectionTool(vm) { onOpen(false) } }
                    PanelTool.ENCODING -> ToolPage("ترميز الحفظ", back) { EncodingTool(vm, onAll = { onPage(PanelTool.ENCODINGS) }, onReadIn = { onOpen(false); onReadIn() }) }
                    PanelTool.ENCODINGS -> ToolPage("كل الترميزات", back, scrolls = false) { EncodingList(vm.editor.saveEnc, includeUtf8 = false, high = if (wide) 150.dp else 300.dp) { vm.editor.saveIn(it); onPage(PanelTool.ENCODING) } }
                    PanelTool.SAVE -> ToolPage("حفظ باسم", back) { SaveTool(vm) { onOpen(false); onSaveIn(it) } }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- the menu

@Composable
private fun ToolsMenu(menu: EditorMenu, wide: Boolean, onRun: (EditorTool) -> Unit, onUndo: (() -> Unit) -> Unit) {
    val high = if (wide) 40.dp else 44.dp
    // the rows the button's dots run to
    val first = menu.groups.firstOrNull()?.tools.orEmpty().take(PopupRows.COUNT)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp)) {
        val names = rememberLabels(menu.quick.map { it.title }, 12.sp, FontWeight.Medium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in menu.quick) QuickTool(t, names, wide, Modifier.weight(1f)) { onRun(t) }
        }
        Spacer(Modifier.height(4.dp))
        if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // two columns: the times and what is linked to them; the text
            val times = menu.groups.filterIndexed { i, _ -> i % 2 == 0 }
            val rest = menu.groups.filterIndexed { i, _ -> i % 2 == 1 }
            for (side in listOf(times, rest)) Column(Modifier.weight(1f)) {
                side.forEachIndexed { i, g -> if (i > 0) PanelLine(); for (t in g.tools) PanelRow(t, high, onUndo, first.indexOf(t)) { onRun(t) } }
            }
        } else menu.groups.forEachIndexed { i, g ->
            if (i > 0) PanelLine()
            for (t in g.tools) PanelRow(t, high, onUndo, first.indexOf(t)) { onRun(t) }
        }
    }
}

/** A press on something of the panel: a plate of light under it. */
@Composable
private fun Modifier.panelPress(src: MutableInteractionSource, corner: Dp, rest: Float = 0f): Modifier {
    val pressed by src.collectIsPressedAsState()
    val ink = androidx.compose.material3.LocalContentColor.current
    val lit by androidx.compose.animation.core.animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 60 else 260), label = "panelPress")
    return this.drawBehind { drawRoundRect(ink.copy(alpha = rest + 0.10f * lit), cornerRadius = CornerRadius(corner.toPx())) }
}

/** A tool of the file, beside its neighbours: its icon over its name. */
@Composable
private fun QuickTool(t: EditorTool, names: LabelSet, compact: Boolean, modifier: Modifier, row: Int = -1, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Column(
        modifier
            .pressScale(src)
            .clip(RoundedCornerShape(18.dp))
            .panelPress(src, 18.dp, rest = 0.055f)
            .clickable(interactionSource = src, indication = null, enabled = t.enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .alpha(if (t.enabled) 1f else 0.38f)
            .heightIn(min = if (compact) 54.dp else 64.dp)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        val ink = if (t.primary) scheme.primary else androidx.compose.material3.LocalContentColor.current
        Icon(t.icon, null, Modifier.rowIcon(row).size(22.dp), tint = ink)
        Spacer(Modifier.height(5.dp))
        Label(t.title, Modifier.rowWords(row), color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, align = TextAlign.Center, among = names)
    }
}

/** A tool on a row of its own. */
@Composable
internal fun PanelRow(t: EditorTool, high: Dp = 44.dp, onUndo: (() -> Unit) -> Unit = { it() }, /** Its place among the first rows of the menu. */ row: Int = -1, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (t.primary) scheme.primary else androidx.compose.material3.LocalContentColor.current
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .panelPress(src, 15.dp)
            .clickable(interactionSource = src, indication = null, enabled = t.enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .alpha(if (t.enabled) 1f else 0.38f)
            .heightIn(min = high)
            .padding(start = 11.dp, end = if (t.undo != null) 2.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(t.icon, null, Modifier.rowIcon(row).size(20.dp), tint = ink)
        Spacer(Modifier.width(12.dp))
        Label(t.title, (if (t.value == null) Modifier.weight(1f) else Modifier).rowWords(row), color = ink, fontSize = 15.sp, fontWeight = if (t.primary) FontWeight.SemiBold else FontWeight.Medium)
        if (t.value != null) {
            Spacer(Modifier.width(8.dp))
            PanelValue(t.value, t.named, Modifier.weight(1f))
        }
        if (t.undo != null) IconButton(onClick = { onUndo(t.undo) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Close, t.undoName, Modifier.size(16.dp), tint = scheme.onSurfaceVariant) }
        else if (t.opens != ToolOpens.NOTHING) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 2.dp).size(18.dp), tint = scheme.onSurfaceVariant.copy(alpha = 0.7f))
    }
}

/** What a tool is set to, at the end of its row: all of it, or, where there is no room for it, nothing; only a [name] of a file ends in dots. */
@Composable
private fun PanelValue(text: String, name: Boolean, modifier: Modifier) {
    val measurer = rememberTextMeasurer(3)
    val style = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(fontSize = 12.5.sp, color = Color.Unspecified))
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier.height(24.dp).semantics { this.text = AnnotatedString(text) }.drawWithCache {
            val all = measurer.measure(text, style, softWrap = false, maxLines = 1)
            val fits = size.width / all.size.width.coerceAtLeast(1)
            val s = fits.coerceAtMost(1f)
            val said = when {
                fits >= 0.86f -> all
                name && size.width >= 56.dp.toPx() -> measurer.measure(text, style, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = size.width.toInt()))
                else -> null
            }
            val rtl = layoutDirection == LayoutDirection.Rtl
            onDrawBehind {
                if (said == null) return@onDrawBehind
                val k = if (said === all) s else 1f
                val at = Offset(if (rtl) 0f else size.width - said.size.width * k, (size.height - said.size.height * k) / 2f)
                withTransform({ translate(at.x, at.y); if (k < 1f) scale(k, k, Offset.Zero) }) { drawText(said, ink) }
            }
        }
    )
}

@Composable
private fun PanelLine() {
    val ink = androidx.compose.material3.LocalContentColor.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 5.dp).height(0.7.dp).background(ink.copy(alpha = 0.13f)))
}

// ---------------------------------------------------------------------------- a small tool

@Composable
private fun ToolPage(title: String, onBack: () -> Unit, scrolls: Boolean = true, end: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", Modifier.rowIcon(PopupRows.HEAD).size(20.dp)) }
            Spacer(Modifier.width(2.dp))
            Label(title, Modifier.weight(1f).rowWords(PopupRows.HEAD), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            end?.invoke()
        }
        Column((if (scrolls) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier).fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** A choice of a small tool: its name, a word on it, and a mark on the one in use. */
@Composable
private fun PanelChoice(title: String, note: String?, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (on) scheme.primary.copy(alpha = 0.16f) else Color.Transparent)
            .panelPress(src, 16.dp, rest = if (on) 0f else 0.055f)
            .clickable(interactionSource = src, indication = null, enabled = enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Label(title, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.primary else Color.Unspecified)
            if (note != null) Text(note, fontSize = 12.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
        }
        if (on) { Spacer(Modifier.width(8.dp)); Icon(AppIcons.Done, null, Modifier.size(19.dp), tint = scheme.primary) }
    }
}

/** The times earlier or later by an amount: the lines behind the panel are seen to go with it. */
@Composable
private fun ShiftTool(vm: MainViewModel, onMore: (() -> Unit)?) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var step by remember { mutableLongStateOf(vm.s.syncAdjustMs.toLong().coerceIn(10L, 3_600_000L)) }
    var total by remember(ed.document) { mutableLongStateOf(0L) }
    val picked = ed.selection()
    var scope by remember(picked.isEmpty()) { mutableStateOf(if (picked.isEmpty()) SyncTools.Scope.ALL else SyncTools.Scope.SELECTED_AND_FORWARD) }
    fun size(ms: Long) { step = ms.coerceIn(10L, 3_600_000L); vm.s.syncAdjustMs = step.toInt() }
    fun shift(sign: Int) {
        ed.retimeAll(SyncTools.adjust(ed.cues.map { it.e }, sign * step, scope, picked))
        total += sign * step
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            StepRound("−") { size(step - if (step > 1000) 500 else 100) }
            // (the figure and then its unit, as the page is read)
            Label("\u2067${Words.seconds(step, 3)}\u2069", Modifier.width(132.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, align = TextAlign.Center, tail = false)
            StepRound("+") { size(step + if (step >= 1000) 500 else 100) }
        }
    }
    Segmented(listOf(100L to "0.1", 250L to "0.25", 500L to "0.5", 1000L to "1", 5000L to "5"), step) { size(it) }
    if (picked.isNotEmpty()) Segmented(listOf(SyncTools.Scope.ALL to "الكل", SyncTools.Scope.SELECTED to "المحدد", SyncTools.Scope.SELECTED_AND_FORWARD to "المحدد وما بعده"), scope) { scope = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LiquidButton(onClick = { shift(-1) }, material = GlassMaterial.Clear, minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.weight(1f)) { Label("تقديم") }
        LiquidButton(onClick = { shift(1) }, material = GlassMaterial.Tinted, minHeight = 42.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.weight(1f)) { Label("تأخير") }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (total == 0L) (if (picked.isEmpty()) Words.lines(ed.cues.size) else "المحدد: ${Words.lines(picked.size)}")
            else "إجمالي الإزاحة: " + Words.ltr((if (total < 0) "−" else "+") + String.format(Locale.US, "%.3f", abs(total) / 1000.0)) + "\u00A0ث",
            Modifier.weight(1f).padding(horizontal = 6.dp), fontSize = 13.sp, color = if (total == 0L) scheme.onSurfaceVariant else scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        IconButton(onClick = { ed.undo(); if (total != 0L) total = 0L }, enabled = ed.canUndo, modifier = Modifier.size(36.dp)) { Icon(AppIcons.Undo, "تراجع", Modifier.size(20.dp)) }
    }
    if (onMore != null) PanelRow(EditorTool(AppIcons.Clock, "السرعة والمدة", opens = ToolOpens.PAGE)) { onMore() }
}

@Composable
private fun StepRound(sign: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val ink = androidx.compose.material3.LocalContentColor.current
    Box(
        Modifier.size(40.dp).pressScale(src).clip(RoundedCornerShape(50)).panelPress(src, 20.dp, rest = 0.075f)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(sign, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ink) }
}

/** How the text is shown, and what sets its direction right for good. */
@Composable
private fun DirectionTool(vm: MainViewModel, onDone: () -> Unit) {
    val ed = vm.editor
    val picked = ed.marking && ed.marked.isNotEmpty()
    SwitchRow("من اليمين إلى اليسار (RTL)", "لعرض النص داخل المحرر فقط، ولا يغيّر الملف", ed.rtlMode) { vm.s.editorRtl = it; ed.rtlMode = it }
    Text(
        if (picked) "إصلاح الأسطر المحددة (${ed.marked.size})" else "إصلاح كل الأسطر (${ed.cues.size})",
        Modifier.padding(horizontal = 6.dp), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary
    )
    for (t in RtlTool.entries) PanelChoice(t.title, t.note, on = false) {
        val n = if (picked) ed.marked.size else ed.cues.size
        if (picked) ed.rtlToolMarked(t) else ed.rtlTool(null, t)
        vm.message = "«${t.title}» على ${Words.ofLines(n)} (يمكن التراجع)"
        onDone()
    }
}

/** What the file is written in when it is saved. */
@Composable
private fun EncodingTool(vm: MainViewModel, onAll: () -> Unit, onReadIn: () -> Unit) {
    val ed = vm.editor
    val read = ed.readEnc
    val missing = remember(ed.saveEnc, ed.cues.toList(), ed.format) { ed.unmappable() }
    val now = ed.saveEnc
    PanelChoice("UTF-8 مع BOM", "الموصى به، ويدعمه أندرويد وويندوز", now == TextEnc.Utf8WithBom) { ed.saveIn(TextEnc.Utf8WithBom) }
    PanelChoice("UTF-8 بدون BOM", "بدون علامة BOM في بداية الملف", now == TextEnc.Utf8WithoutBom) { ed.saveIn(TextEnc.Utf8WithoutBom) }
    if (read != null && !read.isUtf8) PanelChoice(read.title, "ترميز الملف الأصلي", now == read) { ed.saveIn(read) }
    if (!now.isUtf8 && now != read) PanelChoice(now.title, Words.ltr(now.javaName), true) { }
    if (missing > 0) Text(
        "حروف لا يدعمها هذا الترميز: $missing، وستُحفظ «?».", Modifier.padding(horizontal = 6.dp),
        color = MaterialTheme.colorScheme.error, fontSize = 12.5.sp, lineHeight = 18.sp
    )
    Column(Modifier.fillMaxWidth()) {
        PanelRow(EditorTool(AppIcons.Encoding, "ترميز آخر", opens = ToolOpens.PANEL)) { onAll() }
        PanelRow(EditorTool(AppIcons.Eye, "إعادة فتح الملف بترميز آخر", opens = ToolOpens.PAGE)) { onReadIn() }
    }
}

/** The format to save in. */
@Composable
private fun SaveTool(vm: MainViewModel, onPick: (SubFormat) -> Unit) {
    val now = vm.editor.format
    for (f in SubFormat.entries) PanelChoice(Words.ltr(f.title), Words.ltr(f.ext) + if (f == now) " • الصيغة الحالية" else "", f == now) { onPick(f) }
    Text("عند تغيير الصيغة تُحوَّل الوسوم تلقائيًا، ويمكن التراجع.", Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------------------------------------------------------------------------- the same tools on a tablet's page

/** 3.0.54: the tools laid on the page itself, under the open line of a tablet, in one card; 3.0.57: a small tool grows out of its own row. */
@Composable
internal fun EditorToolsCard(vm: MainViewModel, menu: EditorMenu, onSaveIn: (SubFormat) -> Unit, onMoreTiming: () -> Unit, onReadIn: () -> Unit, modifier: Modifier = Modifier) {
    val dark = isDarkScheme()
    val anchor = rememberPopupAnchor()
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(PanelTool.SHIFT) }
    var root by remember { mutableStateOf(PanelTool.SHIFT) }
    Column(modifier.fillMaxWidth()) {
        Label("أدوات الملف", Modifier.padding(start = 6.dp, bottom = 5.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        // 3.0.57: as the glass has them: what is done to the file at a touch, then its tools, a column for each kind
        ToolPlate(dark) {
            Column(Modifier.padding(8.dp)) {
                @Composable fun placed(t: EditorTool, modifier: Modifier, quick: Boolean, tool: @Composable (() -> Unit) -> Unit) {
                    val spot = remember { arrayOfNulls<Rect>(1) }
                    val lies = remember { PopupRows() }
                    lies.centred = quick
                    val face = if (t.panel == null) null else {
                        val name = rememberLabels(remember(t.title) { listOf(t.title) }, (if (quick) 12 else 15).sp, FontWeight.Medium)
                        val icon = rememberVectorPainter(t.icon)
                        remember(name, icon) { ToolFace(name.whole(0), if (quick) 12f else 15f, icon, lies) }
                    }
                    Box(modifier.onPlaced { lies.on(it) }.onGloballyPositioned { if (it.isAttached) spot[0] = it.boundsInRoot() }) {
                        CompositionLocalProvider(LocalPopupRows provides lies) {
                            tool { if (t.panel != null) { anchor.at = spot[0]; anchor.face = face; root = t.panel; page = t.panel; open = true } else t.action() }
                        }
                    }
                }
                val names = rememberLabels(menu.quick.map { it.title }, 12.sp, FontWeight.Medium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (t in menu.quick) placed(t, Modifier.weight(1f), quick = true) { run -> QuickTool(t, names, true, Modifier.fillMaxWidth(), row = 0, run) }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in menu.groups) Column(Modifier.weight(1f)) {
                        Label(g.title, Modifier.padding(start = 11.dp, bottom = 2.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        for (t in g.tools) placed(t, Modifier.fillMaxWidth(), quick = false) { run -> PanelRow(t, row = 0, onClick = run) }
                    }
                }
            }
        }
    }
    ToolsPopup(vm, anchor, open, { open = it }, page, { page = it }, root, menu, onSaveIn, onMoreTiming, onReadIn)
}

/** A plate of the page's own glass: lit from above, a fine line round it. */
@Composable
private fun ToolPlate(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    val fill = if (dark) scheme.surfaceContainerHighest.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.62f)
    val edge = Color.White.copy(alpha = if (dark) 0.13f else 0.8f)
    val sheen = Color.White.copy(alpha = if (dark) 0.05f else 0.35f)
    Box(
        Modifier.fillMaxWidth().clip(shape).drawBehind {
            val o = shape.createOutline(size, layoutDirection, this)
            drawOutline(o, fill)
            drawOutline(o, Brush.verticalGradient(listOf(sheen, Color.Transparent), 0f, size.height * 0.36f))
            drawOutline(o, edge, style = Stroke(0.9.dp.toPx()))
        }
    ) { content() }
}
