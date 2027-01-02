package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssColor
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.WrittenLine
import com.abdulrahman.hardsubocr.ui.theme.Label

// ============================================================================ the tags in the field a line is written in (3.0.59)

/** How much room a sign of tags takes among the letters. */
private val SIGN_WIDE = 23.sp

/**
 * The field's text as it is seen: a gap for each sign, which [drawSigns] fills; letters as heavy, as slanted and as struck as the tags
 * make them; those that are chosen while the field is not written in ([chosen]) lit.
 */
internal class SignInk(private val line: WrittenLine, private val style: AssStyle, private val chosen: IntRange?, private val lit: Color, private val under: VisualTransformation) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val base = under.filter(text).text
        val t = text.text
        val said = buildAnnotatedString {
            append(base.text.map { if (line.braces(it) != null) '\u00A0' else it }.joinToString(""))
            for (s in base.spanStyles) addStyle(s.item, s.start, s.end)
            // (each run of letters by the tags before it)
            val plain = TagLine.parse(line.lead + t.map { line.braces(it) ?: it.toString() }.joinToString(""))
            var from = 0; var letters = 0
            fun run(to: Int) {
                if (to > from) {
                    val l = plain.look(letters, style)
                    val lines = listOfNotNull(TextDecoration.Underline.takeIf { l.underline }, TextDecoration.LineThrough.takeIf { l.strikeout })
                    if (l.bold && !style.bold || l.italic || lines.isNotEmpty()) addStyle(
                        SpanStyle(fontWeight = if (l.bold && !style.bold) FontWeight.Bold else null, fontStyle = if (l.italic) FontStyle.Italic else null, textDecoration = if (lines.isEmpty()) null else TextDecoration.combine(lines)), from, to
                    )
                }
                letters += to - from
            }
            for (k in t.indices) if (line.braces(t[k]) != null) { run(k); addStyle(SpanStyle(letterSpacing = SIGN_WIDE), k, k + 1); from = k + 1 }
            run(t.length)
            if (chosen != null && !chosen.isEmpty() && chosen.first >= 0 && chosen.last < t.length) addStyle(SpanStyle(background = lit), chosen.first, chosen.last + 1)
        }
        return TransformedText(said, OffsetMapping.Identity)
    }
}

/** The pictures of the signs, by what stands between the braces. */
internal class SignLook(val icon: ImageVector, /** A colour: a drop of it. */ val color: Int?, /** It ends something. */ val ends: Boolean, val more: Boolean)

internal fun signLook(braces: String): SignLook {
    val tags = TagLine.parse(braces).let { l -> l.places.flatMap { k -> l.groups(k).flatMap { it.tags.orEmpty() } } }.filter { it.name.isNotEmpty() }
    if (tags.isEmpty()) return SignLook(AppIcons.EditNote, null, ends = false, more = false)
    val said = AssWords.say(tags.first())
    return SignLook(said.icon, said.color, ends = tags.all(::ends), more = tags.size > 1)
}
private fun ends(t: AssTag) = when (t.name) { "b", "i", "u", "s" -> t.num(0) == 0.0; "r" -> t.arg(0) == null; else -> t.arg(0) == null }

/** The signs on their gaps, in the text as it is laid out. */
internal fun DrawScope.drawSigns(laid: TextLayoutResult?, line: WrittenLine, looks: (String) -> SignLook, painters: Map<ImageVector, VectorPainter>, accent: Color, ink: Color) {
    val r = laid ?: return
    val n = r.layoutInput.text.length
    for (k in line.signsAt()) {
        if (k >= n) break
        val b = r.getBoundingBox(k)
        val look = looks(line.braces(line.text[k]) ?: continue)
        val high = minOf(b.height, 22.sp.toPx())
        val w = (b.width - 3.dp.toPx()).coerceAtLeast(6.dp.toPx())
        val at = Rect(Offset(b.center.x - w / 2f, b.center.y - high / 2f), Size(w, high))
        drawRoundRect(accent.copy(alpha = if (look.ends) 0.07f else 0.16f), at.topLeft, at.size, CornerRadius(7.dp.toPx()))
        if (look.ends) drawRoundRect(accent.copy(alpha = 0.34f), at.topLeft, at.size, CornerRadius(7.dp.toPx()), Stroke(1.dp.toPx()))
        val c = accent.copy(alpha = if (look.ends) 0.6f else 1f)
        if (look.color != null) drop(look.color, at.center, 5.6.dp.toPx(), ink.copy(alpha = 0.45f))
        else painters[look.icon]?.let { p -> val s = 13.5.dp.toPx(); translate(at.center.x - s / 2f, at.center.y - s / 2f) { with(p) { draw(Size(s, s), colorFilter = ColorFilter.tint(c)) } } }
        if (look.ends) drawLine(c, at.center + Offset(5.dp.toPx(), -5.5.dp.toPx()), at.center + Offset(-5.dp.toPx(), 5.5.dp.toPx()), 1.4.dp.toPx())
        if (look.more) drawCircle(accent, 2.dp.toPx(), Offset(at.right - 3.5.dp.toPx(), at.top + 3.5.dp.toPx()))
    }
}

/** The painters of the icons [icons], as many as there are of them. */
@Composable
internal fun rememberPainters(icons: List<ImageVector>): Map<ImageVector, VectorPainter> {
    val out = HashMap<ImageVector, VectorPainter>()
    for (i in icons.distinct()) androidx.compose.runtime.key(i) { out[i] = rememberVectorPainter(i) }
    return out
}

// ============================================================================ under the field: the line's style, and what is done to its look

/** Told to the panel: where a button of a plate is, as the panel grows out of it. */
private class Spot { var at: Rect? = null }

/** An icon out of which a panel grows: [onOpen] is told where it is and what lies on it. */
@Composable
internal fun GrowsButton(icon: ImageVector, name: String, enabled: Boolean, onOpen: (Rect?, PopupFace) -> Unit) {
    val spot = remember { Spot() }
    val painter: Painter = rememberVectorPainter(icon)
    val face = remember(painter) { IconFace(painter, 24.dp) }
    androidx.compose.material3.IconButton(onClick = { onOpen(spot.at, face) }, enabled = enabled, modifier = Modifier.size(42.dp).onGloballyPositioned { if (it.isAttached) spot.at = it.boundsInRoot() }) { Icon(icon, name) }
}

/** A button of the bar that opens the panel at [to]. */
@Composable
private fun OpensPanel(panel: TagPanel, icon: ImageVector, name: String, to: TagPage, before: () -> Unit, content: @Composable () -> Unit = { Icon(icon, name, Modifier.size(20.dp)) }) {
    val spot = remember { Spot() }
    val painter: Painter = rememberVectorPainter(icon)
    val face = remember(painter) { IconFace(painter, 20.dp) }
    Box(
        Modifier.size(40.dp).onGloballyPositioned { if (it.isAttached) spot.at = it.boundsInRoot() }.tapped(name, 20.dp) { before(); panel.show(to, spot.at, face) },
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * Under a line's text: its style, whose glass grows into all the styles of the file, and what is done most to its letters; what is
 * chosen of them, or all of them.
 */
@Composable
internal fun LookBar(vm: MainViewModel, live: Boolean, modifier: Modifier = Modifier, panel: TagPanel = vm.tags, picker: StylePicker = vm.stylePicker) {
    val hands = panel.hands
    val focus = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    // (the marks of the choice go with the keyboard: the letters that were chosen stay chosen, and lit)
    val leaves = { focus.clearFocus() }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StyleButton(hands, picker, live, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        GlassPlate {
            val bold = hands.over(com.abdulrahman.hardsubocr.core.AssProp.BOLD).let { it != null && it != 0.0 }
            val italic = hands.over(com.abdulrahman.hardsubocr.core.AssProp.ITALIC).let { it != null && it != 0.0 }
            PlateButton(AppIcons.Bold, "عريض", tint = if (bold && live) scheme.primary else LocalContentColor.current, glyph = 21.dp) { hands.flag(com.abdulrahman.hardsubocr.core.AssProp.BOLD) }
            PlateButton(AppIcons.Italic, "مائل", tint = if (italic && live) scheme.primary else LocalContentColor.current, glyph = 21.dp) { hands.flag(com.abdulrahman.hardsubocr.core.AssProp.ITALIC) }
            val ink = LocalContentColor.current
            OpensPanel(panel, AppIcons.Palette, "الألوان", TagPage.COLORS, { panel.color = 0; leaves() }) {
                val c = if (live) hands.colorOver(0) ?: hands.look.color(0) else 0x00FFFFFF
                Box(Modifier.size(20.dp).drawBehind { drop(c, center, 9.dp.toPx(), ink.copy(alpha = 0.55f)); drawCircle(ink.copy(alpha = 0.14f), 10.dp.toPx(), center, style = Stroke(1.dp.toPx())) })
            }
            OpensPanel(panel, AppIcons.Tags, "الوسوم", TagPage.ALL, { leaves() })
        }
    }
}

/** The style of the line, a word of it in its own look, and the way to the others. */
@Composable
private fun StyleButton(hands: LineHands, picker: StylePicker, live: Boolean, modifier: Modifier) {
    val ed = hands.ed
    val scheme = MaterialTheme.colorScheme
    // (two lines are there for a moment, the one that shuts and the one that opens: the glass is of the one that is open)
    val mine = remember { PopupAnchor() }
    val name = hands.first?.let(ed::styleName) ?: ""
    val style = hands.style
    val ink = scheme.onSurface
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(4)
    val down = rememberVectorPainter(Icons.Filled.KeyboardArrowDown)
    val words = androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.Unspecified))
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val face = remember(name, style, measurer, words, rtl) {
        PopupFace { g, a, _, t, c, _ ->
            val gone = 1f - smoothstep(0.1f, 0.42f, t)
            if (gone <= 0.004f) return@PopupFace
            // it stays at the side the glass is held by, and at its height on the button
            val side = 13.dp.toPx()
            val y = lerpF(a.center.y, a.center.y.coerceIn(g.rect.top + a.height / 2f, maxOf(g.rect.top + a.height / 2f, g.rect.bottom - a.height / 2f)), t.coerceIn(0f, 1f))
            val start = if (rtl) a.right - side else a.left + side
            val dir = if (rtl) -1f else 1f
            val dot = Offset(start + dir * 9.dp.toPx(), y)
            styleDot(style, dot, 9.dp.toPx(), c, gone)
            val room = a.width - 2 * side - 18.dp.toPx() - 8.dp.toPx() - 20.dp.toPx()
            if (room > 12.dp.toPx()) {
                val said = measurer.measure(Words.apart(name), words, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = room.toInt()))
                val x = start + dir * 26.dp.toPx()
                drawText(said, c, Offset(if (rtl) x - said.size.width else x, y - said.size.height / 2f), alpha = gone)
            }
            val s = 18.dp.toPx(); val end = if (rtl) a.left + side - 4.dp.toPx() else a.right - side + 4.dp.toPx() - s
            translate(end, y - s / 2f) { with(down) { draw(Size(s, s), alpha = 0.6f * gone, colorFilter = ColorFilter.tint(c)) } }
        }
    }
    PopupButton(if (live) picker.anchor else mine, "النمط: $name", onOpen = { picker.show() }, modifier = modifier.height(40.dp), ink = ink, face = face)
}

/** A style in one round mark: its fill, in its border. */
internal fun DrawScope.styleDot(s: AssStyle, at: Offset, r: Float, ring: Color, alpha: Float = 1f) {
    val edge = assColor(AssColor.withAlpha(s.outline, 0)); val fill = assColor(AssColor.withAlpha(s.primary, 0))
    drawCircle(edge.copy(alpha = alpha), r, at)
    drawCircle(fill.copy(alpha = alpha), r * 0.62f, at)
    drawCircle(ring.copy(alpha = 0.3f * alpha), r, at, style = Stroke(1.dp.toPx()))
}

/**
 * The tags before the line's first letter, each a chip: what it is and what it is set to; touched, the tool it is set with grows out
 * of it; its cross takes it away.
 */
@Composable
internal fun TagChips(vm: MainViewModel, i: Int, text: String, modifier: Modifier = Modifier, panel: TagPanel = vm.tags) {
    val ed = panel.hands.ed
    val chips = remember(text) {
        val l = TagLine.parse(text)
        l.groups(0).flatMapIndexed { g, x -> x.tags.orEmpty().mapIndexedNotNull { k, t -> if (t.name.isEmpty()) null else Triple(g, k, t) } }
    }
    var last by remember { mutableStateOf(chips) }
    if (chips.isNotEmpty()) last = chips
    AnimatedVisibility(chips.isNotEmpty(), modifier, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((g, k, t) in last) TagChip(panel, t) { ed.retag(listOf(i)) { _, l, _ -> l.swap(0, g, k, null) } }
        }
    }
}

@Composable
private fun TagChip(panel: TagPanel, t: AssTag, onRemove: () -> Unit) {
    val ink = LocalContentColor.current
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val said = remember(t) { AssWords.say(t) }
    val spot = remember { Spot() }
    val painter: Painter = rememberVectorPainter(said.icon)
    val face = remember(painter) { IconFace(painter, 16.dp) }
    Row(
        Modifier.height(32.dp).onGloballyPositioned { if (it.isAttached) spot.at = it.boundsInRoot() }
            .drawBehind { drawRoundRect(scheme.primary.copy(alpha = 0.12f), cornerRadius = CornerRadius(size.height / 2f)) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.height(32.dp).tapped(null, 16.dp) { focus.clearFocus(); TagPage.COLORS.takeIf { TagPage.of(t.name) == it }?.let { panel.color = colorOf(t.name) }; panel.show(TagPage.of(t.name), spot.at, face) }.padding(start = 11.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (said.color != null) Box(Modifier.size(14.dp).drawBehind { drop(said.color, center, 7.dp.toPx(), ink.copy(alpha = 0.4f)) })
            else Icon(said.icon, null, Modifier.size(15.dp), tint = scheme.primary)
            Spacer(Modifier.width(6.dp))
            Label(said.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            if (said.value != null) { Spacer(Modifier.width(5.dp)); Text(said.value, fontSize = 12.5.sp, lineHeight = 20.sp, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false) }
        }
        Box(Modifier.size(30.dp, 32.dp).tapped("حذف ${said.title}", 16.dp) { onRemove() }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant) }
    }
}
private fun colorOf(tag: String) = when (tag) { "2c", "2a" -> 1; "3c", "3a" -> 2; "4c", "4a" -> 3; else -> 0 }
