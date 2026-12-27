package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.ink
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import java.util.Locale

/**
 * The open line: its number and the way to the ones beside it, its picture, its text with what it measures, its times, and what is
 * done to it. One place that stays as lines go through it ([LineTurn]): [i] changes, and what differs goes over to the next.
 * [beside]: in a pane of its own beside the list; else in the list, where [onDone] shuts it. [before] and [after]: the lines the
 * arrows lead to. [opens]: in the list, how far it is open, with what its card showed ([face]) as it opens and as it shuts.
 */
@Composable
internal fun LineEditor(
    vm: MainViewModel, i: Int, beside: Boolean,
    stepMs: Long, onStepMs: (Long) -> Unit, keepDuration: Boolean, onKeepDuration: (Boolean) -> Unit,
    before: Int?, after: Int?, onDone: (() -> Unit)? = null, opens: OpenLine? = null, face: (@Composable () -> Unit)? = null
) {
    val ed = vm.editor
    val cue = ed.cues.getOrNull(i) ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val pic = ed.picFor(cue.e)
    val turn = rememberLineTurn(cue.id, i)
    val across = if (beside) 1600 else 1080
    ReadAhead(ed, i, across)
    var hadEmbedding by remember(cue.id) { mutableStateOf(CueTextEdit.hasEmbedding(cue.e.text)) }
    var field by remember(cue.id) {
        val clean = CueTextEdit.toEditable(cue.e.text)
        mutableStateOf(TextFieldValue(clean, TextRange(clean.length)))
    }
    // changes from outside (undo, the direction's tools, find & replace, the balance of two lines) come into the field
    LaunchedEffect(cue.id, cue.e.text) {
        if (CueTextEdit.fromEditable(field.text, hadEmbedding) != cue.e.text) {
            hadEmbedding = CueTextEdit.hasEmbedding(cue.e.text)
            val clean = CueTextEdit.toEditable(cue.e.text)
            field = TextFieldValue(clean, TextRange(clean.length))
        }
    }
    var timeDialog by remember { mutableStateOf(false) }
    var directionDialog by remember { mutableStateOf(false) }

    val durMs = (cue.e.endMs - cue.e.startMs).coerceAtLeast(0L)
    val cps = remember(cue.e.text, cue.e.startMs, cue.e.endMs) { SubEdit.cps(cue.e.text, cue.e.startMs, cue.e.endMs) }
    val lengths = remember(cue.e.text) { SubEdit.lineLengths(cue.e.text) }
    val badDur = durMs < SubEdit.MIN_DISPLAY_MS || durMs > SubEdit.MAX_DISPLAY_MS
    val twoLines = field.text.contains('\n')
    // 3.0.55: its text first, then the rest a part a frame, while the card is still opening: all of it in one frame held the
    // screen for several
    var made by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (made < 3) { androidx.compose.runtime.withFrameNanos { }; made++ } }

    Column(Modifier.fillMaxWidth()) {
        // over the line, and always at the same place under the finger, however long the lines are
        Row(Modifier.fillMaxWidth().headOf(opens).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                val title = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                Row(Modifier.clearAndSetSemantics { contentDescription = "السطر ${i + 1} من ${ed.cues.size}" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("السطر", style = title, maxLines = 1)
                    RollText("${i + 1}", rememberFigures(title), scheme.primary)
                    Text("من ${ed.cues.size}", style = title, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                // what to look at in it, and what it measures: how fast it is read, how long its rows are
                val amber = Amber.ink
                val flag = ed.flags(i).firstOrNull()
                TurnText(
                    buildAnnotatedString {
                        if (flag != null) { withStyle(SpanStyle(color = amber, fontWeight = FontWeight.SemiBold)) { append(flag.label) }; append(" • ") }
                        withStyle(if (cps > SubEdit.MAX_CPS) SpanStyle(color = amber) else SpanStyle()) { append(String.format(Locale.US, "\u2066%.1f\u2069 حرف/ث", cps)) }
                        append(" • ")
                        withStyle(if (lengths.any { it > SubEdit.MAX_LINE_LENGTH }) SpanStyle(color = amber) else SpanStyle()) { append("الطول \u2066${lengths.joinToString("/")}\u2069") }
                    },
                    turn, MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp), scheme.onSurfaceVariant, Modifier.fillMaxWidth()
                )
            }
            GlassPlate {
                PlateButton(Icons.AutoMirrored.Filled.ArrowBack, "السطر السابق", before != null, size = 44.dp, repeats = true) { if (before != null) ed.selected = before }
                PlateButton(Icons.AutoMirrored.Filled.ArrowForward, "السطر التالي", after != null, size = 44.dp, repeats = true) { if (after != null) ed.selected = after }
            }
            if (onDone != null) {
                Spacer(Modifier.width(8.dp))
                GlassPlate { PlateButton(Icons.Filled.KeyboardArrowUp, "إغلاق السطر", glyph = 22.dp, onClick = onDone) }
            }
        }
        LinePicture(pic, turn, across, none = if (beside && ed.imagesFolder != null) "لا صورة لهذا الوقت في المجلد" else null, onHigh = { opens?.picture = it })
        // what the card showed under the picture, as it goes and as it comes again: it takes no room of its own
        if (face != null && opens != null) Box(Modifier.fillMaxWidth().faceOf(opens)) { face() }
        Column(Modifier.fillMaxWidth().bodyOf(opens), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LineField(
                field,
                { v -> field = v; ed.setText(i, CueTextEdit.fromEditable(v.text, hadEmbedding)) },
                turn,
                // the match of find & replace lit in place
                visualTransformation = findHighlight(CueTextEdit.mapFindHit(ed.findHit, i, cue.e.text), i, field.text, scheme.primary.copy(alpha = 0.32f)),
                // by its own letters in the field, so that the cursor and Backspace go the way the text reads
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start, fontSize = if (beside) 18.sp else 16.5.sp),
                modifier = Modifier.padding(top = if (pic != null || beside && ed.imagesFolder != null) 6.dp else 0.dp)
            )
            Column(Modifier.fillMaxWidth().restOf(opens) { made >= 3 }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (made >= 1) StepsRow(stepMs, onStepMs, keepDuration, onKeepDuration)
                if (made >= 2) LineTimes(ed, i, stepMs, keepDuration, badDur) { timeDialog = true }
                // what is done to the line
                if (made >= 3) {
                    val names = rememberLabels(ACTIONS, 11.sp, FontWeight.Medium)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(scheme.surfaceContainerHighest.copy(alpha = if (dark) 0.56f else 0.72f))
                            .border(0.8.dp, if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        LineAction(AppIcons.Merge, ACTIONS[0], names, enabled = i < ed.cues.size - 1) { ed.mergeNext(i) }
                        LineAction(AppIcons.Split, ACTIONS[1], names, enabled = cue.e.text.isNotBlank()) {
                            val at = field.selection.start.takeIf { field.selection.collapsed && it in 1 until field.text.length }
                            ed.split(i, at?.let { CueTextEdit.editableToRawOffset(cue.e.text, it) })
                        }
                        LineAction(AppIcons.Insert, ACTIONS[2], names, onHeld = { ed.insertBefore(i); vm.message = "أُدرج سطر جديد قبل السطر ${i + 1}" }) { ed.insertAfter(i) }
                        val balanced = remember(cue.e.text) { SubEdit.autoBreak(cue.e.text) != cue.e.text }
                        if (twoLines) LineAction(AppIcons.OneLine, ACTIONS[4], names) { ed.unbreak(i) } else LineAction(AppIcons.TwoLines, ACTIONS[3], names, enabled = balanced) { ed.autoBreak(i) }
                        LineAction(AppIcons.Direction, ACTIONS[5], names) { directionDialog = true }
                        LineAction(Icons.Filled.Delete, ACTIONS[6], names, tint = scheme.error) { ed.delete(i) }
                    }
                    if (pic != null && (pic.startMs != cue.e.startMs || pic.endMs != cue.e.endMs)) {
                        LiquidButton(onClick = { ed.timesFromPicture(i) }, material = GlassMaterial.Clear, minHeight = 40.dp, modifier = Modifier.fillMaxWidth()) {
                            Icon(AppIcons.Sync, null, Modifier.size(18.dp))
                            Label("مطابقة وقت الصورة", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (directionDialog) LiquidDialog(
        onDismissRequest = { directionDialog = false },
        title = swashTitle("اتجاه السطر ${i + 1}"),
        actions = listOf(LiquidDialogAction("إغلاق", DialogActionStyle.Quiet) { directionDialog = false })
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RtlTool.entries.forEach { t ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(scheme.onSurface.copy(alpha = 0.07f))
                        .clickable { directionDialog = false; ed.rtlTool(i, t) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Label(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Hint(t.note)
                }
            }
        }
    }
    if (timeDialog) DirectTimeDialog(
        index = i, startMs = cue.e.startMs, endMs = cue.e.endMs,
        onDismiss = { timeDialog = false },
        onSave = { a, b -> ed.setTimes(i, a, b); timeDialog = false }
    )
}

/** How a touch on − and + moves a time: by how much, and whether the end goes along with the start. */
@Composable
private fun StepsRow(stepMs: Long, onStepMs: (Long) -> Unit, keepDuration: Boolean, onKeepDuration: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Segmented(STEPS, stepMs, modifier = Modifier.weight(1f), small = true, onSelect = onStepMs)
        val on by animateFloatAsState(if (keepDuration) 1f else 0f, Motion.quick(), label = "keeps")
        val ink = lerp(scheme.onSurfaceVariant, scheme.primary, on)
        Row(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(13.dp))
                .drawBehind { drawRect(lerp(scheme.surfaceContainerHighest, scheme.primary.copy(alpha = 0.2f), on)) }
                .toggleable(keepDuration, role = Role.Switch, onValueChange = onKeepDuration)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (its mark has its room before it is there: nothing moves as it comes)
            Box(Modifier.size(15.dp).drawBehind {
                val w = 1.4.dp.toPx()
                drawCircle(ink.copy(alpha = 0.7f * (1f - on)), size.minDimension / 2f - w / 2f, style = Stroke(w))
                drawCircle(ink.copy(alpha = on))
            }, contentAlignment = Alignment.Center) { Icon(AppIcons.Done, null, Modifier.size(11.dp).graphicsLayer { alpha = on; scaleX = 0.6f + 0.4f * on; scaleY = scaleX }, tint = scheme.onPrimary) }
            Spacer(Modifier.width(6.dp))
            Label("تثبيت المدة", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}

/** The line's times: when it starts, when it ends, and how long it is there. */
@Composable
private fun LineTimes(ed: SubtitleEditor, i: Int, stepMs: Long, keepDuration: Boolean, warn: Boolean, onValue: () -> Unit) {
    val e = ed.cues.getOrNull(i)?.e ?: return
    val durMs = (e.endMs - e.startMs).coerceAtLeast(0L)
    val figures = rememberFigures(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 3.0.57: the three of them side by side wherever there is room (a phone on its side has its actions in view then)
        val three = maxWidth >= 300.dp
        val shape = if (!three || maxWidth >= 560.dp) TimeShape.SIDES else TimeShape.NARROW
        fun said(ms: Long) = Timestamps.srt(ms)
        val start: @Composable (Modifier) -> Unit = { m ->
            TimeCard("البداية", said(e.startMs), null, figures, m, false, shape, onValue, { if (keepDuration) ed.setStartKeepDuration(i, (e.startMs - stepMs).coerceAtLeast(0)) else ed.nudge(i, -stepMs, 0) }, { if (keepDuration) ed.setStartKeepDuration(i, e.startMs + stepMs) else ed.nudge(i, stepMs, 0) })
        }
        val end: @Composable (Modifier) -> Unit = { m -> TimeCard("النهاية", said(e.endMs), null, figures, m, false, shape, onValue, { ed.nudge(i, 0, -stepMs) }, { ed.nudge(i, 0, stepMs) }) }
        val span: @Composable (Modifier, TimeShape) -> Unit = { m, s ->
            TimeCard("المدة", String.format(Locale.US, "%.3f", durMs / 1000.0), "ث", figures, m, warn, s, onValue, { ed.setDuration(i, (durMs - stepMs).coerceAtLeast(100L)) }, { ed.setDuration(i, durMs + stepMs) })
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(if (three) 6.dp else 8.dp)) { start(Modifier.weight(1f)); end(Modifier.weight(1f)); if (three) span(Modifier.weight(1f), shape) }
            if (!three) span(Modifier.fillMaxWidth(), TimeShape.ROW)
        }
    }
}

private val STEPS = listOf(10L to "10 م.ث", 100L to "100", 500L to "500", 1000L to "1 ث")
private val ACTIONS = listOf("دمج", "تقسيم", "إدراج", "موازنة", "سطر واحد", "اتجاه", "حذف")

/**
 * 3.0.55: the field a line's text is edited in: the outline and the room of Material's outlined field, without its label's
 * machinery — a third of what opening a line cost. 3.0.57: the same field from line to line: the text of the one before leaves it
 * as the next one's comes in, its height goes over with them, and the cursor and the keyboard stay.
 */
@Composable
private fun LineField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, turn: LineTurn, visualTransformation: VisualTransformation, textStyle: TextStyle, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val edge by animateColorAsState(if (focused) scheme.primary else scheme.outline, Motion.quick(), label = "lineField")
    val shape = RoundedCornerShape(15.dp)
    val strip = turn.strip
    val gone = remember { Gone() }
    val frame = strip.frame
    remember(frame) { gone.at(frame); 0 }
    val ink = scheme.onSurface
    BasicTextField(
        value, onChange,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        textStyle = textStyle.copy(color = ink),
        visualTransformation = visualTransformation,
        onTextLayout = { gone.laid = it },
        interactionSource = touches,
        cursorBrush = SolidColor(scheme.primary),
        minLines = 1,
        maxLines = 4,
        decorationBox = { text ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).border(if (focused) 2.dp else 1.dp, edge, shape).clip(shape).padding(horizontal = 16.dp, vertical = 15.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(Modifier.fillMaxWidth().drawBehind { gone.draw(this, strip, ink) }.stripHeight(strip, gone::high), propagateMinConstraints = true) {
                    Box(
                        Modifier.graphicsLayer {
                            val off = strip.off(frame)
                            if (off != 0f) { translationY = off * TURN.toPx(); alpha = comes(off) }
                        },
                        propagateMinConstraints = true
                    ) { text() }
                }
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.LineAction(icon: ImageVector, name: String, among: LabelSet, enabled: Boolean = true, tint: Color = MaterialTheme.colorScheme.onSurface, onHeld: (() -> Unit)? = null, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val c = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    val src = remember { MutableInteractionSource() }
    Column(
        Modifier
            .weight(1f)
            .pressScale(src)
            .clip(RoundedCornerShape(13.dp))
            .combinedClickable(
                interactionSource = src, indication = androidx.compose.foundation.LocalIndication.current, enabled = enabled,
                onLongClick = onHeld?.let { cb -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); cb() } },
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            )
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c)
        Spacer(Modifier.height(3.dp))
        Label(name, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c, align = TextAlign.Center, among = among)
    }
}

/** How a time's card is laid out: the touches at the sides of the time, at the sides of its name (narrow), or all of it on one line. */
private enum class TimeShape { SIDES, NARROW, ROW }

/** A time and the touches that move it; on the time itself, it is written by hand. */
@Composable
private fun TimeCard(name: String, value: String, unit: String?, figures: Figures, modifier: Modifier, warn: Boolean, shape: TimeShape, onValue: () -> Unit, onLess: () -> Unit, onMore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val corners = RoundedCornerShape(15.dp)
    // (what is to be looked at turns amber along with the figures, not before them)
    val w by animateFloatAsState(if (warn) 1f else 0f, Motion.quick(), label = "timeWarns")
    val ink = lerp(scheme.onSurface, Amber.ink, w)
    val quiet = lerp(scheme.onSurfaceVariant, Amber.ink, w)
    val label: @Composable (Modifier) -> Unit = { m -> Label(name, m, fontSize = if (shape == TimeShape.ROW) 12.5.sp else 11.5.sp, fontWeight = FontWeight.Medium, color = quiet, align = if (shape == TimeShape.ROW) TextAlign.Start else TextAlign.Center) }
    val time: @Composable (Modifier) -> Unit = { m ->
        Row(
            m.clip(RoundedCornerShape(8.dp)).clickable(onClick = onValue).padding(horizontal = if (shape == TimeShape.ROW) 8.dp else 2.dp, vertical = 3.dp).clearAndSetSemantics { contentDescription = "$name $value" + (unit?.let { " $it" } ?: "") },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            if (unit != null) { Text(unit, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ink, maxLines = 1); Spacer(Modifier.width(4.dp)) }
            RollText(value, figures, ink, Modifier.weight(1f, fill = false))
        }
    }
    val plate = modifier
        .clip(corners)
        .background(lerp(scheme.surfaceContainerHighest.copy(alpha = if (dark) 0.64f else 0.78f), Amber.copy(alpha = 0.14f), w))
        .border(0.8.dp, lerp(if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.78f), Amber.copy(alpha = 0.45f), w), corners)
    val less: @Composable () -> Unit = { Step("−", "$name: أقل", onLess) }
    val more: @Composable () -> Unit = { Step("+", "$name: أكثر", onMore) }
    // (less at the left and more at the right, as the time itself is read)
    when (shape) {
        TimeShape.ROW -> Row(plate.padding(start = 12.dp, end = 5.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            label(Modifier.weight(1f))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { less(); time(Modifier); more() }
            }
        }
        TimeShape.SIDES -> Column(plate.padding(horizontal = 5.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            label(Modifier)
            Spacer(Modifier.height(1.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { less(); time(Modifier.weight(1f)); more() }
            }
        }
        TimeShape.NARROW -> Column(plate.padding(horizontal = 4.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { less(); label(Modifier.weight(1f)); more() }
                time(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Step(sign: String, name: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(29.dp)
            .pressScale(src)
            .clip(CircleShape)
            .background(scheme.primary.copy(alpha = 0.12f))
            .clickable(interactionSource = src, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)
            .clearAndSetSemantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) { Text(sign, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = scheme.primary) }
}
