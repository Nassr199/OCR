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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.text.TextLayoutResult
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.WrittenLine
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
    // 3.0.59: in a script the tags are signs among the letters ([WrittenLine]); in the other formats the text is what it is
    val ass = ed.head != null
    val raw = ed.rawTags
    val signs = remember(cue.id, ass, raw) { if (ass && !raw) WrittenLine.Signs() else null }
    var written by remember(cue.id, ass, raw) { mutableStateOf(WrittenLine.of(CueTextEdit.toEditable(cue.e.text), signs)) }
    var field by remember(cue.id, ass, raw) { mutableStateOf(TextFieldValue(written.text, TextRange(written.text.length))) }
    // changes from outside (undo, the direction's tools, find & replace, the balance of two lines, the tools of the tags) come into the field
    LaunchedEffect(cue.id, cue.e.text, ass, raw) {
        if (CueTextEdit.fromEditable(written.raw, hadEmbedding) != cue.e.text) {
            hadEmbedding = CueTextEdit.hasEmbedding(cue.e.text)
            val next = WrittenLine.of(CueTextEdit.toEditable(cue.e.text), signs)
            // (only the tags are others: the letters that were chosen are the same ones)
            val same = ass && next.words == written.words
            val a = written.letters(field.selection.min); val b = written.letters(field.selection.max)
            field = TextFieldValue(next.text, if (!same) TextRange(next.text.length) else if (a == b) TextRange(next.place(a, after = false)) else TextRange(next.place(a, after = true), next.place(b, after = false)))
            written = next
        }
    }
    val live = i == ed.selected
    val hands = vm.hands
    if (ass && live) {
        // the letters chosen in the field are what the tools of the tags work on
        val chosen = field.selection.takeIf { !it.collapsed }?.let { r ->
            fun letter(at: Int) = TagLine.letters(cue.e.text, CueTextEdit.editableToRawOffset(cue.e.text, written.toRaw(at)))
            (letter(r.min) until letter(r.max)).takeIf { !it.isEmpty() }
        }
        SideEffect { if (hands.letters != chosen) hands.letters = chosen }
        LaunchedEffect(hands.wholes) { if (hands.wholes > 0) field = field.copy(selection = TextRange(field.selection.max)) }
        DisposableEffect(cue.id) { onDispose { hands.letters = null } }
    }
    var timeDialog by remember { mutableStateOf(false) }
    var directionDialog by remember { mutableStateOf(false) }

    val durMs = (cue.e.endMs - cue.e.startMs).coerceAtLeast(0L)
    val cps = remember(cue.e.text, cue.e.startMs, cue.e.endMs) { SubEdit.cps(cue.e.text, cue.e.startMs, cue.e.endMs) }
    val lengths = remember(cue.e.text) { SubEdit.lineLengths(cue.e.text) }
    val badDur = durMs < SubEdit.MIN_DISPLAY_MS || durMs > SubEdit.MAX_DISPLAY_MS
    val twoLines = field.text.contains('\n')
    val parts = if (ass) 4 else 3
    // 3.0.55: its text first, then the rest a part a frame, while the card is still opening: all of it in one frame held the
    // screen for several
    var made by remember { mutableStateOf(0) }
    // (3.0.59: of a line in the list that has not begun to open all of it at once: nothing moves yet that a longer frame would hold up)
    LaunchedEffect(parts) { while (made < parts) { androidx.compose.runtime.withFrameNanos { }; if (opens != null && opens.o <= 0f) made = parts else made++ } }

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
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // the match of find & replace lit in place
            val hit = CueTextEdit.mapFindHit(ed.findHit, i, if (ass && !raw) TagLine.plain(cue.e.text) else cue.e.text)?.let { h ->
                if (!ass) h
                else if (raw) { val a = written.fromRaw(h.index); h.copy(index = a, text = written.text.substring(a, written.fromRaw(h.index + h.text.length).coerceAtLeast(a))) }
                // (found among the words alone: from its first letter to its last, whatever signs are among them)
                else { val a = written.place(h.index, after = true); h.copy(index = a, text = written.text.substring(a, written.place(h.index + h.text.length, after = false).coerceAtLeast(a))) }
            }
            val found = findHighlight(hit, i, field.text, scheme.primary.copy(alpha = 0.32f))
            var writes by remember { mutableStateOf(false) }
            val rtl = readsByItself(ed, cue.e)
            val style = if (ass && !raw) ed.styleOf(cue.e) else null
            val looks = remember { HashMap<String, SignLook>() }
            val painters = if (!ass) emptyMap() else rememberPainters(written.signsAt().mapNotNull { k -> written.braces(written.text[k])?.let { looks.getOrPut(it) { signLook(it) }.icon } })
            LineField(
                field,
                { v ->
                    var next = written.typed(v.text)
                    // (the first tags typed among an Arabic line's letters leave its words in their order; the last ones deleted, it is as it was)
                    if (style != null && next.signsAt().isEmpty() != written.signsAt().isEmpty()) {
                        val kept = AssLine.inOrder(TagLine.parse(written.raw), TagLine.parse(next.raw), style).toString()
                        if (kept != next.raw) next = WrittenLine.of(kept, signs)
                    }
                    // (braces that were just shut have become a sign: the cursor is after it)
                    field = if (next.text == v.text) v else TextFieldValue(next.text, TextRange(next.place(TagLine.letters(written.rawOf(v.text), written.typedToRaw(v.text, v.selection.end)), after = true).coerceAtMost(next.text.length)))
                    written = next
                    ed.setText(i, CueTextEdit.fromEditable(next.raw, hadEmbedding))
                },
                turn,
                visualTransformation = if (style == null) found else remember(written, style, found, field.selection, writes, scheme.primary) {
                    SignInk(written, style, field.selection.takeIf { !it.collapsed && !writes }?.let { it.min until it.max }, scheme.primary.copy(alpha = 0.26f), found)
                },
                signs = if (!ass || written.signsAt().isEmpty()) null else { laid -> drawSigns(laid, written, { looks.getOrPut(it) { signLook(it) } }, painters, scheme.primary, scheme.onSurface) },
                onWrites = { writes = it },
                // as its card has it; written in, by its own letters, so that the cursor and Backspace go the way the text reads
                textStyle = lineStyle(rtl).let { t -> t.copy(textDirection = if (writes || hadEmbedding || ass && written.signsAt().isNotEmpty()) TextDirection.Content else t.textDirection, fontSize = if (beside) 18.sp else t.fontSize) },
                opens = opens,
                modifier = Modifier.padding(top = if (pic != null || beside && ed.imagesFolder != null) 6.dp else 0.dp)
            )
            Column(Modifier.fillMaxWidth().restOf(opens) { made >= parts }.bodyOf(opens), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // 3.0.59: what is before its first letter, its style, and what is done to its look
                if (ass && made >= 1) { if (!raw) TagChips(vm, i, cue.e.text); LookBar(vm, live) }
                if (made >= parts - 2) StepsRow(stepMs, onStepMs, keepDuration, onKeepDuration)
                if (made >= parts - 1) LineTimes(ed, i, stepMs, keepDuration, badDur) { timeDialog = true }
                // what is done to the line
                if (made >= parts) {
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
                            ed.split(i, at?.let { CueTextEdit.editableToRawOffset(cue.e.text, written.toRaw(it)) })
                        }
                        LineAction(AppIcons.Insert, ACTIONS[2], names, onHeld = { ed.insertBefore(i); vm.message = "أُدرج سطر جديد قبل السطر ${i + 1}" }) { ed.insertAfter(i) }
                        val balanced = remember(cue.e.text) { ed.broken(cue.e) != cue.e.text }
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
        ed, index = i, startMs = cue.e.startMs, endMs = cue.e.endMs,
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
        val script = ed.format == SubFormat.ASSA
        fun said(ms: Long) = ed.time(ms)
        val start: @Composable (Modifier) -> Unit = { m ->
            TimeCard("البداية", said(e.startMs), null, figures, m, false, shape, onValue, { if (keepDuration) ed.setStartKeepDuration(i, (e.startMs - stepMs).coerceAtLeast(0)) else ed.nudge(i, -stepMs, 0) }, { if (keepDuration) ed.setStartKeepDuration(i, e.startMs + stepMs) else ed.nudge(i, stepMs, 0) })
        }
        val end: @Composable (Modifier) -> Unit = { m -> TimeCard("النهاية", said(e.endMs), null, figures, m, false, shape, onValue, { ed.nudge(i, 0, -stepMs) }, { ed.nudge(i, 0, stepMs) }) }
        val span: @Composable (Modifier, TimeShape) -> Unit = { m, s ->
            TimeCard("المدة", String.format(Locale.US, if (script) "%.2f" else "%.3f", durMs / 1000.0), "ث", figures, m, warn, s, onValue, { ed.setDuration(i, (durMs - stepMs).coerceAtLeast(100L)) }, { ed.setDuration(i, durMs + stepMs) })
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
private fun LineField(
    value: TextFieldValue, onChange: (TextFieldValue) -> Unit, turn: LineTurn, visualTransformation: VisualTransformation, textStyle: TextStyle, modifier: Modifier = Modifier,
    /** 3.0.59: what is drawn in the gaps of the text, and whether it is written in now. */
    signs: (DrawScope.(TextLayoutResult?) -> Unit)? = null, onWrites: (Boolean) -> Unit = {},
    /** The line on its way open or shut: the frame of the field is as clear as it is open, and its words come from where its card had them. */
    opens: OpenLine? = null
) {
    val scheme = MaterialTheme.colorScheme
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val writes by rememberUpdatedState(onWrites)
    LaunchedEffect(focused) { writes(focused) }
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
        onTextLayout = { gone.laid = it; opens?.own = it },
        interactionSource = touches,
        cursorBrush = SolidColor(scheme.primary),
        minLines = 1,
        // (the signs lie where the text is laid out: a script's line is seen whole, never moved up inside its field)
        maxLines = if (signs == null) 4 else 24,
        decorationBox = { text ->
            Box(
                Modifier
                    .fillMaxWidth().heightIn(min = 56.dp)
                    .drawBehind {
                        val w = (if (focused) 2 else 1).dp.toPx()
                        val r = 15.dp.toPx() - w / 2f
                        drawRoundRect(edge, Offset(w / 2f, w / 2f), Size(size.width - w, size.height - w), CornerRadius(r), Stroke(w), alpha = opens?.clear ?: 1f)
                    }
                    // (on their way the words are not in the field yet)
                    .graphicsLayer { this.shape = shape; clip = opens == null || opens.o >= 1f }
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(Modifier.fillMaxWidth().drawBehind { gone.draw(this, strip, ink) }.stripHeight(strip, gone::high), propagateMinConstraints = true) {
                    Box(
                        Modifier
                            .outset(INK)
                            .graphicsLayer {
                                val off = strip.off(frame)
                                if (off != 0f) { translationY = off * TURN.toPx(); alpha = comes(off) }
                                else if (opens != null && opens.o < 1f && !opens.glides()) alpha = opens.clear
                            }
                            .padding(INK)
                            .then(if (opens == null) Modifier else Modifier.onPlaced { opens.ownAt = it }.drawWithContent { opens.way().let { w -> if (opens.o < 1f && opens.glides()) translate(w.x, w.y) { this@drawWithContent.drawContent() } else drawContent() } }),
                        propagateMinConstraints = true
                    ) { Box((if (signs == null) Modifier else Modifier.drawBehind { signs(gone.laid) }).wholeInk(ink) { gone.laid }, propagateMinConstraints = true) { text() } }
                }
            }
        }
    )
}

/**
 * A field shows of its letters what is inside its lines, and no more: the points under a last ي, which reach below the line in the
 * app's own letters, were cut off as soon as a line was opened. What of the letters lies beyond the field's edge is drawn beside it.
 * The layer it is drawn in has to be larger than the letters' lines ([outset]): Compose draws no text where nothing of the layer is
 * left to draw on, and a layer that ends where the lines end has nothing beyond them.
 */
internal fun Modifier.wholeInk(ink: Color, laid: () -> TextLayoutResult?): Modifier = this.drawWithContent {
    drawContent()
    val t = laid() ?: return@drawWithContent
    // (written longer than it is high, it is moved inside itself, and is cut where it is)
    if (t.size.height > size.height + 1f) return@drawWithContent
    clipRect(0f, 0f, size.width, size.height, ClipOp.Difference) { drawText(t, ink) }
}

/** How far a letter may reach beyond its line. */
internal val INK = 14.dp

/** Laid out with [room] round it that nothing beside it knows of: the layer that follows takes in what is drawn beyond its edges. */
internal fun Modifier.outset(room: Dp): Modifier = this.layout { m, c ->
    val r = room.roundToPx()
    val p = m.measure(c.offset(2 * r, 2 * r))
    layout(p.width - 2 * r, p.height - 2 * r) { p.place(-r, -r) }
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
