package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import com.abdulrahman.hardsubocr.ui.theme.ink
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Faithful Android/Compose port of Subtitle Edit v5.5.0-rc6's Point Sync suite:
 * - `PointSyncWindow` + `PointSyncViewModel` + `SetSyncPointWindow` (works with OR without video:
 *   direct HH:MM:SS,mmm timecode editing & steppers, optional live video scrubbing & Play-and-Back,
 *   synced-line `#` marking, duplicate start-time replacement, chronological point list, per-segment
 *   speed factor preview, and non-monotonic validation).
 * - `PointSyncViaOtherWindow` (sync against a reference subtitle file with gap-after silence markers
 *   and side-by-side / split-pane pairing, zero video needed).
 */
@Composable
fun PointSyncPage(
    vm: MainViewModel,
    slot: PlayerSlot?,
    initialViaOther: Boolean = false,
    handleBack: Boolean = true,
    onClose: () -> Unit,
    /** The points have been applied to the lines. */
    onDone: () -> Unit = onClose
) {
    val ed = vm.editor
    val chrome = LocalChrome.current
    val compactLand = chrome.wide && chrome.short
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (handleBack) TabBackHandler(onBack = onClose)
    androidx.compose.runtime.DisposableEffect(slot) {
        onDispose { slot?.player?.pause() }
    }

    // 0 = Point Sync (manual timecode + optional video), 1 = Point Sync via Other Subtitle
    var mode by rememberSaveable { mutableIntStateOf(if (initialViaOther) 1 else 0) }
    var search by rememberSaveable { mutableStateOf("") }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    // Reference subtitle state for Point Sync via Other Subtitle
    var otherName by remember { mutableStateOf<String?>(null) }
    var otherLines by remember { mutableStateOf<List<SubEntry>>(emptyList()) }
    var otherSearch by rememberSaveable { mutableStateOf("") }
    var selectedLeft by remember { mutableIntStateOf((ed.selected ?: 0).coerceIn(0, (ed.cues.size - 1).coerceAtLeast(0))) }
    var selectedRight by remember { mutableIntStateOf(0) }
    var viaOtherPane by rememberSaveable { mutableIntStateOf(0) } // portrait toggle: 0 = mine, 1 = reference

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.linkVideo(uri)
    }
    val pickOtherSub = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val display = Saf.displayName(context, uri)
                    val bytes = Saf.readBytes(context, uri)
                    val enc = SeEncoding.detect(bytes)
                    display to SubFormats.load(SeEncoding.read(bytes, enc), display).entries
                }
            }
            loaded.onFailure { vm.message = "تعذر فتح الترجمة المرجعية: ${it.message}" }
            loaded.onSuccess { (name, entries) ->
                if (entries.isEmpty()) {
                    vm.message = "الملف المرجعي لا يحتوي أسطر ترجمة"
                } else {
                    otherName = name
                    otherLines = entries
                    selectedRight = 0
                }
            }
        }
    }

    val entries = ed.cues.map { it.e }
    val points = ed.syncPointsNow()
    val pointByIndex = remember(points) { points.associateBy { it.index } }
    val segments = remember(entries, points) { SyncTools.pointSyncSegments(entries, points) }
    val validPoints = remember(entries, points) { SyncTools.isPointSyncValid(entries, points) }
    val hasInvalidSegment = points.size >= 2 && !validPoints

    fun applyPoints() {
        if (!validPoints) return
        val synced = SyncTools.pointSync(entries, points)
        ed.retimeAll(synced)
        val before = SyncTools.beforeZero(synced)
        val count = points.size
        ed.syncPoints.clear()
        vm.message = (if (count == 1) "نُقلت كل الأسطر بنقطة واحدة" else "زُومنت الأسطر بـ ${Words.ofPoints(count)}") +
            if (before > 0) " — ${Words.lines(before)} قبل أول الفيديو" else ""
        onDone()
    }

    Headed(
        Modifier.fillMaxSize().padding(start = chrome.start),
        head = {
            Column(Modifier.fillMaxWidth()) {
                // Top header bar
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = chrome.top + (if (compactLand) 2.dp else 4.dp), start = 8.dp, end = 12.dp, bottom = if (compactLand) 2.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                    Column(Modifier.weight(1f)) {
                        Label("مزامنة بالنقاط", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Hint(
                            Words.lines(ed.cues.size) + if (points.isNotEmpty()) " • " + Words.count(points.size, "نقطة", "نقطتان", "نقاط", "نقطة", "نقطة") else " • اضغط أي سطر لتعيين نقطة",
                            maxLines = 1
                        )
                    }
                    if (points.isNotEmpty()) {
                        LiquidButton(
                            onClick = { applyPoints() },
                            enabled = validPoints,
                            material = GlassMaterial.Tinted,
                            minHeight = 38.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Label("تطبيق (${points.size})", fontSize = 13.sp)
                        }
                    }
                }

                // Mode selector (Point Sync vs Point Sync via Other Subtitle)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = if (compactLand) 2.dp else 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Segmented(
                        listOf(0 to "مزامنة بالنقاط", 1 to "عبر ترجمة أخرى"),
                        mode,
                        modifier = Modifier.widthIn(max = 520.dp)
                    ) { mode = it }
                }
            }
        }
    ) { room ->
        if (mode == 0) {
            PointSyncMainBody(
                room = room,
                vm = vm,
                entries = entries,
                points = points,
                pointByIndex = pointByIndex,
                segments = segments,
                validPoints = validPoints,
                hasInvalidSegment = hasInvalidSegment,
                search = search,
                onSearch = { search = it },
                selectedIndex = selectedLeft,
                onSelectIndex = { selectedLeft = it },
                onEditPoint = { editingIndex = it },
                onApply = { applyPoints() },
                wide = chrome.wide
            )
        } else {
            PointSyncViaOtherBody(
                room = room,
                vm = vm,
                entries = entries,
                points = points,
                pointByIndex = pointByIndex,
                segments = segments,
                validPoints = validPoints,
                hasInvalidSegment = hasInvalidSegment,
                otherName = otherName,
                otherLines = otherLines,
                leftSearch = search,
                onLeftSearch = { search = it },
                rightSearch = otherSearch,
                onRightSearch = { otherSearch = it },
                selectedLeft = selectedLeft,
                onSelectLeft = { selectedLeft = it },
                selectedRight = selectedRight,
                onSelectRight = { selectedRight = it },
                portraitPane = viaOtherPane,
                onPortraitPane = { viaOtherPane = it },
                onPickOther = { pickOtherSub.launch(SUBTITLE_TYPES) },
                onApply = { applyPoints() },
                wide = chrome.wide
            )
        }
    }

    editingIndex?.let { idx ->
        val cue = ed.cues.getOrNull(idx)
        if (cue != null) {
            val prevText = ed.cues.getOrNull(idx - 1)?.e?.text?.replace('\n', ' ')
            val nextText = ed.cues.getOrNull(idx + 1)?.e?.text?.replace('\n', ' ')
            val existingMs = pointByIndex[idx]?.videoMs
            SetSyncPointDialog(
                ed = ed,
                index = idx,
                entry = cue.e,
                prevText = prevText,
                nextText = nextText,
                initialTargetMs = existingMs ?: cue.e.startMs,
                hasExistingPoint = existingMs != null,
                slot = slot,
                onPickVideo = { pickVideo.launch(VIDEO_TYPES) },
                onDelete = {
                    ed.removeSyncPoint(cue.id)
                    editingIndex = null
                },
                onDismiss = { editingIndex = null },
                onSave = { targetMs ->
                    ed.setSyncPoint(idx, targetMs)
                    selectedLeft = idx
                    editingIndex = null
                }
            )
        }
    }
}

// ============================================================================ Mode 1: Point Sync

@Composable
private fun PointSyncMainBody(
    room: HeadRoom,
    vm: MainViewModel,
    entries: List<SubEntry>,
    points: List<SyncTools.SyncPoint>,
    pointByIndex: Map<Int, SyncTools.SyncPoint>,
    segments: List<SyncTools.PointSegment>,
    validPoints: Boolean,
    hasInvalidSegment: Boolean,
    search: String,
    onSearch: (String) -> Unit,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onEditPoint: (Int) -> Unit,
    onApply: () -> Unit,
    wide: Boolean
) {
    val ed = vm.editor
    val chrome = LocalChrome.current
    val listState = rememberLazyListState()
    val filtered = remember(entries, search) { filterCueIndices(entries, search, ed::time) }

    // Bring editor's currently selected line into view initially (SE issue #15062).
    LaunchedEffect(Unit) {
        val pos = filtered.indexOf(selectedIndex)
        if (pos > 0) listState.scrollToItem((pos - 1).coerceAtLeast(0))
    }

    // beside the panel the lines go on under the page's head; under the panel they have a room of their own
    val linesPane: @Composable (Modifier, HeadRoom?) -> Unit = { mod, over ->
        val find: @Composable () -> Unit = {
            PointSearchBar(
                query = search,
                onQuery = onSearch,
                placeholder = "ابحث بنص أو رقم سطر (مثلاً 45)…",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        val lines: @Composable (Modifier, PaddingValues) -> Unit = { listMod, padding ->
            LazyColumn(state = listState, modifier = listMod, contentPadding = padding) {
                items(filtered, key = { ed.cues[it].id }) { idx ->
                    val entry = entries[idx]
                    val sp = pointByIndex[idx]
                    val gapAfter = gapAfterMs(entries, idx)
                    PointSubtitleRow(
                        ed = ed,
                        index = idx,
                        entry = entry,
                        syncedToMs = sp?.videoMs,
                        selected = idx == selectedIndex,
                        gapAfterMs = gapAfter,
                        rtl = ed.rtlMode,
                        onClick = {
                            onSelectIndex(idx)
                            onEditPoint(idx)
                        }
                    )
                }
                if (filtered.isEmpty()) {
                    item(key = "empty") { CenterNote("لا توجد أسطر مطابقة.") }
                }
            }
        }
        if (over != null) Headed(mod, over, head = find) { r ->
            lines(Modifier.fillMaxSize().underHead(r) { listState.gone() }, remember(r, chrome) { r.over(start = 12.dp, end = 12.dp, top = 4.dp, bottom = chrome.bottom) })
        } else Column(mod) {
            find()
            lines(Modifier.weight(1f).fillMaxWidth().underHead(listState), PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = chrome.bottom))
        }
    }

    val pointsPanel: @Composable (Modifier) -> Unit = { mod ->
        SyncPointsSummaryCard(
            vm = vm,
            entries = entries,
            points = points,
            segments = segments,
            validPoints = validPoints,
            hasInvalidSegment = hasInvalidSegment,
            selectedIndex = selectedIndex,
            onSetSelected = { if (selectedIndex in entries.indices) onEditPoint(selectedIndex) },
            onEditPoint = onEditPoint,
            onApply = onApply,
            wide = wide,
            modifier = mod
        )
    }

    if (wide) {
        Row(Modifier.fillMaxSize().padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            linesPane(Modifier.weight(0.58f).fillMaxHeight(), room)
            val panel = rememberScrollState()
            Column(
                Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .underHead(room) { panel.gone() }
                    .verticalScroll(panel)
                    .padding(remember(room, chrome) { room.over(top = 4.dp, bottom = chrome.bottom) })
            ) {
                pointsPanel(Modifier.fillMaxWidth())
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(remember(room) { room.over() })) {
            pointsPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            linesPane(Modifier.weight(1f).fillMaxWidth(), null)
        }
    }
}

// ============================================================================ Mode 2: Point Sync via Other Subtitle

@Composable
private fun PointSyncViaOtherBody(
    room: HeadRoom,
    vm: MainViewModel,
    entries: List<SubEntry>,
    points: List<SyncTools.SyncPoint>,
    pointByIndex: Map<Int, SyncTools.SyncPoint>,
    segments: List<SyncTools.PointSegment>,
    validPoints: Boolean,
    hasInvalidSegment: Boolean,
    otherName: String?,
    otherLines: List<SubEntry>,
    leftSearch: String,
    onLeftSearch: (String) -> Unit,
    rightSearch: String,
    onRightSearch: (String) -> Unit,
    selectedLeft: Int,
    onSelectLeft: (Int) -> Unit,
    selectedRight: Int,
    onSelectRight: (Int) -> Unit,
    portraitPane: Int,
    onPortraitPane: (Int) -> Unit,
    onPickOther: () -> Unit,
    onApply: () -> Unit,
    wide: Boolean
) {
    val ed = vm.editor
    val chrome = LocalChrome.current
    val scheme = MaterialTheme.colorScheme

    if (otherLines.isEmpty()) {
        val page = rememberScrollState()
        Box(
            Modifier
                .fillMaxSize()
                .underHead(room) { page.gone() }
                .verticalScroll(page)
                .padding(remember(room, chrome, wide) { room.over(start = 16.dp, end = 16.dp, top = if (wide) 8.dp else 16.dp, bottom = chrome.bottom) }),
            contentAlignment = Alignment.TopCenter
        ) {
            if (wide) {
                Row(
                    Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(26.dp), tint = scheme.primary)
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            swashTitle("مزامنة عبر ترجمة أخرى"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Hint("اختر ملف ترجمة مضبوط التوقيت (مثلاً الترجمة الإنجليزية الأصلية لنفس الحلقة)، ثم اربط سطرًا من ترجمتك بما يقابله عند البداية والنهاية دون الحاجة لفيديو.")
                    }
                    LiquidButton(
                        onClick = onPickOther,
                        material = GlassMaterial.Tinted,
                        minHeight = 48.dp,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(18.dp))
                        Label("اختيار ملف ترجمة مرجعي")
                    }
                }
            } else {
                Column(
                    Modifier
                        .widthIn(max = COLUMN_MAX)
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(24.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(28.dp), tint = scheme.primary)
                    }
                    Text(swashTitle("مزامنة عبر ترجمة أخرى"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Hint("اختر ملف ترجمة مضبوط التوقيت (مثلاً الترجمة الإنجليزية الأصلية لنفس الحلقة). ثم اربط سطرًا من ترجمتك بما يقابله في الترجمة المرجعية عند البداية والنهاية دون الحاجة لفيديو.")
                    LiquidButton(
                        onClick = onPickOther,
                        material = GlassMaterial.Tinted,
                        minHeight = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(18.dp))
                        Label("اختيار ملف ترجمة مرجعي")
                    }
                }
            }
        }
        return
    }

    val leftFiltered = remember(entries, leftSearch) { filterCueIndices(entries, leftSearch, ed::time) }
    val rightFiltered = remember(otherLines, rightSearch) { filterCueIndices(otherLines, rightSearch, ed::time) }
    val leftEntry = entries.getOrNull(selectedLeft)
    val rightEntry = otherLines.getOrNull(selectedRight)
    val compactLand = wide && chrome.short

    val pairBar: @Composable () -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (compactLand) 2.dp else 4.dp)
                .glassCard(RoundedCornerShape(if (compactLand) 18.dp else 20.dp))
                .padding(horizontal = 12.dp, vertical = if (compactLand) 6.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactLand) 4.dp else 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "المرجع: \u2068${otherName ?: ""}\u2069 (${Words.lines(otherLines.size)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                LiquidButton(
                    onClick = onPickOther,
                    material = GlassMaterial.Clear,
                    minHeight = 32.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Label("تغيير", fontSize = 12.sp) }
            }
            if (leftEntry != null && rightEntry != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "سطر #${selectedLeft + 1} ← مرجع #${selectedRight + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary
                        )
                        Text(
                            "⁦${ed.time(leftEntry.startMs)} → ${ed.time(rightEntry.startMs)}⁩",
                            fontSize = 11.5.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    LiquidButton(
                        onClick = {
                            ed.setSyncPoint(selectedLeft, rightEntry.startMs)
                            vm.message = "رُبط السطر ${selectedLeft + 1} بالسطر المرجعي ${selectedRight + 1}"
                        },
                        material = GlassMaterial.Tinted,
                        minHeight = 38.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) { Label("تعيين نقطة", fontSize = 13.sp) }
                }
            }
            if (points.isNotEmpty()) {
                SyncPointsChipsRow(
                    vm = vm,
                    entries = entries,
                    points = points,
                    segments = segments,
                    hasInvalidSegment = hasInvalidSegment,
                    validPoints = validPoints,
                    onApply = onApply
                )
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(remember(room) { room.over() })) {
        pairBar()
        if (wide) {
            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text("ترجمتك (${entries.size})", style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                    PointSearchBar(leftSearch, onLeftSearch, "بحث في ترجمتك…")
                    val list = rememberLazyListState()
                    LazyColumn(Modifier.weight(1f).underHead(list), list, contentPadding = PaddingValues(top = 4.dp, bottom = chrome.bottom)) {
                        items(leftFiltered, key = { ed.cues[it].id }) { idx ->
                            PointSubtitleRow(
                                ed = ed,
                                index = idx,
                                entry = entries[idx],
                                syncedToMs = pointByIndex[idx]?.videoMs,
                                selected = idx == selectedLeft,
                                gapAfterMs = gapAfterMs(entries, idx),
                                rtl = ed.rtlMode,
                                onClick = { onSelectLeft(idx) }
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text("الترجمة المرجعية (${otherLines.size})", style = MaterialTheme.typography.labelLarge, color = scheme.tertiary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                    PointSearchBar(rightSearch, onRightSearch, "بحث في المرجع…")
                    val list = rememberLazyListState()
                    LazyColumn(Modifier.weight(1f).underHead(list), list, contentPadding = PaddingValues(top = 4.dp, bottom = chrome.bottom)) {
                        items(rightFiltered, key = { "ref_$it" }) { idx ->
                            PointSubtitleRow(
                                ed = ed,
                                index = idx,
                                entry = otherLines[idx],
                                syncedToMs = null,
                                selected = idx == selectedRight,
                                gapAfterMs = gapAfterMs(otherLines, idx),
                                rtl = false,
                                onClick = { onSelectRight(idx) }
                            )
                        }
                    }
                }
            }
        } else {
            // Portrait phone: quick switch between Your Subtitle & Reference Subtitle while keeping the pairing bar pinned.
            Segmented(
                listOf(0 to "ترجمتك (#${selectedLeft + 1})", 1 to "المرجع (#${selectedRight + 1})"),
                portraitPane,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            ) { onPortraitPane(it) }
            if (portraitPane == 0) {
                PointSearchBar(leftSearch, onLeftSearch, "بحث في ترجمتك…", Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
                val list = rememberLazyListState()
                LazyColumn(Modifier.weight(1f).fillMaxWidth().underHead(list), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = chrome.bottom)) {
                    items(leftFiltered, key = { ed.cues[it].id }) { idx ->
                        PointSubtitleRow(
                            ed = ed,
                            index = idx,
                            entry = entries[idx],
                            syncedToMs = pointByIndex[idx]?.videoMs,
                            selected = idx == selectedLeft,
                            gapAfterMs = gapAfterMs(entries, idx),
                            rtl = ed.rtlMode,
                            onClick = { onSelectLeft(idx); onPortraitPane(1) }
                        )
                    }
                }
            } else {
                PointSearchBar(rightSearch, onRightSearch, "بحث في الترجمة المرجعية…", Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
                val list = rememberLazyListState()
                LazyColumn(Modifier.weight(1f).fillMaxWidth().underHead(list), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = chrome.bottom)) {
                    items(rightFiltered, key = { "ref_$it" }) { idx ->
                        PointSubtitleRow(
                            ed = ed,
                            index = idx,
                            entry = otherLines[idx],
                            syncedToMs = null,
                            selected = idx == selectedRight,
                            gapAfterMs = gapAfterMs(otherLines, idx),
                            rtl = false,
                            onClick = { onSelectRight(idx) }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================ Set Sync Point Dialog (SE SetSyncPointWindow)

@Composable
private fun SetSyncPointDialog(
    ed: SubtitleEditor,
    index: Int,
    entry: SubEntry,
    prevText: String?,
    nextText: String?,
    initialTargetMs: Long,
    hasExistingPoint: Boolean,
    slot: PlayerSlot?,
    onPickVideo: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val player = slot?.player
    val scope = rememberCoroutineScope()
    var targetMs by remember(index, initialTargetMs) { mutableLongStateOf(initialTargetMs.coerceAtLeast(0L)) }
    var text by remember(index, initialTargetMs) { mutableStateOf(ed.time(initialTargetMs.coerceAtLeast(0L))) }
    var parseError by remember { mutableStateOf(false) }

    fun setMs(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        targetMs = clamped
        text = ed.time(clamped)
        parseError = false
    }

    val deltaMs = targetMs - entry.startMs
    val deltaLabel = (if (deltaMs < 0) "−" else "+") + String.format(Locale.ROOT, "%.3f", abs(deltaMs) / 1000.0) + " ث"

    val actions = buildList {
        if (hasExistingPoint) add(LiquidDialogAction("حذف النقطة", DialogActionStyle.Destructive, onClick = onDelete))
        add(LiquidDialogAction("إلغاء", DialogActionStyle.Quiet, onClick = onDismiss))
        add(LiquidDialogAction("حفظ النقطة", DialogActionStyle.Solid, enabled = !parseError) { onSave(targetMs) })
    }

    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("تعيين نقطة مزامنة — سطر #${index + 1}"),
        actions = actions,
        stackActions = actions.size > 2
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Selected line context card (with original time + neighbour lines)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (!prevText.isNullOrBlank()) {
                    Text(
                        prevText,
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "⁦${ed.time(entry.startMs)} → ${ed.time(entry.endMs)}⁩",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "⁦Δ $deltaLabel⁩",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (deltaMs == 0L) scheme.onSurfaceVariant else Good.ink
                    )
                }
                Text(
                    entry.text.replace('\n', ' ').ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!nextText.isNullOrBlank()) {
                    Text(
                        nextText,
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Direct timecode input (SE issue #13341: timecode box is the authoritative result, works with or without video)
            Text("الوقت الجديد لبداية السطر (HH:MM:SS,mmm)", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v ->
                        text = v
                        val parsed = SyncTools.parseTimecode(v)
                        if (parsed != null) {
                            targetMs = parsed
                            parseError = false
                        } else {
                            parseError = true
                        }
                    },
                    isError = parseError,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (parseError) {
                Text("صيغة غير صالحة — مثال: 00:01:23,450 أو 83.45", fontSize = 11.5.sp, color = scheme.error)
            }

            // Precision steppers (LTR: minus left, plus right)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(-1000L to "−1ث", -500L to "−0.5", -100L to "−0.1", 100L to "+0.1", 500L to "+0.5", 1000L to "+1ث").forEach { (d, lbl) ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
                                .clickable {
                                    setMs(targetMs + d)
                                    if (player != null && player.loaded) player.seek(targetMs / 1000.0)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary, maxLines = 1)
                        }
                    }
                }
            }

            // Optional Video Sync Bridge (exact SE SetSyncPointWindow: Use video position, Play & Back, Go to line, or Open video)
            if (player != null && player.loaded) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.primary.copy(alpha = 0.08f))
                        .border(0.8.dp, scheme.primary.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Movie, null, Modifier.size(16.dp), tint = scheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Label("موضع الفيديو:", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        VideoClock({ player.position }, scheme.primary, size = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(scheme.primary)
                                .clickable { setMs((player.position * 1000.0).toLong()) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Label("اعتماد الموضع", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = scheme.onPrimary)
                        }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniSyncChip("−1ث", Modifier.weight(1f)) {
                                val next = (player.position - 1.0).coerceAtLeast(0.0)
                                player.seek(next)
                                setMs((next * 1000.0).toLong())
                            }
                            MiniSyncChip(if (player.paused) "تشغيل" else "إيقاف", Modifier.weight(1f)) { player.togglePause() }
                            MiniSyncChip("معاينة 1ث", Modifier.weight(1.2f)) {
                                // SE PlayAndBack(1000ms): plays 1s from targetMs then returns to targetMs paused
                                val origin = targetMs / 1000.0
                                player.seek(origin)
                                player.playSpan(targetMs, targetMs + 1000L)
                                scope.launch {
                                    delay(1080)
                                    player.pause()
                                    player.seek(origin)
                                }
                            }
                            MiniSyncChip("+1ث", Modifier.weight(1f)) {
                                val next = player.position + 1.0
                                player.seek(next)
                                setMs((next * 1000.0).toLong())
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidButton(
                        onClick = onPickVideo,
                        material = GlassMaterial.Clear,
                        minHeight = 36.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.VideoLink, null, Modifier.size(16.dp))
                        Label("فتح فيديو (اختياري)", fontSize = 12.sp)
                    }
                    LiquidButton(
                        onClick = { setMs(entry.startMs) },
                        material = GlassMaterial.Clear,
                        minHeight = 36.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Label("الأصل", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniSyncChip(label: String, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, maxLines = 1)
    }
}

// ============================================================================ Shared Point Sync widgets

@Composable
private fun SyncPointsSummaryCard(
    vm: MainViewModel,
    entries: List<SubEntry>,
    points: List<SyncTools.SyncPoint>,
    segments: List<SyncTools.PointSegment>,
    validPoints: Boolean,
    hasInvalidSegment: Boolean,
    selectedIndex: Int,
    onSetSelected: () -> Unit,
    onEditPoint: (Int) -> Unit,
    onApply: () -> Unit,
    wide: Boolean,
    modifier: Modifier = Modifier
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .glassCard(RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "نقاط المزامنة (${points.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (points.isNotEmpty()) {
                Text(
                    "مسح الكل",
                    fontSize = 12.sp,
                    color = scheme.error,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { ed.syncPoints.clear() }.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (points.isEmpty()) {
            Hint("اضغط أي سطر في القائمة لتعيين وقت بدايته الصحيح (يدويًا أو من الفيديو). نقطة واحدة تزيح كل الأسطر، ونقطتان أو أكثر (مثلًا عند الأول والأخير) تضبطان التوقيت والسرعة بينهما بدقة.")
        } else {
            val showList = if (wide) points else points.take(4)
            showList.forEach { p ->
                val e = entries.getOrNull(p.index) ?: return@forEach
                val cueId = ed.cues.getOrNull(p.index)?.id
                val diff = p.videoMs - e.startMs
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                        .clickable { onEditPoint(p.index) }
                        .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "#${p.index + 1}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimary,
                        modifier = Modifier.background(scheme.primary, RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "⁦${ed.time(e.startMs)} → ${ed.time(p.videoMs)}⁩",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            "${e.text.replace('\n', ' ')}  (⁦${formatSignedSec(diff)}⁩ ث)",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (cueId != null) {
                        IconButton(onClick = { ed.removeSyncPoint(cueId) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Close, "حذف النقطة", Modifier.size(16.dp))
                        }
                    }
                }
            }
            if (!wide && points.size > 4) {
                Hint("و" + Words.count(points.size - 4, "نقطة أخرى", "نقطتان أخريان", "نقاط أخرى", "نقطة أخرى", "نقطة أخرى") + "…")
            }
            // Segment speed preview / validation
            if (hasInvalidSegment) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.error.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(15.dp), tint = scheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("الوقت الهدف لكل نقطة لاحقة يجب أن يكون أكبر من النقطة السابقة.", fontSize = 11.5.sp, color = scheme.error)
                }
            } else if (segments.isNotEmpty()) {
                val summary = segments.joinToString(" • ") { seg ->
                    val info = SyncTools.adjustInfo(seg.factor, seg.adjustSeconds).ifEmpty { "×1.000" }
                    "#${seg.fromIndex + 1}–#${seg.toIndex + 1}: ⁦$info⁩"
                }
                Text(summary, fontSize = 11.5.sp, color = scheme.primary, fontWeight = FontWeight.Medium)
            }
        }
        if (wide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidButton(
                    onClick = onSetSelected,
                    enabled = selectedIndex in entries.indices,
                    material = GlassMaterial.Clear,
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                ) { Label("تعيين نقطة #${selectedIndex + 1}", fontSize = 12.5.sp) }
                LiquidButton(
                    onClick = onApply,
                    enabled = validPoints,
                    material = GlassMaterial.Tinted,
                    minHeight = 40.dp,
                    modifier = Modifier.weight(1f)
                ) { Label("تطبيق المزامنة", fontSize = 12.5.sp) }
            }
        }
    }
}

@Composable
private fun SyncPointsChipsRow(
    vm: MainViewModel,
    entries: List<SubEntry>,
    points: List<SyncTools.SyncPoint>,
    segments: List<SyncTools.PointSegment>,
    hasInvalidSegment: Boolean,
    validPoints: Boolean,
    onApply: () -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hasInvalidSegment) {
            Text("تنبيه: يجب أن تكون أوقات النقاط المرجعية متزايدة بالترتيب.", fontSize = 11.5.sp, color = scheme.error)
        } else if (segments.isNotEmpty()) {
            val info = segments.joinToString(" • ") { seg -> "#${seg.fromIndex + 1}–#${seg.toIndex + 1}: ⁦${SyncTools.adjustInfo(seg.factor, seg.adjustSeconds)}⁩" }
            Text(info, fontSize = 11.sp, color = scheme.primary)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                points.joinToString("، ") { "#${it.index + 1}" },
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                "مسح",
                fontSize = 12.sp,
                color = scheme.error,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { ed.syncPoints.clear() }.padding(horizontal = 6.dp, vertical = 3.dp)
            )
            LiquidButton(
                onClick = onApply,
                enabled = validPoints,
                material = GlassMaterial.Tinted,
                minHeight = 32.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) { Label("مزامنة (${points.size})", fontSize = 12.sp) }
        }
    }
}

@Composable
private fun PointSubtitleRow(
    ed: SubtitleEditor,
    index: Int,
    entry: SubEntry,
    syncedToMs: Long?,
    selected: Boolean,
    gapAfterMs: Long?,
    rtl: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val synced = syncedToMs != null
    val bg = when {
        synced -> scheme.primaryContainer.copy(alpha = 0.42f)
        selected -> scheme.primary.copy(alpha = 0.14f)
        else -> scheme.surfaceContainer.copy(alpha = 0.65f)
    }
    val borderColor = when {
        synced -> scheme.primary.copy(alpha = 0.65f)
        selected -> scheme.primary.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // SE ISyncedLineMarker (#17053): synced lines carry a distinct filled `#` badge with check mark
            Row(
                Modifier
                    .background(if (synced) scheme.primary else scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (synced) {
                    Icon(AppIcons.Done, null, Modifier.size(12.dp), tint = scheme.onPrimary)
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    "${index + 1}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (synced) scheme.onPrimary else scheme.primary
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (syncedToMs != null) "⁦${ed.time(entry.startMs)} → ${ed.time(syncedToMs)}⁩"
                else "⁦${ed.time(entry.startMs)} → ${ed.time(entry.endMs)}⁩",
                style = MaterialTheme.typography.labelMedium,
                color = if (synced) scheme.primary else scheme.onSurfaceVariant,
                fontWeight = if (synced) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            // SE Gap-after silence indicator (#10175 / #15695) for long pauses >= 3s
            if (gapAfterMs != null && gapAfterMs >= 3_000L) {
                Text(
                    String.format(Locale.US, "فراغ %.1fث", gapAfterMs / 1000.0),
                    fontSize = 10.5.sp,
                    color = Amber.ink,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(Amber.copy(alpha = 0.14f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
        Text(
            CueTextEdit.toEditable(entry.text).replace('\n', ' ').ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = if (rtl) TextDirection.Content else TextDirection.Content
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PointSearchBar(query: String, onQuery: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(placeholder, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(18.dp)) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onQuery("") }, modifier = Modifier.size(28.dp)) { Icon(Icons.Filled.Close, "مسح", Modifier.size(16.dp)) } }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
        textStyle = fieldStyle()
    )
}

internal fun filterCueIndices(entries: List<SubEntry>, query: String, time: (Long) -> String = Timestamps::srt): List<Int> {
    val q = query.trim()
    if (q.isEmpty()) return entries.indices.toList()
    val num = q.removePrefix("#").toIntOrNull()
    return entries.indices.filter { i ->
        (num != null && i + 1 == num) ||
            entries[i].text.contains(q, ignoreCase = true) ||
            time(entries[i].startMs).contains(q)
    }
}

private fun gapAfterMs(entries: List<SubEntry>, index: Int): Long? {
    val cur = entries.getOrNull(index) ?: return null
    val next = entries.getOrNull(index + 1) ?: return null
    return (next.startMs - cur.endMs).takeIf { it > 0L }
}

private fun formatSignedSec(ms: Long): String =
    (if (ms < 0) "−" else "+") + String.format(Locale.ROOT, "%.3f", abs(ms) / 1000.0)
