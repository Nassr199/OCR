package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.ink
import kotlinx.coroutines.flow.collectLatest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import java.util.Locale

/**
 * 3.0.26: the editor tab. Nothing open: the last job's results to open, or an SRT file. A subtitle
 * open: its cues, each over the picture it was read from, so a reading is checked against what was on
 * the screen — not against the video. A phone lists them, the chosen one opening in place to edit;
 * a wide screen has the list and the chosen cue side by side. The start button saves.
 */
@Composable
fun EditorTab(vm: MainViewModel) {
    val ed = vm.editor
    val openSrt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.openFile(uri) { vm.syncOnOpen = false; vm.message = it } else vm.syncOnOpen = false
    }
    // 3.0.36: a video first, its subtitle after (or a new one made on it)
    val openVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.openVideoOnly(uri)
    }
    AnimatedContent(ed.open, transitionSpec = { Motion.fadeThrough() }, label = "editorOpen") { isOpen ->
        if (isOpen) EditorWorkspace(vm)
        else EditorStart(
            vm, onOpenFile = { vm.syncOnOpen = false; openSrt.launch(SUBTITLE_TYPES) }, onOpenVideo = { openVideo.launch(arrayOf("video/*")) },
            onSync = { vm.syncOnOpen = true; openSrt.launch(SUBTITLE_TYPES) }
        )
    }
}

/** What the subtitle pickers offer: any file (Android does not know .ass and .vtt by type everywhere). */
internal val SUBTITLE_TYPES = arrayOf("application/x-subrip", "text/vtt", "text/x-ssa", "text/plain", "application/octet-stream", "*/*")

// ============================================================================ nothing open

@Composable
private fun EditorStart(vm: MainViewModel, onOpenFile: () -> Unit, onOpenVideo: () -> Unit, onSync: () -> Unit) {
    val chrome = LocalChrome.current
    val results = vm.outputs().withIndex().filter { it.value.entries.isNotEmpty() }
    val open: LazyListScope.() -> Unit = {
            item(key = "header") { TabHeader("التحرير", "ترجماتك: نصها وتوقيتها ومزامنتها", modifier = Modifier.reveal(0), titleOver = true) }
            if (results.isNotEmpty()) item(key = "results") {
                SectionCard("من آخر استخراج", "🎞", cardPad.reveal(1)) {
                    results.forEachIndexed { k, (i, o) ->
                        if (k > 0) Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                                .clickable { vm.openInEditor(i) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(Words.apart(o.name), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Hint(
                                    "${Words.lines(o.entries.size)} • " + when {
                                        o.imagesDeleted -> "الصور محذوفة"
                                        o.images.isNotEmpty() -> if (o.imageCount > 0) Words.pictures(o.imageCount) else "مع صورها"
                                        else -> "بلا صور"
                                    },
                                    maxLines = 1
                                )
                            }
                            LiquidButton(
                                onClick = { vm.openInEditor(i) },
                                material = GlassMaterial.Clear,
                                minHeight = 38.dp,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                            ) { Text("فتح") }
                        }
                    }
                }
            }
            item(key = "file") {
                SectionCard("فتح ملف ترجمة", "📄", cardPad.reveal(2)) {
                    Hint("يدعم صيغ SubRip (\u2066.srt\u2069) وASSA (\u2066.ass\u2069) وWebVTT (\u2066.vtt\u2069). يمكنك بعد الفتح ربط الملف بفيديو أو بمجلد صور الترجمة.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenFile, material = GlassMaterial.Tinted, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.FileOpen, null, Modifier.size(20.dp)); Text("اختيار ملف ترجمة")
                    }
                }
            }
            item(key = "video") {
                SectionCard("البدء بفيديو", "🎬", cardPad.reveal(3)) {
                    Hint("افتح الفيديو أولًا، ثم افتح ترجمته من قائمة الأدوات ⋮، أو اكتب ترجمة جديدة مباشرة من موضع الفيديو.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onOpenVideo, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.VideoLink, null, Modifier.size(20.dp)); Text("اختيار فيديو")
                    }
                }
            }
    }
    val more: LazyListScope.() -> Unit = {
            // 3.0.54: a subtitle put in step with another file, with the film's own subtitle, or with its sound
            item(key = "sync") {
                SectionCard("مزامنة تلقائية", "", cardPad.reveal(4), icon = AppIcons.Sync) {
                    Hint("تضبط توقيت ملف ترجمة على مرجع متزامن: ملف ترجمة بأي لغة، أو الترجمة المضمّنة في الفيديو، أو صوت الفيديو نفسه.")
                    Spacer(Modifier.height(10.dp))
                    LiquidButton(onClick = onSync, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.Sync, null, Modifier.size(20.dp)); Text("اختيار ملف لمزامنته")
                    }
                }
            }
            item(key = "how") {
                SectionCard("كيف تراجع", "🔍", cardPad.reveal(5)) {
                    HowLine("1", "كل سطر فوق صورته: الصورة هي ما كان على الشاشة في وقته، فلا حاجة للفيديو.")
                    HowLine("2", "«للمراجعة» يجمع ما يستحق نظرة: بلا نص، بلا حروف عربية، قصير جدًا، متداخل، أو أكثر من سطرين.")
                    HowLine("3", "دمج وتقسيم وموازنة الأسطر وتعديل التوقيت والمدة بدقة، وكل خطوة قابلة للتراجع.")
                    HowLine("4", if (chrome.wide) "زر الحفظ في الشريط الجانبي يكتب الملف بصيغته الحالية؛ و«حفظ باسم» يصدّره بصيغة أخرى مع تحويل الوسوم تلقائيًا." else "زر الحفظ أسفل الشاشة يكتب الملف بصيغته الحالية؛ و«حفظ باسم» يصدّره بصيغة أخرى مع تحويل الوسوم تلقائيًا.")
                }
            }
    }
    if (chrome.twoPane) {
        // what to open on one side, what to do with it on the other
        Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
            val first = rememberLazyListState()
            val second = rememberLazyListState()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                LazyColumn(Modifier.fillMaxSize().underTop(chrome.top, SMALL_TOP) { first.gone() }, first, contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)) { open() }
                TabTitle("التحرير", chrome.top, first)
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight().underStatus(chrome.top) { second.gone() }, second, contentPadding = PaddingValues(top = chrome.top + 14.dp, bottom = chrome.bottom)) { more() }
        }
    } else Box(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        FoldsBar(list)
        Box(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().underTop(chrome.top, SMALL_TOP) { list.gone() },
                state = list,
                contentPadding = PaddingValues(top = chrome.top + 8.dp, bottom = chrome.bottom)
            ) { open(); more() }
            TabTitle("التحرير", chrome.top, list)
        }
    }
}

@Composable
private fun HowLine(n: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(n, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

// ============================================================================ a subtitle open

@Composable
private fun EditorWorkspace(vm: MainViewModel) {
    val ed = vm.editor
    val chrome = LocalChrome.current
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(0) }  // 0 all, 1 to review
    var searching by rememberSaveable { mutableStateOf(false) }
    var stepMs by rememberSaveable { mutableLongStateOf(100L) }
    var keepDuration by rememberSaveable { mutableStateOf(false) }
    var toolsMenu by remember { mutableStateOf(false) }
    var returnToTools by remember { mutableStateOf(false) }
    var pointSyncFromSync by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var rtlSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // «save as» asks the format first; opening another subtitle asks about unsaved changes first
    var saveAsDialog by remember { mutableStateOf(false) }
    var confirmOther by remember { mutableStateOf(false) }
    // 1 = Multiple Replace, 2 = Sync, 3 = Encoding, 4 = Point Sync, 5 = Point Sync via Other Subtitle
    var page by rememberSaveable { mutableStateOf(0) }
    var syncTab by rememberSaveable { mutableStateOf(SyncTab.AUTO) }
    // 3.0.54: opened from the start page to be put in step at once
    LaunchedEffect(vm.syncOnOpen, ed.document) { if (vm.syncOnOpen && ed.cues.isNotEmpty()) { vm.syncOnOpen = false; syncTab = SyncTab.AUTO; page = 2 } }

    fun closeSubpage() {
        if ((page == 4 || page == 5) && pointSyncFromSync) {
            pointSyncFromSync = false
            page = 2
            return
        }
        page = 0
        if (returnToTools) {
            returnToTools = false
            toolsMenu = true
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) ed.linkImages(com.abdulrahman.hardsubocr.data.Saf.folderFromTree(context, uri))
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.linkVideo(uri)
    }
    // another subtitle file (the video, if any, stays)
    val openOther = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ed.openFile(uri) { vm.message = it }
    }
    // «save as» in each format, under its own type (Android names the file by it)
    val onSavedAs: (android.net.Uri?) -> Unit = { uri -> if (uri != null) ed.saveAs(uri, onSaved = { u, e -> vm.editorSaved(u, e) }, onError = { vm.message = it }) }
    val saveAsSrt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SubFormat.SUBRIP.mime), onSavedAs)
    val saveAsAss = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SubFormat.ASSA.mime), onSavedAs)
    val saveAsVtt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SubFormat.WEBVTT.mime), onSavedAs)
    val saveAsIn: (SubFormat) -> Unit = { f ->
        ed.convertTo(f)
        when (f) {
            SubFormat.SUBRIP -> saveAsSrt.launch(ed.name + f.ext)
            SubFormat.ASSA -> saveAsAss.launch(ed.name + f.ext)
            SubFormat.WEBVTT -> saveAsVtt.launch(ed.name + f.ext)
        }
    }
    val save = { if (!vm.saveEditor()) saveAsIn(ed.format) }

    val review by remember { derivedStateOf { ed.cues.indices.filter { ed.flags(it).isNotEmpty() } } }
    val shown by remember { derivedStateOf { if (filter == 1) review else ed.cues.indices.toList() } }

    // 3.0.54: the tools by group, once: in the ⋮ and, on a tablet, under the open line
    // [sheet]: chosen in the ⋮, which opens again when the tool's page is left
    val goSync: (Int, Int, Boolean) -> Unit = { to, tab, sheet -> returnToTools = sheet; pointSyncFromSync = false; syncTab = tab; page = to }
    val toolsOf: (Boolean) -> List<EditorToolGroup> = { sheet ->
        val hasLines = ed.cues.isNotEmpty()
        val hasSubtitle = ed.uri != null || hasLines
        val hasVideo = ed.video != null
        val hasPics = ed.imagesFolder != null || ed.pics.isNotEmpty()
        val points = ed.syncPoints.size
        listOf(
            EditorToolGroup("الملف", listOf(
                EditorTool(AppIcons.FileOpen, if (hasSubtitle) "فتح ترجمة أخرى" else "فتح ترجمة", primary = !hasSubtitle) { if (ed.dirty) confirmOther = true else openOther.launch(SUBTITLE_TYPES) },
                EditorTool(AppIcons.Save, if (ed.uri == null) "حفظ في ملف" else "حفظ باسم", enabled = hasLines, primary = hasLines && ed.uri == null && ed.dirty) { returnToTools = sheet; saveAsDialog = true },
                EditorTool(AppIcons.Encoding, "الترميز", value = if (ed.saveEnc.isUtf8) "UTF-8" else "${ed.saveEnc.codePage}") { returnToTools = sheet; page = 3 },
                EditorTool(Icons.Filled.Share, "مشاركة الملف", enabled = hasLines) {
                    if (ed.dirty || ed.uri == null) save()
                    ed.uri?.let { shareSrt(context, it) }
                }
            )),
            EditorToolGroup("الفيديو والمزامنة", listOfNotNull(
                EditorTool(AppIcons.Sync, "مزامنة تلقائية", enabled = hasLines) { goSync(2, SyncTab.AUTO, sheet) },
                EditorTool(AppIcons.Clock, "ضبط التوقيت", enabled = hasLines) { goSync(2, SyncTab.SHIFT, sheet) },
                EditorTool(AppIcons.SetStart, "مزامنة بالنقاط", enabled = hasLines, value = if (points > 0) Words.count(points, "نقطة", "نقطتان", "نقاط", "نقطة", "نقطة") else null) { goSync(4, syncTab, sheet) },
                EditorTool(AppIcons.VideoLink, if (hasVideo) "تغيير الفيديو" else "فتح فيديو", primary = hasLines && !hasVideo && !hasPics) { pickVideo.launch(arrayOf("video/*")) },
                if (hasVideo) EditorTool(AppIcons.FullscreenExit, "إغلاق الفيديو") { ed.unlinkVideo() } else null,
                EditorTool(AppIcons.Image, if (hasPics) "تغيير مجلد الصور" else "ربط مجلد الصور") { pickImages.launch(null) },
                if (hasPics) EditorTool(Icons.Filled.Close, "إغلاق مجلد الصور") { ed.unlinkImages(); vm.message = "أُغلق مجلد الصور" } else null
            )),
            EditorToolGroup("التحرير", listOf(
                EditorTool(Icons.Filled.Search, "بحث واستبدال", enabled = hasLines) { if (!searching) searching = true },
                EditorTool(AppIcons.FindReplace, "استبدال متعدد", enabled = hasLines) { returnToTools = sheet; page = 1 },
                EditorTool(AppIcons.Direction, "اتجاه النص", enabled = hasLines) { returnToTools = sheet; rtlSheet = true },
                EditorTool(AppIcons.SelectLines, "تحديد أسطر", enabled = hasLines) { ed.startMarking(ed.selected ?: -1) },
                EditorTool(AppIcons.SelectAll, "تحديد الكل", enabled = hasLines) { ed.markAll() }
            ))
        )
    }
    val bar: @Composable () -> Unit = {
        EditorBar(
            vm, review = review.size, filter = filter, onFilter = { filter = it },
            searching = searching,
            toolsOpen = toolsMenu,
            onToolsOpenChange = { toolsMenu = it },
            onSearch = { searching = !searching; if (!searching) ed.findHit = null },
            onClose = { if (ed.dirty) confirmClose = true else ed.close() },
            tools = toolsOf(true),
            onDeleteMarked = { confirmDelete = true }
        )
    }

    // 3.0.29/41: the video's player lives across subpages (Sync, Point Sync, Replace, Encoding) so mpv
    // never tears down or changes surface while switching tools, and Point Sync can read/seek it live.
    val slot = rememberPlayer(ed.video)
    // 3.0.31: kept while another tab is shown: its video waits, paused (stays active across Point Sync preview)
    PauseWhenHidden(slot)
    val look = remember { SubtitleLook(vm.s) }
    val ui = remember { EditorPlayerUi() }
    val hand = if (slot != null) rememberEditorHand(vm, slot) else null
    if (slot != null && hand != null) EditorHandEffects(vm, slot, hand)
    val full = page == 0 && slot != null && ed.fullscreen
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    // 3.0.56: the grip at the list's side, and what it says of the line it is at
    val rail = remember { RailHold() }
    val railSays: (Int) -> Pair<String, String>? = { at ->
        shown.getOrNull(at)?.let { i -> ed.cues.getOrNull(i)?.let { "السطر ${i + 1}" to videoClock(it.e.startMs / 1000.0).substringBefore('.') } }
    }
    // the line on the video is brought into view as it plays or as the seek bar moves (not while a finger scrolls the list,
    // nor for a while after: 3.0.56, whoever looks for a line while the film plays was taken back at the next one spoken)
    LaunchedEffect(hand) {
        var auto = false
        snapshotFlow { ed.playing }
            .collectLatest { now ->
                if (now == null || ed.marking || !rail.lets) return@collectLatest
                if (listState.isScrollInProgress && !auto) return@collectLatest
                val pos = shown.indexOf(now)
                if (pos < 0) return@collectLatest
                // a finger is taking the film somewhere: the list comes to where it halts, not to every line on the way
                if (hand?.held == true) kotlinx.coroutines.delay(90)
                val visible = listState.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull()?.index ?: 0
                val last = visible.lastOrNull()?.index ?: 0
                // one line before it stays in view, for its context
                if (pos <= first || pos >= last - 1) {
                    auto = true
                    val to = (pos - 1).coerceAtLeast(0)
                    // a place far from here is gone to at once (on its way there, line by line, it never came to a film being dragged)
                    try { if (kotlin.math.abs(pos - first) > 30) listState.scrollToItem(to) else listState.animateScrollToItem(to) } finally { auto = false }
                }
            }
    }
    // the chosen cue comes to the top of the list when it opens
    LaunchedEffect(ed.selected) {
        val sel = ed.selected ?: return@LaunchedEffect
        val pos = shown.indexOf(sel)
        if (pos >= 0) listState.animateScrollToItem(pos)
    }

    // 3.0.42: SlideStack gives every editor tool page (Multiple Replace, Sync, Encoding, Point Sync)
    // the app's native iOS/Telegram slide-over transition, parallax depth, and interactive swipe/predictive back
    // while keeping the editor & VideoLayer composed underneath with zero mpv surface recreation.
    SlideStack(
        page = page.takeIf { it != 0 },
        onBack = { closeSubpage() },
        base = {
            // back: marks -> find -> open cue -> close file (automatically paused by SlideStack's Covered when a tool is open)
            TabBackHandler {
                when {
                    ed.marking -> ed.endMarking()
                    searching -> { searching = false; ed.findHit = null }
                    ed.selected != null && !chrome.twoPane -> ed.selected = null
                    ed.dirty -> confirmClose = true
                    else -> ed.close()
                }
            }
            FoldsBar(listState)
            Box(Modifier.fillMaxSize().onGloballyPositioned { if (it.isAttached) ui.origin = it.positionInRoot() }) {
                if (!full) {
                    if (slot != null && hand != null && chrome.wide && chrome.short) {
                        // 3.0.29: a phone on its side with a video: the lines (opened in place) beside the video, the
                        // border between them dragged to give either more room
                        var side by remember { mutableStateOf(vm.s.editorVideoSide.coerceIn(0.32f, 0.68f)) }
                        BoxWithConstraints(Modifier.fillMaxSize().padding(start = chrome.start)) {
                            val total = with(density) { maxWidth.toPx() }
                            Row(Modifier.fillMaxSize()) {
                                Column(Modifier.weight(1f - side).fillMaxHeight()) {
                                    bar()
                                    Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                                        LazyColumn(
                                            Modifier.fillMaxSize().softTop(16.dp) { listState.gone() / 40f },
                                            state = listState,
                                            contentPadding = PaddingValues(top = 2.dp, bottom = chrome.bottom)
                                        ) {
                                            items(shown, key = { ed.cues[it].id }) { i ->
                                                CueCard(
                                                    vm, i,
                                                    stepMs = stepMs, onStepMs = { stepMs = it },
                                                    keepDuration = keepDuration, onKeepDuration = { keepDuration = it },
                                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                                )
                                            }
                                            if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                        }
                                        // (on its other side is the border that is dragged)
                                        ListRail(listState, rail, right = true, foot = 8.dp, says = railSays)
                                    }
                                }
                                SplitHandle(
                                    vertical = false,
                                    onDrag = { d -> side = (side - d / total).coerceIn(0.32f, 0.68f) },
                                    onDone = { vm.s.editorVideoSide = side },
                                    thickness = 16.dp
                                )
                                VideoPane(
                                    vm, slot, hand, ui,
                                    Modifier.weight(side).fillMaxHeight().padding(top = chrome.top + 4.dp, bottom = 6.dp, end = 12.dp),
                                    fill = true, compact = true
                                )
                            }
                        }
                    } else if (chrome.twoPane) {
                        var share by remember { mutableStateOf(vm.s.editorVideoShare.coerceIn(0.2f, 0.7f)) }
                        var listShare by remember { mutableStateOf(vm.s.editorListShare.coerceIn(0.36f, 0.64f)) }
                        BoxWithConstraints(Modifier.fillMaxSize().padding(start = chrome.start)) {
                        val total = with(density) { maxWidth.toPx() }
                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.weight(listShare).fillMaxHeight()) {
                                bar()
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    LazyColumn(
                                        Modifier.fillMaxSize().softTop(16.dp) { listState.gone() / 40f },
                                        state = listState,
                                        contentPadding = PaddingValues(bottom = chrome.bottom)
                                    ) {
                                        items(shown, key = { ed.cues[it].id }) { i ->
                                            CueRow(vm, i, Modifier.padding(start = 14.dp, end = 4.dp, top = 3.dp, bottom = 3.dp), short = chrome.short)
                                        }
                                        if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                    }
                                    ListRail(listState, rail, right = true, foot = chrome.bottom, says = railSays)
                                }
                            }
                            SplitHandle(
                                vertical = false,
                                onDrag = { d -> listShare = (listShare + d / total).coerceIn(0.36f, 0.64f) },
                                onDone = { vm.s.editorListShare = listShare },
                                thickness = 14.dp
                            )
                            // Bottom inset lives inside the scrollable detail column so the cue action dock
                            // never hard-clips above the gesture bar in landscape two-pane mode.
                            BoxWithConstraints(Modifier.weight(1f - listShare).fillMaxHeight().padding(top = chrome.top + 8.dp, end = 14.dp)) {
                                // a tablet has room under the open line for the tools of the whole file
                                val roomy = maxHeight >= 640.dp && slot == null
                                val colH = maxHeight
                                Column(Modifier.fillMaxSize()) {
                                    // 3.0.28: the video above the open line; 3.0.29: its height dragged by the bar under it
                                    if (slot != null && hand != null) {
                                        VideoPane(vm, slot, hand, ui, Modifier.fillMaxWidth(), videoModifier = Modifier.heightIn(max = colH * share))
                                        SplitHandle(
                                            vertical = true,
                                            onDrag = { d -> share = (share + d / with(density) { colH.toPx() }).coerceIn(0.2f, 0.7f) },
                                            onDone = { vm.s.editorVideoShare = share },
                                            thickness = 14.dp
                                        )
                                    }
                                    // 3.0.55: the pane of the open line stays from line to line and takes the next one in, lit up
                                    // quickly (it was made whole again for every line, tools and all)
                                    val sel = ed.selected?.takeIf { it in ed.cues.indices }
                                    var last by remember { mutableStateOf(0) }
                                    if (sel != null && last != sel) last = sel
                                    val arrival = remember { androidx.compose.animation.core.Animatable(1f) }
                                    val lineId = sel?.let { ed.cues[it].id }
                                    LaunchedEffect(lineId) {
                                        if (lineId == null) return@LaunchedEffect
                                        arrival.snapTo(0.4f)
                                        arrival.animateTo(1f, androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                                    }
                                    AnimatedContent(sel != null, modifier = Modifier.weight(1f), transitionSpec = { Motion.fadeThrough() }, label = "cueDetail") { open ->
                                        val i = if (open) (sel ?: last) else -1
                                        if (i < 0) EditorOverviewPane(
                                            vm = vm,
                                            review = review,
                                            hasVideo = slot != null,
                                            bottomPadding = chrome.bottom,
                                            onPickVideo = { pickVideo.launch(arrayOf("video/*")) },
                                            onAutoSync = { goSync(2, SyncTab.AUTO, false) },
                                            tools = if (roomy) toolsOf(false) else null
                                        ) else Column(
                                            Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .imePadding()
                                                .padding(bottom = chrome.bottom)
                                        ) {
                                            Box(Modifier.graphicsLayer { alpha = arrival.value }) {
                                                CueEditor(
                                                    vm, i, big = true,
                                                    stepMs = stepMs, onStepMs = { stepMs = it },
                                                    keepDuration = keepDuration, onKeepDuration = { keepDuration = it }
                                                )
                                            }
                                            if (roomy) {
                                                Spacer(Modifier.height(20.dp))
                                                EditorToolsCard(toolsOf(false))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    } else {
                        var share by remember { mutableStateOf(vm.s.editorVideoShare.coerceIn(0.16f, 0.62f)) }
                        BoxWithConstraints(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
                            val screenH = maxHeight
                            Column(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize()) {
                                bar()
                                // 3.0.28: the video, fixed above the lines; 3.0.29: as tall as the bar under it is dragged
                                if (slot != null && hand != null) {
                                    // 3.0.37: while finding, the controls fold away (the picture keeps its size: no change of
                                    // the video's surface): the lines found keep their room under the find bar
                                    VideoPane(
                                        vm, slot, hand, ui, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                        videoModifier = Modifier.heightIn(max = screenH * share),
                                        controls = !searching
                                    )
                                    SplitHandle(
                                        vertical = true,
                                        onDrag = { d -> share = (share + d / with(density) { screenH.toPx() }).coerceIn(0.16f, 0.62f) },
                                        onDone = { vm.s.editorVideoShare = share },
                                        thickness = 12.dp
                                    )
                                }
                                Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                                    LazyColumn(
                                        Modifier.fillMaxSize().softTop(16.dp) { listState.gone() / 40f },
                                        state = listState,
                                        contentPadding = PaddingValues(top = 4.dp, bottom = chrome.bottom)
                                    ) {
                                        items(shown, key = { ed.cues[it].id }) { i ->
                                            CueCard(
                                                vm, i,
                                                stepMs = stepMs, onStepMs = { stepMs = it },
                                                keepDuration = keepDuration, onKeepDuration = { keepDuration = it },
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                            )
                                        }
                                        if (shown.isEmpty()) item(key = "none") { EmptyFilter(filter) }
                                    }
                                    // on the left: the finger on it lies over the lines' ends, not over their words
                                    ListRail(listState, rail, right = false, foot = chrome.bottom, says = railSays)
                                }
                            }
                        }
                    }
                }
                if (slot != null && hand != null) {
                    VideoLayer(vm, slot, hand, look, ui, full, parked = page != 0)
                    if (full) FullscreenControls(vm, slot, hand, ui)
                }
            }
        }
    ) { p ->
        when (p) {
            1 -> MultipleReplacePage(vm, handleBack = false, onClose = { closeSubpage() })
            2 -> SyncPage(
                vm,
                tab = syncTab, onTab = { syncTab = it },
                onOpenPointSync = { viaOther -> pointSyncFromSync = true; page = if (viaOther) 5 else 4 },
                handleBack = false,
                onClose = { closeSubpage() }
            )
            3 -> EncodingPage(vm, handleBack = false, onClose = { closeSubpage() })
            4 -> PointSyncPage(vm, slot, initialViaOther = false, handleBack = false, onClose = { closeSubpage() })
            5 -> PointSyncPage(vm, slot, initialViaOther = true, handleBack = false, onClose = { closeSubpage() })
        }
    }

    if (confirmClose) {
        LiquidDialog(
            onDismissRequest = { confirmClose = false },
            title = swashTitle("تعديلات غير محفوظة"),
            description = "هل تحفظ التعديلات على «${ed.name}» قبل إغلاقه؟",
            actions = listOf(
                LiquidDialogAction("حفظ", DialogActionStyle.Solid) {
                    confirmClose = false
                    if (vm.saveEditor()) ed.close() else saveAsIn(ed.format)
                },
                LiquidDialogAction("إغلاق دون حفظ", DialogActionStyle.Destructive) {
                    confirmClose = false
                    ed.close()
                },
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmClose = false }
            )
        )
    }
    if (confirmDelete) {
        LiquidDialog(
            onDismissRequest = { confirmDelete = false },
            title = swashTitle("حذف ${Words.ofLines(ed.marked.size)}؟"),
            description = "تُحذف الأسطر المحددة، ويمكن التراجع عن ذلك.",
            actions = listOf(
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmDelete = false },
                LiquidDialogAction("حذف", DialogActionStyle.Destructive) {
                    confirmDelete = false
                    ed.deleteMarked()
                }
            )
        )
    }
    if (rtlSheet) RtlSheet(
        vm = vm,
        onApplied = {
            rtlSheet = false
            returnToTools = false
        },
        onDismiss = {
            rtlSheet = false
            if (returnToTools) {
                returnToTools = false
                toolsMenu = true
            }
        }
    )
    if (saveAsDialog) {
        val wideDialog = chrome.wide
        val closeSaveAs = {
            saveAsDialog = false
            if (returnToTools) {
                returnToTools = false
                toolsMenu = true
            }
        }
        LiquidDialog(
            onDismissRequest = closeSaveAs,
            title = swashTitle("حفظ باسم"),
            description = "الصيغة الحالية ${Words.ltr(ed.format.title)}. عند اختيار صيغة أخرى تُحوَّل الوسوم تلقائيًا مع إمكانية التراجع.",
            maxWidth = if (wideDialog) 540.dp else 420.dp,
            actions = listOf(LiquidDialogAction("إلغاء", DialogActionStyle.Quiet, onClick = closeSaveAs))
        ) {
            val scheme = MaterialTheme.colorScheme
            val pickFormat: (SubFormat) -> Unit = { f ->
                saveAsDialog = false
                returnToTools = false
                saveAsIn(f)
            }
            if (wideDialog) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(androidx.compose.foundation.layout.IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SubFormat.entries.forEach { f ->
                        val active = f == ed.format
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) scheme.primary.copy(alpha = 0.15f) else scheme.onSurface.copy(alpha = 0.07f))
                                .border(
                                    width = if (active) 1.5.dp else 0.8.dp,
                                    color = if (active) scheme.primary else scheme.outlineVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .clickable { pickFormat(f) }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "\u2066${f.ext.uppercase(Locale.US)}\u2069",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) scheme.onPrimary else scheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) scheme.primary else scheme.primary.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                                if (active) Icon(AppIcons.Done, null, Modifier.size(16.dp), tint = scheme.primary)
                            }
                            Text(
                                f.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubFormat.entries.forEach { f ->
                        val active = f == ed.format
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) scheme.primary.copy(alpha = 0.14f) else scheme.onSurface.copy(alpha = 0.07f))
                                .border(
                                    width = if (active) 1.2.dp else 0.dp,
                                    color = if (active) scheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { pickFormat(f) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Hint("\u2066${f.ext}\u2069")
                            }
                            if (active) Icon(AppIcons.Done, null, tint = scheme.primary)
                        }
                    }
                }
            }
        }
    }
    if (confirmOther) {
        LiquidDialog(
            onDismissRequest = { confirmOther = false },
            title = swashTitle("تعديلات غير محفوظة"),
            description = "هل تحفظ التعديلات على «${ed.fileName}» قبل فتح ملف آخر؟",
            actions = listOf(
                LiquidDialogAction("حفظ", DialogActionStyle.Solid) {
                    confirmOther = false
                    if (vm.saveEditor()) openOther.launch(SUBTITLE_TYPES) else saveAsIn(ed.format)
                },
                LiquidDialogAction("فتح دون حفظ", DialogActionStyle.Destructive) {
                    confirmOther = false
                    openOther.launch(SUBTITLE_TYPES)
                },
                LiquidDialogAction("إلغاء", DialogActionStyle.Quiet) { confirmOther = false }
            )
        )
    }
}

/**
 * Right-to-left display toggle and text direction repair tools on the selected lines or all lines.
 */
@Composable
private fun RtlSheet(vm: MainViewModel, onApplied: () -> Unit, onDismiss: () -> Unit) {
    val ed = vm.editor
    val picked = ed.marking && ed.marked.isNotEmpty()
    var rtl by remember { mutableStateOf(ed.rtlMode) }
    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("اتجاه النص"),
        actions = listOf(LiquidDialogAction("إغلاق", DialogActionStyle.Quiet, onClick = onDismiss))
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                "وضع العرض من اليمين لليسار",
                if (rtl) "مفعّل: يظهر السطر العربي باتجاهه الطبيعي في القائمة وعند التحرير وعلى الفيديو. أوقفه لمعاينة النص الخام كما هو مخزّن في الملف."
                else "مطفأ (العرض الخام): يظهر كل سطر من اليسار تمامًا كما تقرؤه معظم المشغّلات. إذا ظهرت النقطة أو علامة الاستفهام أو الشرطة في الطرف الخطأ، فاستخدم إحدى الأداتين أدناه.",
                rtl
            ) { rtl = it; vm.s.editorRtl = it; ed.rtlMode = it }
            Spacer(Modifier.height(2.dp))
            Text(
                if (picked) "تطبيق على ${Words.ofLines(ed.marked.size)} من المحدد" else "تطبيق على كل الأسطر (${ed.cues.size})",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
            )
            if (!picked) Hint("لتطبيق الأداة على أسطر محددة فقط، حدّدها أولًا من «تحديد أسطر».")
            RtlTool.entries.forEach { t ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                        .clickable {
                            onApplied()
                            val n = if (picked) ed.marked.size else ed.cues.size
                            if (picked) ed.rtlToolMarked(t) else ed.rtlTool(null, t)
                            vm.message = "«${t.title}» على ${Words.ofLines(n)} (يمكن التراجع)"
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Hint(t.what)
                    Text(t.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                }
            }
        }
    }
}

/** The bar over the list: the file, what it holds, undo / redo, the filter, and the file's menu. */
@Composable
private fun EditorBar(
    vm: MainViewModel,
    review: Int,
    filter: Int,
    onFilter: (Int) -> Unit,
    searching: Boolean,
    toolsOpen: Boolean,
    onToolsOpenChange: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
    tools: List<EditorToolGroup>,
    onDeleteMarked: () -> Unit
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    var markMenu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = LocalChrome.current.top + 4.dp, bottom = 6.dp, start = 8.dp, end = 8.dp)
    ) {
        // Multi-selection toolbar
        AnimatedVisibility(ed.marking, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(scheme.primary.copy(alpha = 0.14f))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { ed.endMarking() }) { Icon(Icons.Filled.Close, "إلغاء التحديد") }
                Text("${ed.marked.size} محدد", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (ed.marked.size < ed.cues.size) TextButton(onClick = { ed.markAll() }) { Text("الكل") }
                else TextButton(onClick = { ed.markNone() }) { Text("لا شيء") }
                IconButton(onClick = { markMenu = true }, enabled = ed.marked.isNotEmpty()) { Icon(AppIcons.Direction, "اتجاه النص") }
                IconButton(onClick = onDeleteMarked, enabled = ed.marked.isNotEmpty()) { Icon(Icons.Filled.Delete, "حذف المحدد", tint = scheme.error) }
            }
        }
        if (markMenu) {
            LiquidDialog(
                onDismissRequest = { markMenu = false },
                title = swashTitle("اتجاه الأسطر المحددة (${ed.marked.size})"),
                actions = listOf(LiquidDialogAction("إغلاق", DialogActionStyle.Quiet) { markMenu = false })
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RtlTool.entries.forEach { t ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(scheme.onSurface.copy(alpha = 0.07f))
                                .clickable {
                                    markMenu = false
                                    ed.rtlToolMarked(t)
                                    vm.message = "«${t.title}» على ${Words.ofLines(ed.marked.size)}"
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Hint(t.note)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "إغلاق الملف") }
            Column(Modifier.weight(1f)) {
                // 3.0.54: the name alone, its kind in the line under it (inside an Arabic name the kind stood at its start)
                Text(Words.apart(ed.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(ed.dirty) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Amber, CircleShape)); Spacer(Modifier.width(6.dp))
                        }
                    }
                    Hint(
                        "${Words.ltr(ed.format.title)} • ${Words.lines(ed.cues.size)}" + when {
                            ed.picsLoading -> " • تحميل الصور…"
                            ed.pics.isNotEmpty() -> " • " + Words.pictures(ed.pics.size)
                            else -> ""
                        } + (ed.readEnc?.takeIf { !it.isUtf8 }?.let { " • \u2066${it.javaName}\u2069" } ?: ""),
                        maxLines = 1
                    )
                }
            }
            IconButton(onClick = { ed.undo() }, enabled = ed.canUndo) { Icon(AppIcons.Undo, "تراجع") }
            IconButton(onClick = { ed.redo() }, enabled = ed.canRedo) { Icon(AppIcons.Redo, "إعادة") }
            Box {
                IconButton(onClick = { onToolsOpenChange(true) }) { Icon(Icons.Filled.MoreVert, "المزيد") }
                // In-window live-refracting Liquid Glass tools overlay
                val hasLines = ed.cues.isNotEmpty()
                val hasSubtitle = ed.uri != null || hasLines
                val hasVideo = ed.video != null
                val hasPics = ed.imagesFolder != null || ed.pics.isNotEmpty()
                EditorToolsSheet(
                    title = if (ed.uri == null && !hasLines) "ترجمة جديدة" else Words.apart(ed.name),
                    info = if (!hasLines) "لا أسطر بعد • ${Words.ltr(ed.format.title)}" else "${Words.ltr(ed.format.title)} • ${Words.lines(ed.cues.size)} • ترميز الحفظ ${Words.ltr(ed.saveEnc.title.replace(" مع ", " + "))}",
                    status = listOf(
                        EditorToolStatus(AppIcons.Movie, if (hasVideo) ed.videoName?.let { Words.file(it) } ?: "فيديو" else "بلا فيديو", hasVideo),
                        EditorToolStatus(AppIcons.Image, if (hasPics) (if (ed.pics.isNotEmpty()) Words.pictures(ed.pics.size) else "مجلد صور") else "بلا صور", hasPics),
                        EditorToolStatus(AppIcons.Save, if (ed.dirty) "غير محفوظ" else if (ed.uri != null) "محفوظ" else "لم يُحفظ بعد", !ed.dirty && ed.uri != null)
                    ),
                    groups = tools,
                    onDismiss = { onToolsOpenChange(false) },
                    visible = toolsOpen
                )
            }
        }
        ed.openNote?.let { note ->
            Row(
                Modifier
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.primary.copy(alpha = 0.12f))
                    .clickable { ed.openNote = null }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Close, "إخفاء", Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Segmented(
                listOf(0 to "الكل ${ed.cues.size}", 1 to "للمراجعة $review"),
                filter,
                modifier = Modifier.weight(1f)
            ) { onFilter(it) }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onSearch) { Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "بحث واستبدال") }
        }
        AnimatedVisibility(searching, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
            // 3.0.37: a compact find bar, at most a little over half the screen (it scrolls inside on a phone on its side)
            FindReplacePanel(vm, maxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp)
        }
    }
}

/** A small heading inside a menu (Subtitle Edit's menus by name). */
@Composable
private fun EmptyFilter(filter: Int) {
    CenterNote(
        when {
            filter == 1 -> "لا شيء للمراجعة: كل سطر فيه نص عربي بطول معقول، بلا تداخل."
            else -> "لا توجد أسطر."
        }
    )
}

// ============================================================================ one cue

/** A cue on a phone: its picture, its times, its text; chosen, it opens in place to edit. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueCard(
    vm: MainViewModel,
    i: Int,
    stepMs: Long,
    onStepMs: (Long) -> Unit,
    keepDuration: Boolean,
    onKeepDuration: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val ed = vm.editor
    val cue = ed.cues.getOrNull(i) ?: return
    val selected = ed.selected == i && !ed.marking
    val marked = ed.marking && ed.isMarked(i)
    // 3.0.29: the line on the video now
    val now = ed.playing == i
    val scheme = MaterialTheme.colorScheme
    val ring by animateColorAsState(
        when { selected || marked -> scheme.primary.copy(alpha = 0.7f); now -> scheme.tertiary.copy(alpha = 0.85f); else -> Color.Transparent },
        Motion.quick(), label = "cueRing"
    )
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(cardShape, refract = false)
            .border(1.5.dp, ring, cardShape)
            .animateContentSize(
                androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                    stiffness = 560f,
                    visibilityThreshold = androidx.compose.ui.unit.IntSize(1, 1)
                )
            )
            // 3.0.28: a long press starts picking lines (Subtitle Edit's selection); then a tap picks
            .then(
                if (selected) Modifier
                else Modifier.combinedClickable(
                    onClick = { if (ed.marking) ed.toggleMark(i) else ed.selected = i },
                    onLongClick = { if (ed.marking) ed.toggleMark(i) else ed.startMarking(i) }
                )
            )
            .padding(10.dp)
    ) {
        if (selected) CueEditor(
            vm, i, big = false,
            stepMs = stepMs, onStepMs = onStepMs,
            keepDuration = keepDuration, onKeepDuration = onKeepDuration
        )
        else {
            val pic = ed.picFor(cue.e)
            if (pic != null) {
                SubPicture(pic, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            CueMeta(i, cue.e, ed.flags(i), mark = if (ed.marking) marked else null, now = now)
            Spacer(Modifier.height(4.dp))
            CueText(cue.e.text, rtl = ed.rtlMode)
        }
    }
}

/**
 * A cue in the list beside the editor (wide screens). 3.0.54: its text and its picture side by side, so the one is checked
 * against the other along the line of sight and twice as many lines are in view ([short]: a phone on its side, less said).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueRow(vm: MainViewModel, i: Int, modifier: Modifier = Modifier, short: Boolean = false) {
    val ed = vm.editor
    val cue = ed.cues.getOrNull(i) ?: return
    val selected = ed.selected == i
    val marked = ed.marking && ed.isMarked(i)
    val now = ed.playing == i
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        when { selected || marked -> scheme.primaryContainer.copy(alpha = 0.55f); now -> scheme.tertiaryContainer.copy(alpha = 0.5f); else -> scheme.surfaceContainer.copy(alpha = 0.6f) },
        Motion.quick(), label = "rowBg"
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .combinedClickable(
                onClick = { if (ed.marking) ed.toggleMark(i) else ed.selected = i },
                onLongClick = { if (ed.marking) ed.toggleMark(i) else ed.startMarking(i) }
            )
            .heightIn(min = 60.dp)
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            CueMeta(i, cue.e, ed.flags(i), mark = if (ed.marking) marked else null, now = now, short = short)
            CueText(cue.e.text, maxLines = 2, rtl = ed.rtlMode)
        }
        ed.picFor(cue.e)?.let { pic ->
            Spacer(Modifier.width(10.dp))
            SubPicture(pic, Modifier.weight(if (short) 0.85f else 0.9f), widthPx = 640)
        }
    }
}

@Composable
private fun CueMeta(i: Int, e: com.abdulrahman.hardsubocr.core.SubEntry, flags: Set<SubEdit.Flag>, mark: Boolean? = null, now: Boolean = false, short: Boolean = false) {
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
            "${i + 1}", color = if (now) scheme.onTertiary else scheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.background(if (now) scheme.tertiary else scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 1.dp)
        )
        if (now) {
            Spacer(Modifier.width(4.dp))
            Icon(AppIcons.Play, "على الفيديو الآن", Modifier.size(14.dp), tint = scheme.tertiary)
        }
        Spacer(Modifier.width(8.dp))
        // times read left to right, as the file has them
        Text(
            if (short) Words.clock(e.startMs, tenths = true) else Words.ltr("${Timestamps.srt(e.startMs)} → ${Timestamps.srt(e.endMs)}"),
            style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f)
        )
        if (short && flags.isNotEmpty()) {
            Icon(Icons.Filled.Warning, flags.first().label, Modifier.size(13.dp), tint = Amber.ink)
            Spacer(Modifier.width(6.dp))
        }
        Text(Words.seconds(e.endMs - e.startMs), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
    if (!short) CueFlags(flags)
}

/** What to look at in a line. */
@Composable
private fun CueFlags(flags: Set<SubEdit.Flag>, modifier: Modifier = Modifier) {
    if (flags.isEmpty()) return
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
private fun CueText(text: String, maxLines: Int = Int.MAX_VALUE, rtl: Boolean = false) {
    Text(
        text.ifBlank { "—" },
        style = MaterialTheme.typography.bodyLarge.copy(
            textDirection = if (rtl) TextDirection.Content else TextDirection.Ltr,
            textAlign = if (rtl) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Right
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
    )
}

/**
 * Handles invisible Unicode Fix-RTL embedding marks (U+202B RLE / U+202C PDF) transparently while
 * editing a subtitle cue so Android's cursor & Backspace never invert or stall on hidden marks,
 * while preserving exact Fix-RTL marks when saving and leaving Reverse-RTL lines untouched.
 */
internal object CueTextEdit {
    fun hasEmbedding(raw: String): Boolean = raw.any { it == com.abdulrahman.hardsubocr.core.Rtl.RLE || it == com.abdulrahman.hardsubocr.core.Rtl.PDF }

    /** Strips only RLE/PDF embedding marks for clean cursor/Backspace editing; all other characters stay verbatim. */
    fun toEditable(raw: String): String {
        if (!hasEmbedding(raw)) return raw
        val sb = StringBuilder(raw.length)
        for (c in raw) if (c != com.abdulrahman.hardsubocr.core.Rtl.RLE && c != com.abdulrahman.hardsubocr.core.Rtl.PDF) sb.append(c)
        return sb.toString()
    }

    /** Re-applies Subtitle Edit's Fix-RTL embedding if the cue originally carried RLE/PDF marks. */
    fun fromEditable(edited: String, hadEmbedding: Boolean): String =
        if (hadEmbedding) com.abdulrahman.hardsubocr.core.Rtl.embed(edited) else edited

    /** Maps a cursor offset in [toEditable(raw)] back to the exact offset in [raw] (for splitting). */
    fun editableToRawOffset(raw: String, editableOffset: Int): Int {
        if (!hasEmbedding(raw)) return editableOffset.coerceIn(0, raw.length)
        var seen = 0
        for (idx in raw.indices) {
            if (raw[idx] == com.abdulrahman.hardsubocr.core.Rtl.RLE || raw[idx] == com.abdulrahman.hardsubocr.core.Rtl.PDF) continue
            if (seen == editableOffset) return idx
            seen++
        }
        return raw.length
    }

    /** Maps a [FindReplace.Found] match from [raw] into [toEditable(raw)] coordinates for highlighting. */
    fun mapFindHit(hit: com.abdulrahman.hardsubocr.core.FindReplace.Found?, line: Int, raw: String): com.abdulrahman.hardsubocr.core.FindReplace.Found? {
        if (hit == null || hit.line != line || !hasEmbedding(raw)) return hit
        val endRaw = (hit.index + hit.text.length).coerceAtMost(raw.length)
        if (hit.index < 0 || hit.index > endRaw) return null
        var startEd = 0
        for (k in 0 until hit.index) if (raw[k] != com.abdulrahman.hardsubocr.core.Rtl.RLE && raw[k] != com.abdulrahman.hardsubocr.core.Rtl.PDF) startEd++
        return hit.copy(index = startEd, text = toEditable(hit.text))
    }
}

/**
 * The cue being edited: picture (if linked), text with live CPS & line-length telemetry, smart
 * Auto-Break / Unbreak, precision Start / End / Duration timing controls (selectable step,
 * Start-keeps-duration mode, and direct HH:MM:SS,mmm editing), and sculpted Liquid Glass actions.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueEditor(
    vm: MainViewModel,
    i: Int,
    big: Boolean,
    stepMs: Long,
    onStepMs: (Long) -> Unit,
    keepDuration: Boolean,
    onKeepDuration: (Boolean) -> Unit
) {
    val ed = vm.editor
    val cue = ed.cues.getOrNull(i) ?: return
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val pic = ed.picFor(cue.e)
    var hadEmbedding by remember(cue.id) { mutableStateOf(CueTextEdit.hasEmbedding(cue.e.text)) }
    var field by remember(cue.id) {
        val clean = CueTextEdit.toEditable(cue.e.text)
        mutableStateOf(TextFieldValue(clean, TextRange(clean.length)))
    }
    // External changes (undo / redo / RTL tool / Find & Replace / AutoBreak) refresh embedding & visible text.
    LaunchedEffect(cue.e.text) {
        val expectedRaw = CueTextEdit.fromEditable(field.text, hadEmbedding)
        if (expectedRaw != cue.e.text) {
            hadEmbedding = CueTextEdit.hasEmbedding(cue.e.text)
            val clean = CueTextEdit.toEditable(cue.e.text)
            field = TextFieldValue(clean, TextRange(clean.length))
        }
    }

    var editTimeDialog by remember { mutableStateOf(false) }
    var dirDialog by remember { mutableStateOf(false) }

    val durMs = (cue.e.endMs - cue.e.startMs).coerceAtLeast(0L)
    val cps = remember(cue.e.text, cue.e.startMs, cue.e.endMs) { SubEdit.cps(cue.e.text, cue.e.startMs, cue.e.endMs) }
    val lengths = remember(cue.e.text) { SubEdit.lineLengths(cue.e.text) }
    val highCps = cps > SubEdit.MAX_CPS
    val longLine = lengths.any { it > SubEdit.MAX_LINE_LENGTH }
    val badDur = durMs < SubEdit.MIN_DISPLAY_MS || durMs > SubEdit.MAX_DISPLAY_MS
    val multiLine = field.text.contains('\n')
    // 3.0.55: its text first, then the rest a part a frame, while the card is still opening: all of it in one frame held the
    // screen for several
    var made by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (made < 3) { androidx.compose.runtime.withFrameNanos { }; made++ } }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (big) Row(verticalAlignment = Alignment.CenterVertically) {
            // 3.0.54: over the line, always in view (they stood under all of it, past the end of a phone's screen on its side)
            IconButton(onClick = { ed.selected = (i - 1).coerceAtLeast(0) }, enabled = i > 0) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "السطر السابق") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("السطر ${Words.num(i + 1)} من ${Words.num(ed.cues.size)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                CueFlags(ed.flags(i))
            }
            IconButton(onClick = { ed.selected = (i + 1).coerceAtMost(ed.cues.size - 1) }, enabled = i < ed.cues.size - 1) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "السطر التالي") }
        }
        if (pic != null) SubPicture(pic, Modifier.fillMaxWidth(), widthPx = if (big) 1600 else 1080)
        else if (big && ed.imagesFolder != null) DetailNoPicture(linked = true)
        if (!big) CueMeta(i, cue.e, ed.flags(i))
        val mappedHit = CueTextEdit.mapFindHit(ed.findHit, i, cue.e.text)
        LineField(
            field,
            { v ->
                field = v
                ed.setText(i, CueTextEdit.fromEditable(v.text, hadEmbedding))
            },
            // match of find & replace lit in place
            visualTransformation = findHighlight(mappedHit, i, field.text, scheme.primary.copy(alpha = 0.32f)),
            // Natural content direction in the editing field so cursor & Backspace always match visual text order
            // (Arabic edits RTL, English edits LTR) while list & video preview keep raw file / rtlMode display.
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                textDirection = TextDirection.Content,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                fontSize = if (big) 18.sp else 16.5.sp
            )
        )

        // Live Subtitle Edit telemetry (CPS + per-line character lengths) & smart Auto-Break / Unbreak
        val measures: @Composable () -> Unit = {
            CueMetricPill(
                text = String.format(Locale.US, "\u2066%.1f\u2069 حرف/ث", cps),
                warn = highCps
            )
            CueMetricPill(
                text = "طول: \u2066${lengths.joinToString("/")}\u2069",
                warn = longLine
            )
            if (field.text.isNotBlank()) {
                val breakLabel = if (multiLine) "دمج في سطر" else "موازنة السطرين"
                Text(
                    breakLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scheme.primary.copy(alpha = if (dark) 0.18f else 0.12f))
                        .clickable {
                            if (multiLine) ed.unbreak(i) else ed.autoBreak(i)
                        }
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        // Precision timing: step size selector + Start-keeps-duration toggle
        val steps: @Composable () -> Unit = {
            listOf(10L to "10 م.ث", 100L to "100 م.ث", 500L to "500 م.ث", 1000L to "1 ث").forEach { (v, lbl) ->
                val active = stepMs == v
                Text(
                    lbl,
                    fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) scheme.primary else scheme.surfaceContainerHighest.copy(alpha = 0.72f))
                        .clickable { onStepMs(v) }
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            Text(
                if (keepDuration) "تثبيت المدة ✓" else "تثبيت المدة",
                fontSize = 11.sp,
                fontWeight = if (keepDuration) FontWeight.Bold else FontWeight.Medium,
                color = if (keepDuration) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (keepDuration) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceContainerHighest.copy(alpha = 0.6f))
                    .border(
                        width = if (keepDuration) 1.dp else 0.dp,
                        color = if (keepDuration) scheme.primary.copy(alpha = 0.5f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onKeepDuration(!keepDuration) }
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
        // 3.0.54: beside the list they share one line: the times and the actions come up into view on a phone on its side
        if (made < 1) return@Column
        val lines: List<@Composable () -> Unit> = if (big) listOf({ measures(); Spacer(Modifier.width(8.dp)); steps() }) else listOf(measures, steps)
        lines.forEach { line ->
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) { line() }
        }

        // Start & End Liquid Glass time cards (tapping timecode opens direct HH:MM:SS,mmm editor); 3.0.54: where there is
        // room (a tablet) the duration stands beside them, a third card
        val span: @Composable (Boolean) -> Unit = { third ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CueTimeCard(
                    label = "البداية",
                    valueText = Timestamps.srt(cue.e.startMs),
                    modifier = Modifier.weight(1f),
                    onTapValue = { editTimeDialog = true },
                    onMinus = {
                        if (keepDuration) ed.setStartKeepDuration(i, (cue.e.startMs - stepMs).coerceAtLeast(0))
                        else ed.nudge(i, -stepMs, 0)
                    },
                    onPlus = {
                        if (keepDuration) ed.setStartKeepDuration(i, cue.e.startMs + stepMs)
                        else ed.nudge(i, stepMs, 0)
                    }
                )
                CueTimeCard(
                    label = "النهاية",
                    valueText = Timestamps.srt(cue.e.endMs),
                    modifier = Modifier.weight(1f),
                    onTapValue = { editTimeDialog = true },
                    onMinus = { ed.nudge(i, 0, -stepMs) },
                    onPlus = { ed.nudge(i, 0, stepMs) }
                )
                if (third) CueTimeCard(
                    label = "المدة", valueText = Words.seconds(durMs, 3), warn = badDur, rtl = true, modifier = Modifier.weight(1f),
                    onTapValue = { editTimeDialog = true },
                    onMinus = { ed.setDuration(i, (durMs - stepMs).coerceAtLeast(100L)) },
                    onPlus = { ed.setDuration(i, durMs + stepMs) }
                )
            }
        }
        val durationBar: @Composable () -> Unit = {
            // Duration precision bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (badDur) Amber.copy(alpha = 0.14f) else scheme.surfaceContainerHighest.copy(alpha = 0.62f))
                    .border(
                        width = 0.8.dp,
                        color = if (badDur) Amber.copy(alpha = 0.45f) else scheme.outlineVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "المدة",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (badDur) Amber.ink else scheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StepButton("−") { ed.setDuration(i, (durMs - stepMs).coerceAtLeast(100L)) }
                        Text(
                            Words.seconds(durMs, 3),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold, textDirection = TextDirection.Rtl),
                            color = if (badDur) Amber.ink else scheme.onSurface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { editTimeDialog = true }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                        StepButton("+") { ed.setDuration(i, durMs + stepMs) }
                    }
                }
            }
        }
        if (made < 2) return@Column
        if (big) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val third = maxWidth >= 500.dp
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { span(third); if (!third) durationBar() }
        } else { span(false); durationBar() }

        if (made < 3) return@Column
        if (pic != null && (pic.startMs != cue.e.startMs || pic.endMs != cue.e.endMs)) {
            LiquidButton(onClick = { ed.timesFromPicture(i) }, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Sync, null, Modifier.size(18.dp))
                Text("مطابقة وقت الصورة: \u2066${Timestamps.srt(pic.startMs)} → ${Timestamps.srt(pic.endMs)}\u2069", maxLines = 1, fontSize = 12.5.sp)
            }
        }

        // Sculpted Liquid Glass cue action dock
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainerHighest.copy(alpha = if (dark) 0.56f else 0.72f))
                .border(0.8.dp, if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            CueAction(AppIcons.Merge, "دمج", enabled = i < ed.cues.size - 1, modifier = Modifier.weight(1f)) { ed.mergeNext(i) }
            CueAction(AppIcons.Split, "تقسيم", enabled = cue.e.text.isNotBlank(), modifier = Modifier.weight(1f)) {
                val edAt = field.selection.start.takeIf { field.selection.collapsed && it in 1 until field.text.length }
                val rawAt = edAt?.let { CueTextEdit.editableToRawOffset(cue.e.text, it) }
                ed.split(i, rawAt)
            }
            CueAction(
                icon = AppIcons.Insert,
                label = "إدراج",
                modifier = Modifier.weight(1f),
                onLongClick = {
                    ed.insertBefore(i)
                    vm.message = "أُدرج سطر جديد قبل السطر #${i + 1}"
                }
            ) { ed.insertAfter(i) }
            CueAction(AppIcons.Direction, "اتجاه", modifier = Modifier.weight(1f)) { dirDialog = true }
            CueAction(Icons.Filled.Delete, "حذف", tint = scheme.error, modifier = Modifier.weight(1f)) { ed.delete(i) }
        }

        if (!big) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { ed.selected = (i - 1).coerceAtLeast(0) }, enabled = i > 0) { Text("→ السابق") }
                TextButton(onClick = { ed.selected = null }) { Text("تم") }
                TextButton(onClick = { ed.selected = (i + 1).coerceAtMost(ed.cues.size - 1) }, enabled = i < ed.cues.size - 1) { Text("التالي ←") }
            }
        }
    }

    if (dirDialog) {
        LiquidDialog(
            onDismissRequest = { dirDialog = false },
            title = swashTitle("اتجاه السطر #${i + 1}"),
            actions = listOf(LiquidDialogAction("إغلاق", DialogActionStyle.Quiet) { dirDialog = false })
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RtlTool.entries.forEach { t ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(scheme.onSurface.copy(alpha = 0.07f))
                            .clickable {
                                dirDialog = false
                                ed.rtlTool(i, t)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Hint(t.note)
                    }
                }
            }
        }
    }

    if (editTimeDialog) {
        DirectTimeDialog(
            index = i,
            startMs = cue.e.startMs,
            endMs = cue.e.endMs,
            onDismiss = { editTimeDialog = false },
            onSave = { sMs, eMs ->
                ed.setTimes(i, sMs, eMs)
                editTimeDialog = false
            }
        )
    }
}

/**
 * 3.0.55: the field a line's text is edited in: the outline and the room of Material's outlined field, without its label's
 * machinery — a third of what opening a line cost.
 */
@Composable
private fun LineField(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, visualTransformation: androidx.compose.ui.text.input.VisualTransformation, textStyle: androidx.compose.ui.text.TextStyle) {
    val scheme = MaterialTheme.colorScheme
    val touches = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val edge by animateColorAsState(if (focused) scheme.primary else scheme.outline, Motion.quick(), label = "lineField")
    val shape = RoundedCornerShape(15.dp)
    androidx.compose.foundation.text.BasicTextField(
        value, onChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        textStyle = textStyle.copy(color = scheme.onSurface),
        visualTransformation = visualTransformation,
        interactionSource = touches,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(scheme.primary),
        minLines = 1,
        maxLines = 4,
        decorationBox = { text ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).border(if (focused) 2.dp else 1.dp, edge, shape).padding(16.dp),
                contentAlignment = Alignment.CenterStart
            ) { text() }
        }
    )
}

@Composable
private fun CueMetricPill(text: String, warn: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = if (warn) FontWeight.Bold else FontWeight.Medium,
        color = if (warn) Amber.ink else scheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (warn) Amber.copy(alpha = 0.16f) else scheme.surfaceContainerHighest.copy(alpha = 0.68f))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CueAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val c = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    Column(
        modifier
            .clip(RoundedCornerShape(13.dp))
            .combinedClickable(
                enabled = enabled,
                onLongClick = onLongClick?.let { cb ->
                    {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        cb()
                    }
                },
                onClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tactile Liquid Glass timing stepper card; tapping the timecode opens direct HH:MM:SS,mmm entry. */
@Composable
private fun CueTimeCard(
    label: String,
    valueText: String,
    modifier: Modifier = Modifier,
    warn: Boolean = false,
    rtl: Boolean = false,
    onTapValue: () -> Unit,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    Column(
        modifier
            .clip(RoundedCornerShape(15.dp))
            .background(scheme.surfaceContainerHighest.copy(alpha = if (dark) 0.64f else 0.78f))
            .border(0.8.dp, if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.78f), RoundedCornerShape(15.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (warn) Amber.ink else scheme.onSurfaceVariant)
        Spacer(Modifier.height(1.dp))
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton("−", onMinus)
                Text(
                    valueText,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold,
                        textDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr
                    ),
                    color = if (warn) Amber.ink else scheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onTapValue)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
                StepButton("+", onPlus)
            }
        }
    }
}

@Composable
private fun StepButton(text: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(scheme.primary.copy(alpha = 0.11f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = scheme.primary) }
}

/** Direct millisecond-accurate HH:MM:SS,mmm & duration editor dialog for a single cue. */
@Composable
private fun DirectTimeDialog(
    index: Int,
    startMs: Long,
    endMs: Long,
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var startText by remember(startMs) { mutableStateOf(Timestamps.srt(startMs)) }
    var endText by remember(endMs) { mutableStateOf(Timestamps.srt(endMs)) }
    var durText by remember(startMs, endMs) { mutableStateOf(String.format(Locale.ROOT, "%.3f", (endMs - startMs).coerceAtLeast(0L) / 1000.0)) }

    val parsedStart = SyncTools.parseTimecode(startText)
    val parsedEnd = SyncTools.parseTimecode(endText)
    val valid = parsedStart != null && parsedEnd != null && parsedEnd >= parsedStart

    LiquidDialog(
        onDismissRequest = onDismiss,
        title = swashTitle("توقيت السطر #${index + 1}"),
        description = "أدخل التوقيت بصيغة ساعة:دقيقة:ثانية,مللي أو عدّل المدة بالثواني.",
        actions = listOf(
            LiquidDialogAction("إلغاء", DialogActionStyle.Quiet, onClick = onDismiss),
            LiquidDialogAction("حفظ", DialogActionStyle.Solid, enabled = valid) {
                if (parsedStart != null && parsedEnd != null) onSave(parsedStart, parsedEnd)
            }
        )
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                OutlinedTextField(
                    startText,
                    { v ->
                        startText = v
                        val s = SyncTools.parseTimecode(v)
                        val e = SyncTools.parseTimecode(endText)
                        if (s != null && e != null && e >= s) {
                            durText = String.format(Locale.ROOT, "%.3f", (e - s) / 1000.0)
                        }
                    },
                    label = { Text("البداية") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    endText,
                    { v ->
                        endText = v
                        val s = SyncTools.parseTimecode(startText)
                        val e = SyncTools.parseTimecode(v)
                        if (s != null && e != null && e >= s) {
                            durText = String.format(Locale.ROOT, "%.3f", (e - s) / 1000.0)
                        }
                    },
                    label = { Text("النهاية") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    durText,
                    { v ->
                        durText = v
                        val s = SyncTools.parseTimecode(startText)
                        val dSec = v.replace(',', '.').trim().toDoubleOrNull()
                        if (s != null && dSec != null && dSec >= 0.1) {
                            endText = Timestamps.srt(s + Math.round(dSec * 1000.0))
                        }
                    },
                    label = { Text("المدة (ثانية)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (!valid) {
                Text("تأكد من صحة الصيغة وأن النهاية ليست قبل البداية.", fontSize = 12.sp, color = scheme.error)
            }
        }
    }
}

/**
 * 3.0.42: Smart Liquid Glass workspace overview for the landscape / tablet detail pane when no
 * subtitle line is selected yet — displays file metadata, live stats (cues, duration, review items
 * with one-tap jump), and logical contextual actions (open video, point sync, start editing) without
 * pushing an unrelated image-folder link prompt on standalone subtitle files.
 */
@Composable
private fun EditorOverviewPane(
    vm: MainViewModel,
    review: List<Int>,
    hasVideo: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    onPickVideo: () -> Unit,
    onAutoSync: () -> Unit,
    tools: List<EditorToolGroup>? = null
) {
    val ed = vm.editor
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val lastEnd = ed.cues.lastOrNull()?.e?.endMs ?: 0L
    val spanText = Timestamps.srt(lastEnd).substringBeforeLast(',')
    val reviewCount = review.size

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minH = maxHeight
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minH)
                    .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = bottomPadding + 6.dp),
                contentAlignment = if (tools != null) Alignment.TopCenter else Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = if (tools != null) 900.dp else 460.dp)
                        .glassCard(RoundedCornerShape(26.dp))
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(scheme.primary.copy(alpha = if (dark) 0.18f else 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Subtitles, null, Modifier.size(22.dp), tint = scheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        Words.apart(ed.name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Hint(
                        "${Words.ltr(ed.format.title)} • ${Words.ltr(ed.saveEnc.title.replace(" مع ", " + "))}" + if (ed.dirty) " • غير محفوظ" else "",
                        maxLines = 1
                    )
                }
            }

            // Live file metrics strip
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverviewStatTile(
                    label = "الأسطر",
                    value = "${ed.cues.size}",
                    accent = scheme.primary,
                    modifier = Modifier.weight(1f)
                )
                OverviewStatTile(
                    label = "المدة",
                    value = "\u2066$spanText\u2069",
                    accent = scheme.onSurface,
                    modifier = Modifier.weight(1.25f)
                )
                OverviewStatTile(
                    label = "للمراجعة",
                    value = "$reviewCount",
                    accent = if (reviewCount > 0) Amber else com.abdulrahman.hardsubocr.ui.theme.Good,
                    modifier = Modifier.weight(1f),
                    onClick = if (reviewCount > 0) { { ed.selected = review.first() } } else null
                )
            }

            if (ed.cues.isNotEmpty()) {
                if (!hasVideo) {
                    LiquidButton(
                        onClick = onPickVideo,
                        material = GlassMaterial.Tinted,
                        minHeight = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.VideoLink, null, Modifier.size(18.dp))
                        Text("فتح فيديو للمعاينة")
                    }
                } else {
                    LiquidButton(
                        onClick = { ed.selected = 0 },
                        material = GlassMaterial.Tinted,
                        minHeight = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.EditNote, null, Modifier.size(18.dp))
                        Text("تعديل أول سطر")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidButton(
                        onClick = { ed.selected = if (reviewCount > 0) review.first() else 0 },
                        material = GlassMaterial.Clear,
                        minHeight = 40.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (reviewCount > 0) Icons.Filled.Warning else AppIcons.EditNote, null, Modifier.size(16.dp))
                        Text(if (reviewCount > 0) "أول مراجعة" else "بدء التحرير", fontSize = 12.5.sp, maxLines = 1)
                    }
                    LiquidButton(
                        onClick = onAutoSync,
                        material = GlassMaterial.Clear,
                        minHeight = 40.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Sync, null, Modifier.size(16.dp))
                        Text("مزامنة تلقائية", fontSize = 12.5.sp, maxLines = 1)
                    }
                }
            }

            Text(
                "اضغط على أي سطر من القائمة لتعديل نصه وتوقيته مباشرةً.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2
            )
                }
                if (tools != null) EditorToolsCard(tools)
                }
            }
        }
    }
}

@Composable
private fun OverviewStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(scheme.surfaceContainerHighest.copy(alpha = if (dark) 0.55f else 0.70f))
            .border(0.75.dp, Color.White.copy(alpha = if (dark) 0.12f else 0.65f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(label, fontSize = 11.sp, color = scheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun DetailNoPicture(linked: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(5.8f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center
    ) { Hint(if (linked) "لا صورة لهذا الوقت في المجلد" else "اربط مجلد الصور من القائمة ⋮ لترى صورة السطر") }
}

/**
 * A subtitle picture, as wide as its place, no wider than [widthPx] decoded. A strip of the subtitle
 * area keeps its own shape; until it is read, a placeholder of a subtitle strip's shape.
 */
@Composable
internal fun SubPicture(pic: EditorPic, modifier: Modifier = Modifier, widthPx: Int = 1080) {
    val context = LocalContext.current
    val img by produceState(PictureLoader.cached(pic.uri, widthPx), pic.uri, widthPx) {
        if (value == null) value = PictureLoader.load(context, pic.uri, widthPx)
    }
    val shape = RoundedCornerShape(14.dp)
    val b = img
    if (b != null) {
        Image(
            b, null,
            modifier.clip(shape).background(Color.Black).aspectRatio(b.width.toFloat() / b.height.coerceAtLeast(1)),
            contentScale = ContentScale.FillWidth
        )
    } else {
        Box(modifier.aspectRatio(5.8f).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)))
    }
}

/** 3.0.31: the video waits, paused, while the editor's tab is hidden. 3.0.33: on its own, so a change of tab recomposes this alone. */
@Composable
private fun PauseWhenHidden(slot: PlayerSlot?) {
    val shown = LocalTabShown.current
    LaunchedEffect(shown, slot) { if (!shown) slot?.player?.pause() }
}
