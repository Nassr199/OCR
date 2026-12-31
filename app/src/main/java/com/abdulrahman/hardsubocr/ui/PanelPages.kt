package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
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

// ============================================================================ the pages of a glass panel, and what small tools are made of

// ---------------------------------------------------------------------------- from the menu into a tool, and back
//
// 3.0.58: into a tool and out of it again are one movement, the same way there and back, told by how deep one stands
// ([PopupMotion.depth]): the menu goes up until the row that was touched is where a tool has its heading, and the row becomes it, its
// icon the way back; the other rows go, and what the tool has comes in under the heading, as far from it as it will be, while the glass
// goes over to its size: all of it one piece, by one spring, nothing across anything else. It can be turned round anywhere on the way.
// The menu is never left: it stays made, where it was in the list, and it is there when the heading has gone back to its row.

/** Where the icon of a row (its middle) and its words (their beginning) are, px from the side the panel is held by and from its top; [sp] the size of the words. */
internal class RowSpot(val icon: Offset, val words: Offset, val sp: Float)

/** The panel's pages, one deeper than the other. */
@Stable
internal class PanelTrail(val anchor: PopupAnchor) {
    val motion get() = anchor.motion
    /** From the first page to the one shown, and after it the one still on its way out. */
    var lanes by mutableStateOf(emptyList<Any>())
        private set
    /** Those that are made and laid out, seen or not. */
    val made = mutableStateListOf<Any>()
    private val pages = HashMap<Any, PanelPage>()
    /** Where the row is that a page came out of, on the page before it. */
    val spots = HashMap<Any, RowSpot>()

    fun page(t: Any) = pages.getOrPut(t) { PanelPage(t, this) }
    fun go(path: List<Any>) { lanes = path + lanes.drop(path.size); path.forEach { make(it) } }
    fun only(path: List<Any>) { lanes = path; made.removeAll { it !in path } }
    fun make(t: Any) { if (t !in made) made.add(t) }
    /** From a row of [here] into [to]: where the row is, is kept for the way there and the way back. */
    fun leave(here: Any, to: Any) { page(here).spot(to)?.let { spots[to] = it } }

    /** Which of [lanes] are seen at all, a bit for each. */
    val seen by derivedStateOf {
        val d = motion.depth
        lanes.indices.sumOf { i -> if (if (d >= i) d - i < GOES else i - d < 0.985f) 1 shl i else 0 }
    }

    /** Whether anything of the page [t] is to be seen now: it stands there, or is on its way. */
    fun sees(t: Any): Boolean = motion.up && lanes.indexOf(t).let { it >= 0 && seen shr it and 1 == 1 }

    companion object {
        /** The page that is left has gone this far into the way. */
        const val GOES = 0.82f
    }
}

/** One page of the panel, and where it is on the way. Read as things are drawn. */
@Stable
internal class PanelPage(val tool: Any, val trail: PanelTrail) {
    var at: LayoutCoordinates? = null
    private val icons = HashMap<Any, LayoutCoordinates>()
    private val words = HashMap<Any, LayoutCoordinates>()
    private val sizes = HashMap<Any, FloatArray>()
    private val lane: Int get() = trail.lanes.indexOf(tool)
    /** 0: it stands in its place; 1: it has gone, into one of its tools. */
    val under: Float get() = lane.let { if (it < 0) 0f else (trail.motion.depth - it).coerceIn(0f, 1f) }
    /** 0: it is still its row on the page before it; 1: it stands in its place. */
    val come: Float get() = lane.let { if (it <= 0) 1f else (trail.motion.depth - it + 1).coerceIn(0f, 1f) }
    /** The page that comes out of this one, or goes back into it. */
    val next: PanelPage? get() = lane.let { if (it < 0) null else trail.lanes.getOrNull(it + 1)?.let(trail::page) }
    val from: RowSpot? get() = if (lane > 0) trail.spots[tool] else null

    private fun side(x: Float): Float = if (trail.anchor.byRight) x - (at?.size?.width ?: 0) else x

    fun iconAt(t: Any, c: LayoutCoordinates) { icons[t] = c }
    /** [wide]: how much of its place the words take, in the middle of it (0: they begin where it does). */
    fun wordsAt(t: Any, c: LayoutCoordinates, sp: Float, wide: Float) { words[t] = c; sizes[t] = floatArrayOf(sp, wide) }
    fun spot(t: Any): RowSpot? {
        val root = at?.takeIf { it.isAttached } ?: return null
        val i = icons[t]?.takeIf { it.isAttached }?.let { root.localBoundingBoxOf(it, clipBounds = false) } ?: return null
        val w = words[t]?.takeIf { it.isAttached }?.let { root.localBoundingBoxOf(it, clipBounds = false) } ?: return null
        val (sp, wide) = sizes[t] ?: return null
        val rtl = rtl
        val x = if (wide > 0f) w.center.x + (if (rtl) wide else -wide) / 2f else if (rtl) w.right else w.left
        return RowSpot(Offset(side(i.center.x), i.center.y), Offset(side(x), w.center.y), sp)
    }
    var rtl = true
    var density = 1f
    /** Where its heading is, once it stands (a [ToolPage]'s). */
    fun head(): RowSpot {
        val w = (at?.size?.width ?: 0).toFloat()
        fun x(dp: Float) = side(if (rtl) w - dp * density else dp * density)
        return RowSpot(Offset(x(28f), 28f * density), Offset(x(50f), 28f * density), 16f)
    }
    /** How far [row] goes to be the heading, px; all that is on the panel goes with it. */
    fun lift(row: RowSpot?): Float = if (row == null) 0f else 28f * density - row.words.y
}

internal val LocalPanelPage = staticCompositionLocalOf<PanelPage?> { null }

/** The pages of the panel laid one over the other by the side and the edge the glass is held by; as large as the last of [path], which is the one shown. */
@Composable
internal fun PanelPages(trail: PanelTrail, path: List<Any>, across: (Any) -> Dp, content: @Composable (Any) -> Unit) {
    val room = LocalPopupRoom.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dots = LocalDensity.current.density
    remember(trail, path) { trail.go(path) }
    SideEffect { trail.motion.deep(path.lastIndex) }
    val shown = path.last()
    Layout(content = {
        for (p in trail.made.toList()) key(p) {
            val pg = remember { trail.page(p) }
            pg.rtl = rtl; pg.density = dots
            Box(
                Modifier
                    .graphicsLayer { pg.under.let { u -> if (u > 0f) translationY = pg.lift(pg.next?.from) * u } }
                    .drawWithContent { goes(pg) }
                    .onPlaced { pg.at = it }
                    .then(HiddenElement(p != shown))
            ) { CompositionLocalProvider(LocalPanelPage provides pg) { content(p) } }
        }
    }) { all, c ->
        val pages = trail.made.toList()
        val laid = all.mapIndexed { k, m -> across(pages[k]).coerceAtMost(room).roundToPx().let { w -> m.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = c.maxHeight)) } }
        val now = laid[pages.indexOf(shown)]
        layout(now.width, now.height) {
            val seen = trail.seen
            trail.lanes.forEachIndexed { i, t ->
                val k = pages.indexOf(t)
                if (k < 0 || seen shr i and 1 == 0) return@forEachIndexed
                laid[k].place(if (trail.anchor.byRight) now.width - laid[k].width else 0, if (trail.anchor.byTop) 0 else now.height - laid[k].height, i.toFloat())
            }
        }
    }
}

/**
 * A page that is left: the row that was touched gives way to the heading at once; what is under it goes before what the tool has comes
 * there; what is over it, where nothing comes, goes with the way.
 */
private fun ContentDrawScope.goes(pg: PanelPage) {
    val u = pg.under
    if (u <= 0f) { drawContent(); return }
    val row = pg.next?.from
    fun part(top: Float, bottom: Float, alpha: Float) {
        if (alpha <= 0.004f || bottom <= top) return
        val all = Rect(0f, top, size.width, bottom)
        drawContext.canvas.saveLayer(all, Paint().also { it.alpha = alpha })
        drawContext.canvas.clipRect(all)
        drawContent()
        drawContext.canvas.restore()
    }
    if (row == null) { part(0f, size.height, 1f - smoothstep(0f, 0.5f, u)); return }
    val top = (min(row.icon.y, row.words.y) - 19.dp.toPx()).coerceAtLeast(0f)
    val bottom = (max(row.icon.y, row.words.y) + 19.dp.toPx()).coerceAtMost(size.height)
    part(0f, top, 1f - smoothstep(0.15f, PanelTrail.GOES, u))
    part(top, bottom, 1f - smoothstep(0.08f, 0.30f, u))
    part(bottom, size.height, 1f - smoothstep(0f, 0.44f, u))
}

/** The icon of a row that opens [to] here: on its way to the heading of what it opened, or back from there. */
@Composable
internal fun Modifier.rowGoes(to: Any?): Modifier {
    val pg = LocalPanelPage.current
    if (pg == null || to == null) return this
    return onPlaced { pg.iconAt(to, it) }.graphicsLayer {
        val u = pg.under
        val next = pg.next
        if (u <= 0f || next?.tool != to) return@graphicsLayer
        val row = next.from ?: return@graphicsLayer
        val d = next.head().icon - row.icon
        translationX = d.x * u; translationY = (d.y - pg.lift(row)) * u
    }
}

/** And its words, [sp] large; [wide]: how much of their place they take, in the middle of it (0: they begin where it does); [scale]: how much of that size they were given. */
@Composable
internal fun Modifier.rowSays(to: Any?, sp: Float, wide: Float = 0f, scale: () -> Float = ONE): Modifier {
    val pg = LocalPanelPage.current
    if (pg == null || to == null) return this
    return onPlaced { pg.wordsAt(to, it, sp * scale(), wide * scale()) }.graphicsLayer {
        val u = pg.under
        val next = pg.next
        if (u <= 0f || next?.tool != to) return@graphicsLayer
        val row = next.from ?: return@graphicsLayer
        val d = next.head().words - row.words
        translationX = d.x * u; translationY = (d.y - pg.lift(row)) * u
        val k = lerpF(1f, 16f / (sp * scale()), u)
        // (from where the words begin)
        val begins = if (wide <= 0f) (if (pg.rtl) 1f else 0f) else 0.5f + (if (pg.rtl) wide else -wide) * scale() / 2f / size.width.coerceAtLeast(1f)
        transformOrigin = TransformOrigin(begins, 0.5f)
        scaleX = k; scaleY = k
    }
}

private val ONE = { 1f }

/** What a tool's heading is made of, out of the row it was: its [icon], or its words. */
@Composable
internal fun Modifier.headComes(icon: Boolean): Modifier {
    val pg = LocalPanelPage.current ?: return this
    return graphicsLayer {
        val c = pg.come
        if (c >= 1f) return@graphicsLayer
        val row = pg.from
        alpha = when {
            row == null -> smoothstep(0.3f, 0.8f, c)
            !icon -> smoothstep(0f, 0.18f, c)
            // (an icon over its words comes to stand before them only at the end of the way)
            abs(row.icon.y - row.words.y) > 8f * pg.density -> smoothstep(0.5f, 0.86f, c)
            else -> smoothstep(0.06f, 0.32f, c)
        }
        if (row == null) return@graphicsLayer
        val head = pg.head()
        val d = if (icon) row.icon - head.icon else row.words - head.words
        translationX = d.x * (1f - c); translationY = d.y * (1f - c)
        if (icon) return@graphicsLayer
        transformOrigin = TransformOrigin(if (pg.rtl) 1f else 0f, 0.5f)
        val k = lerpF(row.sp / head.sp, 1f, c)
        scaleX = k; scaleY = k
    }
}

/** What a tool has under its heading. */
@Composable
internal fun Modifier.toolComes(): Modifier {
    val pg = LocalPanelPage.current ?: return this
    return graphicsLayer {
        val c = pg.come
        if (c >= 1f) return@graphicsLayer
        alpha = smoothstep(0.26f, 0.76f, c)
        translationY = -pg.lift(pg.from) * (1f - c)
    }
}

/** What a row opens in the panel is made as the finger comes down on it: when it lifts, there is nothing left to be made on the way. */
@Composable
internal fun MadeAtTheTouch(src: MutableInteractionSource, to: Any?) {
    val pg = LocalPanelPage.current ?: return
    if (to == null) return
    LaunchedEffect(src, to) { src.interactions.collect { if (it is PressInteraction.Press) pg.trail.make(to) } }
}

/** A press on something of the panel: a plate of light under it. */
@Composable
internal fun Modifier.panelPress(src: MutableInteractionSource, corner: Dp, rest: Float = 0f): Modifier {
    val pressed by src.collectIsPressedAsState()
    val ink = androidx.compose.material3.LocalContentColor.current
    val lit by androidx.compose.animation.core.animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 60 else 260), label = "panelPress")
    return this.drawBehind { drawRoundRect(ink.copy(alpha = rest + 0.10f * lit), cornerRadius = CornerRadius(corner.toPx())) }
}

/** A tool of the file, beside its neighbours: its icon over its name. */
@Composable
internal fun QuickTool(t: EditorTool, names: LabelSet, compact: Boolean, modifier: Modifier, row: Int = -1, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    MadeAtTheTouch(src, t.panel)
    Column(
        modifier
            .pressScale(src)
            .panelPress(src, 18.dp, rest = 0.055f)
            .clickable(interactionSource = src, indication = null, enabled = t.enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .alpha(if (t.enabled) 1f else 0.38f)
            .heightIn(min = if (compact) 54.dp else 64.dp)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        val ink = if (t.primary) scheme.primary else androidx.compose.material3.LocalContentColor.current
        Icon(t.icon, null, Modifier.rowIcon(row).rowGoes(t.panel).size(22.dp), tint = ink)
        Spacer(Modifier.height(5.dp))
        val wide = if (t.panel == null) 0f else remember(names, t.title) { names.wide(t.title) }
        Label(t.title, Modifier.rowWords(row).rowSays(t.panel, 12f, wide) { names.scale }, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, align = TextAlign.Center, among = names)
    }
}

/** A tool on a row of its own. */
@Composable
internal fun PanelRow(t: EditorTool, high: Dp = 44.dp, onUndo: (() -> Unit) -> Unit = { it() }, /** Its place among the first rows of the menu. */ row: Int = -1, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (t.primary) scheme.primary else androidx.compose.material3.LocalContentColor.current
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    MadeAtTheTouch(src, t.panel)
    Row(
        Modifier
            .fillMaxWidth()
            .panelPress(src, 15.dp)
            .clickable(interactionSource = src, indication = null, enabled = t.enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .alpha(if (t.enabled) 1f else 0.38f)
            .heightIn(min = high)
            .padding(start = 11.dp, end = if (t.undo != null) 2.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(t.icon, null, Modifier.rowIcon(row).rowGoes(t.panel).size(20.dp), tint = ink)
        Spacer(Modifier.width(12.dp))
        Label(t.title, (if (t.value == null) Modifier.weight(1f) else Modifier).rowWords(row).rowSays(t.panel, 15f), color = ink, fontSize = 15.sp, fontWeight = if (t.primary) FontWeight.SemiBold else FontWeight.Medium)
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
internal fun PanelValue(text: String, name: Boolean, modifier: Modifier) {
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
internal fun PanelLine() {
    val ink = androidx.compose.material3.LocalContentColor.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 5.dp).height(0.7.dp).background(ink.copy(alpha = 0.13f)))
}

// ---------------------------------------------------------------------------- a small tool

@Composable
internal fun ToolPage(title: String, onBack: () -> Unit, scrolls: Boolean = true, end: (@Composable () -> Unit)? = null, /** Of what it is, where the same tool serves two things. */ of: String? = null, /** Under it, always in sight. */ foot: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    // (its measures are told to [PanelPage.head])
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).panelPress(src, 20.dp).clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", Modifier.rowIcon(PopupRows.HEAD).headComes(icon = true).size(20.dp))
            }
            Spacer(Modifier.width(2.dp))
            Label(title, (if (of == null) Modifier.weight(1f) else Modifier).rowWords(PopupRows.HEAD).headComes(icon = false), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (of != null) Label(of, Modifier.weight(1f).toolComes().padding(start = 7.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (end != null) Box(Modifier.toolComes()) { end() }
        }
        Column((if (scrolls) Modifier.weight(1f, fill = false).toolComes().verticalScroll(rememberScrollState()) else Modifier.toolComes()).fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        if (foot != null) Box(Modifier.toolComes()) { foot() }
    }
}

/** A choice of a small tool: its name, a word on it, and a mark on the one in use. */
@Composable
internal fun PanelChoice(title: String, note: String?, on: Boolean, enabled: Boolean = true, /** What stands for it elsewhere. */ sign: String? = null, onClick: () -> Unit) {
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
        if (sign != null) {
            Text(
                sign, Modifier.width(if (sign.length > 2) 38.dp else 28.dp), maxLines = 1, softWrap = false, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (on) scheme.primary else scheme.onSurfaceVariant,
                textAlign = TextAlign.Center, style = TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
            )
            Spacer(Modifier.width(11.dp))
        }
        Column(Modifier.weight(1f)) {
            Label(title, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.primary else Color.Unspecified)
            if (note != null) Text(note, fontSize = 12.sp, lineHeight = 17.sp, color = scheme.onSurfaceVariant)
        }
        if (on) { Spacer(Modifier.width(8.dp)); Icon(AppIcons.Done, null, Modifier.size(19.dp), tint = scheme.primary) }
    }
}

@Composable
internal fun StepRound(sign: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val ink = androidx.compose.material3.LocalContentColor.current
    Box(
        Modifier.size(40.dp).pressScale(src).clip(RoundedCornerShape(50)).panelPress(src, 20.dp, rest = 0.075f)
            .clickable(interactionSource = src, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(sign, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ink) }
}
