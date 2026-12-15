package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import java.util.Locale

/**
 * 3.0.36: Subtitle Edit's synchronization (its Synchronization menu, [SyncTools]) on one page of the
 * editor, each tool a card:
 *
 * - «ضبط كل الأوقات» (Adjust all times): «مبكرًا» / «متأخرًا» (SE's Arabic: الظهور مبكراً/متأخراً) by the step, at once, on the lines it says;
 *   the total so far shown, as Subtitle Edit shows it;
 * - «مزامنة بالنقاط» (Point sync): the points set at the video from a line opened («نقطة مزامنة» under
 *   the video); one point moves every line, two or more stretch the lines between them;
 * - «تغيير السرعة» (Change speed, %): from the times as they were when the page opened;
 * - «تغيير معدل الإطارات» (Change frame rate).
 *
 * Every change is one undo step of the editor.
 */
@Composable
fun SyncPage(vm: MainViewModel, onOpenPointSync: (viaOther: Boolean) -> Unit = {}, handleBack: Boolean = true, onClose: () -> Unit) {
    val ed = vm.editor
    val s = vm.s
    val chrome = LocalChrome.current
    if (handleBack) TabBackHandler(onBack = onClose)
    // the times the page opened with: «change speed» works from them, as Subtitle Edit's dialog does
    val original = remember { ed.cues.map { it.e } }
    val selection = remember { ed.selection() }
    var scope by remember { mutableStateOf(if (selection.isEmpty()) SyncTools.Scope.ALL else s.syncScope) }
    var total by remember { mutableStateOf(0L) }

    fun apply(list: List<com.abdulrahman.hardsubocr.core.SubEntry>, said: String) {
        ed.retimeAll(list)
        val before = SyncTools.beforeZero(list)
        vm.message = said + if (before > 0) " — $before سطر يبدأ قبل أول الفيديو" else ""
    }

    Column(Modifier.fillMaxSize().padding(start = chrome.start)) {
        Row(
            Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Column(Modifier.weight(1f)) {
                Text(swashTitle("مزامنة التوقيت"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Hint("${ed.cues.size} سطر • كل تطبيق خطوة يمكن التراجع عنها", maxLines = 1)
            }
            IconButton(onClick = { ed.undo() }, enabled = ed.canUndo) { Icon(AppIcons.Undo, "تراجع") }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = COLUMN_MAX).fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = chrome.bottom)
            ) {
                item(key = "scope") {
                    SectionCard("على أي أسطر", "🎯", cardPad) {
                        ChoiceList(
                            listOf(
                                ChoiceItem(SyncTools.Scope.ALL, "كل الأسطر", null),
                                ChoiceItem(SyncTools.Scope.SELECTED, "الأسطر المحددة", if (selection.isEmpty()) "لا سطر محدد: افتح سطرًا أو حدّد أسطرًا قبل فتح المزامنة" else "${selection.size} سطر"),
                                ChoiceItem(SyncTools.Scope.SELECTED_AND_FORWARD, "المحددة وما بعدها", if (selection.isEmpty()) null else "من السطر ${selection.first() + 1} إلى الأخير")
                            ),
                            scope,
                            enabled = selection.isNotEmpty()
                        ) { scope = it; s.syncScope = it }
                        Hint("لـ«ضبط كل الأوقات» و«تغيير السرعة»، كما في Subtitle Edit.")
                    }
                }
                item(key = "adjust") { AdjustCard(vm, scope, selection, total) { delta -> total += delta } }
                item(key = "points") {
                    PointSyncCard(vm, onOpenPointSync) { list, n ->
                        apply(list, if (n == 1) "نُقلت كل الأسطر بنقطة واحدة" else "زُومنت الأسطر بـ $n نقاط")
                    }
                }
                item(key = "speed") { SpeedCard(vm, original, scope, selection) { list, p -> apply(list, "السرعة ${fmtNum(p)}%") } }
                item(key = "fps") { FrameRateCard(vm) { list, a, b -> apply(list, "من ${fmtNum(a)} إلى ${fmtNum(b)} إطار/ث") } }
            }
        }
    }
}

private fun fmtNum(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.')

/** +1.250 / −0.100 (Subtitle Edit's short display of a time). */
private fun signedSeconds(ms: Long): String = (if (ms < 0) "−" else "+") + String.format(Locale.ROOT, "%.3f", kotlin.math.abs(ms) / 1000.0)

// ============================================================================ adjust all times

@Composable
private fun AdjustCard(vm: MainViewModel, scope: SyncTools.Scope, selection: List<Int>, total: Long, onTotal: (Long) -> Unit) {
    val ed = vm.editor
    var step by remember { mutableStateOf(vm.s.syncAdjustMs.toLong()) }
    fun move(sign: Int) {
        if (step <= 0) return
        val d = sign * step
        ed.retimeAll(SyncTools.adjust(ed.cues.map { it.e }, d, scope, selection))
        onTotal(d)
    }
    SectionCard("ضبط كل الأوقات", "⏱", cardPad, subtitle = "الظهور مبكرًا أو متأخرًا") {
        Text("مقدار التعديل", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        MsField(step) { step = it; vm.s.syncAdjustMs = it.toInt().coerceIn(0, Int.MAX_VALUE) }
        Spacer(Modifier.height(6.dp))
        // Subtitle Edit's steps (shift, ctrl, alt with the arrows): 10 ms, 100 ms, 500 ms; and a second
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10L, 100L, 500L, 1000L).forEach { v ->
                val on = step == v
                Text(
                    if (v < 1000) "$v م.ث" else "1 ث",
                    fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
                        .clickable { step = v; vm.s.syncAdjustMs = v.toInt() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // earlier on the left, later on the right: the way time runs on the seek bar
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidButton(onClick = { move(-1) }, material = GlassMaterial.Clear, modifier = Modifier.weight(1f), enabled = step > 0 && ed.cues.isNotEmpty()) {
                    Icon(AppIcons.FrameBack, null, Modifier.size(18.dp)); Text("مبكرًا")
                }
                LiquidButton(onClick = { move(1) }, material = GlassMaterial.Clear, modifier = Modifier.weight(1f), enabled = step > 0 && ed.cues.isNotEmpty()) {
                    Text("متأخرًا"); Icon(AppIcons.FrameNext, null, Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Hint(if (total == 0L) "يُطبَّق فورًا مع كل ضغطة." else "مجموع التعديل: ⁦${signedSeconds(total)}⁩ ث")
    }
}

/** A duration in milliseconds, typed (whole milliseconds; seconds with a point are read as seconds). */
@Composable
private fun MsField(ms: Long, onChange: (Long) -> Unit) {
    var text by remember(ms) { mutableStateOf(String.format(Locale.ROOT, "%.3f", ms / 1000.0)) }
    OutlinedTextField(
        text,
        { v ->
            text = v
            v.replace(',', '.').trim().toDoubleOrNull()?.let { sec -> if (sec >= 0) onChange(Math.round(sec * 1000)) }
        },
        suffix = { Text("ثانية") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}

// ============================================================================ point sync

@Composable
private fun PointSyncCard(
    vm: MainViewModel,
    onOpenPointSync: (viaOther: Boolean) -> Unit,
    onApply: (List<com.abdulrahman.hardsubocr.core.SubEntry>, Int) -> Unit
) {
    val ed = vm.editor
    val entries = ed.cues.map { it.e }
    val points = ed.syncPointsNow()
    val segments = SyncTools.pointSyncSegments(entries, points)
    val valid = SyncTools.isPointSyncValid(entries, points)
    val hasInvalid = segments.any { !it.valid }

    SectionCard("مزامنة بالنقاط", "📍", cardPad, subtitle = "Point sync: يدويًا أو بالفيديو أو عبر ترجمة أخرى") {
        if (points.isEmpty()) {
            Hint("عيّن نقطة أو أكثر لأي سطر (بإدخال التوقيت مباشرة، أو بالتقاط موضع الفيديو، أو بمطابقته مع ملف ترجمة مرجعي). نقطة واحدة تنقل كل الأسطر؛ نقطتان أو أكثر تمدّان الأسطر بينهما بدقة.")
        } else {
            points.forEach { p ->
                val e = entries.getOrNull(p.index) ?: return@forEach
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                        .clickable { onOpenPointSync(false) }
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "#${p.index + 1}", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        modifier = Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("⁦${Timestamps.srt(e.startMs)} → ${Timestamps.srt(p.videoMs)}⁩", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        Text(CueTextEdit.toEditable(e.text).replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    IconButton(onClick = { ed.removeSyncPoint(ed.cues[p.index].id) }) { Icon(Icons.Filled.Close, "حذف النقطة") }
                }
            }
            if (hasInvalid) {
                Spacer(Modifier.height(4.dp))
                Text("الوقت الهدف لكل نقطة لاحقة يجب أن يكون أكبر من النقطة السابقة.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            } else if (segments.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                val info = segments.joinToString(" • ") { seg ->
                    val label = SyncTools.adjustInfo(seg.factor, seg.adjustSeconds).ifEmpty { "×1.000" }
                    "#${seg.fromIndex + 1}–#${seg.toIndex + 1}: ⁦$label⁩"
                }
                Text(info, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidButton(onClick = { ed.syncPoints.clear() }, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { Text("مسح النقاط") }
                LiquidButton(
                    onClick = {
                        onApply(SyncTools.pointSync(entries, points), points.size)
                        ed.syncPoints.clear()
                    },
                    enabled = valid,
                    material = GlassMaterial.Tinted,
                    modifier = Modifier.weight(1f)
                ) { Text("تطبيق (${points.size})") }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiquidButton(
                onClick = { onOpenPointSync(false) },
                enabled = entries.isNotEmpty(),
                material = if (points.isEmpty()) GlassMaterial.Tinted else GlassMaterial.Clear,
                modifier = Modifier.weight(1f)
            ) { Text("فتح مزامنة بالنقاط", maxLines = 1) }
            LiquidButton(
                onClick = { onOpenPointSync(true) },
                enabled = entries.isNotEmpty(),
                material = GlassMaterial.Clear,
                modifier = Modifier.weight(1f)
            ) { Text("عبر ترجمة أخرى", maxLines = 1) }
        }
    }
}

// ============================================================================ change speed

@Composable
private fun SpeedCard(
    vm: MainViewModel,
    original: List<com.abdulrahman.hardsubocr.core.SubEntry>,
    scope: SyncTools.Scope,
    selection: List<Int>,
    onApply: (List<com.abdulrahman.hardsubocr.core.SubEntry>, Double) -> Unit
) {
    val ed = vm.editor
    var percent by remember { mutableStateOf(vm.s.syncSpeedPercent.toDouble()) }
    var text by remember { mutableStateOf(fmtNum(percent)) }
    SectionCard("تغيير السرعة", "⚡", cardPad, subtitle = "بالنسبة المئوية، من الأوقات حين فُتحت الصفحة") {
        OutlinedTextField(
            text,
            { v -> text = v; v.replace(',', '.').trim().toDoubleOrNull()?.let { if (it > 0) percent = it } },
            suffix = { Text("%") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { percent = 100.1001; text = fmtNum(percent) }) { Text("من الإطار المُسقط", fontSize = 13.sp) }
            TextButton(onClick = { percent = 99.9001; text = fmtNum(percent) }) { Text("إلى الإطار المُسقط", fontSize = 13.sp) }
        }
        Hint("أكبر من 100 تقصّر الأوقات، وأصغر منها تطيلها. «الإطار المُسقط» 100.1001 و99.9001 كما في Subtitle Edit (فرق 1.001 بين 24 و23.976).")
        Spacer(Modifier.height(8.dp))
        LiquidButton(onClick = {
            vm.s.syncSpeedPercent = percent.toFloat()
            onApply(SyncTools.changeSpeed(original, ed.cues.map { it.e }, percent, scope, selection), percent)
        }, enabled = percent > 0 && original.size == ed.cues.size, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) { Text("تطبيق") }
        if (original.size != ed.cues.size) Hint("تغيّر عدد الأسطر منذ فُتحت الصفحة: أغلقها وافتحها من جديد.")
    }
}

// ============================================================================ change frame rate

@Composable
private fun FrameRateCard(vm: MainViewModel, onApply: (List<com.abdulrahman.hardsubocr.core.SubEntry>, Double, Double) -> Unit) {
    val ed = vm.editor
    var from by remember { mutableStateOf(vm.s.syncFrameFrom.toDouble()) }
    var to by remember { mutableStateOf(vm.s.syncFrameTo.toDouble()) }
    SectionCard("تغيير معدل الإطارات", "🎞", cardPad, subtitle = "لترجمة وُقّتت على نسخة بمعدل آخر") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RatePicker("من", from, Modifier.weight(1f)) { from = it }
            IconButton(onClick = { val t = from; from = to; to = t }) { Icon(AppIcons.Sync, "تبديل") }
            RatePicker("إلى", to, Modifier.weight(1f)) { to = it }
        }
        Hint("23.976 و29.97 و59.94 تُحسب بقيمها الدقيقة (24000÷1001 …)، كما في Subtitle Edit.")
        Spacer(Modifier.height(8.dp))
        LiquidButton(onClick = {
            vm.s.syncFrameFrom = from.toFloat(); vm.s.syncFrameTo = to.toFloat()
            onApply(SyncTools.changeFrameRate(ed.cues.map { it.e }, from, to), from, to)
        }, enabled = kotlin.math.abs(from - to) > 0.0001 && ed.cues.isNotEmpty(), material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) { Text("تطبيق") }
    }
}

@Composable
private fun RatePicker(label: String, value: Double, modifier: Modifier, onPick: (Double) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                .clickable { open = true }.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(fmtNum(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            (SyncTools.STANDARD_FRAME_RATES + value).distinct().sorted().forEach { r ->
                DropdownMenuItem(
                    text = { Text(fmtNum(r), fontWeight = if (r == value) FontWeight.Bold else null) },
                    onClick = { open = false; onPick(r) },
                    trailingIcon = if (r == value) ({ Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }) else null
                )
            }
        }
    }
}
