package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import com.abdulrahman.hardsubocr.ui.theme.ink
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import java.util.Locale
import kotlin.math.abs

/** The tabs of the synchronization page; [AUTO] is the first. */
internal object SyncTab { const val AUTO = 4; const val SHIFT = 0; const val POINTS = 1; const val SPEED = 2; const val DURATION = 3 }

/**
 * Full synchronization studio: automatic, on another subtitle or the film's sound (3.0.54, [AutoSyncPane]); and by hand,
 * aligned with Subtitle Edit v5.5.0-rc6:
 * - الإزاحة (AdjustAllTimes): exact HH:MM:SS,mmm input, quick step pills, show earlier/later,
 *   cumulative offset counter, scope selection, and live before/after preview.
 * - بالنقاط (PointSync & TwoPointSync): active point summary, quick two-point stretch, and launch
 *   into full Point Sync / Point Sync via Other Subtitle workspace.
 * - السرعة (ChangeSpeed & ChangeFrameRate): idempotent snapshot speed % with NTSC/PAL presets +
 *   exact NTSC frame-rate conversion with Liquid Glass rate picker and live preview.
 * - المدة (AdjustDuration): seconds / percent / fixed / optimal CPS recalculation with neighbor
 *   minimum-gap protection and live preview.
 */
@Composable
fun SyncPage(
    vm: MainViewModel,
    tab: Int,
    onTab: (Int) -> Unit,
    onOpenPointSync: (viaOther: Boolean) -> Unit = {},
    handleBack: Boolean = true,
    onClose: () -> Unit
) {
    val ed = vm.editor
    val s = vm.s
    val chrome = LocalChrome.current
    val compactLand = chrome.wide && chrome.short
    if (handleBack) TabBackHandler(onBack = onClose)

    // Snapshot of times when opened: Change Speed operates idempotently against this snapshot.
    val original = remember { ed.cues.map { it.e } }
    val selection = remember { ed.selection() }
    var scope by remember { mutableStateOf(if (selection.isEmpty()) SyncTools.Scope.ALL else s.syncScope) }
    var totalShift by remember { mutableLongStateOf(0L) }

    fun applyList(list: List<SubEntry>, said: String) {
        ed.retimeAll(list)
        val before = SyncTools.beforeZero(list)
        vm.message = said + if (before > 0) " — ${Words.lines(before)} قبل بداية الفيديو" else ""
    }

    // automatic, then by hand
    val tabs: @Composable (Modifier) -> Unit = { mod ->
        Segmented(
            listOf(SyncTab.AUTO to "تلقائية", SyncTab.SHIFT to "الإزاحة", SyncTab.POINTS to "النقاط", SyncTab.SPEED to "السرعة", SyncTab.DURATION to "المدة"),
            tab,
            modifier = mod
        ) { onTab(it) }
    }
    // 3.0.57: its head stays, and what is under it goes on to the top of the screen
    Headed(
        Modifier.fillMaxSize().padding(start = chrome.start),
        head = {
            Column(Modifier.fillMaxWidth()) {
                // Header; 3.0.54: on a wide screen the tabs stand in it, and the page gets their height
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = chrome.top + (if (compactLand) 2.dp else 4.dp), start = 8.dp, end = 8.dp, bottom = if (compactLand) 2.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                    Column(if (chrome.twoPane) Modifier else Modifier.weight(1f)) {
                        Label("مزامنة التوقيت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Hint(if (chrome.twoPane) Words.lines(ed.cues.size) else "${Words.lines(ed.cues.size)} • كل تطبيق خطوة يمكن التراجع عنها", maxLines = 2)
                    }
                    if (chrome.twoPane) Box(Modifier.weight(1f).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { tabs(Modifier.widthIn(max = 620.dp)) }
                    IconButton(onClick = { ed.undo() }, enabled = ed.canUndo) { Icon(AppIcons.Undo, "تراجع") }
                }
                if (!chrome.twoPane) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.Center) { tabs(Modifier.widthIn(max = 620.dp)) }
            }
        }
    ) { room ->
        if (tab == SyncTab.AUTO) AutoSyncPane(vm, room)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val list = rememberLazyListState()
            LazyColumn(
                Modifier.widthIn(max = COLUMN_MAX).fillMaxSize().underHead(room) { list.gone() }, list,
                contentPadding = remember(room, chrome) { room.over(top = 4.dp, bottom = chrome.bottom + 8.dp) }
            ) {
                when (tab) {
                    0 -> {
                        item(key = "scope0") {
                            ScopeStripCard(scope, selection, ed.cues.size) {
                                scope = it
                                s.syncScope = it
                            }
                        }
                        item(key = "adjust") {
                            AdjustTimesCard(
                                vm = vm,
                                scope = scope,
                                selection = selection,
                                total = totalShift,
                                onDelta = { d -> totalShift += d },
                                onResetTotal = { totalShift = 0L }
                            )
                        }
                    }

                    1 -> {
                        item(key = "points") {
                            PointSyncOverviewCard(vm, onOpenPointSync) { list, n ->
                                applyList(list, if (n == 1) "نُقلت كل الأسطر بنقطة واحدة" else "زُومنت الأسطر بـ ${Words.ofPoints(n)}")
                            }
                        }
                        item(key = "twopoint") {
                            TwoPointQuickCard(vm) { list, info ->
                                applyList(list, "مزامنة بنقطتين ($info)")
                            }
                        }
                    }

                    2 -> {
                        item(key = "scope2") {
                            ScopeStripCard(scope, selection, ed.cues.size) {
                                scope = it
                                s.syncScope = it
                            }
                        }
                        item(key = "speed") {
                            SpeedChangeCard(vm, original, scope, selection) { list, p ->
                                applyList(list, "تغيير السرعة إلى \u2066${fmtNum(p)}%\u2069")
                            }
                        }
                        item(key = "fps") {
                            FrameRateCard(vm) { list, a, b ->
                                applyList(list, "تحويل الإطارات من \u2066${fmtNum(a)}\u2069 إلى \u2066${fmtNum(b)}\u2069 إطار/ث")
                            }
                        }
                    }

                    3 -> {
                        item(key = "scope3") {
                            ScopeStripCard(scope, selection, ed.cues.size) {
                                scope = it
                                s.syncScope = it
                            }
                        }
                        item(key = "duration") {
                            AdjustDurationCard(vm, scope, selection) { list, desc ->
                                applyList(list, desc)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fmtNum(v: Double): String =
    if (v == Math.rint(v)) v.toLong().toString()
    else String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.')

/** +1.250 / −0.100 signed seconds display. */
private fun signedSeconds(ms: Long): String =
    (if (ms < 0) "−" else "+") + String.format(Locale.ROOT, "%.3f", abs(ms) / 1000.0)

// ============================================================================ Scope bar & Live preview

@Composable
private fun ScopeStripCard(
    scope: SyncTools.Scope,
    selection: List<Int>,
    totalCount: Int,
    onSelect: (SyncTools.Scope) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val hasSel = selection.isNotEmpty()
    val affected = remember(totalCount, scope, selection) {
        SyncTools.targetIndices(totalCount, scope, selection).size
    }
    Column(
        Modifier
            .then(cardPad)
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("نطاق التطبيق", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                if (affected == totalCount) Words.lines(totalCount) else "${Words.num(affected)} من ${Words.lines(totalCount)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary
            )
        }
        val scopes = remember { listOf(SyncTools.Scope.ALL to "كل الأسطر", SyncTools.Scope.SELECTED to "المحددة", SyncTools.Scope.SELECTED_AND_FORWARD to "المحددة وما بعدها") }
        val labels = rememberLabels(scopes.map { it.second }, 11.5.sp, FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            scopes.forEach { (sc, label) ->
                val enabled = sc == SyncTools.Scope.ALL || hasSel
                val active = scope == sc
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                active -> scheme.primary
                                enabled -> scheme.surfaceContainerHighest.copy(alpha = 0.72f)
                                else -> scheme.surfaceContainerHighest.copy(alpha = 0.35f)
                            }
                        )
                        .clickable(enabled = enabled) { onSelect(sc) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Label(
                        label,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            active -> scheme.onPrimary
                            enabled -> scheme.onSurface
                            else -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        align = androidx.compose.ui.text.style.TextAlign.Center,
                        among = labels
                    )
                }
            }
        }
        if (!hasSel) {
            Hint("لتطبيق التعديل على أسطر بعينها، افتح سطرًا أو حدّد أسطرًا من المحرر أولًا.")
        }
    }
}

/** Compact live Before -> After timing preview card showing first and last affected cues. */
@Composable
private fun LiveTimingPreview(
    ed: SubtitleEditor,
    before: List<SubEntry>,
    after: List<SubEntry>,
    indices: List<Int>,
    showDuration: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    if (before.isEmpty() || after.size != before.size || indices.isEmpty()) return
    val sample = if (indices.size == 1) listOf(indices.first()) else listOf(indices.first(), indices.last())
    val negCount = SyncTools.beforeZero(after)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.56f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("معاينة فورية", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = scheme.primary, modifier = Modifier.weight(1f))
            if (negCount > 0) {
                Text(
                    "${Words.lines(negCount)} قبل الصفر",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Amber.ink
                )
            }
        }
        sample.forEach { idx ->
            val b = before.getOrNull(idx) ?: return@forEach
            val a = after.getOrNull(idx) ?: return@forEach
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "#${idx + 1}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary,
                    modifier = Modifier
                        .background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
                if (showDuration) {
                    val bDur = (b.endMs - b.startMs) / 1000.0
                    val aDur = (a.endMs - a.startMs) / 1000.0
                    Text(
                        String.format(Locale.US, "\u2066%.2f s  →  %.2f s\u2069", bDur, aDur),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = if (a.endMs != b.endMs) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                } else {
                    Text(
                        "\u2066${ed.time(b.startMs)}  →  ${ed.time(a.startMs)}\u2069",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = if (a.startMs < 0) Amber else if (a.startMs != b.startMs) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ============================================================================ Tab 0: Adjust All Times

@Composable
private fun AdjustTimesCard(
    vm: MainViewModel,
    scope: SyncTools.Scope,
    selection: List<Int>,
    total: Long,
    onDelta: (Long) -> Unit,
    onResetTotal: () -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var stepMs by remember { mutableLongStateOf(vm.s.syncAdjustMs.toLong().coerceAtLeast(10L)) }
    var timeText by remember { mutableStateOf(Timestamps.srt(stepMs)) }

    fun setStep(ms: Long) {
        val clamped = ms.coerceIn(0L, 35_999_999L)
        stepMs = clamped
        timeText = Timestamps.srt(clamped)
        vm.s.syncAdjustMs = clamped.toInt()
    }

    fun applyShift(sign: Int) {
        if (stepMs <= 0L || ed.cues.isEmpty()) return
        val delta = sign * stepMs
        val shifted = SyncTools.adjust(ed.cues.map { it.e }, delta, scope, selection)
        ed.retimeAll(shifted)
        onDelta(delta)
        val neg = SyncTools.beforeZero(shifted)
        vm.message = "أُزيح التوقيت \u2066${signedSeconds(delta)}\u2069 ث" +
            if (neg > 0) " — ${Words.lines(neg)} قبل بداية الفيديو" else ""
    }

    val entries = ed.cues.map { it.e }
    val targetIdx = remember(entries.size, scope, selection) { SyncTools.targetIndices(entries.size, scope, selection) }
    val previewLater = remember(entries, stepMs, scope, selection) {
        if (stepMs > 0) SyncTools.adjust(entries, stepMs, scope, selection) else entries
    }

    SectionCard("إزاحة التوقيت", "⏱", cardPad, subtitle = "تقديم أو تأخير الأسطر مع الحفاظ على مدة كل سطر", icon = AppIcons.Clock) {
        Text("مقدار الإزاحة (ساعة:دقيقة:ثانية,مللي)", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StepCircle("−") { setStep((stepMs - 100L).coerceAtLeast(0L)) }
                OutlinedTextField(
                    value = timeText,
                    onValueChange = { v ->
                        timeText = v
                        SyncTools.parseTimecode(v)?.let { parsed ->
                            stepMs = parsed
                            vm.s.syncAdjustMs = parsed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.weight(1f)
                )
                StepCircle("+") { setStep(stepMs + 100L) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(10L to "10 م.ث", 100L to "100 م.ث", 500L to "500 م.ث", 1000L to "1 ث", 5000L to "5 ث").forEach { (v, lbl) ->
                val on = stepMs == v
                PresetChip(lbl, on) { setStep(v) }
            }
        }
        Spacer(Modifier.height(12.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidButton(
                    onClick = { applyShift(-1) },
                    material = GlassMaterial.Clear,
                    enabled = stepMs > 0 && entries.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(AppIcons.FrameBack, null, Modifier.size(18.dp))
                    Label("تقديم (−)")
                }
                LiquidButton(
                    onClick = { applyShift(1) },
                    material = GlassMaterial.Tinted,
                    enabled = stepMs > 0 && entries.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Label("تأخير (+)")
                    Icon(AppIcons.FrameNext, null, Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (total != 0L) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "مجموع الإزاحة: \u2066${signedSeconds(total)}\u2069 ث",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "تصفير العدّاد",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onResetTotal)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        LiveTimingPreview(ed, entries, previewLater, targetIdx)
    }
}

// ============================================================================ Tab 1: Point Sync & 2-Point Sync

@Composable
private fun PointSyncOverviewCard(
    vm: MainViewModel,
    onOpenPointSync: (viaOther: Boolean) -> Unit,
    onApply: (List<SubEntry>, Int) -> Unit
) {
    val ed = vm.editor
    val entries = ed.cues.map { it.e }
    val points = ed.syncPointsNow()
    val segments = SyncTools.pointSyncSegments(entries, points)
    val valid = SyncTools.isPointSyncValid(entries, points)
    val hasInvalid = segments.any { !it.valid }

    SectionCard("مزامنة بالنقاط", "📍", cardPad, subtitle = "يدويًا أو من الفيديو أو بمطابقة ترجمة مرجعية", icon = AppIcons.SetStart) {
        if (points.isEmpty()) {
            Hint("حدّد نقطة أو أكثر لأي سطر (بالتوقيت المباشر أو من موضع الفيديو أو بمقارنتها مع ملف ترجمة مرجعي). نقطة واحدة تزيح كل الأسطر، ونقطتان أو أكثر تضبطان السرعة والإزاحة بينهما بدقة.")
        } else {
            points.forEach { p ->
                val e = entries.getOrNull(p.index) ?: return@forEach
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                        .clickable { onOpenPointSync(false) }
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "#${p.index + 1}",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("\u2066${ed.time(e.startMs)} → ${ed.time(p.videoMs)}\u2069", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        Text(
                            CueTextEdit.toEditable(e.text).replace('\n', ' '),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { ed.removeSyncPoint(ed.cues[p.index].id) }) { Icon(Icons.Filled.Close, "حذف النقطة") }
                }
            }
            if (hasInvalid) {
                Spacer(Modifier.height(4.dp))
                Text("يجب أن يكون الوقت الهدف لكل نقطة لاحقة أكبر من النقطة التي قبلها.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            } else if (segments.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                val info = segments.joinToString(" • ") { seg ->
                    val label = SyncTools.adjustInfo(seg.factor, seg.adjustSeconds).ifEmpty { "×1.000" }
                    "#${seg.fromIndex + 1}–#${seg.toIndex + 1}: \u2066$label\u2069"
                }
                Text(info, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidButton(onClick = { ed.syncPoints.clear() }, material = GlassMaterial.Clear, modifier = Modifier.weight(1f)) { Label("مسح النقاط") }
                LiquidButton(
                    onClick = {
                        onApply(SyncTools.pointSync(entries, points), points.size)
                        ed.syncPoints.clear()
                    },
                    enabled = valid,
                    material = GlassMaterial.Tinted,
                    modifier = Modifier.weight(1f)
                ) { Label("تطبيق (${points.size})") }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LiquidButton(
                onClick = { onOpenPointSync(false) },
                enabled = entries.isNotEmpty(),
                material = if (points.isEmpty()) GlassMaterial.Tinted else GlassMaterial.Clear,
                modifier = Modifier.weight(1f)
            ) { Label("مزامنة بالنقاط") }
            LiquidButton(
                onClick = { onOpenPointSync(true) },
                enabled = entries.isNotEmpty(),
                material = GlassMaterial.Clear,
                modifier = Modifier.weight(1f)
            ) { Label("عبر ترجمة أخرى") }
        }
    }
}

/** Quick two-point stretch (first cue + last cue) for rapid linear sync without opening video. */
@Composable
private fun TwoPointQuickCard(
    vm: MainViewModel,
    onApply: (List<SubEntry>, String) -> Unit
) {
    val ed = vm.editor
    val entries = ed.cues.map { it.e }
    if (entries.size < 2) return
    val scheme = MaterialTheme.colorScheme
    val firstIdx = 0
    val lastIdx = entries.lastIndex
    var firstText by remember(entries.size, entries.first().startMs) { mutableStateOf(ed.time(entries[firstIdx].startMs)) }
    var lastText by remember(entries.size, entries.last().startMs) { mutableStateOf(ed.time(entries[lastIdx].startMs)) }
    val firstMs = SyncTools.parseTimecode(firstText)
    val lastMs = SyncTools.parseTimecode(lastText)
    val visual = remember(entries, firstMs, lastMs) {
        if (firstMs != null && lastMs != null) SyncTools.visualSync(entries, firstIdx, firstMs, lastIdx, lastMs) else null
    }

    SectionCard("مزامنة سريعة بنقطتين", "↔", cardPad, subtitle = "اضبط بداية أول سطر وآخر سطر ليُعاد توزيع الباقي خطيًا", icon = AppIcons.Sync) {
        TwoPointTimeRow(
            badge = "#1",
            preview = CueTextEdit.toEditable(entries[firstIdx].text).replace('\n', ' '),
            value = firstText,
            onChange = { firstText = it }
        )
        Spacer(Modifier.height(8.dp))
        TwoPointTimeRow(
            badge = "#${lastIdx + 1}",
            preview = CueTextEdit.toEditable(entries[lastIdx].text).replace('\n', ' '),
            value = lastText,
            onChange = { lastText = it }
        )
        Spacer(Modifier.height(8.dp))
        if (visual != null) {
            val info = SyncTools.adjustInfo(visual.factor, visual.adjustSeconds)
            if (info.isNotEmpty()) {
                Text("معامل الضبط: \u2066$info\u2069", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
                Spacer(Modifier.height(6.dp))
            }
            LiveTimingPreview(ed, entries, visual.lines, listOf(firstIdx, lastIdx))
            Spacer(Modifier.height(10.dp))
            LiquidButton(
                onClick = { onApply(visual.lines, info.ifEmpty { "×1.000" }) },
                enabled = info.isNotEmpty(),
                material = GlassMaterial.Tinted,
                modifier = Modifier.fillMaxWidth()
            ) { Label("تطبيق المزامنة الخطية") }
        } else {
            Text(
                "أدخل وقتين صحيحين بحيث يكون وقت السطر الأخير أكبر من الأول.",
                fontSize = 12.sp,
                color = scheme.error
            )
        }
    }
}

@Composable
private fun TwoPointTimeRow(badge: String, preview: String, value: String, onChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                badge,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.primary,
                modifier = Modifier
                    .background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
            Text(preview.ifBlank { "—" }, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ============================================================================ Tab 2: Change Speed & Frame Rate

@Composable
private fun SpeedChangeCard(
    vm: MainViewModel,
    original: List<SubEntry>,
    scope: SyncTools.Scope,
    selection: List<Int>,
    onApply: (List<SubEntry>, Double) -> Unit
) {
    val ed = vm.editor
    var percent by remember { mutableDoubleStateOf(vm.s.syncSpeedPercent.toDouble().takeIf { it > 0 } ?: 100.0) }
    var text by remember { mutableStateOf(fmtNum(percent)) }
    val current = ed.cues.map { it.e }
    val targetIdx = remember(current.size, scope, selection) { SyncTools.targetIndices(current.size, scope, selection) }
    val preview = remember(original, current, percent, scope, selection) {
        if (percent > 0 && original.size == current.size) SyncTools.changeSpeed(original, current, percent, scope, selection)
        else current
    }

    SectionCard("تغيير السرعة", "⚡", cardPad, subtitle = "تُحسب النسبة من التوقيت الأصلي عند فتح المزامنة دون تراكم", icon = AppIcons.Activity) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                text,
                { v ->
                    text = v
                    v.replace(',', '.').trim().toDoubleOrNull()?.let { if (it > 0) percent = it }
                },
                suffix = { Text("%") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                100.1001 to "23.976 ← 24",
                99.9001 to "24 ← 23.976",
                104.2709 to "23.976 ← 25",
                95.9041 to "25 ← 23.976",
                100.0 to "100% (الأصل)"
            ).forEach { (p, lbl) ->
                PresetChip(lbl, abs(percent - p) < 0.0005) {
                    percent = p
                    text = fmtNum(p)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Hint("القيم الأكبر من 100% تُسرّع الترجمة وتقصّر أوقاتها، والقيم الأصغر تُبطئها وتطيل أوقاتها.")
        Spacer(Modifier.height(8.dp))
        if (original.size == current.size) {
            LiveTimingPreview(ed, current, preview, targetIdx)
        } else {
            Hint("تغيّر عدد الأسطر منذ فتح الصفحة؛ أغلقها وأعد فتحها لتطبيق تغيير السرعة.")
        }
        Spacer(Modifier.height(10.dp))
        LiquidButton(
            onClick = {
                vm.s.syncSpeedPercent = percent.toFloat()
                onApply(preview, percent)
            },
            enabled = percent > 0 && original.size == current.size && current.isNotEmpty(),
            material = GlassMaterial.Tinted,
            modifier = Modifier.fillMaxWidth()
        ) { Label("تطبيق السرعة") }
    }
}

@Composable
private fun FrameRateCard(
    vm: MainViewModel,
    onApply: (List<SubEntry>, Double, Double) -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var from by remember { mutableDoubleStateOf(vm.s.syncFrameFrom.toDouble()) }
    var to by remember { mutableDoubleStateOf(vm.s.syncFrameTo.toDouble()) }
    var pickingFor by remember { mutableStateOf<Int?>(null) } // 0 = from, 1 = to

    val entries = ed.cues.map { it.e }
    val ratio = SyncTools.frameForCalculation(from) / SyncTools.frameForCalculation(to)
    val preview = remember(entries, from, to) {
        if (abs(from - to) > 0.0001) SyncTools.changeFrameRate(entries, from, to) else entries
    }

    SectionCard("تغيير معدل الإطارات", "🎞", cardPad, subtitle = "لترجمة وُقّتت على نسخة فيديو بمعدل إطارات مختلف", icon = AppIcons.Movie) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RateTile("من", from, Modifier.weight(1f)) { pickingFor = 0 }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.14f))
                    .clickable {
                        val t = from
                        from = to
                        to = t
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.Sync, "تبديل المعدلين", Modifier.size(20.dp), tint = scheme.primary)
            }
            RateTile("إلى", to, Modifier.weight(1f)) { pickingFor = 1 }
        }
        Spacer(Modifier.height(6.dp))
        Hint("معدلات 23.976 و29.97 و59.94 تُحسب بقيمها القياسية الدقيقة (‎24000÷1001‎ …) — معامل التحويل: \u2066×${String.format(Locale.ROOT, "%.5f", ratio)}\u2069.")
        Spacer(Modifier.height(8.dp))
        LiveTimingPreview(ed, entries, preview, entries.indices.toList())
        Spacer(Modifier.height(10.dp))
        LiquidButton(
            onClick = {
                vm.s.syncFrameFrom = from.toFloat()
                vm.s.syncFrameTo = to.toFloat()
                onApply(preview, from, to)
            },
            enabled = abs(from - to) > 0.0001 && entries.isNotEmpty(),
            material = GlassMaterial.Tinted,
            modifier = Modifier.fillMaxWidth()
        ) { Label("تطبيق معدل الإطارات") }
    }

    pickingFor?.let { slot ->
        val currentVal = if (slot == 0) from else to
        val rates = remember(currentVal) { (SyncTools.STANDARD_FRAME_RATES + currentVal).distinct().sorted() }
        LiquidDialog(
            onDismissRequest = { pickingFor = null },
            title = swashTitle(if (slot == 0) "معدل الإطارات الأصلي" else "معدل الإطارات الهدف"),
            maxWidth = 380.dp,
            actions = listOf(LiquidDialogAction("إغلاق", DialogActionStyle.Quiet) { pickingFor = null })
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rates.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { r ->
                            val selected = abs(r - currentVal) < 0.0005
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.08f))
                                    .clickable {
                                        if (slot == 0) from = r else to = r
                                        pickingFor = null
                                    }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "\u2066${fmtNum(r)} fps\u2069",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (selected) scheme.onPrimary else scheme.onSurface
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RateTile(label: String, value: Double, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Label(label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "\u2066${fmtNum(value)}\u2069",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold)
            )
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp), tint = scheme.primary)
        }
    }
}

// ============================================================================ Tab 3: Adjust Durations

@Composable
private fun AdjustDurationCard(
    vm: MainViewModel,
    scope: SyncTools.Scope,
    selection: List<Int>,
    onApply: (List<SubEntry>, String) -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val entries = ed.cues.map { it.e }
    val targetIdx = remember(entries.size, scope, selection) { SyncTools.targetIndices(entries.size, scope, selection) }

    var mode by rememberSaveable { mutableStateOf(SyncTools.DurationMode.SECONDS) }
    var secondsText by rememberSaveable { mutableStateOf("0.500") }
    var percentText by rememberSaveable { mutableStateOf("100") }
    var fixedText by rememberSaveable { mutableStateOf("2.500") }
    var optCpsText by rememberSaveable { mutableStateOf("15") }
    var maxCpsText by rememberSaveable { mutableStateOf("25") }
    var extendOnly by rememberSaveable { mutableStateOf(false) }

    val deltaMs = remember(secondsText) {
        secondsText.replace(',', '.').replace('−', '-').trim().toDoubleOrNull()?.let { Math.round(it * 1000.0) }
    }
    val pctVal = remember(percentText) { percentText.replace(',', '.').trim().toDoubleOrNull() }
    val fixedMs = remember(fixedText) {
        fixedText.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { Math.round(it * 1000.0) }
    }
    val optCps = remember(optCpsText) { optCpsText.replace(',', '.').trim().toDoubleOrNull() }
    val maxCps = remember(maxCpsText) { maxCpsText.replace(',', '.').trim().toDoubleOrNull() }

    val preview = remember(entries, mode, deltaMs, pctVal, fixedMs, optCps, maxCps, extendOnly, scope, selection) {
        when (mode) {
            SyncTools.DurationMode.SECONDS -> if (deltaMs != null && deltaMs != 0L) SyncTools.adjustDurationSeconds(entries, deltaMs, scope, selection) else entries
            SyncTools.DurationMode.PERCENT -> if (pctVal != null && pctVal > 0.0) SyncTools.adjustDurationPercent(entries, pctVal, scope, selection) else entries
            SyncTools.DurationMode.FIXED -> if (fixedMs != null && fixedMs > 0L) SyncTools.adjustDurationFixed(entries, fixedMs, scope, selection) else entries
            SyncTools.DurationMode.RECALCULATE -> if (optCps != null && optCps > 1.0 && maxCps != null && maxCps > 1.0)
                SyncTools.adjustDurationRecalculate(entries, optCps, maxCps, extendOnly, scope, selection) else entries
        }
    }
    val changedCount = remember(entries, preview) { entries.indices.count { entries[it] != preview[it] } }

    SectionCard("ضبط مدة العرض", "⏳", cardPad, subtitle = "تعديل زمن بقاء الأسطر مع منع التداخل تلقائيًا", icon = AppIcons.Activity) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                SyncTools.DurationMode.SECONDS to "بالثواني",
                SyncTools.DurationMode.PERCENT to "نسبة %",
                SyncTools.DurationMode.FIXED to "مدة ثابتة",
                SyncTools.DurationMode.RECALCULATE to "حسب القراءة"
            ).forEach { (m, lbl) ->
                PresetChip(lbl, mode == m) { mode = m }
            }
        }
        Spacer(Modifier.height(10.dp))

        when (mode) {
            SyncTools.DurationMode.SECONDS -> {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        secondsText,
                        { secondsText = it },
                        label = { Text("إضافة أو إنقاص (ثانية)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = fieldStyle()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("-0.500" to "−0.5 ث", "-0.200" to "−0.2 ث", "0.200" to "+0.2 ث", "0.500" to "+0.5 ث", "1.000" to "+1 ث").forEach { (v, lbl) ->
                        PresetChip(lbl, secondsText == v) { secondsText = v }
                    }
                }
                Hint("لا تتجاوز نهاية أي سطر بداية السطر التالي (يُترك فاصل أمان 24 م.ث).")
            }

            SyncTools.DurationMode.PERCENT -> {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        percentText,
                        { percentText = it },
                        label = { Text("النسبة المئوية للمدة") },
                        suffix = { Text("%") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = fieldStyle()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("80" to "80%", "90" to "90%", "110" to "110%", "125" to "125%").forEach { (v, lbl) ->
                        PresetChip(lbl, percentText == v) { percentText = v }
                    }
                }
            }

            SyncTools.DurationMode.FIXED -> {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        fixedText,
                        { fixedText = it },
                        label = { Text("المدة الثابتة (ثانية)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = fieldStyle()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("1.500" to "1.5 ث", "2.000" to "2 ث", "2.500" to "2.5 ث", "3.000" to "3 ث").forEach { (v, lbl) ->
                        PresetChip(lbl, fixedText == v) { fixedText = v }
                    }
                }
            }

            SyncTools.DurationMode.RECALCULATE -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        optCpsText,
                        { optCpsText = it },
                        label = { Text("المثالي (حرف/ث)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        textStyle = fieldStyle()
                    )
                    OutlinedTextField(
                        maxCpsText,
                        { maxCpsText = it },
                        label = { Text("الأقصى (حرف/ث)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                        textStyle = fieldStyle()
                    )
                }
                Spacer(Modifier.height(6.dp))
                SwitchRow("تمديد فقط", "يطيل الأسطر السريعة دون تقصير الأسطر الطويلة", extendOnly) { extendOnly = it }
            }
        }

        Spacer(Modifier.height(10.dp))
        LiveTimingPreview(ed, entries, preview, targetIdx, showDuration = true)
        Spacer(Modifier.height(10.dp))
        LiquidButton(
            onClick = {
                val desc = when (mode) {
                    SyncTools.DurationMode.SECONDS -> "عُدّلت مدة ${Words.ofLines(changedCount)} بمقدار \u2066${signedSeconds(deltaMs ?: 0L)}\u2069 ث"
                    SyncTools.DurationMode.PERCENT -> "عُدّلت مدة ${Words.ofLines(changedCount)} بنسبة \u2066${percentText}%\u2069"
                    SyncTools.DurationMode.FIXED -> "ضُبطت مدة ${Words.ofLines(changedCount)} إلى \u2066${fixedText}\u2069 ث"
                    SyncTools.DurationMode.RECALCULATE -> "أُعيد حساب مدة ${Words.ofLines(changedCount)} حسب سرعة القراءة"
                }
                onApply(preview, desc)
            },
            enabled = changedCount > 0 && entries.isNotEmpty(),
            material = GlassMaterial.Tinted,
            modifier = Modifier.fillMaxWidth()
        ) {
            Label(if (changedCount > 0) "تطبيق على ${Words.ofLines(changedCount)}" else "لا تغيير لتطبيقه")
        }
    }
}

// ============================================================================ Shared micro-controls

@Composable
private fun PresetChip(label: String, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Label(
        label,
        fontSize = 12.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        color = if (active) scheme.onPrimary else scheme.onSurface,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) scheme.primary else scheme.surfaceContainerHighest.copy(alpha = 0.78f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun StepCircle(symbol: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(scheme.primary.copy(alpha = 0.13f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scheme.primary)
    }
}
