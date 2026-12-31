package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.OneOf
import com.abdulrahman.hardsubocr.ui.theme.ink
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

// ============================================================================ the lines of a file

/** What the lines are edited with, the same from line to line: how much a touch moves a time, and whether the start takes the end along. */
internal class LineSteps(val stepMs: Long, val onStepMs: (Long) -> Unit, val keepDuration: Boolean, val onKeepDuration: (Boolean) -> Unit)

/**
 * The lines as cards, each its picture, its times and its text; the chosen one open among them to edit ([LineGate]). [shown]: which
 * of the file's lines, in their order. [around]: the room about each card; [none]: what is said when there is none.
 */
@Composable
internal fun LinesInPlace(
    vm: MainViewModel, shown: List<Int>, list: LazyListState, gate: LineGate, steps: LineSteps,
    padding: PaddingValues, around: PaddingValues, modifier: Modifier = Modifier, none: @Composable () -> Unit
) {
    val ed = vm.editor
    remember { gate.fresh(); 0 }
    // the lines as they are now, for all of the list: it is never laid out by lines it has not been composed with
    val cues = ed.cues.toList()
    val sel = ed.selected?.takeIf { it in cues.indices && !ed.marking }
    val at = if (sel == null) -1 else shown.binarySearch(sel)
    val id = if (sel == null || at < 0) null else cues[sel].id
    remember(id, at, shown) {
        gate.to(
            id, at, shown.size,
            where = { line -> cues.indexOfFirst { it.id == line }.let { k -> if (k < 0) -1 else shown.binarySearch(k).coerceAtLeast(-1) } },
            of = { k -> shown.getOrNull(k)?.let { cues.getOrNull(it)?.id } }
        )
        0
    }
    val places = gate.places
    val focus = LocalFocusManager.current
    SideEffect { gate.pins(); gate.settled(); if (gate.letGo) { gate.letGo = false; focus.clearFocus() } }
    LaunchedEffect(gate.count) { gate.run() }
    // made anew (the phone turned, back from the whole screen), the open line is somewhere in view
    LaunchedEffect(Unit) {
        if (gate.places.open == null) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        // (a frame later it may have been shut: 3.0.58)
        val now = gate.places
        val open = now.open?.takeIf { now.at >= 0 } ?: return@LaunchedEffect
        val info = list.layoutInfo
        val here = info.visibleItemsInfo.firstOrNull { it.key == open.key }
        if (here == null || here.offset < 0 || here.offset + here.size > info.viewportEndOffset - info.afterContentPadding) list.scrollToItem(now.index(now.at))
    }
    LazyColumn(modifier, state = list, contentPadding = padding) {
        items(
            count = places.size(shown.size),
            key = { k -> shown.getOrNull(places.pos(k))?.let { cues.getOrNull(it) }?.let { c -> if (places.isCard(k)) c.id else places.line(c.id)?.key ?: c.id } ?: "gone$k" },
            contentType = { k -> if (!places.isCard(k) && shown.getOrNull(places.pos(k))?.let { cues.getOrNull(it) }?.let { c -> places.line(c.id) } != null) 1 else 0 }
        ) { k ->
            val pos = places.pos(k)
            val i = shown.getOrNull(pos)
            val cue = i?.let { cues.getOrNull(it) }
            if (i != null && cue != null) {
                gate.seen(cue.id, k)
                val line = if (places.isCard(k)) null else places.line(cue.id)
                // (what is said of a line is asked here: a card is made anew only when its own line has changed, not at every letter written)
                if (line != null) OpenCard(vm, i, line, steps, shown.getOrNull(pos - 1), shown.getOrNull(pos + 1), remember(around) { Modifier.padding(around) })
                else LineCard(vm, i, cue, ed.flags(i), remember(cue.id, around) { Modifier.outOf(gate, cue.id).padding(around) })
            }
        }
        if (shown.isEmpty()) item(key = "none") { none() }
    }
}

private val CARD = RoundedCornerShape(24.dp)

/** A line's card: touched, it opens; held, the picking of lines begins (3.0.28, Subtitle Edit's selection), and then a touch picks. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineCard(vm: MainViewModel, i: Int, cue: Cue, flags: Set<SubEdit.Flag>, modifier: Modifier) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val marked by remember(i, cue.id) { derivedStateOf { ed.marking && ed.isMarked(i) } }
    // 3.0.29: the line on the video now
    val now by remember(i) { derivedStateOf { ed.playing == i } }
    val ring by animateColorAsState(
        when { marked -> scheme.primary.copy(alpha = 0.7f); now -> scheme.tertiary.copy(alpha = 0.85f); else -> Color.Transparent },
        Motion.quick(), label = "lineRing"
    )
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(CARD, refract = false)
            .border(1.5.dp, ring, CARD)
            .combinedClickable(
                onClick = { if (ed.marking) ed.toggleMark(i) else ed.selected = i },
                onLongClick = { if (ed.marking) ed.toggleMark(i) else ed.startMarking(i) }
            )
            .padding(10.dp)
    ) {
        ed.picFor(cue.e)?.let { pic ->
            SubPicture(pic, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
        LineWords(vm, i, cue, flags)
    }
}

/** The same card, open. */
@Composable
private fun OpenCard(vm: MainViewModel, i: Int, line: OpenLine, steps: LineSteps, before: Int?, after: Int?, modifier: Modifier) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val ring = scheme.primary
    Column(
        modifier
            .fillMaxWidth()
            .onFocusChanged { line.written = it.hasFocus }
            .glassCard(CARD, refract = false)
            .drawBehind {
                val w = 1.5.dp.toPx()
                drawRoundRect(ring, Offset(w / 2f, w / 2f), Size(size.width - w, size.height - w), CornerRadius(24.dp.toPx() - w / 2f), Stroke(w), alpha = 0.7f * line.o)
            }
            .asOpen(line)
            .padding(10.dp)
    ) {
        LineEditor(
            vm, i, beside = false,
            stepMs = steps.stepMs, onStepMs = steps.onStepMs, keepDuration = steps.keepDuration, onKeepDuration = steps.onKeepDuration,
            before = before, after = after, onDone = { ed.selected = null }, opens = line,
            face = if (line.faced) { { ed.cues.getOrNull(i)?.let { LineWords(vm, i, it, ed.flags(i), line) } } } else null
        )
    }
}

/** What a card says of its line: its number, its times, what to look at in it, and its text. [opens]: it is on its way into the open line, or out of it. */
@Composable
private fun LineWords(vm: MainViewModel, i: Int, cue: Cue, flags: Set<SubEdit.Flag>, opens: OpenLine? = null) {
    val ed = vm.editor
    val marked by remember(i, cue.id) { derivedStateOf { if (ed.marking) ed.isMarked(i) else null } }
    val now by remember(i) { derivedStateOf { ed.playing == i } }
    Column(Modifier.fillMaxWidth()) {
        LineMeta(ed, i, cue.e, flags, mark = marked, now = now) { AssMarks(ed, cue.e) }
        Spacer(Modifier.height(4.dp))
        ScriptText(ed, cue.e, opens = opens)
    }
}

// ============================================================================ the lines beside the open one

/**
 * The lines beside a pane that has the open one (wide screens). 3.0.54: a line's text and its picture side by side, so the one is
 * checked against the other along the line of sight and twice as many lines are in view. 3.0.57: the mark of the open line is one
 * plate that glides from line to line, and the list moves only as far as the line has to come into view.
 */
@Composable
internal fun LinesBeside(vm: MainViewModel, shown: List<Int>, list: LazyListState, short: Boolean, padding: PaddingValues, modifier: Modifier = Modifier, none: @Composable () -> Unit) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val cues = ed.cues.toList()
    val sel = ed.selected?.takeIf { it in cues.indices && !ed.marking }
    val at = if (sel == null) -1 else shown.binarySearch(sel).coerceAtLeast(-1)
    val id = if (at < 0) null else cues[sel!!].id
    val margin = with(LocalDensity.current) { 10.dp.toPx() }
    LaunchedEffect(id) { if (at >= 0) list.brings(at, margin) }
    val plate = remember { LinePlate() }
    LaunchedEffect(id, at) { plate.goes(id, at) }
    val base = scheme.surfaceContainer.copy(alpha = 0.6f)
    val lit = scheme.primaryContainer.copy(alpha = 0.72f)
    val ring = scheme.primary.copy(alpha = 0.55f)
    LazyColumn(
        modifier.drawBehind { plate.draw(this, list, 14.dp, 4.dp, 3.dp, 18.dp, base, lit, ring) },
        state = list, contentPadding = padding
    ) {
        items(shown.size, key = { k -> shown.getOrNull(k)?.let { cues.getOrNull(it)?.id } ?: "gone$k" }) { k ->
            val i = shown.getOrNull(k)
            val cue = i?.let { cues.getOrNull(it) }
            if (i != null && cue != null) LineRow(vm, i, cue, ed.flags(i), Modifier.padding(start = 14.dp, end = 4.dp, top = 3.dp, bottom = 3.dp), short)
        }
        if (shown.isEmpty()) item(key = "none") { none() }
    }
}

/** A line of the list beside the open one ([short]: a phone on its side, less said). Its ground is drawn by the list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineRow(vm: MainViewModel, i: Int, cue: Cue, flags: Set<SubEdit.Flag>, modifier: Modifier, short: Boolean) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val marked by remember(i, cue.id) { derivedStateOf { if (ed.marking) ed.isMarked(i) else null } }
    val now by remember(i) { derivedStateOf { ed.playing == i } }
    val ground by animateColorAsState(
        when { marked == true -> scheme.primaryContainer.copy(alpha = 0.6f); now -> scheme.tertiaryContainer.copy(alpha = 0.5f); else -> Color.Transparent },
        Motion.quick(), label = "rowGround"
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .drawBehind { drawRect(ground) }
            .combinedClickable(
                onClick = { if (ed.marking) ed.toggleMark(i) else ed.selected = i },
                onLongClick = { if (ed.marking) ed.toggleMark(i) else ed.startMarking(i) }
            )
            .heightIn(min = 60.dp)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            LineMeta(ed, i, cue.e, flags, mark = marked, now = now, short = short) { AssMarks(ed, cue.e) }
            ScriptText(ed, cue.e, maxLines = 2)
        }
        ed.picFor(cue.e)?.let { pic ->
            Spacer(Modifier.width(10.dp))
            SubPicture(pic, Modifier.weight(if (short) 0.85f else 0.9f), widthPx = 640)
        }
    }
}

/** The [at]th item comes into view, with the one beyond it, and no further; one that is far is gone to at once. */
private suspend fun LazyListState.brings(at: Int, margin: Float) {
    val info = layoutInfo
    val seen = info.visibleItemsInfo
    val first = seen.firstOrNull() ?: return scrollToItem(at)
    val last = seen.last()
    val foot = (info.viewportEndOffset - info.afterContentPadding).toFloat()
    if (at < first.index - 12 || at > last.index + 12) { scrollToItem(at, -(foot * 0.3f).toInt()); return }
    val mean = seen.sumOf { it.size }.toFloat() / seen.size
    val here = seen.firstOrNull { it.index == at }
    val top = here?.offset?.toFloat() ?: if (at < first.index) first.offset - (first.index - at) * mean else last.offset + last.size + (at - last.index - 1) * mean
    val end = top + (here?.size?.toFloat() ?: mean)
    val beyond = (mean * 0.9f).coerceAtMost(foot * 0.25f) + margin
    val by = when { top - beyond < 0f -> top - beyond; end + beyond > foot -> end + beyond - foot; else -> 0f }
    if (abs(by) > 1f) animateScrollBy(by, spring(1f, TURN_STIFF, 0.5f))
}

/**
 * The plate under the open line's row: its foremost edge goes first and the other after it, so that it reaches over from the one
 * row to the other rather than jumping; stopped on its way, it goes on from there.
 */
private class LinePlate {
    private val upper = Animatable(-1f, 0.002f)
    private val lower = Animatable(-1f, 0.002f)
    private val here = Animatable(0f)
    private var line: Long? = null

    suspend fun goes(id: Long?, at: Int) = coroutineScope {
        val same = id == line
        line = id
        if (at < 0) { here.animateTo(0f, spring(1f, 600f)); return@coroutineScope }
        // (the first one, the same one moved by lines put in over it, or one far from here: it is there)
        if (same || here.value <= 0f || abs(at - upper.value) > 10f) {
            upper.snapTo(at.toFloat()); lower.snapTo(at.toFloat())
            here.animateTo(1f, spring(1f, 600f))
            return@coroutineScope
        }
        val down = at > upper.value
        launch { here.animateTo(1f, spring(1f, 600f)) }
        launch { upper.animateTo(at.toFloat(), spring(1f, if (down) 330f else 760f, 0.002f)) }
        launch { lower.animateTo(at.toFloat(), spring(1f, if (down) 760f else 330f, 0.002f)) }
    }

    fun draw(scope: androidx.compose.ui.graphics.drawscope.DrawScope, list: LazyListState, start: Dp, end: Dp, gap: Dp, corner: Dp, base: Color, lit: Color, ring: Color) = with(scope) { clipRect {
        val info = list.layoutInfo
        val rows = info.visibleItemsInfo
        if (rows.isEmpty()) return@clipRect
        val zero = -info.viewportStartOffset.toFloat()
        val rtl = layoutDirection == LayoutDirection.Rtl
        val left = (if (rtl) end else start).toPx()
        val wide = size.width - start.toPx() - end.toPx()
        val g = gap.toPx()
        val round = CornerRadius(corner.toPx())
        for (r in rows) if (r.key is Long) drawRoundRect(base, Offset(left, zero + r.offset + g), Size(wide, (r.size - 2 * g).coerceAtLeast(0f)), round)
        val a = here.value
        if (a <= 0.004f) return@clipRect
        val first = rows.first(); val last = rows.last()
        fun top(k: Int) = rows.firstOrNull { it.index == k }?.offset?.toFloat()
            ?: if (k < first.index) first.offset - (first.index - k) * first.size.toFloat() else last.offset + (k - last.index) * last.size.toFloat()
        fun high(k: Int) = (rows.firstOrNull { it.index == k } ?: if (k < first.index) first else last).size.toFloat()
        val u = floor(upper.value).toInt(); val l = floor(lower.value).toInt()
        val y0 = zero + lerpF(top(u), top(u + 1), upper.value - u) + g
        val y1 = zero + lerpF(top(l) + high(l), top(l + 1) + high(l + 1), lower.value - l) - g
        if (y1 <= y0 || y1 < 0f || y0 > size.height) return@clipRect
        drawRoundRect(lit, Offset(left, y0), Size(wide, y1 - y0), round, alpha = a)
        val w = 1.25.dp.toPx()
        drawRoundRect(ring, Offset(left + w / 2f, y0 + w / 2f), Size(wide - w, y1 - y0 - w), CornerRadius(corner.toPx() - w / 2f), Stroke(w), alpha = a)
    } }
}

// ============================================================================ what is said of a line

@Composable
private fun LineMeta(ed: SubtitleEditor, i: Int, e: SubEntry, flags: Set<SubEdit.Flag>, mark: Boolean? = null, now: Boolean = false, short: Boolean = false, more: (@Composable () -> List<LineMark>)? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (mark != null) {
            // picking lines: a round mark, filled when picked
            val fill by animateColorAsState(if (mark) scheme.primary else Color.Transparent, Motion.quick(), label = "markFill")
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(fill).border(2.dp, if (mark) scheme.primary else scheme.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) { if (mark) Icon(AppIcons.Done, null, Modifier.size(15.dp), tint = scheme.onPrimary) }
            Spacer(Modifier.width(8.dp))
        }
        // the number; filled while the line is on the video
        Text(
            "${i + 1}", color = if (now) scheme.onTertiary else scheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
            modifier = Modifier.background(if (now) scheme.tertiary else scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 1.dp)
        )
        if (now) {
            Spacer(Modifier.width(4.dp))
            Icon(AppIcons.Play, "على الفيديو الآن", Modifier.size(14.dp), tint = scheme.tertiary)
        }
        Spacer(Modifier.width(8.dp))
        // times read left to right, as the file has them
        OneOf(
            remember(e.startMs, e.endMs, short, ed.format) {
                val whole = Words.ltr("${ed.time(e.startMs)} → ${ed.time(e.endMs)}")
                if (short) listOf(Words.clock(e.startMs, tenths = true)) else listOf(whole, Words.ltr(ed.time(e.startMs)), Words.clock(e.startMs, tenths = true))
            },
            Modifier.weight(1f), MaterialTheme.typography.labelMedium, scheme.onSurfaceVariant
        )
        if (short && flags.isNotEmpty()) {
            Icon(Icons.Filled.Warning, flags.first().label, Modifier.size(13.dp), tint = Amber.ink)
            Spacer(Modifier.width(6.dp))
        }
        // (in a short row there is no line under its times: its style stands beside them)
        if (short) more?.invoke()?.firstOrNull { it.style != null }?.let { MarkChip(it, Modifier.widthIn(max = 116.dp), low = true); Spacer(Modifier.width(8.dp)) }
        Text(Words.seconds(e.endMs - e.startMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
    }
    if (!short) LineFlags(flags, more?.invoke() ?: emptyList())
}

/** 3.0.59: what a script says of a line beside its words: its style ([style]), tags, that it is a note. */
private class LineMark(val icon: androidx.compose.ui.graphics.vector.ImageVector?, val text: String, val style: com.abdulrahman.hardsubocr.core.AssStyle? = null)

@Composable
private fun AssMarks(ed: SubtitleEditor, e: SubEntry): List<LineMark> {
    if (ed.head == null) return emptyList()
    // (3.0.62: every line's, as Aegisub's list has it for all of them; until then the one most lines have went without saying)
    val name = ed.styleName(e)
    val style = ed.styleOf(e)
    val tags = !ed.rawTags && remember(e.text) { '{' in e.text && TagLine.parse(e.text).hasTags }
    val note = e.info?.isComment == true
    return remember(style, name, tags, note) {
        listOfNotNull(
            if (note) LineMark(AppIcons.EditNote, "تعليق") else null,
            LineMark(null, name, style),
            if (tags) LineMark(AppIcons.Tags, "وسوم") else null
        )
    }
}

/** A line's words: of a script without its tags, unless they are asked for; read by its own letters where its script says so. */
@Composable
private fun ScriptText(ed: SubtitleEditor, e: SubEntry, maxLines: Int = Int.MAX_VALUE, opens: OpenLine? = null) {
    val tagged = ed.head != null && '{' in e.text
    LineText(if (tagged && !ed.rawTags) remember(e.text) { TagLine.plain(e.text) } else e.text, maxLines = maxLines, rtl = readsByItself(ed, e), opens = opens)
}
/** The line is laid out by its own letters: asked for everywhere, or its script says so. */
@Composable
internal fun readsByItself(ed: SubtitleEditor, e: SubEntry): Boolean {
    if (ed.rtlMode) return true
    if (ed.head == null) return false
    val style = ed.styleOf(e)
    return style.encoding == com.abdulrahman.hardsubocr.core.AssStyle.AUTO_DIRECTION || '{' in e.text && remember(e.text, ed.head) { com.abdulrahman.hardsubocr.core.AssLine.auto(TagLine.parse(e.text), style) }
}

/** What to look at in a line, and what its script says of it. */
@Composable
private fun LineFlags(flags: Set<SubEdit.Flag>, marks: List<LineMark>, modifier: Modifier = Modifier) {
    if (flags.isEmpty() && marks.isEmpty()) return
    Row(modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        flags.take(2).forEach { f ->
            Row(
                Modifier.background(Amber.copy(alpha = 0.15f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Warning, null, Modifier.size(12.dp), tint = Amber.ink)
                Spacer(Modifier.width(4.dp))
                Text(f.label, color = Amber.ink, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        for (m in marks) MarkChip(m, if (m.style != null) Modifier.weight(1f, fill = false) else Modifier)
    }
}

@Composable
private fun MarkChip(m: LineMark, modifier: Modifier = Modifier, low: Boolean = false) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.background(quiet.copy(alpha = 0.1f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = if (low) 0.5.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (m.style != null) Box(Modifier.size(11.dp).drawBehind { styleDot(m.style, center, size.width / 2f, quiet) })
        else if (m.icon != null) Icon(m.icon, null, Modifier.size(12.dp), tint = quiet)
        Spacer(Modifier.width(4.dp))
        Text(if (m.style != null) Words.apart(m.text) else m.text, color = quiet, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A line's text as the file has it. By default laid out as players lay a subtitle line out and as
 * Subtitle Edit's video preview shows it (from the left, libass's default): an Arabic line not fixed for
 * them shows its full stop, question mark or dash at the wrong end here too; fixed («عكس بداية السطر
 * ونهايته» or «علامات اتجاه يونيكود») it reads right. Set to the right of its box, as the screen reads.
 * In «Right-to-left mode» ([rtl]) by its own letters, an Arabic line from the right. The same in the line
 * being edited and on the video.
 */
@Composable
private fun LineText(text: String, maxLines: Int = Int.MAX_VALUE, rtl: Boolean = false, opens: OpenLine? = null) {
    Text(
        text.ifBlank { "—" },
        color = MaterialTheme.colorScheme.onSurface,
        style = lineStyle(rtl),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = if (opens == null) null else { t -> opens.card = t },
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).then(
            // (while the same words go to their place in the field they are drawn there alone)
            if (opens == null) Modifier else Modifier.onPlaced { opens.cardAt = it }.drawWithContent { if (!opens.glides()) drawContent() }
        )
    )
}
/** How a line's text is set, in its card as in its field. */
@Composable
internal fun lineStyle(rtl: Boolean) = MaterialTheme.typography.bodyLarge.copy(textDirection = if (rtl) TextDirection.Content else TextDirection.Ltr, textAlign = if (rtl) TextAlign.Start else TextAlign.Right)
